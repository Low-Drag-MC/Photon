package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import java.util.List;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** The settings of a smoke output, which are too many for one list. */
@LDLRegisterClient(name = "vfx_editor_smoke", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorSmokeScenario implements UIScenario {
    private static final List<String> SECTIONS = List.of("box", "gas", "detail", "shading");

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxEditing.open(s, "burning_gas");
        s.step("select the smoke output", ctx -> select(ctx, List.of(emitters(ctx).getFirst().outputs().getFirst())))
                .frames(10)
                .screenshot("smoke_output")
                .step("folded away", ctx -> {
                    for (var section : SECTIONS) configurator(ctx, "vfx.section." + section);
                    ctx.check("what is in them", ctx.query().withText(text("vfx.port.buoyancy")).visible().list().isEmpty());
                });
        // from below, so that the others stay where they are
        for (var section : SECTIONS.reversed()) {
            s.step("scroll to " + section, ctx -> reveal(ctx, "vfx.section." + section)).frames(3)
                    .click(section, ctx -> texts(configurator(ctx, "vfx.section." + section), text("vfx.section." + section)).getFirst(), 0).frames(5);
        }
        s.screenshot("smoke_output_unfolded")
                .step("all of it", ctx -> {
                    configurator(ctx, "vfx.port.buoyancy");
                    translated(ctx);
                })
                .step("scroll to the swirls", ctx -> reveal(ctx, "vfx.port.vorticity")).frames(3)
                .click("where their strength comes from", ctx -> inside(configurator(ctx, "vfx.port.vorticity"), SOURCE), 0)
                .frames(5)
                .step("only what is known without particles", ctx -> {
                    entry(ctx, text("photon.vfx.editor.source.parameter"));
                    for (var other : List.of("curve", "attribute", "random", "operator")) {
                        ctx.check("nothing of " + other, ctx.query().withText(text("photon.vfx.editor.source." + other)).visible().list().isEmpty());
                    }
                })
                .screenshot("smoke_variables");
        menu(s, text("photon.vfx.editor.source.parameter"), text("photon.vfx.editor.source.new_parameter"));
        s.step("a variable of the effect", ctx -> {
                    var output = emitters(ctx).getFirst().outputs().getFirst();
                    ctx.check("it is wired", output.getInputsById().get(SmokeOutputContext.VORTICITY).isConnected());
                })
                .step("another resolution", ctx -> VFXGraph.setOption(emitters(ctx).getFirst().outputs().getFirst(), SmokeOutputContext.RESOLUTION, 32))
                .ticks(40)
                .screenshot("smoke_coarse")
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("close it", ctx -> ctx.mc().setScreen(null));
    }
}
