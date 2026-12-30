package com.lowdragmc.photon.client.vfx.graph.gui.handle;

import com.lowdragmc.lowdraglib2.nodegraphtookit.model.constant.Constant;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ConstantNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.VariableNodeModel;
import com.lowdragmc.photon.client.vfx.box.VFXBox;
import com.lowdragmc.photon.client.vfx.graph.BoxTurns;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.shape.ShapeLines;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * What of a module, node or emitter can be taken hold of. It goes by the names of its ports, so a module gets handles by
 * calling them what the others do: a {@code center} with {@code angles} and {@code size} or {@code radius}, a
 * {@code target}, an {@code axis} and so on. What is wired to anything that is not a plain value has none.
 */
public record Handles(@Nullable NodeModel node, List<Handle> all) {
    public static final Handles NONE = new Handles(null, List.of());

    private static final List<String> PLACES = List.of(ShapePorts.CENTER, "place", "position", "target", "from", "to", "control");
    /** What of the arrows is as long as it is strong, and what points somewhere only. */
    private static final Set<String> STRENGTHS = Set.of("velocity", "force", "wind", "leaving", "arriving");
    private static final Set<String> DIRECTIONS = Set.of("axis", "direction", "forward", "up");
    private static final Map<String, String> FEET = Map.of("leaving", "from", "arriving", "to");

    /**
     * What takes the values of a node to the object that plays the effect, or to the world.
     *
     * @param place the emitter's own, or the middle of a shape
     */
    public record Frame(Kind kind, @Nullable Frame around, @Nullable Constant place, @Nullable Constant turn) {
        enum Kind {
            WORLD, OBJECT,
            /** The object's place, but none of its turning. */
            OBJECT_UPRIGHT,
            WITHIN
        }

        private static final Frame WORLD = new Frame(Kind.WORLD, null, null, null), OBJECT = new Frame(Kind.OBJECT, null, null, null),
                OBJECT_UPRIGHT = new Frame(Kind.OBJECT_UPRIGHT, null, null, null);

        private Frame within(@Nullable Constant place, @Nullable Constant turn) {
            return place == null && turn == null ? this : new Frame(Kind.WITHIN, this, place, turn);
        }

        public Matrix4f matrix(Matrix4f object) {
            return switch (kind) {
                case WORLD -> new Matrix4f();
                case OBJECT -> new Matrix4f(object);
                case OBJECT_UPRIGHT -> new Matrix4f().translation(object.getTranslation(new Vector3f())).rotate(VFXBox.turned(object, true).get(new Quaternionf()));
                case WITHIN -> {
                    var matrix = around.matrix(object);
                    if (place != null) matrix.translate(Handle.vector(place));
                    if (turn != null) matrix.rotate(Handle.rotation(Handle.vector(turn)));
                    yield matrix;
                }
            };
        }
    }

    /** @param initialize of the emitter the node is in, if it is in one */
    public static Handles of(NodeModel node, @Nullable NodeModel initialize) {
        var handles = new ArrayList<Handle>();
        if (node == initialize) {
            var place = value(node, InitializeContext.PLACE);
            if (place == null) return NONE;
            return new Handles(node, List.of(new Handle(InitializeContext.PLACE, name(node, InitializeContext.PLACE), Frame.OBJECT, place, false, null, false,
                    value(node, InitializeContext.TURN), null)));
        }
        if (node.getInputsById().containsKey(SmokeOutputContext.BOX_CENTER)) {
            boolean upright = initialize != null && space(initialize) == VFXSpace.WORLD && BoxTurns.UPRIGHT.equals(VFXContext.optionOf(node, BoxTurns.OPTION, String.class, ""));
            var center = value(node, SmokeOutputContext.BOX_CENTER);
            if (center == null) return NONE;
            return new Handles(node, List.of(new Handle(SmokeOutputContext.BOX_CENTER, name(node, SmokeOutputContext.BOX_CENTER),
                    upright ? Frame.OBJECT_UPRIGHT : Frame.OBJECT, center, false, null, false, null, value(node, SmokeOutputContext.BOX_SIZE))));
        }
        var frame = space(node) == VFXSpace.WORLD ? Frame.WORLD : initialize == null ? Frame.OBJECT
                : Frame.OBJECT.within(value(initialize, InitializeContext.PLACE), value(initialize, InitializeContext.TURN));
        var center = value(node, ShapePorts.CENTER);
        var angles = value(node, ShapePorts.ANGLES);
        boolean shaped = isShaped(node);
        for (var port : PLACES) {
            var place = value(node, port);
            if (place == null || !(place.getValue() instanceof Vector3f)) continue;
            boolean middle = port.equals(ShapePorts.CENTER);
            // the ends of a line are where the line is
            boolean within = shaped && !middle;
            handles.add(new Handle(port, name(node, port), within ? frame.within(center, angles) : frame, place, false, null, false,
                    middle ? angles : null, middle ? size(node) : null));
        }
        for (var port : node.getInputsById().keySet()) {
            boolean unit = DIRECTIONS.contains(port);
            var way = unit || STRENGTHS.contains(port) ? value(node, port) : null;
            if (way == null || !(way.getValue() instanceof Vector3f)) continue;
            var foot = FEET.containsKey(port) ? value(node, FEET.get(port)) : handles.isEmpty() ? null : handles.getFirst().value();
            handles.add(new Handle(port, name(node, port), frame, way, true, foot, unit, null, null));
        }
        return handles.isEmpty() ? NONE : new Handles(node, List.copyOf(handles));
    }

    /** What it is like where it is, in the frame of the first handle; empty while a part of that is not known. */
    public ShapeLines lines() {
        var lines = new ShapeLines(port -> {
            var value = node == null ? null : value(node, port);
            return value == null ? null : value.getValue();
        });
        if (node == null || all.isEmpty()) return lines;
        if (isShaped(node)) {
            var shape = ShapePorts.of(node);
            if (shape.parameters().stream().allMatch(parameter -> value(node, parameter.port()) != null)) shape.outline(lines);
            return lines;
        }
        var size = all.getFirst().size();
        if (size == null) return lines;
        return size.getValue() instanceof Number number ? lines.ball(number.floatValue(), 360) : lines.box(all.getFirst().transform(Matrix4f::new).localScale());
    }

    private static boolean isShaped(NodeModel node) {
        return node.getNodeOptionById(ShapePorts.OPTION) != null && node.getInputsById().containsKey(ShapePorts.CENTER);
    }

    @Nullable
    private static Constant size(NodeModel node) {
        var size = value(node, "size");
        return size != null ? size : value(node, "radius");
    }

    private static VFXSpace space(AbstractNodeModel node) {
        return VFXSpace.of(VFXContext.optionOf(node, VFXBlock.SPACE, String.class, VFXSpace.LOCAL.id()));
    }

    /** What someone chose for a port or an option, or the constant or parameter that is wired to it. Null for anything else. */
    @Nullable
    public static Constant value(NodeModel node, String id) {
        var option = option(node, id);
        if (option != null) return node.getInputConstantsById().get(option.getUniqueName());
        var port = node.getInputsById().get(id);
        if (port == null) return null;
        if (!port.isConnected()) return port.isConfiguratorEnabled() ? port.getEmbeddedValue() : null;
        return port.getFirstConnectedPort() instanceof PortModel from ? switch (from.getNodeModel()) {
            case VariableNodeModel variable -> variable.getVariableDeclarationModel() == null ? null : variable.getVariableDeclarationModel().getInitializationModel();
            case ConstantNodeModel constant -> constant.getConstant();
            case null, default -> null;
        } : null;
    }

    @Nullable
    private static PortModel option(NodeModel node, String id) {
        return node.getNodeOptions().stream().filter(option -> option.id.equals(id)).map(option -> option.portModel).findFirst().orElse(null);
    }

    private static Component name(NodeModel node, String id) {
        var option = option(node, id);
        var port = option != null ? option : node.getInputsById().get(id);
        return port == null ? Component.literal(id) : port.getDisplayName();
    }
}
