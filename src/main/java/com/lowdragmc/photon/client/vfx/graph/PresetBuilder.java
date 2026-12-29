package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.GradientValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import java.util.List;
import org.joml.Vector2f;
import org.joml.Vector3f;

/** What the graphs that come with Photon are put together from. */
abstract class PresetBuilder {
    /** Where the ground is for an effect in the middle of a block. */
    protected static final float GROUND = -0.5f;

    protected final VFXGraph graph;

    protected PresetBuilder(VFXGraph graph) {
        this.graph = graph;
    }

    protected final void wire(VFXSystemBuilder.Node from, String output, VFXSystemBuilder.Node to, String input) {
        graph.connect(from.model(), output, to.model(), input);
    }

    protected final VFXSystemBuilder.Node attribute(String name) {
        return graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, name);
    }

    protected final VFXSystemBuilder.Node random3() {
        return graph.node(RandomNode.class).option("type", "Vec3");
    }

    protected final VFXSystemBuilder.Node times(VFXSystemBuilder.Node from, String output, float factor) {
        var product = graph.node(MultiplyNode.class);
        wire(from, output, product, "a");
        return product.input("b", factor);
    }

    /** The same for what is on the blackboard. */
    protected final VFXSystemBuilder.Node times(String variable, float factor) {
        var product = graph.node(MultiplyNode.class);
        graph.read(variable, product.model(), "a");
        return product.input("b", factor);
    }

    protected final VFXSystemBuilder.Node expression(String inputs, String outputs, String body) {
        return graph.node(ExpressionNode.class).option(ExpressionNode.OPTION, VFXSystemBuilder.spec(inputs, outputs, body));
    }

    // ---- looks -------------------------------------------------------------------------------

    static IMaterial circle() {
        return new CustomShaderMaterial(Photon.id("circle"));
    }

    static IMaterial texture(String name) {
        return new TextureMaterial(Photon.id("textures/particle/" + name + ".png"));
    }

    /** Each particle is one of the four puffs in the texture. */
    static VFXSystemBuilder.Context puffs(VFXSystemBuilder system, BlendMode.Preset blend) {
        system.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "texIndex").onTheWay(0f, 3.99f);
        return system.output(QuadOutputContext.class).option(QuadOutputContext.COLUMNS, 2).option(QuadOutputContext.ROWS, 2)
                .material(texture("smoke"), blend);
    }

    static Vector3f down(float strength) {
        return new Vector3f(0, -strength, 0);
    }

    static GradientValue gradient(int... argb) {
        return new GradientValue(new GradientColor(argb), RenderTypeGraphTypes.BlendMode.BLEND);
    }

    static void fade(VFXSystemBuilder.Context output, int... argb) {
        output.block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "color").input("gradient", gradient(argb));
    }

    static VFXSystemBuilder.Node overLife(VFXSystemBuilder.Context output, String attribute, float from, float to) {
        return output.block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, attribute)
                .input("from", from).input("to", to);
    }

    /** @param start when it begins, as a share of the lifetime */
    static void overLife(VFXSystemBuilder.Context output, String attribute, float from, float to, float start) {
        overLife(output, attribute, from, to).input("curve", new CurveValue(List.of(line(0, 0, start, 0), line(start, 0, 1, 1)), 0, 1));
    }

    /** Fast at first, and slower to its end. */
    static ExplicitCubicBezierCurve2 easeOut() {
        return new ExplicitCubicBezierCurve2(new Vector2f(0, 0), new Vector2f(0.15f, 0.6f), new Vector2f(0.45f, 1), new Vector2f(1, 1));
    }

    protected static ExplicitCubicBezierCurve2 line(float x0, float y0, float x1, float y1) {
        return new ExplicitCubicBezierCurve2(new Vector2f(x0, y0), new Vector2f(x0 + (x1 - x0) / 3, y0 + (y1 - y0) / 3),
                new Vector2f(x1 - (x1 - x0) / 3, y1 - (y1 - y0) / 3), new Vector2f(x1, y1));
    }

    /** Plain and lit by the world: {@code ambient} is how light its dark side is, {@code wrap} how far the light reaches round. */
    protected static KilaMaterial lit(float ambient, float wrap) {
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = ambient;
        material.shading.wrap = wrap;
        return material;
    }
}
