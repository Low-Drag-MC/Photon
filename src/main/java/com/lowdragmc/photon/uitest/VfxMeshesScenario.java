package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.DynamicMeshSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IDynamicMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.volume.FileVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.IVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.MeshVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VectorFieldBlock;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshPointNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ShapeDistanceNode;
import com.lowdragmc.photon.client.vfx.graph.operator.VolumeNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxSim.max;

/** Particles on meshes and in volumes, against the meshes and volumes themselves. */
@LDLRegisterClient(name = "vfx_meshes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxMeshesScenario implements UIScenario {
    private static final MeshValue CUBE = new MeshValue(new ObjModelSource(ResourceLocation.parse("photon:models/cube.obj")));
    private static final MeshValue SPHERE = new MeshValue(new ObjModelSource(ResourceLocation.parse("photon:models/sphere.obj")));
    private static final VolumeValue AROUND_CUBE = new VolumeValue(new MeshVolumeSource(CUBE.source()));
    private static final VolumeValue AROUND_SPHERE = new VolumeValue(new MeshVolumeSource(SPHERE.source()));
    private static final VolumeValue FLOW = new VolumeValue(new FileVolumeSource(ResourceLocation.parse("photon:volumes/uitest_flow.fga")));
    private static final VolumeValue TURNED = new VolumeValue(turned());
    private static final VolumeValue SLOPE = new VolumeValue(new FileVolumeSource(ResourceLocation.parse("photon:volumes/uitest_slope.vf")));

    private static IVolumeSource turned() {
        var source = new FileVolumeSource(ResourceLocation.parse("photon:volumes/uitest_flow.fga"));
        source.setZUp(true);
        return source;
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("write the volumes", VfxMeshesScenario::write)
                .step("on a mesh", VfxMeshesScenario::onMesh)
                .step("parts, colours and uvs", VfxMeshesScenario::parts)
                .step("a mesh that moves", VfxMeshesScenario::moving)
                .waitUntil("the volumes are made", ctx -> List.of(AROUND_CUBE, AROUND_SPHERE, FLOW, TURNED, SLOPE).stream()
                        .filter(volume -> volume.source().get() == null).count() == 0)
                .step("distances", VfxMeshesScenario::distances)
                .step("the shape of a volume", VfxMeshesScenario::shape)
                .step("flows", VfxMeshesScenario::flows)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static List<Particle> run(float count, double seconds, Consumer<VfxGraphs> with) {
        try (var sim = sim(count, with)) {
            return sim.run(seconds).particles();
        }
    }

    private static VfxSim sim(float count, Consumer<VfxGraphs> with) {
        return new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(4096).burst(count).start(SetAttributeBlock.Lifetime.class, 1000f);
            with.accept(system);
        });
    }

    private static void near(TestContext ctx, String what, double expected, double got, double within) {
        ctx.check(what, Math.abs(expected - got) <= within, expected, got);
    }

    private static Vector3f vector(Particle p, String attribute) {
        return new Vector3f(p.get(attribute, 0), p.get(attribute, 1), p.get(attribute, 2));
    }

    private static double share(List<Particle> particles, java.util.function.Predicate<Particle> of) {
        return particles.stream().filter(of).count() / (double) particles.size();
    }

    private static void store(VfxGraphs system, NodeModel from, String port, String attribute) {
        var block = system.each(SetAttributeBlock.Any.class);
        VFXGraph.setOption(block, AttributeOption.ATTRIBUTE, attribute);
        system.graph.connect(from, port, block, "value");
    }

    // ---- meshes ------------------------------------------------------------------------------

    private static List<Particle> placed(MeshValue mesh, String place, String sampling, Consumer<NodeModel> with) {
        return run(2000, 0.05, system -> {
            var block = system.graph.addBlock(system.initialize, PositionMeshBlock.class);
            VFXGraph.setOption(block, PositionMeshBlock.PLACE, place);
            VFXGraph.setOption(block, Sampling.OPTION, sampling);
            VFXGraph.setInput(block, "mesh", mesh);
            with.accept(block);
            var get = system.graph.addNode(GetAttributeNode.class, -300, 0);
            VFXGraph.setOption(get, AttributeOption.ATTRIBUTE, "direction");
            var keep = system.graph.addBlock(system.initialize, SetAttributeBlock.Any.class);
            VFXGraph.setOption(keep, AttributeOption.ATTRIBUTE, "angle");
            system.graph.connect(get, "value", keep, "value");
        });
    }

    /** How many of the coordinates are at the side of the cube. */
    private static int sides(Particle p) {
        int sides = 0;
        for (int i = 0; i < 3; i++) {
            float at = Math.abs(p.get("position", i));
            if (at > 0.5001f) return -9;
            if (at > 0.4999f) sides++;
        }
        return sides;
    }

    private static void onMesh(TestContext ctx) {
        for (var sampling : List.of(Sampling.RANDOM, Sampling.EVEN)) {
            var surface = placed(CUBE, MeshSurfaceData.SURFACE, sampling, block -> { });
            ctx.check(sampling + ": all on the cube", surface.size() == 2000 && surface.stream().allMatch(p -> sides(p) >= 1), "2000", surface.size());
            for (int axis = 0; axis < 3; axis++) {
                int a = axis;
                near(ctx, sampling + ": as many on every side " + axis, 1 / 6.0, share(surface, p -> p.get("position", a) > 0.4999f), 0.03);
            }
            near(ctx, sampling + ": facing away", 0, max(surface, p -> {
                var normal = vector(p, "angle");
                return Math.abs(vector(p, "position").dot(normal) - 0.5);
            }), 1e-3);
        }
        var sphere = placed(SPHERE, MeshSurfaceData.SURFACE, Sampling.EVEN, block -> { });
        near(ctx, "a sphere, on its flat faces", 0.5, max(sphere, p -> vector(p, "position").length()), 1e-3);
        near(ctx, "as many above as below", 0.5, share(sphere, p -> p.get("position", 1) > 0), 0.01);
        ctx.check("all on edges", placed(CUBE, MeshSurfaceData.EDGE, Sampling.RANDOM, block -> { }).stream().allMatch(p -> sides(p) >= 1));
        ctx.check("all on corners", placed(CUBE, MeshSurfaceData.VERTEX, Sampling.RANDOM, block -> { }).stream().allMatch(p -> sides(p) == 3));
        var stretched = placed(SPHERE, MeshSurfaceData.SURFACE, Sampling.RANDOM, block -> {
            VFXGraph.setInput(block, "size", new Vector3f(2, 4, 6));
            VFXGraph.setInput(block, "angles", new Vector3f(90, 0, 0));
            VFXGraph.setInput(block, "center", new Vector3f(0, 10, 0));
        });
        near(ctx, "placed: x", 1, max(stretched, p -> Math.abs(p.get("position", 0))), 0.05);
        near(ctx, "placed: turned a quarter, what was z reaches up", 13, max(stretched, p -> p.get("position", 1)), 0.05);
        near(ctx, "normals of the stretched one", 0, max(stretched, p -> {
            var at = vector(p, "position").sub(0, 10, 0);
            // the gradient of the ellipsoid
            var wanted = new Vector3f(at.x, at.y / 9, at.z / 4).normalize();
            return 1 - wanted.dot(vector(p, "angle"));
        }), 0.03);

        try (var sim = sim(500, system -> {
            var block = system.graph.addBlock(system.initialize, PositionMeshBlock.class);
            system.graph.expose("shape", VFXTypes.MESH, SPHERE, block, "mesh");
        })) {
            near(ctx, "an exposed mesh: its default", 0.5, max(sim.run(0.05).particles(), p -> vector(p, "position").length()), 1e-3);
            ctx.check("it is one the effect can change", sim.program.compiled().uses("shape"));
        }
        try (var sim = sim(500, system -> {
            var block = system.graph.addBlock(system.initialize, PositionMeshBlock.class);
            system.graph.expose("shape", VFXTypes.MESH, SPHERE, block, "mesh");
        })) {
            sim.instance.set("shape", CUBE);
            ctx.check("an exposed mesh: one of its own", sim.run(0.05).particles().stream().allMatch(p -> sides(p) >= 1));
        }
    }

    /** Two triangles, of 1 and 3 square blocks and a part each, whose uvs and colours say where they are. */
    private static PhotonMesh twoParts() {
        var builder = new PhotonMesh.Builder();
        float[][] corners = {{-2, 0, 0}, {-1, 0, 0}, {-2, 2, 0}, {1, 0, 0}, {4, 0, 0}, {1, 2, 0}};
        for (var c : corners) {
            int v = builder.vertex(c[0], c[1], c[2], c[0] / 4, c[1] / 2, 0, 0, 1, 1);
            builder.color(v, c[1] / 2, 0, 1 - c[1] / 2, 1);
        }
        return builder.triangle(0, 1, 2).endSubmesh().triangle(3, 4, 5).endSubmesh().build();
    }

    private static IModelSource source(PhotonMesh mesh, long[] revision, float[] lift) {
        return new DynamicMeshSource(new IDynamicMesh() {
            @Override
            public PhotonMesh topology() {
                return mesh;
            }

            @Override
            public long revision() {
                return revision[0];
            }

            @Override
            public float[] geometry() {
                if (revision[0] == 0) return null;
                var moved = mesh.geometry().clone();
                for (int i = 2; i < moved.length; i += 6) moved[i] += lift[0];
                return moved;
            }
        });
    }

    private static void parts(TestContext ctx) {
        for (int part = -1; part < 2; part++) {
            int picked = part;
            try (var sim = sim(2000, system -> {
                var node = system.graph.addNode(MeshPointNode.class, -300, 0);
                VFXGraph.setInput(node, "part", picked);
                system.graph.expose("shape", VFXTypes.MESH, CUBE, node, "mesh");
                store(system, node, "position", "position");
                store(system, node, "uv", "customData0");
                store(system, node, "color", "customData1");
            })) {
                sim.instance.set("shape", source(twoParts(), new long[1], new float[1]));
                var particles = sim.run(0.1).particles();
                near(ctx, "part " + part + ": how many are right", part < 0 ? 0.75 : part, share(particles, p -> p.get("position", 0) > 0), 0.03);
                near(ctx, "part " + part + ": uv", 0, max(particles, p -> Math.abs(p.get("customData0", 0) - p.get("position", 0) / 4)
                        + Math.abs(p.get("customData0", 1) - p.get("position", 1) / 2)), 1e-4);
                near(ctx, "part " + part + ": colour", 0, max(particles, p -> Math.abs(p.get("customData1", 0) - p.get("position", 1) / 2)), 3e-3);
            }
        }
    }

    private static void moving(TestContext ctx) {
        long[] revision = {0};
        float[] lift = {0};
        try (var sim = sim(500, system -> {
            // in every step, so they stay where they are on it
            var block = system.each(PositionMeshBlock.class);
            system.graph.expose("shape", VFXTypes.MESH, CUBE, block, "mesh");
        })) {
            sim.instance.set("shape", source(twoParts(), revision, lift));
            var before = sim.run(0.05).particles();
            near(ctx, "at rest", 0, max(before, p -> Math.abs(p.get("position", 2))), 1e-5);
            for (int i = 1; i < 4; i++) {
                revision[0] = i;
                lift[0] = i * 1.5f;
                var after = sim.run(0.05).particles();
                near(ctx, "moved " + i, 0, max(after, p -> Math.abs(p.get("position", 2) - lift[0])), 1e-5);
                near(ctx, "at the same place of it " + i, before.stream().mapToDouble(p -> p.get("position", 0)).sum(),
                        after.stream().mapToDouble(p -> p.get("position", 0)).sum(), 1e-2);
            }
        }
    }

    // ---- volumes -----------------------------------------------------------------------------

    private static double toCube(Vector3f p) {
        var q = new Vector3f(p).absolute().sub(0.5f, 0.5f, 0.5f);
        return new Vector3f(q).max(new Vector3f()).length() + Math.min(0, Math.max(q.x, Math.max(q.y, q.z)));
    }

    private static void distances(TestContext ctx) {
        measure(ctx, "a cube", AROUND_CUBE, VfxMeshesScenario::toCube, 1 / 44.0);
        // its faces are flat, a little inside, and its middle is a point between the places it is known at
        measure(ctx, "a sphere", AROUND_SPHERE, p -> p.length() - 0.5, 1 / 44.0 + 0.003);
    }

    private static void measure(TestContext ctx, String name, VolumeValue volume, ToDoubleFunction<Vector3f> wanted, double within) {
        var particles = run(4000, 0.1, system -> {
            VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
            system.startBetween(SetAttributeBlock.Position.class, new Vector3f(-0.75f), new Vector3f(0.75f));
            var node = system.graph.addNode(ShapeDistanceNode.class, -300, 0);
            VFXGraph.setOption(node, ShapePorts.OPTION, "volume");
            VFXGraph.setInput(node, "volume", volume);
            var get = system.graph.addNode(GetAttributeNode.class, -600, 0);
            system.graph.connect(get, "value", node, "position");
            store(system, node, "distance", "customData0");
        });
        near(ctx, name + ": as far as it is", 0, max(particles, p -> Math.abs(p.get("customData0") - wanted.applyAsDouble(vector(p, "position")))), within);
        ctx.check(name + ": inside where it is", particles.stream().allMatch(p -> {
            double real = wanted.applyAsDouble(vector(p, "position"));
            return Math.abs(real) < within || real < 0 == p.get("customData0") < 0;
        }));
    }

    private static void shape(TestContext ctx) {
        for (float thickness : new float[]{0, 1}) {
            var particles = run(3000, 0.05, system -> {
                var block = system.graph.addBlock(system.initialize, PositionShapeBlock.class);
                VFXGraph.setOption(block, ShapePorts.OPTION, "volume");
                VFXGraph.setInput(block, "volume", AROUND_SPHERE);
                VFXGraph.setInput(block, "size", new Vector3f(2));
                VFXGraph.setInput(block, "thickness", thickness);
            });
            if (thickness == 0) {
                near(ctx, "on the surface", 0, max(particles, p -> Math.abs(vector(p, "position").length() - 1)), 0.03);
            } else {
                ctx.check("inside", particles.stream().allMatch(p -> vector(p, "position").length() < 1.03));
                near(ctx, "filling it", 0.75, VfxSim.mean(particles, p -> vector(p, "position").length()), 0.02);
            }
        }
        var landed = run(1000, 3, system -> {
            system.start(SetAttributeBlock.Size.class, 0.2f)
                    .startBetween(SetAttributeBlock.Position.class, new Vector3f(-0.9f, 2, -0.9f), new Vector3f(0.9f, 3, 0.9f));
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
            var block = system.each(CollideShapeBlock.class);
            VFXGraph.setOption(block, ShapePorts.OPTION, "volume");
            VFXGraph.setInput(block, "volume", AROUND_CUBE);
            VFXGraph.setInput(block, "size", new Vector3f(2));
            VFXGraph.setInput(block, "bounce", 0f);
            VFXGraph.setInput(block, "friction", 1f);
        });
        near(ctx, "lying on a cube of two blocks", 1.1, VfxSim.mean(landed, p -> p.get("position", 1)), 0.01);
    }

    private static final int SIDE = 9;

    /** The place's own coordinates, for an axis from -1 to 1 cut into {@link #SIDE}. */
    private static float at(int i) {
        return (i + 0.5f) / SIDE * 2 - 1;
    }

    private static void write(TestContext ctx) {
        var folder = Path.of(LDLib2.getAssetsDir().getPath(), "photon", "volumes");
        var text = new StringBuilder(SIDE + "," + SIDE + "," + SIDE + ",\n-1,-1,-1,\n1,1,1,\n");
        var slope = ByteBuffer.allocate(10 + SIDE * SIDE * SIDE * 4).order(ByteOrder.LITTLE_ENDIAN);
        slope.put(new byte[]{'V', 'F', '_', 'F'}).putShort((short) SIDE).putShort((short) SIDE).putShort((short) SIDE);
        for (int z = 0; z < SIDE; z++) {
            for (int y = 0; y < SIDE; y++) {
                for (int x = 0; x < SIDE; x++) {
                    text.append(at(y)).append(",").append(2 * at(z)).append(",").append(3 * at(x)).append(",\n");
                    slope.putFloat(at(x) + 10 * at(y) + 100 * at(z));
                }
            }
        }
        try {
            Files.createDirectories(folder);
            Files.writeString(folder.resolve("uitest_flow.fga"), text);
            Files.write(folder.resolve("uitest_slope.vf"), slope.array());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void flows(TestContext ctx) {
        // between the outermost places the numbers are known at it is exact
        float inner = 0.85f;
        for (var volume : List.of(FLOW, TURNED, SLOPE)) {
            var particles = run(1000, 0.1, system -> {
                VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
                system.startBetween(SetAttributeBlock.Position.class, new Vector3f(-inner), new Vector3f(inner));
                var node = system.graph.addNode(VolumeNode.class, -300, 0);
                VFXGraph.setInput(node, "volume", volume);
                // the .vf fills one block
                if (volume == SLOPE) VFXGraph.setInput(node, "size", new Vector3f(2));
                store(system, node, "value", "customData0");
            });
            near(ctx, volume == FLOW ? "a .fga" : volume == TURNED ? "one with z up" : "a .vf", 0, max(particles, p -> {
                var at = vector(p, "position");
                var got = new Vector3f(p.get("customData0", 0), p.get("customData0", 1), p.get("customData0", 2));
                if (volume == SLOPE) return Math.abs(got.x - at.x - 10 * at.y - 100 * at.z) / 100;
                // z up: what is up here was z there, what was y is towards -z
                float x = at.x, y = volume == TURNED ? -at.z : at.y, z = volume == TURNED ? at.y : at.z;
                var flow = new Vector3f(y, 2 * z, 3 * x);
                return got.distance(volume == TURNED ? new Vector3f(flow.x, flow.z, -flow.y) : flow);
            }), 0.02);
        }
        for (var beyond : List.of(VectorFieldBlock.NOTHING, VectorFieldBlock.EDGE, VectorFieldBlock.REPEAT)) {
            var pushed = run(1000, 0.05, system -> {
                VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
                system.startBetween(SetAttributeBlock.Position.class, new Vector3f(1.2f, -0.8f, -0.8f), new Vector3f(2.8f, 0.8f, 0.8f));
                var block = system.each(VectorFieldBlock.class);
                VFXGraph.setOption(block, VectorFieldBlock.BEYOND, beyond);
                VFXGraph.setInput(block, "volume", FLOW);
                VFXGraph.setInput(block, "strength", 2f);
            });
            near(ctx, "beyond it: " + beyond.toLowerCase(java.util.Locale.ROOT), 0, max(pushed, p -> {
                var at = vector(p, "position");
                double x = switch (beyond) {
                    case VectorFieldBlock.NOTHING -> 0;
                    case VectorFieldBlock.EDGE -> at(SIDE - 1);
                    default -> at.x - 2;
                };
                var wanted = beyond.equals(VectorFieldBlock.NOTHING) ? new Vector3f() : new Vector3f(at.y, 2 * at.z, (float) (3 * x));
                return vector(p, "velocity").distance(wanted.mul(2 * 0.05f));
            }), 0.01);
        }
    }
}
