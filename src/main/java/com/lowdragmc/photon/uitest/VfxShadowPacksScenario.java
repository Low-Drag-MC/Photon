package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** What effects throw onto the ground under every pack there is, next to what blocks in the same places do. */
@LDLRegisterClient(name = "vfx_shadow_packs", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxShadowPacksScenario implements UIScenario {
    private static final int LOAD_WAIT_FRAMES = 1200, HEIGHT = 4, EYE = 14, REACH = 14;

    /** The graph is told whether it is to throw shadows. */
    private record Caster(String name, int z, BiConsumer<VFXGraph, Boolean> graph) {
        /** From the middle of the ground's surface. */
        Vec3 at() {
            return new Vec3(3, HEIGHT, z);
        }
    }

    private static final List<Caster> CASTERS = List.of(
            new Caster("a quad", -6, (graph, shadows) -> one(graph).output(QuadOutputContext.class).option(OutputContext.SHADOW, shadows).material(plain(), BlendMode.Preset.ALPHA)),
            new Caster("a ball", -2, (graph, shadows) -> one(graph).output(MeshOutputContext.class).option(OutputContext.SHADOW, shadows).material(plain(), BlendMode.Preset.OPAQUE)
                    .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/sphere.obj")))))),
            new Caster("a ribbon", 2, VfxShadowPacksScenario::ribbon),
            new Caster("a surface", 6, (graph, shadows) -> graph.system().grid(9, 1, 9, new Vector3f(2)).lasts(1e6f).output(SurfaceOutputContext.class).option(OutputContext.SHADOW, shadows)
                    .material(plain(), BlendMode.Preset.OPAQUE)));

    private static BlockPos ground = BlockPos.ZERO;
    private static final Matrix4f CLIP = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;
    private static final Consumer<RenderLevelStageEvent> CAMERA = event -> {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        CLIP.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        camera = event.getCamera().getPosition();
    };

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon").requiresWorld(true).scenarioTimeoutMs(1_800_000).defaultTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("set up", ctx -> {
                    ctx.put("hideGui", ctx.mc().options.hideGui);
                    ctx.mc().options.hideGui = true;
                    LightTestConfig.set(ctx.mc().options.bobView(), false);
                    LightTestConfig.set(ctx.mc().options.fovEffectScale(), 0.0);
                    LightTestConfig.set(ctx.mc().options.fov(), 70);
                    LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, false);
                    LightTestConfig.selectShaderPack(null);
                    VfxTest.watchGl();
                    NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, CAMERA);
                })
                .server("an open place", sc -> {
                    var player = sc.player();
                    var level = sc.level();
                    ground = LightSite.claim(player).above(30);
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.setWeatherParameters(1_000_000, 0, false, false);
                    level.setDayTime(3500);
                    for (var pos : BlockPos.betweenClosed(ground.offset(-REACH, 0, -REACH), ground.offset(REACH, EYE + 4, REACH))) {
                        level.setBlock(pos, (pos.getY() == ground.getY() ? Blocks.WHITE_CONCRETE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    player.teleportTo(level, ground.getX() + 0.5, ground.getY() + 1 + EYE - player.getEyeHeight(), ground.getZ() + 0.5, 90, 90);
                })
                .serverTicks(40);
        IrisPackSceneScenario.packs(s).forEach(pack -> define(s, pack));
        s.teardown("stop", ctx -> {
            VfxTest.clean();
            VfxTest.unwatchGl();
            NeoForge.EVENT_BUS.unregister(CAMERA);
            Boolean hidden = ctx.get("hideGui");
            ctx.mc().options.hideGui = hidden != null && hidden;
            LightTestConfig.restore();
        }).teardownServer("clean up", sc -> {
            for (var pos : BlockPos.betweenClosed(ground.offset(-REACH, 0, -REACH), ground.offset(REACH, HEIGHT + 1, REACH))) {
                sc.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            LightSite.release(sc.player());
        });
    }

    private static void define(ScenarioBuilder s, String pack) {
        var name = pack.replaceAll("[^A-Za-z0-9.]+", "_").replace(".zip", "");
        int[] waited = {0};
        long[] until = {0};
        s.step("load " + name, ctx -> LightTestConfig.selectShaderPack(pack))
                .step("wait for " + name, ctx -> {
                    if (!IrisCompat.isUsingShaderPack() && ++waited[0] < LOAD_WAIT_FRAMES) ctx.repeat(name);
                })
                // some write their name across the picture first
                .step("let the eye get used to " + name, ctx -> {
                    if (until[0] == 0) until[0] = System.currentTimeMillis() + 10_000;
                    if (System.currentTimeMillis() < until[0]) ctx.repeat(name);
                })
                .screenshot("shadows_none_" + name);
        blocks(s, true);
        s.ticks(40).screenshot("shadows_blocks_" + name);
        blocks(s, false);
        play(s, name, false);
        play(s, name, true);
        s.step("they lie where those of blocks do (" + name + ")", ctx -> {
            var light = ShadowRenderer.MODELVIEW.getUnnormalizedRotation(new Quaternionf()).conjugate().transform(new Vector3f(0, 0, 1));
            ctx.log("%s: light from %.2f %.2f %.2f".formatted(name, light.x, light.y, light.z));
            for (var caster : CASTERS) {
                var spot = caster.at().subtract(new Vec3(light).scale(HEIGHT / light.y));
                double block = darker(ctx, "blocks", "none", name, spot), without = darker(ctx, "without", "none", name, spot), with = darker(ctx, "with", "without", name, spot);
                ctx.log("%s, %s: %.3f, a block %.3f, without the option %.3f".formatted(name, caster.name, with, block, without));
                ctx.check(caster.name + " is as dark as one of a block (" + name + ")", with < 0.85 && Math.abs(with - block) < 0.12, "about " + block, with);
                ctx.check(caster.name + " has none without the option (" + name + ")", Math.abs(without - 1) < 0.06, "about 1", without);
            }
            ctx.check("no error in OpenGL (" + name + ")", VfxTest.glError() == 0);
        });
    }

    private static void blocks(ScenarioBuilder s, boolean there) {
        s.server(there ? "blocks" : "no blocks", sc -> {
            for (var caster : CASTERS) {
                // around the corner of four of them, as large as the effects
                for (var pos : BlockPos.betweenClosed(at(caster).offset(-1, 0, -1), at(caster).offset(1, 0, 1))) {
                    sc.level().setBlock(pos, (there ? Blocks.STONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }).serverTicks(5);
    }

    private static void play(ScenarioBuilder s, String name, boolean shadows) {
        var picture = (shadows ? "with_" : "without_") + name;
        s.step("play " + picture, ctx -> {
            VfxTest.stop();
            for (var caster : CASTERS) {
                VfxTest.play(ctx, at(caster), VfxTest.emitter(VfxTest.graph(caster.name + shadows, graph -> caster.graph.accept(graph, shadows))));
            }
        }).ticks(50).screenshot("shadows_" + picture);
        if (shadows) s.step("stop " + picture, ctx -> VfxTest.stop());
    }

    /** The block in the middle of what is there. */
    private static BlockPos at(Caster caster) {
        return ground.offset(3, HEIGHT, caster.z);
    }

    /** How bright a spot on the ground is next to another picture of it, less what changed where nothing lies. */
    private static double darker(TestContext ctx, String picture, String than, String pack, Vec3 spot) {
        var a = load(ctx, "shadows_" + picture + "_" + pack);
        var b = load(ctx, "shadows_" + than + "_" + pack);
        var open = square(new Vec3(-6, 0, 0), 1);
        var there = square(spot, 0.25);
        return light(a, there) / light(b, there) / (light(a, open) / light(b, open));
    }

    private static double light(ScreenshotCompare picture, ScreenshotCompare.Region region) {
        return Arrays.stream(picture.mean(region)).sum();
    }

    private static ScreenshotCompare load(TestContext ctx, String name) {
        var picture = ScreenshotCompare.load(ctx, name);
        ctx.require("the capture exists (" + name + ")", picture != null);
        return picture;
    }

    /** Around a place on the ground, {@code half} blocks each way. */
    private static ScreenshotCompare.Region square(Vec3 at, double half) {
        double[] a = onScreen(at.add(-half, 0, -half)), b = onScreen(at.add(half, 0, half));
        return new ScreenshotCompare.Region((int) Math.min(a[0], b[0]), (int) Math.min(a[1], b[1]), (int) Math.max(a[0], b[0]) + 1, (int) Math.max(a[1], b[1]) + 1);
    }

    private static double[] onScreen(Vec3 at) {
        var middle = Vec3.atCenterOf(ground).relative(Direction.UP, 0.5);
        var clip = CLIP.transform(new Vector4f(middle.add(at).subtract(camera).toVector3f(), 1));
        var window = Minecraft.getInstance().getWindow();
        return new double[]{(clip.x / clip.w * 0.5 + 0.5) * window.getWidth(), (0.5 - clip.y / clip.w * 0.5) * window.getHeight()};
    }

    // ---- the effects

    private static TextureMaterial plain() {
        return new TextureMaterial(KilaTextures.WHITE);
    }

    private static VFXSystemBuilder one(VFXGraph graph) {
        var system = graph.system().capacity(1);
        system.spawn(SpawnBurstBlock.class).input("count", 1f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        system.start(SetAttributeBlock.Size.class).input("value", 2.4f);
        return system;
    }

    private static void ribbon(VFXGraph graph, boolean shadows) {
        var system = graph.system().capacity(12);
        system.spawn(SpawnBurstBlock.class).input("count", 9f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        system.start(SetAttributeBlock.Size.class).input("value", 2f);
        var id = graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "particleId").option(GetAttributeNode.FROM, GetAttributeNode.PARTICLE);
        var way = graph.node(ExpressionNode.class).option(ExpressionNode.OPTION, VFXSystemBuilder.spec("id:INT", "at:VEC3", "at = vec3(0.0, 0.0, float(id) * 0.25 - 1.0);"));
        graph.connect(id.model(), GetAttributeNode.VALUE, way.model(), "id");
        graph.connect(way.model(), "at", system.start(SetAttributeBlock.Position.class).model(), "value");
        system.output(RibbonOutputContext.class).option(OutputContext.SHADOW, shadows).material(plain(), BlendMode.Preset.ALPHA);
    }
}
