package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.VFXEdits;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.group.CommonGroups;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector2f;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** The cards under every theme an editor can have. */
@LDLRegisterClient(name = "vfx_themes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxThemesScenario implements UIScenario {
    private static final Map<String, ResourceLocation> THEMES = new LinkedHashMap<>();

    static {
        THEMES.put("ore", StylesheetManager.ORE_MERGED);
        THEMES.put("modern", StylesheetManager.MODERN_MERGED);
        THEMES.put("mc", StylesheetManager.MC_MERGED);
        THEMES.put("dusk", StylesheetManager.DUSK_MERGED);
        THEMES.put("paper", StylesheetManager.PAPER_MERGED);
        THEMES.put("latte", StylesheetManager.LATTE_MERGED);
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(240_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        THEMES.forEach((name, theme) -> {
            VfxEditing.open(s, "guardian", VfxThemesScenario::graph, theme);
            s.step("unfold a module in " + name, ctx -> {
                        view(ctx).showTable(true);
                        view(ctx).setUnfolded(module(ctx, "dust", "Gusts"), true);
                        view(ctx).rebuildGraphUI();
                        view(ctx).reveal(module(ctx, "dust", "Whirl"));
                    })
                    .ticks(5)
                    .screenshot(name + "_cards")
                    .step("everything is inside its card", ctx -> {
                        for (var emitter : emitters(ctx)) {
                            var card = view(ctx).getModelElement(emitter.initialize());
                            for (var section : emitter.sections()) {
                                for (var block : section.getBlocks()) within(ctx, card, view(ctx).getModelElement(block));
                            }
                        }
                    })
                    .step("show the module group", ctx -> view(ctx).reveal(VFXGroups.in(null, VfxEditing.graph(ctx)).getFirst().model()))
                    .frames(10)
                    .screenshot(name + "_group")
                    .step("open the module", ctx -> view(ctx).open(module(ctx, "dust", "Homeward")))
                    .frames(10)
                    .screenshot(name + "_nodes");
            VfxEditing.open(s, "one with problems", VfxThemesScenario::troubled, theme);
            s.step("what to do about it in " + name, ctx -> view(ctx).reveal(emitters(ctx).getFirst().initialize()))
                    .ticks(5)
                    .screenshot(name + "_problems")
                    .step("it can be read", ctx -> ctx.check("there", ctx.query().withClass("__vfx-editor_problems__").one().element().isDisplayed()));
        });
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static VFXGraph graph() {
        var graph = VFXPresets.all().get("guardian").get();
        var emitter = VFXOutline.of(graph).emitters().getFirst();
        var groups = VFXGroups.in(null, CommonGroups.build());
        var swirl = groups.stream().filter(group -> group.name().equals("swirl")).findFirst().orElseThrow();
        var copy = new VFXEdits(swirl.graph()).copySections(List.of(swirl.model()));
        var pasted = new VFXEdits(graph).pasteSections(copy, null, new Vector2f(-300, 0)).getFirst();
        new GroupEdits(graph).use(new VFXGroups.Group(null, graph, pasted), emitter.updates().getFirst(), 0);
        return graph;
    }

    private static VFXGraph troubled() {
        var graph = new VFXGraph(false);
        graph.system().named("many").capacity(100).spawn(SpawnBurstBlock.class).input("count", 1234f);
        graph.arrange();
        return graph;
    }

    private static void within(TestContext ctx, UIElement card, UIElement row) {
        var tools = inside(row, NODES);
        var title = inside(row, NAME);
        var value = inside(row, VALUE);
        float end = row.getPositionX() + row.getSizeWidth();
        boolean fits = end <= card.getPositionX() + card.getSizeWidth() + 0.1f && tools.getPositionX() + tools.getSizeWidth() < end
                && title.getPositionX() + title.getSizeWidth() <= value.getPositionX() && value.getPositionX() + value.getSizeWidth() <= tools.getPositionX();
        if (!fits) ctx.check(((TextElement) title).getText().getString(), false, "in its place", title.getSizeWidth() + " " + value.getSizeWidth());
        ctx.check("rows of a card", tools.getSizeHeight() <= VFXArrangement.CARD_ROW);
    }
}
