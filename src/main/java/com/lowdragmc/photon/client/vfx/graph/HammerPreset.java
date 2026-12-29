package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.LengthNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.AddToGridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FunnelBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBlocksNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import org.joml.Vector3f;

/** Something heavy comes down: the ground cracks open and glows, pieces of it fly, and columns of fire rise around it. */
final class HammerPreset extends PresetNodes {
    private static final String CRACKED = "cracked", HEAT = "heat", OPEN = "open", LEVEL = "level";
    private static final int CELLS = 256, TRUNKS = 11, PATHS = TRUNKS * 5, LINKS = 170, COLUMNS = 5;
    private static final float SIDE = 15f, LASTS = 8f, FIRE = 1.1f, FIRE_OVER = 3.6f, CRACKING = 0.3f;

    private HammerPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new HammerPreset(graph);
        preset.ground();
        preset.cracks();
        preset.slabs();
        preset.rocks();
        preset.dust();
        preset.sparks();
        preset.fire();
        preset.lights();
        graph.arrange();
    }

    private VFXSystemBuilder.Node own(VFXSystemBuilder.Node block, String name, Object value) {
        return with(custom(block, name, "Float"), "value", value);
    }

    private Value own(String name) {
        return get(name, "Float");
    }

    private Value length(Object of) {
        return value(LengthNode.class, "out", "v", of);
    }

    private static VFXSystemBuilder.Node circle(VFXSystemBuilder.Node block, float radius, float height) {
        return block.option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()).input("radius", radius).input("center", new Vector3f(0, height, 0));
    }

    /** What the cells hold: how open the ground is, and how hot. */
    private void ground() {
        var ground = graph.system().named(CRACKED).grid(CELLS, 1, CELLS, new Vector3f(SIDE, 1, SIDE)).lasts(LASTS);
        var place = get("position");
        var ragged = sum(length(place), times(value(NoiseNode.class, "value", "frequency", 2.4f), 0.3f)).called("How far from where it hits");
        var plates = graph.node(NoiseNode.class).option(NoiseNode.KIND, NoiseNode.CRACKS).input("frequency", 1.6f);
        var border = minus(1f, smoothstep(0.03f, 0.13f, new Value(plates, "value"))).called("Where it breaks to plates");
        var hit = times(minus(1f, smoothstep(0.3f, 1f, ragged)), lerp(0.6f, 1.5f, border));
        own(ground.start(SetAttributeBlock.Any.class), HEAT, sum(hit, times(times(border, 0.75f), minus(1f, smoothstep(0.9f, 2.3f, ragged)))));

        var above = graph.node(RaycastBlocksNode.class).input("distance", 6f);
        put(above, "position", sum(place, new Vector3f(0, 2.5f, 0)));
        own(ground.update(SetAttributeBlock.Any.class), LEVEL, part(new Value(above, "point"), "g"));
        own(ground.update(SetAttributeBlock.Any.class), OPEN, most(own(OPEN), least(times(own(HEAT), 1.5f), 1f)));
        custom(ground.update(ApproachBlock.class), HEAT, "Float").called("Cools down").input("to", 0f).input("speed", 0.62f);

        var burnt = sheet(ground, "Broken ground", OutputContext.LIGHT_WORLD, BlendMode.Preset.ALPHA, 0.012f);
        burnt.block(SetAttributeBlock.Color.class).input("value", new HDRColor(0.03f, 0.022f, 0.018f, 1, 1));
        var dark = most(times(smoothstep(0.1f, 0.55f, own(OPEN)), 0.95f), times(minus(1f, smoothstep(0f, 5f, length(place))), 0.5f));
        change(burnt, "alpha", Composition.OVERWRITE, times(dark, envelope(EnvelopeNode.AGE, 0f, 0f, LASTS - 0.1f, 1.4f)));
        var hot = most(minus(own(HEAT), 0.05f), 0f);
        glowing(sheet(ground, "Glow", OutputContext.LIGHT_FULL, BlendMode.Preset.ADDITIVE, 0.02f),
                new Vector3f(1, 0.13f, 0.015f), new Vector3f(1, 0.62f, 0.2f), smoothstep(0.1f, 0.9f, hot), times(hot, 2.6f));
    }

    /** Lies on the ground, whatever that is like. */
    private VFXSystemBuilder.Context sheet(VFXSystemBuilder grid, String name, String lighting, BlendMode.Preset blend, float over) {
        var sheet = grid.output(SurfaceOutputContext.class).called(name).option(OutputContext.LIGHTING, lighting).material(new TextureMaterial(KilaTextures.WHITE), blend);
        change(sheet, SetAttributeBlock.Position.class, Composition.OVERWRITE, vec3(part(get("position"), "r"), sum(own(LEVEL), over), part(get("position"), "b")));
        return sheet;
    }

    private void glowing(VFXSystemBuilder.Context output, Vector3f cool, Vector3f hot, Value heat, Value bright) {
        change(output, SetAttributeBlock.Color.class, Composition.OVERWRITE, times(lerp(cool, hot, heat), bright).called("Glows"));
    }

    /** Points along paths that part from one another, born one after the other. Each gives its place heat. */
    private void cracks() {
        var cracks = graph.system().named("cracks").capacity(4096);
        put(cracks.spawn(SpawnRateBlock.class), "rate", either(isLess(effectTime(), CRACKING + 0.1f), PATHS * LINKS / CRACKING, 0f));
        cracks.start(CustomBlock.class).called("Along a path").option(CustomBlock.SPEC, VFXSystemBuilder.spec("", "particleId:INT position:VEC3 lifetime:FLOAT gives:FLOAT", """
                int path = particleId %% %3$d, link = particleId / %3$d, trunk = path %% %2$d;
                vec4 own = fract(sin(vec4(float(path)) * vec4(12.9898, 78.233, 37.719, 59.133) + 1.3) * 43758.5453);
                float around = (float(trunk) + 0.6 * fract(sin(float(trunk) * 91.7) * 4375.5)) / %2$d.0 * 6.2831853;
                float parts = path < %2$d ? 1e9 : mix(0.05, 0.6, own.x) * %1$d.0, aside = path < %2$d ? 0.0 : (own.y < 0.5 ? -1.0 : 1.0) * mix(0.45, 0.95, own.z);
                vec2 at = vec2(cos(around), sin(around)) * 0.6;
                for (int i = 0; i < min(link, %1$d); i++) {
                    bool parted = float(i) > parts;
                    float seed = float(parted ? path + 40 : trunk), stretch = floor(float(i) * 0.13 + seed * 0.37);
                    float kink = fract(sin(stretch * 17.31 + seed * 7.77) * 24634.63) - 0.5;
                    float way = around + (parted ? aside : 0.0) + kink * 1.7;
                    at += vec2(cos(way), sin(way)) * 0.042;
                }
                position = vec3(at.x, 0.0, at.y);
                float along = float(link) / %1$d.0;
                lifetime = 0.0;
                gives = along < (path < %2$d ? mix(0.75, 1.0, own.w) : mix(0.35, 0.95, own.w)) ? mix(0.75, 0.3, along) : 0.0;""".formatted(LINKS, TRUNKS, PATHS)));
        put(custom(cracks.start(AddToGridBlock.class).option(SystemReference.SYSTEM, CRACKED), HEAT, "Float"), "value", own("gives"));
        cracks.updater();
    }

    private static KilaMaterial stone() {
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = 0.35f;
        material.shading.wrap = 0.2f;
        return material;
    }

    private static VFXSystemBuilder.Context pieces(VFXSystemBuilder system, String model, String lighting, IMaterial material, BlendMode.Preset blend) {
        return system.output(MeshOutputContext.class).option(OutputContext.LIGHTING, lighting).material(material, blend)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/" + model + ".obj")))));
    }

    private static void grey(VFXSystemBuilder system, float dark, float light) {
        system.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(dark, dark * 0.95f, dark * 0.9f, 1, 1), new HDRColor(light, light * 0.95f, light * 0.9f, 1, 1));
    }

    /** What is pressed up around the place. */
    private void slabs() {
        var slabs = graph.system().named("slabs").capacity(64);
        slabs.spawn(SpawnBurstBlock.class).input("count", 52f);
        slabs.start(SetAttributeBlock.Lifetime.class).input("value", LASTS);
        circle(slabs.start(PositionShapeBlock.class).called("In a ring").option(Sampling.OPTION, Sampling.EVEN), 3.1f, GROUND).input("thickness", 0.63f);
        put(custom(slabs.start(SetAttributeBlock.Any.class), "rest", "Vec3"), "value", get("position"));
        var out = smoothstep(1.1f, 3.1f, length(get("position"))).called("How far out");
        change(slabs.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, lerp(1f, 0.55f, out));
        set(slabs.start(SetAttributeBlock.Any.class), "scale", Composition.OVERWRITE).between(new Vector3f(0.45f, 0.4f, 0.12f), new Vector3f(0.95f, 0.8f, 0.24f));
        with(slabs.start(OrientBlock.class).called("Leans in").option(OrientBlock.MODE, OrientBlock.AXES),
                "forward", minus(new Vector3f(0, 1, 0), times(get("direction"), random(0.25f, 0.9f))), "up", random(new Vector3f(-1), new Vector3f(1)));
        grey(slabs, 0.16f, 0.3f);

        var up = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.AGE).option(EnvelopeNode.UNTIL, EnvelopeNode.FOREVER);
        with(up, "begins", times(length(get("rest", "Vec3")), 0.03f), "rise", 0.14f);
        var under = sum(times(minus(1f, new Value(up, "value")), 0.6f), times(smoothstep(LASTS - 1.6f, LASTS, get("age")), 0.8f));
        put(slabs.update(SetAttributeBlock.Position.class).called("Up, and down again at the end"), "value", minus(get("rest", "Vec3"), vec3(0f, under, 0f)));
        pieces(slabs, "cube", OutputContext.LIGHT_WORLD, stone(), BlendMode.Preset.OPAQUE);
    }

    private void rocks() {
        var rocks = graph.system().named("rocks").capacity(256);
        rocks.spawn(SpawnBurstBlock.class).input("count", 170f);
        rocks.start(SetAttributeBlock.Lifetime.class).onTheWay(LASTS - 3, LASTS);
        circle(rocks.start(PositionShapeBlock.class), 1.6f, GROUND + 0.35f).input("thickness", 0.875f);
        rocks.start(SpeedBlock.class).input("min", 1.5f).input("max", 6.5f);
        mostly(rocks.start(AttributeOverLifeBlock.class), "velocity", Composition.ADD, new Vector3f(0, 4, 0), new Vector3f(0, 14, 0)).called("And up");
        mostly(rocks.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 0.14f, 0.65f);
        set(rocks.start(SetAttributeBlock.Any.class), "scale", Composition.OVERWRITE).between(new Vector3f(0.7f), new Vector3f(1.2f));
        rocks.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        grey(rocks, 0.14f, 0.27f);
        own(rocks.start(SetAttributeBlock.Any.class), HEAT, either(chance(0.68f), random(0.6f, 1f), 0f));

        rocks.update(GravityBlock.class);
        rocks.update(CollideBlocksBlock.class).input("bounce", 0.28f).input("friction", 0.35f);
        rocks.update(SpinBlock.class).input("max", 700f);
        custom(rocks.update(ApproachBlock.class), HEAT, "Float").called("Cools down").input("to", 0f).input("speed", 0.75f);
        pieces(rocks, "pebble", OutputContext.LIGHT_WORLD, stone(), BlendMode.Preset.OPAQUE);
        // a glow over the stone for as long as it is hot
        var glow = pieces(rocks, "pebble", OutputContext.LIGHT_FULL, new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ADDITIVE);
        change(glow, SetAttributeBlock.Size.class, Composition.MULTIPLY, 1.01f);
        glowing(glow, new Vector3f(0.9f, 0.1f, 0.01f), new Vector3f(1, 0.5f, 0.13f), own(HEAT), times(times(own(HEAT), own(HEAT)), 2.6f));
    }

    private void dust() {
        var dust = graph.system().named("dust").capacity(1024).world();
        dust.spawn(SpawnBurstBlock.class).input("count", 420f);
        circle(dust.start(PositionShapeBlock.class), 1.6f, GROUND + 0.25f).input("thickness", 0.75f);
        dust.start(SpeedBlock.class).input("min", 4f).input("max", 13f);
        change(dust.starter(), SetAttributeBlock.Velocity.class, Composition.ADD, vec3(0f, random(0.4f, 3f), 0f));
        dust.start(SetAttributeBlock.Lifetime.class).onTheWay(0.2f, 0.7f);
        dust.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.294f, 0.252f, 0.217f, 1, 1), new HDRColor(0.42f, 0.36f, 0.31f, 1, 1));
        dust.update(DragBlock.class).input("drag", 2.5f);
        dust.output(SmokeOutputContext.class).input("radius", 0.45f).input("smokeRate", 2.2f).input("heatRate", 0f).input("carry", 7f)
                .option(SmokeOutputContext.BOX_SIZE, new Vector3f(16, 7, 16)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(0, 2.8f, 0))
                .option(SmokeOutputContext.RESOLUTION, 112).option(SmokeOutputContext.DISSIPATION, 0.55f).option(SmokeOutputContext.BUOYANCY, 0f)
                .option(SmokeOutputContext.WEIGHT, 0.1f).option(SmokeOutputContext.VORTICITY, 1f).option(SmokeOutputContext.TURBULENCE, 1.2f)
                .option(SmokeOutputContext.THICKNESS, 1.7f);
    }

    private void sparks() {
        var sparks = graph.system().named("sparks").capacity(4096);
        sparks.spawn(SpawnBurstBlock.class).input("count", 2600f);
        sparks.start(SetAttributeBlock.Lifetime.class).onTheWay(0.3f, 1.6f);
        circle(sparks.start(PositionShapeBlock.class), 1, GROUND + 0.1f);
        sparks.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.AWAY).input("center", new Vector3f(0, GROUND - 0.5f, 0)).input("spread", 25f);
        mostly(sparks.start(AttributeOverLifeBlock.class), "velocity", Composition.MULTIPLY, new Vector3f(3), new Vector3f(20)).called("A few of them fast");
        sparks.start(SetAttributeBlock.Size.class).onTheWay(0.015f, 0.045f);
        sparks.update(GravityBlock.class);
        sparks.update(DragBlock.class).input("drag", 0.8f);
        sparks.update(CollideBlocksBlock.class).input("bounce", 0.4f).input("friction", 0.2f);
        burning(sparks, 3f, 0.05f);
    }

    private static void burning(VFXSystemBuilder system, float bright, float stretch) {
        system.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, bright));
        var output = system.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        output.block(StretchBlock.class).input("bySpeed", stretch).input("most", 14f);
        fade(output, 0xFFFFB852, 0xFFFF570F, 0xFF8C0D03);
        overLife(output, "size", 0, 1).input("curve", curve(0, 0, 0.08f, 1, 0.5f, 0.75f, 1, 0));
    }

    /** Fire that winds up around a few places, each of which sways: streaks, and a soft glow among them. */
    private void fire() {
        burning(column("fire", 30_000, 26_000f, 0.04f, 0.14f), 1f, 1.3f);
        burning(column("glow", 3000, 2400f, 0.5f, 1.3f), 0.07f, 0.1f);
    }

    private VFXSystemBuilder column(String name, int capacity, float rate, float smallest, float largest) {
        var fire = graph.system().named(name).capacity(capacity);
        put(fire.spawn(SpawnRateBlock.class), "rate", times(envelope(EnvelopeNode.EFFECT_TIME, FIRE, 0.5f, FIRE_OVER, 0.7f), rate));
        fire.start(SetAttributeBlock.Lifetime.class).onTheWay(0.5f, 1.35f);
        mostly(fire.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, smallest, largest);
        around(fire, 4.4f, GROUND);
        var column = custom(fire.start(SetAttributeBlock.Any.class), "column", "Vec3").called("The one it is of");
        put(column, "value", get("position"));
        circle(fire.start(PositionShapeBlock.class), 1.6f, 0.05f).option(Composition.OPTION, Composition.ADD);
        put(fire.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.AROUND).input("min", 5f).input("max", 8f), "center", get("column", "Vec3"));
        put(fire.update(FunnelBlock.class).input("height", 15f).input("radius", 0.45f).input("topRadius", 1f).input("around", 9f).input("rise", 10f).input("pull", 3f)
                .input("sway", 2.4f).input("drag", 6f), "center", get("column", "Vec3"));
        return fire;
    }

    /** One after the other on the places where it burns. */
    private static void around(VFXSystemBuilder system, float radius, float height) {
        circle(system.start(PositionShapeBlock.class).option(Sampling.OPTION, Sampling.SEQUENCE), radius, height).input("count", COLUMNS).input("angles", new Vector3f(0, -14, 0));
    }

    private void lights() {
        var flash = graph.system().named("flash").capacity(1);
        flash.spawn(SpawnBurstBlock.class).input("count", 1f);
        flash.start(SetAttributeBlock.Position.class).input("value", new Vector3f(0, 0.4f, 0));
        own(flash.start(SetAttributeBlock.Any.class), HEAT, 15f);
        custom(flash.update(ApproachBlock.class), HEAT, "Float").input("to", 0f).input("speed", 1.3f);
        light(flash, 1, own(HEAT));

        var lights = graph.system().named("lights").capacity(COLUMNS);
        lights.spawn(SpawnBurstBlock.class).input("count", (float) COLUMNS);
        around(lights, 4.3f, 1);
        var flickers = graph.node(RandomNode.class).option(RandomNode.CHANGES, RandomNode.AT_A_RATE).input("min", 3.2f).input("max", 4.6f).input("rate", 14f);
        light(lights, COLUMNS, times(envelope(EnvelopeNode.EFFECT_TIME, FIRE, 0.5f, FIRE_OVER + 0.3f, 0.9f), new Value(flickers, "value")));
    }

    private void light(VFXSystemBuilder system, int most, Value intensity) {
        system.start(SetAttributeBlock.Lifetime.class).input("value", LASTS);
        system.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.48f, 0.16f, 1, 1));
        put(system.output(LightOutputContext.class).option(LightOutputContext.MOST, most).input("range", 9f), "intensity", intensity);
    }
}
