package com.lowdragmc.photon.client.vfx.compiler;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.*;

import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX.Queue;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.grid.GridShape;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** The GLSL around what a system's blocks emit: which particle an invocation works on, and where that is kept. */
final class ParticleKernels {
    /**
     * The high byte of an alive list entry: 0, or for a birth its share of the step from 1 on. {@link #DIED} is for one
     * that died in this step, {@link #DEAD} for one that was never there.
     */
    private static final int SHARES = 252, DIED = 254, DEAD = 255;
    private static final String DIED_ENTRY = "pv_slot | " + Integer.toUnsignedString(DIED << 24) + "u";

    /**
     * One go over the particles.
     *
     * @param first   the first of the step
     * @param ends    the last of its update
     * @param buries  the last of the step
     * @param mourned whether that one has something to do for the dead of the others
     */
    record Round(boolean first, boolean ends, boolean buries, boolean mourned) {
    }

    private final VFXSpace space;
    private final AttributeLayout layout;
    @Nullable
    private final Queue queue;
    /** Whether a slot has to say when its particle is gone, for other systems that remember it. */
    private final boolean followed;
    /** Whether something moved them on before the first of the updates. */
    private final boolean carried;

    /** Null when its particles come and go. */
    @Nullable
    private final GridShape grid;
    /** Null when they stay for good, see {@link #leaving}. */
    @Nullable
    private final String leaving;
    /** How many particles a birth brings, 0 for one that is not a strip. */
    private final int perStrip;

    ParticleKernels(VFXSpace space, @Nullable GridShape grid, int perStrip, AttributeLayout layout, @Nullable Queue queue, boolean followed,
                    boolean carried, @Nullable String leaving) {
        this.grid = grid;
        this.perStrip = perStrip;
        this.space = space;
        this.layout = layout;
        this.queue = queue;
        this.followed = followed;
        this.carried = carried;
        this.leaving = leaving;
    }

    /** From this lifetime on a particle is taken to be there for good. */
    private static final String FOR_GOOD = "1000.0";

    /**
     * Has {@code pv_left} say how much is left of a particle without an end of its own once the effect was told to end:
     * one after the other they go within {@code seconds}, or an effect with any of them would never be over.
     *
     * @param shrinks whether they do so little by little, and not all at once at the end of that time
     */
    static String leaving(float seconds, boolean shrinks, boolean ages, VFXAttribute luck) {
        var most = GridGlsl.number(Math.max(seconds, 1e-3f));
        var stay = ages ? " && !(" + VFXAttributes.LIFETIME.variable() + " - " + VFXAttributes.AGE.variable() + " < " + FOR_GOOD + ")" : "";
        if (!shrinks) return "float pv_left = pv_stopped >= " + most + stay + " ? 0.0 : 1.0;";
        return """
                float pv_left = 1.0;
                if (pv_stopped > 0.0%s) {
                    float pv_goes = 0.4 + 0.6 * pv_unit(pv_hash(uint(%s) ^ 0x9E3779B9u));
                    pv_left = smoothstep(0.0, 1.0, (pv_goes - pv_stopped / %s) / 0.4);
                }""".formatted(stay, luck.variable(), most);
    }

    private String bury() {
        return "pv_lists[atomicAdd(pv_dead, 1u)] = pv_slot;" + (followed ? " pv_attributes[" + layout.address("pv_slot") + " + "
                + layout.offset(VFXAttributes.PARTICLE_ID) + "u] = 0xFFFFFFFFu;" : "");
    }

    String variables(Emission emission) {
        return variables(emission, List.of());
    }

    String variables(Emission emission, Collection<VFXAttribute> also) {
        var attributes = new LinkedHashSet<>(layout.attributes());
        attributes.addAll(emission.read);
        attributes.addAll(emission.written);
        attributes.addAll(also);
        var sb = new StringBuilder("bool p_alive = true;\n");
        for (var attribute : attributes) {
            declare(sb, attribute, attribute.variable());
        }
        for (var attribute : emission.readFromSource) {
            declare(sb, attribute, attribute.variable(QueueGlsl.SOURCE));
        }
        for (var attribute : emission.readAtStart) {
            sb.append(attribute.type().glsl()).append(' ').append(Emission.atStart(attribute)).append(";\n");
        }
        return sb.toString();
    }

    private static void declare(StringBuilder sb, VFXAttribute attribute, String variable) {
        sb.append(attribute.type().glsl()).append(' ').append(variable).append(" = ").append(attribute.initial()).append(";\n");
    }

    static String keepStart(Emission emission) {
        var sb = new StringBuilder();
        for (var attribute : emission.readAtStart) {
            sb.append("    ").append(Emission.atStart(attribute)).append(" = ").append(attribute.variable()).append(";\n");
        }
        return sb.toString();
    }

    String loads() {
        var sb = new StringBuilder();
        for (var attribute : layout.attributes()) {
            sb.append("    ").append(attribute.variable()).append(" = ")
                    .append(layout.load("pv_attributes", "pv_at", attribute)).append(";\n");
        }
        return sb.toString();
    }

    private String stores(@Nullable Collection<VFXAttribute> only) {
        var sb = new StringBuilder();
        for (var attribute : layout.attributes()) {
            if (only != null && !only.contains(attribute)) continue;
            sb.append(QueueGlsl.indented(layout.store("pv_attributes", "pv_at", attribute, attribute.variable())));
        }
        return sb.toString();
    }

    private String at() {
        return "    uint pv_at = " + layout.address("pv_slot") + ";\n";
    }

    private static String seed() {
        return "    pv_seed = pv_hash(uint(" + VFXAttributes.PARTICLE_ID.variable() + ") ^ pv_hash(PV_SEED));\n";
    }

    String spawnPrologue() {
        return """
                    uint pv_before = pv_alive;
                    pv_dt = pv_stepTime;
                    pv_object = pv_localToWorld;
                    pv_seed = pv_hash(PV_SEED ^ pv_hash(uint(pv_stepIndex)));
                """;
    }

    String spawnEpilogue() {
        if (grid != null) return GridGlsl.spawnEpilogue(grid, space);
        return """
                    // written so that what is not a number is none
                    pv_births = pv_spawning != 0 && pv_births > 0.0 ? min(pv_births, float(PV_CAPACITY)) : 0.0;
                    pv_burstCount = pv_spawning != 0 && pv_burstCount > 0.0 ? min(pv_burstCount, float(PV_CAPACITY)) : 0.0;
                    float pv_phase = pv_slots[0];
                    float pv_due = pv_phase + pv_births;
                    uint pv_free = pv_dead;
                    uint pv_room = pv_limit == 0u ? pv_free : min(pv_free, pv_limit - 1u - min(pv_before, pv_limit - 1u));
                """ + (perStrip == 0 ? "" : "    pv_room /= " + perStrip + "u;\n") + """
                    pv_bursts = min(uint(pv_burstCount), pv_room);
                    uint pv_new = pv_bursts + min(uint(pv_due), pv_room - pv_bursts);
                    pv_slots[0] = fract(pv_due);
                    pv_birthPhase = pv_phase;
                    pv_birthSpacing = pv_births > 0.0 ? 1.0 / pv_births : 0.0;
                    pv_spawned = pv_new;
                    uint pv_called = 0u;
                """ + (queue == null ? "" : QueueGlsl.empty(queue)) + """
                    pv_new += min(pv_called, pv_room - pv_new);
                """ + (perStrip == 0 ? "" : "    pv_new *= " + perStrip + "u;\n") + """
                    pv_dead = pv_free - pv_new;
                    pv_firstId = pv_nextId;
                    pv_nextId += pv_new;
                    pv_list ^= 1u;
                    pv_alive = 0u;
                    uint pv_entries = pv_before + pv_new;
                    pv_initGroups = uvec4((pv_new + 63u) / 64u, 1u, 1u, pv_new);
                    // never none: the outputs' first invocation has the draw arguments to write
                    pv_updateGroups = uvec4(max((pv_entries + 63u) / 64u, 1u), 1u, 1u, pv_entries);
                    pv_finished = pv_allDone || pv_spawning == 0 ? 1u : 0u;
                    pv_steps = uint(pv_stepIndex) + 1u;
                    pv_wake = pv_spawning == 0 ? PV_NEVER : pv_time + pv_wait;
                    pv_rested = 0.0;
                """;
    }

    String initializePrologue(Emission emission) {
        if (grid != null) {
            return GridGlsl.initializePrologue(space, layout.stride()) + "    " + VFXAttributes.PARTICLE_ID.variable() + " = int(pv_firstId + pv_n);\n    "
                    + VFXAttributes.POSITION.variable() + " = pv_placeOf(pv_cell);\n" + seed() + keepStart(emission);
        }
        return """
                    uint pv_n = gl_GlobalInvocationID.x;
                    if (pv_n >= pv_initGroups.w) return;
                    uint pv_slot = pv_lists[pv_dead + pv_n];
                    uint pv_birth = pv_n""" + (perStrip == 0 ? "" : " / " + perStrip + "u") + ";\n" + at() + """
                    float pv_share = pv_birth < pv_bursts ? 1.0
                            : clamp(1.0 - (float(pv_birth - pv_bursts) + 1.0 - pv_birthPhase) * pv_birthSpacing, 0.0, 1.0);
                """ + (queue == null ? "" : QueueGlsl.take(queue)) + """
                    pv_dt = pv_share * pv_stepTime;
                    pv_object = pv_previousLocalToWorld * pv_share + pv_localToWorld * (1.0 - pv_share);
                """ + "    " + VFXAttributes.PARTICLE_ID.variable() + " = int(pv_firstId + pv_n);\n"
                // strips are born whole, so every one of them begins with a multiple
                + (perStrip == 0 ? "" : "    " + VFXAttributes.STRIP_INDEX.variable() + " = int((pv_firstId + pv_n) / " + perStrip + "u);\n    "
                + VFXAttributes.STRIP_POSITION.variable() + " = float(pv_n % " + perStrip + "u);\n")
                // born where the object is; zero would be the middle of the world
                + (space == VFXSpace.WORLD ? "    " + VFXAttributes.POSITION.variable() + " = pv_object[3].xyz;\n" : "")
                + (space == VFXSpace.WORLD && emission.readFromSource.contains(VFXAttributes.POSITION)
                ? "    if (pv_birth < pv_spawned) " + VFXAttributes.POSITION.variable(QueueGlsl.SOURCE) + " = pv_object[3].xyz;\n" : "")
                + (emission.written.contains(VFXAttributes.SOURCE) ? taken(VFXAttributes.SOURCE, VFXAttributes.SOURCE) : "")
                + (emission.written.contains(VFXAttributes.SOURCE_PLACE) ? taken(VFXAttributes.SOURCE_PLACE, VFXAttributes.POSITION) : "")
                + seed() + keepStart(emission);
    }

    private static String taken(VFXAttribute attribute, VFXAttribute ofSource) {
        return "    " + attribute.variable() + " = " + ofSource.variable(QueueGlsl.SOURCE) + ";\n";
    }

    String initializeEpilogue() {
        var previous = layout.has(VFXAttributes.PREVIOUS_POSITION)
                ? "    " + VFXAttributes.PREVIOUS_POSITION.variable() + " = " + VFXAttributes.POSITION.variable() + ";\n" : "";
        return previous + stores(null) + """
                    uint pv_code = p_alive ? 1u + uint(pv_share * %d.0 + 0.5) : %du;
                    pv_lists[PV_CAPACITY * (1u + (pv_list ^ 1u)) + pv_updateGroups.w - pv_initGroups.w + pv_n] =
                            pv_slot | (pv_code << 24u);
                """.formatted(SHARES, DEAD);
    }

    /**
     * Every go over the particles in a step reads the same list. Only the last one writes the next: until then, one
     * that died stays in its place with a mark.
     */
    String updatePrologue(Emission emission, Round round) {
        boolean sees = round.buries && round.mourned;
        var sb = new StringBuilder("""
                    uint pv_n = gl_GlobalInvocationID.x;
                    if (pv_n >= pv_updateGroups.w) return;
                    uint pv_here = PV_CAPACITY * (1u + (pv_list ^ 1u)) + pv_n;
                    uint pv_entry = pv_lists[pv_here];
                    uint pv_slot = pv_entry & 0xFFFFFFu;
                    uint pv_code = pv_entry >> 24u;
                    if (pv_code >= %du) {
                %s        return;
                    }
                    p_alive = pv_code != %du;
                    pv_newborn = p_alive && pv_code != 0u;
                    pv_dt = pv_newborn ? float(pv_code - 1u) / %d.0 * pv_stepTime : pv_stepTime;
                    pv_object = pv_localToWorld;
                """.formatted(sees ? DEAD : DIED, round.buries ? "        " + bury() + "\n" : "", DIED, SHARES))
                .append(at()).append(loads()).append(seed());
        if (round.first) {
            if (space == VFXSpace.WORLD) {
                sb.append("    if (!pv_newborn) {\n");
                for (var attribute : layout.attributes()) {
                    if (attribute.meaning() == Meaning.POSITION) {
                        sb.append("        ").append(attribute.variable()).append(" += pv_shift;\n");
                    }
                }
                sb.append("    }\n");
            }
            for (var told : List.of(VFXAttributes.COLLIDED, VFXAttributes.HIT)) {
                if (layout.has(told)) sb.append("    ").append(told.variable()).append(" = false;\n");
            }
            if (layout.has(VFXAttributes.SINCE_TOUCH)) sb.append("    ").append(VFXAttributes.SINCE_TOUCH.variable()).append(" += pv_dt;\n");
            if (layout.has(VFXAttributes.PREVIOUS_POSITION)) {
                sb.append(carried ? "    if (pv_newborn) " : "    ").append(VFXAttributes.PREVIOUS_POSITION.variable()).append(" = ")
                        .append(VFXAttributes.POSITION.variable()).append(";\n");
            }
        }
        sb.append(keepStart(emission));
        if (round.first && carried && emission.readAtStart.contains(VFXAttributes.POSITION)) {
            sb.append("    if (!pv_newborn) ").append(Emission.atStart(VFXAttributes.POSITION)).append(" = ")
                    .append(VFXAttributes.PREVIOUS_POSITION.variable()).append(";\n");
        }
        return sb.toString();
    }

    String updateEpilogue(Emission emission, Round round) {
        var travelled = round.buries && layout.has(VFXAttributes.TRAVELLED) ? "    " + VFXAttributes.TRAVELLED.variable() + " += distance("
                + VFXAttributes.PREVIOUS_POSITION.variable() + ", " + VFXAttributes.POSITION.variable() + ");\n" : "";
        // nobody is told: it did not come to an end, everything else did
        var leaves = round.buries && leaving != null ? QueueGlsl.indented(leaving) + "    if (pv_left <= 0.0) p_alive = false;\n" : "";
        return travelled + QueueGlsl.fire(emission, round) + leaves + """
                    if (!p_alive) {
                %s        %s
                        return;
                    }
                """.formatted(round.mourned && !round.buries ? QueueGlsl.indented(stores(emission.written)) : "",
                round.buries ? bury() : "pv_lists[pv_here] = " + DIED_ENTRY + ";")
                + stores(emission.written)
                + (!round.buries ? "" : grid == null ? "    pv_lists[PV_CAPACITY * (1u + pv_list) + atomicAdd(pv_alive, 1u)] = pv_slot;\n"
                : "    pv_lists[PV_CAPACITY * (1u + pv_list) + pv_n] = pv_slot;\n");
    }
}
