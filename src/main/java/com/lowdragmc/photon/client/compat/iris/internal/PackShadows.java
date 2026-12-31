package com.lowdragmc.photon.client.compat.iris.internal;

import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.gameobject.particle.renderer.VertexCapture;
import com.lowdragmc.photon.client.vfx.render.Eye;
import com.lowdragmc.photon.client.vfx.render.ShadowCaster;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.programs.ShaderKey;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.vertices.ImmediateState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11C;

import static org.lwjgl.opengl.GL15C.*;
import static org.lwjgl.opengl.GL20C.*;
import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.opengl.GL40C.GL_PATCHES;

/** GPU particles in the shadow map of a pack, with the shader it has for entities there: how it bends the map is up to that. */
public final class PackShadows {
    private static int vertexArray;

    private PackShadows() {
    }

    /** @param reach half of what the shadow map is wide, in blocks */
    public static void draw(IrisRenderingPipeline pipeline, float reach) {
        var minecraft = Minecraft.getInstance();
        var shader = pipeline.getShaderMap().getShader(ShaderKey.SHADOW_ENTITIES_CUTOUT);
        if (shader == null || minecraft.level == null) return;
        var light = new Eye(minecraft.gameRenderer.getMainCamera().getPosition(),
                ShadowRenderer.MODELVIEW.getUnnormalizedRotation(new Quaternionf()).conjugate());
        VFXEmitter.castShadows(minecraft.level, light, reach, (texture, triangles) -> draw(shader, texture, triangles));
    }

    private static void draw(ShaderInstance shader, int texture, VertexCapture triangles) {
        var captured = CapturedRenderingState.INSTANCE;
        captured.setCurrentEntity(-1);
        captured.setCurrentBlockEntity(0);
        captured.setCurrentRenderedItem(-1);
        var minecraft = Minecraft.getInstance();
        minecraft.gameRenderer.overlayTexture().setupOverlayColor();
        minecraft.gameRenderer.lightTexture().turnOnLightLayer();
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11C.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.colorMask(true, true, true, true);
        shader.setDefaultUniforms(VertexFormat.Mode.TRIANGLES, ShadowRenderer.MODELVIEW, ShadowRenderer.PROJECTION, minecraft.getWindow());
        shader.apply();
        if (vertexArray == 0) vertexArray = glGenVertexArrays();
        glBindVertexArray(vertexArray);
        glBindBuffer(GL_ARRAY_BUFFER, triangles.buffer());
        layOut(shader.getVertexFormat());
        triangles.draw(ImmediateState.usingTessellation ? GL_PATCHES : GL_TRIANGLES);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
        BufferUploader.invalidate();
        shader.clear();
        minecraft.gameRenderer.lightTexture().turnOffLightLayer();
        minecraft.gameRenderer.overlayTexture().teardownOverlayColor();
    }

    /** Has the shader find what is there, and of the rest what an entity without anything special has. */
    private static void layOut(VertexFormat format) {
        var names = format.getElementAttributeNames();
        for (int i = 0; i < names.size(); i++) {
            glEnableVertexAttribArray(i);
            switch (names.get(i)) {
                case "Position" -> glVertexAttribPointer(i, 3, GL_FLOAT, false, ShadowCaster.STRIDE, 0);
                case "Color" -> glVertexAttribPointer(i, 4, GL_UNSIGNED_BYTE, true, ShadowCaster.STRIDE, ShadowCaster.COLOR);
                case "UV0", "mc_midTexCoord" -> glVertexAttribPointer(i, 2, GL_FLOAT, false, ShadowCaster.STRIDE, ShadowCaster.UV);
                case "Normal" -> glVertexAttribPointer(i, 3, GL_BYTE, true, ShadowCaster.STRIDE, ShadowCaster.NORMAL);
                default -> {
                    glDisableVertexAttribArray(i);
                    other(i, names.get(i), format.getElements().get(i));
                }
            }
        }
    }

    private static void other(int at, String name, VertexFormatElement element) {
        if (element.usage() != VertexFormatElement.Usage.UV || element.type() == VertexFormatElement.Type.FLOAT) {
            glVertexAttrib4f(at, 1, 0, 0, 1);
        } else if (element.type() == VertexFormatElement.Type.USHORT) {
            glVertexAttribI4ui(at, 0xFFFF, 0, 0xFFFF, 1);
        } else {
            boolean lit = name.equals("UV2");
            glVertexAttribI4i(at, lit ? 240 : 0, lit ? 240 : 10, 0, 1);
        }
    }
}
