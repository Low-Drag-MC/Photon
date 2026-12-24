package com.lowdragmc.photon.client.compat.iris;

/**
 * Runs inside the shader pack's composite chain, right before a pass (or the final pass) and before
 * that pass's computes, mipmap generation and draw — so whatever is written into the half the pass
 * reads is seen by it, by its mip chain and by every later reader.
 *
 * <p>Photon unbinds the previous pass's program and sampler objects before the call and afterwards
 * restores what the pack expects: its full-screen-quad vertex array, depth test, depth mask, blend
 * (disabled, default function), colour mask, cull, scissor and polygon offset off, framebuffers,
 * viewport, active texture unit and program 0, with Minecraft's current-shader cache reset. A listener
 * must still:
 * <ul>
 *   <li>bind textures and programs only through {@code RenderSystem}/{@code GlStateManager}: Iris skips
 *       a texture bind when the cached binding already matches, so a raw bind makes the pack sample ours;</li>
 *   <li>put back any SSBO, UBO or image binding it borrows: the pack binds its own once per pipeline;</li>
 *   <li>put back any stencil state it changes;</li>
 *   <li>set every state it relies on: the listeners of one cut run after each other with nothing restored between them;</li>
 *   <li>draw through {@link CompositeCutContext#framebuffer}, never the pass's own framebuffer, which
 *       targets the other half.</li>
 * </ul>
 */
@FunctionalInterface
public interface CompositeCutListener {

    void beforePass(String passName, CompositeCutContext context);

    /**
     * Asked at every cut, before any GL work: the state save and restore only happen around cuts some
     * listener wants.
     */
    default boolean wants(String passName) {
        return true;
    }
}
