package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.graph.exec.EvaluationEnvironment;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.blackboard.Blackboard;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshDataConfigurator;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import java.util.List;

import static com.lowdragmc.photon.uitest.VfxEditing.SOURCE;
import static com.lowdragmc.photon.uitest.VfxEditing.configurator;
import static com.lowdragmc.photon.uitest.VfxEditing.emitters;
import static com.lowdragmc.photon.uitest.VfxEditing.equal;
import static com.lowdragmc.photon.uitest.VfxEditing.graph;
import static com.lowdragmc.photon.uitest.VfxEditing.inside;
import static com.lowdragmc.photon.uitest.VfxEditing.menu;
import static com.lowdragmc.photon.uitest.VfxEditing.open;
import static com.lowdragmc.photon.uitest.VfxEditing.plus;
import static com.lowdragmc.photon.uitest.VfxEditing.text;
import static com.lowdragmc.photon.uitest.VfxEditing.view;

/** Outputs as somebody adds them: each shows something sensible at once, and what a mesh output draws can be a variable. */
@LDLRegisterClient(name = "vfx_editor_outputs", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorOutputsScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(90_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        for (var name : new String[]{"vfx_output_mesh", "vfx_output_ribbon"}) {
            open(s, name, VFXGraph::new);
            s.click("add a stage", ctx -> plus(view(ctx).getModelElement(emitters(ctx).getFirst().initialize())), 0).frames(5);
            menu(s, text(name));
            s.step("only that", ctx -> view(ctx).edit(() -> VFXGraph.setOption(added(ctx), OutputContext.NAME, "added")))
                    .ticks(30).screenshot(name)
                    .step("it has a look", ctx -> {
                        var output = (OutputContext) VFXContext.of(added(ctx));
                        ctx.check("one of its own", !output.look().equals(OutputLook.defaultValue()));
                        ctx.check("that nobody chose", !output.hasOwnLook());
                    });
            if (name.equals("vfx_output_mesh")) variable(s);
            s.step("close it", ctx -> ctx.mc().setScreen(null)).frames(5);
        }
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static ContextNodeModel added(TestContext ctx) {
        return emitters(ctx).getFirst().outputs().getLast();
    }

    /** Whether the look asks for a model; the blackboard has such a row too, for what a variable is at first. */
    private static boolean ownModel(TestContext ctx) {
        return !ctx.query().type(MeshDataConfigurator.class).where(row -> row.getFirstAncestorOfType(Blackboard.class) == null).list().isEmpty();
    }

    private static void variable(ScenarioBuilder s) {
        s.step("another model", ctx -> view(ctx).edit(() -> {
                    var look = ((OutputContext) VFXContext.of(added(ctx))).look().copy();
                    look.setModel(new MeshData(new ObjModelSource(Photon.id("models/sphere.obj"))));
                    VFXGraph.setOption(added(ctx), OutputContext.LOOK, new OutputLook(look));
                    view(ctx).reveal(added(ctx));
                }))
                .ticks(5)
                .step("its look says which", ctx -> ctx.check("a row for the model", ownModel(ctx)))
                .click("where the mesh comes from", ctx -> inside(configurator(ctx, "vfx.port.mesh"), SOURCE), 0).frames(5);
        menu(s, text("photon.vfx.editor.source.parameter"), text("photon.vfx.editor.source.new_parameter"));
        s.ticks(20).screenshot("a mesh by variable")
                .step("the variable says which", ctx -> {
                    ctx.check("no row for the model", !ownModel(ctx));
                    ctx.check("wired", added(ctx).getInputsById().get(MeshOutputContext.MESH).isConnected());
                    var variables = graph(ctx).graphModel.getGraphVariableModels();
                    equal(ctx, "one variable", 1, variables.size());
                    ctx.check("that is what was drawn", String.valueOf(((MeshValue) EvaluationEnvironment.defaultValueOf(variables.getFirst())).tag()).contains("sphere.obj"));
                    equal(ctx, "no problem", List.of(), VFXCompiler.compile(graph(ctx)).errors());
                });
    }
}
