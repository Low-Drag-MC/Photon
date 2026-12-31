package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.timeline.AnimationTrack;
import com.lowdragmc.photon.client.fx.timeline.PhotonSignals;
import com.lowdragmc.photon.client.fx.timeline.Signal;
import com.lowdragmc.photon.client.fx.timeline.SignalTrack;
import com.lowdragmc.photon.client.fx.timeline.Track;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.EffectReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.EventReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.IVFXReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.SignalReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.SoundReaction;
import com.lowdragmc.photon.client.light.DynamicLight;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.volume.MeshVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.operator.ShapeDistanceNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.gui.editor.view.timeline.PhotonTrackTypes;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameRules;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** The object that plays a graph: what a timeline and code can do with it, what it saves, and when it is over. */
@LDLRegisterClient(name = "vfx_emitters", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEmittersScenario implements UIScenario {
    private static final UUID ID = UUID.fromString("7d0a0c8e-3a40-4c6e-9f5e-0d5f4a1c2b3d");
    private static final Vector3d AT = new Vector3d();

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> LightTestConfig.selectShaderPack(null))
                .step("graphs", VfxEmittersScenario::graphs)
                .step("look ahead", ctx -> {
                    ctx.requirePlayer().setXRot(0);
                    VfxTest.glError();
                })
                .frames(5);
        signals(s);
        code(s);
        reactions(s);
        saved(s);
        animated(s);
        lights(s);
        unseen(s);
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("clean up", ctx -> {
                    VfxTest.clean();
                    LightTestConfig.restore();
                });
    }

    private static void graphs(TestContext ctx) {
        VfxTest.graph("events", graph -> {
            var system = new VfxGraphs(graph).capacity(256).start(SetAttributeBlock.Lifetime.class, 0.4f)
                    .inherit("position").inherit("velocity").inherit("size");
            var event = graph.addContext(EventContext.class, 300, -400);
            VFXGraph.setOption(event, EventContext.NAME, "hit");
            graph.flow(event, system.initialize);
            var out = graph.addContext(OutputEventContext.class, 300, 0);
            var trigger = system.each(TriggerBlock.class);
            VFXGraph.setOption(trigger, TriggerBlock.WHEN, TriggerBlock.DEATH);
            graph.connect(trigger, TriggerBlock.EVENT, out, VFXContext.FLOW_IN);
        });
        VfxTest.graph("births", graph -> new VfxGraphs(graph).capacity(256).rate(20).start(SetAttributeBlock.Lifetime.class, 1f));
        VfxTest.graph("lights", graph -> {
            var system = new VfxGraphs(graph, LightOutputContext.class).capacity(256).burst(3).start(SetAttributeBlock.Lifetime.class, 100f)
                    .start(SetAttributeBlock.Color.class, new HDRColor(1, 0.5f, 0.25f, 0.5f, 1))
                    .startBetween(SetAttributeBlock.Position.class, new Vector3f(-1), new Vector3f(1))
                    .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-0.2f), new Vector3f(0.2f));
            VFXGraph.setInput(system.output, "intensity", 60f);
            VFXGraph.setInput(system.output, "range", 12f);
        });
        VfxTest.graph("many lights", graph -> {
            var system = new VfxGraphs(graph, LightOutputContext.class).capacity(256).burst(100).start(SetAttributeBlock.Lifetime.class, 100f)
                    .startBetween(SetAttributeBlock.Position.class, new Vector3f(-1), new Vector3f(1))
                    .start(SetAttributeBlock.Velocity.class, new Vector3f(0, 1, 0));
            VFXGraph.setOption(system.output, LightOutputContext.MOST, 8);
            VFXGraph.setOption(system.output, LightOutputContext.SPOT, true);
        });
        VfxTest.graph("variables", graph -> {
            var system = new VfxGraphs(graph).capacity(256).start(SetAttributeBlock.Lifetime.class, 100f);
            var burst = graph.addBlock(system.spawn, SpawnBurstBlock.class);
            graph.expose("count", TypeHandles.FLOAT, 3f, burst, "count");
            graph.expose("tint", TypeHandles.HDR_COLOR, new HDRColor(1, 1, 1, 1, 1), graph.addBlock(system.initialize, SetAttributeBlock.Color.class), "value");
            graph.expose("where", VFXTypes.MESH, new MeshValue(new ObjModelSource(ResourceLocation.parse("photon:models/cube.obj"))),
                    graph.addBlock(system.initialize, PositionMeshBlock.class), "mesh");
            var volume = graph.addNode(ShapeDistanceNode.class, -300, 0);
            VFXGraph.setOption(volume, ShapePorts.OPTION, "volume");
            graph.expose("around", VFXTypes.VOLUME, VolumeValue.defaultValue(), volume, "volume");
            graph.connect(volume, "distance", system.each(SetAttributeBlock.Size.class), "value");
            var moved = system.each(SetAttributeBlock.Any.class);
            VFXGraph.setOption(moved, AttributeOption.ATTRIBUTE, "texIndex");
            graph.expose("speed", TypeHandles.FLOAT, 1f, moved, "value");
        });
    }

    /** Turned away from, one goes on and the other stands still. */
    private static void unseen(ScenarioBuilder s) {
        s.step("two in view", ctx -> {
                    var player = ctx.requirePlayer();
                    for (var pause : new boolean[]{false, true}) {
                        var emitter = emitter("births");
                        emitter.getConfig().getCull().setEnable(true);
                        emitter.getConfig().setPauseUnseen(pause);
                        VfxTest.play(ctx, player.blockPosition().relative(player.getDirection(), 5), emitter);
                        ctx.put("pause " + pause, VfxTest.playing());
                    }
                })
                .ticks(20)
                .step("both play", ctx -> {
                    for (var pause : new boolean[]{false, true}) {
                        double clock = ctx.<VFXEmitter>get("pause " + pause).instance().clock();
                        ctx.check("pause " + pause, clock > 0.7, "> 0.7", clock);
                    }
                    ctx.requirePlayer().setYRot(ctx.requirePlayer().getYRot() + 180);
                })
                .ticks(10)
                .step("remember when", ctx -> {
                    for (var pause : new boolean[]{false, true}) {
                        ctx.put("clock " + pause, ctx.<VFXEmitter>get("pause " + pause).instance().clock());
                    }
                })
                .ticks(20)
                .step("only one goes on", ctx -> {
                    double on = since(ctx, false), still = since(ctx, true);
                    ctx.check("the first", on > 0.8, "> 0.8", on);
                    ctx.check("not the other", still == 0, 0, still);
                    ctx.requirePlayer().setYRot(ctx.requirePlayer().getYRot() - 180);
                })
                .ticks(10)
                .step("looked at, it goes on from there", ctx -> {
                    double on = since(ctx, true);
                    ctx.check("as long as it is seen", on > 0.2 && on < 0.7, "0.2 .. 0.7", on);
                    var emitter = ctx.<VFXEmitter>get("pause true");
                    ctx.check("with its particles", emitter.instance().alive() > 5, "> 5", emitter.instance().alive());
                    VfxTest.stop();
                });
    }

    private static double since(TestContext ctx, boolean pause) {
        return ctx.<VFXEmitter>get("pause " + pause).instance().clock() - ctx.<Double>get("clock " + pause);
    }

    private static VFXEmitter emitter(String graph) {
        var emitter = VfxTest.emitter(VfxTest.path(graph));
        emitter.setName("vfx");
        emitter.transform()._setInternalID(ID);
        return emitter;
    }

    private static BlockEffectExecutor play(TestContext ctx, IFXObject object, List<? extends Track> tracks) {
        var fx = new FX();
        fx.getFxData().objects().add(object);
        fx.getFxData().timeline().tracks().addAll(tracks);
        var player = ctx.requirePlayer();
        var at = BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(4)));
        AT.set(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5);
        return VfxTest.play(ctx, at, fx);
    }

    private static VFXEmitter playing(TestContext ctx) {
        return VfxTest.playing(ctx.get("effect"));
    }

    private static void signals(ScenarioBuilder s) {
        s.step("an effect whose timeline gives a signal", ctx -> {
                    var track = (SignalTrack) PhotonTrackTypes.SIGNAL.create();
                    track.signals().add(new Signal(5, "nobody"));
                    var data = new CompoundTag();
                    data.putInt("count", 7);
                    data.putFloat("size", 0.25f);
                    data.put("position", floats(0, 1, 0));
                    data.put("velocity", floats(0, 2, 0));
                    track.signals().add(new Signal(20, "hit").data(data));
                    var emitter = emitter("events");
                    emitter.getConfig().setLooping(false);
                    emitter.getConfig().setDuration(60);
                    ctx.put("effect", play(ctx, emitter, List.of(track)));
                    ctx.put("told", new ArrayList<VFXEvent>());
                    playing(ctx).listen("OnOutput", ctx.<List<VFXEvent>>get("told")::add);
                })
                .ticks(12)
                .step("it waits", ctx -> {
                    ctx.require("it is still there", playing(ctx).instance() != null);
                    ctx.check("without particles", particles(ctx).isEmpty(), 0, particles(ctx).size());
                })
                .waitUntil("the signal came", ctx -> !particles(ctx).isEmpty())
                .step("births as it says", ctx -> {
                    var particles = particles(ctx);
                    ctx.check("as many", particles.size() == 7, 7, particles.size());
                    var p = particles.getFirst();
                    near(ctx, "as large", 0.25, p.get("size"), 1e-4);
                    near(ctx, "as fast", 2, p.get("velocity", 1), 1e-4);
                    near(ctx, "there, and on its way", 1 + 2 * p.get("age"), p.get("position", 1), 1e-3);
                })
                .timeoutMs(5000)
                .waitUntil("they report their end", ctx -> ctx.<List<VFXEvent>>get("told").size() >= 7)
                .step("where they ended", ctx -> {
                    var told = ctx.<List<VFXEvent>>get("told");
                    ctx.check("one each", told.size() == 7, 7, told.size());
                    near(ctx, "in the world", AT.y + 1 + 2 * 0.4, told.getFirst().position().y, 0.12);
                    ctx.check("it still waits for more", playing(ctx).instance() != null);
                })
                .timeoutMs(8000)
                .waitUntil("its time is over", ctx -> playing(ctx).instance() == null)
                .step("stop", ctx -> VfxTest.stop());
    }

    private static net.minecraft.nbt.ListTag floats(float... values) {
        var list = new net.minecraft.nbt.ListTag();
        for (float value : values) list.add(net.minecraft.nbt.FloatTag.valueOf(value));
        return list;
    }

    private static void code(ScenarioBuilder s) {
        s.step("an event sent before anything runs", ctx -> {
                    ctx.put("effect", play(ctx, emitter("events"), List.of()));
                    playing(ctx).send("hit", 4, new Vector3d(AT).add(1, 0, 0), Map.of("velocity", new Vector3f(1, 0, 0), "size", 2));
                    playing(ctx).send("nothing of that name", 4);
                })
                .timeoutMs(5000)
                .waitUntil("is not lost", ctx -> playing(ctx).instance() != null && !particles(ctx).isEmpty())
                .step("nor what it says", ctx -> {
                    var particles = particles(ctx);
                    ctx.check("as many", particles.size() == 4, 4, particles.size());
                    var p = particles.getFirst();
                    near(ctx, "where", 1 + p.get("age"), p.get("position", 0), 1e-3);
                    near(ctx, "as large", 2, p.get("size"), 1e-4);
                })
                .step("it is told to end", ctx -> playing(ctx).remove(false))
                .timeoutMs(5000)
                .waitUntil("and waits for nothing more", ctx -> playing(ctx).instance() == null)
                .step("stop", ctx -> VfxTest.stop());
    }

    private static void reactions(ScenarioBuilder s) {
        s.step("reactions to what it reports", ctx -> {
                    var emitter = emitter("events");
                    var reactions = emitter.getConfig().getReactions();
                    var signal = new SignalReaction();
                    signal.setChannel("uitest");
                    var few = new EventReaction("OnOutput", signal);
                    few.setMost(3);
                    var spark = VfxTest.effect("spark", new ParticleEmitter());
                    var effect = new EffectReaction(spark);
                    effect.setScaled(true);
                    reactions.addAll(List.of(few, new EventReaction("OnOutput", effect), new EventReaction("OnOutput", new SoundReaction()),
                            new EventReaction("nothing of that name", new SoundReaction())));
                    var tag = emitter.serializeWrapper();
                    var loaded = (VFXEmitter) IFXObject.deserializeWrapper(tag);
                    ctx.require("it loads", loaded != null);
                    var back = loaded.getConfig().getReactions();
                    ctx.check("all come back", back.size() == 4 && back.getFirst().getMost() == 3
                            && back.getFirst().getAction() instanceof SignalReaction other && other.getChannel().equals("uitest")
                            && back.get(1).getAction() instanceof EffectReaction again && again.isScaled() && Objects.equals(again.getEffect(), spark));
                    ctx.check("saved again it is the same", tag.equals(loaded.serializeWrapper()), tag, loaded.serializeWrapper());
                    var foreign = new CompoundTag();
                    foreign.putString("type", "of_another_mod");
                    foreign.putInt("strength", 3);
                    var unknown = IVFXReaction.load(foreign);
                    ctx.check("one nobody knows is kept", foreign.equals(unknown.save()) && !(unknown instanceof SoundReaction), foreign, unknown.save());

                    var heard = new ArrayList<CompoundTag>();
                    PhotonSignals.Listener listener = (executor, channel, name, data, time) -> {
                        if (channel.equals("uitest") && name.equals("OnOutput")) heard.add(data);
                    };
                    PhotonSignals.register(listener);
                    ctx.put("listener", listener);
                    ctx.put("heard", heard);
                    ctx.put("effect", play(ctx, loaded, List.of()));
                    playing(ctx).send("hit", 5, new Vector3d(AT).add(1, 0, 0), Map.of("velocity", new Vector3f(1, 0, 0), "size", 2));
                })
                .timeoutMs(5000)
                .waitUntil("a signal", ctx -> !ctx.<List<CompoundTag>>get("heard").isEmpty())
                .ticks(3)
                .step("and an effect", ctx -> {
                    var heard = ctx.<List<CompoundTag>>get("heard");
                    ctx.check("as many as allowed", heard.size() == 3, 3, heard.size());
                    near(ctx, "from where it was", AT.x + 1.4, heard.getFirst().getList("position", net.minecraft.nbt.Tag.TAG_DOUBLE).getDouble(0), 0.12);
                    near(ctx, "with what it had", 2, heard.getFirst().getFloat("size"), 1e-4);
                    var spawned = playing(ctx).getSpawned();
                    ctx.check("an effect each", spawned.size() == 5, 5, spawned.size());
                    near(ctx, "in the same place", AT.x + 1.4, spawned.getFirst().root.getWorldPosition(new Vector3d()).x, 0.12);
                    ctx.put("spawned", List.copyOf(spawned));
                })
                .step("starting over", ctx -> {
                    playing(ctx).reset();
                    ctx.check("takes them along", ctx.<List<FXRuntime>>get("spawned").stream().noneMatch(FXRuntime::isValid));
                    PhotonSignals.unregister(ctx.get("listener"));
                })
                .step("stop", ctx -> VfxTest.stop());
    }

    /** Everything it saves, there and back again, and what comes back plays. */
    private static void saved(ScenarioBuilder s) {
        s.step("save it and load it", ctx -> {
                    var emitter = emitter("variables");
                    var config = emitter.getConfig();
                    config.setDuration(77);
                    config.setLooping(false);
                    config.setPrewarm(3);
                    var sphere = new ObjModelSource(ResourceLocation.parse("photon:models/sphere.obj"));
                    config.getVariables().put("count", 21f);
                    config.getVariables().put("tint", new HDRColor(0.2f, 0.4f, 0.6f, 0.8f, 1));
                    config.getVariables().put("where", new MeshValue(sphere));
                    config.getVariables().put("around", new VolumeValue(new MeshVolumeSource(sphere)));
                    var output = VFXPrograms.get(VfxTest.path("variables")).program().systems().getFirst().system().outputs().getFirst();
                    var setting = config.output(output);
                    setting.setLayer(RendererSetting.Layer.Opaque);
                    setting.getMaterials().clear();
                    setting.getMaterials().add(new MaterialSetting(new KilaMaterial()));
                    setting.getMaterials().add(new MaterialSetting(new KilaMaterial()));

                    var tag = emitter.serializeWrapper();
                    ctx.require("it saves", tag != null);
                    var loaded = (VFXEmitter) IFXObject.deserializeWrapper(tag);
                    ctx.require("it loads", loaded != null);
                    var back = loaded.getConfig();
                    ctx.check("the graph", back.getGraph().equals(config.getGraph()), config.getGraph(), back.getGraph());
                    ctx.check("its times", back.getDuration() == 77 && !back.isLooping() && back.getPrewarm() == 3);
                    ctx.check("a mesh", config.getVariables().get("where").equals(back.getVariables().get("where")), config.getVariables().get("where"), back.getVariables().get("where"));
                    ctx.check("a volume", config.getVariables().get("around").equals(back.getVariables().get("around")), config.getVariables().get("around"), back.getVariables().get("around"));
                    ctx.check("how it is drawn", back.output(output).getLayer() == RendererSetting.Layer.Opaque
                            && back.output(output).getMaterials().size() == 2
                            && back.output(output).getMaterials().getFirst().getMaterial() instanceof KilaMaterial);
                    ctx.check("saved again it is the same", tag.equals(loaded.serializeWrapper()), tag, loaded.serializeWrapper());
                    ctx.put("effect", play(ctx, loaded, List.of()));
                })
                .timeoutMs(20_000)
                .waitUntil("it plays, with its volume made", ctx -> playing(ctx).instance() != null && !particles(ctx).isEmpty()
                        && particles(ctx).getFirst().get("size") < 1e6)
                .step("with what was saved", ctx -> {
                    var particles = particles(ctx);
                    ctx.check("as many", particles.size() == 21, 21, particles.size());
                    var p = particles.getFirst();
                    near(ctx, "the colour", 0.4, p.get("color", 1), 0.01);
                    near(ctx, "on the ball", 0, VfxSim.max(particles, q -> Math.abs(VfxSim.length(q, "position") - VfxSim.length(particles.getFirst(), "position"))), 0.02);
                    near(ctx, "which is where its volume says it is", 0, VfxSim.max(particles, q -> Math.abs(q.get("size"))), 0.03);
                })
                .step("stop", ctx -> VfxTest.stop());
    }

    private static void animated(ScenarioBuilder s) {
        s.step("a variable that a timeline moves", ctx -> {
                    var emitter = emitter("variables");
                    var type = emitter.getFXObjectType().animatableProperties(emitter).stream()
                            .filter(each -> each.path().equals("config.variables.speed")).findFirst();
                    ctx.require("it can be animated", type.isPresent());
                    var property = type.get().create(emitter);
                    property.putKey(0, 0, 0);
                    property.putKey(0, 100, 10);
                    var track = (AnimationTrack) PhotonTrackTypes.ANIMATION.create().targetId(ID);
                    track.properties().add(property);
                    ctx.put("effect", play(ctx, emitter, List.of(track)));
                })
                .ticks(40)
                .step("moves in the graph", ctx -> {
                    var p = particles(ctx).getFirst();
                    double seconds = playing(ctx).instance().clock();
                    ctx.check("moves in the graph", p.get("texIndex") > seconds && p.get("texIndex") < seconds * 3, "about " + seconds * 2, p.get("texIndex"));
                })
                .step("stop", ctx -> VfxTest.stop());
    }

    private static void lights(ScenarioBuilder s) {
        s.server("a dark night", sc -> {
                    LightSite.claim(sc.player());
                    sc.level().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, sc.level().getServer());
                    sc.level().setDayTime(18000);
                })
                .step("lights on", ctx -> LightTestConfig.set(PhotonConfig.INSTANCE.dynamicLights, true))
                .ticks(30)
                .screenshot("dark")
                .step("particles that shine", ctx -> ctx.put("effect", play(ctx, emitter("lights"), List.of())))
                .timeoutMs(10_000)
                .waitUntil("their light is known", ctx -> shining(ctx).size() == 3)
                .frames(20)
                .step("where they are, in their colour", ctx -> {
                    var lights = shining(ctx);
                    ctx.check("one each", lights.size() == 3, 3, lights.size());
                    double off = 0;
                    var origin = playing(ctx).instance().latestPose().origin();
                    for (var p : particles(ctx)) {
                        var at = new Vector3d(p.get("position", 0), p.get("position", 1), p.get("position", 2)).add(origin).add(centre(ctx));
                        off = Math.max(off, lights.stream().mapToDouble(light -> light.position.distance(at)).min().orElse(9));
                    }
                    near(ctx, "each at its particle", 0, off, 0.05);
                    var light = lights.getFirst();
                    near(ctx, "as red", 1, light.color.x, 0.01);
                    near(ctx, "as blue", 0.25, light.color.z, 0.01);
                    near(ctx, "half as strong when half gone", 30, light.intensity, 0.1);
                    near(ctx, "as far", 12, light.range, 0.01);
                })
                .screenshot("lit")
                .step("they light the world", ctx -> {
                    var dark = ScreenshotCompare.load(ctx, "dark");
                    var lit = ScreenshotCompare.load(ctx, "lit");
                    ctx.require("both captures are readable", dark != null && lit != null);
                    double before = dark.mean(dark.middle(0.8))[0], after = lit.mean(lit.middle(0.8))[0];
                    ctx.check("brighter", after > before + 5, "> " + (before + 5), after);
                    VfxTest.stop();
                })
                .step("too many", ctx -> ctx.put("effect", play(ctx, emitter("many lights"), List.of())))
                .timeoutMs(10_000)
                .waitUntil("some of them shine", ctx -> !shining(ctx).isEmpty())
                .frames(10)
                .step("no more than asked for", ctx -> {
                    var lights = shining(ctx);
                    ctx.check("at most eight", lights.size() > 4 && lights.size() <= 8, "5 to 8", lights.size());
                    ctx.check("the way they fly", lights.stream().allMatch(light -> light.type == DynamicLight.Type.SPOT && light.direction.y > 0.9));
                    ctx.put("before", lights);
                })
                .frames(10)
                .step("and the same ones", ctx -> {
                    var before = ctx.<List<DynamicLight>>get("before");
                    var now = shining(ctx);
                    // straight up: across they stay where they were
                    ctx.check("as before", now.size() == before.size() && now.stream().allMatch(light -> before.stream().anyMatch(old ->
                            Math.hypot(old.position.x - light.position.x, old.position.z - light.position.z) < 1e-3)));
                    VfxTest.stop();
                    ctx.check("none once it is over", ctx.<BlockEffectExecutor>get("effect").getRuntime() == null
                            || VfxTest.playing(ctx.get("effect")).lights().isEmpty());
                })
                .teardownServer("daylight", sc -> LightSite.release(sc.player()));
    }

    private static Vector3d centre(TestContext ctx) {
        return new Vector3d(playing(ctx).instance().latestPose().localToWorld().getTranslation(new Vector3f()));
    }

    private static List<DynamicLight> shining(TestContext ctx) {
        var found = new ArrayList<DynamicLight>();
        playing(ctx).lights().forEach(output -> output.submit(() -> {
            found.add(new DynamicLight());
            return found.getLast();
        }));
        return found;
    }

    private static List<Particle> particles(TestContext ctx) {
        var instance = playing(ctx).instance();
        return instance == null || instance.systems().isEmpty() ? List.of() : VfxSim.particles(instance, 0);
    }

    private static void near(TestContext ctx, String what, double expected, double got, double within) {
        ctx.check(what, Math.abs(expected - got) <= within, expected, got);
    }
}
