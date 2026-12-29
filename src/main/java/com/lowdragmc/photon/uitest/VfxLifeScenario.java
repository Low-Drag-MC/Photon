package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.ShaderFunctionGraph;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.variable.VariableKind;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.itemlibrary.GraphNodeCreationData;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.SpawnFlags;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.CustomGraphModelImpl;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.SubgraphNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.variable.VariableDeclarationModelBase;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.timeline.AnimationTrack;
import com.lowdragmc.photon.client.fx.timeline.Clip;
import com.lowdragmc.photon.client.fx.timeline.Signal;
import com.lowdragmc.photon.client.fx.timeline.SignalTrack;
import com.lowdragmc.photon.client.fx.timeline.TimelineSection;
import com.lowdragmc.photon.client.fx.timeline.Track;
import com.lowdragmc.photon.client.fx.timeline.property.PositionPropertyType;
import com.lowdragmc.photon.client.gameobject.FXInstanceObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.collider.ColliderConfig;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.EffectReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.EventReaction;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBodiesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ScreenSizeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.gui.editor.resource.PhotonShaderFunctionGraphResource;
import com.lowdragmc.photon.gui.editor.view.timeline.PhotonTrackTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.client.ClientCommandHandler;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** From the first tick of an emitter to its last: what reaches it when, and what it leaves behind. */
@LDLRegisterClient(name = "vfx_life", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxLifeScenario implements UIScenario {
    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> LightTestConfig.selectShaderPack(null))
                .step("graphs", VfxLifeScenario::graphs)
                .step("look ahead", ctx -> {
                    ctx.requirePlayer().setXRot(0);
                    VfxTest.glError();
                })
                .frames(5);
        cleared(s);
        nested(s);
        inactive(s);
        immortal(s);
        restarted(s);
        delayed(s);
        endlessReaction(s);
        endedByItsListener(s);
        sized(s);
        savedElsewhere(s);
        lifted(s);
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("clean up", ctx -> {
                    VfxTest.clean();
                    LightTestConfig.restore();
                });
    }

    private static void graphs(TestContext ctx) {
        VfxTest.graph("told", graph -> {
            var system = new VfxGraphs(graph).capacity(256).start(SetAttributeBlock.Lifetime.class, 100f);
            var event = graph.addContext(EventContext.class, 300, -400);
            VFXGraph.setOption(event, EventContext.NAME, "hit");
            graph.flow(event, system.initialize);
        });
        VfxTest.graph("reports", graph -> {
            var system = new VfxGraphs(graph).capacity(256).rate(5).start(SetAttributeBlock.Lifetime.class, 0.2f);
            var out = graph.addContext(OutputEventContext.class, 300, 0);
            var trigger = system.each(TriggerBlock.class);
            VFXGraph.setOption(trigger, TriggerBlock.WHEN, TriggerBlock.DEATH);
            graph.connect(trigger, TriggerBlock.EVENT, out, VFXContext.FLOW_IN);
        });
        VfxTest.graph("steady", graph -> new VfxGraphs(graph).capacity(256).rate(40).start(SetAttributeBlock.Lifetime.class, 100f));
        VfxTest.graph("sized", graph -> {
            var system = new VfxGraphs(graph).capacity(16).burst(1).start(SetAttributeBlock.Lifetime.class, 100f);
            VFXGraph.setInput(graph.addBlock(system.output, ScreenSizeBlock.class), "pixels", 200f);
        });
        VfxTest.graph("immortal", graph -> new VfxGraphs(graph).capacity(256).burst(5));
        VfxTest.graph("shines", graph -> new VfxGraphs(graph, LightOutputContext.class).capacity(256).burst(3));
        VfxTest.graph("lies", graph -> {
            var system = new VfxGraphs(graph).capacity(256).burst(50).start(SetAttributeBlock.Lifetime.class, 100f).start(SetAttributeBlock.Size.class, 0f)
                    .startBetween(SetAttributeBlock.Position.class, new Vector3f(-1, 0.1f, -1), new Vector3f(1, 0.3f, 1));
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
            VFXGraph.setInput(system.each(CollideBodiesBlock.Colliders.class), "bounce", 0f);
        });
    }

    // ---- hands and eyes ----------------------------------------------------------------------

    private static VFXEmitter emitter(String graph, String name) {
        var emitter = VfxTest.emitter(VfxTest.path(graph));
        emitter.setName(name);
        return emitter;
    }

    private static FX fx(List<? extends Track> tracks, IFXObject... objects) {
        var fx = new FX();
        fx.getFxData().objects().addAll(List.of(objects));
        fx.getFxData().timeline().tracks().addAll(tracks);
        return fx;
    }

    private static void play(TestContext ctx, FX fx) {
        var player = ctx.requirePlayer();
        ctx.put("effect", VfxTest.play(ctx, BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(4))), fx));
        ctx.put("emitter", playing(ctx));
    }

    private static SignalTrack signals(Signal... signals) {
        var track = (SignalTrack) PhotonTrackTypes.SIGNAL.create();
        track.signals().addAll(List.of(signals));
        return track;
    }

    private static Signal hit(double at, int count) {
        var data = new CompoundTag();
        data.putInt("count", count);
        return new Signal(at, "hit").data(data);
    }

    /** Also once the effect is over. */
    private static VFXEmitter emitter(TestContext ctx) {
        return ctx.get("emitter");
    }

    private static VFXEmitter playing(TestContext ctx) {
        return VfxTest.playing(ctx.get("effect"));
    }

    private static int alive(VFXEmitter emitter) {
        return emitter.instance() == null || emitter.instance().systems().isEmpty() ? 0 : VfxSim.particles(emitter.instance(), 0).size();
    }

    private static void equal(TestContext ctx, String what, Object expected, Object got) {
        ctx.check(what, expected.equals(got), expected, got);
    }

    // ---- what happens to them ----------------------------------------------------------------

    private static void cleared(ScenarioBuilder s) {
        s.step("lights that would shine for ever", ctx -> play(ctx, fx(List.of(), emitter("shines", "vfx"))))
                .waitUntil("they are there", ctx -> alive(emitter(ctx)) == 3)
                .step("clear all particles", ctx -> {
                    equal(ctx, "an output of lights", 1, emitter(ctx).lights().size());
                    ctx.require("the command runs", ClientCommandHandler.runCommand("photon_client clear_particles"));
                })
                .ticks(3)
                .step("nothing of it is kept", ctx -> {
                    ctx.check("no buffers", emitter(ctx).instance() == null);
                    ctx.check("no lights", emitter(ctx).lights().isEmpty());
                    VfxTest.stop();
                });
    }

    private static void nested(ScenarioBuilder s) {
        s.step("effects in an effect, each with a timeline", ctx -> {
                    var inner = VfxTest.effect("inner", fx(List.of(signals(hit(5, 3))), emitter("told", "inner")));
                    // instances are only filled in on loading
                    play(ctx, FXHelper.getFX(VfxTest.effect("outer", fx(List.of(signals(hit(25, 1))), emitter("told", "own"),
                            new FXInstanceObject(inner), new FXInstanceObject(inner)))));
                })
                .ticks(15)
                .step("a signal stays in the effect it is from", ctx -> nested(ctx, 0, 3))
                .ticks(20)
                .step("the outer one's goes everywhere", ctx -> nested(ctx, 1, 4))
                .step("stop", ctx -> VfxTest.stop());
    }

    private static void nested(TestContext ctx, int own, int inner) {
        int instances = 0;
        for (var object : ctx.<BlockEffectExecutor>get("effect").getRuntime().objects.values()) {
            if (!(object instanceof VFXEmitter emitter)) continue;
            boolean isOwn = emitter.getName().equals("own");
            if (!isOwn) instances++;
            equal(ctx, emitter.getName(), isOwn ? own : inner, alive(emitter));
        }
        equal(ctx, "instances", 2, instances);
    }

    private static void inactive(ScenarioBuilder s) {
        s.step("one that is switched on later", ctx -> {
                    var emitter = emitter("told", "vfx");
                    var on = PhotonTrackTypes.ACTIVATOR.create().targetId(emitter.id());
                    on.clips().add(new Clip(10, 1000, 1));
                    play(ctx, fx(List.of(on, signals(hit(5, 3), hit(20, 2))), emitter));
                })
                .ticks(5)
                .step("tell it something meanwhile", ctx -> emitter(ctx).send("hit", 10))
                .ticks(20)
                .step("it only heard what came after", ctx -> {
                    equal(ctx, "particles", 2, alive(emitter(ctx)));
                    VfxTest.stop();
                });
    }

    private static void immortal(ScenarioBuilder s) {
        s.step("particles without a lifetime, for a second", ctx -> {
                    var emitter = emitter("immortal", "vfx");
                    emitter.getConfig().setLooping(false);
                    emitter.getConfig().setDuration(20);
                    play(ctx, fx(List.of(), emitter));
                    ctx.put("runtime", ctx.<BlockEffectExecutor>get("effect").getRuntime());
                })
                .ticks(10)
                .step("they are there", ctx -> equal(ctx, "particles", 5, alive(emitter(ctx))))
                .ticks(15)
                .step("shrink away for a while", ctx -> ctx.check("still there", emitter(ctx).instance() != null && !ctx.<FXRuntime>get("runtime").isFinished()))
                .ticks(35)
                .step("and go with it", ctx -> {
                    ctx.check("no buffers", emitter(ctx).instance() == null);
                    ctx.check("the effect is over", ctx.<FXRuntime>get("runtime").isFinished());
                    VfxTest.stop();
                });
    }

    private static void restarted(ScenarioBuilder s) {
        s.step("tell one something", ctx -> {
                    play(ctx, fx(List.of(), emitter("told", "vfx")));
                    emitter(ctx).send("hit", 5);
                })
                .waitUntil("it hears it", ctx -> alive(emitter(ctx)) == 5)
                .step("start it over and tell it something else", ctx -> {
                    emitter(ctx).send("hit", 50);
                    emitter(ctx).reset();
                    emitter(ctx).send("hit", 2);
                    equal(ctx, "nothing of before counts", 0, emitter(ctx).getParticleAmount());
                })
                .ticks(5)
                .step("only that", ctx -> {
                    equal(ctx, "particles", 2, alive(emitter(ctx)));
                    VfxTest.stop();
                });
    }

    private static void delayed(ScenarioBuilder s) {
        s.step("one that takes its time", ctx -> {
                    var emitter = emitter("steady", "vfx");
                    emitter.getConfig().setStartDelay(15);
                    play(ctx, fx(List.of(), emitter));
                })
                .ticks(10)
                .step("nothing yet", ctx -> equal(ctx, "particles", 0, emitter(ctx).getParticleAmount()))
                .waitUntil("then it plays", ctx -> alive(emitter(ctx)) > 5)
                .step("start it over", ctx -> emitter(ctx).reset())
                .ticks(8)
                .step("the old ones do not stay", ctx -> {
                    equal(ctx, "particles", 0, emitter(ctx).getParticleAmount());
                    ctx.check("it is still going to play", emitter(ctx).isAlive());
                })
                .waitUntil("it plays again", ctx -> emitter(ctx).getParticleAmount() > 0)
                .step("from the start", ctx -> {
                    int alive = alive(emitter(ctx));
                    ctx.check("few", alive < 12, "< 12", alive);
                    VfxTest.stop();
                });
    }

    private static void endlessReaction(ScenarioBuilder s) {
        s.step("a reaction whose timeline goes round and round", ctx -> {
                    var quiet = new ParticleEmitter();
                    quiet.config.setLooping(false);
                    quiet.config.setDuration(5);
                    var on = PhotonTrackTypes.ACTIVATOR.create().targetId(quiet.id());
                    on.clips().add(new Clip(0, 30, 1));
                    var fx = fx(List.of(on), quiet);
                    fx.getFxData().timeline().sections().add(new TimelineSection("Round", 0).repeat(TimelineSection.FOREVER));
                    fx.getFxData().timeline().sections().add(new TimelineSection("Never", 20));
                    var emitter = emitter("reports", "vfx");
                    emitter.getConfig().getReactions().add(new EventReaction("OnOutput", new EffectReaction(VfxTest.effect("endless", fx))));
                    play(ctx, fx(List.of(), emitter));
                })
                .waitUntil("it starts", ctx -> !emitter(ctx).getSpawned().isEmpty())
                .ticks(5)
                .step("end what started it", ctx -> {
                    var spawned = emitter(ctx).getSpawned().getFirst();
                    ctx.check("it goes on by itself", spawned.isValid() && spawned.loopsForever());
                    ctx.put("spawned", spawned);
                    emitter(ctx).remove(false);
                })
                .ticks(3)
                .step("it ends too", ctx -> {
                    ctx.check("it does", !ctx.<FXRuntime>get("spawned").isValid());
                    VfxTest.stop();
                });
    }

    private static void endedByItsListener(ScenarioBuilder s) {
        s.step("an effect that is stopped by what it reports", ctx -> {
                    play(ctx, fx(List.of(), emitter("reports", "vfx")));
                    var runtime = ctx.<BlockEffectExecutor>get("effect").getRuntime();
                    ctx.put("runtime", runtime);
                    emitter(ctx).listen("OnOutput", event -> runtime.destroy(true));
                })
                .waitUntil("it is", ctx -> !ctx.<FXRuntime>get("runtime").isValid())
                .ticks(3)
                .step("without a trace", ctx -> {
                    ctx.check("no buffers", emitter(ctx).instance() == null);
                    VfxTest.stop();
                });
    }

    /** As many pixels, however large the object is. */
    private static void sized(ScenarioBuilder s) {
        for (int scale : new int[] {1, 4}) {
            s.step("an object of size " + scale, ctx -> {
                        var emitter = emitter("sized", "vfx");
                        emitter.transform().scale(new Vector3f(scale));
                        play(ctx, fx(List.of(), emitter));
                    })
                    .waitUntil("it plays", ctx -> alive(emitter(ctx)) == 1)
                    .frames(5)
                    .screenshot("sized" + scale)
                    .step("stop", ctx -> VfxTest.stop())
                    .frames(5)
                    .screenshot("empty" + scale);
        }
        s.step("looks the same", ctx -> {
            var widths = new ArrayList<Double>();
            for (int scale : new int[] {1, 4}) {
                var with = ScreenshotCompare.load(ctx, "sized" + scale);
                var without = ScreenshotCompare.load(ctx, "empty" + scale);
                ctx.require("both captures are readable", with != null && without != null);
                widths.add((double) with.diff(without, 24, with.middle(0.2)).count());
            }
            ctx.check("there is something", widths.getFirst() > 5000, "> 5000", widths.getFirst());
            double times = widths.getLast() / widths.getFirst();
            ctx.check("as large", Math.abs(times - 1) < 0.05, 1, times);
        });
    }

    // ---- what is saved meanwhile -------------------------------------------------------------

    private static final IResourcePath FUNCTION = BuiltinResourceProvider.TYPE.createFullPath("uitest_function");

    private static BuiltinResourceProvider<CompoundTag> functions() {
        var providers = PhotonShaderFunctionGraphResource.INSTANCE.getResourceInstance().getBuiltinProviders().get(BuiltinResourceProvider.TYPE);
        return (BuiltinResourceProvider<CompoundTag>) providers.getFirst();
    }

    private static ShaderFunctionGraph function() {
        return PhotonShaderFunctionGraphResource.INSTANCE.deserializeGraphResource(functions().getResource(FUNCTION), null);
    }

    private static void saveFunction(ShaderFunctionGraph function, NodeModel code, float result) {
        VFXGraph.setOption(code, ExpressionNode.OPTION, ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(),
                List.of(new ExpressionNode.PortSpec("value", "FLOAT")), "value = " + result + ";")));
        functions().addResource(FUNCTION, PhotonShaderFunctionGraphResource.INSTANCE.serializeGraphResource(function));
    }

    /** @return the port its result has where it is called */
    private static String newFunction(float result) {
        var function = PhotonShaderFunctionGraphResource.INSTANCE.createGraph();
        var declaration = (VariableDeclarationModelBase) function.graphModel.createVariable("result", TypeHandles.FLOAT, 0f, VariableKind.OUTPUT);
        var code = (NodeModel) CustomGraphModelImpl.createNodeFromData(new GraphNodeCreationData(
                function.graphModel, new Vector2f(), SpawnFlags.DEFAULT, null), ExpressionNode.class);
        VFXGraph.setOption(code, ExpressionNode.OPTION, ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(),
                List.of(new ExpressionNode.PortSpec("value", "FLOAT")), "")));
        function.graphModel.createWire(function.graphModel.createVariableNode(declaration, new Vector2f(), null, null).getInputPort(),
                code.getOutputsById().get("value"));
        saveFunction(function, code, result);
        return declaration.getUid().toString();
    }

    private static void savedElsewhere(ScenarioBuilder s) {
        s.step("a graph with a shader function", ctx -> {
                    var result = newFunction(0.25f);
                    VfxTest.graph("calls", graph -> {
                        graph.graphModel.setReferenceResolver(path -> function());
                        var system = new VfxGraphs(graph).capacity(16).burst(1).start(SetAttributeBlock.Lifetime.class, 100f);
                        var call = graph.graphModel.createNodeWithType(SubgraphNodeModel.class, "call", new Vector2f(), null,
                                node -> node.setExternalSubgraph(FUNCTION), SpawnFlags.DEFAULT);
                        call.defineNode();
                        graph.connect(call, result, system.each(SetAttributeBlock.Size.class), "value");
                    });
                    play(ctx, fx(List.of(), emitter("calls", "vfx")));
                })
                .waitUntil("it plays", ctx -> alive(emitter(ctx)) == 1)
                .step("with what the function says", ctx -> size(ctx, 0.25f))
                .step("save the function", ctx -> {
                    var function = function();
                    var code = function.graphModel.getNodeModels().stream().filter(node -> node instanceof NodeModel model
                            && model.getOutputsById().containsKey("value")).findFirst().orElseThrow();
                    saveFunction(function, (NodeModel) code, 0.75f);
                })
                .ticks(5)
                .step("it follows", ctx -> size(ctx, 0.75f))
                .step("stop", ctx -> VfxTest.stop())
                .teardown("no function", ctx -> functions().removeResource(FUNCTION));
    }

    private static void size(TestContext ctx, float expected) {
        equal(ctx, "particles", 1, alive(emitter(ctx)));
        equal(ctx, "size", expected, VfxSim.particles(emitter(ctx).instance(), 0).getFirst().get("size"));
    }

    // ---- with the frames ---------------------------------------------------------------------

    private static void lifted(ScenarioBuilder s) {
        s.step("particles on something that rises", ctx -> {
                    var lift = new ColliderObject();
                    lift.config.setShape(ColliderConfig.Shape.Box);
                    lift.config.setSize(new Vector3f(6, 1, 6));
                    lift.transform().position(new Vector3f(0, -0.5f, 0));
                    var track = (AnimationTrack) PhotonTrackTypes.ANIMATION.create().targetId(lift.id());
                    var place = PositionPropertyType.INSTANCE.create(lift);
                    for (int axis = 0; axis < 3; axis++) {
                        place.putKey(axis, 0, axis == 1 ? -0.5f : 0);
                        place.putKey(axis, 20, axis == 1 ? -0.5f : 0);
                        place.putKey(axis, 60, axis == 1 ? 7.5f : 0);
                    }
                    track.properties().add(place);
                    play(ctx, fx(List.of(track), emitter("lies", "vfx"), lift));
                    ctx.put("deepest", 0f);
                    ctx.put("looks", 0);
                })
                .waitUntil("they lie on it", ctx -> alive(emitter(ctx)) == 50)
                .ticks(15)
                .waitUntil("they come up with it", ctx -> {
                    var emitter = emitter(ctx);
                    ColliderObject lift = null;
                    for (var object : ctx.<BlockEffectExecutor>get("effect").getRuntime().objects.values()) {
                        if (object instanceof ColliderObject found) lift = found;
                    }
                    float top = lift.transform().localPosition().y + 0.5f;
                    float lowest = (float) VfxSim.min(VfxSim.particles(emitter.instance(), 0), p -> p.get("position", 1));
                    ctx.put("deepest", Math.max(ctx.<Float>get("deepest"), top - lowest));
                    ctx.put("looks", ctx.<Integer>get("looks") + 1);
                    return top > 6;
                })
                .step("without sinking in", ctx -> {
                    float deepest = ctx.get("deepest");
                    ctx.log("deepest %.3f in %d frames".formatted(deepest, ctx.<Integer>get("looks")));
                    // it rises by 0.2 in a tick
                    ctx.check("less than half a tick", deepest < 0.1f, "< 0.1", deepest);
                    VfxTest.stop();
                });
    }
}
