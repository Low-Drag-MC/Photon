package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXPreviewTool;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import static com.lowdragmc.photon.uitest.VfxEditing.emitters;
import static com.lowdragmc.photon.uitest.VfxEditing.view;

/** The game goes on while the driver is busy with the shaders of a graph, and nothing of an effect is lost by that. */
@LDLRegisterClient(name = "vfx_building", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxBuildingScenario implements UIScenario {
    private static final int BORN = 40;

    @Override
    public void define(ScenarioBuilder s) {
        s.step("nobody waits", ctx -> {
            VFXProgram.setWaiting(false);
            VFXProgram.hold(true);
        });
        late(s);
        gone(s);
        replaced(s);
        preloaded(s);
        edited(s);
        s.teardown("clean up", ctx -> {
            VFXProgram.hold(false);
            VFXProgram.setWaiting(true);
            ctx.mc().setScreen(null);
            VfxTest.clean();
        });
    }

    /** One that is over before it is there. */
    private static void late(ScenarioBuilder s) {
        s.step("play a short one", ctx -> {
            var emitter = VfxTest.emitter(burst("short", BORN));
            emitter.getConfig().setDuration(5);
            emitter.getConfig().setLooping(false);
            VfxTest.play(ctx, ahead(ctx), emitter);
        }).ticks(15).step("it is not there yet", ctx -> {
            ctx.check("no instance", VfxTest.playing().instance() == null);
            ctx.check("but on its way", VfxTest.playing().isAlive());
            VFXProgram.hold(false);
        });
        begun(s);
        s.ticks(4).step("nothing is missing", ctx -> {
            var instance = VfxTest.playing().instance();
            equal(ctx, "born", BORN, instance.alive());
            ctx.check("as old as if it had been there", instance.clock() > 0.9, "> 0.9 s", instance.clock());
        });
    }

    private static void gone(ScenarioBuilder s) {
        s.step("play another", ctx -> {
            VFXProgram.hold(true);
            VfxTest.play(ctx, ahead(ctx), VfxTest.emitter(burst("gone", BORN)));
        }).ticks(5).step("stop it", ctx -> {
            var emitter = VfxTest.playing();
            emitter.remove(true);
            ctx.check("gone", !emitter.isAlive() && emitter.instance() == null);
            VFXProgram.hold(false);
        }).ticks(5);
    }

    private static void replaced(ScenarioBuilder s) {
        s.step("play one more", ctx -> VfxTest.play(ctx, ahead(ctx), VfxTest.emitter(burst("replaced", BORN))));
        begun(s);
        s.step("save it with more", ctx -> {
            ctx.put("instance", VfxTest.playing().instance());
            VFXProgram.hold(true);
            burst("replaced", BORN * 2);
        }).ticks(10).step("the old one plays on", ctx -> {
            var instance = VfxTest.playing().instance();
            ctx.check("the same", instance == ctx.<VFXInstance>get("instance"));
            equal(ctx, "alive", BORN, instance.alive());
            VFXProgram.hold(false);
        }).waitUntil("the new one takes over", ctx -> {
            var instance = VfxTest.playing().instance();
            return instance != null && instance != ctx.<VFXInstance>get("instance") && instance.alive() == BORN * 2;
        }).step("stop", ctx -> VfxTest.stop());
    }

    private static void preloaded(ScenarioBuilder s) {
        s.step("preload one", ctx -> {
            VFXProgram.hold(true);
            var effect = VfxTest.effect("building", VfxTest.emitter(burst("preloaded", BORN)));
            ctx.put("preload", FXHelper.preload(effect));
        }).ticks(20).step("not done", ctx -> {
            ctx.check("still at it", !ctx.<CompletableFuture<FX>>get("preload").isDone());
            VFXProgram.hold(false);
        }).waitUntil("done", ctx -> ctx.<CompletableFuture<FX>>get("preload").isDone()).step("play it", ctx -> {
            // what is not ready now never gets there
            VFXProgram.hold(true);
            ctx.check("all of it is built", VFXPrograms.get(VfxTest.path("preloaded")).program().isReady());
            VfxTest.play(ctx, ahead(ctx), ctx.<CompletableFuture<FX>>get("preload").join());
        }).ticks(6).screenshot("preloaded").step("at once", ctx -> {
            var instance = VfxTest.playing().instance();
            equal(ctx, "alive", BORN, instance == null ? 0 : instance.alive());
            ctx.check("drawn", VfxTest.playing().draws().stream().allMatch(draw -> draw.meshes() > 0));
            VfxTest.stop();
            VFXProgram.hold(false);
        });
    }

    private static void edited(ScenarioBuilder s) {
        VfxEditing.open(s, "building", () -> burst(BORN), StylesheetManager.ORE_MERGED);
        s.waitUntil("the preview plays", ctx -> alive(ctx) == BORN).step("change it", ctx -> {
            ctx.put("shown", preview(ctx).getShown());
            VFXProgram.hold(true);
            view(ctx).edit(() -> {
                VFXGraph.setInput(emitters(ctx).getFirst().sources().getFirst().getBlocks().getFirst(), "count", BORN * 2f);
                // another number alone would only be handed on
                VFXGraph.setOption(emitters(ctx).getFirst().initialize(), InitializeContext.CAPACITY, 1000 + ThreadLocalRandom.current().nextInt(9000));
            });
        }).ticks(20).screenshot("compiling").step("what was there plays on", ctx -> {
            ctx.check("the same", preview(ctx).getShown() == ctx.get("shown"));
            equal(ctx, "alive", BORN, alive(ctx));
            said(ctx, true);
            VFXProgram.hold(false);
        }).waitUntil("the new one", ctx -> alive(ctx) == BORN * 2).ticks(2).step("nothing left to wait for", ctx -> said(ctx, false));
    }

    // ---- tools -------------------------------------------------------------------------------

    private static void begun(ScenarioBuilder s) {
        s.waitUntil("it plays", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().alive() > 0);
    }

    private static IResourcePath burst(String name, int count) {
        return VfxTest.save(name, burst(count));
    }

    /** Of a size no driver has met before. */
    private static VFXGraph burst(int count) {
        var graph = new VFXGraph(false);
        new VfxGraphs(graph).capacity(1000 + ThreadLocalRandom.current().nextInt(9000)).burst(count).start(SetAttributeBlock.Lifetime.class, 30f);
        return graph;
    }

    private static VFXPreviewTool preview(TestContext ctx) {
        return view(ctx).getPreviewTool();
    }

    private static int alive(TestContext ctx) {
        var instance = preview(ctx).instance();
        return instance == null ? 0 : instance.alive();
    }

    private static void said(TestContext ctx, boolean expected) {
        var text = VfxEditing.text("photon.vfx.preview.building");
        boolean said = !ctx.query().type(TextElement.class).visible().where(element -> ((TextElement) element).getText().getString().contains(text)).list().isEmpty();
        ctx.check("the user is told", said == expected, expected, said);
    }

    private static void equal(TestContext ctx, String what, Object expected, Object actual) {
        ctx.check(what, expected.equals(actual), expected, actual);
    }

    private static BlockPos ahead(TestContext ctx) {
        var player = ctx.requirePlayer();
        var look = player.getLookAngle();
        return BlockPos.containing(player.position().add(new Vec3(look.x, 0, look.z).normalize().scale(8)));
    }
}
