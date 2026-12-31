package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.Silhouette;
import com.lowdragmc.photon.client.gameobject.particle.renderer.VertexCapture;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/**
 * An output in a shadow map. The vertex shaders that draw those are not ours and know nothing of particles, so all of
 * the triangles are written down first. What it shows is where the particles were a frame ago.
 */
public final class ShadowCaster implements AutoCloseable {
    /** Bytes of a vertex of {@code shadow_shape.vsh}: position, colour, uv, normal, the second and the last of four bytes each. */
    public static final int STRIDE = 28, COLOR = 12, UV = 16, NORMAL = 24;
    private static final long MOST_BYTES = 64L << 20;
    private static final CustomShaderMaterial SHAPE = new CustomShaderMaterial(Photon.id("shadow_shape"));
    private static final Silhouette ALL = new Silhouette(ResourceLocation.withDefaultNamespace("textures/misc/white.png"));

    /** Draws into the shadow map. */
    @FunctionalInterface
    public interface Map {
        /** @param texture whose alpha says where there is something */
        void draw(int texture, VertexCapture triangles);
    }

    private final VFXOutputDraw draw;
    private final List<VertexCapture> captures = new ArrayList<>();
    private int askedAt = Integer.MIN_VALUE;

    public ShadowCaster(VFXInstance instance, int systemIndex, CompiledVFX.Output output, VFXOutputSetting.Runtime renderer, Emitter owner) {
        draw = new VFXOutputDraw(instance, systemIndex, output, renderer, owner);
    }

    public void preload(PreloadContext context) {
        draw.preload(context);
        SHAPE.preload(draw.pass().instancedContext(), context);
    }

    /** @param frame how the object is once the coming steps are through */
    public void draw(Eye eye, Supplier<ObjectFrame> frame, Map map) {
        var before = draw.eye();
        if (before != null && VFXScheduler.frames() - askedAt <= 1) {
            var shift = new Vector3f((float) (before.position().x - eye.position().x), (float) (before.position().y - eye.position().y),
                    (float) (before.position().z - eye.position().z));
            // the count is a few frames old
            int particles = draw.instance().alive() * 5 / 4 + 256;
            for (int i = 0; i < draw.parts().size(); i++) draw(i, particles, before, shift, map);
        }
        draw.light(eye, frame);
        draw.request();
        askedAt = VFXScheduler.frames();
    }

    private void draw(int index, int particles, Eye before, Vector3f shift, Map map) {
        var part = draw.parts().get(index);
        if (!part.isReady()) return;
        while (captures.size() <= index) captures.add(new VertexCapture());
        var capture = captures.get(index);
        capture.reserve(Math.min(MOST_BYTES, part.vertices(particles) * STRIDE));
        var context = draw.pass().context(part);
        var shader = SHAPE.begin(context);
        shader.safeGetUniform("Shift").set(shift.x, shift.y, shift.z);
        var way = before.rotation().transform(new Vector3f(0, 0, -1));
        shader.safeGetUniform("ViewWay").set(way.x, way.y, way.z);
        var silhouette = part.ownTexture() == 0 ? silhouette() : ALL;
        shader.safeGetUniform("Region").set(silhouette.u0(), silhouette.v0(), silhouette.u1(), silhouette.v1());
        RenderSystem.setShader(() -> shader);
        part.draw(shader, capture);
        // Iris keeps depth and colour from being written until then
        shader.clear();
        SHAPE.end(context);
        map.draw(part.ownTexture() != 0 ? part.ownTexture() : Minecraft.getInstance().getTextureManager().getTexture(silhouette.texture()).getId(), capture);
    }

    private Silhouette silhouette() {
        for (var setting : draw.renderer().getMaterials()) {
            var silhouette = setting.getMaterial().silhouette();
            if (silhouette != null) return silhouette;
        }
        return ALL;
    }

    @Override
    public void close() {
        draw.close();
        captures.forEach(VertexCapture::close);
        captures.clear();
    }
}
