package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.ui.elements.CurveCanvas;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.uitest.input.Keys;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

import static com.lowdragmc.photon.uitest.VfxEditing.*;
import static com.lowdragmc.photon.uitest.VfxEditorValuesScenario.*;

/** The editors of gradients and curves, a menu and a choice under every theme. */
@LDLRegisterClient(name = "vfx_editor_values_themes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorValuesThemesScenario implements UIScenario {
    private static final Map<String, ResourceLocation> THEMES = new LinkedHashMap<>();

    static {
        THEMES.put("gdp", StylesheetManager.GDP_MERGED);
        THEMES.put("mc", StylesheetManager.MC_MERGED);
        THEMES.put("modern", StylesheetManager.MODERN_MERGED);
        THEMES.put("dusk", StylesheetManager.DUSK_MERGED);
        THEMES.put("carbon", StylesheetManager.CARBON_MERGED);
        THEMES.put("latte", StylesheetManager.LATTE_MERGED);
        THEMES.put("mint", StylesheetManager.MINT_MERGED);
        THEMES.put("paper", StylesheetManager.PAPER_MERGED);
        THEMES.put("plum", StylesheetManager.PLUM_MERGED);
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(150_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        THEMES.forEach((name, theme) -> {
            VfxEditing.open(s, "values", VfxEditorValuesScenario::graph, theme);
            gallery(s, name);
        });
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static void gallery(ScenarioBuilder s, String theme) {
        show(s, 0);
        s.click("the gradient", ctx -> gradientRow(ctx).preview, 0).frames(5)
                .click("the presets", ctx -> gradientPopup(ctx).presets, 0).frames(5);
        menu(s, text("ldlib.gui.gradient.preset.fire"));
        s.screenshot(theme + "_gradient")
                .key(Keys.ESCAPE).frames(3);
        show(s, 1);
        s.click("the curve", ctx -> curveRow(ctx).preview, 0).frames(5)
                .click("the presets", ctx -> curvePopup(ctx).tools.presets, 0).frames(5);
        menu(s, text("ldlib.gui.curve.preset.bounce"));
        s.clickAt("a key", ctx -> {
                    var at = curvePopup(ctx).canvas.toScreen(new CurveCanvas.Key(0, 1));
                    return new float[]{at.x, at.y};
                }, 0).frames(3)
                .screenshot(theme + "_curve")
                .click("the presets", ctx -> curvePopup(ctx).tools.presets, 0).frames(5)
                .screenshot(theme + "_menu")
                .key(Keys.ESCAPE).frames(3).key(Keys.ESCAPE).frames(3)
                .click("the choice of an attribute", ctx -> attributes(ctx).selector, 0).frames(5)
                .screenshot(theme + "_choice")
                .key(Keys.ESCAPE).frames(3);
    }
}
