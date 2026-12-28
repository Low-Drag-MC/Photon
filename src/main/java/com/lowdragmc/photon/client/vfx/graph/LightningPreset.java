package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EntityAtNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;

/** From the effect to the creature next to it, and from each to the next. */
final class LightningPreset extends PresetBuilder {
    /** The most creatures it goes to, the bolts of a link and the points of a bolt. */
    private static final int LINKS = 8, BOLTS = 4, POINTS = 40;
    /** The arcs around someone who is hit, and the points of one. */
    private static final int WRAPS = 7, WRAP_POINTS = 14;
    private static final String GLOW = "vec3(1.0, 0.95, 3.2)";
    /** {@code cast(link)} is how bright something is that begins as the bolt gets to a link. */
    private static final String CAST = """
            float now = mod(time, 2.6), begins = 0.1 + float(link) * 0.09;
            float shown = smoothstep(begins, begins + 0.04, now) * (1.0 - smoothstep(1.3, 1.45, now));
            """;
    /** {@code off} is where a point {@code along} a bolt is beside the straight line, which {@code seed} decides. */
    private static final String JAGGED = """
            vec3 off = vec3(0.0);
            float strength = 2.0;
            for (int i = 0; i < 4; i++) {
                float cell = along * often, low = floor(cell);
                vec3 p = fract(sin(vec3(low) * vec3(12.98, 78.23, 37.71) + seed) * 43758.545) - 0.5;
                vec3 q = fract(sin(vec3(low + 1.0) * vec3(12.98, 78.23, 37.71) + seed) * 43758.545) - 0.5;
                off += mix(p, q, cell - low) * strength;
                strength *= 0.5;
                often *= 2.3;
                seed += 5.1;
            }
            """;

    private final VFXSystemBuilder.Node time;

    private LightningPreset(VFXGraph graph) {
        super(graph);
        time = graph.node(EffectTimeNode.class);
    }

    static void chain(VFXGraph graph) {
        var preset = new LightningPreset(graph);
        preset.bolts();
        preset.wraps();
        preset.glow();
        preset.sparks();
        graph.arrange();
    }

    private VFXSystemBuilder.Node target() {
        return graph.node(EntityAtNode.class).option(EntityOptions.WHO, EntityOptions.MOBS).option(EntityOptions.RANGE, 14f)
                .option(EntityAtNode.ORDER, EntityAtNode.CHAIN);
    }

    /** The target that a particle's number stands for. */
    private VFXSystemBuilder.Node target(int each) {
        var which = expression("id:INT", "link:INT", "link = id / %d;".formatted(each)).called("Which target");
        wire(attribute("particleId"), "value", which, "id");
        var target = target();
        wire(which, "link", target, "index");
        return target;
    }

    /** Points that stay, as strips of as many. */
    private VFXSystemBuilder strips(String name, int strips, int points) {
        var system = graph.system().named(name).capacity(strips * points);
        system.spawn(SpawnBurstBlock.class).input("count", (float) (strips * points));
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var strip = expression("id:INT", "strip:INT", "strip = id / %d;".formatted(points)).called("Which strip");
        wire(attribute("particleId"), "value", strip, "id");
        wire(strip, "strip", system.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "stripIndex"), "value");
        system.output(RibbonOutputContext.class).material(new TextureMaterial(KilaTextures.TRAIL), BlendMode.Preset.ADDITIVE);
        return system;
    }

    private void bolts() {
        var bolts = strips("bolts", LINKS * BOLTS, POINTS);
        var from = target();
        var to = target();
        var which = expression("id:INT", "link:INT before:INT", "link = id / %d; before = link - 1;".formatted(POINTS * BOLTS)).called("From where to where");
        wire(attribute("particleId"), "value", which, "id");
        wire(which, "before", from, "index");
        wire(which, "link", to, "index");
        var arc = bolts.update(CustomBlock.class).called("Arc").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "a:VEC3 b:VEC3 hit:BOOL time:FLOAT", "position:VEC3 size:FLOAT color:VEC4 particleId:INT", """
                        int point = particleId %% %1$d, bolt = particleId / %1$d %% %2$d, link = particleId / %3$d;
                        %4$s
                        float along = float(point) / float(%1$d - 1);
                        vec3 start = link == 0 ? vec3(0.0) : a, way = b - start;
                        // another one several times a second
                        float beat = floor(time * 14.0 + float(bolt) * 0.37 + float(link) * 0.71);
                        vec3 seed = vec3(beat * 7.13, float(bolt) * 19.7, float(link) * 31.3);
                        float often = 3.0;
                        %5$s
                        float reach = min(length(way) * 0.16, 0.8) * (bolt == 0 ? 0.55 : 1.0);
                        position = start + way * along + off * reach * smoothstep(0.0, 0.22, along) * (1.0 - smoothstep(0.78, 1.0, along));
                        float flash = fract(sin(beat * 91.7 + float(bolt) * 3.1) * 4375.5);
                        shown *= float(hit);
                        size = (bolt == 0 ? 0.11 : 0.045) * shown * (0.7 + 0.6 * flash);
                        color = vec4(%6$s * (bolt == 0 ? 2.2 : 0.7 + flash), 1.0) * shown;""".formatted(POINTS, BOLTS, POINTS * BOLTS, CAST, JAGGED, GLOW)));
        wire(from, "center", arc, "a");
        wire(to, "center", arc, "b");
        wire(to, "found", arc, "hit");
        wire(time, "time", arc, "time");
    }

    private void wraps() {
        var wraps = strips("arcs around them", LINKS * WRAPS, WRAP_POINTS);
        var target = target(WRAPS * WRAP_POINTS);
        var arc = wraps.update(CustomBlock.class).called("From one side to another").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "center:VEC3 extent:VEC3 hit:BOOL time:FLOAT", "position:VEC3 size:FLOAT color:VEC4 particleId:INT", """
                        int point = particleId %% %1$d, arc = particleId / %1$d, link = arc / %2$d;
                        %3$s
                        float along = float(point) / float(%1$d - 1);
                        float beat = floor(time * 9.0 + float(arc) * 0.37);
                        vec3 seed = vec3(beat * 7.13, float(arc) * 19.7, float(arc) * 31.3);
                        vec4 luck = fract(sin(vec4(1.0, 2.0, 3.0, 4.0) * 12.98 + beat * 7.77 + float(arc) * 3.31) * 43758.545);
                        float turn = 6.2831853 * luck.x + (luck.y - 0.5) * 3.0 * along;
                        float high = mix(luck.z, luck.w, along) - 0.5;
                        float often = 2.0;
                        %4$s
                        position = center + vec3(cos(turn), 0.0, sin(turn)) * (0.62 + 0.22 * sin(3.1416 * along)) * extent.x + vec3(0.0, high * extent.y, 0.0) + off * 0.12;
                        float flash = step(0.35, fract(sin(beat * 51.7 + float(arc) * 3.1) * 4375.5));
                        shown *= float(hit) * flash;
                        size = 0.035 * shown * sin(3.1416 * (0.1 + 0.8 * along));
                        color = vec4(%5$s * 1.2, 1.0) * shown;""".formatted(WRAP_POINTS, WRAPS, CAST, JAGGED, GLOW)));
        wire(target, "center", arc, "center");
        wire(target, "size", arc, "extent");
        wire(target, "found", arc, "hit");
        wire(time, "time", arc, "time");
    }

    private void glow() {
        var glow = graph.system().named("glow").capacity(LINKS);
        glow.spawn(SpawnBurstBlock.class).input("count", (float) LINKS);
        glow.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        var target = target(1);
        var flicker = glow.update(CustomBlock.class).called("On each target").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "center:VEC3 extent:VEC3 hit:BOOL time:FLOAT", "position:VEC3 size:FLOAT color:VEC4 particleId:INT", """
                        int link = particleId;
                        %s
                        float flash = 0.55 + 0.45 * fract(sin(floor(time * 18.0) * 91.7 + float(link) * 3.1) * 4375.5);
                        shown *= float(hit) * flash;
                        position = center;
                        size = extent.y * 1.9;
                        color = vec4(0.36, 0.34, 1.0, 1.0) * shown;""".formatted(CAST)));
        wire(target, "center", flicker, "center");
        wire(target, "size", flicker, "extent");
        wire(target, "found", flicker, "hit");
        wire(time, "time", flicker, "time");
        glow.output(LightOutputContext.class).option(LightOutputContext.MOST, LINKS).input("range", 10f).input("intensity", 4f);
        var halo = glow.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        halo.block(SetAttributeBlock.Color.class).option(Composition.OPTION, Composition.MULTIPLY)
                .input("value", new HDRColor(0.3f, 0.3f, 0.3f, 1, 1));
    }

    private void sparks() {
        var sparks = graph.system().named("sparks").capacity(6000).world();
        sparks.spawn(SpawnRateBlock.class).input("rate", 4500f);
        var aim = expression("luck:FLOAT", "link:INT", "link = int(luck * %d.0);".formatted(LINKS)).called("One of the targets");
        wire(graph.node(RandomNode.class), "value", aim, "luck");
        var target = target();
        wire(aim, "link", target, "index");
        var burst = expression("center:VEC3 extent:VEC3 found:BOOL link:INT time:FLOAT luck:VEC3 more:VEC3",
                "at:VEC3 speed:VEC3 life:FLOAT size:FLOAT tone:VEC4", CAST + """
                        at = center + (luck - 0.5) * extent * vec3(1.0, 0.9, 1.0);
                        float turn = 6.2831853 * more.x;
                        speed = vec3(cos(turn), 0.4 + 1.8 * more.y, sin(turn)) * mix(0.8, 4.0, more.z * more.z);
                        life = found && luck.z < shown ? mix(0.35, 1.3, more.y) : 0.0;
                        size = mix(0.018, 0.05, luck.x);
                        tone = luck.y < 0.7 ? vec4(4.0, 1.3, 0.3, 1.0) : vec4(1.6, 1.4, 4.4, 1.0);""").called("Off them");
        wire(target, "center", burst, "center");
        wire(target, "size", burst, "extent");
        wire(target, "found", burst, "found");
        wire(aim, "link", burst, "link");
        wire(time, "time", burst, "time");
        wire(random3(), "value", burst, "luck");
        wire(random3(), "value", burst, "more");
        wire(burst, "at", sparks.start(SetAttributeBlock.Position.class), "value");
        wire(burst, "speed", sparks.start(SetAttributeBlock.Velocity.class), "value");
        wire(burst, "life", sparks.start(SetAttributeBlock.Lifetime.class), "value");
        wire(burst, "size", sparks.start(SetAttributeBlock.Size.class), "value");
        wire(burst, "tone", sparks.start(SetAttributeBlock.Color.class), "value");
        sparks.update(GravityBlock.class).input("force", down(7f));
        sparks.update(DragBlock.class).input("drag", 0.6f);
        sparks.update(CollideBlocksBlock.class).input("bounce", 0.35f).input("friction", 0.3f);
        var output = sparks.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        output.block(StretchBlock.class);
        overLife(output, "size", 1, 0, 0.5f);
    }
}
