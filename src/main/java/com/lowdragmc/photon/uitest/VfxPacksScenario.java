package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlockTextureSheetMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.CollideSceneBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.render.VFXOutputSetting;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The same still picture made of particles of the CPU and of the GPU, without a shader pack and with every one in
 * {@code shaderpacks/}: whatever a pack makes of the one it has to make of the other.
 */
@LDLRegisterClient(name = "vfx_packs", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxPacksScenario implements UIScenario {
    private static final int LOAD_WAIT_FRAMES = 1200;
    private static final int WALL = 11;

    /** One particle that stays. Places are blocks from the player's feet, which stand on the floor. */
    private record Thing(String name, Vec3 at, float size, int argb, boolean mesh, Supplier<? extends IMaterial> material,
                         Consumer<RendererSetting> more) {
    }

    private static final List<Thing> THINGS = List.of(
            new Thing("white", new Vec3(-4.5, 4.3, 6), 1, 0xFFB3B3B3, false, VfxPacksScenario::unlit, r -> { }),
            new Thing("red", new Vec3(-2.7, 4.3, 6), 1, 0xFFCC1A1A, false, VfxPacksScenario::unlit, r -> { }),
            new Thing("half", new Vec3(-0.9, 4.3, 6), 1, 0x80E68019, false, VfxPacksScenario::unlit, r -> { }),
            new Thing("lit by the world", new Vec3(0.9, 4.3, 6), 1, -1, false, VfxPacksScenario::worldLit, r -> { }),
            new Thing("a picture", new Vec3(2.7, 4.3, 6), 1, 0xFF80FFFF, false, TextureMaterial::new, r -> { }),
            new Thing("a glow", new Vec3(4.5, 4.3, 6), 1, -1, false, VfxPacksScenario::glow, r -> { }),
            new Thing("in the opaque world", new Vec3(-4, 2.2, 5.5), 1, 0xFF1A66CC, false, VfxPacksScenario::unlit,
                    r -> r.setLayer(RendererSetting.Layer.Opaque)),
            new Thing("soft at the floor", new Vec3(-2, 0.3, 5.5), 1.6f, 0xFFCC4DCC, false, VfxPacksScenario::soft, r -> { }),
            new Thing("a haze", new Vec3(0.2, 2.4, 5), 1.8f, -1, false, VfxPacksScenario::haze, r -> { }),
            new Thing("a block", new Vec3(2.2, 1.6, 5.5), 1, -1, true, VfxPacksScenario::blocks,
                    r -> r.setLayer(RendererSetting.Layer.Opaque)),
            new Thing("a pale block", new Vec3(4.2, 1.6, 5.5), 1, 0x99FFFFFF, true, VfxPacksScenario::blocks, r -> { }),
            new Thing("a creature", new Vec3(-4.4, 0.7, 5.5), 1, -1, true, () -> MaterialLibrary.get("surface:own"), VfxPacksScenario::creature),
            new Thing("a creature in the opaque world", new Vec3(0.2, 0.5, 5.5), 1, -1, true, () -> MaterialLibrary.get("surface:own"), r -> {
                creature(r);
                r.setLayer(RendererSetting.Layer.Opaque);
            }));

    private static void creature(RendererSetting setting) {
        var model = new MeshData(new EntityModelSource(EntityModelSource.Whose.Nobody, 0, EntityType.PIG));
        if (setting instanceof VFXOutputSetting output) output.setModel(model);
        else if (setting instanceof ParticleRendererSetting cpu) cpu.setModel(model);
        setting.getMaterials().getFirst().setDepthMask(true);
    }

    private static BlockPos origin = BlockPos.ZERO;
    private static final List<BlockEffectExecutor> EFFECTS = new ArrayList<>();
    private static final Matrix4f VIEW = new Matrix4f(), PROJECTION = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;
    private static final Consumer<RenderLevelStageEvent> CAMERA = event -> {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        VIEW.set(event.getModelViewMatrix());
        PROJECTION.set(event.getProjectionMatrix());
        camera = event.getCamera().getPosition();
    };

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(2_400_000).defaultTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("set up", ctx -> {
                    ctx.put("hideGui", ctx.mc().options.hideGui);
                    ctx.mc().options.hideGui = true;
                    LightTestConfig.set(ctx.mc().options.bobView(), false);
                    LightTestConfig.set(ctx.mc().options.fovEffectScale(), 0.0);
                    LightTestConfig.set(ctx.mc().options.fov(), 70);
                    LightTestConfig.selectShaderPack(null);
                    VfxTest.watchGl();
                    NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, CAMERA);
                    for (int i = 0; i < THINGS.size(); i++) {
                        var thing = THINGS.get(i);
                        VfxTest.graph("still_" + i, graph -> new VfxGraphs(graph, thing.mesh ? MeshOutputContext.class : QuadOutputContext.class)
                                .capacity(1).burst(1).start(SetAttributeBlock.Lifetime.class, 100000f)
                                .start(SetAttributeBlock.Size.class, thing.size)
                                .start(SetAttributeBlock.Color.class, colour(thing.argb)));
                    }
                    VfxTest.graph("falling", graph -> {
                        var system = new VfxGraphs(graph).capacity(500).burst(500).space(VFXSpace.WORLD.id())
                                .start(SetAttributeBlock.Lifetime.class, 100000f).start(SetAttributeBlock.Size.class, 0.1f)
                                .startBetween(SetAttributeBlock.Position.class, new Vector3f(-3, 0, -1), new Vector3f(3, 2, 2));
                        system.each(GravityBlock.class);
                        VFXGraph.setInput(system.each(CollideSceneBlock.class), "bounce", 0f);
                    });
                })
                .server("build the stage", sc -> {
                    var player = sc.player();
                    var level = sc.level();
                    origin = LightSite.claim(player);
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
                    level.setWeatherParameters(1_000_000, 0, false, false);
                    level.setDayTime(6000);
                    for (int x = -14; x <= 14; x++) {
                        for (int z = -2; z <= WALL; z++) {
                            for (int y = 0; y < 13; y++) {
                                var block = y == 0 ? Blocks.SMOOTH_STONE : z < WALL || y > 10 ? Blocks.AIR
                                        : Math.floorMod(x, 4) < 2 ? Blocks.GRAY_CONCRETE : Blocks.LIGHT_GRAY_CONCRETE;
                                level.setBlockAndUpdate(origin.offset(x, y, z), block.defaultBlockState());
                            }
                        }
                    }
                    player.teleportTo(level, origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5, 0, 0);
                })
                .serverTicks(60);
        define(s, null);
        if (System.getenv("PHOTON_TEST_NO_PACKS") == null) {
            IrisPackSceneScenario.packs(s).forEach(pack -> define(s, pack));
        }
        s.teardown("stop everything", ctx -> {
            stop();
            VfxTest.clean();
            VfxTest.unwatchGl();
            NeoForge.EVENT_BUS.unregister(CAMERA);
            Boolean hideGui = ctx.get("hideGui");
            ctx.mc().options.hideGui = hideGui != null && hideGui;
            LightTestConfig.restore();
        }).teardownServer("go home", sc -> LightSite.release(sc.player()));
    }

    private static void define(ScenarioBuilder s, @Nullable String pack) {
        String name = pack == null ? "no_pack" : pack.replaceAll("[^A-Za-z0-9.]+", "_").replace(".zip", "");
        int[] waited = {0};
        s.step("load " + name, ctx -> {
                    stop();
                    LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, false);
                    LightTestConfig.selectShaderPack(pack);
                })
                .step("wait for " + name, ctx -> {
                    if (pack != null && !IrisCompat.isUsingShaderPack() && ++waited[0] < LOAD_WAIT_FRAMES) ctx.repeat(name);
                });
        // some write their name across the picture first
        settle(s, name, pack == null ? 500 : 10_000);
        compared(s, name, "over", pack != null);
        if (pack != null) {
            s.step("inside of the pack (" + name + ")", ctx -> LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, true));
            compared(s, name, "in", true);
            s.step("over the finished frame again (" + name + ")", ctx -> LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, false));
        }
        gas(s, name, "over");
        if (pack != null) {
            s.step("smoke inside of the pack (" + name + ")", ctx -> LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, true));
            gas(s, name, "in");
            s.step("and over it (" + name + ")", ctx -> LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, false));
        }
        s.screenshot("vfxpack_none_" + name)
                .step("rain on what is seen (" + name + ")", ctx -> {
                    var emitter = VfxTest.emitter(VfxTest.path("falling"));
                    emitter.getConfig().setStartDelay(5);
                    ctx.put("falling", play(emitter, new Vec3(0, 1.5, 7)));
                })
                .ticks(50)
                .screenshot("vfxpack_rain_" + name)
                .step("it lies on the floor (" + name + ")", ctx -> {
                    var emitter = VfxTest.playing(ctx.get("falling"));
                    ctx.require("it runs", emitter.instance() != null);
                    var particles = VfxSim.particles(emitter.instance(), 0);
                    // in world axes, from the origin the effect has taken
                    double floor = origin.getY() + 1 - emitter.instance().latestPose().origin().y;
                    long lying = particles.stream().filter(p -> Math.abs(p.get("position", 1) - floor) < 0.12).count();
                    ctx.log("%s: %d of %d lie on the floor, the lowest at %.3f".formatted(name, lying, particles.size(),
                            VfxSim.min(particles, p -> p.get("position", 1)) - floor));
                    particles.stream().filter(p -> Math.abs(p.get("position", 1) - floor) >= 0.12).limit(12).forEach(p -> ctx.log(
                            "elsewhere: %.3f %.3f %.3f, speed %.3f, %s collisions".formatted(p.get("position", 0), p.get("position", 1) - floor,
                                    p.get("position", 2), VfxSim.length(p, "velocity"), p.values().get("collisions") == null ? "?" : p.get("collisions"))));
                    ctx.check("what is seen holds it (" + name + ")", lying > 490, "> 490", lying);
                    stop();
                })
                .frames(20)
                .step("no OpenGL error (" + name + ")", ctx -> ctx.check("none (" + name + ")", VfxTest.glError() == 0));
    }

    private static void gas(ScenarioBuilder s, String name, String route) {
        var picture = "vfxpack_smoke_" + route + "_" + name;
        var place = new Vec3(0, 2.2, 7);
        s.step("smoke " + route + " (" + name + ")", ctx -> {
                    play(VfxTest.emitter(VFXPresets.path("smoke")), new Vec3(-1.5, 0, 7));
                    play(VfxTest.emitter(VFXPresets.path("burning_gas")), new Vec3(1.8, 0, 7));
                })
                .ticks(70)
                .screenshot(picture)
                .step("it is seen " + route + " (" + name + ")", ctx -> {
                    double seen = load(ctx, picture).diff(load(ctx, "vfxpack_nothing_" + route + "_" + name), 12, square(place.add(-1.5, 0, 0), 0.6)).fraction();
                    ctx.check("smoke can be seen " + route + " (" + name + ")", seen > 0.5, "> 0.5", seen);
                    stop();
                })
                .frames(5);
    }

    /**
     * CPU and GPU in turn, and how much of a difference there is between two pictures of the same. Inside of a pack each
     * twice, of which the two most alike count: its tone curve is measured anew now and then, which moves strong colours.
     */
    private static void compared(ScenarioBuilder s, String name, String route, boolean pack) {
        String suffix = "_" + route + "_" + name;
        shown(s, "cpu" + suffix, false);
        shown(s, "gpu" + suffix, true);
        shown(s, "again" + suffix, false);
        if (pack) shown(s, "gpu_again" + suffix, true);
        s.step("nothing" + suffix, ctx -> stop())
                .frames(30)
                .screenshot("vfxpack_nothing" + suffix)
                .step("the pictures" + suffix, ctx -> {
                    var cpu = load(ctx, "vfxpack_cpu" + suffix);
                    var gpus = pack ? List.of(load(ctx, "vfxpack_gpu" + suffix), load(ctx, "vfxpack_gpu_again" + suffix)) : List.of(load(ctx, "vfxpack_gpu" + suffix));
                    var again = load(ctx, "vfxpack_again" + suffix);
                    var nothing = load(ctx, "vfxpack_nothing" + suffix);
                    for (var thing : THINGS) {
                        var region = square(thing.at, thing.size * 0.65);
                        double seen = cpu.diff(nothing, 8, region).fraction();
                        double noise = cpu.diff(again, 12, region).fraction();
                        double drift = apart(cpu.mean(region), again.mean(region));
                        double off = 1, mean = 255;
                        for (var gpu : gpus) {
                            for (var other : List.of(cpu, again)) {
                                off = Math.min(off, other.diff(gpu, 12, region).fraction());
                                mean = Math.min(mean, apart(other.mean(region), gpu.mean(region)));
                            }
                        }
                        ctx.log("%s%s: it changes %.2f; off in %.3f (twice the same: %.3f), on average by %.1f (%.1f)".formatted(
                                thing.name, suffix, seen, off, noise, mean, drift));
                        ctx.check(thing.name + " can be seen" + suffix, seen > 0.05, "> 0.05", seen);
                        ctx.check(thing.name + " looks the same" + suffix, off <= noise * 1.5 + 0.02
                                        // some change how bright all of the picture is from second to second
                                        && mean <= drift * 1.5 + (pack ? 6 : 1.5),
                                "%.3f, %.1f".formatted(noise, drift), "%.3f, %.1f".formatted(off, mean));
                    }
                });
    }

    private static double apart(double[] a, double[] b) {
        return Math.max(Math.abs(a[0] - b[0]), Math.max(Math.abs(a[1] - b[1]), Math.abs(a[2] - b[2])));
    }

    private static void shown(ScenarioBuilder s, String what, boolean gpu) {
        s.step(what, ctx -> {
                    stop();
                    for (int i = 0; i < THINGS.size(); i++) play(gpu ? onGpu(i) : onCpu(THINGS.get(i)), THINGS.get(i).at);
                })
                .frames(60)
                .screenshot("vfxpack_" + what);
    }

    private static void settle(ScenarioBuilder s, String what, long millis) {
        long[] until = {0};
        s.step("let the eye get used to " + what, ctx -> {
            if (until[0] == 0) until[0] = System.currentTimeMillis() + millis;
            if (System.currentTimeMillis() < until[0]) ctx.repeat(what);
        });
    }

    // ---- the effects

    private static KilaMaterial unlit() {
        var material = new KilaMaterial();
        material.worldLight = false;
        material.fog = false;
        material.main.texture.texture = KilaTextures.WHITE;
        return material;
    }

    private static KilaMaterial worldLit() {
        var material = unlit();
        material.worldLight = true;
        material.fog = true;
        return material;
    }

    private static KilaMaterial glow() {
        var material = unlit();
        material.color = new HDRColor(1, 0.6f, 0.2f, 1, 6);
        return material;
    }

    private static KilaMaterial soft() {
        var material = unlit();
        material.depth.setEnable(true);
        material.depth.soft = true;
        material.depth.distance = 1;
        return material;
    }

    private static KilaMaterial haze() {
        var material = unlit();
        material.screenDistortion.setEnable(true);
        material.screenDistortion.texture.noise(KilaTexture.Noise.GRADIENT, 3);
        material.screenDistortion.texture.scroll(0, 0);
        material.screenDistortion.strength.value = 0.06f;
        return material;
    }

    private static IMaterial blocks() {
        return BlockTextureSheetMaterial.INSTANCE;
    }

    private static HDRColor colour(int argb) {
        return new HDRColor((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f, 1);
    }

    private static IFXObject onGpu(int i) {
        var thing = THINGS.get(i);
        var path = VfxTest.path("still_" + i);
        var emitter = VfxTest.emitter(path);
        var config = emitter.getConfig();
        config.setDuration(100000);
        var output = VFXPrograms.get(path).program().systems().getFirst().system().outputs().getFirst();
        var setting = config.output(output);
        setting.getMaterials().clear();
        setting.getMaterials().add(new MaterialSetting(thing.material.get()));
        thing.more.accept(setting);
        return emitter;
    }

    private static IFXObject onCpu(Thing thing) {
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setLooping(true);
        config.setDuration(100000);
        config.setStartLifetime(NumberFunction.constant(100000));
        config.setStartSpeed(NumberFunction.constant(0));
        float size = thing.mesh ? thing.size : thing.size / 2;
        config.setStartSize(new NumberFunction3(size, size, size));
        config.setStartColor(NumberFunction.color(thing.argb));
        config.setMaxParticles(1);
        config.shape.setScale(new NumberFunction3(0, 0, 0));
        config.emission.setEmissionRate(NumberFunction.constant(0));
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(1));
        burst.cycles = 1;
        config.emission.getBursts().add(burst);
        config.renderer.getMaterials().clear();
        config.renderer.getMaterials().add(new MaterialSetting(thing.material.get()));
        if (thing.mesh) config.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
        thing.more.accept(config.renderer);
        return emitter;
    }

    private static BlockEffectExecutor play(IFXObject object, Vec3 at) {
        var fx = new FX();
        fx.getFxData().objects().add(object);
        var executor = new BlockEffectExecutor(fx, Minecraft.getInstance().level, origin.above());
        // from the middle of the block
        executor.setOffset(at.x, at.y - 0.5, at.z);
        executor.setAllowMulti(true);
        executor.start();
        EFFECTS.add(executor);
        return executor;
    }

    private static void stop() {
        for (var executor : EFFECTS) {
            if (executor.getRuntime() != null) executor.getRuntime().destroy(true);
        }
        EFFECTS.clear();
    }

    // ---- the pictures

    private static ScreenshotCompare load(TestContext ctx, String name) {
        var picture = ScreenshotCompare.load(ctx, name);
        ctx.require("the capture exists (" + name + ")", picture != null);
        return picture;
    }

    private static double[] onScreen(Vec3 at) {
        var eye = VIEW.transform(new Vector4f((float) (origin.getX() + 0.5 + at.x - camera.x), (float) (origin.getY() + 1 + at.y - camera.y),
                (float) (origin.getZ() + 0.5 + at.z - camera.z), 1));
        var clip = PROJECTION.transform(eye);
        var window = Minecraft.getInstance().getWindow();
        return new double[]{(clip.x / clip.w * 0.5 + 0.5) * window.getWidth(), (0.5 - clip.y / clip.w * 0.5) * window.getHeight()};
    }

    /** Around a place, {@code half} blocks at its distance each way. */
    private static ScreenshotCompare.Region square(Vec3 at, double half) {
        double[] middle = onScreen(at), corner = onScreen(at.add(half, half, 0));
        int across = (int) Math.abs(corner[0] - middle[0]);
        return new ScreenshotCompare.Region((int) middle[0] - across, (int) middle[1] - across, (int) middle[0] + across,
                (int) middle[1] + across);
    }
}
