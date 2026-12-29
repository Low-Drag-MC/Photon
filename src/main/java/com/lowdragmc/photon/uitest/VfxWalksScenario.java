package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.AnimatedEntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Entities of the game that walk and fly as particles, each at a point of its own in that. */
@LDLRegisterClient(name = "vfx_walks", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxWalksScenario implements UIScenario {
    @Override
    public void define(ScenarioBuilder s) {
        s.step("all kinds there are", VfxWalksScenario::all).timeoutMs(60_000)
                .step("saved and copied", ctx -> {
                    var source = new AnimatedEntityModelSource(EntityType.BEE).setFlies(true).setSpeed(2);
                    ctx.check("copied", source.equals(source.copy()));
                    ctx.check("saved", source.equals(IModelSource.deserializeWrapper(source.serializeWrapper())));
                })
                .server("day", sc -> sc.level().setDayTime(6000)).ticks(3);
        swarm(s, "silverfish", EntityType.SILVERFISH, "textures/entity/silverfish.png", false);
        swarm(s, "bees", EntityType.BEE, "textures/entity/bee/bee.png", true);
        swarm(s, "spiders", EntityType.SPIDER, "textures/entity/spider/spider.png", false);
        s.teardown("clean up", ctx -> VfxTest.clean());
    }

    private static void swarm(ScenarioBuilder s, String name, EntityType<?> type, String texture, boolean flies) {
        s.step(name, ctx -> {
            VfxTest.stop();
            VfxTest.glError();
            var path = VfxTest.graph("walks_" + name, graph -> {
                var swarm = graph.system().capacity(256);
                swarm.spawn(SpawnBurstBlock.class).input("count", 200f);
                swarm.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "box").input("size", new Vector3f(10, flies ? 3 : 0, 10));
                swarm.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
                swarm.start(SetAttributeBlock.Angle.class).between(new Vector3f(), new Vector3f(0, 360, 0));
                swarm.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).look(setting -> {
                    setting.setModel(new MeshData(new AnimatedEntityModelSource(type).setFlies(flies)));
                    setting.setLayer(RendererSetting.Layer.Opaque);
                }).material(new TextureMaterial(ResourceLocation.withDefaultNamespace(texture)), BlendMode.Preset.OPAQUE);
            });
            var player = ctx.requirePlayer();
            player.setXRot(20);
            var look = Vec3.directionFromRotation(0, player.getYRot());
            VfxTest.play(ctx, BlockPos.containing(player.position().add(look.scale(7))), VfxTest.emitter(path));
        }).ticks(20).screenshot(name).ticks(3).screenshot(name + " later").step(name + " are there", ctx -> {
            ctx.check("alive", VfxTest.playing().instance().alive() == 200, 200, VfxTest.playing().instance().alive());
            ctx.check("no error in OpenGL", VfxTest.glError() == 0);
        });
    }

    /** One that does not end where it began would jerk: no step from one pose to the next may be much larger than the rest. */
    private static void all(TestContext ctx) {
        int kinds = 0, moving = 0;
        List<String> jerky = new ArrayList<>(), rough = new ArrayList<>();
        for (var type : BuiltInRegistries.ENTITY_TYPE) {
            for (var flies : new boolean[]{false, true}) {
                var source = new AnimatedEntityModelSource(type).setFlies(flies);
                long start = System.nanoTime();
                var animation = source.vertexAnimation();
                double millis = (System.nanoTime() - start) / 1e6;
                if (source.getMesh().vertexCount() == 0) continue;
                kinds++;
                var name = EntityType.getKey(type).getPath() + (flies ? " in the air" : "");
                if (animation == null) {
                    ctx.log(name + ": other faces in another pose");
                    continue;
                }
                var table = animation.table();
                int row = animation.vertexCount() * 4;
                double seam = 0, most = 0, all = 0;
                for (int f = 1; f <= animation.frames(); f++) {
                    double step = distance(table, f * row, (f - 1) * row, row);
                    all = Math.max(all, distance(table, f * row, 0, row));
                    if (f == animation.frames()) seam = step;
                    else most = Math.max(most, step);
                }
                if (all > 1e-3) moving++;
                if (animation.frames() > 64) ctx.log(name + " takes " + animation.frames() + " poses");
                // the legs of a turtle at full speed turn faster than anything can show
                if (all > 1e-3 && most > all * 0.5 && (flies || type != EntityType.TURTLE)) rough.add(name + " " + (float) most + " of " + (float) all);
                if (seam > most * 1.6 + 0.004) jerky.add(name + " " + (float) seam + " after " + (float) most);
                if (millis > 40) ctx.log(name + " took " + (int) millis + " ms");
            }
        }
        ctx.log(kinds + " with a form, " + moving + " that move");
        ctx.check("most have a form", kinds > 180, "> 180", kinds);
        ctx.check("most move", moving > 120, "> 120", moving);
        ctx.check("none jerks", jerky.isEmpty(), List.of(), jerky);
        ctx.check("no wing is between two poses", rough.isEmpty(), List.of(), rough);
    }

    private static double distance(float[] table, int a, int b, int count) {
        double most = 0;
        for (int i = 0; i < count; i += 4) {
            double x = table[a + i] - table[b + i], y = table[a + i + 1] - table[b + i + 1], z = table[a + i + 2] - table[b + i + 2];
            most = Math.max(most, x * x + y * y + z * z);
        }
        return Math.sqrt(most);
    }
}
