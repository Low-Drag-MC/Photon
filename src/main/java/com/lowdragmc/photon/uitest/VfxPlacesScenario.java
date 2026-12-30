package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.LightAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NearestEntityNode;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Effects that really play know what is around them wherever in the world they are: an effect counts its positions from
 * an origin that can be thousands of blocks away from it.
 */
@LDLRegisterClient(name = "vfx_places", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxPlacesScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    /** How far from the player's place, along x and z. */
    private static final int[][] PLACES = {{0, 0}, {60, -90}, {700, 300}, {-1900, 2040}, {3900, -20}, {9000, -9000}};
    private static final int REACH = 6;
    private static final int FAR = 100;

    @Override
    public void define(ScenarioBuilder s) {
        for (var space : VFXSpace.values()) {
            s.step("graph in " + space, ctx -> VfxTest.graph("places_" + space, graph -> build(graph, space, 0)));
        }
        s.step("graph of particles far below", ctx -> VfxTest.graph("places_far", graph -> build(graph, VFXSpace.WORLD, -FAR)));
        for (var place : PLACES) {
            var name = place[0] + ", " + place[1];
            s.server("build at " + name, sc -> {
                var level = sc.level();
                var origin = LightSite.claim(sc.player()).above(40).offset(place[0], 0, place[1]);
                ORIGIN.set(origin);
                for (var pos : BlockPos.betweenClosed(origin.offset(-REACH, -1, -REACH), origin.offset(REACH, 4, REACH))) {
                    level.setBlock(pos, (pos.getY() < origin.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                level.setBlock(origin.offset(-3, -1, 0), Blocks.GLOWSTONE.defaultBlockState(), Block.UPDATE_ALL);
                var stand = EntityType.ARMOR_STAND.create(level);
                if (stand != null) {
                    stand.moveTo(origin.getX() + 3.5, origin.getY(), origin.getZ() + 0.5, 0, 0);
                    level.addFreshEntity(stand);
                }
                sc.player().getAbilities().flying = true;
                sc.player().onUpdateAbilities();
                sc.player().teleportTo(level, origin.getX() + 0.5, origin.getY() + 5, origin.getZ() - 8.5, 0, 35);
            })
                    .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null && !stands(ctx.level()).isEmpty()
                            && BlockPos.betweenClosedStream(ORIGIN.get().offset(-REACH, -1, -REACH), ORIGIN.get().offset(REACH, -1, REACH))
                            .noneMatch(pos -> ctx.level().getBlockState(pos).isAir())
                            && ctx.level().getBrightness(LightLayer.BLOCK, ORIGIN.get().offset(-3, 0, 0)) == 14)
                    .step("play", ctx -> {
                        VfxTest.stop();
                        for (var space : VFXSpace.values()) {
                            ctx.put("at " + space, VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VfxTest.path("places_" + space))));
                        }
                    })
                    .waitUntil("a second and a half", ctx -> played(ctx, 1.5))
                    .step("at " + name, ctx -> {
                        for (var space : VFXSpace.values()) check(ctx, name, space);
                    });
            if (place == PLACES[1]) {
                s.step("move them away", ctx -> {
                    for (var space : VFXSpace.values()) {
                        var executor = ctx.<BlockEffectExecutor>get("at " + space);
                        ((FXObject) executor.getRuntime().root).setWorldPosition(ORIGIN.get().getX() + 50.5, ORIGIN.get().getY() + 0.5, ORIGIN.get().getZ() + 0.5);
                    }
                }).waitUntil("steps from there", ctx -> played(ctx, 2)).step("world particles stay", VfxPlacesScenario::stayed)
                        .step("play far above", ctx -> ctx.put("at " + VFXSpace.WORLD, VfxTest.play(ctx, ORIGIN.get().above(FAR), VfxTest.emitter(VfxTest.path("places_far")))))
                        .waitUntil("a second and a half", ctx -> played(ctx, 1.5))
                        .step("far below it they know the ground", ctx -> grounded(ctx, "far below", VFXSpace.WORLD));
            }
            s.server("clear", sc -> {
                stands(sc.level()).forEach(ArmorStand::discard);
                var origin = ORIGIN.get();
                for (var pos : BlockPos.betweenClosed(origin.offset(-REACH, -1, -REACH), origin.offset(REACH, 4, REACH))) {
                    sc.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            });
        }
        s.teardown("stop", ctx -> VfxTest.clean()).server("put the player back", sc -> LightSite.release(sc.player()));
    }

    private static void build(VFXGraph graph, VFXSpace space, int height) {
        var system = graph.system().capacity(1024);
        if (space == VFXSpace.WORLD) system.world();
        system.spawn(SpawnBurstBlock.class).input("count", 500f);
        system.start(SetAttributeBlock.Position.class).between(new Vector3f(-2, height, -2), new Vector3f(2, height + 3, 2));
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        system.update(GravityBlock.class);
        system.update(CollideBlocksBlock.class).input("bounce", 0f).input("friction", 1f);
        for (var known : Map.of("texIndex", graph.node(NearestEntityNode.class).model(), "alpha", graph.node(LightAtNode.class).model()).entrySet()) {
            var store = system.update(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, known.getKey());
            graph.connect(known.getValue(), known.getKey().equals("alpha") ? "block" : "distance", store.model(), "value");
        }
        system.output(QuadOutputContext.class);
    }

    private static List<ArmorStand> stands(net.minecraft.world.level.Level level) {
        return level.getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(12));
    }

    private static boolean played(TestContext ctx, double seconds) {
        for (var space : VFXSpace.values()) {
            var instance = VfxTest.playing(ctx.<BlockEffectExecutor>get("at " + space)).instance();
            if (instance == null || instance.latestPose() == null || instance.clock() < seconds) return false;
        }
        return true;
    }

    private static Vector3d[] absolute(TestContext ctx, VFXSpace space) {
        var instance = VfxTest.playing(ctx.<BlockEffectExecutor>get("at " + space)).instance();
        var pose = instance.latestPose();
        return VfxSim.particles(instance, 0).stream().sorted(Comparator.comparingDouble(p -> p.get("particleId"))).map(p -> {
            var at = new Vector3f(p.get("position", 0), p.get("position", 1), p.get("position", 2));
            if (space == VFXSpace.LOCAL) pose.localToWorld().transformPosition(at);
            return new Vector3d(pose.origin()).add(at);
        }).toArray(Vector3d[]::new);
    }

    private static void check(TestContext ctx, String name, VFXSpace space) {
        var instance = VfxTest.playing(ctx.<BlockEffectExecutor>get("at " + space)).instance();
        var pose = instance.latestPose();
        var where = name + " in " + space + ": ";
        ctx.check(where + "the origin is close", pose.place().distance(pose.origin()) < 64, "< 64", pose.place().distance(pose.origin()));
        grounded(ctx, name, space);
        var particles = VfxSim.particles(instance, 0);
        double far = VfxSim.max(particles, p -> p.get("texIndex")), near = VfxSim.min(particles, p -> p.get("texIndex"));
        ctx.check(where + "they know who is near", near > 0.4 && near < 1.6 && far < 5.5, "1 to 5", near + " to " + far);
        double bright = VfxSim.max(particles, p -> p.get("color", 3)), dark = VfxSim.min(particles, p -> p.get("color", 3));
        ctx.check(where + "they know the light", bright >= 12 && dark < bright, "13 or so", dark + " to " + bright);
        if (space == VFXSpace.WORLD) ctx.put("before", absolute(ctx, space));
    }

    private static void grounded(TestContext ctx, String name, VFXSpace space) {
        double ground = ORIGIN.get().getY() + 0.05, off = 0;
        for (var at : absolute(ctx, space)) off = Math.max(off, Math.abs(at.y - ground));
        ctx.check(name + " in " + space + ": they lie on the ground", off < 2e-3, 0, off);
    }

    /** After its object has gone far enough for another origin. */
    private static void stayed(TestContext ctx) {
        var before = ctx.<Vector3d[]>get("before");
        var after = absolute(ctx, VFXSpace.WORLD);
        double moved = 0;
        for (int i = 0; i < before.length; i++) moved = Math.max(moved, before[i].distance(after[i]));
        var pose = VfxTest.playing(ctx.<BlockEffectExecutor>get("at " + VFXSpace.WORLD)).instance().latestPose();
        ctx.check("the origin went along", pose.place().distance(pose.origin()) < 64, "< 64", pose.place().distance(pose.origin()));
        ctx.check("what is in the world stays", after.length == before.length && moved < 2e-3, 0, moved);
    }
}
