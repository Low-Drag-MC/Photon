package com.lowdragmc.photon.client;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.collision.BlockFilter;
import com.lowdragmc.photon.client.collision.CollisionWorld;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.IrisOverlay;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.lowdragmc.photon.client.fx.FXPreloader;
import com.lowdragmc.photon.client.fx.ScreenEffects;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityForm;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMeshCache;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.OpaqueDepthCapture;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.StackedDistortion;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.gameobject.particle.renderer.CameraMotion;
import com.lowdragmc.photon.client.light.DynamicLightManager;
import com.lowdragmc.photon.client.light.DynamicLightRenderer;
import com.lowdragmc.photon.client.light.PhotonLights;
import com.lowdragmc.photon.client.light.VoxelWorld;
import com.lowdragmc.photon.client.light.dev.LightCommands;
import com.lowdragmc.photon.client.postfx.PhotonPostFX;
import com.lowdragmc.photon.client.postfx.runtime.PostFXCamera;
import com.lowdragmc.photon.client.vfx.data.sound.SoundTap;
import com.lowdragmc.photon.client.vfx.data.world.SectionCache;
import com.lowdragmc.photon.client.vfx.render.WorldHaze;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.gui.editor.FXDocuments;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(modid = Photon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.GAME)
public class PhotonClientListeners {
    private static boolean entitiesHeldBack;

    @SubscribeEvent
    public static void onRegisterCommands(RegisterClientCommandsEvent event) {
        var dispatcher = event.getDispatcher();
        List<LiteralArgumentBuilder<CommandSourceStack>> commands = ClientCommands.createClientCommands();
        commands.forEach(dispatcher::register);
        if (Platform.isDevEnv()) {
            dispatcher.register(LightCommands.create());
        }
    }

    @SubscribeEvent
    public static void onPlaySound(PlaySoundSourceEvent event) {
        SoundTap.onPlay(event.getEngine(), event.getSound(), event.getChannel());
    }

    @SubscribeEvent
    public static void onPlayStream(PlayStreamingSourceEvent event) {
        SoundTap.onPlay(event.getEngine(), event.getSound(), event.getChannel());
    }

    @SubscribeEvent
    public static void onRenderFrameStart(RenderFrameEvent.Pre event) {
        VFXScheduler.frameBegins();
        FXPreloader.onFrameStart();
        CameraMotion.beginFrame();
        ScreenEffects.onFrame();
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        ScreenEffects.onCamera(event);
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        ScreenEffects.onHand(event);
    }

    /** Fires once per render frame (in-world and in the editor screen alike) — the post-effect
     *  system's frame boundary: recycle outputs, drop stale requests, advance the pool clock. */
    @SubscribeEvent
    public static void onRenderFrame(RenderFrameEvent.Post event) {
        PhotonPostFX.onFrameEnd();
        PackScene.onFrameEnd();
    }

    /** After others, to be on top of what they do to it. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        WorldHaze.onColor(event);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onFogDistance(ViewportEvent.RenderFog event) {
        WorldHaze.onDistance(event);
    }

    /** A chunk (re)arriving may differ from what was voxelised or snapshotted for collision. */
    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof Level level && level.isClientSide()) {
            DynamicLightManager.chunkLoaded(level, event.getChunk().getPos().x, event.getChunk().getPos().z);
            CollisionWorld.chunkChanged(level, event.getChunk().getPos().x, event.getChunk().getPos().z);
        }
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof Level level && level.isClientSide()) {
            CollisionWorld.chunkChanged(level, event.getChunk().getPos().x, event.getChunk().getPos().z);
        }
    }

    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() != TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED) return;
        VoxelWorld.clearMasks();
        BlockFilter.tagsChanged();
        var level = Minecraft.getInstance().level;
        if (level != null) DynamicLightManager.blocksReplaced(level);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level && level.isClientSide()) {
            DynamicLightRenderer.release(level);
            PhotonLights.onLevelUnload(level);
            CollisionWorld.levelUnloaded(level);
            SectionCache.levelUnloaded(level);
            EntityForm.levelUnloaded(level);
            WorldHaze.levelUnloaded(level);
            FXDocuments.levelUnloaded();
            StackedDistortion.release();
            RenderPassPipeline.releasePackLayer();
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        PhotonLights.tick();
        DynamicLightRenderer.tick();
        PhotonMeshCache.INSTANCE.tick();
        VFXEmitter.releaseDiscarded();
        // the steps of effects no frame showed; the others went ahead of their frame
        VFXScheduler.flush();
    }

    /**
     * Two seams in the level render ({@link DynamicLightRenderer#onStage} picks its own):
     *
     * <ul>
     *   <li><b>AFTER_BLOCK_ENTITIES</b> — the last stage before {@code RenderType.translucent()} goes
     *       down. Snapshot the opaque-only depth {@code FXCompositeMode.LATE} depth-tests against, so
     *       a water surface cannot slice an effect in half. Under a shader pack a little later, see
     *       {@link #beforeBlockLayer}.</li>
     *   <li><b>AFTER_PARTICLES</b> — standalone post-effect consumption for frames without Photon
     *       particles (the particle pipeline seam never runs then).</li>
     * </ul>
     */
    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        // The frame's camera, for post-processing passes that reconstruct world space. Captured on every
        // stage (two matrix copies) because the consumers run at different points in the level render, and
        // LevelRenderer pops the camera off the model-view stack before the last of them — see PostFXCamera.
        // Unconditional on purpose: under a shader pack the chain runs from onLevelRenderComplete, which is
        // outside every stage, and PhotonPostFX's own stage hook early-returns there.
        PostFXCamera.capture(event.getModelViewMatrix(), event.getProjectionMatrix(),
                event.getCamera().getPosition());
        DynamicLightRenderer.onStage(event);
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            if (IrisCompat.isUsingShaderPack()) {
                entitiesHeldBack = true;
            } else {
                // before the solid particles, which are not to count as part of the world
                IrisCompat.drawHeldBackEntities();
                onOpaqueDrawn();
            }
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            PhotonPostFX.onLevelStageAfterParticles();
        }
    }

    /** Under a shader pack, entities come after AFTER_BLOCK_ENTITIES: only the next block layer, the translucent one, finds them drawn. */
    public static void beforeBlockLayer() {
        if (!entitiesHeldBack) return;
        entitiesHeldBack = false;
        onOpaqueDrawn();
    }

    private static void onOpaqueDrawn() {
        DynamicLightRenderer.onOpaqueDrawn();
        OpaqueDepthCapture.capture();
    }

    /** Before other mods submit anything for the level. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLevelStageFirst(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            PackScene.onLevelStart();
            RenderPassPipeline.endLevel();
        }
    }

    /** Once other mods too have drawn what they have of the hands. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLevelStageLast(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS) RenderPassPipeline.afterHands();
    }

    /** Opt-in shader-pack layout readout (/photon_iris overlay). */
    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        IrisOverlay.render(event.getGuiGraphics());
    }
}
