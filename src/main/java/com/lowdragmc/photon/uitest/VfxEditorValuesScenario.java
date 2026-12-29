package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.GradientValue;
import com.lowdragmc.kilagraph.rendertype.gui.CurveSelector;
import com.lowdragmc.kilagraph.rendertype.gui.CurveValueConfigurator;
import com.lowdragmc.kilagraph.rendertype.gui.GradientColorConfigurator;
import com.lowdragmc.kilagraph.rendertype.gui.GradientColorSelector;
import com.lowdragmc.lowdraglib2.configurator.ui.SelectorConfigurator;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.DialogSizeStore;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Menu;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextArea;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.GradientKeys;
import com.lowdragmc.lowdraglib2.math.curve.CurveKeys.Tangent;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.variable.VariableDeclarationModelBase;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.uitest.input.Keys;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** Gradients, curves, numbers and choices of a graph, changed by hand: every change is there, and is one step back. */
@LDLRegisterClient(name = "vfx_editor_values", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorValuesScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(200_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("the popups are as large as at first", ctx -> {
            DialogSizeStore.put("kilagraph.curve_popup", 340, 190);
            DialogSizeStore.put("kilagraph.gradient_popup", 300, 60);
        });
        VfxEditing.open(s, "values", VfxEditorValuesScenario::graph, StylesheetManager.ORE_MERGED);
        gradient(s);
        curve(s);
        numbers(s);
        choices(s);
        described(s);
        s.step("all is translated", VfxEditing::translated);
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    /** The words are typed into the inspector, one line after the other. */
    private static void described(ScenarioBuilder s) {
        s.step("select a variable", ctx -> {
                    var variable = VfxEditing.graph(ctx).graphModel.getGraphVariableModels().getFirst();
                    ctx.put("variable", variable);
                    VfxEditing.select(ctx, List.of(variable));
                })
                .frames(8).step("find where it is described", ctx -> VfxEditing.reveal(ctx, "graph.variable_description")).frames(5);
        s.click("unfold it", ctx -> VfxEditing.configurator(ctx, "graph.variable_description").label, 0).frames(5)
                .click("the text", ctx -> ctx.query().type(TextArea.class).visible().list().getLast().element(), 0)
                .type("one").key(Keys.ENTER).frames(12)
                .step("the new line stays", ctx -> equal(ctx, "described", "one\n", ctx.<VariableDeclarationModelBase>get("variable").getDescription()))
                .type("two").frames(12)
                .step("and is written on", ctx -> equal(ctx, "described", "one\ntwo", ctx.<VariableDeclarationModelBase>get("variable").getDescription()));
    }

    static VFXGraph graph() {
        var graph = new VFXGraph(false);
        var system = new VfxGraphs(graph).rate(200).start(SetAttributeBlock.Lifetime.class, 1f).start(SetAttributeBlock.Size.class, 0.05f);
        system.each(AttributeOverLifeBlock.class);
        VFXGraph.setOption(system.each(AttributeOverLifeBlock.class), AttributeOverLifeBlock.ATTRIBUTE, "size");
        graph.expose("speed", TypeHandles.FLOAT, 1f, system.each(DragBlock.class), "drag");
        graph.arrange();
        return graph;
    }

    // ---- gradients ---------------------------------------------------------------------------

    private static void gradient(ScenarioBuilder s) {
        show(s, 0);
        s.click("the gradient", ctx -> gradientRow(ctx).preview, 0).frames(5)
                .check("it is open and has the keyboard", ctx -> gradientPopup(ctx).getParent() != null && ctx.requireUI().getFocusedElement() != null)
                .step("and is on the screen", ctx -> onScreen(ctx, gradientPopup(ctx)))
                .screenshot("gradient");
        once(s, "click on the colours", g -> g.clickAt("the bar", ctx -> onBar(ctx, 0.25f, false), 0), ctx -> {
            equal(ctx, "a key more", 3, gradientOf(ctx).getRgbP().size());
            ctx.check("where it was clicked", Math.abs(GradientKeys.position(gradientOf(ctx), false, 1) - 0.25f) < 0.02f);
            equal(ctx, "it is the selected one", 1, gradientPopup(ctx).getSelected());
        });
        once(s, "drag it", g -> drag(g, "the key", ctx -> onBar(ctx, GradientKeys.position(gradientOf(ctx), false, 1), false),
                ctx -> onBar(ctx, 0.6f, false)), ctx -> ctx.check("it went along",
                Math.abs(GradientKeys.position(gradientOf(ctx), false, 1) - 0.6f) < 0.02f, 0.6f, GradientKeys.position(gradientOf(ctx), false, 1)));
        once(s, "type where it is", g -> number(g, "0.5", ctx -> gradientPopup(ctx).position),
                ctx -> equal(ctx, "exactly there", 0.5f, GradientKeys.position(gradientOf(ctx), false, 1)));
        once(s, "type how bright it is", g -> number(g, "4", ctx -> gradientPopup(ctx).brightness), ctx -> {
            var key = gradientOf(ctx).getRGB(0.5f);
            ctx.check("brighter than white", key.x > 1, "four times 0.25", key);
        });
        s.screenshot("gradient with a bright key");
        once(s, "click on the alpha", g -> g.clickAt("above the bar", ctx -> onBar(ctx, 0.5f, true), 0), ctx -> {
            equal(ctx, "a key more", 3, gradientOf(ctx).getAP().size());
            ctx.check("that is selected", gradientPopup(ctx).isAlphaSelected());
        });
        once(s, "type its alpha", g -> number(g, "0.25", ctx -> gradientPopup(ctx).alpha), ctx -> {
            equal(ctx, "so transparent", 0.25f, gradientOf(ctx).getAlpha(0.5f));
            equal(ctx, "as many colours as before", 3, gradientOf(ctx).getRgbP().size());
        });
        s.screenshot("gradient with an alpha key");
        once(s, "take the alpha away", g -> g.clickAt("the key", ctx -> onBar(ctx, 0.5f, true), 1),
                ctx -> equal(ctx, "two are left", 2, gradientOf(ctx).getAP().size()));
        s.clickAt("the colour in the middle", ctx -> onBar(ctx, 0.5f, false), 0).frames(3);
        once(s, "press Delete", g -> g.key(Keys.DELETE), ctx -> equal(ctx, "two are left", 2, gradientOf(ctx).getRgbP().size()));
        once(s, "take the fire", g -> {
            g.click("the presets", ctx -> gradientPopup(ctx).presets, 0).frames(5).screenshot("presets of gradients");
            menu(g, text("ldlib.gui.gradient.preset.fire"));
        }, ctx -> ctx.check("many colours", gradientOf(ctx).getRgbP().size() > 2, "> 2", gradientOf(ctx).getRgbP().size()));
        s.screenshot("gradient of fire");
        once(s, "turn it round", g -> g.step("from", ctx -> ctx.put("first", gradientOf(ctx).getRGB(0))).click("reverse", ctx -> gradientPopup(ctx).reverse, 0),
                ctx -> ctx.check("the first is the last", ctx.<Vector3f>get("first").distance(gradientOf(ctx).getRGB(1)) < 1e-3f,
                        ctx.get("first"), gradientOf(ctx).getRGB(1)));
        once(s, "spread them", g -> g.click("spread", ctx -> gradientPopup(ctx).spread, 0), ctx -> {
            int count = gradientOf(ctx).getRgbP().size();
            for (int i = 0; i < count; i++) {
                ctx.check("key " + i, Math.abs(GradientKeys.position(gradientOf(ctx), false, i) - i / (count - 1f)) < 1e-3f);
            }
        });
        s.step("remember it", ctx -> ctx.put("kept", gradientOf(ctx).copy()))
                .click("the presets", ctx -> gradientPopup(ctx).presets, 0).frames(5)
                .key(Keys.ESCAPE).frames(3)
                .step("only the menu is gone", ctx -> {
                    equal(ctx, "no menu", 0L, menus(ctx));
                    ctx.check("the gradient is open", gradientPopup(ctx).getParent() != null);
                })
                .key(Keys.ESCAPE).frames(3)
                .step("now the gradient is, and nothing is lost", ctx -> {
                    ctx.check("closed", gradientPopup(ctx).getParent() == null);
                    ctx.check("still in the editor", ctx.ui() != null);
                    equal(ctx, "the same", ctx.get("kept"), gradientOf(ctx));
                })
                .click("the gradient", ctx -> gradientRow(ctx).preview, 0).frames(5)
                .check("open again", ctx -> gradientPopup(ctx).getParent() != null)
                .click("the gradient, which is what opened it", ctx -> gradientRow(ctx).preview, 0).frames(5)
                .check("closed again", ctx -> gradientPopup(ctx).getParent() == null)
                .click("the gradient", ctx -> gradientRow(ctx).preview, 0).frames(5)
                .step("hold on to it", ctx -> ctx.put("popup", gradientPopup(ctx)))
                .clickAt("beside it", VfxEditorValuesScenario::beside, 0).frames(3)
                .step("closed as well", ctx -> {
                    ctx.check("closed", ctx.<UIElement>get("popup").getParent() == null);
                    equal(ctx, "the same", ctx.get("kept"), gradientOf(ctx));
                });
    }

    /** On the colours or, with {@code alpha}, on the keys above them. */
    private static float[] onBar(TestContext ctx, float at, boolean alpha) {
        var popup = gradientPopup(ctx);
        var bar = ElementBounds.of(popup.bar);
        var y = alpha ? ElementBounds.of(popup.alphaIndicatorContainer).centerY() : ElementBounds.of(popup.rgbIndicatorContainer).centerY();
        return new float[]{bar.x() + bar.width() * at, y};
    }

    static GradientColorConfigurator gradientRow(TestContext ctx) {
        return (GradientColorConfigurator) ctx.query().type(GradientColorConfigurator.class).visible().list().getLast().element();
    }

    static GradientColorSelector gradientPopup(TestContext ctx) {
        return gradientRow(ctx).gradientSelector;
    }

    private static GradientColor gradientOf(TestContext ctx) {
        return ((GradientValue) value(module(ctx, 0), "gradient")).gradient();
    }

    // ---- curves ------------------------------------------------------------------------------

    private static void curve(ScenarioBuilder s) {
        show(s, 1);
        s.click("the curve", ctx -> curveRow(ctx).preview, 0).frames(5)
                .step("it is on the screen", ctx -> onScreen(ctx, curvePopup(ctx)))
                .screenshot("curve");
        once(s, "take the line up", g -> {
            g.click("the presets", ctx -> curvePopup(ctx).tools.presets, 0).frames(5).screenshot("presets of curves");
            menu(g, text("ldlib.gui.curve.preset.linear_up"));
        }, ctx -> {
            for (float at = 0; at <= 1; at += 0.25f) equal(ctx, "at " + at, at, Math.round(curveOf(ctx).sample(at) * 1e4f) / 1e4f);
        });
        once(s, "click on the line", g -> g.clickAt("the line", ctx -> onCurve(ctx, 0.25f, 0.25f, 0), 0), ctx -> {
            equal(ctx, "a segment more", 2, curveOf(ctx).segments().size());
            equal(ctx, "one selected", 1, curvePopup(ctx).canvas.getSelection().size());
            ctx.check("the line is the same", Math.abs(curveOf(ctx).sample(0.6f) - 0.6f) < 0.03f, 0.6f, curveOf(ctx).sample(0.6f));
        });
        once(s, "drag it up", g -> drag(g, "the key", ctx -> onCurve(ctx, curvePopup(ctx).canvas.getTime(), curveOf(ctx).sample(curvePopup(ctx).canvas.getTime()), 0),
                ctx -> onCurve(ctx, 0.5f, 0.9f, 0)), ctx -> {
            ctx.check("in time", Math.abs(curvePopup(ctx).canvas.getTime() - 0.5f) < 0.02f, 0.5f, curvePopup(ctx).canvas.getTime());
            ctx.check("in height", Math.abs(curveOf(ctx).sample(0.5f) - 0.9f) < 0.03f, 0.9f, curveOf(ctx).sample(0.5f));
        });
        once(s, "type the time", g -> number(g, "0.4", ctx -> curvePopup(ctx).tools.time), ctx -> equal(ctx, "then", 0.4f, curvePopup(ctx).canvas.getTime()));
        once(s, "type the value", g -> number(g, "0.75", ctx -> curvePopup(ctx).tools.value),
                ctx -> ctx.check("that high", Math.abs(curveOf(ctx).sample(0.4f) - 0.75f) < 1e-3f, 0.75f, curveOf(ctx).sample(0.4f)));
        for (var tangent : Tangent.values()) {
            s.click("tangent " + tangent, ctx -> curvePopup(ctx).tools.tangents.get(tangent), 0).frames(3)
                    .step("it is " + tangent, ctx -> equal(ctx, "tangent", tangent, curvePopup(ctx).canvas.getTangent()))
                    .screenshot("tangent " + tangent);
        }
        s.click("straight again", ctx -> curvePopup(ctx).tools.tangents.get(Tangent.LINEAR), 0).frames(3);
        once(s, "a value above the range", g -> number(g, "3", ctx -> curvePopup(ctx).tools.value), ctx -> {
            equal(ctx, "the range is wider", 3f, curveOf(ctx).upper());
            ctx.check("the key is there", Math.abs(curveOf(ctx).sample(0.4f) - 3) < 0.01f, 3, curveOf(ctx).sample(0.4f));
            ctx.check("the end is where it was", Math.abs(curveOf(ctx).sample(1) - 1) < 0.01f, 1, curveOf(ctx).sample(1));
        });
        s.screenshot("curve with a wider range");
        once(s, "type the lower end", g -> number(g, "-1", ctx -> curvePopup(ctx).lowerBound), ctx -> equal(ctx, "from", -1f, curveOf(ctx).lower()));
        s.click("the key", ctx -> curvePopup(ctx).tools.fit, 0).frames(3);
        once(s, "take the key away", g -> g.key(Keys.DELETE), ctx -> equal(ctx, "one segment", 1, curveOf(ctx).segments().size()));
        once(s, "take the bounce", g -> {
            g.click("the presets", ctx -> curvePopup(ctx).tools.presets, 0).frames(5);
            menu(g, text("ldlib.gui.curve.preset.bounce"));
        }, ctx -> ctx.check("several segments", curveOf(ctx).segments().size() > 3, "> 3", curveOf(ctx).segments().size()));
        s.screenshot("curve that bounces")
                .clickAt("a right click", ctx -> onCurve(ctx, 0.5f, 0.02f, 0), 1).frames(5)
                .screenshot("menu of the curve")
                .step("the menu is on the screen", VfxEditorValuesScenario::menusOnScreen)
                .key(Keys.ESCAPE).frames(3)
                .check("only the menu is gone", ctx -> menus(ctx) == 0 && curvePopup(ctx).getParent() != null)
                .step("remember it", ctx -> ctx.put("kept", curveOf(ctx)))
                .key(Keys.ESCAPE).frames(3)
                .step("closed, and nothing is lost", ctx -> {
                    ctx.check("closed", curvePopup(ctx).getParent() == null);
                    equal(ctx, "the same", ctx.get("kept"), curveOf(ctx));
                })
                .click("the curve", ctx -> curveRow(ctx).preview, 0).frames(5)
                .key(GLFW.GLFW_KEY_Z, Keys.MOD_CONTROL).ticks(8)
                .step("undone from inside of it", ctx -> equal(ctx, "one segment", 1, curveOf(ctx).segments().size()))
                .step("and no popup is left without its row", ctx -> ctx.query().type(CurveSelector.class).visible().list()
                        .forEach(popup -> ctx.check("its row is there", popup.element() == curvePopup(ctx))))
                .check("it is open again, on the row as it is now", ctx -> curvePopup(ctx).getParent() != null)
                .screenshot("undone from inside")
                .key(Keys.ESCAPE).frames(3);
    }

    private static float[] onCurve(TestContext ctx, float time, float value, float above) {
        var curve = curveOf(ctx);
        var at = curvePopup(ctx).canvas.toScreen(time, (value - curve.lower()) / (curve.upper() - curve.lower()));
        return new float[]{at.x, at.y - above};
    }

    static CurveValueConfigurator curveRow(TestContext ctx) {
        return (CurveValueConfigurator) ctx.query().type(CurveValueConfigurator.class).visible().list().getLast().element();
    }

    static CurveSelector curvePopup(TestContext ctx) {
        return curveRow(ctx).curveSelector;
    }

    private static CurveValue curveOf(TestContext ctx) {
        return (CurveValue) value(module(ctx, 1), "curve");
    }

    // ---- numbers -----------------------------------------------------------------------------

    private static void numbers(ScenarioBuilder s) {
        once(s, "type a number", g -> number(g, "7", ctx -> numberField(ctx, 0)), ctx -> equal(ctx, "from", 7f, value(module(ctx, 1), "from")));
        s.key(Keys.TAB).frames(3)
                .step("the next one has the keyboard, all of it selected", ctx -> {
                    ctx.check("the next field", ctx.requireUI().getFocusedElement() == numberField(ctx, 1), numberField(ctx, 1), ctx.requireUI().getFocusedElement());
                    equal(ctx, "selected", numberField(ctx, 1).getRawText().length(), ctx.<Integer>getField(numberField(ctx, 1), "selectionEnd"));
                });
        once(s, "so typing replaces it", g -> g.type("3").key(Keys.ENTER), ctx -> equal(ctx, "to", 3f, value(module(ctx, 1), "to")));
        s.key(Keys.TAB, Keys.MOD_SHIFT).frames(3)
                .check("back at the first", ctx -> ctx.requireUI().getFocusedElement() == numberField(ctx, 0))
                .type("99").key(Keys.ESCAPE).ticks(8)
                .step("Esc brings the old one back", ctx -> {
                    equal(ctx, "from", 7f, value(module(ctx, 1), "from"));
                    equal(ctx, "shown", "7", numberField(ctx, 0).getText().replace(".0", ""));
                    ctx.check("still in the editor", ctx.ui() != null);
                });
        once(s, "drag on the number", g -> drag(g, "it", ctx -> middle(numberField(ctx, 0)), ctx -> {
            var at = middle(numberField(ctx, 0));
            return new float[]{at[0] + 20, at[1]};
        }), ctx -> {
            var now = (float) value(module(ctx, 1), "from");
            ctx.check("more than it was", now > 7, "> 7", now);
        });
    }

    private static TextField numberField(TestContext ctx, int index) {
        return field(ctx, index == 0 ? "vfx.port.from" : "vfx.port.to");
    }

    // ---- choices -----------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private static void choices(ScenarioBuilder s) {
        s.click("the choice of an attribute", ctx -> attributes(ctx).selector, 0).frames(5)
                .screenshot("a long choice")
                .step("more than five are shown", ctx -> {
                    var list = attributes(ctx).selector.dialog;
                    onScreen(ctx, list);
                    var view = ElementBounds.of(attributes(ctx).selector.scrollerView.viewPort);
                    long shown = attributes(ctx).selector.scrollerView.viewContainer.getChildren().stream().map(ElementBounds::of)
                            .filter(at -> at.y() >= view.y() - 1 && at.bottom() <= view.bottom() + 1).count();
                    ctx.check("entries at once", shown > 5, "> 5", shown);
                })
                .type("alph").frames(3)
                .screenshot("a choice, filtered");
        once(s, "take what is left by Enter", g -> g.key(Keys.ENTER), ctx -> equal(ctx, "the attribute", "alpha", attributes(ctx).selector.getValue()));
        s.click("the choice of an attribute", ctx -> attributes(ctx).selector, 0).frames(5)
                .type("zzz").key(Keys.ESCAPE).frames(5)
                .step("Esc leaves it", ctx -> {
                    equal(ctx, "the attribute", "alpha", attributes(ctx).selector.getValue());
                    ctx.check("closed", attributes(ctx).selector.dialog.getParent() == null);
                    ctx.check("still in the editor", ctx.ui() != null);
                });
    }

    @SuppressWarnings("unchecked")
    static SelectorConfigurator<String> attributes(TestContext ctx) {
        return (SelectorConfigurator<String>) ctx.query().type(SelectorConfigurator.class).visible()
                .where(row -> "size".equals(((SelectorConfigurator<?>) row).selector.getValue()) || "alpha".equals(((SelectorConfigurator<?>) row).selector.getValue()))
                .list().getLast().element();
    }

    // ---- hands and eyes ----------------------------------------------------------------------

    /** Does something by hand, looks at what came of it, and has it undone and done again, which has to take one step. */
    private static void once(ScenarioBuilder s, String what, Consumer<ScenarioBuilder> hands, Consumer<TestContext> look) {
        s.step("before: " + what, ctx -> ctx.put("steps", steps(ctx)));
        hands.accept(s);
        s.ticks(8)
                .step(what, look)
                .step("one step: " + what, ctx -> equal(ctx, "steps", ctx.<Integer>get("steps") + 1, steps(ctx)));
    }

    private static int steps(TestContext ctx) {
        return view(ctx).getHistoryStack().getUndoStack().size();
    }

    static void show(ScenarioBuilder s, int index) {
        s.step("show module " + index, ctx -> view(ctx).reveal(module(ctx, index))).ticks(6);
    }

    /** Models are made anew by an undo, so they are looked up again. */
    private static NodeModel module(TestContext ctx, int index) {
        return (NodeModel) (AbstractNodeModel) emitters(ctx).getFirst().updates().getFirst().getBlocks().get(index);
    }

    private static void number(ScenarioBuilder s, String text, Function<TestContext, UIElement> field) {
        s.click("the number", field, 0).frames(3).key(GLFW.GLFW_KEY_A, Keys.MOD_CONTROL).type(text).key(Keys.ENTER).frames(3);
    }

    private static void drag(ScenarioBuilder s, String what, Function<TestContext, float[]> from, Function<TestContext, float[]> to) {
        s.hoverAt(what, from)
                .step("take " + what, ctx -> {
                    ctx.put("from", from.apply(ctx));
                    ctx.put("to", to.apply(ctx));
                    ctx.input().mouseDown(ctx.<float[]>get("from")[0], ctx.<float[]>get("from")[1], 0);
                });
        // slower than it takes for a change to be recorded
        for (int i = 1; i <= 4; i++) {
            float part = i / 4f;
            s.step("move " + what, ctx -> {
                float[] a = ctx.get("from"), b = ctx.get("to");
                ctx.input().dragTo(a[0] + (b[0] - a[0]) * part, a[1] + (b[1] - a[1]) * part, 0);
            }).ticks(7);
        }
        s.step("let go of " + what, ctx -> ctx.input().mouseUp(ctx.<float[]>get("to")[0], ctx.<float[]>get("to")[1], 0));
    }

    private static float[] middle(UIElement element) {
        var at = ElementBounds.of(element);
        return new float[]{at.centerX(), at.centerY()};
    }

    /** On the empty canvas, away from any popup. */
    private static float[] beside(TestContext ctx) {
        var at = ElementBounds.of(view(ctx));
        return new float[]{at.x() + at.width() * 0.3f, at.bottom() - at.height() * 0.06f};
    }

    private static long menus(TestContext ctx) {
        return ctx.query().type(Menu.class).visible().list().size();
    }

    private static void menusOnScreen(TestContext ctx) {
        ctx.query().type(Menu.class).visible().list().forEach(menu -> onScreen(ctx, menu.element()));
    }

    private static void onScreen(TestContext ctx, UIElement element) {
        var at = ElementBounds.of(element);
        var screen = ctx.requireUI();
        ctx.check("on the screen", at.x() >= -0.5f && at.y() >= -0.5f && at.right() <= screen.getScreenWidth() + 0.5f && at.bottom() <= screen.getScreenHeight() + 0.5f,
                new Vector2f(screen.getScreenWidth(), screen.getScreenHeight()), at);
    }
}
