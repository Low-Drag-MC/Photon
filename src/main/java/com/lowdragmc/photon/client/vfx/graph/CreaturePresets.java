package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.AbstractForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshInfoNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ObjectNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import org.joml.Vector3f;

/** Whoever has the effect, texel by texel: falling to petals, turning to light and back, and leaving shades behind. */
final class CreaturePresets extends PresetBuilder {
    private static final String CREATURE = "creature";
    /** Of its own: when it lets go of the body, or is back on it, and three random numbers. */
    private static final String FATE = "customData0";
    /** How it was turned when it let go. */
    private static final String TURN = "customData1";
    private static final String ICE = "vec3(0.25, 1.5, 2.6)", DEEP = "vec3(0.12, 0.25, 1.7)";

    private final boolean hides;
    private boolean known;

    private CreaturePresets(VFXGraph graph, boolean hides) {
        super(graph);
        this.hides = hides;
    }

    /** Has the node use the creature, which is the same for all of the graph. */
    private VFXSystemBuilder.Node of(VFXSystemBuilder.Node node) {
        if (known) {
            graph.read(CREATURE, node.model(), "mesh");
        } else {
            graph.expose(CREATURE, VFXTypes.MESH, new MeshValue(new EntityModelSource().setHides(hides)), node.model(), "mesh");
        }
        known = true;
        return node;
    }

    private VFXSystemBuilder.Node info() {
        return of(graph.node(MeshInfoNode.class));
    }

    private VFXSystemBuilder.Node onTexel(VFXSystemBuilder.Node block) {
        return of(block.option(PositionMeshBlock.PLACE, MeshSurfaceData.TEXEL).option(Sampling.OPTION, Sampling.SEQUENCE).option(PositionMeshBlock.LIE, true));
    }

    /**
     * A particle for each texel of the creature.
     *
     * @param fate sets {@code when} from how far {@code up} it is, 0 to 1, the {@code patches} of a noise, -1 to 1, and
     *             three random numbers in {@code luck}, and from that its {@code life}
     */
    private VFXSystemBuilder texels(String name, String fate) {
        var system = graph.system().named(name).capacity(16_384).world();
        wire(info(), "texels", system.spawn(SpawnBurstBlock.class), "count");
        onTexel(system.start(PositionMeshBlock.class)).option(PositionMeshBlock.COLOR, true);
        var plan = expression("at:VEC3 middle:VEC3 size:VEC3 patches:FLOAT luck:VEC3", "fate:VEC4 life:FLOAT", """
                float up = clamp((at.y - middle.y) / max(size.y, 0.01) + 0.5, 0.0, 1.0), when;
                %s
                fate = vec4(when, luck);""".formatted(fate.strip())).called("Its time");
        var info = info();
        wire(attribute("position"), "value", plan, "at");
        wire(info, "center", plan, "middle");
        wire(info, "size", plan, "size");
        wire(graph.node(NoiseNode.class).input("frequency", 2.3f), "value", plan, "patches");
        wire(random3(), "value", plan, "luck");
        wire(plan, "fate", system.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, FATE), "value");
        wire(plan, "life", system.start(SetAttributeBlock.Lifetime.class), "value");
        return system;
    }

    private VFXSystemBuilder.Node code(VFXSystemBuilder.Node block, String name, String attributes, String body) {
        block.called(name).option(CustomBlock.SPEC, VFXSystemBuilder.spec("fate:VEC4", attributes, body));
        wire(attribute(FATE), "value", block, "fate");
        return block;
    }

    /** Stays where it is on the body, whatever that does, until its time comes. Then {@code loose} moves it on. */
    private void letGo(VFXSystemBuilder system, String loose) {
        var held = expression("age:FLOAT fate:VEC4", "held:FLOAT", "held = age < fate.x ? 1.0 : 0.0;").called("Still held");
        wire(attribute("age"), "value", held, "age");
        wire(attribute(FATE), "value", held, "fate");
        wire(held, "held", onTexel(system.update(PositionMeshBlock.class)).option(Composition.OPTION, Composition.BLEND), "blend");
        code(system.update(CustomBlock.class), "Let go", "velocity:VEC3 orientation:VEC4 age:FLOAT " + TURN + ":VEC4", """
                float loose = age - fate.x;
                if (loose < 0.0) {
                    velocity = vec3(0.0);
                    %1$s = orientation;
                } else {
                    %2$s
                }""".formatted(TURN, loose.strip()));
    }

    /** The texels as they are on the creature, with the light the game gives those. */
    private void skin(VFXSystemBuilder system, String body) {
        var skin = system.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE);
        code(skin.block(CustomBlock.class), "Skin", "color:VEC4 size:FLOAT age:FLOAT orientation:VEC4", """
                vec3 facing = pv_rotate(orientation, vec3(0.0, 0.0, 1.0));
                float shade = min(1.0, 0.4 + 0.6 * (max(0.0, dot(facing, normalize(vec3(0.2, 1.0, -0.7)))) + max(0.0, dot(facing, normalize(vec3(-0.2, 1.0, 0.7))))));
                color.rgb *= shade;
                """ + body);
    }

    // ---- to petals ---------------------------------------------------------------------------

    static void gommage(VFXGraph graph) {
        var preset = new CreaturePresets(graph, true);
        var petals = preset.texels("petals", """
                when = 0.8 + 4.2 * clamp(0.75 * (0.5 + 0.5 * patches) + 0.25 * (1.0 - up) + 0.12 * luck.x, 0.0, 1.2);
                life = when + 2.4 + 2.6 * luck.z;""");
        petals.update(TurbulenceBlock.class).input("strength", 3.4f).input("frequency", 0.55f).input("evolution", 0.35f);
        petals.update(ForceBlock.class).option(AbstractForceBlock.FLOW, AbstractForceBlock.WIND)
                .input("force", new Vector3f(1.5f, 0.65f, 0.5f)).input("drag", 1.1f);
        preset.letGo(petals, """
                // slow at first, then tumbling
                float turned = 420.0 * (fate.z - 0.5) * loose * smoothstep(0.0, 1.0, loose);
                orientation = pv_multiply(%s, pv_axisAngle(normalize(fate.yzw - vec3(0.5, 0.2, 0.5)), turned));""".formatted(TURN));
        preset.skin(petals, """
                // darkens before it goes
                color.rgb = mix(color.rgb, vec3(0.1, 0.005, 0.01), smoothstep(fate.x - 0.6, fate.x, age) * 0.75);
                size *= age < fate.x ? 1.0 : 0.0;""");

        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        material.shading.setEnable(true);
        material.shading.normal = KilaShading.Normal.MESH;
        material.shading.ambient = 0.35f;
        material.shading.wrap = 0.6f;
        var shapes = petals.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).look(look -> {
            look.setModel(new MeshData(new ObjModelSource(Photon.id("models/petal.obj"))));
            var slot = new MaterialSetting(material);
            slot.setBlend(BlendMode.Preset.OPAQUE.create());
            slot.setDepthMask(true);
            slot.setCull(false);
            look.getMaterials().clear();
            look.getMaterials().add(slot);
        });
        preset.code(shapes.block(CustomBlock.class), "Petals", "color:VEC4 size:FLOAT age:FLOAT lifetime:FLOAT", """
                float loose = age - fate.x;
                bool petal = fate.y < 0.42;
                vec3 tone = fate.y < 0.3 ? mix(vec3(0.16, 0.004, 0.012), vec3(0.55, 0.02, 0.035), fate.w) : vec3(0.02, 0.012, 0.02);
                vec3 ash = fate.y > 0.93 ? vec3(0.95, 0.9, 0.88) : color.rgb * 0.45;
                color = vec4(petal ? mix(color.rgb * 0.5, tone, smoothstep(0.0, 0.35, loose)) : ash, 1.0);
                float gone = loose / (lifetime - fate.x);
                float grown = petal ? mix(1.0, 1.6 + 2.2 * fate.z, smoothstep(0.0, 0.5, loose)) * (1.0 - smoothstep(0.75, 1.0, gone))
                        : 0.55 * (1.0 - smoothstep(0.35, 0.7, gone));
                size *= loose < 0.0 ? 0.0 : grown;""");
        graph.arrange();
    }

    // ---- to light and back -------------------------------------------------------------------

    static void teleportOut(VFXGraph graph) {
        var preset = new CreaturePresets(graph, true);
        var light = preset.texels("light", """
                when = 0.45 + 0.85 * up + 0.1 * luck.x + 0.06 * patches;
                life = when + 0.35 + 0.5 * luck.z;""");
        preset.letGo(light, """
                velocity.y += (12.0 + 34.0 * fate.y * fate.y) * pv_dt;""");
        preset.skin(light, """
                color.rgb = mix(color.rgb, %s, smoothstep(fate.x - 0.25, fate.x, age));
                size *= age < fate.x ? 1.0 : 0.0;""".formatted(ICE));
        preset.glow(light, "smoothstep(fate.x - 0.3, fate.x, age) * step(age, fate.x)");
        preset.streaks(light, "age - fate.x", "1.0 - (age - fate.x) / (lifetime - fate.x)");
        preset.stage(0.3f, 1.35f, 1.9f);
        graph.arrange();
    }

    static void teleportIn(VFXGraph graph) {
        var preset = new CreaturePresets(graph, true);
        var light = preset.texels("light", """
                when = 0.55 + 0.75 * up + 0.12 * luck.x;
                life = 1.9;""");
        onceMore(preset, light);
        preset.skin(light, """
                color.rgb = mix(%s, color.rgb, smoothstep(fate.x, fate.x + 0.4, age));
                size *= age < fate.x ? 0.0 : 1.0;""".formatted(ICE));
        preset.glow(light, "step(fate.x, age) * (1.0 - smoothstep(fate.x, fate.x + 0.45, age))");
        preset.streaks(light, "min(fate.x - age, age - fate.x + 0.45)", "smoothstep(fate.x - 0.45, fate.x, age)");
        preset.stage(0.1f, 1.3f, 1.9f);
        graph.arrange();
    }

    /** Down onto the body, where it stays. */
    private static void onceMore(CreaturePresets preset, VFXSystemBuilder system) {
        preset.onTexel(system.update(PositionMeshBlock.class));
        preset.code(system.update(CustomBlock.class), "Come down", "position:VEC3 velocity:VEC3 age:FLOAT", """
                float left = clamp((fate.x - age) / 0.45, 0.0, 1.0);
                float height = 3.0 + 4.0 * fate.y;
                position.y += height * left * left;
                // for the streaks alone: where it is comes from the body
                velocity = vec3(0.0, -2.0 * height * left / 0.45, 0.0);""");
    }

    private void glow(VFXSystemBuilder system, String strength) {
        var glow = system.output(QuadOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ADDITIVE);
        code(glow.block(CustomBlock.class), "Glow", "position:VEC3 color:VEC4 size:FLOAT age:FLOAT orientation:VEC4", """
                float strength = %s;
                position += pv_rotate(orientation, vec3(0.0, 0.0, 0.01));
                color = vec4(mix(%s, %s, fate.y) * strength * 0.55, 1.0);
                size *= strength > 0.0 ? 1.0 : 0.0;""".formatted(strength, DEEP, ICE));
    }

    /** @param since below zero while it is not to be seen */
    private void streaks(VFXSystemBuilder system, String since, String strength) {
        var streaks = system.output(QuadOutputContext.class).material(new TextureMaterial(KilaTextures.SOFT_CIRCLE), BlendMode.Preset.ADDITIVE);
        streaks.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.VELOCITY);
        code(streaks.block(CustomBlock.class), "Streaks", "color:VEC4 size:FLOAT age:FLOAT lifetime:FLOAT", """
                float strength = clamp(%s, 0.0, 1.0);
                color = vec4(mix(%s, %s, fate.y) * (0.06 + 0.2 * strength), strength);
                size *= %s > 0.0 && fate.w < 0.7 ? 1.1 : 0.0;""".formatted(strength, DEEP, ICE, since));
        streaks.block(StretchBlock.class).input("bySpeed", 1.1f).input("most", 26f);
    }

    /** The circle on the ground, the light that stands on it, and what rises from there. */
    private void stage(float from, float to, float length) {
        var circle = graph.system().named("circle").capacity(8);
        circle.spawn(SpawnBurstBlock.class).input("count", 2f);
        var lay = expression("id:INT middle:VEC3 size:VEC3", "at:VEC3 wide:FLOAT", """
                wide = 1.5 + 1.1 * max(size.x, size.z) + 0.7 * float(id);
                at = middle - vec3(0.0, size.y * 0.5 - 0.03 - 0.01 * float(id), 0.0);""").called("Under its feet");
        var info = info();
        wire(attribute("particleId"), "value", lay, "id");
        wire(info, "center", lay, "middle");
        wire(info, "size", lay, "size");
        wire(lay, "at", circle.start(SetAttributeBlock.Position.class), "value");
        wire(lay, "wide", circle.start(SetAttributeBlock.Size.class), "value");
        circle.start(SetAttributeBlock.Lifetime.class).input("value", length);
        var rune = circle.output(QuadOutputContext.class).material(new TextureMaterial(KilaTextures.RUNE_CIRCLE), BlendMode.Preset.ADDITIVE);
        rune.block(CustomBlock.class).called("Turns and fades").option(CustomBlock.SPEC, VFXSystemBuilder.spec("unused:FLOAT",
                "color:VEC4 size:FLOAT age:FLOAT particleId:INT orientation:VEC4", """
                        float shown = smoothstep(0.0, 0.3, age) * (1.0 - smoothstep(%1$s, %1$s + 0.5, age));
                        float turned = age * (particleId == 0 ? 50.0 : -34.0);
                        orientation = pv_multiply(pv_axisAngle(vec3(0.0, 1.0, 0.0), turned), pv_axisAngle(vec3(1.0, 0.0, 0.0), -90.0));
                        size *= mix(0.6, 1.0, 1.0 - exp(-age * 6.0));
                        color = vec4((particleId == 0 ? %2$s : %3$s) * shown * 0.9, 1.0);""".formatted(to, ICE, DEEP)));

        var beams = graph.system().named("beams").capacity(64);
        beams.spawn(SpawnBurstBlock.class).input("count", 26f);
        var stand = expression("luck:VEC3 middle:VEC3 size:VEC3", "at:VEC3 scale:VEC3", """
                float turn = luck.x * 6.2831853, out_ = sqrt(luck.y) * 0.55 * max(size.x, size.z);
                float high = size.y * mix(1.6, 3.4, luck.z);
                at = middle + vec3(cos(turn) * out_, high * 0.5 - size.y * 0.5, sin(turn) * out_);
                scale = vec3(mix(0.05, 0.4, luck.z * luck.z), high, 1.0);""").called("Beams");
        var box = info();
        wire(random3(), "value", stand, "luck");
        wire(box, "center", stand, "middle");
        wire(box, "size", stand, "size");
        wire(stand, "at", beams.start(SetAttributeBlock.Position.class), "value");
        wire(stand, "scale", beams.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "scale"), "value");
        beams.start(SetAttributeBlock.Size.class).input("value", 1f);
        beams.start(SetAttributeBlock.Lifetime.class).input("value", length);
        var shine = beams.output(QuadOutputContext.class).material(new TextureMaterial(KilaTextures.SOFT_CIRCLE), BlendMode.Preset.ADDITIVE);
        shine.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXIS);
        var pulse = shine.block(CustomBlock.class).called("Rise and fall").option(CustomBlock.SPEC, VFXSystemBuilder.spec("luck:FLOAT",
                "color:VEC4 age:FLOAT", """
                        float begins = mix(%1$s, %2$s - 0.35, luck);
                        float shown = smoothstep(begins, begins + 0.12, age) * (1.0 - smoothstep(begins + 0.15, begins + 0.6, age));
                        color = vec4(mix(%3$s, %4$s, luck) * shown * 0.4, 1.0);""".formatted(from, to, DEEP, ICE)));
        wire(graph.node(RandomNode.class), "value", pulse, "luck");

        var motes = graph.system().named("motes").capacity(1024).world();
        motes.spawn(SpawnRateBlock.class).input("rate", 130f);
        var around = expression("luck:VEC3 middle:VEC3 size:VEC3", "at:VEC3", """
                float turn = luck.x * 6.2831853, out_ = (0.4 + 0.6 * sqrt(luck.y)) * (0.4 + 0.7 * max(size.x, size.z));
                at = middle + vec3(cos(turn) * out_, (luck.z * 0.4 - 0.5) * size.y, sin(turn) * out_);""").called("Around it");
        var bounds = info();
        wire(random3(), "value", around, "luck");
        wire(bounds, "center", around, "middle");
        wire(bounds, "size", around, "size");
        wire(around, "at", motes.start(SetAttributeBlock.Position.class), "value");
        motes.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.1f, 0.5f, -0.1f), new Vector3f(0.1f, 2.4f, 0.1f));
        motes.start(SetAttributeBlock.Lifetime.class).onTheWay(0.4f, 1f);
        motes.start(SetAttributeBlock.Size.class).onTheWay(0.03f, 0.08f);
        fade(motes.output(QuadOutputContext.class).material(new TextureMaterial(KilaTextures.SOFT_CIRCLE), BlendMode.Preset.ADDITIVE),
                0x0060ffff, 0xff60e0ff, 0x003050ff);

        circle.output(LightOutputContext.class).option(LightOutputContext.MOST, 1).input("range", 7f).input("intensity", 1.5f)
                .block(CustomBlock.class).called("Its light").option(CustomBlock.SPEC, VFXSystemBuilder.spec("unused:FLOAT", "color:VEC4 age:FLOAT position:VEC3", """
                        position.y += 1.0;
                        color = vec4(0.3, 0.75, 1.0, smoothstep(0.0, %1$s, age) * (1.0 - smoothstep(%1$s, %1$s + 0.4, age)));""".formatted(to)));
    }

    // ---- shades ------------------------------------------------------------------------------

    static void afterimage(VFXGraph graph) {
        var preset = new CreaturePresets(graph, false);
        var shades = graph.system().named("shades").capacity(131_072).world();
        var many = preset.expression("texels:INT velocity:VEC3", "count:FLOAT", "count = length(velocity) > 0.8 ? float(texels) : 0.0;").called("While it moves");
        preset.wire(preset.info(), "texels", many, "texels");
        preset.wire(graph.node(ObjectNode.class), "velocity", many, "velocity");
        preset.wire(many, "count", shades.spawn(SpawnPeriodicBlock.class).input("period", 0.13f), "count");
        preset.onTexel(shades.start(PositionMeshBlock.class)).option(PositionMeshBlock.COLOR, true);
        shades.start(SetAttributeBlock.Lifetime.class).onTheWay(0.45f, 0.65f);
        var hue = preset.expression("time:FLOAT color:VEC4 luck:VEC3", "fate:VEC4", """
                float bright = dot(color.rgb, vec3(0.3, 0.6, 0.1));
                fate = vec4(fract(time * 0.45), bright, luck.xy);""").called("Hue of this one");
        preset.wire(graph.node(EffectTimeNode.class), "time", hue, "time");
        preset.wire(preset.attribute("color"), "value", hue, "color");
        preset.wire(preset.random3(), "value", hue, "luck");
        preset.wire(hue, "fate", shades.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, FATE), "value");
        shades.update(TurbulenceBlock.class).input("strength", 1f).input("frequency", 1.3f);
        shades.update(DragBlock.class).input("drag", 2f);
        var shown = shades.output(QuadOutputContext.class).option(OutputContext.SORT, OutputContext.SORT_OFF)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ADDITIVE);
        preset.code(shown.block(CustomBlock.class), "Shade", "color:VEC4 size:FLOAT age:FLOAT lifetime:FLOAT", """
                float life = age / lifetime;
                vec3 tone = 0.5 + 0.5 * cos(6.2831853 * (vec3(0.55, 0.3, 0.05) + 0.62 * fate.x + 0.12 * life));
                float strength = smoothstep(0.1, 0.35, life) * (1.0 - life) * (1.0 - life);
                color = vec4(tone * tone * (0.05 + 1.1 * fate.y) * strength * 0.9, 1.0);
                // comes apart as it fades
                size *= fate.z < smoothstep(0.35, 1.0, life) ? 0.45 : 1.0;""");
        graph.arrange();
    }
}
