package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.client.PhotonShaders;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Vector2f;
import org.joml.Vector2fc;
import org.lwjgl.opengl.GL11;

/**
 * What the pack shows for {@link #LEVELS} brightnesses of each channel, less the light it lays over everything, and
 * the way back: which scene colour shows as a wanted one. The colours are measured with {@link TonePatches}, in
 * {@link #BATCHES} batches; the way back is walked towards on the GPU. {@code pack_tone.glsl} has the layout and the
 * lookups.
 */
public final class ToneTable implements AutoCloseable {
    private static final int LEVELS = 25;
    static final int GOALS = 33;
    static final int COLOURS = LEVELS * LEVELS * LEVELS;
    public static final int BATCHES = (COLOURS + TonePatches.COUNT - 1) / TonePatches.COUNT;

    /** As in {@code tone_invert.fsh}: the way back starts over a part at a time. */
    static final int TURNS = 16;

    private final HDRTarget measured = new HDRTarget(LEVELS * LEVELS, LEVELS, GL11.GL_NEAREST, false);
    private final HDRTarget denoised = new HDRTarget(LEVELS * LEVELS, LEVELS, GL11.GL_NEAREST, false);
    private final HDRTarget table = new HDRTarget(LEVELS * LEVELS, LEVELS, GL11.GL_LINEAR, false);
    private HDRTarget inverse = new HDRTarget(GOALS * GOALS, GOALS, GL11.GL_LINEAR, false);
    private HDRTarget previousInverse = new HDRTarget(GOALS * GOALS, GOALS, GL11.GL_LINEAR, false);
    private final Vector2f range = new Vector2f(-10, 4);
    private final Vector2f inverseRange = new Vector2f(range);
    private int turn;

    /** Log2 of the darkest and the brightest colour that is told apart. */
    public Vector2fc range() {
        return range;
    }

    /** Every batch has to be measured again before the next {@link #update}. */
    public void setRange(float darkest, float brightest) {
        range.set(darkest, brightest);
    }

    /** A target shaped so that the colours of a batch keep their numbers in it. */
    public static HDRTarget createValues() {
        return new HDRTarget(LEVELS * LEVELS, LEVELS, GL11.GL_NEAREST, false);
    }

    /** @param blacks what black patches show in this square: bloom and fog, which will lie over a layer by themselves */
    public void measure(int texture, int x, int y, int batch, float weight, HDRTarget blacks, ToneScale scale) {
        TonePatches.gather(texture, x, y, measured, batch * TonePatches.COUNT, weight, blacks, scale);
    }

    /**
     * After this frame's {@link #measure}s.
     *
     * @param replaced all of the table is new, as it has to be the first time, and may have nothing to do with the last one
     */
    public void update(boolean replaced) {
        var denoise = PhotonShaders.getToneDenoiseShader();
        var smooth = PhotonShaders.getToneSmoothShader();
        var invert = PhotonShaders.getToneInvertShader();
        if (denoise == null || smooth == null || invert == null) return;
        denoise.setSampler("Measured", measured.getColorTextureId());
        TonePatches.draw(denoise, denoised.frameBufferId, 0, 0, denoised.width, denoised.height, false);
        smooth.setSampler("Measured", denoised.getColorTextureId());
        TonePatches.draw(smooth, table.frameBufferId, 0, 0, table.width, table.height, false);

        var last = inverse;
        inverse = previousInverse;
        previousInverse = last;
        invert.setSampler("Table", table.getColorTextureId());
        invert.setSampler("Previous", previousInverse.getColorTextureId());
        invert.safeGetUniform("Range").set(range.x, range.y);
        invert.safeGetUniform("PreviousRange").set(inverseRange.x, inverseRange.y);
        invert.safeGetUniform("Turn").set(replaced ? -1 : turn);
        TonePatches.draw(invert, inverse.frameBufferId, 0, 0, inverse.width, inverse.height, false);
        inverseRange.set(range);
        turn = (turn + 1) % TURNS;
    }

    /**
     * For a shader that includes {@code pack_tone.glsl} and declares these three.
     *
     * @param stops see {@link Veil#stops}
     */
    public void bind(ShaderInstance shader, float stops) {
        shader.setSampler("ToneTable", table.getColorTextureId());
        shader.setSampler("ToneInverse", inverse.getColorTextureId());
        shader.safeGetUniform("ToneRange").set(range.x - stops, range.y - stops);
    }

    @Override
    public void close() {
        measured.destroyBuffers();
        denoised.destroyBuffers();
        table.destroyBuffers();
        inverse.destroyBuffers();
        previousInverse.destroyBuffers();
    }
}
