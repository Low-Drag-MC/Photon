package com.lowdragmc.photon.uitest;

import static com.lowdragmc.photon.uitest.VfxSim.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.shadergraph.GraphVariableOverrides;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EntityAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ListItemNode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector4f;

/** One after the other: the items of a list that is given to a graph, and the entities around an effect. */
@LDLRegisterClient(name = "vfx_lists", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxListsScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    /** From the effect along x: the closest to it is not where a chain that goes on from there ends. */
    private static final double[] STANDS = {2, -2.5, -4, 3.5, 6};

    @Override
    public void define(ScenarioBuilder s) {
        for (var beyond : List.of(ListItemNode.REPEAT, ListItemNode.CLAMP, ListItemNode.NOTHING)) {
            s.step("items of a list, " + beyond, ctx -> items(ctx, beyond));
        }
        s.step("another list while it runs", VfxListsScenario::another)
                .step("a list is saved with an effect", VfxListsScenario::saved)
                .server("armor stands in a row", sc -> {
                    var origin = LightSite.claim(sc.player()).above(60);
                    ORIGIN.set(origin);
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    // out of reach: a player is one of the living, too
                    sc.player().teleportTo(sc.level(), origin.getX(), origin.getY() + 1, origin.getZ() - 18, 0, 0);
                    for (double x : STANDS) {
                        var stand = EntityType.ARMOR_STAND.create(sc.level());
                        if (stand == null) continue;
                        stand.moveTo(origin.getX() + x, origin.getY(), origin.getZ(), 0, 0);
                        stand.setNoGravity(true);
                        sc.level().addFreshEntity(stand);
                    }
                })
                .waitUntil("they are there", ctx -> stands(ctx).size() == STANDS.length)
                .step("the nearest first", ctx -> entities(ctx, EntityAtNode.NEAREST))
                .step("each the closest to the one before", ctx -> entities(ctx, EntityAtNode.CHAIN))
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("clean", ctx -> VfxTest.clean())
                .server("put the player back", sc -> {
                    for (var stand : sc.level().getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(24))) stand.discard();
                    LightSite.release(sc.player());
                });
    }

    private static ListValue list(int count, float from) {
        return new ListValue(IntStream.range(0, count).mapToObj(i -> new Vector4f(from + i, i * 2, -i, i * 0.5f)).toList());
    }

    /** Each particle keeps the item of its number less two. */
    private static VfxSim reading(ListValue start, String beyond) {
        return new VfxSim(graph -> {
            var system = system(graph);
            var item = graph.addNode(ListItemNode.class, 0, 0);
            VFXGraph.setOption(item, ListItemNode.BEYOND, beyond);
            graph.expose("places", VFXTypes.LIST, start, item, "list");
            index(graph, item, 2);
            var packed = expression(graph, "vector:VEC3 number:FLOAT found:BOOL count:INT", "all:VEC4", "all = vec4(vector.x, number, float(found), float(count));");
            for (var port : List.of("vector", "number", "found", "count")) graph.connect(item, port, packed, port);
            system.store(item, "value", "customData0");
            system.store(packed, "all", "customData1");
        });
    }

    private static VfxGraphs system(VFXGraph graph) {
        var system = new VfxGraphs(graph).burst(12).capacity(16).start(SetAttributeBlock.Lifetime.class, 100f);
        VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
        return system;
    }

    private static NodeModel expression(VFXGraph graph, String inputs, String outputs, String body) {
        var node = graph.addNode(ExpressionNode.class, -200, 0);
        VFXGraph.setOption(node, ExpressionNode.OPTION, VFXSystemBuilder.spec(inputs, outputs, body));
        return node;
    }

    private static void index(VFXGraph graph, NodeModel of, int less) {
        var id = graph.addNode(GetAttributeNode.class, -400, 0);
        VFXGraph.setOption(id, AttributeOption.ATTRIBUTE, "particleId");
        var index = expression(graph, "id:INT", "index:INT", "index = id - %d;".formatted(less));
        graph.connect(id, GetAttributeNode.VALUE, index, "id");
        graph.connect(index, "index", of, "index");
    }

    private static Vector4f data(Particle p, int which) {
        var name = "customData" + which;
        return new Vector4f(p.get(name, 0), p.get(name, 1), p.get(name, 2), p.get(name, 3));
    }

    private static List<Particle> inOrder(VfxSim sim) {
        return sim.particles().stream().sorted(Comparator.comparingDouble(p -> p.get("particleId"))).toList();
    }

    private static void items(TestContext ctx, String beyond) {
        try (var sim = reading(list(5, 10), beyond)) {
            check(ctx, sim, list(5, 10), beyond);
        }
        try (var sim = reading(ListValue.EMPTY, beyond)) {
            check(ctx, sim, ListValue.EMPTY, beyond);
        }
    }

    private static void check(TestContext ctx, VfxSim sim, ListValue list, String beyond) {
        var particles = inOrder(sim.run(0.1));
        ctx.check("all there", particles.size() == 12, 12, particles.size());
        int count = list.items().size(), wrong = 0;
        for (var particle : particles) {
            int index = (int) particle.get("particleId") - 2;
            int at = switch (beyond) {
                case ListItemNode.CLAMP -> Math.clamp(index, 0, Math.max(0, count - 1));
                case ListItemNode.NOTHING -> index;
                default -> count == 0 ? 0 : Math.floorMod(index, count);
            };
            boolean found = at >= 0 && at < count;
            var item = found ? list.items().get(at) : new Vector4f(0);
            if (!data(particle, 0).equals(item, 1e-6f) || !data(particle, 1).equals(new Vector4f(item.x, item.w, found ? 1 : 0, count), 1e-6f)) wrong++;
        }
        ctx.check(count + " items, " + beyond + ": each has its own", wrong == 0, 0, wrong);
    }

    private static void another(TestContext ctx) {
        try (var sim = reading(list(2, 0), ListItemNode.REPEAT)) {
            check(ctx, sim, list(2, 0), ListItemNode.REPEAT);
            for (var list : List.of(list(7, 50), list(900, 3), ListValue.of(Stream.of(new Vec3(1, 2, 3))), ListValue.EMPTY, list(3, -4))) {
                sim.instance.set("places", list);
                check(ctx, sim, list, ListItemNode.REPEAT);
            }
        }
        ctx.check("no more than there may be", list(ListValue.MOST + 5, 0).items().size() == ListValue.MOST);
    }

    private static void saved(TestContext ctx) {
        var overrides = new GraphVariableOverrides();
        overrides.put("places", list(3, 7));
        overrides.put("none", ListValue.EMPTY);
        var again = new GraphVariableOverrides();
        again.load(overrides.save());
        ctx.check("the items", list(3, 7).equals(again.get("places")), list(3, 7), again.get("places"));
        ctx.check("an empty one", ListValue.EMPTY.equals(again.get("none")), ListValue.EMPTY, again.get("none"));
    }

    private static List<ArmorStand> stands(TestContext ctx) {
        return ctx.level().getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(24));
    }

    private static void entities(TestContext ctx, String order) {
        var origin = ORIGIN.get();
        var expected = new ArrayList<Vec3>();
        var left = new ArrayList<>(stands(ctx).stream().map(stand -> stand.getBoundingBox().getCenter()).toList());
        var from = Vec3.atLowerCornerOf(origin);
        while (!left.isEmpty()) {
            var last = from;
            left.sort(Comparator.comparingDouble(place -> place.distanceToSqr(last)));
            expected.add(left.removeFirst());
            if (order.equals(EntityAtNode.CHAIN)) from = expected.getLast();
        }
        try (var sim = new VfxSim(graph -> {
            var system = system(graph);
            var at = graph.addNode(EntityAtNode.class, 0, 0);
            VFXGraph.setOption(at, EntityOptions.WHO, EntityOptions.LIVING);
            VFXGraph.setOption(at, EntityOptions.RANGE, 12f);
            VFXGraph.setOption(at, EntityAtNode.ORDER, order);
            VFXGraph.setOption(at, "space", VFXSpace.LOCAL.id());
            index(graph, at, 1);
            var packed = expression(graph, "center:VEC3 size:VEC3 found:BOOL count:INT", "place:VEC4 more:VEC4",
                    "place = vec4(center, float(found)); more = vec4(size, float(count));");
            for (var port : List.of("center", "size", "found", "count")) graph.connect(at, port, packed, port);
            system.store(packed, "place", "customData0");
            system.store(packed, "more", "customData1");
        }).in(ctx.level(), new Vector3d(origin.getX(), origin.getY(), origin.getZ()))) {
            var particles = inOrder(sim.run(0.1));
            var size = stands(ctx).getFirst().getBoundingBox();
            for (int i = 0; i < particles.size(); i++) {
                int index = i - 1;
                boolean found = index >= 0 && index < STANDS.length;
                var place = found ? expected.get(index).subtract(Vec3.atLowerCornerOf(origin)) : Vec3.ZERO;
                var wanted = new Vector4f((float) place.x, (float) place.y, (float) place.z, found ? 1 : 0);
                var got = data(particles.get(i), 0);
                ctx.check(order + ", number " + index, got.equals(wanted, 1e-3f), wanted, got);
            }
            var more = data(particles.get(2), 1);
            near(ctx, "how high it is", size.getYsize(), more.y, 1e-4);
            near(ctx, "how many there are", STANDS.length, more.w, 0);
        }
        try (var sim = new VfxSim(graph -> {
            var system = system(graph);
            var at = graph.addNode(EntityAtNode.class, 0, 0);
            VFXGraph.setOption(at, EntityOptions.WHO, EntityOptions.MOBS);
            VFXGraph.setOption(at, EntityAtNode.ORDER, order);
            var packed = expression(graph, "count:INT", "count1:FLOAT", "count1 = float(count);");
            graph.connect(at, "count", packed, "count");
            system.store(packed, "count1", "size");
        }).in(ctx.level(), new Vector3d(origin.getX(), origin.getY(), origin.getZ()))) {
            near(ctx, "an armor stand is no mob", 0, sim.run(0.1).particles().getFirst().get("size"), 0);
        }
    }
}
