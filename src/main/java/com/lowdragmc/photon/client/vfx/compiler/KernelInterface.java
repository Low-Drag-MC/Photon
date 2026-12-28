package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;

/**
 * What the kernels of a particle system and the code that runs them agree on: bindings, buffers, uniform blocks and
 * the GLSL that declares them. Names of the system's own start {@code pv_}, attributes {@code p_}.
 *
 * <h3>A step</h3>
 * <ol>
 *   <li><b>spawn</b>, one invocation: counts births, takes their slots off the dead list, flips the alive list and
 *   sizes the next two dispatches.</li>
 *   <li><b>initialize</b>, one per birth: fills in the slot and appends it to the list the update reads.</li>
 *   <li><b>update</b>, one per entry of that list, and then any further stages the same way: the last of them writes
 *   survivors to the other list and the dead to theirs.</li>
 * </ol>
 * A particle never moves between slots; the lists hold indices.
 */
public final class KernelInterface {
    public static final int GROUP_SIZE = 64;

    // storage buffers
    public static final int ATTRIBUTES = 0;
    /** {@code capacity} dead slots, then twice as many alive ones. */
    public static final int LISTS = 1;
    public static final int STATE = 2;
    public static final int INSTANCES = 3;
    public static final int DRAW_ARGUMENTS = 4;
    public static final int RECORDS = 5;
    public static final int CUSTOM_RECORDS = 6;
    public static final int ORDER = 7;
    /** Where this system's triggered births wait. */
    public static final int QUEUE = 8;
    public static final int FIRST_DATA_STORAGE = 9;

    // uniform blocks
    public static final int VARIABLES_BINDING = 0;
    public static final int ENVIRONMENT_BINDING = 1;
    public static final int STEP_BINDING = 2;
    public static final int VIEW_BINDING = 3;
    public static final int FIRST_DATA_UNIFORM = 4;

    // the state buffer, in bytes
    public static final int INIT_GROUPS = 0;
    public static final int UPDATE_GROUPS = 16;
    public static final int ALIVE = 32;
    public static final int DEAD = 36;
    /** Which of the two alive lists is the current one. */
    public static final int LIST = 40;
    public static final int FINISHED = 64;
    public static final int STEPS = 68;
    /** One more than the id of the last particle born. */
    public static final int NEXT_ID = 44;
    public static final int STATE_HEADER = 80;
    /** The slot the fraction of a birth left over from the last step is in; spawners' own follow. */
    static final int BIRTH_SLOT = 0;

    /** One step of one system. Positions called world count from {@code pv_worldOrigin}, near the effect. */
    public static final Std140Layout STEP = new Std140Layout()
            .add("pv_localToWorld", GlslType.MAT4)
            .add("pv_previousLocalToWorld", GlslType.MAT4)
            .add("pv_worldToLocal", GlslType.MAT4)
            .add("pv_worldOrigin", GlslType.VEC3)
            .add("pv_stepTime", GlslType.FLOAT)
            // what a stored world position is off by since that origin last moved
            .add("pv_shift", GlslType.VEC3)
            .add("pv_time", GlslType.FLOAT)
            .add("pv_objectVelocity", GlslType.VEC3)
            .add("pv_systemSeed", GlslType.INT)
            .add("pv_stepIndex", GlslType.INT)
            .add("pv_spawning", GlslType.INT);

    /** One output seen from one camera. Everything is in world axes from the camera on unless it says otherwise. */
    public static final Std140Layout VIEW = new Std140Layout()
            .add("pv_toCamera", GlslType.MAT4)
            .add("pv_clip", GlslType.MAT4)
            .add("pv_cameraRotation", GlslType.VEC4)
            .add("pv_spaceRotation", GlslType.VEC4)
            .add("pv_spaceScale", GlslType.VEC3)
            .add("pv_objectLight", GlslType.INT)
            .add("pv_cameraPosition", GlslType.VEC3)
            .add("pv_objectT", GlslType.FLOAT)
            .add("pv_modelPivot", GlslType.VEC3)
            .add("pv_objectAge", GlslType.FLOAT)
            .add("pv_objectPosition", GlslType.VEC3)
            .add("pv_flags", GlslType.INT)
            .add("pv_objectRotation", GlslType.VEC4);

    /** What {@link #MATH} and all generated code calls. */
    static final String COMMON = "photon:vfx/common.glsl";

    static final String MATH = """
            uint pv_seed = 0u;
            float pv_dt = 0.0;
            mat4 pv_object = mat4(1.0);
            bool pv_newborn = false;
            float pv_random(uint salt) {
                return pv_unit(pv_hash(pv_seed ^ salt));
            }
            """;

    /** Block and sky light, 0..15, the way Minecraft's shaders take it. */
    static final String PACK_LIGHT = """
            int pv_packLight(vec2 light) {
                ivec2 l = ivec2(clamp(light, 0.0, 15.0) * 16.0);
                return l.y << 16 | l.x;
            }
            """;

    static final String STATE_DECLARATION = """
            layout(std430, binding = 2) buffer PV_State {
                uvec4 pv_initGroups;
                uvec4 pv_updateGroups;
                uint pv_alive;
                uint pv_dead;
                uint pv_list;
                uint pv_nextId;
                uint pv_firstId;
                uint pv_bursts;
                float pv_birthPhase;
                float pv_birthSpacing;
                uint pv_finished;
                uint pv_steps;
                // births that no trigger asked for: the first ones
                uint pv_spawned;
                uint pv_unused0;
                float pv_slots[];
            };
            """;

    static final String PARTICLE_BUFFERS = """
            layout(std430, binding = 0) buffer PV_Attributes { uint pv_attributes[]; };
            layout(std430, binding = 1) buffer PV_Lists { uint pv_lists[]; };
            """;

    static final String SPAWNER = """
            float pv_births = 0.0;
            float pv_burstCount = 0.0;
            bool pv_allDone = true;
            float pv_t0, pv_t1, pv_delay, pv_duration, pv_cycle, pv_lastMoment;
            int pv_loops;
            bool pv_endless;
            // the loop the middle of this step is in, and how far into the part of it the spawner is on for that is
            int pv_loop() {
                return pv_duration < 0.0 ? 0 : int(floor(0.5 * (pv_t0 + pv_t1) / pv_cycle));
            }
            float pv_loopTime() {
                return 0.5 * (pv_t0 + pv_t1) - float(pv_loop()) * (pv_duration < 0.0 ? 0.0 : pv_cycle) - pv_delay;
            }
            // seconds of this step the spawner is on for
            float pv_active() {
                if (pv_duration < 0.0) return max(0.0, pv_t1 - max(pv_t0, pv_delay));
                float total = 0.0;
                float loop = floor(pv_t0 / pv_cycle);
                for (int i = 0; i < 2; i++, loop += 1.0) {
                    if (pv_loops > 0 && loop >= float(pv_loops)) break;
                    float on = loop * pv_cycle + pv_delay;
                    total += max(0.0, min(pv_t1, on + pv_duration) - max(pv_t0, on));
                }
                return total;
            }
            // how often this step passes the moment that far into a loop
            float pv_passes(float moment) {
                pv_lastMoment = max(pv_lastMoment, moment);
                if (pv_duration < 0.0) return pv_delay + moment >= pv_t0 && pv_delay + moment < pv_t1 ? 1.0 : 0.0;
                if (moment > pv_duration) return 0.0;
                float count = 0.0;
                float loop = floor(pv_t0 / pv_cycle);
                for (int i = 0; i < 2; i++, loop += 1.0) {
                    if (pv_loops > 0 && loop >= float(pv_loops)) break;
                    float at = loop * pv_cycle + pv_delay + moment;
                    if (at >= pv_t0 && at < pv_t1) count += 1.0;
                }
                return count;
            }
            // how often it passes one of the moments a period apart, from the first on
            float pv_until(float t, float first, float period) {
                return max(0.0, ceil((t - first) / period));
            }
            float pv_repeats(float first, float period) {
                if (pv_duration < 0.0) {
                    pv_endless = true;
                    return pv_until(pv_t1 - pv_delay, first, period) - pv_until(pv_t0 - pv_delay, first, period);
                }
                float count = 0.0;
                float loop = floor(pv_t0 / pv_cycle);
                for (int i = 0; i < 2; i++, loop += 1.0) {
                    if (pv_loops > 0 && loop >= float(pv_loops)) break;
                    float on = loop * pv_cycle + pv_delay;
                    count += pv_until(min(pv_t1 - on, pv_duration), first, period) - pv_until(min(pv_t0 - on, pv_duration), first, period);
                }
                return count;
            }
            bool pv_done() {
                if (pv_duration < 0.0) return !pv_endless && pv_t1 > pv_delay + pv_lastMoment;
                return pv_loops > 0 && pv_t1 >= float(pv_loops) * pv_cycle;
            }
            """;

    private KernelInterface() {
    }

    static String capacity(int capacity) {
        return "const uint PV_CAPACITY = " + capacity + "u;\n";
    }

    /** The systems of an effect share its seed, but not their random numbers. */
    static String systemSeed(int system) {
        return "#define PV_SEED (uint(pv_systemSeed) ^ " + Integer.toUnsignedString(system * 0x9E3779B9) + "u)\n";
    }
}
