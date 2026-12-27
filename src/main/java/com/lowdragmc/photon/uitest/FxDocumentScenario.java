package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.client.window.OsWindowManager;
import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.editor.ui.menu.FileMenu;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.uitest.input.Keys;
import com.lowdragmc.lowdraglib2.utils.AssetMounts;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.timeline.AnimationTrack;
import com.lowdragmc.photon.client.fx.timeline.AudioClip;
import com.lowdragmc.photon.client.fx.timeline.TimelineSoundInstance;
import com.lowdragmc.photon.client.fx.timeline.Track;
import com.lowdragmc.photon.client.fx.timeline.property.PositionPropertyType;
import com.lowdragmc.photon.client.gameobject.EmptyFXObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.gui.editor.FXDocuments;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXFileType;
import com.lowdragmc.photon.gui.editor.FXInstanceEditing;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.FXProjectConverter;
import com.lowdragmc.photon.gui.editor.view.timeline.PhotonTrackTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * {@code .fx} files as documents, from an editor that is not the FX editor: opened in a tab beside it and only once,
 * edited and saved in place, exported again from a project without asking, never saved over what another tab has not
 * saved, silent out of sight, read from a mounted folder rather than the packs, and opened in a window of their own.
 */
@LDLRegisterClient(name = "fx_documents", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class FxDocumentScenario implements UIScenario {
    private static final String DIR = "uitest_documents";
    private static final String MOUNTED = "uitest_mounted";
    private static final String MOUNTED_ELSEWHERE = "uitest_mounted_elsewhere";

    /** Another mod's editor: all it does is know the two file types. */
    private static final class HostEditor extends Editor {
        @Override
        protected void initMenus() {
            super.initMenus();
            fileMenu.addProjectProvider(FXProject.TYPE);
            fileMenu.addProjectProvider(FXFileType.INSTANCE);
        }

        @Override
        protected Editor createNewEditorInstance() {
            return new HostEditor();
        }
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("write the fixtures", ctx -> {
                    write(file("one"), 40, false);
                    // as the first releases exported them: no version, and saving it spells out more than it holds
                    write(file("old"), 40, true);
                    writeOldProject(project("old"));
                    write(file("mover"), mover());
                    var unknown = effect(40);
                    var objects = unknown.getCompound("fxData").getList("fxObjects", Tag.TAG_COMPOUND);
                    var stranger = effect(40).getCompound("fxData").getList("fxObjects", Tag.TAG_COMPOUND).getCompound(0);
                    stranger.putString("type", "uitest_not_installed");
                    objects.add(stranger);
                    write(file("unknown"), unknown);
                    write(file("sound"), sounding());
                    FXHelper.clearCache();
                })
                .openModularUI("another editor", ctx -> {
                    var window = new EditorWindow(Photon.id("uitest_host"), HostEditor::new);
                    ctx.put("window", window);
                    ctx.put("host", window.getCurrentEditor());
                    return new ModularUI(UI.of(window)).shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false);
                })
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .frames(4);

        s.group("an .fx opens in a tab, is edited and saved", g -> {
            g.step("open it from the other editor's file menu", ctx -> open(ctx, file("one")));
            g.frames(6);
            g.step("it is in a tab beside it, unmodified", ctx -> {
                var editor = fxEditor(ctx);
                ctx.require("an FX editor is in front", editor != null);
                ctx.check("two tabs", window(ctx).getEditors().size() == 2, 2, window(ctx).getEditors().size());
                ctx.check("it is the .fx itself", file("one").equals(editor.getCurrentProjectFile()), file("one"), editor.getCurrentProjectFile());
                ctx.check("the effect is in the scene", editor.runtime != null && emitter(editor) != null, "an emitter", editor.runtime);
                ctx.check("nothing to save", !editor.isCurrentProjectDirty(), false, true);
                ctx.screenshot("fx_tab");
            });
            g.step("another editor asking for it goes to the same tab", ctx -> {
                window(ctx).showEditor(ctx.get("host"));
                open(ctx, file("one"));
                ctx.check("still two tabs", window(ctx).getEditors().size() == 2, 2, window(ctx).getEditors().size());
                ctx.check("the FX editor is in front", fxEditor(ctx) != null, "in front", window(ctx).getCurrentEditor());
            });
            g.step("an edit is something to save", ctx -> {
                FXHelper.getFX(id("one"));
                emitter(fxEditor(ctx)).config.setDuration(77);
                ctx.check("modified", fxEditor(ctx).isCurrentProjectDirty(), true, false);
                fxEditor(ctx).saveProject(null, false);
                ctx.check("saved", !fxEditor(ctx).isCurrentProjectDirty(), false, true);
                ctx.check("the file has it", durationIn(file("one")) == 77, 77, durationIn(file("one")));
                ctx.check("the game plays it from now on", duration(FXHelper.getFX(id("one"))) == 77, 77, duration(FXHelper.getFX(id("one"))));
            });
        });

        s.group("opening is not modifying", g -> {
            for (var old : List.of(file("old"), project("old"))) {
                g.step("open an old " + old.getName(), ctx -> open(ctx, old));
                g.frames(6);
                g.step("nothing to save", ctx -> {
                    ctx.check("it is open", old.equals(fxEditor(ctx).getCurrentProjectFile()), old, fxEditor(ctx).getCurrentProjectFile());
                    ctx.check("unmodified", !fxEditor(ctx).isCurrentProjectDirty(), false, true);
                    fxEditor(ctx).exit();
                });
            }
            g.step("open one whose timeline moves an object", ctx -> open(ctx, file("mover")));
            g.waitUntil("it moved", ctx -> moverX(fxEditor(ctx)) > 2);
            g.step("playing it is no edit, changing its timeline is", ctx -> {
                var editor = fxEditor(ctx);
                ctx.check("unmodified", !editor.isCurrentProjectDirty(), false, true);
                var timeline = ((FXProject) editor.getCurrentProject()).getFx().getFxData().timeline();
                var track = (AnimationTrack) timeline.tracks().getFirst();
                track.properties().getFirst().putKey(1, 0, 3);
                ctx.check("modified", editor.isCurrentProjectDirty(), true, false);
                editor.closeCurrentProject(false, null);
                editor.exit();
            });
            g.step("open one with an object of a type that is not installed", ctx -> open(ctx, file("unknown")));
            g.frames(6);
            g.step("the author is told", ctx -> {
                var project = (FXProject) fxEditor(ctx).getCurrentProject();
                ctx.check("one was left out", project.getUnreadable() == 1, 1, project.getUnreadable());
            });
            g.screenshot("unreadable");
            g.frames(2);
            g.step("close it", ctx -> fxEditor(ctx).exit());
        });

        s.group("a project goes back to its .fx in one key", g -> {
            g.step("convert the .fx and open the project", ctx -> {
                try {
                    FXProjectConverter.convertFile(file("one"), project("one"));
                    open(ctx, project("one"));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            g.frames(6);
            g.step("it opens with nothing to save and knows where it came from", ctx -> {
                var project = (FXProject) fxEditor(ctx).getCurrentProject();
                ctx.check("a project", project.getProjectType() == FXProject.TYPE, "fx_project", project.getName());
                ctx.check("unmodified", !fxEditor(ctx).isCurrentProjectDirty(), false, true);
                ctx.check("exports to the .fx", isSame(file("one"), project.getExportFile()), file("one"), project.getExportFile());
                emitter(fxEditor(ctx)).config.setDuration(55);
                fxEditor(ctx).focus();
            });
            g.key(GLFW.GLFW_KEY_E, Keys.MOD_CONTROL);
            g.frames(4);
            g.step("the .fx has the edit", ctx -> {
                ctx.check("exported", durationIn(file("one")) == 55, 55, durationIn(file("one")));
                ctx.check("the game plays it from now on", duration(FXHelper.getFX(id("one"))) == 55, 55, duration(FXHelper.getFX(id("one"))));
                ctx.screenshot("exported_again");
            });
            g.step("and so does the tab it is open in", ctx -> {
                var tab = tab(window(ctx), file("one"));
                ctx.require("it is open", tab != null);
                ctx.check("the edit", emitter(tab).config.getDuration() == 55, 55, emitter(tab).config.getDuration());
                ctx.check("unmodified", !tab.isCurrentProjectDirty(), false, true);
                emitter(tab).config.setDuration(66);
                fxEditor(ctx).focus();
            });
            g.key(GLFW.GLFW_KEY_E, Keys.MOD_CONTROL);
            g.frames(4);
            g.step("exporting over edits made there asks first", ctx -> {
                ctx.check("the file is as it was", durationIn(file("one")) == 55, 55, durationIn(file("one")));
                ctx.check("so are the edits", emitter(tab(window(ctx), file("one"))).config.getDuration() == 66, 66,
                        emitter(tab(window(ctx), file("one"))).config.getDuration());
            });
            g.screenshot("export_over_edits");
            g.frames(2);
            g.step("close it", ctx -> {
                emitter(tab(window(ctx), file("one"))).config.setDuration(55);
                fxEditor(ctx).closeCurrentProject(false, null);
                fxEditor(ctx).exit();
            });
            g.step("a copy of the project does not go to the first one's .fx", ctx -> {
                try {
                    var project = (FXProject) FXProject.TYPE.loadProjectFromFile(project("one"));
                    FXProject.TYPE.saveProjectToFile(project, project("one"));
                    ctx.check("saved where it was, it does", isSame(file("one"), project.getExportFile()), file("one"), project.getExportFile());
                    FXProject.TYPE.saveProjectToFile(project, project("copy"));
                    ctx.check("the copy does not", project.getExportFile() == null, "nowhere", project.getExportFile());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        });

        s.group("written over a file another tab has open", g -> {
            g.step("save another .fx as the first, which has an edit", ctx -> {
                open(ctx, file("old"));
                ctx.put("saver", fxEditor(ctx));
                emitter(fxEditor(ctx)).config.setDuration(88);
                emitter(tab(window(ctx), file("one"))).config.setDuration(66);
                fxEditor(ctx).saveAsProject(file("one"), null);
            });
            g.frames(4);
            confirm(g, "the file dialog");
            g.step("it is refused, and both keep what they have", ctx -> {
                FXEditor saver = ctx.get("saver");
                ctx.check("the author is told", says(ctx, "photon.save_as.open_edited", "one.fx"), "told", dialogTexts(ctx));
                ctx.check("the file is as it was", durationIn(file("one")) == 55, 55, durationIn(file("one")));
                ctx.check("so are the edits there", emitter(tab(window(ctx), file("one"))).config.getDuration() == 66, 66,
                        emitter(tab(window(ctx), file("one"))).config.getDuration());
                ctx.check("this one is still the other file", file("old").equals(saver.getCurrentProjectFile()), file("old"), saver.getCurrentProjectFile());
                ctx.check("still to be saved", saver.isCurrentProjectDirty(), true, false);
                closeDialogs(ctx);
                tab(window(ctx), file("one")).saveProject(null, false);
                saver.saveAsProject(file("one"), null);
            });
            g.frames(4);
            confirm(g, "the file dialog");
            g.step("with nothing to lose there it is saved, and open once", ctx -> {
                FXEditor saver = ctx.get("saver");
                ctx.check("the file has it", durationIn(file("one")) == 88, 88, durationIn(file("one")));
                ctx.check("the game plays it", duration(FXHelper.getFX(id("one"))) == 88, 88, duration(FXHelper.getFX(id("one"))));
                ctx.check("this one is that file now", file("one").equals(saver.getCurrentProjectFile()), file("one"), saver.getCurrentProjectFile());
                ctx.check("nothing to save", !saver.isCurrentProjectDirty(), false, true);
                var emptied = window(ctx).getEditors().keySet().stream()
                        .filter(editor -> editor instanceof FXEditor && editor.getCurrentProject() == null).toList();
                ctx.check("the other tab let go of it", emptied.size() == 1, 1, emptied.size());
                emptied.forEach(Editor::exit);
            });
            g.step("convert an .fx over a project open with an edit", ctx -> {
                open(ctx, project("one"));
                emitter(fxEditor(ctx)).config.setDuration(99);
                var menu = TreeBuilder.Menu.start();
                FXFileType.INSTANCE.appendFileMenu(fxEditor(ctx), file("old"), menu);
                menu.build().getChildren().stream().filter(entry -> isNamed(entry.getKey().getB(), "photon.convert_fx"))
                        .findFirst().orElseThrow().getContent().run();
            });
            g.frames(4);
            g.step("under its name", ctx -> ctx.query().type(Dialog.class).one().element().selfAndAllChildren()
                    .filter(TextField.class::isInstance).map(TextField.class::cast).findFirst().orElseThrow()
                    .setText(LDLib2.getAssetsDir().toPath().relativize(project("one").toPath()).toString()));
            g.frames(2);
            confirm(g, "the file dialog");
            g.step("the author is asked about the edits", ctx -> {
                ctx.check("asked", says(ctx, "photon.convert_fx.overwrite_edited", "one.fxproj"), "asked", dialogTexts(ctx));
                ctx.check("they are still there", emitter(fxEditor(ctx)).config.getDuration() == 99, 99, emitter(fxEditor(ctx)).config.getDuration());
                closeDialogs(ctx);
                fxEditor(ctx).closeCurrentProject(false, null);
                fxEditor(ctx).exit();
            });
        });

        s.group("the sound of a timeline out of sight", g -> {
            g.step("open one with a sound", ctx -> open(ctx, file("sound")));
            g.waitUntil("it plays", ctx -> sound(ctx) != null);
            g.step("go to the other tab", ctx -> {
                ctx.put("soundTab", fxEditor(ctx));
                ctx.put("sound", sound(ctx));
                window(ctx).showEditor(ctx.get("host"));
            });
            g.waitUntil("it stops", ctx -> ctx.<TimelineSoundInstance>get("sound").isStopped());
            g.step("come back", ctx -> window(ctx).showEditor(ctx.get("soundTab")));
            g.waitUntil("it plays again", ctx -> sound(ctx) != null && !sound(ctx).isStopped());
            g.step("close the tab", ctx -> {
                ctx.put("sound", sound(ctx));
                fxEditor(ctx).exit();
            });
            g.waitUntil("it stops with it", ctx -> ctx.<TimelineSoundInstance>get("sound").isStopped());
        });

        s.group("a mounted namespace is read from its folder", g -> {
            g.step("mount a folder nothing in the packs knows", ctx -> {
                write(mounted("two"), 30, false);
                AssetMounts.mount(MOUNTED, new File(mountFolder(), "assets/" + MOUNTED), MOUNTED);
                FXHelper.clearCache();
                var id = ResourceLocation.fromNamespaceAndPath(MOUNTED, "two");
                ctx.check("it is listed", FXHelper.listAllFX().contains(id), id, "not listed");
                ctx.check("it loads", duration(FXHelper.getFX(id)) == 30, 30, duration(FXHelper.getFX(id)));
                ctx.check("the id names the mounted file", isSame(mounted("two"), FXHelper.fileOf(id)), mounted("two"), FXHelper.fileOf(id));
                FXDocuments.open(ctx.get("host"), mounted("two"));
            });
            g.frames(6);
            g.step("a save there plays at once", ctx -> {
                emitter(fxEditor(ctx)).config.setDuration(31);
                fxEditor(ctx).saveProject(null, false);
                var id = ResourceLocation.fromNamespaceAndPath(MOUNTED, "two");
                ctx.check("the new one", duration(FXHelper.getFX(id)) == 31, 31, duration(FXHelper.getFX(id)));
                fxEditor(ctx).closeCurrentProject(false, null);
            });
            g.step("mount a folder not named after its namespace", ctx -> {
                write(mountedElsewhere(), 30, false);
                AssetMounts.mount(MOUNTED_ELSEWHERE, new File(mountFolder(), "elsewhere"), MOUNTED_ELSEWHERE);
                FXHelper.clearCache();
                var id = ResourceLocation.fromNamespaceAndPath(MOUNTED_ELSEWHERE, "three");
                ctx.check("a file in it has the id it loads by", id.equals(FXInstanceEditing.idOf(mountedElsewhere())), id,
                        FXInstanceEditing.idOf(mountedElsewhere()));
                ctx.check("it loads", duration(FXHelper.getFX(id)) == 30, 30, duration(FXHelper.getFX(id)));
                FXDocuments.open(ctx.get("host"), mountedElsewhere());
            });
            g.frames(6);
            g.step("a save there plays at once too", ctx -> {
                emitter(fxEditor(ctx)).config.setDuration(32);
                fxEditor(ctx).saveProject(null, false);
                var id = ResourceLocation.fromNamespaceAndPath(MOUNTED_ELSEWHERE, "three");
                ctx.check("the new one", duration(FXHelper.getFX(id)) == 32, 32, duration(FXHelper.getFX(id)));
                fxEditor(ctx).closeCurrentProject(false, null);
            });
        });

        s.group("a window of its own", g -> {
            g.step("open one there", ctx -> {
                ctx.require("a window can be opened here", OsWindowManager.isAvailable());
                window(ctx).showEditor(ctx.get("host"));
                ctx.put("guiScale", ctx.mc().options.guiScale().get());
                FXDocuments.openInOwnWindow(ctx.get("host"), file("old"));
            });
            g.frames(20);
            g.step("it is there, and the other editor still where it was", ctx -> {
                var own = EditorWindow.osWindowOf(FXEditor.WINDOW_ID);
                ctx.require("the FX editor's window is open", own != null && own.isOpen());
                ctx.check("showing the file", file("old").equals(own.getEditorWindow().getCurrentEditor().getCurrentProjectFile()),
                        file("old"), own.getEditorWindow().getCurrentEditor().getCurrentProjectFile());
                ctx.check("the other editor is on screen", window(ctx).getModularUI().getScreen() == ctx.mc().screen, "on screen", ctx.mc().screen);
                ctx.check("at its own scale", ctx.mc().options.guiScale().get().equals(ctx.<Integer>get("guiScale")),
                        ctx.get("guiScale"), ctx.mc().options.guiScale().get());
            });
            g.step("a file open in a tab moves there, the first is gone back to", ctx -> {
                ctx.check("one.fx is in a tab", shows(window(ctx), file("one")), true, false);
                FXDocuments.openInOwnWindow(ctx.get("host"), file("one"));
                var own = EditorWindow.osWindowOf(FXEditor.WINDOW_ID).getEditorWindow();
                ctx.check("the tab is gone", !shows(window(ctx), file("one")), false, true);
                ctx.check("two tabs there", own.getEditors().size() == 2, 2, own.getEditors().size());
                open(ctx, file("old"));
                ctx.check("still two", own.getEditors().size() == 2, 2, own.getEditors().size());
                ctx.check("the first is in front", file("old").equals(own.getCurrentEditor().getCurrentProjectFile()),
                        file("old"), own.getCurrentEditor().getCurrentProjectFile());
            });
            g.step("docking it minimizes the other editor instead of closing it", ctx -> {
                ctx.put("ownWindow", EditorWindow.osWindowOf(FXEditor.WINDOW_ID).getEditorWindow());
                ctx.<EditorWindow>get("ownWindow").dockIntoGameWindow();
            });
            g.frames(10);
            g.step("both are still there", ctx -> {
                EditorWindow own = ctx.get("ownWindow");
                ctx.check("the FX editor is on screen", own.getModularUI().getScreen() == ctx.mc().screen, "on screen", ctx.mc().screen);
                own.minimizeWindow();
                var host = EditorWindow.open(Photon.id("uitest_host"), HostEditor::new);
                ctx.check("the other editor was minimized", host == window(ctx), "the same window", "a new one");
                window(ctx).hostAsScreen();
            });
            g.frames(6);
            g.step("asked for a file open in a minimized window", ctx -> open(ctx, file("old")));
            g.frames(6);
            g.step("that window comes back", ctx -> {
                EditorWindow own = ctx.get("ownWindow");
                ctx.check("it is on screen", own.getModularUI().getScreen() == ctx.mc().screen, "on screen", ctx.mc().screen);
                ctx.check("showing the file", file("old").equals(own.getCurrentEditor().getCurrentProjectFile()),
                        file("old"), own.getCurrentEditor().getCurrentProjectFile());
                ctx.check("which is open once", !shows(window(ctx), file("old")), false, true);
                FXDocuments.openInOwnWindow(own.getCurrentEditor(), file("mover"));
            });
            g.frames(20);
            g.step("from the game window, the FX editor moves out as a whole", ctx -> {
                var own = EditorWindow.osWindowOf(FXEditor.WINDOW_ID);
                ctx.require("its window is open", own != null && own.isOpen());
                ctx.check("the same one", own.getEditorWindow() == ctx.get("ownWindow"), "the same window", "a second one");
                ctx.check("with the file beside the others", own.getEditorWindow().getEditors().size() == 3, 3, own.getEditorWindow().getEditors().size());
            });
        });

        s.teardown("unmount and delete the fixtures", ctx -> {
            AssetMounts.unmount(MOUNTED);
            AssetMounts.unmount(MOUNTED_ELSEWHERE);
            var own = EditorWindow.osWindowOf(FXEditor.WINDOW_ID);
            if (own != null) own.close();
            // out of the minimized windows
            EditorWindow.open(Photon.id("uitest_host"), HostEditor::new);
            delete(folder());
            delete(mountFolder());
            FXHelper.clearCache();
        });
    }

    /** From the other editor: an FX editor with a project open asks whether to open another beside it. */
    private static void open(TestContext ctx, File file) {
        FileMenu menu = ctx.<Editor>get("host").fileMenu;
        ctx.require("the file menu knows " + file.getName(), menu.openProject(file));
    }

    private static boolean shows(EditorWindow window, File file) {
        return tab(window, file) != null;
    }

    @Nullable
    private static FXEditor tab(EditorWindow window, File file) {
        return (FXEditor) window.getEditors().keySet().stream().filter(editor -> file.equals(editor.getCurrentProjectFile()))
                .findFirst().orElse(null);
    }

    private static EditorWindow window(TestContext ctx) {
        return ctx.get("window");
    }

    @Nullable
    private static FXEditor fxEditor(TestContext ctx) {
        return window(ctx).getCurrentEditor() instanceof FXEditor editor ? editor : null;
    }

    private static ParticleEmitter emitter(FXEditor editor) {
        return (ParticleEmitter) editor.runtime.objects.values().stream().filter(ParticleEmitter.class::isInstance).findFirst().orElseThrow();
    }

    private static int duration(@Nullable FX fx) {
        return fx == null ? -1 : fx.getFxData().objects().stream().filter(ParticleEmitter.class::isInstance)
                .map(ParticleEmitter.class::cast).findFirst().orElseThrow().config.getDuration();
    }

    private static int durationIn(File file) {
        try {
            var fx = new FX();
            fx.deserializeNBT(Platform.getFrozenRegistry(), NbtIo.readCompressed(file.toPath(), NbtAccounter.unlimitedHeap()));
            return duration(fx);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void write(File file, int duration, boolean old) {
        var tag = effect(duration);
        if (old) {
            makeOld(tag);
            tag.remove("version");
        }
        write(file, tag);
    }

    private static CompoundTag effect(int duration) {
        var emitter = new ParticleEmitter();
        emitter.setName("emitter");
        emitter.config.setDuration(duration);
        var fx = new FX();
        fx.getFxData().objects().add(emitter);
        var tag = fx.serializeNBT(Platform.getFrozenRegistry());
        tag.putInt("version", FXProject.VERSION);
        return tag;
    }

    private static void makeOld(CompoundTag fx) {
        fx.getCompound("fxData").getList("fxObjects", Tag.TAG_COMPOUND).getCompound(0).getCompound("data").getCompound("config")
                .remove("maxParticles");
    }

    private static void writeOldProject(File file) {
        var project = new FXProject();
        var emitter = new ParticleEmitter();
        emitter.setName("emitter");
        project.getFx().getFxData().objects().add(emitter);
        var tag = project.serializeNBT(Platform.getFrozenRegistry());
        makeOld(tag.getCompound("data").getCompound("fx"));
        try {
            NbtIo.write(tag, file.toPath());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** An object the timeline moves a block each tick. */
    private static CompoundTag mover() {
        var mover = new EmptyFXObject();
        mover.setName("mover");
        var position = PositionPropertyType.INSTANCE.create(mover);
        position.putKey(0, 0, 0);
        position.putKey(0, 40, 40);
        var track = (AnimationTrack) PhotonTrackTypes.ANIMATION.create().targetId(mover.id());
        track.properties().add(position);
        return effect(mover, track);
    }

    private static CompoundTag sounding() {
        var track = PhotonTrackTypes.AUDIO.create();
        track.clips().add(new AudioClip(0, 100_000, 1));
        return effect(new EmptyFXObject(), track);
    }

    private static CompoundTag effect(IFXObject object, Track track) {
        var fx = new FX();
        fx.getFxData().objects().add(object);
        fx.getFxData().timeline().tracks().add(track);
        var tag = fx.serializeNBT(Platform.getFrozenRegistry());
        tag.putInt("version", FXProject.VERSION);
        return tag;
    }

    @Nullable
    private static TimelineSoundInstance sound(TestContext ctx) {
        Map<?, TimelineSoundInstance> playing = ctx.getField(fxEditor(ctx).runtime.timelinePlayer, "audioInstances");
        return playing.values().stream().findFirst().orElse(null);
    }

    private static void confirm(ScenarioBuilder g, String dialog) {
        g.click("confirm " + dialog, ctx -> ctx.query().withClass("__confirm-button__").one().as(UIElement.class), GLFW.GLFW_MOUSE_BUTTON_LEFT);
        g.frames(4);
    }

    private static List<Component> dialogTexts(TestContext ctx) {
        return ctx.query().type(Dialog.class).list().stream().flatMap(dialog -> dialog.element().selfAndAllChildren())
                .filter(TextElement.class::isInstance).map(element -> ((TextElement) element).getText()).toList();
    }

    private static boolean says(TestContext ctx, String key, Object... args) {
        return dialogTexts(ctx).contains(Component.translatable(key, args));
    }

    private static boolean isNamed(Component name, String key) {
        return name.getContents() instanceof TranslatableContents translatable && translatable.getKey().equals(key);
    }

    private static void closeDialogs(TestContext ctx) {
        ctx.query().type(Dialog.class).list().forEach(dialog -> dialog.as(Dialog.class).close());
    }

    private static float moverX(FXEditor editor) {
        return editor.runtime.objects.values().stream().filter(object -> object.getName().equals("mover")).findFirst().orElseThrow()
                .transform().localPosition().x;
    }

    private static void write(File file, CompoundTag tag) {
        try {
            Files.createDirectories(file.getParentFile().toPath());
            NbtIo.writeCompressed(tag, file.toPath());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isSame(File one, @Nullable File other) {
        return other != null && one.toPath().toAbsolutePath().normalize().equals(other.toPath().toAbsolutePath().normalize());
    }

    private static ResourceLocation id(String name) {
        return Photon.id(DIR + "/" + name);
    }

    private static File folder() {
        return new File(LDLib2.getAssetsDir(), Photon.MOD_ID + "/fx/" + DIR);
    }

    private static File file(String name) {
        return new File(folder(), name + FX.SUFFIX);
    }

    private static File project(String name) {
        return new File(folder(), name + ".fxproj");
    }

    private static File mountFolder() {
        return new File(Platform.getGamePath().toFile(), DIR);
    }

    private static File mounted(String name) {
        return new File(mountFolder(), "assets/" + MOUNTED + "/fx/" + name + FX.SUFFIX);
    }

    private static File mountedElsewhere() {
        return new File(mountFolder(), "elsewhere/fx/three" + FX.SUFFIX);
    }

    private static void delete(File directory) {
        if (!directory.isDirectory()) return;
        try (var files = Files.walk(directory.toPath())) {
            files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        } catch (IOException e) {
            Photon.LOGGER.warn("Failed to delete {}", directory, e);
        }
    }
}
