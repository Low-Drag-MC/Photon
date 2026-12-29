package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import org.jetbrains.annotations.Nullable;

/** The end of an output kernel that has particles be drops of a surface: what {@code liquid_drops.vsh} takes for each. */
public final class DropGlsl {
    public static final int WORDS = 12;
    /** Where each of its attributes begins, in words: place and radius, axis, light, colour, the rest. */
    public static final int PLACE = 0, AXIS = 4, LIGHT = 7, COLOR = 8, REST = 10;
    /** The radius of a drop, by how far they are from each other at rest. */
    public static final float REACH = 1.15f;

    private DropGlsl() {
    }

    /**
     * One drop. Directions along the world's axes, lengths in the space it simulates in.
     *
     * @param share    how much of its ball is its own and not that of its neighbours too
     * @param full     how full it is around it; null when nobody knows
     * @param spread   how what is around it lies there, see {@code LiquidFlow}; null likewise
     * @param flatness how much it goes by that
     */
    public record Drop(ShaderExpr radius, float share, ShaderExpr color, ShaderExpr velocity, ShaderExpr foam, ShaderExpr glow,
                       @Nullable ShaderExpr full, @Nullable String spread, float flatness) {
    }

    static final String VARIABLES = """
            float pl_radius, pl_share, pl_full, pl_foam, pl_glow, pl_flat;
            vec4 pl_color, pl_spread;
            vec3 pl_velocity;
            """;

    /** Leaves the drop in variables for {@link #expansion}. */
    public static void emit(ShaderCompileContext ctx, Drop drop) {
        ctx.line("pl_radius = " + drop.radius + ";");
        ctx.line("pl_share = " + drop.share + ";");
        ctx.line("pl_color = " + drop.color + ";");
        ctx.line("pl_velocity = " + drop.velocity + ";");
        ctx.line("pl_foam = " + drop.foam + ";");
        ctx.line("pl_glow = " + drop.glow + ";");
        ctx.line("pl_full = " + (drop.full == null ? "1.0" : drop.full) + ";");
        ctx.line("pl_spread = " + (drop.spread == null ? "vec4(0.0)" : drop.spread) + ";");
        ctx.line("pl_flat = " + drop.flatness + ";");
    }

    static String declarations() {
        return """
                layout(std430, binding = 3) writeonly buffer PV_Instances { uint pv_instances[]; };
                layout(std430, binding = 4) buffer PV_DrawArguments { uint pv_drawArguments[]; };
                #define PV_COUNT pv_alive
                #define PV_SLOT(n) pv_lists[PV_CAPACITY * (1u + pv_list) + (n)]
                float pl_sane(float amount, float most) {
                    return pv_isNaN(amount) ? 0.0 : clamp(amount, -most, most);
                }
                """ + VARIABLES;
    }

    static String expansion(CompiledVFX.Output output) {
        var words = new OutputGlsl.Words("pv_instances", WORDS);
        words.vector("pl_place", 3);
        words.word("floatBitsToUint(pl_reach)");
        words.vector("pl_axis", 3);
        // there is room next to each of the two lights
        words.word("uint(" + OutputGlsl.light(output) + ") | uint(255.0 * pl_among) << 8");
        words.word("packHalf2x16(pl_color.rg)");
        words.word("packHalf2x16(pl_color.ba)");
        words.word("packHalf2x16(vec2(min(pl_share / max(pl_room, 1e-3), 1.0), pv_random(0u)))");
        words.word("packHalf2x16(vec2(clamp(pl_sane(pl_foam, 1.0), 0.0, 1.0), clamp(pl_sane(pl_glow, 1.0), 0.0, 1.0)))");
        return """
                    vec3 pl_place = (pv_toCamera * vec4(p_position, 1.0)).xyz;
                    float pl_scale = max(pv_spaceScale.x, max(pv_spaceScale.y, pv_spaceScale.z));
                    // on its own it is a drop, much smaller than the room it had among the others
                    float pl_among = smoothstep(0.1, 0.6, pl_full);
                    float pl_held = smoothstep(0.06, 0.25, pl_full);
                    float pl_smaller = mix(0.4, 1.0, pl_held);
                    float pl_reach = p_alive ? pl_sane(pl_radius * pl_scale, 1e3) : 0.0;
                    pl_color = clamp(pl_color, vec4(0.0), vec4(64.0));
                    // as if the shutter was open for a moment
                    float pl_long = 1.0 + min(length(pl_velocity) * 0.01 / max(pl_reach, 1e-4), 1.8) * (1.0 - pl_held);
                    vec3 pl_axis = pv_direction(pl_velocity) * pl_long;
                    float pl_ratio = pl_long;
                    float pl_lies = pl_flat * pl_held * smoothstep(0.1, 0.5, abs(pl_spread.w));
                    if (pl_long - 1.0 <= pl_lies) {
                        bool pl_sheet = pl_spread.w < 0.0;
                        pl_ratio = pl_sheet ? 1.0 - 0.7 * pl_lies : 1.0 + pl_lies;
                        pl_axis = pl_spread.xyz * pl_ratio;
                        pl_smaller *= pl_sheet ? 1.0 + 0.35 * pl_lies : 1.0 - 0.1 * pl_lies;
                        if (dot(pl_axis, pl_axis) < 1e-6) pl_axis = vec3(0.0, 1.0, 0.0);
                    }
                    pl_reach *= pl_smaller;
                    // there is as much in it as before
                    float pl_room = pl_smaller * pl_smaller * pl_smaller * pl_ratio;
                    if (pv_isNaN(dot(pl_axis, pl_axis)) || pv_isNaN(dot(pl_place, pl_place))) pl_reach = 0.0;
                """ + words;
    }
}
