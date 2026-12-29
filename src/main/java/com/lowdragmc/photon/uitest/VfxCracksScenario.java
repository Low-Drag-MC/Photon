package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.GradientValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec3Node;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.AddNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.DivideNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.Per;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AddToGridBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.BranchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.JaggedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.RopeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sideways;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EnvelopeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBlocksNode;
import com.lowdragmc.photon.client.vfx.graph.operator.ShapePointNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3f;

/**
 * The ground bursts open, made of modules alone: ways out from the middle, jags in them, and branches of branches. On the
 * left they are drawn as ribbons that lie on the ground, on the right they heat a grid over it, which draws itself.
 */
@LDLRegisterClient(name = "vfx_cracks", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxCracksScenario implements UIScenario {
    private static final int HALF = 12, TRUNKS = 7, CELLS = 128;
    private static final float SIDE = 9, LASTS = 6;
    private static final String GROUND = "ground", HEAT = "heat";
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();

    private final VFXGraph graph;
    private final boolean onGrid;

    public VfxCracksScenario() {
        this(null, false);
    }

    private VfxCracksScenario(VFXGraph graph, boolean onGrid) {
        this.graph = graph;
        this.onGrid = onGrid;
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.server("a floor with a few steps", sc -> {
            var origin = LightSite.claim(sc.player()).above(40);
            ORIGIN.set(origin);
            sc.level().setDayTime(18000);
            floor(sc.level(), true);
            sc.player().getAbilities().flying = true;
            sc.player().onUpdateAbilities();
            sc.player().teleportTo(sc.level(), origin.getX() + 0.5, origin.getY() + 3.5, origin.getZ() + 6.5, 180, 40);
        }).serverTicks(20).timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null && !ctx.level().getBlockState(ORIGIN.get().below()).isAir());
        s.step("they build", ctx -> {
            for (boolean onGrid : new boolean[]{false, true}) {
                var errors = VFXCompiler.compile(build(new VFXGraph(false), onGrid)).errors();
                ctx.check((onGrid ? "on a grid" : "as ribbons") + ": no mistakes", errors.isEmpty(), List.of(), errors);
            }
            VfxTest.glError();
            play(ctx);
        });
        // once to have everything there, or it would be half over in the first picture
        s.timeoutMs(60_000).waitUntil("they run", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() > 0.5).step("again", ctx -> {
            VfxTest.stop();
            play(ctx);
        });
        for (var moment : new float[]{0.4f, 0.8f, 1.4f, 2.5f, 4.5f}) {
            s.timeoutMs(60_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                    .screenshot("cracks_%.2f".formatted(moment));
        }
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("clean", ctx -> VfxTest.clean())
                .server("put the player back", sc -> {
                    floor(sc.level(), false);
                    LightSite.release(sc.player());
                });
    }

    private static void play(TestContext ctx) {
        VfxTest.play(ctx, ORIGIN.get().offset(-4, 0, 0), VfxTest.emitter(VfxTest.graph("cracks", graph -> build(graph, false))));
        VfxTest.play(ctx, ORIGIN.get().offset(4, 0, 0), VfxTest.emitter(VfxTest.graph("cracks_grid", graph -> build(graph, true))));
    }

    private static void floor(Level level, boolean there) {
        for (var pos : BlockPos.betweenClosed(ORIGIN.get().offset(-HALF, -1, -HALF), ORIGIN.get().offset(HALF, 3, HALF))) {
            int x = pos.getX() - ORIGIN.get().getX(), y = pos.getY() - ORIGIN.get().getY(), z = pos.getZ() - ORIGIN.get().getZ();
            boolean step = y == 0 && Math.abs(Math.abs(x) - 5) < 5 && z < -1;
            var block = y == -1 ? Blocks.DEEPSLATE_TILES : step ? Blocks.DEEPSLATE_TILE_SLAB : y == 3 && x % 4 == 0 && z % 4 == 0 ? Blocks.LIGHT : Blocks.AIR;
            level.setBlock(pos, (there ? block : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ---- the graph -----------------------------------------------------------------------------

    private static VFXGraph build(VFXGraph graph, boolean onGrid) {
        var cracks = new VfxCracksScenario(graph, onGrid);
        if (onGrid) cracks.ground();
        cracks.trunks();
        cracks.branches("branches", "cracks", 24, 18, 0.8f, 1.7f);
        cracks.branches("twigs", "branches", 60, 10, 0.3f, 0.7f);
        graph.arrange();
        return graph;
    }

    private void wire(VFXSystemBuilder.Node from, String output, VFXSystemBuilder.Node to, String input) {
        graph.connect(from.model(), output, to.model(), input);
    }

    /** Ways straight out from the middle, some 50 degrees apart, that get longer from the middle on. */
    private void trunks() {
        var system = strips("cracks", TRUNKS, 40);
        system.start(SetAttributeBlock.Size.class).input("value", 0.11f);
        var turn = graph.node(DivideNode.class).input("b", (float) TRUNKS);
        var number = graph.node(AddNode.class);
        wire(graph.node(OnStripNode.class), "strip", number, "a");
        wire(graph.node(RandomNode.class).option(Per.OPTION, Per.STRIP).input("max", 0.6f), "value", number, "b");
        wire(number, "out", turn, "a");
        var numbers = graph.node(Vec3Node.class).input("z", 1f);
        wire(turn, "out", numbers, "x");
        var circle = graph.node(ShapePointNode.class).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id());
        wire(numbers, "out", circle, "numbers");
        wire(graph.node(RandomNode.class).option(Per.OPTION, Per.STRIP).input("min", 2.8f).input("max", 4f), "value", circle, "radius");
        var grows = graph.node(EnvelopeNode.class).option(EnvelopeNode.BY, EnvelopeNode.AGE).option(EnvelopeNode.UNTIL, EnvelopeNode.FOREVER).input("rise", 1.2f);
        var path = system.update(PathBlock.class).option(PathBlock.POINTS, PathBlock.STAY);
        wire(circle, "position", path, "to");
        wire(grows, "value", path, "end");
        jag(system, 0.5f);
        finish(system);
    }

    private void branches(String name, String of, int count, int points, float shortest, float longest) {
        var system = strips(name, count, points);
        system.update(BranchBlock.class).option(SystemReference.SYSTEM, of).option(Sideways.OPTION, Sideways.IN_A_PLANE).input("first", 0.15f)
                .input("minAngle", 25f).input("maxAngle", 65f).input("minLength", shortest).input("maxLength", longest).input("thinner", 0.65f);
        jag(system, 0.25f);
        finish(system);
    }

    private VFXSystemBuilder strips(String name, int count, int points) {
        var system = graph.system().named(name).strips(count, points);
        system.spawn(SpawnBurstBlock.class).input("count", (float) count);
        system.start(SetAttributeBlock.Lifetime.class).input("value", onGrid ? 1.6f : LASTS);
        return system;
    }

    private static void jag(VFXSystemBuilder system, float amplitude) {
        system.update(JaggedBlock.class).option(JaggedBlock.CHANGES, JaggedBlock.NEVER).option(JaggedBlock.HOLD, RopeBlock.FIRST).option(Sideways.OPTION, Sideways.IN_A_PLANE)
                .input("amplitude", amplitude).input("bends", 4f);
    }

    /** What is below a place some way over the particle. */
    private VFXSystemBuilder.Node below() {
        var from = graph.node(AddNode.class);
        wire(graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "position"), "value", from, "a");
        wire(graph.node(Vec3Node.class).input("y", 2f), "out", from, "b");
        var ray = graph.node(RaycastBlocksNode.class).input("distance", 5f);
        wire(from, "out", ray, "position");
        return ray;
    }

    private void finish(VFXSystemBuilder system) {
        if (onGrid) {
            var heat = system.update(AddToGridBlock.class).option(SystemReference.SYSTEM, GROUND).option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM)
                    .option(AttributeOption.NAME, HEAT).option(AttributeOption.TYPE, "Float");
            var most = graph.node(MultiplyNode.class).input("b", 32f);
            wire(graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "size"), "value", most, "a");
            wire(most, "out", heat, "value");
            return;
        }
        // over steps as well
        wire(below(), "point", system.update(SetAttributeBlock.Position.class).called("On the ground"), "value");
        draw(system, "Burnt", BlendMode.Preset.ALPHA, 2.4f, new GradientValue(new GradientColor(0xF0080504, 0xF0080504, 0xF0080504, 0x00080504), RenderTypeGraphTypes.BlendMode.BLEND));
        draw(system, "Glow", BlendMode.Preset.ADDITIVE, 0.8f, new GradientValue(new GradientColor(0xFFFFE0A0, 0xFFFF7A1E, 0xFF8A1E04, 0xFF000000), RenderTypeGraphTypes.BlendMode.BLEND));
    }

    private static void draw(VFXSystemBuilder system, String name, BlendMode.Preset blend, float wide, GradientValue colors) {
        var output = system.output(RibbonOutputContext.class).called(name).option(RibbonOutputContext.FACING, RibbonOutputContext.AXIS)
                .option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(new TextureMaterial(KilaTextures.WHITE), blend);
        output.block(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).input("value", new Vector3f(0, 0.01f, 0));
        output.block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "color").input("gradient", colors);
        output.block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "size").option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.ALONG_STRIP)
                .input("from", wide).input("to", wide * 0.15f);
    }

    /** Its cells hold how hot the ground is there. */
    private void ground() {
        var ground = graph.system().named(GROUND).grid(CELLS, 1, CELLS, new Vector3f(SIDE, 1, SIDE)).lasts(LASTS);
        ground.update(ApproachBlock.class).option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, HEAT).option(AttributeOption.TYPE, "Float")
                .input("to", 0f).input("speed", 0.9f);
        var sheet = ground.output(SurfaceOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL)
                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ALPHA);
        wire(below(), "point", sheet.block(SetAttributeBlock.Position.class), "value");
        sheet.block(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).input("value", new Vector3f(0, 0.01f, 0));
        var heat = graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM).option(AttributeOption.NAME, HEAT).option(AttributeOption.TYPE, "Float");
        var color = sheet.block(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "color").option(AttributeOverLifeBlock.BY, "Custom")
                .input("gradient", new GradientValue(new GradientColor(0x00080504, 0xD0080504, 0xFF8A1E04, 0xFFFF7A1E, 0xFFFFE0A0), RenderTypeGraphTypes.BlendMode.BLEND));
        wire(heat, "value", color, "sample");
    }
}
