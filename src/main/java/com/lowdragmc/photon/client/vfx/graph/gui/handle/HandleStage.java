package com.lowdragmc.photon.client.vfx.graph.gui.handle;

import com.lowdragmc.lowdraglib2.client.shader.LDLibRenderTypes;
import com.lowdragmc.lowdraglib2.client.utils.RenderBufferUtils;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.SceneEditor;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.ISceneInteractable;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.ISceneRendering;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.SceneObject;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.utils.TransformGizmo;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.math.ITransform;
import com.lowdragmc.lowdraglib2.math.Ray;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import lombok.Getter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import oshi.util.tuples.Pair;

/** The room the preview plays in, with handles for what is selected in the graph. */
public class HandleStage extends SceneEditor {
    private static final int LINES = 0xB0FFC040, ARROW = 0xD080D0FF, HELD = 0xFFFFFFFF;
    /** How large a handle is, as a share of half the picture's height. */
    private static final float DOT = 0.035f;

    private final Supplier<Matrix4f> object;
    private final List<Dot> dots = new ArrayList<>();
    @Getter
    private Handles handles = Handles.NONE;
    /** What the gizmo is on. */
    @Getter
    @Nullable
    private Handle held;
    private TransformGizmo.Mode mode = TransformGizmo.Mode.TRANSLATE;
    private boolean changed;
    private final Runnable drawn;

    /**
     * @param object where the effect is
     * @param drawn  told once it is drawn, and nothing over it yet
     */
    public HandleStage(Supplier<Matrix4f> object, Runnable drawn) {
        this.object = object;
        this.drawn = drawn;
        addClass("__vfx-preview-stage__");
        topBar.setDisplay(false);
        gizmoBar.layout(layout -> layout.top(16));
        gizmoBar.setDisplay(false);
        addSceneObject(new Lines());
    }

    public void show(Handles handles) {
        if (handles.equals(this.handles) || getTransformGizmo().isDragging()) return;
        var before = held;
        boolean same = handles.node() != null && handles.node() == this.handles.node();
        this.handles = handles;
        dots.forEach(this::removeSceneObject);
        dots.clear();
        for (var handle : handles.all()) dots.add(new Dot(handle));
        dots.forEach(this::addSceneObject);
        hold(handles.all().stream().filter(handle -> same && before != null && handle.port().equals(before.port())).findFirst()
                .orElse(handles.all().isEmpty() ? null : handles.all().getFirst()));
    }

    /** Whether something was dragged since the last time someone asked. */
    public boolean takeChanged() {
        boolean was = changed;
        changed = false;
        return was;
    }

    public void hold(@Nullable Handle handle) {
        held = handle;
        gizmoBar.setDisplay(handle != null);
        if (handle == null) {
            setTransformGizmoTarget((ITransform) null);
            return;
        }
        setTransformGizmoTarget(handle.transform(() -> frame(handle)), () -> changed = true);
        // in the order SceneEditor puts them
        var tools = gizmoBar.getChildren();
        tools.get(1).setDisplay(handle.turn() != null);
        tools.get(2).setDisplay(handle.size() != null);
        tools.get(3).setDisplay(handle.turn() != null || handle.frame().kind() == Handles.Frame.Kind.WITHIN);
        setTransformGizmoMode(can(handle, mode) ? mode : TransformGizmo.Mode.TRANSLATE);
    }

    private static boolean can(Handle handle, TransformGizmo.Mode mode) {
        return switch (mode) {
            case ROTATE -> handle.turn() != null;
            case SCALE -> handle.size() != null;
            default -> true;
        };
    }

    public Matrix4f frame(Handle handle) {
        return handle.frame().matrix(object.get());
    }

    public Vector3f placeOf(Handle handle) {
        return frame(handle).transformPosition(handle.place());
    }

    @Override
    public void setTransformGizmoMode(TransformGizmo.Mode mode) {
        super.setTransformGizmoMode(mode);
        if (held != null) this.mode = mode;
    }

    private float dotSize(Vector3f at) {
        var renderer = scene.getRenderer();
        return renderer == null ? 0 : DOT * renderer.getViewHalfHeight(new Vector3f(renderer.getEyePos()).distance(at));
    }

    /** What is selected, where it is. */
    private final class Lines extends SceneObject implements ISceneRendering {
        @Override
        public void drawInternal(@NotNull PoseStack pose, @NotNull MultiBufferSource buffers, float partialTicks) {
            if (handles.all().isEmpty()) return;
            var first = handles.all().getFirst();
            pose.pushPose();
            pose.mulPose(frame(first).translate(first.place()).rotate(first.turned()));
            RenderBufferUtils.drawEdges(pose, buffers.getBuffer(LDLibRenderTypes.noDepthLines()), handles.lines().getLines(), LINES);
            pose.popPose();
            for (var handle : handles.all()) if (handle.arrow()) arrow(pose, buffers, handle);
        }

        private void arrow(PoseStack pose, MultiBufferSource buffers, Handle handle) {
            var frame = frame(handle);
            var foot = frame.transformPosition(handle.foot());
            var tip = frame.transformPosition(handle.place());
            var way = tip.sub(foot, new Vector3f());
            if (way.lengthSquared() < 1e-10f) return;
            float head = Math.min(way.length() * 0.3f, 3 * dotSize(tip));
            way.normalize();
            var side = way.cross(Math.abs(way.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0), new Vector3f()).normalize();
            var other = way.cross(side, new Vector3f());
            var lines = new ArrayList<Pair<Vector3f, Vector3f>>();
            lines.add(new Pair<>(foot, tip));
            for (var wing : List.of(side, side.negate(new Vector3f()), other, other.negate(new Vector3f()))) {
                lines.add(new Pair<>(tip, tip.fma(-head, way, new Vector3f()).fma(head * 0.4f, wing)));
            }
            RenderBufferUtils.drawEdges(pose, buffers.getBuffer(LDLibRenderTypes.noDepthLines()), lines, ARROW);
        }
    }

    /** Takes the gizmo to a handle that is clicked. */
    private final class Dot extends SceneObject implements ISceneRendering, ISceneInteractable {
        private static final VoxelShape AREA = Shapes.box(-1, -1, -1, 1, 1, 1);
        private final Handle handle;
        @Nullable
        private Vector2f seen;

        private Dot(Handle handle) {
            this.handle = handle;
        }

        private int color() {
            return handle == held ? HELD : (handle.arrow() ? ARROW : LINES) | 0xFF000000;
        }

        @Override
        public void updateFrame(float partialTicks) {
            var at = placeOf(handle);
            transform().position(at);
            transform().scale(new Vector3f(dotSize(at)));
        }

        @Override
        public VoxelShape getCollisionShape() {
            return AREA;
        }

        @Override
        public boolean onMouseClick(@NotNull Ray mouseRay) {
            if (handle == held || !isCollide(mouseRay)) return false;
            hold(handle);
            return true;
        }

        @Override
        public void drawInternal(@NotNull PoseStack pose, @NotNull MultiBufferSource buffers, float partialTicks) {
            if (handle == held && getTransformGizmo().isActive()) return;
            int color = color();
            RenderBufferUtils.shapeCube(pose, buffers.getBuffer(LDLibRenderTypes.positionColorNoDepth()), -0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f,
                    (color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, 1);
        }
    }

    /** Where a handle is on the screen can only be asked for while the room is being drawn. */
    @Override
    protected void renderAfterWorld(MultiBufferSource buffers, float partialTicks) {
        drawn.run();
        super.renderAfterWorld(buffers, partialTicks);
        for (var dot : dots) dot.seen = project(placeOf(dot.handle)).orElse(null);
    }

    @Override
    public void drawBackgroundOverlay(GUIContext context) {
        super.drawBackgroundOverlay(context);
        if (dots.size() < 2 || getTransformGizmo().isDragging()) return;
        for (var dot : dots) {
            var at = dot.seen;
            if (at == null || at.x < scene.getPositionX() || at.x > scene.getPositionX() + scene.getSizeWidth() || at.y < scene.getPositionY()
                    || at.y > scene.getPositionY() + scene.getSizeHeight()) continue;
            context.mc.font.drawInBatch(dot.handle.name(), at.x + 5, at.y - 10, dot.color(), true, context.graphics.pose().last().pose(),
                    context.graphics.bufferSource(), Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
        }
        context.graphics.flush();
    }
}
