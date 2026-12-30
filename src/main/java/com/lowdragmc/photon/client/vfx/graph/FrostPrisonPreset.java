package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.LengthNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.NormalizeNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.AddNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.interpolation.LerpNode;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMainTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaProjection;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaScreenDistortion;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BrokenModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ComeToRestBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.Contact;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.HoldTogetherBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OnGroundBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionPieceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShadeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshInfoNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import java.util.List;
import net.minecraft.world.entity.EntityType;
import org.joml.Vector3f;

/** Frost runs along the ground and shuts someone in: ice over the body, spikes all around. Then it all bursts, and lies there until it has melted. */
final class FrostPrisonPreset extends PresetNodes {
    private static final String HOLDS = "holds", FROM = "from", BODY = "body", ICE = "ice", DELAY = "delay";
    /** Seconds the frost takes to get there, the spikes around to come up, and the splinters to melt. */
    private static final float WAY = 0.4f, RISES = 0.3f, LIES = 7f, FLIES = 0.35f;

    private final VFXSystemBuilder shards;
    private VFXSystemBuilder burst;
    private boolean known;

    private FrostPrisonPreset(VFXGraph graph) {
        super(graph);
        shards = graph.system().named("splinters").capacity(4096).world();
    }

    static void build(VFXGraph graph) {
        var preset = new FrostPrisonPreset(graph);
        preset.path();
        preset.body();
        preset.ice();
        preset.spikes();
        preset.bodySpikes();
        preset.frost();
        preset.mist();
        preset.glints();
        preset.bolt();
        preset.burst();
        preset.splinters();
        preset.darts();
        preset.lights();
        graph.arrange();
    }

    private Value length(Object of) {
        return value(LengthNode.class, "out", "v", of);
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node block, String name) {
        return custom(block, name, "Float");
    }

    /** When it bursts. */
    private Value holds() {
        var plus = graph.node(AddNode.class).input("b", WAY);
        if (known) graph.read(HOLDS, plus.model(), "a");
        else graph.expose(HOLDS, TypeHandles.FLOAT, 2.8f, plus.model(), "a");
        known = true;
        return new Value(plus, "out");
    }

    /** An effect that is bound to someone is where their eyes are, and one in the world on the ground. */
    private Value feet() {
        var info = graph.node(MeshInfoNode.class);
        graph.read(BODY, info.model(), "mesh");
        return vec3(0f, minus(part(new Value(info, "center"), "g"), times(part(new Value(info, "size"), "g"), 0.5f)), 0f).called("At the feet");
    }

    private Value above(float height) {
        return sum(feet(), vec3(0f, height, 0f));
    }

    // ---- looks -------------------------------------------------------------------------------

    private static KilaMaterial ice(float tiling) {
        var material = lit(0.3f, 0.35f);
        material.main.texture.texture = MaterialLibrary.texture("ice");
        material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
        material.main.texture.tiling(tiling, tiling);
        ramp(material, 0xFF35526C, 0xFF7193AE, 0xFFAAC6D8, 0xFFEAF4FA);
        material.worldLight = false;
        material.matcap.setEnable(true);
        material.matcap.strength = 0.25f;
        material.fresnel.setEnable(true);
        material.fresnel.power = 2.6f;
        material.fresnel.color = new HDRColor(0.6f, 0.86f, 1, 1, 0.65f);
        return material;
    }

    /** One sees through it, and what is behind is bent. */
    private static KilaMaterial clear() {
        var material = ice(1.6f);
        material.color = new HDRColor(1, 1, 1, 0.92f, 1);
        material.screenDistortion.setEnable(true);
        material.screenDistortion.source = KilaScreenDistortion.Source.NORMAL;
        material.screenDistortion.strength.value = 0.03f;
        return material;
    }

    private static IModelSource model(String name) {
        return new ObjModelSource(Photon.id("models/vfx/" + name + ".obj"));
    }

    private static VFXSystemBuilder.Context mesh(VFXSystemBuilder system, IModelSource model, KilaMaterial material, BlendMode.Preset blend) {
        return system.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(material, blend)
                .look(look -> look.setModel(new MeshData(model)));
    }

    private static VFXSystemBuilder.Node circle(VFXSystemBuilder.Node block, float radius, float thickness) {
        return block.option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()).input("radius", radius).input("thickness", thickness);
    }

    private static VFXSystemBuilder.Node onGround(VFXSystemBuilder system, float lift) {
        return system.start(OnGroundBlock.class).option(OnGroundBlock.WITHOUT, OnGroundBlock.KILL).input("lift", lift);
    }

    // ---- what grows --------------------------------------------------------------------------

    /** A crystal: comes up after a while, breaks when it is time. {@code direction} is the way it points. */
    private void crystal(VFXSystemBuilder system, Object delay, int splinters) {
        put(own(system.start(SetAttributeBlock.Any.class), DELAY), "value", delay);
        put(system.start(SetAttributeBlock.Lifetime.class), "value", sum(minus(holds(), effectTime()), random(0f, 0.05f)));
        with(system.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", get("direction"), "up", random(new Vector3f(-1), new Vector3f(1)));
        var output = mesh(system, model("ice_spike"), ice(1), BlendMode.Preset.OPAQUE);
        var grown = envelope(EnvelopeNode.AGE, get(DELAY, "Float"), 0.16f, 1000f, 1f);
        change(output, SetAttributeBlock.Scale.class, Composition.MULTIPLY, vec3(smoothstep(0f, 0.5f, grown), smoothstep(0f, 0.5f, grown), grown));
        system.trigger(TriggerBlock.DEATH, shards).input("count", splinters);
    }

    /** From whoever cast it. */
    private void path() {
        var path = graph.system().named("path").capacity(256).world();
        put(path.spawn(SpawnRateBlock.class), "rate", either(isLess(effectTime(), WAY), 130 / WAY, 0f));
        var gone = over(effectTime(), WAY);
        var line = graph.node(LerpNode.class).input("b", 0f);
        graph.expose(FROM, RenderTypeGraphTypes.VEC3, new Vector3f(8, 0, -5), line.model(), "a");
        put(line, "t", sum(gone, random(-0.04f, 0.04f)));
        var side = vec3(random(-0.35f, 0.35f), 0f, random(-0.35f, 0.35f));
        change(path.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(new Value(line, "out"), side));
        onGround(path, -0.02f);
        change(path.starter(), "direction", Composition.OVERWRITE, sum(new Vector3f(0, 1, 0), times(side, 2f)));
        mostly(path.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 0.16f, 0.6f);
        path.start(SetAttributeBlock.Scale.class).between(new Vector3f(0.4f, 0.4f, 0.7f), new Vector3f(0.6f, 0.6f, 1.2f));
        crystal(path, 0f, 2);
    }

    /** All around, the highest in the middle. */
    private void spikes() {
        var spikes = graph.system().named("spikes").capacity(384).world();
        spikes.spawn(SpawnBurstBlock.class).input("count", 290f);
        circle(spikes.start(PositionShapeBlock.class), 2.5f, 0.88f);
        // more of them in the middle than their share of the circle
        change(spikes.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, times(get("position"), random(0.3f, 1f)));
        var out = smoothstep(0.25f, 1.8f, length(get("position"))).called("How far out");
        change(spikes.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, times(lerp(3.9f, 0.5f, out), random(0.55f, 1.1f)));
        change(spikes.starter(), SetAttributeBlock.Scale.class, Composition.OVERWRITE, vec3(lerp(0.16f, 0.42f, out), lerp(0.16f, 0.42f, out), 1f));
        change(spikes.starter(), "direction", Composition.OVERWRITE, sum(sum(new Vector3f(0, 1, 0), times(get("position"), lerp(0.05f, 0.42f, out))), random(new Vector3f(-0.13f), new Vector3f(0.13f))));
        onGround(spikes, -0.05f);
        crystal(spikes, sum(WAY, sum(times(out, RISES), random(0f, 0.12f))), 5);
    }

    private void bodySpikes() {
        var spikes = graph.system().named("spikes of the body").capacity(192).world();
        spikes.spawn(SpawnBurstBlock.class).input("count", 120f);
        ofBody(spikes.start(PositionMeshBlock.class));
        change(spikes.starter(), "direction", Composition.OVERWRITE, sum(times(get("direction"), 0.8f), sum(new Vector3f(0, 0.7f, 0), random(new Vector3f(-0.25f), new Vector3f(0.25f)))));
        spikes.start(SetAttributeBlock.Size.class).onTheWay(0.25f, 0.8f);
        spikes.start(SetAttributeBlock.Scale.class).input("value", new Vector3f(0.38f, 0.38f, 1));
        crystal(spikes, random(WAY + 0.1f, WAY + 0.35f), 2);
    }

    /** Whoever it is, as they stood: texel by texel, white with frost before long. The frame stays theirs until the ice bursts. */
    private void body() {
        var whom = new EntityModelSource(EntityModelSource.Whose.Owner, 0, EntityType.IRON_GOLEM).setHides(true);
        var body = graph.system().named("body").capacity(16_384).world();
        var texels = graph.node(MeshInfoNode.class);
        graph.expose(BODY, VFXTypes.MESH, new MeshValue(whom), texels.model(), "mesh");
        put(body.spawn(SpawnBurstBlock.class), "count", new Value(texels, "texels"));
        ofBody(body.start(PositionMeshBlock.class)).option(PositionMeshBlock.PLACE, MeshSurfaceData.TEXEL).option(Sampling.OPTION, Sampling.SEQUENCE)
                .option(PositionMeshBlock.LIE, true).option(PositionMeshBlock.COLOR, true);
        put(body.start(SetAttributeBlock.Lifetime.class), "value", holds());
        var skin = body.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE);
        skin.block(ShadeBlock.class);
        put(change(skin, SetAttributeBlock.Color.class, Composition.BLEND, new HDRColor(0.55f, 0.78f, 0.95f, 1, 1)), "blend",
                times(smoothstep(0f, 0.35f, minus(effectTime(), random(WAY - 0.2f, WAY + 0.2f))), random(0.35f, 0.95f)));

        var crumbs = graph.system().named("crumbs").capacity(4096).world().inherit("position", "direction", "color");
        put(body.trigger(TriggerBlock.DEATH, crumbs), VFXBlock.ONLY_WHEN, chance(0.45f));
        crumbs.start(SetAttributeBlock.Size.class).onTheWay(0.05f, 0.15f);
        change(crumbs.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, sum(times(get("direction"), random(0.3f, 4f)), random(new Vector3f(-1, 0, -1), new Vector3f(1, 4, 1))));
        falls(crumbs, LIES * 0.4f, LIES * 0.9f);
        var pieces = mesh(crumbs, model("ice_shard"), lit(0.35f, 0.3f), BlendMode.Preset.OPAQUE).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        put(change(pieces, SetAttributeBlock.Color.class, Composition.BLEND, new HDRColor(0.6f, 0.76f, 0.88f, 1, 1)), "blend", random(0f, 0.7f));
        overLife(pieces, "size", 1, 0, 0.65f);
    }

    private VFXSystemBuilder.Node ofBody(VFXSystemBuilder.Node node) {
        graph.read(BODY, node.model(), "mesh");
        return node;
    }

    /** Smoke without anything dark in it. */
    private static KilaMaterial breath() {
        var material = new KilaMaterial();
        oneOfFour(material, "smoke_puff");
        material.worldLight = false;
        ramp(material, 0xFF9DB4C8, 0xFFFFFFFF);
        material.depth.setEnable(true);
        material.depth.distance = 0.8f;
        return material;
    }

    private static void oneOfFour(KilaMaterial material, String texture) {
        material.main.texture.texture = MaterialLibrary.texture(texture);
        material.main.flipbook = true;
        material.main.columns = material.main.rows = 2;
        material.main.frameSource = KilaMainTexture.FrameSource.DRIVER;
        material.main.randomStart = true;
    }

    private static void ramp(KilaMaterial material, int... colors) {
        material.ramp.setEnable(true);
        material.ramp.gradient.getRgbP().clear();
        material.ramp.gradient.getRgbP().addAll(new GradientColor(colors).getRgbP());
    }

    /** Down to the ground, where it stays. */
    private static void falls(VFXSystemBuilder system, float shortest, float longest) {
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(shortest, longest);
        system.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        system.update(GravityBlock.class);
        system.update(DragBlock.class).input("drag", 0.4f);
        system.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.THIN).input("bounce", 0.35f).input("friction", 0.3f);
        system.update(SpinBlock.class).input("min", 200f).input("max", 1100f);
        system.update(ComeToRestBlock.class);
    }

    /** The one it shuts in, as ice, a little larger. */
    private void ice() {
        var shell = new BrokenModelSource(new EntityModelSource(EntityModelSource.Whose.Owner, 0, EntityType.IRON_GOLEM).setLayers(false), 220).setUneven(0.7f)
                .setInside(BrokenModelSource.Inside.Whole_Texture, 1);
        var ice = graph.system().named("ice").capacity(512).world();
        ice.spawn(SpawnBurstBlock.class).input("count", 512f);
        ice.start(SetAttributeBlock.Lifetime.class).onTheWay(LIES * 0.7f, LIES);
        var piece = ice.start(PositionPieceBlock.class).input("size", new Vector3f(1.12f, 1.06f, 1.12f));
        graph.expose(ICE, VFXTypes.MESH, new MeshValue(shell), piece.model(), "mesh");
        put(own(ice.start(SetAttributeBlock.Any.class), DELAY), "value", sum(WAY - 0.1f, times(part(minus(get("position"), feet()), "g"), 0.12f)));

        ice.update(GravityBlock.class);
        ice.update(DragBlock.class).input("drag", 0.3f);
        ice.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.BOX).input("bounce", 0.3f).input("friction", 0.3f);
        ice.update(SpinBlock.class).input("min", 200f).input("max", 900f);
        ice.update(ComeToRestBlock.class);
        var away = sum(times(get("direction"), random(0.8f, 5.5f)), vec3(random(-1f, 1f), random(0.5f, 4f), random(-1f, 1f)));
        with(ice.update(HoldTogetherBlock.class).option(HoldTogetherBlock.STANDS, HoldTogetherBlock.NOTHING), "loosen", isLess(holds(), effectTime()), "velocity", away);

        var output = mesh(ice, shell, clear(), BlendMode.Preset.ALPHA).option(MeshOutputContext.MESH_BY, MeshOutputContext.PIECE);
        var white = either(isLess(holds(), effectTime()), 1f, 0.6f).called("Clear until it bursts");
        change(output, "alpha", Composition.MULTIPLY, times(white, smoothstep(0f, 0.3f, minus(effectTime(), get(DELAY, "Float")))));
        overLife(output, "size", 1, 0, 0.6f);
    }

    // ---- on the ground and in the air --------------------------------------------------------

    private void frost() {
        var frost = graph.system().named("frost").capacity(256).world();
        frost.spawn(SpawnBurstBlock.class).input("count", 90f);
        circle(frost.start(PositionShapeBlock.class), 3f, 1f);
        var trail = chance(0.3f).called("Along the way it came");
        var along = random(0f, 1f);
        var from = graph.node(MultiplyNode.class);
        graph.read(FROM, from.model(), "a");
        put(from, "b", along);
        change(frost.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, either(trail, sum(new Value(from, "out"), random(new Vector3f(-0.3f, 0, -0.3f), new Vector3f(0.3f, 0, 0.3f))), get("position")));
        put(own(frost.start(SetAttributeBlock.Any.class), DELAY), "value", either(trail, times(minus(1f, along), WAY), sum(WAY, times(length(get("position")), 0.16f))));
        change(frost.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, either(trail, random(0.8f, 1.7f), random(2f, 4.2f)));
        onGround(frost, 0);
        put(frost.start(SetAttributeBlock.Lifetime.class), "value", sum(holds(), random(LIES * 0.4f, LIES)));
        frost.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "angle").onTheWay(new Vector3f(), new Vector3f(0, 360, 0));
        frost.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.36f, 0.52f, 0.68f, 0.45f, 1), new HDRColor(0.62f, 0.79f, 0.95f, 0.9f, 1));
        var material = new KilaMaterial();
        oneOfFour(material, "frost");
        material.main.texture.wrap(KilaTexture.Wrap.CLAMP, KilaTexture.Wrap.CLAMP);
        material.worldLight = false;
        material.projection.setEnable(true);
        material.projection.orientation = KilaProjection.Orientation.PARTICLE;
        // under the ice: what is painted on the ground is painted over all that is drawn before it
        var output = mesh(frost, new ObjModelSource(Photon.id("models/cube.obj")), material, BlendMode.Preset.ALPHA).look(look -> look.setOrderInLayer(-1));
        change(output, SetAttributeBlock.Scale.class, Composition.OVERWRITE, vec3(1f, over(1.6f, get("size")), 1f).called("A box as high for all"));
        var grown = envelope(EnvelopeNode.AGE, get(DELAY, "Float"), 0.45f, 1000f, 1f);
        change(output, SetAttributeBlock.Size.class, Composition.MULTIPLY, lerp(0.35f, 1f, grown));
        change(output, "alpha", Composition.MULTIPLY, times(grown, minus(1f, smoothstep(0.7f, 1f, lived()))));
    }

    private void mist() {
        var mist = graph.system().named("mist").capacity(512).world();
        put(mist.spawn(SpawnRateBlock.class), "rate", times(envelope(EnvelopeNode.EFFECT_TIME, WAY, 0.1f, 1f, 0.5f), 90f));
        put(mist.spawn(SpawnRateBlock.class), "rate", either(isLess(effectTime(), holds()), 14f, 0f));
        circle(mist.start(PositionShapeBlock.class), 2.4f, 1f);
        onGround(mist, 0.25f);
        mist.start(SpeedBlock.class).input("min", 0.1f).input("max", 0.7f);
        mist.start(SetAttributeBlock.Lifetime.class).onTheWay(1.2f, 2.8f);
        puff(mist, 0.9f, 2.6f, 0.42f);
    }

    private void puff(VFXSystemBuilder mist, float smallest, float largest, float alpha) {
        mist.start(SetAttributeBlock.Size.class).onTheWay(smallest, largest);
        mist.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.5f, 0.64f, 0.78f, alpha * 0.55f, 1), new HDRColor(0.78f, 0.9f, 1, alpha * 0.9f, 1));
        mist.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "angle").onTheWay(new Vector3f(), new Vector3f(0, 0, 360));
        mist.update(DragBlock.class).input("drag", 1.8f);
        mist.update(TurbulenceBlock.class).input("strength", 0.6f).input("frequency", 0.7f);
        var output = mist.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(breath(), BlendMode.Preset.ALPHA);
        overLife(output, "size", 0.4f, 1).input("curve", new CurveValue(List.of(easeOut()), 0, 1));
        overLife(output, "alpha", 0, 1).input("curve", curve(0, 0, 0.12f, 1, 0.5f, 0.5f, 1, 0));
    }

    private void glints() {
        var glints = graph.system().named("glints").capacity(1024).world();
        put(glints.spawn(SpawnRateBlock.class), "rate", either(isLess(effectTime(), sum(holds(), 0.4f)), 120f, 0f));
        circle(glints.start(PositionShapeBlock.class), 2.2f, 1f);
        change(glints.starter(), SetAttributeBlock.Position.class, Composition.ADD, sum(feet(), vec3(0f, random(0f, 2.8f), 0f)));
        glints.start(SetAttributeBlock.Lifetime.class).onTheWay(0.4f, 1.6f);
        change(glints.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, random(new Vector3f(-0.3f, -0.1f, -0.3f), new Vector3f(0.3f, 0.5f, 0.3f)));
        shine(glints, 0.02f, 0.09f, 2.2f);
    }

    private void shine(VFXSystemBuilder system, float smallest, float largest, float bright) {
        mostly(system.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, smallest, largest);
        system.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.6f, 0.85f, 1, 1, bright));
        system.update(TurbulenceBlock.class).input("strength", 1f).input("frequency", 0.8f);
        var output = system.output(QuadOutputContext.class).material(MaterialLibrary.get("light:star"), BlendMode.Preset.ADDITIVE);
        overLife(output, "size", 0, 1).input("curve", curve(0, 0, 0.2f, 1, 0.45f, 0.35f, 0.7f, 0.9f, 1, 0));
    }

    // ---- when it bursts ----------------------------------------------------------------------

    /** The second blow, from where the first one came. All that bursts does so where it ends. */
    private void bolt() {
        burst = graph.system().named("bolt").capacity(1).world();
        put(burst.spawn(SpawnBurstBlock.class).input("count", 1f), "time", minus(holds(), FLIES));
        burst.start(SetAttributeBlock.Lifetime.class).input("value", FLIES);
        var begins = graph.node(AddNode.class);
        graph.read(FROM, begins.model(), "a");
        put(begins, "b", above(1.4f));
        change(burst.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, new Value(begins, "out"));
        var way = graph.node(LerpNode.class);
        graph.read(FROM, way.model(), "a");
        with(way, "b", 0f, "t", lived());
        var high = times(times(lived(), minus(1f, lived())), 3f);
        change(burst.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(sum(new Value(way, "out"), above(1.4f)), vec3(0f, high, 0f)));
        burst.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.6f, 0.85f, 1, 1, 3));
        burst.output(QuadOutputContext.class).material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ADDITIVE).block(SetAttributeBlock.Size.class).input("value", 1.6f);
        burst.output(LightOutputContext.class).input("range", 8f).input("intensity", 3f);

        var trail = graph.system().named("trail").capacity(256).world().inherit("position");
        burst.trigger(TriggerBlock.OVER_DISTANCE, trail).input("rate", 9f);
        trail.start(SpeedBlock.class).input("min", 0.1f).input("max", 0.8f);
        trail.start(SetAttributeBlock.Lifetime.class).onTheWay(0.4f, 1.1f);
        puff(trail, 0.4f, 1.1f, 0.5f);
        var sparks = graph.system().named("sparks").capacity(512).world().inherit("position");
        burst.trigger(TriggerBlock.OVER_DISTANCE, sparks).input("rate", 30f);
        sparks.start(SetAttributeBlock.Lifetime.class).onTheWay(0.3f, 0.9f);
        change(sparks.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, random(new Vector3f(-1.2f), new Vector3f(1.2f)));
        shine(sparks, 0.05f, 0.22f, 2.5f);
    }

    private void burst() {
        var flash = atBurst("flash", 8, 1);
        change(flash.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, above(1.2f));
        flash.start(SetAttributeBlock.Lifetime.class).input("value", 0.35f);
        flash.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.6f, 0.85f, 1, 1, 1.4f));
        for (var name : new String[]{"light:burst", "light:glow", "light:star"}) {
            var output = flash.output(QuadOutputContext.class).called(name.substring(6)).material(MaterialLibrary.get(name), BlendMode.Preset.ADDITIVE);
            change(output, SetAttributeBlock.Size.class, Composition.OVERWRITE, name.endsWith("glow") ? 6f : name.endsWith("star") ? 9f : 5f);
            overLife(output, "size", 0, 1).input("curve", curve(0, 0.6f, 0.15f, 1, 1, 0));
        }
        flash.output(LightOutputContext.class).input("range", 14f).input("intensity", 6f).block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "color")
                .input("gradient", gradient(0xFFFFFFFF, 0xFF5090C0, 0xFF000000));

        var ring = atBurst("ring", 4, 1);
        change(ring.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, above(0.06f));
        ring.start(SetAttributeBlock.Lifetime.class).input("value", 0.5f);
        ring.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.5f, 0.8f, 1, 1, 1.4f));
        ring.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.GROUND);
        var ringOutput = ring.output(QuadOutputContext.class).material(MaterialLibrary.get("ground:shockwave"), BlendMode.Preset.ADDITIVE);
        change(ringOutput, SetAttributeBlock.Size.class, Composition.OVERWRITE, 11f);
        overLife(ringOutput, "size", 0.1f, 1).input("curve", new CurveValue(List.of(easeOut()), 0, 1));
        overLife(ringOutput, "alpha", 1, 0);

        var cloud = atBurst("cloud", 128, 90);
        put(cloud.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.SPHERE.id()).input("radius", 1.2f), "center", above(1));
        cloud.start(SpeedBlock.class).input("min", 1.5f).input("max", 9f);
        cloud.start(SetAttributeBlock.Lifetime.class).onTheWay(0.7f, 2.6f);
        puff(cloud, 1.4f, 4.2f, 0.6f);
    }

    private VFXSystemBuilder atBurst(String name, int capacity, int count) {
        var system = graph.system().named(name).capacity(capacity).world();
        burst.trigger(TriggerBlock.DEATH, system).input("count", count);
        return system;
    }

    /** What the crystals break to. */
    private void splinters() {
        shards.inherit("position").inheritAs("direction", "direction").inheritAs("size", "size");
        var along = times(get("direction"), times(get("size"), random(0f, 0.9f)));
        change(shards.starter(), SetAttributeBlock.Position.class, Composition.ADD, along);
        var out = times(minus(get("position"), feet()), vec3(1f, 0.3f, 1f));
        change(shards.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, sum(times(out, random(0.8f, 6f)), random(new Vector3f(-2, 0.5f, -2), new Vector3f(2, 6, 2))));
        change(shards.starter(), SetAttributeBlock.Size.class, Composition.OVERWRITE, least(times(get("size"), random(0.07f, 0.27f)), 0.36f));
        shards.start(SetAttributeBlock.Scale.class).between(new Vector3f(0.6f), new Vector3f(1.3f));
        falls(shards, LIES * 0.5f, LIES);
        var pieces = mesh(shards, model("ice_shard"), ice(1), BlendMode.Preset.OPAQUE);
        overLife(pieces, "size", 1, 0, 0.65f);
        change(pieces, SetAttributeBlock.Color.class, Composition.MULTIPLY, lerp(1f, random(0.18f, 0.6f), smoothstep(0.1f, 0.8f, get("age"))));
    }

    /** The longest of them fly on, away from where the blow came, and leave thorns in the air. */
    private void darts() {
        var darts = atBurst("darts", 64, 26);
        var away = graph.node(NormalizeNode.class);
        graph.read(FROM, away.model(), "v");
        var way = sum(times(new Value(away, "out"), random(-1.3f, -0.4f)), random(new Vector3f(-0.65f, 0.12f, -0.65f), new Vector3f(0.65f, 1.1f, 0.65f)));
        change(darts.starter(), "direction", Composition.OVERWRITE, value(NormalizeNode.class, "out", "v", way));
        change(darts.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(above(1), times(get("direction"), random(0.2f, 1.2f))));
        change(darts.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, times(get("direction"), random(11f, 21f)));
        darts.start(SetAttributeBlock.Lifetime.class).onTheWay(0.7f, 1.3f);
        darts.start(SetAttributeBlock.Size.class).onTheWay(0.5f, 1f);
        darts.start(SetAttributeBlock.Scale.class).input("value", new Vector3f(0.3f, 0.3f, 1));
        darts.update(GravityBlock.class).input("force", new Vector3f(0, -4, 0));
        darts.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.THIN).input("lifetimeLoss", 1f);
        put(darts.update(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", get("velocity"));
        overLife(mesh(darts, model("ice_spike"), ice(1), BlendMode.Preset.OPAQUE), "size", 1, 0, 0.8f);

        var thorns = graph.system().named("thorns").capacity(4096).world().inherit("position", "size").inheritAs("direction", "velocity");
        darts.trigger(TriggerBlock.OVER_DISTANCE, thorns).input("rate", 7f);
        change(thorns.starter(), "direction", Composition.OVERWRITE, sum(value(NormalizeNode.class, "out", "v", get("direction")), random(new Vector3f(-0.5f), new Vector3f(0.5f))));
        change(thorns.starter(), SetAttributeBlock.Size.class, Composition.MULTIPLY, random(0.2f, 0.55f));
        thorns.start(SetAttributeBlock.Scale.class).input("value", new Vector3f(0.35f, 0.4f, 2.8f));
        thorns.start(SetAttributeBlock.Lifetime.class).onTheWay(0.35f, 1.1f);
        with(thorns.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES), "forward", get("direction"), "up", random(new Vector3f(-1), new Vector3f(1)));
        thorns.update(GravityBlock.class).input("force", new Vector3f(0, -1.5f, 0));
        overLife(mesh(thorns, model("ice_shard"), ice(1), BlendMode.Preset.OPAQUE), "size", 1, 0, 0.3f);
    }

    private void lights() {
        var light = graph.system().named("light").capacity(1);
        light.spawn(SpawnBurstBlock.class).input("count", 1f);
        put(light.start(SetAttributeBlock.Lifetime.class), "value", holds());
        put(light.start(SetAttributeBlock.Position.class), "value", above(1.6f));
        light.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.45f, 0.75f, 1, 1, 1));
        put(light.output(LightOutputContext.class).input("range", 9f), "intensity", times(smoothstep(WAY, WAY + 0.4f, get("age")), 1.3f));
    }
}
