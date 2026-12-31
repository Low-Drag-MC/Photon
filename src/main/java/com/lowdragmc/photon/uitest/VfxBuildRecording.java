package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.gui.GradientColorConfigurator;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.GradientEditor;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scene;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.DockSlot;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.PanelLayout;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIRecording;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttractBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RepeatAroundBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VortexBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** A galaxy, made from an empty graph with the mouse and the keyboard. For 768x432 units of the gui: a window of 3840x2160 with a scale of 5. */
@LDLRegisterClient(name = "vfx_build", group = "photon_tools", registry = UIRecording.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxBuildRecording implements UIRecording {
    static final int PREVIEW = 404;
    private static final float[] VIEW = new float[4], GOAL = new float[4];
    private static Scene scene;
    private static boolean listens;

    @Override
    public void configure(ScenarioOptions options) {
        options.requiresWorld(true).scenarioTimeoutMs(900_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        open(s, "galaxy", () -> new VFXGraph(false), StylesheetManager.ORE_MERGED);
        room(s, 1.6f, 7.5f, 35, 24);
        String stars = named("Stars", "星星"), nebula = named("Nebula", "星云"), core = named("Core", "星核"), comets = named("Comets", "彗星"), light = named("Light", "灯光");
        s.take("build", options -> options.size(3840, 2160).keys(false).noPoster(), t -> {
            t.hold(600);
            mark(t, "swirl");
            add(t, template("swirl"));
            rest(t, 1200);
            place(t, template("swirl"), 24, 36);
            mark(t, "count");
            section(t, template("swirl"), InitializeContext.class, "name", stars, "capacity", "400000");
            value(t, stars, SpawnRateBlock.class, "50000");
            rest(t, 1500);
            mark(t, "fine");
            range(t, stars, SetAttributeBlock.Lifetime.class, "5", "7.5");
            range(t, stars, SetAttributeBlock.Size.class, "0.01", "0.04");
            rest(t, 900);
            mark(t, "arm");
            look(t, 1.5f, 12.5f, 35, 40);
            choose(t, stars, PositionShapeBlock.class, "vfx.port.shape", "vfx.shape.sphere");
            settings(t, stars, PositionShapeBlock.class, "center", "4.8", "radius", "0.3");
            rest(t, 1500);
            mark(t, "whirl");
            settings(t, stars, VortexBlock.class, "strength", "2.3", "pull", "0.4", "drag", "14");
            rest(t, 900);
            mark(t, "arms");
            module(t, stars, InitializeContext.class, "vfx_repeat_around");
            settings(t, stars, RepeatAroundBlock.class, "copies", "2");
            rest(t, 1500);
            mark(t, "scatter");
            module(t, stars, InitializeContext.class, "vfx_speed");
            settings(t, stars, SpeedBlock.class, "min", "0", "max", "20");
            module(t, stars, UpdateContext.class, "vfx_attract");
            settings(t, stars, AttractBlock.class, "strength", "5");
            rest(t, 1500);
            mark(t, "turbulence");
            settings(t, stars, TurbulenceBlock.class, "strength", "12", "frequency", "0.75", "octaves", "2");
            rest(t, 2500);
            mark(t, "colours");
            colours(t, stars);
            rest(t, 2500);
            mark(t, "nebula");
            copy(t, stars, nebula, 24);
            module(t, nebula, InitializeContext.class, "vfx_set_alpha");
            value(t, nebula, SetAttributeBlock.Alpha.class, "0.03");
            value(t, nebula, SpawnRateBlock.class, "400");
            range(t, nebula, SetAttributeBlock.Size.class, "1", "2.4");
            rest(t, 5000);
            rest(t, 2000);
            mark(t, "core");
            add(t, template("glow"));
            place(t, template("glow"), 24, 36);
            section(t, template("glow"), InitializeContext.class, "name", core);
            value(t, core, SetAttributeBlock.Size.class, "4");
            preset(t, core, "fire");
            rest(t, 1500);
            mark(t, "comets");
            copy(t, stars, comets, 24);
            value(t, comets, SpawnRateBlock.class, "4");
            value(t, comets, SetAttributeBlock.Size.class, "0.18");
            module(t, comets, UpdateContext.class, "photon.vfx.editor.leave_trail");
            t.frames(5);
            place(t, template("trail"), 24, 36);
            value(t, template("trail"), SetAttributeBlock.Size.class, "0.09");
            rest(t, 2000);
            mark(t, "light");
            add(t, template("light"));
            place(t, template("light"), 24, 36);
            section(t, template("light"), LightOutputContext.class, "range", "18");
            rest(t, 1500);
            mark(t, "tidy");
            t.click("tidy up", ctx -> last(ctx, text("photon.vfx.editor.arrange")), 0).frames(10);
            overview(t);
            rest(t, 2500);
            mark(t, "end");
            t.hold(500);
        });
        s.step("keep it", ctx -> VfxGalaxy.keep("galaxy", graph(ctx)));
        s.step("nothing is wrong", ctx -> ctx.log("problems: " + graph(ctx).graphModel.getNodeModels().stream().map(node -> view(ctx).getLoggedLevel(node)).filter(java.util.Objects::nonNull).toList()));
        s.teardown("stop", ctx -> {
            scene = null;
            VfxTest.clean();
        });
    }

    static String named(String en, String zh) {
        return Minecraft.getInstance().getLanguageManager().getSelected().startsWith("zh") ? zh : en;
    }

    // ---- the preview -------------------------------------------------------------------------

    /** Only the preview, at night, seen from {@code zoom} away at a point {@code high} up. */
    static void room(ScenarioBuilder s, float high, float zoom, float yaw, float pitch) {
        s.step("the preview is large", ctx -> {
            var docks = view(ctx).dockManager;
            var preview = view(ctx).getPreviewTool();
            docks.setLayouts(List.of(new PanelLayout(DockSlot.BOTTOM_RIGHT, 0, 0, PREVIEW, 394, false, List.of(preview.getToolId()), 0)));
            docks.getPanel(view(ctx).inspector).setDisplay(false);
            docks.getPanel(view(ctx).blackboard).setDisplay(false);
            preview.setNight(true);
            ctx.mc().options.showAutosaveIndicator().set(false);
            preview.setFloor(false);
            scene = preview.getStage().scene;
            System.arraycopy(new float[]{high, zoom, yaw, pitch}, 0, VIEW, 0, 4);
            System.arraycopy(VIEW, 0, GOAL, 0, 4);
            if (listens) return;
            listens = true;
            NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> drift());
        }).ticks(10);
    }

    private static void drift() {
        if (scene == null) return;
        for (int i = 0; i < 4; i++) VIEW[i] += (GOAL[i] - VIEW[i]) * 0.035f;
        scene.setCenter(new Vector3f(0.5f, VIEW[0], 0.5f));
        scene.setZoom(VIEW[1]);
        scene.setCameraYawAndPitch(VIEW[2], VIEW[3]);
    }

    /** Goes there by and by, while the film goes on. */
    static void look(ScenarioBuilder t, float high, float zoom, float yaw, float pitch) {
        t.step("look from there", ctx -> System.arraycopy(new float[]{high, zoom, yaw, pitch}, 0, GOAL, 0, 4));
    }

    // ---- gestures ----------------------------------------------------------------------------

    /** Blue at the ends of the arms, then violet, pink, orange and the light of the middle. */
    private static void colours(ScenarioBuilder t, String emitter) {
        t.click("its settings", ctx -> inside(rowOf(ctx, emitter, AttributeOverLifeBlock.class), BUTTON), 0).frames(8)
                .click("the gradient", ctx -> ((GradientColorConfigurator) setting(ctx, rowOf(ctx, emitter, AttributeOverLifeBlock.class), "vfx.port.gradient")).preview.getChildren().getFirst(), 0).frames(8);
        key(t, 1, "FFF0D8");
        key(t, 0.67f, 0.42f);
        key(t, 0.62f, "FF4FA0");
        key(t, 0.8f, "FF9A5C");
        t.hold(500).key(GLFW.GLFW_KEY_ESCAPE).frames(5)
                .click("its settings again", ctx -> inside(rowOf(ctx, emitter, AttributeOverLifeBlock.class), BUTTON), 0).frames(5);
    }

    private static void key(ScenarioBuilder t, float at, String colour) {
        t.clickAt("a colour at " + at, ctx -> onBar(ctx, at), 0).frames(4)
                .click("its number", ctx -> ctx.query().withClass("__color-selector_hex-configurator__").visible().list().getLast().element(), 0).frames(2)
                .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL).type("#ff" + colour).key(GLFW.GLFW_KEY_ENTER).frames(4);
    }

    /** Pulls a colour to another place. */
    private static void key(ScenarioBuilder t, float from, float to) {
        t.hoverAt("the colour at " + from, ctx -> onBar(ctx, from)).step("take it", ctx -> ctx.input().mouseDown(onBar(ctx, from)[0], onBar(ctx, from)[1], 0)).frames(4);
        for (int i = 1; i <= 24; i++) {
            float at = from + (to - from) * i / 24;
            t.step("on", ctx -> ctx.input().dragTo(onBar(ctx, at)[0], onBar(ctx, at)[1], 0)).frames(1);
        }
        t.step("let go", ctx -> ctx.input().mouseUp(onBar(ctx, to)[0], onBar(ctx, to)[1], 0)).frames(4);
    }

    private static float[] onBar(TestContext ctx, float at) {
        var rail = ElementBounds.of(ctx.query().withClass("__gradient-editor_color-rail__").visible().list().getLast().element());
        return new float[]{rail.x() + rail.width() * Math.clamp(at, 0.002f, 0.998f), rail.centerY()};
    }

    static void preset(ScenarioBuilder t, String emitter, String preset) {
        t.click("its settings", ctx -> inside(rowOf(ctx, emitter, AttributeOverLifeBlock.class), BUTTON), 0).frames(8)
                .click("the gradient", ctx -> ((GradientColorConfigurator) setting(ctx, rowOf(ctx, emitter, AttributeOverLifeBlock.class), "vfx.port.gradient")).preview.getChildren().getFirst(), 0).frames(8)
                .click("the ones there are", ctx -> ctx.query().type(GradientEditor.class).visible().list().getLast().as(GradientEditor.class).presets, 0).frames(5);
        menu(t, text("ldlib.gui.gradient.preset." + preset));
        t.hold(400).key(GLFW.GLFW_KEY_ESCAPE).frames(5)
                .click("its settings again", ctx -> inside(rowOf(ctx, emitter, AttributeOverLifeBlock.class), BUTTON), 0).frames(5);
    }

    /** Ctrl+D, and a name of its own for the copy. */
    private static void copy(ScenarioBuilder t, String emitter, String name, float x) {
        place(t, emitter, x, 36);
        t.clickAt("its title", ctx -> title(ctx, emitter), 0).frames(3).key(GLFW.GLFW_KEY_D, GLFW.GLFW_MOD_CONTROL).frames(8)
                .step("which is the copy", ctx -> {
                    var copy = emitters(ctx).stream().filter(other -> other.name().startsWith(emitter) && !other.name().equals(emitter)).findFirst();
                    ctx.require("a copy", copy.isPresent());
                    ctx.put("copy", copy.orElseThrow().name());
                });
        placeOf(t, ctx -> ctx.get("copy"), x, 36);
        var found = new ContextNodeModel[1];
        types(t, ctx -> line(ctx, found[0] = found[0] == null ? sectionOf(ctx, ctx.get("copy"), InitializeContext.class) : found[0]), "name", name);
    }

    private static void choose(ScenarioBuilder t, String emitter, Class<?> type, String option, String choice) {
        t.click("its settings", ctx -> inside(rowOf(ctx, emitter, type), BUTTON), 0).frames(8)
                .click("the choices", ctx -> setting(ctx, rowOf(ctx, emitter, type), option).inlineContainer, 0).frames(8)
                .click(choice, ctx -> {
                    var list = ctx.query().withClass("__selector_dialog__").visible().list().getLast().element();
                    return texts(list, text(choice)).getFirst();
                }, 0).frames(6)
                .click("its settings again", ctx -> inside(rowOf(ctx, emitter, type), BUTTON), 0).frames(5);
    }

    /** Where the film can cut. */
    static void mark(ScenarioBuilder t, String name) {
        t.step("MARK " + name, ctx -> { });
    }

    /** Nothing in the way of the picture for a while. */
    static void rest(ScenarioBuilder t, long millis) {
        t.hoverAt("aside", ctx -> new float[]{300, 330}).step("nothing is selected", ctx -> view(ctx).clearAllSelected()).hold(millis);
    }

    static String template(String id) {
        return text("photon.vfx.template." + id);
    }

    static void add(ScenarioBuilder t, String template) {
        t.click("the tool for emitters", ctx -> texts(view(ctx), text("photon.vfx.editor.add_emitter")).getFirst(), 0).frames(5)
                .type(template).hold(350).key(GLFW.GLFW_KEY_ENTER).frames(5)
                .step("it is there", ctx -> ctx.require("the emitter " + template, emitter(ctx, template) != null));
    }

    /** Has the card of the emitter that far from the corner of the canvas. */
    static void place(ScenarioBuilder t, String emitter, float x, float y) {
        placeOf(t, ctx -> emitter, x, y);
    }

    private static void placeOf(ScenarioBuilder t, Function<TestContext, String> emitter, float x, float y) {
        t.step("where it can be seen", ctx -> {
            var canvas = view(ctx).graphView;
            var card = view(ctx).getModelElement(emitter(ctx, emitter.apply(ctx)).initialize());
            canvas.centerOn(card.getPositionX() - canvas.getContentX() - x + canvas.getContentWidth() / 2 / canvas.getScale(),
                    card.getPositionY() - canvas.getContentY() - y + canvas.getContentHeight() / 2 / canvas.getScale());
        }).frames(5);
    }

    /** All of the cards beside the preview and above what the film writes. */
    static void overview(ScenarioBuilder t) {
        t.step("where they are", ctx -> {
            var canvas = view(ctx).graphView;
            float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
            for (var emitter : emitters(ctx)) {
                var card = view(ctx).getModelElement(emitter.initialize());
                float x = card.getPositionX() - canvas.getContentX(), y = card.getPositionY() - canvas.getContentY();
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x + card.getSizeWidth());
                bottom = Math.max(bottom, y + card.getSizeHeight());
            }
            float scale = Math.min(350 / (right - left), 316 / (bottom - top)), width = canvas.getContentWidth(), height = canvas.getContentHeight();
            ctx.put("to", new float[]{scale, (left + right) / 2 + (width / 2 - 182) / scale, (top + bottom) / 2 + (height / 2 - 170) / scale});
            ctx.put("from", new float[]{canvas.getScale(), canvas.getOffsetX() + width / 2 / canvas.getScale(), canvas.getOffsetY() + height / 2 / canvas.getScale()});
        });
        for (int i = 1; i <= 30; i++) {
            float share = i / 30f, way = share * share * (3 - 2 * share);
            t.step("on", ctx -> {
                float[] from = ctx.get("from"), to = ctx.get("to");
                view(ctx).graphView.setScale(from[0] + (to[0] - from[0]) * way);
                view(ctx).graphView.centerOn(from[1] + (to[1] - from[1]) * way, from[2] + (to[2] - from[2]) * way);
            }).frames(1);
        }
    }

    static void module(ScenarioBuilder t, String emitter, Class<? extends VFXContext> section, String module) {
        t.click("the plus of the section", ctx -> more(line(ctx, sectionOf(ctx, emitter, section))), 0).frames(5)
                .type(text(module)).hold(350).key(GLFW.GLFW_KEY_ENTER).frames(5);
    }

    private static ContextNodeModel sectionOf(TestContext ctx, String emitter, Class<? extends VFXContext> type) {
        return emitter(ctx, emitter).sections().stream().filter(section -> type.isInstance(VFXContext.of(section))).findFirst().orElseThrow();
    }

    /** The plus at the end of the line. */
    private static UIElement more(UIElement line) {
        return inside(line, EYE) != null ? plus(line) : line.selfAndAllChildren().filter(child -> child.hasClass(BUTTON)).reduce((first, second) -> second).orElseThrow();
    }

    static BlockNodeModel moduleOf(TestContext ctx, String emitter, Class<?> type) {
        var found = emitter(ctx, emitter).sections().stream().flatMap(section -> section.getBlocks().stream()).filter(block -> type.isInstance(VFXGraph.nodeOf(block))).findFirst();
        ctx.require("a module " + type.getSimpleName(), found.isPresent());
        return found.orElseThrow();
    }

    static UIElement rowOf(TestContext ctx, String emitter, Class<?> type) {
        return view(ctx).getModelElement(moduleOf(ctx, emitter, type));
    }

    /** Types over the value that is written on the module. */
    static void value(ScenarioBuilder t, String emitter, Class<?> type, String value) {
        t.click("the value", ctx -> inside(rowOf(ctx, emitter, type), VALUE), 0).frames(8)
                .type(value).hold(250).key(GLFW.GLFW_KEY_ENTER).frames(5)
                .click("the value again", ctx -> inside(rowOf(ctx, emitter, type), VALUE), 0).frames(5);
    }

    private static void field(ScenarioBuilder t, String emitter, Class<?> type, int index, String value) {
        t.click("field " + index, ctx -> {
            var row = rowOf(ctx, emitter, type);
            return ctx.query().type(TextField.class).visible().where(row::isAncestorOf).list().get(index).element();
        }, 0).frames(2).key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL).type(value).key(GLFW.GLFW_KEY_ENTER).frames(3);
    }

    static void range(ScenarioBuilder t, String emitter, Class<?> type, String from, String to) {
        t.click("the value", ctx -> inside(rowOf(ctx, emitter, type), VALUE), 0).frames(8);
        field(t, emitter, type, 0, from);
        field(t, emitter, type, 1, to);
        t.click("the value again", ctx -> inside(rowOf(ctx, emitter, type), VALUE), 0).frames(5);
    }

    static void settings(ScenarioBuilder t, String emitter, Class<?> type, String... values) {
        types(t, ctx -> rowOf(ctx, emitter, type), values);
    }

    static void section(ScenarioBuilder t, String emitter, Class<? extends VFXContext> type, String... values) {
        // its name may be what changes
        var found = new ContextNodeModel[1];
        types(t, ctx -> line(ctx, found[0] = found[0] == null ? sectionOf(ctx, emitter, type) : found[0]), values);
    }

    private static UIElement line(TestContext ctx, ContextNodeModel section) {
        var element = view(ctx).getModelElement(section);
        // the card stands for the start of its emitter, which has a line of its own in it
        return !(VFXContext.of(section) instanceof InitializeContext) ? element : texts(element, VFXContext.of(section).getDisplayName().getString()).getFirst().getParent().getParent();
    }

    private static void types(ScenarioBuilder t, Function<TestContext, UIElement> row, String... values) {
        t.click("its settings", ctx -> inside(row.apply(ctx), BUTTON), 0).frames(8);
        for (int i = 0; i < values.length; i += 2) {
            var port = "vfx.port." + values[i];
            t.click(port, ctx -> typing(ctx, setting(ctx, row.apply(ctx), port)), 0).frames(2)
                    .key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL).type(values[i + 1]).key(GLFW.GLFW_KEY_ENTER).hold(200);
        }
        t.click("its settings again", ctx -> inside(row.apply(ctx), BUTTON), 0).frames(8);
    }
}
