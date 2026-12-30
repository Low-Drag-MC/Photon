package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;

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
    /** Of outputs that draw pieces, which have no queue. */
    public static final int PIECES = 8;
    public static final int FIRST_DATA_STORAGE = 9;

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
    public static final int NEXT_ID = 44;
    public static final int LIMIT = 76;
    /** From when on a trigger can bring something again, in seconds of the effect: until then a system without particles can rest. */
    public static final int WAKE = 80;
    /** Seconds it was left out for, which its spawners have yet to go through. */
    public static final int RESTED = 84;
    public static final int STATE_HEADER = 88;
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
            .add("pv_spawning", GlslType.INT)
            // the share of its births the effect gets, less than one when it is far away
            .add("pv_detail", GlslType.FLOAT)
            // which iteration of how many, for a stage that asks
            .add("pv_iteration", GlslType.INT)
            .add("pv_iterations", GlslType.INT)
            // seconds since the effect was told to stop, 0 before that
            .add("pv_stopped", GlslType.FLOAT);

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
            // the farthest a vertex of it is from its middle
            .add("pv_modelReach", GlslType.FLOAT)
            .add("pv_objectRotation", GlslType.VEC4)
            // of particles, from the camera
            .add("pv_nearest", GlslType.FLOAT)
            .add("pv_farthest", GlslType.FLOAT)
            // how much, as a share of it, the distance differs between particles
            .add("pv_spread", GlslType.FLOAT)
            // which of several meshes, and which particles have it: see MeshShare
            .add("pv_meshes", GlslType.INT)
            .add("pv_mesh", GlslType.INT)
            .add("pv_meshFrom", GlslType.FLOAT)
            .add("pv_meshTo", GlslType.FLOAT)
            .add("pv_meshSeed", GlslType.INT)
            // what the size of a particle is told by, whichever of the meshes it has
            .add("pv_firstReach", GlslType.FLOAT)
            // columns and rows of the sheet of pictures, and whether it is the material that cuts it
            .add("pv_columns", GlslType.INT)
            .add("pv_rows", GlslType.INT)
            .add("pv_wholeSheet", GlslType.INT);

    static final String COMMON = "photon:vfx/common.glsl";

    static final String MATH = """
            uint pv_seed = 0u;
            float pv_dt = 0.0;
            mat4 pv_object = mat4(1.0);
            bool pv_newborn = false;
            float pv_random(uint salt) {
                return pv_unit(pv_hash(pv_seed ^ salt));
            }
            float pv_randomOf(uint key, uint salt) {
                return pv_unit(pv_hash(key ^ salt));
            }
            // counts up that often a second, for each key at moments of its own
            uint pv_ticks(uint key, float rate) {
                return uint(int(floor(pv_time * rate + pv_randomOf(key, 0x71C4u))));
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
                // 0 for as many as there is room for, otherwise one more than may be alive
                uint pv_limit;
                float pv_wake;
                float pv_rested;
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
            // the step begins and ends that far into the loop it begins in
            float pv_t0, pv_t1, pv_delay, pv_duration, pv_cycle, pv_lastMoment;
            float pv_loopsBefore, pv_loopsLeft;
            // One that never ends counts its seconds from pv_past on, so that they do not run out of digits.
            const float PV_LONG = 1024.0;
            float pv_past = 0.0;
            int pv_loops;
            bool pv_endless;
            // the loop the middle of this step is in, and how far into the part of it the spawner is on for that is
            float pv_loopHere() {
                return pv_duration < 0.0 ? 0.0 : floor(0.5 * (pv_t0 + pv_t1) / pv_cycle);
            }
            int pv_loop() {
                return int(pv_loopsBefore + pv_loopHere());
            }
            float pv_loopTime() {
                return pv_past + 0.5 * (pv_t0 + pv_t1) - (pv_duration < 0.0 ? 0.0 : pv_loopHere() * pv_cycle) - pv_delay;
            }
            // the loops that are over by then, and how long the spawner has been on for in the one after them
            vec2 pv_loopsUntil(float t) {
                t = min(t, pv_loopsLeft * pv_cycle);
                float over = floor(t / pv_cycle);
                return vec2(over, clamp(t - over * pv_cycle - pv_delay, 0.0, pv_duration));
            }
            // seconds of this step the spawner is on for
            float pv_active() {
                if (pv_duration < 0.0) return clamp(pv_past + pv_t1 - pv_delay, 0.0, pv_stepTime);
                vec2 on = pv_loopsUntil(pv_t1) - pv_loopsUntil(pv_t0);
                return max(0.0, on.x * pv_duration + on.y);
            }
            // how often something that starts then and comes back every period has come by t
            float pv_until(float t, float first, float period) {
                return max(0.0, ceil((t - first) / period));
            }
            // how often this step passes the moment that far into a loop
            float pv_passes(float moment) {
                pv_lastMoment = max(pv_lastMoment, moment);
                float at = pv_delay + moment;
                if (pv_duration < 0.0) return at - pv_past >= pv_t0 && at - pv_past < pv_t1 ? 1.0 : 0.0;
                if (moment > pv_duration) return 0.0;
                return min(pv_until(pv_t1, at, pv_cycle), pv_loopsLeft) - min(pv_until(pv_t0, at, pv_cycle), pv_loopsLeft);
            }
            // how often it passes one of the moments a period apart, from the first on
            float pv_repeats(float first, float period) {
                if (pv_duration < 0.0) {
                    pv_endless = true;
                    float at = pv_past - pv_delay;
                    if (at > first) at = first + mod(at - first, period);
                    return pv_until(at + pv_t1, first, period) - pv_until(at + pv_t0, first, period);
                }
                vec2 before = pv_loopsUntil(pv_t0);
                vec2 after = pv_loopsUntil(pv_t1);
                return (after.x - before.x) * pv_until(pv_duration, first, period)
                        + pv_until(after.y, first, period) - pv_until(before.y, first, period);
            }
            bool pv_done() {
                if (pv_duration < 0.0) return !pv_endless && pv_past + pv_t1 > pv_delay + pv_lastMoment;
                return pv_loops >= 0 && floor(pv_t1 / pv_cycle) >= pv_loopsLeft;
            }

            // Seconds from the end of this step on in which nothing is born; rather too few than too many.
            const float PV_NEVER = 1e30;
            float pv_wait = PV_NEVER;
            void pv_waits(float seconds) {
                pv_wait = min(pv_wait, seconds > 0.0 ? seconds : 0.0);
            }
            float pv_intoLoop() {
                return pv_t1 - floor(pv_t1 / pv_cycle) * pv_cycle;
            }
            float pv_untilNextLoop() {
                return floor(pv_t1 / pv_cycle) + 1.0 < pv_loopsLeft ? pv_cycle - pv_intoLoop() + pv_delay : PV_NEVER;
            }
            float pv_untilOn() {
                if (pv_duration < 0.0) return pv_delay - pv_past - pv_t1;
                if (floor(pv_t1 / pv_cycle) >= pv_loopsLeft) return PV_NEVER;
                float into = pv_intoLoop();
                return into < pv_delay + pv_duration + 1e-3 ? pv_delay - into : pv_untilNextLoop();
            }
            // for what comes at that moment of each loop
            float pv_untilMoment(float moment) {
                float at = pv_delay + moment;
                if (pv_duration < 0.0) return at - pv_past > pv_t1 - 1e-2 ? at - pv_past - pv_t1 : PV_NEVER;
                if (moment > pv_duration || floor(pv_t1 / pv_cycle) >= pv_loopsLeft) return moment > pv_duration ? PV_NEVER : pv_untilOn();
                float into = pv_intoLoop();
                return at > into - 1e-2 ? at - into : pv_untilNextLoop();
            }
            float pv_untilRepeat(float first, float period) {
                float into;
                if (pv_duration < 0.0) {
                    into = pv_past - pv_delay;
                    if (into > first) into = first + mod(into - first, period);
                    into += pv_t1;
                } else {
                    if (floor(pv_t1 / pv_cycle) >= pv_loopsLeft) return PV_NEVER;
                    into = pv_intoLoop() - pv_delay;
                }
                float next = first + max(0.0, ceil((into - 1e-2 - first) / period)) * period;
                return pv_duration < 0.0 || next <= pv_duration ? next - into : pv_untilNextLoop();
            }
            """;

    private KernelInterface() {
    }

    /** Between the space of a local system and the world's axes. */
    static String transformed(boolean toWorld, String value, Meaning meaning) {
        var matrix = toWorld ? "pv_object" : "pv_worldToLocal";
        return switch (meaning) {
            case PLAIN -> value;
            case POSITION -> "(" + matrix + " * vec4(" + value + ", 1.0)).xyz";
            case DIRECTION -> "(mat3(" + matrix + ") * " + value + ")";
            case ROTATION -> "pv_multiply(" + (toWorld ? "pv_turnOf(pv_object)" : "pv_conjugate(pv_turnOf(pv_localToWorld))") + ", " + value + ")";
        };
    }

    static String capacity(int capacity) {
        return "const uint PV_CAPACITY = " + capacity + "u;\n";
    }

    /** The systems of an effect share its seed, but not their random numbers. */
    static String systemSeed(int system) {
        return "#define PV_SEED (uint(pv_systemSeed) ^ " + Integer.toUnsignedString(system * 0x9E3779B9) + "u)\n";
    }

    /** What the random numbers start from that all particles of a strip have in common. */
    static String stripKey(String strip) {
        return "pv_hash(uint(" + strip + ") ^ pv_hash(PV_SEED ^ 0x57121Bu))";
    }
}
