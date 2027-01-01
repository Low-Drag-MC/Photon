package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.vfx.data.points.PlyFile;
import com.lowdragmc.photon.client.vfx.data.points.PointCloud;
import com.lowdragmc.photon.client.vfx.data.points.PointFile;
import com.lowdragmc.photon.client.vfx.data.points.PointsValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.ListItemNode;
import com.lowdragmc.photon.client.vfx.graph.operator.PointOfCloudNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Random;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Point clouds: what is read out of files, good and bad, and by a graph. */
final class VfxPointClouds {
    static final PointFile FITTED = new PointFile(Photon.id("points/azaleas.ply")), AS_IT_IS = new PointFile(Photon.id("points/azaleas.ply")), MISSING = new PointFile(Photon.id("points/none.ply"));
    private static final String HEADER = "ply\nformat %s 1.0\ncomment a scan\nelement vertex %d\n%send_header\n";
    private static final String PLACES = "property float x\nproperty float y\nproperty float z\n", COLORS = "property uchar red\nproperty uchar green\nproperty uchar blue\n";

    static {
        AS_IT_IS.setFits(false);
        AS_IT_IS.setShuffled(false);
    }

    private VfxPointClouds() {
    }

    private static byte[] text(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    private static String read(byte[] file) {
        try {
            var cloud = PlyFile.read(file);
            return cloud.count() + " " + place(cloud, cloud.count() - 1) + " " + Integer.toHexString(cloud.colors()[cloud.count() - 1]);
        } catch (PlyFile.Refused e) {
            return e.reason.getString();
        }
    }

    private static Vector3f place(PointCloud cloud, int point) {
        return new Vector3f(cloud.places()[point * 3], cloud.places()[point * 3 + 1], cloud.places()[point * 3 + 2]);
    }

    private static byte[] binary(ByteOrder order, boolean cut) {
        // a list before the points, and more about each than is asked for
        var header = text("ply\r\nformat " + (order == ByteOrder.LITTLE_ENDIAN ? "binary_little_endian" : "binary_big_endian") + " 1.0\r\nelement face 1\r\nproperty list uchar int vertex_indices\r\n"
                + "element vertex 3\r\nproperty double x\r\nproperty double y\r\nproperty double z\r\nproperty float nx\r\nproperty ushort red\r\nproperty ushort green\r\nproperty ushort blue\r\nend_header\r\n");
        var bytes = ByteBuffer.allocate(header.length + 13 + 3 * 34).order(order).put(header);
        bytes.put((byte) 3).putInt(0).putInt(1).putInt(2);
        for (int i = 0; i < 3; i++) {
            bytes.putDouble(i == 1 ? Double.NaN : i).putDouble(2).putDouble(-3).putFloat(0.5f).putShort((short) 65535).putShort((short) 0).putShort((short) 32768);
        }
        var file = new byte[bytes.capacity() - (cut ? 40 : 0)];
        bytes.get(0, file);
        return file;
    }

    private static void expect(TestContext ctx, String what, String expected, String actual) {
        ctx.check(what, expected.equals(actual), expected, actual);
    }

    static void reads(TestContext ctx) {
        expect(ctx, "text", "2 " + new Vector3f(4, 5, 6) + " ff0000ff", read(text(HEADER.formatted("ascii", 2, PLACES + COLORS) + "1 2 3 0 255 0\n4 5 6 255 0 0\n3 0 1 0\n")));
        expect(ctx, "without colours it is white", "1 " + new Vector3f(1, 2, 3) + " ffffffff", read(text(HEADER.formatted("ascii", 1, PLACES) + "1 2 3")));
        for (var order : new ByteOrder[]{ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN}) {
            expect(ctx, order + ", without what the scanner did not see", "2 " + new Vector3f(2, 2, -3) + " ff8000ff", read(binary(order, false)));
            expect(ctx, order + " that ends early", "The file ends at point 1 of 3", read(binary(order, true)));
        }
        var refused = Map.of("solid", "This is not a .ply file", "ply\nformat ascii 1.0\n", "The header of the file has no end",
                HEADER.formatted("ascii", 1, "property list uchar\n"), "Cannot read this line of the header: property list uchar",
                HEADER.formatted("latin", 1, PLACES), "Unknown format: latin", HEADER.formatted("ascii", 0, PLACES), "There are no points in it",
                HEADER.formatted("ascii", 2_000_000, PLACES), "2,000,000 points, but no more than 1,000,000 can be used",
                HEADER.formatted("ascii", 1, "property float x\nproperty float z\n") + "1 2", "The points have no y",
                HEADER.formatted("ascii", 1, PLACES) + "1 two 3", "Expected a number, found: two",
                HEADER.formatted("binary_little_endian", 1, "property half x\n" + PLACES) + "1234567890123456", "Unknown kind of number: half");
        refused.forEach((file, why) -> expect(ctx, why, why, read(text(file))));
        // whatever is broken, it is said and nothing else is thrown
        var luck = new Random(5);
        var whole = binary(ByteOrder.LITTLE_ENDIAN, false);
        for (int i = 0; i < 4000; i++) {
            var broken = whole.clone();
            for (int k = luck.nextInt(4); k >= 0; k--) broken[luck.nextInt(broken.length)] = (byte) luck.nextInt(256);
            read(broken);
        }
        expect(ctx, "a file that is not there", "There is no file photon:points/none.ply", MISSING.get().refused() == null ? "" : MISSING.get().refused().getString());
    }

    private static VfxSim shown(PointsValue cloud, String beyond, int from, int to, Vector3f size) {
        return VfxSim.keeping(graph -> show(graph, cloud, beyond, from, to, size));
    }

    static void show(VFXGraph graph, PointsValue cloud, String beyond, int from, int to, Vector3f size) {
        var system = graph.system().capacity(4096);
        system.spawn(SpawnBurstBlock.class).input("count", 2000f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
        var which = graph.node(RandomNode.class).option("type", "Int").input("min", from).input("max", to);
        var point = graph.node(PointOfCloudNode.class).option(ListItemNode.BEYOND, beyond).input("cloud", cloud).input("size", size).input("center", new Vector3f(0, 1, 0));
        graph.connect(which.model(), "value", point.model(), "index");
        graph.connect(which.model(), "value", own(system.start(SetAttributeBlock.Any.class), "which", "Int").model(), "value");
        graph.connect(point.model(), "count", own(system.start(SetAttributeBlock.Any.class), "many", "Int").model(), "value");
        graph.connect(point.model(), "found", own(system.start(SetAttributeBlock.Any.class), "there", "Bool").model(), "value");
        graph.connect(point.model(), "position", system.start(SetAttributeBlock.Position.class).model(), "value");
        graph.connect(point.model(), "color", system.start(SetAttributeBlock.Color.class).model(), "value");
        system.output(QuadOutputContext.class);
    }

    private static VFXSystemBuilder.Node own(VFXSystemBuilder.Node node, String name, String type) {
        return node.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, name).option(AttributeOption.TYPE, type);
    }

    static void shows(TestContext ctx) {
        var fitted = FITTED.get().cloud();
        ctx.check("it was read", fitted.count() > 30_000, "over 30000", fitted.count());
        ctx.check("a block long, on its foot", Math.abs(fitted.high().x - 0.5) < 1e-3 && Math.abs(fitted.low().x + 0.5) < 1e-3 && Math.abs(fitted.low().y) < 1e-6, "-0.5 to 0.5 and 0", fitted.low() + " " + fitted.high());
        var value = new PointsValue(FITTED);
        var size = new Vector3f(4, 2, 4);
        try (var sim = shown(value, ListItemNode.REPEAT, -50_000, 90_000, size).at(new Matrix4f().rotateY((float) Math.PI / 2), new Vector3d(3, 0, 0))) {
            var particles = sim.run(0.1).particles();
            near(ctx, "each at the point of its number, over and over", 0, VfxSim.max(particles, p -> {
                int which = Math.floorMod((int) p.get("custom_which"), fitted.count());
                var there = place(fitted, which).mul(size).add(0, 1, 0);
                return there.distance(p.get("position", 0), p.get("position", 1), p.get("position", 2));
            }), 1e-4);
            near(ctx, "in its colour", 0, VfxSim.max(particles, p -> {
                int color = fitted.colors()[Math.floorMod((int) p.get("custom_which"), fitted.count())];
                return new Vector4f((color & 255) / 255f, (color >> 8 & 255) / 255f, (color >> 16 & 255) / 255f, 1).distance(p.get("color", 0), p.get("color", 1), p.get("color", 2), p.get("color", 3));
            }), 0.005);
            near(ctx, "and knows how many there are", fitted.count(), VfxSim.max(particles, p -> p.get("custom_many")), 0);
        }
        try (var sim = shown(value, ListItemNode.NOTHING, -50_000, 90_000, size)) {
            var particles = sim.run(0.1).particles();
            near(ctx, "nothing before the first and after the last", 0, VfxSim.max(particles, p -> (p.get("custom_there") > 0) == (p.get("custom_which") >= 0 && p.get("custom_which") < fitted.count()) ? 0 : 1), 0);
        }
        try (var sim = shown(new PointsValue(MISSING), ListItemNode.REPEAT, 0, 10, size)) {
            near(ctx, "nothing where there is no file", 0, VfxSim.max(sim.run(0.1).particles(), p -> p.get("custom_there")), 0);
        }
        ctx.check("in blocks, as in the file", AS_IT_IS.get().cloud().high().x > 3, "over 3", AS_IT_IS.get().cloud().high().x);
    }

    private static void near(TestContext ctx, String what, double expected, double actual, double tolerance) {
        ctx.check(what, Math.abs(expected - actual) <= tolerance, expected, actual);
    }
}
