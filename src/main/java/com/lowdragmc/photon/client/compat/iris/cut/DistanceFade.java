package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.client.PhotonShaders;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11;

import java.util.Arrays;

/**
 * How many stops less light the pack's tone curve pass makes of the same colour the farther away it is. Packs brighten
 * what is far for their bloom to turn it into fog, and take that back in the pass with the tone curve, by the depth of
 * the pixel: what was laid over the sky in between would be left with a fraction of its light.
 *
 * <p>Found with a square of patches in which each row of greys is as far away as one of the {@link #DISTANCES}: by how
 * much further along its row the pack shows the same.
 */
public final class DistanceFade implements AutoCloseable {
    /** As in {@code pack_distance.glsl}: evenly spaced from {@code 2^}{@link #NEAREST} to {@code 2^}{@link #FARTHEST} blocks, and the sky. */
    static final int DISTANCES = 19;
    static final float NEAREST = 2.0f, FARTHEST = 10.5f;
    static final int GREYS = TonePatches.COUNT / DISTANCES;
    /** What a depth buffer has for things about as far away as the nearest of them. */
    public static final float NEAREST_DEPTH = 0.9875f;

    /** The brightnesses that are looked for in the rows, as shares of the nearest row's range. */
    private static final float DARKEST_LEVEL = 0.2f, BRIGHTEST_LEVEL = 0.75f;
    private static final int LEVELS = 8;
    private static final float LEAST_RANGE = 0.25f;
    /** Of all ups and downs along a row the share of the ups; about half of them in a picture that is bent. */
    private static final float LEAST_ORDER = 0.75f;
    /** So many greys of a row farther away are taken together for that: most of them are dark, with fog and grain over them. */
    private static final int TOGETHER = 4;
    private static final float WEIGHT = 0.5f;
    /** Less is hardly more than the noise in it; and less than that when it is done with. */
    private static final float LEAST_STOPS = 0.06f, NO_STOPS = 0.03f;
    /**
     * In stops, as in {@link Veil}: a pack that takes back what it gave stays below. With more there is a fog before the
     * sky that lets nothing through, and what is to show there would light up all of the picture.
     */
    private static final float THICK = 5, THIN = 4;
    /** After so many looks that say nothing it is as if there was nothing to it. */
    private static final int MOST_IN_VAIN = 10;

    private final float[] stops = new float[DISTANCES];
    private boolean isKnown;
    private int inVain;
    private boolean matters, thick;
    private @Nullable HDRTarget report;
    private @Nullable HDRTarget texture;
    private boolean outdated = true;
    private int depth;
    private final Matrix4f toView = new Matrix4f();

    public DistanceFade() {
        forget();
    }

    /** Fills a square of a target that stands in for the depth, as large as the screen, with the patches' distances. */
    public static void drawDepths(int framebuffer, int x, int y, int width, int height, Matrix4fc projection) {
        var shader = PhotonShaders.getToneDistancesShader();
        if (shader == null) return;
        shader.safeGetUniform("Corner").set((float) x, (float) y);
        shader.safeGetUniform("Screen").set((float) width, (float) height);
        shader.safeGetUniform("Projection").set(new Matrix4f(projection));
        shader.safeGetUniform("ToView").set(new Matrix4f(projection).invert());
        TonePatches.draw(shader, framebuffer, x, y, TonePatches.SIZE, TonePatches.SIZE, false);
    }

    /** Fills the same square of the scene with their greys. */
    public static void drawGreys(int framebuffer, int x, int y) {
        TonePatches.drawGreys(framebuffer, x, y, GREYS, 0);
    }

    /** The target for the patches as the pack shows them, to be read back for {@link #look}. */
    public HDRTarget report() {
        if (report == null) report = TonePatches.createSquare();
        return report;
    }

    public void look(float[] pixels) {
        float[] found = of(pixels);
        if (found == null) {
            inVain++;
            return;
        }
        for (int i = 0; i < DISTANCES; i++) {
            if (Float.isNaN(found[i])) continue;
            stops[i] = Float.isNaN(stops[i]) ? found[i] : stops[i] + (found[i] - stops[i]) * WEIGHT;
        }
        isKnown = true;
        float most = 0;
        for (int i = 0; i < DISTANCES; i++) most = Math.max(most, Math.abs(stops(i)));
        matters = most >= (matters ? NO_STOPS : LEAST_STOPS);
        thick = most > (thick ? THIN : THICK);
        outdated = true;
    }

    /** For each distance, or not a number where nothing can be told; null if that is so for the nearest one. */
    static float @Nullable [] of(float[] pixels) {
        if (!isInOrder(pixels, 0, 1)) return null;
        float black = shown(pixels, 0, 0), top = black;
        for (int i = 0; i < GREYS; i++) top = Math.max(top, shown(pixels, 0, i));
        if (top - black < LEAST_RANGE) return null;
        float[] stops = new float[DISTANCES];
        for (int distance = 1; distance < DISTANCES; distance++) {
            stops[distance] = isInOrder(pixels, distance, TOGETHER) ? stops(pixels, distance, black, top) : Float.NaN;
        }
        return stops;
    }

    private static boolean isInOrder(float[] pixels, int distance, int together) {
        float up = 0, moves = 0, before = 0;
        for (int i = 0; i < GREYS / together; i++) {
            float mean = 0;
            for (int j = 0; j < together; j++) mean += shown(pixels, distance, i * together + j) / together;
            if (i > 0) {
                up += Math.max(0, mean - before);
                moves += Math.abs(mean - before);
            }
            before = mean;
        }
        return moves > 0 && up / moves >= LEAST_ORDER;
    }

    /** The middle one of what the levels say. */
    private static float stops(float[] pixels, int distance, float black, float top) {
        float[] apart = new float[LEVELS];
        int count = 0;
        for (int i = 0; i < LEVELS; i++) {
            float level = black + (top - black) * (DARKEST_LEVEL + (BRIGHTEST_LEVEL - DARKEST_LEVEL) * i / (LEVELS - 1));
            float there = grey(pixels, distance, level);
            if (!Float.isNaN(there)) apart[count++] = there - grey(pixels, 0, level);
        }
        if (count < LEVELS / 2) return Float.NaN;
        Arrays.sort(apart, 0, count);
        return (apart[(count - 1) / 2] + apart[count / 2]) / 2;
    }

    /** Log2 of the grey that shows as that, from the bright end: the darks have fog and grain over them. */
    private static float grey(float[] pixels, int distance, float level) {
        int i = GREYS - 1;
        while (i >= 0 && shown(pixels, distance, i) >= level) i--;
        if (i < 0 || i == GREYS - 1) return Float.NaN;
        float low = shown(pixels, distance, i), high = shown(pixels, distance, i + 1);
        return ToneCurve.DARKEST + (ToneCurve.BRIGHTEST - ToneCurve.DARKEST) * (i + (level - low) / (high - low)) / (GREYS - 1);
    }

    private static float shown(float[] pixels, int distance, int grey) {
        float luma = ToneCurve.luma(pixels, (distance * GREYS + grey) * 4);
        return luma > 0 ? Math.min(luma, 1) : 0; // NaN is none
    }

    /** As long as nothing could be told there, that of the next nearer one. */
    float stops(int distance) {
        int known = distance;
        while (Float.isNaN(stops[known])) known--;
        return stops[known];
    }

    /** Whether there were looks enough to say whether it {@link #matters}. */
    public boolean isSettled() {
        return isKnown || inVain >= MOST_IN_VAIN;
    }

    /** Whether a colour that is far away may show as another than it does near. */
    public boolean mayMatter() {
        return matters || !isSettled();
    }

    /** Whether it is known by how much, for every pixel. */
    public boolean matters() {
        return matters && depth != 0;
    }

    /** Whether so little of what is far away comes through that nothing can be made to show there. */
    public boolean isThick() {
        return thick;
    }

    public void forget() {
        isKnown = matters = thick = false;
        inVain = 0;
        Arrays.fill(stops, 1, DISTANCES, Float.NaN);
        outdated = true;
    }

    /**
     * In every frame, before the {@link #bind}s in it.
     *
     * @param depth the depth texture the pack goes by, as large as the screen; 0 if it is not
     */
    public void at(int depth, Matrix4fc projection) {
        this.depth = depth;
        toView.set(projection).invert();
    }

    /** For a shader that includes {@code pack_distance.glsl}. */
    public void bind(ShaderInstance shader) {
        if (!matters()) {
            bindNone(shader);
            return;
        }
        shader.safeGetUniform("Fades").set(1);
        shader.setSampler("PackDepth", depth);
        shader.setSampler("ByDistance", texture());
        shader.safeGetUniform("ToView").set(toView);
    }

    static void bindNone(ShaderInstance shader) {
        shader.safeGetUniform("Fades").set(0);
        // the last ones may be gone by now
        shader.setSampler("PackDepth", 0);
        shader.setSampler("ByDistance", 0);
    }

    private int texture() {
        if (texture == null) texture = new HDRTarget(DISTANCES, 1, GL11.GL_NEAREST, false);
        if (outdated) {
            outdated = false;
            float[] pixels = new float[DISTANCES * 4];
            for (int i = 0; i < DISTANCES; i++) pixels[i * 4] = stops(i);
            TonePatches.fill(texture, pixels);
        }
        return texture.getColorTextureId();
    }

    @Override
    public String toString() {
        return "%.1f stops less light in the sky".formatted(stops(DISTANCES - 1));
    }

    @Override
    public void close() {
        if (texture != null) texture.destroyBuffers();
        if (report != null) report.destroyBuffers();
        texture = report = null;
        outdated = true;
    }
}
