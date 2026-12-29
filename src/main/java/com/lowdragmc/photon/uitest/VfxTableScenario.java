package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ElementRef;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.gui.ParticleTable;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.client.vfx.runtime.VFXProbe;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.client.resources.language.I18n;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Particles as numbers: what is read back, and the table it is shown in. */
@LDLRegisterClient(name = "vfx_table", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxTableScenario implements UIScenario {
    private static final int ROWS = 64;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> {
            LightTestConfig.selectShaderPack(null);
            VfxTest.glError();
        });
        readBack(s);
        table(s);
        inspector(s);
        s.step("no error", ctx -> ctx.check("in OpenGL", VfxTest.glError() == 0)).teardown("clean up", ctx -> {
            VfxSim sim = ctx.get("sim");
            if (sim != null) sim.close();
            FXEditor editor = ctx.get("editor");
            if (editor != null) editor.closeCurrentProject(false, null);
            VfxTest.clean();
            LightTestConfig.restore();
        });
    }

    // ---- reading back ------------------------------------------------------------------------

    private static void readBack(ScenarioBuilder s) {
        s.step("a few particles", ctx -> {
            var sim = ctx.put("sim", new VfxSim(graph -> burst(graph, 50, 40)));
            probe(ctx, sim).request();
            sim.run(0.1);
        }).frames(6).step("all of them, as they are", ctx -> {
            var sim = ctx.<VfxSim>get("sim");
            var sample = ctx.<VFXProbe.Sample>get("sample");
            ctx.require("an answer", sample != null);
            ctx.check("alive", sample.alive() == 40, 40, sample.alive());
            same(ctx, sim, sample, 40);
            ctx.put("before", sample);
            ctx.<VFXProbe>get("probe").close();
            ctx.<VFXProbe>get("probe").request();
            sim.close();
        }).frames(3).step("more than there are rows for", ctx -> {
            var sim = ctx.put("sim", new VfxSim(graph -> burst(graph, 5000, 3000)));
            probe(ctx, sim).request();
            sim.run(0.1);
        }).frames(6).step("some of them", ctx -> {
            var sample = ctx.<VFXProbe.Sample>get("sample");
            ctx.check("alive", sample.alive() == 3000, 3000, sample.alive());
            int rows = sample.rows().size();
            ctx.check("not too few", rows > ROWS / 4 && rows <= ROWS, "%s to %s".formatted(ROWS / 4, ROWS), rows);
            same(ctx, ctx.get("sim"), sample, rows);
            ctx.put("before", sample);
            ctx.<VFXProbe>get("probe").request();
            ctx.<VFXProbe>get("probe").request();
            ctx.<VfxSim>get("sim").run(0.2);
        }).frames(6).step("the same ones later on", ctx -> {
            var sample = ctx.<VFXProbe.Sample>get("sample");
            ctx.check("another answer", sample != ctx.get("before"));
            var before = slots(ctx.get("before"));
            ctx.check("their slots", before.equals(slots(sample)), before, slots(sample));
            ctx.<VfxSim>get("sim").instance.reset(1);
            ctx.put("before", sample);
            ctx.<VFXProbe>get("probe").request();
            ctx.<VfxSim>get("sim").instance.reset(2);
        }).frames(6).step("nothing of before a restart", ctx -> {
            ctx.check("no news", ctx.get("sample") == ctx.get("before"));
            ctx.<VFXProbe>get("probe").close();
            ctx.<VfxSim>get("sim").close();
        });
        s.step("nothing alive", ctx -> {
            var sim = ctx.put("sim", new VfxSim(graph -> burst(graph, 50, 0)));
            probe(ctx, sim).request();
            sim.run(0.1);
        }).frames(6).step("no rows", ctx -> {
            var sample = ctx.<VFXProbe.Sample>get("sample");
            ctx.check("none", sample.alive() == 0 && sample.rows().isEmpty(), 0, sample.alive());
            ctx.<VFXProbe>get("probe").close();
        });
    }

    private static void burst(VFXGraph graph, int capacity, int count) {
        var system = graph.system().capacity(capacity);
        system.spawn(SpawnBurstBlock.class).input("count", (float) count);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 10f);
        system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-1), new Vector3f(1));
        system.start(SetAttributeBlock.Color.class).input("value", new Vector4f(1, 0.5f, 0.25f, 1));
        system.output(QuadOutputContext.class);
    }

    private static VFXProbe probe(TestContext ctx, VfxSim sim) {
        return ctx.put("probe", new VFXProbe(sim.instance, 0, ROWS, sample -> ctx.put("sample", sample)));
    }

    private static List<Integer> slots(VFXProbe.Sample sample) {
        return sample.rows().stream().map(VFXProbe.Row::slot).toList();
    }

    private static void same(TestContext ctx, VfxSim sim, VFXProbe.Sample sample, int count) {
        var particles = sim.particles().stream().collect(Collectors.toMap(VfxSim.Particle::slot, particle -> particle));
        ctx.check("one row each", new HashSet<>(slots(sample)).size() == count && sample.rows().size() == count, count, sample.rows().size());
        for (var row : sample.rows()) {
            var particle = particles.get(row.slot());
            ctx.require("a living one", particle != null);
            for (var attribute : sample.layout().attributes()) {
                for (int i = 0; i < attribute.words(); i++) {
                    float expected = particle.get(attribute.name(), i), actual = row.number(sample.layout(), attribute, i);
                    if (expected != actual) ctx.check(attribute.name(), false, expected, actual);
                }
            }
        }
    }

    // ---- the table ---------------------------------------------------------------------------

    private static void table(ScenarioBuilder s) {
        VfxEditing.open(s, "two emitters", () -> {
            var graph = new VFXGraph(false);
            var sparks = graph.system().named("sparks").capacity(400);
            sparks.spawn(SpawnRateBlock.class).input("rate", 60f);
            sparks.start(SetAttributeBlock.Lifetime.class).between(0.5f, 2f);
            sparks.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-1, 2, -1), new Vector3f(1, 4, 1));
            sparks.start(SetAttributeBlock.Color.class).between(new Vector4f(1, 0.2f, 0, 1), new Vector4f(1, 1, 0.4f, 1));
            sparks.output(QuadOutputContext.class);
            var broken = graph.system().named("broken").capacity(20);
            broken.spawn(SpawnBurstBlock.class).input("count", 5f);
            broken.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
            broken.start(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("zero:FLOAT", "size:FLOAT", "size = sqrt(-1.0 - zero);"));
            broken.output(QuadOutputContext.class);
            graph.arrange();
            return graph;
        });
        s.step("no table yet", ctx -> ctx.check("hidden", table(ctx).sample() == null));
        KilaUiTestKit.clickOn(s, "the button for it", ctx -> ctx.query().withClass("__vfx-editor_table-button__").visible().list().getFirst().element());
        s.waitUntil("it has rows", ctx -> table(ctx).sample() != null && table(ctx).sample().rows().size() > 10)
                .frames(3).screenshot("table")
                .step("numbers in sight", ctx -> {
                    var rows = ElementBounds.of(VfxEditing.inside(table(ctx), "__vfx-table_rows__"));
                    var seen = ElementBounds.of(VfxEditing.inside(table(ctx), "__scroller_view_view-port__"));
                    ctx.check("room for them", seen.height() > 50 && rows.y() >= seen.y() - 1 && rows.width() > 100, rows, seen);
                })
                .step("pause", ctx -> view(ctx).getPreviewTool().setPaused(true)).ticks(12)
                // the first one only goes to the end of the tick it was in
                .step("to a full tick", ctx -> view(ctx).getPreviewTool().step()).ticks(8)
                .step("it stands still", ctx -> ctx.put("age", ages(ctx))).ticks(8)
                .step("still", ctx -> ctx.check("the same ages", ages(ctx).equals(ctx.get("age")), ctx.get("age"), ages(ctx)))
                .screenshot("paused");
        KilaUiTestKit.clickOn(s, "one tick further", ctx -> view(ctx).getPreviewTool().getBar().getStepButton());
        s.ticks(8).step("a tick older", ctx -> {
            var before = ctx.<Map<Float, Float>>get("age");
            // the others may have died
            var youngest = before.keySet().stream().max(Float::compare).orElseThrow();
            float passed = ages(ctx).get(youngest) - before.get(youngest);
            ctx.check("by 1/20 s", Math.abs(passed - 0.05) < 1e-4, 0.05, passed);
            ctx.check("and stands still again", view(ctx).getPreviewTool().isPaused());
        });
        for (var order : List.of("up", "down")) {
            s.clickAt("the age", ctx -> age(ctx), 0).frames(3).step("in order, " + order, ctx -> {
                var ages = column(ctx, "age");
                boolean sorted = true;
                for (int i = 1; i < ages.size(); i++) sorted &= order.equals("up") ? ages.get(i) >= ages.get(i - 1) : ages.get(i) <= ages.get(i - 1);
                ctx.check("sorted", sorted, order, ages);
            });
        }
        s.screenshot("sorted")
                .clickAt("the age again", ctx -> age(ctx), 0).frames(3)
                .step("select the other emitter", ctx -> VfxEditing.select(ctx, List.of(VfxEditing.emitter(ctx, "broken").initialize())))
                .waitUntil("the table follows", ctx -> table(ctx).sample() != null && table(ctx).sample().alive() == 5)
                .step("and back", ctx -> VfxEditing.select(ctx, List.of(VfxEditing.emitter(ctx, "sparks").initialize())))
                .waitUntil("again", ctx -> table(ctx).sample() != null && table(ctx).sample().rows().size() > 10)
                .step("by slot again", ctx -> {
                    var slots = column(ctx, "#");
                    ctx.check("sorted", slots.equals(slots.stream().sorted().toList()), "by slot", slots);
                    ctx.check("as many lines", slots.size() == table(ctx).sample().rows().size());
                });
        s.click("the emitters", ctx -> VfxEditing.inside(table(ctx), "__vfx-table_systems__"), 0).frames(3)
                .step("find the other one", ctx -> {
                    var found = ctx.query().withText("broken").visible().list();
                    var at = ElementBounds.of(found.getLast().element());
                    ctx.put("at", new float[]{at.centerX(), at.centerY()});
                })
                .clickAt("the other one", ctx -> ctx.get("at"), 0)
                .step("play", ctx -> view(ctx).getPreviewTool().setPaused(false))
                .waitUntil("its particles", ctx -> table(ctx).sample() != null && table(ctx).sample().alive() == 5)
                .frames(3).screenshot("broken")
                .step("what is wrong with them", ctx -> {
                    var sample = table(ctx).sample();
                    ctx.check("a size that is no number", sample.rows().stream().allMatch(row -> Float.isNaN(row.number(sample.layout(), VFXAttributes.SIZE, 0))));
                    ctx.check("said so", table(ctx).text().contains("NaN"), "NaN", table(ctx).text());
                })
                .click("copy it", ctx -> VfxEditing.inside(table(ctx), VfxEditing.BUTTON), 0)
                .step("as text", ctx -> {
                    var copied = ctx.mc().keyboardHandler.getClipboard();
                    ctx.check("lines", copied.startsWith("#\t") && copied.split("\n").length == 6, 6, copied);
                })
                .step("start over", ctx -> view(ctx).loadGraph(view(ctx).getGraph())).ticks(20)
                .step("still there", ctx -> ctx.check("shown", table(ctx).isDisplayed() && table(ctx).sample().alive() == 5));
    }

    private static VFXGraphView view(TestContext ctx) {
        return VfxEditing.view(ctx);
    }

    private static ParticleTable table(TestContext ctx) {
        return view(ctx).getParticleTable();
    }

    /** By particle ID. */
    private static Map<Float, Float> ages(TestContext ctx) {
        var sample = table(ctx).sample();
        return sample.rows().stream().collect(Collectors.toMap(row -> row.number(sample.layout(), VFXAttributes.PARTICLE_ID, 0),
                row -> row.number(sample.layout(), VFXAttributes.AGE, 0)));
    }

    private static List<Float> column(TestContext ctx, String name) {
        var lines = table(ctx).text().split("\n");
        int column = List.of(lines[0].split("\t")).indexOf(name);
        var numbers = new ArrayList<Float>();
        for (int i = 1; i < lines.length; i++) numbers.add(Float.parseFloat(lines[i].split("\t")[column]));
        return numbers;
    }

    private static float[] age(TestContext ctx) {
        float[] at = table(ctx).headerOf("age");
        ctx.require("a column for it", at != null);
        return at;
    }

    // ---- in the FX editor --------------------------------------------------------------------

    private static void inspector(ScenarioBuilder s) {
        s.step("close it", ctx -> ctx.mc().setScreen(null))
                .openModularUI("photon editor", ctx -> new ModularUI(UI.of(
                        EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("a fountain", ctx -> {
                    var emitter = VfxTest.emitter(VfxTest.graph("table", graph -> {
                        var system = graph.system().named("fountain").capacity(500);
                        system.spawn(SpawnRateBlock.class).input("rate", 100f);
                        system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-1, 3, -1), new Vector3f(1, 3, 1));
                        system.output(QuadOutputContext.class);
                    }));
                    var project = new FXProject();
                    project.getFx().getFxData().objects().add(emitter);
                    var editor = KilaUiTestKit.editor(ctx);
                    editor.loadProject(project, null);
                    ctx.put("editor", editor);
                    ctx.put("emitter", emitter);
                })
                .frames(20)
                .step("select it", ctx -> KilaUiTestKit.editor(ctx).inspectorView.inspect(ctx.<VFXEmitter>get("emitter"), null, null))
                .waitUntil("it says how many there are", ctx -> button(ctx) != null)
                .frames(5);
        KilaUiTestKit.clickOn(s, "how many", VfxTableScenario::button);
        s.waitUntil("a table", ctx -> opened(ctx) != null && opened(ctx).sample() != null && opened(ctx).sample().alive() > 20)
                .frames(5).screenshot("in the editor")
                .step("of what plays there", ctx -> ctx.check("has ages", opened(ctx).sample().layout().attributes().stream()
                        .anyMatch(attribute -> attribute == VFXAttributes.AGE && attribute.type() == GlslType.FLOAT)));
        KilaUiTestKit.clickOn(s, "something else", ctx -> KilaUiTestKit.label(ctx, I18n.get("ParticleConfig.duration")));
        s.step("it stays open", ctx -> ctx.check("open", opened(ctx) != null));
        KilaUiTestKit.clickOn(s, "close", ctx -> KilaUiTestKit.label(ctx, I18n.get("photon.vfx.table.close")));
        s.step("gone", ctx -> ctx.check("closed", opened(ctx) == null));
    }

    private static UIElement button(TestContext ctx) {
        var pattern = I18n.get("photon.vfx.config.particles.count", "§").replace("§", "\\d+");
        return ctx.query().type(TextElement.class).visible().list().stream().filter(ref -> ref.text() != null && ref.text().matches(pattern))
                .map(ElementRef::element).findFirst().orElse(null);
    }

    private static ParticleTable opened(TestContext ctx) {
        return ctx.query().type(ParticleTable.class).where(table -> table.getFirstAncestorOfType(Dialog.class) != null).list().stream()
                .map(ref -> (ParticleTable) ref.element()).findFirst().orElse(null);
    }
}
