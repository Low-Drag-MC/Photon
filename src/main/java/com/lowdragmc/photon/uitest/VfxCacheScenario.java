package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.bake.Rehearsal;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.cache.CacheFile;
import com.lowdragmc.photon.client.vfx.cache.CacheLibrary;
import com.lowdragmc.photon.client.vfx.cache.CacheRecorder.Settings;
import com.lowdragmc.photon.client.vfx.cache.CacheRecorder;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** What particles did, written down and shown again: at any moment, somewhere else, over and over. */
@LDLRegisterClient(name = "vfx_cache", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxCacheScenario implements UIScenario {
    private static final float RATE = 30;
    private static final ResourceLocation FILE = LDLib2.id("vfx_cache/uitest" + CacheFile.SUFFIX);
    private static final VFXPose HERE = new VFXPose(new Matrix4f(), new Vector3d());

    /** Something recorded, shown at the moments that are asked for. */
    private static final class Player implements AutoCloseable {
        private final VFXInstance instance;
        private VFXPose pose = HERE;
        private boolean spawning = true;

        private Player(IResourcePath graph, SimulationCache cache) {
            instance = new VFXInstance(VFXPrograms.identified(VFXPrograms.get(graph)).program(), new CacheLibrary.Loaded(cache));
            instance.reset(1);
        }

        private List<Particle> at(double time) {
            return at(time, 0);
        }

        private List<Particle> at(double time, int system) {
            instance.advance(time, pose, spawning);
            VFXScheduler.flush();
            return VfxSim.particles(instance, system);
        }

        @Override
        public void close() {
            instance.close();
        }
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "bake").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("listen for mistakes", ctx -> VfxTest.watchGl())
                .step("over and over", VfxCacheScenario::loops)
                .step("longer lives than the loop", VfxCacheScenario::ribbons)
                .step("once, from later on", VfxCacheScenario::once)
                .step("turned, scaled and elsewhere", VfxCacheScenario::spaces)
                .step("no new ones", VfxCacheScenario::stopped)
                .step("fewer of them", VfxCacheScenario::fewer)
                .step("what never dies", VfxCacheScenario::staying)
                .step("a grid", VfxCacheScenario::grids)
                .step("one system follows another", VfxCacheScenario::handles)
                .step("events", VfxCacheScenario::events)
                .step("what cannot be recorded", VfxCacheScenario::problems)
                .step("smoke goes along", VfxCacheScenario::smoke)
                .step("water", VfxCacheScenario::water)
                .step("skipped to in the editor", VfxCacheScenario::skipped)
                .step("no mistakes", ctx -> ctx.check("in OpenGL", VfxTest.glError() == 0, 0, VfxTest.glError()));

        s.step("an effect with a cache", ctx -> {
                    prepare(ctx);
                    VfxTest.play(ctx, ahead(ctx), cached());
                })
                .ticks(30)
                .step("shows it", ctx -> {
                    var instance = VfxTest.playing().instance();
                    ctx.check("the cache", instance.cache() != null);
                    ctx.check("its particles", VfxSim.particles(instance, 0).size() > 20, "> 20", VfxSim.particles(instance, 0).size());
                    ctx.check("and says how many", instance.alive() > 20, "> 20", instance.alive());
                    ctx.check("nothing can be sent", !instance.send("OnPlay", 1, null, Map.of()));
                })
                .screenshot("cached")
                .step("read anew", ctx -> {
                    VfxTest.stop();
                    CacheLibrary.INSTANCE.onResourceManagerReload(ctx.mc().getResourceManager());
                    VfxTest.play(ctx, ahead(ctx), cached());
                })
                .waitUntil("it begins", ctx -> VfxTest.playing() != null && VfxTest.playing().instance() != null)
                .step("not without it", ctx -> ctx.check("the cache", VfxTest.playing().instance().cache() != null))
                .step("without the file", ctx -> forget())
                .ticks(10)
                .step("it is simulated", ctx -> ctx.check("no cache", VfxTest.playing().instance().cache() == null && VfxTest.playing().instance().alive() > 0))
                .step("water", ctx -> {
                    VfxTest.stop();
                    write(record(ctx, emitter(VfxTest.path("cache_water")), new Settings(0, 30, RATE, true)));
                    var emitter = cached();
                    emitter.getConfig().setGraph(VfxTest.path("cache_water"));
                    VfxTest.play(ctx, ahead(ctx), emitter);
                })
                .ticks(20)
                .step("it is drawn", ctx -> ctx.check("from the cache", VfxTest.playing().instance().cache() != null && VfxTest.playing().instance().alive() > 4000))
                .screenshot("water")
                .step("the first again", ctx -> {
                    VfxTest.stop();
                    forget();
                    VfxTest.play(ctx, ahead(ctx), cached());
                })
                .step("a file that is none", ctx -> {
                    write("not at all".getBytes());
                    CacheLibrary.INSTANCE.refresh(FILE);
                })
                .ticks(10)
                .step("it is simulated still", ctx -> ctx.check("no cache", VfxTest.playing().instance().cache() == null && VfxTest.playing().instance().alive() > 0))
                .step("the file again", ctx -> write(record(ctx, emitter(VfxTest.path("cache_world")), new Settings(0, 40, RATE, true))))
                .ticks(10)
                .step("it shows that", ctx -> ctx.check("the cache", VfxTest.playing().instance().cache() != null))
                .step("switched off", ctx -> VfxTest.playing().getConfig().getCache().setEnable(false))
                .ticks(5)
                .step("it is simulated again", ctx -> ctx.check("no cache", VfxTest.playing().instance().cache() == null))
                .step("one that ends", ctx -> {
                    VfxTest.stop();
                    write(record(ctx, emitter(VfxTest.path("cache_world")), new Settings(0, 20, RATE, false)));
                    VfxTest.play(ctx, ahead(ctx), cached());
                })
                .ticks(10)
                .step("goes on until then", ctx -> ctx.check("it is there", VfxTest.playing().instance() != null && !VfxTest.playing().instance().isOver()))
                .waitUntil("is over", ctx -> VfxTest.playing().instance() == null || VfxTest.playing().instance().isOver())
                .step("no mistakes", ctx -> ctx.check("in OpenGL", VfxTest.glError() == 0, 0, VfxTest.glError()))
                .teardown("clean up", ctx -> {
                    VfxTest.unwatchGl();
                    VfxTest.clean();
                    forget();
                });
    }

    /** For {@link #cached}. */
    static void prepare(TestContext ctx) {
        write(record(ctx, emitter(stream("cache_world", system -> { })), new Settings(0, 40, RATE, true)));
    }

    static void forget() {
        file().delete();
        CacheLibrary.INSTANCE.refresh(FILE);
    }

    /** Forty a second that fly straight on from the middle, each its own way and for its own time. */
    private static IResourcePath stream(String name, Consumer<VfxGraphs> more) {
        return VfxTest.graph(name, graph -> more.accept(flying(new VfxGraphs(graph))));
    }

    private static VfxGraphs flying(VfxGraphs system) {
        return system.capacity(256).rate(40).startBetween(SetAttributeBlock.Lifetime.class, 0.4f, 1.4f)
                .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-1, 1, -1), new Vector3f(1, 3, 1));
    }

    private static VFXEmitter emitter(IResourcePath graph) {
        return VfxTest.emitter(graph);
    }

    static VFXEmitter cached() {
        var emitter = emitter(VfxTest.path("cache_world"));
        emitter.getConfig().getCache().setFile(FILE);
        emitter.getConfig().getCache().setEnable(true);
        return emitter;
    }

    private static FX effect(VFXEmitter emitter) {
        var fx = new FX();
        fx.getFxData().objects().add(emitter);
        return fx;
    }

    private static CacheRecorder recorded(VFXEmitter emitter, VFXConfig config, Settings settings) {
        var recorder = new CacheRecorder(effect(emitter), config, 3, null, settings);
        while (!recorder.isDone()) recorder.advance();
        recorder.close();
        return recorder;
    }

    private static SimulationCache record(TestContext ctx, VFXEmitter emitter, Settings settings) {
        var recorder = recorded(emitter, emitter.getConfig(), settings);
        ctx.require("it is recorded: " + recorder.getProblem(), recorder.getResult() != null);
        return recorder.getResult();
    }

    /** From where it was born to where it is: how far that is from what its age and velocity say. */
    private static double astray(Particle p, VFXPose pose) {
        var from = pose.localToWorld().getTranslation(new Vector3f());
        double off = 0;
        for (int i = 0; i < 3; i++) off = Math.max(off, Math.abs(p.get("position", i) - from.get(i) - p.get("velocity", i) * p.get("age")));
        return off;
    }

    /**
     * Goes through it in small steps: nobody is anywhere but on its way, comes from nowhere or goes before its time.
     *
     * @return the fewest there were once it had begun
     */
    private static int flows(TestContext ctx, String what, Player player, double from, double to, Consumer<List<Particle>> each) {
        double step = 1 / 90.0, astray = 0;
        int nowhere = 0, early = 0, late = 0, fewest = Integer.MAX_VALUE;
        Map<Integer, Particle> before = null;
        for (double time = from; time < to; time += step) {
            var particles = player.at(time);
            var now = new HashMap<Integer, Particle>();
            for (var p : particles) {
                now.put((int) p.get("particleId"), p);
                astray = Math.max(astray, astray(p, player.pose));
                if (p.get("age") > p.get("lifetime") + 1e-3) late++;
            }
            if (before != null) {
                for (var p : now.entrySet()) {
                    var was = before.get(p.getKey());
                    double born = was == null ? 0 : was.get("age") + step;
                    if (was == null ? p.getValue().get("age") > 1 / RATE + step + 1e-3 : Math.abs(p.getValue().get("age") - born) > 2e-3) nowhere++;
                }
                for (var was : before.entrySet()) {
                    if (!now.containsKey(was.getKey()) && was.getValue().get("age") + step < was.getValue().get("lifetime") - 2e-3) early++;
                }
                fewest = Math.min(fewest, now.size());
            }
            each.accept(particles);
            before = now;
        }
        ctx.log(what + ": astray by " + astray + ", at least " + fewest);
        ctx.check(what + ": each on its way", astray < 5e-3, "< 0.005", astray);
        ctx.check(what + ": none out of nowhere", nowhere == 0, 0, nowhere);
        ctx.check(what + ": none gone early", early == 0, 0, early);
        ctx.check(what + ": none stays on", late == 0, 0, late);
        return fewest;
    }

    private static void loops(TestContext ctx) {
        var graph = stream("cache_loop", system -> { });
        var cache = record(ctx, emitter(graph), new Settings(0, 40, RATE, true));
        ctx.check("sixty frames", cache.frames() == 60 && cache.loops() && cache.duration() == 2, 60, cache.frames());
        try (var player = new Player(graph, cache)) {
            // forty a second for nine tenths of one
            int fewest = flows(ctx, "a loop", player, 1 / 90.0, 6.2, particles -> { });
            ctx.check("full from the start", fewest > 22, "about 36", fewest);
            var first = player.at(7).stream().mapToInt(Particle::slot).sorted().toArray();
            var again = player.at(9).stream().mapToInt(Particle::slot).sorted().toArray();
            ctx.check("the same a loop later", java.util.Arrays.equals(first, again), first.length, again.length);
        }
        var half = record(ctx, emitter(graph), new Settings(0, 40, 15, true));
        ctx.check("half as many frames", half.frames() == 30 && half.duration() == 2 && half.bytes() < cache.bytes() * 0.7, "< " + cache.bytes(), half.bytes());
    }

    /** A ribbon goes by the numbers of its points: the oldest has the lowest, whichever time round it is from. */
    private static void ribbons(TestContext ctx) {
        var graph = VfxTest.graph("cache_ribbon", g -> flying(new VfxGraphs(g, RibbonOutputContext.class)));
        var cache = record(ctx, emitter(graph), new Settings(0, 15, RATE, true));
        try (var player = new Player(graph, cache)) {
            int wrong = 0, fewest = Integer.MAX_VALUE;
            for (double time = 0.01; time < 3; time += 0.037) {
                var particles = new ArrayList<>(player.at(time));
                particles.sort((a, b) -> Float.compare(a.get("particleId"), b.get("particleId")));
                for (int i = 1; i < particles.size(); i++) {
                    if (particles.get(i).get("age") > particles.get(i - 1).get("age") + 1e-3) wrong++;
                }
                ctx.require("each has a slot", VfxSim.distinct(particles, Particle::slot));
                fewest = Math.min(fewest, particles.size());
            }
            ctx.check("in order", wrong == 0, 0, wrong);
            ctx.check("with those of the time before", fewest > 22, "about 36", fewest);
        }
    }

    private static void once(TestContext ctx) {
        var graph = stream("cache_once", system -> { });
        var cache = record(ctx, emitter(graph), new Settings(30, 40, RATE, false));
        ctx.check("one more frame than it lasts", cache.frames() == 61 && cache.duration() == 2, 61, cache.frames());
        try (var player = new Player(graph, cache)) {
            int fewest = flows(ctx, "once", player, 1 / 90.0, 1.99, particles -> { });
            ctx.check("under way from the start", fewest > 22, "about 36", fewest);
            ctx.check("it goes on", !player.instance.isOver());
            int last = player.at(2.01).size();
            ctx.check("then it is over", player.instance.isOver());
            ctx.check("and stands still", last > 22 && player.at(30).size() == last, last, player.at(31).size());
        }
    }

    private static void spaces(TestContext ctx) {
        var recordedAt = new Quaternionf().rotationXYZ(0.3f, 1.1f, -0.7f);
        var pose = new VFXPose(new Matrix4f().translate(3, -2, 1).rotateXYZ(-0.5f, 0.2f, 2).scale(1.5f), new Vector3d(5000, 64, -300));
        for (var space : VFXSpace.values()) {
            var graph = stream("cache_space", system -> system.space(space.id()));
            var emitter = emitter(graph);
            emitter.transform().localPosition(new Vector3f(1, 2, 3));
            emitter.transform().localRotation(recordedAt);
            emitter.transform().localScale(new Vector3f(2));
            var cache = record(ctx, emitter, new Settings(0, 40, RATE, true));
            try (var player = new Player(graph, cache)) {
                player.pose = space == VFXSpace.LOCAL ? HERE : pose;
                var back = player.pose.localToWorld().invert(new Matrix4f());
                flows(ctx, space.id(), player, 1 / 90.0, 3, particles -> {
                    for (var p : particles) {
                        var v = back.transformDirection(new Vector3f(p.get("velocity", 0), p.get("velocity", 1), p.get("velocity", 2)));
                        ctx.require("its velocity is one it was born with: " + v,
                                Math.abs(v.x) < 1.01f && v.y > 0.99f && v.y < 3.01f && Math.abs(v.z) < 1.01f);
                    }
                });
            }
        }
    }

    /** It is not recorded, but what feeds it is. */
    private static void smoke(TestContext ctx) {
        for (float lifetime : new float[]{0.4f, 100}) {
            var graph = VfxTest.graph("cache_smoke", g -> {
                var system = VfxSmokeScenario.calm(g).start(SetAttributeBlock.Lifetime.class, lifetime);
                VfxSmokeScenario.set(system, SmokeOutputContext.DISSIPATION, 5f);
                VfxSmokeScenario.set(system, SmokeOutputContext.COOLING, 5f);
            });
            var cache = record(ctx, emitter(graph), new Settings(0, 12, RATE, false));
            try (var player = new Player(graph, cache)) {
                double most = 0, soon = 0;
                for (int i = 1; i <= 24; i++) {
                    player.at(i * 0.025);
                    double now = new VfxSmokeScenario.Cells(smokeOf(player).smoke()).sum(3);
                    most = Math.max(most, now);
                    if (i == 14) soon = now;
                }
                try (var skipping = new Player(graph, cache)) {
                    skipping.at(14 * 0.025);
                    double now = new VfxSmokeScenario.Cells(smokeOf(skipping).smoke()).sum(3);
                    ctx.check("as much of it when that is skipped to, with particles that live for " + lifetime, Math.abs(now - soon) < soon * 0.15, soon, now);
                }
                Objects.requireNonNull(GpuDevice.get()).finishReadbacks();
                ctx.check("fed by particles that live for " + lifetime, most > 100, "> 100", most);
                player.at(0.65);
                Objects.requireNonNull(GpuDevice.get()).finishReadbacks();
                boolean stays = lifetime < 1;
                ctx.check(stays ? "it is still there when they are gone" : "it ends with them", player.instance.isOver() != stays, !stays, player.instance.isOver());
                for (int i = 27; i <= 100; i++) player.at(i * 0.025);
                Objects.requireNonNull(GpuDevice.get()).finishReadbacks();
                ctx.check("then all is over", player.instance.isOver());
            }
        }
    }

    /** The drops are the liquid, so it is recorded as any particles are. */
    private static void water(TestContext ctx) {
        var graph = VfxTest.graph("cache_water", g ->
                VFXGraph.setOption(VfxLiquidViewsScenario.pool(g, LiquidBlock.LIQUID, 8192, 1).update.getBlocks().getLast(), LiquidBlock.OUTSIDE, LiquidBlock.STAY));
        var cache = record(ctx, emitter(graph), new Settings(0, 30, RATE, false));
        try (var player = new Player(graph, cache)) {
            var first = player.at(0.05);
            var later = player.at(0.9);
            double fallen = VfxSim.mean(first, p -> p.get("position", 1)) - VfxSim.mean(later, p -> p.get("position", 1));
            ctx.check("all of it", later.size() == 8192, 8192, later.size());
            ctx.check("it falls apart", fallen > 0.15, "> 0.15", fallen);
        }
    }

    private static SmokeGrid smokeOf(Player player) {
        var system = player.instance.systems().getFirst();
        return system.smoke(system.program().system().outputs().getFirst());
    }

    private static void stopped(TestContext ctx) {
        var graph = stream("cache_stopped", system -> { });
        try (var player = new Player(graph, record(ctx, emitter(graph), new Settings(0, 40, RATE, true)))) {
            player.at(3);
            player.spawning = false;
            for (double time = 3.1; time < 4.3; time += 0.1) {
                double since = time - 3;
                double youngest = VfxSim.min(player.at(time), p -> p.get("age"));
                ctx.require("none is younger than " + since + ": " + youngest, Double.isNaN(youngest) || youngest > since - 0.04);
            }
            ctx.check("the last one is there", !player.instance.isOver());
            ctx.check("until it is gone", player.at(4.5).isEmpty() && player.instance.isOver());
            player.spawning = true;
            ctx.check("and it can begin again", player.at(5).size() > 20 && !player.instance.isOver());
        }
    }

    private static void fewer(TestContext ctx) {
        var graph = stream("cache_fewer", system -> { });
        try (var player = new Player(graph, record(ctx, emitter(graph), new Settings(0, 40, RATE, true)))) {
            int all = player.at(1).size();
            player.instance.setDetail(0.4f);
            int[] most = {0};
            flows(ctx, "fewer", player, 1.1, 5, particles -> most[0] = Math.max(most[0], particles.size()));
            ctx.check("less than all", most[0] > 6 && most[0] < all * 0.75, "about " + all * 0.4, most[0]);
        }
        var many = VfxTest.graph("cache_many", g -> flying(new VfxGraphs(g)).capacity(4096).rate(2000));
        var cache = record(ctx, emitter(many), new Settings(0, 40, RATE, false));
        LightTestConfig.set(PhotonConfig.INSTANCE.gpuParticleBudget, 1000);
        try (var player = new Player(many, cache)) {
            int[] most = {0};
            flows(ctx, "as many as the player allows for", player, 1, 1.9, particles -> most[0] = Math.max(most[0], particles.size()));
            ctx.check("no more than about that", most[0] > 800 && most[0] < 1100, "about 1000", most[0]);
        } finally {
            LightTestConfig.restore();
        }
    }

    private static void staying(TestContext ctx) {
        var graph = VfxTest.graph("cache_staying", g -> new VfxGraphs(g).capacity(64).burst(20).start(SetAttributeBlock.Lifetime.class, 1000f)
                .startBetween(SetAttributeBlock.Position.class, new Vector3f(-1), new Vector3f(1)));
        var emitter = emitter(graph);
        var recorder = recorded(emitter, emitter.getConfig(), new Settings(10, 20, RATE, true));
        ctx.check("it says so", recorder.getJumping() == 20, 20, recorder.getJumping());
        try (var player = new Player(graph, recorder.getResult())) {
            for (double time : new double[]{0.1, 0.99, 1.01, 5}) {
                ctx.check("all of them at " + time, player.at(time).size() == 20, 20, player.instance.alive());
            }
        }
    }

    private static void grids(TestContext ctx) {
        var graph = VfxTest.graph("cache_grid", g -> {
            var grid = g.system().grid(24, 1, 16, new Vector3f(3, 1, 2));
            grid.update(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("", "size:FLOAT age:FLOAT", "size = age;"));
            grid.output(SurfaceOutputContext.class);
        });
        try (var player = new Player(graph, record(ctx, emitter(graph), new Settings(0, 40, RATE, true)))) {
            for (float detail : new float[]{1, 0.3f}) {
                player.instance.setDetail(detail);
                for (double time : new double[]{0.4, 1, 1.7}) {
                    var cells = player.at(time + (detail < 1 ? 2 : 0));
                    ctx.check("all of its cells at " + time + ", whatever the detail", cells.size() == 24 * 16, 24 * 16, cells.size());
                    int astray = 0;
                    for (var cell : cells) {
                        float x = (cell.slot() % 24 + 0.5f) * 0.125f - 1.5f, z = (cell.slot() / 24 + 0.5f) * 0.125f - 1;
                        if (Math.abs(cell.get("position", 0) - x) > 1e-3 || Math.abs(cell.get("position", 2) - z) > 1e-3) astray++;
                    }
                    ctx.check("each in its place", astray == 0, 0, astray);
                }
            }
        }
    }

    /** Particles that keep the handle of one of another system. */
    private static IResourcePath followers(boolean drawn) {
        return VfxTest.graph("cache_followers", graph -> {
            var leaders = flying(new VfxGraphs(graph));
            VFXGraph.setOption(leaders.initialize, InitializeContext.NAME, "leaders");
            var followers = new VfxGraphs(graph).capacity(256).rate(60).start(SetAttributeBlock.Lifetime.class, 0.8f);
            var id = graph.addNode(GetAttributeNode.class, -500, 0);
            VFXGraph.setOption(id, AttributeOption.ATTRIBUTE, "particleId");
            var pick = other(graph);
            graph.connect(id, "value", pick, "index");
            var keep = graph.addBlock(followers.initialize, SetAttributeBlock.Any.class);
            VFXGraph.setOption(keep, AttributeOption.ATTRIBUTE, "customData0");
            graph.connect(pick, "handle", keep, "value");
            var handle = graph.addNode(GetAttributeNode.class, -500, 100);
            VFXGraph.setOption(handle, AttributeOption.ATTRIBUTE, "customData0");
            var found = other(graph);
            VFXGraph.setOption(found, OtherParticleNode.BY, OtherParticleNode.HANDLE);
            graph.connect(handle, "value", found, "handle");
            var use = graph.addBlock(drawn ? followers.output : followers.update, SetAttributeBlock.Any.class);
            VFXGraph.setOption(use, AttributeOption.ATTRIBUTE, "customData1");
            graph.connect(found, "value", use, "value");
        });
    }

    private static com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel other(VFXGraph graph) {
        var node = graph.addNode(OtherParticleNode.class, -300, 0);
        VFXGraph.setOption(node, OtherParticleNode.SYSTEM, "leaders");
        VFXGraph.setOption(node, AttributeOption.ATTRIBUTE, "particleId");
        return node;
    }

    private static void handles(TestContext ctx) {
        var graph = followers(false);
        var emitter = emitter(graph);
        var recorder = recorded(emitter, emitter.getConfig(), new Settings(20, 40, RATE, false));
        ctx.check("nothing is lost", !recorder.losesOthers());
        try (var player = new Player(graph, recorder.getResult())) {
            // just after a frame: until the next one some lose whom they follow
            for (double time = 1e-5; time < 1.9; time += 5 / (double) RATE) {
                var leaders = new HashMap<Integer, Integer>();
                for (var leader : player.at(time, 0)) leaders.put(leader.slot(), (int) leader.get("particleId"));
                int found = 0, wrong = 0;
                for (var follower : VfxSim.particles(player.instance, 1)) {
                    float slot = follower.get("customData0", 0), id = follower.get("customData0", 1);
                    if (slot != (int) slot || id != (int) id) wrong++;
                    var leader = leaders.get((int) slot);
                    if (leader == null || leader != id) continue;
                    found++;
                    if (Math.abs(follower.get("customData1") - id) > 0.1) wrong++;
                }
                ctx.require("they know whom they follow: " + found + " do, " + wrong + " are wrong", found > 10 && wrong == 0);
            }
        }
        var drawn = emitter(followers(true));
        ctx.check("a loop loses them", recorded(drawn, drawn.getConfig(), new Settings(0, 40, RATE, true)).losesOthers());
    }

    private static void events(TestContext ctx) {
        var graph = VfxTest.graph("cache_events", g -> {
            var system = new VfxGraphs(g).capacity(64).rate(10).start(SetAttributeBlock.Lifetime.class, 0.5f)
                    .start(SetAttributeBlock.Velocity.class, new Vector3f(0, 4, 0));
            var out = g.addContext(OutputEventContext.class, 300, 0);
            g.connect(system.each(TriggerBlock.class), TriggerBlock.EVENT, out, VFXContext.FLOW_IN);
        });
        var cache = record(ctx, emitter(graph), new Settings(10, 40, RATE, true));
        ctx.check("in the cache", Math.abs(cache.events().size() - 20) <= 1, 20, cache.events().size());
        try (var player = new Player(graph, cache)) {
            // on its side: up is west, and twice as fast
            player.pose = new VFXPose(new Matrix4f().rotateZ((float) Math.PI / 2).scale(2), new Vector3d(100, 64, 0));
            var heard = new ArrayList<VFXEvent>();
            player.instance.listen("OnOutput", heard::add);
            for (double time = 0.05; time < 6.01; time += 0.05) player.at(time);
            VFXScheduler.flush();
            ctx.check("every time round", Math.abs(heard.size() - cache.events().size() * 3) <= 1, cache.events().size() * 3, heard.size());
            double off = heard.stream().mapToDouble(event -> event.position().distance(100 - 4, 64, 0)).max().orElse(9);
            ctx.check("where they died", off < 0.3, "< 0.3", off);
            var velocity = heard.getFirst().vector("velocity");
            ctx.check("as fast as they were", velocity.distance(-8, 0, 0) < 0.01, "-8, 0, 0", velocity);
            heard.clear();
            player.instance.setSilent(true);
            player.at(9);
            player.instance.setSilent(false);
            VFXScheduler.flush();
            ctx.check("none for what is skipped", heard.isEmpty(), 0, heard.size());
            player.spawning = false;
            for (double time = 9.05; time < 12; time += 0.05) player.at(time);
            ctx.check("and only of what was left", heard.size() >= 3 && heard.size() <= 6, "about 5", heard.size());
        }
    }

    private static void problems(TestContext ctx) {
        var settings = new Settings(0, 10, RATE, false);
        var nothing = emitter(VfxTest.graph("cache_nothing", graph -> new VfxGraphs(graph)));
        problem(ctx, "nothing", recorded(nothing, nothing.getConfig(), settings));
        problem(ctx, "no_emitter", recorded(nothing, emitter(VfxTest.path("cache_nothing")).getConfig(), settings));
        var missing = emitter(BuiltinResourceProvider.TYPE.createFullPath("uitest_never_there"));
        problem(ctx, "no_graph", recorded(missing, missing.getConfig(), settings));
        // over before its particles begin
        var late = emitter(VfxTest.path("cache_nothing"));
        late.getConfig().setLooping(false);
        late.getConfig().setDuration(5);
        problem(ctx, "nothing", recorded(late, late.getConfig(), new Settings(100, 10, RATE, true)));
    }

    private static void problem(TestContext ctx, String expected, CacheRecorder recorder) {
        var why = recorder.getProblem() != null && recorder.getProblem().getContents() instanceof TranslatableContents text ? text.getKey() : null;
        ctx.check(expected, recorder.getResult() == null && ("photon.vfx.cache." + expected).equals(why), expected, why);
    }

    /** A cache is not played through to get somewhere: it is there at once. */
    private static void skipped(TestContext ctx) {
        var graph = stream("cache_world", system -> { });
        var cache = record(ctx, emitter(graph), new Settings(0, 40, RATE, true));
        write(cache);
        try (var stage = new Rehearsal(effect(cached()), 5, null); var player = new Player(graph, cache)) {
            stage.play(130);
            var emitter = (VFXEmitter) stage.runtime().objects.values().stream().filter(VFXEmitter.class::isInstance).findFirst().orElseThrow();
            emitter.updateFrame(1);
            VFXScheduler.flush();
            ctx.require("it has the cache", emitter.instance() != null && emitter.instance().cache() != null);
            var there = ages(VfxSim.particles(emitter.instance(), 0));
            double best = Double.MAX_VALUE;
            // when exactly it began is its own affair
            for (int tick = 126; tick <= 131; tick++) {
                var expected = ages(player.at(tick / 20.0));
                if (expected.length != there.length) continue;
                double off = 0;
                for (int i = 0; i < there.length; i++) off = Math.max(off, Math.abs(there[i] - expected[i]));
                best = Math.min(best, off);
            }
            ctx.check("the same particles", best < 1e-3, "< 0.001", best);
        }
    }

    private static double[] ages(List<Particle> particles) {
        return particles.stream().mapToDouble(p -> p.get("age")).sorted().toArray();
    }

    private static BlockPos ahead(TestContext ctx) {
        var player = ctx.requirePlayer();
        return BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(6)));
    }

    private static File file() {
        return new File(LDLib2.getAssetsDir(), FILE.getNamespace() + "/" + FILE.getPath());
    }

    private static void write(SimulationCache cache) {
        try {
            Files.createDirectories(file().getParentFile().toPath());
            try (var out = Files.newOutputStream(file().toPath())) {
                CacheFile.write(cache, out);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        CacheLibrary.INSTANCE.refresh(FILE);
    }

    private static void write(byte[] bytes) {
        try {
            Files.write(file().toPath(), bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
