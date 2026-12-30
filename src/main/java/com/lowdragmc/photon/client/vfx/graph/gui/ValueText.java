package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.GradientValue;
import com.lowdragmc.kilagraph.rendertype.compiler.IShaderNodeDescription;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ICustomNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.SubgraphNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.VariableNodeModel;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.points.PointsValue;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.Per;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.AbstractForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import com.lowdragmc.photon.client.vfx.graph.group.GroupInputNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** What a module is set to, in a few words. */
final class ValueText {
    static final int VALUE = 0xFF9A9FA8;
    static final int COMPUTED = 0xFFB88AEC;
    /** Options that say how rather than what. */
    private static final Set<String> SECONDARY = Set.of(VFXBlock.SPACE, Composition.OPTION, SetAttributeBlock.RANDOM,
            AbstractForceBlock.FLOW, Sampling.OPTION, Per.OPTION);

    private static final Set<String> PLACES = Set.of("center", "axis", "target", "position", "up", "uv", "radius", "falloff");

    private ValueText() {
    }

    record Summary(Component text, boolean computed) {
        static final Summary NONE = new Summary(Component.empty(), false);

        int color() {
            return computed ? COMPUTED : VALUE;
        }
    }

    static Summary of(NodeModel node) {
        var values = new ArrayList<PortModel>();
        for (var port : node.getInputsByDisplayOrder()) {
            if (port.getUniqueName().equals(VFXBlock.ONLY_WHEN)) continue;
            var source = VFXOutline.sourceOf(port);
            if (source != null) return new Summary(source(source), true);
            if (port.getEmbeddedValue() != null && port.isConfiguratorEnabled()) values.add(port);
        }
        for (var port : values) {
            if (port.getEmbeddedValue().getValue() instanceof GradientValue gradient) return new Summary(of(gradient), false);
        }
        var from = node.getInputsById().get("from");
        var to = node.getInputsById().get("to");
        if (from != null && to != null) return new Summary(Component.translatable("photon.vfx.editor.over", value(from), value(to)), false);
        var choice = choice(node);
        var range = range(values);
        if (range != null) return new Summary(choice == null ? range : choice.append(" ").append(range), false);
        if (choice != null) return new Summary(values.size() == 1 ? choice.append(" ").append(value(values.getFirst())) : choice, false);
        return new Summary(telling(values), false);
    }

    @Nullable
    private static Component range(List<PortModel> values) {
        if (values.size() < 2) return null;
        PortModel least = values.get(0), most = values.get(1);
        boolean between = least.getUniqueName().equals("min") && most.getUniqueName().equals("max");
        if (!between && !(values.size() == 2 && least.getUniqueName().equals("a") && most.getUniqueName().equals("b"))) return null;
        var from = value(least);
        var to = value(most);
        return between && from.equals(to) ? from : Component.translatable("photon.vfx.editor.between", from, to);
    }

    /** Where something happens says less than how much of it there is, and nothing at all of it the least. */
    private static Component telling(List<PortModel> values) {
        var amounts = values.stream().filter(port -> !PLACES.contains(port.getUniqueName())).toList();
        if (amounts.isEmpty()) return values.isEmpty() ? Component.empty() : value(values.getFirst());
        var first = amounts.getFirst();
        if (!isNothing(first)) return value(first);
        for (var port : amounts) {
            if (port.getEmbeddedValue().getValue() instanceof Float && !isNothing(port)) return Component.empty().append(EditorParts.labelOf(port)).append(" ").append(value(port));
        }
        return value(first);
    }

    private static boolean isNothing(PortModel port) {
        return port.getEmbeddedValue().getValue() instanceof Number number && number.floatValue() == 0;
    }

    /** Of a section only what kind it is: its numbers say nothing by themselves. */
    static Summary kind(NodeModel section) {
        if (VFXContext.of(section) instanceof InitializeContext initialize) {
            var space = Component.translatable(VFXSpace.label(initialize.space().id()));
            int points = initialize.perStrip();
            var text = points == 0 ? space : Component.translatable("photon.vfx.editor.strips", initialize.capacity() / points, points).append(" · ").append(space);
            var place = section.getInputsById().get(InitializeContext.PLACE);
            if (place == null) return new Summary(text, false);
            if (place.isConnected()) return new Summary(text.append(" · ƒ"), false);
            boolean there = value(place).getString().equals("0");
            return new Summary(there ? text : text.append(" · ").append(value(place)), false);
        }
        if (VFXContext.of(section) instanceof SpawnContext spawner) return new Summary(timing(section, spawner), false);
        var choice = choice(section);
        return choice == null ? Summary.NONE : new Summary(choice, false);
    }

    private static MutableComponent timing(NodeModel section, SpawnContext spawner) {
        var text = Component.empty();
        var delay = section.getInputsById().get(SpawnContext.DELAY_BEFORE);
        if (delay != null && (delay.isConnected() || !value(delay).getString().equals("0"))) text.append("+ ").append(seconds(delay));
        if (spawner.runs().equals(SpawnContext.ENDLESS)) return text;
        if (!text.getString().isEmpty()) text.append(" · ");
        text.append(spawner.optionChoiceLabel(SpawnContext.RUNS, spawner.runs()));
        var duration = section.getInputsById().get(SpawnContext.DURATION);
        return duration == null ? text : text.append(" · ").append(seconds(duration));
    }

    private static Component seconds(PortModel port) {
        return port.isConnected() ? Component.literal("ƒ") : Component.empty().append(value(port)).append(" s");
    }

    @Nullable
    private static MutableComponent choice(NodeModel node) {
        var shape = VFXContext.optionOf(node, ShapePorts.OPTION, String.class, "");
        if (!shape.isEmpty()) return Component.translatable(VFXShapes.label(shape));
        if (!(node instanceof ICustomNodeModel custom) || !(custom.getNode() instanceof IShaderNodeDescription described)) return null;
        for (var option : node.getNodeOptions()) {
            if (SECONDARY.contains(option.id) || described.optionChoices(option.id).isEmpty()) continue;
            var value = option.tryGetValue(Object.class).result().orElse(null);
            if (value instanceof String word) return described.optionChoiceLabel(option.id, word).copy();
        }
        return null;
    }

    static Component source(PortModel output) {
        var node = (AbstractNodeModel) output.getNodeModel();
        var text = Component.literal("ƒ ").append(title(node));
        boolean named = node instanceof ICustomNodeModel custom && custom.getNode() instanceof ExpressionNode && node.getName().isBlank();
        return named || node instanceof NodeModel model && model.getOutputsById().size() > 1 ? text.append(" · ").append(EditorParts.labelOf(output)) : text;
    }

    static Component title(AbstractNodeModel node) {
        // it keeps the name the variable had at first, and that of a function may be a key
        if (node instanceof VariableNodeModel || node instanceof SubgraphNodeModel) return node.getTitle();
        if (!node.getName().isBlank()) return Component.literal(node.getName());
        if (VFXGraph.nodeOf(node) instanceof GroupBlock use && !use.ref().name().isEmpty()) return use.ref().label();
        if (VFXGraph.nodeOf(node) instanceof GroupInputNode input && !input.name().isEmpty()) return Component.literal(input.name());
        var attribute = VFXContext.optionOf(node, AttributeOption.ATTRIBUTE, String.class, "");
        if (attribute.isEmpty()) return node.getTitle();
        if (attribute.equals(AttributeOption.CUSTOM)) return subject(node, Component.literal(VFXContext.optionOf(node, AttributeOption.NAME, String.class, "")));
        return subject(node, Component.translatable("vfx.attribute." + attribute));
    }

    /** What the user calls a node and what it is, where there is room for both. */
    static Component heading(AbstractNodeModel node) {
        var title = title(node);
        boolean own = !node.getName().isBlank() || VFXGraph.nodeOf(node) instanceof GroupInputNode || VFXGraph.nodeOf(node) instanceof GroupBlock;
        return own && !title.equals(node.getTitle()) ? Component.empty().append(title).append(" (").append(node.getTitle()).append(")") : title;
    }

    private static Component subject(AbstractNodeModel node, Component subject) {
        return Component.empty().append(node.getTitle()).append(" · ").append(subject);
    }

    static Component value(PortModel port) {
        var constant = port.getEmbeddedValue();
        return of(constant == null ? null : constant.getValue());
    }

    static Component of(@Nullable Object value) {
        return switch (value) {
            case null -> Component.empty();
            case Float number -> Component.literal(number(number));
            case Double number -> Component.literal(number(number.floatValue()));
            case Boolean yes -> Component.translatable(yes ? "photon.vfx.editor.on" : "photon.vfx.editor.off");
            case Vector2f v -> numbers(v.x, v.y);
            case Vector3f v -> v.x == v.y && v.y == v.z ? Component.literal(number(v.x)) : numbers(v.x, v.y, v.z);
            case Vector4f v -> numbers(v.x, v.y, v.z, v.w);
            case HDRColor color -> {
                var swatch = Component.literal("■").withColor(rgb(color.getR(), color.getG(), color.getB()));
                yield color.getIntensity() == 1 ? swatch : Component.empty().append(swatch).append(" ×" + number(color.getIntensity()));
            }
            case GradientValue gradient -> {
                var swatches = Component.empty();
                for (int i = 0; i < 5; i++) {
                    var at = gradient.gradient().getRGB(i / 4f);
                    swatches.append(Component.literal("■").withColor(rgb(at.x, at.y, at.z)));
                }
                yield swatches;
            }
            case CurveValue ignored -> Component.translatable("photon.vfx.editor.curve");
            case MeshValue mesh -> mesh(mesh.source());
            case VolumeValue volume -> Component.translatable("photon.volume_source." + volume.source().name());
            case PointsValue points -> Component.literal(name(points.source().getFile().getPath()));
            case ListValue list -> Component.translatable("photon.vfx.editor.items", list.items().size());
            case Enum<?> word -> Component.literal(word.name());
            default -> Component.literal(value instanceof Number || value instanceof String ? value.toString() : "");
        };
    }

    private static Component mesh(IModelSource source) {
        if (source instanceof EntityModelSource entity) return Component.translatable("photon.vfx.editor.model_of." + entity.whose().name().toLowerCase(Locale.ROOT));
        var path = switch (source) {
            case ObjModelSource obj -> obj.getModelLocation().getPath();
            case JsonModelSource json -> json.getModelLocation().getPath();
            default -> source.name();
        };
        return Component.literal(name(path));
    }

    private static String name(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static int rgb(float r, float g, float b) {
        float most = Math.max(1, Math.max(r, Math.max(g, b)));
        return Mth.color(r / most, g / most, b / most);
    }

    private static Component numbers(float... values) {
        var texts = new ArrayList<String>();
        for (var value : values) texts.add(number(value));
        return Component.literal(String.join(", ", List.copyOf(texts)));
    }

    static String number(float value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e9) return Long.toString((long) value);
        float size = Math.abs(value);
        var text = String.format(Locale.ROOT, size >= 100 ? "%.0f" : size >= 10 ? "%.1f" : size >= 0.1 ? "%.2f" : "%.3f", value);
        return text.contains(".") ? text.replaceAll("\\.?0+$", "") : text;
    }
}
