package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import net.minecraft.core.BlockPos;

/** The graph a new VFX object plays, from the library to the screen and to its end. */
@LDLRegisterClient(name = "vfx_basic", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxBasicScenario implements UIScenario {

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> LightTestConfig.selectShaderPack(null))
                .step("look ahead", ctx -> ctx.requirePlayer().setXRot(0))
                .frames(10)
                .step("the graph builds", ctx -> {
                    ctx.log("device: " + GpuDevice.unsupportedReason());
                    ctx.require("this machine can run it", GpuDevice.isSupported());
                    var entry = VFXPrograms.get(VFXConfig.defaultGraph());
                    ctx.require("it is in the library", entry != null);
                    ctx.check("without problems", entry.program().problems().isEmpty(), "none",
                            entry.program().problems());
                    VfxTest.glError();
                })
                .screenshot("empty")
                .step("play it", ctx -> {
                    var player = ctx.requirePlayer();
                    var at = BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(4)));
                    ctx.put("emitter", VfxTest.playing(VfxTest.play(ctx, at.below(), VfxTest.emitter(VFXConfig.defaultGraph()))));
                })
                .timeoutMs(20_000)
                .waitUntil("particles live", ctx -> emitter(ctx).instance() != null && emitter(ctx).instance().alive() > 0)
                .ticks(40)
                .screenshot("playing")
                .step("they are there, and on screen", ctx -> {
                    int alive = emitter(ctx).instance().alive();
                    // 80 a second that live 1.2 to 1.8 seconds
                    ctx.check("as many as rate and lifetime make", alive >= 100 && alive <= 140, "about 120", alive);
                    ctx.check("nothing went wrong in OpenGL", VfxTest.glError() == 0);
                    var before = ScreenshotCompare.load(ctx, "empty");
                    var after = ScreenshotCompare.load(ctx, "playing");
                    ctx.require("both captures are readable", before != null && after != null);
                    var diff = after.diff(before, 12, after.middle(0.8));
                    ctx.check("they show", diff.count() > 1000, "over 1000 pixels", diff.count() + " in " + diff.box());
                })
                .step("let it run out", ctx -> emitter(ctx).remove(false))
                .timeoutMs(20_000)
                .waitUntil("its buffers are gone", ctx -> emitter(ctx).instance() == null)
                .teardown("clean up", ctx -> {
                    VfxTest.clean();
                    LightTestConfig.restore();
                });
    }

    private static VFXEmitter emitter(TestContext ctx) {
        return ctx.get("emitter");
    }
}
