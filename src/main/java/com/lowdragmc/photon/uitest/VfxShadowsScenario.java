package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.gameobject.particle.renderer.VertexCapture;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.render.Eye;
import com.lowdragmc.photon.client.vfx.render.ShadowCaster;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL31C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryUtil;

/** The triangles effects leave for a shadow map, where nobody but us draws them: each at its particle, turned to the light. */
@LDLRegisterClient(name = "vfx_shadows", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxShadowsScenario implements UIScenario {
    private static final int COUNT = 24, SPHERE_TRIANGLES = 768, CELLS = 9;
    private static final float SIZE = 0.3f;
    private static final ResourceLocation PICTURE = KilaTextures.SOFT_CIRCLE;
    private static final Quaternionf LIGHT = new Quaternionf().rotationYXZ(0.7f, -0.9f, 0.3f);

    private record Corner(Vec3 at, int color, float u, float v, Vector3f normal) {
    }

    /** What was drawn into the map this frame. */
    private static final List<Corner> CORNERS = new ArrayList<>();
    private static int texture, draws, frame;
    private static final Consumer<RenderFrameEvent.Pre> LIGHTS = event -> {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) return;
        // never in the same place twice
        frame++;
        var eye = new Eye(minecraft.gameRenderer.getMainCamera().getPosition().add(frame % 7 * 0.31, frame % 5 * -0.17, frame % 3 * 0.23), LIGHT);
        CORNERS.clear();
        texture = draws = 0;
        VFXEmitter.castShadows(minecraft.level, eye, 128, (picture, triangles) -> {
            draws++;
            texture = picture;
            CORNERS.addAll(read(triangles, eye.position()));
        });
    };

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("a light", ctx -> {
            LightTestConfig.selectShaderPack(null);
            VfxTest.glError();
            NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, LIGHTS);
        });
        for (var space : List.of(VFXSpace.WORLD, VFXSpace.LOCAL)) {
            shown(s, "quads in " + space.id() + " space", graph -> cloud(graph, space).output(QuadOutputContext.class).option(OutputContext.SHADOW, true)
                    .material(new TextureMaterial(PICTURE), BlendMode.Preset.ALPHA), (ctx, places) -> {
                quads(ctx, places);
                ctx.check("the picture says where there is something", texture == texture(PICTURE), texture(PICTURE), texture);
                ctx.check("its colour", CORNERS.stream().allMatch(corner -> corner.color == 0xFFBF8040), "0xFFBF8040", "0x" + Integer.toHexString(CORNERS.getFirst().color));
            });
        }
        shown(s, "behind the camera", graph -> cloud(graph, VFXSpace.WORLD).output(QuadOutputContext.class).option(OutputContext.SHADOW, true).option(OutputContext.CULL, true)
                .material(new TextureMaterial(PICTURE), BlendMode.Preset.ALPHA), true, VfxShadowsScenario::quads);
        shown(s, "part of a picture", graph -> {
            var material = new KilaMaterial();
            material.main.texture.texture = PICTURE;
            material.main.texture.tiling.set(0.5f, 0.25f);
            material.main.texture.offset.set(0.25f, 0.5f);
            cloud(graph, VFXSpace.WORLD).output(QuadOutputContext.class).option(OutputContext.SHADOW, true).material(material, BlendMode.Preset.ALPHA);
        }, (ctx, places) -> {
            ctx.check("the picture", texture == texture(PICTURE), texture(PICTURE), texture);
            ctx.check("u", CORNERS.stream().allMatch(corner -> near(corner.u, 0.25, 1e-5) || near(corner.u, 0.75, 1e-5)), "0.25 or 0.75", CORNERS.getFirst().u);
            ctx.check("v", CORNERS.stream().allMatch(corner -> near(corner.v, 0.5, 1e-5) || near(corner.v, 0.75, 1e-5)), "0.5 or 0.75", CORNERS.getFirst().v);
        });
        shown(s, "balls", graph -> cloud(graph, VFXSpace.LOCAL).output(MeshOutputContext.class).option(OutputContext.SHADOW, true).material(plain(), BlendMode.Preset.OPAQUE)
                .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/sphere.obj"))))), (ctx, places) -> {
            count(ctx, places.size() * SPHERE_TRIANGLES * 3);
            double off = 0, askew = 0;
            for (var corner : CORNERS) {
                var out = nearest(corner.at, places);
                off = Math.max(off, Math.abs(out.length() - SIZE / 2));
                askew = Math.max(askew, out.normalize().distance(new Vector3f(corner.normal).normalize()));
            }
            ctx.check("on the outside of a particle", off < 1e-3, "< 0.001", off);
            // a vertex has the normal of its face or of the ball
            ctx.check("facing out", askew < 0.2, "< 0.2", askew);
        });
        shown(s, "a ribbon", graph -> {
            var system = line(graph);
            system.output(RibbonOutputContext.class).option(OutputContext.SHADOW, true).material(plain(), BlendMode.Preset.ALPHA);
        }, (ctx, places) -> {
            var along = LIGHT.transform(new Vector3f(0, 0, 1));
            double off = 0, turned = 0;
            for (var corner : outside(places)) {
                var out = nearest(corner.at, places);
                off = Math.max(off, Math.abs(out.length() - SIZE / 2));
                turned = Math.max(turned, Math.abs(out.normalize().dot(along)));
            }
            count(ctx, places.size() * 6);
            ctx.check("half its width from a point", off < 2e-3, "< 0.002", off);
            ctx.check("as wide as it gets for the light", turned < 2e-3, "< 0.002", turned);
        });
        shown(s, "a tube", graph -> line(graph).output(RibbonOutputContext.class).option(RibbonOutputContext.SECTION, RibbonOutputContext.TUBE)
                .option(RibbonOutputContext.SIDES, 6).option(OutputContext.SHADOW, true).material(plain(), BlendMode.Preset.ALPHA), (ctx, places) -> {
            count(ctx, places.size() * 6 * 6);
            double off = outside(places).stream().mapToDouble(corner -> Math.abs(nearest(corner.at, places).length() - SIZE / 2)).max().orElse(9);
            ctx.check("half its width from a point", off < 2e-3, "< 0.002", off);
        });
        shown(s, "a surface", graph -> graph.system().grid(CELLS, CELLS, 1, new Vector3f(3)).output(SurfaceOutputContext.class).option(OutputContext.SHADOW, true)
                .material(plain(), BlendMode.Preset.OPAQUE), (ctx, places) -> {
            count(ctx, (CELLS - 1) * (CELLS - 1) * 6);
            double off = CORNERS.stream().mapToDouble(corner -> nearest(corner.at, places).length()).max().orElse(9);
            ctx.check("from cell to cell", off < 1e-3, "< 0.001", off);
        });
        s.step("one that does not ask for it", ctx -> play(ctx, "without", graph -> cloud(graph, VFXSpace.WORLD).output(QuadOutputContext.class), false))
                .waitUntil("it is there", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().alive() == COUNT)
                .frames(6)
                .step("throws none", ctx -> {
                    ctx.check("nothing drawn", draws == 0, 0, draws);
                    ctx.check("no error in OpenGL", VfxTest.glError() == 0);
                })
                .teardown("no light", ctx -> {
                    NeoForge.EVENT_BUS.unregister(LIGHTS);
                    VfxTest.clean();
                    LightTestConfig.restore();
                });
    }

    private static IMaterial plain() {
        return new TextureMaterial(KilaTextures.WHITE);
    }

    private static VFXSystemBuilder cloud(VFXGraph graph, VFXSpace space) {
        var system = graph.system().capacity(COUNT + 9);
        if (space == VFXSpace.WORLD) system.world();
        return placed(graph, system, "at = vec3(ivec3(id % 4, id / 4 % 3, id / 12)) - vec3(1.5, 1.0, 0.5);");
    }

    private static VFXSystemBuilder line(VFXGraph graph) {
        return placed(graph, graph.system().capacity(COUNT + 9), "at = vec3(float(id) * 0.2 - 2.0, 0.0, 0.0);");
    }

    private static VFXSystemBuilder placed(VFXGraph graph, VFXSystemBuilder system, String place) {
        system.spawn(SpawnBurstBlock.class).input("count", (float) COUNT);
        still(system);
        var id = graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "particleId").option(GetAttributeNode.FROM, GetAttributeNode.PARTICLE);
        var way = graph.node(ExpressionNode.class).option(ExpressionNode.OPTION, VFXSystemBuilder.spec("id:INT", "at:VEC3", place));
        graph.connect(id.model(), GetAttributeNode.VALUE, way.model(), "id");
        graph.connect(way.model(), "at", system.start(SetAttributeBlock.Position.class).model(), "value");
        return system;
    }

    private static void still(VFXSystemBuilder system) {
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        system.start(SetAttributeBlock.Size.class).input("value", SIZE);
        system.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.25f, 0.5f, 0.75f, 1, 1));
    }

    private static void play(TestContext ctx, String name, Consumer<VFXGraph> graph, boolean behind) {
        VfxTest.stop();
        var player = ctx.requirePlayer();
        var look = player.getLookAngle();
        var at = BlockPos.containing(player.getEyePosition().add(new Vec3(look.x, 0, look.z).normalize().scale(behind ? -9 : 5)));
        var emitter = VfxTest.emitter(VfxTest.graph(name, graph));
        emitter.transform().rotation(new Quaternionf().rotationXYZ(0.4f, 1.1f, -0.2f));
        VfxTest.play(ctx, at, emitter);
    }

    private interface Expected {
        void of(TestContext ctx, List<Vec3> places);
    }

    private static void shown(ScenarioBuilder s, String name, Consumer<VFXGraph> graph, Expected expected) {
        shown(s, name, graph, false, expected);
    }

    private static void shown(ScenarioBuilder s, String name, Consumer<VFXGraph> graph, boolean behind, Expected expected) {
        s.step("play " + name, ctx -> play(ctx, name, graph, behind))
                .timeoutMs(20_000)
                .waitUntil(name + " are drawn", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().alive() > 0 && !CORNERS.isEmpty())
                .frames(4)
                .step(name, ctx -> {
                    var instance = VfxTest.playing().instance();
                    var pose = instance.latestPose();
                    boolean local = instance.systems().getFirst().program().system().space() == VFXSpace.LOCAL;
                    var places = VfxSim.particles(instance, 0).stream().map(particle -> {
                        var at = new Vector3f(particle.get("position", 0), particle.get("position", 1), particle.get("position", 2));
                        if (local) pose.localToWorld().transformPosition(at);
                        return new Vec3(pose.origin().x + at.x, pose.origin().y + at.y, pose.origin().z + at.z);
                    }).toList();
                    ctx.check("one draw", draws == 1, 1, draws);
                    expected.of(ctx, places);
                    ctx.check("no error in OpenGL", VfxTest.glError() == 0);
                });
    }

    private static void quads(TestContext ctx, List<Vec3> places) {
        count(ctx, places.size() * 6);
        double off = 0, turned = 0, picture = 0;
        for (var corner : CORNERS) {
            var out = nearest(corner.at, places);
            LIGHT.transformInverse(out);
            off = Math.max(off, new Vector3f(Math.abs(out.x), Math.abs(out.y), Math.abs(out.z)).distance(SIZE / 2, SIZE / 2, 0));
            turned = Math.max(turned, 1 - Math.abs(LIGHT.transformInverse(new Vector3f(corner.normal)).normalize().z));
            picture = Math.max(picture, Math.abs(corner.u - (out.x > 0 ? 1 : 0)) + Math.abs(corner.v - (out.y > 0 ? 0 : 1)));
        }
        ctx.check("a square around each particle, turned to the light", off < 1e-3, "< 0.001", off);
        ctx.check("so is its normal", turned < 1e-3, "< 0.001", turned);
        ctx.check("the picture is upright", picture < 1e-5, 0, picture);
        ctx.check("each has its own", places.stream().allMatch(place -> CORNERS.stream().filter(corner -> corner.at.distanceTo(place) < SIZE).count() >= 6));
    }

    private static void count(TestContext ctx, int wanted) {
        ctx.check("all of its triangles", CORNERS.size() == wanted, wanted, CORNERS.size());
    }

    /** The last point has nobody to join, its triangles have no size. */
    private static List<Corner> outside(List<Vec3> places) {
        var all = CORNERS.stream().filter(corner -> nearest(corner.at, places).length() > 1e-3).toList();
        return all.size() * COUNT == CORNERS.size() * (COUNT - 1) ? all : CORNERS;
    }

    private static boolean near(double a, double b, double by) {
        return Math.abs(a - b) < by;
    }

    private static int texture(ResourceLocation location) {
        return Minecraft.getInstance().getTextureManager().getTexture(location).getId();
    }

    /** From the nearest of them. */
    private static Vector3f nearest(Vec3 at, List<Vec3> places) {
        var best = places.getFirst();
        for (var place : places) if (place.distanceToSqr(at) < best.distanceToSqr(at)) best = place;
        return at.subtract(best).toVector3f();
    }

    /** What is new since the last call. */
    private static List<Corner> read(VertexCapture triangles, Vec3 eye) {
        int copy = GL15C.glGenBuffers();
        GL15C.glBindBuffer(GL31C.GL_COPY_READ_BUFFER, triangles.buffer());
        long size = GL15C.glGetBufferParameteri(GL31C.GL_COPY_READ_BUFFER, GL15C.GL_BUFFER_SIZE);
        GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, copy);
        GL15C.glBufferData(GL31C.GL_COPY_WRITE_BUFFER, size, GL15C.GL_STREAM_READ);
        GL31C.glCopyBufferSubData(GL31C.GL_COPY_READ_BUFFER, GL31C.GL_COPY_WRITE_BUFFER, 0, 0, size);
        ByteBuffer data = MemoryUtil.memAlloc((int) size);
        GL15C.glGetBufferSubData(GL31C.GL_COPY_WRITE_BUFFER, 0, data);
        // not a number
        GL43C.glClearBufferData(GL31C.GL_COPY_READ_BUFFER, GL30C.GL_R32UI, GL30C.GL_RED_INTEGER, GL15C.GL_UNSIGNED_INT, new int[]{0x7FC00000});
        GL15C.glBindBuffer(GL31C.GL_COPY_READ_BUFFER, 0);
        GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, 0);
        GL15C.glDeleteBuffers(copy);
        var corners = new ArrayList<Corner>();
        for (int at = 0; at + ShadowCaster.STRIDE <= size; at += ShadowCaster.STRIDE) {
            if (Float.isNaN(data.getFloat(at))) break;
            int normal = at + ShadowCaster.NORMAL;
            corners.add(new Corner(eye.add(data.getFloat(at), data.getFloat(at + 4), data.getFloat(at + 8)), data.getInt(at + ShadowCaster.COLOR),
                    data.getFloat(at + ShadowCaster.UV), data.getFloat(at + ShadowCaster.UV + 4),
                    new Vector3f(data.get(normal), data.get(normal + 1), data.get(normal + 2)).div(127)));
        }
        MemoryUtil.memFree(data);
        return corners;
    }
}
