package com.lowdragmc.photon.client.render;

/**
 * Photon's own frame passes — bloom, the FX layer composite, the in-place draw target's copies, the stacked-distortion
 * bend, the HDR OIT composite — and the common particle pipeline, compiled ahead of the first frame that needs them. A
 * pipeline compiles on its first draw (shaderc on Vulkan), and a resource reload drops every compiled one, so without
 * this the first effect after each reload stalls on them. Not registered with the game's: one of those that fails to
 * compile (an outdated resource pack overriding a Photon shader, say) fails the whole reload.
 * Render thread, outside any pass.
 */
public final class PhotonFramePasses {
    private PhotonFramePasses() {
    }

    public static void preload() {
        PhotonPipelines.compile(PhotonPipelines.hdrParticle(PhotonPipelines.ParticlePipelineKey.DEFAULT));
        PhotonBloom.preload();
        PhotonFXLayer.preload();
        PhotonDrawTarget.preload();
        StackedDistortion.preload();
        if (PhotonOit.active()) {
            PhotonOitComposite.preload();
        }
    }
}
