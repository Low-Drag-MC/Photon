package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinPath;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceProviderContainer;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.MaskedEntities;
import com.lowdragmc.photon.client.fx.ScreenEffects;
import com.lowdragmc.photon.client.fx.timeline.PostProcessClip;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.PostEffectReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.ShakeReaction;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Screenshot;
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
                .step("close it", ctx -> ctx.mc().setScreen(null));
        seen(s, "impact_frames");
        seen(s, "sepia");
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    /** The preview shows them too, with its own camera, and has them stand still with the rest. */
    private static void seen(ScenarioBuilder s, String effect) {
        boolean white = effect.equals("impact_frames");
        open(s, "a flash, " + effect, () -> {
            var graph = new VFXGraph(false);
            var system = graph.system().capacity(8);
            system.spawn(SpawnBurstBlock.class).input("count", 1f).input("time", 1f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 3f);
            system.output(QuadOutputContext.class);
            var flash = new PostEffectReaction(effect).setSeconds(1).setFades(false);
            // it draws nothing while nobody asks for a mask
            if (white) flash.getClip().entities().setWho(MaskedEntities.Who.Near);
            if (white) flash.getClip().params().put("Picture", new PostProcessClip.ParamOverride(PostProcessClip.ParamKind.FLOAT, new ArrayList<>(List.of(NumberFunction.constant(2)))));
            system.tells(TriggerBlock.BIRTH, "OnBlow", flash, new ShakeReaction().setStrength(8).setSeconds(1));
            graph.arrange();
            return graph;
        });
        s.step("from the start", ctx -> view(ctx).getPreviewTool().play())
                .waitUntil("it plays", ctx -> view(ctx).getPreviewTool().seconds() > 0.2f)
                .step("nothing yet", ctx -> {
                    ctx.check("the picture", white(ctx) < 0.2, "under 0.2", white(ctx));
                    ctx.put("buttons", lit(ctx, view(ctx).getPreviewTool().getBar()));
                })
                .waitUntil("the flash", ctx -> ScreenEffects.going() == 2).frames(3)
                .step("hold it still", ctx -> view(ctx).getPreviewTool().setPaused(true)).ticks(30)
                .screenshot("the flash of " + effect)
                .step("all white", ctx -> {
                    if (white) ctx.check("the picture", white(ctx) > 0.8, "over 0.8", white(ctx));
                    double buttons = lit(ctx, view(ctx).getPreviewTool().getBar());
                    ctx.check("what is drawn after it", Math.abs(buttons - ctx.<Double>get("buttons")) < 0.02, ctx.get("buttons"), buttons);
                    ctx.check("the camera of the scene", ScreenEffects.shaking() > 0, "shaken", ScreenEffects.shaking());
                    equal(ctx, "that of the game", 0, ctx.mc().gameRenderer.getMainCamera().getRoll());
                })
                .step("go on", ctx -> view(ctx).getPreviewTool().setPaused(false))
                .waitUntil("until it is over", ctx -> ScreenEffects.going() == 0).frames(3)
                .step("as before", ctx -> ctx.check("the picture", white(ctx) < 0.2, "under 0.2", white(ctx)))
                .step("play it again", ctx -> view(ctx).getPreviewTool().play())
                .waitUntil("the flash", ctx -> ScreenEffects.going() == 2)
                .step("close it", ctx -> ctx.mc().setScreen(null))
                .waitUntil("nobody sees it any more", ctx -> ScreenEffects.going() == 0);
    }

    /** How much of the middle of the preview is. */
    private static double white(TestContext ctx) {
        return share(ctx, view(ctx).getPreviewTool().getStage().scene, 0.3, 0xF0);
    }

    private static double lit(TestContext ctx, UIElement element) {
        return share(ctx, element, 0, 0x80);
    }

    private static double share(TestContext ctx, UIElement element, double edge, int least) {
        var at = ElementBounds.of(element);
        double scale = ctx.mc().getWindow().getGuiScale();
        try (var image = Screenshot.takeScreenshot(ctx.mc().getMainRenderTarget())) {
            int found = 0;
            for (int i = 0; i < 10_000; i++) {
                double x = edge + (1 - 2 * edge) * (i % 100 + 0.5) / 100, y = edge + (1 - 2 * edge) * (i / 100 + 0.5) / 100;
                int color = image.getPixelRGBA((int) ((at.x() + at.width() * x) * scale), (int) ((at.y() + at.height() * y) * scale));
                if ((color & 255) >= least && (color >> 8 & 255) >= least && (color >> 16 & 255) >= least) found++;
            }
            return found / 10_000.0;
        }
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
