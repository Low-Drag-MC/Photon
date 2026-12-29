package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;

/** Smoke that gets larger cells while the graphics card has no time for it, and goes on with what it was. */
@LDLRegisterClient(name = "vfx_smoke_budget", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSmokeBudgetScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    private static final double SECONDS = 4;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon").requiresWorld(true).scenarioTimeoutMs(150_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("as much time as it likes", ctx -> {
            LightTestConfig.selectShaderPack(null);
            LightTestConfig.set(PhotonConfig.INSTANCE.gpuSmokeTime, 0.0);
            LightTestConfig.set(PhotonConfig.INSTANCE.gpuSmokeDetail, 1.0);
            VfxTest.save("smoke", VFXPresets.all().get("smoke").get());
            VfxTest.glError();
        }).server("in front of it", sc -> {
            var origin = LightSite.claim(sc.player()).above(40);
            ORIGIN.set(origin);
            sc.player().getAbilities().flying = true;
            sc.player().onUpdateAbilities();
            sc.player().teleportTo(sc.player().serverLevel(), origin.getX() + 0.5, origin.getY() + 1, origin.getZ() - 7.5, 0, 0);
        }).serverTicks(10).step("smoke", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VfxTest.path("smoke"))))
                .waitUntil("it has filled its box", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= SECONDS)
                .screenshot("fine")
                .step("no time at all", ctx -> {
                    ctx.put("cells", grid().width);
                    watch(ctx);
                    LightTestConfig.set(PhotonConfig.INSTANCE.gpuSmokeTime, 0.001);
                }).timeoutMs(20_000).waitUntil("larger cells", ctx -> {
                    watch(ctx);
                    return grid().width <= ctx.<Integer>get("cells") * 0.45;
                }).screenshot("coarse")
                .step("time again", ctx -> LightTestConfig.set(PhotonConfig.INSTANCE.gpuSmokeTime, 100.0))
                .timeoutMs(40_000).waitUntil("as fine as it was", ctx -> {
                    watch(ctx);
                    return grid().width == ctx.<Integer>get("cells");
                }).screenshot("fine_again")
                .step("the player wants less", ctx -> LightTestConfig.set(PhotonConfig.INSTANCE.gpuSmokeDetail, 0.5))
                .waitUntil("right away", ctx -> {
                    watch(ctx);
                    return grid().width <= ctx.<Integer>get("cells") * 0.55;
                })
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    VfxTest.clean();
                    LightTestConfig.restore();
                }).server("put the player back", sc -> LightSite.release(sc.player()));
    }

    /** Once a frame: whenever the cells have changed there is as much smoke in them as there was a frame before. */
    private static void watch(TestContext ctx) {
        int cells = grid().width;
        double amount = amount();
        if (ctx.get("width") != null && ctx.<Integer>get("width") != cells) {
            double before = ctx.<Double>get("amount");
            ctx.check("as much in %s as in %s cells".formatted(cells, ctx.get("width")), Math.abs(amount / before - 1) < 0.08, before, amount);
        }
        ctx.put("width", cells);
        ctx.put("amount", amount);
    }

    private static SmokeGrid grid() {
        var system = VfxTest.playing().instance().systems().getFirst();
        return system.smoke(system.program().system().outputs().getFirst());
    }

    private static double amount() {
        var grid = grid();
        return new VfxSmokeScenario.Cells(grid.smoke()).sum(3) * Math.pow(grid.place().cell, 3);
    }
}
