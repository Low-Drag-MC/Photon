package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.vfx.box.VFXBox;
import org.jetbrains.annotations.Nullable;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.VIEW_BINDING;

/**
 * What the kernels in {@code shaders/compute/smoke} are put together with, and the end of an output kernel that has
 * particles feed the gas.
 */
public final class SmokeGlsl {
    public static final int GRID_BINDING = VIEW_BINDING;
    /** Of an output kernel: what the particles gave, as whole numbers. The kernel after it has it one further on. */
    public static final int SPLATS = KernelInterface.DRAW_ARGUMENTS;
    /** For every two by two by two cells: density, its colour, heat, the pull, that times where to, and how fast all of it goes. */
    private static final int SPLAT_WORDS = 10;

    /** The box in one step. A {@code shift} is how many cells it has moved since the last one. */
    public static final Std140Layout GRID = VFXBox.layout()
            .add("ps_step", GlslType.FLOAT)
            // of all turns together
            .add("ps_whole", GlslType.FLOAT)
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
     * there is room in the list, which is behind the splats: where, how far, the way to its other end, and what for
     * each word of a splat. {@code LONG} is the same for one that gives along a line.
     */
    private static final float LARGE = 5, LONG = 12;
    private static final int MOST_LARGE = 64, LARGE_WORDS = 7 + SPLAT_WORDS;

    /** How many particles can fill the space around them, and what each asks for, behind the large ones and how many it is. */
    static final int MOST_SPACES = 8, SPACE_WORDS = 15;

    private static final String SPLAT_DEFINES = """
            #define PS_SPLAT_WORDS %d
            #define PS_LARGE_WORDS %d
            #define PS_MOST_LARGE %du
            #define PS_MOST_SPACES %d
            #define PS_SPACE_WORDS %d
            // steps of whole numbers for one unit
            // beyond this one has more than enough, and more would make it less than nothing
            #define PS_FULL 0x40000000
            float ps_unit(int word) {
                return word < 5 ? 1024.0 : 64.0;
            }
            // from the closest place of a line that begins at the origin
            vec3 ps_offLine(vec3 at, vec3 line) {
                return at - line * clamp(dot(at, line) / max(dot(line, line), 1e-9), 0.0, 1.0);
            }
            """.formatted(SPLAT_WORDS, LARGE_WORDS, MOST_LARGE, MOST_SPACES, SPACE_WORDS);

    private SmokeGlsl() {
    }

    /** Bytes of the splats of a grid. */
    public static long splatBytes(long cells) {
        return 16 + 4 * (SPLAT_WORDS * (cells / 8) + LARGE_WORDS * MOST_LARGE + 1 + SPACE_WORDS * MOST_SPACES);
    }

    /** Bytes of what is kept of the spaces that are filled, see {@code vfx/smoke_spaces.glsl}. */
    public static long spaceBytes() {
        return 80 * MOST_SPACES;
    }

    /** What a particle does to the gas around it. In the space it simulates in; rates in a second. */
    public record Source(ShaderExpr position, ShaderExpr velocity, ShaderExpr radius, ShaderExpr color, ShaderExpr density,
                         ShaderExpr heat, ShaderExpr pull, ShaderExpr clear, @Nullable Line line) {
    }

    /**
     * @param way    from the position of the particle to the other end
     * @param shares whether a long one gives no more than a short one
     */
    public record Line(ShaderExpr way, boolean shares) {
    }

    /**
     * A gas that fills the space around a particle, round corners and never through walls.
     *
     * @param volume    cubic blocks of it
     * @param speed     blocks a second it gets on, as long as there is not as much
     * @param rate      how fast it gets as dense as it is to be
     * @param lasting   seconds until a hole in it is closed
     * @param softness  blocks from its edge to where it is that dense
     * @param flatness  how much harder up and down are than sideways
     * @param roughness how far its edge comes and goes, in blocks
     */
    public record Fill(ShaderExpr position, ShaderExpr color, ShaderExpr volume, ShaderExpr density, ShaderExpr speed, ShaderExpr rate,
                       ShaderExpr lasting, ShaderExpr softness, ShaderExpr flatness, ShaderExpr roughness) {
    }

    public static void emit(ShaderCompileContext ctx, Fill fill) {
        ctx.line("ps_place = vec4(" + fill.position + ", 0.0);");
        ctx.line("ps_given = vec4(" + fill.color + ".rgb, max(" + fill.density + ", 0.0) * " + fill.color + ".a);");
        ctx.line("ps_fillVolume = " + fill.volume + ";");
        ctx.line("ps_fillSpeed = " + fill.speed + ";");
        ctx.line("ps_fillLasting = " + fill.lasting + ";");
        ctx.line("ps_fillManner = vec4(" + fill.rate + ", " + fill.softness + ", " + fill.flatness + ", " + fill.roughness + ");");
    }

    /** Leaves the source in variables for {@link #expansion}. */
    public static void emit(ShaderCompileContext ctx, Source source) {
        ctx.line("ps_place = vec4(" + source.position + ", " + source.radius + ");");
        ctx.line("ps_given = vec4(" + source.color + ".rgb, max(" + source.density + ", 0.0) * " + source.color + ".a);");
        ctx.line("ps_toward = vec4(" + source.velocity + ", max(" + source.pull + ", 0.0));");
        ctx.line("ps_warmth = " + source.heat + ";");
        ctx.line("ps_clearing = max(" + source.clear + ", 0.0);");
        if (source.line == null) return;
        ctx.line("ps_way = " + source.line.way + ";");
        if (!source.line.shares) return;
        // what is within reach of a ball and of a line, see how much falls off in the expansion
        ctx.line("{");
        ctx.line("float share = 1.0 / (1.0 + 1.09375 * length(ps_way) / max(ps_place.w, 1e-4));");
        ctx.line("ps_given.w *= share;");
        ctx.line("ps_toward.w *= share;");
        ctx.line("ps_warmth *= share;");
        ctx.line("ps_clearing *= share;");
        ctx.line("}");
    }

    static String declarations() {
        return GRID.declare("PS_Grid", GRID_BINDING) + SPLAT_DEFINES + """
                layout(std430, binding = 4) buffer PS_Splats { uint pv_drawArguments[2]; uint ps_large; uint ps_fed; int ps_splats[]; };
                #define PV_COUNT pv_alive
                #define PV_SLOT(n) pv_lists[PV_CAPACITY * (1u + pv_list) + (n)]
                float ps_sane(float amount, float most) {
                    return pv_isNaN(amount) ? 0.0 : clamp(amount, -most, most);
                }
                vec4 ps_place, ps_given, ps_toward;
                float ps_warmth, ps_clearing;
                vec3 ps_way = vec3(0.0);
                float ps_fillVolume = 0.0, ps_fillSpeed = 0.0, ps_fillLasting = 0.0;
                vec4 ps_fillManner = vec4(0.0);
                void ps_fill(int from) {
                    if (!(ps_fillVolume > 0.0) || !(ps_given.w > 0.0) || any(greaterThan(abs(ps_place.xyz), vec3(1e6)))) return;
                    int index = atomicAdd(ps_splats[from], 1);
                    if (index >= PS_MOST_SPACES) return;
                    ps_fed = 1u;
                    vec3 at = (ps_place.xyz - ps_corner) / ps_cell;
                    float asked[PS_SPACE_WORDS - 1] = float[](at.x, at.y, at.z, ps_sane(max(ps_given.r, 0.0), 256.0), ps_sane(max(ps_given.g, 0.0), 256.0),
                            ps_sane(max(ps_given.b, 0.0), 256.0), ps_sane(ps_given.w, 256.0), clamp(ps_fillManner.x, 0.0, 1000.0), clamp(ps_fillManner.y, 0.0, 100.0),
                            clamp(ps_fillManner.z, 0.1, 20.0), clamp(ps_fillManner.w, 0.0, 100.0), min(ps_fillVolume, 1e6), clamp(ps_fillSpeed, 0.0, 1000.0), clamp(ps_fillLasting, 0.0, 1000.0));
                    from += 1 + index * PS_SPACE_WORDS;
                    ps_splats[from] = int(pv_seed | 1u);
                    for (int i = 0; i < PS_SPACE_WORDS - 1; i++) ps_splats[from + 1 + i] = floatBitsToInt(asked[i]);
                }
                """;
    }

    static String expansion() {
        return """
                    ivec3 ps_half = ivec3(ps_size) / 2;
                    if (p_alive) ps_fill(ps_half.x * ps_half.y * ps_half.z * PS_SPLAT_WORDS + int(PS_MOST_LARGE) * PS_LARGE_WORDS);
                    vec3 ps_at = (ps_place.xyz - ps_corner) / (2.0 * ps_cell);
                    vec3 ps_line = ps_way / (2.0 * ps_cell);
                    if (!all(lessThan(abs(ps_line), vec3(1e4)))) ps_line = vec3(0.0);
                    float ps_wanted = min(ps_place.w / (2.0 * ps_cell), 1e4);
                    if (p_alive && ps_wanted > 0.0 && all(lessThan(abs(ps_at), vec3(1e5)))) {
                        ps_fed = 1u;
                        float ps_give[PS_SPLAT_WORDS];
                        ps_give[0] = ps_sane(ps_given.w, 256.0);
                        for (int i = 0; i < 3; i++) ps_give[1 + i] = ps_sane(ps_given.w * max(ps_given[i], 0.0), 256.0);
                        ps_give[4] = ps_sane(ps_warmth, 256.0);
                        ps_give[5] = ps_sane(ps_toward.w, 1000.0);
                        for (int i = 0; i < 3; i++) ps_give[6 + i] = ps_sane(ps_toward.w * ps_toward[i], 8000.0);
                        ps_give[9] = ps_sane(ps_clearing, 1000.0);
                        uint ps_index = ps_wanted > @large || length(ps_line) > @long ? atomicAdd(ps_large, 1u) : PS_MOST_LARGE;
                        if (ps_index < PS_MOST_LARGE) {
                            int to = ps_half.x * ps_half.y * ps_half.z * PS_SPLAT_WORDS + int(ps_index) * PS_LARGE_WORDS;
                            for (int i = 0; i < 3; i++) ps_splats[to + i] = floatBitsToInt(ps_at[i]);
                            ps_splats[to + 3] = floatBitsToInt(ps_wanted);
                            for (int i = 0; i < 3; i++) ps_splats[to + 4 + i] = floatBitsToInt(ps_line[i]);
                            for (int i = 0; i < PS_SPLAT_WORDS; i++) ps_splats[to + 7 + i] = floatBitsToInt(ps_give[i]);
                        } else {
                            // with many of them each can only reach so many cells. Less than 1.1, and how much it gives
                            // depends on where between the cells it is
                            bool ps_isLine = dot(ps_line, ps_line) > 0.0;
                            float ps_radius = clamp(ps_wanted, ps_isLine ? 1.2 : 1.1, min(@large, 0.5 * pow(4e6 / float(pv_alive + 1u), 1.0 / 3.0)));
                            // but gives as much, closer together or, when it is smaller than a cell, thinner
                            ps_line *= min(1.0, @long / max(length(ps_line), 1e-6));
                            float ps_length = 1.09375 * length(ps_line);
                            float ps_share = min(pow(ps_wanted / ps_radius, 2.0) * (ps_wanted + ps_length) / (ps_radius + ps_length), 8.0);
                            ivec3 ps_from = max(ivec3(floor(min(ps_at, ps_at + ps_line) - ps_radius)), ivec3(0));
                            ivec3 ps_to = min(ivec3(floor(max(ps_at, ps_at + ps_line) + ps_radius)), ps_half - 1);
                            for (int z = ps_from.z; z <= ps_to.z; z++) for (int y = ps_from.y; y <= ps_to.y; y++) for (int x = ps_from.x; x <= ps_to.x; x++) {
                                vec3 ps_off = ps_offLine(vec3(x, y, z) + 0.5 - ps_at, ps_line) / ps_radius;
                                float ps_much = max(1.0 - dot(ps_off, ps_off), 0.0);
                                ps_much *= ps_much * ps_share;
                                if (ps_much <= 0.0) continue;
                                int at = ((z * ps_half.y + y) * ps_half.x + x) * PS_SPLAT_WORDS;
                                for (int i = 0; i < PS_SPLAT_WORDS; i++) {
                                    int whole = int(round(ps_give[i] * ps_much * ps_unit(i)));
                                    if (whole == 0) continue;
                                    int before = atomicAdd(ps_splats[at + i], whole);
                                    if (abs(before) > PS_FULL && (before > 0) == (whole > 0)) atomicAdd(ps_splats[at + i], -whole);
                                }
                            }
                        }
                    }
                """.replace("@large", LARGE + "").replace("@long", LONG + "");
    }

    /** Goes in front of the kernels of the grid. */
    public static String head(String... defines) {
        var sb = new StringBuilder(GRID.declare("PS_Grid", GRID_BINDING));
        sb.append("#define PS_NOTHING ").append(NOTHING).append('\n').append(SPLAT_DEFINES);
        for (var define : defines) sb.append("#define ").append(define).append('\n');
        return sb.toString();
    }
}
