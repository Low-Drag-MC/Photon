package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels.Kind;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

import static com.lowdragmc.photon.client.vfx.attribute.VFXAttributes.*;

/**
 * The end of an output kernel: turns a particle into the instance and the records Photon's own particle vertex
 * shaders read, so every material that works on a particle emitter works here.
 *
 * <p>⚠️ MIRRORS {@code TileParticleRenderer.writeInstance}, {@code ParticleAdditionalGPUDataSetting.UPLOADERS} and
 * the instance attributes of {@code particle.glsl}.</p>
 */
public final class OutputGlsl {

    /** Kept for the whole life of a particle once anything sets them: which ones a material wants is not known yet. */
    static final List<VFXAttribute> READ_BY_RENDERERS = List.of(POSITION, VELOCITY, AGE, LIFETIME, COLOR, SIZE, SCALE,
            ANGLE, ORIENTATION, PIVOT, TEX_INDEX, PARTICLE_ID, COLLISIONS, LIGHT, CUSTOM_DATA_0, CUSTOM_DATA_1,
            CUSTOM_DATA_2, CUSTOM_DATA_3, MESH_INDEX);

    /** Marks in a compiled output kernel that {@link #program} replaces. */
    static final String DECLARATIONS = "//@output declarations\n";
    static final String EXPANSION = "    //@output expansion\n";

    public static final int QUAD_WORDS = 21;
    public static final int MESH_WORDS = 15;
    private static final int TICKS = 20;

    /**
     * @param channels the {@link PhotonGpuChannels} the materials read
     * @param ordered  whether the particles come through the order buffer, sorted or culled
     */
    public record Variant(long channels, boolean custom, boolean ordered) {
    }

    /** Which particles have one of several meshes. */
    public enum Pick {
        ALL,
        /** Those with its index or, if nothing sets that, with the luck for it. */
        SHARE,
        /** Those that take up as much of the picture as it is for. */
        SIZE
    }

    private OutputGlsl() {
    }

    public static Kind kind(CompiledVFX.Output output) {
        return switch (output.shape()) {
            // a point of a surface has the record a tile would have
            case QUAD, SURFACE -> Kind.TILE;
            case MESH -> Kind.TILE_MODEL;
            case RIBBON -> Kind.TRAIL;
            case LIGHT, SMOKE, LIQUID, FEED, HAZE -> throw new IllegalArgumentException("They have no instances");
        };
    }

    public static int instanceWords(CompiledVFX.Output output) {
        return switch (output.shape()) {
            case QUAD -> QUAD_WORDS;
            case MESH -> MESH_WORDS;
            case RIBBON -> RibbonGlsl.segmentWords(Objects.requireNonNull(output.ribbon()));
            case SURFACE -> SurfaceGlsl.INSTANCE_WORDS;
            case LIQUID -> DropGlsl.WORDS;
            case LIGHT, SMOKE, FEED, HAZE -> 0;
        };
    }

    /** Texels of a record. A shader for tiles is told, one for ribbons takes all there can be for granted. */
    public static int recordTexels(CompiledVFX.Output output, long channels) {
        return output.shape() == CompiledVFX.Shape.RIBBON ? PhotonGpuChannels.declaredSlotCount(Kind.TRAIL)
                : PhotonGpuChannels.usedSlotCount(kind(output), channels);
    }

    /** Complete but for its {@code #moj_import} lines. */
    public static String program(CompiledVFX.Output output, Variant variant) {
        var glsl = output.kernel().glsl();
        return switch (output.shape()) {
            case LIGHT, HAZE -> glsl.replace(DECLARATIONS, LightGlsl.declarations(Objects.requireNonNull(output.light())))
                    .replace(EXPANSION, LightGlsl.expansion());
            case SMOKE, FEED -> glsl.replace(DECLARATIONS, SmokeGlsl.declarations()).replace(EXPANSION, SmokeGlsl.expansion());
            case LIQUID -> glsl.replace(DECLARATIONS, DropGlsl.declarations()).replace(EXPANSION, DropGlsl.expansion(output));
            case RIBBON -> glsl.replace(DECLARATIONS, RibbonGlsl.pointDeclarations(Objects.requireNonNull(output.ribbon())))
                    .replace(EXPANSION, RibbonGlsl.point(output.ribbon(), light(output), variant.custom));
            case QUAD, MESH -> glsl.replace(DECLARATIONS, declarations(variant) + (output.pieces() ? PieceGlsl.BUFFER : "")).replace(EXPANSION, expansion(output, variant));
            case SURFACE -> glsl.replace(DECLARATIONS, declarations(variant) + SurfaceGlsl.DECLARATIONS).replace(EXPANSION, expansion(output, variant));
        };
    }

    static String prologue(String loads) {
        return """
                    uint pv_n = gl_GlobalInvocationID.x;
                    if (pv_n == 0u) pv_drawArguments[1] = PV_COUNT;
                    if (pv_n >= PV_COUNT) return;
                    uint pv_slot = PV_SLOT(pv_n);
                    uint pv_at = pv_slot * PV_STRIDE;
                """ + loads + """
                    pv_dt = pv_stepTime;
                    pv_object = pv_localToWorld;
                    pv_seed = pv_hash(uint(p_particleId) ^ pv_hash(PV_SEED));
                """;
    }

    private static String declarations(Variant variant) {
        var sb = new StringBuilder("""
                layout(std430, binding = 3) writeonly buffer PV_Instances { uint pv_instances[]; };
                layout(std430, binding = 4) buffer PV_DrawArguments { uint pv_drawArguments[]; };
                """);
        if (variant.channels != 0) {
            sb.append("layout(std430, binding = 5) writeonly buffer PV_Records { vec4 pv_records[]; };\n");
        }
        if (variant.custom) {
            sb.append("layout(std430, binding = 6) writeonly buffer PV_CustomRecords { vec4 pv_customRecords[]; };\n");
        }
        if (variant.ordered) {
            sb.append(ORDER_BUFFER).append("""
                    #define PV_COUNT pv_visible
                    #define PV_SLOT(n) pv_order[n].y
                    """);
        } else {
            sb.append("""
                    #define PV_COUNT pv_alive
                    #define PV_SLOT(n) pv_lists[PV_CAPACITY * (1u + pv_list) + (n)]
                    """);
        }
        return sb.append("""
                // u0, v0, u1, v1
                vec4 pv_frame(float index, vec2 cells) {
                    float i = mod(floor(index), cells.x * cells.y);
                    vec2 at = vec2(mod(i, cells.x), floor(i / cells.x));
                    return vec4(at, at + 1.0) / cells.xyxy;
                }
                """).toString();
    }

    private static final String ORDER_BUFFER = """
            layout(std430, binding = 7) buffer PV_Order {
                uint pv_visible;
                uint pv_orderUnused0;
                uint pv_orderUnused1;
                uint pv_orderUnused2;
                uvec2 pv_order[];
            };
            """;
    /** Bytes before the first pair of the order buffer. */
    public static final int ORDER_HEADER = 16;

    private static String expansion(CompiledVFX.Output output, Variant variant) {
        boolean mesh = output.shape() == CompiledVFX.Shape.MESH;
        var written = output.written();
        var sb = new StringBuilder("""
                    vec3 pv_center = (pv_toCamera * vec4(p_position, 1.0)).xyz;
                    vec3 pv_origin = pv_center;
                    vec3 pv_extent = p_alive ? p_size * p_scale : vec3(0.0);
                """);
        String turn = written.contains(ORIENTATION) ? "pv_multiply(pv_spaceRotation, pv_unitTurn(p_orientation))"
                : mesh ? "pv_spaceRotation" : "pv_cameraRotation";
        String angle = written.contains(ANGLE) ? "pv_multiply(%s, pv_euler(p_angle))" : "%s";
        sb.append("    vec4 pv_rotation = ").append(angle.formatted(turn)).append(";\n");
        // what a material is told: a particle's own turn, which for one that merely faces the camera is not the camera's
        sb.append("    vec4 pv_ownRotation = ")
                .append(mesh || written.contains(ORIENTATION) ? "pv_rotation" : angle.formatted("pv_spaceRotation")).append(";\n");
        if (mesh) {
            sb.append("    pv_center += pv_rotate(pv_rotation, (pv_modelPivot - p_pivot) * pv_extent * pv_spaceScale);\n");
        } else if (written.contains(PIVOT)) {
            sb.append("    pv_center -= pv_rotate(pv_rotation, p_pivot * pv_extent) * pv_spaceScale;\n");
        }
        sb.append("    int pv_light = ").append(light(output)).append(";\n");
        if (!mesh || (variant.channels & UV_CHANNELS) != 0) {
            sb.append("    vec2 pv_cells = vec2(pv_columns, pv_rows);\n    vec4 pv_uv = pv_frame(p_texIndex, pv_cells);\n");
        }

        if (output.surface() != null) {
            sb.append("    if (pv_n == 0u) pv_drawArguments[1] = ").append(SurfaceGlsl.quads(output.surface())).append("u;\n    pv_n = pv_slot;\n")
                    .append(SurfaceGlsl.expansion(output.surface()));
            appendRecords(sb, output, variant);
            return sb.toString();
        }

        var words = new Words("pv_instances", mesh ? MESH_WORDS : QUAD_WORDS);
        words.vector("pv_center", 3);
        if (mesh) {
            words.vector("(pv_extent * pv_spaceScale)", 3);
        } else {
            words.vector("(pv_extent.xy * 0.5)", 2);
            words.vector("pv_spaceScale", 3);
        }
        words.vector("pv_rotation", 4);
        words.vector("p_color", 4);
        // v runs down a texture and up a quad
        if (!mesh) words.vector("(pv_wholeSheet == 1 ? vec4(0.0, 1.0, 1.0, 0.0) : pv_uv.xwzy)", 4);
        words.word(output.pieces() ? "PV_MARKED(uint(pv_light))" : "uint(pv_light)");
        if (output.pieces()) sb.append(PieceGlsl.draw(written.contains(MESH_INDEX)));
        sb.append(words);

        appendRecords(sb, output, variant);
        return sb.toString();
    }

    private static void appendRecords(StringBuilder sb, CompiledVFX.Output output, Variant variant) {
        if (variant.channels != 0) appendRecords(sb, output, variant.channels);
        for (int i = 0; variant.custom && i < 4; i++) {
            sb.append("    pv_customRecords[pv_n * 4u + ").append(i).append("u] = p_customData").append(i).append(";\n");
        }
    }

    /** Not drawn: a kernel that finds out how far the particles reach, blocks of the output included. */
    public static String boundsProgram(CompiledVFX.Output output) {
        return output.kernel().glsl().replace(DECLARATIONS, """
                layout(std430, binding = 4) buffer PV_Bounds {
                    uint pv_drawArguments[2];
                    float pv_boundsReach;
                    uint pv_boundsUnused;
                    int pv_low[3];
                    int pv_high[3];
                };
                #define PV_COUNT pv_alive
                #define PV_SLOT(n) pv_lists[PV_CAPACITY * (1u + pv_list) + (n)]
                // whole numbers in the order of the floats, and back
                int pv_ordered(float f) {
                    int bits = floatBitsToInt(f);
                    return bits ^ ((bits >> 31) & 0x7FFFFFFF);
                }
                """ + (output.ribbon() == null ? "" : RibbonGlsl.sectionDeclarations(output.ribbon())) + (output.liquid() == null ? "" : DropGlsl.VARIABLES))
                .replace(EXPANSION, """
                    vec3 pv_extent = abs(p_size * p_scale);
                    float pv_radius = max(pv_extent.x, max(pv_extent.y, pv_extent.z)) * (pv_boundsReach + length(p_pivot));
                    // also leaves out what is not a number
                    if (p_alive && pv_radius < 1e6 && all(lessThan(abs(p_position), vec3(1e6)))) {
                        for (int i = 0; i < 3; i++) {
                            int low = pv_ordered(p_position[i] - pv_radius);
                            int high = pv_ordered(p_position[i] + pv_radius);
                            if (low < pv_low[i]) atomicMin(pv_low[i], low);
                            if (high > pv_high[i]) atomicMax(pv_high[i], high);
                        }
                    }
                """);
    }

    /** One of a kernel's whole numbers in the order of the floats. */
    public static float unordered(int bits) {
        return Float.intBitsToFloat(bits ^ ((bits >> 31) & 0x7FFFFFFF));
    }

    static String light(CompiledVFX.Output output) {
        return switch (output.lighting()) {
            case OutputContext.LIGHT_OBJECT -> "pv_objectLight";
            case OutputContext.LIGHT_PARTICLE -> "pv_packLight(p_light)";
            case OutputContext.LIGHT_WORLD -> "pv_packLight(pd_lightAt(PV_WORLD_POSITION, vec2(pv_objectLight & 0xFFFF, pv_objectLight >> 16) / 16.0))";
            default -> "0xF000F0";
        };
    }

    private static final long UV_CHANNELS = mask("uv_frame", "uv_frame_next");

    private static long mask(String... names) {
        long mask = 0;
        for (var name : names) {
            mask |= PhotonGpuChannels.byId("addition_gpu_data." + name).bit();
        }
        return mask;
    }

    /** Photon's own clock counts ticks where a graph counts seconds. */
    private static final Map<String, String> CHANNELS = Map.ofEntries(
            Map.entry("random", "pv_random(0u)"),
            Map.entry("t", "clamp(p_age / max(p_lifetime, 1e-6), 0.0, 1.0)"),
            Map.entry("age", "floor(p_age * " + TICKS + ".0)"),
            Map.entry("lifetime", "p_lifetime * " + TICKS + ".0"),
            Map.entry("position", "(pv_origin + pv_cameraPosition - pv_objectPosition)"),
            Map.entry("velocity", "p_velocity / " + TICKS + ".0"),
            Map.entry("isCollided", "(p_collisions > 0 ? 1.0 : 0.0)"),
            Map.entry("emitter_t", "pv_objectT"),
            Map.entry("emitter_age", "pv_objectAge"),
            Map.entry("emitter_position", "pv_objectPosition"),
            Map.entry("emitter_velocity", "pv_objectVelocity / " + TICKS + ".0"),
            Map.entry("uv_blend", "fract(p_texIndex)"),
            Map.entry("uv_frame", "pv_uv"),
            Map.entry("uv_frame_next", "pv_frame(p_texIndex + 1.0, pv_cells)"),
            Map.entry("world_position", "(pv_origin + pv_cameraPosition)"),
            Map.entry("size", "(pv_extent * PV_SIZE_UNIT * pv_spaceScale)"),
            Map.entry("rotation", "pv_ownRotation"),
            Map.entry("emitter_rotation", "pv_objectRotation"),
            Map.entry("camera_relative_position", "pv_origin"));

    private static void appendRecords(StringBuilder sb, CompiledVFX.Output output, long channels) {
        var kind = kind(output);
        int texels = recordTexels(output, channels);
        for (int slot : PhotonGpuChannels.activeSlots(kind, channels)) {
            sb.append("    vec4 pv_r").append(slot).append(" = vec4(0.0);\n");
        }
        for (var channel : PhotonGpuChannels.CHANNELS) {
            if ((channels & channel.bit() & PhotonGpuChannels.supportedMask(kind)) == 0) continue;
            var value = CHANNELS.get(channel.id().substring(channel.id().lastIndexOf('.') + 1));
            if (value == null) continue;
            var at = PhotonGpuChannels.slotOf(kind, channel);
            // a quad's size is told as half its edges, a mesh's as its scale
            value = value.replace("PV_SIZE_UNIT", output.shape() == CompiledVFX.Shape.MESH ? "1.0" : "0.5");
            sb.append("    pv_r").append(at.slot()).append('.')
                    .append("xyzw", at.component(), at.component() + channel.floats()).append(" = ").append(value)
                    .append(";\n");
        }
        for (int slot : PhotonGpuChannels.activeSlots(kind, channels)) {
            sb.append("    pv_records[pv_n * ").append(texels).append("u + ").append(slot).append("u] = pv_r")
                    .append(slot).append(";\n");
        }
    }

    static final class Words {
        private final StringBuilder code = new StringBuilder();
        private final String buffer;
        private final int stride;
        private int next;

        Words(String buffer, int stride) {
            this.buffer = buffer;
            this.stride = stride;
        }

        void vector(String value, int size) {
            for (int i = 0; i < size; i++) {
                word("floatBitsToUint(" + value + "." + "xyzw".charAt(i) + ")");
            }
        }

        void word(String value) {
            code.append("    ").append(buffer).append("[pv_n * ").append(stride).append("u + ").append(next++)
                    .append("u] = ").append(value).append(";\n");
        }

        @Override
        public String toString() {
            if (next != stride) throw new IllegalStateException("Wrote " + next + " words of " + stride);
            return code.toString();
        }
    }

    /**
     * The kernel that lists the particles an output draws, ahead of sorting them: a key that is smaller for what
     * comes first, and the particle's slot.
     *
     * @param sort  one of {@link OutputContext}'s orders, resolved: never {@link OutputContext#SORT_AUTO}
     * @param own   the output, when its blocks have a say in where the particles are; others share one kernel
     * @param pick  which of the particles are wanted
     */
    public static String orderProgram(CompiledVFX.ParticleSystem system, @Nullable CompiledVFX.Output own, String sort, boolean culls, Pick pick) {
        if (own != null) {
            return own.kernel().glsl().replace(DECLARATIONS, """
                    layout(std430, binding = 7) buffer PV_Order {
                        uint pv_visible;
                        uint pv_drawArguments[3];
                        uvec2 pv_order[];
                    };
                    #define PV_COUNT pv_alive
                    #define PV_SLOT(n) pv_lists[PV_CAPACITY * (1u + pv_list) + (n)]
                    """).replace(EXPANSION, "    if (!p_alive) return;\n" + inOrder(system, sort, culls, pick));
        }
        var layout = system.layout();
        var sb = new StringBuilder("#version 430\nlayout(local_size_x = ").append(KernelInterface.GROUP_SIZE)
                .append(") in;\n").append("#moj_import <" + KernelInterface.COMMON + ">\n")
                .append(KernelInterface.capacity(system.capacity()))
                .append(KernelInterface.STATE_DECLARATION).append(KernelInterface.PARTICLE_BUFFERS)
                .append(KernelInterface.VIEW.declare("PV_View", KernelInterface.VIEW_BINDING)).append(ORDER_BUFFER);
        sb.append("""
                void main() {
                    uint pv_n = gl_GlobalInvocationID.x;
                    if (pv_n >= pv_alive) return;
                    uint pv_slot = pv_lists[PV_CAPACITY * (1u + pv_list) + pv_n];
                """).append("    uint pv_at = ").append(layout.address("pv_slot")).append(";\n");
        for (var attribute : List.of(POSITION, AGE, SIZE, SCALE, PIVOT, PARTICLE_ID, MESH_INDEX)) {
            sb.append("    ").append(attribute.type().glsl()).append(' ').append(attribute.variable()).append(" = ")
                    .append(layout.has(attribute) ? layout.load("pv_attributes", "pv_at", attribute) : attribute.initial())
                    .append(";\n");
        }
        return sb.append(inOrder(system, sort, culls, pick)).append("}\n").toString();
    }

    private static String inOrder(CompiledVFX.ParticleSystem system, String sort, boolean culls, Pick pick) {
        var sb = new StringBuilder();
        if (pick == Pick.SHARE) {
            // what % does below zero is up to the driver
            sb.append(system.layout().has(MESH_INDEX) ? """
                        int pv_wanted = p_meshIndex >= 0 ? p_meshIndex % pv_meshes : pv_meshes - 1 - (-1 - p_meshIndex) % pv_meshes;
                        if (pv_wanted != pv_mesh) return;
                    """ : """
                        float pv_luck = pv_unit(pv_hash(uint(p_particleId) ^ pv_hash(uint(pv_meshSeed))));
                        if (pv_luck < pv_meshFrom || pv_luck >= pv_meshTo) return;
                    """);
        }
        sb.append("""
                    vec3 pv_center = (pv_toCamera * vec4(p_position, 1.0)).xyz;
                    float pv_away = length(pv_center);
                    float pv_differs = 1.0 + pv_spread * (pv_unit(pv_hash(uint(p_particleId) ^ 0x5D1CEu)) - 0.5);
                    if (pv_away * pv_differs < pv_nearest || pv_away * pv_differs >= pv_farthest) return;
                    vec3 pv_reach = abs(p_size * p_scale * pv_spaceScale);
                    mat4 pv_rows = transpose(pv_clip);
                """);
        if (pick == Pick.SIZE) {
            // where there is no perspective, the distance makes no difference
            sb.append("""
                        float pv_height = pv_firstReach * max(pv_reach.x, max(pv_reach.y, pv_reach.z)) * length(pv_rows[1].xyz)
                                / max(pv_rows[3].w + length(pv_rows[3].xyz) * pv_away, 1e-6);
                        if (pv_height < pv_meshFrom * pv_differs || pv_height >= pv_meshTo * pv_differs) return;
                    """);
        }
        if (culls) {
            sb.append("""
                        float pv_radius = pv_modelReach * max(pv_reach.x, max(pv_reach.y, pv_reach.z))
                                + length((pv_modelPivot - p_pivot) * pv_reach);
                        vec4 pv_at4 = vec4(pv_center, 1.0);
                        for (int side = 0; side < 5; side++) {
                            vec4 plane = side == 4 ? pv_rows[3] + pv_rows[2]
                                    : pv_rows[3] + ((side & 1) == 0 ? pv_rows[side >> 1] : -pv_rows[side >> 1]);
                            if (dot(plane, pv_at4) < -pv_radius * length(plane.xyz)) return;
                        }
                    """);
        }
        // the bits of positive floats order like the floats do
        String key = switch (sort) {
            case OutputContext.SORT_FAR_FIRST -> "~floatBitsToUint(dot(pv_center, pv_center))";
            case OutputContext.SORT_NEAR_FIRST -> "floatBitsToUint(dot(pv_center, pv_center))";
            case OutputContext.SORT_OLD_FIRST -> "~floatBitsToUint(max(p_age, 0.0))";
            case OutputContext.SORT_YOUNG_FIRST -> "floatBitsToUint(max(p_age, 0.0))";
            default -> "0u";
        };
        return sb.append("    pv_order[atomicAdd(pv_visible, 1u)] = uvec2(").append(key).append(", pv_slot);\n").toString();
    }
}
