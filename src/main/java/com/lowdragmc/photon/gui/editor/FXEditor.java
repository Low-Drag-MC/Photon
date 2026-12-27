package com.lowdragmc.photon.gui.editor;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.editor.project.IProject;
import com.lowdragmc.lowdraglib2.editor.keymap.EditorAction;
import com.lowdragmc.lowdraglib2.editor.keymap.KeyChord;
import com.lowdragmc.lowdraglib2.editor.keymap.KeyContext;
import com.lowdragmc.lowdraglib2.editor.keymap.KeymapCategories;
import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.editor.ui.EditorLayoutStore;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.utils.TransformGizmo;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.utils.AssetFiles;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.gui.editor.view.FXHierarchyView;
import com.lowdragmc.photon.gui.editor.view.FXTimelineView;
import com.lowdragmc.photon.gui.editor.view.scene.SceneView;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import javax.annotation.ParametersAreNonnullByDefault;
import java.io.File;

@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public class FXEditor extends Editor {
    public final static ResourceLocation WINDOW_ID = LDLib2.id("fx_editor");

    public final static SpriteTexture ICON = SpriteTexture.of("photon:textures/icon.png");
    public final FXHierarchyView hierarchyView = new FXHierarchyView(this);
    public final SceneView sceneView = new SceneView(this);
    public final FXTimelineView timelineView = new FXTimelineView(this);
    public final FXInstanceEditing instances = new FXInstanceEditing(this);

    // runtime
    @Nullable
    public FXRuntime runtime;

    public FXEditor() {
        this.icon.style(style -> style.backgroundTexture(ICON));
        this.leftWindow.getLeftTop().addView(hierarchyView);
        this.centerWindow.getLeftTop().addView(sceneView);
        this.bottomWindow.getLeftTop().addView(timelineView);
        InspectorLayout.install(inspectorView);
        // focusable, or clicks in the scene focus the panel around it and its chords never reach this listener
        sceneView.setFocusable(true);
        sceneView.addEventListener(UIEvents.EXECUTE_COMMAND, hierarchyView::handleCommand);
        // follow sources that were exported again or whose pack was rewritten
        addEventListener(UIEvents.TICK, e -> instances.tick());
    }

    @Override
    protected void initMenus() {
        super.initMenus();
        fileMenu.addProjectProvider(FXProject.TYPE);
        fileMenu.addProjectProvider(FXFileType.INSTANCE);
        fileMenu.registerNewMenuCreator((tab, menu) -> menu.remove(FXFileType.INSTANCE.name));
        // the editor's, not the project's: converting and managing packs need no project open
        fileMenu.registerMenuCreator((tab, menu) -> FXFileActions.appendTo(this, menu));
    }

    @Override
    protected Editor createNewEditorInstance() {
        return FXDocuments.newEditor();
    }

    public void reloadEffect() {
        if (runtime != null) {
            sceneView.reset();
            sceneView.play();
        }
    }

    @Override
    protected void loadNewProject(IProject project, @Nullable File projectFile) {
        if (project instanceof FXProject fxProject) {
            if (project.getProjectType() == FXFileType.INSTANCE) startFromProjectLayout();
            super.loadNewProject(project, projectFile);
            fxProject.setEditor(this);
            showProject(fxProject);
            if (fxProject.getUnreadable() > 0) {
                FXFileActions.notify(this, "photon.fx_file", Component.translatable("photon.fx_file.unreadable", fxProject.getUnreadable()));
            }
        }
    }

    @Override
    protected void onAdded() {
        super.onAdded();
        FXDocuments.track(this, true);
    }

    @Override
    protected void onRemoved() {
        super.onRemoved();
        FXDocuments.track(this, false);
    }

    /** The first {@code .fx} opens arranged the way projects are; from then on each keeps its own layout. */
    private static void startFromProjectLayout() {
        var project = FXProject.TYPE.getName();
        var fxFile = FXFileType.INSTANCE.getName();
        if (EditorLayoutStore.load(fxFile).isPresent()) return;
        EditorLayoutStore.load(project).ifPresent(layout -> EditorLayoutStore.save(fxFile, layout,
                EditorLayoutStore.loadFloating(project), EditorLayoutStore.loadFloatingBounds(project),
                EditorLayoutStore.loadFloatingScales(project)));
    }

    @Nullable
    private FXProject openFx() {
        return getCurrentProject() instanceof FXProject project && project.getProjectType() == FXFileType.INSTANCE ? project : null;
    }

    /** The open {@code .fx} when only a mod or a resource pack holds it: it cannot be saved where it is. */
    @Nullable
    private FXProject readOnlyFx() {
        var file = getCurrentProjectFile();
        return file != null && openFx() instanceof FXProject project && AssetFiles.isReadOnly(file) ? project : null;
    }

    @Override
    public Component getTitle() {
        return readOnlyFx() == null ? super.getTitle() : Component.translatable("photon.fx_file.read_only", super.getTitle());
    }

    @Override
    public void saveProject(@Nullable Runnable onFinish, boolean showNotification) {
        var readOnly = readOnlyFx();
        if (readOnly != null) {
            FXFileActions.saveAsProject(this, readOnly, onFinish);
        } else {
            super.saveProject(onFinish, showNotification);
        }
    }

    @Override
    public void saveAsProject(@Nullable Runnable onFinish) {
        if (readOnlyFx() != null) {
            saveAsProject(FXFileActions.copyOf(getCurrentProjectFile()), onFinish);
        } else {
            super.saveAsProject(onFinish);
        }
    }

    @Override
    protected boolean writeProject(File file) {
        var fx = openFx();
        var id = fx == null ? null : FXInstanceEditing.idOf(file);
        if (id != null && FXFileActions.refuseCycle(this, fx, id)) return false;
        var showing = FXDocuments.showing(file);
        var replaced = showing == this ? null : showing;
        if (replaced != null && replaced.isCurrentProjectDirty()) {
            FXFileActions.notify(this, "ldlib.gui.editor.menu.save_failed", Component.translatable("photon.save_as.open_edited", file.getName()));
            return false;
        }
        if (!super.writeProject(file)) return false;
        // left open in both tabs, each save would undo the other's
        if (replaced != null) replaced.closeCurrentProject(false, null);
        return true;
    }

    private void showProject(FXProject fxProject) {
        this.runtime = fxProject.getFx().createInternalRuntime();
        this.runtime.root.updatePos(new Vector3f(0.5f, 2, 0.5f));
        hierarchyView.loadFXRuntime(runtime);
        timelineView.rebuild();
        sceneView.loadScene();
        instances.changed();
        reloadEffect();
    }

    /**
     * The project read itself again from a snapshot (an undo back to when it opened) and now holds other
     * objects: show those. What the history did after that point acted on the old ones, so it cannot be redone.
     */
    void showReloadedProject() {
        if (!(getCurrentProject() instanceof FXProject fxProject)) return;
        inspectorView.clear();
        sceneView.sceneEditor.setTransformGizmoTarget(null);
        showProject(fxProject);
        historyView.clearRedo();
    }

    @Override
    protected void closeCurrentProject() {
        if (getCurrentProject() instanceof FXProject fxProject) {
            fxProject.setEditor(null);
        }
        super.closeCurrentProject();
        instances.changed();
        hierarchyView.clearFXRuntime();
        timelineView.clear();
        sceneView.clearScene();
        runtime = null;
    }

    /**
     * The FX editor's shortcuts: the gizmo tools on Unity's Q/W/E/R with X toggling space, and the
     * transport on Space with comma/period stepping frames.
     *
     * <p>Being bare keys is what makes the {@code when} clauses load-bearing — not while typing (a
     * bare W must not retype itself into a name field) and, for the gizmo, not while flying, since
     * the scene's fly controls poll those very keys while the right button is held.</p>
     */
    @Override
    protected void initKeymap() {
        super.initKeymap();
        var notTyping = KeyContext.notTyping();
        var gizmoUsable = notTyping.and(KeyContext.of(
                context -> !sceneView.sceneEditor.isCameraMoving(), KeyContext.SPECIFICITY_STATE));

        keymap.registerAll(
                EditorAction.builder(PhotonEditorActions.EXPORT_FX)
                        .category(KeymapCategories.FILE)
                        .defaultChord(KeyChord.ctrl(GLFW.GLFW_KEY_E))
                        .when(KeyContext.withProject())
                        .onAction(context -> FXFileActions.exportFxAgain(this))
                        .build(),
                gizmoAction(PhotonEditorActions.GIZMO_NONE, TransformGizmo.Mode.NONE, GLFW.GLFW_KEY_Q, gizmoUsable),
                gizmoAction(PhotonEditorActions.GIZMO_TRANSLATE, TransformGizmo.Mode.TRANSLATE, GLFW.GLFW_KEY_W, gizmoUsable),
                gizmoAction(PhotonEditorActions.GIZMO_ROTATE, TransformGizmo.Mode.ROTATE, GLFW.GLFW_KEY_E, gizmoUsable),
                gizmoAction(PhotonEditorActions.GIZMO_SCALE, TransformGizmo.Mode.SCALE, GLFW.GLFW_KEY_R, gizmoUsable),
                EditorAction.builder(PhotonEditorActions.GIZMO_SPACE)
                        .category(PhotonEditorActions.CATEGORY_SCENE)
                        .defaultChord(KeyChord.key(GLFW.GLFW_KEY_X))
                        .when(gizmoUsable)
                        .onAction(context -> {
                            var gizmo = sceneView.sceneEditor.getTransformGizmo();
                            gizmo.setSpace(gizmo.getSpace() == TransformGizmo.Space.LOCAL
                                    ? TransformGizmo.Space.GLOBAL : TransformGizmo.Space.LOCAL);
                            return true;
                        })
                        .build(),
                EditorAction.builder(PhotonEditorActions.CYCLE_DRAW_MODE)
                        .category(PhotonEditorActions.CATEGORY_SCENE)
                        .defaultChord(KeyChord.key(GLFW.GLFW_KEY_Z))
                        .when(notTyping)
                        .onAction(context -> {
                            var modes = SceneView.DrawMode.values();
                            sceneView.setDrawMode(modes[(sceneView.getDrawMode().ordinal() + 1) % modes.length]);
                            return true;
                        })
                        .build(),
                EditorAction.builder(PhotonEditorActions.TOGGLE_BLOOM)
                        .category(PhotonEditorActions.CATEGORY_SCENE)
                        .defaultChord(KeyChord.key(GLFW.GLFW_KEY_B))
                        .when(notTyping)
                        .onAction(context -> {
                            sceneView.setBloomEnabled(!sceneView.isBloomEnabled());
                            return true;
                        })
                        .build(),

                EditorAction.builder(PhotonEditorActions.PLAY_PAUSE)
                        .category(PhotonEditorActions.CATEGORY_PLAYBACK)
                        .defaultChord(KeyChord.key(GLFW.GLFW_KEY_SPACE))
                        .when(notTyping)
                        .onAction(context -> withProject(timelineView::togglePlay))
                        .build(),
                EditorAction.builder(PhotonEditorActions.STOP)
                        .category(PhotonEditorActions.CATEGORY_PLAYBACK)
                        .defaultChord(KeyChord.shift(GLFW.GLFW_KEY_SPACE))
                        .when(notTyping)
                        .onAction(context -> withProject(timelineView::stop))
                        .build(),
                EditorAction.builder(PhotonEditorActions.STEP_BACK)
                        .category(PhotonEditorActions.CATEGORY_PLAYBACK)
                        .defaultChord(KeyChord.key(GLFW.GLFW_KEY_COMMA))
                        .when(notTyping)
                        .onAction(context -> withProject(() -> timelineView.stepFrames(-1)))
                        .build(),
                EditorAction.builder(PhotonEditorActions.STEP_FORWARD)
                        .category(PhotonEditorActions.CATEGORY_PLAYBACK)
                        .defaultChord(KeyChord.key(GLFW.GLFW_KEY_PERIOD))
                        .when(notTyping)
                        .onAction(context -> withProject(() -> timelineView.stepFrames(1)))
                        .build(),
                EditorAction.builder(PhotonEditorActions.RELOAD_EFFECT)
                        .category(PhotonEditorActions.CATEGORY_PLAYBACK)
                        .defaultChord(KeyChord.ctrl(GLFW.GLFW_KEY_R))
                        .when(KeyContext.withProject())
                        .onAction(context -> withProject(this::reloadEffect))
                        .build()
        );
    }

    /** Switching to the mode it already has still counts as handled — letting the chord fall
     *  through would hand W to something else mid-edit. */
    private EditorAction gizmoAction(ResourceLocation id, TransformGizmo.Mode mode, int key, KeyContext when) {
        return EditorAction.builder(id)
                .category(PhotonEditorActions.CATEGORY_SCENE)
                .defaultChord(KeyChord.key(key))
                .when(when)
                .onAction(context -> {
                    sceneView.sceneEditor.getTransformGizmo().setMode(mode);
                    return true;
                })
                .build();
    }

    /** Runs {@code action} only if there is something to act on, reporting whether it ran. */
    private boolean withProject(Runnable action) {
        if (runtime == null) {
            return false;
        }
        action.run();
        return true;
    }
}
