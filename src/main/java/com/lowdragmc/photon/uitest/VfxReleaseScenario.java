package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.gui.editor.FXDocuments;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL43C;

/** Whatever happens to effects, the GPU objects made for them go: every one that is ours carries a label to count it by. */
@LDLRegisterClient(name = "vfx_release", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxReleaseScenario implements UIScenario {
    private static final int ROUNDS = 5;
    private static final String EDITED = "release_edited";

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(600_000).defaultTimeoutMs(60_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> LightTestConfig.selectShaderPack(null)).frames(5)
                .step("record a cache", VfxCacheScenario::prepare);
        // what is made once and kept: samplers, block shapes, sorts, staging buffers
        for (int i = 0; i < 2; i++) round(s, "warm up");
        settled(s, "to begin with", false);

        for (int i = 0; i < ROUNDS; i++) round(s, "again");
        settled(s, "played and stopped", true);

        s.step("forget some without a word", VfxReleaseScenario::forget);
        settled(s, "forgotten", true);

        s.step("play one that is being edited", ctx -> {
            edit(0);
            VfxTest.play(ctx, ahead(ctx), VfxTest.emitter(VfxTest.path(EDITED)));
        }).ticks(5);
        for (int i = 1; i <= 8; i++) {
            int version = i;
            s.step("save version " + i, ctx -> edit(version)).ticks(4);
        }
        s.step("the last one plays", ctx -> ctx.check("it does", VfxTest.playing().instance().alive() > 0))
                .step("stop it", ctx -> {
                    var path = VfxTest.path(EDITED);
                    VfxTest.clean();
                    ctx.put("playing", List.of());
                    ctx.check("no program for what is not there", VFXPrograms.get(path) == null);
                    VfxCacheScenario.prepare(ctx);
                });
        settled(s, "edited while playing", true);

        editor(s);
        settled(s, "looked at in the editor", true);

        s.step("play everything", VfxReleaseScenario::playAll).ticks(20)
                .step("reload the resources", ctx -> ctx.put("reload", ctx.mc().reloadResourcePacks())).timeoutMs(180_000)
                .waitUntil("the reload finishes", ctx -> ctx.<CompletableFuture<Void>>get("reload").isDone() && ctx.mc().getOverlay() == null)
                .ticks(5)
                .step("gone with the particles of the game", ctx -> all(ctx, false))
                .step("play them again", VfxReleaseScenario::playAll).ticks(5)
                .step("with new programs", ctx -> all(ctx, true))
                .step("stop", ctx -> VfxTest.stop());
        settled(s, "reloaded", true);

        s.step("play everything once more", VfxReleaseScenario::playAll).ticks(20);
        travel(s, Level.NETHER);
        s.ticks(20);
        settled(s, "left with the level", true);
        travel(s, Level.OVERWORLD);
        round(s, "back home");
        settled(s, "back home", true);
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
        s.teardown("clean up", ctx -> {
            VfxTest.clean();
            VfxCacheScenario.forget();
            LightTestConfig.restore();
        });
    }

    private static void round(ScenarioBuilder s, String name) {
        s.step(name, VfxReleaseScenario::playAll).timeoutMs(120_000).ticks(25).step("stop", ctx -> VfxTest.stop()).ticks(2);
    }

    private static void playAll(TestContext ctx) {
        var playing = new ArrayList<BlockEffectExecutor>();
        for (var name : VFXPresets.all().keySet()) {
            playing.add(VfxTest.play(ctx, ahead(ctx), VfxTest.emitter(VFXPresets.path(name))));
        }
        playing.add(VfxTest.play(ctx, ahead(ctx), VfxCacheScenario.cached()));
        ctx.put("playing", playing);
    }

    private static void all(TestContext ctx, boolean there) {
        long playing = ctx.<List<BlockEffectExecutor>>get("playing").stream().filter(executor -> VfxTest.playing(executor).instance() != null).count();
        int expected = there ? ctx.<List<BlockEffectExecutor>>get("playing").size() : 0;
        ctx.check("playing", playing == expected, expected, playing);
    }

    private static BlockPos ahead(TestContext ctx) {
        var player = ctx.requirePlayer();
        var look = player.getLookAngle();
        return BlockPos.containing(player.position().add(new Vec3(look.x, 0, look.z).normalize().scale(8)));
    }

    /** Nobody closes them: they go with the last reference to them. */
    private static void forget(TestContext ctx) {
        for (int i = 0; i < 4; i++) {
            float lifetime = 1 + i;
            new VfxSim(graph -> new VfxGraphs(graph).burst(8).start(SetAttributeBlock.Lifetime.class, lifetime)).run(0.1);
        }
        new VfxSim(VfxSmokeScenario::calm).run(0.1);
    }

    private static void edit(int version) {
        VfxTest.graph(EDITED, graph -> new VfxGraphs(graph).rate(100).start(SetAttributeBlock.Lifetime.class, 1 + version * 0.1f));
    }

    private static void editor(ScenarioBuilder s) {
        for (var preset : List.of("fire", "mesh_dust")) {
            VfxEditing.open(s, preset);
            s.ticks(10).step("close it", ctx -> ctx.mc().setScreen(null)).frames(5).step("forget it", ctx -> ctx.put("view", "closed"));
        }
        s.openModularUI("the effect editor", ctx -> new ModularUI(UI.of(EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new)))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class).awaitModularUI()
                .waitUntil("it is there", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("with haze and water", ctx -> {
                    var project = new FXProject();
                    for (var name : List.of("sandstorm", "water_jet")) project.getFx().getFxData().objects().add(VfxTest.emitter(VFXPresets.path(name)));
                    KilaUiTestKit.editor(ctx).loadProject(project, null);
                }).ticks(30)
                .step("both play", ctx -> {
                    var emitters = KilaUiTestKit.editor(ctx).runtime.objects.values().stream().filter(VFXEmitter.class::isInstance).map(VFXEmitter.class::cast).toList();
                    ctx.check("two", emitters.size() == 2 && emitters.stream().allMatch(emitter -> emitter.instance() != null), 2, emitters);
                })
                .step("its screen is taken away, as when the connection is lost", ctx -> {
                    ctx.mc().setScreen(null);
                    FXDocuments.levelUnloaded();
                }).frames(5);
    }

    private static void travel(ScenarioBuilder s, net.minecraft.resources.ResourceKey<Level> to) {
        s.server("travel", sc -> {
            var player = sc.player();
            var level = player.server.getLevel(to);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, player.getX(), 100, player.getZ(), player.getYRot(), player.getXRot());
        }).waitUntil("there", ctx -> ctx.level() != null && ctx.level().dimension() == to && ctx.mc().screen == null).ticks(20);
    }

    // ---- counting ----------------------------------------------------------------------------

    private static void settled(ScenarioBuilder s, String name, boolean compare) {
        s.step("start counting", ctx -> ctx.put("counts", new ArrayList<Map<String, Integer>>()))
                .waitUntil("nothing goes any more: " + name, ctx -> {
                    System.gc();
                    var counts = ctx.<List<Map<String, Integer>>>get("counts");
                    counts.add(count());
                    int looks = counts.size();
                    return looks > 20 && new java.util.HashSet<>(counts.subList(looks - 10, looks)).size() == 1;
                })
                .step(name, ctx -> {
                    var now = ctx.<List<Map<String, Integer>>>get("counts").getLast();
                    ctx.log(name + ": " + now);
                    if (!compare) {
                        ctx.check("it all has a label", now.containsKey("buffer vfx block shapes"), "vfx block shapes", now.keySet());
                        ctx.put("before", now);
                        return;
                    }
                    var before = ctx.<Map<String, Integer>>get("before");
                    var more = new TreeMap<String, String>();
                    now.forEach((what, number) -> {
                        int was = before.getOrDefault(what, 0);
                        if (number > was) more.put(what, was + " -> " + number);
                    });
                    ctx.check(name + ": nothing is left", more.isEmpty(), Map.of(), more);
                });
    }

    private static Map<String, Integer> count() {
        var counts = new TreeMap<String, Integer>();
        count(counts, "buffer ", GL43C.GL_BUFFER, GL15C::glIsBuffer, GL15C.glGenBuffers(), GL15C::glDeleteBuffers);
        count(counts, "program ", GL43C.GL_PROGRAM, GL20C::glIsProgram, GL20C.glCreateProgram(), GL20C::glDeleteProgram);
        count(counts, "texture ", GL11C.GL_TEXTURE, GL11C::glIsTexture, GL11C.glGenTextures(), GL11C::glDeleteTextures);
        return counts;
    }

    /** Names are given out from the bottom, so that all there are lie not far above a new one. */
    private static void count(Map<String, Integer> counts, String kind, int type, IntPredicate exists, int newest, java.util.function.IntConsumer delete) {
        delete.accept(newest);
        for (int id = 1; id < newest + 8192; id++) {
            if (!exists.test(id)) continue;
            var label = GL43C.glGetObjectLabel(type, id);
            if (label.startsWith("photon ")) counts.merge(kind + label.substring(7), 1, Integer::sum);
        }
    }
}
