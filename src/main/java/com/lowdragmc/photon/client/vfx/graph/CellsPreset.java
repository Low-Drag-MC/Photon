package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec4Node;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.PowNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.trigonometry.CosNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.vector.CrossNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaColorLink;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.block.AttractBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CameraFadeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.FollowPathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CameraNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NearestEntityNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import java.util.List;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Cells by the hundred thousand that stream through a cave to where it glows, and let the light through where they are before it. */
final class CellsPreset extends WiredPreset {
    private static final float FOREVER = 1e6f;
    private static final int STRANDS = 19;
    /** How long the way is, about, and how many are on it. */
    private static final float WAY = 47, CELLS = 100_000;
    /** The last number is how wide the cave is there, of its usual width. */
    private static final ListValue THROUGH = new ListValue(List.of(new Vector4f(0, 0, 0, 0.8f), new Vector4f(-2, 0.6f, -9, 1), new Vector4f(2.2f, -0.6f, -18, 1),
            new Vector4f(-1.8f, 0.6f, -27, 1.1f), new Vector4f(0.6f, 0.4f, -36, 1), new Vector4f(0, 0, -45, 0.55f)));
    private static final Parameter SPEED = parameter("speed", 4.2f), CELLS_ON_IT = parameter("cells", CELLS), WIDE = parameter("wide", 3.4f),
            GLOW_AT = new Parameter("glowAt", RenderTypeGraphTypes.VEC3, new Vector3f(0, 0, -45)),
            GLOW = new Parameter("glow", TypeHandles.HDR_COLOR, new HDRColor(1, 0.36f, 0.08f, 1, 2.6f));

    private CellsPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new CellsPreset(graph);
        preset.cells();
        preset.glow();
        graph.arrange();
    }

    private Out strand(float from, float to, int seed) {
        var node = graph.node(RandomNode.class).option(Per.OPTION, Per.NUMBER).input("min", from).input("max", to).input("seed", seed);
        return out(give(node, "number", get("strand", "Int")), "value");
    }

    private Out turnedAway(Object x) {
        return out(give(graph.node(CosNode.class), "a", x), "out");
    }

    private Out cross(Object a, Object b) {
        return out(give(give(graph.node(CrossNode.class), "a", a), "b", b), "out");
    }

    private Out power(Object a, float b) {
        return out(give(graph.node(PowNode.class), "a", a).input("b", b), "out");
    }

    private Out vec4(Object xyz) {
        var node = graph.node(Vec4Node.class);
        give(node, "x", part(xyz, "r"));
        give(node, "y", part(xyz, "g"));
        return out(give(node, "z", part(xyz, "b")).input("w", 1f), "out");
    }

    private void cells() {
        var cells = graph.system().named("cells").capacity(196_608).world();
        give(cells.spawn(SpawnBurstBlock.class).called("The cave is full of them"), "count", CELLS_ON_IT);
        give(cells.spawn(SpawnRateBlock.class).called("As many as reach the glow"), "rate", over(times(CELLS_ON_IT, SPEED), WAY));

        var time = out(graph.node(EffectTimeNode.class), "time");
        give(own(cells.start(SetAttributeBlock.Any.class), "strand", "Int"), "value", randomIndex(Per.PARTICLE, STRANDS));
        var share = when(compare(time, "less", 0.2f), random(0f, 1f), 0f);
        list("way", THROUGH, give(cells.start(PathBlock.class).option(PathBlock.WAY, PathBlock.LIST).option(PathBlock.BY, PathBlock.CUSTOM), "share", share));
        // a strand is what comes from one place that wanders about at the way in; along the way it is where it was when they set out
        var when = minus(time, over(times(get("stripShare"), WAY), SPEED));
        var angle = add(strand(0, 6.283f, 1), times(when, strand(-0.5f, 0.6f, 2)));
        var out = add(0.25f, times(0.7f, sine(add(strand(0, 6.283f, 3), times(when, strand(0.2f, 0.55f, 4))))));
        var side = unit(cross(get("direction"), new Vector3f(0, 1, 0)));
        var place = times(times(add(times(side, turnedAway(angle)), times(cross(side, get("direction")), sine(angle))), out), WIDE);
        var strays = compare(random(0f, 1f), "less", 0.12f);
        var aside = out(graph.node(RandomNode.class).option("type", "Vec3").input("min", new Vector3f(-1)).input("max", new Vector3f(1)), "value");
        var apart = times(times(aside, random(0f, 1f)), when(strays, times(WIDE, 1.1f), 0.5f));
        give(cells.start(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).called("In its strand, or a stray"), "value", add(place, apart));
        give(cells.start(SetAttributeBlock.Velocity.class), "value", times(get("direction"), SPEED));
        cells.start(SetAttributeBlock.Lifetime.class).input("value", FOREVER);
        own(cells.start(SetAttributeBlock.Any.class), "grown", "Float").onTheWay(0.36f, 0.86f);

        var pace = times(SPEED, random(0.75f, 1.25f));
        list("way", THROUGH, give(give(cells.update(FollowPathBlock.class).input("around", 1.1f).input("pull", 4f).input("drag", 1.3f), "speed", pace), "radius", WIDE));
        cells.update(TurbulenceBlock.class).called("Winding").input("strength", 3.4f).input("frequency", 0.14f).input("evolution", 0.12f);
        cells.update(TurbulenceBlock.class).called("Each its own way").input("strength", 2.4f).input("frequency", 0.7f).input("evolution", 0.4f);
        var somebody = graph.node(NearestEntityNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.RANGE, 24f);
        give(cells.update(AttractBlock.class).called("Round whoever is in the way").input("strength", -60f).input("radius", 2.2f).input("falloff", 0.7f), "center", out(somebody, "center"));
        cells.update(CollideBlocksBlock.class).input("bounce", 0f).input("friction", 0f);
        var far = distance(get("position"), GLOW_AT);
        give(cells.update(KillBlock.class).called("There"), "condition", compare(far, "less", 3f));
        // here and not where they are drawn, or those out of sight could not be told
        give(cells.update(SetAttributeBlock.Size.class), "value", times(get("grown", "Float"), times(times(rise(3f, 7f, far), rise(0f, 0.7f, get("age"))), whileItLasts(cells, 2.5f))));

        var bodies = cells.output(MeshOutputContext.class).option(MeshOutputContext.MESH_BY, MeshOutputContext.SCREEN_SIZE)
                .option(MeshOutputContext.SIZES, new Vector4f(0.1f, 0.045f, 0.02f, 0)).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).option(OutputContext.CULL, true)
                .look(look -> look.setModel(FishPreset.swimmers("cell", "cell_mid", "cell_far", "cell_tiny")));
        var skin = SwarmPresets.lit(0.45f);
        skin.main.texture.texture = MaterialLibrary.texture("cell");
        skin.shading.wrap = 0.6f;
        skin.lit.setEnable(true);
        skin.fresnel.setEnable(true);
        skin.fresnel.color = new HDRColor(1, 1, 1, 1, 1);
        skin.fresnel.power = 1.5f;
        skin.fresnel.scale = 1.2f;
        skin.fresnel.colorLink.bindCustom(1, KilaColorLink.Mode.MULTIPLY);
        bodies.material(skin, BlendMode.Preset.OPAQUE);
        give(bodies.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", get("velocity"));
        var strokes = graph.node(Vec4Node.class);
        give(bodies.block(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "customData0").called("Where in a stroke of the tail"), "value",
                out(give(strokes, "x", add(times(get("travelled"), 0.5f), add(random(0f, 1f), get("age")))), "out"));

        // seen against the light it comes through, the more the nearer it is
        var eye = out(graph.node(CameraNode.class), "position");
        var against = power(add(times(dot(unit(minus(GLOW_AT, get("position"))), unit(minus(get("position"), eye))), 0.5f), 0.5f), 3);
        var warm = times(exp(times(far, -0.075f)), add(0.2f, times(against, 0.8f)));
        give(bodies.block(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "customData1").called("The light round its edges"), "value",
                vec4(add(times(GLOW, times(warm, 1.3f)), color(new HDRColor(0.1f, 0.18f, 0.32f, 1, 1)))));
        var tone = mix(color(new HDRColor(0.5f, 0.62f, 0.95f, 1, 1)), color(new HDRColor(0.95f, 0.6f, 0.5f, 1, 1)), saturate(warm));
        give(bodies.block(SetAttributeBlock.Color.class), "value", times(tone, random(0.75f, 1.15f)));
    }

    private void glow() {
        var glow = graph.system().named("glow").capacity(8);
        glow.spawn(SpawnBurstBlock.class).input("count", 1f);
        give(glow.start(SetAttributeBlock.Position.class), "value", GLOW_AT);
        glow.start(SetAttributeBlock.Lifetime.class).input("value", FOREVER);
        glow.start(SetAttributeBlock.Size.class).input("value", 15f);
        give(glow.update(SetAttributeBlock.Color.class), "value", times(GLOW, times(whileItLasts(glow, 2.5f), 0.55f)));
        glow.output(QuadOutputContext.class).material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ADDITIVE);
        var heart = glow.output(QuadOutputContext.class).material(MaterialLibrary.get("light:orb"), BlendMode.Preset.ADDITIVE);
        heart.block(SetAttributeBlock.Size.class).input("value", 5f);
        glow.output(LightOutputContext.class).option(LightOutputContext.MOST, 1).option(LightOutputContext.SHADOWS, true)
                .input("range", 48f).input("intensity", 70f).input("sourceRadius", 1.5f).input("volumetric", 4f);

        var haze = graph.system().named("haze").capacity(256).world();
        haze.spawn(SpawnRateBlock.class).input("rate", 9f);
        list("way", THROUGH, haze.start(PathBlock.class).option(PathBlock.WAY, PathBlock.LIST).option(PathBlock.BY, PathBlock.RANDOM).input("start", 0.35f));
        var aside = out(graph.node(RandomNode.class).option("type", "Vec3").input("min", new Vector3f(-1)).input("max", new Vector3f(1)), "value");
        give(haze.start(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD), "value", times(aside, WIDE));
        haze.start(SetAttributeBlock.Lifetime.class).onTheWay(6f, 11f);
        haze.start(SetAttributeBlock.Size.class).onTheWay(8f, 14f);
        give(haze.start(SetAttributeBlock.Velocity.class), "value", times(get("direction"), 0.8f));
        var clouds = haze.output(QuadOutputContext.class).material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ADDITIVE);
        give(clouds.block(SetAttributeBlock.Color.class), "value", times(GLOW, times(times(exp(times(distance(get("position"), GLOW_AT), -0.05f)), 0.3f), whileItLasts(haze, 2.5f))));
        fade(clouds, 0x00FFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0x00FFFFFF);
        clouds.block(CameraFadeBlock.class).input("nearGone", 2f).input("nearFull", 7f);
    }
}
