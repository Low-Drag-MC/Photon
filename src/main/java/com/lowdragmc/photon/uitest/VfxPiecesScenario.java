package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.AndNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.CompareNode;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BlocksModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BrokenModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MeshFracture;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MeshPieces;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.BlackHoleLookBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideParticlesBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ComeToRestBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Contact;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.HoldTogetherBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionPieceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshInfoNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OtherParticleNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ShapeDistanceNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.TagParser;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector3i;
import org.joml.Vector4f;

import static com.lowdragmc.photon.uitest.VfxSim.max;
import static com.lowdragmc.photon.uitest.VfxSim.min;

/** Meshes in pieces: what cutting leaves of them, that the pieces make up the whole again, and how they come loose and lie down. */
@LDLRegisterClient(name = "vfx_pieces", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxPiecesScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    private static final double[] STEPS = {VfxSim.STEP, 1 / 120.0};

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no error so far", ctx -> VfxTest.glError())
                .step("cuts a cube", VfxPiecesScenario::cube)
                .step("cuts what is not convex", VfxPiecesScenario::shapes)
                .step("puts the pieces back", VfxPiecesScenario::placed)
                .step("counts them", VfxPiecesScenario::counted)
                .step("holds together", VfxPiecesScenario::holds)
                .step("finds the nearest", VfxPiecesScenario::nearest)
                .step("lit where it is", VfxPiecesScenario::lit)
                .step("takes texels together", VfxPiecesScenario::patches)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .server("build the site", sc -> {
                    var level = sc.level();
                    var origin = LightSite.claim(sc.player()).above(40);
                    ORIGIN.set(origin);
                    for (var pos : BlockPos.betweenClosed(origin.offset(-8, -2, -8), origin.offset(8, 8, 8))) {
                        level.setBlock(pos, (pos.getY() <= origin.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    for (int y = 1; y < 4; y++) level.setBlock(origin.offset(5, y, 5), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
                    level.setBlock(origin.offset(6, 1, 5), Blocks.STONE_SLAB.defaultBlockState(), Block.UPDATE_CLIENTS);
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(level, origin.getX() + 0.5, origin.getY() + 6, origin.getZ() - 6.5, 0, 25);
                })
                .serverTicks(20)
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null && ctx.level().getBlockState(ORIGIN.get().offset(6, 1, 5)).is(Blocks.STONE_SLAB))
                .step("takes blocks of the world", VfxPiecesScenario::world)
                .step("whatever it is asked", VfxPiecesScenario::odd)
                .step("takes a creature", VfxPiecesScenario::creature)
                .step("comes down and lies", VfxPiecesScenario::falls)
                .step("watch the camera", ctx -> NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, CAMERA))
                .server("face the hole", sc -> sc.player().teleportTo(sc.level(), ORIGIN.get().getX() + 0.5, ORIGIN.get().getY() + 2.2, ORIGIN.get().getZ() - 6.5, 0, 0))
                .step("a black hole", ctx -> hole(ctx, 1)).ticks(10).screenshot("black_hole").step("is as dark as a real one", ctx -> shadow(ctx, 2.598, true))
                .step("one that bends nothing", ctx -> hole(ctx, 0)).ticks(10).screenshot("black_ball").step("is only a ball", ctx -> shadow(ctx, 1, false))
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    NeoForge.EVENT_BUS.unregister(CAMERA);
                    VfxTest.clean();
                })
                .server("put the player back", sc -> {
                    var origin = ORIGIN.get();
                    for (var pos : BlockPos.betweenClosed(origin.offset(-8, -2, -8), origin.offset(8, 8, 8))) {
                        sc.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    LightSite.release(sc.player());
                });
    }

    private static void near(TestContext ctx, String what, double expected, double actual, double tolerance) {
        ctx.check(what, Math.abs(expected - actual) <= tolerance, expected + " ± " + tolerance, actual);
    }

    private static PhotonMesh cut(PhotonMesh whole, int pieces, int seed) {
        return MeshFracture.cut(whole, new MeshFracture.Settings(pieces, seed, 0.6f, 0.5f, 1), (x, y, z) -> null);
    }

    private static Vector3f corner(PhotonMesh mesh, int index) {
        int at = PhotonMesh.geometryOffset(mesh.indices()[index]);
        return new Vector3f(mesh.geometry()[at], mesh.geometry()[at + 1], mesh.geometry()[at + 2]);
    }

    /** Of a closed surface, below zero when it is inside out. */
    private static double volume(PhotonMesh mesh, int part) {
        double sum = 0;
        for (int i = mesh.submeshIndexStart(part); i < mesh.submeshIndexEnd(part); i += 3) {
            sum += corner(mesh, i).dot(corner(mesh, i + 1).cross(corner(mesh, i + 2), new Vector3f()));
        }
        return sum / 6;
    }

    /** All faces as arrows: together they are nothing when it is closed. */
    private static double open(PhotonMesh mesh, int part) {
        var sum = new Vector3d();
        for (int i = mesh.submeshIndexStart(part); i < mesh.submeshIndexEnd(part); i += 3) {
            var a = corner(mesh, i);
            sum.add(new Vector3d(corner(mesh, i + 1).sub(a).cross(corner(mesh, i + 2).sub(a))));
        }
        return sum.length() / 2;
    }

    private static double area(PhotonMesh mesh, boolean inside) {
        double sum = 0;
        for (int i = 0; i < mesh.indices().length; i += 3) {
            if (mesh.extraUv(MeshFracture.INSIDE_UV)[mesh.indices()[i] * 2] > 0.5f != inside) continue;
            var a = corner(mesh, i);
            sum += corner(mesh, i + 1).sub(a).cross(corner(mesh, i + 2).sub(a)).length() / 2;
        }
        return sum;
    }

    private static void box(PhotonMesh.Builder builder, Vector3f from, Vector3f to) {
        for (int axis = 0; axis < 3; axis++) for (int side = 0; side < 2; side++) {
            var corners = new float[4][];
            for (int k = 0; k < 4; k++) {
                int turned = side == 1 ? k : 3 - k;
                var p = new Vector3f();
                p.setComponent(axis, side == 1 ? to.get(axis) : from.get(axis));
                int a = (axis + 1) % 3, b = (axis + 2) % 3;
                p.setComponent(a, turned == 1 || turned == 2 ? to.get(a) : from.get(a));
                p.setComponent(b, turned > 1 ? to.get(b) : from.get(b));
                var n = new Vector3f();
                n.setComponent(axis, side == 1 ? 1 : -1);
                corners[k] = new float[]{p.x, p.y, p.z, p.get(a), p.get(b), n.x, n.y, n.z};
            }
            builder.quad(corners[0], corners[1], corners[2], corners[3], 1);
        }
    }

    private static PhotonMesh boxes(Vector3f... corners) {
        var builder = new PhotonMesh.Builder();
        for (int i = 0; i < corners.length; i += 2) box(builder, corners[i], corners[i + 1]);
        return builder.build();
    }

    private static final PhotonMesh CUBE = boxes(new Vector3f(-0.5f), new Vector3f(0.5f));

    private static void sound(TestContext ctx, String what, PhotonMesh broken, double volume) {
        double sum = 0, least = Double.MAX_VALUE, open = 0;
        for (int part = 0; part < broken.submeshCount(); part++) {
            double own = volume(broken, part);
            sum += own;
            least = Math.min(least, own);
            open = Math.max(open, open(broken, part));
        }
        near(ctx, what + ": nothing is lost", volume, sum, volume * 1e-3);
        near(ctx, what + ": every piece is closed", 0, open, 1e-3);
        ctx.check(what + ": and has its faces out", least > 0, "over 0", least);
    }

    private static void cube(TestContext ctx) {
        for (int seed = 0; seed < 6; seed++) {
            var broken = cut(CUBE, 60, seed);
            ctx.check("as many as asked for, seed " + seed, broken.submeshCount() == 60, 60, broken.submeshCount());
            sound(ctx, "seed " + seed, broken, 1);
            near(ctx, "the outside is what it was, seed " + seed, 6, area(broken, false), 1e-3);
        }
        var one = cut(CUBE, 1, 3);
        near(ctx, "one piece is the whole", 6, area(one, false) + area(one, true), 1e-5);
        var pieces = MeshPieces.of(cut(CUBE, 60, 1));
        var mesh = pieces.mesh();
        double most = 0;
        for (int i = 0; i < mesh.geometry().length; i += PhotonMesh.FLOATS_PER_GEOMETRY) {
            for (int c = 0; c < 3; c++) most = Math.max(most, Math.abs(mesh.geometry()[i + c]));
        }
        near(ctx, "each fills a box of size one", 0.5, most, 1e-4);
        double room = pieces.pieces().stream().mapToDouble(piece -> piece.box().x * piece.box().y * piece.box().z).sum();
        ctx.check("boxes that fit", room < 2.6, "under 2.6 of 1", room);
        ctx.check("all of them have neighbours", pieces.pieces().stream().allMatch(piece -> piece.bonds().length > 1), "2 or more",
                pieces.pieces().stream().mapToInt(piece -> piece.bonds().length).min().orElse(0));
        ctx.check("bonds go both ways", pieces.pieces().stream().allMatch(piece -> {
            int own = pieces.pieces().indexOf(piece);
            for (int other : piece.bonds()) {
                boolean back = false;
                for (int third : pieces.pieces().get(other).bonds()) back |= third == own;
                if (!back) return false;
            }
            return true;
        }));
        long bottom = pieces.pieces().stream().filter(MeshPieces.Piece::bottom).count();
        ctx.check("some stand on the ground", bottom > 5 && bottom < 40, "5 to 40", bottom);
    }

    private static void shapes(TestContext ctx) {
        // an L, touching boxes, one through the other, a frame with a hole
        var corner = boxes(new Vector3f(0, 0, 0), new Vector3f(2, 1, 1), new Vector3f(0, 1, 0), new Vector3f(1, 3, 1));
        sound(ctx, "two on each other", cut(corner, 40, 1), 4);
        var cross = boxes(new Vector3f(-1.5f, -0.4f, -0.4f), new Vector3f(1.5f, 0.4f, 0.4f), new Vector3f(-0.3f, -1.5f, -0.3f), new Vector3f(0.3f, 1.5f, 0.3f));
        var broken = cut(cross, 50, 2);
        double open = 0;
        for (int part = 0; part < broken.submeshCount(); part++) open = Math.max(open, open(broken, part));
        ctx.check("one through the other gives pieces", broken.submeshCount() >= 50, "50 or more", broken.submeshCount());
        near(ctx, "the outside of both is what it was", 2 * (0.64 + 2 * 2.4) + 2 * (0.36 + 2 * 1.8), area(broken, false), 1e-2);
        ctx.log("crossing boxes: open by " + open);
        var frame = boxes(new Vector3f(-2, -2, 0), new Vector3f(2, -1, 1), new Vector3f(-2, 1, 0), new Vector3f(2, 2, 1),
                new Vector3f(-2, -1, 0), new Vector3f(-1, 1, 1), new Vector3f(1, -1, 0), new Vector3f(2, 1, 1));
        sound(ctx, "a frame", cut(frame, 30, 3), 12);
        ctx.check("what is on both sides of the hole is apart", cut(frame, 6, 3).submeshCount() >= 6, "6 or more", cut(frame, 6, 3).submeshCount());
        long begin = System.nanoTime();
        cut(corner, 300, 9);
        ctx.log("300 pieces take ms " + (System.nanoTime() - begin) / 1e6);
    }

    private static VfxSim sim(int capacity, IModelSource model, Consumer<VFXSystemBuilder> build) {
        return VfxSim.keeping(graph -> {
            var system = graph.system().capacity(capacity).world();
            system.spawn(SpawnBurstBlock.class).input("count", capacity);
            system.start(PositionPieceBlock.class).input("mesh", new MeshValue(model));
            build.accept(system);
            // read, so that it is kept
            var mass = system.graph().node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "mass");
            system.graph().connect(mass.model(), GetAttributeNode.VALUE, system.updater().block(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "customData0.x").model(), "value");
            system.output(MeshOutputContext.class).option(MeshOutputContext.MESH_BY, MeshOutputContext.PIECE);
        });
    }

    private static Quaternionf turn(Particle p) {
        return new Quaternionf(p.get("orientation", 0), p.get("orientation", 1), p.get("orientation", 2), p.get("orientation", 3));
    }

    private static Vector3f vector(Particle p, String name) {
        return new Vector3f(p.get(name, 0), p.get(name, 1), p.get(name, 2));
    }

    /** How far the corners of the pieces, drawn the way an output does, are from those of the mesh. */
    private static double apart(List<Particle> particles, PhotonMesh whole, Matrix4f place) {
        var pieces = MeshPieces.of(whole);
        double most = 0;
        for (var p : particles) {
            int part = (int) p.get("meshIndex");
            var piece = pieces.pieces().get(part);
            for (int i = 0; i < piece.indexCount(); i++) {
                var drawn = turn(p).transform(corner(pieces.mesh(), piece.firstIndex() + i).mul(vector(p, "scale")).mul(p.get("size"))).add(vector(p, "position"));
                most = Math.max(most, drawn.distance(place.transformPosition(corner(whole, whole.submeshIndexStart(part) + i))));
            }
        }
        return most;
    }

    /** What is asked of it that nobody should ask. */
    private static void odd(TestContext ctx) {
        var builder = new PhotonMesh.Builder();
        for (int i = 0; i < 3; i++) builder.vertex(1, 2, 3, 0, 0, 0, 1, 0, 1);
        builder.triangle(0, 1, 2);
        ctx.check("nothing but a point", cut(builder.build(), 5, 1).isEmpty());

        // tiny, the blocks are huge next to it
        var blocks = new BrokenModelSource(new BlocksModelSource(new Vector3i(3), new Vector3i(0, -3, 0)), 12);
        long begin = System.nanoTime();
        var mesh = blocks.taken(new IModelSource.Moment(ctx.level(), null, ground(), new Matrix4f().scale(0.001f), 0)).getMesh();
        double ms = (System.nanoTime() - begin) / 1e6;
        ctx.check("in an effect a thousandth the size", !mesh.isEmpty() && ms < 5000, "under 5 s", ms);

        var wide = new BlocksModelSource(new Vector3i(100, 1, 100), new Vector3i(0, -1, 0)).taken(new IModelSource.Moment(ctx.level(), null, ground(), new Matrix4f(), 0)).getMesh();
        float low = Float.MAX_VALUE, high = -Float.MAX_VALUE;
        for (int i = 0; i < wide.indices().length; i++) {
            low = Math.min(low, corner(wide, i).x);
            high = Math.max(high, corner(wide, i).x);
        }
        ctx.check("too many blocks: those around it", !wide.isEmpty() && low < -4 && high > 4, "on both sides", low + " to " + high);

        var source = new BrokenModelSource(new BlocksModelSource(Blocks.SAND.defaultBlockState()), 7).setInside(Blocks.MAGMA_BLOCK.defaultBlockState(), 0.5f);
        try {
            var saved = source.serializeWrapper().toString();
            ctx.check("both blocks are saved", saved.contains("minecraft:sand") && saved.contains("minecraft:magma_block"), "both", saved);
            var without = TagParser.parseTag(saved.replace("minecraft:sand", "gone:sand").replace("minecraft:magma_block", "gone:magma"));
            ctx.check("of a mod that is gone", IModelSource.deserializeWrapper(without) instanceof BrokenModelSource read && read.pieces() == 7
                    && read.source().equals(new BlocksModelSource()), "stone in 7", IModelSource.deserializeWrapper(without));
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }

        var first = new WeakReference<>(source.setSeed(-1).getMesh());
        for (int seed = 0; seed < 40; seed++) source.setSeed(seed).getMesh();
        for (int i = 0; i < 20 && first.get() != null; i++) System.gc();
        ctx.check("one of long ago is let go", first.get() == null);
        ctx.check("the last is there", source.getMesh() == source.getMesh());
    }

    private static void placed(TestContext ctx) {
        var lion = new JsonModelSource(Photon.id("vfx/lion")).getMesh();
        sound(ctx, "a statue", new BrokenModelSource(new JsonModelSource(Photon.id("vfx/lion")), 640).setSeed(3).setUneven(0.35f).setInside(BrokenModelSource.Inside.Block, 0.7f).getMesh(), volume(lion, 0));
        placed(ctx, new BrokenModelSource(new BlocksModelSource(Blocks.STONE.defaultBlockState()), 48).setSeed(4));
        placed(ctx, new BrokenModelSource(new JsonModelSource(Photon.id("vfx/lion")), 640).setSeed(3).setUneven(0.35f).setInside(Blocks.STONE.defaultBlockState(), 0.7f));
    }

    private static void placed(TestContext ctx, BrokenModelSource model) {
        int count = model.getMesh().submeshCount();
        for (var place : List.of(new Matrix4f(), new Matrix4f().translate(3, 1, -2).rotateXYZ(0.4f, 1.1f, -0.3f).scale(2))) {
            try (var sim = sim(count + 20, model, system -> { }).at(place, new Vector3d())) {
                var particles = sim.run(VfxSim.STEP).particles();
                near(ctx, "one for each piece", count, particles.size(), 0);
                near(ctx, "all where they belong", 0, apart(particles, model.getMesh(), place), 2e-5 * 60);
            }
        }
    }

    /** As many are born as the mesh has pieces, by the node that says so. */
    private static void counted(TestContext ctx) {
        for (int pieces : new int[]{7, 90}) {
            var model = new BrokenModelSource(new BlocksModelSource(Blocks.STONE.defaultBlockState()), pieces);
            try (var sim = VfxSim.keeping(graph -> {
                var system = graph.system().capacity(200);
                var info = graph.node(MeshInfoNode.class).input("mesh", new MeshValue(model));
                graph.connect(info.model(), MeshInfoNode.PIECES, system.spawn(SpawnBurstBlock.class).model(), "count");
                system.output(QuadOutputContext.class);
            })) {
                near(ctx, "one for each of " + pieces, model.getMesh().submeshCount(), sim.run(VfxSim.STEP).particles().size(), 0);
            }
        }
    }

    /** An output asks for the light at a place in the world, whatever space the systems after its own are in. */
    private static void lit(TestContext ctx) {
        for (boolean world : new boolean[]{true, false}) {
            var graph = new VFXGraph();
            for (int i = 0; i < 2; i++) {
                var system = graph.system();
                if (world == (i == 0)) system.world();
                system.spawn(SpawnBurstBlock.class);
                system.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
            }
            var systems = VFXProgram.build(graph).compiled().systems();
            for (int i = 0; i < 2; i++) {
                boolean own = systems.get(i).space() == VFXSpace.WORLD;
                ctx.check("system " + i + " looks at its own place", systems.get(i).outputs().getFirst().kernel().glsl().contains("#define PV_WORLD_POSITION p_position\n") == own, own, !own);
            }
        }
    }

    /** Patches of texels: together they cover the whole surface, no place of it twice. */
    private static void patches(TestContext ctx) {
        for (int across : new int[]{1, 3, 4}) {
            int each = Mth.positiveCeilDiv(16, across);
            var particles = patches(new BlocksModelSource(Blocks.STONE.defaultBlockState()), across);
            var what = across + " across: ";
            near(ctx, what + "how many", 6 * each * each, particles.size(), 0);
            ctx.check(what + "the node says so", particles.stream().allMatch(p -> p.get("customData0") == 6 * each * each), 6 * each * each, particles.getFirst().get("customData0"));
            var covered = new int[6][16 * 16];
            for (var p : particles) {
                var at = vector(p, "position");
                int axis = at.maxComponent(), face = axis * 2 + (at.get(axis) > 0 ? 1 : 0);
                var turned = turn(p);
                var half = turned.transform(new Vector3f(p.get("size") / 2, p.get("size") * p.get("scale", 1) / 2, 0)).absolute();
                int a = axis == 0 ? 1 : 0, b = axis == 2 ? 1 : 2;
                for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) {
                    if (Math.abs((x + 0.5f) / 16 - 0.5f - at.get(a)) < half.get(a) && Math.abs((y + 0.5f) / 16 - 0.5f - at.get(b)) < half.get(b)) covered[face][y * 16 + x]++;
                }
            }
            ctx.check(what + "each place once", Arrays.stream(covered).flatMapToInt(Arrays::stream).allMatch(n -> n == 1), "1", Arrays.stream(covered).flatMapToInt(Arrays::stream).summaryStatistics());
        }
        var golem = new EntityModelSource(EntityModelSource.Whose.Nobody, 0, EntityType.IRON_GOLEM);
        double whole = patches(golem, 1).stream().mapToDouble(p -> p.get("size") * p.get("size") * p.get("scale", 1)).sum();
        near(ctx, "as much of a creature", whole, patches(golem, 4).stream().mapToDouble(p -> p.get("size") * p.get("size") * p.get("scale", 1)).sum(), whole * 0.02);
        for (int channel = 0; channel < 3; channel++) {
            near(ctx, "the same mean color " + channel, mean(patches(golem, 1), channel), mean(patches(golem, 4), channel), 0.01);
        }
    }

    /** Of a channel of their color, by how large they are. */
    private static double mean(List<Particle> particles, int channel) {
        double sum = 0, all = 0;
        for (var p : particles) {
            double area = p.get("size") * p.get("size") * p.get("scale", 1);
            sum += p.get("color", channel) * area;
            all += area;
        }
        return sum / all;
    }

    private static List<Particle> patches(IModelSource model, int across) {
        try (var sim = VfxSim.keeping(graph -> {
            var system = graph.system().capacity(8192);
            var info = graph.node(MeshInfoNode.class).option(MeshSurfaceData.ACROSS, across).input("mesh", new MeshValue(model));
            graph.connect(info.model(), "texels", system.spawn(SpawnBurstBlock.class).model(), "count");
            graph.connect(info.model(), "texels", system.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "customData0").model(), "value");
            system.start(PositionMeshBlock.class).option(PositionMeshBlock.PLACE, MeshSurfaceData.TEXEL).option(MeshSurfaceData.ACROSS, across).option(Sampling.OPTION, Sampling.SEQUENCE)
                    .option(PositionMeshBlock.LIE, true).option(PositionMeshBlock.COLOR, true).input("mesh", new MeshValue(model));
            system.output(QuadOutputContext.class);
        })) {
            return sim.run(VfxSim.STEP).particles();
        }
    }

    private static void holds(TestContext ctx) {
        for (var step : STEPS) for (var stands : List.of(HoldTogetherBlock.BOTTOM, HoldTogetherBlock.TOP, HoldTogetherBlock.BOTH, HoldTogetherBlock.NOTHING)) {
            var model = new BrokenModelSource(new BlocksModelSource(Blocks.STONE.defaultBlockState()), 80).setSeed(2);
            int count = model.getMesh().submeshCount();
            // a slice out of the middle comes loose after a quarter of a second
            try (var sim = sim(count, model, system -> {
                system.update(GravityBlock.class);
                system.start(SetAttributeBlock.Angle.class).input("value", new Vector3f(10, 20, 30));
                system.start(SetAttributeBlock.AngularVelocity.class).input("value", new Vector3f(90, 0, 0));
                var hold = system.update(HoldTogetherBlock.class).option(HoldTogetherBlock.STANDS, stands).input("velocity", new Vector3f(1, 0, 0));
                var graph = system.graph();
                var slice = graph.node(ShapeDistanceNode.class).option(ShapePorts.OPTION, VFXShapes.BOX.id()).input("size", new Vector3f(3, 0.6f, 3));
                var here = graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "position");
                graph.connect(here.model(), GetAttributeNode.VALUE, slice.model(), "position");
                var within = graph.node(CompareNode.class).option("op", "less").input("b", 0f);
                graph.connect(slice.model(), "distance", within.model(), "a");
                var later = graph.node(CompareNode.class).option("op", "less").input("a", 0.25f);
                graph.connect(graph.node(EffectTimeNode.class).model(), "time", later.model(), "b");
                var both = graph.node(AndNode.class);
                graph.connect(within.model(), "out", both.model(), "a");
                graph.connect(later.model(), "out", both.model(), "b");
                graph.connect(both.model(), "out", hold.model(), "loosen");
            }).step(step)) {
                var before = sim.run(0.2).particles();
                near(ctx, stands + ": all hold" + at(step), 0, apart(before, model.getMesh(), new Matrix4f()), 2e-3);
                ctx.check(stands + ": none is loose" + at(step), max(before, p -> p.get("sinceRelease")) < 0, "under 0", max(before, p -> p.get("sinceRelease")));
                near(ctx, stands + ": and none gets older" + at(step), 0, max(before, p -> p.get("age")), 0);
                var after = sim.run(1.8).particles();
                var pieces = MeshPieces.of(model.getMesh()).pieces();
                var hangs = hanging(pieces, stands);
                double wrong = 0, moved = 0, off = 0, turned = 0, still = 0;
                for (var p : after) {
                    var middle = pieces.get((int) p.get("meshIndex")).middle();
                    boolean held = p.get("sinceRelease") < 0;
                    if (held != hangs.contains((int) p.get("meshIndex"))) wrong++;
                    if (held) moved = Math.max(moved, middle.distance(vector(p, "position")));
                    else off = Math.max(off, Math.abs(p.get("position", 0) - middle.x - p.get("sinceRelease")));
                    if (held) turned = Math.max(turned, Math.abs(p.get("angle", 0) - 10));
                    else still = Math.max(still, Math.abs(p.get("angle", 0) - 10 - 90 * p.get("sinceRelease")));
                }
                ctx.log(stands + at(step) + ": still held " + after.stream().filter(p -> p.get("sinceRelease") < 0).count() + " of " + count + ", should be " + hangs.size());
                near(ctx, stands + ": what still hangs on something stays" + at(step), 0, wrong, 0);
                near(ctx, stands + ": and does not move" + at(step), 0, moved, 1e-5);
                near(ctx, stands + ": nor turn" + at(step), 0, turned, 1e-4);
                near(ctx, stands + ": the others go their way" + at(step), 0, off, 0.06);
                near(ctx, stands + ": and turn" + at(step), 0, still, 90 * 0.06);
            }
        }
    }

    /** Without the slice, those with a way from neighbour to neighbour to one that stands. */
    private static Set<Integer> hanging(List<MeshPieces.Piece> pieces, String stands) {
        var left = new HashSet<Integer>();
        for (int i = 0; i < pieces.size(); i++) if (Math.abs(pieces.get(i).middle().y) >= 0.3f) left.add(i);
        if (stands.equals(HoldTogetherBlock.NOTHING)) return left;
        var hanging = new HashSet<Integer>();
        for (int i : left) {
            if (pieces.get(i).bottom() && !stands.equals(HoldTogetherBlock.TOP) || pieces.get(i).top() && !stands.equals(HoldTogetherBlock.BOTTOM)) hanging.add(i);
        }
        for (boolean more = true; more; ) {
            more = false;
            for (int i : List.copyOf(hanging)) for (int other : pieces.get(i).bonds()) more |= left.contains(other) && hanging.add(other);
        }
        return hanging;
    }

    private static String at(double step) {
        return ", " + Math.round(1 / step) + " a second";
    }

    private static void nearest(TestContext ctx) {
        for (int marks : new int[]{40, 0}) try (var sim = VfxSim.keeping(graph -> {
            var targets = graph.system().named("marks").capacity(64);
            targets.spawn(SpawnBurstBlock.class).input("count", (float) marks);
            targets.start(SetAttributeBlock.Position.class).between(new Vector3f(-2), new Vector3f(2));
            targets.start(SetAttributeBlock.Size.class).between(0.1f, 2f);
            targets.output(QuadOutputContext.class);
            var seekers = graph.system().capacity(500).world();
            seekers.spawn(SpawnBurstBlock.class).input("count", 500f);
            seekers.start(SetAttributeBlock.Position.class).between(new Vector3f(-3), new Vector3f(3));
            var here = graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "position");
            var found = graph.node(OtherParticleNode.class).option(OtherParticleNode.SYSTEM, "marks").option(OtherParticleNode.BY, OtherParticleNode.NEAREST)
                    .option(AttributeOption.ATTRIBUTE, "size");
            graph.connect(here.model(), GetAttributeNode.VALUE, found.model(), "position");
            graph.connect(found.model(), "value", seekers.update(SetAttributeBlock.Size.class).model(), "value");
            graph.connect(found.model(), "distance", seekers.update(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "mass").model(), "value");
            seekers.output(QuadOutputContext.class);
        }).at(new Matrix4f().translate(1, 2, 3).rotateY(1), new Vector3d())) {
            var seekers = sim.run(0.2).particles(1);
            var there = sim.particles(0);
            double worst = 0, size = 0;
            for (var p : seekers) {
                double least = 1e9, wide = 1;
                for (var mark : there) {
                    var at = new Matrix4f().translate(1, 2, 3).rotateY(1).transformPosition(vector(mark, "position"));
                    double away = at.distance(vector(p, "position"));
                    if (away >= least) continue;
                    least = away;
                    wide = mark.get("size");
                }
                worst = Math.max(worst, Math.abs(least - p.get("mass")) / least);
                size = Math.max(size, Math.abs(wide - p.get("size")));
            }
            near(ctx, "how far the nearest of " + marks + " is", 0, worst, 1e-4);
            if (marks > 0) near(ctx, "and what it has", 0, size, 1e-5);
        }
    }

    /** On top of the ground of the site. */
    private static Vector3d ground() {
        var origin = ORIGIN.get();
        return new Vector3d(origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5);
    }

    private static void world(TestContext ctx) {
        var model = new BrokenModelSource(new BlocksModelSource(new Vector3i(2, 3, 1), new Vector3i(5, 0, 5)), 40);
        var lent = new Vector3d(ground());
        try (var sim = sim(200, model, system -> { }).in(ctx.level(), lent)) {
            var particles = sim.run(VfxSim.STEP).particles();
            ctx.check("a column and a slab in pieces", particles.size() >= 40, "40 or more", particles.size());
            near(ctx, "the average weighs one", 1, VfxSim.mean(particles, p -> p.get("mass")), 1e-3);
            near(ctx, "from their ground", 0, min(particles, p -> reach(p, model, sim).x), 1e-3);
            near(ctx, "to their top", 3, max(particles, p -> reach(p, model, sim).y), 1e-3);
            near(ctx, "beside the effect", 4.5, min(particles, p -> p.get("position", 0) - p.get("size") / 2), 0.4);
        }
    }

    /** Pieces of a creature lie where it stands, turned as it is, however the effect is. */
    private static void creature(TestContext ctx) {
        var villager = Objects.requireNonNull(EntityType.VILLAGER.create(Objects.requireNonNull(ctx.level())));
        villager.moveTo(ORIGIN.get().getX() + 2.3, ORIGIN.get().getY() + 1, ORIGIN.get().getZ() - 1.6, 70, 0);
        var model = new BrokenModelSource(new EntityModelSource(EntityModelSource.Whose.Owner, 0, EntityType.PIG), 60);
        for (var place : List.of(new Matrix4f(), new Matrix4f().translate(3, 1, -2).rotateXYZ(0.4f, 1.1f, -0.3f).scale(2))) {
            try (var sim = sim(300, model, system -> { }).in(VfxEntityModelsScenario.host(ctx.level(), villager), new Vector3d(ground())).at(place, new Vector3d(ground()))) {
                var particles = sim.run(VfxSim.STEP).particles();
                ctx.check("in pieces", particles.size() >= 60, "60 or more", particles.size());
                var feet = villager.position();
                var from = new Vector3d(1e9);
                var to = new Vector3d(-1e9);
                for (var p : particles) {
                    var at = new Vector3d(ground()).add(vector(p, "position")).sub(feet.x, feet.y, feet.z);
                    from.min(at);
                    to.max(at);
                }
                near(ctx, "from its feet", 0.1, from.y, 0.1);
                near(ctx, "to its head", 1.85, to.y, 0.15);
                near(ctx, "around it", 0, Math.max(Math.abs(from.x + to.x), Math.abs(from.z + to.z)) / 2, 0.15);
                ctx.check("as wide as it is", to.x - from.x < 1.1 && to.z - from.z < 1.1, "under 1.1", Math.max(to.x - from.x, to.z - from.z));
            }
        }
    }

    private static final Matrix4f SEEN = new Matrix4f();
    private static final Vector3d EYE = new Vector3d();
    private static final Consumer<RenderLevelStageEvent> CAMERA = event -> {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        SEEN.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        var position = event.getCamera().getPosition();
        EYE.set(position.x, position.y, position.z);
    };

    private static void hole(TestContext ctx, float bending) {
        VfxTest.stop();
        VfxTest.play(ctx, ORIGIN.get().above(4), VfxTest.emitter(VfxTest.graph("hole_" + bending, graph -> {
            var system = graph.system().capacity(1);
            system.spawn(SpawnBurstBlock.class).input("count", 1f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            system.start(SetAttributeBlock.Size.class).input("value", 8f);
            var output = system.output(MeshOutputContext.class);
            output.block(BlackHoleLookBlock.class).input("horizon", 0.05f).input("bending", bending).input("density", 0f);
            ctx.check("the look comes with the block", ((OutputContext) VFXContext.of(output.model())).look().equals(BlackHoleLookBlock.look()));
        })));
    }

    /** How wide the dark is that it leaves in the picture, next to what straight lines that miss it by {@code misses} horizons leave. */
    private static void shadow(TestContext ctx, double misses, boolean ring) {
        var middle = VfxTest.playing().getWorldPosition(new Vector3d()).sub(EYE);
        var far = middle.length() / 0.4;
        var speed = ring ? 1 / Math.sqrt(1 - misses * misses / Math.pow(far, 3)) : 1;
        try (var image = Screenshot.takeScreenshot(ctx.mc().getMainRenderTarget())) {
            var at = SEEN.transformProject(new Vector3f((float) middle.x, (float) middle.y, (float) middle.z));
            int x = Math.round((at.x + 1) / 2 * image.getWidth()), y = Math.round((1 - at.y) / 2 * image.getHeight());
            int from = x, to = x;
            while (bright(image, from, y) < 60) from--;
            while (bright(image, to, y) < 60) to++;
            var wide = 2 * Math.tan(Math.asin(misses / speed / far)) * SEEN.getColumn(0, new Vector4f()).length() * image.getWidth() / 2;
            near(ctx, "how wide the shadow is, in pixels", wide, to - from - 1, wide * 0.03);
            near(ctx, "even on both sides", x, (from + to) / 2.0, 2);
            if (ring) ctx.check("a ring of light around it", bright(image, from - 2, y) > 180, "over 180", bright(image, from - 2, y));
        }
    }

    private static int bright(NativeImage image, int x, int y) {
        int color = image.getPixelRGBA(x, y);
        return Math.max(color & 255, Math.max(color >> 8 & 255, color >> 16 & 255));
    }

    /** The heights of its lowest and highest corner. */
    private static Vector2d reach(Particle p, IModelSource model, VfxSim sim) {
        var pieces = MeshPieces.of(sim.instance.taken(model).getMesh());
        var piece = pieces.pieces().get((int) p.get("meshIndex"));
        double low = 1e9, high = -1e9;
        for (int i = 0; i < piece.indexCount(); i++) {
            double y = turn(p).transform(corner(pieces.mesh(), piece.firstIndex() + i).mul(vector(p, "scale")).mul(p.get("size"))).y + p.get("position", 1);
            low = Math.min(low, y);
            high = Math.max(high, y);
        }
        return new Vector2d(low, high);
    }

    private static void falls(TestContext ctx) {
        for (var step : STEPS) {
            var model = new BrokenModelSource(new BlocksModelSource(Blocks.STONE.defaultBlockState()), 60).setSeed(5);
            try (var sim = sim(80, model, system -> {
                system.update(GravityBlock.class);
                system.update(CollideParticlesBlock.class).option(CollideParticlesBlock.BULK, true).input("strength", 0.6f).input("bounce", 0f);
                system.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.BOX).input("bounce", 0.15f).input("friction", 0.3f);
                system.update(SpinBlock.class).input("max", 200f).input("min", 0f);
                system.update(ComeToRestBlock.class);
            }).step(step).in(ctx.level(), ground().add(0, 2, 0))) {
                var before = sim.run(8).particles();
                near(ctx, "all are still there" + at(step), model.getMesh().submeshCount(), before.size(), 0);
                near(ctx, "none in the ground" + at(step), -2, min(before, p -> reach(p, model, sim).x), 0.02);
                double touching = before.stream().filter(p -> Math.abs(reach(p, model, sim).x + 2) < 0.02).count() / (double) before.size();
                ctx.check("most lie on it" + at(step), touching > 0.6, "over 0.6", touching);
                var places = new HashMap<Integer, Vector3f>();
                before.forEach(p -> places.put(p.slot(), vector(p, "position")));
                var after = sim.run(0.5).particles();
                var way = new ArrayList<Double>();
                for (var p : after) way.add((double) vector(p, "position").distance(places.get(p.slot())));
                way.sort(null);
                ctx.log("how far they still move in half a second" + at(step) + ": half of them " + way.get(way.size() / 2) + ", the worst " + way.getLast());
                ctx.check("and have come to rest" + at(step), way.get(way.size() * 9 / 10) < 0.01, "under 0.01", way.get(way.size() * 9 / 10));
            }
        }
    }
}
