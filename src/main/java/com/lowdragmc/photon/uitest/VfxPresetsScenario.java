package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphLogger;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Plays every graph Photon brings along the way it comes, for a look at each of them. */
@LDLRegisterClient(name = "vfx_presets", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxPresetsScenario implements UIScenario {
    private static final long NIGHT = 14500;

    /** How far away, how high above the ground and after how many ticks it is looked at. */
    private record View(double away, double up, int ticks, long time) {
    }

    private static final Map<String, View> VIEWS = Map.of(
            "fire", new View(4, 0, 60, NIGHT),
            "explosion", new View(9, 0.5, 7, 6000),
            "fireworks", new View(22, 0, 70, NIGHT),
            "snow", new View(10, 0, 160, 6000),
            "rain", new View(9, 0, 50, 6000),
            "vortex", new View(9, 0, 100, NIGHT),
            "ribbons", new View(6, 1.5, 60, NIGHT),
            "flock", new View(12, 0, 100, 6000),
            "mesh_dust", new View(6, 1.5, 60, NIGHT),
            "missile_swarm", new View(16, 0, 45, NIGHT));

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(900_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> LightTestConfig.selectShaderPack(null))
                .step("each is the same once it was saved", ctx -> VFXPresets.all().forEach((name, preset) -> {
                    var registry = Platform.getFrozenRegistry();
                    var saved = preset.get().graphModel.serializeNBT(registry);
                    var graph = new VFXGraph(false);
                    graph.graphModel.deserializeNBT(registry, saved);
                    ctx.check(name, saved.equals(graph.graphModel.serializeNBT(registry)));
                    var log = new GraphLogger();
                    graph.onGraphChanged(log);
                    ctx.check(name + " has nothing to complain about", log.getEntries().isEmpty(), List.of(), log.getEntries());
                }))
                // half way between two places that positions in the world are counted from: what takes them for the middle of the effect shows
                .server("look ahead", sc -> sc.player().teleportTo(sc.level(), 8, sc.player().getY(), 8, 0, -5)).ticks(10);
        var chosen = System.getProperty("photon.vfx.presets");
        for (var name : chosen == null ? VFXPresets.all().keySet() : List.of(chosen.split(","))) {
            var view = VIEWS.getOrDefault(name, new View(5, 0.5, 30, NIGHT));
            s.server("time of day", sc -> sc.level().setDayTime(view.time)).ticks(3);
            s.step(name, ctx -> play(ctx, name, view)).timeoutMs(20_000).ticks(view.ticks).screenshot("preset_" + name);
            if (name.equals("explosion")) s.ticks(14).screenshot("preset_explosion_later");
            s.step(name + " plays", ctx -> check(ctx, name));
        }
        s.teardown("clean up", ctx -> {
            VfxTest.clean();
            LightTestConfig.restore();
        });
    }

    private static void play(TestContext ctx, String name, View view) {
        VfxTest.stop();
        VfxTest.glError();
        var player = ctx.requirePlayer();
        var look = player.getLookAngle();
        var at = player.position().add(new Vec3(look.x, 0, look.z).normalize().scale(view.away)).add(0, view.up, 0);
        VfxTest.play(ctx, BlockPos.containing(at), VfxTest.emitter(VFXPresets.path(name)));
    }

    private static void check(TestContext ctx, String name) {
        var problems = VFXPrograms.get(VFXPresets.path(name)).program().problems();
        ctx.check(name + " builds", problems.isEmpty(), List.of(), problems);
        var emitter = VfxTest.playing();
        // shades of something that does not move are not to be seen
        boolean some = !name.equals("afterimage");
        ctx.check(name + (some ? " has particles" : " waits"), emitter.instance() != null && emitter.instance().alive() > 0 == some);
        ctx.log(name + ": " + emitter.instance().alive() + " alive");
        var systems = emitter.instance().systems();
        for (int i = 0; i < systems.size(); i++) {
            var system = systems.get(i).program().system();
            var middle = system.space() == VFXSpace.LOCAL ? new Vector3f()
                    : emitter.instance().latestPose().localToWorld().getTranslation(new Vector3f());
            var particles = VfxSim.particles(emitter.instance(), i);
            // one that is always in the middle has no position to keep
            if (particles.isEmpty() || !particles.getFirst().values().containsKey("position")) continue;
            double away = VfxSim.max(particles,
                    p -> middle.distance(p.get("position", 0), p.get("position", 1), p.get("position", 2)));
            // the scanner's points are as far away as its rays reach, the cave is long, and swords come out of the sky
            double most = switch (name) {
                case "lidar" -> 41;
                case "swimming_cells" -> 60;
                case "holy_swords" -> 90;
                default -> 35;
            };
            ctx.check(name + ", system " + i + " is around its object", away < most, most, away);
        }
        ctx.check("looks as the graph says", emitter.getConfig().getOutputs().isEmpty());
        ctx.check(name + " without an error in OpenGL", VfxTest.glError() == 0);
    }
}
