package com.lowdragmc.photon.gui.editor.resource;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.configurator.EditAction;
import com.lowdragmc.lowdraglib2.configurator.ui.StringConfigurator;
import com.lowdragmc.lowdraglib2.editor.ClipboardManager;
import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.Resource;
import com.lowdragmc.lowdraglib2.editor.resource.ResourceFileImport;
import com.lowdragmc.lowdraglib2.editor.resource.ResourceImportContext;
import com.lowdragmc.lowdraglib2.editor.resource.ResourceInstance;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceProviderContainer;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexturePicker;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.ShapeTextureCache;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.TaffyDimension;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * A library of texture files. An entry is only a location: dragging one onto a slot writes its path there, the slot
 * never links back to the entry.
 * <p>
 * The drag payload is the path as a {@link String}, not a {@link ResourceLocation}: every {@code StringConfigurator}
 * accepts a dropped string, so KilaGraph's sampler row and the texture rows of TextureMaterial and the shape texture
 * take a drop without changes on their side.
 */
public class TextureResource extends Resource<ResourceLocation> {
    public static final TextureResource INSTANCE = new TextureResource();
    public static final String PNG = ".png";
    public static final ResourceLocation DEFAULT = Photon.id("textures/particle/circle.png");

    @Override
    public void buildBuiltin(BuiltinResourceProvider<ResourceLocation> provider) {
        for (var location : KilaTexturePicker.PARTICLES) {
            provider.addResource(KilaTextures.nameOf(location), location);
        }
        for (var location : KilaTextures.ALL) {
            provider.addResource("kila_" + KilaTextures.nameOf(location), location);
        }
    }

    @Override
    public void buildBuiltin(ResourceInstance<ResourceLocation> instance) {
        super.buildBuiltin(instance);
        MaterialLibrary.textures().forEach((group, textures) -> {
            var provider = new BuiltinResourceProvider<>(group, instance);
            for (var texture : textures) provider.addResource(texture, MaterialLibrary.texture(texture));
            instance.addBuiltinProvider(provider);
        });
    }

    @Override
    public IGuiTexture getIcon() {
        return Icons.PICTURE;
    }

    @Override
    public String getName() {
        return "fx_texture";
    }

    @Override
    public Tag serializeResource(ResourceLocation value, HolderLookup.Provider provider) {
        var tag = new CompoundTag();
        tag.putString("location", value.toString());
        return tag;
    }

    @Override
    public ResourceLocation deserializeResource(Tag nbt, HolderLookup.Provider provider) {
        var text = nbt instanceof CompoundTag tag ? tag.getString("location")
                : nbt instanceof StringTag string ? string.getAsString() : "";
        var location = text.isEmpty() ? null : ResourceLocation.tryParse(text);
        return location == null ? MissingTextureAtlasSprite.getLocation() : location;
    }

    @Override
    public boolean canImportFile(File file) {
        return super.canImportFile(file) || file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(PNG);
    }

    @Override
    public void importFile(ResourceImportContext<ResourceLocation> context) {
        var file = context.getFile();
        if (super.canImportFile(file)) {
            super.importFile(context);
            return;
        }
        resolve(context.getOwner(), file, context::complete, context::cancel);
    }

    /** Makes a png addressable, copying it into the ldlib2 pack when it lives elsewhere. */
    public static void resolve(UIElement owner, File file, Consumer<ResourceLocation> onResolved, Runnable onCancel) {
        ResourceFileImport.resolveOrImport(owner, file, "textures", location -> {
            refresh(location);
            onResolved.accept(location);
        }, onCancel);
    }

    /**
     * Drops what was cached for a png that was just imported: the missing texture if its path was used before the file
     * existed, or the old pixels if it was changed in place.
     */
    public static void refresh(ResourceLocation location) {
        var textures = Minecraft.getInstance().getTextureManager();
        var cached = textures.getTexture(location, null);
        // not release(): on a path cached as missing it would free the shared missing texture's GL name
        if (cached instanceof SimpleTexture || cached == MissingTextureAtlasSprite.getTexture()) {
            textures.register(location, new SimpleTexture(location));
        }
        ShapeTextureCache.invalidate(location);
    }

    /** Asking TextureManager for a path that isn't there logs a warning and caches the missing texture for good. */
    private static IGuiTexture previewOf(ResourceLocation location) {
        return Minecraft.getInstance().getResourceManager().getResource(location).isPresent()
                ? SpriteTexture.of(location) : IGuiTexture.MISSING_TEXTURE;
    }

    @Override
    public ResourceProviderContainer<ResourceLocation> createResourceProviderContainer(IResourceProvider<ResourceLocation> provider) {
        var container = new LibraryContainer<>(provider, "photon.library.texture.");
        container.setUiSupplier(path -> {
            var location = provider.getResource(path);
            var tile = new UIElement().layout(layout -> {
                layout.widthPercent(100);
                layout.heightPercent(100);
            });
            if (location != null) {
                tile.style(style -> style.backgroundTexture(previewOf(location))
                        .tooltips(Component.literal(location.toString())));
            }
            return tile;
        });
        container.setOnDragProvider(path -> {
            var location = provider.getResource(path);
            return location == null ? null : location.toString();
        });
        container.setOnEdit(TextureResource::edit);
        container.setOnMenu((c, menu) -> {
            var path = c.getSelected();
            var location = path == null ? null : provider.getResource(path);
            if (location == null) return;
            menu.crossLine();
            menu.leaf(Icons.COPY, "photon.texture.copy_location",
                    () -> ClipboardManager.INSTANCE.copyDirect(location.toString()));
        });
        container.setAddDefault(() -> DEFAULT);
        return container;
    }

    private static void edit(ResourceProviderContainer<ResourceLocation> container, IResourcePath path) {
        var mui = container.getModularUI();
        var provider = container.resourceProvider;
        var previous = provider.getResource(path);
        if (mui == null || previous == null) return;
        var root = mui.ui.rootElement;
        var edited = new ResourceLocation[]{previous};
        var preview = new UIElement().layout(layout -> {
            layout.width(120);
            layout.height(120);
            layout.alignSelf(AlignItems.CENTER);
            layout.paddingAll(3);
        }).style(style -> style.backgroundTexture(Sprites.BORDER1_RT1));
        var image = new UIElement().layout(layout -> {
            layout.widthPercent(100);
            layout.heightPercent(100);
        }).style(style -> style.backgroundTexture(previewOf(previous)));
        preview.addChild(image);
        var row = new StringConfigurator("photon.texture.location", () -> edited[0].toString(), text -> {
            var location = ResourceLocation.tryParse(text);
            if (location == null) return;
            edited[0] = location;
            image.style(style -> style.backgroundTexture(previewOf(location)));
        }, previous.toString(), true).setResourceLocation(true);
        row.layout(layout -> layout.widthPercent(100));
        var dialog = new Dialog().width(TaffyDimension.length(240)).setTitle("photon.texture.edit");
        var pick = new Button().setText("ldlib.gui.editor.tips.select_image");
        pick.setOnClick(e -> Dialog.showFileDialog("ldlib.gui.editor.tips.select_image", LDLib2.getAssetsDir(), true,
                Dialog.suffixFilter(PNG), file -> {
                    if (file == null || !file.isFile()) return;
                    resolve(root, file, location -> row.textField.setText(location.toString(), true), () -> {});
                }).show(root));
        dialog.addContent(preview).addContent(row).addContent(pick)
                .addButton(new Button().setOnClick(e -> {
                    var location = edited[0];
                    dialog.close();
                    if (location.equals(previous) || !provider.hasResource(path)) return;
                    EditAction action = EditAction.of(() -> {
                        provider.addResource(path, location);
                        container.reloadSpecificResource(path);
                    }, () -> {
                        provider.addResource(path, previous);
                        container.reloadSpecificResource(path);
                    });
                    var editor = container.getEditor();
                    if (editor != null) {
                        editor.historyView.pushHistory(Component.translatable("photon.texture.edit"), action);
                    } else {
                        action.execute();
                    }
                }).setText("ldlib.gui.tips.confirm"))
                .addButton(new Button().setOnClick(e -> dialog.close()).setText("ldlib.gui.tips.cancel"));
        dialog.show(mui);
    }

    /** Opens the library's selector for a slot: each pick applies at once, cancelling runs {@code restore}. */
    public static void openSelector(UIElement owner, float x, float y, @Nullable ResourceLocation current,
                                    Consumer<ResourceLocation> apply, Runnable restore) {
        var mui = owner.getModularUI();
        if (mui == null) return;
        INSTANCE.getResourceInstance().createSelectorDialog(x, y, location -> {
            if (location != null) apply.accept(location);
        }, restore, current).show(mui.ui.rootElement);
    }
}
