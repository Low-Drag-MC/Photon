package com.lowdragmc.photon.uitest;

import static com.lowdragmc.photon.uitest.VfxEditing.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.utils.TransformGizmo;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scene;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.math.ITransform;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.input.Keys;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.VariableNodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttractBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VortexBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.gui.handle.Handle;
import com.lowdragmc.photon.client.vfx.graph.gui.handle.HandleStage;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.List;
import java.util.function.Function;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** Places and directions of a graph dragged in the preview. */
@LDLRegisterClient(name = "vfx_handles", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxHandlesScenario implements UIScenario {
    /** Where the effect stands in the preview. */
    private static final Vector3f OBJECT = new Vector3f(0.5f, 1.5f, 0.5f);

    private final VFXGraph[] kept = new VFXGraph[1];

    private static VFXGraph graph() {
        var graph = new VFXGraph(false);
        var graphs = new VfxGraphs(graph);
        var system = graphs.capacity(500).rate(200).start(SetAttributeBlock.Lifetime.class, 1f);
        var initialize = system.initialize;
        VFXGraph.setInput(initialize, InitializeContext.PLACE, new Vector3f(0, 1, 0));
        VFXGraph.setInput(initialize, InitializeContext.TURN, new Vector3f(0, 90, 0));
        var shape = graph.addBlock(system.initialize, PositionShapeBlock.class);
        VFXGraph.setOption(shape, ShapePorts.OPTION, "box");
        VFXGraph.setInput(shape, "size", new Vector3f(1, 0.5f, 1));
        var pull = system.each(AttractBlock.class);
        VFXGraph.setOption(pull, VFXBlock.SPACE, VFXSpace.WORLD.id());
        VFXGraph.setInput(pull, "center", new Vector3f(1, 3, 0));
        system.each(VortexBlock.class);
        VFXGraph.setInput(system.each(PathBlock.class), "to", new Vector3f(1, 1.2f, 0));
        return graph;
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxEditing.open(s, "handles", VfxHandlesScenario::graph, StylesheetManager.ORE_MERGED);
        s.waitUntil("the preview plays", ctx -> preview(ctx).scene.getRenderer() != null && view(ctx).getPreviewTool().instance() != null)
                .step("nothing selected", ctx -> ctx.check("no handles", stage(ctx).getHandles().all().isEmpty()));

        choose(s, "the emitter", ctx -> (NodeModel) emitters(ctx).getFirst().initialize());
        s.step("it is where it was put", ctx -> {
            far(ctx, "place", new Vector3f(OBJECT).add(0, 1, 0), gizmo(ctx).position());
            gizmo(ctx).position(new Vector3f(OBJECT).add(1, 2, 0));
            equal(ctx, "written", new Vector3f(1, 2, 0), value(emitters(ctx).getFirst().initialize(), InitializeContext.PLACE));
            gizmo(ctx).rotation(new Quaternionf().rotationYXZ(0.5f, 0.25f, -0.75f));
            far(ctx, "turned", new Vector3f(0.25f, 0.5f, -0.75f).mul((float) (180 / Math.PI)), (Vector3f) value(emitters(ctx).getFirst().initialize(), InitializeContext.TURN), 0.02f);
            VFXGraph.setInput((NodeModel) emitters(ctx).getFirst().initialize(), InitializeContext.PLACE, new Vector3f(0, 1, 0));
            VFXGraph.setInput((NodeModel) emitters(ctx).getFirst().initialize(), InitializeContext.TURN, new Vector3f(0, 90, 0));
        }).screenshot("emitter");

        choose(s, "a shape", ctx -> node(ctx, PositionShapeBlock.class));
        s.step("it goes along with the emitter", ctx -> {
            ctx.check("its outline", stage(ctx).getHandles().lines().getLines().size() == 12, 12, stage(ctx).getHandles().lines().getLines().size());
            gizmo(ctx).position(new Vector3f(OBJECT).add(0, 1, -2));
            far(ctx, "in the turned emitter", new Vector3f(2, 0, 0), (Vector3f) value(node(ctx, PositionShapeBlock.class), "center"));
            gizmo(ctx).localScale(new Vector3f(2, 0.5f, 1));
            equal(ctx, "larger", new Vector3f(2, 0.5f, 1), value(node(ctx, PositionShapeBlock.class), "size"));
            VFXGraph.setInput(node(ctx, PositionShapeBlock.class), "center", new Vector3f());
        }).frames(3).screenshot("shape");

        choose(s, "the middle of a pull", ctx -> node(ctx, AttractBlock.class));
        s.step("a place in the world", ctx -> far(ctx, "place", new Vector3f(1, 3, 0), gizmo(ctx).position()));
        dragged(s);
        s.step("undo", ctx -> view(ctx).getHistoryStack().undo()).ticks(2)
                .step("as before in one step", ctx -> equal(ctx, "place", new Vector3f(1, 3, 0), value(node(ctx, AttractBlock.class), "center")))
                .step("redo", ctx -> view(ctx).getHistoryStack().redo()).ticks(2)
                .step("and again", ctx -> ctx.check("moved", ((Vector3f) value(node(ctx, AttractBlock.class), "center")).x > 1.2f));

        choose(s, "a vortex", ctx -> node(ctx, VortexBlock.class));
        s.step("an arrow", ctx -> {
            equal(ctx, "handles", List.of("center", "axis"), stage(ctx).getHandles().all().stream().map(Handle::port).toList());
            stage(ctx).hold(stage(ctx).getHandles().all().getLast());
            far(ctx, "its tip", new Vector3f(OBJECT).add(0, 2, 0), gizmo(ctx).position());
            gizmo(ctx).position(new Vector3f(OBJECT).add(0, 1, -5));
            far(ctx, "a direction and no length", new Vector3f(1, 0, 0), (Vector3f) value(node(ctx, VortexBlock.class), "axis"));
        }).frames(3).screenshot("vortex");

        choose(s, "a path", ctx -> node(ctx, PathBlock.class));
        s.step("both ends", ctx -> equal(ctx, "handles", List.of("from", "to"), stage(ctx).getHandles().all().stream().map(Handle::port).toList()))
                .frames(3).screenshot("path")
                .step("over the other end", ctx -> move(ctx, stage(ctx).placeOf(stage(ctx).getHandles().all().getLast()))).frames(3)
                .step("click it", ctx -> press(ctx, stage(ctx).placeOf(stage(ctx).getHandles().all().getLast()))).frames(2)
                .step("let go", ctx -> release(ctx, stage(ctx).placeOf(stage(ctx).getHandles().all().getLast()))).frames(2)
                .step("it has the gizmo", ctx -> equal(ctx, "held", "to", stage(ctx).getHeld() == null ? null : stage(ctx).getHeld().port()));

        s.step("wire it to a parameter", ctx -> view(ctx).edit(() -> VfxEditing.graph(ctx).expose("Goal", com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.VEC3, new Vector3f(0, 2, 0),
                node(ctx, PathBlock.class), "to"))).ticks(3);
        choose(s, "the path again", ctx -> node(ctx, PathBlock.class));
        s.step("the parameter is dragged", ctx -> {
            stage(ctx).hold(stage(ctx).getHandles().all().getLast());
            gizmo(ctx).position(new Vector3f(OBJECT).add(0, 4, 0));
            var goal = (VariableNodeModel) ((PortModel) node(ctx, PathBlock.class).getInputsById().get("to").getFirstConnectedPort()).getNodeModel();
            equal(ctx, "its value", new Vector3f(0, 3, 0), goal.getVariableDeclarationModel().getInitializationModel().getValue());
        });

        s.step("look at it from elsewhere", ctx -> {
                    ctx.check("it keeps it in view", view(ctx).getPreviewTool().getCamera().isAutomatic());
                    preview(ctx).scene.setCameraYawAndPitch(80, 35);
                    view(ctx).getPreviewTool().setFloor(false);
                }).ticks(3)
                .step("which is no change of the graph", ctx -> view(ctx).getHistoryStack().undo()).ticks(3)
                .step("so the last one was undone", ctx -> {
                    var goal = (VariableNodeModel) ((PortModel) node(ctx, PathBlock.class).getInputsById().get("to").getFirstConnectedPort()).getNodeModel();
                    equal(ctx, "its value", new Vector3f(0, 2, 0), goal.getVariableDeclarationModel().getInitializationModel().getValue());
                    looked(ctx);
                    var resource = VFXGraphResource.INSTANCE;
                    kept[0] = resource.deserializeGraphResource(resource.serializeGraphResource(VfxEditing.graph(ctx)), null);
                });
        VfxEditing.again(s, "handles again", () -> kept[0], StylesheetManager.ORE_MERGED);
        s.step("it is seen as it was left", VfxHandlesScenario::looked);
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static void looked(TestContext ctx) {
        near(ctx, "turned", 80, preview(ctx).scene.getRotationYaw(), 0.01);
        near(ctx, "and down", 35, preview(ctx).scene.getRotationPitch(), 0.01);
        ctx.check("by hand", !view(ctx).getPreviewTool().getCamera().isAutomatic());
        ctx.check("without a floor", !view(ctx).getPreviewTool().isFloor());
    }

    /** By hand, along x. */
    private static void dragged(ScenarioBuilder s) {
        s.frames(3).step("over the arrow", ctx -> move(ctx, along(ctx, 1))).frames(3)
                .check("it knows", ctx -> preview(ctx).getTransformGizmo().getHoverHandle() == TransformGizmo.Handle.AXIS_X)
                .step("take it", ctx -> {
                    ctx.put("arrow", along(ctx, 1));
                    press(ctx, along(ctx, 1));
                }).frames(2);
        for (int i = 1; i <= 4; i++) {
            float by = 1 + 0.2f * i;
            s.step("on " + i, ctx -> {
                drag(ctx, new Vector3f(ctx.<Vector3f>get("arrow")).add((by - 1) * preview(ctx).getTransformGizmo().getGizmoScale(), 0, 0));
            }).ticks(2);
        }
        s.step("let go", ctx -> {
            var screen = aim(preview(ctx).scene, gizmo(ctx).position());
            ctx.input().mouseUp(screen.x, screen.y, Keys.MOUSE_LEFT);
        }).ticks(10).step("it came along", ctx -> {
            var center = (Vector3f) value(node(ctx, AttractBlock.class), "center");
            ctx.check("moved", center.x > 1.2f, "> 1.2", center.x);
            near(ctx, "not up", 3, center.y, 1e-4);
            near(ctx, "nor aside", 0, center.z, 1e-4);
        }).screenshot("dragged");
    }

    private static Vector3f along(TestContext ctx, float length) {
        return gizmo(ctx).position().add(length * preview(ctx).getTransformGizmo().getGizmoScale(), 0, 0);
    }

    private static void choose(ScenarioBuilder s, String what, Function<TestContext, NodeModel> node) {
        s.step("select " + what, ctx -> select(ctx, List.of(node.apply(ctx)))).ticks(2)
                .step("a handle for " + what, ctx -> ctx.check("held", stage(ctx).getHeld() != null));
    }

    private static NodeModel node(TestContext ctx, Class<? extends VFXBlock> type) {
        return emitters(ctx).getFirst().sections().stream().flatMap(section -> section.getBlocks().stream())
                .filter(block -> type.isInstance(VFXGraph.nodeOf(block))).findFirst().orElseThrow();
    }

    private static HandleStage stage(TestContext ctx) {
        return view(ctx).getPreviewTool().getStage();
    }

    private static HandleStage preview(TestContext ctx) {
        return stage(ctx);
    }

    private static ITransform gizmo(TestContext ctx) {
        return stage(ctx).getTransformGizmo().getTargetTransform();
    }

    private static void far(TestContext ctx, String what, Vector3f expected, Vector3f actual) {
        far(ctx, what, expected, actual, 2e-3f);
    }

    private static void far(TestContext ctx, String what, Vector3f expected, Vector3f actual, float most) {
        ctx.check(what, expected.distance(actual) < most, expected, actual);
    }

    // ---- aiming ------------------------------------------------------------------------------

    private static void move(TestContext ctx, Vector3f world) {
        var at = aim(stage(ctx).scene, world);
        ctx.input().moveTo(at.x, at.y);
    }

    private static void press(TestContext ctx, Vector3f world) {
        var at = aim(stage(ctx).scene, world);
        ctx.input().mouseDown(at.x, at.y, Keys.MOUSE_LEFT);
    }

    private static void drag(TestContext ctx, Vector3f world) {
        var at = aim(stage(ctx).scene, world);
        ctx.input().dragTo(at.x, at.y, Keys.MOUSE_LEFT);
    }

    private static void release(TestContext ctx, Vector3f world) {
        var at = aim(stage(ctx).scene, world);
        ctx.input().mouseUp(at.x, at.y, Keys.MOUSE_LEFT);
    }

    /** Where a point of the room is on the screen; the scene itself only knows that while it is being drawn. */
    private static Vector2f aim(Scene scene, Vector3f world) {
        var camera = scene.getRenderer();
        var forward = new Vector3f(camera.getLookAt()).sub(camera.getEyePos()).normalize();
        var right = forward.cross(camera.getWorldUp(), new Vector3f()).normalize();
        var up = right.cross(forward, new Vector3f());
        var offset = new Vector3f(world).sub(camera.getEyePos());
        float width = scene.getContentWidth(), height = scene.getPaddingHeight();
        float reach = offset.dot(forward) * (float) Math.tan(Math.toRadians(camera.getFov() * 0.5));
        return new Vector2f(scene.getContentX() + (offset.dot(right) / (reach * width / height) * 0.5f + 0.5f) * width,
                scene.getContentY() + (0.5f - offset.dot(up) / reach * 0.5f) * height);
    }
}
