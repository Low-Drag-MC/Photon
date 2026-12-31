package com.lowdragmc.photon.client.gameobject.emitter.data.material;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.texture.DynamicTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites;
import com.lowdragmc.lowdraglib2.registry.ILDLRegisterClient;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.utils.PersistedParser;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.vfyjxf.taffy.style.AlignItems;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;
import java.util.function.Supplier;
import org.joml.Vector2i;

/**
 * @author KilaBash
 * @date 2023/5/29
 * @implNote Material
 */
@OnlyIn(Dist.CLIENT)
@ParametersAreNonnullByDefault
public interface IMaterial extends IConfigurable, IPersistedSerializable, ILDLRegisterClient<IMaterial, Supplier<IMaterial>> {
    // region builtin material
    @LDLRegisterClient(name = "missing", registry = "photon:material", manual = true)
    final class MissingMaterial implements IMaterial {
        /**
         * ⚠️ A material MUST honour the {@link MaterialContext}. This one used to return vanilla's
         * {@code rendertype_solid} and ignore it, which draws correctly on the CPU path — the vertices
         * arrive already transformed — and catastrophically under GPU instancing, where the transform
         * lives in per-instance attributes that a vanilla program does not declare. Every model then drew
         * untransformed at the origin, enormous. Delegating to a real material keeps the missing-texture
         * look and compiles the right variant for whatever pass is drawing.
         */
        @Nullable
        private TextureMaterial fallback;

        private TextureMaterial fallback() {
            if (fallback == null) {
                fallback = new TextureMaterial(MissingTextureAtlasSprite.getLocation());
            }
            return fallback;
        }

        @Override
        public ShaderInstance begin(MaterialContext context) {
            return fallback().begin(context);
        }

        @Override
        public void end(MaterialContext context) {
            fallback().end(context);
        }

        @Override
        public void preload(MaterialContext context, PreloadContext preload) {
            fallback().preload(context, preload);
        }

        @Override
        public IGuiTexture preview() {
            return IGuiTexture.MISSING_TEXTURE;
        }
    };
    MissingMaterial MISSING = new MissingMaterial();
    // endregion

    Codec<IMaterial> CODEC = PhotonRegistries.MATERIALS.optionalCodec().dispatch(ILDLRegisterClient::getRegistryHolderOptional,
            optional -> optional.map(holder -> PersistedParser.createCodec(holder.value()).fieldOf("data"))
                    .orElseGet(() -> MapCodec.unit(MISSING)));

    @Nullable
    default CompoundTag serializeWrapper() {
        return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, this).result().orElse(null);
    }

    static IMaterial deserializeWrapper(Tag tag) {
        return CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(MISSING);
    }

    ShaderInstance begin(MaterialContext context);

    IGuiTexture preview();

    default void end(MaterialContext context) {

    }

    /**
     * Report what drawing with {@code context} would otherwise compile or load on first use: the program
     * variant and the textures it binds. Called on the render thread outside any draw, so it must not bind
     * state. Does nothing by default; {@link ShaderInstanceMaterial} compiles its variant.
     */
    default void preload(MaterialContext context, PreloadContext preload) {
    }

    /** {@code PhotonGpuChannels} bits of the additional-data channels this material reads; passes upload them. */
    default long getUsedChannelMask() {
        return 0L;
    }

    /** Columns and rows of the sheet of pictures it plays by itself, or null when it has none. */
    @Nullable
    default Vector2i sheet() {
        return null;
    }

    /** Whether this material reads user custom data; passes then upload the {@code PhotonCustomData} buffer. */
    default boolean usesCustomData() {
        return false;
    }

    /** What the alpha of a texture leaves of a particle, for the shadows it casts. Null when all of it is there. */
    @Nullable
    default Silhouette silhouette() {
        return null;
    }

    default boolean usesTexture(ResourceLocation location) {
        return false;
    }

    /** Whether it reads vertex colours or further UVs of the mesh. */
    default boolean usesMeshAttributes() {
        return false;
    }

    /**
     * Whether this material reads the colours of the scene ({@code RenderPassPipeline.getSceneSamplers()}). Under a
     * shader pack effects that do are drawn later, once the pack has lit its scene.
     *
     * @param distortionStacks whether {@code StackedDistortion} can bend the scene for it where it is drawn
     */
    default boolean readsSceneColor(boolean distortionStacks) {
        return false;
    }

    /** Channels this material reads from each custom-data stream (index = stream, 0 = none), when it knows. */
    default int[] requiredCustomChannels() {
        return new int[0];
    }

    /** The render state this material asks for, or null to leave it to the {@code MaterialSetting}. */
    @Nullable
    default MaterialRenderState getPreferredRenderState() {
        return null;
    }

    default IMaterial copy() {
        return CODEC.encodeStart(NbtOps.INSTANCE, this).result()
                .flatMap(tag -> CODEC.parse(NbtOps.INSTANCE, tag).result())
                .orElse(MISSING);
    }

    default void createPreview(ConfiguratorGroup father) {
        father.addConfigurators(new Configurator("ldlib.gui.editor.group.preview")
                .addChild(new UIElement().layout(layout -> {
                            layout.setAspectRatio(1.0f);
                            layout.widthPercent(80);
                            layout.alignSelf(AlignItems.CENTER);
                            layout.paddingAll(3);
                        }).addClass("preview_bg").style(style -> style.backgroundTexture(Sprites.BORDER1_RT1))
                        .moveInlineAsDefault()
                        .addChild(new UIElement().layout(layout -> {
                            layout.widthPercent(100);
                            layout.heightPercent(100);
                        }).style(style -> style.backgroundTexture(DynamicTexture.of(this::preview))))));
    }

    @Override
    default void buildConfigurator(ConfiguratorGroup father) {
        createPreview(father);
        IConfigurable.super.buildConfigurator(father);
    }
}
