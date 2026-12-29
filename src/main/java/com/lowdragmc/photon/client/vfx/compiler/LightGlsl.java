package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.photon.client.light.DynamicLight;
import com.lowdragmc.photon.client.vfx.render.WorldHaze;
import java.nio.ByteBuffer;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** The end of an output kernel that lists lights or haze for the CPU, and the way back out of that list. */
public final class LightGlsl {
    private static final int VECTORS = 5;
    private static final int RECORD_BYTES = VECTORS * 16;
    /** Lights found, particles looked at, and nothing twice. */
    private static final int HEADER_BYTES = 16;

    /** @param most lights at once */
    public record Settings(int most, boolean shadows, boolean spot) {
        public long bytes() {
            return HEADER_BYTES + (long) most * RECORD_BYTES;
        }
    }

    /** In world axes, positions from the effect's origin. */
    public record Light(ShaderExpr position, ShaderExpr range, ShaderExpr color, ShaderExpr intensity, ShaderExpr velocity,
                        ShaderExpr sourceRadius, ShaderExpr direction, ShaderExpr volumetric, ShaderExpr innerAngle, ShaderExpr outerAngle) {
    }

    /** @param lit how much the light of the world counts for it */
    public record Haze(ShaderExpr position, ShaderExpr color, ShaderExpr velocity, ShaderExpr radius, ShaderExpr edge, ShaderExpr begins,
                       ShaderExpr sight, ShaderExpr lit) {
    }

    private LightGlsl() {
    }

    /** Leaves the light in variables for {@link #expansion}. */
    public static void emit(ShaderCompileContext ctx, Light light) {
        ctx.line("pv_light0 = vec4(" + light.position + ", " + light.range + ");");
        ctx.line("pv_light1 = vec4(" + light.color + ".rgb, " + light.intensity + " * " + light.color + ".a);");
        ctx.line("pv_light2 = vec4(" + light.velocity + ", " + light.sourceRadius + ");");
        ctx.line("pv_light3 = vec4(" + light.direction + ", " + light.volumetric + ");");
        ctx.line("pv_light4 = vec4(" + light.innerAngle + ", " + light.outerAngle + ", 0.0, 0.0);");
    }

    public static void emit(ShaderCompileContext ctx, Haze haze) {
        ctx.line("pv_light0 = vec4(" + haze.position + ", " + haze.radius + ");");
        ctx.line("pv_light1 = " + haze.color + ";");
        ctx.line("pv_light2 = vec4(" + haze.velocity + ", " + haze.edge + ");");
        ctx.line("pv_light3 = vec4(" + haze.begins + ", " + haze.sight + ", " + haze.lit + ", 0.0);");
        ctx.line("pv_light4 = vec4(0.0);");
    }

    // the count of particles goes where a drawn output has it for the draw
    static String declarations(Settings settings) {
        return """
                layout(std430, binding = 4) buffer PV_Lights {
                    uint pv_drawArguments[4];
                    vec4 pv_lights[];
                };
                #define PV_COUNT pv_alive
                #define PV_SLOT(n) pv_lists[PV_CAPACITY * (1u + pv_list) + (n)]
                vec4 pv_light0, pv_light1, pv_light2, pv_light3, pv_light4;
                """ + "#define PV_MOST_LIGHTS " + settings.most + "u\n";
    }

    static String expansion() {
        var sb = new StringBuilder("""
                    // the same ones from frame to frame
                    uint pv_every = (pv_alive + PV_MOST_LIGHTS - 1u) / PV_MOST_LIGHTS;
                    if (p_alive && uint(p_particleId) % pv_every == 0u && pv_light0.w > 0.0 && pv_light1.w > 0.0) {
                        uint i = atomicAdd(pv_drawArguments[0], 1u);
                        if (i < PV_MOST_LIGHTS) {
                """);
        for (int i = 0; i < VECTORS; i++) {
            sb.append("            pv_lights[i * ").append(VECTORS).append("u + ").append(i).append("u] = pv_light").append(i).append(";\n");
        }
        return sb.append("        }\n    }\n").toString();
    }

    public static int count(ByteBuffer data, Settings settings) {
        return Math.min(data.getInt(0), settings.most);
    }

    /**
     * @param origin  where its positions count from
     * @param seconds since the kernel ran, for the particle to have gone on flying
     */
    public static void read(ByteBuffer data, int index, Settings settings, Vector3d origin, float seconds, DynamicLight target) {
        int at = HEADER_BYTES + index * RECORD_BYTES;
        var velocity = vector(data, at + 32);
        var position = vector(data, at).fma(seconds, velocity);
        target.at(origin.x + position.x, origin.y + position.y, origin.z + position.z).range(data.getFloat(at + 12))
                .color(data.getFloat(at + 16), data.getFloat(at + 20), data.getFloat(at + 24)).intensity(data.getFloat(at + 28))
                .sourceRadius(data.getFloat(at + 44)).volumetric(data.getFloat(at + 60)).shadows(settings.shadows);
        if (!settings.spot) return;
        var direction = vector(data, at + 48);
        target.spot(data.getFloat(at + 64), data.getFloat(at + 68));
        // standing still it shines down
        if (direction.lengthSquared() > 1e-8f) target.direction.set(direction);
    }

    /** @see #read */
    public static WorldHaze.Haze readHaze(ByteBuffer data, int index, Vector3d origin, float seconds) {
        int at = HEADER_BYTES + index * RECORD_BYTES;
        var position = vector(data, at).fma(seconds, vector(data, at + 32));
        return new WorldHaze.Haze(new Vector3d(origin).add(position), data.getFloat(at + 12), data.getFloat(at + 44), data.getFloat(at + 48), data.getFloat(at + 52),
                vector(data, at + 16), Math.min(data.getFloat(at + 28), 1), data.getFloat(at + 56));
    }

    private static Vector3f vector(ByteBuffer data, int at) {
        return new Vector3f(data.getFloat(at), data.getFloat(at + 4), data.getFloat(at + 8));
    }
}
