package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.DynamicMeshSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityForm;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IDynamicMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.data.volume.IVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.MeshVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.VolumeNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.function.ToDoubleFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;

import static com.lowdragmc.photon.uitest.VfxSim.max;
import static org.lwjgl.opengl.GL33C.*;

/** The distances around meshes that move and around creatures, against the meshes themselves. */
@LDLRegisterClient(name = "vfx_moving_volumes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxMovingVolumesScenario implements UIScenario {
    private static final Matrix4f TURNED = new Matrix4f().translate(3, 1, -2).rotateY(0.7f).rotateX(0.3f).scale(2, 2, 2);

    /** A cube or anything else, its vertices moved by whoever asks. */
    private static final class Moved implements IDynamicMesh {
        private final PhotonMesh mesh;
        private long revision = 1;
        private Matrix4f by = new Matrix4f();
        private int buffer;
        private boolean packed, bounded;
        private int offset;

        private Moved(PhotonMesh mesh) {
            this.mesh = mesh;
        }

        private Moved move(Matrix4f by) {
            this.by = by;
            revision++;
            if (buffer != 0) upload();
            return this;
        }

        /** From here on it is on the GPU only. */
        private Moved onGpu(boolean packed, boolean bounded) {
            this.packed = packed;
            this.bounded = bounded;
            offset = 64;
            buffer = glGenBuffers();
            upload();
            return this;
        }

        private void upload() {
            var pose = pose();
            int stride = packed ? 16 : 24;
            var bytes = BufferUtils.createByteBuffer(offset + pose.length / 6 * stride);
            for (int i = 0, at = offset; i < pose.length; i += 6, at += stride) {
                for (int c = 0; c < 3; c++) {
                    bytes.putFloat(at + c * 4, pose[i + c]);
                    if (packed) bytes.put(at + 12 + c, (byte) Math.round(pose[i + 3 + c] * 127));
                    else bytes.putFloat(at + 12 + c * 4, pose[i + 3 + c]);
                }
            }
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glBufferData(GL_ARRAY_BUFFER, bytes, GL_DYNAMIC_DRAW);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
        }

        private float[] pose() {
            var pose = mesh.geometry().clone();
            var v = new Vector3f();
            for (int i = 0; i < pose.length; i += 6) {
                put(pose, i, by.transformPosition(v.set(pose[i], pose[i + 1], pose[i + 2])));
                put(pose, i + 3, by.transformDirection(v.set(pose[i + 3], pose[i + 4], pose[i + 5])).normalize());
            }
            return pose;
        }

        private static void put(float[] pose, int at, Vector3f v) {
            pose[at] = v.x;
            pose[at + 1] = v.y;
            pose[at + 2] = v.z;
        }

        @Override
        public PhotonMesh topology() {
            return mesh;
        }

        @Override
        public long revision() {
            return revision;
        }

        @Override
        public float[] geometry() {
            return buffer != 0 ? null : pose();
        }

        @Override
        public int glBuffer() {
            return buffer;
        }

        @Override
        public long glByteOffset() {
            return offset;
        }

        @Override
        public boolean glPackedNormals() {
            return packed;
        }

        @Override
        public boolean bounds(Vector3f low, Vector3f high) {
            if (!bounded) return false;
            low.set(Float.POSITIVE_INFINITY);
            high.set(Float.NEGATIVE_INFINITY);
            var pose = pose();
            for (int i = 0; i < pose.length; i += 6) {
                var v = new Vector3f(pose[i], pose[i + 1], pose[i + 2]);
                low.min(v);
                high.max(v);
            }
            return true;
        }
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("a cube that moves", ctx -> cube(ctx, "", new Moved(mesh("cube"))))
                .step("on the GPU", ctx -> cube(ctx, "on the GPU, ", new Moved(mesh("cube")).onGpu(false, true)))
                .step("on the GPU, small", ctx -> cube(ctx, "packed, ", new Moved(mesh("cube")).onGpu(true, true)))
                .step("nobody knows how large", ctx -> unbounded(ctx))
                .step("a sphere", VfxMovingVolumesScenario::sphere)
                .step("open ones", VfxMovingVolumesScenario::open)
                .step("the shape of it", VfxMovingVolumesScenario::shape)
                .step("around a creature", VfxMovingVolumesScenario::creature)
                .step("what it costs", VfxMovingVolumesScenario::cost)
                .step("play one whose volume takes a while", ctx -> {
                    ctx.put("volume", slow(0.001f + (System.nanoTime() & 0xFFFF) * 1e-7f));
                    ctx.put("effect", VfxTest.play(ctx, ctx.requirePlayer().blockPosition().relative(ctx.requirePlayer().getDirection(), 4), filled(ctx.get("volume"))));
                    ctx.check("nothing is there yet", ctx.<MeshVolumeSource>get("volume").isUnderWay());
                })
                .waitUntil("it plays", ctx -> alive(ctx) > 0)
                .step("it had waited", ctx -> {
                    var particles = VfxSim.particles(VfxTest.playing(ctx.get("effect")).instance(), 0);
                    near(ctx, "how many", 500, particles.size(), 0);
                    near(ctx, "all are on it", 0, max(particles, p -> Math.abs(place(p).length() - 0.5)), 0.03);
                    VfxTest.stop();
                })
                .step("one that is made ready before", ctx -> {
                    var volume = slow(0.011f + (System.nanoTime() & 0xFFFF) * 1e-7f);
                    ctx.check("it is not", volume.isUnderWay());
                    FXHelper.preloadNow(VfxTest.effect("filled", filled(volume)));
                    ctx.check("it is", !volume.isUnderWay() && volume.get() != null);
                })
                .step("one of nothing", ctx -> ctx.check("nobody waits for it", !new MeshVolumeSource(new ObjModelSource(Photon.id("models/none.obj"))).isUnderWay()))
                .teardown("clean", ctx -> VfxTest.clean())
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static MeshVolumeSource slow(float shell) {
        var volume = new MeshVolumeSource(new ObjModelSource(ResourceLocation.parse("photon:models/sphere.obj")));
        volume.setResolution(128);
        volume.setShell(shell);
        return volume;
    }

    private static VFXEmitter filled(IVolumeSource volume) {
        return VfxTest.emitter(VfxTest.graph("filled " + System.nanoTime(), graph -> {
            var system = new VfxGraphs(graph).capacity(512).burst(500).start(SetAttributeBlock.Lifetime.class, 1000f);
            var block = graph.addBlock(system.initialize, PositionShapeBlock.class);
            VFXGraph.setOption(block, ShapePorts.OPTION, "volume");
            VFXGraph.setInput(block, "volume", new VolumeValue(volume));
            VFXGraph.setInput(block, "thickness", 0f);
        }));
    }

    private static int alive(TestContext ctx) {
        var instance = VfxTest.playing(ctx.get("effect")).instance();
        return instance == null ? 0 : instance.alive();
    }

    private static PhotonMesh mesh(String name) {
        return new ObjModelSource(ResourceLocation.parse("photon:models/" + name + ".obj")).getMesh();
    }

    private static void near(TestContext ctx, String what, double expected, double got, double within) {
        ctx.check(what, Math.abs(expected - got) <= within, expected, got);
    }

    private static Vector3f place(Particle p) {
        return new Vector3f(p.get("position", 0), p.get("position", 1), p.get("position", 2));
    }

    /** Anywhere between {@code low} and {@code high}, asking in every step how far it is. */
    private static VfxSim sim(IVolumeSource volume, Vector3f low, Vector3f high, VFXSpace space) {
        var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(4096).burst(4000).start(SetAttributeBlock.Lifetime.class, 1000f);
            system.space(space.id());
            VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
            system.startBetween(SetAttributeBlock.Position.class, low, high);
            var node = graph.addNode(VolumeNode.class, -300, 0);
            VFXGraph.setOption(node, "space", space.id());
            graph.expose("shape", VFXTypes.VOLUME, VolumeValue.defaultValue(), node, "volume");
            var get = graph.addNode(GetAttributeNode.class, -600, 0);
            graph.connect(get, "value", node, "position");
            system.store(node, "value", "customData0");
        });
        sim.instance.set("shape", volume);
        return sim;
    }

    private static double toCube(Vector3f p) {
        var q = new Vector3f(p).absolute().sub(0.5f, 0.5f, 0.5f);
        return new Vector3f(q).max(new Vector3f()).length() + Math.min(0, Math.max(q.x, Math.max(q.y, q.z)));
    }

    private static void compare(TestContext ctx, String what, java.util.List<Particle> particles, ToDoubleFunction<Vector3f> wanted, double within) {
        near(ctx, what + ": how far", 0, max(particles, p -> Math.abs(p.get("customData0") - wanted.applyAsDouble(place(p)))), within);
        long wrong = particles.stream().filter(p -> {
            double real = wanted.applyAsDouble(place(p));
            return Math.abs(real) > within && real < 0 != p.get("customData0") < 0;
        }).count();
        ctx.check(what + ": inside where it is", wrong == 0, 0, wrong);
        ctx.check(what + ": some are inside", particles.stream().anyMatch(p -> p.get("customData0") < 0));
    }

    private static void cube(TestContext ctx, String how, Moved moved) {
        // no larger than what it has a box for, wherever it goes
        try (var sim = sim(new MeshVolumeSource(new DynamicMeshSource(moved)), new Vector3f(-0.5f), new Vector3f(0.5f), VFXSpace.LOCAL)) {
            var steps = new Matrix4f[]{new Matrix4f(), new Matrix4f().translate(0.25f, -0.1f, 0), new Matrix4f().rotateY(0.6f).rotateX(0.4f),
                    new Matrix4f().scale(2.5f), new Matrix4f().scale(0.7f)};
            for (int i = 0; i < steps.length; i++) {
                moved.move(steps[i]);
                var back = steps[i].invert(new Matrix4f());
                double size = steps[i].getScale(new Vector3f()).x;
                double within = size * Math.sqrt(3) / 44;
                var particles = sim.run(0.05).particles().stream().filter(p -> toCube(back.transformPosition(place(p))) * size < cell(size)).toList();
                compare(ctx, how + "pose " + i, particles, p -> toCube(back.transformPosition(p)) * size, within);
            }
        }
    }

    private static double cell(double size) {
        return size * Math.sqrt(3) / 44;
    }

    private static void unbounded(TestContext ctx) {
        var moved = new Moved(mesh("cube")).onGpu(true, false);
        try (var sim = sim(new MeshVolumeSource(new DynamicMeshSource(moved)), new Vector3f(-0.9f), new Vector3f(0.9f), VFXSpace.LOCAL)) {
            var lifted = new Matrix4f().translate(0.4f, 0.3f, 0);
            moved.move(lifted);
            compare(ctx, "twice the room", sim.run(0.05).particles(), p -> toCube(p.sub(0.4f, 0.3f, 0)), 2 / 44.0);
        }
    }

    private static void sphere(TestContext ctx) {
        var moved = new Moved(mesh("sphere"));
        try (var sim = sim(new MeshVolumeSource(new DynamicMeshSource(moved)), new Vector3f(-0.5f), new Vector3f(0.5f), VFXSpace.LOCAL)) {
            compare(ctx, "a sphere", sim.run(0.05).particles().stream().filter(p -> place(p).length() < 0.52).toList(), p -> p.length() - 0.5, 1 / 44.0 + 0.006);
        }
    }

    private static void open(TestContext ctx) {
        var builder = new PhotonMesh.Builder();
        float[][] corners = {{-0.5f, 0, -0.5f}, {0.5f, 0, -0.5f}, {0.5f, 0, 0.5f}, {-0.5f, 0, 0.5f}};
        for (var c : corners) builder.vertex(c[0], c[1], c[2], c[0], c[2], 0, 1, 0, 1);
        var moved = new Moved(builder.triangle(0, 1, 2).triangle(0, 2, 3).endSubmesh().build());
        var volume = new MeshVolumeSource(new DynamicMeshSource(moved));
        volume.setShell(0.1f);
        try (var sim = sim(volume, new Vector3f(-0.5f, -0.12f, -0.5f), new Vector3f(0.5f, 0.12f, 0.5f), VFXSpace.LOCAL)) {
            for (float lift : new float[]{0, 0.05f}) {
                moved.move(new Matrix4f().translation(0, lift, 0));
                compare(ctx, "a sheet at " + lift, sim.run(0.05).particles().stream().filter(p -> Math.abs(p.get("position", 1) - lift) < 0.12).toList(),
                        p -> Math.abs(p.y - lift) - 0.1, 1 / 30.0);
            }
        }
    }

    private static void shape(TestContext ctx) {
        var moved = new Moved(mesh("sphere"));
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(4096).burst(3000).start(SetAttributeBlock.Lifetime.class, 1000f);
            var block = system.each(PositionShapeBlock.class);
            VFXGraph.setOption(block, ShapePorts.OPTION, "volume");
            graph.expose("shape", VFXTypes.VOLUME, VolumeValue.defaultValue(), block, "volume");
            VFXGraph.setInput(block, "thickness", 0f);
        })) {
            sim.instance.set("shape", new MeshVolumeSource(new DynamicMeshSource(moved)));
            for (float x : new float[]{0, 2, -3}) {
                moved.move(new Matrix4f().translation(x, 0, 0).scale(2));
                near(ctx, "on its surface at " + x, 0, max(sim.run(0.05).particles(), p -> Math.abs(place(p).sub(x, 0, 0).length() - 1)), 0.05);
            }
        }
    }

    // ---- creatures ---------------------------------------------------------------------------

    private static double distance(Vector3f p, Vector3f[][] faces) {
        double nearest = Double.MAX_VALUE;
        for (var face : faces) nearest = Math.min(nearest, VfxEntityModelsScenario.distance(p, face));
        return nearest;
    }

    private static void creature(TestContext ctx) {
        var zombie = VfxEntityModelsScenario.create(ctx, EntityType.ZOMBIE, 2, 1, -3, 40);
        for (var space : VFXSpace.values()) {
            var volume = new MeshVolumeSource(new EntityModelSource(zombie));
            boolean local = space == VFXSpace.LOCAL;
            var origin = VfxEntityModelsScenario.ORIGIN;
            // the box of its body, as large as the effect is not
            var middle = new Vector3f(2, 2, -3);
            if (!local) middle.add((float) origin.x, (float) origin.y, (float) origin.z);
            try (var sim = sim(volume, new Vector3f(middle).sub(0.5f, 1, 0.5f), new Vector3f(middle).add(0.5f, 1, 0.5f), space)
                    .in(VfxEntityModelsScenario.host(ctx.level(), null), origin)) {
                for (int i = 0; i < 2; i++) {
                    zombie.moveTo(origin.x + 2 + i * 0.3, origin.y + 1, origin.z - 3, 40 + i * 50, 0);
                    zombie.yBodyRot = zombie.yBodyRotO = zombie.yHeadRot = zombie.yHeadRotO = 40 + i * 50;
                    zombie.tickCount++;
                    var form = EntityForm.of(zombie, true);
                    var from = new Vector3f().set(local ? form.place().sub(origin, new Vector3d()) : form.place());
                    var faces = VfxEntityModelsScenario.faces(form);
                    var particles = sim.run(0.05).particles().stream().filter(p -> distance(place(p).sub(from), faces) < 0.3).toList();
                    var what = "around a zombie, " + space + " " + i;
                    double cell = 2.1 / 44;
                    near(ctx, what, 0, max(particles, p -> Math.abs(Math.abs(p.get("customData0")) - distance(place(p).sub(from), faces))), cell);
                    // the middle of its body
                    var inside = particles.stream().filter(p -> {
                        var at = place(p).sub(from);
                        return at.x * at.x + at.z * at.z < 0.1 * 0.1 && at.y > 0.8 && at.y < 1.4;
                    }).toList();
                    ctx.check(what + ": inside of it, " + inside.size(), inside.size() > 5 && inside.stream().allMatch(p -> p.get("customData0") < 0));
                }
            }
        }
        var volume = new MeshVolumeSource(new EntityModelSource(zombie));
        var middle = TURNED.invert(new Matrix4f()).transformPosition(new Vector3f(2, 2, -3));
        try (var sim = sim(volume, new Vector3f(middle).sub(0.7f, 0.7f, 0.7f), new Vector3f(middle).add(0.7f, 0.7f, 0.7f), VFXSpace.LOCAL)
                .in(VfxEntityModelsScenario.host(ctx.level(), null), VfxEntityModelsScenario.ORIGIN).at(TURNED, VfxEntityModelsScenario.ORIGIN)) {
            var form = EntityForm.of(zombie, true);
            var faces = VfxEntityModelsScenario.faces(form);
            var from = new Vector3f().set(form.place().sub(VfxEntityModelsScenario.ORIGIN, new Vector3d()));
            var particles = sim.run(0.05).particles().stream().filter(p -> distance(TURNED.transformPosition(place(p)).sub(from), faces) < 0.1).toList();
            ctx.check("from an effect that is turned there are some, " + particles.size(), particles.size() > 20);
            near(ctx, "from an effect that is turned", 0, max(particles, p -> Math.abs(Math.abs(p.get("customData0")) * 2
                    - distance(TURNED.transformPosition(place(p)).sub(from), faces))), 3.2 / 44);
        }
    }

    // ---- cost --------------------------------------------------------------------------------

    private static void cost(TestContext ctx) {
        var zombie = VfxEntityModelsScenario.create(ctx, EntityType.ZOMBIE, 2, 1, -3, 40);
        for (int resolution : new int[]{32, 48, 64, 128}) {
            cost(ctx, "zombie", new EntityModelSource(zombie), () -> zombie.tickCount++, resolution);
            for (int parts : new int[]{8, 32, 96}) {
                var moved = new Moved(ball(parts)).onGpu(true, true);
                int[] turn = {0};
                cost(ctx, "ball of " + moved.mesh.triangleCount(), new DynamicMeshSource(moved), () -> moved.move(new Matrix4f().rotateY(++turn[0] * 0.1f)), resolution);
            }
        }
    }

    private static PhotonMesh ball(int parts) {
        var builder = new PhotonMesh.Builder();
        for (int i = 0; i <= parts; i++) {
            for (int j = 0; j <= parts * 2; j++) {
                var v = new Vector3f(0, 1, 0).rotateX((float) (Math.PI * i / parts)).rotateY((float) (Math.PI * j / parts));
                builder.vertex(v.x / 2, v.y / 2, v.z / 2, 0, 0, v.x, v.y, v.z, 1);
            }
        }
        int row = parts * 2 + 1;
        for (int i = 0; i < parts; i++) {
            for (int j = 0; j < parts * 2; j++) {
                int at = i * row + j;
                builder.triangle(at, at + row, at + 1).triangle(at + 1, at + row, at + row + 1);
            }
        }
        return builder.endSubmesh().build();
    }

    private static void cost(TestContext ctx, String what, IModelSource mesh, Runnable move, int resolution) {
        var volume = new MeshVolumeSource(mesh);
        volume.setResolution(resolution);
        try (var sim = sim(volume, new Vector3f(-0.5f), new Vector3f(0.5f), VFXSpace.LOCAL)
                .in(VfxEntityModelsScenario.host(ctx.level(), null), VfxEntityModelsScenario.ORIGIN)) {
            sim.run(0.5);
            double still = measured(sim, () -> {
            });
            double moving = measured(sim, move);
            Photon.LOGGER.info("VFX VOLUME COST {} at {}: {} ms a pose, a step without {}", what, resolution, "%.3f".formatted(moving - still), "%.3f".formatted(still));
            ctx.check(what + " at " + resolution + ": " + "%.3f".formatted(moving - still) + " ms", moving - still < (resolution > 64 ? 6 : 1.5));
        }
    }

    private static double measured(VfxSim sim, Runnable each) {
        int query = glGenQueries();
        double least = Double.MAX_VALUE;
        for (int round = 0; round < 3; round++) {
            glFinish();
            glBeginQuery(GL_TIME_ELAPSED, query);
            for (int i = 0; i < 20; i++) {
                each.run();
                sim.run(VfxSim.STEP);
            }
            glEndQuery(GL_TIME_ELAPSED);
            least = Math.min(least, glGetQueryObjecti64(query, GL_QUERY_RESULT) / 20e6);
        }
        glDeleteQueries(query);
        return least;
    }
}
