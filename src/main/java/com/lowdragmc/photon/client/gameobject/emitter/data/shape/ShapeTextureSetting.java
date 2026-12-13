package com.lowdragmc.photon.client.gameobject.emitter.data.shape;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.StringConfigurator;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.emitter.data.ToggleGroup;
import com.lowdragmc.photon.gui.editor.resource.TextureResource;
import dev.vfyjxf.taffy.style.AlignItems;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

import java.io.File;

@OnlyIn(Dist.CLIENT)
@Getter
@Setter
public class ShapeTextureSetting extends ToggleGroup {

    @Override
    public boolean skipDisableSerialize() {
        // keeps its settings while the module is off
        return false;
    }

    public enum ClipChannel {
        Red,
        Green,
        Blue,
        Alpha;

        public int channelByte(int argb) {
            return switch (this) {
                case Red -> (argb >>> 16) & 0xFF;
                case Green -> (argb >>> 8) & 0xFF;
                case Blue -> argb & 0xFF;
                case Alpha -> (argb >>> 24) & 0xFF;
            };
        }
    }

    @Nullable
    @Persisted
    protected ResourceLocation texture = null;

    @Configurable(name = "ShapeTextureSetting.clipChannel", tips = "photon.emitter.config.shape.texture.clipChannel")
    protected ClipChannel clipChannel = ClipChannel.Alpha;

    @Configurable(name = "ShapeTextureSetting.clipThreshold", tips = "photon.emitter.config.shape.texture.clipThreshold")
    @ConfigNumber(range = {0, 1}, wheel = 0.05)
    protected float clipThreshold = 0f;

    @Configurable(name = "ShapeTextureSetting.colorAffectsParticles", tips = "photon.emitter.config.shape.texture.colorAffectsParticles")
    protected boolean colorAffectsParticles = true;

    @Configurable(name = "ShapeTextureSetting.alphaAffectsParticles", tips = "photon.emitter.config.shape.texture.alphaAffectsParticles")
    protected boolean alphaAffectsParticles = true;

    @Configurable(name = "ShapeTextureSetting.bilinear", tips = "photon.emitter.config.shape.texture.bilinear")
    protected boolean bilinear = true;

    @Configurable(name = "ShapeTextureSetting.uvChannel", tips = "photon.emitter.config.shape.texture.uvChannel")
    @ConfigNumber(range = {0, 3}, wheel = 1)
    protected int uvChannel = 0;

    public ClipChannel getClipChannel() {
        return clipChannel == null ? ClipChannel.Alpha : clipChannel;
    }

    public int getUvChannel() {
        return Math.clamp(uvChannel, 0, 3);
    }

    @Nullable
    public Integer evaluate(ShapeTextureCache.ImageData image, float u, float v, boolean wrap) {
        if (!Float.isFinite(u) || !Float.isFinite(v)) {
            return null;
        }
        int argb = image.sample(u, v, bilinear, wrap);
        if (Float.isFinite(clipThreshold) && clipThreshold > 0f
                && getClipChannel().channelByte(argb) / 255f < clipThreshold) {
            return null;
        }
        int mask = (colorAffectsParticles ? 0 : 0x00FFFFFF) | (alphaAffectsParticles ? 0 : 0xFF000000);
        return argb | mask;
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        var btnRow = new Configurator();
        var pathRow = new StringConfigurator("ShapeTextureSetting.texture",
                () -> texture == null ? "" : texture.toString(),
                s -> texture = (s == null || s.isBlank()) ? null : ResourceLocation.tryParse(s.trim()),
                "", true);
        pathRow.setTips("photon.emitter.config.shape.texture.image");
        father.addConfigurators(btnRow.addInlineChildren(
                new Button().setText("ldlib.gui.editor.tips.select_image").setOnClick(e -> {
                    var mui = e.currentElement.getModularUI();
                    if (mui == null) return;
                    Dialog.showFileDialog("ldlib.gui.editor.tips.select_image", LDLib2.getAssetsDir(), true, Dialog.suffixFilter(".png"), r -> {
                        if (r != null && r.isFile()) {
                            var location = textureFromFile(r);
                            if (location == null) return;
                            texture = location;
                            pathRow.textField.setText(location.toString(), true);
                            btnRow.notifyChanges();
                        }
                    }).show(mui.ui.rootElement);
                }).layout(layout -> layout.alignSelf(AlignItems.CENTER)),
                new Button().setText("photon.texture.library").setOnClick(e -> {
                    var previous = texture;
                    TextureResource.openSelector(e.currentElement, e.x, e.y, previous,
                            location -> pathRow.textField.setText(location.toString(), true),
                            () -> pathRow.textField.setText(previous == null ? "" : previous.toString(), true));
                }).layout(layout -> layout.alignSelf(AlignItems.CENTER))
        ));
        father.addConfigurators(pathRow);
        super.buildConfigurator(father);
    }

    @Nullable
    private static ResourceLocation textureFromFile(File filePath) {
        String fullPath = filePath.getPath().replace('\\', '/');
        int assetsIndex = fullPath.indexOf("assets/");
        if (assetsIndex == -1) return null;
        String relativePath = fullPath.substring(assetsIndex + "assets/".length());
        int slashIndex = relativePath.indexOf('/');
        if (slashIndex == -1) return null;
        String location = relativePath.substring(0, slashIndex) + ":" + relativePath.substring(slashIndex + 1);
        return LDLib2.isValidResourceLocation(location) ? ResourceLocation.parse(location) : null;
    }
}
