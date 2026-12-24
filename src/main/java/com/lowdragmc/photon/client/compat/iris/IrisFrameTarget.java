package com.lowdragmc.photon.client.compat.iris;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Where the active shader pack takes particle-stage colour, resolved from the program Iris draws particles with. Draw
 * buffer 0 is not necessarily the scene: on a deferred pack it is usually a cleared, premultiplied translucent
 * accumulator.
 *
 * <p>Crosses the class-loading firewall between {@link IrisCompat} and {@code internal.IrisBridgeImpl}: no
 * {@code net.irisshaders} type may appear here.
 *
 * @param drawBuffers         what the program writes, in the order of its draw buffers
 * @param primary             where the FX layer is composited; null when the program writes no colour
 * @param primaryColortex     colortex number of {@code primary}, or -1
 * @param primaryIsSceneColor {@code primary} is the pack's scene colour
 * @param sceneColor          the pack's scene colour (colortex0 by default), on the side it is on at this phase, with
 *                            all its mips: sampling it leaves the texture as the pack's own passes sample it
 * @param sceneColortex       its colortex number
 * @param width               {@code primary}'s size, which may differ from the frame's
 * @param bufferWidth         the frame's
 * @param phase               the Iris world phase the sides were resolved for
 * @param shaderKey           "PARTICLES" or "PARTICLES_TRANS"
 * @param programName         the pack program the key resolved to
 * @param accumulates         the pack blends into draw buffer 0 rather than replacing it
 * @param compositeMode       how {@code PhotonWorldRenderState} hands the image back
 */
public record IrisFrameTarget(
        List<DrawBuffer> drawBuffers,
        @Nullable GpuTextureView primary,
        int primaryColortex,
        boolean primaryIsSceneColor,
        @Nullable GpuTextureView sceneColor,
        int sceneColortex,
        int width,
        int height,
        int bufferWidth,
        int bufferHeight,
        String phase,
        String shaderKey,
        String programName,
        boolean accumulates,
        IrisCompositeMode compositeMode
) {
    /** One colortex the program writes: which of its two ping-pong sides, and in what format. */
    public record DrawBuffer(int colortex, boolean alt, GpuFormat format) {
    }

    public boolean canComposite() {
        return compositeMode != IrisCompositeMode.DISABLED && primary != null;
    }

    @Nullable
    public GpuFormat format() {
        return primary == null ? null : primary.texture().getFormat();
    }

    /** HDR colour buffers are float; packed gbuffer channels are fixed-point. By name: Iris adds formats of its own. */
    public static boolean isFloat(GpuFormat format) {
        return format.name().endsWith("_FLOAT");
    }

    /**
     * Why draw buffer 0 cannot be treated as a colour buffer, or null if it can.
     *
     * <p>Three independent signals, each of which alone means "packed data, not colour":
     *
     * <ul>
     *   <li><b>Not a floating-point format.</b> A pack cannot store HDR scene radiance in RGBA8, and
     *       it would not store albedo in a float buffer. BSL and Complementary declare
     *       {@code colortex0Format = R11F_G11F_B10F}; iterationT declares nothing, so colortex0 is
     *       RGBA8 — it is the albedo the pack's lighting pass reads, not the picture. Compositing
     *       there is invisible wherever the lighting pass does not run, which is exactly why FX
     *       against the sky vanished under it ({@code depth == 1.0} skips shading).</li>
     *   <li><b>The program replaces instead of blending</b> ({@code blend.<program> = off}, or a
     *       declared function whose destination factor is {@code ZERO}).</li>
     *   <li><b>It writes several targets</b> while draw buffer 0 is not the pack's scene-colour
     *       target — a gbuffer split across attachments.</li>
     * </ul>
     */
    public static @Nullable String whyNotAColourTarget(GpuFormat format, boolean primaryIsSceneColor,
                                                       boolean accumulates, int drawBufferCount) {
        if (!isFloat(format)) {
            return "the target is a fixed-point format, so it cannot hold HDR scene colour";
        }
        if (!accumulates) {
            return "the program replaces its target instead of blending into it";
        }
        if (drawBufferCount > 1 && !primaryIsSceneColor) {
            return drawBufferCount + " draw buffers, none of them the pack's scene colour";
        }
        return null;
    }
}
