package com.lowdragmc.photon.uitest;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.lowdragmc.kilagraph.graph.util.INodeDescription;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.Node;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ICustomNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.variable.VariableScope;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.LiquidOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.CommonGroups;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Every node of the VFX graph has a name and a documentation in both languages, with whatever options are set. What is
 * missing goes to {@code vfx_lang.json}.
 */
@LDLRegisterClient(name = "vfx_lang", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxLangScenario implements UIScenario {
    /** Each key that has to be there, with what it is for. */
    private final Map<String, String> needed = new TreeMap<>();
    private final Map<String, Map<String, Object>> catalog = new TreeMap<>();
    /** For the reference in the wiki: what everything is at first, and the sections a module goes into. */
    private final Map<String, Map<String, Object>> defaults = new TreeMap<>(), places = new TreeMap<>();
    /** The graphs of each page of the library, with what can be set and sent from outside. */
    private final Map<String, List<Object>> examples = new LinkedHashMap<>();

    @Override
    public void define(ScenarioBuilder s) {
        s.step("ask every node", ctx -> {
            for (var type : VFXGraph.NODE_REGISTRY.getNodeClasses()) ask(type);
            ctx.check("there are many", catalog.size() > 80, "> 80", catalog.size());
        }).step("ask every graph that comes with it", ctx -> VFXPresets.groups().forEach((group, graphs) -> examples.put(group, graphs.entrySet().stream()
                .map(each -> example(each.getKey(), each.getValue().get())).toList()))).step("in both languages", this::compare);
    }

    private Object example(String name, VFXGraph graph) {
        need("photon.vfx.preset." + name, "the name of a graph");
        need("photon.vfx.preset." + name + ".about", "what a graph shows");
        for (var variable : graph.graphModel.getGraphVariableModels()) need(VFXPresets.about(name, variable.getName()), "what a variable of a graph does");
        var compiled = VFXCompiler.compile(graph);
        return Map.of("name", name, "events", compiled.inputEvents().stream().map(CompiledVFX.InputEvent::name).toList(),
                "sends", compiled.outputEvents().stream().map(CompiledVFX.OutputEvent::name).toList(),
                "variables", graph.graphModel.getGraphVariableModels().stream().filter(variable -> variable.getScope() == VariableScope.EXPOSED).map(variable -> variable.getName()).toList());
    }

    @SuppressWarnings("unchecked")
    private void ask(Class<? extends Node> type) {
        var attribute = type.getAnnotation(NodeAttribute.class);
        var name = attribute.name();
        need(name, "the name of a node");
        need("kg.node." + name + ".tooltip", "what it does");
        for (var group : attribute.group().split("/")) need(group, "a group of nodes");
        var graph = new VFXGraph(false);
        NodeModel model;
        if (BlockNode.class.isAssignableFrom(type)) {
            model = graph.addBlock(graph.addContext(home(type), 0, 0), (Class<? extends BlockNode>) type);
        } else if (VFXContext.class.isAssignableFrom(type)) {
            model = graph.addContext((Class<? extends VFXContext>) type, 0, 0);
        } else {
            model = graph.addNode(type, 0, 0);
        }
        var seen = new TreeMap<String, Object>();
        seen.put("group", attribute.group());
        catalog.put(name, seen);
        defaults.put(name, defaults(model));
        if (BlockNode.class.isAssignableFrom(type)) {
            var fits = type.getAnnotation(UseWithContext.class);
            places.put(name, Map.of("in", SECTIONS.stream().filter(section -> fits == null || Arrays.stream(fits.value()).anyMatch(section::isAssignableFrom)
                    || Arrays.stream(fits.value()).anyMatch(fit -> fit.isAssignableFrom(section))).map(section -> section.getAnnotation(NodeAttribute.class).name()).toList()));
        }
        look(name, model, seen);
        each(model, null, id -> {
            look(name, model, seen);
            each(model, id, other -> look(name, model, seen));
        });
    }

    private static Map<String, Object> defaults(NodeModel model) {
        var values = new TreeMap<String, Object>();
        for (var option : model.getNodeOptions()) values.put("option " + option.getId(), String.valueOf(option.tryGetValue(Object.class).result().orElse("")));
        for (var port : model.getInputsByDisplayOrder()) {
            var value = port.getEmbeddedValue() == null ? null : port.getEmbeddedValue().getValue();
            if (value instanceof Number || value instanceof Boolean || value instanceof String || value instanceof Vector3f || value instanceof HDRColor) {
                values.put("in " + port.getName(), value.toString());
            }
        }
        return values;
    }

    /** Each value of each option on its own. What comes and goes with two of them takes two rounds of this, one in the other. */
    private void each(NodeModel model, @Nullable String but, Consumer<String> then) {
        for (var option : List.copyOf(model.getNodeOptions())) {
            var id = option.getId();
            if (id.equals(but) || model.getNodeOptionById(id) == null) continue;
            var before = option.tryGetValue(Object.class).result().orElse(null);
            for (var value : before instanceof Boolean ? List.of(true, false) : choices(model, id)) {
                VFXGraph.setOption(model, id, value);
                then.accept(id);
            }
            if (before != null) VFXGraph.setOption(model, id, before);
        }
    }

    private static final List<Class<? extends VFXContext>> SECTIONS = List.of(SpawnContext.class, InitializeContext.class, UpdateContext.class, SimulationStageContext.class,
            QuadOutputContext.class, MeshOutputContext.class, RibbonOutputContext.class, LightOutputContext.class, SurfaceOutputContext.class, SmokeOutputContext.class, LiquidOutputContext.class);

    /** A context that takes the block. */
    private static Class<? extends VFXContext> home(Class<? extends Node> block) {
        var fits = block.getAnnotation(UseWithContext.class);
        for (var context : List.of(UpdateContext.class, SimulationStageContext.class, InitializeContext.class, SpawnContext.class, QuadOutputContext.class, SurfaceOutputContext.class, MeshOutputContext.class)) {
            if (fits == null) return context;
            for (var type : fits.value()) if (type.isAssignableFrom(context)) return context;
        }
        throw new IllegalStateException("Nothing takes " + block);
    }

    private static List<String> choices(NodeModel model, String option) {
        var node = model instanceof ICustomNodeModel custom ? custom.getNode() : null;
        var choices = node instanceof INodeDescription described ? described.optionChoices(option) : List.<String>of();
        if (!choices.isEmpty()) return choices;
        if (option.equals(ShapePorts.OPTION)) return node instanceof CollideShapeBlock || node instanceof KillShapeBlock ? ShapePorts.enclosing() : VFXShapes.ids();
        return option.equals(AttributeOption.ATTRIBUTE) ? List.of("size", "color", "position", "Custom") : List.of();
    }

    private void look(String name, NodeModel model, Map<String, Object> seen) {
        for (var option : model.getNodeOptions()) {
            if (!option.getPortModel().isConfiguratorEnabled()) continue;
            title(option.getDisplayName());
            need("kg.node." + name + ".option." + option.getId() + ".tooltip", "what an option does");
            put(seen, "option " + option.getId(), String.join("|", choices(model, option.getId())));
            if (model instanceof ICustomNodeModel custom && custom.getNode() instanceof INodeDescription described) {
                for (var choice : described.optionChoices(option.getId())) title(described.optionChoiceLabel(option.getId(), choice));
            }
        }
        for (var port : model.getInputsByDisplayOrder()) port(name, "in", port, seen);
        for (var port : model.getOutputsByDisplayOrder()) port(name, "out", port, seen);
    }

    private void port(String name, String side, PortModel port, Map<String, Object> seen) {
        if (port.getDataTypeHandle().equals(TypeHandles.EXECUTION_FLOW)) return;
        title(port.getDisplayName());
        need("kg.node." + name + "." + side + "." + port.getName(), "what a port is");
        put(seen, side + " " + port.getName(), port.getDataTypeHandle().getName());
    }

    private static void put(Map<String, Object> seen, String key, String value) {
        seen.merge(key, value, (a, b) -> a.toString().contains(b.toString()) ? a : a + "/" + b);
    }

    private void title(net.minecraft.network.chat.Component shown) {
        if (shown.getContents() instanceof TranslatableContents key) need(key.getKey(), "the name of a port or an option");
    }

    private void need(String key, String why) {
        needed.putIfAbsent(key, why);
    }

    private void compare(TestContext ctx) {
        for (var id : VFXShapes.ids()) need(VFXShapes.label(id), "a shape");
        for (var attribute : VFXAttributes.all()) need("vfx.attribute." + attribute.name(), "an attribute");
        for (var group : VFXGroups.in(null, CommonGroups.build())) {
            need("vfx.group." + group.name(), "a module group");
            for (var input : group.inputs().keySet()) need("vfx.port." + input, "an input of a module group");
        }
        var missing = new TreeMap<String, Map<String, String>>();
        for (var language : List.of("en_us", "zh_cn")) {
            var has = new TreeSet<String>();
            var resources = ctx.mc().getResourceManager();
            for (var namespace : resources.getNamespaces()) {
                for (var file : resources.getResourceStack(ResourceLocation.fromNamespaceAndPath(namespace, "lang/" + language + ".json"))) {
                    try (var reader = file.openAsReader()) {
                        has.addAll(JsonParser.parseReader(reader).getAsJsonObject().keySet());
                    } catch (Exception e) {
                        ctx.log("unreadable: " + namespace + " " + e);
                    }
                }
            }
            var gone = new TreeMap<>(needed);
            gone.keySet().removeAll(has);
            missing.put(language, gone);
        }
        try {
            Files.createDirectories(ctx.outDir());
            Files.writeString(ctx.outDir().resolve("vfx_lang.json"), new GsonBuilder().setPrettyPrinting().create()
                    .toJson(Map.of("missing", missing, "nodes", catalog, "defaults", defaults, "places", places, "examples", examples)));
        } catch (Exception e) {
            ctx.log("not written: " + e);
        }
        missing.forEach((language, keys) -> ctx.check("nothing is missing in " + language, keys.isEmpty(), 0,
                keys.size() + ": " + String.join(", ", keys.keySet().stream().limit(12).toList())));
    }
}
