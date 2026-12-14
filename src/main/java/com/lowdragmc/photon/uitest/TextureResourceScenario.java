package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.ui.StringConfigurator;
import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.FileResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.ResourceInstance;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.editor.ui.browser.FileOps;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceContainer;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceProviderContainer;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Tooltips;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Menu;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.IFieldValueConfigurable;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementRef;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.uitest.input.Keys;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextureField;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.ShapeTextureSetting;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.resource.TextureResource;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import static com.lowdragmc.photon.uitest.KilaUiTestKit.*;

/**
 * The texture library: pngs imported into it (one from inside the pack, one copied in from outside), its tiles dragged
 * by the mouse onto every kind of texture slot (KilaGraph's sampler row included, which only works because the drag
 * carries the path as text), the library buttons, the library section of the Kila picker, and editing an entry.
 */
@LDLRegisterClient(name = "texture_resource", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class TextureResourceScenario implements UIScenario {
    private static final String PREFIX = "uitest_texture_";
    private static final String FIXTURE_NAME = PREFIX + "fixture";
    private static final String COPIED_NAME = PREFIX + "copied";
    private static final Identifier FIXTURE = Photon.id("uitest_texture_resource/" + FIXTURE_NAME + ".png");
    private static final Identifier COPIED = Identifier.fromNamespaceAndPath(LDLib2.MOD_ID,
            "textures/" + COPIED_NAME + ".png");
    private static final Identifier SMOKE = Photon.id("textures/particle/smoke.png");
    private static final Identifier CIRCLE = Photon.id("textures/particle/circle.png");
    private static final int MISSING_SIZE = 16;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor", "assets").requiresWorld(true).scenarioTimeoutMs(240_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("clear what an earlier run left and use the png's path before the file exists", ctx -> {
            clean();
            Minecraft.getInstance().getTextureManager().getTexture(FIXTURE);
            var cached = cached(FIXTURE);
            ctx.require("the path is cached with missing pixels", cached != null && widthOf(cached) == MISSING_SIZE);
            ctx.require("the missing texture has its pixels", missingTextureWidth() == MISSING_SIZE);
        })
                .step("put the png into the pack, and one outside it", ctx -> {
                    ctx.require("the fixture folder was created", fixtureDir().mkdirs());
                    ctx.require("the outside folder was created", outsideDir().mkdirs());
                    writeSpark(fixturePng());
                    writeSpark(new File(outsideDir(), COPIED_NAME + ".png"));
                })
                .openModularUI("photon editor", ctx -> new ModularUI(UI.of(
                                EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false)
                        .shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("open an empty project", ctx -> editor(ctx).loadProject(FXProject.TYPE.newEmptyProject(), null))
                .waitUntil("the project lists the texture library", ctx ->
                        editor(ctx).resourceView.getResources().containsKey(TextureResource.INSTANCE))

                .step("show the texture panel", ctx -> {
                    EditorViews.show(editor(ctx).resourceView);
                    editor(ctx).resourceView.selectResourceInstance(TextureResource.INSTANCE);
                })
                .waitUntil("the texture panel is on screen", ctx -> !containers(ctx).isEmpty())
                .step("open its global folder", ctx -> panel(ctx).selectProvider(global()))
                .waitUntil("the global folder is shown", ctx -> providerContainer(ctx, global()) != null)
                .step("drop the png onto it", ctx -> Objects.requireNonNull(providerContainer(ctx, global()))
                        .importFiles(List.of(fixturePng()), ctx.requireUI().ui.rootElement))
                .waitUntil("it became an entry", ctx -> entry(FIXTURE_NAME) != null)
                .step("the entry is the png's own location, no copy was asked for", ctx -> {
                    var entry = Objects.requireNonNull(entry(FIXTURE_NAME));
                    ctx.check("it points at the png", FIXTURE.equals(entry.getResource()), FIXTURE, entry.getResource());
                    ctx.check("named after the file", FIXTURE_NAME.equals(entry.getResourceName()), FIXTURE_NAME,
                            entry.getResourceName());
                    ctx.check("no dialog asked where to copy it", copyDestination(ctx) == null, "none", "a dialog");
                })
                .step("the import replaced the cached missing texture without freeing it", ctx -> {
                    var cached = cached(FIXTURE);
                    ctx.check("the png is loaded", cached instanceof SimpleTexture && widthOf(cached) != MISSING_SIZE,
                            "a SimpleTexture", cached);
                    ctx.check("the shared missing texture still has its pixels", missingTextureWidth() == MISSING_SIZE,
                            MISSING_SIZE, missingTextureWidth());
                })
                .step("a png changed in place is read again and the old texture is freed", ctx -> {
                    var old = Objects.requireNonNull(cached(FIXTURE));
                    var oldGpu = old.getTexture();
                    int size = widthOf(old) * 2;
                    writeSquare(fixturePng(), size);
                    TextureResource.refresh(FIXTURE);
                    var fresh = cached(FIXTURE);
                    ctx.check("a new texture is cached", fresh instanceof SimpleTexture && fresh != old, "a new one", fresh);
                    ctx.check("it has the new pixels", fresh != null && widthOf(fresh) == size, size,
                            fresh == null ? "none" : widthOf(fresh));
                    ctx.check("the old GPU texture was closed", oldGpu.isClosed(), "closed", "still alive");
                    ctx.check("the shared missing texture still has its pixels", missingTextureWidth() == MISSING_SIZE,
                            MISSING_SIZE, missingTextureWidth());
                })
                .frames(5)
                .screenshot("global_folder")

                .step("drop the png from outside the pack", ctx -> Objects.requireNonNull(providerContainer(ctx, global()))
                        .importFiles(List.of(new File(outsideDir(), COPIED_NAME + ".png")), ctx.requireUI().ui.rootElement))
                .waitUntil("a dialog asks where to copy it", ctx -> copyDestination(ctx) != null)
                .step("it suggests the textures folder", ctx -> {
                    var text = Objects.requireNonNull(copyDestination(ctx)).getText();
                    ctx.check("suggestion", COPIED.getPath().equals(text), COPIED.getPath(), text);
                });
        clickOn(s, "confirm the copy", KilaUiTestKit::confirmButton);
        s.waitUntil("the copy became an entry", ctx -> entry(COPIED_NAME) != null)
                .step("the entry points at the copy in the ldlib2 pack", ctx -> {
                    var location = Objects.requireNonNull(entry(COPIED_NAME)).getResource();
                    ctx.check("location", COPIED.equals(location), COPIED, location);
                    ctx.check("the file was copied", copiedPng().isFile(), copiedPng(), "missing");
                    ctx.check("minecraft can read it",
                            Minecraft.getInstance().getResourceManager().getResource(COPIED).isPresent(), "present", "absent");
                })
                .step("select the png's entry", ctx -> {
                    ctx.put("clipboard", Minecraft.getInstance().keyboardHandler.getClipboard());
                    panel(ctx).locateResource(global(), Objects.requireNonNull(entry(FIXTURE_NAME)).path(), false);
                })
                .frames(3);
        press(s, "the entry with the right button", Keys.MOUSE_RIGHT, ctx -> selectedTile(ctx, global()));
        s.waitUntil("the menu offers to copy the texture path", ctx -> menuEntry(ctx, "Copy Texture Path") != null);
        press(s, "Copy Texture Path", Keys.MOUSE_LEFT, ctx -> menuEntry(ctx, "Copy Texture Path"));
        s.step("the clipboard holds the png's location", ctx -> {
                    var clipboard = Minecraft.getInstance().keyboardHandler.getClipboard();
                    ctx.check("clipboard", FIXTURE.toString().equals(clipboard), FIXTURE, clipboard);
                })
                .step("remember the entries", ctx -> ctx.put("before", keys()));
        press(s, "the entry with the right button again", Keys.MOUSE_RIGHT, ctx -> selectedTile(ctx, global()));
        s.waitUntil("the menu offers a new entry", ctx -> menuEntry(ctx, "Add a New Resource") != null);
        press(s, "Add a New Resource", Keys.MOUSE_LEFT, ctx -> menuEntry(ctx, "Add a New Resource"));
        s.waitUntil("a new entry appeared", ctx -> addedEntry(ctx) != null)
                .step("it starts as the default texture", ctx -> {
                    var added = Objects.requireNonNull(addedEntry(ctx));
                    ctx.put("added", added);
                    var value = global().getResource(added);
                    ctx.check("new entry", TextureResource.DEFAULT.equals(value), TextureResource.DEFAULT, value);
                    global().removeResource(added);
                })

                .step("show the built-in textures", ctx -> panel(ctx).selectProvider(builtin()))
                .waitUntil("the built-in folder is shown", ctx -> providerContainer(ctx, builtin()) != null)
                .step("select smoke", ctx -> panel(ctx).locateResource(builtin(), builtinPath("smoke"), false))
                .frames(5)
                .screenshot("builtin_folder");

        dropOnto(s, "a texture material's texture row", ctx -> {
            var material = ctx.put("textureMaterial", new TextureMaterial(CIRCLE));
            editor(ctx).inspectorView.inspect(material);
        }, ctx -> stringRow(ctx, CIRCLE.toString()), ctx -> ctx.<TextureMaterial>get("textureMaterial").getTexture());

        dropOnto(s, "a kila material's main texture", ctx -> {
            var material = ctx.put("kila", new KilaMaterial());
            editor(ctx).inspectorView.inspect(material);
        }, ctx -> kilaMainField(ctx).preview, ctx -> ctx.<KilaMaterial>get("kila").main.texture.getTexture());

        dropOnto(s, "KilaGraph's sampler row", ctx -> {
            var sampler = ctx.put("sampler", new SamplerValue());
            editor(ctx).inspectorView.inspect(IConfigurable.create(group -> {
                var resolved = Objects.requireNonNull(RenderTypeGraphTypes.SAMPLER2D.resolveConfigurable());
                Objects.requireNonNull(resolved.createConfigurable(sampler, RenderTypeGraphTypes.SAMPLER2D))
                        .buildConfigurator(group);
            }));
        }, ctx -> stringRow(ctx, "minecraft:textures/block/dirt.png"),
                ctx -> Identifier.tryParse(ctx.<SamplerValue>get("sampler").value.location()));

        dropOnto(s, "the shape texture's path row", ctx -> {
            var setting = ctx.put("shapeTexture", new ShapeTextureSetting());
            setting.setEnable(true);
            editor(ctx).inspectorView.inspect(setting);
        }, ctx -> stringRow(ctx, ""), ctx -> ctx.<ShapeTextureSetting>get("shapeTexture").getTexture());

        s.step("inspect a shape texture without an image", ctx -> {
            var setting = ctx.put("shapeTexture", new ShapeTextureSetting());
            setting.setEnable(true);
            editor(ctx).inspectorView.inspect(setting);
        }).frames(5);
        clickOn(s, "its texture library button", ctx -> button(ctx, "Texture Library"));
        s.waitUntil("the shape's selector is open", ctx -> selectorPanel(ctx) != null)
                .step("pick circle", ctx -> Objects.requireNonNull(selectorPanel(ctx))
                        .locateResource(builtin(), builtinPath("circle"), true))
                .frames(2)
                .step("the shape reads circle", ctx -> checkShape(ctx, CIRCLE));
        clickOn(s, "cancel", TextureResourceScenario::cancelButton);
        s.step("cancelling leaves the shape without an image again", ctx -> checkShape(ctx, null));

        s.step("inspect a texture material again", ctx -> {
            var material = ctx.put("textureMaterial", new TextureMaterial(CIRCLE));
            editor(ctx).inspectorView.inspect(material);
        }).frames(5);
        clickOn(s, "its texture library button", ctx -> button(ctx, "Texture Library"));
        s.waitUntil("the selector is open", ctx -> selectorPanel(ctx) != null)
                .step("it opens on the current texture", ctx -> {
                    var shown = Objects.requireNonNull(selectorPanel(ctx)).getSelectedProviderContainer();
                    var selected = shown == null ? null : shown.getSelected();
                    var value = selected == null ? null : shown.resourceProvider.getResource(selected);
                    ctx.check("selected", CIRCLE.equals(value), CIRCLE, value);
                })
                .step("pick smoke", ctx -> Objects.requireNonNull(selectorPanel(ctx))
                        .locateResource(builtin(), builtinPath("smoke"), true))
                .frames(2)
                .step("the pick applies at once", ctx -> checkTexture(ctx, SMOKE));
        clickOn(s, "cancel", TextureResourceScenario::cancelButton);
        s.step("cancelling puts the texture back", ctx -> checkTexture(ctx, CIRCLE));
        clickOn(s, "the texture library button again", ctx -> button(ctx, "Texture Library"));
        s.waitUntil("the selector is open again", ctx -> selectorPanel(ctx) != null)
                .step("pick the imported png", ctx -> {
                    var panel = Objects.requireNonNull(selectorPanel(ctx));
                    panel.selectProvider(global());
                    panel.locateResource(global(), Objects.requireNonNull(entry(FIXTURE_NAME)).path(), true);
                })
                .frames(2);
        clickOn(s, "confirm", KilaUiTestKit::confirmButton);
        s.step("confirming keeps it", ctx -> checkTexture(ctx, FIXTURE))
                .frames(3)
                .step("the texture row shows it", ctx -> ctx.check("the texture row",
                        stringRow(ctx, FIXTURE.toString()) != null, FIXTURE, "not shown"))

                .step("inspect a kila material again", ctx -> {
                    var material = ctx.put("kila", new KilaMaterial());
                    editor(ctx).inspectorView.inspect(material);
                }).frames(5);
        clickOn(s, "its main texture", ctx -> kilaMainField(ctx).preview);
        s.waitUntil("the picker lists the imported pngs", ctx -> dialogLabel(ctx, FIXTURE_NAME) != null
                        && dialogLabel(ctx, COPIED_NAME) != null)
                .frames(3)
                .screenshot("kila_picker_library");
        clickOn(s, "the imported png", ctx -> dialogLabel(ctx, FIXTURE_NAME));
        clickOn(s, "confirm", KilaUiTestKit::confirmButton);
        s.step("the kila slot reads the png", ctx -> {
            var texture = ctx.<KilaMaterial>get("kila").main.texture.getTexture();
            ctx.check("main texture", FIXTURE.equals(texture), FIXTURE, texture);
        })

                .step("show the global folder again", ctx -> panel(ctx).selectProvider(global()))
                .waitUntil("the global folder is shown again", ctx -> providerContainer(ctx, global()) != null);
        openEditDialog(s);
        s.step("type a path that has no file", ctx -> {
                    var absent = ctx.put("absent", Photon.id("uitest_texture_resource/absent_" + System.nanoTime() + ".png"));
                    Objects.requireNonNull(dialogRow(ctx)).textField.setText(absent.toString(), true);
                })
                .frames(3)
                .step("its preview did not ask the texture manager for it", ctx -> {
                    var cached = cached(ctx.get("absent"));
                    ctx.check("nothing cached", cached == null, "nothing", cached);
                })
                .step("point it at the glow texture", ctx -> Objects.requireNonNull(dialogRow(ctx)).textField
                        .setText(KilaTextures.GLOW.toString(), true))
                .frames(3)
                .screenshot("edit_dialog");
        clickOn(s, "confirm", ctx -> dialogLabel(ctx, "Confirm"));
        s.step("the entry was rewritten", ctx -> checkEntry(ctx, KilaTextures.GLOW))
                .step("undo", ctx -> editor(ctx).historyView.undo())
                .step("undo puts the png back", ctx -> checkEntry(ctx, FIXTURE))
                .step("redo", ctx -> editor(ctx).historyView.redo())
                .step("redo rewrites it again", ctx -> checkEntry(ctx, KilaTextures.GLOW));

        openEditDialog(s);
        s.step("type circle", ctx -> Objects.requireNonNull(dialogRow(ctx)).textField.setText(CIRCLE.toString(), true));
        clickOn(s, "cancel", ctx -> dialogLabel(ctx, "Cancel"));
        s.step("cancelling leaves the entry alone", ctx -> checkEntry(ctx, KilaTextures.GLOW));

        openEditDialog(s);
        s.step("type circle, then delete the entry behind the dialog", ctx -> {
            Objects.requireNonNull(dialogRow(ctx)).textField.setText(CIRCLE.toString(), true);
            global().removeResource(Objects.requireNonNull(entry(FIXTURE_NAME)).path());
        });
        clickOn(s, "confirm", ctx -> dialogLabel(ctx, "Confirm"));
        s.step("confirming does not bring the entry back", ctx -> {
                    global().checkAndUpdateResourceProvider();
                    ctx.check("the entry stays deleted", entry(FIXTURE_NAME) == null, "gone", "back");
                })

                .teardown("close the editor", ctx -> ctx.mc().gui.setScreen(null))
                .teardown("put the clipboard back", ctx -> {
                    String clipboard = ctx.get("clipboard");
                    if (clipboard != null) Minecraft.getInstance().keyboardHandler.setClipboard(clipboard);
                })
                .teardown("delete the fixtures", ctx -> {
                    IResourcePath added = ctx.get("added");
                    if (added != null && global().hasResource(added)) global().removeResource(added);
                    clean();
                    ctx.check("the entries are gone", entry(FIXTURE_NAME) == null && entry(COPIED_NAME) == null,
                            "gone", "still listed");
                });
    }

    /** Inspects something, drags the smoke tile onto its slot with the mouse, and checks the slot took it. */
    private static void dropOnto(ScenarioBuilder s, String what, Consumer<TestContext> inspect,
                                 Function<TestContext, UIElement> target, Function<TestContext, Identifier> read) {
        s.step("inspect " + what, inspect).frames(5)
                .step("scroll " + what + " into view", ctx -> scrollIntoView(Objects.requireNonNull(target.apply(ctx), what)))
                .frames(3)
                .drag("smoke -> " + what, ctx -> Objects.requireNonNull(smokeTile(ctx), "the smoke tile"),
                        ctx -> centreOf(Objects.requireNonNull(target.apply(ctx), what)))
                .frames(3)
                .screenshot("drop_" + what.replaceAll("[^A-Za-z]+", "_"))
                .step(what + " reads smoke", ctx -> {
                    var value = read.apply(ctx);
                    ctx.check(what, SMOKE.equals(value), SMOKE, value);
                });
    }

    /** Press and release at one spot resolved once: a menu opens, and acts, on the press. */
    private static void press(ScenarioBuilder s, String label, int button, Function<TestContext, UIElement> target) {
        s.step("hover " + label, ctx -> {
            var at = ctx.put("pressAt", centreOf(Objects.requireNonNull(target.apply(ctx), label)));
            ctx.input().moveTo(at[0], at[1]);
        });
        s.step("press " + label, ctx -> {
            var at = ctx.<float[]>get("pressAt");
            ctx.input().mouseDown(at[0], at[1], button);
        });
        s.step("release " + label, ctx -> {
            var at = ctx.<float[]>get("pressAt");
            ctx.input().mouseUp(at[0], at[1], button);
        });
    }

    private static void openEditDialog(ScenarioBuilder s) {
        s.step("edit the entry", ctx -> Objects.requireNonNull(providerContainer(ctx, global()))
                        .editResource(Objects.requireNonNull(entry(FIXTURE_NAME)).path()))
                .waitUntil("the edit dialog is open", ctx -> dialogRow(ctx) != null);
    }

    private static final class SamplerValue implements IFieldValueConfigurable {
        RenderTypeGraphTypes.Sampler2DValue value = RenderTypeGraphTypes.Sampler2DValue.defaultValue();

        @Override
        public void setValue(Object value) {
            if (value instanceof RenderTypeGraphTypes.Sampler2DValue sampler) this.value = sampler;
        }

        @SuppressWarnings("unchecked")
        @Override
        public <T> T getValue() {
            return (T) value;
        }

        @SuppressWarnings("unchecked")
        @Override
        public <T> T getDefaultValue() {
            return (T) RenderTypeGraphTypes.Sampler2DValue.defaultValue();
        }

        @Override
        public Tooltips getTooltips() {
            return Tooltips.empty();
        }
    }

    private static void checkTexture(TestContext ctx, Identifier expected) {
        var texture = ctx.<TextureMaterial>get("textureMaterial").getTexture();
        ctx.check("the material's texture", expected.equals(texture), expected, texture);
    }

    private static void checkShape(TestContext ctx, @Nullable Identifier expected) {
        var texture = ctx.<ShapeTextureSetting>get("shapeTexture").getTexture();
        ctx.check("the shape's texture", Objects.equals(expected, texture), expected, texture);
    }

    private static void checkEntry(TestContext ctx, Identifier expected) {
        var entry = entry(FIXTURE_NAME);
        var value = entry == null ? null : entry.getResource();
        ctx.check("the entry's location", expected.equals(value), expected, value);
    }

    /** The vanilla checkerboard every unnamed missing texture draws with; 0 once closed. */
    private static int missingTextureWidth() {
        var missing = cached(MissingTextureAtlasSprite.getLocation());
        return missing == null ? 0 : widthOf(missing);
    }

    private static int widthOf(AbstractTexture texture) {
        try {
            var gpu = texture.getTexture();
            return gpu.isClosed() ? 0 : gpu.getWidth(0);
        } catch (IllegalStateException closed) {
            return 0;
        }
    }

    /** What the texture manager holds for the location, without loading it as getTexture would. */
    @SuppressWarnings("unchecked")
    private static @Nullable AbstractTexture cached(Identifier location) {
        try {
            var field = net.minecraft.client.renderer.texture.TextureManager.class.getDeclaredField("byPath");
            field.setAccessible(true);
            return ((Map<Identifier, AbstractTexture>) field.get(Minecraft.getInstance().getTextureManager())).get(location);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void writeSpark(File file) {
        try (var in = Minecraft.getInstance().getResourceManager().getResourceOrThrow(KilaTextures.SPARK).open()) {
            Files.write(file.toPath(), in.readAllBytes());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void writeSquare(File file, int size) {
        try (var image = new NativeImage(size, size, false)) {
            image.fillRect(0, 0, size, size, 0xFFFFFFFF);
            image.writeToFile(file);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static File fixtureDir() {
        return new File(LDLib2.getAssetsDir(), Photon.MOD_ID + "/uitest_texture_resource");
    }

    private static File fixturePng() {
        return new File(fixtureDir(), FIXTURE_NAME + ".png");
    }

    private static File outsideDir() {
        return new File(Minecraft.getInstance().gameDirectory, "uitest_texture_resource");
    }

    private static File copiedPng() {
        return new File(LDLib2.getAssetsDir(), COPIED.getNamespace() + "/" + COPIED.getPath());
    }

    private static File globalDir() {
        return new File(LDLib2.getAssetsDir(), "ldlib2/resources/global");
    }

    private static void clean() {
        FileOps.deleteRecursively(fixtureDir());
        FileOps.deleteRecursively(outsideDir());
        delete(copiedPng().getParentFile(), (dir, name) -> name.startsWith(COPIED_NAME) && name.endsWith(".png"));
        delete(globalDir(), (dir, name) -> name.startsWith(PREFIX)
                && name.endsWith(TextureResource.INSTANCE.getFileExtension()));
        global().checkAndUpdateResourceProvider();
        var textures = Minecraft.getInstance().getTextureManager();
        for (var location : List.of(FIXTURE, COPIED)) {
            if (cached(location) instanceof SimpleTexture) textures.release(location);
        }
    }

    private static void delete(File dir, FilenameFilter filter) {
        var files = dir.listFiles(filter);
        if (files == null) return;
        for (var file : files) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    private static ResourceInstance<Identifier> instance() {
        return TextureResource.INSTANCE.getResourceInstance();
    }

    private static IResourceProvider<Identifier> builtin() {
        return instance().getBuiltinProviders().get(BuiltinResourceProvider.TYPE).getFirst();
    }

    private static IResourcePath builtinPath(String name) {
        return builtin().createSubPath(name);
    }

    private static FileResourceProvider<Identifier> global() {
        var folder = globalDir().getAbsoluteFile();
        return instance().listWritableProviders().stream()
                .filter(provider -> provider instanceof FileResourceProvider<Identifier> file
                        && file.resourceLocation != null && file.resourceLocation.getAbsoluteFile().equals(folder))
                .map(provider -> (FileResourceProvider<Identifier>) provider)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("no texture provider reads " + folder));
    }

    @Nullable
    private static ResourceInstance.ResourceEntry<Identifier> entry(String name) {
        var provider = global();
        return instance().listAllResourceEntries().stream()
                .filter(entry -> entry.provider() == provider && entry.getResourceName().startsWith(name))
                .findFirst().orElse(null);
    }

    private static ResourceContainer<Identifier> panel(TestContext ctx) {
        return containers(ctx).stream().filter(c -> c.getFirstAncestorOfType(Dialog.class) == null).findFirst()
                .orElseThrow(() -> new IllegalStateException("the texture panel is not on screen"));
    }

    @Nullable
    private static ResourceContainer<Identifier> selectorPanel(TestContext ctx) {
        return containers(ctx).stream().filter(c -> c.getFirstAncestorOfType(Dialog.class) != null).findFirst().orElse(null);
    }

    @SuppressWarnings("unchecked")
    private static List<ResourceContainer<Identifier>> containers(TestContext ctx) {
        return ctx.query().type(ResourceContainer.class).list().stream()
                .map(ref -> (ResourceContainer<Identifier>) ref.as(ResourceContainer.class))
                .filter(c -> c.resourceInstance == instance() && shown(c))
                .toList();
    }

    @SuppressWarnings("unchecked")
    @Nullable
    private static ResourceProviderContainer<Identifier> providerContainer(TestContext ctx, IResourceProvider<Identifier> provider) {
        return ctx.query().type(ResourceProviderContainer.class).list().stream()
                .map(ref -> (ResourceProviderContainer<Identifier>) ref.as(ResourceProviderContainer.class))
                .filter(c -> c.resourceProvider == provider && shown(c) && c.getFirstAncestorOfType(Dialog.class) == null)
                .findFirst().orElse(null);
    }

    @Nullable
    private static UIElement smokeTile(TestContext ctx) {
        return selectedTile(ctx, builtin());
    }

    @Nullable
    private static UIElement selectedTile(TestContext ctx, IResourceProvider<Identifier> provider) {
        var container = providerContainer(ctx, provider);
        if (container == null) return null;
        return container.selfAndAllChildren().filter(e -> e.hasClass("__selected__")).findFirst().orElse(null);
    }

    private static Set<IResourcePath> keys() {
        var keys = new HashSet<IResourcePath>();
        global().forEach(entry -> keys.add(entry.getKey()));
        return keys;
    }

    @Nullable
    private static IResourcePath addedEntry(TestContext ctx) {
        Set<IResourcePath> before = ctx.get("before");
        return keys().stream().filter(key -> !before.contains(key)).findFirst().orElse(null);
    }

    /** Menu labels are internal elements, which a plain label lookup skips. */
    @Nullable
    private static UIElement menuEntry(TestContext ctx, String text) {
        return ctx.query().type(TextElement.class).visible().list().stream()
                .filter(ref -> text.equals(ref.text()))
                .map(ElementRef::element)
                .filter(element -> element.getFirstAncestorOfType(Menu.class) != null)
                .findFirst().orElse(null);
    }

    /** The shown inspector string row holding {@code value}, by its text box: that is where a drop lands. */
    @Nullable
    private static UIElement stringRow(TestContext ctx, String value) {
        return editor(ctx).inspectorView.inspector.selfAndAllChildren()
                .filter(StringConfigurator.class::isInstance).map(StringConfigurator.class::cast)
                .filter(row -> value.equals(row.getValue()) && shown(row))
                .map(row -> (UIElement) row.inlineContainer)
                .findFirst().orElse(null);
    }

    private static KilaTextureField kilaMainField(TestContext ctx) {
        var texture = ctx.<KilaMaterial>get("kila").main.texture;
        return ctx.query().type(KilaTextureField.class).list().stream()
                .map(ref -> ref.as(KilaTextureField.class))
                .filter(field -> field.texture() == texture)
                .findFirst().orElseThrow(() -> new IllegalStateException("no field shows the main texture"));
    }

    @Nullable
    private static UIElement button(TestContext ctx, String text) {
        var label = label(ctx, text);
        return label == null ? null : label.getFirstAncestorOfType(Button.class);
    }

    @Nullable
    private static UIElement cancelButton(TestContext ctx) {
        return ctx.requireUI().ui.rootElement.selfAndAllChildren()
                .filter(e -> e.hasClass("__cancel-button__") && shown(e))
                .findFirst().orElse(null);
    }

    @Nullable
    private static TextField copyDestination(TestContext ctx) {
        return ctx.requireUI().ui.rootElement.selfAndAllChildren()
                .filter(TextField.class::isInstance).map(TextField.class::cast)
                .filter(field -> field.getFirstAncestorOfType(Dialog.class) != null
                        && field.getFirstAncestorOfType(StringConfigurator.class) == null && shown(field))
                .findFirst().orElse(null);
    }

    @Nullable
    private static StringConfigurator dialogRow(TestContext ctx) {
        return ctx.requireUI().ui.rootElement.selfAndAllChildren()
                .filter(StringConfigurator.class::isInstance).map(StringConfigurator.class::cast)
                .filter(row -> row.getFirstAncestorOfType(Dialog.class) != null && shown(row))
                .findFirst().orElse(null);
    }
}
