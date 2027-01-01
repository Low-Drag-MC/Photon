package com.lowdragmc.photon.client.compat.iris;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonConfig;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.neoforged.fml.loading.LoadingModList;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Photon's single entry point to Iris.
 *
 * <p>Everything Iris-shaped goes through here; the implementation lives behind {@link IrisBridge} so
 * that no {@code net.irisshaders} class is ever referenced from a class that loads without Iris.
 */
public final class IrisCompat {
    public static final String MOD_ID = "iris";

    private static final IrisBridge BRIDGE = createBridge();

    /**
     * Live override of the composite strategy, driven by {@code /photon_iris mode}. {@code null}
     * means "let the resolver decide".
     */
    private static @Nullable IrisCompositeMode modeOverride = null;

    /**
     * Capabilities Photon cannot reproduce faithfully under the active pack. Reported once per
     * (pack, code) to the log, and surfaced in {@code /photon_iris status} and the editor so a
     * degraded result never looks like a bug.
     */
    private static final Map<String, String> DEGRADATIONS = new LinkedHashMap<>();
    private static String degradationPack = "";

    private IrisCompat() {
    }

    private static IrisBridge createBridge() {
        // not ModList: a window resize during the mod scan reaches us through MinecraftMixin before it exists
        if (LoadingModList.get().getModFileById(MOD_ID) == null) {
            return IrisBridge.NOOP;
        }
        try {
            return (IrisBridge) Class
                    .forName("com.lowdragmc.photon.client.compat.iris.internal.IrisBridgeImpl")
                    .getDeclaredConstructor()
                    .newInstance();
        } catch (Throwable t) {
            Photon.LOGGER.warn("Iris is present but the Photon bridge failed to load; "
                    + "FX will render on the unshaded path", t);
            return IrisBridge.NOOP;
        }
    }

    public static boolean isModInstalled() {
        return BRIDGE.isModInstalled();
    }

    public static boolean isUsingShaderPack() {
        return BRIDGE.isUsingShaderPack();
    }

    /** Dev only (uitests): switches to {@code packName}, or shaders off for {@code null}, rewriting the user's Iris config. */
    public static boolean selectShaderPack(@Nullable String packName) {
        return restoreShaderPack(new IrisBridge.ShaderPackSelection(packName, packName != null));
    }

    /** Dev only (uitests): puts back what {@link #shaderPackSelection()} returned. */
    public static boolean restoreShaderPack(IrisBridge.ShaderPackSelection selection) {
        return Platform.isDevEnv() && BRIDGE.selectShaderPack(selection);
    }

    public static IrisBridge.ShaderPackSelection shaderPackSelection() {
        return BRIDGE.shaderPackSelection();
    }

    /** Iris holds entities back until just before the translucent blocks; this has it draw them now. */
    public static void drawHeldBackEntities() {
        BRIDGE.drawHeldBackEntities();
    }

    public static boolean isShadowPass() {
        return BRIDGE.isShadowPass();
    }

    public static String packName() {
        return BRIDGE.packName();
    }

    /** See {@link IrisBridge#gbufferRenderScale()}. */
    public static float gbufferRenderScale() {
        return BRIDGE.gbufferRenderScale();
    }

    public static String irisVersion() {
        return BRIDGE.irisVersion();
    }

    /**
     * The pack's particle-stage colour layout for this draw, or {@code null} to use the plain path.
     */
    public static @Nullable IrisFrameTarget resolveFrameTarget(boolean translucentQueue) {
        var target = BRIDGE.resolveFrameTarget(translucentQueue, effectiveMode());
        if (target != null) {
            trackPack();
        }
        return target;
    }

    /**
     * What to show in a report. Prefers what the last real particle pass resolved — a command runs
     * outside {@code LevelRenderer.renderLevel}, so a live probe there can only ever say "not
     * rendering the world" and would hide the answer we actually want.
     */
    public static @Nullable IrisFrameTarget diagnosticsTarget() {
        var inRender = BRIDGE.lastInRenderTarget();
        return inRender != null ? inRender : BRIDGE.resolveForDiagnostics(true, effectiveMode());
    }

    public static boolean hasInRenderTarget() {
        return BRIDGE.lastInRenderTarget() != null;
    }

    /** Why the last resolve produced nothing, or null if it succeeded. */
    public static @Nullable String lastFailure() {
        return BRIDGE.lastFailure();
    }

    /** The command override wins over the config; {@code null} means "let the resolver decide". */
    private static @Nullable IrisCompositeMode effectiveMode() {
        if (modeOverride != null) return modeOverride;
        var configured = PhotonConfig.INSTANCE.irisCompositeMode.get();
        if (configured != IrisCompositeMode.AUTO) return configured;
        // off for speed: over the finished frame nothing has to be measured, and no pack changes the colours
        return PhotonConfig.INSTANCE.fxInShaderPack.get() ? null : IrisCompositeMode.AFTER_PACK;
    }

    public static int compositeFramebuffer(IrisFrameTarget target) {
        return BRIDGE.compositeFramebuffer(target);
    }

    public static void invalidate() {
        BRIDGE.invalidate();
        DEGRADATIONS.clear();
    }

    /** See {@link IrisBridge#invalidateLayout()}. */
    public static void invalidateLayout() {
        BRIDGE.invalidateLayout();
        DEGRADATIONS.clear();
    }

    static PackScene.@Nullable Plan packScenePlan() {
        return BRIDGE.packScenePlan();
    }

    static void packSceneShown(List<PackScene.Layer> layers, int texture) {
        BRIDGE.packSceneShown(layers, texture);
    }

    static void abandonPackScene(String reason) {
        BRIDGE.abandonPackScene(reason);
    }

    /** See {@link IrisBridge#packSceneStatus()}. */
    public static @Nullable String packSceneStatus() {
        return BRIDGE.packSceneStatus();
    }

    static void onFrameEnd() {
        BRIDGE.onFrameEnd();
    }

    public static boolean isDepthColorLocked() {
        return BRIDGE.isDepthColorLocked();
    }

    public static boolean isBlendLocked() {
        return BRIDGE.isBlendLocked();
    }

    public static void unlockDepthColorIfLocked() {
        BRIDGE.unlockDepthColorIfLocked();
    }

    /**
     * For whoever is about to blend after programs of the pack. One that has a blend function of its own for one buffer
     * (photon's rain) gets it set past {@link GlStateManager}, and Iris putting the old one back is then skipped as
     * nothing new: everything that asks for the function the game remembers is blended by the pack's.
     */
    public static void settleBlendFunc() {
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        RenderSystem.defaultBlendFunc();
    }

    public static void setModeOverride(@Nullable IrisCompositeMode mode) {
        if (modeOverride != mode) {
            modeOverride = mode;
            BRIDGE.invalidateLayout();
        }
    }

    /// Degradations

    /**
     * Record a capability Photon cannot reproduce under the active pack. Logged the first time each
     * code is seen for a pack; "once per pack" is expressed by the map itself, which
     * {@link #trackPack()} clears when the pack changes.
     */
    public static void degrade(String code, String message) {
        // switching packs must drop stale entries before the early-out, or the new pack inherits them
        trackPack();
        // called from draw paths — nothing beyond a map lookup once a code has been recorded
        if (DEGRADATIONS.put(code, message) == null) {
            Photon.LOGGER.info("[Iris compat] {} — {}: {}", degradationPack, code, message);
        }
    }

    public static Map<String, String> degradations() {
        return DEGRADATIONS;
    }

    private static void trackPack() {
        var name = BRIDGE.packName();
        if (!name.equals(degradationPack)) {
            degradationPack = name;
            DEGRADATIONS.clear();
        }
    }
}
