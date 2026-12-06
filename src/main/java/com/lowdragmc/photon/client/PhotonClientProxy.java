package com.lowdragmc.photon.client;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonCommonProxy;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXPreloader;
import com.lowdragmc.photon.client.fx.fxpack.FXPacks;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMeshCache;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.ShapeTextureCache;
import com.lowdragmc.photon.client.postfx.runtime.CustomShaderPass;
import com.lowdragmc.photon.client.postfx.runtime.MaskGroups;
import com.lowdragmc.photon.client.postfx.runtime.RenderGraphRuntime;
import com.lowdragmc.photon.client.render.PhotonParticleGroup;
import com.lowdragmc.photon.client.render.PhotonParticleRenderTypes;
import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.lowdragmc.photon.client.render.pass.PassForms;
import com.lowdragmc.photon.client.render.PhotonRenderTypes;
import com.lowdragmc.photon.client.shadergraph.ShaderGraph;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleGroupsEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.pipeline.RegisterPipelineModifiersEvent;
import net.neoforged.neoforge.event.AddPackFindersEvent;


public class PhotonClientProxy extends PhotonCommonProxy {

    public PhotonClientProxy(IEventBus eventBus) {
        super(eventBus);
        eventBus.addListener(this::clientSetup);
        eventBus.addListener(this::registerReloadListeners);
        eventBus.addListener(this::addPackFinders);
        eventBus.addListener(this::registerRenderPipelines);
        eventBus.addListener(this::registerPipelineModifiers);
        eventBus.addListener(this::registerParticleGroups);
    }

    @SubscribeEvent
    public void registerRenderPipelines(RegisterRenderPipelinesEvent event) {
        PhotonPipelines.register(event);
    }

    /** The pass forms of a pipeline, for the draws Photon hands to a render type ({@link PassForms}). */
    @SubscribeEvent
    public void registerPipelineModifiers(RegisterPipelineModifiersEvent event) {
        PassForms.register(event);
    }

    /** Fired per ParticleEngine construction — world and editor scene engines all get the group. */
    @SubscribeEvent
    public void registerParticleGroups(RegisterParticleGroupsEvent event) {
        event.register(PhotonParticleRenderTypes.FX, PhotonParticleGroup::new);
    }

    /** Mount every .fxpack as a hidden, always-on, lowest-priority resource pack; see {@link FXPacks}. */
    @SubscribeEvent
    public void addPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() == PackType.CLIENT_RESOURCES) {
            event.addRepositorySource(FXPacks.repositorySource());
        }
    }

    @SubscribeEvent
    public void registerReloadListeners(AddClientReloadListenersEvent event) {
        event.addListener(Photon.id("mesh_cache"), PhotonMeshCache.INSTANCE);
        // both the loaded effects and the list of loadable ones are answers about the packs, so a reload
        // (a pack toggled, an .fxpack mounted, F3+T) is exactly when they stop being true
        event.addListener(Photon.id("fx_cache"),
                (ResourceManagerReloadListener) resourceManager -> {
                    FXHelper.clearCache();
                    // shape texture masks read the packs too
                    ShapeTextureCache.clear();
                });
        // let custom-shader materials re-read their JSON layout + retry failed compiles after a reload
        event.addListener(Photon.id("shader_reload"),
                (ResourceManagerReloadListener)
                        resourceManager -> PhotonRenderTypes.onResourceReload());
        // the post-effect side of the same problem: a pass shader's json IS its uniform layout and its
        // pipeline's sampler set, and a compiled effect bakes both — so all three must be re-derived
        event.addListener(Photon.id("postfx_reload"),
                (ResourceManagerReloadListener) resourceManager -> {
                    CustomShaderPass.clearAll();
                    RenderGraphRuntime.invalidateAll();
                    MaskGroups.clearAll();
                });
        // last: applies run in listener order, after every vanilla one, so the pipelines compiled here behind the
        // loading screen — Photon's frame passes, the kept effects' — use the reloaded shaders and render types
        event.addListener(Photon.id("fx_preload"),
                (ResourceManagerReloadListener) resourceManager -> FXPreloader.onResourcesReloaded());
    }

    @SubscribeEvent
    public void clientSetup(final FMLClientSetupEvent e) {
        // Touch the registry to trigger annotation scanning; classes annotated with @NodeAttribute
        // bound to ShaderGraph self-register (mirrors KilaGraph's own registry bootstrap).
        Photon.LOGGER.info("Photon shader graph nodes loaded: {}",
                ShaderGraph.NODE_REGISTRY.getNodeClasses().size());
    }

}
