package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.function.BiConsumer;

/**
 * Parallax occlusion mapping: a height field sunk into the surface moves the mesh uv every slot reads, so a flat quad
 * looks carved. The frame comes from screen derivatives, so it works on any uv-mapped geometry without tangents; a
 * billboard turned to the camera shows little of it, since the view runs straight into it.
 */
@OnlyIn(Dist.CLIENT)
public class KilaParallax extends KilaModule {
    /** ⚠️ ordinals MIRRORED IN {@code kila.fsh} (KilaParallaxOpts.y). */
    public enum Mode {
        /** one read: cheap, swims at steep angles */
        OFFSET,
        /** steps down the view ray until it goes under the field */
        OCCLUSION
    }

    @Persisted
    public Mode mode = Mode.OCCLUSION;
    @Persisted(subPersisted = true)
    // the dissolve's and the layer's default: a module added with defaults costs no sampler
    public final KilaTexture height = new KilaTexture(KilaTextures.NOISE_CLOUD);
    /** as a share of the quad's size */
    @Persisted(subPersisted = true)
    public final KilaDriver depth = new KilaDriver(0.1f);
    /** the height texture is a depth map: white is deep */
    @Persisted
    public boolean invert;
    /** layers looking straight on */
    @Persisted
    public int minLayers = 8;
    /** layers at a grazing angle */
    @Persisted
    public int maxLayers = 32;
    /** halvings between the two layers the ray crossed between */
    @Persisted
    public int refine = 0;
    /** what the parallax moves out of the unit square is cleared, as at a mesh's edge */
    @Persisted
    public boolean clipEdges;

    @Override
    public String id() {
        return "parallax";
    }

    @Override
    public Category category() {
        return Category.TEXTURE;
    }

    @Override
    public void declare(KilaLayout.Builder layout) {
        layout.define("KILA_PARALLAX").fragmentUvChain("KilaParallax").vec4("KilaParallaxParams", 8, 32, 0, 0)
                .source("PARALLAX", "KilaParallax", height, true).params(KilaParam.PARALLAX_DEPTH);
    }

    @Override
    public void apply(ShaderInstance shader, MaterialContext context, float[] scratch) {
        height.uploadUv(shader, "KilaParallax");
        shader.safeGetUniform("KilaParallaxOpts").set(height.flags(), mode.ordinal(), invert ? 1 : 0, clipEdges ? 1 : 0);
        int fewest = Math.max(1, Math.min(minLayers, 64));
        shader.safeGetUniform("KilaParallaxParams").set(fewest, Math.max(fewest, Math.min(maxLayers, 64)),
                Math.max(0, Math.min(refine, 8)), 0f);
        height.uploadSource(shader, "KilaParallax", scratch);
    }

    @Override
    public void drivers(BiConsumer<KilaParam, KilaDriver> out) {
        out.accept(KilaParam.PARALLAX_DEPTH, depth);
    }

    @Override
    public void textures(java.util.function.Consumer<KilaTexture> out) {
        out.accept(height);
    }

    @Override
    public void buildModuleConfigurator(ConfiguratorGroup group) {
        KilaUI.choice(group, "kila.parallax.mode", Mode.values(), () -> mode, v -> mode = v);
        KilaUI.driver(group, "kila.parallax.depth", depth, -1, 1);
        KilaUI.texture(group, "kila.parallax.height", height, KilaUI.TextureKind.SCALAR, true, true);
        KilaUI.bool(group, "kila.parallax.invert", () -> invert, v -> invert = v);
        KilaUI.showWhen(group, KilaUI.integer(group, "kila.parallax.min_layers", () -> minLayers, v -> minLayers = v,
                8, 1, 64), () -> mode == Mode.OCCLUSION);
        KilaUI.showWhen(group, KilaUI.integer(group, "kila.parallax.max_layers", () -> maxLayers, v -> maxLayers = v,
                32, 1, 64), () -> mode == Mode.OCCLUSION);
        KilaUI.showWhen(group, KilaUI.integer(group, "kila.parallax.refine", () -> refine, v -> refine = v, 0, 0, 8),
                () -> mode == Mode.OCCLUSION);
        KilaUI.bool(group, "kila.parallax.clip_edges", () -> clipEdges, v -> clipEdges = v);
    }
}
