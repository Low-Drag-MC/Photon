package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.utils.TransformGizmo;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIRecording;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxBuildRecording.*;
import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** What the editor tells about the galaxy while it plays. For the same window as {@link VfxBuildRecording}. */
@LDLRegisterClient(name = "vfx_tools", group = "photon_tools", registry = UIRecording.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxToolsRecording implements UIRecording {
    @Override
    public void configure(ScenarioOptions options) {
        options.requiresWorld(true).scenarioTimeoutMs(900_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        String stars = named("Stars", "星星"), nebula = named("Nebula", "星云"), comets = named("Comets", "彗星");
        open(s, "galaxy", () -> VfxGalaxy.load("galaxy"), StylesheetManager.ORE_MERGED);
        room(s, 1.5f, 13, 35, 38);
        s.step("near", ctx -> view(ctx).graphView.setScale(1));
        place(s, stars, 24, 36);
        s.ticks(170);
        s.take("tools", options -> options.size(3840, 2160).keys(false).noPoster(), t -> {
            t.hold(300);
            mark(t, "live");
            t.hover("how many there are", ctx -> inside(view(ctx).getModelElement(emitter(ctx, stars).initialize()), "__vfx-editor_faint__")).hold(2500);
            mark(t, "eyes");
            t.click("the eye of the stars", ctx -> eye(ctx, stars), 0).hold(7500).hold(1500);
            mark(t, "open");
            t.click("and open again", ctx -> eye(ctx, stars), 0).hold(6500).hold(1500);
            mark(t, "handle");
            t.click("where they come from", ctx -> inside(rowOf(ctx, stars, PositionShapeBlock.class), NAME), 0).hold(900);
            pull(t, -2.2f);
            t.hold(2500);
            pull(t, 2.6f);
            t.hold(2500);
            mark(t, "table");
            t.click("the table", ctx -> ctx.query().withClass("__vfx-editor_table-button__").visible().list().getFirst().element(), 0).hold(2500);
            mark(t, "pause");
            t.click("pause", ctx -> view(ctx).getPreviewTool().getBar().getPauseButton(), 0).hold(700);
            for (int i = 0; i < 4; i++) t.click("a tick further", ctx -> view(ctx).getPreviewTool().getBar().getStepButton(), 0).hold(250);
            t.hold(600);
            mark(t, "sort");
            t.clickAt("by their age", ctx -> view(ctx).getParticleTable().headerOf("age"), 0).hold(900)
                    .clickAt("the other way", ctx -> view(ctx).getParticleTable().headerOf("age"), 0).hold(900)
                    .click("go on", ctx -> view(ctx).getPreviewTool().getBar().getPauseButton(), 0).hold(1500);
            mark(t, "end");
            t.hold(300);
        });
        s.teardown("stop", ctx -> VfxTest.clean());
    }

    private static UIElement eye(TestContext ctx, String emitter) {
        return inside(view(ctx).getModelElement(emitter(ctx, emitter).initialize()), EYE);
    }

    /** Takes the red arrow of what is selected, and moves it so many blocks. */
    private static void pull(ScenarioBuilder t, float by) {
        t.hoverAt("the arrow", ctx -> along(ctx, 0.8f, 0)).frames(6)
                .check("it is the red one", ctx -> view(ctx).getPreviewTool().getStage().getTransformGizmo().getHoverHandle() == TransformGizmo.Handle.AXIS_X)
                .step("take it", ctx -> {
                    ctx.put("from", gizmo(ctx).getTargetTransform().position());
                    float[] at = along(ctx, 0.8f, 0);
                    ctx.input().mouseDown(at[0], at[1], 0);
                }).frames(4);
        int parts = 50;
        for (int i = 1; i <= parts; i++) {
            float share = i / (float) parts, way = share * share * (3 - 2 * share);
            t.step("on", ctx -> {
                float[] at = along(ctx, 0.8f, by * way);
                ctx.input().dragTo(at[0], at[1], 0);
                ctx.put("at", at);
            }).frames(1);
        }
        t.step("let go", ctx -> ctx.input().mouseUp(ctx.<float[]>get("at")[0], ctx.<float[]>get("at")[1], 0)).frames(4);
    }

    private static TransformGizmo gizmo(TestContext ctx) {
        return view(ctx).getPreviewTool().getStage().getTransformGizmo();
    }

    private static float[] along(TestContext ctx, float arrow, float moved) {
        var gizmo = gizmo(ctx);
        var from = moved == 0 ? gizmo.getTargetTransform().position() : ctx.<Vector3f>get("from");
        var at = VfxHandlesScenario.aim(view(ctx).getPreviewTool().getStage().scene, new Vector3f(from).add(arrow * gizmo.getGizmoScale() + moved, 0, 0));
        return new float[]{at.x, at.y};
    }
}
