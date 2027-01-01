package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXFileType;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.bake.FlipbookDialog;
import com.lowdragmc.photon.gui.editor.resource.MaterialResource;
import com.lowdragmc.photon.gui.editor.resource.TextureResource;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import lombok.SneakyThrows;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** A flipbook made of the open effect, from the menu of the editor to the file. */
@LDLRegisterClient(name = "flipbook_editor", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class FlipbookEditorScenario implements UIScenario {
    private static final String NAME = "uitest_fountain_4x2";
    private static final File SHORT = new File(LDLib2.getAssetsDir(), "photon/fx/hit.fx");
    private static final ResourceLocation LOCATION = LDLib2.id("textures/flipbook/" + NAME + ".png"), VECTORS = LDLib2.id("textures/flipbook/" + NAME + "_mv.png");

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "bake", "editor").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("nothing left over", ctx -> clean())
                .openModularUI("photon editor", ctx -> new ModularUI(UI.of(EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("a fountain", ctx -> {
                    var project = new FXProject();
                    project.getFx().getFxData().objects().add(VfxTest.emitter(VfxTest.graph("fountain", graph -> {
                        var system = graph.system().capacity(500);
                        system.spawn(SpawnRateBlock.class).input("rate", 200f);
                        system.start(SetAttributeBlock.Lifetime.class).input("value", 1f);
                        system.start(SetAttributeBlock.Size.class).input("value", 0.2f);
                        system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-1, 3, -1), new Vector3f(1, 3, 1));
                        system.output(QuadOutputContext.class);
                    })));
                    KilaUiTestKit.editor(ctx).loadProject(project, null);
                    VfxTest.watchGl();
                })
                .frames(20)
                .click("the file menu", ctx -> last(ctx, text("editor.file")), 0)
                .frames(5);
        menu(s, text("ldlib.gui.editor.menu.export"), text("photon.export_flipbook"));
        s.timeoutMs(30_000).waitUntil("it has found the fountain", ctx -> dialog(ctx).isSettled())
                .frames(5)
                .screenshot("found")
                .step("all of it", ctx -> {
                    translated(ctx);
                    float size = Float.parseFloat(field(ctx, "photon.flipbook.size").getText());
                    ctx.check("as high as it flies", size > 3 && size < 3.8f, "3 .. 3.8", size);
                    ctx.check("64 pictures", !ctx.query().withText(Component.translatable("photon.flipbook.facts", 64, "1024 × 1024").getString()).list().isEmpty());
                });
        type(s, "photon.flipbook.name", "uitest fountain");
        type(s, "photon.flipbook.resolution", "2048");
        s.step("too large", ctx -> ctx.check("cannot be baked", last(ctx, text("photon.flipbook.bake")).getFirstAncestorOfType(Button.class) instanceof Button button && !button.isActive()));
        type(s, "photon.flipbook.columns", "4");
        type(s, "photon.flipbook.rows", "2");
        type(s, "photon.flipbook.resolution", "96");
        type(s, "photon.flipbook.length", "8");
        s.click("with its motion", ctx -> ctx.query().type(Toggle.class).where(toggle -> configurator(ctx, "photon.flipbook.motion").isAncestorOf(toggle))
                        .list().getFirst().element() instanceof Toggle toggle ? toggle.toggleButton : null, 0)
                .ticks(2);
        s.click("bake", ctx -> last(ctx, text("photon.flipbook.bake")), 0)
                .waitUntil("there is a file", ctx -> file(VECTORS).exists() && dialog(ctx).isSettled())
                .ticks(3)
                .screenshot("baked")
                .step("with eight pictures", ctx -> {
                    try (var image = read(LOCATION); var vectors = read(VECTORS)) {
                        ctx.check("and so are the vectors", vectors.getWidth() == 384 && vectors.getHeight() == 192, "384 x 192", vectors.getWidth() + " x " + vectors.getHeight());
                        double way = upwards(image, vectors);
                        ctx.check("it flies up", way < 90, "well below 127", way);
                        ctx.check("of that size", image.getWidth() == 384 && image.getHeight() == 192, "384 x 192", image.getWidth() + " x " + image.getHeight());
                        int first = seen(image, 0), last = seen(image, 7);
                        ctx.check("the first has little to show", first < last / 4, "< " + last / 4, first);
                    }
                    var library = TextureResource.INSTANCE.getResourceInstance().listWritableProviders().getFirst();
                    ctx.check("in the library", LOCATION.equals(library.getResource(library.createSubPath(NAME))));
                    ctx.check("so are the vectors", VECTORS.equals(library.getResource(library.createSubPath(NAME + "_mv"))));
                    var materials = MaterialResource.INSTANCE.getResourceInstance().listWritableProviders().getFirst();
                    ctx.check("a material plays it", materials.getResource(materials.createSubPath(NAME)) instanceof KilaMaterial material && material.main.columns == 4
                            && material.main.rows == 2 && material.main.motionVectors && material.main.motionStrength < 0.5f && LOCATION.equals(material.main.texture.texture));
                    ctx.check("and in the game", Minecraft.getInstance().getResourceManager().getResource(LOCATION).isPresent());
                    ctx.check("without a mistake", VfxTest.glError() == 0, 0, VfxTest.glError());
                    ctx.put("written", file(LOCATION).lastModified());
                })
                .click("fine", ctx -> last(ctx, text("ldlib.gui.tips.confirm")), 0)
                .frames(5)
                .click("bake again", ctx -> last(ctx, text("photon.flipbook.bake")), 0)
                .frames(5)
                .step("it asks", ctx -> {
                    ctx.check("about the file", !ctx.query().where(element -> element instanceof TextElement label && label.getText().getString().contains(LOCATION.toString())
                            && label.getText().getString().contains(Component.translatable("photon.flipbook.replace_material", NAME).getString())).list().isEmpty());
                })
                .click("but do not replace it", ctx -> last(ctx, text("ldlib.gui.tips.reject")), 0)
                .ticks(5)
                .step("it is still there", ctx -> ctx.check("as it was", ctx.<Long>get("written") == file(LOCATION).lastModified()))
                .click("close it", ctx -> last(ctx, text("photon.flipbook.close")), 0)
                .frames(5)
                .step("gone", ctx -> ctx.check("no dialog", ctx.query().type(FlipbookDialog.class).list().isEmpty()))
                .step("of an effect file with a short name", ctx -> {
                    var editor = KilaUiTestKit.editor(ctx);
                    var project = (FXProject) FXFileType.INSTANCE.projectCreator.get();
                    try {
                        FXFileType.INSTANCE.saveProjectToFile(project, SHORT);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                    editor.closeCurrentProject(false, null);
                    editor.loadProject(project, SHORT);
                    FlipbookDialog.show(editor, (FXProject) editor.getCurrentProject());
                })
                .frames(5)
                .step("is named after it", ctx -> ctx.check("hit", field(ctx, "photon.flipbook.name").getText().equals("hit"), "hit", field(ctx, "photon.flipbook.name").getText()))
                .click("close that, too", ctx -> last(ctx, text("photon.flipbook.close")), 0)
                .frames(5);
        s.teardown("close the project", ctx -> {
            KilaUiTestKit.editor(ctx).closeCurrentProject(false, null);
            SHORT.delete();
            VfxTest.unwatchGl();
            VfxTest.clean();
            clean();
        });
    }

    private static void type(ScenarioBuilder s, String label, String value) {
        s.click(text(label), ctx -> field(ctx, label), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type(value)
                .key(GLFW.GLFW_KEY_ENTER)
                .ticks(2);
    }

    private static FlipbookDialog dialog(TestContext ctx) {
        return (FlipbookDialog) ctx.query().type(FlipbookDialog.class).list().getFirst().element();
    }

    private static File file(ResourceLocation location) {
        return new File(LDLib2.getAssetsDir(), location.getNamespace() + "/" + location.getPath());
    }

    private static void clean() {
        file(LOCATION).delete();
        file(VECTORS).delete();
        var library = TextureResource.INSTANCE.getResourceInstance().listWritableProviders().getFirst();
        library.removeResource(library.createSubPath(NAME));
        library.removeResource(library.createSubPath(NAME + "_mv"));
        var materials = MaterialResource.INSTANCE.getResourceInstance().listWritableProviders().getFirst();
        materials.removeResource(materials.createSubPath(NAME));
    }

    @SneakyThrows(IOException.class)
    private static NativeImage read(ResourceLocation location) {
        try (var in = new FileInputStream(file(location))) {
            return NativeImage.read(in);
        }
    }

    /** The way of what is seen in the last picture: less than half of 255 is up. */
    private static double upwards(NativeImage image, NativeImage vectors) {
        double sum = 0;
        int count = 0;
        for (int y = 0; y < 96; y++) {
            for (int x = 0; x < 96; x++) {
                if (image.getPixelRGBA(3 * 96 + x, 96 + y) >>> 24 < 100) continue;
                sum += vectors.getPixelRGBA(3 * 96 + x, 96 + y) >> 8 & 255;
                count++;
            }
        }
        return sum / count;
    }

    /** How many pixels of a picture have something. */
    private static int seen(NativeImage image, int picture) {
        int count = 0;
        for (int y = 0; y < 96; y++) {
            for (int x = 0; x < 96; x++) {
                if (image.getPixelRGBA(picture % 4 * 96 + x, picture / 4 * 96 + y) >>> 24 > 8) count++;
            }
        }
        return count;
    }
}
