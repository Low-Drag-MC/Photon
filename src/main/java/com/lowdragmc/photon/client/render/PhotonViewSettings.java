package com.lowdragmc.photon.client.render;

import com.lowdragmc.photon.client.light.DynamicLightRenderer;
import com.lowdragmc.photon.client.postfx.runtime.PostEffectStack;

import javax.annotation.Nullable;

/**
 * How one view wants its FX drawn, captured when it submits ({@link #withCurrent}).
 *
 * @param shaded      generate the shaded geometry (off = wireframe-only view)
 * @param wireframe   also generate the wireframe overlay pass
 * @param bloom       let this view's draws participate in bloom (still gated by the global config)
 * @param postEffects the stack whose chain runs over this view (null = none)
 * @param effects     whether to run that chain (the SceneView toggle)
 */
public record PhotonViewSettings(boolean shaded, boolean wireframe, boolean bloom,
                                 @Nullable PostEffectStack postEffects, boolean effects,
                                 @Nullable DynamicLightRenderer.SceneLights lights) {

    /** Plain rendering: shaded, no wireframe overlay, bloom allowed, world post effects. */
    public static final PhotonViewSettings DEFAULT =
            new PhotonViewSettings(true, false, true, PostEffectStack.GLOBAL, true);

    /** {@code lights}: an editor scene's own light view; the world lights from the level events instead. */
    public PhotonViewSettings(boolean shaded, boolean wireframe, boolean bloom,
                              @Nullable PostEffectStack postEffects, boolean effects) {
        this(shaded, wireframe, bloom, postEffects, effects, null);
    }

    @Nullable
    private static PhotonViewSettings current;
    /** What the world's view draws with outside any {@link #withCurrent}; {@link #DEFAULT} unless a test asks. */
    private static PhotonViewSettings world = DEFAULT;

    public static PhotonViewSettings current() {
        var settings = current;
        return settings == null ? world : settings;
    }

    /** The world view's settings from now on; null = {@link #DEFAULT}. */
    public static void setWorld(@Nullable PhotonViewSettings settings) {
        world = settings == null ? DEFAULT : settings;
    }

    /** Every Photon submit inside {@code submission} carries {@code settings}. Nests. */
    public static void withCurrent(PhotonViewSettings settings, Runnable submission) {
        var previous = current;
        current = settings;
        try {
            submission.run();
        } finally {
            current = previous;
        }
    }
}
