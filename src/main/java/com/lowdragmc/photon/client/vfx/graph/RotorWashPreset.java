package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.CarriedBySmokeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.context.FeedSmokeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBlocksNode;
import org.joml.Vector3f;

/** The dust that something with rotors, or large wings, blows up from the ground under it. The object is where they turn. */
final class RotorWashPreset extends PresetBuilder {
    private static final String DUST = "dust";

    private boolean known;

    private RotorWashPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new RotorWashPreset(graph);
        preset.dust();
        preset.air();
        preset.grains();
        graph.arrange();
    }

    private void radius(VFXSystemBuilder.Node to) {
        if (known) graph.read("radius", to.model(), "radius");
        else graph.expose("radius", TypeHandles.FLOAT, 3.2f, to.model(), "radius");
        known = true;
    }

    /** Begins on the ground, in the ring where the air comes down on it. The closer the ground the harder it blows. */
    private void onGround(VFXSystemBuilder system, String attributes, String begin) {
        var spot = expression("luck:VEC3 radius:FLOAT", "above:VEC3 way:VEC3", """
                float turn = luck.x * 6.2831853;
                way = vec3(cos(turn), 0.0, sin(turn));
                above = way * radius * mix(0.6, 1.2, sqrt(luck.y));""").called("In a ring");
        wire(random3(), "value", spot, "luck");
        radius(spot);
        var ray = graph.node(RaycastBlocksNode.class).input("distance", 14f);
        wire(spot, "above", ray, "position");
        wire(ray, "point", system.start(SetAttributeBlock.Position.class), "value");
        var start = system.start(CustomBlock.class).called("Blown outwards").option(CustomBlock.SPEC, VFXSystemBuilder.spec("hit:BOOL far:FLOAT way:VEC3 luck:VEC3",
                "position:VEC3 velocity:VEC3 lifetime:FLOAT " + attributes, "float blows = hit ? 1.0 - smoothstep(6.0, 14.0, far) : 0.0;\n" + begin));
        wire(ray, "hit", start, "hit");
        wire(ray, "away", start, "far");
        wire(spot, "way", start, "way");
        wire(random3(), "value", start, "luck");
    }

    private void dust() {
        var dust = graph.system().named(DUST).capacity(1024).world();
        dust.spawn(SpawnRateBlock.class).input("rate", 900f);
        onGround(dust, "color:VEC4", """
                position.y += 0.15;
                velocity = way * mix(7.0, 12.0, luck.y) * blows + vec3(0.0, 0.5, 0.0);
                lifetime = luck.z < blows * 1.2 ? mix(0.25, 0.6, luck.x) : 0.0;
                color = vec4(vec3(1.0, 0.64, 0.36) * mix(0.85, 1.0, luck.y), 1.0);""");
        dust.update(DragBlock.class).input("drag", 1.5f);
        dust.output(SmokeOutputContext.class).input("radius", 0.4f).input("smokeRate", 3.4f).input("heatRate", 0f).input("carry", 7f)
                .option(SmokeOutputContext.BOX_SIZE, new Vector3f(30, 10, 30)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(0, -4, 0))
                .option(SmokeOutputContext.RESOLUTION, SmokeOutputContext.MOST_CELLS)
                .option(SmokeOutputContext.DISSIPATION, 0.28f).option(SmokeOutputContext.DRAG, 0.55f).option(SmokeOutputContext.ROUNDS, 32).option(SmokeOutputContext.BUOYANCY, 0f).option(SmokeOutputContext.WEIGHT, 0.35f)
                .option(SmokeOutputContext.VORTICITY, 1.1f).option(SmokeOutputContext.TURBULENCE, 1.6f).option(SmokeOutputContext.TURBULENCE_SIZE, 1.4f)
                .option(SmokeOutputContext.THICKNESS, 4.5f).option(SmokeOutputContext.SHADOW, 0.6f);
    }

    /** The air on its way down: it has no dust in it, but moves the gas. */
    private void air() {
        var air = graph.system().named("air").capacity(512).world();
        air.spawn(SpawnRateBlock.class).input("rate", 500f);
        var begin = air.start(CustomBlock.class).called("Under the rotor").option(CustomBlock.SPEC, VFXSystemBuilder.spec("luck:VEC3 radius:FLOAT",
                "position:VEC3 velocity:VEC3 lifetime:FLOAT", """
                        float turn = luck.x * 6.2831853;
                        position = vec3(cos(turn), -0.1, sin(turn)) * radius * sqrt(luck.y);
                        velocity = vec3(0.0, -9.0, 0.0);
                        lifetime = mix(0.4, 0.7, luck.z);""")).option(CustomBlock.SPACE, VFXSpace.LOCAL.id());
        wire(random3(), "value", begin, "luck");
        radius(begin);
        air.update(CollideBlocksBlock.class).input("bounce", 0f).input("friction", 0f);
        air.output(FeedSmokeContext.class).option(SystemReference.SYSTEM, DUST).input("radius", 0.6f).input("smokeRate", 0f).input("heatRate", 0f).input("carry", 4f);
    }

    private void grains() {
        var grains = graph.system().named("grains").capacity(30_000).world();
        grains.spawn(SpawnRateBlock.class).input("rate", 14_000f);
        onGround(grains, "size:FLOAT color:VEC4", """
                position.y += 0.05;
                velocity = way * mix(5.0, 14.0, luck.y * luck.y) * blows + vec3(0.0, mix(0.2, 2.4, luck.z * luck.z) * blows, 0.0);
                lifetime = luck.x < blows ? mix(0.5, 1.7, luck.z) : 0.0;
                size = mix(0.012, 0.035, luck.x);
                color = vec4(mix(vec3(0.55, 0.34, 0.17), vec3(0.95, 0.72, 0.45), luck.y), 1.0);""");
        grains.update(CarriedBySmokeBlock.class).input("drag", 2.5f);
        grains.update(GravityBlock.class).input("force", down(3f));
        grains.update(CollideBlocksBlock.class).input("bounce", 0.3f).input("friction", 0.2f);
        grains.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE).block(StretchBlock.class).input("bySpeed", 0.012f);
    }
}
