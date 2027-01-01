package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.FXCompositeMode;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.OpaqueDepthCapture;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.postfx.PhotonPostFX;
import com.lowdragmc.photon.client.postfx.runtime.PostEffectStack;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.mojang.blaze3d.platform.GlStateManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Solid particles are drawn between the world and its water: they are none of the world, and effects over the picture wait for the clouds. */
@LDLRegisterClient(name = "level_order", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class LevelOrderScenario implements UIScenario {
    private static final AtomicReference<BlockPos> SITE = new AtomicReference<>();
    /** Ahead of the eyes, to either side. */
    private static final Vec3 ENTITY = new Vec3(2, 0, 6), DEBRIS = new Vec3(-2, 0, 6);

    /** How far away it is there, in blocks: in the world the effects are tested against, and in the picture. */
    private record Seen(float world, float picture) {
    }

    private final List<Seen> entity = new ArrayList<>(), debris = new ArrayList<>();
    private final List<Boolean> early = new ArrayList<>(), late = new ArrayList<>();
    private final List<Consumer<?>> listeners = new ArrayList<>();
    private boolean looking;

    @Override
    public void define(ScenarioBuilder s) {
        s.step("as it is without settings", ctx -> {
            LightTestConfig.selectShaderPack(null);
            LightTestConfig.set(PhotonConfig.INSTANCE.fxCompositeMode, FXCompositeMode.LATE);
            LightTestConfig.set(PhotonConfig.INSTANCE.enableCustomEffects, true);
        }).server("a block that is an entity", sc -> {
            var site = LightSite.claim(sc.player()).above(60);
            SITE.set(site);
            sc.player().getAbilities().flying = true;
            sc.player().onUpdateAbilities();
            sc.player().teleportTo(sc.level(), site.getX(), site.getY(), site.getZ(), 0, 0);
            var at = new Vec3(site.getX(), site.getY() + sc.player().getEyeHeight(), site.getZ()).add(ENTITY).subtract(0.5, 0.5, 0.5);
            sc.server().getCommands().performPrefixedCommand(sc.player().createCommandSourceStack().withPermission(4).withSuppressedOutput(),
                    "summon minecraft:block_display %f %f %f {block_state:{Name:\"minecraft:stone\"}}".formatted(at.x, at.y, at.z));
        }).serverTicks(10).step("solid and glassy", ctx -> {
            play(ctx, "both", graph -> {
                one(graph, debris(ctx), BlendMode.Preset.OPAQUE, RendererSetting.Layer.Opaque);
                one(graph, debris(ctx).add(0, 3, 0), BlendMode.Preset.ALPHA, RendererSetting.Layer.Translucent);
            });
            listen(RenderLevelStageEvent.class, this::look);
        }).ticks(10).step("look", ctx -> looking = true).frames(5).step("what is part of the world", ctx -> {
            looking = false;
            ctx.log("entity " + entity.getLast() + ", debris " + debris.getLast());
            ctx.check("the entity is", entity.stream().allMatch(seen -> Math.abs(seen.world - 5.5f) < 0.2f), 5.5, entity.getLast());
            ctx.check("the solid particle is seen", debris.stream().allMatch(seen -> Math.abs(seen.picture - 5.5f) < 0.2f), 5.5, debris.getLast());
            ctx.check("but is not", debris.stream().allMatch(seen -> seen.world > 100), "> 100", debris.getLast());
        }).step("one that is drawn in its place among the glassy ones", ctx -> {
            VfxTest.stop();
            play(ctx, "place", graph -> one(graph, debris(ctx), BlendMode.Preset.OPAQUE, RendererSetting.Layer.Translucent));
            listen(RenderFrameEvent.Pre.class, LevelOrderScenario::tint);
            listen(RenderLevelStageEvent.class, this::before);
            listen(RenderGuiEvent.Pre.class, this::after);
        }).ticks(10).step("watch", ctx -> looking = true).frames(5).step("when the effects over the picture come", ctx -> {
            looking = false;
            ctx.check("not before the weather", !early.isEmpty() && early.stream().noneMatch(ran -> ran), "none", early);
            ctx.check("but before the screen", !late.isEmpty() && late.stream().allMatch(ran -> ran), "all", late);
        }).step("whose mask it is", ctx -> {
            RenderPassPipeline.maskTarget(PostEffectStack.GLOBAL, 8, 8);
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
            ctx.check("the world's", RenderPassPipeline.isMaskOf(PostEffectStack.GLOBAL));
            ctx.check("not the editor's", !RenderPassPipeline.isMaskOf(PostEffectStack.EDITOR_SCENE));
        }).step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0)).teardown("stop", ctx -> {
            listeners.forEach(NeoForge.EVENT_BUS::unregister);
            listeners.clear();
            VfxTest.clean();
            LightTestConfig.restore();
        }).server("put the player back", sc -> {
            if (SITE.get() != null) sc.level().getEntitiesOfClass(Display.BlockDisplay.class, new AABB(SITE.get()).inflate(20)).forEach(Display::discard);
            LightSite.release(sc.player());
        });
    }

    private <T extends Event> void listen(Class<T> type, Consumer<T> listener) {
        listeners.add(listener);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, type, listener);
    }

    private static Vector3f debris(TestContext ctx) {
        return ctx.requirePlayer().getEyePosition().add(DEBRIS).subtract(Vec3.atCenterOf(SITE.get())).toVector3f();
    }

    private static void play(TestContext ctx, String name, Consumer<VFXGraph> build) {
        VfxTest.play(ctx, SITE.get(), VfxTest.emitter(VfxTest.graph("level_order_" + name, build)));
    }

    private static void one(VFXGraph graph, Vector3f at, BlendMode.Preset blend, RendererSetting.Layer layer) {
        var system = graph.system().capacity(1);
        system.spawn(SpawnBurstBlock.class).input("count", 1f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        system.start(SetAttributeBlock.Size.class).input("value", 1f);
        system.start(SetAttributeBlock.Position.class).input("value", at);
        system.output(MeshOutputContext.class).material(new TextureMaterial(ResourceLocation.parse("minecraft:textures/block/stone.png")), blend)
                .look(look -> {
                    look.setModel(new MeshData(new ObjModelSource(Photon.id("models/cube.obj"))));
                    look.setLayer(layer);
                });
    }

    private static void tint(RenderFrameEvent.Pre event) {
        PhotonPostFX.submit(PhotonPostFX.parsePath("tint"), Map.of("TintColor", 0xFFFFFFFF), 1);
    }

    private void before(RenderLevelStageEvent event) {
        if (looking && event.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER) early.add(PostEffectStack.GLOBAL.isConsumedThisFrame());
    }

    private void after(RenderGuiEvent.Pre event) {
        if (looking) late.add(PostEffectStack.GLOBAL.isConsumedThisFrame());
    }

    private void look(RenderLevelStageEvent event) {
        if (!looking || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var view = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        entity.add(seen(view, ENTITY));
        debris.add(seen(view, DEBRIS));
    }

    private static Seen seen(Matrix4f view, Vec3 way) {
        return new Seen(away(OpaqueDepthCapture.depthTexture(), view, way), away(Minecraft.getInstance().getMainRenderTarget().getDepthTextureId(), view, way));
    }

    /** How far ahead the one seen in a direction is. */
    private static float away(int depthTexture, Matrix4f view, Vec3 way) {
        var clip = view.transform(new Vector4f(way.toVector3f(), 1));
        float u = clip.x / clip.w * 0.5f + 0.5f, v = clip.y / clip.w * 0.5f + 0.5f;
        int bound = GlStateManager.getBoundFramebuffer(), framebuffer = GL30.glGenFramebuffers();
        GlStateManager._bindTexture(depthTexture);
        int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH), height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, depthTexture, 0);
        var depth = new float[1];
        GL11.glReadPixels((int) (u * width), (int) (v * height), 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, depth);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        GL30.glDeleteFramebuffers(framebuffer);
        var at = new Matrix4f(view).invert().transform(new Vector4f(clip.x / clip.w, clip.y / clip.w, depth[0] * 2 - 1, 1));
        return at.z / at.w;
    }
}
