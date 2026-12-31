package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL33C;

/** What the GPU needs for a frame with shadows of particles and without, under the first pack there is. */
@LDLRegisterClient(name = "vfx_shadow_cost", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxShadowCostScenario implements UIScenario {
    private static final int FRAMES = 240;
    private static final Deque<int[]> WAITING = new ArrayDeque<>();
    private static final List<Double> TIMES = new ArrayList<>();
    private static final double[] LAST = new double[2];
    private static int begin;
    private static final Consumer<RenderFrameEvent.Pre> BEGIN = event -> begin = stamp();
    private static final Consumer<RenderFrameEvent.Post> END = event -> {
        if (begin != 0) WAITING.add(new int[]{begin, stamp()});
        begin = 0;
        while (WAITING.size() > 6) {
            var frame = WAITING.poll();
            TIMES.add((GL33C.glGetQueryObjectui64(frame[1], GL33C.GL_QUERY_RESULT) - GL33C.glGetQueryObjectui64(frame[0], GL33C.GL_QUERY_RESULT)) / 1e6);
            GL33C.glDeleteQueries(frame);
        }
    };

    private static int stamp() {
        int query = GL33C.glGenQueries();
        GL33C.glQueryCounter(query, GL33C.GL_TIMESTAMP);
        return query;
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon").requiresWorld(true).scenarioTimeoutMs(300_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        var pack = IrisPackSceneScenario.packs(s).stream().findFirst().orElse(null);
        s.step("load " + pack, ctx -> {
                    LightTestConfig.set(ctx.mc().options.enableVsync(), false);
                    LightTestConfig.set(ctx.mc().options.framerateLimit(), 260);
                    LightTestConfig.selectShaderPack(pack);
                    NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, BEGIN);
                    NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, END);
                })
                .timeoutMs(60_000).waitUntil("it is there", ctx -> IrisCompat.isUsingShaderPack()).ticks(60);
        for (int count : new int[]{10_000, 100_000, 390_000}) for (boolean shadows : new boolean[]{false, true}) measure(s, count + " quads", count, false, shadows);
        for (boolean shadows : new boolean[]{false, true}) measure(s, "1000 balls of 768 triangles", 1000, true, shadows);
        s.teardown("stop", ctx -> {
            NeoForge.EVENT_BUS.unregister(BEGIN);
            NeoForge.EVENT_BUS.unregister(END);
            VfxTest.clean();
            LightTestConfig.restore();
        });
    }

    private static void measure(ScenarioBuilder s, String what, int count, boolean balls, boolean shadows) {
        var name = what + (shadows ? " with shadows" : " without");
        s.step("play " + name, ctx -> {
                    VfxTest.stop();
                    var player = ctx.requirePlayer();
                    var look = player.getLookAngle();
                    VfxTest.play(ctx, BlockPos.containing(player.getEyePosition().add(new Vec3(look.x, 0.2, look.z).normalize().scale(9))), VfxTest.emitter(VfxTest.graph(name, graph -> {
                        var system = graph.system().capacity(count);
                        system.spawn(SpawnBurstBlock.class).input("count", (float) count);
                        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
                        system.start(SetAttributeBlock.Size.class).input("value", balls ? 0.2f : 0.03f);
                        system.start(SetAttributeBlock.Position.class).between(new Vector3f(-4), new Vector3f(4));
                        system.update(TurbulenceBlock.class);
                        system.output(balls ? MeshOutputContext.class : QuadOutputContext.class).option(OutputContext.SHADOW, shadows)
                                .material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.OPAQUE)
                                .look(look2 -> {
                                    if (balls) look2.setModel(new MeshData(new ObjModelSource(Photon.id("models/sphere.obj"))));
                                });
                    })));
                })
                .timeoutMs(20_000).waitUntil(name + " are there", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().alive() == count)
                .frames(60).step("begin", ctx -> TIMES.clear()).frames(FRAMES)
                .step("measure " + name, ctx -> {
                    var times = TIMES.stream().mapToDouble(d -> d).sorted().toArray();
                    LAST[shadows ? 1 : 0] = times[times.length / 2];
                    if (!shadows) return;
                    double more = LAST[1] - LAST[0];
                    ctx.log("%s: %.3f ms a frame, %.3f with shadows: %.3f more".formatted(what, LAST[0], LAST[1], more));
                    ctx.check(what + " throw them for little", more < 6, "< 6 ms", more);
                });
    }
}
