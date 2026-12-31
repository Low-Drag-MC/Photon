package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.test.gametest.KGGameTestHelpers;
import com.lowdragmc.kilagraph.rendertype.format.KGVertexFormat;
import com.lowdragmc.kilagraph.rendertype.nodes.fragment.FragmentAlphaBlock;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.fx.FXErrors;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.ShaderGraphMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.postfx.PhotonPostFX;
import com.lowdragmc.photon.client.shadergraph.ShaderGraph;
import com.lowdragmc.photon.client.shadergraph.runtime.ShaderGraphRuntime;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Effects that cannot be drawn say why, once; post effects see how much brighter than white one is. */
@LDLRegisterClient(name = "fx_errors", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class FxErrorsScenario implements UIScenario {
    private static final Consumer<RenderFrameEvent.Pre> DIM =
            event -> PhotonPostFX.submit(PhotonPostFX.parsePath("tint"), Map.of("TintColor", 0xFF404040), 1);

    @Override
    public void define(ScenarioBuilder s) {
        s.step("an effect that works", ctx -> {
                    FXErrors.forget();
                    VfxTest.play(ctx, place(ctx), VfxTest.emitter(VfxTest.graph("fine", graph -> light(graph, 1))));
                })
                .ticks(10)
                .step("says nothing", ctx -> ctx.check("nothing", FXErrors.said().isEmpty(), "nothing", FXErrors.said()))
                .step("two of a graph the driver refuses", ctx -> {
                    VfxTest.stop();
                    var graph = VfxTest.graph("refused", made -> VFXGraph.setOption(made.addBlock(new VfxGraphs(made).burst(1).update, CustomBlock.class),
                            CustomBlock.SPEC, ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(), List.of(), "float a = nobody;"))));
                    for (int i = 0; i < 2; i++) VfxTest.play(ctx, place(ctx), VfxTest.emitter(graph));
                })
                .timeoutMs(20_000).waitUntil("something is said", ctx -> !FXErrors.said().isEmpty())
                .ticks(5)
                .step("it says so once, and what is wrong", ctx -> said(ctx, "uitest_refused", "nobody"))
                .step("one whose graph is gone", ctx -> {
                    VfxTest.stop();
                    FXErrors.forget();
                    var path = VfxTest.graph("gone", graph -> light(graph, 1));
                    VfxTest.remove("gone");
                    VfxTest.play(ctx, place(ctx), VfxTest.emitter(path));
                })
                .ticks(10)
                .step("it is named", ctx -> said(ctx, "uitest_gone", ""))
                .step("a material without its graph", ctx -> {
                    VfxTest.stop();
                    FXErrors.forget();
                    var material = new ShaderGraphMaterial(VfxTest.missing("no_such_shader"));
                    for (int i = 0; i < 2; i++) material.getShader(MaterialContext.PARTICLE_INSTANCE);
                    said(ctx, "no_such_shader", "not found");
                })
                .step("a shader graph the driver refuses", ctx -> {
                    FXErrors.forget();
                    var graph = new ShaderGraph() {
                        @Override
                        protected void initializeDefaultEntityShader() {
                        }
                    };
                    var code = KGGameTestHelpers.addRegisteredNode(graph, ExpressionNode.class);
                    VFXGraph.setOption(code, ExpressionNode.OPTION, ExpressionNode.toJson(new ExpressionNode.ExpressionSpec(List.of(),
                            List.of(new ExpressionNode.PortSpec("alpha", "FLOAT")), "float one = 1.0;\nalpha = one * nobody;")));
                    KGGameTestHelpers.wire(graph, KGGameTestHelpers.addBlock(graph, graph.getFragmentStageModel(),
                            FragmentAlphaBlock.class).getInputsById().get("alpha"), code.getOutputsById().get("alpha"));
                    var compiled = graph.createCompiler().compile();
                    ctx.require("the graph itself is fine", !compiled.hasStageErrors());
                    var shader = ShaderGraphRuntime.createShaderInstance(compiled, KGVertexFormat.of(compiled.settings().vertexFormatElements()),
                            MaterialContext.PARTICLE_INSTANCE.getShaderDefines());
                    ctx.check("there is no shader", shader == null);
                    said(ctx, "", "one * nobody");
                    FXErrors.forget();
                })
                .step("a light four times as bright as white", ctx -> {
                    LightTestConfig.set(PhotonConfig.INSTANCE.enableBloom, false);
                    VfxTest.play(ctx, place(ctx), VfxTest.emitter(VfxTest.graph("bright", graph -> light(graph, 4))));
                })
                .ticks(12).screenshot("bright_cut")
                .step("a quarter of it", ctx -> NeoForge.EVENT_BUS.addListener(DIM))
                .frames(3)
                .screenshot("bright_dimmed")
                .step("post effects see more than white", ctx -> {
                    int cut = middle(ctx, "bright_cut"), dimmed = middle(ctx, "bright_dimmed");
                    ctx.check("cut off it is yellow", green(cut) > 240, "> 240", Integer.toHexString(cut));
                    ctx.check("a quarter of it is as bright as white, and orange", (dimmed >> 16 & 255) > 200 && Math.abs(green(dimmed) - (dimmed >> 16 & 255) / 2) < 14,
                            "half as much green as red", Integer.toHexString(dimmed));
                });
        var packs = IrisPackSceneScenario.packs(s);
        for (int i = 0; i < Math.min(packs.size(), 2); i++) {
            var pack = packs.get(i);
            // the name of a pack may have what the name of a file has not
            String cutPicture = "bright_cut_" + i, dimmedPicture = "bright_dimmed_" + i;
            s.step("under " + pack, ctx -> {
                        NeoForge.EVENT_BUS.unregister(DIM);
                        LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, false);
                        LightTestConfig.selectShaderPack(pack);
                    })
                    .timeoutMs(60_000).waitUntil(pack + " is there", ctx -> IrisCompat.isUsingShaderPack())
                    .ticks(60).screenshot(cutPicture)
                    .step("a quarter of it over " + pack, ctx -> NeoForge.EVENT_BUS.addListener(DIM))
                    .frames(3).screenshot(dimmedPicture)
                    .step("post effects see more than white over " + pack, ctx -> {
                        int cut = middle(ctx, cutPicture), dimmed = middle(ctx, dimmedPicture);
                        ctx.check("cut off it is yellow over " + pack, green(cut) > 240, "> 240", Integer.toHexString(cut));
                        ctx.check("a quarter of it is orange over " + pack, (dimmed >> 16 & 255) > 200 && Math.abs(green(dimmed) - (dimmed >> 16 & 255) / 2) < 14,
                                "half as much green as red", Integer.toHexString(dimmed));
                    });
        }
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    NeoForge.EVENT_BUS.unregister(DIM);
                    VfxTest.clean();
                    LightTestConfig.restore();
                });
    }

    private static int middle(TestContext ctx, String name) {
        var image = ScreenshotCompare.load(ctx, name);
        ctx.require("the picture " + name + " is there", image != null);
        return image.at(0, 0);
    }

    private static int green(int color) {
        return color >> 8 & 255;
    }

    /** Orange, right before the eyes. */
    private static void light(VFXGraph graph, float strength) {
        var system = graph.system().capacity(1);
        system.spawn(SpawnBurstBlock.class).input("count", 1f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
        system.start(SetAttributeBlock.Size.class).input("value", 3f);
        system.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.5f, 0, 1, strength));
        system.output(QuadOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ALPHA);
    }

    private static BlockPos place(TestContext ctx) {
        var player = ctx.requirePlayer();
        return BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(4)));
    }

    private static void said(TestContext ctx, String where, String why) {
        var said = FXErrors.said();
        ctx.check("one line", said.size() == 1, 1, said);
        ctx.check("which names it and the reason", !said.isEmpty() && said.getFirst().contains(where) && said.getFirst().contains(why), where + ": " + why, said);
    }
}
