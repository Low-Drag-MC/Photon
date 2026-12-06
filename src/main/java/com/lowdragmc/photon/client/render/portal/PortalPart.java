package com.lowdragmc.photon.client.render.portal;

import com.lowdragmc.photon.client.gameobject.emitter.data.PortalRole;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;

import javax.annotation.Nullable;

/**
 * What a draw does in a stencil portal ({@code RendererSetting}'s portal, see {@link PortalPass}): its role for the
 * portal of {@code group}, and the coverage a mask must draw above to open it.
 */
public record PortalPart(PortalRole role, String group, float cutoff) {
    /** The part {@code renderer}'s draws play, null when it is no portal. */
    @Nullable
    public static PortalPart of(RendererSetting.Runtime renderer) {
        if (!renderer.isPortal()) {
            return null;
        }
        var group = renderer.getPortalGroup();
        return new PortalPart(renderer.getPortalRole(), group == null || group.isBlank() ? "default" : group,
                Math.max(0f, renderer.getPortalCutoff()));
    }

    /** Drawn by the portal phase alone: a visible mask draws again with the other draws, over what it opened. */
    public boolean portalOnly() {
        return role != PortalRole.MASK;
    }

    /** A portal's draws are a batch apart from the same material's plain ones (1.21: a pass of their own). */
    public static Object batch(Object batch, @Nullable PortalPart portal) {
        return portal == null ? batch : new Batch(batch, portal);
    }

    private record Batch(Object batch, PortalPart portal) {
    }
}
