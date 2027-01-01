package com.lowdragmc.photon.gui.editor;

import com.lowdragmc.lowdraglib2.client.window.OsWindowManager;
import com.lowdragmc.lowdraglib2.editor.project.IProject;
import com.lowdragmc.lowdraglib2.editor.project.ProjectType;
import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.uitest.HarnessClient;
import com.lowdragmc.photon.Photon;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * Opens {@code .fx} and {@code .fxproj} files from any editor. Asked for in an {@link FXEditor} they load there;
 * asked for in another editor (one that registers {@link FXProject#TYPE} and {@link FXFileType#INSTANCE} on its file
 * menu) they open beside it, as a tab of its window, or in the FX editor's own window, of which there is one. A file
 * that is already open, in whatever window, is brought to the front instead of being opened twice.
 */
@OnlyIn(Dist.CLIENT)
public final class FXDocuments {
    private static final Set<FXEditor> EDITORS = Collections.newSetFromMap(new WeakHashMap<>());
    /** Another screen has taken the place of these, and may give it back. */
    private static final Set<FXEditor> COVERED = Collections.newSetFromMap(new WeakHashMap<>());

    private FXDocuments() {
    }

    /** {@code editor} came into a window, or left it for good: moved or minimized, it stays. */
    static void track(FXEditor editor, boolean inWindow) {
        if (inWindow) {
            EDITORS.add(editor);
            COVERED.remove(editor);
        } else {
            EDITORS.remove(editor);
            if (editor.getCurrentProject() != null) COVERED.add(editor);
        }
    }

    /** No covered editor comes back once the world it was opened in is gone; what plays in them is freed. */
    public static void levelUnloaded() {
        COVERED.forEach(editor -> editor.sceneView.clearScene());
        COVERED.clear();
    }

    /** The type that opens {@code file}, or null for a file the FX editor does not open. */
    @Nullable
    public static ProjectType typeOf(File file) {
        if (file.getName().endsWith(FXProject.TYPE.getSuffix())) return FXProject.TYPE;
        return file.getName().endsWith(FXFileType.INSTANCE.getSuffix()) ? FXFileType.INSTANCE : null;
    }

    /** Opens {@code file} from {@code from}; a file that cannot be loaded is reported there. */
    public static void open(Editor from, File file) {
        reporting(from, file, () -> openLoaded(from, file));
    }

    static void openLoaded(Editor from, File file) throws Exception {
        var showing = showing(file);
        if (showing != null) {
            bringToFront(from, showing);
            return;
        }
        load(from, read(file), file);
    }

    /** Opens an empty project: in {@code from} when it is an FX editor, in a tab beside it otherwise. */
    public static void openNew(Editor from) {
        reporting(from, "a new project", () -> load(from, FXProject.TYPE.newEmptyProject(), null));
    }

    /**
     * Opens {@code file} in the FX editor's own window, beside what is open there already. One open in a tab elsewhere
     * moves: the tab is closed first, asking about edits not saved.
     */
    public static void openInOwnWindow(Editor from, File file) {
        reporting(from, file, () -> {
            var showing = showing(file);
            if (showing != null && !isOwn(showing.getWindow())) {
                // where its question can be seen
                bringToFront(from, showing);
                showing.exit(() -> openInOwnWindow(from, file));
                return;
            }
            var project = showing == null ? read(file) : null;
            var window = ownWindow();
            if (showing != null) {
                bringToFront(from, showing);
            } else if (window == null) {
                load(from, project, file);
            } else {
                editorIn(window).loadProject(project, file);
                window.getOsWindow().window().focus();
            }
        });
    }

    /** The "open in its own window" entry of a file's menu; left out where no window can be opened. */
    static void appendOwnWindowEntry(Editor from, File file, TreeBuilder.Menu menu) {
        if (!OsWindowManager.isAvailable()) return;
        menu.leaf(Icons.FLOAT, "photon.open_in_window", () -> openInOwnWindow(from, file));
    }

    /** Shows the FX editor in the game window as it was left, or goes to its own window when it is there. */
    public static void show() {
        var open = EditorWindow.osWindowOf(FXEditor.WINDOW_ID);
        if (open != null && open.isOpen()) {
            open.window().focus();
            return;
        }
        var window = EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new);
        window.setId("fx_editor");
        makeRoomWhenDocked(window);
        window.hostAsScreen();
    }

    /** Shows {@code project} in {@code from} when it is an FX editor, in a tab beside it otherwise. */
    static void load(Editor from, IProject project, @Nullable File file) {
        if (from instanceof FXEditor) {
            from.loadProject(project, file);
            return;
        }
        var window = from.getWindow();
        if (window == null) {
            throw new IllegalStateException("The editor is in no window an FX editor could be opened in");
        }
        editorIn(window).loadProject(project, file);
    }

    @Nullable
    static FXEditor showing(File file) {
        for (var editor : EDITORS) {
            if (editor.getWindow() != null && isSame(editor.getCurrentProjectFile(), file)) return editor;
        }
        return null;
    }

    /** {@code file} was written by {@code by}: another editor that has it open shows what it holds now. */
    static void showWritten(Editor by, File file) throws Exception {
        var showing = showing(file);
        if (showing == null || showing == by) return;
        var project = read(file);
        showing.closeCurrentProject(false, null);
        showing.loadProject(project, file);
    }

    private static void bringToFront(Editor from, FXEditor editor) {
        var window = editor.getWindow();
        window.showEditor(editor);
        if (window.isInOsWindow()) {
            window.getOsWindow().window().focus();
        } else if (window != onGameScreen()) {
            restore(window);
        } else if (window != from.getWindow() && HarnessClient.mayTakeFocus()) {
            GLFW.glfwFocusWindow(Minecraft.getInstance().getWindow().getWindow());
        }
    }

    private static void restore(EditorWindow minimized) {
        var window = EditorWindow.open(minimized.windowID, () -> {
            throw new IllegalStateException("%s is not minimized".formatted(minimized.windowID));
        });
        if (window.prefersOsWindow() && window.popOutToOsWindow()) return;
        minimizeOnGameScreen();
        window.hostAsScreen();
    }

    /** A new tab, or one left empty. */
    private static Editor editorIn(EditorWindow window) {
        for (var editor : List.copyOf(window.getEditors().keySet())) {
            if (editor instanceof FXEditor && editor.getCurrentProject() == null) {
                window.showEditor(editor);
                return editor;
            }
        }
        return window.createNewEditor(FXDocuments::newEditor);
    }

    /** An editor for a tab: see {@link #keepingGuiScale}. */
    static Editor newEditor() {
        return keepingGuiScale(FXEditor::new);
    }

    /** The FX editor's own window, out of the game window; null when no window can be opened. */
    @Nullable
    private static EditorWindow ownWindow() {
        var open = EditorWindow.osWindowOf(FXEditor.WINDOW_ID);
        if (open != null && open.isOpen()) return open.getEditorWindow();
        var shown = onGameScreen();
        if (isOwn(shown)) {
            makeRoomWhenDocked(shown);
            return shown.popOutToOsWindow() ? shown : null;
        }
        return keepingGuiScale(() -> {
            // one the author minimized comes back with what it had open
            var window = EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new);
            makeRoomWhenDocked(window);
            if (window.popOutToOsWindow()) return window;
            window.minimizeWindow();
            return null;
        });
    }

    private static boolean isOwn(@Nullable EditorWindow window) {
        return window != null && FXEditor.WINDOW_ID.equals(window.windowID);
    }

    private static IProject read(File file) throws Exception {
        var type = typeOf(file);
        if (type == null) throw new IllegalArgumentException("%s is neither an .fx nor an .fxproj".formatted(file));
        return type.loadProjectFromFile(file);
    }

    static boolean isSame(@Nullable File one, File other) {
        return one != null && one.toPath().toAbsolutePath().normalize().equals(other.toPath().toAbsolutePath().normalize());
    }

    /**
     * Docking {@code window} takes the game window over, and an editor whose screen is replaced is torn down with
     * what it had not saved: from now on that one is minimized first.
     */
    public static void makeRoomWhenDocked(EditorWindow window) {
        window.setGameWindowReopener(() -> {
            minimizeOnGameScreen();
            // LDLib2 goes on to show it as a plain screen
            return false;
        });
    }

    private static void minimizeOnGameScreen() {
        var shown = onGameScreen();
        if (shown != null) shown.minimizeWindow();
    }

    @Nullable
    private static EditorWindow onGameScreen() {
        return Minecraft.getInstance().screen instanceof ModularUIScreen screen ? windowIn(screen.modularUI.ui.rootElement) : null;
    }

    @Nullable
    private static EditorWindow windowIn(UIElement element) {
        if (element instanceof EditorWindow window) return window;
        for (var child : element.getChildren()) {
            var found = windowIn(child);
            if (found != null) return found;
        }
        return null;
    }

    /**
     * An editor being made or brought back sets the game to the scale its author picked for it; one that ends up in a
     * window of its own, or in a tab of another editor, is not what the game window's scale is for.
     */
    private static <T> T keepingGuiScale(Supplier<T> opening) {
        var minecraft = Minecraft.getInstance();
        int scale = minecraft.options.guiScale().get();
        try {
            return opening.get();
        } finally {
            if (minecraft.options.guiScale().get() != scale) {
                minecraft.options.guiScale().set(scale);
                minecraft.resizeDisplay();
            }
        }
    }

    @FunctionalInterface
    private interface Opening {
        void run() throws Exception;
    }

    private static void reporting(Editor from, Object opened, Opening opening) {
        try {
            opening.run();
        } catch (Exception e) {
            Photon.LOGGER.error("Failed to open {}", opened, e);
            Dialog.showNotification("editor.error", "editor.loading_failed", null).show(from);
        }
    }
}
