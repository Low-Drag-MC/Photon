package com.lowdragmc.photon.client.compat.iris;

import org.jetbrains.annotations.Nullable;

/**
 * The class-loading firewall between Photon and Iris.
 *
 * <p>Only {@code com.lowdragmc.photon.client.compat.iris.internal.IrisBridgeImpl} may import
 * {@code net.irisshaders.**}. Everything else talks to Iris through this interface, whose signatures
 * are restricted to primitives and Photon's own records — so a class implementing or calling it can
 * be verified and loaded on an installation without Iris.
 *
 * <p>The previous arrangement (Iris types referenced inline in {@code Photon} and
 * {@code PhotonWorldRenderState}) only survives because HotSpot resolves constant-pool entries lazily,
 * at first <i>execution</i>; that is luck, not design, and it gets more fragile with each reference
 * added.
 */
public interface IrisBridge {

    IrisBridge NOOP = new IrisBridge() {};

    default boolean isModInstalled() {
        return false;
    }

    default boolean isUsingShaderPack() {
        return false;
    }

    default boolean isShadowPass() {
        return false;
    }

    /** Name of the active shader pack, or {@code ""}. */
    default String packName() {
        return "";
    }

    /**
     * The share of the screen, from its lower-left corner, the pack draws its world into before upscaling it in
     * its final pass; 1 when it draws at full size or we can't tell.
     */
    default float gbufferRenderScale() {
        return 1f;
    }

    /** Iris' own version string, or {@code ""}. */
    default String irisVersion() {
        return "";
    }

    /**
     * Resolve the pack's particle-stage colour layout, or {@code null} when Photon should use its
     * plain (no shader pack) path. Only valid on the render thread, inside the world particle phase.
     */
    default @Nullable IrisFrameTarget resolveFrameTarget(boolean translucentQueue, IrisCompositeMode modeOverride) {
        return null;
    }

    /** Same, minus the "we are inside the world particle pass" gate — for diagnostics. */
    default @Nullable IrisFrameTarget resolveForDiagnostics(boolean translucentQueue, IrisCompositeMode modeOverride) {
        return null;
    }

    /** What the last real particle pass resolved. Null before the first one, or if it failed. */
    default @Nullable IrisFrameTarget lastInRenderTarget() {
        return null;
    }

    /** Why the last resolve produced nothing, or null if it succeeded. */
    default @Nullable String lastFailure() {
        return "Iris is not installed";
    }

    /** Drop the resolved layout. */
    default void invalidate() {
    }

    /** Runs {@code work} with pack-program substitution off: Photon draws its own programs into its own targets. */
    default void runWithoutPackPrograms(Runnable work) {
        work.run();
    }

    /** For tests: a pack in shaderpacks/ ({@code null} keeps the current one) and whether shaders are on. */
    record ShaderPackSelection(@Nullable String name, boolean enabled) {
    }

    default ShaderPackSelection shaderPackSelection() {
        return new ShaderPackSelection(null, false);
    }

    /** For tests: saves the selection to Iris' config and reloads. */
    default boolean selectShaderPack(ShaderPackSelection selection) {
        return false;
    }

}
