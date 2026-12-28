package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideParticlesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FlockBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NeighborsNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.List;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxSim.max;

/** What particles know about each other, against everyone being compared with everyone. */
@LDLRegisterClient(name = "vfx_neighbors", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxNeighborsScenario implements UIScenario {
    private static final float STEP = 0.05f;

    @Override
    public void define(ScenarioBuilder s) {
        s.step("who is near", ctx -> near(ctx, "a fixed radius", VFXSpace.LOCAL.id(), 0.45f, 0))
                .step("in the world, behind a moving object", ctx -> near(ctx, "in the world", VFXSpace.WORLD.id(), 0.45f, 0))
                .step("a radius of each its own", ctx -> near(ctx, "each its own", VFXSpace.LOCAL.id(), 0, 0.6f))
                .step("no more than asked for", VfxNeighborsScenario::most)
                .step("everyone in one place", VfxNeighborsScenario::crowded)
                .step("two balls", VfxNeighborsScenario::twoBalls)
                .step("a pile", VfxNeighborsScenario::pile)
                .step("a flock", VfxNeighborsScenario::flock)
                .step("while the shaders are loaded again", VfxNeighborsScenario::reloaded)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static VfxSim sim(int count, Consumer<VfxGraphs> with) {
        return new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(Math.max(count, 16)).burst(count).start(SetAttributeBlock.Lifetime.class, 1000f);
            with.accept(system);
        }).step(STEP);
    }

    private static Vector3f vector(Particle p, String attribute) {
        return new Vector3f(p.get(attribute, 0), p.get(attribute, 1), p.get(attribute, 2));
    }

    private static void store(VfxGraphs system, NodeModel from, String port, String attribute) {
        var block = system.each(SetAttributeBlock.Any.class);
        VFXGraph.setOption(block, AttributeOption.ATTRIBUTE, attribute);
        system.graph.connect(from, port, block, "value");
    }

    /** @param radius the same for all, or 0 to have each particle's size as its radius, up to {@code own} */
    private static void near(TestContext ctx, String what, String space, float radius, float own) {
        try (var sim = sim(1500, system -> {
            system.space(space).startBetween(SetAttributeBlock.Position.class, new Vector3f(-2), new Vector3f(2))
                    .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-0.5f), new Vector3f(0.5f));
            var node = system.graph.addNode(NeighborsNode.class, -300, 0);
            VFXGraph.setOption(node, NeighborsNode.SPACE, space);
            VFXGraph.setInput(node, NeighborsNode.MOST, 1000);
            if (radius > 0) {
                VFXGraph.setInput(node, NeighborsNode.RADIUS, radius);
            } else {
                system.startBetween(SetAttributeBlock.Size.class, 0.05f, own);
                var get = system.graph.addNode(GetAttributeNode.class, -500, 0);
                VFXGraph.setOption(get, AttributeOption.ATTRIBUTE, "size");
                system.graph.connect(get, "value", node, NeighborsNode.RADIUS);
            }
            store(system, node, "count", "customData0");
            store(system, node, "center", "customData1");
            store(system, node, "velocity", "customData2");
            store(system, node, "nearest", "customData3");
            store(system, node, "distance", "angle");
            store(system, node, "away", "pivot");
        })) {
            sim.at(new Matrix4f().translate(3, 0, 0), new Vector3d(1000, 64, -1000)).run(4 * STEP);
            // far enough for the origin positions are counted from to be another
            sim.at(new Matrix4f().translate(5, 1, 0), new Vector3d(1300, 64, -1500)).run(STEP);
            compare(ctx, what, sim.particles(), radius, space.equals(VFXSpace.WORLD.id()) ? new Vector3f(1300, 64, -1500) : new Vector3f());
        }
    }

    private static void compare(TestContext ctx, String what, List<Particle> particles, float radius, Vector3f origin) {
        int n = particles.size();
        ctx.check(what + ": all are there", n == 1500, 1500, n);
        var at = new Vector3f[n];
        var velocity = new Vector3f[n];
        for (int i = 0; i < n; i++) {
            velocity[i] = vector(particles.get(i), "velocity");
            // where it was as the step began
            at[i] = vector(particles.get(i), "position").sub(new Vector3f(velocity[i]).mul(STEP));
        }
        double count = 0, center = 0, speed = 0, nearest = 0, distance = 0, away = 0, most = 0;
        for (int i = 0; i < n; i++) {
            var p = particles.get(i);
            float reach = radius > 0 ? radius : p.get("size");
            var positions = new Vector3f();
            var velocities = new Vector3f();
            var apart = new Vector3f();
            int found = 0, sure = 0;
            int closest = -1;
            float least = reach;
            for (int j = 0; j < n; j++) {
                if (j == i) continue;
                float d = at[i].distance(at[j]);
                if (d < reach - 1e-4f) sure++;
                if (d > reach) continue;
                found++;
                positions.add(at[j]);
                velocities.add(velocity[j]);
                apart.add(new Vector3f(at[i]).sub(at[j]).div(Math.max(d, 1e-9f)).mul(1 - d / reach));
                if (d < least) {
                    least = d;
                    closest = j;
                }
            }
            most = Math.max(most, found);
            float got = p.get("customData0");
            count = Math.max(count, Math.abs(got - found));
            if (got != found || sure != found) continue;
            var middle = found == 0 ? at[i] : positions.div(found);
            if (found > 0) velocities.div(found);
            if (found > 0) apart.div(found);
            center = Math.max(center, middle.distance(vector(p, "customData1").sub(origin)));
            speed = Math.max(speed, velocities.distance(vector(p, "customData2")));
            nearest = Math.max(nearest, (closest < 0 ? at[i] : at[closest]).distance(vector(p, "customData3").sub(origin)));
            distance = Math.max(distance, Math.abs(least - p.get("angle")));
            away = Math.max(away, apart.distance(vector(p, "pivot")));
        }
        ctx.log(what + ": up to " + most + " neighbours");
        ctx.check(what + ": as many", count == 0, 0, count);
        near(ctx, what + ": their middle", 0, center, 1e-3);
        near(ctx, what + ": their velocity", 0, speed, 1e-4);
        near(ctx, what + ": the nearest", 0, nearest, 1e-3);
        near(ctx, what + ": how far it is", 0, distance, 1e-3);
        near(ctx, what + ": the way out", 0, away, 1e-3);
    }

    private static void most(TestContext ctx) {
        try (var sim = sim(500, system -> {
            system.startBetween(SetAttributeBlock.Position.class, new Vector3f(-0.5f), new Vector3f(0.5f));
            var node = system.graph.addNode(NeighborsNode.class, -300, 0);
            VFXGraph.setInput(node, NeighborsNode.MOST, 7);
            store(system, node, "count", "customData0");
        })) {
            var particles = sim.run(3 * STEP).particles();
            near(ctx, "never more", 7, max(particles, p -> p.get("customData0")), 0);
            near(ctx, "and as many as that", 7, VfxSim.min(particles, p -> p.get("customData0")), 0);
        }
    }

    private static void crowded(TestContext ctx) {
        long before = System.nanoTime();
        try (var sim = sim(20000, system -> {
            system.start(SetAttributeBlock.Position.class, new Vector3f(1, 2, 3)).start(SetAttributeBlock.Size.class, 0.1f);
            system.each(CollideParticlesBlock.class);
            system.each(FlockBlock.class);
        })) {
            var particles = sim.run(10 * STEP).particles();
            ctx.check("all are still there", particles.size() == 20000, 20000, particles.size());
            ctx.check("somewhere", particles.stream().allMatch(p -> vector(p, "position").isFinite()));
            long places = particles.stream().limit(100).map(p -> vector(p, "position")).distinct().count();
            ctx.check("not all in one place any more", places == 100, 100, places);
        }
        ctx.log("20000 in one place, 10 steps: " + (System.nanoTime() - before) / 1000000 + " ms with everything");
    }

    private static void twoBalls(TestContext ctx) {
        for (float bounce : new float[] {0, 1}) {
            try (var sim = sim(2, system -> {
                system.start(SetAttributeBlock.Size.class, 0.5f);
                var block = system.graph.addBlock(system.initialize, CustomBlock.class);
                VFXGraph.setOption(block, CustomBlock.SPEC, "{\"inputs\":[],\"outputs\":[{\"name\":\"position\",\"type\":\"VEC3\"},"
                        + "{\"name\":\"velocity\",\"type\":\"VEC3\"},{\"name\":\"particleId\",\"type\":\"INT\"}],"
                        + "\"body\":\"position = vec3((particleId & 1) == 0 ? -1.0 : 1.0, 0.0, 0.0); velocity = -position;\"}");
                VFXGraph.setInput(system.each(CollideParticlesBlock.class), "bounce", bounce);
            })) {
                var particles = sim.run(2).particles();
                var a = particles.get(0);
                var b = particles.get(1);
                String what = "bounce " + bounce + ": ";
                double apart = vector(a, "position").distance(vector(b, "position"));
                near(ctx, what + "nothing is lost or won", 0, vector(a, "velocity").add(vector(b, "velocity")).length(), 1e-4);
                near(ctx, what + "speed", bounce, VfxSim.length(a, "velocity"), 1e-3);
                near(ctx, what + "in the middle still", 0, a.get("position", 0) + b.get("position", 0), 1e-3);
                if (bounce == 0) near(ctx, what + "they touch", 0.5, apart, 0.02);
                else ctx.check(what + "they part", apart > 1.4, "> 1.4", apart);
                ctx.check(what + "it was noticed", a.get("collisions") >= 1 && b.get("collisions") >= 1);
            }
        }
    }

    private static void pile(TestContext ctx) {
        try (var sim = sim(400, system -> {
            system.startBetween(SetAttributeBlock.Position.class, new Vector3f(-0.6f), new Vector3f(0.6f))
                    .start(SetAttributeBlock.Size.class, 0.3f);
            var stage = system.stage(8);
            VFXGraph.setInput(system.graph.addBlock(stage, CollideParticlesBlock.class), "bounce", 0f);
        })) {
            double before = overlap(sim.run(STEP).particles());
            var particles = sim.run(2).particles();
            double after = overlap(particles);
            ctx.log("overlap " + before + " after a step, " + after + " after two seconds");
            ctx.check("they were pressed together", before > 0.02, "> 0.02", before);
            near(ctx, "and make room for each other", 0, after, 0.3 * 0.03);
            var middle = new Vector3f();
            for (var p : particles) middle.add(vector(p, "position").div(particles.size()));
            near(ctx, "around where they were", 0, middle.length(), 0.1);
            near(ctx, "without flying apart", 0, max(particles, p -> vector(p, "position").length()), 2);
        }
    }

    private static double overlap(List<Particle> particles) {
        double most = 0;
        for (var a : particles) {
            for (var b : particles) {
                if (a == b) continue;
                most = Math.max(most, (a.get("size") + b.get("size")) / 2 - vector(a, "position").distance(vector(b, "position")));
            }
        }
        return most;
    }

    private static void reloaded(TestContext ctx) {
        try (var sim = sim(500, system -> {
            system.startBetween(SetAttributeBlock.Position.class, new Vector3f(-1), new Vector3f(1));
            var node = system.graph.addNode(NeighborsNode.class, -300, 0);
            VFXGraph.setInput(node, NeighborsNode.RADIUS, 0.4f);
            store(system, node, "count", "customData0");
        })) {
            double before = VfxSim.mean(sim.run(3 * STEP).particles(), p -> p.get("customData0"));
            VFXPrograms.reload();
            double after = VfxSim.mean(sim.run(3 * STEP).particles(), p -> p.get("customData0"));
            ctx.check("they had some", before > 1, "> 1", before);
            near(ctx, "and still have", before, after, 0);
        }
    }

    private static void flock(TestContext ctx) {
        try (var sim = sim(300, system -> {
            system.startBetween(SetAttributeBlock.Position.class, new Vector3f(-1), new Vector3f(1))
                    .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-1, 1, -1), new Vector3f(1, 3, 1));
            VFXGraph.setInput(system.each(FlockBlock.class), "radius", 1.5f);
        })) {
            var first = sim.run(STEP).particles();
            var last = sim.run(3).particles();
            double before = spread(first), after = spread(last);
            ctx.log("velocities spread " + before + ", later " + after);
            ctx.check("they fly in one direction", after < before * 0.35, "< " + before * 0.35, after);
            near(ctx, "at the speed they had", VfxSim.mean(first, p -> p.get("velocity", 1)), VfxSim.mean(last, p -> p.get("velocity", 1)), 0.1);
            double closest = 1e9;
            for (var a : last) for (var b : last) if (a != b) closest = Math.min(closest, vector(a, "position").distance(vector(b, "position")));
            ctx.check("not on top of each other", closest > 0.02, "> 0.02", closest);
        }
    }

    private static double spread(List<Particle> particles) {
        var mean = new Vector3f();
        for (var p : particles) mean.add(vector(p, "velocity").div(particles.size()));
        return Math.sqrt(VfxSim.mean(particles, p -> vector(p, "velocity").distanceSquared(mean)));
    }

    private static void near(TestContext ctx, String what, double expected, double got, double within) {
        ctx.check(what, Math.abs(expected - got) <= within, expected, got);
    }
}
