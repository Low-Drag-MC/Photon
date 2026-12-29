package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.compiler.KernelInterface;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.ObjIntConsumer;
import java.util.stream.IntStream;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static org.lwjgl.opengl.GL11C.glFinish;

/** Emitters that have nothing to do are left out: whatever a graph does, it has to look as if they were not. */
@LDLRegisterClient(name = "vfx_rest", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxRestScenario implements UIScenario {
    private static final double STEP = 1 / 30d;

    /** The same effect twice, side by side: once with rests, once without. */
    private static final class Pair implements AutoCloseable {
        final VfxSim with, without;
        private final double step;
        private int steps, rested, all;
        private final List<String> differences = new ArrayList<>();
        /** Alive and ever born, by emitter: of the one that never rests after each of the last steps, and of the other after the one in the middle. */
        private final List<int[][]> usual = new ArrayList<>();
        private int[][] mine;
        private boolean spawning = true;

        Pair(VFXGraph graph, double step) {
            with = new VfxSim(graph).step(step);
            without = new VfxSim(graph).step(step);
            this.step = step;
        }

        void both(Consumer<VfxSim> work) {
            work.accept(with);
            work.accept(without);
        }

        void step() {
            for (var sim : List.of(with, without)) {
                VFXScheduler.rests = sim == with;
                sim.run(step, spawning);
                // the next step knows of this one
                glFinish();
            }
            VFXScheduler.rests = true;
            steps++;
            for (var system : with.instance.systems()) {
                all++;
                if (system.isResting()) rested++;
            }
        }

        float share() {
            return (float) rested / Math.max(all, 1);
        }

        void compare() {
            for (int i = 0; i < with.instance.systems().size(); i++) {
                int mine = with.state(i, KernelInterface.ALIVE), other = without.state(i, KernelInterface.ALIVE);
                int born = with.state(i, KernelInterface.NEXT_ID), wanted = without.state(i, KernelInterface.NEXT_ID);
                var where = "emitter " + i + " after %.2f s".formatted(steps * step);
                if (mine != other || born != wanted) {
                    differences.add(where + ": " + mine + " of " + born + " instead of " + other + " of " + wanted);
                } else if (!same(with.particles(i), without.particles(i))) {
                    differences.add(where + ": others");
                }
            }
        }

        /**
         * About how many there are, for what pushes each other or goes by the world. What is due where two steps meet may
         * come with either, and once more from one emitter to the next, so that it takes the counts of two steps before and after.
         * A few more or less live on: which one gets which random numbers is up to the order the GPU gets to them in.
         *
         * @param nth of them, from 0 on
         */
        void look(int nth) {
            if (nth == 0) usual.clear();
            usual.add(counts(without));
            if (nth == 2) mine = counts(with);
            if (nth < 4) return;
            for (int i = 0; i < mine.length; i++) {
                int at = i;
                if (usual.stream().anyMatch(counts -> Math.abs(mine[at][0] - counts[at][0]) <= 3 + counts[at][0] * 0.1 + counts[at][1] * 0.025
                        && Math.abs(mine[at][1] - counts[at][1]) <= counts[at][1] * 0.02)) continue;
                differences.add("emitter " + i + " after %.2f s: ".formatted((steps - 2) * step) + mine[i][0] + " of " + mine[i][1] + " instead of "
                        + usual.stream().map(counts -> counts[at][0] + " of " + counts[at][1]).toList());
            }
        }

        private static int[][] counts(VfxSim sim) {
            return IntStream.range(0, sim.instance.systems().size())
                    .mapToObj(i -> new int[]{sim.state(i, KernelInterface.ALIVE), sim.state(i, KernelInterface.NEXT_ID)}).toArray(int[][]::new);
        }

        private static boolean same(List<VfxSim.Particle> mine, List<VfxSim.Particle> others) {
            return described(mine).equals(described(others));
        }

        private static List<String> described(List<VfxSim.Particle> particles) {
            return particles.stream().map(particle -> {
                var text = new StringBuilder();
                particle.values().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                    text.append(entry.getKey());
                    for (var number : entry.getValue()) text.append(" %.3f".formatted(number));
                });
                return text.toString();
            }).sorted().toList();
        }

        @Override
        public void close() {
            with.close();
            without.close();
        }
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.requiresWorld(true).scenarioTimeoutMs(500_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        check(s, "a delay", 0.4f, graph -> emitter(graph, SpawnContext.ONCE, 1.5f, 0.5f).spawn(SpawnRateBlock.class).input("rate", 40f));
        check(s, "a burst at its moment", 0.6f, graph -> {
            var one = emitter(graph, SpawnContext.ENDLESS, 0.2f, 0);
            one.spawn(SpawnBurstBlock.class).input("count", 9f).input("time", 1.3f);
            one.spawn(SpawnBurstBlock.class).input("count", 4f).input("time", 2.7f);
        });
        check(s, "three loops", 0.3f, graph -> emitter(graph, SpawnContext.SEVERAL, 0.717f, 0.31f).spawn(SpawnRateBlock.class).input("rate", 60f));
        check(s, "a burst in every loop", 0.3f, graph -> {
            var one = emitter(graph, SpawnContext.AGAIN, 0.113f, 1.2f);
            one.spawn(SpawnBurstBlock.class).input("count", 7f).input("time", 0.9f);
        });
        check(s, "every now and then", 0.5f, graph -> emitter(graph, SpawnContext.ENDLESS, 0.4f, 0).spawn(SpawnPeriodicBlock.class)
                .input("count", 5f).input("first", 0.35f).input("period", 1.1f));
        check(s, "now and then in loops", 0.3f, graph -> emitter(graph, SpawnContext.AGAIN, 0.317f, 1.5f).spawn(SpawnPeriodicBlock.class)
                .input("count", 5f).input("first", 0.2f).input("period", 0.8f));
        check(s, "never at all", 0.9f, graph -> {
            emitter(graph, SpawnContext.ENDLESS, 0, 0).spawn(SpawnRateBlock.class).input("rate", 0f);
            emitter(graph, SpawnContext.ONCE, 0, 1).spawn(SpawnBurstBlock.class).input("count", 5f).input("time", 1.5f);
        });
        check(s, "one that brings others", 0.3f, graph -> {
            var last = graph.system().named("Last").capacity(256);
            last.start(SetAttributeBlock.Lifetime.class).input("value", 0.2f);
            last.output(QuadOutputContext.class);
            var next = graph.system().named("Next").capacity(256);
            next.start(SetAttributeBlock.Lifetime.class).input("value", 0.15f);
            next.trigger(TriggerBlock.DEATH, last).input("count", 2);
            next.output(QuadOutputContext.class);
            var first = emitter(graph, SpawnContext.ENDLESS, 1, 0);
            first.spawn(SpawnPeriodicBlock.class).input("count", 3f).input("period", 1.7f);
            first.trigger(TriggerBlock.DEATH, next).input("count", 3);
        });
        check(s, "a variable that turns it on", 0.25f, graph -> {
            var rate = emitter(graph, SpawnContext.ENDLESS, 0, 0).spawn(SpawnRateBlock.class);
            graph.expose("amount", TypeHandles.FLOAT, 0f, rate.model(), "rate");
        }, (pair, step) -> {
            if (step == 40) pair.both(sim -> sim.instance.set("amount", 50f));
            if (step == 60) pair.both(sim -> sim.instance.set("amount", 0f));
            if (step == 100) pair.both(sim -> sim.instance.set("amount", 20f));
        });
        check(s, "told to stop, and to go on", 0.2f, graph -> emitter(graph, SpawnContext.AGAIN, 0.217f, 0.5f).spawn(SpawnRateBlock.class).input("rate", 50f), (pair, step) -> {
            if (step == 30) pair.spawning = false;
            if (step == 75) pair.spawning = true;
        });
        check(s, "called by code", 0.5f, graph -> {
            var one = graph.system().named("Called").on("bang").capacity(64);
            one.start(SetAttributeBlock.Lifetime.class).input("value", 0.2f);
            one.output(QuadOutputContext.class);
        }, (pair, step) -> {
            if (step == 25 || step == 26 || step == 80) pair.both(sim -> sim.instance.send("bang", 4, null, Map.of()));
        });
        check(s, "on the move", 0.3f, graph -> emitter(graph, SpawnContext.ENDLESS, 1, 0).spawn(SpawnPeriodicBlock.class).input("count", 6f).input("period", 1.4f),
                (pair, step) -> pair.both(sim -> sim.at(new Matrix4f().translation(step * 0.3f, 0, 0), new Vector3d(Math.floor(step / 20d) * 4, 0, 0))));

        for (var name : VFXPresets.all().keySet()) {
            s.timeoutMs(60_000).step(name, ctx -> {
                try (var pair = new Pair(VFXPresets.all().get(name).get(), 0.05)) {
                    pair.both(sim -> sim.in(ctx.level(), at(ctx)));
                    for (int i = 1; i <= 160; i++) {
                        pair.step();
                        if (i % 16 < 5 && i > 4) pair.look(i % 16);
                    }
                    ctx.log("%s: %.0f%% of %d emitters rested".formatted(name, 100 * pair.share(), pair.with.instance.systems().size()));
                    ctx.check(name, pair.differences.isEmpty(), List.of(), pair.differences);
                }
            }).frames(2);
        }
        s.teardown("as before", ctx -> VFXScheduler.rests = true);
    }

    private static Vector3d at(TestContext ctx) {
        var at = ctx.requirePlayer().position().add(new Vec3(0, 0.5, 6));
        return new Vector3d(at.x, at.y, at.z);
    }

    private static VFXSystemBuilder emitter(VFXGraph graph, String runs, float delay, float duration) {
        var one = graph.system().named("One").capacity(256);
        var spawner = one.spawner().option(SpawnContext.RUNS, runs).input(SpawnContext.DELAY_BEFORE, delay);
        if (!runs.equals(SpawnContext.ENDLESS)) spawner.input(SpawnContext.DURATION, duration);
        if (runs.equals(SpawnContext.AGAIN) || runs.equals(SpawnContext.SEVERAL)) spawner.input(SpawnContext.DELAY_AFTER, 0.813f);
        one.start(SetAttributeBlock.Lifetime.class).between(0.1f, 0.3f);
        one.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-1), new Vector3f(1));
        one.output(QuadOutputContext.class);
        return one;
    }

    private static void check(ScenarioBuilder s, String name, float least, Consumer<VFXGraph> build) {
        check(s, name, least, build, (pair, step) -> {
        });
    }

    private static void check(ScenarioBuilder s, String name, float least, Consumer<VFXGraph> build, ObjIntConsumer<Pair> each) {
        s.step(name, ctx -> {
            var graph = new VFXGraph(false);
            build.accept(graph);
            try (var pair = new Pair(graph, STEP)) {
                for (int i = 1; i <= 210; i++) {
                    each.accept(pair, i);
                    pair.step();
                    if (i % 3 == 0) pair.compare();
                }
                ctx.check(name + ": the same", pair.differences.isEmpty(), List.of(), pair.differences);
                ctx.check(name + ": it rests", pair.share() >= least, least, pair.share());
            }
        });
    }
}
