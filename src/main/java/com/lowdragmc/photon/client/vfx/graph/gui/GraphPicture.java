package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.vfx.graph.VFXGraphModel;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What a graph of the library looks like: the picture saved with it, or the icon of all of them. */
public final class GraphPicture extends UIElement {
    private static final String BUILT_IN = "textures/vfx_graph/";
    private static int made;
    /** Nanoseconds from reading one to reading the next: a folder may have hundreds. */
    private static final long APART = 5_000_000;
    private static long last;

    @Nullable
    private Supplier<CompoundTag> graph;
    private boolean read;
    @Nullable
    private ResourceLocation own;

    private GraphPicture(IGuiTexture picture) {
        addClass("__vfx-graph_picture__");
        Style.defaultPipeline(getLayout(), layout -> layout.widthPercent(100).heightPercent(100));
        show(picture);
    }

    /** Whether it shows one that was saved with the graph. */
    public boolean hasOwn() {
        return own != null;
    }

    private void show(IGuiTexture picture) {
        Style.defaultPipeline(getStyle(), style -> style.backgroundTexture(picture));
    }

    /** @param graph what is saved, asked for when it is looked at */
    public static GraphPicture of(IResourcePath path, Supplier<CompoundTag> graph) {
        if (path.getType() == BuiltinResourceProvider.TYPE) {
            var name = path.getResourceName();
            name = name.substring(name.indexOf(':') + 1);
            var saved = builtIn(name);
            var picture = new GraphPicture(saved == null ? PhotonIcons.VFX_GRAPH : saved);
            if (VFXPresets.isOne(name)) picture.getStyle().tooltips(VFXPresets.about(name));
            return picture;
        }
        var picture = new GraphPicture(PhotonIcons.VFX_GRAPH);
        picture.graph = graph;
        return picture;
    }

    /** Null when it would only be the icon. */
    @Nullable
    static GraphPicture ifThereIs(IResourcePath path) {
        var saved = VFXLibrary.tag(path);
        boolean own = saved != null && VFXGraphModel.pictureOf(saved) != null;
        return own || path.getType() == BuiltinResourceProvider.TYPE ? of(path, () -> VFXLibrary.tag(path)) : null;
    }

    @Nullable
    static GraphPicture ofTemplate(String id) {
        var picture = builtIn("template/" + id);
        return picture == null ? null : new GraphPicture(picture);
    }

    @Nullable
    private static IGuiTexture builtIn(String name) {
        var location = Photon.id(BUILT_IN + name + ".png");
        return Minecraft.getInstance().getResourceManager().getResource(location).isEmpty() ? null : SpriteTexture.of(location);
    }

    @Override
    public void drawBackgroundAdditional(@NotNull GUIContext context) {
        super.drawBackgroundAdditional(context);
        if (graph == null || read || System.nanoTime() - last < APART) return;
        var saved = graph.get();
        read = true;
        last = System.nanoTime();
        var png = saved == null ? null : VFXGraphModel.pictureOf(saved);
        if (png == null) return;
        try {
            var texture = new DynamicTexture(NativeImage.read(png));
            texture.setFilter(true, false);
            own = Photon.id("vfx_graph_picture/" + made++);
            Minecraft.getInstance().getTextureManager().register(own, texture);
            show(SpriteTexture.of(own));
        } catch (IOException | RuntimeException e) {
            Photon.LOGGER.warn("The picture of a VFX graph is broken", e);
        }
    }

    @Override
    protected void onRemoved() {
        super.onRemoved();
        // it may be shown again, as when its panel is put elsewhere
        read = false;
        if (own == null) return;
        Minecraft.getInstance().getTextureManager().release(own);
        own = null;
        show(PhotonIcons.VFX_GRAPH);
    }
}
