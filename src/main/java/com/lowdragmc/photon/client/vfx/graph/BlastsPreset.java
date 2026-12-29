package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDriver;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideParticlesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.InheritBlock;
import com.lowdragmc.photon.client.vfx.graph.block.JaggedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShowBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.AgeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.util.List;
import org.joml.Vector3f;

/** A bolt strikes, a ball of light swells and bursts into puffs of solid smoke with fire in their folds, again and again; each blast pushes away what is left of those before. */
final class BlastsPreset extends WiredPreset {
    private static final String PRESSURE = "pressure", COLUMN = "column", HOT = "hot", MIDDLE = "middle", TARGET = "target";
    private static final Parameter EVERY = parameter("secondsBetween", 1.3f), AROUND = parameter("reach", 4), PUSH = parameter("push", 1);
    private static final Parameter SMOKE = new Parameter("smokeColor", TypeHandles.HDR_COLOR, new HDRColor(0.68f, 0.46f, 0.29f, 1, 1));
    private static final Parameter STONE = new Parameter("stoneColor", TypeHandles.HDR_COLOR, new HDRColor(1, 0.9f, 0.7f, 1, 1.2f));
    private static final Parameter BOLT = new Parameter("boltColor", TypeHandles.HDR_COLOR, light(0.5f, 0.75f, 5));
    private static final float SMOKE_LASTS = 4.4f;

    private final VFXSystemBuilder bolts, charges, balls;

    private BlastsPreset(VFXGraph graph) {
        super(graph);
        bolts = graph.system().named("bolts").capacity(8).world();
        charges = graph.system().named("charges").capacity(8).world();
        balls = graph.system().named("balls of light").capacity(8).world();
    }

    static void build(VFXGraph graph) {
        var preset = new BlastsPreset(graph);
        preset.bolts();
        preset.charges();
        preset.balls();
        preset.pressure();
        preset.puffs();
        preset.jets();
        preset.arcs();
        preset.stones();
        preset.sparks();
        preset.shade();
        preset.flash();
    }

    private VFXSystemBuilder burst(String name, int capacity, int count) {
        var system = graph.system().named(name).capacity(capacity).world();
        balls.trigger(TriggerBlock.DEATH, system).input("count", count);
        system.inherit("position");
        return system;
    }

    private Out age(String output) {
        return out(graph.node(AgeNode.class), output);
    }

    private static MeshData model(String name) {
        return new MeshData(new ObjModelSource(Photon.id("models/" + name + ".obj")));
    }

    private static KilaMaterial plain() {
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.worldLight = false;
        return material;
    }

    private static VFXSystemBuilder.Context glow(VFXSystemBuilder system, String name, String material, Object size, HDRColor color) {
        var glow = system.output(QuadOutputContext.class).called(name).material(MaterialLibrary.get(material), BlendMode.Preset.ADDITIVE);
        glow.block(SetAttributeBlock.Size.class).input("value", size);
        glow.block(SetAttributeBlock.Color.class).input("value", color);
        return glow;
    }

    private static VFXSystemBuilder.Context onGround(VFXSystemBuilder.Context output) {
        output.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.GROUND);
        return output;
    }

    // ---- what comes before ---------------------------------------------------------------------------------------

    private void bolts() {
        give(bolts.spawn(SpawnPeriodicBlock.class).input("count", 1f).input("first", 0.1f), "period", EVERY);
        give(bolts.start(PositionShapeBlock.class).called("Where it strikes").option(ShapePorts.OPTION, "circle").input("center", new Vector3f(0, GROUND + 0.8f, 0)), "radius", AROUND);
        give(own(bolts.start(SetAttributeBlock.Any.class), TARGET, "Vec3"), "value", get("position"));
        var from = vec3(when(compare(random(0f, 1f), "less", 0.5f), -9f, 9f), random(0.4f, 1.6f), random(-3f, 3f));
        give(own(bolts.start(SetAttributeBlock.Any.class), "from", "Vec3"), "value", from);
        give(bolts.start(SetAttributeBlock.Position.class), "value", add(get("position"), get("from", "Vec3")));
        give(bolts.start(SetAttributeBlock.Velocity.class), "value", times(get("from", "Vec3"), -1 / 0.24f));
        bolts.start(SetAttributeBlock.Lifetime.class).input("value", 0.24f);
        bolts.start(SetAttributeBlock.Size.class).input("value", 0.2f);
        give(bolts.start(SetAttributeBlock.Color.class), "value", BOLT);
        var streak = bolts.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        streak.block(StretchBlock.class).input("bySpeed", 0.6f).input("most", 26f);
        var halo = bolts.output(QuadOutputContext.class).called("Halo").material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ADDITIVE);
        multiply(halo.block(SetAttributeBlock.Size.class), 7f);
        multiply(halo.block(SetAttributeBlock.Color.class), bright(0.35f, 1f));
        bolts.output(LightOutputContext.class).option(LightOutputContext.MOST, 2).input("range", 6f).input("intensity", 3f);
    }

    private void charges() {
        bolts.trigger(TriggerBlock.DEATH, charges).input("count", 1);
        charges.start(InheritBlock.class).option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, TARGET).option(AttributeOption.TYPE, "Vec3");
        give(charges.start(SetAttributeBlock.Position.class), "value", get(TARGET, "Vec3"));
        charges.start(SetAttributeBlock.Lifetime.class).input("value", 0.16f);
        charges.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.35f, 0.72f, 1, 1, 1));
        overLife(glow(charges, "Core", "light:orb", 1.3f, light(1.2f, 2.4f, 5)), "size", 1.4f, 0.4f);
        overLife(charges.output(LightOutputContext.class).option(LightOutputContext.MOST, 2).input("range", 7f).input("intensity", 14f), "alpha", 0.3f, 1);
    }

    private void balls() {
        charges.trigger(TriggerBlock.DEATH, balls).input("count", 1);
        balls.inherit("position");
        balls.start(SetAttributeBlock.Lifetime.class).input("value", 0.17f);
        balls.start(SetAttributeBlock.Size.class).input("value", 3.2f);
        balls.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.36f, 0.42f, 1, 1));
        var shell = new KilaMaterial();
        shell.main.texture.texture = KilaTextures.WHITE;
        shell.worldLight = false;
        shell.color = new HDRColor(0.9f, 0.05f, 0.4f, 0.4f, 1);
        shell.fresnel.setEnable(true);
        shell.fresnel.power = 1.6f;
        shell.fresnel.color = light(1.6f, 0.2f, 1.5f);
        var outer = balls.output(MeshOutputContext.class).called("Shell").material(shell, BlendMode.Preset.ADDITIVE).look(look -> look.setModel(model("ball")));
        overLife(outer, "size", 0.45f, 1).input("curve", new CurveValue(List.of(easeOut()), 0, 1));
        var core = balls.output(MeshOutputContext.class).called("Core").material(plain(), BlendMode.Preset.OPAQUE).look(look -> look.setModel(model("ball")));
        core.block(SetAttributeBlock.Color.class).input("value", light(2.4f, 1.6f, 0.45f));
        overLife(core, "size", 0.16f, 0.62f).input("curve", new CurveValue(List.of(easeOut()), 0, 1));
        glow(balls, "Glow", "light:glow", 6f, new HDRColor(0.7f, 0.16f, 0.2f, 1, 1));
        balls.output(LightOutputContext.class).option(LightOutputContext.MOST, 2).input("range", 9f).input("intensity", 16f);
    }

    // ---- the blast -----------------------------------------------------------------------------------------------

    /** Is where the latest blast was for as long as it pushes. */
    private void pressure() {
        var pressure = burst(PRESSURE, 1, 1);
        pressure.start(SetAttributeBlock.Lifetime.class).input("value", 0.3f);
        var ring = pressure.output(QuadOutputContext.class).called("Ring on the ground").material(MaterialLibrary.get("ground:shockwave"), BlendMode.Preset.ADDITIVE);
        ring.block(SetAttributeBlock.Size.class).input("value", 8f);
        ring.block(SetAttributeBlock.Color.class).input("value", light(1, 2, 3.4f));
        onGround(ring).block(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).input("value", new Vector3f(0, -0.7f, 0));
        overLife(ring, "size", 0.15f, 1).input("curve", new CurveValue(List.of(easeOut()), 0, 1));
        overLife(ring, "alpha", 1, 0);
    }

    private static KilaMaterial smoke() {
        var material = new KilaMaterial();
        material.main.texture.texture = MaterialLibrary.texture("puff_folds");
        material.main.texture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = 0.5f;
        material.shading.wrap = 0.35f;
        material.lit.setEnable(true);
        material.alphaClip = 0.5f;
        material.depthWrite = true;
        material.dissolve.setEnable(true);
        material.dissolve.texture.texture = MaterialLibrary.texture("noise_value");
        material.dissolve.texture.tiling(1.6f, 1.6f);
        material.dissolve.progress.value = -3.2f;
        material.dissolve.progress.bind(KilaDriver.Source.LIFE, 4.25f);
        material.dissolve.softness = 0.02f;
        material.dissolve.edgeWidth.value = 0;
        return material;
    }

    private void puffs() {
        var puffs = burst("puffs", 512, 54);
        give(own(puffs.start(SetAttributeBlock.Any.class), COLUMN, "Float").called("In the column, or in the ring at its foot"), "value", when(compare(random(0f, 1f), "less", 0.42f), 1f, 0f));
        puffs.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").option(Composition.OPTION, Composition.ADD).input("radius", 0.7f).input("center", new Vector3f(0, -0.2f, 0));
        var column = compare(get(COLUMN, "Float"), "greater", 0.5f);
        var outwards = add(times(get("direction"), random(2.4f, 8.5f)), vec3(0f, random(0f, 1.5f), 0f));
        var upwards = add(times(get("direction"), random(0f, 2.4f)), vec3(0f, random(3f, 13.5f), 0f));
        give(puffs.start(SetAttributeBlock.Velocity.class), "value", when(column, upwards, outwards));
        give(puffs.start(SetAttributeBlock.Size.class), "value", when(column, random(0.75f, 1.35f), random(0.5f, 1.05f)));
        give(puffs.start(SetAttributeBlock.Lifetime.class), "value", random(SMOKE_LASTS * 0.75f, SMOKE_LASTS));
        puffs.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        var fire = when(compare(random(0f, 1f), "less", 0.8f), random(0.6f, 1.2f), 0f);
        give(own(puffs.start(SetAttributeBlock.Any.class), HOT, "Float").called("Fire in some of them"), "value", fire);
        give(puffs.start(SetAttributeBlock.Color.class), "value", SMOKE);
        multiply(puffs.start(SetAttributeBlock.Color.class), bright(random(0.75f, 1.2f), 1f));

        var blast = graph.node(OtherParticleNode.class).option(SystemReference.SYSTEM, PRESSURE).option(AttributeOption.ATTRIBUTE, "position");
        var away = minus(get("position"), out(blast, "value"));
        var strength = times(times(minus(1f, rise(1.2f, 5f, length(away))), rise(0.4f, 0.6f, age("age"))), when(out(blast, "exists"), 55f, 0f));
        var push = puffs.update(ForceBlock.class).called("Pushed by later blasts");
        give(push, "force", times(times(unit(add(times(away, new Vector3f(1, 0.3f, 1)), new Vector3f(0, 0.01f, 0))), strength), PUSH));
        puffs.update(DragBlock.class).input("drag", 3.1f);
        puffs.update(GravityBlock.class).input("force", down(-0.35f));
        puffs.update(CollideParticlesBlock.class).input("bounce", 0f).input("strength", 0.12f).input("most", 10);
        puffs.update(CollideBlocksBlock.class).input("bounce", 0f).input("friction", 0.1f);
        custom(puffs.update(ApproachBlock.class), HOT).input("to", 0f).input("speed", 0.85f);

        var body = puffs.output(MeshOutputContext.class).called("Smoke").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(smoke(), BlendMode.Preset.OPAQUE).look(look -> look.setModel(model("puff")));
        grown(body, 1.6f);
        var inside = puffs.output(MeshOutputContext.class).called("Fire in the folds").material(plain(), BlendMode.Preset.OPAQUE).look(look -> look.setModel(model("ball")));
        give(inside.block(ShowBlock.class), "condition", compare(get(HOT, "Float"), "greater", 0.03f));
        grown(inside, 1.6f);
        // sinks into the smoke before that dissolves
        multiply(inside.block(SetAttributeBlock.Size.class), times(mix(0.77f, 0.885f, least(get(HOT, "Float"), 1f)), minus(1f, rise(0.45f, 0.72f, age("share")))));
        give(inside.block(SetAttributeBlock.Color.class), "value", mix(color(light(1.4f, 0.16f, 0.01f)), color(light(4.2f, 1.7f, 0.25f)), get(HOT, "Float")));
    }

    private static VFXSystemBuilder.Node custom(VFXSystemBuilder.Node node, String name) {
        return own(node, name, "Float");
    }

    /** They swell at once, and hardly any more after that. */
    private void grown(VFXSystemBuilder.Context output, float size) {
        overLife(output, "size", 0.3f * size, 1.12f * size).input("curve", curve(0, 0, 0.03f, 0.55f, 0.1f, 0.82f, 0.3f, 0.92f, 1, 1));
    }

    private void jets() {
        var jets = burst("jets", 64, 17);
        jets.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 66f).input("min", 20f).input("max", 46f);
        jets.start(SetAttributeBlock.Lifetime.class).onTheWay(0.16f, 0.34f);
        jets.start(SetAttributeBlock.Size.class).onTheWay(0.2f, 0.55f);
        jets.update(DragBlock.class).input("drag", 5f);
        jets.updater();
        var flames = graph.system().named("flames of jets").capacity(4096).world();
        jets.trigger(TriggerBlock.OVER_DISTANCE, flames).input("rate", 7f);
        flames.inherit("position", "size").inheritAs("stripIndex", "particleId");
        flames.start(SetAttributeBlock.Lifetime.class).input("value", 0.24f);
        flames.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 1.9f));
        var bands = flames.output(RibbonOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ALPHA);
        overLife(bands, "size", 1, 0);
        fade(bands, 0xFFFFC04A, 0xFFFF8A1E, 0xFFFF5A0A, 0xFFE03C04);
    }

    private void arcs() {
        var arcs = graph.system().named("arcs").strips(48, 20).world();
        balls.trigger(TriggerBlock.DEATH, arcs).input("count", 9);
        give(own(arcs.start(SetAttributeBlock.Any.class), MIDDLE, "Vec3"), "value", out(graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "position")
                .option(GetAttributeNode.FROM, GetAttributeNode.SOURCE), "value"));
        give(arcs.start(SetAttributeBlock.Lifetime.class), "value", randomPer(Per.STRIP, 0.16f, 0.36f));
        arcs.start(SetAttributeBlock.Color.class).input("value", light(1.2f, 2.6f, 5.5f));
        arcs.start(SetAttributeBlock.Size.class).input("value", 0.13f);
        var way = unit(vec3(randomPer(Per.STRIP, -1f, 1f), randomPer(Per.STRIP, -0.3f, 1f), randomPer(Per.STRIP, -1f, 1f)));
        var side = unit(vec3(randomPer(Per.STRIP, -1f, 1f), randomPer(Per.STRIP, -0.6f, 1f), randomPer(Per.STRIP, -1f, 1f)));
        var wide = add(1.6f, times(age("age"), 7f));
        var path = arcs.update(PathBlock.class).option(PathBlock.BOW, PathBlock.ARC).input("height", 0.7f);
        give(give(give(path, "from", add(get(MIDDLE, "Vec3"), times(way, wide))), "to", add(get(MIDDLE, "Vec3"), times(side, wide))), "up", add(way, side));
        arcs.update(JaggedBlock.class).input("rate", 26f).input("amplitude", 0.22f).input("bends", 4f);
        var bands = arcs.output(RibbonOutputContext.class).material(new TextureMaterial(KilaTextures.TRAIL), BlendMode.Preset.ADDITIVE);
        overLife(bands, "size", 1, 0.2f);
    }

    private void stones() {
        var stones = burst("stones", 512, 80);
        stones.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").option(Composition.OPTION, Composition.ADD).input("radius", 1.3f).input("thickness", 0.4f).input("center", new Vector3f(0, -0.6f, 0));
        give(stones.start(SetAttributeBlock.Velocity.class), "value", add(times(get("direction"), random(2.5f, 7.5f)), vec3(0f, random(2f, 7.5f), 0f)));
        stones.start(SetAttributeBlock.Lifetime.class).onTheWay(1f, 2.1f);
        stones.start(SetAttributeBlock.Size.class).onTheWay(0.25f, 0.85f);
        stones.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "scale").between(new Vector3f(0.7f, 0.5f, 0.7f), new Vector3f(1.2f, 0.9f, 1.2f));
        stones.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        give(stones.start(SetAttributeBlock.Color.class), "value", STONE);
        stones.update(GravityBlock.class).input("force", down(19));
        stones.update(CollideBlocksBlock.class).input("bounce", 0.15f).input("friction", 0.55f);
        stones.update(SpinBlock.class).input("max", 400f);
        var material = lit(0.35f, 0.2f);
        material.lit.setEnable(true);
        var output = stones.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(material, BlendMode.Preset.OPAQUE).look(look -> look.setModel(model("pebble")));
        overLife(output, "size", 0, 1).input("curve", curve(0, 0.2f, 0.06f, 1, 0.72f, 1, 1, 0));
    }

    private void sparks() {
        var sparks = burst("sparks", 1024, 150);
        sparks.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 85f).input("min", 3f).input("max", 16f);
        sparks.start(SetAttributeBlock.Lifetime.class).onTheWay(0.4f, 1.7f);
        sparks.start(SetAttributeBlock.Size.class).onTheWay(0.05f, 0.12f);
        sparks.start(SetAttributeBlock.Color.class).input("value", light(4.5f, 1.9f, 0.4f));
        sparks.update(GravityBlock.class).input("force", down(5));
        sparks.update(TurbulenceBlock.class).input("strength", 9f).input("frequency", 0.7f);
        sparks.update(DragBlock.class).input("drag", 2f);
        sparks.update(CollideBlocksBlock.class).input("bounce", 0.3f).input("friction", 0.3f);
        overLife(sparks.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE), "size", 1, 0, 0.5f);
    }

    /** Next to no light gets to the ground below. */
    private void shade() {
        var shade = burst("shade", 16, 1);
        shade.start(SetAttributeBlock.Lifetime.class).input("value", SMOKE_LASTS);
        shade.start(SetAttributeBlock.Size.class).input("value", 6.5f);
        shade.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0, 0, 0, 0.55f, 1));
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.SOFT_CIRCLE;
        material.projection.setEnable(true);
        material.projection.depth = 2;
        var output = onGround(shade.output(QuadOutputContext.class)).material(material, BlendMode.Preset.ALPHA);
        overLife(output, "size", 0.4f, 1).input("curve", new CurveValue(List.of(easeOut()), 0, 1));
        overLife(output, "alpha", 1, 0, 0.7f);
    }

    private void flash() {
        var flash = burst("flash", 8, 1);
        flash.start(SetAttributeBlock.Lifetime.class).input("value", 1.3f);
        flash.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.5f, 0.16f, 1, 1));
        give(flash.output(LightOutputContext.class).option(LightOutputContext.MOST, 4).input("range", 12f), "intensity", times(exp(times(age("age"), -4f)), 30f));
        var burst = glow(flash, "Flash", "light:glow", 6f, light(1.8f, 0.8f, 0.2f));
        multiply(burst.block(SetAttributeBlock.Color.class), bright(exp(times(age("age"), -12f)), 1f));
    }
}
