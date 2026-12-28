package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.timeline.AnimationTrack;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.gameobject.forcefield.ForceFieldConfig;
import com.lowdragmc.photon.client.gameobject.forcefield.ForceFieldObject;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.ForceFieldsBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.view.timeline.PhotonTrackTypes;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.joml.Vector3f;

/** Dragging the playhead: a place in time looks the same however one got there. */
@LDLRegisterClient(name = "vfx_seek", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSeekScenario implements UIScenario {
    private static final int AT = 90;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.openModularUI("photon editor", ctx -> new ModularUI(UI.of(
                        EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("an effect whose births and speed a timeline moves", ctx -> {
                    var emitter = VfxTest.emitter(VfxTest.graph("seek", graph -> {
                        var system = new VfxGraphs(graph).capacity(1024).start(SetAttributeBlock.Lifetime.class, 100f)
                                .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-0.5f), new Vector3f(0.5f));
                        graph.expose("births", TypeHandles.FLOAT, 0f, graph.addBlock(system.spawn, SpawnRateBlock.class), "rate");
                        system.each(ForceFieldsBlock.class);
                        var out = graph.addContext(OutputEventContext.class, 300, 0);
                        var born = system.each(TriggerBlock.class);
                        VFXGraph.setOption(born, TriggerBlock.WHEN, TriggerBlock.BIRTH);
                        graph.connect(born, TriggerBlock.EVENT, out, VFXContext.FLOW_IN);
                        var moved = system.each(SetAttributeBlock.Any.class);
                        VFXGraph.setOption(moved, AttributeOption.ATTRIBUTE, "texIndex");
                        VFXGraph.setOption(moved, Composition.OPTION, Composition.ADD);
                        graph.expose("speed", TypeHandles.FLOAT, 0f, moved, "value");
                    }));
                    emitter.setName("vfx");
                    var track = (AnimationTrack) PhotonTrackTypes.ANIMATION.create().targetId(emitter.id());
                    for (var name : List.of("births", "speed")) {
                        var property = emitter.getFXObjectType().animatableProperties(emitter).stream()
                                .filter(each -> each.path().equals("config.variables." + name)).findFirst().orElseThrow().create(emitter);
                        property.putKey(0, 0, 0);
                        property.putKey(0, 50, name.equals("births") ? 60 : 1);
                        property.putKey(0, 100, 0);
                        track.properties().add(property);
                    }
                    // passes by, pushing up
                    var field = new ForceFieldObject();
                    field.config.setShape(ForceFieldConfig.Shape.Sphere);
                    field.config.setEndRange(3);
                    field.config.setDirectionY(NumberFunction.constant(2));
                    var passing = (AnimationTrack) PhotonTrackTypes.ANIMATION.create().targetId(field.id());
                    var place = field.getFXObjectType().animatableProperties(field).stream()
                            .filter(each -> each.path().equals("transform.position")).findFirst().orElseThrow().create(field);
                    for (int axis = 0; axis < 3; axis++) {
                        place.putKey(axis, 0, axis == 0 ? -5 : 0);
                        place.putKey(axis, 80, axis == 0 ? 5 : 0);
                    }
                    passing.properties().add(place);
                    var project = (FXProject) FXProject.TYPE.newEmptyProject();
                    project.getFx().getFxData().objects().addAll(List.of(emitter, field));
                    project.getFx().getFxData().timeline().tracks().addAll(List.of(track, passing));
                    editor(ctx).loadProject(project, null);
                })
                .frames(5)
                .step("tick by tick", ctx -> {
                    editor(ctx).sceneView.particleManager.pause();
                    editor(ctx).sceneView.simulateTo(0);
                    ctx.put("tick", 0);
                    ctx.put("told", new ArrayList<VFXEvent>());
                    vfx(ctx).listen("OnOutput", ctx.<List<VFXEvent>>get("told")::add);
                })
                .timeoutMs(30_000)
                .waitUntil("with a frame each", ctx -> {
                    int tick = ctx.<Integer>get("tick") + 1;
                    ctx.put("tick", tick);
                    if (tick <= AT) editor(ctx).sceneView.simulateTo(tick);
                    return tick > AT + 2;
                })
                .step("remember it", ctx -> {
                    int told = ctx.<List<VFXEvent>>get("told").size();
                    ctx.check("it reported what was born", told > 90, "> 90", told);
                    var particles = particles(ctx);
                    ctx.put("live", particles);
                    ctx.check("the timeline moves it", particles.size() > 90 && particles.size() < 250, "about 150", particles.size());
                    double pushed = VfxSim.max(particles, p -> new Vector3f(p.get("velocity", 0), p.get("velocity", 1), p.get("velocity", 2)).length());
                    ctx.check("the field pushes", pushed > 1.2, "> 1.2", pushed);
                    ctx.check("both of it", VfxSim.max(particles, p -> p.get("texIndex")) > 5, "> 5", VfxSim.max(particles, p -> p.get("texIndex")));
                });
        there(s, "back and there again at once", editor -> {
            editor.sceneView.simulateTo(10);
            editor.sceneView.simulateTo(AT);
        });
        s.step("back", ctx -> editor(ctx).sceneView.simulateTo(45)).frames(3);
        there(s, "from the middle", editor -> editor.sceneView.simulateTo(AT));
        there(s, "from what comes after", editor -> {
            editor.sceneView.simulateTo(200);
            editor.sceneView.simulateTo(AT);
        });
        s.step("a replay keeps to itself", ctx -> {
            ctx.<List<VFXEvent>>get("told").clear();
            editor(ctx).sceneView.simulateTo(10);
            editor(ctx).sceneView.simulateTo(AT);
        }).frames(8).step("nobody is told again", ctx -> {
            int told = ctx.<List<VFXEvent>>get("told").size();
            // the last two ticks of a replay are played as always
            ctx.check("events", told <= 4, "<= 4", told);
        });
        s.teardown("close the editor", ctx -> {
            ctx.mc().setScreen(null);
            VfxTest.clean();
        });
    }

    private static void there(ScenarioBuilder s, String how, java.util.function.Consumer<FXEditor> go) {
        s.step(how, ctx -> go.accept(editor(ctx))).frames(3).step(how + ": the same", ctx -> {
            var live = ctx.<List<Particle>>get(ctx.get("replayed") == null ? "live" : "replayed");
            var now = particles(ctx);
            ctx.put("replayed", now);
            ctx.check("as many", now.size() == live.size(), live.size(), now.size());
            double apart = 0, index = 0;
            for (int i = 0; i < Math.min(live.size(), now.size()); i++) {
                apart = Math.max(apart, vector(live.get(i)).distance(vector(now.get(i))));
                index = Math.max(index, Math.abs(live.get(i).get("texIndex") - now.get(i).get("texIndex")));
            }
            // while the playhead stands still, a frame shows particles a tick behind the field; a replay's do not lag.
            // without the field where it was at the time, they would be off by five and more
            double within = live == ctx.get("live") ? 1.5 : 0.3;
            ctx.check("in the same places", apart < within, "< " + within, apart);
            ctx.check("with the same past", index < 1e-3, "< 0.001", index);
        });
    }

    private static VFXEmitter vfx(TestContext ctx) {
        return (VFXEmitter) editor(ctx).runtime.objects.values().stream().filter(VFXEmitter.class::isInstance).findFirst().orElseThrow();
    }

    private static List<Particle> particles(TestContext ctx) {
        var instance = vfx(ctx).instance();
        return instance == null ? List.of() : VfxSim.particles(instance, 0).stream().sorted(Comparator.comparing(p -> p.get("particleId"))).toList();
    }

    private static Vector3f vector(Particle p) {
        return new Vector3f(p.get("position", 0), p.get("position", 1), p.get("position", 2));
    }

    private static FXEditor editor(TestContext ctx) {
        return ctx.query().type(FXEditor.class).one().as(FXEditor.class);
    }
}
