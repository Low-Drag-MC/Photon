package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import net.minecraft.core.BlockPos;
import org.joml.Vector3f;

/** Trails behind particles and a rope through them, drawn from what the GPU sorts into ribbons. */
@LDLRegisterClient(name = "vfx_ribbons", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxRibbonsScenario implements UIScenario {

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> LightTestConfig.selectShaderPack(null))
                .step("look ahead", ctx -> ctx.requirePlayer().setXRot(0)).frames(10)
                .step("trails", ctx -> play(ctx, "trails", -2, VfxRibbonsScenario::trails))
                .step("rope", ctx -> play(ctx, "rope", 2, VfxRibbonsScenario::rope))
                .ticks(16).screenshot("ribbons")
                .ticks(10).screenshot("ribbons_later")
                .step("no error", ctx -> ctx.check("in OpenGL", VfxTest.glError() == 0))
                .teardown("clean up", ctx -> {
                    VfxTest.clean();
                    LightTestConfig.restore();
                });
    }

    private static void play(TestContext ctx, String name, double side, java.util.function.Consumer<VFXGraph> graph) {
        var player = ctx.requirePlayer();
        VfxTest.glError();
        var look = player.getLookAngle();
        var right = look.cross(new net.minecraft.world.phys.Vec3(0, 1, 0)).normalize();
        var at = BlockPos.containing(player.getEyePosition().add(look.scale(5)).add(right.scale(side)));
        VfxTest.play(ctx, at, VfxTest.emitter(VfxTest.graph(name, graph)));
    }

    private static void copy(VFXGraph graph, String from, String attribute, Object source, com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel to) {
        var get = graph.addNode(GetAttributeNode.class, -300, 0);
        VFXGraph.setOption(get, AttributeOption.ATTRIBUTE, from);
        VFXGraph.setOption(get, GetAttributeNode.FROM, source);
        var set = graph.addBlock(to, SetAttributeBlock.Any.class);
        VFXGraph.setOption(set, AttributeOption.ATTRIBUTE, attribute);
        graph.connect(get, GetAttributeNode.VALUE, set, "value");
    }

    static void trails(VFXGraph graph) {
        var heads = new VfxGraphs(graph).rate(6).start(SetAttributeBlock.Lifetime.class, 1.6f)
                .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-1.2f, 3, -1.2f), new Vector3f(1.2f, 4.5f, 1.2f))
                .startBetween(SetAttributeBlock.Color.class, new com.lowdragmc.lowdraglib2.math.HDRColor(new org.joml.Vector4f(1, 0.2f, 0, 1), 1),
                        new com.lowdragmc.lowdraglib2.math.HDRColor(new org.joml.Vector4f(1, 1, 0.3f, 1), 1));
        VFXGraph.setInput(heads.each(GravityBlock.class), "force", new Vector3f(0, -5, 0));
        var points = new VfxGraphs(graph, RibbonOutputContext.class).start(SetAttributeBlock.Lifetime.class, 0.6f)
                .start(SetAttributeBlock.Size.class, 0.15f).inherit("position").inherit("color");
        copy(graph, "particleId", "stripIndex", GetAttributeNode.SOURCE, points.initialize);
        VFXGraph.setInput(heads.trigger(TriggerBlock.OVER_DISTANCE, points), "rate", 12f);
        VFXGraph.setOption(graph.addBlock(points.output, AttributeOverLifeBlock.class), AttributeOverLifeBlock.ATTRIBUTE, "size");
    }

    static void rope(VFXGraph graph) {
        var rope = new VfxGraphs(graph, RibbonOutputContext.class).burst(48).start(SetAttributeBlock.Lifetime.class, 100f)
                .start(SetAttributeBlock.Size.class, 0.3f);
        VFXGraph.setOption(rope.output, RibbonOutputContext.CONNECT, RibbonOutputContext.BY_POSITION);
        var shape = graph.addBlock(rope.initialize, PositionShapeBlock.class);
        VFXGraph.setOption(shape, ShapePorts.OPTION, "circle");
        VFXGraph.setOption(shape, Sampling.OPTION, Sampling.SEQUENCE);
        VFXGraph.setInput(shape, "count", 48);
        VFXGraph.setInput(shape, "angles", new Vector3f(60, 0, 0));
        copy(graph, "particleId", "stripPosition", GetAttributeNode.PARTICLE, rope.initialize);
    }
}
