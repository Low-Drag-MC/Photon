package com.lowdragmc.photon.client.postfx.runtime;

import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityForm;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;

/** Draws entities into the custom mask, flat and in the pose of the frame. */
final class EntityMask {
    /** @param throughWalls whether what stands in front of them does not matter */
    record Masked(Entity entity, String group, boolean throughWalls) {
    }

    private EntityMask() {
    }

    /** Leaves an empty mask when none of them is to be seen: an effect that reads it is shown nevertheless. */
    static void draw(List<Masked> entities, PostEffectStack stack, int width, int height, int sceneDepth) {
        var shader = PhotonShaders.getEntityMaskShader();
        if (shader == null) return;
        var target = RenderPassPipeline.maskTarget(stack, width, height);
        target.bindWrite(false);
        var camera = PostFXCamera.beginWorld(stack, target.width, target.height);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        // the depth of the scene is in there once an output has written into the mask, and theirs is part of it
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-2, -8);
        RenderSystem.setShader(() -> shader);
        try {
            var seen = entities.stream().filter(masked -> isSeen(masked.entity(), stack)).toList();
            // takes what stands in front of them out of the depth
            GL11.glDepthRange(1, 1);
            RenderSystem.colorMask(false, false, false, false);
            RenderSystem.depthFunc(GL11.GL_ALWAYS);
            for (var masked : seen) if (masked.throughWalls()) draw(masked, shader, camera, sceneDepth);
            GL11.glDepthRange(0, 1);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            for (var masked : seen) draw(masked, shader, camera, sceneDepth);
        } finally {
            GL11.glDepthRange(0, 1);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.polygonOffset(0, 0);
            RenderSystem.disablePolygonOffset();
            RenderSystem.enableCull();
            PostFXCamera.endWorld();
        }
    }

    private static boolean isSeen(Entity entity, PostEffectStack stack) {
        var client = Minecraft.getInstance();
        if (entity.isRemoved() || client.player != null && entity.isInvisibleTo(client.player)) return false;
        if (stack == PostEffectStack.EDITOR_SCENE) return true;
        var camera = client.gameRenderer.getMainCamera();
        // not from the inside
        return entity != camera.getEntity() || camera.isDetached() || entity instanceof LivingEntity living && living.isSleeping();
    }

    private static void draw(Masked masked, ShaderInstance shader, Vec3 camera, int sceneDepth) {
        shader.safeGetUniform("MaskValue").set(MaskGroups.idOf(masked.group()) / 255f);
        shader.safeGetUniform("ThroughWalls").set(masked.throughWalls() ? 1f : 0f);
        var form = EntityForm.of(masked.entity(), true);
        var mesh = form.mesh();
        var geometry = form.geometry();
        var attributes = mesh.attributes();
        var indices = mesh.indices();
        float x = (float) (form.place().x - camera.x), y = (float) (form.place().y - camera.y), z = (float) (form.place().z - camera.z);
        for (int part = 0; part < form.textures().size(); part++) {
            int from = mesh.submeshIndexStart(part), to = mesh.submeshIndexEnd(part);
            if (from >= to) continue;
            var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX);
            for (int i = from; i < to; i++) {
                int at = PhotonMesh.geometryOffset(indices[i]), uv = PhotonMesh.attributeOffset(indices[i]);
                buffer.addVertex(geometry[at] + x, geometry[at + 1] + y, geometry[at + 2] + z).setUv(attributes[uv], attributes[uv + 1]);
            }
            RenderSystem.setShaderTexture(0, form.textures().get(part).getFirst().texture());
            RenderSystem.setShaderTexture(1, sceneDepth);
            BufferUploader.drawWithShader(buffer.buildOrThrow());
        }
    }
}
