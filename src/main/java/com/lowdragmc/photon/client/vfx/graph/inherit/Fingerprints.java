package com.lowdragmc.photon.client.vfx.graph.inherit;

import com.google.common.hash.Hashing;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.IVariableNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.port.PortType;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.constant.Constant;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.constant.TypeConstant;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ConstantNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.SubgraphNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.WirePortalExitModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.variable.VariableDeclarationModelBase;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupBlock;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import org.jetbrains.annotations.Nullable;

/** What tells whether two parts of different graphs are set to the same, and fed the same. */
final class Fingerprints {
    static final String STATE = "state", NAME = "name", OPTION = "option:", INPUT = "input:";

    /** Where the module groups of the graph are for others, null for the graph at hand. */
    @Nullable
    private final IResourcePath home;
    private final Map<AbstractNodeModel, String> nodes = new HashMap<>();

    Fingerprints(@Nullable IResourcePath home) {
        this.home = home;
    }

    /** Those of a section or a module, by what they are of. An emitter is called and switched on or off for itself. */
    Map<String, String> of(NodeModel part) {
        var values = new LinkedHashMap<String, String>();
        boolean initialize = VFXContext.of(part) instanceof InitializeContext;
        if (!initialize) values.put(STATE, hash(state(part)));
        values.put(NAME, hash(String.valueOf(part.getName())));
        for (var option : part.getNodeOptions()) {
            if (initialize && (option.id.equals(InitializeContext.NAME) || option.id.equals(InitializeContext.PARENT))) continue;
            values.put(OPTION + option.id, hash(option.id.equals(GroupBlock.GROUP) && VFXGraph.nodeOf(part) instanceof GroupBlock block
                    ? group(part, block) : value(option.portModel.getEmbeddedValue())));
        }
        for (var input : part.getInputsById().values()) {
            if (isSetting(input)) values.put(INPUT + input.getUniqueName(), of(input));
        }
        return values;
    }

    /** Rather than one that is only there because something is still wired to it. */
    static boolean isSetting(PortModel input) {
        return VFXOutline.isValue(input) && !PortType.MISSING_PORT.equals(input.getPortType());
    }

    private static String state(AbstractNodeModel node) {
        return node.getState() == ModelState.DISABLED ? "off" : "on";
    }

    private String group(NodeModel part, GroupBlock block) {
        var group = VFXGroups.of(part);
        var path = group == null ? block.ref().vfxGraph() : group.path();
        return (path == null ? home : path) + " " + (group == null ? block.ref().id() : group.model().getUid());
    }

    private String of(PortModel input) {
        var source = sourceOf(input);
        return hash(source == null ? value(input.getEmbeddedValue()) : source.getUniqueName() + " of " + of((AbstractNodeModel) source.getNodeModel()));
    }

    /** Where the value of {@code input} is from, whatever way it takes. */
    @Nullable
    static PortModel sourceOf(PortModel input) {
        var source = VFXOutline.sourceOf(input);
        for (int i = 0; source != null && source.getNodeModel() instanceof WirePortalExitModel exit; i++) {
            var entry = VFXOutline.sources(exit).stream().findFirst().orElse(null);
            var port = entry instanceof NodeModel model ? model.getInputsById().values().stream().findFirst().orElse(null) : null;
            source = port == null || i > 16 ? null : VFXOutline.sourceOf(port);
        }
        return source;
    }

    private String of(AbstractNodeModel node) {
        var known = nodes.get(node);
        if (known != null) return known;
        nodes.put(node, "");
        var custom = VFXGraph.nodeOf(node);
        var parts = new TreeMap<String, String>();
        parts.put(STATE, state(node));
        parts.put(NAME, String.valueOf(node.getName()));
        if (node instanceof IVariableNode variable && variable.getVariable() instanceof VariableDeclarationModelBase declared) {
            parts.put("variable", declared.getName() + " " + declared.getDataTypeHandle().getIdentification());
        }
        if (node instanceof ConstantNodeModel constant) parts.put("constant", value(constant.getConstant()));
        if (node instanceof SubgraphNodeModel function) parts.put("function", function(function));
        if (node instanceof NodeModel model) {
            for (var option : model.getNodeOptions()) parts.put(OPTION + option.id, value(option.portModel.getEmbeddedValue()));
            for (var input : model.getInputsById().values()) {
                if (isSetting(input)) parts.put(INPUT + input.getUniqueName(), of(input));
            }
        }
        var made = hash((custom == null ? node : custom).getClass().getName() + parts);
        nodes.put(node, made);
        return made;
    }

    private static String function(SubgraphNodeModel node) {
        if (!node.isReferencingLocalSubgraph()) return String.valueOf(node.getExternalPath());
        var function = node.getSubgraphModel();
        if (function == null) return "";
        var tag = function.serializeNBT(Platform.getFrozenRegistry());
        tag.remove("uid");
        return tag.toString();
    }

    private static String value(@Nullable Constant constant) {
        return constant == null ? "" : String.valueOf(TypeConstant.serializeConstant(constant, Platform.getFrozenRegistry()).get("value"));
    }

    private static String hash(String text) {
        return Hashing.farmHashFingerprint64().hashString(text, StandardCharsets.UTF_8).toString();
    }
}
