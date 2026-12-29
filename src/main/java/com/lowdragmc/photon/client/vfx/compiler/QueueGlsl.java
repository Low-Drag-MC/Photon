package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX.Queue;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX.QueueBinding;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope.Firing;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Both ends of a {@link Queue} in GLSL: particles putting records in, and births taking them out. */
final class QueueGlsl {
    /** What the variables with a source's attributes start with. */
    static final String SOURCE = "ps_";
    /** Set in a record's first word when it is taken out a step later, with positions still from the old origin. */
    private static final int LATE = 256;
    /** The most a particle spreads over one step. */
    private static final int MOST_SPREAD = 64;
    private static final int SHARES = 253;

    private QueueGlsl() {
    }

    static List<QueueBinding> bindings(Emission emission, int firstStorage) {
        var slots = new LinkedHashMap<Integer, Integer>();
        for (var call : emission.calls) {
            slots.putIfAbsent(call.queue(), firstStorage + slots.size());
        }
        var bindings = new ArrayList<QueueBinding>();
        slots.forEach((queue, slot) -> bindings.add(new QueueBinding(queue, slot)));
        return bindings;
    }

    /** Goes after the attribute variables. */
    static String callers(Emission emission, List<QueueBinding> bindings, VFXSpace from, int system) {
        var sb = new StringBuilder();
        for (var binding : bindings) {
            var call = emission.calls.stream().filter(each -> each.queue() == binding.queue()).findFirst().orElseThrow();
            caller(sb, binding, call, from, system);
        }
        for (var trigger : emission.triggers) {
            sb.append("float ").append(trigger.amount()).append(" = 0.0;\n");
        }
        return sb.toString();
    }

    private static void caller(StringBuilder sb, QueueBinding binding, Emission.Call call, VFXSpace from, int system) {
        int id = binding.queue();
        var queue = call.layout();
        sb.append("""
                layout(std430, binding = %d) buffer PV_Queue%d { uint pv_queue%d[]; };
                // the particle as it was so far through its step
                uint pv_record%d(float t, uint slot) {
                    uint n = atomicAdd(pv_queue%d[1], 1u);
                    if (n >= %du) return 0xFFFFFFFFu;
                    uint at = %du + n * %du;
                    float share = clamp((1.0 - t) * pv_dt / max(pv_stepTime, 1e-6), 0.0, 1.0);
                    pv_queue%d[at] = uint(share * %d.0 + 0.5)%s;
                    at += 1u;
                """.formatted(binding.storage(), id, id, id, id, queue.capacity(), queue.records(), queue.recordWords(), id,
                SHARES, call.late() ? " | " + LATE + "u" : ""));
        for (var attribute : queue.layout().attributes()) {
            var value = attribute.variable();
            if (attribute == VFXAttributes.SOURCE) value = "vec3(float(slot), float(uint(" + VFXAttributes.PARTICLE_ID.variable() + ") & 0x7FFFFFu), " + system + ".0)";
            if (Emission.FOLLOWED.contains(attribute)) value = "mix(" + Emission.atStart(attribute) + ", " + value + ", t)";
            var local = "e_" + attribute.name();
            sb.append("    ").append(attribute.type().glsl()).append(' ').append(local).append(" = ")
                    .append(between(from, queue.space(), value, attribute)).append(";\n");
            sb.append(indented(queue.layout().store("pv_queue" + id, "at", attribute, local)));
        }
        sb.append("""
                    return n;
                }
                void pv_call%d(uint record, int copies) {
                    if (record == 0xFFFFFFFFu || copies <= 0) return;
                    uint n = min(uint(copies), %du);
                    uint first = atomicAdd(pv_queue%d[0], n);
                    uint end = min(first + n, %du);
                    for (uint i = first; i < end; i++) pv_queue%d[%du + i] = record;
                }
                """.formatted(id, queue.capacity(), id, queue.capacity(), id, Queue.HEADER));
    }

    private static String between(VFXSpace from, VFXSpace to, String value, VFXAttribute attribute) {
        return from == to ? value : KernelInterface.transformed(to == VFXSpace.WORLD, value, attribute.meaning());
    }

    /**
     * What an update does for its triggers after everything else, with the particle's fate settled. One that goes over
     * the particles several times does it once, with the last iteration or the particle's own last.
     */
    static String fire(Emission emission, ParticleKernels.Round round) {
        var fired = fire(emission, round.buries());
        return round.ends() || fired.isEmpty() ? fired : "    if (!p_alive) {\n" + fired + "    }\n";
    }

    private static String fire(Emission emission, boolean deaths) {
        var sb = new StringBuilder();
        for (var trigger : emission.triggers) {
            var calls = emission.calls.stream().filter(call -> call.trigger() == trigger).toList();
            if (calls.isEmpty() || trigger.firing() == Firing.AT_DEATH && !deaths) continue;
            var amount = trigger.amount();
            if (trigger.leftOver() == null) {
                sb.append("    if (").append(trigger.firing() == Firing.AT_DEATH ? "!p_alive && " : "").append(amount).append(" >= 1.0) {\n");
                for (var call : calls) {
                    int id = call.queue();
                    sb.append("        pv_call").append(id).append("(pv_record").append(id).append("(1.0, pv_slot), int(").append(amount).append("));\n");
                }
                sb.append("    }\n");
                continue;
            }
            var left = trigger.leftOver().variable();
            var by = trigger.firing() == Firing.ALONG_TIME ? "pv_dt"
                    : "distance(" + Emission.atStart(VFXAttributes.POSITION) + ", " + VFXAttributes.POSITION.variable() + ")";
            // somewhere between two at first: what does not last until its first one has a fair share of them, too
            sb.append("    if (pv_newborn) ").append(left).append(" = pv_random(").append(Integer.toUnsignedString(trigger.name().hashCode())).append("u);\n");
            sb.append("    ").append(amount).append(" *= ").append(by).append(";\n    ").append(amount).append(" = ").append(amount)
                    .append(" > 0.0 ? min(").append(amount).append(", ").append(MOST_SPREAD).append(".0) : 0.0;\n");
            sb.append("    for (float i = 1.0; i <= ").append(left).append(" + ").append(amount).append("; i += 1.0) {\n")
                    .append("        float t = clamp((i - ").append(left).append(") / max(").append(amount).append(", 1e-6), 0.0, 1.0);\n");
            for (var call : calls) {
                int id = call.queue();
                sb.append("        pv_call").append(id).append("(pv_record").append(id).append("(t, pv_slot), 1);\n");
            }
            sb.append("    }\n    ").append(left).append(" = fract(").append(left).append(" + ").append(amount).append(");\n");
        }
        return sb.toString();
    }

    static String declare() {
        return "layout(std430, binding = " + KernelInterface.QUEUE + ") buffer PV_Queue { uint pv_queue[]; };\n";
    }

    /** For the spawn kernel: how many wait, with the queue left empty for the next ones. The records stay. */
    static String empty(Queue queue) {
        return """
                    pv_called = min(pv_queue[0], %du);
                    pv_queue[0] = 0u;
                    pv_queue[1] = 0u;
                """.formatted(queue.capacity());
    }

    /** For births past {@code pv_spawned}: the source's attributes, and the share of the step. */
    static String take(Queue queue) {
        var layout = queue.layout();
        var sb = new StringBuilder("""
                    if (pv_birth >= pv_spawned) {
                        uint pv_from = %du + pv_queue[%du + pv_birth - pv_spawned] * %du;
                        uint pv_mark = pv_queue[pv_from];
                        pv_share = float(pv_mark & 255u) / %d.0;
                        pv_from += 1u;
                """.formatted(queue.records(), Queue.HEADER, queue.recordWords(), SHARES));
        for (var attribute : layout.attributes()) {
            sb.append("        ").append(attribute.variable(SOURCE)).append(" = ")
                    .append(layout.load("pv_queue", "pv_from", attribute)).append(";\n");
        }
        if (queue.space() == VFXSpace.WORLD) {
            for (var attribute : layout.attributes()) {
                if (attribute.meaning() == Meaning.POSITION) {
                    sb.append("        if ((pv_mark & ").append(LATE).append("u) != 0u) ").append(attribute.variable(SOURCE))
                            .append(" += pv_shift;\n");
                }
            }
        }
        return sb.append("    }\n").toString();
    }

    static String indented(String statements) {
        var sb = new StringBuilder();
        for (var statement : statements.split("\n")) {
            sb.append("    ").append(statement).append('\n');
        }
        return sb.toString();
    }

    static VFXAttribute leftOver(String name) {
        return VFXAttributes.internal("due" + name, GlslType.FLOAT, "0.0", Meaning.PLAIN);
    }
}
