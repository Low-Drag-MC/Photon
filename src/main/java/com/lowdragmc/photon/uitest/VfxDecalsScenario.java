package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaProjection;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import com.lowdragmc.photon.client.vfx.render.VFXOutputSetting;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;

/** Kila's projection makes decals of particles on the GPU as it does of those on the CPU. */
@LDLRegisterClient(name = "vfx_decals", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxDecalsScenario implements UIScenario {
    private static final float SIZE = 4;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "render").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("look at the ground ahead", ctx -> {
                    LightTestConfig.selectShaderPack(null);
                    var player = ctx.requirePlayer();
                    player.setXRot(35);
                    player.xRotO = 35;
                    player.yRotO = player.getYRot();
                })
                .server("a step", sc -> {
                    var player = sc.player();
                    sc.level().setBlockAndUpdate(player.blockPosition().relative(player.getDirection(), 5),
                            net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                    sc.level().setDayTime(6000);
                })
                .ticks(10)
                .frames(20)
                .screenshot("bare");
        for (var way : new KilaProjection.Orientation[]{null, KilaProjection.Orientation.GROUND, KilaProjection.Orientation.EMITTER,
                KilaProjection.Orientation.PARTICLE}) {
            var name = way == null ? "floating" : way.name().toLowerCase(java.util.Locale.ROOT);
            shot(s, "cpu_" + name, () -> onCpu(material(way)));
            shot(s, "gpu_" + name, () -> onGpu(name, material(way), false));
            boolean box = way == KilaProjection.Orientation.PARTICLE;
            if (box) shot(s, "gpu_box", () -> onGpu("box", material(way), true));
            s.step("the same (" + name + ")", ctx -> {
                var bare = ScreenshotCompare.load(ctx, "bare");
                var cpu = ScreenshotCompare.load(ctx, "cpu_" + name);
                var gpu = ScreenshotCompare.load(ctx, "gpu_" + name);
                var window = ctx.mc().getWindow();
                var region = new ScreenshotCompare.Region(window.getWidth() / 10, window.getHeight() / 10, window.getWidth() * 9 / 10,
                        window.getHeight() * 4 / 5);
                int seen = gpu.diff(bare, 40, region).count(), apart = gpu.diff(cpu, 40, region).count();
                ctx.check(name + ": it is there", seen > 2000, "> 2000 px", seen);
                ctx.check(name + ": as it is from the CPU", apart < seen / 50, "< " + seen / 50 + " px", apart);
                if (!box) return;
                int inBox = ScreenshotCompare.load(ctx, "gpu_box").diff(cpu, 40, region).count();
                ctx.check(name + ": the same drawn by a box as big as it", inBox < seen / 50, "< " + seen / 50 + " px", inBox);
            });
        }
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("clean up", ctx -> {
                    VfxTest.clean();
                    ctx.requirePlayer().setXRot(0);
                    LightTestConfig.restore();
                })
                .teardownServer("take the step away", sc -> {
                    var player = sc.player();
                    sc.level().setBlockAndUpdate(player.blockPosition().relative(player.getDirection(), 5),
                            net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                });
    }

    private static void shot(ScenarioBuilder s, String name, Supplier<IFXObject> object) {
        s.step("play " + name, ctx -> {
                    var player = ctx.requirePlayer();
                    var at = player.blockPosition().relative(player.getDirection(), 4);
                    VfxTest.play(ctx, at, object.get()).getRuntime().root
                            .updatePos(new org.joml.Vector3f(at.getX() + 0.5f, at.getY() + 0.75f, at.getZ() + 0.5f));
                })
                .ticks(10)
                .frames(5)
                .screenshot(name)
                .step("stop " + name, ctx -> VfxTest.stop());
    }

    /** A ring; without a way to project it a plain quad. */
    private static KilaMaterial material(KilaProjection.Orientation way) {
        var material = new KilaMaterial();
        material.worldLight = false;
        material.fog = false;
        material.main.texture.texture = KilaTextures.RING;
        material.color = new HDRColor(1f, 0.2f, 0.9f, 1f, 1f);
        if (way == null) return material;
        material.projection.setEnable(true);
        material.projection.orientation = way;
        return material;
    }

    private static IFXObject onCpu(KilaMaterial material) {
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setLooping(true);
        config.setDuration(200);
        config.setStartLifetime(NumberFunction.constant(200));
        config.setStartSpeed(NumberFunction.constant(0));
        config.setStartSize(new NumberFunction3(SIZE, SIZE, SIZE));
        config.renderer.setMaxParticleSize(0);
        config.setMaxParticles(1);
        config.shape.setScale(new NumberFunction3(0, 0, 0));
        config.emission.setEmissionRate(NumberFunction.constant(0));
        var burst = new EmissionSetting.Burst();
        burst.setCount(NumberFunction.constant(1));
        burst.cycles = 1;
        config.emission.getBursts().add(burst);
        config.renderer.getMaterials().clear();
        config.renderer.getMaterials().add(new MaterialSetting(material));
        return emitter;
    }

    private static IFXObject onGpu(String name, KilaMaterial material, boolean box) {
        return VfxTest.emitter(VfxTest.graph("decal_" + name, graph -> {
            var system = new VfxGraphs(graph, box ? MeshOutputContext.class : QuadOutputContext.class).capacity(16).burst(1)
                    .start(SetAttributeBlock.Lifetime.class, 100f).start(SetAttributeBlock.Size.class, box ? SIZE : 2 * SIZE);
            var look = new VFXOutputSetting();
            if (box) look.setModel(new MeshData(new ObjModelSource(ResourceLocation.parse("photon:models/cube.obj"))));
            look.getMaterials().clear();
            look.getMaterials().add(new MaterialSetting(material));
            VFXGraph.setOption(system.output, OutputContext.LOOK, new OutputLook(look));
        }));
    }
}
