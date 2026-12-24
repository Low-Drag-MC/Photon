package com.lowdragmc.photon.client.render;

import com.lowdragmc.photon.client.render.portal.PortalStencil;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.RenderPassLayouts;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;

/**
 * The layouts of Photon's render passes. Attachment formats belong to the pass, so one pipeline is compiled for each
 * layout it draws in ({@link PhotonPipelines#compiled}); layouts compare by content, so equal ones share a compile.
 */
public final class PhotonPassLayouts {

    private record Key(@Nullable GpuFormat color, @Nullable GpuFormat depth) {
    }

    private static final Map<Key, RenderPassLayout> LAYOUTS = new ConcurrentHashMap<>();

    /** Where materials draw: an HDR target (the frame's, the deferred layer, a distortion sum) over a scene depth. */
    public static final RenderPassLayout SCENE = of(PhotonPipelines.HDR_FORMAT, GpuFormat.D32_FLOAT);
    /** A fullscreen step onto an HDR target. */
    public static final RenderPassLayout HDR = of(PhotonPipelines.HDR_FORMAT, null);
    /** The custom mask and its own depth. */
    public static final RenderPassLayout MASK = of(PhotonPipelines.MASK_FORMAT, GpuFormat.D32_FLOAT);
    /** What draws through or around a stencil portal, over the portal's depth-stencil. */
    public static final RenderPassLayout PORTAL = of(PhotonPipelines.HDR_FORMAT, PortalStencil.DEPTH_FORMAT);
    /** A portal's masks into their coverage. */
    public static final RenderPassLayout PORTAL_COVERAGE = of(PortalStencil.COVERAGE_FORMAT, PortalStencil.DEPTH_FORMAT);
    /** The portal's own steps, which only write its depth-stencil. */
    public static final RenderPassLayout PORTAL_DEPTH = of(null, PortalStencil.DEPTH_FORMAT);

    private PhotonPassLayouts() {
    }

    /** One colour attachment and one depth attachment, either of them optional. */
    public static RenderPassLayout of(@Nullable GpuFormat color, @Nullable GpuFormat depth) {
        return LAYOUTS.computeIfAbsent(new Key(color, depth), PhotonPassLayouts::create);
    }

    public static RenderPassLayout of(@Nullable GpuTextureView color, @Nullable GpuTextureView depth) {
        return of(color == null ? null : color.texture().getFormat(), depth == null ? null : depth.texture().getFormat());
    }

    private static RenderPassLayout create(Key key) {
        if (key.color() == GpuFormat.RGBA8_UNORM && key.depth() == null) return RenderPassLayouts.COLOR_ONLY;
        if (key.color() == GpuFormat.RGBA8_UNORM && key.depth() == GpuFormat.D32_FLOAT) return RenderPassLayouts.COLOR_DEPTH;
        if (key.color() == null && key.depth() == null) throw new IllegalArgumentException("a pass without attachments");
        if (key.color() == null) return RenderPassLayout.simple("Photon " + key.depth(), key.depth());
        if (key.depth() == null) return RenderPassLayout.simple("Photon " + key.color(), key.color());
        return RenderPassLayout.simple("Photon " + key.color() + " + " + key.depth(), key.color(), key.depth());
    }
}
