package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.node.NodeElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXGraphModel;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** The canvas of a module keeps the places its nodes were given. */
@LDLRegisterClient(name = "vfx_editor_canvas", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorCanvasScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxEditing.open(s, "velocity", VFXGraph::new, StylesheetManager.ORE_MERGED);
        s.step("open the velocity", ctx -> view(ctx).open(velocity(ctx)))
                .ticks(8)
                .step("two nodes", ctx -> view(ctx).edit(() -> {
                    for (int i = 0; i < 2; i++) {
                        var node = graph(ctx).addNode(RandomNode.class, -420 + 60 * i, -60 + 150 * i);
                        VFXGraph.setOption(node, "type", "Vec3");
                        ctx.put("node" + i, node.getUid());
                    }
                }))
                .ticks(8)
                .screenshot("two nodes");
        connected(s, 0, "a");
        connected(s, 1, "b");
        moved(s, "node", ctx -> node(ctx, 0), 70, -45);
        s.step("cut the second", ctx -> {
                    remember(ctx);
                    view(ctx).edit(() -> graph(ctx).graphModel.deleteWires(List.copyOf(velocity(ctx).getInputsById().get("b").getConnectedWires())));
                })
                .ticks(5)
                .step("nothing has moved for that", VfxEditorCanvasScenario::unmoved)
                .step("nor was anything made anew", VfxEditorCanvasScenario::sameElements);
        moved(s, "module", VfxEditorCanvasScenario::velocity, 40, 90);
        connected(s, 1, "b");
        s.screenshot("moved")
                .step("undo the wire", ctx -> remember(ctx));
        click(s, UNDO);
        s.ticks(5)
                .step("all stay", ctx -> {
                    ctx.check("not wired", !velocity(ctx).getInputsById().get("b").isConnected());
                    unmoved(ctx);
                });
        click(s, UNDO);
        s.ticks(5).step("the module is back", ctx -> {
            equal(ctx, "module", ctx.get("before module"), place(ctx, velocity(ctx)));
        });
        click(s, REDO);
        click(s, REDO);
        s.ticks(5)
                .step("and there again", ctx -> {
                    ctx.check("wired", velocity(ctx).getInputsById().get("b").isConnected());
                    unmoved(ctx);
                })
                .step("back to the emitters", ctx -> view(ctx).close())
                .ticks(5)
                .step("tidy up the cards", ctx -> view(ctx).arrange())
                .ticks(5)
                .step("open it again", ctx -> view(ctx).open(velocity(ctx)))
                .ticks(8)
                .screenshot("opened again")
                .step("everything where it was", VfxEditorCanvasScenario::unmoved)
                .step("also in a file", ctx -> {
                    var copy = new VFXGraph(false);
                    copy.graphModel.deserializeNBT(Platform.getFrozenRegistry(), graph(ctx).graphModel.serializeNBT(Platform.getFrozenRegistry()));
                    var canvases = ((VFXGraphModel) copy.graphModel).getCanvases();
                    equal(ctx, "canvases", ((VFXGraphModel) graph(ctx).graphModel).getCanvases(), canvases);
                    equal(ctx, "the module", place(ctx, velocity(ctx)), place(canvases.get(velocity(ctx).getUid()).get(velocity(ctx).getUid())));
                })
                .step("a copy of the emitter has it too", ctx -> {
                    var copy = new VFXGraph(false);
                    new VFXEdits(copy).pasteEmitters(new VFXEdits(graph(ctx)).copy(emitters(ctx)), null, null);
                    var module = VFXOutline.of(copy).emitters().getFirst().initialize().getBlocks().getFirst();
                    equal(ctx, "the module", place(ctx, velocity(ctx)), place(((VFXGraphModel) copy.graphModel).getCanvases().get(module.getUid()).get(module.getUid())));
                });
        typed(s);
        path(s);
        s.step("into another graph", ctx -> ctx.<GraphEditorView>get("view").enterExternalGraph(new VFXGraph(), Component.literal("another"), VFXConfig.defaultGraph(),
                        VFXGraphView::new, (path, tag) -> { }))
                .ticks(5)
                .step("where it leads", ctx -> equal(ctx, "two steps", 2, crumbs(ctx).size()))
                .step("back", ctx -> ctx.<GraphEditorView>get("view").popToLevel(0))
                .ticks(5)
                .step("still in the velocity", ctx -> {
                    equal(ctx, "path", 4, crumbs(ctx).size());
                    ctx.check("with a way back", crumbs(ctx).getFirst().isActive());
                    unmoved(ctx);
                })
                .step("tidy up", ctx -> view(ctx).arrange())
                .ticks(8)
                .screenshot("tidy")
                .step("the module is on the right of all", ctx -> {
                    for (int i = 0; i < 2; i++) {
                        var node = view(ctx).contentRectOf(node(ctx, i));
                        ctx.check("node " + i, node.x + node.z < view(ctx).contentRectOf(velocity(ctx)).x);
                    }
                });
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static void connected(ScenarioBuilder s, int node, String input) {
        s.step("where everything is", VfxEditorCanvasScenario::remember)
                .drag("connect " + input, ctx -> dot(view(ctx).getModelElement(node(ctx, node).getOutputsById().get("value"))), ctx -> {
                    var at = ElementBounds.of(view(ctx).getModelElement(velocity(ctx).getInputsById().get(input)));
                    return new float[]{at.x() + 4, at.centerY()};
                })
                .ticks(5)
                .step(input + " is connected", ctx -> ctx.check("wired", velocity(ctx).getInputsById().get(input).isConnected()))
                .step("there is a wire", ctx -> ctx.check("one", velocity(ctx).getInputsById().get(input).getConnectedWires().stream().allMatch(wire -> view(ctx).getModelElement(wire) != null)))
                .step("nothing has moved for " + input, VfxEditorCanvasScenario::unmoved)
                .step("nor was anything made anew for " + input, VfxEditorCanvasScenario::sameElements);
    }

    private static void moved(ScenarioBuilder s, String what, Function<TestContext, NodeModel> node, float x, float y) {
        s.step("where the " + what + " is", ctx -> {
                    remember(ctx);
                    ctx.put("before " + what, place(ctx, node.apply(ctx)));
                })
                .drag("move the " + what, ctx -> title(ctx, node.apply(ctx)), ctx -> {
                    var at = ElementBounds.of(title(ctx, node.apply(ctx)));
                    return new float[]{at.centerX() + x, at.centerY() + y};
                })
                .ticks(5)
                .step("the " + what + " has moved", ctx -> {
                    var before = ctx.<Map<UUID, String>>get("places");
                    var after = places(ctx);
                    var changed = after.keySet().stream().filter(id -> !after.get(id).equals(before.get(id))).toList();
                    equal(ctx, "only that", List.of(node.apply(ctx).getUid()), changed);
                });
    }

    /** The way there stays readable and leads back, also where there is little room. */
    /** A value of a node is written right into the graph, and is a step of the history all the same. */
    private static void typed(ScenarioBuilder s) {
        s.click("a number of a node", ctx -> typing(ctx, view(ctx).getModelElement(node(ctx, 0))), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL).type("7.5").key(GLFW.GLFW_KEY_ENTER)
                .ticks(10)
                .step("the graph has it", ctx -> equal(ctx, "the least", 7.5f, least(ctx)));
        click(s, UNDO);
        s.ticks(5).step("taken back", ctx -> {
            equal(ctx, "the least", 0f, least(ctx));
            ctx.check("still wired", velocity(ctx).getInputsById().get("b").isConnected());
        });
        click(s, REDO);
        s.ticks(5).step("and set again", ctx -> equal(ctx, "the least", 7.5f, least(ctx)));
        click(s, UNDO);
        s.ticks(5);
    }

    private static float least(TestContext ctx) {
        return ((Vector3f) VfxEditing.value(node(ctx, 0), "min")).x;
    }

    private static void path(ScenarioBuilder s) {
        for (int width : new int[]{640, 420, 340}) {
            s.step(width + " wide", ctx -> ctx.<GraphEditorView>get("view").layout(layout -> layout.width(width)))
                    .ticks(5)
                    .screenshot("wide " + width)
                    .step("nothing in the header is over something else", ctx -> {
                        var header = ElementBounds.of(view(ctx).header);
                        var parts = Stream.concat(view(ctx).header.select("button"), view(ctx).header.select("toggle"))
                                .filter(part -> part.isDisplayed() && !(part.getParent() instanceof Toggle)).toList();
                        ctx.check("all there", parts.size() >= 11, ">= 11", parts.size());
                        for (int i = 0; i < parts.size(); i++) {
                            var a = ElementBounds.of(parts.get(i));
                            ctx.check(i + " is inside", a.x() >= header.x() - 0.5f && a.right() <= header.right() + 0.5f, header, a);
                            for (int j = 0; j < i; j++) {
                                var b = ElementBounds.of(parts.get(j));
                                if (a.x() < b.right() - 0.5f && b.x() < a.right() - 0.5f) ctx.check(i + " and " + j, false, a, b);
                            }
                        }
                    });
        }
        s.step("as wide as before", ctx -> ctx.<GraphEditorView>get("view").layout(layout -> layout.widthPercent(100))).ticks(5);
        for (var crumb : List.of("root", "emitter", "section")) {
            s.click("the " + crumb, ctx -> crumbs(ctx).get(List.of("root", "emitter", "section").indexOf(crumb)), 0)
                    .ticks(5)
                    .step(crumb + " leads back", ctx -> {
                        ctx.check("to the emitters", view(ctx).getPlace() == null);
                        equal(ctx, "and that is all of the path", 1, crumbs(ctx).size());
                        ctx.check("which leads nowhere now", !crumbs(ctx).getFirst().isActive());
                        if (crumb.equals("root")) return;
                        equal(ctx, "selected", List.of(emitters(ctx).getFirst().initialize()), List.copyOf(view(ctx).getSelected()));
                    })
                    .step("in again", ctx -> view(ctx).open(velocity(ctx)))
                    .ticks(8);
        }
    }

    private static List<UIElement> crumbs(TestContext ctx) {
        return view(ctx).header.select(".__graph-breadcrumb__ > button").toList();
    }

    private static UIElement title(TestContext ctx, NodeModel node) {
        return ((NodeElement) view(ctx).getModelElement(node)).getNodeTittle();
    }

    private static UIElement dot(UIElement port) {
        return inside(port, "__port-connector_icon__");
    }

    private static NodeModel velocity(TestContext ctx) {
        return emitters(ctx).getFirst().initialize().getBlocks().getFirst();
    }

    private static NodeModel node(TestContext ctx, int index) {
        return (NodeModel) graph(ctx).graphModel.getModel(ctx.get("node" + index));
    }

    private static List<AbstractNodeModel> nodes(TestContext ctx) {
        return Stream.concat(Stream.of(velocity(ctx)), graph(ctx).graphModel.getNodeModels().stream().filter(Objects::nonNull))
                .filter(node -> view(ctx).getModelElement(node) != null).toList();
    }

    private static void remember(TestContext ctx) {
        ctx.put("places", places(ctx));
        ctx.put("elements", elements(ctx));
    }

    private static void unmoved(TestContext ctx) {
        equal(ctx, "places", ctx.get("places"), places(ctx));
    }

    private static void sameElements(TestContext ctx) {
        ctx.check("the same elements", ctx.get("elements").equals(elements(ctx)));
    }

    private static Map<UUID, UIElement> elements(TestContext ctx) {
        return nodes(ctx).stream().collect(Collectors.toMap(AbstractNodeModel::getUid, view(ctx)::getModelElement));
    }

    private static Map<UUID, String> places(TestContext ctx) {
        return nodes(ctx).stream().collect(Collectors.toMap(AbstractNodeModel::getUid, node -> place(ctx, node)));
    }

    private static String place(TestContext ctx, AbstractNodeModel node) {
        var at = view(ctx).contentRectOf(node);
        return place(new Vector2f(at.x, at.y));
    }

    private static String place(Vector2f at) {
        return Math.round(at.x) + ", " + Math.round(at.y);
    }
}
