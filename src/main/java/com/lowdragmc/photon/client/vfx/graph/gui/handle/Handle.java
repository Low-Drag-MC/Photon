package com.lowdragmc.photon.client.vfx.graph.gui.handle;

import com.lowdragmc.lowdraglib2.math.ITransform;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.constant.Constant;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

/**
 * A place or a direction someone chose in a graph, for taking hold of in the preview. A direction is an arrow whose tip
 * is dragged.
 *
 * @param port  of the node, or its option
 * @param base  where the arrow begins, the middle when null; no arrow has none
 * @param unit  whether only the direction counts, not how long it is
 * @param turn  degrees, null when it cannot be turned
 * @param size  how large it is along each side, or a radius; null for a point
 */
public record Handle(String port, Component name, Handles.Frame frame, Constant value, boolean arrow, @Nullable Constant base, boolean unit,
                     @Nullable Constant turn, @Nullable Constant size) {

    /** In its frame. */
    public Vector3f place() {
        var value = vector(this.value);
        if (!arrow) return value;
        if (unit && value.lengthSquared() > 1e-12f) value.normalize();
        return value.add(foot());
    }

    public Vector3f foot() {
        return base == null ? new Vector3f() : vector(base);
    }

    private void place(Vector3f place) {
        if (arrow) {
            place = place.sub(foot(), new Vector3f());
            if (unit) {
                if (place.lengthSquared() < 1e-8f) return;
                place.normalize();
            }
        }
        value.setValue(rounded(place, 1000));
    }

    public Quaternionf turned() {
        return turn == null ? new Quaternionf() : rotation(vector(turn));
    }

    private void turned(Quaternionf rotation) {
        if (turn == null) return;
        var angles = rotation.normalize(new Quaternionf()).getEulerAnglesYXZ(new Vector3f()).mul(Mth.RAD_TO_DEG);
        turn.setValue(rounded(angles, 100));
    }

    /** As {@code pv_euler} of the shaders has it. */
    static Quaternionf rotation(Vector3f degrees) {
        return new Quaternionf().rotationYXZ(degrees.y * Mth.DEG_TO_RAD, degrees.x * Mth.DEG_TO_RAD, degrees.z * Mth.DEG_TO_RAD);
    }

    private Vector3f large() {
        if (size == null) return new Vector3f(1);
        if (size.getValue() instanceof Number number) return new Vector3f(number.floatValue());
        return size.getValue() instanceof Vector2f flat ? new Vector3f(flat.x, 1, flat.y) : vector(size);
    }

    private void large(Vector3f size) {
        if (this.size == null) return;
        var before = large();
        var after = rounded(size.max(new Vector3f(), new Vector3f()), 1000);
        if (this.size.getValue() instanceof Number) {
            // whichever of its sides was dragged
            int side = after.sub(before, new Vector3f()).maxComponent();
            VFXGraph.setNumber(this.size, after.get(side));
        } else if (this.size.getValue() instanceof Vector2f) {
            this.size.setValue(new Vector2f(after.x, after.z));
        } else {
            this.size.setValue(after);
        }
    }

    static Vector3f vector(Constant constant) {
        return constant.getValue() instanceof Vector3f vector ? new Vector3f(vector) : new Vector3f();
    }

    /** What is dragged with the mouse is not to have more digits than anyone would type. */
    private static Vector3f rounded(Vector3f value, float parts) {
        return new Vector3f(Math.round(value.x * parts) / parts, Math.round(value.y * parts) / parts, Math.round(value.z * parts) / parts);
    }

    /** For the gizmo. @param frame what takes it to where it is seen */
    ITransform transform(Supplier<Matrix4f> frame) {
        return new ITransform() {
            private Quaternionf around() {
                return frame.get().getNormalizedRotation(new Quaternionf());
            }

            @Override
            public Vector3f localPosition() {
                return place();
            }

            @Override
            public Quaternionf localRotation() {
                return turned();
            }

            @Override
            public Vector3f localScale() {
                return large();
            }

            @Override
            public void localPosition(Vector3f position) {
                place(position);
            }

            @Override
            public void localRotation(Quaternionf rotation) {
                turned(rotation);
            }

            @Override
            public void localScale(Vector3f scale) {
                large(scale);
            }

            @Override
            public Vector3f position() {
                return frame.get().transformPosition(place());
            }

            @Override
            public Quaternionf rotation() {
                return around().mul(turned());
            }

            @Override
            public void position(Vector3f position) {
                place(frame.get().invert().transformPosition(position, new Vector3f()));
            }

            @Override
            public void rotation(Quaternionf rotation) {
                turned(around().invert().mul(rotation));
            }
        };
    }
}
