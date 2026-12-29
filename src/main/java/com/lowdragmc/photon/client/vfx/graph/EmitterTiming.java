package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.constant.Constant;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.gui.handle.Handles;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * When an emitter brings particles, in seconds of the effect, and how long those live.
 *
 * @param spawn    null for what only an event or another emitter brings
 * @param runs     one of the choices of {@link SpawnContext#RUNS}
 * @param steadily whether they come all the time it is on for, and not only at the moments of {@code bursts}
 * @param bursts   counted from where a loop begins
 */
public record EmitterTiming(@Nullable ContextNodeModel spawn, String runs, Value delay, Value duration, Value gap, Value loops, boolean steadily,
                            List<Value> bursts, Value life) {
    /** @param constant what can be written to; null for what is computed, whose number is NaN, or is not said at all */
    public record Value(@Nullable Constant constant, float number) {
        static Value of(NodeModel node, String input, float otherwise) {
            if (!node.getInputsById().containsKey(input)) return new Value(null, otherwise);
            var constant = Handles.value(node, input);
            return constant != null && constant.getValue() instanceof Number number ? new Value(constant, number.floatValue()) : new Value(null, Float.NaN);
        }

        public boolean isComputed() {
            return Float.isNaN(number);
        }

        public float or(float otherwise) {
            return isComputed() ? otherwise : number;
        }
    }

    private static final Value NOTHING = new Value(null, 0);
    /** Of those nothing gives a lifetime. */
    private static final Value SECOND = new Value(null, 1);
    private static final float FOREVER = 1e5f;

    /** One for each of its spawners, or a single one without. */
    public static List<EmitterTiming> of(Emitter emitter) {
        var life = life(emitter);
        var all = new ArrayList<EmitterTiming>();
        for (var source : emitter.sources()) {
            if (VFXContext.of(source) instanceof SpawnContext spawner && isOn(source) && !emitter.isGrid()) all.add(of(source, spawner, life));
        }
        if (all.isEmpty()) all.add(new EmitterTiming(null, SpawnContext.ONCE, NOTHING, NOTHING, NOTHING, NOTHING, false, List.of(), life));
        return all;
    }

    private static EmitterTiming of(ContextNodeModel spawn, SpawnContext spawner, Value life) {
        var bursts = new ArrayList<Value>();
        boolean steadily = false;
        for (var block : spawn.getBlocks()) {
            if (!isOn(block)) continue;
            if (VFXGraph.nodeOf(block) instanceof SpawnBurstBlock) bursts.add(Value.of(block, "time", 0));
            else steadily = true;
        }
        return new EmitterTiming(spawn, spawner.runs(), Value.of(spawn, SpawnContext.DELAY_BEFORE, 0), Value.of(spawn, SpawnContext.DURATION, 0),
                Value.of(spawn, SpawnContext.DELAY_AFTER, 0), Value.of(spawn, SpawnContext.LOOPS, 0), steadily, List.copyOf(bursts), life);
    }

    private static boolean isOn(NodeModel node) {
        return node.getState() != ModelState.DISABLED;
    }

    private static Value life(Emitter emitter) {
        var life = SECOND;
        for (var block : emitter.initialize().getBlocks()) {
            if (!isOn(block) || !setsLifetime(block)) continue;
            boolean between = block.getInputsById().containsKey(SetAttributeBlock.B);
            life = Value.of(block, between ? SetAttributeBlock.B : SetAttributeBlock.VALUE, Float.NaN);
        }
        return life;
    }

    static boolean setsLifetime(BlockNodeModel block) {
        return VFXGraph.nodeOf(block) instanceof SetAttributeBlock.Lifetime || "lifetime".equals(VFXContext.optionOf(block, AttributeOption.ATTRIBUTE, String.class, ""));
    }

    public boolean isEndless() {
        return runs.equals(SpawnContext.ENDLESS);
    }

    /** From where one loop begins to where the next one does. */
    public float cycle() {
        return delay.or(0) + duration.or(1) + gap.or(0);
    }

    /** Infinite for what goes on for ever. */
    public int times() {
        return switch (runs) {
            case SpawnContext.AGAIN -> Integer.MAX_VALUE;
            case SpawnContext.SEVERAL -> Math.max((int) loops.or(1), 0);
            default -> 1;
        };
    }

    /** For how many of the last {@code seconds} it has brought particles at most. */
    float within(float seconds) {
        if (isEndless()) return seconds;
        float once = Math.min(seconds, duration.number);
        return runs.equals(SpawnContext.ONCE) ? once : Math.max(once, seconds * duration.number / Math.max(cycle(), 1e-5f));
    }

    public float lives() {
        float seconds = life.or(1);
        return seconds >= FOREVER ? Float.POSITIVE_INFINITY : Math.max(seconds, 0);
    }

    /** By when the last one is gone, or of what never ends as much as shows what it is like. */
    public float shown() {
        float lives = Math.min(lives(), 30), from = delay.or(0);
        float last = 0;
        for (var burst : bursts) last = Math.max(last, burst.or(0));
        if (isEndless()) return from + Math.max(last, steadily ? 1 : 0) + lives;
        return (Math.min(times(), 3) - 1) * cycle() + from + duration.or(1) + lives;
    }
}
