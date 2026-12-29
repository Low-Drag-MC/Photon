package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Which particles a frame draws and in what order, read back from what the kernels wrote for it. */
@LDLRegisterClient(name = "vfx_outputs", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxOutputsScenario implements UIScenario {
    private static final int COUNT = 5000;
    private static final Matrix4f CLIP = new Matrix4f();
    private static final Consumer<RenderLevelStageEvent> CAMERA = event -> {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) CLIP.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
    };

    /** Graphs whose output puts the particles somewhere else. */
    private static final String MOVED = "moved ";

    /** @param at counted from the camera */
    private record Drawn(Vector3f at, float half) {
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> {
            LightTestConfig.selectShaderPack(null);
            ctx.requirePlayer().setXRot(0);
            NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, CAMERA);
            for (var sort : List.of(OutputContext.SORT_OFF, OutputContext.SORT_FAR_FIRST, OutputContext.SORT_NEAR_FIRST,
                    OutputContext.SORT_OLD_FIRST, OutputContext.SORT_YOUNG_FIRST)) {
                for (boolean cull : new boolean[] {false, true}) {
                    VfxTest.graph(sort + cull, graph -> {
                        var system = scattered(graph, sort, cull);
                        if (!sort.equals(OutputContext.SORT_OLD_FIRST) && !sort.equals(OutputContext.SORT_YOUNG_FIRST)) return;
                        // as large as it is old
                        var age = graph.addNode(GetAttributeNode.class, -300, 0);
                        VFXGraph.setOption(age, AttributeOption.ATTRIBUTE, "age");
                        graph.connect(age, GetAttributeNode.VALUE, graph.addBlock(system.output, SetAttributeBlock.Size.class), "value");
                    });
                    VfxTest.graph(MOVED + sort + cull, graph -> {
                        var system = scattered(graph, sort, cull);
                        for (var type : List.of(SetAttributeBlock.Position.class, SetAttributeBlock.Size.class)) {
                            var block = graph.addBlock(system.output, type);
                            VFXGraph.setOption(block, Composition.OPTION, Composition.MULTIPLY);
                            VFXGraph.setInput(block, "value", type == SetAttributeBlock.Size.class ? 3f : new Vector3f(-0.5f, 0.4f, -0.8f));
                        }
                    });
                }
            }
        });
        ordered(s, OutputContext.SORT_FAR_FIRST, drawn -> -drawn.at.length());
        ordered(s, MOVED + OutputContext.SORT_FAR_FIRST, drawn -> -drawn.at.length());
        ordered(s, OutputContext.SORT_NEAR_FIRST, drawn -> drawn.at.length());
        ordered(s, OutputContext.SORT_OLD_FIRST, drawn -> -drawn.half);
        ordered(s, OutputContext.SORT_YOUNG_FIRST, drawn -> drawn.half);
        culled(s, OutputContext.SORT_OFF);
        culled(s, OutputContext.SORT_FAR_FIRST);
        culled(s, MOVED + OutputContext.SORT_OFF);
        culled(s, MOVED + OutputContext.SORT_FAR_FIRST);
        stretched(s, true);
        stretched(s, false);
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("clean up", ctx -> {
                    NeoForge.EVENT_BUS.unregister(CAMERA);
                    VfxTest.clean();
                    LightTestConfig.restore();
                });
    }

    private static VfxGraphs scattered(VFXGraph graph, String sort, boolean cull) {
        var system = new VfxGraphs(graph).capacity(COUNT + 100).rate(COUNT * 2).start(SetAttributeBlock.Lifetime.class, 1000f)
                .startBetween(SetAttributeBlock.Position.class, new Vector3f(-12), new Vector3f(12))
                .startBetween(SetAttributeBlock.Size.class, 0.05f, 0.3f);
        // random numbers go by the block: the same ones in every graph
        long block = 0;
        for (var each : system.initialize.getBlocks()) each.setUid(new UUID(7, block++));
        VFXGraph.setOption(system.output, OutputContext.SORT, sort);
        VFXGraph.setOption(system.output, OutputContext.CULL, cull);
        return system;
    }

    private static void play(ScenarioBuilder s, String graph) {
        s.step("play " + graph, ctx -> {
                    var at = BlockPos.containing(ctx.requirePlayer().getEyePosition());
                    var emitter = VfxTest.emitter(VfxTest.path(graph));
                    // one playing is compared with the next
                    emitter.getConfig().setAutoRandomSeed(false);
                    ctx.put("effect", VfxTest.play(ctx, at, emitter));
                })
                .timeoutMs(10_000)
                .waitUntil("all are born", ctx -> emitter(ctx).instance() != null && emitter(ctx).instance().alive() >= COUNT)
                .frames(10);
    }

    private static void ordered(ScenarioBuilder s, String sort, ToDoubleFunction<Drawn> key) {
        play(s, sort + false);
        s.step(sort, ctx -> {
            var drawn = drawn(ctx);
            ctx.check(sort + ": all of them", drawn.size() == COUNT + 100, COUNT + 100, drawn.size());
            int wrong = 0;
            for (int i = 1; i < drawn.size(); i++) {
                if (key.applyAsDouble(drawn.get(i)) < key.applyAsDouble(drawn.get(i - 1)) - 1e-4) wrong++;
            }
            ctx.check(sort + ": in that order", wrong == 0, 0, wrong);
            ctx.check(sort + ": none twice", drawn.stream().map(each -> each.at).distinct().count() == drawn.size());
            VfxTest.stop();
        });
    }

    private static void culled(ScenarioBuilder s, String sort) {
        play(s, sort + false);
        s.step("count what is in sight (" + sort + ")", ctx -> {
            int inside = 0, near = 0;
            for (var each : drawn(ctx)) {
                var clip = CLIP.transform(new Vector4f(each.at, 1));
                if (Math.abs(clip.x) < clip.w && Math.abs(clip.y) < clip.w && clip.z > -clip.w) inside++;
                // twice as large as it is
                float room = each.half * 6;
                if (Math.abs(clip.x) < clip.w + room && Math.abs(clip.y) < clip.w + room && clip.z > -clip.w - room) near++;
            }
            ctx.put("inside", inside);
            ctx.put("near", near);
            VfxTest.stop();
        });
        play(s, sort + true);
        s.step("only those are drawn (" + sort + ")", ctx -> {
            int inside = ctx.<Integer>get("inside"), near = ctx.<Integer>get("near"), drawn = drawn(ctx).size();
            ctx.log("in sight %d, at the edge too %d, drawn %d of %d".formatted(inside, near, drawn, COUNT + 100));
            ctx.check(sort + ": what is in sight and little else", drawn >= inside && drawn <= near && drawn < COUNT, inside + " to " + near, drawn);
            VfxTest.stop();
        });
    }

    private static void stretched(ScenarioBuilder s, boolean alongVelocity) {
        var way = new Vector3f(1.2f, 0.5f, 0);
        s.step("fly" + (alongVelocity ? " along the way" : ""), ctx -> {
            VfxTest.graph("stretched" + alongVelocity, graph -> {
                var system = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Lifetime.class, 100f).start(SetAttributeBlock.Velocity.class, way);
                var stretch = graph.addBlock(system.output, StretchBlock.class);
                VFXGraph.setInput(stretch, "bySpeed", 2f);
                VFXGraph.setOption(stretch, StretchBlock.ALONG_VELOCITY, alongVelocity);
            });
            ctx.put("effect", VfxTest.play(ctx, BlockPos.containing(ctx.requirePlayer().getEyePosition()), VfxTest.emitter(VfxTest.path("stretched" + alongVelocity))));
        }).timeoutMs(10_000).waitUntil("it is drawn", ctx -> VfxTest.drawn(ctx.get("effect")) == 1).frames(2)
                .step("longer" + (alongVelocity ? " along the way" : " upwards"), ctx -> {
                    var data = VfxSim.read(emitter(ctx).draws().getFirst().instances(0)).asFloatBuffer();
                    float longer = data.get(4) / data.get(3), turned = new Quaternionf(data.get(8), data.get(9), data.get(10), data.get(11))
                            .transform(new Vector3f(0, 1, 0)).angle(way);
                    ctx.check("by its speed", Math.abs(longer - 3.6f) < 0.01f, 3.6f, longer);
                    ctx.check(alongVelocity ? "stands along its way" : "faces as before", turned < 0.01f == alongVelocity, alongVelocity ? "0" : "more than 0", turned);
                    VfxTest.stop();
                });
    }

    private static VFXEmitter emitter(TestContext ctx) {
        return VfxTest.playing(ctx.get("effect"));
    }

    private static List<Drawn> drawn(TestContext ctx) {
        var draw = emitter(ctx).draws().getFirst();
        ctx.require("it was drawn", draw.instances(0) != null && draw.arguments(0) != null);
        int count = VfxSim.read(draw.arguments(0)).getInt(4);
        var data = VfxSim.read(draw.instances(0));
        var drawn = new ArrayList<Drawn>();
        for (int i = 0; i < count; i++) {
            int at = i * OutputGlsl.QUAD_WORDS * 4;
            drawn.add(new Drawn(new Vector3f(data.getFloat(at), data.getFloat(at + 4), data.getFloat(at + 8)), data.getFloat(at + 12)));
        }
        return drawn;
    }
}
