package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import java.util.function.Function;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** Does what the first tutorial of the wiki says, with the mouse and the keyboard only, and takes its pictures. */
@LDLRegisterClient(name = "vfx_wiki_tutorial", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxWikiScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        open(s, "spark_fountain", () -> new VFXGraph(false), StylesheetManager.ORE_MERGED);
        add(s, sparks(), "add emitter");
        s.ticks(30);
        change(s, sparks(), SpawnRateBlock.class, "vfx.port.rate", 0, "220");
        change(s, sparks(), GravityBlock.class, "vfx.port.force", 1, "-6");
        change(s, sparks(), CollideBlocksBlock.class, "vfx.port.bounce", 0, "0.7");
        s.step("they are in the graph", ctx -> {
            equal(ctx, "rate", 220f, value(moduleOf(ctx, sparks(), SpawnRateBlock.class), "rate"));
            equal(ctx, "gravity", new Vector3f(0, -6, 0), value(moduleOf(ctx, sparks(), GravityBlock.class), "force"));
            equal(ctx, "bounce", 0.7f, value(moduleOf(ctx, sparks(), CollideBlocksBlock.class), "bounce"));
        });

        s.click("where the bounce comes from", ctx -> inside(configurator(ctx, "vfx.port.bounce"), SOURCE), 0).frames(8).screenshot("value source");
        menu(s, text("photon.vfx.editor.source.random"));
        s.ticks(5);
        put(s, "vfx.port.min", 0, "0.2");
        put(s, "vfx.port.max", 0, "0.9");
        s.ticks(20).screenshot("random bounce")
                .step("two values", ctx -> {
                    var random = VFXOutline.sourceOf(moduleOf(ctx, sparks(), CollideBlocksBlock.class).getInputsById().get("bounce")).getNodeModel();
                    equal(ctx, "from", 0.2f, value((NodeModel) random, "min"));
                    equal(ctx, "to", 0.9f, value((NodeModel) random, "max"));
                });

        s.click("the plus of the update", ctx -> plus(view(ctx).getModelElement(emitter(ctx, sparks()).updates().getFirst())), 0).frames(5)
                .type(text("vfx_trigger")).frames(5).key(GLFW.GLFW_KEY_ENTER).frames(5);
        wire(s, "beside the card", ctx -> {
            var card = ElementBounds.of(view(ctx).getModelElement(emitter(ctx, sparks()).initialize()));
            return new float[]{card.right() + card.width() * 0.15f, card.y() + 5};
        });
        s.frames(5).type(puffs()).frames(20).screenshot("a new one").key(GLFW.GLFW_KEY_ENTER).ticks(5);
        triggered(s, true);
        s.step("without a spawner", ctx -> equal(ctx, "spawners", 0, emitter(ctx, puffs()).sources().size()));
        choose(s, sparks(), TriggerBlock.class);
        s.click("what it sets off", ctx -> configurator(ctx, "photon.vfx.editor.sets_off").selfAndAllChildren().filter(Button.class::isInstance).findFirst().orElseThrow(), 0).frames(5)
                .screenshot("sets off");
        menu(s, puffs());
        triggered(s, false);
        wire(s, "over its card", ctx -> {
            var card = ElementBounds.of(view(ctx).getModelElement(emitter(ctx, puffs()).initialize()));
            return new float[]{card.centerX(), card.y() + card.height() * 0.7f};
        });
        s.ticks(5);
        triggered(s, true);
        s.click("the eye of the trigger", ctx -> inside(line(ctx, sparks(), TriggerBlock.class), EYE), 1).frames(5)
                .hover("the condition", ctx -> entry(ctx, text("vfx.port.only_when"))).frames(8)
                .screenshot("only when");
        menu(s, text("vfx.port.only_when"), text("photon.vfx.editor.source.chance"));
        s.ticks(3);
        put(s, "vfx.port.chance", 0, "0.15");
        s.ticks(60).screenshot("trigger");

        choose(s, sparks(), SetAttributeBlock.Color.class);
        s.click("where the color comes from", ctx -> inside(configurator(ctx, "vfx.attribute.color"), SOURCE), 0).frames(5);
        menu(s, text("photon.vfx.editor.source.parameter"), text("photon.vfx.editor.source.new_parameter"));
        s.ticks(10).screenshot("exposed")
                .step("nothing is wrong", ctx -> ctx.check("no warnings", view(ctx).getGraph().graphModel.getNodeModels().stream().allMatch(node -> view(ctx).getLoggedLevel(node) == null)))
                .teardown("close it", ctx -> {
                    ctx.mc().setScreen(null);
                    VfxTest.clean();
                });
    }

    private static String sparks() {
        return text("photon.vfx.template.sparks");
    }

    private static String puffs() {
        return text("photon.vfx.template.puffs");
    }

    private static void triggered(ScenarioBuilder s, boolean on) {
        s.step(on ? "it is triggered" : "it is not triggered", ctx -> ctx.check("a wire", emitter(ctx, puffs()).initialize().getInputsById().get(VFXContext.FLOW_IN).isConnected() == on));
    }

    /** Pulls a wire from the trigger. */
    private static void wire(ScenarioBuilder s, String where, Function<TestContext, float[]> place) {
        s.step("take the wire of the trigger", ctx -> {
            var from = ElementBounds.of(port(ctx, line(ctx, sparks(), TriggerBlock.class)));
            ctx.put("from", new float[]{from.centerX(), from.centerY()});
            ctx.put("to", place.apply(ctx));
            ctx.input().moveTo(from.centerX(), from.centerY());
            ctx.input().mouseDown(from.centerX(), from.centerY(), 0);
        }).frames(2);
        for (int i = 1; i <= 4; i++) {
            float share = i / 4f;
            s.step("on", ctx -> {
                float[] from = ctx.get("from"), to = ctx.get("to");
                ctx.input().dragTo(from[0] + (to[0] - from[0]) * share, from[1] + (to[1] - from[1]) * share, 0);
            }).frames(2);
        }
        s.step("let go " + where, ctx -> {
            float[] to = ctx.get("to");
            ctx.input().mouseUp(to[0], to[1], 0);
        }).frames(3);
    }

    private static void add(ScenarioBuilder s, String template, String picture) {
        s.click("the tool for emitters", ctx -> last(ctx, text("photon.vfx.editor.add_emitter")), 0).frames(5)
                .type(template).frames(20);
        if (picture != null) s.screenshot(picture);
        s.key(GLFW.GLFW_KEY_ENTER).frames(5)
                .step("it is there", ctx -> ctx.require("the emitter", emitter(ctx, template) != null));
    }

    private static void change(ScenarioBuilder s, String emitter, Class<?> module, String port, int field, String value) {
        choose(s, emitter, module);
        put(s, port, field, value);
    }

    private static void choose(ScenarioBuilder s, String emitter, Class<?> module) {
        s.clickAt("the module " + module.getSimpleName(), ctx -> {
            var at = ElementBounds.of(line(ctx, emitter, module));
            return new float[]{at.x() + at.width() * 0.2f, at.y() + Math.min(at.height() / 2, 5)};
        }, 0).frames(5);
    }

    private static NodeModel moduleOf(TestContext ctx, String emitter, Class<?> type) {
        var found = emitter(ctx, emitter).sections().stream().flatMap(section -> section.getBlocks().stream()).filter(block -> type.isInstance(VFXGraph.nodeOf(block))).findFirst();
        ctx.require("a module " + type.getSimpleName(), found.isPresent());
        return found.orElseThrow();
    }

    private static UIElement line(TestContext ctx, String emitter, Class<?> type) {
        return view(ctx).getModelElement(moduleOf(ctx, emitter, type));
    }

    private static UIElement port(TestContext ctx, UIElement row) {
        return ctx.query().where(element -> element.getClass().getSimpleName().equals("FlowPort") && row.isAncestorOf(element)).list().getFirst().element();
    }

    private static void put(ScenarioBuilder s, String port, int field, String value) {
        s.click("the field of " + port, ctx -> {
                    var row = configurator(ctx, port);
                    return ctx.query().type(TextField.class).visible().where(row::isAncestorOf).list().get(field).element();
                }, 0).frames(2)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL).type(value).key(GLFW.GLFW_KEY_ENTER).frames(3);
    }
}
