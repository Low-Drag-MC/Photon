package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.beam.BeamEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.BeamParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

/** With fixed light off, particles below the world's zero height are lit by the block they are in and not the next one up. */
@LDLRegisterClient(name = "particle_light", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class ParticleLightScenario implements UIScenario {
    /** The block the particles are in, two under the glowstone. */
    private static volatile BlockPos cell;

    @Override
    public void define(ScenarioBuilder s) {
        s.server("hang a glowstone in the air below zero", sc -> {
                    var player = sc.player();
                    var at = player.blockPosition().relative(player.getDirection(), 4);
                    cell = new BlockPos(at.getX(), Math.min(at.getY() + 2, -10), at.getZ());
                    sc.level().setBlockAndUpdate(cell.above(2), Blocks.GLOWSTONE.defaultBlockState());
                })
                .timeoutMs(20_000)
                .waitUntil("its light arrived", ctx -> blockLight(ctx, cell.above()) == 14 && blockLight(ctx, cell) == 13)
                .step("play one of each emitter there", ParticleLightScenario::play)
                .ticks(10)
                .step("each is lit by the block it is in", ctx -> {
                    var level = ctx.requirePlayer().level();
                    int expected = LevelRenderer.getLightCoords(level, cell);
                    ctx.check("the block above is lit differently", LevelRenderer.getLightCoords(level, cell.above()) != expected,
                            "not " + expected, LevelRenderer.getLightCoords(level, cell.above()));
                    int seen = 0;
                    for (var object : ctx.<BlockEffectExecutor>get("executor").getRuntime().objects.values()) {
                        if (object instanceof ParticleEmitter emitter) {
                            for (var queue : emitter.getParticles().values()) {
                                for (var particle : queue) {
                                    if (!(particle instanceof TileParticle tile)) continue;
                                    check(ctx, emitter.config.isParallelUpdate() ? "parallel particle" : "particle", expected, tile.getRealLight(0));
                                    seen++;
                                }
                            }
                        } else if (object instanceof TrailEmitter emitter) {
                            check(ctx, "trail", expected, ((TrailParticle) particle(TrailEmitter.class, "trailParticle", emitter)).getRealLight(0));
                            seen++;
                        } else if (object instanceof BeamEmitter emitter) {
                            check(ctx, "beam", expected, ((BeamParticle) particle(BeamEmitter.class, "beamParticle", emitter)).getRealLight(0));
                            seen++;
                        }
                    }
                    ctx.check("all four were there", seen == 4, 4, seen);
                })
                .teardown("stop the effect", ctx -> {
                    var executor = ctx.<BlockEffectExecutor>get("executor");
                    if (executor != null && executor.getRuntime() != null) executor.getRuntime().destroy(true);
                })
                .teardownServer("take the glowstone away", sc -> {
                    if (cell != null) sc.level().setBlockAndUpdate(cell.above(2), Blocks.AIR.defaultBlockState());
                    cell = null;
                });
    }

    private static void play(TestContext ctx) {
        var trail = new TrailEmitter();
        trail.config.lights.setEnable(false);
        var beam = new BeamEmitter();
        beam.getConfig().lights.setEnable(false);
        var fx = new FX();
        fx.getFxData().objects().addAll(List.of(particles(false), particles(true), trail, beam));
        var executor = new BlockEffectExecutor(fx, ctx.requirePlayer().level(), cell);
        executor.setAllowMulti(true);
        ctx.put("executor", executor);
        executor.start();
    }

    private static IFXObject particles(boolean parallel) {
        var emitter = new ParticleEmitter();
        emitter.config.setLooping(true);
        emitter.config.setParallelUpdate(parallel);
        emitter.config.setSimulationSpace(ParticleConfig.Space.Local);
        emitter.config.setStartLifetime(NumberFunction.constant(200));
        emitter.config.setStartSpeed(NumberFunction.constant(0));
        emitter.config.setMaxParticles(1);
        emitter.config.shape.setEnable(false);
        emitter.config.lights.setEnable(false);
        return emitter;
    }

    private static void check(TestContext ctx, String what, int expected, int light) {
        ctx.check(what, light == expected, Integer.toHexString(expected), Integer.toHexString(light));
    }

    private static int blockLight(TestContext ctx, BlockPos pos) {
        return ctx.requirePlayer().level().getBrightness(LightLayer.BLOCK, pos);
    }

    private static Object particle(Class<?> owner, String name, Object emitter) {
        try {
            var field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(emitter);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
