package com.lowdragmc.photon.uitest;

import static com.lowdragmc.photon.uitest.VfxEditing.click;
import static com.lowdragmc.photon.uitest.VfxEditing.emitters;
import static com.lowdragmc.photon.uitest.VfxEditing.last;
import static com.lowdragmc.photon.uitest.VfxEditing.open;
import static com.lowdragmc.photon.uitest.VfxEditing.select;
import static com.lowdragmc.photon.uitest.VfxEditing.text;
import static com.lowdragmc.photon.uitest.VfxEditing.view;

import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import java.util.List;
import org.lwjgl.glfw.GLFW;

/** Takes the pictures of the editor for the wiki. It checks nothing. */
@LDLRegisterClient(name = "vfx_wiki_figures", group = "photon_tools", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxWikiFiguresScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(300_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        shown(s, "hammer_strike", "slabs", 0, 1.6f);
        s.screenshot("editor");

        shown(s, "vortex", null, 0, 2);
        s.step("its shape", ctx -> select(ctx, List.of(emitters(ctx).getFirst().initialize().getBlocks().getFirst()))).ticks(5).screenshot("handles");

        open(s, "timing", VfxTimingScenario::graph, StylesheetManager.ORE_MERGED);
        s.step("tidy up", ctx -> view(ctx).arrange()).ticks(3);
        click(s, "__vfx-editor_timing-button__");
        s.step("out of the way", ctx -> ctx.input().moveTo(500, 520)).ticks(20).screenshot("timing");
        click(s, "__vfx-editor_timing-button__");

        shown(s, "rotor_wash", null, 0, 3);
        s.step("a computation", ctx -> emitters(ctx).stream().flatMap(emitter -> emitter.sections().stream()).flatMap(section -> section.getBlocks().stream())
                        .filter(block -> feeding(ctx, block) == 4).findFirst().ifPresent(view(ctx)::open))
                .step("out of the way", ctx -> ctx.input().moveTo(500, 520)).ticks(8).screenshot("canvas");

        open(s, "inherited", () -> new VFXGraph(false), StylesheetManager.ORE_MERGED);
        s.click("the tool for emitters", ctx -> last(ctx, text("photon.vfx.editor.add_emitter")), 0).frames(5)
                .type(text("photon.vfx.inherit.new") + " flames").frames(20).key(GLFW.GLFW_KEY_ENTER).ticks(10)
                .step("other values", ctx -> view(ctx).edit(() -> {
                    for (var section : emitters(ctx).getFirst().sections()) {
                        for (var block : section.getBlocks()) {
                            if (VFXGraph.nodeOf(block) instanceof SpawnRateBlock) VFXGraph.setInput(block, "rate", 60f);
                            if (VFXGraph.nodeOf(block) instanceof SetAttributeBlock.Lifetime) {
                                VFXGraph.setInput(block, "b", 1.4f);
                                ctx.put("lifetime", block);
                            }
                        }
                    }
                })).step("look at one", ctx -> select(ctx, List.of(ctx.<BlockNodeModel>get("lifetime")))).step("out of the way", ctx -> ctx.input().moveTo(300, 520)).ticks(30).screenshot("inherit")
                .teardown("close it", ctx -> {
                    ctx.mc().setScreen(null);
                    VfxTest.clean();
                });
    }

    private static int feeding(TestContext ctx, BlockNodeModel block) {
        return (int) view(ctx).getGraph().graphModel.getNodeModels().stream()
                .filter(node -> node instanceof AbstractNodeModel each && each != block
                        && VFXOutline.fedBy(each).contains(block)).count();
    }

    private static void shown(ScenarioBuilder s, String preset, String emitter, int module, float seconds) {
        open(s, preset, () -> VFXPresets.all().get(preset).get(), StylesheetManager.ORE_MERGED);
        if (emitter != null) {
            s.step("look at a module", ctx -> select(ctx, List.of(VfxEditing.emitter(ctx, emitter).updates().getFirst().getBlocks().get(module))));
        }
        s.waitUntil("it has begun", ctx -> view(ctx).getPreviewTool().seconds() >= seconds)
                .step("hold it", ctx -> view(ctx).getPreviewTool().setPaused(true)).ticks(3);
    }
}
