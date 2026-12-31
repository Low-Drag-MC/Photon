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
import com.lowdragmc.photon.client.fx.FXErrors;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.ShaderGraphMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.shadergraph.ShaderGraph;
import com.lowdragmc.photon.client.shadergraph.runtime.ShaderGraphRuntime;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import java.util.List;
import net.minecraft.core.BlockPos;

/** Effects that cannot be drawn say why, once. */
@LDLRegisterClient(name = "fx_errors", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class FxErrorsScenario implements UIScenario {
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
                });
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    VfxTest.clean();
                    LightTestConfig.restore();
                });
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
