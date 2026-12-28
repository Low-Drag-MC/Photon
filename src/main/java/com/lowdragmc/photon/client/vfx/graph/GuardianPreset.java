package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.GradientValue;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode.ExpressionSpec;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode.PortSpec;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.SubtractNode;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.AbstractForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBodiesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.ForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CameraNode;
import com.lowdragmc.photon.client.vfx.graph.operator.CurlNoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshPointNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NearestEntityNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NoiseNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;

/**
 * A storm of dust that becomes a figure, grain by grain and from the feet up. Every grain knows its place on it: who
 * walks into it pushes them away, and they come back. Lightning leaps from it, to who is near if there is anyone. In the
 * end it falls to the ground, and the storm picks it up again.
 */
final class GuardianPreset {
    private static final int GRAINS = 200_000;
    /** Where the ground is for an effect in the middle of a block. */
    private static final float GROUND = -0.5f;
    private static final int BOLT_POINTS = 24;

    private final VFXGraph graph;
    private final VFXSystemBuilder.Node clock;

    private GuardianPreset(VFXGraph graph) {
        this.graph = graph;
        clock = graph.node(EffectTimeNode.class);
    }

    static void build(VFXGraph graph) {
        var preset = new GuardianPreset(graph);
        var hours = preset.expression("time:FLOAT", "bolts:FLOAT flames:FLOAT", """
                float t = mod(time, 20.0);
                bolts = t > 7.8 && t < 15.0 ? %d.0 : 0.0;
                flames = t > 6.8 && t < 15.4 ? 5200.0 : 0.0;""".formatted(BOLT_POINTS * 3)).called("When what burns");
        preset.wire(preset.clock, "time", hours, "time");
        preset.dust();
        preset.flames(hours);
        preset.lightning(hours);
        preset.wave();
        preset.smoke();
    }

    private void dust() {
        var home = graph.node(MeshPointNode.class).input("center", new Vector3f(0, GROUND, 0));
        graph.expose("figure", VFXTypes.MESH, new MeshValue(new ObjModelSource(Photon.id("models/guardian.obj"))), home.model(), "mesh");
        var position = attribute("position");
        var luck = graph.node(RandomNode.class).option("type", "Vec3");

        var phase = expression("time:FLOAT home:VEC3 luck:VEC3", "hold:FLOAT storm:FLOAT gusts:FLOAT gravity:VEC3", """
                float t = mod(time, 20.0);
                float height = clamp((home.y + 0.5) / 5.6, 0.0, 1.0);
                float built = smoothstep(0.0, 1.0, (t - 2.4 - height * 3.4 - luck.z * 0.9) / 1.1);
                float fallen = smoothstep(0.0, 1.0, (t - 15.2 - (1.0 - height) * 1.5 - luck.z * 0.5) / 0.4);
                float again = smoothstep(18.4, 19.4, t);
                hold = built * (1.0 - fallen);
                storm = 1.0 - built + again;
                float loose = fallen * (1.0 - again);
                gusts = 9.0 * storm + 7.0 * loose * (1.0 - smoothstep(16.8, 17.6, t));
                gravity = vec3(home.x * 2.0, -15.0, home.z * 2.0 + 1.0) * loose;""").called("Stage");
        wire(clock, "time", phase, "time");
        wire(home, "position", phase, "home");
        wire(luck, "value", phase, "luck");

        var dust = graph.system().named("dust").capacity(GRAINS);
        dust.spawn(SpawnBurstBlock.class).input("count", (float) GRAINS);
        dust.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 5f)
                .input("center", new Vector3f(0, GROUND + 0.05f, 0));
        dust.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        dust.start(SetAttributeBlock.Size.class).onTheWay(0.055f, 0.085f);

        var funnel = expression("position:VEC3 luck:VEC3", "wind:VEC3", """
                float height = 6.5 * pow(luck.x, 1.3);
                float radius = 0.35 + 0.1 * height + 0.055 * height * height + luck.y * luck.y * luck.y * 1.8;
                float away = max(length(position.xz), 1e-3);
                vec2 out2 = position.xz / away;
                float spin = 12.0 / (1.0 + 0.3 * radius);
                wind = vec3(-out2.y * spin, (height - 0.4 - position.y) * 1.6, out2.x * spin);
                wind.xz += out2 * (radius - away) * 3.5;""").called("Funnel");
        wire(position, "value", funnel, "position");
        wire(luck, "value", funnel, "luck");
        var whirl = dust.update(ForceBlock.class).called("Whirl").option(AbstractForceBlock.FLOW, AbstractForceBlock.WIND);
        wire(funnel, "wind", whirl, "force");
        wire(times(phase, "storm", 3.5f), "out", whirl, "drag");
        var gusts = dust.update(TurbulenceBlock.class).called("Gusts").input("frequency", 0.55f).input("octaves", 2);
        wire(times(phase, "gusts", 1f), "out", gusts, "strength");

        var homeward = graph.node(SubtractNode.class);
        wire(home, "position", homeward, "a");
        wire(position, "value", homeward, "b");
        var pull = dust.update(ForceBlock.class).called("Homeward").option(AbstractForceBlock.FLOW, AbstractForceBlock.WIND);
        wire(times(homeward, "out", 6f), "out", pull, "force");
        wire(times(phase, "hold", 13f), "out", pull, "drag");

        var visitor = graph.node(NearestEntityNode.class).option(EntityOptions.WHO, EntityOptions.LIVING);
        var shove = expression("found:BOOL center:VEC3 body:VEC3 going:VEC3 near:FLOAT position:VEC3", "push:VEC3", """
                float close = found ? clamp(1.0 - near / 0.9, 0.0, 1.0) : 0.0;
                vec3 away = position - center;
                away.y *= 0.5;
                push = (away / max(length(away), 1e-3) * 90.0 + going * 30.0) * close * close;""").called("Out of the way");
        wire(visitor, "found", shove, "found");
        wire(visitor, "center", shove, "center");
        wire(visitor, "size", shove, "body");
        wire(visitor, "velocity", shove, "going");
        wire(visitor, "distance", shove, "near");
        wire(position, "value", shove, "position");
        wire(shove, "push", dust.update(ForceBlock.class).called("Pushed by who walks in"), "force");

        wire(phase, "gravity", dust.update(GravityBlock.class).called("Collapse"), "force");
        dust.update(CollideBodiesBlock.Entities.class).option(EntityOptions.WHO, EntityOptions.LIVING)
                .input("bounce", 0.2f).input("friction", 0.1f);
        dust.update(CollideBlocksBlock.class).input("bounce", 0.3f).input("friction", 0.35f);

        var drift = expression("home:VEC3 time:FLOAT", "at:VEC3", "at = home + vec3(0.0, -0.14 * time, 0.0);").called("Drifting up");
        wire(home, "position", drift, "home");
        wire(clock, "time", drift, "time");
        var cracks = graph.node(NoiseNode.class).input("frequency", 1.1f).input("octaves", 2);
        wire(drift, "at", cracks, "position");
        var grains = dust.output(QuadOutputContext.class).option(OutputContext.CULL, true)
                .look(setting -> setting.setLayer(RendererSetting.Layer.Opaque))
                .material(disc(), BlendMode.Preset.OPAQUE);
        var look = grains.block(CustomBlock.class).called("Stone, storm or embers").option(CustomBlock.SPEC, spec(
                "home:VEC3 normal:VEC3 eye:VEC3 at:VEC3 going:VEC3 crack:FLOAT time:FLOAT hold:FLOAT luck:VEC3", "color:VEC4 size:FLOAT", """
                vec3 view = normalize(eye - at);
                float lit = 0.22 + 0.78 * max(dot(normal, normalize(vec3(0.5, 0.8, 0.6))), 0.0);
                float edge = pow(1.0 - abs(dot(normal, view)), 3.0);
                float vein = 1.0 - smoothstep(0.0, 0.045, abs(crack));
                float beat = 0.65 + 0.35 * sin(time * 2.4 - home.y * 1.8);
                vec3 stone = mix(vec3(0.24, 0.27, 0.35), vec3(0.44, 0.49, 0.62), luck.y) * lit;
                vec3 solid = stone + vec3(0.10, 0.34, 0.55) * edge + vec3(0.12, 1.5, 2.4) * vein * beat;

                float speed = clamp(length(going) / 11.0, 0.0, 1.0);
                vec3 free = mix(vec3(0.12, 0.17, 0.27), vec3(0.2, 0.9, 1.7), speed * speed) * (0.5 + luck.y);
                float astray = clamp(length(at - home) * 3.0 - 0.1, 0.0, 1.0) * hold;
                vec3 torn = mix(vec3(1.6, 0.45, 0.08), vec3(3.0, 1.7, 0.6), speed);
                float settled = hold * (1.0 - clamp(length(at - home) * 2.0, 0.0, 1.0));
                size *= mix(0.85, 1.75, settled);
                color = vec4(mix(mix(free, torn, astray), solid, settled), 1.0);"""));
        wire(home, "position", look, "home");
        wire(home, "normal", look, "normal");
        wire(graph.node(CameraNode.class), "position", look, "eye");
        wire(position, "value", look, "at");
        wire(attribute("velocity"), "value", look, "going");
        wire(cracks, "value", look, "crack");
        wire(clock, "time", look, "time");
        wire(phase, "hold", look, "hold");
        wire(luck, "value", look, "luck");
    }

    /** Licks off the eyes, the heart and the blade while it stands. */
    private void flames(VFXSystemBuilder.Node hours) {
        var flames = graph.system().named("flames").capacity(8192);
        wire(hours, "flames", flames.spawn(SpawnRateBlock.class), "rate");
        var place = flames.start(PositionMeshBlock.class).input("center", new Vector3f(0, GROUND, 0)).input("lift", 0.01f);
        graph.expose("glow", VFXTypes.MESH, new MeshValue(new ObjModelSource(Photon.id("models/guardian_glow.obj"))), place.model(), "mesh");
        flames.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.08f, 0.05f, -0.08f), new Vector3f(0.08f, 0.6f, 0.08f));
        flames.start(SetAttributeBlock.Lifetime.class).onTheWay(0.25f, 0.8f);
        flames.start(SetAttributeBlock.Size.class).onTheWay(0.02f, 0.055f);
        flames.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 0.55f, 2f));
        flames.update(TurbulenceBlock.class).input("strength", 2.5f).input("frequency", 1.6f);
        fade(flames.output(QuadOutputContext.class).material(glow(), BlendMode.Preset.ADDITIVE),
                0xFFD8FFFF, 0xFF50E0FF, 0xC01878FF, 0x000830C0);
        flames.output(LightOutputContext.class).option(LightOutputContext.MOST, 4).input("range", 8f).input("intensity", 1.6f)
                .block(SetAttributeBlock.Color.class).input("value", new HDRColor(0.25f, 0.75f, 1, 1, 1));
    }

    /** Bolts of 24 points each: from a grain of the dust to who is near, or to the ground. */
    private void lightning(VFXSystemBuilder.Node hours) {
        var bolts = graph.system().named("bolts").capacity(2048);
        wire(hours, "bolts", bolts.spawn(SpawnPeriodicBlock.class).input("period", 0.12f), "count");

        var share = expression("id:INT", "bolt:INT along:FLOAT seed:VEC3 grain:INT grit:VEC3 life:FLOAT", """
                bolt = id / %1$d;
                along = float(id %% %1$d) / %2$d.0;
                seed = fract(sin(vec3(bolt %% 4093) * vec3(12.9898, 78.233, 37.719) + vec3(1.0, 2.0, 3.0)) * 43758.5453);
                grain = int(seed.x * %3$d.0);
                grit = seed * 60.0 + vec3(along * 2.6, 0.0, 0.0);
                life = 0.09 + 0.12 * seed.y;""".formatted(BOLT_POINTS, BOLT_POINTS - 1, GRAINS)).called("Which bolt");
        wire(attribute("particleId"), "value", share, "id");
        var from = graph.node(OtherParticleNode.class).option(OtherParticleNode.SYSTEM, "dust").option(AttributeOption.ATTRIBUTE, "position");
        wire(share, "grain", from, "index");
        var visitor = graph.node(NearestEntityNode.class).option(EntityOptions.WHO, EntityOptions.LIVING);
        wire(from, "value", visitor, "position");
        var jags = graph.node(CurlNoiseNode.class).input("octaves", 3).input("roughness", 0.6f);
        wire(share, "grit", jags, "position");

        var bolt = expression("from:VEC3 found:BOOL center:VEC3 body:VEC3 near:FLOAT along:FLOAT seed:VEC3 jags:VEC3", "at:VEC3", """
                vec2 ground = from.xz * (1.3 + seed.y) + (seed.yz - 0.5) * 2.5;
                vec3 to = found && near < 4.5 ? center + (seed.zxy - 0.5) * body : vec3(ground.x, -0.48, ground.y);
                float bend = sin(along * 3.14159) * (0.05 + 0.022 * length(to - from));
                at = mix(from, to, along) + jags * bend;""").called("Along the bolt");
        wire(from, "value", bolt, "from");
        wire(visitor, "found", bolt, "found");
        wire(visitor, "center", bolt, "center");
        wire(visitor, "size", bolt, "body");
        wire(visitor, "distance", bolt, "near");
        wire(share, "along", bolt, "along");
        wire(share, "seed", bolt, "seed");
        wire(jags, "value", bolt, "jags");

        wire(bolt, "at", bolts.start(SetAttributeBlock.Position.class), "value");
        wire(share, "bolt", bolts.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "stripIndex"), "value");
        wire(share, "along", bolts.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "stripPosition"), "value");
        wire(share, "life", bolts.start(SetAttributeBlock.Lifetime.class), "value");
        bolts.start(SetAttributeBlock.Size.class).input("value", 0.11f);
        bolts.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.45f, 0.85f, 1, 1, 5f));
        var bands = bolts.output(RibbonOutputContext.class).option(RibbonOutputContext.CONNECT, RibbonOutputContext.BY_POSITION)
                .material(texture("laser"), BlendMode.Preset.ADDITIVE);
        overLife(bands, "alpha");
    }

    /** Runs out over the ground once it is whole. */
    private void wave() {
        var wave = graph.system().named("wave").capacity(16384);
        wave.spawn(SpawnPeriodicBlock.class).input("count", 15000f).input("period", 20f).input("first", 7.4f);
        wave.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 1f)
                .input("center", new Vector3f(0, GROUND + 0.06f, 0));
        var outward = expression("position:VEC3 luck:VEC3", "velocity:VEC3", """
                vec2 away = position.xz / max(length(position.xz), 1e-3);
                velocity = vec3(away * (7.0 + 2.5 * luck.x * luck.x), 0.1 + luck.y * luck.y * 1.8).xzy;""").called("Outward");
        wire(attribute("position"), "value", outward, "position");
        wire(graph.node(RandomNode.class).option("type", "Vec3"), "value", outward, "luck");
        wire(outward, "velocity", wave.start(SetAttributeBlock.Velocity.class), "value");
        wave.start(SetAttributeBlock.Lifetime.class).onTheWay(0.7f, 1.8f);
        wave.start(SetAttributeBlock.Size.class).onTheWay(0.02f, 0.05f);
        wave.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 2.5f));
        wave.update(DragBlock.class).input("drag", 1.1f);
        wave.update(TurbulenceBlock.class).input("strength", 3f).input("frequency", 0.7f);
        wave.update(CollideBlocksBlock.class).input("bounce", 0.3f).input("friction", 0f);
        fade(wave.output(QuadOutputContext.class).option(OutputContext.CULL, true).material(glow(), BlendMode.Preset.ADDITIVE),
                0xFFE8FFFF, 0xFF58D8FF, 0xC02060FF, 0x00081890);
    }

    /** Is beaten out from under it when it comes down. */
    private void smoke() {
        var smoke = graph.system().named("smoke").capacity(512);
        smoke.spawn(SpawnPeriodicBlock.class).input("count", 170f).input("period", 20f).input("first", 16.3f);
        smoke.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 1.6f)
                .input("center", new Vector3f(0, GROUND + 0.25f, 0));
        smoke.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-3.5f, 0.1f, -3.5f), new Vector3f(3.5f, 0.9f, 3.5f));
        smoke.start(SetAttributeBlock.Lifetime.class).onTheWay(1.2f, 2.6f);
        smoke.start(SetAttributeBlock.Size.class).onTheWay(0.8f, 1.5f);
        smoke.start(SetAttributeBlock.Angle.class).between(new Vector3f(), new Vector3f(0, 0, 360));
        smoke.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "texIndex").onTheWay(0f, 3.99f);
        smoke.update(DragBlock.class).input("drag", 1.8f);
        var clouds = smoke.output(QuadOutputContext.class).option(QuadOutputContext.COLUMNS, 2).option(QuadOutputContext.ROWS, 2)
                .material(texture("smoke"), BlendMode.Preset.ALPHA);
        clouds.block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "size").input("from", 0.7f).input("to", 2.2f);
        fade(clouds, 0x0038465C, 0x4038465C, 0x20303C50, 0x00283448);
    }

    // ---- putting it together -----------------------------------------------------------------

    private void wire(VFXSystemBuilder.Node from, String output, VFXSystemBuilder.Node to, String input) {
        graph.connect(from.model(), output, to.model(), input);
    }

    private VFXSystemBuilder.Node attribute(String name) {
        return graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, name);
    }

    private VFXSystemBuilder.Node times(VFXSystemBuilder.Node from, String output, float factor) {
        var product = graph.node(MultiplyNode.class);
        wire(from, output, product, "a");
        return product.input("b", factor);
    }

    /** @param inputs as {@code name:TYPE}, with spaces between them; {@code outputs} likewise */
    private VFXSystemBuilder.Node expression(String inputs, String outputs, String body) {
        return graph.node(ExpressionNode.class).option(ExpressionNode.OPTION, spec(inputs, outputs, body));
    }

    private static String spec(String inputs, String outputs, String body) {
        return ExpressionNode.toJson(new ExpressionSpec(ports(inputs), ports(outputs), body));
    }

    private static List<PortSpec> ports(String list) {
        var ports = new ArrayList<PortSpec>();
        for (var port : list.split(" ")) ports.add(new PortSpec(port.substring(0, port.indexOf(':')), port.substring(port.indexOf(':') + 1)));
        return ports;
    }

    private static IMaterial glow() {
        return new CustomShaderMaterial(Photon.id("circle"));
    }

    private static IMaterial texture(String name) {
        return new TextureMaterial(Photon.id("textures/particle/" + name + ".png"));
    }

    private static IMaterial disc() {
        var disc = new TextureMaterial(Photon.id("textures/particle/circle.png"));
        disc.setDiscardThreshold(0.3f);
        return disc;
    }

    private static void fade(VFXSystemBuilder.Context output, int... argb) {
        output.block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "color")
                .input("gradient", new GradientValue(new GradientColor(argb), RenderTypeGraphTypes.BlendMode.BLEND));
    }

    private static void overLife(VFXSystemBuilder.Context output, String attribute) {
        output.block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, attribute).input("from", 1f).input("to", 0f);
    }
}
