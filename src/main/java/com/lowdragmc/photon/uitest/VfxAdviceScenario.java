package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphLogger;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BrokenModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.EmitterTemplates;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FlipbookBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionPieceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.FeedSmokeContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshInfoNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.network.chat.contents.TranslatableContents;

/** What the editor warns of although it runs, and what it leaves alone. */
@LDLRegisterClient(name = "vfx_advice", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxAdviceScenario implements UIScenario {
    private static final String ROOM = "vfx.warn.no_room", OUTPUT = "vfx.warn.no_output", BIRTHS = "vfx.warn.no_births", TARGET = "vfx.warn.no_target",
            FRAMES = "vfx.warn.no_frames", PIECES = "vfx.warn.few_pieces", PIECE_ROOM = "vfx.warn.no_room_for_pieces", DEPTH = "vfx.warn.no_depth",
            OPAQUE = "vfx.warn.opaque_alpha", THIN = "vfx.warn.thin_smoke";
    /** Nobody but the one who made it knows what it should be. */
    private static final Set<String> UP_TO_YOU = Set.of(TARGET, FRAMES);

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "vfx").scenarioTimeoutMs(30_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("room for all of them", ctx -> {
            says(ctx, "a hundred a second for two seconds in 150", List.of(ROOM), graph -> steady(graph, 150, 100, 2));
            says(ctx, "in 200", List.of(), graph -> steady(graph, 200, 100, 2));
            says(ctx, "a lifetime between one and three seconds counts as two", List.of(), graph -> {
                var system = emitter(graph).capacity(200);
                system.spawn(SpawnRateBlock.class).input("rate", 100f);
                system.start(SetAttributeBlock.Lifetime.class).between(1f, 3f);
            });
            says(ctx, "without a lifetime they live for a second", List.of(ROOM), graph -> emitter(graph).capacity(150).spawn(SpawnRateBlock.class).input("rate", 200f));
            says(ctx, "a short spawner", List.of(), graph -> {
                var system = emitter(graph).capacity(150);
                system.spawner().option(SpawnContext.RUNS, SpawnContext.ONCE).input(SpawnContext.DURATION, 0.5f);
                system.spawn(SpawnRateBlock.class).input("rate", 200f);
                system.start(SetAttributeBlock.Lifetime.class).input("value", 5f);
            });
            says(ctx, "a burst", List.of(ROOM), graph -> emitter(graph).capacity(64).spawn(SpawnBurstBlock.class).input("count", 100f));
            says(ctx, "one that kills them early", List.of(), graph -> {
                var system = steady(graph, 150, 100, 2);
                system.update(KillShapeBlock.class);
            });
            says(ctx, "a computed rate", List.of(), graph -> {
                var system = steady(graph, 150, 100, 2);
                graph.connect(graph.node(EffectTimeNode.class).model(), "time", system.spawn(SpawnRateBlock.class).model(), "rate");
            });
        });
        s.step("a particle for each piece", ctx -> {
            says(ctx, "thirty for forty", List.of(PIECES), graph -> broken(graph, 40, 100).spawn(SpawnBurstBlock.class));
            says(ctx, "forty", List.of(), graph -> broken(graph, 40, 100).spawn(SpawnBurstBlock.class).input("count", 40f));
            says(ctx, "no room", List.of(PIECE_ROOM), graph -> broken(graph, 400, 100).spawn(SpawnBurstBlock.class));
            says(ctx, "counted", List.of(), graph -> graph.connect(graph.node(MeshInfoNode.class).model(), MeshInfoNode.PIECES,
                    broken(graph, 40, 100).spawn(SpawnBurstBlock.class).model(), "count"));
            says(ctx, "one at a time", List.of(), graph -> broken(graph, 40, 100).spawn(SpawnRateBlock.class));
            says(ctx, "as a variable", List.of(PIECES), graph -> {
                var system = emitter(graph).capacity(100);
                system.spawn(SpawnBurstBlock.class);
                graph.expose("mesh", VFXTypes.MESH, new MeshValue(new BrokenModelSource(new JsonModelSource(), 60)), system.start(PositionPieceBlock.class).model(), "mesh");
            });
        });
        s.step("something to see", ctx -> {
            says(ctx, "no output", List.of(OUTPUT), graph -> graph.system().spawn(SpawnRateBlock.class));
            says(ctx, "an output that is off", List.of(OUTPUT), graph -> {
                var system = graph.system();
                system.spawn(SpawnRateBlock.class);
                system.output(QuadOutputContext.class).model().setState(ModelState.DISABLED);
            });
            says(ctx, "opaque, in no order", List.of(DEPTH), graph -> opaque(graph, false));
            says(ctx, "opaque as it should be", List.of(), graph -> opaque(graph, true));
            says(ctx, "one that is off as a whole", List.of(), graph -> {
                emitter(graph).spawn(SpawnRateBlock.class);
                var other = graph.system();
                other.spawn(SpawnRateBlock.class);
                VFXOutline.of(graph).emitters().getLast().initialize().setState(ModelState.DISABLED);
            });
            says(ctx, "others follow it", List.of(), graph -> {
                graph.system().named("leaders").spawn(SpawnBurstBlock.class);
                var system = emitter(graph);
                system.spawn(SpawnRateBlock.class);
                graph.connect(graph.node(OtherParticleNode.class).option(SystemReference.SYSTEM, "leaders").model(), "value",
                        system.update(SetAttributeBlock.Position.class).model(), "value");
            });
            says(ctx, "it sets off others", List.of(), graph -> {
                var sparks = emitter(graph);
                var rockets = graph.system();
                rockets.spawn(SpawnBurstBlock.class);
                rockets.trigger(TriggerBlock.DEATH, sparks);
            });
        });
        s.step("something happens", ctx -> {
            says(ctx, "an empty spawner", List.of(BIRTHS), graph -> emitter(graph).spawner());
            says(ctx, "a trigger that leads nowhere", List.of(TARGET), graph -> {
                var system = emitter(graph);
                system.spawn(SpawnBurstBlock.class);
                system.update(TriggerBlock.class);
            });
            says(ctx, "one that is off", List.of(), graph -> {
                var system = emitter(graph);
                system.spawn(SpawnBurstBlock.class);
                system.update(TriggerBlock.class).model().setState(ModelState.DISABLED);
            });
            says(ctx, "a flipbook without a sheet", List.of(FRAMES), graph -> {
                var system = emitter(graph);
                system.spawn(SpawnBurstBlock.class);
                system.update(FlipbookBlock.class);
            });
            says(ctx, "a mesh that is to fade and cannot", List.of(OPAQUE), graph -> fading(graph, "surface:own"));
            says(ctx, "one that dissolves", List.of(), graph -> fading(graph, "surface:dissolve"));
            says(ctx, "one particle with a wisp of smoke", List.of(THIN), graph -> smoking(graph, 1, 3));
            says(ctx, "one with more", List.of(), graph -> smoking(graph, 1, 30));
            says(ctx, "many with little each", List.of(), graph -> smoking(graph, 30, 1));
            says(ctx, "one that others add to", List.of(), graph -> {
                smoking(graph, 1, 3);
                var feeds = graph.system().named("feeds");
                feeds.spawn(SpawnBurstBlock.class);
                feeds.output(FeedSmokeContext.class);
            });
            says(ctx, "one with a sheet", List.of(), graph -> {
                var system = emitter(graph);
                system.spawn(SpawnBurstBlock.class);
                system.update(FlipbookBlock.class).option(FlipbookBlock.COLUMNS, 4);
            });
        });
        s.step("nothing about a new graph", ctx -> says(ctx, "a new graph", List.of(), new VFXGraph()));
        s.step("or a template", ctx -> EmitterTemplates.all().forEach((name, template) -> {
            var graph = new VFXGraph(false);
            template.accept(graph.system());
            says(ctx, name, List.of(), graph);
        }));
        s.step("or a preset", ctx -> VFXPresets.all().forEach((name, preset) -> says(ctx, name, List.of(), preset.get())));
    }

    private static void fading(VFXGraph graph, String material) {
        var system = graph.system();
        system.spawn(SpawnBurstBlock.class);
        system.output(MeshOutputContext.class).material(MaterialLibrary.get(material), BlendMode.Preset.OPAQUE)
                .block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "alpha");
    }

    private static void smoking(VFXGraph graph, int particles, float each) {
        var system = graph.system();
        system.spawn(SpawnBurstBlock.class).input("count", (float) particles);
        system.output(SmokeOutputContext.class).input("smokeRate", each);
    }

    private static VFXSystemBuilder emitter(VFXGraph graph) {
        var system = graph.system();
        system.output(QuadOutputContext.class);
        return system;
    }

    private static void opaque(VFXGraph graph, boolean depth) {
        var system = graph.system();
        system.spawn(SpawnBurstBlock.class);
        system.output(MeshOutputContext.class).material(MaterialLibrary.get("surface:own"), BlendMode.Preset.OPAQUE)
                .look(look -> look.getMaterials().getFirst().setDepthMask(depth));
    }

    private static VFXSystemBuilder broken(VFXGraph graph, int pieces, int room) {
        var system = emitter(graph).capacity(room);
        system.start(PositionPieceBlock.class).input("mesh", new MeshValue(new BrokenModelSource(new JsonModelSource(), pieces)));
        return system;
    }

    private static VFXSystemBuilder steady(VFXGraph graph, int room, float rate, float seconds) {
        var system = emitter(graph).capacity(room);
        system.spawn(SpawnRateBlock.class).input("rate", rate);
        system.start(SetAttributeBlock.Lifetime.class).input("value", seconds);
        return system;
    }

    private static void says(TestContext ctx, String what, List<String> expected, Consumer<VFXGraph> build) {
        var graph = new VFXGraph(false);
        build.accept(graph);
        says(ctx, what, expected, graph);
        for (int i = 0; i < expected.size(); i++) {
            int fixes = logged(graph).get(i).fixes().size();
            for (int which = 0; which < fixes; which++) {
                var mended = new VFXGraph(false);
                build.accept(mended);
                var fix = logged(mended).get(i).fixes().get(which);
                fix.change().run();
                var left = keys(logged(mended));
                ctx.check(what + ", then \"" + fix.name().getString() + "\"", !left.contains(expected.get(i)), "not " + expected.get(i), left);
            }
            ctx.check(what + ": something to do about it", fixes > 0 || UP_TO_YOU.contains(expected.get(i)));
        }
    }

    private static void says(TestContext ctx, String what, List<String> expected, VFXGraph graph) {
        var said = keys(logged(graph));
        ctx.check(what, Objects.equals(expected, said), expected, said);
    }

    private static List<String> keys(List<GraphLogger.Entry> entries) {
        return entries.stream().map(entry -> entry.message().getContents() instanceof TranslatableContents text ? text.getKey() : entry.message().getString()).toList();
    }

    private static List<GraphLogger.Entry> logged(VFXGraph graph) {
        var log = new GraphLogger();
        graph.onGraphChanged(log);
        return log.getEntries();
    }
}
