package com.lowdragmc.photon.client.vfx.compiler;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.FIRST_DATA_STORAGE;
import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.FIRST_DATA_UNIFORM;
import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.VIEW_BINDING;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.world.BlockData;
import com.lowdragmc.photon.client.vfx.smoke.SmokeSettings;
import java.util.ArrayList;
import java.util.List;

/**
 * What the kernels in {@code shaders/compute/smoke} are put together with, and the end of an output kernel that has
 * particles feed the gas.
 */
public final class SmokeGlsl {
    public static final int GRID_BINDING = VIEW_BINDING;
    /** Of an output kernel: what the particles gave, as whole numbers. The kernel after it has it one further on. */
    public static final int SPLATS = KernelInterface.DRAW_ARGUMENTS;
    /** For every two by two by two cells: density, its colour, heat, the pull and that times where to. */
    private static final int SPLAT_WORDS = 9;

    /** The box in one step. A {@code shift} is how many cells it has moved since the last one. */
    public static final Std140Layout GRID = new Std140Layout()
            .add("ps_toWorld", GlslType.MAT4)
            .add("ps_fromWorld", GlslType.MAT4)
            .add("ps_corner", GlslType.VEC3)
            .add("ps_cell", GlslType.FLOAT)
            .add("ps_size", GlslType.VEC3)
            .add("ps_step", GlslType.FLOAT)
            .add("ps_shift", GlslType.VEC3)
            .add("ps_time", GlslType.FLOAT)
            .add("ps_up", GlslType.VEC3)
            .add("ps_buoyancy", GlslType.FLOAT)
            .add("ps_wind", GlslType.VEC3)
            .add("ps_weight", GlslType.FLOAT)
            .add("ps_noiseCorner", GlslType.VEC3)
            .add("ps_turbulence", GlslType.FLOAT)
            .add("ps_sun", GlslType.VEC3)
            .add("ps_thickness", GlslType.FLOAT)
            .add("ps_turbulenceDetail", GlslType.FLOAT)
            .add("ps_turbulenceSpeed", GlslType.FLOAT)
            .add("ps_dissipation", GlslType.FLOAT)
            .add("ps_cooling", GlslType.FLOAT)
            .add("ps_drag", GlslType.FLOAT)
            .add("ps_vorticity", GlslType.FLOAT)
            .add("ps_expansion", GlslType.FLOAT)
            .add("ps_hotAt", GlslType.FLOAT)
            .add("ps_keptPressure", GlslType.FLOAT)
            .add("ps_closed", GlslType.INT)
            // whether it begins with nothing in it
            .add("ps_fresh", GlslType.INT)
            // one more turn of a step that is split
            .add("ps_later", GlslType.INT)
            // of the grid of other cells it goes on with: where its own first corner is there, and how long one of its cells is
            .add("ps_before", GlslType.VEC3)
            .add("ps_ratio", GlslType.FLOAT);

    /** Density and heat below this are as good as none. */
    public static final float NOTHING = 0.004f;
    /**
     * A particle that reaches farther than so many of the cells of the splats is left to {@code sources.glsl}, where
     * every cell looks for it; writing to them one after the other would take longer than all the rest. As far as
     * there is room in the list, which is behind the splats: where, how far, and what for each word of a splat.
     */
    private static final float LARGE = 5;
    private static final int MOST_LARGE = 64, LARGE_WORDS = 4 + SPLAT_WORDS;

    private static final String SPLAT_DEFINES = """
            #define PS_SPLAT_WORDS %d
            #define PS_LARGE_WORDS %d
            #define PS_MOST_LARGE %du
            // steps of whole numbers for one unit
            #define PS_RATE_UNIT 1024.0
            #define PS_PULL_UNIT 64.0
            """.formatted(SPLAT_WORDS, LARGE_WORDS, MOST_LARGE);

    private SmokeGlsl() {
    }

    /** Bytes of the splats of a grid. */
    public static long splatBytes(long cells) {
        return 16 + 4 * (SPLAT_WORDS * (cells / 8) + LARGE_WORDS * MOST_LARGE);
    }

    /** What a particle does to the gas around it. In the space it simulates in; rates in a second. */
    public record Source(ShaderExpr position, ShaderExpr velocity, ShaderExpr radius, ShaderExpr color, ShaderExpr density,
                         ShaderExpr heat, ShaderExpr pull) {
    }

    /** Leaves the source in variables for {@link #expansion}. */
    public static void emit(ShaderCompileContext ctx, Source source) {
        ctx.line("ps_place = vec4(" + source.position + ", " + source.radius + ");");
        ctx.line("ps_given = vec4(" + source.color + ".rgb, max(" + source.density + ", 0.0) * " + source.color + ".a);");
        ctx.line("ps_toward = vec4(" + source.velocity + ", max(" + source.pull + ", 0.0));");
        ctx.line("ps_warmth = " + source.heat + ";");
    }

    static String declarations() {
        return GRID.declare("PS_Grid", GRID_BINDING) + SPLAT_DEFINES + """
                layout(std430, binding = 4) buffer PS_Splats { uint pv_drawArguments[2]; uint ps_large; uint ps_fed; int ps_splats[]; };
                #define PV_COUNT pv_alive
                #define PV_SLOT(n) pv_lists[PV_CAPACITY * (1u + pv_list) + (n)]
                vec4 ps_place, ps_given, ps_toward;
                float ps_warmth;
                float ps_sane(float amount, float most) {
                    return pv_isNaN(amount) ? 0.0 : clamp(amount, -most, most);
                }
                """;
    }

    static String expansion() {
        return """
                    ivec3 ps_half = ivec3(ps_size) / 2;
                    vec3 ps_at = (ps_place.xyz - ps_corner) / (2.0 * ps_cell);
                    float ps_wanted = min(ps_place.w / (2.0 * ps_cell), 1e4);
                    if (p_alive && ps_wanted > 0.0 && all(lessThan(abs(ps_at), vec3(1e5)))) {
                        ps_fed = 1u;
                        float ps_give[PS_SPLAT_WORDS];
                        ps_give[0] = ps_sane(ps_given.w, 256.0);
                        for (int i = 0; i < 3; i++) ps_give[1 + i] = ps_sane(ps_given.w * max(ps_given[i], 0.0), 256.0);
                        ps_give[4] = ps_sane(ps_warmth, 256.0);
                        ps_give[5] = ps_sane(ps_toward.w, 1000.0);
                        for (int i = 0; i < 3; i++) ps_give[6 + i] = ps_sane(ps_toward.w * ps_toward[i], 8000.0);
                        uint ps_index = ps_wanted > @large ? atomicAdd(ps_large, 1u) : PS_MOST_LARGE;
                        if (ps_index < PS_MOST_LARGE) {
                            int to = ps_half.x * ps_half.y * ps_half.z * PS_SPLAT_WORDS + int(ps_index) * PS_LARGE_WORDS;
                            for (int i = 0; i < 3; i++) ps_splats[to + i] = floatBitsToInt(ps_at[i]);
                            ps_splats[to + 3] = floatBitsToInt(ps_wanted);
                            for (int i = 0; i < PS_SPLAT_WORDS; i++) ps_splats[to + 4 + i] = floatBitsToInt(ps_give[i]);
                        } else {
                            // with many of them each can only reach so many cells
                            float ps_radius = clamp(ps_wanted, 0.8, min(@large, 0.5 * pow(4e6 / float(pv_alive + 1u), 1.0 / 3.0)));
                            // but gives as much, closer together or, when it is smaller than a cell, thinner
                            float ps_share = min(pow(ps_wanted / ps_radius, 3.0), 8.0);
                            ivec3 ps_from = max(ivec3(floor(ps_at - ps_radius)), ivec3(0));
                            ivec3 ps_to = min(ivec3(floor(ps_at + ps_radius)), ps_half - 1);
                            for (int z = ps_from.z; z <= ps_to.z; z++) for (int y = ps_from.y; y <= ps_to.y; y++) for (int x = ps_from.x; x <= ps_to.x; x++) {
                                vec3 ps_off = (vec3(x, y, z) + 0.5 - ps_at) / ps_radius;
                                float ps_much = max(1.0 - dot(ps_off, ps_off), 0.0);
                                ps_much *= ps_much * ps_share;
                                if (ps_much <= 0.0) continue;
                                int at = ((z * ps_half.y + y) * ps_half.x + x) * PS_SPLAT_WORDS;
                                for (int i = 0; i < PS_SPLAT_WORDS; i++) {
                                    int whole = int(round(ps_give[i] * ps_much * (i < 5 ? PS_RATE_UNIT : PS_PULL_UNIT)));
                                    if (whole != 0) atomicAdd(ps_splats[at + i], whole);
                                }
                            }
                        }
                    }
                """.replace("@large", LARGE + "");
    }

    /** Goes in front of the kernels of the grid. */
    public static String head(String... defines) {
        var sb = new StringBuilder(GRID.declare("PS_Grid", GRID_BINDING));
        sb.append("#define PS_NOTHING ").append(NOTHING).append('\n').append(SPLAT_DEFINES);
        for (var define : defines) sb.append("#define ").append(define).append('\n');
        return sb.toString();
    }

    /** What is in the way of the gas, and what kernels need of it. */
    public record Obstacles(boolean blocks, List<BodyData> bodies) {
        public static Obstacles of(SmokeSettings.Box box) {
            return new Obstacles(box.blocks(), box.bodies()
                    ? List.of(BodyData.COLLIDERS, new BodyData(BodyData.Source.ENTITIES, (float) Math.ceil(box.reach()), true)) : List.of());
        }

        /** @param all the blocks, too; the bodies alone are enough to know how fast each is */
        public List<CompiledVFX.Binding> data(boolean all) {
            var data = new ArrayList<VFXData>(bodies);
            if (all && blocks) data.add(BlockData.INSTANCE);
            var bindings = new ArrayList<CompiledVFX.Binding>();
            int storage = FIRST_DATA_STORAGE, uniform = FIRST_DATA_UNIFORM;
            for (var each : data) {
                bindings.add(new CompiledVFX.Binding(each, new VFXData.Slots(storage, uniform, 0)));
                storage += each.storages();
                uniform += each.uniforms();
            }
            return bindings;
        }

        /** @see BodyData#MOST */
        public String declare(boolean all) {
            var sb = new StringBuilder("#moj_import <photon:vfx/common.glsl>\n");
            for (var binding : data(all)) sb.append(binding.data().declare(binding.slots()));
            sb.append("int ps_bodyAt(vec3 world) {\n");
            for (int i = 0; i < bodies.size(); i++) {
                var name = "pd_" + bodies.get(i).name();
                sb.append("    for (int i = 0; i < ").append(name).append("Count; i++) if (pd_bodyDistance(").append(name)
                        .append("[i], world) < 0.0) return ").append(i * BodyData.MOST).append(" + i;\n");
            }
            sb.append("    return -1;\n}\nvec3 ps_solidVelocity(int solid) {\n    int body = solid - 2;\n    if (body < 0) return vec3(0.0);\n");
            for (int i = 0; i < bodies.size(); i++) {
                sb.append("    if (body < ").append((i + 1) * BodyData.MOST).append(") return mat3(ps_fromWorld) * pd_").append(bodies.get(i).name())
                        .append("[body - ").append(i * BodyData.MOST).append("].velocity;\n");
            }
            sb.append("    return vec3(0.0);\n}\n");
            if (all) sb.append("bool ps_isBlocked(vec3 world) {\n").append(blocks ? """
                        bool blocked = pd_insideBlock(world);
                        pd_blocksRequest();
                        return blocked;
                    """ : "    return false;\n").append("}\n");
            return sb.toString();
        }
    }
}
