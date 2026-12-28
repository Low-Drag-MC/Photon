package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBodiesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RopeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.StripParticleNode;
import org.joml.Vector3f;

/** Ropes by the hundred that sway, give way to whoever walks through them, and light up where they are touched. */
final class RopesPreset extends PresetBuilder {
    /** Of its own: how brightly it glows, the length of a piece, how far along the rope it is. */
    private static final String STATE = "customData0";
    /** Where it starts, as the object sees it: that is where the held ones stay. */
    private static final String START = "customData1";
    private static final String TONE = "customData2";

    private final int ropes, points;
    private final VFXSystemBuilder system;

    private RopesPreset(VFXGraph graph, String name, int ropes, int points) {
        super(graph);
        this.ropes = ropes;
        this.points = points;
        system = graph.system().named(name).capacity(ropes * points).world();
    }

    static void anemones(VFXGraph graph) {
        var preset = new RopesPreset(graph, "tentacles", 420, 16);
        preset.lay(2, """
                int kind = rope < 210 ? 0 : rope < 310 ? 1 : rope < 370 ? 2 : 3;
                vec4 bed = vec4[4](vec4(0.7, -0.5, 0.62, 1.7), vec4(-1.0, 0.1, 0.42, 0.85), vec4(-0.35, 0.95, 0.24, 0.55), vec4(0.35, 1.0, 0.16, 0.4))[kind];
                tone = vec3[4](mix(vec3(0.02, 0.42, 0.5), vec3(0.05, 0.75, 0.6), dice.z), mix(vec3(0.75, 0.16, 0.04), vec3(0.6, 0.3, 0.05), dice.z),
                        mix(vec3(0.3, 0.6, 0.05), vec3(0.5, 0.7, 0.1), dice.z), mix(vec3(0.7, 0.06, 0.25), vec3(0.85, 0.2, 0.4), dice.z))[kind];
                float turn = dice.x * 6.2831853, out_ = sqrt(dice.y);
                vec3 way = normalize(vec3(cos(turn) * out_ * 0.9, 1.0, sin(turn) * out_ * 0.9));
                piece = bed.w * (0.8 + 0.4 * dice.w) / float(last);
                at = vec3(bed.x + cos(turn) * out_ * bed.z, -0.5, bed.y + sin(turn) * out_ * bed.z) + way * (place * piece);
                size = kind == 0 ? 0.075 : 0.055;""");
        // they float
        preset.system.update(GravityBlock.class).input("force", new Vector3f(0, 5, 0));
        preset.system.update(TurbulenceBlock.class).input("strength", 3.2f).input("frequency", 0.35f).input("evolution", 0.25f);
        preset.system.update(DragBlock.class).input("drag", 2.2f);
        preset.simulate(RopeBlock.FIRST_TWO, 0.05f, 1.6f);
        preset.draw("""
                float tip = smoothstep(0.55, 1.0, along);
                size *= mix(1.15, 0.8, along) * (1.0 + 0.45 * smoothstep(0.86, 0.95, along) * (1.0 - smoothstep(0.97, 1.0, along) * 0.6));
                vec3 lit = mix(tone * 0.25, tone, smoothstep(0.0, 0.7, along)) + tone * tip * 0.6 + vec3(0.12) * tip;
                color = vec4(mix(lit, tone * 1.8 + 0.45, glow), 1.0);""");
    }

    static void curtain(VFXGraph graph) {
        var preset = new RopesPreset(graph, "strands", 480, 24);
        preset.lay(1, """
                float across = dice.x * 2.0 - 1.0;
                // in locks, with gaps between them
                across = mix(across, (floor(across * 7.0) + 0.5) / 7.0, 0.35);
                piece = (2.7 + 0.7 * dice.w) / float(last);
                at = vec3(across * 3.2, 0.5 - place * piece, (dice.y - 0.5) * 1.1 + 0.35 * sin(across * 5.0));
                tone = mix(vec3(0.13, 0.05, 0.55), vec3(0.3, 0.1, 0.75), dice.z);
                size = 0.032;""");
        preset.system.update(GravityBlock.class).input("force", down(9));
        preset.system.update(TurbulenceBlock.class).input("strength", 1.1f).input("frequency", 0.3f).input("evolution", 0.3f);
        preset.system.update(DragBlock.class).input("drag", 0.9f);
        preset.simulate(RopeBlock.FIRST, 0, 0.7f);
        preset.draw("""
                float end = smoothstep(0.35, 1.0, along);
                size *= 1.0 + 0.5 * glow;
                color = vec4(mix(tone * mix(0.35, 1.3, end), vec3(1.0, 0.62, 1.0) * 1.5, glow), 1.0);""");
    }

    /**
     * Where each point begins.
     *
     * @param body from {@code rope}, {@code place}, {@code last} and four random numbers of the rope in {@code dice}
     */
    private void lay(int held, String body) {
        system.spawn(SpawnBurstBlock.class).input("count", (float) ropes * points);
        var lay = expression("id:INT", "strip:INT at:VEC3 state:VEC4 start:VEC4 tones:VEC4 size:FLOAT", """
                const int last = %d;
                int rope = id / (last + 1);
                float place = float(id %% (last + 1)), piece;
                vec4 dice = fract(sin(vec4(rope) * vec4(12.9898, 78.233, 37.719, 59.133) + vec4(1.0, 2.0, 3.0, 4.0)) * 43758.5453);
                vec3 tone;
                %s
                strip = rope;
                state = vec4(0.0, piece, place / float(last), 0.0);
                start = vec4(at, place < %d.0 ? 1.0 : 0.0);
                tones = vec4(tone, 1.0);""".formatted(points - 1, body.strip(), held)).called("Lay out the ropes");
        wire(attribute("particleId"), "value", lay, "id");
        wire(lay, "strip", any("stripIndex"), "value");
        wire(lay, "at", system.start(SetAttributeBlock.Position.class), "value");
        wire(lay, "state", any(STATE), "value");
        wire(lay, "start", any(START), "value");
        wire(lay, "tones", any(TONE), "value");
        wire(lay, "size", system.start(SetAttributeBlock.Size.class), "value");
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);

        var stay = expression("start:VEC4", "at:VEC3 held:FLOAT", "at = start.xyz; held = start.w;").called("Held where it starts");
        wire(attribute(START), "value", stay, "start");
        var place = system.update(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.BLEND);
        wire(stay, "at", place, "value");
        wire(stay, "held", place, "blend");
    }

    private VFXSystemBuilder.Node any(String attribute) {
        return system.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, attribute);
    }

    /** @param fade how quickly the glow goes out */
    private void simulate(String hold, float bend, float fade) {
        var solve = system.stage(8);
        var piece = expression("state:VEC4", "piece:FLOAT", "piece = state.y;").called("Length of a piece");
        wire(attribute(STATE), "value", piece, "state");
        wire(piece, "piece", solve.block(RopeBlock.class).option(RopeBlock.HOLD, hold).input("bend", bend), "length");
        solve.block(CollideBodiesBlock.Entities.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.RANGE, 8f)
                .option(EntityOptions.OWNER, true).input("bounce", 0f).input("friction", 0.2f);

        // runs along the rope from where it was touched
        var spread = system.stage(3).block(CustomBlock.class).called("Glow").option(CustomBlock.SPEC, VFXSystemBuilder.spec(
                "before:VEC4 after:VEC4 touched:BOOL", STATE + ":VEC4", """
                float glow = max(%1$s.x, 0.94 * max(before.x, after.x) - 0.02);
                glow = touched ? min(glow + 0.4, 1.0) : glow;
                %1$s.x = glow * exp(-pv_dt * %2$s);""".formatted(STATE, fade / 3)));
        for (var which : new String[]{StripParticleNode.PREVIOUS, StripParticleNode.NEXT}) {
            var next = graph.node(StripParticleNode.class).option(StripParticleNode.WHICH, which).option(AttributeOption.ATTRIBUTE, STATE);
            wire(next, "value", spread, which.equals(StripParticleNode.NEXT) ? "after" : "before");
        }
        wire(attribute("collided"), "value", spread, "touched");
    }

    private void draw(String body) {
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = 0.3f;
        material.shading.wrap = 0.45f;
        material.fresnel.setEnable(true);
        material.fresnel.color = new HDRColor(0.35f, 0.4f, 0.6f, 1, 0.6f);
        var tubes = system.output(RibbonOutputContext.class).option(RibbonOutputContext.SECTION, RibbonOutputContext.TUBE)
                .option(RibbonOutputContext.SIDES, 6).material(material, BlendMode.Preset.OPAQUE);
        var look = tubes.block(CustomBlock.class).called("Look").option(CustomBlock.SPEC, VFXSystemBuilder.spec("state:VEC4 tones:VEC4", "color:VEC4 size:FLOAT", """
                float glow = clamp(state.x, 0.0, 1.0), along = state.z;
                vec3 tone = tones.rgb;
                """ + body));
        wire(attribute(STATE), "value", look, "state");
        wire(attribute(TONE), "value", look, "tones");
    }
}
