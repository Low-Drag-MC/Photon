package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.light.DynamicLight;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.operator.DetailNode;
import com.lowdragmc.photon.client.vfx.render.VFXOutputDraw;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoublePredicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** What effects save when they are far away or there are too many particles: births, drawing, and finer meshes. */
@LDLRegisterClient(name = "vfx_detail", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxDetailScenario implements UIScenario {
    private static final int COUNT = 2000;
    private static final Vector4f SIZES = new Vector4f(0.12f, 0.06f, 0.03f, 0);

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> {
            LightTestConfig.selectShaderPack(null);
            LightTestConfig.set(PhotonConfig.INSTANCE.gpuParticleDensity, 1.0);
            LightTestConfig.set(PhotonConfig.INSTANCE.gpuParticleBudget, 2_000_000);
            ctx.requirePlayer().setXRot(0);
            VfxTest.glError();
        }).frames(5).step("births by detail", VfxDetailScenario::births)
                .step("what is saved", VfxDetailScenario::saved);
        budget(s);
        distance(s);
        drawing(s);
        s.step("no error", ctx -> ctx.check("in OpenGL", VfxTest.glError() == 0)).teardown("clean up", ctx -> {
            VfxTest.clean();
            LightTestConfig.restore();
        });
    }

    private static void saved(TestContext ctx) {
        var config = new VFXConfig();
        config.getDetail().setEnable(true);
        config.getDetail().setNear(5);
        config.getDetail().setFar(50);
        config.getDetail().setFarBirths(0.1f);
        config.getDetail().setHideBeyond(true);
        config.getCull().setEnable(true);
        config.getCull().setAutomatic(true);
        config.getCull().setCullBox(new AABB(-1, -2, -3, 4, 5, 6));
        var read = new VFXConfig();
        read.deserializeNBT(Platform.getFrozenRegistry(), config.serializeNBT(Platform.getFrozenRegistry()));
        near(ctx, "half way", 0.55, read.getDetail().births(27.5), 1e-4);
        near(ctx, "at the end", 0.1, read.getDetail().births(1000), 1e-6);
        ctx.check("hides", read.getDetail().hides(51) && !read.getDetail().hides(49));
        ctx.check("automatic", read.getCull().isEnable() && read.getCull().isAutomatic());
        ctx.check("the box", read.getCull().getCullBox().equals(config.getCull().getCullBox()), config.getCull().getCullBox(), read.getCull().getCullBox());
        var fresh = new VFXConfig();
        ctx.check("nothing of it by itself", fresh.getDetail().births(1e6) == 1 && !fresh.getDetail().hides(1e6) && !fresh.getCull().isAutomatic());
        fresh.getDetail().setEnable(true);
        fresh.getDetail().setNear(9);
        fresh.getDetail().setFar(3);
        near(ctx, "the wrong way round it is a step", 1, fresh.getDetail().births(9), 0);
        near(ctx, "and after it", 0.25, fresh.getDetail().births(9.01), 1e-6);
        for (var key : List.of("", ".density", ".density.tooltip", ".budget", ".budget.tooltip")) {
            ctx.check("translated" + key, I18n.exists("photon.configuration.gpu_particles" + key));
        }
    }

    // ---- births ------------------------------------------------------------------------------

    private static void births(TestContext ctx) {
        near(ctx, "a rate", 100, born(0.25f, system -> system.rate(100), 4), 1);
        near(ctx, "in full", 400, born(1, system -> system.rate(100), 4), 1);
        near(ctx, "a burst rounds up", 3, born(0.25f, system -> system.burst(10), 1), 0);
        near(ctx, "and is never lost", 1, born(0.01f, system -> system.burst(1), 1), 0);
        near(ctx, "but for nothing at all", 0, born(0, system -> system.burst(10).rate(100), 1), 0);
        near(ctx, "two bursts, each on its own", 5, born(0.5f, system -> {
            system.burst(3);
            VFXGraph.setInput(system.graph.addBlock(system.spawn, SpawnBurstBlock.class), "count", 6f);
        }, 1), 0);
        near(ctx, "a spawner that keeps its own", 400, born(0.25f, system -> VFXGraph.setOption(system.rate(100).spawn, SpawnContext.THINS, false), 4), 1);

        try (var sim = new VfxSim(graph -> {
            var parents = new VfxGraphs(graph).capacity(64).burst(4).start(SetAttributeBlock.Lifetime.class, 0.3f);
            VFXGraph.setOption(parents.spawn, SpawnContext.THINS, false);
            var children = new VfxGraphs(graph).capacity(64).start(SetAttributeBlock.Lifetime.class, 100f);
            VFXGraph.setInput(parents.trigger(TriggerBlock.DEATH, children), "count", 5f);
        })) {
            sim.instance.setDetail(0.5f);
            near(ctx, "what particles ask for stays", 20, sim.run(1).particles(1).size(), 0);
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(64).burst(8).start(SetAttributeBlock.Lifetime.class, 100f);
            graph.connect(graph.addNode(DetailNode.class, -200, 0), "detail", graph.addBlock(system.initialize, SetAttributeBlock.Size.class), "value");
        })) {
            sim.instance.setDetail(0.5f);
            var particles = sim.run(0.5).particles();
            near(ctx, "half of them", 4, particles.size(), 0);
            ctx.check("a graph can tell", particles.getFirst().get("size") == 0.5f, 0.5f, particles.getFirst().get("size"));
        }
    }

    private static int born(float detail, Consumer<VfxGraphs> build, double seconds) {
        try (var sim = new VfxSim(graph -> build.accept(new VfxGraphs(graph).capacity(1000).start(SetAttributeBlock.Lifetime.class, 100f)))) {
            sim.instance.setDetail(detail);
            return sim.run(seconds).particles().size();
        }
    }

    // ---- the budget --------------------------------------------------------------------------

    private static void budget(ScenarioBuilder s) {
        s.step("two that take all they can get", ctx -> {
            VfxTest.graph("flood", graph -> new VfxGraphs(graph).capacity(COUNT).rate(COUNT * 4).start(SetAttributeBlock.Lifetime.class, 0.6f)
                    .startBetween(SetAttributeBlock.Position.class, new Vector3f(-1), new Vector3f(1)).start(SetAttributeBlock.Size.class, 0.05f));
            // the farther one first
            for (int away : new int[] {12, 4}) {
                var emitter = VfxTest.emitter(VfxTest.path("flood"));
                // the places of those that died are only taken in the next step: how many there are goes by its length
                emitter.getConfig().setStepRate(60);
                VfxTest.play(ctx, ahead(ctx, away), emitter);
                ctx.put("at " + away, VfxTest.playing());
            }
        }).ticks(30).step("room for both", ctx -> {
            near(ctx, "near", COUNT, alive(ctx, 4), COUNT / 12);
            near(ctx, "far", COUNT, alive(ctx, 12), COUNT / 12);
            LightTestConfig.set(PhotonConfig.INSTANCE.gpuParticleBudget, COUNT * 3 / 2);
        }).ticks(40).step("the farther one goes short", ctx -> {
            near(ctx, "near", COUNT, alive(ctx, 4), COUNT / 12);
            near(ctx, "far", COUNT / 2, alive(ctx, 12), COUNT / 10);
            LightTestConfig.set(PhotonConfig.INSTANCE.gpuParticleBudget, COUNT * 3 / 4);
        }).ticks(40).step("then even the near one", ctx -> {
            near(ctx, "near", COUNT * 3 / 4, alive(ctx, 4), COUNT / 10);
            // it lives on what the near one lets go of
            near(ctx, "far", 0, alive(ctx, 12), COUNT / 10);
            LightTestConfig.set(PhotonConfig.INSTANCE.gpuParticleBudget, 2_000_000);
        }).ticks(40).step("and both are back", ctx -> {
            near(ctx, "near", COUNT, alive(ctx, 4), COUNT / 12);
            near(ctx, "far", COUNT, alive(ctx, 12), COUNT / 12);
            VfxTest.stop();
        }).frames(3);
    }

    private static int alive(TestContext ctx, int away) {
        return VfxSim.particles(ctx.<VFXEmitter>get("at " + away).instance(), 0).size();
    }

    // ---- an effect far away ------------------------------------------------------------------

    private static void distance(ScenarioBuilder s) {
        s.step("three far away", ctx -> {
            VfxTest.graph("steady", graph -> new VfxGraphs(graph).capacity(COUNT).rate(200).start(SetAttributeBlock.Lifetime.class, 100f));
            VfxTest.graph("lamp", graph -> {
                var system = new VfxGraphs(graph, LightOutputContext.class).capacity(COUNT).rate(200).start(SetAttributeBlock.Lifetime.class, 100f);
                VFXGraph.setInput(system.output, "intensity", 10f);
            });
            for (var what : List.of("thins", "hides", "rests")) {
                var emitter = VfxTest.emitter(VfxTest.path(what.equals("hides") ? "lamp" : "steady"));
                var detail = emitter.getConfig().getDetail();
                detail.setEnable(true);
                detail.setNear(3);
                detail.setFar(6);
                detail.setFarBirths(what.equals("thins") ? 0.25f : 1);
                detail.setHideBeyond(!what.equals("thins"));
                emitter.getConfig().setPauseUnseen(what.equals("rests"));
                VfxTest.play(ctx, ahead(ctx, 10), emitter);
                ctx.put(what, VfxTest.playing());
            }
        }).ticks(30).step("remember", ctx -> remember(ctx)).ticks(20).step("what they did", ctx -> {
            near(ctx, "a quarter of the births", 50, since(ctx, "thins"), 8);
            ctx.check("it is drawn", instance(ctx, "thins") != null && draw(ctx, "thins").meshes() == 1);
            near(ctx, "what is hidden goes on", 200, since(ctx, "hides"), 25);
            ctx.check("without a light", !lit(ctx, "hides"));
            ctx.check("what may rest is not drawn", draw(ctx, "rests").meshes() == 0, 0, draw(ctx, "rests").meshes());
            near(ctx, "nor simulated", 0, since(ctx, "rests"), 0);
            var player = ctx.requirePlayer();
            var way = player.getLookAngle().scale(8);
            ctx.put("back", player.position());
            player.setPos(player.position().add(way.x, 0, way.z));
        }).ticks(10).step("remember", ctx -> remember(ctx)).ticks(20).step("closer", ctx -> {
            near(ctx, "all births", 200, since(ctx, "thins"), 25);
            ctx.check("the light is on", lit(ctx, "hides"));
            ctx.check("the one at rest is drawn", draw(ctx, "rests").meshes() == 1, 1, draw(ctx, "rests").meshes());
            near(ctx, "and simulated", 200, since(ctx, "rests"), 25);
            LightTestConfig.set(PhotonConfig.INSTANCE.gpuParticleDensity, 0.5);
        }).ticks(5).step("remember", ctx -> remember(ctx)).ticks(20).step("with half the density", ctx -> {
            near(ctx, "half the births", 100, since(ctx, "thins"), 15);
            LightTestConfig.set(PhotonConfig.INSTANCE.gpuParticleDensity, 1.0);
            ctx.requirePlayer().setPos(ctx.<Vec3>get("back"));
            VfxTest.stop();
        }).frames(3);
    }

    private static VFXInstance instance(TestContext ctx, String what) {
        return ctx.<VFXEmitter>get(what).instance();
    }

    private static VFXOutputDraw draw(TestContext ctx, String what) {
        return ctx.<VFXEmitter>get(what).draws().getFirst();
    }

    private static boolean lit(TestContext ctx, String what) {
        var found = new ArrayList<DynamicLight>();
        ctx.<VFXEmitter>get(what).lights().getFirst().submit(() -> {
            found.add(new DynamicLight());
            return found.getLast();
        });
        return !found.isEmpty();
    }

    private static void remember(TestContext ctx) {
        ctx.put("since", ctx.requirePlayer().tickCount);
        for (var what : List.of("thins", "hides", "rests")) ctx.put(what + " born", born(ctx, what));
    }

    private static int born(TestContext ctx, String what) {
        return VfxSim.particles(instance(ctx, what), 0).size();
    }

    /** In 20 ticks: a busy machine takes some more until it looks again. */
    private static double since(TestContext ctx, String what) {
        int ticks = ctx.requirePlayer().tickCount - ctx.<Integer>get("since");
        return (born(ctx, what) - ctx.<Integer>get(what + " born")) * 20.0 / ticks;
    }

    // ---- outputs -----------------------------------------------------------------------------

    private static void drawing(ScenarioBuilder s) {
        s.step("quads close by, meshes far away", ctx -> {
            var graph = VfxTest.graph("ranges", made -> {
                var system = made.system().capacity(COUNT);
                system.spawn(SpawnBurstBlock.class).input("count", (float) COUNT);
                system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
                system.start(SetAttributeBlock.Size.class).between(0.05f, 0.4f);
                system.start(SetAttributeBlock.Position.class).between(new Vector3f(-6), new Vector3f(6));
                system.output(QuadOutputContext.class).option(OutputContext.FARTHEST, 5f);
                system.output(QuadOutputContext.class).option(OutputContext.NEAREST, 5f).option(OutputContext.CULL, true)
                        .option(OutputContext.SORT, OutputContext.SORT_OFF);
                system.output(QuadOutputContext.class).option(OutputContext.NEAREST, 3f).option(OutputContext.FARTHEST, 7f)
                        .option(OutputContext.SORT, OutputContext.SORT_FAR_FIRST);
                system.output(MeshOutputContext.class).option(MeshOutputContext.MESH_BY, MeshOutputContext.SCREEN_SIZE)
                        .option(MeshOutputContext.SIZES, new Vector4f(SIZES))
                        .material(new TextureMaterial(ResourceLocation.parse("minecraft:textures/block/magenta_glazed_terracotta.png")), BlendMode.Preset.OPAQUE)
                        .look(look -> look.setModel(new MeshData(meshes(4))));
                // two that hand over to one another bit by bit
                system.output(QuadOutputContext.class).option(OutputContext.FARTHEST, 13f).option(OutputContext.SPREAD, 1f);
                system.output(QuadOutputContext.class).option(OutputContext.NEAREST, 13f).option(OutputContext.SPREAD, 1f)
                        .option(OutputContext.SORT, OutputContext.SORT_OFF);
                system.output(MeshOutputContext.class).option(MeshOutputContext.MESH_BY, MeshOutputContext.SCREEN_SIZE)
                        .option(MeshOutputContext.SIZES, new Vector4f(SIZES)).option(OutputContext.SPREAD, 1f)
                        .look(look -> look.setModel(new MeshData(meshes(4))));
            });
            VfxTest.play(ctx, ahead(ctx, 7), VfxTest.emitter(graph));
            ctx.put("ranges", VfxTest.playing());
        }).ticks(5).screenshot("ranges").step("who is drawn", ctx -> {
            int all = count(ctx, distance -> true);
            near(ctx, "all are there", COUNT, all, 0);
            near(ctx, "up to five blocks", count(ctx, distance -> distance < 5), drawn(ctx, 0, 0), 1);
            int beyond = count(ctx, distance -> distance >= 5);
            ctx.check("from there on, those in view", drawn(ctx, 1, 0) > beyond / 4 && drawn(ctx, 1, 0) < beyond, "some of " + beyond, drawn(ctx, 1, 0));
            near(ctx, "between two", count(ctx, distance -> distance >= 3 && distance < 7), drawn(ctx, 2, 0), 2);
            ctx.check("four meshes", output(ctx, 3).meshes() == 4, 4, output(ctx, 3).meshes());
            int sum = 0;
            for (int mesh = 0; mesh < 4; mesh++) {
                near(ctx, "as large as mesh " + mesh + " is for", expected(ctx, mesh), drawn(ctx, 3, mesh), 3);
                sum += drawn(ctx, 3, mesh);
            }
            near(ctx, "each has just one", COUNT, sum, 0);
            near(ctx, "each is drawn by one of two outputs", COUNT, drawn(ctx, 4, 0) + drawn(ctx, 5, 0), 0);
            // each changes over somewhere between two thirds and twice the distance
            bitByBit(ctx, "with distance", p -> 13 / away(ctx, p), drawn(ctx, 4, 0));
            near(ctx, "each has one of the meshes", COUNT, IntStream.range(0, 4).map(mesh -> drawn(ctx, 6, mesh)).sum(), 0);
            bitByBit(ctx, "to the next mesh", p -> share(ctx, p) / SIZES.get(1), drawn(ctx, 6, 0) + drawn(ctx, 6, 1));
            output(ctx, 3).renderer().model.set(new MeshData(meshes(2)));
        }).frames(4).step("with two of them", ctx -> {
            near(ctx, "the first", expected(ctx, 0), drawn(ctx, 3, 0), 3);
            near(ctx, "the second", expected(ctx, 1), drawn(ctx, 3, 1), 3);
            output(ctx, 3).renderer().model.set(new MeshData(meshes(6)));
        }).frames(4).step("more than there are sizes for", ctx -> {
            near(ctx, "are left out", 4, output(ctx, 3).meshes(), 0);
            output(ctx, 3).renderer().model.set(new MeshData(meshes(1)));
        }).frames(4).step("a single one", ctx -> {
            near(ctx, "is for all", COUNT, drawn(ctx, 3, 0), 0);
            VfxTest.stop();
        });
    }

    private static MultiMeshModelSource meshes(int count) {
        var meshes = new MultiMeshModelSource();
        // the first says how large a particle is
        for (int i = 0; i < count; i++) {
            meshes.addSource(new ObjModelSource(ResourceLocation.parse(i % 2 == 0 ? "photon:models/cube.obj" : "photon:models/sphere.obj")), 1);
        }
        return meshes;
    }

    private static VFXOutputDraw output(TestContext ctx, int index) {
        var emitter = ctx.<VFXEmitter>get("ranges");
        var id = emitter.instance().program().systems().getFirst().system().outputs().get(index).id();
        return emitter.draws().stream().filter(draw -> draw.output().id().equals(id)).findFirst().orElseThrow();
    }

    /** @param inside how far a particle is within the bounds of the output: at once it would be drawn from 1 on, now it can be from a half to one and a half */
    private static void bitByBit(TestContext ctx, String what, ToDoubleFunction<VfxSim.Particle> inside, int drawn) {
        var particles = VfxSim.particles(instance(ctx, "ranges"), 0);
        var chances = particles.stream().mapToDouble(p -> Math.clamp(inside.applyAsDouble(p) - 0.5, 0, 1)).toArray();
        double off = 4 * Math.sqrt(Arrays.stream(chances).map(p -> p * (1 - p)).sum());
        near(ctx, "as luck has it " + what, Arrays.stream(chances).sum(), drawn, off);
        long atOnce = particles.stream().filter(p -> inside.applyAsDouble(p) > 1).count();
        ctx.log(what + ": %.0f expected, %d at once, %d drawn, +- %.0f".formatted(Arrays.stream(chances).sum(), atOnce, drawn, off));
        ctx.check("not all at once " + what, Math.abs(atOnce - drawn) > off, "other than " + atOnce + " +- " + off, drawn);
    }

    private static int drawn(TestContext ctx, int output, int mesh) {
        var arguments = output(ctx, output).arguments(mesh);
        return arguments == null ? 0 : VfxSim.read(arguments).getInt(4);
    }

    private static int count(TestContext ctx, DoublePredicate distance) {
        return (int) VfxSim.particles(instance(ctx, "ranges"), 0).stream().filter(p -> distance.test(away(ctx, p))).count();
    }

    private static double away(TestContext ctx, VfxSim.Particle p) {
        var at = ctx.<VFXEmitter>get("ranges").getWorldPosition(new Vector3d());
        var eye = ctx.mc().gameRenderer.getMainCamera().getPosition();
        return new Vector3d(p.get("position", 0), p.get("position", 1), p.get("position", 2)).add(at).distance(eye.x, eye.y, eye.z);
    }

    private static int expected(TestContext ctx, int mesh) {
        double from = SIZES.get(mesh), to = mesh == 0 ? Double.MAX_VALUE : SIZES.get(mesh - 1);
        return (int) VfxSim.particles(instance(ctx, "ranges"), 0).stream().filter(p -> {
            double share = share(ctx, p);
            return share >= from && share < to;
        }).count();
    }

    /** Of the height of the picture. */
    private static double share(TestContext ctx, VfxSim.Particle p) {
        float reach = new ObjModelSource(ResourceLocation.parse("photon:models/cube.obj")).getMesh().reach();
        float zoom = ctx.mc().gameRenderer.getProjectionMatrix(ctx.mc().options.fov().get()).m11();
        return p.get("size") * reach * zoom / away(ctx, p);
    }

    private static BlockPos ahead(TestContext ctx, double blocks) {
        var player = ctx.requirePlayer();
        return BlockPos.containing(player.getEyePosition().add(new Vec3(player.getLookAngle().x, 0, player.getLookAngle().z).normalize().scale(blocks)));
    }

    private static void near(TestContext ctx, String what, double expected, double got, double off) {
        ctx.check(what, Math.abs(expected - got) <= off, expected + " +- " + off, got);
    }
}
