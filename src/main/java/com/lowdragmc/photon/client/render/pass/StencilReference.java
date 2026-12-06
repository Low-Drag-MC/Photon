package com.lowdragmc.photon.client.render.pass;

import com.mojang.blaze3d.systems.RenderSystem;
import net.neoforged.neoforge.client.stencil.StencilTest;

/**
 * The stencil reference as dynamic state of the draws being recorded — what Vulkan calls
 * {@code VK_DYNAMIC_STATE_STENCIL_REFERENCE} and D3D12 {@code OMSetStencilRef}. NeoForge's {@link StencilTest} bakes
 * the reference into the pipeline, which would make every stencil value a pipeline of its own for every material
 * drawn against it; a test naming {@link #DYNAMIC} compares against (and writes) the value set here instead, so one
 * pipeline serves them all. The GL encoder resolves it as it sets up each draw
 * ({@code core.mixins.GlCommandEncoderMixin}), so it reaches draws Photon does not record itself as well.
 * <p>
 * Outside a {@link #set} scope it is 0, the stencil's "nothing". Render thread.
 */
public final class StencilReference {
    /** The reference a test names to take this state's: outside the 8 stencil bits, so no one else's test means it. */
    public static final int DYNAMIC = 0x5048_0000;

    private static int current;

    private StencilReference() {
    }

    /** Draws recorded until the scope closes compare against {@code reference}. */
    public static Scope set(int reference) {
        RenderSystem.assertOnRenderThread();
        var scope = new Scope(current);
        current = reference;
        return scope;
    }

    /** {@code reference} as a draw being set up uses it. */
    public static int resolve(int reference) {
        return reference == DYNAMIC ? current : reference;
    }

    public record Scope(int previous) implements AutoCloseable {
        @Override
        public void close() {
            current = previous;
        }
    }
}
