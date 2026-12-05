package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.shadergraph.PhotonShaderCompiler;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import org.jetbrains.annotations.NotNull;

import java.util.function.BiConsumer;

/**
 * Shows the scene behind the particle, pushed around by a noise; the colour tints it and the alpha blends it in.
 * The scene is copied once per pass, so hazes drawn in the same pass do not see each other.
 */
@OnlyIn(Dist.CLIENT)
public class KilaScreenDistortion extends KilaModule {
    @Persisted(subPersisted = true)
    public final KilaTexture texture = new KilaTexture(KilaTextures.NOISE_FLOW).scroll(0.05f, 0.2f);
    /** screen uv per unit of noise */
    @Persisted(subPersisted = true)
    public final KilaDriver strength = new KilaDriver(0.02f);
    /** what stands in front of the haze is not pulled into it; costs the scene depth copy */
    @Persisted
    public boolean keepForeground = true;
    /** colour fringe: red pushed further and blue less far than green */
    @Persisted
    public float chromatic;
    @Persisted
    public Source source = Source.TEXTURE;
    /** adds its push to the other stacked distortions; the frame is bent once by the sum */
    @Persisted
    public boolean stack;
    /** the texture value that pushes nothing */
    @Persisted
    public float neutral = 0.5f;
    /** the push across and up, each times the strength */
    @Persisted
    public float gainX = 1;
    @Persisted
    public float gainY = 1;
    /** the push is weighed by the texture's alpha */
    @Persisted
    public boolean textureAlpha;
    /** shifts the texture, after its own tiling and scroll */
    @Persisted(subPersisted = true)
    public final KilaDriver offsetU = new KilaDriver(0);
    @Persisted(subPersisted = true)
    public final KilaDriver offsetV = new KilaDriver(0);
    /** stacked, it only bends what is behind: its colour neither tints nor darkens it */
    @Persisted
    public boolean vectorOnly;
    /** stacked, it fringes as well; off in materials saved before stacked draws could */
    @Persisted
    public boolean stackedFringe = true;
    /** whether this draw stacks: asked of the pipeline per draw, not saved */
    public boolean stacking;

    public enum Source {
        /** the texture's red and green, both ways */
        TEXTURE,
        /** the surface's normal, curved by Shading: glass and water */
        NORMAL
    }

    @Override
    public String id() {
        return "screen_distortion";
    }

    @Override
    public Category category() {
        return Category.COLOR;
    }

    /** The colour fringe a stacked draw of it adds. */
    public float stackedChromatic() {
        return stackedFringe ? chromatic : 0;
    }

    @Override
    public void deserializeNBT(HolderLookup.@NotNull Provider provider, @NotNull CompoundTag tag) {
        super.deserializeNBT(provider, tag);
        if (!tag.contains("stackedFringe")) stackedFringe = false;
    }

    /** Whether the push is read any other way than {@code (texture * 2 - 1) * strength}. */
    public boolean encoded() {
        if (gainX != 1 || gainY != 1) return true;
        return source == Source.TEXTURE && (neutral != 0.5f || textureAlpha);
    }

    /** Whether an offset, fixed or per particle, moves the texture; without one it costs nothing. */
    public boolean offset() {
        return source == Source.TEXTURE && (offsetU.isDriven() || offsetV.isDriven() || offsetU.value != 0 || offsetV.value != 0);
    }

    @Override
    public long structure() {
        long encoding = (encoded() ? 64 : 0) | (offset() ? 128 : 0);
        if (stacking) return 8 | (source == Source.NORMAL ? 4 : 0) | (stackedChromatic() != 0 ? 16 : 0) | encoding;
        return (keepForeground ? 1 : 0) | (chromatic != 0 ? 2 : 0) | (source == Source.NORMAL ? 4 : 0) | encoding;
    }

    @Override
    public void declare(KilaLayout.Builder layout) {
        layout.define("KILA_SCREEN_DISTORT").vec4("KilaScreenParams").params(KilaParam.SCREEN_STRENGTH);
        if (source == Source.NORMAL) {
            layout.define("KILA_SCREEN_NORMAL");
        } else {
            layout.fragmentUvChain("KilaScreen").source("SCREEN", "KilaScreen", texture, false);
        }
        if (encoded()) layout.define("KILA_SCREEN_ENCODE").vec4("KilaScreenEncode", 0.5f, 1, 1, 0);
        if (offset()) layout.define("KILA_SCREEN_UV_OFFSET").params(KilaParam.SCREEN_OFFSET_U, KilaParam.SCREEN_OFFSET_V);
        // stacked, the push is all it writes: the scene is read once, by the bend
        if (stacking) {
            layout.define("KILA_SCREEN_STACK");
            if (stackedChromatic() != 0) layout.define("KILA_SCREEN_STACK_CHROMA");
            return;
        }
        layout.sampler(PhotonShaderCompiler.SCENE_COLOR);
        if (chromatic != 0) layout.define("KILA_SCREEN_CHROMA");
        if (keepForeground) {
            layout.define("KILA_SCREEN_DEPTH").mat4("U_InverseProjectionMatrix").sampler(PhotonShaderCompiler.SCENE_DEPTH);
        }
    }

    @Override
    public void apply(ShaderInstance shader, MaterialContext context, float[] scratch) {
        if (source == Source.TEXTURE) {
            texture.uploadUv(shader, "KilaScreen");
            if (texture.isProcedural()) texture.uploadSource(shader, "KilaScreen", scratch);
            shader.safeGetUniform("KilaScreenOpts").set(texture.flags(), 0, 0, 0);
        }
        if (encoded()) shader.safeGetUniform("KilaScreenEncode").set(neutral, gainX, gainY, textureAlpha ? 1f : 0f);
        if (stacking) {
            // as when it shows the scene: the tint is not lit or fogged
            shader.safeGetUniform("KilaScreenParams").set(1f, 0f, stackedChromatic(), vectorOnly ? 1f : 0f);
            return;
        }
        int scene = 0;
        if (!context.isRenderingPreview()) {
            var pipeline = RenderPassPipeline.getCurrent();
            if (pipeline != null) scene = pipeline.getSceneSamplers().colorTexture();
        }
        boolean depth = keepForeground && scene > 0 && KilaDepth.bindSceneDepth(shader, context);
        if (scene > 0) {
            shader.setSampler(PhotonShaderCompiler.SCENE_COLOR, scene);
        } else {
            // null is what ShaderInstance.apply skips
            //noinspection DataFlowIssue
            shader.setSampler(PhotonShaderCompiler.SCENE_COLOR, null);
        }
        shader.safeGetUniform("KilaScreenParams").set(scene > 0 ? 1f : 0f, depth ? 1f : 0f, chromatic, 0f);
    }

    @Override
    public void textures(java.util.function.Consumer<KilaTexture> out) {
        if (source == Source.TEXTURE) out.accept(texture);
    }

    @Override
    public void drivers(BiConsumer<KilaParam, KilaDriver> out) {
        out.accept(KilaParam.SCREEN_STRENGTH, strength);
        if (offset()) {
            out.accept(KilaParam.SCREEN_OFFSET_U, offsetU);
            out.accept(KilaParam.SCREEN_OFFSET_V, offsetV);
        }
    }

    @Override
    public void buildModuleConfigurator(ConfiguratorGroup group) {
        KilaUI.driver(group, "kila.screen_distortion.strength", strength, -0.5f, 0.5f);
        KilaUI.number(group, "kila.screen_distortion.gain_x", () -> gainX, v -> gainX = v, 1, -4, 4);
        KilaUI.number(group, "kila.screen_distortion.gain_y", () -> gainY, v -> gainY = v, 1, -4, 4);
        KilaUI.bool(group, "kila.screen_distortion.stack", () -> stack, v -> stack = v);
        KilaUI.showWhen(group, KilaUI.bool(group, "kila.screen_distortion.vector_only", () -> vectorOnly, v -> vectorOnly = v),
                () -> stack);
        KilaUI.bool(group, "kila.screen_distortion.keep_foreground", () -> keepForeground, v -> keepForeground = v);
        KilaUI.number(group, "kila.screen_distortion.chromatic", () -> chromatic, v -> chromatic = v, 0, -1, 1);
        KilaUI.showWhen(group, KilaUI.bool(group, "kila.screen_distortion.stacked_fringe", () -> stackedFringe, v -> stackedFringe = v),
                () -> stack);
        KilaUI.choice(group, "kila.screen_distortion.source", Source.values(), () -> source, v -> source = v);
        var noise = KilaUI.subGroup(group, "kila.screen_distortion.texture_group", false);
        KilaUI.texture(noise, "kila.screen_distortion.texture", texture, KilaUI.TextureKind.VECTOR, true, true);
        KilaUI.number(noise, "kila.screen_distortion.neutral", () -> neutral, v -> neutral = v, 0.5f, 0, 1);
        KilaUI.bool(noise, "kila.screen_distortion.texture_alpha", () -> textureAlpha, v -> textureAlpha = v);
        KilaUI.driver(noise, "kila.screen_distortion.offset_u", offsetU, -16, 16);
        KilaUI.driver(noise, "kila.screen_distortion.offset_v", offsetV, -16, 16);
        KilaUI.showWhen(group, noise, () -> source == Source.TEXTURE);
    }
}
