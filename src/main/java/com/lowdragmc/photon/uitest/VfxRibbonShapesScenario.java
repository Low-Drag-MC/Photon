package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.particle.renderer.RibbonSection;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Ribbons that are tubes, crossed planes, or planes that face something other than the camera. */
@LDLRegisterClient(name = "vfx_ribbon_shapes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxRibbonShapesScenario implements UIScenario {
    private static final int COUNT = 60;
    private static final float WIDTH = 0.3f;

    /** Upright, so that it passes both the way the camera looks and the way up. */
    private static final String LOOP = "float a = 6.2831853 * float(id) / 59.0;\nat = vec3(sin(a), 1.0 - cos(a), 0.0);";
    private static final String HELIX = "float a = 0.35 * float(id);\nat = vec3(cos(a) * 0.6, float(id) * 0.035, sin(a) * 0.6);";
    private static final String SPIRAL = "float a = 0.4 * float(id);\nat = vec3(cos(a), 0.0, sin(a)) * float(id) / 60.0;";
    private static final String LINE = "at = vec3(float(id) / 30.0 - 1.0, 1.0, 0.0);";

    /** One end of a segment. */
    private record End(Vector3f at, float half, Vector3f side, Vector3f up, float reachSide, float reachUp, float u) {
        Vector3f on(double angle) {
            return new Vector3f(at).add(new Vector3f(side).mul((float) Math.cos(angle) * half))
                    .add(new Vector3f(up).mul((float) Math.sin(angle) * half));
        }
    }

    private record Segment(End from, End to) {
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> {
            LightTestConfig.selectShaderPack(null);
            ctx.requirePlayer().setXRot(12);
            VfxTest.glError();
        }).frames(10);
        shown(s, "tube", LOOP, (band, way) -> band.option(RibbonOutputContext.SECTION, RibbonOutputContext.TUBE).option(RibbonOutputContext.SIDES, 6),
                (ctx, segments) -> {
                    closes(ctx, segments, new RibbonSection(true, 6));
                    ctx.check("sides are never cut", segments.stream().allMatch(each -> each.from.reachSide == 1 && each.to.reachUp == 1));
                });
        shown(s, "crossed", HELIX, (band, way) -> band.option(RibbonOutputContext.SECTION, RibbonOutputContext.CROSSED).option(RibbonOutputContext.PLANES, 3),
                (ctx, segments) -> closes(ctx, segments, new RibbonSection(false, 3)));
        shown(s, "loop of planes", LOOP, (band, way) -> band.option(RibbonOutputContext.FACING, RibbonOutputContext.AXIS),
                (ctx, segments) -> closes(ctx, segments, new RibbonSection(false, 1)));
        shown(s, "flat on the ground", SPIRAL, (band, way) -> band.option(RibbonOutputContext.FACING, RibbonOutputContext.AXIS),
                (ctx, segments) -> {
                    closes(ctx, segments, new RibbonSection(false, 1));
                    ctx.check("all face up", segments.stream().allMatch(each -> each.from.up.y > 0.999f && each.to.up.y > 0.999f));
                    // the innermost turns are tighter than the band is wide
                    ctx.check("closes up inside of tight turns", segments.stream().limit(6).anyMatch(each -> Math.min(each.to.reachSide, each.to.reachUp) < 0.95f));
                    ctx.check("not outside of them", segments.stream().skip(COUNT - 10).allMatch(each -> each.from.reachSide == 1 && each.from.reachUp == 1));
                });
        shown(s, "as the particles face", LINE, (band, way) -> band.option(RibbonOutputContext.FACING, RibbonOutputContext.PARTICLE),
                (ctx, segments) -> ctx.check("they face along z", segments.stream().allMatch(each -> each.from.up.z > 0.999f && each.to.up.z > 0.999f)));
        shown(s, "twisted", LINE, (band, way) -> {
                    band.option(RibbonOutputContext.FACING, RibbonOutputContext.AXIS);
                    VFXGraph.of(way.model()).connect(way.model(), "twist", band.model(), "twist");
                },
                (ctx, segments) -> {
                    int wrong = 0;
                    for (int i = 0; i < segments.size(); i++) {
                        var up = segments.get(i).from.up;
                        double angle = Math.toRadians(10 * i);
                        if (Math.abs(up.y - Math.cos(angle)) > 1e-3 || Math.abs(Math.abs(up.z) - Math.abs(Math.sin(angle))) > 1e-3) wrong++;
                    }
                    ctx.check("ten degrees on at each point", wrong == 0, 0, wrong);
                    closes(ctx, segments, new RibbonSection(false, 1));
                });
        shown(s, "with least twist in a loop", LOOP, (band, way) -> band.option(RibbonOutputContext.FACING, RibbonOutputContext.LEAST_TWIST),
                (ctx, segments) -> {
                    closes(ctx, segments, new RibbonSection(false, 1));
                    ctx.check("up at first, down at the top", segments.getFirst().from.up.y > 0.99f && segments.get(COUNT / 2).from.up.y < -0.99f);
                    ctx.check("never out of the plane of the loop", segments.stream().allMatch(each -> Math.abs(each.from.up.z) < 1e-3f));
                });
        shown(s, "with least twist around a tube", HELIX, (band, way) -> band.option(RibbonOutputContext.SECTION, RibbonOutputContext.TUBE)
                        .option(RibbonOutputContext.SIDES, 6).option(RibbonOutputContext.FACING, RibbonOutputContext.LEAST_TWIST),
                (ctx, segments) -> {
                    closes(ctx, segments, new RibbonSection(true, 6));
                    // seen along the way, one end lies like the other
                    double most = segments.stream().mapToDouble(each -> {
                        var along = new Vector3f(each.to.at).sub(each.from.at).normalize();
                        var a = new Vector3f(each.from.up).sub(new Vector3f(along).mul(each.from.up.dot(along))).normalize();
                        var b = new Vector3f(each.to.up).sub(new Vector3f(along).mul(each.to.up.dot(along))).normalize();
                        return Math.toDegrees(a.angle(b));
                    }).max().orElse(180);
                    ctx.check("hardly turned between two points", most < 0.5, "below 0.5 degrees", most);
                });
        rims(s, "lit from the side", null);
        IrisPackSceneScenario.packs(s).stream().limit(1).forEach(pack -> rims(s, "in a pack", pack));
        s.step("a band to the camera is none of these", ctx -> {
                    var band = new VfxGraphs(new VFXGraph(false), RibbonOutputContext.class).output;
                    ctx.check("no section", ((RibbonOutputContext) VFXGraph.nodeOf(band)).section() == null);
                })
                .step("no error", ctx -> ctx.check("in OpenGL", VfxTest.glError() == 0))
                .teardown("clean up", ctx -> {
                    VfxTest.clean();
                    LightTestConfig.restore();
                });
    }

    /** A material that goes by how the surface is turned: dark in the middle of a tube, bright at both sides. */
    private static void rims(ScenarioBuilder s, String name, @Nullable String pack) {
        s.step("choose " + pack, ctx -> LightTestConfig.selectShaderPack(pack)).ticks(pack == null ? 1 : 40)
                .step("play " + name, ctx -> {
                    for (var section : List.of(RibbonOutputContext.TUBE, RibbonOutputContext.CROSSED)) {
                        boolean tube = section.equals(RibbonOutputContext.TUBE);
                        VfxTest.play(ctx, ahead(ctx, tube ? -1.2 : -2.4), VfxTest.emitter(VfxTest.graph(name + section, graph -> rope(graph, LINE, (band, way) -> {
                            var rim = new KilaMaterial();
                            rim.worldLight = false;
                            rim.main.texture.texture = KilaTextures.WHITE;
                            rim.color = new HDRColor(0.05f, 0.05f, 0.1f, 1, 1);
                            rim.fresnel.setEnable(true);
                            rim.fresnel.color = new HDRColor(0.4f, 0.8f, 1, 1, 1);
                            band.option(RibbonOutputContext.SECTION, section).material(rim, BlendMode.Preset.OPAQUE);
                        }))));
                    }
                })
                .ticks(10).screenshot(name)
                .step("no error: " + name, ctx -> {
                    ctx.check("in OpenGL", VfxTest.glError() == 0);
                    VfxTest.stop();
                });
    }

    private static BlockPos ahead(TestContext ctx, double up) {
        var player = ctx.requirePlayer();
        return BlockPos.containing(player.getEyePosition().add(new Vec3(player.getLookAngle().x, 0, player.getLookAngle().z).normalize().scale(3.4)).add(0, up, 0));
    }

    private interface Shape {
        void at(VFXSystemBuilder.Context band, VFXSystemBuilder.Node way);
    }

    private interface Look {
        void at(TestContext ctx, List<Segment> segments);
    }

    private static void shown(ScenarioBuilder s, String name, String path, Shape shape, Look look) {
        s.step("play " + name, ctx -> {
                    ctx.put("effect", VfxTest.play(ctx, ahead(ctx, -1.6), VfxTest.emitter(VfxTest.graph(name, graph -> rope(graph, path, shape)))));
                })
                .timeoutMs(10_000)
                .waitUntil("it is there", ctx -> VfxTest.playing(ctx.get("effect")).instance() != null && VfxTest.playing(ctx.get("effect")).instance().alive() == COUNT)
                .frames(6)
                .screenshot(name)
                .step(name, ctx -> {
                    var segments = segments(ctx);
                    equalCount(ctx, segments);
                    look.at(ctx, segments);
                    VfxTest.stop();
                });
    }

    private static void equalCount(TestContext ctx, List<Segment> segments) {
        ctx.check("a segment between any two", segments.size() == COUNT - 1, COUNT - 1, segments.size());
        ctx.check("from one end to the other", segments.getFirst().from.u == 0 && segments.getLast().to.u == 1);
    }

    private static void rope(VFXGraph graph, String path, Shape shape) {
        var points = graph.system().capacity(COUNT + 4);
        points.spawn(SpawnBurstBlock.class).input("count", (float) COUNT);
        points.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        points.start(SetAttributeBlock.Size.class).input("value", WIDTH);
        var id = graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "particleId").option(GetAttributeNode.FROM, GetAttributeNode.PARTICLE);
        var way = graph.node(ExpressionNode.class).option(ExpressionNode.OPTION, VFXSystemBuilder.spec("id:INT", "at:VEC3 twist:FLOAT", path + "\ntwist = 10.0 * float(id);"));
        graph.connect(id.model(), GetAttributeNode.VALUE, way.model(), "id");
        graph.connect(way.model(), "at", points.start(SetAttributeBlock.Position.class).model(), "value");
        var band = points.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        band.material(new TextureMaterial(ResourceLocation.parse("minecraft:textures/block/magenta_glazed_terracotta.png")), BlendMode.Preset.OPAQUE);
        band.look(look -> look.getMaterials().getFirst().setCull(false));
        shape.at(band, way);
    }

    private static List<Segment> segments(TestContext ctx) {
        var draw = VfxTest.playing(ctx.get("effect")).draws().getFirst();
        ctx.require("it was drawn", draw.segments() != null && draw.arguments(0) != null);
        int points = VfxSim.read(draw.arguments(0)).getInt(4);
        ctx.check("a point for each particle", points == COUNT, COUNT, points);
        var data = VfxSim.read(draw.segments());
        var segments = new ArrayList<Segment>();
        for (int i = 0; i < points; i++) {
            var ends = new End[2];
            for (int end = 0; end < 2; end++) {
                var words = new float[20];
                for (int w = 0; w < words.length; w++) words[w] = data.getFloat(((i * 2 + end) * 20 + w) * 4);
                ends[end] = new End(new Vector3f(words[0], words[1], words[2]), words[3], new Vector3f(words[4], words[5], words[6]),
                        new Vector3f(words[8], words[9], words[10]), words[7], words[11], words[16]);
            }
            // the last point has nobody to join
            if (ends[0].half > 0) segments.add(new Segment(ends[0], ends[1]));
            else ctx.check("only the last is alone", i == points - 1, points - 1, i);
        }
        return segments;
    }

    /** One segment ends where the next begins, and none of them wrings itself out. */
    private static void closes(TestContext ctx, List<Segment> segments, RibbonSection section) {
        double step = section.step(), gap = 0, wrung = 0, skew = 0;
        for (int i = 0; i < segments.size(); i++) {
            var segment = segments.get(i);
            for (var end : List.of(segment.from, segment.to)) {
                skew = Math.max(skew, Math.abs(end.side.dot(end.up)) + Math.abs(end.side.length() - 1) + Math.abs(end.up.length() - 1));
            }
            var along = new Vector3f(segment.to.at).sub(segment.from.at).normalize();
            var from = across(segment.from.side, along);
            var to = across(segment.to.side, along);
            wrung = Math.max(wrung, from.angle(to));
            if (i + 1 == segments.size()) continue;
            var next = segments.get(i + 1).from;
            // the same shape, whichever corner it starts from
            for (double angle = 0; angle < 2 * Math.PI - 1e-3; angle += step) {
                double nearest = Double.MAX_VALUE;
                for (double other = 0; other < 2 * Math.PI - 1e-3; other += step) nearest = Math.min(nearest, segment.to.on(angle).distance(next.on(other)));
                gap = Math.max(gap, nearest);
            }
        }
        ctx.check("no gap between segments", gap < 1e-4, "< 0.0001", gap);
        ctx.check("the ways across and up are at right angles", skew < 1e-4, "< 0.0001", skew);
        ctx.check("none is wrung", wrung < step / 2 + 0.3, "< " + (step / 2 + 0.3), wrung);
    }

    private static Vector3f across(Vector3f side, Vector3f along) {
        return new Vector3f(side).sub(new Vector3f(along).mul(side.dot(along))).normalize();
    }
}
