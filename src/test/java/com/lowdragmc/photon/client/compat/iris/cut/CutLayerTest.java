package com.lowdragmc.photon.client.compat.iris.cut;

import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CutLayerTest {

    @BeforeAll
    static void thisIsTheRenderThread() {
        if (!RenderSystem.isOnRenderThread()) RenderSystem.initRenderThread();
    }

    /** Small pictures of {@code layers} layers, the first {@code lit} pixels of which are this bright. */
    private static float[] small(int layers, int lit, float brightness) {
        float[] pixels = new float[CutLayer.GLOW_WIDTH * CutLayer.GLOW_HEIGHT * 4 * layers];
        for (int i = 0; i < lit * 4; i++) pixels[i] = brightness;
        return pixels;
    }

    @Test
    void onlyALotOfLightTakesTheExposureAwayFromTheScene() {
        int all = CutLayer.GLOW_WIDTH * CutLayer.GLOW_HEIGHT;
        assertEquals(1, exposureLeft(small(1, 0, 0)));
        assertEquals(1, exposureLeft(small(1, all / 40, 1)));
        assertEquals(0, exposureLeft(small(1, all, 1)));
        assertEquals(0, exposureLeft(small(1, all / 40, 8)));
        float some = exposureLeft(small(1, all / 14, 1));
        assertTrue(some > 0 && some < 1, "" + some);
        // two layers add up
        assertEquals(0, exposureLeft(small(2, all / 5, 1)));
    }

    private static float exposureLeft(float[] pixels) {
        return CutLayer.exposureLeft(CutLayer.glow(pixels, 0));
    }

    @Test
    void whatIsInThePictureAndWhatIsOverTheFrameMakeOneLayer() {
        for (float covers : new float[]{0, 0.3f, 0.9f, 1}) {
            for (float over : new float[]{0, 0.2f, 0.99f}) {
                float inside = CutLayer.inside(covers, over), scene = 0.7f, light = 0.4f;
                float picture = scene * (1 - covers * inside) + light * inside;
                float frame = picture * (1 - covers * over) + light * over;
                assertEquals(scene * (1 - covers) + light, frame, 1e-5, covers + " with " + over + " over the frame");
            }
        }
    }

    @Test
    void whatIsOverTheFrameDoesNotLightThePicture() {
        int all = CutLayer.GLOW_WIDTH * CutLayer.GLOW_HEIGHT;
        float[] hides = small(1, all, 1), light = small(1, all, 1);
        for (int i = 3; i < light.length; i += 4) light[i] = 0;
        assertEquals(CutLayer.glow(hides, 0), CutLayer.glow(hides, 0.9f), 1e-6);
        assertTrue(CutLayer.glow(light, 0.9f) < CutLayer.glow(light, 0) / 10);
    }

    private static void submit(int order, int texture) {
        PackScene.submit(order, texture, PackScene.LayerAlpha.COVERAGE, () -> {
        });
    }

    private static List<Integer> textures(List<PackScene.Layer> layers) {
        return layers.stream().map(PackScene.Layer::colorTexture).toList();
    }

    @Test
    void stepsComeOutInTheirOrderAndOnlyOnce() {
        submit(3, 30);
        PackScene.drawInto(3, canvas -> {
        });
        submit(-1, 10);
        submit(3, 31);
        var steps = PackScene.take();
        assertEquals(List.of(-1, 3, 3, 3), steps.stream().map(PackScene.Step::order).toList());
        assertInstanceOf(PackScene.Drawing.class, steps.get(2));
        assertEquals(List.of(10, 30, 31), textures(PackScene.layers(steps)));
        assertTrue(PackScene.take().isEmpty());
    }

    @Test
    void onlyWhatWasDrawnIsInThePictureAndOnlyInItsLevel() {
        submit(3, 30);
        submit(-1, 10);
        submit(4, 40);
        var steps = PackScene.layers(PackScene.take());
        assertTrue(PackScene.drawnLayers().isEmpty());
        PackScene.drew(steps.get(0), 0.25f);
        assertEquals(List.of(10), textures(PackScene.drawnLayers()));
        PackScene.drew(steps.get(1), 0.25f);
        PackScene.giveBack(List.of(steps.get(2)));
        assertEquals(List.of(10, 30), textures(PackScene.drawnLayers()));
        assertEquals(0.25f, PackScene.drawnOver());
        PackScene.onLevelStart();
        assertTrue(PackScene.drawnLayers().isEmpty());
        assertEquals(0, PackScene.drawnOver());
    }

    @Test
    void nothingOfALevelComesOutInTheNext() {
        submit(0, 10);
        PackScene.drawOver(1, () -> {
        });
        PackScene.onLevelStart();
        submit(0, 11);
        assertEquals(List.of(11), textures(PackScene.layers(PackScene.take())));
    }

    @Test
    void aStepIsDrawnWithWhatWasSetWhenItWasSubmitted() {
        var level = new Matrix4f().rotationY(1);
        var other = new Matrix4f().translation(1, 2, 3);
        var seen = new ArrayList<>();
        use(level, 5);
        PackScene.drawInto(0, canvas -> seen.addAll(set()), () -> seen.addAll(set()));
        use(other, 7);
        var step = (PackScene.Drawing) PackScene.take().getFirst();
        step.drawing().accept(null);
        step.missed().run();
        assertEquals(List.of(level, level, 5f, level, level, 5f), seen);
        assertEquals(List.of(other, other, 7f), set());
    }

    @Test
    void whatHidesTheEffectsIsDrawnAsOftenAsAskedUntilTheNextLevel() {
        var level = new Matrix4f().rotationY(1);
        var seen = new ArrayList<>();
        use(level, 5);
        PackScene.hideEffects(() -> {
            throw new IllegalStateException("one of them fails");
        });
        PackScene.hideEffects(() -> seen.addAll(set()));
        use(new Matrix4f(), 7);
        PackScene.drawHiding();
        PackScene.drawHiding();
        assertEquals(List.of(level, level, 5f, level, level, 5f), seen);
        PackScene.onLevelStart();
        PackScene.drawHiding();
        assertEquals(6, seen.size());
    }

    private static void use(Matrix4f matrix, float fogEnd) {
        RenderSystem.getModelViewStack().set(matrix);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f(matrix), VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.setShaderFogEnd(fogEnd);
    }

    private static List<Object> set() {
        return List.of(new Matrix4f(RenderSystem.getModelViewMatrix()), new Matrix4f(RenderSystem.getProjectionMatrix()),
                RenderSystem.getShaderFogEnd());
    }
}
