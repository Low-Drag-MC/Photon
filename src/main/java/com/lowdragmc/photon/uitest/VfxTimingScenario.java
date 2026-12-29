package com.lowdragmc.photon.uitest;

import static com.lowdragmc.photon.uitest.VfxEditing.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.uitest.input.Keys;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.gui.TimingTool;
import java.util.function.Function;
import org.joml.Vector2f;

/** When the emitters of a graph do something, seen and dragged as bars. */
@LDLRegisterClient(name = "vfx_timing", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxTimingScenario implements UIScenario {
    private static VFXGraph graph() {
        var graph = new VFXGraph(false);
        var flash = graph.system().named("Flash");
        flash.spawn(SpawnBurstBlock.class).input("count", 5f).input("time", 0.2f);
        flash.start(SetAttributeBlock.Lifetime.class).input("value", 0.4f);
        flash.output(QuadOutputContext.class);
        var smoke = graph.system().named("Smoke");
        smoke.spawner().option(SpawnContext.RUNS, SpawnContext.ONCE).input(SpawnContext.DELAY_BEFORE, 0.5f).input(SpawnContext.DURATION, 1f);
        smoke.spawn(SpawnRateBlock.class).input("rate", 50f);
        smoke.start(SetAttributeBlock.Lifetime.class).between(0.5f, 1.5f);
        smoke.output(QuadOutputContext.class);
        var sparks = graph.system().named("Sparks");
        sparks.spawner().option(SpawnContext.RUNS, SpawnContext.AGAIN).input(SpawnContext.DURATION, 0.25f).input(SpawnContext.DELAY_AFTER, 0.5f);
        sparks.spawn(SpawnRateBlock.class).input("rate", 40f);
        sparks.start(SetAttributeBlock.Lifetime.class).input("value", 0.3f);
        sparks.output(QuadOutputContext.class);
        var steam = graph.system().named("Steam");
        steam.spawn(SpawnRateBlock.class).input("rate", 10f);
        steam.output(QuadOutputContext.class);
        graph.system().named("Bang").on("bang").output(QuadOutputContext.class);
        return graph;
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxEditing.open(s, "timing", VfxTimingScenario::graph, StylesheetManager.ORE_MERGED);
        s.step("tidy up", ctx -> view(ctx).arrange()).ticks(3);
        click(s, "__vfx-editor_timing-button__");
        s.ticks(10).screenshot("bars")
                .step("a row for each", ctx -> {
                    for (var name : new String[]{"Flash", "Smoke", "Sparks", "Steam"}) ctx.check(name, at(ctx, name, "start") != null || name.equals("Flash"));
                    ctx.check("room for all of the smoke", timing(ctx).getLength() > 3, "> 3", timing(ctx).getLength());
                    ctx.check("nothing to move for an event", at(ctx, "Bang", "start") == null);
                });
        drag(s, "Smoke", "start", 0.5f);
        s.step("it starts later", ctx -> near(ctx, "delay", 1, spawn(ctx, "Smoke", SpawnContext.DELAY_BEFORE), 0.03)).screenshot("later");
        drag(s, "Smoke", "end", 0.75f);
        s.step("it goes on for longer", ctx -> near(ctx, "duration", 1.75, spawn(ctx, "Smoke", SpawnContext.DURATION), 0.03));
        drag(s, "Smoke", "life", -0.5f);
        s.step("it is gone sooner", ctx -> near(ctx, "longest life", 1, number(node(ctx, "Smoke", SetAttributeBlock.Lifetime.class), "b"), 0.03));
        drag(s, "Sparks", "again", 0.5f);
        s.step("a longer pause", ctx -> near(ctx, "pause", 1, spawn(ctx, "Sparks", SpawnContext.DELAY_AFTER), 0.03));
        drag(s, "Flash", "burst", 0.3f);
        s.step("a later flash", ctx -> near(ctx, "its moment", 0.5, number(node(ctx, "Flash", SpawnBurstBlock.class), "time"), 0.03));
        for (int i = 0; i < 5; i++) s.step("undo", ctx -> view(ctx).getHistoryStack().undo()).ticks(2);
        s.step("each was one step", ctx -> {
            near(ctx, "the delay as before", 0.5, spawn(ctx, "Smoke", SpawnContext.DELAY_BEFORE), 1e-4);
            near(ctx, "the flash as before", 0.2, number(node(ctx, "Flash", SpawnBurstBlock.class), "time"), 1e-4);
        });
        press(s, "the steam", ctx -> at(ctx, "Steam", "start"), Keys.MOUSE_RIGHT);
        menu(s, "Once");
        s.ticks(5).step("it ends now", ctx -> {
            ctx.check("once", ((SpawnContext) VFXContext.of(emitter(ctx, "Steam").sources().getFirst())).runs().equals(SpawnContext.ONCE));
            ctx.check("where one sees it", at(ctx, "Steam", "end") != null);
        }).screenshot("ends");
        s.step("hold it", ctx -> view(ctx).getPreviewTool().setPaused(true));
        press(s, "the ruler", ctx -> timing(ctx).placeOf(timing(ctx).getLength() / 2), Keys.MOUSE_LEFT);
        s.ticks(20).step("it plays from there", ctx -> near(ctx, "half of it", timing(ctx).getLength() / 2, view(ctx).getPreviewTool().seconds(), 0.1));
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static void press(ScenarioBuilder s, String what, Function<TestContext, Vector2f> place, int button) {
        s.step("over " + what, ctx -> {
            var at = ctx.put("at", place.apply(ctx));
            ctx.input().moveTo(at.x, at.y);
        }).frames(2).step("press " + what, ctx -> ctx.input().mouseDown(ctx.<Vector2f>get("at").x, ctx.<Vector2f>get("at").y, button)).frames(2)
                .step("let go", ctx -> ctx.input().mouseUp(ctx.<Vector2f>get("at").x, ctx.<Vector2f>get("at").y, button)).frames(5);
    }

    private static float pixels(TestContext ctx, float seconds) {
        return timing(ctx).placeOf(seconds).x - timing(ctx).placeOf(0).x;
    }

    private static void drag(ScenarioBuilder s, String emitter, String part, float by) {
        s.step("over the " + part + " of " + emitter, ctx -> {
                    var from = at(ctx, emitter, part);
                    ctx.put("from", from);
                    ctx.input().moveTo(from.x, from.y);
                }).frames(2)
                .step("take it", ctx -> {
                    var from = ctx.<Vector2f>get("from");
                    ctx.input().mouseDown(from.x, from.y, Keys.MOUSE_LEFT);
                }).frames(2);
        for (int i = 1; i <= 3; i++) {
            float share = i / 3f;
            s.step("on", ctx -> {
                var from = ctx.<Vector2f>get("from");
                ctx.input().dragTo(from.x + pixels(ctx, by * share), from.y, Keys.MOUSE_LEFT);
            }).ticks(2);
        }
        s.step("let go", ctx -> {
            var from = ctx.<Vector2f>get("from");
            ctx.input().mouseUp(from.x + pixels(ctx, by), from.y, Keys.MOUSE_LEFT);
        }).ticks(6);
    }

    private static TimingTool timing(TestContext ctx) {
        return view(ctx).getTimingTool();
    }

    private static Vector2f at(TestContext ctx, String emitter, String part) {
        return timing(ctx).placeOf(emitter(ctx, emitter).initialize().getUid(), part);
    }

    private static NodeModel node(TestContext ctx, String emitter, Class<? extends VFXBlock> type) {
        return emitter(ctx, emitter).sections().stream().flatMap(section -> section.getBlocks().stream())
                .filter(block -> type.isInstance(VFXGraph.nodeOf(block))).findFirst().orElseThrow();
    }

    private static float spawn(TestContext ctx, String emitter, String input) {
        return number(emitter(ctx, emitter).sources().getFirst(), input);
    }

    private static float number(NodeModel node, String input) {
        return ((Number) node.getInputsById().get(input).getEmbeddedValue().getValue()).floatValue();
    }
}
