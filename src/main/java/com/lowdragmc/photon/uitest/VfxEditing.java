package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Menu;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphViewPreferences;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.Model;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** The hands and eyes of the scenarios that use the editor of a VFX graph. */
final class VfxEditing {
    static final String EYE = "__vfx-editor_eye__", SOURCE = "__vfx-editor_source__", NODES = "__vfx-editor_nodes__";
    static final String BUTTON = "__vfx-editor_button__", VALUE = "__vfx-editor_value__", NAME = "__vfx-editor_name__";
    static final String UNDO = "__node-graph-view_header-undo__", REDO = "__node-graph-view_header-redo__";

    private VfxEditing() {
    }

    static void open(ScenarioBuilder s, String preset, ResourceLocation... themes) {
        open(s, preset, () -> VFXPresets.all().get(preset).get(), themes);
    }

    static void open(ScenarioBuilder s, String name, Supplier<VFXGraph> graph, ResourceLocation... themes) {
        s.step("nobody was here before", ctx -> GraphViewPreferences.put(VFXGraph.class, GraphViewPreferences.Entry.DEFAULTS));
        again(s, name, graph, themes);
    }

    static void again(ScenarioBuilder s, String preset) {
        again(s, preset, () -> VFXPresets.all().get(preset).get());
    }

    /** With the panels as they were left. */
    static void again(ScenarioBuilder s, String name, Supplier<VFXGraph> graph, ResourceLocation... themes) {
        s.openModularUI(name, ctx -> {
                    var view = new GraphEditorView(VFXGraphResource.INSTANCE.getGraphViewFactory());
                    view.layout(layout -> layout.widthPercent(100).heightPercent(100));
                    view.loadGraph(graph.get(), tag -> { });
                    ctx.put("view", view);
                    return new ModularUI(UI.of(view, themes)).shouldCloseOnEsc(false);
                })
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                // kernels the driver has never seen take it seconds
                .timeoutMs(30_000).ticks(20);
    }

    // ---- hands -------------------------------------------------------------------------------

    static void click(ScenarioBuilder s, String button) {
        s.click(button, ctx -> ctx.query().withClass(button).visible().list().getFirst().element(), 0).frames(3);
    }

    static void twice(ScenarioBuilder s, String what, Function<TestContext, UIElement> element) {
        s.step("find " + what, ctx -> {
                    var at = ElementBounds.of(element.apply(ctx));
                    ctx.put("at", new float[]{at.centerX(), at.centerY()});
                })
                .hoverAt(what, ctx -> ctx.get("at"));
        for (int i = 0; i < 2; i++) {
            s.step("press " + what, ctx -> ctx.input().mouseDown(ctx.<float[]>get("at")[0], ctx.<float[]>get("at")[1], 0))
                    .step("release " + what, ctx -> ctx.input().mouseUp(ctx.<float[]>get("at")[0], ctx.<float[]>get("at")[1], 0));
        }
    }

    /** Goes down an open menu and clicks what is at the end. */
    static void menu(ScenarioBuilder s, String... path) {
        for (int i = 0; i < path.length; i++) {
            var entry = path[i];
            Function<TestContext, UIElement> find = ctx -> entry(ctx, entry);
            if (i == path.length - 1) s.click(entry, find, 0);
            else s.hover(entry, find).frames(5);
        }
        s.frames(5);
    }

    static UIElement entry(TestContext ctx, String text) {
        var found = ctx.query().type(TextElement.class).visible().where(element -> ((TextElement) element).getText().getString().equals(text)
                && element.getFirstAncestorOfType(Menu.class) != null).list();
        ctx.require("the menu has " + text, !found.isEmpty());
        var entry = found.getLast().element();
        var at = ElementBounds.of(entry);
        var window = ctx.mc().getWindow();
        ctx.require("it is on the screen: " + at, at.x() >= 0 && at.y() >= 0 && at.right() <= window.getGuiScaledWidth() && at.bottom() <= window.getGuiScaledHeight());
        return entry;
    }

    /** Chooses where the only value of the module that is shown comes from. */
    static void source(ScenarioBuilder s, String... path) {
        s.click("the source", ctx -> {
            var row = configurator(ctx, "vfx.port.drag");
            return inside(row, SOURCE);
        }, 0).frames(5);
        var texts = new String[path.length];
        for (int i = 0; i < path.length; i++) texts[i] = text(path[i]);
        menu(s, texts);
    }

    // ---- eyes --------------------------------------------------------------------------------

    static void apart(TestContext ctx) {
        var cards = emitters(ctx).stream().map(emitter -> view(ctx).getModelElement(emitter.initialize())).map(ElementBounds::of).toList();
        for (int i = 0; i < cards.size(); i++) {
            for (int j = i + 1; j < cards.size(); j++) {
                ElementBounds a = cards.get(i), b = cards.get(j);
                boolean over = a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom();
                ctx.check("%s and %s".formatted(emitters(ctx).get(i).name(), emitters(ctx).get(j).name()), !over, "apart", a + " " + b);
            }
        }
    }

    /** Nothing on the screen is the key of a text that is missing. */
    static void translated(TestContext ctx) {
        var keys = ctx.query().type(TextElement.class).visible().list().stream().map(found -> ((TextElement) found.element()).getText().getString())
                .filter(text -> text.matches("(photon|vfx|VFX\\w+)(\\.\\w+)+|vfx_\\w+")).toList();
        ctx.check("every text is there", keys.isEmpty(), List.of(), keys);
    }

    static String text(String key) {
        return Component.translatable(key).getString();
    }

    static UIElement last(TestContext ctx, String text) {
        var found = ctx.query().withText(text).visible().list();
        ctx.require("there is " + text, !found.isEmpty());
        return found.getLast().element();
    }

    /** Whether a text in there is all as {@code pattern} says. */
    static boolean line(UIElement around, String pattern) {
        return around.selfAndAllChildren().anyMatch(child -> child instanceof TextElement label && label.getText().getString().matches(pattern));
    }

    static List<UIElement> texts(UIElement around, String text) {
        var found = new ArrayList<UIElement>();
        for (var child : around.getChildren()) {
            if (child instanceof TextElement label && label.getText().getString().equals(text)) found.add(child);
            found.addAll(texts(child, text));
        }
        return found;
    }

    static UIElement inside(UIElement around, String style) {
        if (around.hasClass(style)) return around;
        for (var child : around.getChildren()) {
            var found = inside(child, style);
            if (found != null) return found;
        }
        return null;
    }

    /** The button left of the eye. */
    static UIElement plus(UIElement row) {
        var eye = inside(row, EYE);
        return eye.getParent().getChildren().get(eye.getParent().getChildren().indexOf(eye) - 1);
    }

    static Configurator configurator(TestContext ctx, String label) {
        var found = ctx.query().type(Configurator.class).visible().where(row -> ((Configurator) row).label.getText().getString().startsWith(text(label))).list();
        ctx.require("a row for " + text(label), !found.isEmpty());
        return (Configurator) found.getLast().element();
    }

    /** Has the inspector scroll to the row of a setting. */
    static void reveal(TestContext ctx, String label) {
        var row = configurator(ctx, label);
        row.getFirstAncestorOfType(ScrollerView.class).scrollToChild(row);
    }

    static TextField field(TestContext ctx, String label) {
        var row = configurator(ctx, label);
        return (TextField) ctx.query().type(TextField.class).where(field -> row.isAncestorOf(field)).list().getFirst().element();
    }

    /** What {@code row} of a card shows below it for one of its settings. */
    static Configurator setting(TestContext ctx, UIElement row, String label) {
        var found = ctx.query().type(Configurator.class).visible().where(element -> row.isAncestorOf(element)
                && ((Configurator) element).label.getText().getString().startsWith(text(label))).list();
        ctx.require(text(label) + " in the card", !found.isEmpty());
        return (Configurator) found.getFirst().element();
    }

    static UIElement typing(TestContext ctx, UIElement around) {
        return ctx.query().type(TextField.class).where(around::isAncestorOf).list().getFirst().element();
    }

    static void select(TestContext ctx, List<? extends Model> models) {
        view(ctx).batchSelection(() -> {
            view(ctx).clearAllSelected();
            models.forEach(view(ctx)::addSelected);
        });
    }

    static float[] above(UIElement row) {
        var at = ElementBounds.of(row);
        return new float[]{at.centerX(), at.y() + at.height() * 0.2f};
    }

    static float[] title(TestContext ctx, String emitter) {
        var at = ElementBounds.of(view(ctx).getModelElement(emitter(ctx, emitter).initialize()));
        return new float[]{at.centerX(), at.y() + at.width() * 0.05f};
    }

    static void equal(TestContext ctx, String what, Object expected, Object actual) {
        boolean same = expected instanceof Number a && actual instanceof Number b ? Math.abs(a.doubleValue() - b.doubleValue()) < 1e-6 : Objects.equals(expected, actual);
        ctx.check(what, same, expected, actual);
    }

    static List<Emitter> emitters(TestContext ctx) {
        return VFXOutline.of(graph(ctx)).emitters();
    }

    static Emitter emitter(TestContext ctx, String name) {
        return emitters(ctx).stream().filter(emitter -> emitter.name().equals(name)).findFirst().orElse(null);
    }

    /** @param name null for the first that has nodes of its own */
    static BlockNodeModel module(TestContext ctx, String emitter, String name) {
        for (var section : emitter(ctx, emitter).sections()) {
            for (var block : section.getBlocks()) {
                if (name == null ? !VFXOutline.of(graph(ctx)).nodesOf(block).isEmpty() : block.getName().equals(name)) return block;
            }
        }
        return null;
    }

    static ContextNodeModel section(TestContext ctx, String emitter, String module) {
        return module(ctx, emitter, module).getContextNodeModel();
    }

    static BlockNodeModel drag(TestContext ctx) {
        return emitter(ctx, "wave").updates().getFirst().getBlocks().getFirst();
    }

    static AbstractNodeModel subtract(TestContext ctx) {
        return VFXOutline.of(graph(ctx)).nodesOf(module(ctx, "dust", "Homeward")).stream()
                .filter(node -> node.getTitle().getString().toLowerCase(Locale.ROOT).contains("subtract")).findFirst().orElse(null);
    }

    static List<String> names(ContextNodeModel section) {
        return section.getBlocks().stream().map(AbstractNodeModel::getName).toList();
    }

    static UIElement row(TestContext ctx, String emitter, String module) {
        var model = module(ctx, emitter, module);
        ctx.require("a module " + module, model != null);
        return view(ctx).getModelElement(model);
    }

    static Object value(NodeModel node, String input) {
        return node.getInputsById().get(input).getEmbeddedValue().getValue();
    }

    static VFXGraph graph(TestContext ctx) {
        return (VFXGraph) view(ctx).getGraph();
    }

    static VFXGraphView view(TestContext ctx) {
        return (VFXGraphView) ctx.<GraphEditorView>get("view").getCurrentView();
    }
}
