package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityForm;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.data.EntityLimbs.Kind;
import com.lowdragmc.photon.client.vfx.data.EntityLimbs.Limb;
import com.lowdragmc.photon.client.vfx.data.EntityLimbs;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EntityAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import com.lowdragmc.photon.uitest.VfxSmokeScenario.Cells;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Rotations;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

/** Creatures that are in the way with each of their limbs. */
final class VfxLimbs {
    private VfxLimbs() {
    }

    /** One that only this client knows. */
    private static <T extends Entity> T add(TestContext ctx, EntityType<T> type, double x, double y, double z) {
        var entity = Objects.requireNonNull(type.create(ctx.level()));
        var origin = VfxBlastsScenario.ORIGIN.get();
        entity.moveTo(origin.getX() + 0.5 + x, origin.getY() + y, origin.getZ() + 0.5 + z, 0, 0);
        if (entity instanceof LivingEntity living) living.yBodyRot = living.yBodyRotO = living.yHeadRot = living.yHeadRotO = 0;
        ((ClientLevel) ctx.level()).addEntity(entity);
        return entity;
    }

    private static void remove(TestContext ctx, Entity entity) {
        ((ClientLevel) ctx.level()).removeEntity(entity.getId(), Entity.RemovalReason.DISCARDED);
    }

    private static ArmorStand stand(TestContext ctx, double x, double y, double z) {
        var stand = add(ctx, EntityType.ARMOR_STAND, x, y, z);
        stand.setShowArms(true);
        stand.setNoBasePlate(true);
        stand.setLeftArmPose(new Rotations(0, 0, 0));
        stand.setRightArmPose(new Rotations(0, 0, 0));
        stand.setLeftLegPose(new Rotations(0, 0, 0));
        stand.setRightLegPose(new Rotations(0, 0, 0));
        return stand;
    }

    private static double outside(Limb limb, Vector3f point) {
        var own = limb.turn().transformInverse(new Vector3f(point)).absolute().sub(limb.extent());
        return Math.max(own.x, Math.max(own.y, own.z));
    }

    private static Limb one(List<Limb> limbs, Kind kind) {
        return limbs.stream().filter(limb -> limb.kind() == kind).findFirst().orElseThrow(() -> new IllegalStateException("No " + kind + " in " + limbs));
    }

    static void areBoxes(TestContext ctx) {
        for (var each : Map.of(EntityType.ZOMBIE, new int[]{2, 2, 1}, EntityType.COW, new int[]{0, 4, 1}, EntityType.CREEPER, new int[]{0, 4, 1},
                EntityType.IRON_GOLEM, new int[]{2, 2, 1}, EntityType.VILLAGER, new int[]{2, 2, 1}, EntityType.CHICKEN, new int[]{2, 2, 1}).entrySet()) {
            var entity = add(ctx, each.getKey(), 0, 2, 0);
            try {
                var limbs = EntityLimbs.of(entity);
                var kinds = new TreeMap<Kind, Integer>();
                for (var limb : limbs) kinds.merge(limb.kind(), 1, Integer::sum);
                ctx.log(each.getKey().toShortString() + ": " + kinds);
                var form = EntityForm.of(entity, true);
                double off = 0;
                for (int i = 0; i < form.geometry().length; i += PhotonMesh.FLOATS_PER_GEOMETRY) {
                    double nearest = 9;
                    for (var limb : limbs) {
                        var from = new Vector3f().set(limb.center().sub(form.place(), new Vector3d()));
                        nearest = Math.min(nearest, outside(limb, new Vector3f(form.geometry()[i], form.geometry()[i + 1], form.geometry()[i + 2]).sub(from)));
                    }
                    off = Math.max(off, nearest);
                }
                near(ctx, each.getKey().toShortString() + ": nothing of it is outside of its limbs", 0, Math.max(off, 0), 0.02);
                int hands = kinds.getOrDefault(Kind.RIGHT_HAND, 0) + kinds.getOrDefault(Kind.LEFT_HAND, 0);
                int feet = kinds.getOrDefault(Kind.RIGHT_FOOT, 0) + kinds.getOrDefault(Kind.LEFT_FOOT, 0);
                var found = "%d hands, %d feet, %d heads".formatted(hands, feet, kinds.getOrDefault(Kind.HEAD, 0));
                var wanted = "%d hands, %d feet, %d heads".formatted(each.getValue()[0], each.getValue()[1], each.getValue()[2]);
                ctx.check(each.getKey().toShortString() + ": what they are", found.equals(wanted), wanted, found);
                if (each.getKey() == EntityType.ZOMBIE) {
                    // it holds its arms out in front of it
                    var hand = one(limbs, Kind.RIGHT_HAND);
                    ctx.check("the right hand is on the right, and at the end of the arm", hand.center().x < form.place().x - 0.2 && hand.end().z > 0.3, "to the front", hand.end());
                    var foot = one(limbs, Kind.LEFT_FOOT);
                    near(ctx, "a leg ends on the ground", 0, foot.center().y + foot.end().y - form.place().y, 0.01);
                }
            } finally {
                remove(ctx, entity);
            }
        }
        // armor goes around, and is no limb more
        var stand = stand(ctx, 0, 2, 0);
        try {
            int bare = EntityLimbs.of(stand).size();
            var before = one(EntityLimbs.of(stand), Kind.LEFT_FOOT);
            for (var slot : Map.of(EquipmentSlot.CHEST, Items.IRON_CHESTPLATE, EquipmentSlot.LEGS, Items.IRON_LEGGINGS, EquipmentSlot.FEET, Items.IRON_BOOTS, EquipmentSlot.HEAD, Items.IRON_HELMET).entrySet()) {
                stand.setItemSlot(slot.getKey(), new ItemStack(slot.getValue()));
            }
            stand.tickCount++;
            var dressed = EntityLimbs.of(stand);
            var foot = one(dressed, Kind.LEFT_FOOT);
            ctx.log("%d limbs, %d with armor; a foot was %s and is %s".formatted(bare, dressed.size(), before.extent(), foot.extent()));
            ctx.check("not more of them", dressed.size() <= bare, bare, dressed.size());
            near(ctx, "with both hands", 2, dressed.stream().filter(limb -> limb.kind() == Kind.RIGHT_HAND || limb.kind() == Kind.LEFT_HAND).count(), 0);
            ctx.check("but thicker", foot.extent().x > before.extent().x * 1.4f, "> " + before.extent().x * 1.4f, foot.extent().x);
        } finally {
            remove(ctx, stand);
        }
    }

    static void move(TestContext ctx) {
        var stand = stand(ctx, 0, 2, 0);
        try {
            var before = one(EntityLimbs.of(stand), Kind.RIGHT_HAND);
            near(ctx, "it stands still", 0, before.velocity().length() + before.spin().length(), 0);
            // 20 degrees in a tick, forward
            stand.setRightArmPose(new Rotations(-20, 0, 0));
            stand.tickCount++;
            var after = one(EntityLimbs.of(stand), Kind.RIGHT_HAND);
            var other = one(EntityLimbs.of(stand), Kind.LEFT_HAND);
            near(ctx, "how fast it turns", Math.toRadians(20) * 20, after.spin().length(), 0.02);
            ctx.check("around the shoulders", Math.abs(after.spin().x) > 6.9, "x", after.spin());
            var way = new Vector3d(after.center()).add(after.end()).sub(new Vector3d(before.center()).add(before.end())).mul(20);
            var end = new Vector3f(after.spin()).cross(after.end()).add(after.velocity());
            ctx.log("the hand went at %s, and is told to go at %s".formatted(way, end));
            // along the arc, and along the chord
            near(ctx, "how fast its hand goes", way.length(), end.length(), way.length() * 0.03);
            ctx.check("forward", end.z > 3, "> 3", end.z);
            near(ctx, "the other one does not", 0, other.velocity().length(), 1e-4);
            // all of it goes along
            stand.xOld = stand.xo = stand.getX();
            stand.setPos(stand.getX() + 0.25, stand.getY(), stand.getZ());
            stand.xOld = stand.xo = stand.getX();
            stand.tickCount++;
            var walked = one(EntityLimbs.of(stand), Kind.LEFT_HAND);
            near(ctx, "with the whole of it", 5, walked.velocity().x, 0.01);
            stand.setPos(stand.getX() + 30, stand.getY(), stand.getZ());
            stand.xOld = stand.xo = stand.getX();
            stand.tickCount++;
            near(ctx, "but not where it was put", 0, one(EntityLimbs.of(stand), Kind.LEFT_HAND).velocity().length(), 0);
        } finally {
            remove(ctx, stand);
        }
    }

    private static double volume(SmokeGrid grid, Cells solid) {
        int count = 0;
        for (int z = 1; z < grid.depth - 1; z++) for (int y = 1; y < grid.height - 1; y++) for (int x = 1; x < grid.width - 1; x++) {
            if (Math.round(solid.get(x, y, z, 0) * 255) >= 2 + BodyData.MOST) count++;
        }
        return count * Math.pow(grid.place().cell, 3);
    }

    static void inSmoke(TestContext ctx) {
        var zombie = add(ctx, EntityType.ZOMBIE, 0, 2, 0);
        try {
            double boxes = EntityLimbs.of(zombie).stream().mapToDouble(limb -> 8.0 * limb.extent().x * limb.extent().y * limb.extent().z).sum();
            double whole = Math.pow(zombie.getBbWidth(), 2) * zombie.getBbHeight();
            var origin = new Vector3d(zombie.getX(), zombie.getY() + 1, zombie.getZ());
            for (boolean limbs : new boolean[]{false, true}) {
                try (var sim = new VfxSim(graph -> {
                    var system = VfxSmokeScenario.calm(graph);
                    VfxSmokeScenario.set(system, SmokeOutputContext.WALLS, true);
                    VfxSmokeScenario.set(system, SmokeOutputContext.LIMBS, limbs);
                    VfxSmokeScenario.set(system, SmokeOutputContext.RESOLUTION, 96);
                    VFXGraph.setInput(system.output, "radius", 1.9f);
                    VFXGraph.setInput(system.output, "smokeRate", 4f);
                    VFXGraph.setInput(system.output, "heatRate", 0f);
                }).in(ctx.level(), origin).step(0.025)) {
                    var grid = VfxSmokeScenario.grid(sim.run(0.5));
                    double taken = volume(grid, new Cells(grid.solid()));
                    ctx.log("%s: %.3f blocks are in the way; the boxes have %.3f, the one around it %.3f".formatted(limbs ? "limbs" : "whole", taken, boxes, whole));
                    // parts of them are in others
                    near(ctx, "as much as is of it", limbs ? boxes * 0.96 : whole, taken, (limbs ? boxes : whole) * 0.08);
                    var smoke = new Cells(grid.smoke());
                    // between the legs, 0.05 above the ground: a leg goes from 0 to 0.25 to either side
                    var arm = one(EntityLimbs.of(zombie), Kind.RIGHT_HAND);
                    var beside = arm.center().sub(origin, new Vector3d());
                    float inside = at(grid, smoke, beside.x, beside.y, beside.z), below = at(grid, smoke, beside.x, beside.y - 0.35, beside.z);
                    near(ctx, "none in its arms", 0, limbs ? inside : 0, 0);
                    ctx.check("smoke below them", below > 0.3, "> 0.3", below);
                    float side = at(grid, smoke, 0.29, -0.7, 0.28);
                    ctx.check("next to its shins", limbs == side > 0.1, limbs ? "smoke" : "none", side);
                }
            }
        } finally {
            remove(ctx, zombie);
        }
    }

    static void inWater(TestContext ctx) {
        var zombie = add(ctx, EntityType.ZOMBIE, 0, 2, 0);
        try {
            var origin = new Vector3d(zombie.getX(), zombie.getY(), zombie.getZ());
            var limbs = EntityLimbs.of(zombie);
            for (boolean each : new boolean[]{false, true}) {
                try (var sim = VfxSim.keeping(graph -> {
                    var liquid = VfxLiquidScenario.liquid(VfxLiquidScenario.tank(graph, 65536, new Vector3f(-2, 0, -1), new Vector3f(-0.4f, 2, 1)));
                    VFXGraph.setOption(liquid, LiquidBlock.BLOCKS, false);
                    VFXGraph.setOption(liquid, LiquidBlock.LIMBS, each);
                    VFXGraph.setOption(liquid, LiquidBlock.RESOLUTION, 64);
                }).in(ctx.level(), origin).step(1 / 60.0)) {
                    int within = 0, in = 0;
                    for (var p : sim.run(3).particles()) {
                        var at = new Vector3f(p.get("position", 0), p.get("position", 1), p.get("position", 2));
                        if (Math.abs(at.x) > 0.24 || Math.abs(at.z) > 0.24 || at.y > 0.6) continue;
                        within++;
                        double deepest = 0;
                        for (var limb : limbs) {
                            deepest = Math.max(deepest, -outside(limb, new Vector3f(at).sub(new Vector3f().set(limb.center().sub(origin, new Vector3d())))));
                        }
                        if (deepest > 0.06) in++;
                    }
                    ctx.log("%s: %d drops within the box around it, %d in its legs".formatted(each ? "limbs" : "whole", within, in));
                    ctx.check(each ? "water around its legs" : "none where its box is", each ? within > 500 : within < 20, each ? "> 500" : "< 20", within);
                    near(ctx, "none in them", 0, in, 5);
                }
            }
        } finally {
            remove(ctx, zombie);
        }
    }

    private static float at(SmokeGrid grid, Cells cells, double x, double y, double z) {
        double cell = grid.place().cell;
        return cells.get((int) Math.floor(x / cell + grid.width / 2.0), (int) Math.floor(y / cell + grid.height / 2.0), (int) Math.floor(z / cell + grid.depth / 2.0), 3);
    }

    /** An arm that swings takes the gas around it with it, faster at the hand than at the shoulder. */
    static void swing(TestContext ctx) {
        var stand = stand(ctx, 0, 2, 0);
        try {
            // it looks to the side, and its arms are found all the same
            stand.setYRot(70);
            stand.yRotO = stand.yBodyRot = stand.yBodyRotO = 70;
            stand.setRightArmPose(new Rotations(10, 0, 0));
            EntityLimbs.of(stand);
            stand.setRightArmPose(new Rotations(-10, 0, 0));
            stand.tickCount++;
            var arm = one(EntityLimbs.of(stand), Kind.RIGHT_HAND);
            var origin = new Vector3d(stand.getX(), stand.getY() + 1, stand.getZ());
            try (var sim = new VfxSim(graph -> {
                var system = VfxSmokeScenario.calm(graph);
                VfxSmokeScenario.set(system, SmokeOutputContext.LIMBS, true);
                VfxSmokeScenario.set(system, SmokeOutputContext.RESOLUTION, 96);
                VFXGraph.setInput(system.output, "radius", 1.5f);
                VFXGraph.setInput(system.output, "carry", 0f);
                VFXGraph.setInput(system.output, "heatRate", 0f);
            }).in(ctx.level(), origin).step(0.025)) {
                var grid = VfxSmokeScenario.grid(sim.run(0.05));
                var flow = new Cells(grid.flow());
                var center = arm.center().sub(origin, new Vector3d());
                for (float share : new float[]{0, 0.8f}) {
                    var at = new Vector3f(arm.end()).mul(share);
                    var wanted = new Vector3f(arm.spin()).cross(at).add(arm.velocity());
                    double cell = grid.place().cell;
                    int x = (int) Math.floor((center.x + at.x) / cell + 48), y = (int) Math.floor((center.y + at.y) / cell + 48), z = (int) Math.floor((center.z + at.z) / cell + 48);
                    near(ctx, "as fast as the arm at %.1f".formatted(share), wanted.x, flow.get(x, y, z, 0), Math.abs(wanted.x) * 0.12);
                }
            }
        } finally {
            remove(ctx, stand);
        }
    }

    static void byNumber(TestContext ctx) {
        var zombie = add(ctx, EntityType.ZOMBIE, 0, 2, 0);
        var cow = add(ctx, EntityType.COW, 4, 2, 0);
        try {
            var origin = new Vector3d(zombie.getX(), zombie.getY(), zombie.getZ());
            for (var each : Map.of(EntityOptions.HANDS_AND_FEET, 8, EntityOptions.HANDS, 2, EntityOptions.HEAD, 2, EntityOptions.WHOLE, 2).entrySet()) {
                try (var sim = new VfxSim(graph -> {
                    var system = new VfxGraphs(graph).capacity(64).burst(10).start(SetAttributeBlock.Lifetime.class, 100f);
                    var at = graph.addNode(EntityAtNode.class, 0, 0);
                    VFXGraph.setOption(at, EntityOptions.WHO, EntityOptions.MOBS);
                    VFXGraph.setOption(at, EntityOptions.PARTS, each.getKey());
                    VFXGraph.setOption(at, "space", VFXSpace.LOCAL.id());
                    var id = graph.addNode(GetAttributeNode.class, -400, 0);
                    VFXGraph.setOption(id, AttributeOption.ATTRIBUTE, "particleId");
                    graph.connect(id, GetAttributeNode.VALUE, at, "index");
                    system.store(at, "end", "customData0");
                    system.store(at, "count", "customData1");
                }).in(ctx.level(), origin).step(0.05)) {
                    var particles = new ArrayList<>(sim.run(0.1).particles());
                    near(ctx, each.getKey() + ": how many", each.getValue(), particles.getFirst().get("customData1"), 0);
                    if (!each.getKey().equals(EntityOptions.HANDS_AND_FEET)) continue;
                    particles.sort((a, b) -> Float.compare(a.get("particleId"), b.get("particleId")));
                    var limbs = EntityLimbs.of(zombie);
                    for (int i = 0; i < 4; i++) {
                        var wanted = limbs.get(i).center().sub(origin, new Vector3d()).add(limbs.get(i).end());
                        var got = new Vector3d(particles.get(i).get("customData0", 0), particles.get(i).get("customData0", 1), particles.get(i).get("customData0", 2));
                        near(ctx, "where limb " + limbs.get(i).kind() + " ends", 0, got.distance(wanted), 1e-3);
                    }
                }
            }
            // more of them than there is room for: the closest have limbs, the others a box
            var many = new ArrayList<Entity>();
            for (int i = 0; i < 20; i++) many.add(add(ctx, EntityType.ZOMBIE, -3 - i * 0.2, 2, 0));
            try (var sim = new VfxSim(graph -> {
                var system = new VfxGraphs(graph).capacity(4).burst(1).start(SetAttributeBlock.Lifetime.class, 100f);
                var at = graph.addNode(EntityAtNode.class, 0, 0);
                VFXGraph.setOption(at, EntityOptions.PARTS, EntityOptions.LIMBS);
                system.store(at, "count", "customData0");
            }).in(ctx.level(), origin).step(0.05)) {
                float count = sim.run(0.1).particles().getFirst().get("customData0");
                ctx.log("22 creatures and the player are " + count + " bodies");
                ctx.check("all there is room for", count > 56 && count <= BodyData.MOST, "57 to 64", count);
            } finally {
                many.forEach(each -> remove(ctx, each));
            }
        } finally {
            remove(ctx, zombie);
            remove(ctx, cow);
        }
    }
}
