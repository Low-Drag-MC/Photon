package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

/** The "guardian" graph through one of its rounds, and with someone standing in it. */
@LDLRegisterClient(name = "vfx_guardian", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxGuardianScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    /** Seconds into the round. */
    private static final float[] MOMENTS = {1.8f, 3.6f, 5f, 6.4f, 7.7f, 8f, 9.5f};
    private static final float[] END = {15.8f, 16.3f, 16.8f, 18.2f, 19.6f};

    @Override
    public void define(ScenarioBuilder s) {
        s.step("what it costs", ctx -> VfxCost.listen()).step("no shader pack", ctx -> LightTestConfig.selectShaderPack(null))
                .server("build the site", sc -> {
                    var level = sc.level();
                    var origin = LightSite.claim(sc.player()).above(40);
                    ORIGIN.set(origin);
                    level.setDayTime(14500);
                    for (var pos : BlockPos.betweenClosed(origin.offset(-14, -1, -14), origin.offset(14, 10, 14))) {
                        boolean floor = pos.getY() < origin.getY();
                        var tile = (pos.getX() + pos.getZ() & 1) == 0 ? Blocks.POLISHED_DEEPSLATE : Blocks.DEEPSLATE_TILES;
                        level.setBlock(pos, (floor ? tile : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(level, origin.getX() + 3.6, origin.getY() + 1.1, origin.getZ() + 7.2, 156, -4);
                })
                .serverTicks(40)
                .ticks(20)
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null
                        && !ctx.level().getBlockState(ORIGIN.get().offset(14, -1, 14)).isAir())
                .step("play", ctx -> {
                    VfxTest.glError();
                    VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(BuiltinResourceProvider.TYPE.createFullPath("guardian")));
                });
        for (var moment : MOMENTS) at(s, moment, "guardian_%04.1f".formatted(moment));
        s.step("it stands", VfxGuardianScenario::stands);
        s.server("someone walks in", sc -> {
            var origin = ORIGIN.get();
            var stand = EntityType.ARMOR_STAND.create(sc.level());
            if (stand == null) return;
            stand.moveTo(origin.getX() + 0.8, origin.getY(), origin.getZ() + 1.3, 0, 0);
            sc.level().addFreshEntity(stand);
        });
        at(s, 12.5f, "guardian_visitor");
        s.server("and leaves", sc -> visitors(sc.level()).forEach(Entity::discard));
        at(s, 13.8f, "guardian_visitor_left");
        for (var moment : END) {
            at(s, moment, "guardian_%04.1f".formatted(moment));
            s.step("where they are at " + moment, VfxGuardianScenario::whereabouts);
        }
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    VfxTest.clean();
                    LightTestConfig.restore();
                })
                .server("put the player back", sc -> {
                    var origin = ORIGIN.get();
                    visitors(sc.level()).forEach(Entity::discard);
                    for (var pos : BlockPos.betweenClosed(origin.offset(-14, -1, -14), origin.offset(14, 10, 14))) {
                        sc.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    LightSite.release(sc.player());
                });
    }

    private static void whereabouts(TestContext ctx) {
        var dust = VfxSim.particles(VfxTest.playing().instance(), 0);
        int below = 0, lost = 0, far = 0;
        for (var p : dust) {
            float x = p.get("position", 0), y = p.get("position", 1), z = p.get("position", 2);
            if (!Float.isFinite(x + y + z)) lost++;
            else if (y < -0.52f) below++;
            else if (Math.abs(x) + Math.abs(y) + Math.abs(z) > 30) far++;
        }
        ctx.log(dust.size() + " grains, below the ground " + below + ", not a number " + lost + ", far away " + far);
        ctx.check("the ground holds them", below + lost + far == 0, 0, below + lost + far);
    }

    private static void at(ScenarioBuilder s, float moment, String name) {
        s.waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                .screenshot(name);
    }

    private static List<ArmorStand> visitors(net.minecraft.world.level.Level level) {
        return level.getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(24));
    }

    private static void stands(TestContext ctx) {
        var problems = VFXPrograms.get(BuiltinResourceProvider.TYPE.createFullPath("guardian")).program().problems();
        ctx.check("builds", problems.isEmpty(), List.of(), problems);
        var instance = VfxTest.playing().instance();
        ctx.log(instance.alive() + " alive");
        var dust = VfxSim.particles(instance, 0);
        ctx.check("every grain is there", dust.size() == 200_000, 200_000, dust.size());
        double speed = VfxSim.max(dust, p -> new Vector3f(p.get("velocity", 0), p.get("velocity", 1), p.get("velocity", 2)).length());
        ctx.log("fastest grain " + speed);
        long still = dust.stream().filter(p -> new Vector3f(p.get("velocity", 0), p.get("velocity", 1), p.get("velocity", 2)).length() < 0.1f).count();
        ctx.check("they are in their places", still > 195_000, "> 195000", still);
    }
}
