package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.AddToGridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBlocksNode;
import org.joml.Vector3f;

/** Something heavy comes down: the ground cracks open and glows, pieces of it fly, and columns of fire rise around it. */
final class HammerPreset extends PresetBuilder {
    private static final String CRACKED = "cracked";
    private static final int CELLS = 256, TRUNKS = 11, PATHS = TRUNKS * 5, LINKS = 170, COLUMNS = 5;
    private static final float SIDE = 15f, LASTS = 8f, FIRE = 1.1f, FIRE_OVER = 3.6f;

    private final VFXSystemBuilder.Node time;

    private HammerPreset(VFXGraph graph) {
        super(graph);
        time = graph.node(EffectTimeNode.class);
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

    private static VFXSystemBuilder.Node code(VFXSystemBuilder.Node block, String name, String inputs, String attributes, String body) {
        return block.called(name).option(CustomBlock.SPEC, VFXSystemBuilder.spec(inputs, attributes, body));
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node node, String name, String type) {
        return node.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, type);
    }

    /** What the cells hold: how open the ground is, and how hot. */
    private void ground() {
        var ground = graph.system().named(CRACKED).grid(CELLS, 1, CELLS, new Vector3f(SIDE, 1, SIDE)).lasts(LASTS);
        var above = expression("place:VEC3", "above:VEC3", "above = vec3(place.x, 2.5, place.z);").called("From above");
        wire(attribute("position"), "value", above, "place");
        var ray = graph.node(RaycastBlocksNode.class).input("distance", 6f);
        wire(above, "above", ray, "position");
        var cool = code(ground.update(CustomBlock.class), "Cools down", "point:VEC3", "position:VEC3 heat:FLOAT open:FLOAT ground:FLOAT known:BOOL", """
                ground = point.y;
                if (!known) {
                    // where it hits
                    float away = length(position.xz) + 0.18 * sin(atan(position.z, position.x) * 7.0) + 0.1 * sin(atan(position.z, position.x) * 17.0);
                    heat = 1.5 * (1.0 - smoothstep(0.3, 1.0, away));
                    // and the plates it breaks into, open along their borders
                    vec2 near = vec2(9.0), cell = floor(position.xz / 0.62);
                    for (int i = 0; i < 9; i++) {
                        vec2 other = cell + vec2(i % 3 - 1, i / 3 - 1);
                        float off = length(position.xz / 0.62 - other - fract(sin(vec2(dot(other, vec2(127.1, 311.7)), dot(other, vec2(269.5, 183.3)))) * 43758.5453));
                        near = off < near.x ? vec2(off, near.x) : vec2(near.x, min(near.y, off));
                    }
                    float border = 1.0 - smoothstep(0.03, 0.13, near.y - near.x);
                    heat = heat * mix(0.4, 1.0, border) + border * 0.75 * (1.0 - smoothstep(0.9, 2.3, away));
                }
                known = true;
                open = max(open, min(heat * 1.5, 1.0));
                heat *= exp(-0.62 * pv_dt);""");
        wire(ray, "point", cool, "point");

        code(ground.output(SurfaceOutputContext.class).called("Broken ground").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ALPHA).block(CustomBlock.class), "Burnt", "",
                "position:VEC3 color:VEC4 open:FLOAT ground:FLOAT age:FLOAT", """
                        float away = length(position.xz), gone = smoothstep(%1$s, %2$s, age);
                        position.y = ground + 0.012;
                        color = vec4(0.03, 0.022, 0.018, max(smoothstep(0.1, 0.55, open) * 0.95, 0.5 * exp(-away * away * 0.16)) * (1.0 - gone));"""
                        .formatted(LASTS - 1.5f, LASTS - 0.1f));
        code(ground.output(SurfaceOutputContext.class).called("Glow").option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ADDITIVE).block(CustomBlock.class), "Molten", "",
                "position:VEC3 color:VEC4 heat:FLOAT ground:FLOAT", """
                        position.y = ground + 0.02;
                        float hot = max(heat - 0.05, 0.0);
                        color = vec4(mix(vec3(1.0, 0.13, 0.015), vec3(1.0, 0.62, 0.2), smoothstep(0.1, 0.9, hot)) * hot * 2.6, 1.0);""");
    }

    /** Points along paths that part from one another. Each gives its place heat when the crack gets there. */
    private void cracks() {
        var cracks = graph.system().named("cracks").capacity(PATHS * LINKS);
        cracks.spawn(SpawnBurstBlock.class).input("count", (float) (PATHS * LINKS));
        code(cracks.start(CustomBlock.class), "Along a path", "", "particleId:INT position:VEC3 lifetime:FLOAT delay:FLOAT gives:FLOAT", """
                int path = particleId / %1$d, link = particleId %% %1$d, trunk = path %% %2$d;
                vec4 own = fract(sin(vec4(float(path)) * vec4(12.9898, 78.233, 37.719, 59.133) + 1.3) * 43758.5453);
                float around = (float(trunk) + 0.6 * fract(sin(float(trunk) * 91.7) * 4375.5)) / %2$d.0 * 6.2831853;
                float parts = path < %2$d ? 1e9 : mix(0.05, 0.6, own.x) * %1$d.0, aside = path < %2$d ? 0.0 : (own.y < 0.5 ? -1.0 : 1.0) * mix(0.45, 0.95, own.z);
                vec2 at = vec2(cos(around), sin(around)) * 0.6;
                for (int i = 0; i < link; i++) {
                    bool parted = float(i) > parts;
                    float seed = float(parted ? path + 40 : trunk), stretch = floor(float(i) * 0.13 + seed * 0.37);
                    float kink = fract(sin(stretch * 17.31 + seed * 7.77) * 24634.63) - 0.5;
                    float way = around + (parted ? aside : 0.0) + kink * 1.7;
                    at += vec2(cos(way), sin(way)) * 0.042;
                }
                position = vec3(at.x, 0.0, at.y);
                float along = float(link) / %1$d.0;
                delay = along * 0.3;
                gives = 0.0;
                lifetime = along < (path < %2$d ? mix(0.75, 1.0, own.w) : mix(0.35, 0.95, own.w)) ? 1.0 : 0.0;""".formatted(LINKS, TRUNKS));
        code(cracks.update(CustomBlock.class), "When it gets there", "", "particleId:INT age:FLOAT lifetime:FLOAT delay:FLOAT gives:FLOAT", """
                if (gives > 0.0) lifetime = 0.0;
                gives = gives <= 0.0 && age >= delay ? mix(0.75, 0.3, float(particleId %% %1$d) / %1$d.0) : 0.0;""".formatted(LINKS));
        var add = own(cracks.update(AddToGridBlock.class).option(SystemReference.SYSTEM, CRACKED), "heat", "Float").option(AddToGridBlock.PER_SECOND, false);
        wire(own(attribute("position"), "gives", "Float"), "value", add, "value");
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

    private static MeshData model(String name) {
        return new MeshData(new ObjModelSource(Photon.id("models/" + name + ".obj")));
    }

    /** Lit as stone, with a glow over it for as long as it is hot. */
    private static void pieces(VFXSystemBuilder system, String model) {
        system.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(stone(), BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(model(model)));
        code(system.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ADDITIVE).look(look -> look.setModel(model(model))).block(CustomBlock.class), "Hot", "",
                "color:VEC4 size:FLOAT heat:FLOAT", """
                        size *= 1.01;
                        color = vec4(mix(vec3(0.9, 0.1, 0.01), vec3(1.0, 0.5, 0.13), heat) * heat * heat * 2.6, 1.0);""");
    }

    /** What is pressed up around the place. */
    private void slabs() {
        var slabs = graph.system().named("slabs").capacity(64);
        slabs.spawn(SpawnBurstBlock.class).input("count", 52f);
        slabs.start(SetAttributeBlock.Lifetime.class).input("value", LASTS);
        var lay = code(slabs.start(CustomBlock.class), "In a ring", "luck:VEC3 more:VEC3", "particleId:INT position:VEC3 scale:VEC3 size:FLOAT orientation:VEC4 color:VEC4 rest:VEC3 heat:FLOAT", """
                float turn = (float(particleId) + luck.x * 0.7) * 2.3999632, away = mix(1.15, 3.1, sqrt(luck.y));
                rest = vec3(cos(turn) * away, %s, sin(turn) * away);
                position = rest - vec3(0.0, 0.6, 0.0);
                size = mix(1.0, 0.55, (away - 1.1) / 2.0);
                scale = vec3(mix(0.45, 0.95, luck.z), mix(0.12, 0.24, more.x), mix(0.4, 0.8, more.y));
                float tilt = mix(18.0, 48.0, more.z) * (1.3 - away * 0.3);
                orientation = pv_multiply(pv_axisAngle(vec3(-sin(turn), 0.0, cos(turn)), tilt), pv_axisAngle(vec3(0.0, 1.0, 0.0), luck.x * 360.0));
                color = vec4(vec3(mix(0.16, 0.3, more.x)) * vec3(1.0, 0.95, 0.9), 1.0);
                heat = 0.0;""".formatted(GROUND));
        wire(random3(), "value", lay, "luck");
        wire(random3(), "value", lay, "more");
        code(slabs.update(CustomBlock.class), "Up, and down again at the end", "", "position:VEC3 rest:VEC3 age:FLOAT", """
                float up = 1.0 - pow(1.0 - clamp((age - length(rest.xz) * 0.03) / 0.14, 0.0, 1.0), 3.0);
                position = rest - vec3(0.0, 0.6 * (1.0 - up) + 0.8 * smoothstep(%s, %s, age), 0.0);""".formatted(LASTS - 1.6f, LASTS));
        pieces(slabs, "cube");
    }

    private void rocks() {
        var rocks = graph.system().named("rocks").capacity(256);
        rocks.spawn(SpawnBurstBlock.class).input("count", 170f);
        rocks.start(SetAttributeBlock.Lifetime.class).onTheWay(LASTS - 3, LASTS);
        var fly = code(rocks.start(CustomBlock.class), "Thrown up", "luck:VEC3 more:VEC3", "position:VEC3 velocity:VEC3 size:FLOAT scale:VEC3 orientation:VEC4 color:VEC4 heat:FLOAT spin:VEC3", """
                float turn = luck.x * 6.2831853, away = mix(0.2, 1.6, luck.y);
                vec3 way = vec3(cos(turn), 0.0, sin(turn));
                position = way * away + vec3(0.0, %s, 0.0);
                velocity = way * mix(1.5, 6.5, luck.z) + vec3(0.0, mix(4.0, 12.0, more.x * more.x), 0.0);
                size = mix(0.12, 0.62, more.y * more.y * more.y);
                scale = mix(vec3(0.7), vec3(1.2), more.zxy);
                orientation = normalize(vec4(luck - 0.5, more.x + 0.1));
                spin = (more - 0.5) * 900.0;
                color = vec4(vec3(mix(0.14, 0.27, more.z)) * vec3(1.0, 0.95, 0.9), 1.0);
                heat = luck.x + luck.y > 0.8 ? mix(0.6, 1.0, more.z) : 0.0;""".formatted(GROUND + 0.35f));
        wire(random3(), "value", fly, "luck");
        wire(random3(), "value", fly, "more");
        rocks.update(GravityBlock.class);
        rocks.update(CollideBlocksBlock.class).input("bounce", 0.28f).input("friction", 0.35f);
        var tumble = code(rocks.update(CustomBlock.class), "Tumbles and cools", "collided:BOOL", "orientation:VEC4 spin:VEC3 velocity:VEC3 heat:FLOAT", """
                if (collided) spin *= exp(-9.0 * pv_dt);
                float fast = length(spin);
                if (fast > 1.0) orientation = normalize(pv_multiply(pv_axisAngle(spin / fast, fast * pv_dt), orientation));
                heat *= exp(-0.75 * pv_dt);""");
        wire(attribute("collided"), "value", tumble, "collided");
        pieces(rocks, "pebble");
    }

    private void dust() {
        var dust = graph.system().named("dust").capacity(1024).world();
        dust.spawn(SpawnBurstBlock.class).input("count", 420f);
        var out = code(dust.start(CustomBlock.class), "Blown out", "luck:VEC3", "position:VEC3 velocity:VEC3 lifetime:FLOAT color:VEC4", """
                float turn = luck.x * 6.2831853;
                vec3 way = vec3(cos(turn), 0.0, sin(turn));
                position = way * mix(0.4, 1.6, luck.y) + vec3(0.0, %s, 0.0);
                velocity = way * mix(4.0, 13.0, luck.z) + vec3(0.0, mix(0.4, 3.0, luck.y), 0.0);
                lifetime = mix(0.2, 0.7, luck.z);
                color = vec4(vec3(0.42, 0.36, 0.31) * mix(0.7, 1.0, luck.x), 1.0);""".formatted(GROUND + 0.25f)).option(CustomBlock.SPACE, VFXSpace.LOCAL.id());
        wire(random3(), "value", out, "luck");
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
        var fly = code(sparks.start(CustomBlock.class), "Out of the crack", "luck:VEC3 more:VEC3", "position:VEC3 velocity:VEC3 size:FLOAT", """
                float turn = luck.x * 6.2831853, rise = mix(0.15, 1.45, luck.y);
                vec3 way = vec3(cos(turn) * cos(rise), sin(rise), sin(turn) * cos(rise));
                position = vec3(way.x, 0.0, way.z) * more.x + vec3(0.0, %s, 0.0);
                velocity = way * mix(3.0, 17.0, luck.z * luck.z);
                size = mix(0.015, 0.045, more.y);""".formatted(GROUND + 0.1f));
        wire(random3(), "value", fly, "luck");
        wire(random3(), "value", fly, "more");
        sparks.update(GravityBlock.class);
        sparks.update(DragBlock.class).input("drag", 0.8f);
        sparks.update(CollideBlocksBlock.class).input("bounce", 0.4f).input("friction", 0.2f);
        glowing(sparks, 3f, 0.05f);
    }

    private static void glowing(VFXSystemBuilder system, float bright, float stretch) {
        var output = system.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        output.block(StretchBlock.class).input("bySpeed", stretch).input("most", 14f);
        code(output.block(CustomBlock.class), "Burns out", "", "color:VEC4 size:FLOAT age:FLOAT lifetime:FLOAT", """
                float life = age / max(lifetime, 0.01);
                color = vec4(mix(mix(vec3(1.0, 0.72, 0.32), vec3(1.0, 0.34, 0.06), smoothstep(0.0, 0.45, life)), vec3(0.55, 0.05, 0.01), smoothstep(0.45, 1.0, life)) * %s, 1.0);
                size *= smoothstep(0.0, 0.08, life) * (1.0 - life * life);""".formatted(bright));
    }

    /** Fire that winds up around a few places, each of which sways: streaks, and a soft glow among them. */
    private void fire() {
        var streaks = column("fire", 30_000, 26_000f, 0.03f, 0.1f, 1.15f);
        glowing(streaks, 1f, 1.3f);
        var glow = column("glow", 3000, 2400f, 0.5f, 1.3f, 0.85f);
        glowing(glow, 0.07f, 0.1f);
    }

    private VFXSystemBuilder column(String name, int capacity, float rate, float smallest, float largest, float wide) {
        var fire = graph.system().named(name).capacity(capacity);
        fire.spawn(SpawnRateBlock.class).input("rate", rate);
        var kindle = code(fire.start(CustomBlock.class), "While it burns", "time:FLOAT luck:VEC3 more:VEC3", "lifetime:FLOAT size:FLOAT chance:VEC4", """
                float burns = smoothstep(%1$s, %1$s + 0.5, time) * (1.0 - smoothstep(%2$s - 0.7, %2$s, time));
                lifetime = more.x < burns ? mix(0.5, 1.35, more.y) : 0.0;
                size = mix(%3$s, %4$s, more.z * more.z);
                chance = vec4(luck, more.y);""".formatted(FIRE, FIRE_OVER, smallest, largest));
        wire(time, "time", kindle, "time");
        wire(random3(), "value", kindle, "luck");
        wire(random3(), "value", kindle, "more");
        var wind = code(fire.update(CustomBlock.class), "Winds up", "time:FLOAT", "particleId:INT position:VEC3 velocity:VEC3 age:FLOAT chance:VEC4", """
                int column = particleId %% %1$d;
                float turn = (float(column) + 0.2) / %1$d.0 * 6.2831853, own = float(column) * 2.1;
                vec3 now = vec3(0.0), soon = vec3(0.0);
                for (int i = 0; i < 2; i++) {
                    float later = 0.02 * float(i), at = age + later, clock = time + later;
                    float high = mix(4.0, 9.0, chance.x) * at * (0.25 + 0.85 * at);
                    vec2 middle = vec2(cos(turn), sin(turn)) * 4.4 + (0.1 + 0.1 * high) * vec2(sin(high * 0.8 - clock * 3.1 + own), cos(high * 0.7 - clock * 2.6 + own));
                    // wide where it leaves the ground, then in strands
                    float away = (0.42 + 0.07 * high + 1.0 * exp(-high * 1.5)) * mix(0.35, 1.0, sqrt(chance.y)) * %3$s;
                    float strand = floor(chance.z * 4.0) / 4.0 * 6.2831853 + (chance.w - 0.5) * 1.3;
                    float phase = strand + at * 8.0 + clock * 2.2 + 0.3 * sin(high * 2.0 + own + chance.x * 9.0);
                    vec3 place = vec3(middle.x + cos(phase) * away, %2$s + high, middle.y + sin(phase) * away);
                    if (i == 0) now = place; else soon = place;
                }
                position = now;
                velocity = (soon - now) / 0.02;""".formatted(COLUMNS, GROUND, wide));
        wire(time, "time", wind, "time");
        return fire;
    }

    private void lights() {
        var lights = graph.system().named("lights").capacity(1 + COLUMNS);
        lights.spawn(SpawnBurstBlock.class).input("count", (float) (1 + COLUMNS));
        lights.start(SetAttributeBlock.Lifetime.class).input("value", LASTS);
        code(lights.start(CustomBlock.class), "Where it burns", "", "particleId:INT position:VEC3", """
                float turn = (float(particleId - 1) + 0.2) / %d.0 * 6.2831853;
                position = particleId == 0 ? vec3(0.0, 0.4, 0.0) : vec3(cos(turn) * 4.3, 1.0, sin(turn) * 4.3);""".formatted(COLUMNS));
        var glow = expression("time:FLOAT id:INT", "intensity:FLOAT", """
                float fire = smoothstep(%1$s, %1$s + 0.5, time) * (1.0 - smoothstep(%2$s - 0.6, %2$s + 0.3, time)) * (0.8 + 0.2 * sin(time * 23.0 + float(id) * 2.0));
                intensity = id == 0 ? 12.0 * exp(-time * 2.6) + 3.5 * exp(-time * 0.6) : 4.5 * fire;""".formatted(FIRE, FIRE_OVER)).called("How bright");
        wire(time, "time", glow, "time");
        wire(attribute("particleId"), "value", glow, "id");
        var output = lights.output(LightOutputContext.class).option(LightOutputContext.MOST, 1 + COLUMNS).input("range", 9f);
        wire(glow, "intensity", output, "intensity");
        code(output.block(CustomBlock.class), "Orange", "", "color:VEC4", "color = vec4(1.0, 0.48, 0.16, 1.0);");
    }
}
