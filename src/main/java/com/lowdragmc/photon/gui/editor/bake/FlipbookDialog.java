package com.lowdragmc.photon.gui.editor.bake;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.gui.util.DrawerHelper;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.bake.FlipbookBaker;
import com.lowdragmc.photon.client.bake.FlipbookBaker.Sheet;
import com.lowdragmc.photon.client.bake.FlipbookBaker.View;
import com.lowdragmc.photon.client.bake.Rehearsal;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDriver;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMainTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXFileActions;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.resource.MaterialResource;
import com.lowdragmc.photon.gui.editor.resource.TextureResource;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Turns the effect that is open into a flipbook. While the settings change it is drawn small, to see what comes out.
 */
public final class FlipbookDialog extends UIElement {
    private static final int SMALL = 128;
    /** For drawing, of every tick. */
    private static final long BUDGET = 25_000_000;
    private static final float PICTURE = 150;
    private static final int LARGEST = 8192;
    /** Where looking for the effect ends, in blocks. */
    private static final float WIDEST = 256;

    private record Drawn(View view, Sheet sheet) {
    }

    private final FXEditor editor;
    private final FX fx;
    private final FlipbookSettings settings = new FlipbookSettings();
    private final Label facts = new Label();
    private final Button bake = new Button();
    @Nullable
    private FlipbookBaker baker;
    /** What {@link #baker} draws, or has drawn. */
    @Nullable
    private Drawn drawn;
    /** Where that is to be saved. */
    @Nullable
    private ResourceLocation target;
    /** Whether the view is to be cut to what is seen. */
    private boolean fitting;
    @Nullable
    private DynamicTexture shown;
    private int columns = 1, rows = 1;

    private FlipbookDialog(FXEditor editor, FXProject project) {
        this.editor = editor;
        fx = project.getFx();
        var file = editor.getCurrentProjectFile();
        if (file != null) settings.name = FXFileActions.baseName(file, project.getSuffix());
        addClass("__flipbook-dialog__");
        Style.defaultPipeline(getLayout(), layout -> layout.widthPercent(100).flexDirection(FlexDirection.ROW).gapAll(4));

        var left = new UIElement();
        Style.defaultPipeline(left.getLayout(), layout -> layout.width(PICTURE).flexShrink(0).gapAll(2).alignItems(AlignItems.CENTER));
        var picture = new UIElement() {
            @Override
            public void drawBackgroundAdditional(GUIContext context) {
                super.drawBackgroundAdditional(context);
                draw(context, getPositionX(), getPositionY(), getSizeWidth());
            }
        }.addClass("__flipbook-dialog_picture__");
        Style.defaultPipeline(picture.getLayout(), layout -> layout.width(PICTURE).height(PICTURE));
        Style.defaultPipeline(facts.getTextStyle(), style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true).textAlignHorizontal(Horizontal.CENTER));
        Style.defaultPipeline(facts.getLayout(), layout -> layout.widthPercent(100));
        var fit = new Button().setText("photon.flipbook.fit").setOnClick(event -> fit());
        fit.style(style -> style.tooltips("photon.flipbook.fit.tips"));
        var scene = new Button().setText("photon.flipbook.scene").setOnClick(event -> lookAsInScene());
        scene.style(style -> style.tooltips("photon.flipbook.scene.tips"));
        var buttons = new UIElement().addChildren(fit, scene);
        Style.defaultPipeline(buttons.getLayout(), layout -> layout.flexDirection(FlexDirection.ROW).gapAll(2));
        left.addChildren(picture, buttons, facts);

        var rows = new ConfiguratorGroup("", false).hideTitle();
        settings.buildConfigurator(rows);
        var scroller = new ScrollerView();
        Style.defaultPipeline(scroller.getLayout(), layout -> layout.flex(1).height(PICTURE + 50));
        scroller.addScrollViewChild(rows);
        addChildren(left, scroller);
        lookAsInScene();
        settings.center.zero();
        fitting = true;
        addEventListener(UIEvents.REMOVED, event -> close());
    }

    public static void show(FXEditor editor, FXProject project) {
        var content = new FlipbookDialog(editor, project);
        var dialog = new Dialog();
        dialog.overlay.layout(layout -> layout.width(400).maxWidthPercent(95));
        dialog.setTitle("photon.flipbook");
        dialog.addContent(content);
        content.bake.setText("photon.flipbook.bake").setOnClick(event -> content.ask());
        dialog.addButton(content.bake);
        dialog.addButton(new Button().setText("photon.flipbook.close").setOnClick(event -> dialog.close()));
        dialog.show(editor);
    }

    /** Whether what is shown is what the settings ask for. */
    public boolean isSettled() {
        return baker == null && !fitting && new Drawn(settings.view(), settings.sheet(SMALL)).equals(drawn);
    }

    // ---- the view ----------------------------------------------------------------------------

    private void lookAsInScene() {
        var renderer = editor.sceneView.sceneEditor.scene.getRenderer();
        if (renderer == null) return;
        var eye = renderer.getEyePos();
        var along = new Vector3f(renderer.getLookAt()).sub(eye);
        float distance = along.length();
        if (distance < 1e-3f) return;
        along.div(distance);
        fitting = false;
        settings.yaw = (float) Mth.atan2(-along.x, along.z) * Mth.RAD_TO_DEG;
        settings.pitch = (float) -Math.asin(Mth.clamp(along.y, -1, 1)) * Mth.RAD_TO_DEG;
        settings.size = Mth.clamp(2 * renderer.getViewHalfHeight(distance), 0.01f, WIDEST);
        settings.center = new Vector3f(renderer.getLookAt()).sub(Rehearsal.PLACE);
    }

    private void fit() {
        if (target != null) return;
        fitting = true;
        drawn = null;
    }

    /** Wider until nothing is cut off, then close around what is left. */
    private void cut(FlipbookBaker baker, View view) {
        var part = baker.content();
        boolean whole = part != null && part[0] > 0 && part[1] < 1 && part[2] > 0 && part[3] < 1;
        if (!whole && settings.size < WIDEST) {
            settings.size = Math.min(settings.size * 2, WIDEST);
            return;
        }
        fitting = false;
        if (part != null) settings.show(view.cut(part, 0.06f));
    }

    // ---- drawing -----------------------------------------------------------------------------

    private int size() {
        return Math.max(settings.columns, settings.rows) * settings.resolution;
    }

    @Override
    public void screenTick() {
        super.screenTick();
        if (target == null && !new Drawn(settings.view(), settings.sheet(SMALL)).equals(drawn)) start(SMALL);
        if (baker != null) advance(baker);
        var size = settings.columns * settings.resolution + " × " + settings.rows * settings.resolution;
        var text = baker != null && target != null ? Component.translatable("photon.flipbook.drawing", baker.getDone(), drawn.sheet.count())
                : size() > LARGEST ? Component.translatable("photon.flipbook.too_large", size, LARGEST)
                : Component.translatable("photon.flipbook.facts", settings.columns * settings.rows, size);
        if (!text.equals(facts.getText())) facts.setText(text);
        bake.setActive(target == null && size() <= LARGEST);
    }

    private void start(int largest) {
        drop();
        drawn = new Drawn(settings.view(), settings.sheet(largest));
        try {
            baker = new FlipbookBaker(fx, editor.sceneView.effect.getSeed(), editor.sceneView.level, drawn.view, drawn.sheet, target != null && settings.motion);
        } catch (RuntimeException e) {
            failed(e);
        }
    }

    private void advance(FlipbookBaker baker) {
        long until = System.nanoTime() + BUDGET;
        try {
            while (!baker.isDrawn() && System.nanoTime() < until) baker.advance();
            if (!baker.isDone()) return;
        } catch (RuntimeException e) {
            failed(e);
            return;
        }
        if (target != null) save(baker, target, drawn.sheet);
        else {
            if (fitting) cut(baker, drawn.view);
            if (!fitting) show(baker);
        }
        target = null;
        this.baker = null;
        baker.close();
    }

    private void failed(RuntimeException e) {
        Photon.LOGGER.error("Drawing the flipbook failed", e);
        drop();
        target = null;
        fitting = false;
    }

    private void drop() {
        if (baker != null) baker.close();
        baker = null;
    }

    private void show(FlipbookBaker baker) {
        if (shown != null) shown.close();
        var image = new NativeImage(baker.getImage().getWidth(), baker.getImage().getHeight(), false);
        image.copyFrom(baker.getImage());
        shown = new DynamicTexture(image);
        columns = drawn.sheet.columns();
        rows = drawn.sheet.rows();
    }

    private void draw(GUIContext context, float x, float y, float size) {
        int squares = 10;
        float side = size / squares;
        for (int i = 0; i < squares * squares; i++) {
            DrawerHelper.drawSolidRect(context.graphics, x + i % squares * side, y + i / squares * side, side, side,
                    (i % squares + i / squares & 1) == 0 ? 0xFF3A3D44 : 0xFF2B2D33);
        }
        if (shown == null) return;
        context.graphics.flush();
        int picture = (int) (Util.getMillis() / 50f * columns * rows / settings.length % (columns * rows));
        float u = (float) (picture % columns) / columns, v = (float) (picture / columns) / rows;
        var pose = context.graphics.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, shown.getId());
        var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.addVertex(pose, x, y + size, 0).setUv(u, v + 1f / rows);
        buffer.addVertex(pose, x + size, y + size, 0).setUv(u + 1f / columns, v + 1f / rows);
        buffer.addVertex(pose, x + size, y, 0).setUv(u + 1f / columns, v);
        buffer.addVertex(pose, x, y, 0).setUv(u, v);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    // ---- saving ------------------------------------------------------------------------------

    private static File file(ResourceLocation location) {
        return new File(LDLib2.getAssetsDir(), location.getNamespace() + "/" + location.getPath());
    }

    private void ask() {
        if (target != null || size() > LARGEST) return;
        var location = settings.location();
        var questions = new ArrayList<String>();
        for (var each : settings.motion ? List.of(location, vectors(location)) : List.of(location)) {
            if (file(each).exists()) questions.add(Component.translatable("photon.flipbook.replace", each.toString()).getString());
        }
        if (settings.motion && material(location) != null) questions.add(Component.translatable("photon.flipbook.replace_material", name(location)).getString());
        if (questions.isEmpty()) {
            bake(location);
            return;
        }
        Dialog.showCheckBox("photon.flipbook", Component.literal(String.join("\n", questions)), replace -> {
            if (replace) bake(location);
        }).show(getModularUI());
    }

    private void bake(ResourceLocation location) {
        target = location;
        fitting = false;
        start(settings.resolution);
    }

    /** What the library has under the name of the material that is to play the flipbook. */
    @Nullable
    private static IMaterial material(ResourceLocation location) {
        return MaterialResource.INSTANCE.getResourceInstance().listWritableProviders().stream().findFirst()
                .map(library -> library.getResource(library.createSubPath(name(location)))).orElse(null);
    }

    private static ResourceLocation vectors(ResourceLocation location) {
        return location.withPath(path -> path.substring(0, path.length() - TextureResource.PNG.length()) + "_mv" + TextureResource.PNG);
    }

    private static String name(ResourceLocation location) {
        return location.getPath().substring(location.getPath().lastIndexOf('/') + 1, location.getPath().length() - TextureResource.PNG.length());
    }

    private void save(FlipbookBaker baker, ResourceLocation location, Sheet sheet) {
        var motion = baker.getMotion();
        try {
            write(baker.getImage(), location);
            if (motion != null) {
                try (var image = motion.image()) {
                    write(image, vectors(location));
                }
            }
        } catch (IOException e) {
            Photon.LOGGER.error("The flipbook could not be saved as {}", location, e);
            Dialog.showNotification("photon.flipbook", "photon.flipbook.failed", null).show(getModularUI());
            return;
        }
        var text = Component.translatable("photon.flipbook.saved", location.toString(), sheet.columns(), sheet.rows());
        if (motion != null) {
            keep(location, sheet, motion.getStrength());
            text.append("\n").append(Component.translatable("photon.flipbook.saved_motion", name(location), motion.getStrength()));
        }
        Dialog.showNotification("photon.flipbook", text.getString(), null).show(getModularUI());
    }

    private static void write(NativeImage image, ResourceLocation location) throws IOException {
        var file = file(location);
        Files.createDirectories(file.getParentFile().toPath());
        image.writeToFile(file);
        TextureResource.refresh(location);
        TextureResource.INSTANCE.getResourceInstance().listWritableProviders().stream().findFirst()
                .ifPresent(library -> library.addResource(library.createSubPath(name(location)), location));
    }

    /** A material that plays the flipbook along its vectors, over the life of a particle. One of that name keeps what else it has. */
    private static void keep(ResourceLocation location, Sheet sheet, float strength) {
        MaterialResource.INSTANCE.getResourceInstance().listWritableProviders().stream().findFirst().ifPresent(library -> {
            var path = library.createSubPath(name(location));
            var material = material(location) instanceof KilaMaterial old ? (KilaMaterial) old.copy() : new KilaMaterial();
            var main = material.main;
            if (!main.flipbook) {
                main.frameSource = KilaMainTexture.FrameSource.DRIVER;
                main.frame.bind(KilaDriver.Source.LIFE, 1);
                main.texture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
            }
            main.texture.texture = location;
            main.flipbook = main.frameBlend = main.motionVectors = true;
            main.columns = sheet.columns();
            main.rows = sheet.rows();
            main.motionTexture.texture = vectors(location);
            main.motionStrength = strength;
            library.addResource(path, material);
        });
    }

    private void close() {
        drop();
        if (shown != null) shown.close();
        shown = null;
    }
}
