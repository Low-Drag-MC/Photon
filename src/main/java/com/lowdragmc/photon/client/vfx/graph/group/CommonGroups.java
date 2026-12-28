package com.lowdragmc.photon.client.vfx.graph.group;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.BlockNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VortexBlock;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.joml.Vector2f;
import org.joml.Vector3f;


/** The module groups that come with Photon, in a graph of the library. */
public final class CommonGroups {
    public static final String NAME = "common_groups";

    private final VFXGraph graph = new VFXGraph(false);
    private Map<String, NodeModel> inputs = Map.of();
    private ContextNodeModel group;

    private CommonGroups() {
    }

    public static VFXGraph build() {
        var groups = new CommonGroups();
        groups.fade();
        groups.flicker();
        groups.pulse();
        groups.burst();
        groups.swirl();
        groups.fall();
        groups.graph.arrange();
        return groups.graph;
    }

    private void fade() {
        begin("fade_in_out", GroupContext.OUTPUT);
        var alpha = block(SetAttributeBlock.Alpha.class).option(Composition.OPTION, Composition.MULTIPLY);
        var fade = expression("share:FLOAT fadeIn:FLOAT fadeOut:FLOAT", "alpha:FLOAT", """
                alpha = smoothstep(0.0, max(fadeIn, 1e-4), share);
                alpha *= 1.0 - smoothstep(1.0 - max(fadeOut, 1e-4), 1.0, share);""");
        wire(graph.node(AgeNode.class), "share", fade, "share");
        ask("fadeIn", 0.15f, fade);
        ask("fadeOut", 0.4f, fade);
        wire(fade, "alpha", alpha, "value");
    }

    private void flicker() {
        begin("flicker", GroupContext.OUTPUT);
        var alpha = block(SetAttributeBlock.Alpha.class).option(Composition.OPTION, Composition.MULTIPLY);
        var flicker = expression("age:FLOAT luck:FLOAT speed:FLOAT amount:FLOAT", "alpha:FLOAT", """
                float beat = floor(age * speed) + luck * 1000.0;
                alpha = 1.0 - amount * fract(sin(beat * 12.9898) * 43758.5453);""");
        wire(graph.node(AgeNode.class), "age", flicker, "age");
        wire(graph.node(RandomNode.class), "value", flicker, "luck");
        ask("speed", 24f, flicker);
        ask("amount", 0.6f, flicker);
        wire(flicker, "alpha", alpha, "value");
    }

    private void pulse() {
        begin("pulse", GroupContext.OUTPUT);
        var size = block(SetAttributeBlock.Size.class).option(Composition.OPTION, Composition.MULTIPLY);
        var pulse = expression("age:FLOAT luck:FLOAT speed:FLOAT amount:FLOAT", "size:FLOAT",
                "size = 1.0 + amount * sin(6.2831853 * (age * speed + luck));");
        wire(graph.node(AgeNode.class), "age", pulse, "age");
        wire(graph.node(RandomNode.class), "value", pulse, "luck");
        ask("speed", 1.5f, pulse);
        ask("amount", 0.3f, pulse);
        wire(pulse, "size", size, "value");
    }

    private void burst() {
        begin("ring_burst", GroupContext.INITIALIZE);
        var place = block(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle");
        ask("radius", 1f, place);
        var speed = block(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.AWAY);
        ask("speed", 3f, "min", speed);
        ask("speed", 3f, "max", speed);
        ask("spread", 10f, speed);
    }

    private void swirl() {
        begin("swirl", GroupContext.UPDATE);
        var vortex = block(VortexBlock.class);
        ask("strength", 6f, vortex);
        ask("pull", 4f, vortex);
        ask("radius", 0f, vortex);
        var turbulence = block(TurbulenceBlock.class);
        ask("turbulence", 1f, "strength", turbulence);
        ask("drag", 0.8f, block(DragBlock.class));
    }

    private void fall() {
        begin("fall_and_bounce", GroupContext.UPDATE);
        ask("force", new Vector3f(0, -9.8f, 0), block(GravityBlock.class));
        ask("drag", 0.2f, block(DragBlock.class));
        var collide = block(CollideBlocksBlock.class);
        ask("bounce", 0.45f, collide);
        ask("friction", 0.2f, collide);
    }

    // ---- how they are made ---------------------------------------------------------------------

    private void begin(String name, String usedIn) {
        group = new GroupEdits(graph).create(name, new Vector2f()).model();
        VFXGraph.setOption(group, GroupContext.USED_IN, usedIn);
        // the library is made anew each time the game starts, and those that use the group look for the same one
        group.setUid(UUID.nameUUIDFromBytes(("photon:" + name).getBytes(StandardCharsets.UTF_8)));
        inputs = new HashMap<>();
    }

    private VFXSystemBuilder.Node block(Class<? extends BlockNode> type) {
        return VFXSystemBuilder.node(graph.addBlock(group, type));
    }

    private void ask(String name, Object value, VFXSystemBuilder.Node of) {
        ask(name, value, name, of);
    }

    private void ask(String name, Object value, String port, VFXSystemBuilder.Node of) {
        var input = inputs.computeIfAbsent(name, key -> graph.node(GroupInputNode.class).option(GroupInputNode.NAME, name)
                .option(GroupInputNode.TYPE, value instanceof Vector3f ? "Vec3" : "Float").input(GroupInputNode.DEFAULT, value).model());
        graph.connect(input, GroupInputNode.VALUE, of.model(), port);
    }

    private void wire(VFXSystemBuilder.Node from, String output, VFXSystemBuilder.Node to, String input) {
        graph.connect(from.model(), output, to.model(), input);
    }

    private VFXSystemBuilder.Node expression(String inputs, String outputs, String body) {
        return graph.node(ExpressionNode.class).option(ExpressionNode.OPTION, VFXSystemBuilder.spec(inputs, outputs, body));
    }
}
