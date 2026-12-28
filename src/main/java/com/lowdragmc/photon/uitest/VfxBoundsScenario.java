package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXCull;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** The box around an effect: kept by the GPU while it plays, or recorded once. */
@LDLRegisterClient(name = "vfx_bounds", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxBoundsScenario implements UIScenario {
    private static final double HALF_DIAGONAL = 0.87;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> {
            LightTestConfig.selectShaderPack(null);
            ctx.requirePlayer().setXRot(0);
            VfxTest.glError();
        }).frames(5);

        for (var space : List.of("local", "world")) {
            play(s, "quads, " + space, system -> cloud(system, space).output(QuadOutputContext.class), emitter -> { });
            s.step("exactly around them, " + space, ctx -> around(ctx, HALF_DIAGONAL, 1e-3));
        }
        play(s, "turned and scaled", system -> cloud(system, "local").output(QuadOutputContext.class), emitter -> {
            emitter.transform().rotation(new Quaternionf().rotateXYZ(0.4f, 0.7f, 0.2f));
            emitter.transform().scale(new Vector3f(2, 1, 0.5f));
        });
        s.step("all of it is inside", ctx -> {
            var box = box(ctx);
            ctx.check("known", box != null);
            for (var p : VfxSim.particles(emitter(ctx).instance(), 0)) {
                var at = emitter(ctx).transform().localToWorldMatrix().transformPosition(position(p));
                if (!box.contains(at.x, at.y, at.z)) ctx.check("inside", false, box, at);
            }
        });
        play(s, "meshes", system -> cloud(system, "local").output(MeshOutputContext.class)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(ResourceLocation.parse("photon:models/cube.obj"))))), emitter -> { });
        s.step("as far as a cube reaches", ctx -> around(ctx, new ObjModelSource(ResourceLocation.parse("photon:models/cube.obj")).getMesh().reach(), 1e-3));
        play(s, "ribbons", system -> cloud(system, "world").output(RibbonOutputContext.class).option(RibbonOutputContext.SECTION, RibbonOutputContext.TUBE), emitter -> { });
        s.step("and ribbons", ctx -> around(ctx, HALF_DIAGONAL, 1e-3));
        play(s, "an output that changes them", system -> {
            cloud(system, "local");
            system.output(QuadOutputContext.class).block(SetAttributeBlock.Size.class).input("value", 2f);
        }, emitter -> { });
        s.step("counts, too", ctx -> {
            var box = box(ctx);
            double size = VfxSim.max(VfxSim.particles(emitter(ctx).instance(), 0), p -> p.get("position", 0)) + emitter(ctx).getWorldPosition(new Vector3d()).x + 2 * HALF_DIAGONAL;
            ctx.check("larger", box != null && Math.abs(box.maxX - size) < 1e-3, size, box);
        });

        play(s, "an explosion", system -> {
            system.capacity(500).spawn(SpawnBurstBlock.class).input("count", 500f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 3f);
            system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-8), new Vector3f(8));
            system.output(QuadOutputContext.class);
        }, emitter -> { });
        for (int i = 0; i < 6; i++) {
            s.step("keeps up " + i, ctx -> {
                var box = box(ctx);
                var at = emitter(ctx).getWorldPosition(new Vector3d());
                double out = 0;
                for (var p : VfxSim.particles(emitter(ctx).instance(), 0)) {
                    for (int axis = 0; axis < 3; axis++) {
                        double value = p.get("position", axis) + at.get(axis);
                        var direction = Direction.Axis.VALUES[axis];
                        out = Math.max(out, Math.max(box.min(direction) - value, value - box.max(direction)));
                    }
                }
                ctx.check("inside", out < 0.3, "< 0.3", out);
            }).frames(3);
        }
        s.waitUntil("they die", ctx -> emitter(ctx).instance().alive() == 0).frames(6)
                .step("nothing has no box", ctx -> ctx.check("none", box(ctx) == null, null, box(ctx)));

        recording(s);
        s.step("no error", ctx -> ctx.check("in OpenGL", VfxTest.glError() == 0)).teardown("clean up", ctx -> {
            VfxTest.clean();
            LightTestConfig.restore();
        });
    }

    private static void recording(ScenarioBuilder s) {
        play(s, "a fountain", system -> {
            system.capacity(500).spawn(SpawnBurstBlock.class).input("count", 100f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1f);
            system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(0, 4, 0));
            system.start(SetAttributeBlock.Size.class).input("value", 0.2f);
            system.output(QuadOutputContext.class);
        }, emitter -> {
            emitter.getConfig().getCull().setAutomatic(false);
            emitter.getConfig().setDuration(30);
            emitter.transform().scale(new Vector3f(1, 2, 1));
        });
        s.step("cancelled", ctx -> {
            cull(ctx).record();
            ctx.check("records", cull(ctx).isRecording());
        }).ticks(5).step("leaves it be", ctx -> {
            ctx.check("it was larger", cull(ctx).getCullBox().getYsize() > 1.5, "> 1.5", cull(ctx).getCullBox());
            cull(ctx).cancel();
            ctx.check("the old one", cull(ctx).getCullBox().equals(new AABB(-0.5, -0.5, -0.5, 0.5, 0.5, 0.5)), "a block", cull(ctx).getCullBox());
            VfxTest.stop();
            var again = VfxTest.emitter(emitter(ctx).getConfig().getGraph());
            again.getConfig().getCull().setEnable(true);
            again.getConfig().setDuration(30);
            again.transform().scale(new Vector3f(1, 2, 1));
            VfxTest.play(ctx, ahead(ctx), again);
            ctx.put("effect", VfxTest.playing());
            cull(ctx).record();
        }).timeoutMs(10_000).waitUntil("it ends by itself", ctx -> !cull(ctx).isRecording()).step("the whole flight", ctx -> {
            var box = cull(ctx).getCullBox();
            // four blocks up in the second they live, which the object makes twice as high
            ctx.check("from the bottom", box.minY <= -0.17 && box.minY > -0.6, "a little below 0", box.minY);
            ctx.check("to the top", box.maxY >= 4 && box.maxY < 5, "a little above 4", box.maxY);
            ctx.check("no wider than it is", box.maxX >= 0.17 && box.maxX < 0.4, "about 0.2", box.maxX);
            ctx.check("in round numbers", Math.abs(box.maxY * 10 - Math.rint(box.maxY * 10)) < 1e-6, "tenths", box.maxY);
        });
    }

    private static VFXSystemBuilder cloud(VFXSystemBuilder system, String space) {
        system.capacity(300);
        if (space.equals("world")) system.world();
        system.spawn(SpawnBurstBlock.class).input("count", 300f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        system.start(SetAttributeBlock.Size.class).input("value", 0.2f);
        // in the world they begin where the object is
        system.start(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).between(new Vector3f(-2, -1, -3), new Vector3f(1, 2, 0.5f));
        return system;
    }

    private static void play(ScenarioBuilder s, String name, Consumer<VFXSystemBuilder> build, Consumer<VFXEmitter> set) {
        s.step("play " + name, ctx -> {
            VfxTest.stop();
            var emitter = VfxTest.emitter(VfxTest.graph(name, graph -> build.accept(graph.system())));
            emitter.getConfig().getCull().setEnable(true);
            emitter.getConfig().getCull().setAutomatic(true);
            set.accept(emitter);
            VfxTest.play(ctx, ahead(ctx), emitter);
            ctx.put("effect", VfxTest.playing());
        }).timeoutMs(10_000).waitUntil("its box is known", ctx -> emitter(ctx).instance() != null && box(ctx) != null).frames(12);
    }

    private static VFXEmitter emitter(TestContext ctx) {
        return ctx.get("effect");
    }

    private static VFXCull cull(TestContext ctx) {
        return emitter(ctx).getConfig().getCull();
    }

    private static AABB box(TestContext ctx) {
        return emitter(ctx).getCullBox(1);
    }

    private static Vector3f position(VfxSim.Particle p) {
        return new Vector3f(p.get("position", 0), p.get("position", 1), p.get("position", 2));
    }

    /** Compares with what the particles themselves say. */
    private static void around(TestContext ctx, double reach, double off) {
        var emitter = emitter(ctx);
        var instance = emitter.instance();
        boolean world = instance.program().systems().getFirst().system().space() == VFXSpace.WORLD;
        var from = world ? instance.latestPose().origin() : emitter.getWorldPosition(new Vector3d());
        AABB expected = null;
        for (var p : VfxSim.particles(instance, 0)) {
            var at = new Vec3(p.get("position", 0) + from.x, p.get("position", 1) + from.y, p.get("position", 2) + from.z);
            var own = AABB.ofSize(at, 0, 0, 0).inflate(p.get("size") * reach);
            expected = expected == null ? own : expected.minmax(own);
        }
        var box = box(ctx);
        ctx.check("as large as it has to be", box != null && expected != null && Math.abs(box.minX - expected.minX) < off && Math.abs(box.minY - expected.minY) < off
                && Math.abs(box.minZ - expected.minZ) < off && Math.abs(box.maxX - expected.maxX) < off && Math.abs(box.maxY - expected.maxY) < off
                && Math.abs(box.maxZ - expected.maxZ) < off, expected, box);
    }

    private static BlockPos ahead(TestContext ctx) {
        var player = ctx.requirePlayer();
        return BlockPos.containing(player.getEyePosition().add(new Vec3(player.getLookAngle().x, 0, player.getLookAngle().z).normalize().scale(6)));
    }
}
