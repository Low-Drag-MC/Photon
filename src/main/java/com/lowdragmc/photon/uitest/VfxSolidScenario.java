package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.ParticleQueueRenderType;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3f;

/** Outputs of one emitter that are drawn before water and glass, next to others that are not. */
@LDLRegisterClient(name = "vfx_solid", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSolidScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    private static final int RED = 0, GREEN = 1;

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no error so far", ctx -> VfxTest.glError())
                .server("build the site", sc -> {
                    var level = sc.level();
                    var origin = LightSite.claim(sc.player()).above(40);
                    ORIGIN.set(origin);
                    for (var pos : BlockPos.betweenClosed(origin.offset(-6, 0, -6), origin.offset(6, 6, 4))) {
                        var there = pos.getY() == origin.getY() || pos.getZ() == origin.getZ() + 4 ? Blocks.BLACK_CONCRETE
                                : pos.getZ() == origin.getZ() - 1 ? Blocks.WHITE_STAINED_GLASS : Blocks.AIR;
                        level.setBlock(pos, there.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(level, origin.getX() + 0.5, origin.getY() + 1, origin.getZ() - 3.5, 0, 0);
                })
                .serverTicks(20)
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null && ctx.level().getBlockState(ORIGIN.get().offset(6, 6, 4)).is(Blocks.BLACK_CONCRETE))
                .ticks(20).screenshot("solid_none");
        show(s, "both", true);
        s.step("one of them is seen behind the glass", ctx -> {
            ctx.check("it is among the solid ones", ParticleQueueRenderType.OPAQUE_QUEUE.hasQueuedParticles());
            ctx.check("red", seen(ctx, "both", RED) > 2000, "over 2000", seen(ctx, "both", RED));
            ctx.check("both of them are drawn once", VfxTest.playing().instance() != null && VfxTest.playing().instance().alive() == 2);
        });
        show(s, "neither", false);
        s.step("a translucent one is not", ctx -> {
            ctx.check("red", seen(ctx, "neither", RED) < 100, "under 100", seen(ctx, "neither", RED));
            ctx.check("none is solid", !ParticleQueueRenderType.OPAQUE_QUEUE.hasQueuedParticles());
        });
        show(s, "again", true);
        s.server("take the glass away", sc -> {
            for (var pos : BlockPos.betweenClosed(ORIGIN.get().offset(-6, 1, -1), ORIGIN.get().offset(6, 6, -1))) {
                sc.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }).serverTicks(5).ticks(20).screenshot("solid_open").step("without it both are", ctx -> {
            ctx.check("red", seen(ctx, "open", RED) > 2000, "over 2000", seen(ctx, "open", RED));
            ctx.check("green", seen(ctx, "open", GREEN) > 2000, "over 2000", seen(ctx, "open", GREEN));
            VfxTest.stop();
        }).ticks(5).step("it is gone with its emitter", ctx -> ctx.check("none left", !ParticleQueueRenderType.OPAQUE_QUEUE.hasQueuedParticles()))
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> VfxTest.clean())
                .server("clean up", sc -> {
                    for (var pos : BlockPos.betweenClosed(ORIGIN.get().offset(-6, 0, -6), ORIGIN.get().offset(6, 6, 4))) {
                        sc.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    LightSite.release(sc.player());
                });
    }

    private static void show(ScenarioBuilder s, String name, boolean solid) {
        s.step("show " + name, ctx -> {
            VfxTest.stop();
            VfxTest.play(ctx, ORIGIN.get().offset(0, 2, 1), VfxTest.emitter(VfxTest.graph("solid_" + solid, graph -> {
                for (int color : new int[]{RED, GREEN}) {
                    var system = graph.system().capacity(1);
                    system.spawn(SpawnBurstBlock.class).input("count", 1f);
                    system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
                    system.start(SetAttributeBlock.Size.class).input("value", 1f);
                    system.start(SetAttributeBlock.Position.class).input("value", new Vector3f(color == RED ? -1 : 1, 0, 0));
                    system.start(SetAttributeBlock.Color.class).input("value", new HDRColor(color == RED ? 1 : 0, color == GREEN ? 1 : 0, 0, 1, 1));
                    system.output(QuadOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE)
                            .look(look -> look.setLayer(solid && color == RED ? RendererSetting.Layer.Opaque : RendererSetting.Layer.Translucent));
                }
            })));
        }).ticks(12).screenshot("solid_" + name);
    }

    private static int seen(TestContext ctx, String name, int color) {
        var image = ScreenshotCompare.load(ctx, "solid_" + name);
        return image == null ? -1 : image.count(image.middle(0.8), at -> {
            int red = at >> 16 & 255, green = at >> 8 & 255;
            return color == RED ? red > green + 40 : green > red + 40;
        });
    }
}
