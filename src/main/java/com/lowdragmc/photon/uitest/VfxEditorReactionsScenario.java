package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinPath;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceProviderContainer;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.PostEffectReaction;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.List;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** What a graph does when something happens, changed in the inspector: every change is kept and is one step back. */
@LDLRegisterClient(name = "vfx_editor_reactions", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorReactionsScenario implements UIScenario {
    private static final String EFFECT = "photon.gui.editor.timeline.post_process.effect_graph";
    private static final String BEFORE = new BuiltinPath("built-in:impact_frames").getPathWithType();
    private static final BuiltinPath SEPIA = new BuiltinPath("built-in:sepia");

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        open(s, "an effect that flares up", () -> {
            var graph = new VFXGraph(false);
            var system = graph.system().capacity(8);
            system.output(QuadOutputContext.class);
            system.tells(TriggerBlock.BIRTH, "OnBlow", new PostEffectReaction("impact_frames").setSeconds(2));
            graph.arrange();
            return graph;
        });
        s.step("select what it tells", ctx -> select(ctx, List.of(told(graph(ctx)))))
                .frames(8)
                .step("find the effect", ctx -> {
                    equal(ctx, "which", BEFORE, reaction(ctx).getClip().effect());
                    reveal(ctx, EFFECT);
                })
                .frames(5)
                .click("ask for another", ctx -> {
                    var row = configurator(ctx, EFFECT);
                    return ctx.query().type(Button.class).where(row::isAncestorOf).list().getFirst().element();
                }, 0)
                .frames(10)
                .step("choose one", ctx -> ((ResourceProviderContainer<?>) ctx.query().type(ResourceProviderContainer.class).visible().list().getFirst().element()).selectResource(SEPIA))
                .frames(3)
                .click("that is it", ctx -> last(ctx, text("ldlib.gui.tips.confirm")), 0)
                .frames(8)
                .screenshot("another one")
                .step("the graph has it", ctx -> chosen(ctx, SEPIA.getPathWithType()));
        click(s, UNDO);
        s.frames(8).step("one step back", ctx -> chosen(ctx, BEFORE));
        click(s, REDO);
        s.frames(8).step("and forth", ctx -> chosen(ctx, SEPIA.getPathWithType()))
                .step("find how long", ctx -> reveal(ctx, "PostEffectReaction.seconds"))
                .frames(5)
                .click("type into it", ctx -> field(ctx, "PostEffectReaction.seconds"), 0)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL)
                .type("3")
                .key(GLFW.GLFW_KEY_ENTER)
                .frames(8)
                .step("that is kept as well", ctx -> {
                    equal(ctx, "seconds", 3f, reaction(ctx).getSeconds());
                    chosen(ctx, SEPIA.getPathWithType());
                });
        click(s, UNDO);
        s.frames(8).step("one step for that too", ctx -> {
            equal(ctx, "seconds", 2f, reaction(ctx).getSeconds());
            chosen(ctx, SEPIA.getPathWithType());
        });
        click(s, UNDO);
        s.frames(8).step("as it was", ctx -> chosen(ctx, BEFORE))
                .teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static void chosen(TestContext ctx, String effect) {
        equal(ctx, "the effect", effect, reaction(ctx).getClip().effect());
        var loaded = VFXGraphResource.INSTANCE.deserializeGraphResource(VFXGraphResource.INSTANCE.serializeGraphResource(graph(ctx)), null);
        equal(ctx, "the one in the file", effect, reaction(loaded).getClip().effect());
    }

    private static AbstractNodeModel told(VFXGraph graph) {
        return graph.graphModel.getNodeModels().stream().filter(node -> VFXContext.of(node) instanceof OutputEventContext).findFirst().orElseThrow();
    }

    private static PostEffectReaction reaction(TestContext ctx) {
        return reaction(graph(ctx));
    }

    private static PostEffectReaction reaction(VFXGraph graph) {
        return (PostEffectReaction) ((OutputEventContext) VFXContext.of(told(graph))).reactions().source().getFirst().getAction();
    }
}
