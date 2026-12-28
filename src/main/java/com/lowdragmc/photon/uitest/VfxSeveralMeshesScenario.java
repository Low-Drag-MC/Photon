package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.render.VFXOutputDraw;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** One output that gives its particles different meshes. */
@LDLRegisterClient(name = "vfx_several_meshes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSeveralMeshesScenario implements UIScenario {
    private static final int COUNT = 600;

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

        play(s, "by index", graph(true), several(1, 1, 1));
        s.screenshot("by index").step("a third each", ctx -> equal(ctx, "counts", List.of(200, 200, 200), counts(ctx)));
        change(s, "one that counts from below zero", several(1, 1, 1, 1));
        s.step("a fourth each", ctx -> equal(ctx, "counts", List.of(150, 150, 150, 150), counts(ctx)));
        change(s, "weights are for luck", several(0, 1));
        s.step("a half each", ctx -> equal(ctx, "counts", List.of(300, 300), counts(ctx)));

        play(s, "by luck", graph(false), several(3, 1, 0));
        s.screenshot("by luck").step("by weight", ctx -> {
            var counts = counts(ctx);
            equal(ctx, "all have one", COUNT, counts.stream().mapToInt(count -> count).sum());
            ctx.check("three to one", Math.abs(counts.get(0) - 450) < 45, "around 450", counts);
            equal(ctx, "none with the last", 0, counts.get(2));
            ctx.put("counts", counts);
        }).frames(5).step("they keep it", ctx -> equal(ctx, "counts", ctx.<List<Integer>>get("counts"), counts(ctx)))
                .step("the farthest first", ctx -> {
                    for (int part = 0; part < 2; part++) {
                        var data = VfxSim.read(draw(ctx).instances(part));
                        int wrong = 0;
                        float before = Float.MAX_VALUE;
                        for (int i = 0; i < counts(ctx).get(part); i++) {
                            int at = i * OutputGlsl.MESH_WORDS * 4;
                            float distance = new Vector3f(data.getFloat(at), data.getFloat(at + 4), data.getFloat(at + 8)).length();
                            if (distance > before + 1e-4f) wrong++;
                            before = distance;
                        }
                        ctx.check("in order, mesh " + part, wrong == 0, 0, wrong);
                    }
                });
        change(s, "no weight at all", several(0, 0));
        s.step("then all alike", ctx -> ctx.check("about as many", Math.abs(counts(ctx).get(0) - 300) < 50 && counts(ctx).get(1) == COUNT - counts(ctx).get(0), "around 300", counts(ctx)));
        change(s, "just one of several", several(1));
        s.step("has all", ctx -> equal(ctx, "counts", List.of(COUNT), counts(ctx)));
        change(s, "none", several());
        s.step("draws nothing", ctx -> equal(ctx, "counts", List.of(), counts(ctx)));
        change(s, "a single mesh", new ObjModelSource(ResourceLocation.parse("photon:models/sphere.obj")));
        s.step("has all again", ctx -> equal(ctx, "counts", List.of(COUNT), counts(ctx)))
                .step("setting it in the output is too late", ctx -> {
                    var graph = new VFXGraph(false);
                    var system = new VfxGraphs(graph, MeshOutputContext.class);
                    VFXGraph.setOption(graph.addBlock(system.output, SetAttributeBlock.Any.class), AttributeOption.ATTRIBUTE, "meshIndex");
                    equal(ctx, "told", List.of(Component.translatable("vfx.error.before_output", Component.translatable("vfx.attribute.meshIndex")).getString()),
                            VFXCompiler.compile(graph).errors().stream().map(error -> error.reason().getString()).toList());
                })
                .step("no error", ctx -> ctx.check("in OpenGL", VfxTest.glError() == 0))
                .teardown("clean up", ctx -> {
                    VfxTest.clean();
                    LightTestConfig.restore();
                });
    }

    private interface Build {
        void in(VFXGraph graph, IModelSource model);
    }

    private static Build graph(boolean indexed) {
        return (graph, model) -> {
            var rocks = graph.system().capacity(COUNT);
            rocks.spawn(SpawnBurstBlock.class).input("count", (float) COUNT);
            rocks.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
            rocks.start(SetAttributeBlock.Size.class).input("value", 0.16f);
            rocks.start(SetAttributeBlock.Position.class).between(new Vector3f(-2, -1.5f, -2), new Vector3f(2, 1.5f, 2));
            if (indexed) {
                var id = graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "particleId").option(GetAttributeNode.FROM, GetAttributeNode.PARTICLE);
                var below = graph.node(ExpressionNode.class)
                        .option(ExpressionNode.OPTION, VFXSystemBuilder.spec("id:INT", "mesh:INT", "mesh = 7 - id;"));
                graph.connect(id.model(), GetAttributeNode.VALUE, below.model(), "id");
                graph.connect(below.model(), "mesh", rocks.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "meshIndex").model(), "value");
            }
            rocks.output(MeshOutputContext.class).option(OutputContext.SORT, indexed ? OutputContext.SORT_OFF : OutputContext.SORT_FAR_FIRST)
                    .material(new TextureMaterial(ResourceLocation.parse("minecraft:textures/block/magenta_glazed_terracotta.png")), BlendMode.Preset.OPAQUE)
                    .look(look -> look.setModel(new MeshData(model)));
        };
    }

    private static MultiMeshModelSource several(float... weights) {
        var meshes = new MultiMeshModelSource();
        for (int i = 0; i < weights.length; i++) {
            meshes.addSource(switch (i) {
                case 0 -> new ObjModelSource(ResourceLocation.parse("photon:models/cube.obj"));
                case 1 -> new ObjModelSource(ResourceLocation.parse("photon:models/sphere.obj"));
                default -> new JsonModelSource(ResourceLocation.parse("block/anvil"));
            }, weights[i]);
        }
        return meshes;
    }

    private static void play(ScenarioBuilder s, String name, Build graph, IModelSource model) {
        s.step("play " + name, ctx -> {
                    VfxTest.stop();
                    var player = ctx.requirePlayer();
                    var at = BlockPos.containing(player.getEyePosition().add(new Vec3(player.getLookAngle().x, 0, player.getLookAngle().z).normalize().scale(4)));
                    ctx.put("effect", VfxTest.play(ctx, at, VfxTest.emitter(VfxTest.graph(name, made -> graph.in(made, model)))));
                })
                .timeoutMs(10_000)
                .waitUntil("they are there", ctx -> VfxTest.playing(ctx.get("effect")).instance() != null && VfxTest.playing(ctx.get("effect")).instance().alive() == COUNT)
                .frames(5);
    }

    private static void change(ScenarioBuilder s, String what, IModelSource model) {
        s.step(what, ctx -> draw(ctx).renderer().model.set(new MeshData(model))).frames(4);
    }

    private static VFXOutputDraw draw(TestContext ctx) {
        return VfxTest.playing(ctx.get("effect")).draws().getFirst();
    }

    /** How many particles were drawn with each mesh. */
    private static List<Integer> counts(TestContext ctx) {
        var counts = new ArrayList<Integer>();
        for (int part = 0; part < draw(ctx).meshes(); part++) {
            var arguments = draw(ctx).arguments(part);
            counts.add(arguments == null ? 0 : VfxSim.read(arguments).getInt(4));
        }
        return counts;
    }

    private static void equal(TestContext ctx, String what, Object expected, Object got) {
        ctx.check(what, expected.equals(got), expected, got);
    }
}
