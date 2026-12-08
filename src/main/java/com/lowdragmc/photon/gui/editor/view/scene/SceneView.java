package com.lowdragmc.photon.gui.editor.view.scene;

import com.lowdragmc.lowdraglib2.client.scene.SceneRenderContext;
import com.lowdragmc.lowdraglib2.client.scene.WorldSceneRenderer;
import com.lowdragmc.lowdraglib2.client.utils.RenderBufferUtils;
import com.lowdragmc.lowdraglib2.client.utils.RenderUtils;
import com.lowdragmc.lowdraglib2.configurator.EditAction;
import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.SceneEditor;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.utils.TransformGizmo;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.*;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.IGUIContext;
import com.lowdragmc.lowdraglib2.math.ITransform;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.TrackedDummyWorld;
import com.lowdragmc.photon.client.render.PhotonRenderOutput;
import com.lowdragmc.photon.client.FXSceneOptions;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.light.LightObject;
import com.lowdragmc.photon.client.collision.CollisionDebug;
import com.lowdragmc.photon.client.collision.CollisionWorld;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.light.DynamicLightManager;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProjectEffectExecutor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.vfyjxf.taffy.style.FlexDirection;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

public class SceneView extends View implements FXSceneOptions {
    public enum SceneMode {
        PLATFORM("scene_mode.platform"),
        REAL_WORLD("scene_mode.real_world");

        public final String translateKey;

        SceneMode(String translateKey) {
            this.translateKey = translateKey;
        }
    }
    public enum DrawMode {
        DRAW("draw_mode.draw"),
        WIREFRAME("draw_mode.wireframe"),
        BOTH("draw_mode.both");

        public final String translateKey;

        DrawMode(String translateKey) {
            this.translateKey = translateKey;
        }
    }
    /** Opaque near-black backdrop for the scene view (ARGB). */
    /** 0xFF101418 — 26.2 clears take a float colour. */
    private static final Vector4fc SCENE_BACKGROUND = new Vector4f(0x10 / 255f, 0x14 / 255f, 0x18 / 255f, 1f);

    public final FXEditor fxEditor;
    public final ParticleSceneEditor sceneEditor;
    public final TrackedDummyWorld level = new TrackedDummyWorld();
    public final PhotonParticleManager particleManager = new PhotonParticleManager(this);
    public final FXProjectEffectExecutor effect = new FXProjectEffectExecutor(level);
    public final FXObjectInfoView fxObjectInfoView = new FXObjectInfoView(this);
    public final FXObjectAnimationView fxObjectAnimationView = new FXObjectAnimationView(this);
    @Getter @Setter
    private boolean isShapeVisible = true;
    @Getter @Setter
    private boolean isCullBoxVisible = true;
    @Getter
    private SceneMode sceneMode = SceneMode.PLATFORM;
    @Getter
    private DrawMode drawMode = DrawMode.DRAW;
    @Getter @Setter
    private boolean bloomEnabled = true;
    @Getter @Setter
    private boolean effectsEnabled = true;
    @Getter @Setter
    private boolean dynamicLightsEnabled = true;
    /** Debug view: replace the scene with the CustomMask contents (the builtin show_mask effect). */
    @Getter @Setter
    private boolean maskViewEnabled = false;
    @Getter
    private int sceneRange = 6;
    // runtime
    private boolean isSceneLoaded = false;
    /** Coalesced seek target (-1 = none): scrub/edit streams request here, flushed once per frame. */
    private long pendingSimulateTarget = -1;
    /** Snapshot captured when a transform gizmo drag starts, turned into one undo step on release. */
    @Nullable
    private ITransform gizmoDragTarget;
    @Nullable
    private TransformGizmo.Mode gizmoDragMode;
    private final Vector3f gizmoBeforePos = new Vector3f();
    private final Quaternionf gizmoBeforeRot = new Quaternionf();
    private final Vector3f gizmoBeforeScale = new Vector3f(1, 1, 1);

    /** The draw mode is read per frame by {@code PhotonParticleManager.render}, which publishes it
     *  as this scene's {@code PhotonViewSettings} on the collector its particles submit into. */
    public void setDrawMode(DrawMode drawMode) {
        this.drawMode = drawMode;
    }

    public SceneView(FXEditor fxEditor) {
        super("editor.scene", Icons.CAMERA);
        this.getLayout().widthPercent(100.0F);
        this.getLayout().heightPercent(100.0F);
        this.fxEditor = fxEditor;
        level.setParticleManager(particleManager);
        particleManager.setLightLevel(level);

        sceneEditor = new ParticleSceneEditor();
        sceneEditor.layout(layout -> {
            layout.widthPercent(100);
            layout.flex(1);
        });
        sceneEditor.scene
                .createScene(level)
                .setTickWorld(true)
                .useCacheBuffer();
        // Opaque scene backdrop (drawn before the world): with the default transparent clear,
        // "void" pixels carry alpha 0 and PIP-composite over the editor UI, while bloom writes
        // RGB only — glow straddling the void/content boundary composites differently on each
        // side and visibly tears. An opaque backdrop makes alpha 1 everywhere, so translucency,
        // bloom and the PIP blit all resolve against one consistent background.
        var renderer = sceneEditor.scene.<WorldSceneRenderer>getRenderer();
        if (renderer != null) {
            // before the scene's pass opens; the target is the scene's, which Photon's output names while it draws
            renderer.setBeforeWorldRender(r -> {
                var target = PhotonRenderOutput.color();
                if (target != null) {
                    RenderSystem.getDevice().createCommandEncoder()
                            .clearColorTexture(target.texture(), SCENE_BACKGROUND);
                }
            });
        }
        var gizmo = sceneEditor.getTransformGizmo();
        gizmo.setOnDragStart(this::onGizmoDragStart);
        gizmo.setOnDragEnd(this::onGizmoDragEnd);
        this.addChild(sceneEditor);
        this.addChild(fxObjectInfoView);
        this.addChild(fxObjectAnimationView);
    }

    private void onGizmoDragStart() {
        var gizmo = sceneEditor.getTransformGizmo();
        var target = gizmo.getTargetTransform();
        if (target == null) {
            gizmoDragTarget = null;
            gizmoDragMode = null;
            return;
        }
        gizmoDragTarget = target;
        gizmoDragMode = gizmo.getMode();
        gizmoBeforePos.set(target.localPosition());
        gizmoBeforeRot.set(target.localRotation());
        gizmoBeforeScale.set(target.localScale());
    }

    private void onGizmoDragEnd(boolean cancelled) {
        var target = gizmoDragTarget;
        var mode = gizmoDragMode;
        gizmoDragTarget = null;
        gizmoDragMode = null;
        if (cancelled || target == null) {
            return;
        }
        var beforePos = new Vector3f(gizmoBeforePos);
        var beforeRot = new Quaternionf(gizmoBeforeRot);
        var beforeScale = new Vector3f(gizmoBeforeScale);
        var afterPos = new Vector3f(target.localPosition());
        var afterRot = new Quaternionf(target.localRotation());
        var afterScale = new Vector3f(target.localScale());
        if (beforePos.equals(afterPos) && beforeRot.equals(afterRot) && beforeScale.equals(afterScale)) {
            return;
        }
        var nameKey = switch (mode == null ? TransformGizmo.Mode.TRANSLATE : mode) {
            case ROTATE -> "transform.rotation";
            case SCALE -> "transform.scale";
            case TRANSLATE, NONE -> "transform.position";
        };
        Runnable applyAfter = () -> {
            target.localPosition(afterPos);
            target.localRotation(afterRot);
            target.localScale(afterScale);
            fxEditor.instances.changed();
        };
        Runnable applyBefore = () -> {
            target.localPosition(beforePos);
            target.localRotation(beforeRot);
            target.localScale(beforeScale);
            fxEditor.instances.changed();
        };
        fxEditor.historyView.pushHistory(
                Component.translatable(nameKey), EditAction.of(applyAfter, applyBefore), null, false);
        fxEditor.instances.changed();
    }

    public void clearScene() {
        level.clear();
        CollisionWorld.blocksReplaced(level);
        reset();
        fxObjectAnimationView.clear();
        fxObjectInfoView.clear();
        isSceneLoaded = false;
    }

    public void reset() {
        particleManager.clear();
        effect.reset();
    }

    public void play() {
        if (fxEditor.runtime != null) {
            fxEditor.runtime.emit(effect);
            particleManager.play();
        }
    }

    /**
     * Coalesced seek: only the newest target is kept and at most one real {@link #simulateTo} runs
     * per UI frame. Use this for high-frequency callers (playhead drag, edit-preview refresh) —
     * a backward seek replays the whole timeline from 0, so per-mouse-event seeks are ruinous.
     */
    public void requestSimulateTo(long time) {
        pendingSimulateTarget = Math.max(0, time);
    }

    private void flushPendingSimulate() {
        if (pendingSimulateTarget >= 0) {
            var target = pendingSimulateTarget;
            pendingSimulateTarget = -1;
            simulateTo(target);
        }
    }

    // 26.1: drawContents moved into the UIElementRenderer registry; drawBackgroundAdditional runs
    // right before the children draw — same per-frame slot.
    @Override
    protected void drawBackgroundAdditional(@NotNull IGUIContext context) {
        // flush before the children draw so the seek result is visible this frame
        flushPendingSimulate();
        // keep the floating panels pinned to their anchor corner when the scene is resized
        fxObjectInfoView.reflowIfSceneResized();
        fxObjectAnimationView.reflowIfSceneResized();
        super.drawBackgroundAdditional(context);
    }

    @Override
    public void screenTick() {
        flushPendingSimulate(); // fallback for frames where the view isn't drawn
        super.screenTick();
    }

    public void simulateTo(long time) {
        pendingSimulateTarget = -1; // a direct seek supersedes any pending coalesced request
        // a scrub/seek/edit-preview replay (never live play): silence timeline audio so a replayed clip
        // doesn't start (or leave) a long sound playing, and its signals, which a seek while playing would
        // otherwise fire all at once. syncSignalDispatch re-enables both next UI tick if playback is live.
        if (fxEditor.runtime != null) {
            fxEditor.runtime.timelinePlayer.setAudioDispatch(false);
            fxEditor.runtime.timelinePlayer.setSignalDispatch(false);
            // and play sections in time order, so a seek lands where a fresh linear replay would
            fxEditor.runtime.timelinePlayer.setFollowSections(false);
        }
        var curTime = particleManager.getTime();
        if (time > curTime) {
            runSimulationTicks(time - curTime);
            particleManager.setTime(time);
        } else {
            reset();
            if (fxEditor.runtime != null) {
                fxEditor.runtime.emit(effect);
                runSimulationTicks(time);
                particleManager.setTime(time);
            }
        }
    }

    private void runSimulationTicks(long ticks) {
        var iter = Math.min(ticks, 500 * 20);
        try {
            for (long i = 0; i < iter; i++) {
                // fast-seek: intermediate ticks skip pure per-tick visual recomputes (color/rotation/
                // light, size when safe — see TileParticle.updateChanges). The last TWO ticks run full:
                // the final origin snapshot must also be post-full-update, because a paused editor
                // renders with partialTicks = 0 and lerp(0, origin, current) returns the ORIGIN values.
                PhotonParticleManager.setFastSimulation(i < iter - 2);
                particleManager.tickInternal();
            }
        } finally {
            PhotonParticleManager.setFastSimulation(false);
        }
    }

    public void loadScene() {
        level.clear();
        reset();
        isSceneLoaded = false;
        if (sceneMode == SceneMode.PLATFORM) {
            var i = 0;
            for (int x = -sceneRange + 1; x < sceneRange; x++) {
                for (int z = -sceneRange + 1; z < sceneRange; z++) {
                    var blockState = Blocks.CONCRETE.pick(i % 2 == 0 ? DyeColor.GRAY : DyeColor.LIGHT_GRAY).defaultBlockState();
                    level.setBlockAndUpdate(new BlockPos(x, 0, z), blockState);
                    i++;
                }
            }
        } else {
            var player = Minecraft.getInstance().player;
            if (player == null) return;
            var standPos = player.blockPosition();
            for (int x = -sceneRange + 1; x < sceneRange; x++) {
                for (int z = -sceneRange + 1; z < sceneRange; z++) {
                    for (int y = -3; y < 5; y++) {
                        var blockState = player.level().getBlockState(standPos.offset(x, y, z));
                        level.setBlockAndUpdate(new BlockPos(x, y, z), blockState);
                    }
                }
            }
        }
        sceneEditor.scene.setRenderedCore(level.getFilledBlocks().longStream().mapToObj(BlockPos::of).toList());
        DynamicLightManager.blocksReplaced(level);
        CollisionWorld.blocksReplaced(level);
        isSceneLoaded = true;
    }

    public void setSceneMode(SceneMode sceneMode) {
        if (this.sceneMode == sceneMode) return;
        this.sceneMode = sceneMode;
        if (isSceneLoaded) loadScene();
        fxEditor.reloadEffect();
    }

    public void setSceneRange(int sceneRange) {
        if (this.sceneRange == sceneRange) return;
        this.sceneRange = sceneRange;
        if (isSceneLoaded) loadScene();
        fxEditor.reloadEffect();
    }

    public class ParticleSceneEditor extends SceneEditor {

        /** Whether the fly camera is being driven right now (right mouse held). Exposed for the
         *  keymap: the gizmo shortcuts sit on W/A/S/D/Q/E, which the fly controls also poll. */
        public boolean isCameraMoving() {
            return isCameraMoving;
        }


        public SceneView sceneView() {
            return SceneView.this;
        }

        // editor lines go through LDLib2's immediate draw, like its transform gizmo
        @Override
        protected void renderAfterWorld(SceneRenderContext ctx) {
            var partialTicks = ctx.partialTicks();
            if (fxObjectInfoView.getInspected() != null) {
                try (var draw = new RenderUtils.ImmediateDraw(ctx.renderPass())) {
                    fxObjectInfoView.getInspected().drawEditorAfterWorld(this, draw, partialTicks);
                    if (isCullBoxVisible && fxObjectInfoView.getInspected() instanceof FXObject fxObject) {
                        var cullBox = fxObject.getRenderBoundingBox(partialTicks);
                        if (cullBox != AABB.INFINITE) {
                            var buffer = draw.getBuffer(RenderTypes.lines());
                            RenderBufferUtils.drawCubeFrame(new PoseStack(), buffer,
                                    (float) cullBox.minX, (float) cullBox.minY, (float) cullBox.minZ,
                                    (float) cullBox.maxX, (float) cullBox.maxY, (float) cullBox.maxZ,
                                    1, 0.5f, 0.5f, 1, 3);
                        }
                    }
                }
            }
            if (fxObjectAnimationView.isDisplayed() && fxEditor.runtime != null) {
                fxObjectAnimationView.runFrameAnimation(fxEditor.runtime.root.transform(), particleManager.getTime(partialTicks));
            }
            super.renderAfterWorld(ctx);
        }

        @Override
        public void initTopBar() {
            super.initTopBar();
            var sceneRangeScroller = new Scroller.Horizontal();
            sceneRangeScroller.headButton.setDisplay(false);
            sceneRangeScroller.tailButton.setDisplay(false);
            // draw-mode radio group: shaded / wireframe / shaded+wireframe (exactly one active)
            var drawModeGroup = new Toggle.ToggleGroup();
            var drawModeToggles = new UIElement().layout(layout -> {
                layout.heightPercent(100);
                layout.flexDirection(FlexDirection.ROW);
                layout.gapAll(1);
            }).addChildren(
                    drawModeToggle(drawModeGroup, DrawMode.DRAW, PhotonIcons.DRAW_SHADED, "photon.draw_mode.shaded"),
                    drawModeToggle(drawModeGroup, DrawMode.WIREFRAME, PhotonIcons.DRAW_WIREFRAME, "photon.draw_mode.wireframe"),
                    drawModeToggle(drawModeGroup, DrawMode.BOTH, PhotonIcons.DRAW_BOTH, "photon.draw_mode.both")
            );
            var sceneSettings = new UIElement().layout(layout -> {
                layout.heightPercent(100);
                layout.flexDirection(FlexDirection.ROW);
                layout.gapAll(1);
                layout.flex(1);
            }).addChildren(
                    new Selector<SceneMode>()
                            .setCandidates(List.of(SceneMode.values()))
                            .setValue(getSceneMode(), false)
                            .setOnValueChanged(SceneView.this::setSceneMode)
                            .setCandidateUIProvider(candidate -> new Label()
                                    .textStyle(style -> style
                                            .textAlignHorizontal(Horizontal.LEFT)
                                            .textAlignVertical(Vertical.CENTER))
                                    .setText(candidate == null ? "---" : candidate.translateKey))
                            .layout(layout -> {
                                layout.heightPercent(100);
                                layout.flex(1);
                            })
                            .style(style -> style.tooltips("editor.scene_mode"))
                            .addEventListener(UIEvents.TICK, event -> {
                                if (event.currentElement instanceof Selector selector) {
                                    if (selector.getValue() != getSceneMode()) {
                                        selector.setValue(getSceneMode(), false);
                                    }
                                }
                            }),
                    drawModeToggles,
                    sceneRangeScroller.setRange(1, 10).setValue((float) getSceneRange(), false)
                            .setScrollBarSize(10).setOnValueChanged(value -> setSceneRange(Mth.clamp((int) value, 1, 10))).layout(layout -> {
                        layout.heightPercent(100);
                        layout.flex(1);
                    })
            );
            var rightMost = new UIElement().layout(layout -> {
                layout.heightPercent(100);
                layout.flexDirection(FlexDirection.ROW_REVERSE);
                layout.gapAll(1);
            });

            rightMost.addChildren(
                    new SceneToggleBuilder(SceneView.this::isBloomEnabled,
                            SceneView.this::setBloomEnabled)
                            .icon(PhotonIcons.BLOOM)
                            .tooltipKey("photon.is_bloom_visible")
                            .build(),
                    new SceneToggleBuilder(SceneView.this::isEffectsEnabled,
                            SceneView.this::setEffectsEnabled)
                            .icon(PhotonIcons.SHADER_GRAPH)
                            .tooltipKey("photon.is_effects_visible")
                            .build(),
                    new SceneToggleBuilder(SceneView.this::isDynamicLightsEnabled,
                            SceneView.this::setDynamicLightsEnabled)
                            .icon(LightObject.ICON)
                            .tooltipKey("photon.is_dynamic_lights_visible")
                            .build(),
                    new SceneToggleBuilder(SceneView.this::isMaskViewEnabled,
                            SceneView.this::setMaskViewEnabled)
                            .icon(PhotonIcons.FULL_SCREEN_GRAPH)
                            .tooltipKey("photon.is_mask_visible")
                            .build(),
                    new SceneToggleBuilder(SceneView.this::isShapeVisible,
                            SceneView.this::setShapeVisible)
                            .icon(PhotonIcons.SHAPE_OUTLINE)
                            .tooltipKey("photon.is_shape_visible")
                            .build(),
                    new SceneToggleBuilder(SceneView.this::isCullBoxVisible,
                            SceneView.this::setCullBoxVisible)
                            .icon(PhotonIcons.CULL_BOX)
                            .tooltipKey("photon.is_cull_visible")
                            .build(),
                    new SceneToggleBuilder(() -> CollisionDebug.enabled, on -> CollisionDebug.enabled = on)
                            .icon(ColliderObject.ICON)
                            .tooltipKey("photon.is_collision_visible")
                            .build(),
                    new SceneToggleBuilder(fxObjectAnimationView::isDisplayed,
                            fxObjectAnimationView::setDisplay)
                            .icon(new TextTexture("A"))
                            .tooltipKey("photon.is_animation_view_visible")
                            .build(),
                    new SceneToggleBuilder(fxObjectInfoView::isDisplayed,
                            fxObjectInfoView::setDisplay)
                            .icon(new TextTexture("S"))
                            .tooltipKey("photon.is_information_view_visible")
                            .build()
            );

            topBar.addChildren(sceneSettings, rightMost);
        }

        private Toggle drawModeToggle(Toggle.ToggleGroup group, DrawMode mode, IGuiTexture icon, String tooltipKey) {
            var toggle = new SceneToggleBuilder(
                    () -> SceneView.this.getDrawMode() == mode,
                    on -> { if (on) SceneView.this.setDrawMode(mode); })
                    .icon(icon)
                    .tooltipKey(tooltipKey)
                    .build();
            toggle.setToggleGroup(group);
            return toggle;
        }
    }

}
