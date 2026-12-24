package com.lowdragmc.photon.client.compat.iris;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

/** What the game has set up for drawing in the level, kept to draw something after the level is over. */
@OnlyIn(Dist.CLIENT)
record DrawState(Matrix4f modelView, Matrix4f projection, VertexSorting sorting, float fogStart, float fogEnd,
                 FogShape fogShape, float[] fogColor) {

    static DrawState now() {
        return new DrawState(new Matrix4f(RenderSystem.getModelViewMatrix()), new Matrix4f(RenderSystem.getProjectionMatrix()),
                RenderSystem.getVertexSorting(), RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd(),
                RenderSystem.getShaderFogShape(), RenderSystem.getShaderFogColor().clone());
    }

    /** Draws with it, and puts back what was set up instead. */
    void during(Runnable drawing) {
        var before = now();
        var modelViews = RenderSystem.getModelViewStack();
        modelViews.pushMatrix();
        try {
            modelViews.set(modelView);
            RenderSystem.applyModelViewMatrix();
            apply();
            drawing.run();
        } finally {
            modelViews.popMatrix();
            RenderSystem.applyModelViewMatrix();
            before.apply();
        }
    }

    private void apply() {
        RenderSystem.setProjectionMatrix(projection, sorting);
        RenderSystem.setShaderFogStart(fogStart);
        RenderSystem.setShaderFogEnd(fogEnd);
        RenderSystem.setShaderFogShape(fogShape);
        RenderSystem.setShaderFogColor(fogColor[0], fogColor[1], fogColor[2], fogColor[3]);
    }
}
