package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.lowdragmc.photon.client.compat.iris.cut.LightAround.HEIGHT;
import static com.lowdragmc.photon.client.compat.iris.cut.LightAround.WIDTH;

/**
 * What became of the layers in the pack's picture: the light it was handed where they are, against what is on the screen
 * once it is done. The patches only tell how a pack shows something small. This tells how it shows what is there,
 * however large it is. Only whose light it is that lies over a layer cannot be seen: it is taken to be the layers' for
 * as much as the light around is, and what is another's is the pack's to lay over things.
 */
public final class Outcome implements AutoCloseable {
    /** As in {@code tone_outcome.fsh}, each way. */
    private static final int TAPS = 4;
    /** Of the layers, in pixels of the report. */
    private static final float ENOUGH = 0.5f;

    private @Nullable HDRTarget handed;
    private @Nullable HDRTarget report;

    /** How many stops brighter some part of a layer came out, and how much of it says so. */
    private record Told(float stops, float weight) {
    }

    /** @param picture that the pack is about to make something of, the layers in it */
    public void keep(int picture) {
        if (handed == null) handed = new HDRTarget(WIDTH * TAPS, HEIGHT * TAPS, GL11.GL_NEAREST, false);
        PicturePlacement.samples(picture, handed);
    }

    /**
     * Later in the frame of a {@link #keep}.
     *
     * @param stops the table was bound with for the layers
     * @return the report to be read back for {@link #areThere} and {@link #stops}, for as many layers and maybe more
     */
    public HDRTarget compare(List<PackScene.Layer> layers, int screen, ToneTable table, float stops, DistanceFade fade) {
        int height = HEIGHT * layers.size();
        if (report == null || report.height < height) {
            if (report != null) report.destroyBuffers();
            report = new HDRTarget(WIDTH, height, GL11.GL_NEAREST, false);
        }
        var shader = PhotonShaders.getToneOutcomeShader();
        table.bind(shader, stops);
        fade.bind(shader);
        shader.setSampler("Handed", handed.getColorTextureId());
        shader.setSampler("Screen", screen);
        shader.safeGetUniform("Less").set((float) Math.pow(2, stops));
        for (int i = 0; i < layers.size(); i++) {
            shader.setSampler("Layer", layers.get(i).colorTexture());
            shader.safeGetUniform("Corner").set((float) i * HEIGHT);
            TonePatches.draw(shader, report.frameBufferId, 0, i * HEIGHT, WIDTH, HEIGHT, false, true);
        }
        return report;
    }

    /** Whether there is enough of the layers in the picture for anything. */
    public static boolean areThere(float[] pixels, int layers) {
        float all = 0;
        for (int i = 0; i < layers * WIDTH * HEIGHT; i++) all += pixels[i * 4 + 2];
        return all >= ENOUGH;
    }

    /**
     * How many stops brighter than patches of the same the layers show by their own light, half of them by more and half
     * by less. Not a number if none of them would show any different, as white does not.
     *
     * @param around the light in the picture then, the layers in it
     */
    public static float stops(float[] pixels, int layers, LightAround around) {
        float[] ours = new float[WIDTH * HEIGHT];
        for (int i = 0; i < layers * ours.length; i++) ours[i % ours.length] += pixels[i * 4 + 3];
        var oursAround = new LightAround(ours);
        List<Told> told = new ArrayList<>();
        float all = 0;
        for (int i = 0; i < layers * ours.length; i++) {
            float weight = pixels[i * 4 + 1];
            if (!(weight > 0)) continue;
            int x = i % WIDTH, y = i / WIDTH % HEIGHT;
            float share = Math.min(1, oursAround.bloom(x, y) / Math.max(around.bloom(x, y), 1e-9f));
            float laidOver = Math.max(0, pixels[i * 4] / weight - 1);
            told.add(new Told((float) (Math.log(1 + share * laidOver) / Math.log(2)), weight));
            all += weight;
        }
        if (all < ENOUGH) return Float.NaN;
        told.sort(Comparator.comparingDouble(Told::stops));
        float less = 0;
        for (var one : told) {
            less += one.weight;
            if (less >= all / 2) return one.stops;
        }
        return Float.NaN;
    }

    @Override
    public void close() {
        if (handed != null) handed.destroyBuffers();
        if (report != null) report.destroyBuffers();
        handed = report = null;
    }
}
