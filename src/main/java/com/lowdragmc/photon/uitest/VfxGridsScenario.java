package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.GridChoices;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AddToGridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FlowAlongBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KeepVolumeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShallowWaterBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpreadBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SwirlBlock;
import com.lowdragmc.photon.client.vfx.graph.block.WavesBlock;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CellNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridChangeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GridValueNode;
import com.lowdragmc.photon.client.vfx.graph.operator.IterationNode;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntToDoubleFunction;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11C;

/** Emitters that are grids, against the same worked out here. */
@LDLRegisterClient(name = "vfx_grids", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxGridsScenario implements UIScenario {
    private static final float STEP = 0.05f;
    private static final int X = 7, Y = 4, Z = 5;
    private static final Vector3f SIZE = new Vector3f(3.5f, 4, 10);
    private static final Vector3f CELL = new Vector3f(0.5f, 1, 2);
    private static final String SEEDED = "a = fract(sin(float(number) * 12.9898) * 437.5) - 0.3; velocity = fract(sin(vec3(number, number + 100, number + 200) * 7.13) * 91.7) - 0.5;";

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no error so far", ctx -> VfxTest.glError())
                .step("where cells are", VfxGridsScenario::places)
                .step("cells read each other", VfxGridsScenario::neighbours)
                .step("particles read a grid", VfxGridsScenario::readBy)
                .step("particles leave something in a grid", VfxGridsScenario::deposits)
                .step("a grid in the world moves on", VfxGridsScenario::moving)
                .step("which iteration it is", VfxGridsScenario::iterations)
                .step("carried by a flow", VfxGridsScenario::flow)
                .step("volume is kept", VfxGridsScenario::volume)
                .step("around obstacles", VfxGridsScenario::obstacles)
                .step("cells that swell", VfxGridsScenario::swelling)
                .step("waves", VfxGridsScenario::waves)
                .step("shallow water", VfxGridsScenario::shallow)
                .step("deep water", VfxGridsScenario::deep)
                .step("uneven steps", VfxGridsScenario::uneven)
                .step("spreading and swirling", VfxGridsScenario::spread)
                .step("the end of an effect", VfxGridsScenario::end)
                .step("mistakes", VfxGridsScenario::mistakes)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static VFXSystemBuilder grid(VFXGraph graph) {
        return graph.system().named("grid").grid(X, Y, Z, SIZE);
    }

    private static void seed(VFXSystemBuilder grid, String code) {
        var graph = grid.graph();
        var block = grid.start(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("number:INT", "a:FLOAT velocity:VEC3", code));
        graph.connect(graph.node(CellNode.class).model(), "number", block.model(), "number");
    }

    private static VFXSystemBuilder.Node value(VFXGraph graph, String system, String attribute) {
        return attributed(graph.node(GridValueNode.class).option(SystemReference.SYSTEM, system), attribute);
    }

    private static VFXSystemBuilder.Node attributed(VFXSystemBuilder.Node node, String attribute) {
        if (!attribute.equals("a")) return node.option(AttributeOption.ATTRIBUTE, attribute);
        return node.option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, "a").option(AttributeOption.TYPE, "Float");
    }

    /** Every step, {@code into} takes what the node gives. */
    private static void store(VFXSystemBuilder system, VFXSystemBuilder.Node node, String port, String type, String into) {
        var graph = system.graph();
        var block = system.update(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("got:" + type, into + ":VEC4",
                into + switch (type) {
                    case "FLOAT" -> " = vec4(got);";
                    case "VEC3" -> ".xyz = got;";
                    default -> " = vec4(float(got));";
                }));
        graph.connect(node.model(), port, block.model(), "got");
    }

    private static int number(int x, int y, int z) {
        return x + (y + z * Y) * X;
    }

    private static Vector3f vector(Particle p, String attribute) {
        return new Vector3f(p.get(attribute, 0), p.get(attribute, 1), p.get(attribute, 2));
    }

    private static Vector3f place(int number) {
        return new Vector3f(number % X + 0.5f, number / X % Y + 0.5f, number / (X * Y) + 0.5f).mul(CELL).sub(new Vector3f(SIZE).div(2));
    }

    private static void near(TestContext ctx, String what, double expected, double got, double within) {
        ctx.check(what, Math.abs(expected - got) <= within, expected, got);
    }

    /** The largest difference between what the cells have and what they should. */
    private static double off(List<Particle> cells, String attribute, int component, IntToDoubleFunction expected) {
        double most = 0;
        for (int i = 0; i < cells.size(); i++) most = Math.max(most, Math.abs(cells.get(i).get(attribute, component) - expected.applyAsDouble(i)));
        return most;
    }

    private static void places(TestContext ctx) {
        for (var space : VFXSpace.values()) {
            try (var sim = new VfxSim(graph -> {
                var grid = grid(graph);
                if (space == VFXSpace.WORLD) grid.world();
                var cell = graph.node(CellNode.class);
                store(grid, cell, "cell", "VEC3", "customData0");
                store(grid, cell, "fraction", "VEC3", "customData1");
                store(grid, cell, "cellSize", "VEC3", "customData2");
                store(grid, cell, "number", "INT", "customData3");
                grid.output(QuadOutputContext.class);
            })) {
                sim.at(new Matrix4f().translate(3, 1, 0), new Vector3d(1000, 64, -1000));
                for (int steps : new int[]{1, 30}) {
                    var what = space + " after " + steps + ": ";
                    var cells = sim.run(steps * STEP).particles();
                    near(ctx, what + "all of them", X * Y * Z, cells.size(), 0);
                    for (int i = 0; i < cells.size(); i++) ctx.require(what + "in order", cells.get(i).slot() == i);
                    var middle = space == VFXSpace.WORLD ? new Vector3f(3, 1, 0) : new Vector3f();
                    for (int c = 0; c < 3; c++) {
                        int axis = c;
                        near(ctx, what + "where they are", 0, off(cells, "position", c, i -> place(i).add(middle).get(axis)), 1e-5);
                        near(ctx, what + "the cell", 0, off(cells, "customData0", c, i -> new int[]{i % X, i / X % Y, i / (X * Y)}[axis]), 0);
                        near(ctx, what + "how far through the box", 0, off(cells, "customData1", c, i -> (place(i).get(axis) + SIZE.get(axis) / 2) / SIZE.get(axis)), 1e-5);
                        near(ctx, what + "its size", 0, off(cells, "customData2", c, i -> CELL.get(axis)), 1e-6);
                    }
                    near(ctx, what + "its number", 0, off(cells, "customData3", 0, i -> i), 0);
                }
            }
        }
    }

    private static double cell(List<Particle> cells, String attribute, int component, int x, int y, int z, String border) {
        if (border.equals(GridChoices.EDGE)) {
            x = Math.clamp(x, 0, X - 1);
            y = Math.clamp(y, 0, Y - 1);
            z = Math.clamp(z, 0, Z - 1);
        } else if (border.equals(GridChoices.REPEAT)) {
            x = Math.floorMod(x, X);
            y = Math.floorMod(y, Y);
            z = Math.floorMod(z, Z);
        } else if (x < 0 || y < 0 || z < 0 || x >= X || y >= Y || z >= Z) return 0;
        return cells.get(number(x, y, z)).get(attribute, component);
    }

    /** @param at counted in cells from the corner */
    private static double smooth(List<Particle> cells, String attribute, int component, double x, double y, double z, String border) {
        int lx = (int) Math.floor(x - 0.5), ly = (int) Math.floor(y - 0.5), lz = (int) Math.floor(z - 0.5);
        double sum = 0;
        for (int i = 0; i < 8; i++) {
            double wx = x - 0.5 - lx, wy = y - 0.5 - ly, wz = z - 0.5 - lz;
            double weight = ((i & 1) == 0 ? 1 - wx : wx) * ((i & 2) == 0 ? 1 - wy : wy) * ((i & 4) == 0 ? 1 - wz : wz);
            sum += weight * cell(cells, attribute, component, lx + (i & 1), ly + (i >> 1 & 1), lz + (i >> 2 & 1), border);
        }
        return sum;
    }

    private static void neighbours(TestContext ctx) {
        for (var border : GridChoices.BORDERS) {
            try (var sim = new VfxSim(graph -> {
                var grid = grid(graph);
                seed(grid, SEEDED);
                store(grid, value(graph, "", "a").option(GridValueNode.AT, GridValueNode.CELL).option(GridChoices.BORDER, border)
                        .input("offset", new Vector3f(1, -2, 9)), "value", "FLOAT", "customData0");
                store(grid, value(graph, "", "velocity").option(GridChoices.BORDER, border).input("offset", new Vector3f(0.3f, -1.6f, 2.2f)), "value", "VEC3", "customData1");
                store(grid, attributed(graph.node(GridChangeNode.class).option(GridChangeNode.CHANGE, GridChangeNode.SLOPE), "a").option(GridChoices.BORDER, border), "value", "VEC3", "customData2");
                store(grid, attributed(graph.node(GridChangeNode.class).option(GridChangeNode.CHANGE, GridChangeNode.CURL), "velocity").option(GridChoices.BORDER, border), "value", "VEC3", "customData3");
                store(grid, attributed(graph.node(GridChangeNode.class), "velocity").option(GridChoices.BORDER, border), "value", "FLOAT", "color");
                store(grid, attributed(graph.node(GridChangeNode.class).option(GridChangeNode.CHANGE, GridChangeNode.AVERAGE), "a").option(GridChoices.BORDER, border), "value", "FLOAT", "orientation");
                grid.output(QuadOutputContext.class);
            })) {
                var cells = sim.run(2 * STEP).particles();
                var what = border + ": ";
                near(ctx, what + "the cell over there", 0, off(cells, "customData0", 0, i -> cell(cells, "custom_a", 0, i % X + 1, i / X % Y - 2, i / (X * Y) + 9, border)), 0);
                for (int c = 0; c < 3; c++) {
                    int axis = c, next = (c + 1) % 3, last = (c + 2) % 3;
                    near(ctx, what + "between cells", 0, off(cells, "customData1", c, i -> smooth(cells, "velocity", axis, i % X + 0.8, i / X % Y - 1.1, i / (X * Y) + 2.7, border)), 1e-5);
                    near(ctx, what + "gradient", 0, off(cells, "customData2", c, i -> change(cells, "custom_a", 0, i, axis, border)), 1e-5);
                    near(ctx, what + "curl", 0, off(cells, "customData3", c, i -> change(cells, "velocity", last, i, next, border) - change(cells, "velocity", next, i, last, border)), 1e-5);
                }
                near(ctx, what + "divergence", 0, off(cells, "color", 0, i -> change(cells, "velocity", 0, i, 0, border) + change(cells, "velocity", 1, i, 1, border)
                        + change(cells, "velocity", 2, i, 2, border)), 1e-5);
                near(ctx, what + "average", 0, off(cells, "orientation", 0, i -> {
                    double sum = 0;
                    for (int k = 0; k < 6; k++) sum += cell(cells, "custom_a", 0, i % X + STEPS[k][0], i / X % Y + STEPS[k][1], i / (X * Y) + STEPS[k][2], border) / 6;
                    return sum;
                }), 1e-6);
            }
        }
    }

    private static final int[][] STEPS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private static double change(List<Particle> cells, String attribute, int component, int i, int axis, String border) {
        var step = STEPS[axis * 2];
        int x = i % X, y = i / X % Y, z = i / (X * Y);
        return (cell(cells, attribute, component, x + step[0], y + step[1], z + step[2], border) - cell(cells, attribute, component, x - step[0], y - step[1], z - step[2], border))
                / (2 * CELL.get(axis));
    }

    private static void readBy(TestContext ctx) {
        for (int kind = 0; kind < 4; kind++) {
            boolean gridInWorld = (kind & 1) != 0, inWorld = (kind & 2) != 0;
            try (var sim = new VfxSim(graph -> {
                var grid = grid(graph);
                if (gridInWorld) grid.world();
                seed(grid, SEEDED);
                grid.output(QuadOutputContext.class);
                var readers = graph.system().capacity(300);
                if (inWorld) readers.world();
                readers.spawn(SpawnBurstBlock.class).input("count", 300f);
                readers.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
                readers.start(SetAttributeBlock.Position.class).between(new Vector3f(SIZE).mul(-0.6f), new Vector3f(SIZE).mul(0.6f));
                store(readers, value(graph, "grid", "a"), "value", "FLOAT", "customData0");
                store(readers, value(graph, "grid", "velocity").option(GridChoices.FILTER, GridChoices.NEAREST), "value", "VEC3", "customData1");
                store(readers, value(graph, "grid", "a").option(GridChoices.FILTER, GridChoices.SHARP), "value", "FLOAT", "customData2");
                store(readers, value(graph, "grid", "a"), "inside", "BOOL", "customData3");
                readers.output(QuadOutputContext.class);
            })) {
                var turned = new Matrix4f().translate(3, 1, 0);
                sim.at(turned, new Vector3d(1000, 64, -1000)).run(3 * STEP);
                var cells = sim.particles(0);
                var readers = sim.particles(1);
                double smooth = 0, nearest = 0, inside = 0, beyond = 0;
                for (var p : readers) {
                    var at = vector(p, "position");
                    if (inWorld) at.sub(3, 1, 0);
                    at.add(new Vector3f(SIZE).div(2)).div(CELL);
                    smooth = Math.max(smooth, Math.abs(p.get("customData0") - smooth(cells, "custom_a", 0, at.x, at.y, at.z, GridChoices.EDGE)));
                    int x = (int) Math.floor(at.x), y = (int) Math.floor(at.y), z = (int) Math.floor(at.z);
                    boolean near = Math.abs(at.x - Math.round(at.x)) < 1e-4 || Math.abs(at.y - Math.round(at.y)) < 1e-4 || Math.abs(at.z - Math.round(at.z)) < 1e-4;
                    for (int c = 0; c < 3 && !near; c++) nearest = Math.max(nearest, Math.abs(p.get("customData1", c) - cell(cells, "velocity", c, x, y, z, GridChoices.EDGE)));
                    boolean within = x >= 0 && y >= 0 && z >= 0 && x < X && y < Y && z < Z;
                    if (!near) inside = Math.max(inside, Math.abs(p.get("customData3") - (within ? 1 : 0)));
                    double least = 1e9, most = -1e9;
                    for (int i = 0; i < 8; i++) {
                        double value = cell(cells, "custom_a", 0, (int) Math.floor(at.x - 0.5) + (i & 1), (int) Math.floor(at.y - 0.5) + (i >> 1 & 1), (int) Math.floor(at.z - 0.5) + (i >> 2), GridChoices.EDGE);
                        least = Math.min(least, value);
                        most = Math.max(most, value);
                    }
                    if (!near) beyond = Math.max(beyond, Math.max(least - p.get("customData2"), p.get("customData2") - most));
                }
                var what = (gridInWorld ? "world" : "local") + " grid, " + (inWorld ? "world" : "local") + " particles: ";
                near(ctx, what + "as many", 300, readers.size(), 0);
                near(ctx, what + "between cells", 0, smooth, 1e-4);
                near(ctx, what + "the cell it is in", 0, nearest, 1e-6);
                near(ctx, what + "whether it is in one", 0, inside, 0);
                near(ctx, what + "sharp stays between its neighbours", 0, beyond, 1e-5);
            }
        }
    }

    private static void deposits(TestContext ctx) {
        for (var space : VFXSpace.values()) for (boolean spread : new boolean[]{false, true}) {
            try (var sim = new VfxSim(graph -> {
                var grid = grid(graph);
                if (space == VFXSpace.WORLD) grid.world();
                grid.output(QuadOutputContext.class);
                var from = graph.system().capacity(500);
                from.spawn(SpawnBurstBlock.class).input("count", 500f);
                from.start(SetAttributeBlock.Lifetime.class).input("value", 100f);
                from.start(SetAttributeBlock.Position.class).between(new Vector3f(SIZE).mul(-0.5f), new Vector3f(SIZE).mul(0.5f));
                from.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "customData0").between(new org.joml.Vector4f(-3, 0, 5, -70), new org.joml.Vector4f(2, 1, 6, 90));
                for (boolean average : new boolean[]{false, true}) {
                    var get = graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "customData0");
                    var add = from.update(AddToGridBlock.class).option(SystemReference.SYSTEM, "grid").option(AttributeOption.ATTRIBUTE, average ? "customData2" : "customData1")
                            .option(AddToGridBlock.MODE, average ? AddToGridBlock.AVERAGE : AddToGridBlock.ADD).option(AddToGridBlock.PER_SECOND, false)
                            .option(GridChoices.FILTER, spread ? GridChoices.SMOOTH : GridChoices.NEAREST).option(GridChoices.BORDER, GridChoices.EDGE)
                            .input("weight", average ? 100f : 1f);
                    graph.connect(get.model(), "value", add.model(), "value");
                }
                from.output(QuadOutputContext.class);
            })) {
                int steps = 7;
                var cells = sim.at(new Matrix4f(), new Vector3d(1000, 64, -1000)).run(steps * STEP).particles(0);
                var from = sim.particles(1);
                var sums = new double[X * Y * Z][5];
                for (var p : from) {
                    var at = vector(p, "position").add(new Vector3f(SIZE).div(2)).div(CELL);
                    for (int i = 0; i < (spread ? 8 : 1); i++) {
                        double weight = 1;
                        var to = new int[3];
                        for (int axis = 0; axis < 3; axis++) {
                            double x = at.get(axis) - (spread ? 0.5 : 0), low = Math.floor(x);
                            int up = i >> axis & 1;
                            if (spread) weight *= up == 0 ? 1 - (x - low) : x - low;
                            to[axis] = Math.clamp((int) low + up, 0, new int[]{X, Y, Z}[axis] - 1);
                        }
                        var sum = sums[number(to[0], to[1], to[2])];
                        for (int c = 0; c < 4; c++) sum[c] += p.get("customData0", c) * weight;
                        sum[4] += weight;
                    }
                }
                var what = space + (spread ? ", to the cells around: " : ", to one cell: ");
                double added = 0, average = 0;
                int empty = 0;
                for (int i = 0; i < cells.size(); i++) {
                    for (int c = 0; c < 4; c++) {
                        // what the first step leaves counts as much as any other
                        added = Math.max(added, Math.abs(cells.get(i).get("customData1", c) - steps * sums[i][c]));
                        if (sums[i][4] > 0.05) average = Math.max(average, Math.abs(cells.get(i).get("customData2", c) - sums[i][c] / sums[i][4]));
                    }
                    if (sums[i][4] == 0) empty++;
                }
                ctx.log(what + empty + " cells with nothing in them");
                near(ctx, what + "all of it is there", 0, added, 0.02);
                near(ctx, what + "or its average", 0, average, 0.02);
            }
        }
    }

    private static void moving(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var grid = grid(graph).world();
            grid.start(CustomBlock.class).option(CustomBlock.SPACE, VFXSpace.WORLD.id()).option(CustomBlock.SPEC,
                    VFXSystemBuilder.spec("", "position:VEC3 customData0:VEC4", "customData0 = vec4(position, 1.0);"));
            grid.output(QuadOutputContext.class);
        })) {
            sim.at(new Matrix4f(), new Vector3d(100, 64, -100)).run(10 * STEP);
            var random = new java.util.Random(3);
            var at = new Vector3d(100, 64, -100);
            for (int i = 0; i < 40; i++) {
                // the last ones far away at once, and across where the origin moves
                if (i < 30) at.add(random.nextDouble() - 0.3, random.nextDouble() * 0.6 - 0.2, random.nextDouble() * 1.5);
                else at.add(random.nextDouble() * 60 - 30, 3, 5);
                sim.at(new Matrix4f(), new Vector3d(at)).run(STEP);
                var cells = sim.particles();
                double off = 0, middle = 0;
                for (var p : cells) {
                    for (int c = 0; c < 3; c++) off = Math.max(off, Math.abs(p.get("customData0", c) - p.get("position", c) - at.get(c)));
                }
                for (int c = 0; c < 3; c++) middle = Math.max(middle, Math.abs((cells.getFirst().get("position", c) + cells.getLast().get("position", c)) / 2) / CELL.get(c));
                near(ctx, "step " + i + ": all cells", X * Y * Z, cells.size(), 0);
                near(ctx, "step " + i + ": what they hold is where it was", 0, off, 2e-3);
                near(ctx, "step " + i + ": it follows in whole cells", 0, middle, 0.501);
            }
            double old = VfxSim.max(sim.run(STEP).particles(), p -> p.get("age"));
            ctx.log("the oldest cell is " + old + " seconds old");
        }
        try (var sim = new VfxSim(graph -> grid(graph).world().output(QuadOutputContext.class))) {
            sim.at(new Matrix4f(), new Vector3d(100, 64, -100)).run(10 * STEP);
            sim.at(new Matrix4f(), new Vector3d(101, 64, -100)).run(STEP);
            var cells = sim.particles();
            int young = 0;
            for (var p : cells) if (p.get("age") < 2 * STEP) young++;
            near(ctx, "only the cells that came in are new", 2 * Y * Z, young, 0);
        }
    }

    private static void iterations(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var grid = grid(graph);
            grid.update(SetAttributeBlock.Velocity.class);
            var stage = grid.stage(5);
            var block = stage.block(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("index:INT count:INT", "customData0:VEC4",
                    "customData0 += vec4(index, count, 1.0, index == 4 ? 1.0 : 0.0);"));
            var node = graph.node(IterationNode.class);
            graph.connect(node.model(), "index", block.model(), "index");
            graph.connect(node.model(), "count", block.model(), "count");
            grid.output(QuadOutputContext.class);
        })) {
            var cells = sim.run(2 * STEP).particles();
            var expected = new float[]{20, 50, 10, 2};
            for (int c = 0; c < 4; c++) {
                int component = c;
                near(ctx, "number " + c, 0, off(cells, "customData0", c, i -> expected[component]), 0);
            }
        }
    }

    private static void flow(TestContext ctx) {
        for (var filter : List.of(GridChoices.SMOOTH, GridChoices.SHARP)) for (boolean wired : new boolean[]{false, true}) {
            try (var sim = new VfxSim(graph -> {
                var grid = grid(graph);
                seed(grid, "a = fract(sin(float(number) * 12.9898) * 437.5); velocity = vec3(10.0, 20.0, -40.0);");
                var block = attributed(grid.update(FlowAlongBlock.class), "a").option(GridChoices.FILTER, filter).option(GridChoices.BORDER, GridChoices.REPEAT);
                if (wired) graph.connect(graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "velocity").model(), "value", block.model(), "velocity");
                grid.output(QuadOutputContext.class);
            })) {
                var before = sim.run(STEP).particles();
                var after = sim.run(3 * STEP).particles();
                near(ctx, filter + (wired ? " wired" : "") + ": a cell a step along each axis", 0,
                        off(after, "custom_a", 0, i -> cell(before, "custom_a", 0, i % X - 3, i / X % Y - 3, i / (X * Y) + 3, GridChoices.REPEAT)), 2e-3);
            }
        }
    }

    private static final int N = 32;

    /** How much flows out of a cell that is not at the border. */
    private static double divergence(List<Particle> cells) {
        double sum = 0;
        for (int z = 1; z < N - 1; z++) for (int x = 1; x < N - 1; x++) {
            double out = (cells.get(x + 1 + z * N).get("velocity", 0) - cells.get(x - 1 + z * N).get("velocity", 0)
                    + cells.get(x + (z + 1) * N).get("velocity", 2) - cells.get(x + (z - 1) * N).get("velocity", 2)) / (2 * 4f / N);
            sum += out * out;
        }
        return Math.sqrt(sum / ((N - 2) * (N - 2)));
    }

    private static void volume(TestContext ctx) {
        for (var borders : List.of(KeepVolumeBlock.CLOSED, KeepVolumeBlock.OPEN, KeepVolumeBlock.REPEAT)) {
            var divergences = new double[2];
            double turning = 0;
            for (int with = 0; with < 2; with++) {
                boolean keeps = with == 1;
                try (var sim = new VfxSim(graph -> {
                    var grid = graph.system().grid(N, 1, N, new Vector3f(4, 1, 4));
                    seed(grid, "vec2 at = vec2(number % 32, number / 32) / 32.0 * 6.2831853; a = 0.0;"
                            + "velocity = vec3(sin(at.x) + sin(at.y), 0.0, cos(at.y * 2.0) + sin(at.x));");
                    grid.update(SetAttributeBlock.Size.class);
                    if (keeps) grid.stage(64).block(KeepVolumeBlock.class).option(KeepVolumeBlock.BORDERS, borders);
                    grid.output(QuadOutputContext.class);
                })) {
                    var cells = sim.run(10 * STEP).particles();
                    divergences[with] = divergence(cells);
                    turning = VfxSim.max(cells, p -> VfxSim.length(p, "velocity"));
                    if (keeps && borders.equals(KeepVolumeBlock.CLOSED)) {
                        double through = 0;
                        for (int i = 0; i < N; i++) {
                            through = Math.max(through, Math.max(-cells.get(i * N).get("velocity", 0), cells.get(N - 1 + i * N).get("velocity", 0)) );
                        }
                        ctx.log("out through the walls: " + through);
                        // clamped only against flowing out of the box
                        near(ctx, "nothing goes through a wall", 0, Math.max(through, 0), 1e-5);
                    }
                }
            }
            ctx.log(borders + ": divergence " + divergences[0] + " becomes " + divergences[1] + ", fastest " + turning);
            ctx.check(borders + ": far less is pressed together", divergences[1] < divergences[0] * 0.1, "< " + divergences[0] * 0.1, divergences[1]);
            ctx.check(borders + ": what turns goes on", turning > 0.5, "> 0.5", turning);
        }
    }

    private static void swelling(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var grid = graph.system().grid(N, 1, N, new Vector3f(4, 1, 4));
            var swells = grid.start(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("number:INT", "a:FLOAT",
                    "ivec2 at = ivec2(number % 32, number / 32); a = all(lessThan(abs(at - 16), ivec2(3))) ? 2.0 : 0.0;"));
            graph.connect(graph.node(CellNode.class).model(), "number", swells.model(), "number");
            grid.update(SetAttributeBlock.Size.class);
            var keep = grid.stage(64).block(KeepVolumeBlock.class).option(KeepVolumeBlock.BORDERS, KeepVolumeBlock.OPEN);
            graph.connect(attributed(graph.node(GetAttributeNode.class), "a").model(), GetAttributeNode.VALUE, keep.model(), "expansion");
            grid.output(QuadOutputContext.class);
        })) {
            var cells = sim.run(1).particles();
            double cell = 4.0 / N, made = 25 * 2 * cell * cell, out = 0;
            for (int i = 6; i <= 26; i++) {
                out += (cells.get(26 + i * N).get("velocity", 0) - cells.get(6 + i * N).get("velocity", 0)
                        + cells.get(i + 26 * N).get("velocity", 2) - cells.get(i + 6 * N).get("velocity", 2)) * cell;
            }
            near(ctx, "what swells comes out all around", made, out, made * 0.12);
        }
    }

    private static void obstacles(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var grid = graph.system().grid(N, 1, N, new Vector3f(4, 1, 4));
            var cell = graph.node(CellNode.class).model();
            var block = grid.start(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("number:INT", "solid:BOOL velocity:VEC3",
                    "ivec2 at = ivec2(number % 32, number / 32); solid = all(lessThan(abs(at - 16), ivec2(5))); velocity = solid ? vec3(0.0) : vec3(1.0, 0.0, 0.0);"));
            graph.connect(cell, "number", block.model(), "number");
            grid.update(SetAttributeBlock.Size.class);
            grid.stage(40).block(KeepVolumeBlock.class).option(KeepVolumeBlock.BORDERS, KeepVolumeBlock.OPEN).option(KeepVolumeBlock.OBSTACLES, true);
            grid.output(QuadOutputContext.class);
        })) {
            var cells = sim.run(20 * STEP).particles();
            double into = 0, inside = 0, beside = 0;
            for (int z = 12; z <= 20; z++) into = Math.max(into, cells.get(11 + z * N).get("velocity", 0));
            for (int z = 12; z <= 20; z++) for (int x = 12; x <= 20; x++) inside = Math.max(inside, VfxSim.length(cells.get(x + z * N), "velocity"));
            for (int x = 12; x <= 20; x++) beside = Math.max(beside, cells.get(x + 10 * N).get("velocity", 0));
            near(ctx, "nothing flows into it", 0, Math.max(into, 0), 1e-5);
            near(ctx, "nothing moves inside", 0, inside, 0);
            ctx.check("it goes around, and faster there", beside > 1.2, "> 1.2", beside);
        }
    }

    private static void waves(TestContext ctx) {
        for (float speed : new float[]{1, 1000}) for (var borders : List.of(WavesBlock.REFLECT, WavesBlock.FADE, WavesBlock.REPEAT)) {
            try (var sim = drop(speed, borders)) {
                var what = borders + " at " + speed + ": ";
                var early = sim.run(speed > 1 ? 4 * STEP : 1).particles();
                if (speed == 1) {
                    near(ctx, what + "the drop went down", 0, early.get(16 + 16 * 33).get("custom_height"), 0.35);
                    double ring = early.get(16 + 8 * 33).get("custom_height");
                    ctx.check(what + "and is a ring a block away", ring > 0.05, "> 0.05", ring);
                    near(ctx, what + "the same on all sides", ring, early.get(24 + 16 * 33).get("custom_height"), 1e-4);
                    near(ctx, what + "and in the other direction", ring, early.get(16 + 24 * 33).get("custom_height"), 1e-4);
                }
                var late = sim.run(20).particles();
                double most = VfxSim.max(late, p -> Math.abs(p.get("custom_height")));
                ctx.check(what + "never more than there was", most < 1.2, "< 1.2", most);
                if (borders.equals(WavesBlock.FADE) && speed == 1) ctx.check(what + "it runs out at the shore", most < 0.1, "< 0.1", most);
                if (borders.equals(WavesBlock.REFLECT) && speed == 1) ctx.check(what + "it stays in", most > 0.02, "> 0.02", most);
            }
        }
    }

    private static VfxSim drop(float speed, String borders) {
        return new VfxSim(graph -> {
            var grid = graph.system().grid(33, 1, 33, new Vector3f(4, 1, 4));
            var block = grid.start(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("number:INT", "height:FLOAT",
                    "height = exp(-dot(vec2(number % 33 - 16, number / 33 - 16), vec2(number % 33 - 16, number / 33 - 16)) / 8.0);"));
            graph.connect(graph.node(CellNode.class).model(), "number", block.model(), "number");
            grid.update(WavesBlock.class).option(WavesBlock.BORDERS, borders).input("speed", speed).input("damping", 0f);
            grid.output(QuadOutputContext.class);
        });
    }

    /** No two frames take equally long, and what is stable at any one length need not be when they take turns. */
    private static void uneven(TestContext ctx) {
        for (float other : new float[]{0.005f, 0.01f, 0.02f, 0.025f}) {
            for (float speed : new float[]{1, 2, 4, 1000}) for (var borders : List.of(WavesBlock.REFLECT, WavesBlock.REPEAT)) {
                try (var sim = drop(speed, borders)) {
                    double most = VfxSim.max(takeTurns(sim, other).particles(), p -> Math.abs(p.get("custom_height")));
                    ctx.check("waves at %s, %s, steps of %s between: never more than there was".formatted(speed, borders, other), most < 1.2, "< 1.2", most);
                }
            }
            try (var sim = deepWater()) {
                double before = rough(sim.run(0.1f).particles()), after = rough(takeTurns(sim, other).particles());
                ctx.check("deep water, steps of %s between: waves only get smaller".formatted(other), after < before, "< " + before, after);
            }
        }
    }

    private static VfxSim takeTurns(VfxSim sim, float other) {
        for (int i = 0; i < 150; i++) sim.step(STEP).run(STEP).step(other).run(other);
        return sim;
    }

    /** A hill in the middle, a basin around it, and all of the water on one side at first. */
    private static void shallow(TestContext ctx) {
        for (var borders : List.of(ShallowWaterBlock.CLOSED, ShallowWaterBlock.OPEN)) for (float gravity : new float[]{9.8f, 1e4f}) {
            var what = borders + " with gravity " + gravity + ": ";
            try (var sim = new VfxSim(graph -> {
                var grid = graph.system().grid(24, 1, 20, new Vector3f(6, 1, 10));
                var block = grid.start(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("number:INT", "ground:FLOAT depth:FLOAT", """
                        vec2 at = vec2(number % 24, number / 24) - vec2(11.5, 9.5);
                        ground = 1.5 * exp(-dot(at, at) / 12.0) + (number % 5 == 0 ? 0.03 : 0.0);
                        depth = number % 24 < 6 ? 1.0 : 0.0;"""));
                graph.connect(graph.node(CellNode.class).model(), "number", block.model(), "number");
                grid.stage(16).block(ShallowWaterBlock.class).option(ShallowWaterBlock.GROUND_FROM, ShallowWaterBlock.ATTRIBUTE).option(ShallowWaterBlock.BORDERS, borders).input("gravity", gravity).input("damping", 1f);
                grid.output(QuadOutputContext.class);
            })) {
                double volume = 6 * 20;
                var early = sim.run(10 * STEP).particles();
                boolean closed = borders.equals(ShallowWaterBlock.CLOSED);
                if (closed) near(ctx, what + "no drop is lost on the way", volume, sum(early), volume * 1e-3);
                // the other gravity is only there to see that nothing blows up
                if (gravity < 100) {
                    ctx.check(what + "the water comes over", early.get(8 + 2 * 24).get("custom_depth") > 0.05, "> 0.05", early.get(8 + 2 * 24).get("custom_depth"));
                    ctx.check(what + "it says how fast", early.get(6 + 2 * 24).get("velocity", 0) > 0.2, "> 0.2", early.get(6 + 2 * 24).get("velocity", 0));
                }
                var late = sim.run(40).particles();
                ctx.check(what + "none is less than nothing", late.stream().allMatch(p -> p.get("custom_depth") >= 0));
                if (!closed) {
                    ctx.check(what + "it ran off", sum(late) < volume * 0.1, "< " + volume * 0.1, sum(late));
                    continue;
                }
                near(ctx, what + "nor in the end", volume, sum(late), volume * 5e-3);
                double level = level(late.get(3 + 3 * 24));
                double uneven = VfxSim.max(late, p -> p.get("custom_depth") > 0.01 ? Math.abs(level(p) - level) : 0);
                if (gravity < 100) near(ctx, what + "it is level", 0, uneven, 0.02);
                near(ctx, what + "the hill is dry", 0, late.get(11 + 9 * 24).get("custom_depth"), 1e-3);
            }
        }
    }

    /** Deep water with few iterations is where a wave could grow from one step to the next. */
    private static void deep(TestContext ctx) {
        try (var sim = deepWater()) {
            double[] rough = new double[3];
            for (int i = 0; i < 3; i++) {
                var cells = sim.run(i == 0 ? 0.1f : 15).particles();
                rough[i] = rough(cells);
                near(ctx, "deep water stays", 4.1, sum(cells) / cells.size(), 0.02);
            }
            ctx.log("waves on deep water: " + rough[0] + ", " + rough[1] + ", " + rough[2]);
            ctx.check("waves only get smaller", rough[1] < rough[0] && rough[2] < rough[1], "smaller and smaller", rough[0] + ", " + rough[1] + ", " + rough[2]);
        }
    }

    private static VfxSim deepWater() {
        return new VfxSim(graph -> {
            var grid = graph.system().grid(24, 1, 24, new Vector3f(3, 1, 3));
            var block = grid.start(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("number:INT", "ground:FLOAT depth:FLOAT",
                    "ground = 0.0; depth = 4.0 + 0.2 * fract(sin(float(number) * 12.9898) * 43758.5453);"));
            graph.connect(graph.node(CellNode.class).model(), "number", block.model(), "number");
            grid.stage(4).block(ShallowWaterBlock.class).option(ShallowWaterBlock.GROUND_FROM, ShallowWaterBlock.ATTRIBUTE).input("damping", 0.05f);
            grid.output(QuadOutputContext.class);
        });
    }

    private static double rough(List<Particle> cells) {
        double mean = sum(cells) / cells.size();
        return Math.sqrt(VfxSim.mean(cells, p -> Math.pow(p.get("custom_depth") - mean, 2)));
    }

    private static double sum(List<Particle> cells) {
        return cells.stream().mapToDouble(p -> p.get("custom_depth")).sum();
    }

    private static double level(Particle cell) {
        return cell.get("custom_ground") + cell.get("custom_depth");
    }

    private static void spread(TestContext ctx) {
        try (var sim = new VfxSim(graph -> {
            var grid = grid(graph);
            seed(grid, SEEDED);
            attributed(grid.update(SpreadBlock.class), "a").input("rate", 20f);
            grid.output(QuadOutputContext.class);
        })) {
            var first = sim.run(STEP).particles();
            var last = sim.run(20).particles();
            double mean = VfxSim.mean(first, p -> p.get("custom_a"));
            near(ctx, "nothing is lost", mean, VfxSim.mean(last, p -> p.get("custom_a")), 1e-3);
            near(ctx, "all come to the same", 0, off(last, "custom_a", 0, i -> mean), 0.01);
        }
        for (float strength : new float[]{0, 3}) {
            try (var sim = new VfxSim(graph -> {
                var grid = graph.system().grid(N, 1, N, new Vector3f(4, 1, 4));
                seed(grid, "vec2 at = (vec2(number % 32, number / 32) - 15.5) / 16.0; a = 0.0; velocity = vec3(-at.y, 0.0, at.x) * exp(-dot(at, at) * 8.0) * 3.0;");
                grid.update(FlowAlongBlock.class);
                grid.update(SwirlBlock.class).input("strength", strength);
                grid.stage(20).block(KeepVolumeBlock.class);
                grid.output(QuadOutputContext.class);
            })) {
                double before = VfxSim.max(sim.run(STEP).particles(), p -> VfxSim.length(p, "velocity"));
                double after = VfxSim.max(sim.run(2).particles(), p -> VfxSim.length(p, "velocity"));
                ctx.log("an eddy of " + before + " is " + after + " after two seconds with " + strength);
                ctx.check("it is still a number", Double.isFinite(after) && after < 20, "finite", after);
                if (strength == 0) ctx.put("plain", after);
                else ctx.check("it keeps more of itself", after > ctx.<Double>get("plain") * 1.1, "> " + ctx.<Double>get("plain") * 1.1, after);
            }
        }
    }

    private static void end(TestContext ctx) {
        try (var sim = new VfxSim(graph -> grid(graph).output(QuadOutputContext.class))) {
            sim.run(1);
            ctx.check("it goes on", !over(sim, true));
            ctx.check("until the effect stops", over(sim, false));
            ctx.check("from the beginning again", sim.again().run(STEP).particles().size() == X * Y * Z);
        }
        try (var sim = new VfxSim(graph -> {
            grid(graph).output(QuadOutputContext.class);
            graph.graphModel.getNodeModels().stream().filter(node -> VFXContext.of(node) instanceof InitializeContext)
                    .forEach(node -> VFXGraph.setOption((NodeModel) node, InitializeContext.LASTS, 2f));
        })) {
            ctx.check("one that lasts two seconds is there for a while", !over(sim, true));
            sim.run(1);
            ctx.check("and over after more", over(sim, true));
        }
    }

    /** The counters take a few frames to come back. */
    private static boolean over(VfxSim sim, boolean spawning) {
        for (int i = 0; i < 20; i++) {
            sim.run(STEP, spawning);
            GL11C.glFinish();
        }
        return sim.instance.isOver();
    }

    private static void mistakes(TestContext ctx) {
        expect(ctx, "a surface of loose particles", "vfx.error.no_sheet", graph -> {
            var system = graph.system();
            system.output(SurfaceOutputContext.class);
        });
        expect(ctx, "a surface of a box", "vfx.error.no_sheet", graph -> grid(graph).output(SurfaceOutputContext.class));
        expect(ctx, "a cell outside of a grid", "vfx.error.no_grid", graph -> store(graph.system(), graph.node(CellNode.class), "number", "INT", "customData0"));
        expect(ctx, "a flow outside of a grid", "vfx.error.no_grid", graph -> graph.system().update(FlowAlongBlock.class));
        expect(ctx, "cells that are not there yet", "vfx.error.grid_early", graph -> {
            var grid = grid(graph);
            graph.connect(value(graph, "", "a").model(), "value", grid.start(SetAttributeBlock.Size.class).model(), "value");
        });
        expect(ctx, "cells that die", "vfx.error.grid_dies", graph -> grid(graph).update(KillBlock.class));
        expect(ctx, "one iteration", "vfx.error.iterations", graph -> grid(graph).stage(1).block(KeepVolumeBlock.class));
        expect(ctx, "water with one iteration", "vfx.error.iterations", graph -> graph.system().grid(X, 1, Z, SIZE).stage(1).block(ShallowWaterBlock.class));
        expect(ctx, "shallow water in a box", "vfx.error.not_level", graph -> grid(graph).stage(4).block(ShallowWaterBlock.class));
        expect(ctx, "nobody of that name", "vfx.error.no_grid", graph -> graph.system().update(AddToGridBlock.class).option(SystemReference.SYSTEM, "nobody"));
        expect(ctx, "a divergence of a number", "vfx.error.grid_change", graph ->
                store(grid(graph), attributed(graph.node(GridChangeNode.class), "a"), "value", "FLOAT", "customData0"));
        BiConsumer<String, Consumer<VFXGraph>> fine = (what, build) -> {
            var graph = new VFXGraph(false);
            build.accept(graph);
            var errors = VFXCompiler.compile(graph).errors();
            ctx.check(what, errors.isEmpty(), "no error", errors);
        };
        fine.accept("a sheet of every kind", graph -> {
            for (int axis = 0; axis < 3; axis++) graph.system().grid(axis == 0 ? 1 : 4, axis == 1 ? 1 : 4, axis == 2 ? 1 : 4, SIZE).output(SurfaceOutputContext.class);
        });
    }

    private static void expect(TestContext ctx, String what, String key, Consumer<VFXGraph> build) {
        var graph = new VFXGraph(false);
        build.accept(graph);
        var errors = VFXCompiler.compile(graph).errors();
        ctx.check(what, errors.stream().anyMatch(error -> error.reason() != null && error.reason().getContents() instanceof TranslatableContents text
                && text.getKey().equals(key)), key, errors);
    }
}
