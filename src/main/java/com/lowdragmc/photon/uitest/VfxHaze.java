package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.HazeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import com.lowdragmc.photon.client.vfx.render.WorldHaze;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

/** What haze does to the fog of the world. */
final class VfxHaze {
    private static final Vector3f COLOR = new Vector3f(0.6f, 0.3f, 0.1f);
    private static Fog now = new Fog(), before = new Fog();
    private static final Consumer<ViewportEvent.RenderFog> DISTANCE = VfxHaze::seen;
    private static final Consumer<ViewportEvent.ComputeFogColor> TINT = event -> now.color = new Vector3f(event.getRed(), event.getGreen(), event.getBlue());
    private static float atNight;

    private static final class Fog {
        private float start, end, skyEnd;
        private Vector3f color = new Vector3f();
    }

    private VfxHaze() {
    }

    private static void seen(ViewportEvent.RenderFog event) {
        if (event.getMode() == FogRenderer.FogMode.FOG_SKY) {
            now.skyEnd = event.getFarPlaneDistance();
        } else {
            now.start = event.getNearPlaneDistance();
            now.end = event.getFarPlaneDistance();
        }
    }

    private static void at(ScenarioBuilder s, double away) {
        s.server("%.1f blocks away".formatted(away), sc -> {
            var at = Vec3.atCenterOf(VfxBlastsScenario.ORIGIN.get()).add(0, 2, -away);
            sc.player().teleportTo(sc.level(), at.x, at.y - sc.player().getEyeHeight(), at.z, 0, 0);
        }).ticks(16);
    }

    private static double away() {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(Vec3.atCenterOf(VfxBlastsScenario.ORIGIN.get()).add(0, 2, 0));
    }

    /** How much there is of it that far from its middle, with a radius of 8 and an edge of 4. */
    private static double share(double away) {
        double t = Math.clamp((8 - away) / 4, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static void check(TestContext ctx, double thick) {
        ctx.log("%.2f away: from %.1f to %.1f, sky %.1f, color %.2f %.2f %.2f; without from %.1f to %.1f".formatted(away(), now.start, now.end, now.skyEnd,
                now.color.x, now.color.y, now.color.z, before.start, before.end));
        near(ctx, "that thick", thick, WorldHaze.thickness(), 0.002);
        near(ctx, "begins", now.end * (before.start / before.end + (0.2 - before.start / before.end) * thick), now.start, 0.3);
        near(ctx, "ends", 1 / (1 / before.end + (0.1 - 1 / before.end) * thick), now.end, 0.3);
        near(ctx, "hides the sky", 1 / (1 / before.skyEnd + (0.1 - 1 / before.skyEnd) * thick), now.skyEnd, 0.3);
        near(ctx, "red", before.color.x + (COLOR.x - before.color.x) * thick, now.color.x, 0.01);
        near(ctx, "blue", before.color.z + (COLOR.z - before.color.z) * thick, now.color.z, 0.01);
    }

    private static void haze(ScenarioBuilder s, String name, int count, float strength, String light) {
        haze(s, name, count, strength, light, graph -> { });
    }

    private static void haze(ScenarioBuilder s, String name, int count, float strength, String light, Consumer<VFXGraph> more) {
        s.step(name, ctx -> {
            VfxTest.graph("haze", graph -> {
                var system = new VfxGraphs(graph, HazeOutputContext.class).capacity(4).burst(count).start(SetAttributeBlock.Lifetime.class, 1000f)
                        .start(SetAttributeBlock.Position.class, new Vector3f(0, 2, 0)).start(SetAttributeBlock.Color.class, new HDRColor(COLOR.x, COLOR.y, COLOR.z, strength, 1));
                VFXGraph.setOption(system.output, OutputContext.LIGHTING, light);
                more.accept(graph);
                for (var each : Map.of("radius", 8f, "edge", 4f, "begins", 2f, "sight", 10f).entrySet()) VFXGraph.setInput(system.output, each.getKey(), each.getValue());
            });
            VfxTest.play(ctx, VfxBlastsScenario.ORIGIN.get(), VfxTest.emitter(VfxTest.path("haze")));
        }).timeoutMs(20_000).waitUntil("it is there", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() > 0.5);
    }

    private static void gone(ScenarioBuilder s) {
        s.step("stop", ctx -> VfxTest.stop()).ticks(4).step("as before", ctx -> check(ctx, 0));
    }

    /** Beyond the end of the fog. */
    private static void lamp(VFXGraph graph, BlendMode.Preset blend) {
        var system = new VfxGraphs(graph).capacity(1).burst(1).start(SetAttributeBlock.Lifetime.class, 1000f).start(SetAttributeBlock.Size.class, 6f)
                .start(SetAttributeBlock.Position.class, new Vector3f(0, 2, 14)).start(SetAttributeBlock.Color.class, new HDRColor(0.2f, 0.9f, 0.3f, 0.8f, 1));
        VFXGraph.setOption(system.output, OutputContext.LOOK, OutputLook.defaultValue().with(new TextureMaterial(KilaTextures.WHITE), blend));
    }

    /** Pixels it changes. */
    private static int seen(TestContext ctx, BlendMode.Preset blend, String how) {
        var without = ScreenshotCompare.load(ctx, "none" + how);
        return without.diff(ScreenshotCompare.load(ctx, blend.name().toLowerCase() + how), 12, without.middle(0.5)).count();
    }

    private static void lamps(ScenarioBuilder s) {
        for (float strength : new float[]{1, 0}) {
            haze(s, "nothing but haze", 1, strength, OutputContext.LIGHT_FULL);
            s.ticks(4).screenshot(strength == 0 ? "none_clear" : "none_fog");
            gone(s);
        }
        for (var blend : List.of(BlendMode.Preset.ADDITIVE, BlendMode.Preset.MULTIPLY)) {
            for (float strength : new float[]{1, 0}) {
                var name = blend.name().toLowerCase() + (strength == 0 ? "_clear" : "_fog");
                haze(s, name, 1, strength, OutputContext.LIGHT_FULL, graph -> lamp(graph, blend));
                s.ticks(4).screenshot(name);
                gone(s);
            }
            s.step("faded to nothing", ctx -> {
                int clear = seen(ctx, blend, "_clear"), fog = seen(ctx, blend, "_fog");
                ctx.check("seen without fog", clear > 5000, "> 5000", clear);
                ctx.check("not with it", fog < 200, "< 200", fog);
            });
        }
    }

    static void script(ScenarioBuilder s) {
        s.step("watch the fog", ctx -> {
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, ViewportEvent.RenderFog.class, DISTANCE);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, ViewportEvent.ComputeFogColor.class, TINT);
        });
        at(s, 0.5);
        s.step("the fog of the world", ctx -> {
            before = now;
            now = new Fog();
        });
        haze(s, "haze", 1, 1, OutputContext.LIGHT_FULL);
        s.step("in the middle", ctx -> check(ctx, 1)).screenshot("haze_middle");
        at(s, 6);
        s.step("at its edge", ctx -> {
            ctx.check("half in it", share(away()) > 0.3 && share(away()) < 0.7, "about 0.5", share(away()));
            check(ctx, share(away()));
        });
        at(s, 9);
        s.step("outside", ctx -> check(ctx, 0));
        gone(s);
        at(s, 0.5);
        lamps(s);
        haze(s, "two thin ones", 2, 0.5f, OutputContext.LIGHT_FULL);
        s.step("add up", ctx -> check(ctx, 0.75));
        gone(s);
        haze(s, "lit by the world", 1, 1, OutputContext.LIGHT_WORLD);
        s.step("at night", ctx -> atNight = now.color.x).server("day", sc -> sc.level().setDayTime(6000)).ticks(50).step("by day", ctx -> {
            ctx.log("red at night %.3f, by day %.3f".formatted(atNight, now.color.x));
            ctx.check("dark at night", atNight < COLOR.x * 0.25, "< " + COLOR.x * 0.25, atNight);
            near(ctx, "as it is by day", COLOR.x, now.color.x, 0.02);
        }).server("night", sc -> sc.level().setDayTime(18000)).step("stop", ctx -> VfxTest.stop());
        s.teardown("nobody watches", ctx -> {
            NeoForge.EVENT_BUS.unregister(DISTANCE);
            NeoForge.EVENT_BUS.unregister(TINT);
        });
    }
}
