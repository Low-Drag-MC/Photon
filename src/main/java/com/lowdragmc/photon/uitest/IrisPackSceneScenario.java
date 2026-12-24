package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.compat.iris.CompositeCutContext;
import com.lowdragmc.photon.client.compat.iris.CompositeCutListener;
import com.lowdragmc.photon.client.compat.iris.CompositeCuts;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A layer of known colours, laid over the scene inside every pack in {@code shaderpacks/}, has to come out on the
 * screen in those colours, by day and by night; and measuring what the pack makes of them must not show.
 */
@LDLRegisterClient(name = "iris_pack_scene", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class IrisPackSceneScenario implements UIScenario {
    private static final int LOAD_WAIT_FRAMES = 1200;
    private static final int READY_WAIT_FRAMES = 400;
    /** One keeps no unprocessed scene, one keeps it in a quarter of the buffer, one changes it before it shows it. */
    private static final Set<String> REFUSED = Set.of("miniature-shader-2.18.11.zip", "SEUS PTGI HRR Test 2.1 GFME v1.9.zip",
            "Revoxelation Primitive Demo V.zip");

    /** What a pack does to anything of that colour in that place, its own lamps and walls included. */
    private record Known(String captures, double median, double most) {
    }

    private static final List<Known> KNOWN = List.of(
            // divides the picture by its fog in the pass with the tone curve: whatever lies over the night sky is dark
            new Known("(ComplementaryReimagined|rethinking_voxels).*_night", 14, 90),
            // blooms whatever is bright at night, most of all inside of it; the second one also washes pure colours out
            new Known("Robobo.*_night", 36, 64),
            new Known("Bliss.*_night", 32, 56));

    private static final List<Block> BLOCKS = List.of(Blocks.WHITE_CONCRETE, Blocks.RED_CONCRETE, Blocks.ORANGE_CONCRETE,
            Blocks.YELLOW_CONCRETE, Blocks.LIME_CONCRETE, Blocks.GREEN_CONCRETE, Blocks.CYAN_CONCRETE, Blocks.BLUE_CONCRETE,
            Blocks.PURPLE_CONCRETE, Blocks.MAGENTA_CONCRETE, Blocks.PINK_CONCRETE, Blocks.BROWN_CONCRETE, Blocks.GRAY_CONCRETE,
            Blocks.BLACK_CONCRETE, Blocks.OBSIDIAN);

    /** At the edges, and one behind a patch: their bloom rightly lies over whatever is near them. */
    private static boolean isLamp(int x, int y) {
        return x == 8 || x == -9 ? y % 2 == 0 : x == 0 && y == 1;
    }

    private static final int COLUMNS = 8;
    private static final String[] ROWS = {"greys", "colours", "half", "added"};
    /** Row by row: red, green, blue, multiplied by the coverage, which comes last. */
    private static final float[][] PATCHES = {
            {.05f, .05f, .05f, 1}, {.15f, .15f, .15f, 1}, {.3f, .3f, .3f, 1}, {.45f, .45f, .45f, 1},
            {.6f, .6f, .6f, 1}, {.75f, .75f, .75f, 1}, {.85f, .85f, .85f, 1}, {.92f, .92f, .92f, 1},
            {.8f, .1f, .1f, 1}, {.1f, .8f, .1f, 1}, {.1f, .1f, .8f, 1}, {.8f, .8f, .1f, 1},
            {.1f, .7f, .8f, 1}, {.7f, .1f, .7f, 1}, {.9f, .5f, .1f, 1}, {.4f, .2f, .1f, 1},
            {0, 0, 0, .5f}, {.2f, .2f, .2f, .5f}, {.4f, .4f, .4f, .5f}, {.4f, .05f, .05f, .5f},
            {.05f, .4f, .05f, .5f}, {.05f, .05f, .4f, .5f}, {.4f, .3f, .05f, .5f}, {.05f, .1f, .1f, .2f},
            {.05f, .05f, .05f, 0}, {.1f, .1f, .1f, 0}, {.2f, .2f, .2f, 0}, {.3f, .3f, .3f, 0},
            {.3f, 0, 0, 0}, {0, .3f, 0, 0}, {0, 0, .3f, 0}, {.2f, .1f, 0, 0}};

    private static boolean asking;
    private static boolean submitting;
    private static boolean blacks;
    private static boolean missed;
    private static PackScene.Plan plan;
    private static HDRTarget layer;
    private static final GpuClock CLOCK = new GpuClock();

    private static final Consumer<RenderLevelStageEvent> SUBMIT = event -> {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !asking) return;
        plan = PackScene.planned();
        if (!submitting || plan == null) return;
        int bound = GlStateManager.getBoundFramebuffer();
        if (layer == null || layer.width != plan.width() || layer.height != plan.height()) paint(plan);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        PackScene.submit(PackScene.EFFECTS, layer.getColorTextureId(), PackScene.LayerAlpha.COVERAGE, () -> missed = true);
    };

    private static void submit(boolean black) {
        submitting = true;
        blacks = black;
        forget();
    }

    private static void forget() {
        if (layer != null) layer.destroyBuffers();
        layer = null;
    }

    private static void paint(PackScene.Plan plan) {
        forget();
        layer = new HDRTarget(plan.width(), plan.height(), GL11.GL_LINEAR, false);
        RenderSystem.colorMask(true, true, true, true);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, layer.frameBufferId);
        for (int i = -1; i < PATCHES.length; i++) {
            float[] color = i < 0 ? new float[4] : blacks ? new float[]{0, 0, 0, 1} : PATCHES[i];
            if (i >= 0) {
                var at = patch(i, plan.width(), plan.height(), 1);
                RenderSystem.enableScissor(at.left(), plan.height() - at.bottom(), at.right() - at.left(), at.bottom() - at.top());
            }
            GL30.glClearBufferfv(GL11.GL_COLOR, 0, color);
        }
        RenderSystem.disableScissor();
    }

    /** @param fraction of the patch, around its middle; y goes down */
    private static ScreenshotCompare.Region patch(int index, int width, int height, float fraction) {
        float x = 0.15f + 0.7f * (index % COLUMNS) / (COLUMNS - 1);
        float y = 0.2f + 0.6f * (index / COLUMNS) / (ROWS.length - 1);
        float half = width * 0.02f * fraction;
        return new ScreenshotCompare.Region((int) (x * width - half), (int) (y * height - half), (int) (x * width + half),
                (int) (y * height + half));
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(1_800_000).defaultTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("a colourful view", ctx -> {
            ctx.put("hideGui", ctx.mc().options.hideGui);
            ctx.mc().options.hideGui = true;
            var player = ctx.requirePlayer();
            var server = ctx.mc().getSingleplayerServer();
            var level = server.overworld();
            var at = player.blockPosition();
            server.execute(() -> {
                level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
                level.setWeatherParameters(1_000_000, 0, false, false);
                for (int x = -9; x < 9; x++) {
                    for (int y = 0; y < 6; y++) {
                        var block = isLamp(x, y) ? Blocks.SEA_LANTERN : BLOCKS.get(Math.floorMod(x + 9 + y * 5, BLOCKS.size()));
                        level.setBlockAndUpdate(new BlockPos(at.getX() + x, at.getY() + y, at.getZ() + 9), block.defaultBlockState());
                    }
                }
                // a roofed corner for the darks
                for (int x = 2; x < 9; x++) {
                    for (int z = 4; z < 9; z++) {
                        level.setBlockAndUpdate(new BlockPos(at.getX() + x, at.getY() + 6, at.getZ() + z), Blocks.STONE.defaultBlockState());
                    }
                }
            });
            player.setYRot(0);
            player.setXRot(-8);
            NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, SUBMIT);
        });
        try (var files = Files.list(Minecraft.getInstance().gameDirectory.toPath().resolve("shaderpacks"))) {
            files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".zip")).sorted()
                    .forEach(pack -> define(s, pack));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        s.teardown("nothing is submitted any more", ctx -> {
            NeoForge.EVENT_BUS.unregister(SUBMIT);
            CompositeCuts.unregister(CLOCK);
            asking = submitting = false;
            forget();
        }).teardown("restore", ctx -> {
            Boolean hideGui = ctx.get("hideGui");
            ctx.mc().options.hideGui = hideGui != null && hideGui;
            LightTestConfig.restore();
        });
    }

    private static void define(ScenarioBuilder s, String pack) {
        String only = System.getenv("PHOTON_TEST_PACKS");
        if (only != null && !pack.matches(only)) return;
        int[] waited = {0};
        s.step("load " + pack, ctx -> {
                    time(ctx, 6000);
                    LightTestConfig.selectShaderPack(pack);
                })
                .step("wait for " + pack, ctx -> {
                    if (!IrisCompat.isUsingShaderPack() && ++waited[0] < LOAD_WAIT_FRAMES) ctx.repeat(pack);
                });
        // some write their name across the picture first
        settle(s, pack + " by day", 10_000);
        shown(s, pack, "day");
        if (REFUSED.contains(pack)) return;
        s.step("night", ctx -> time(ctx, 18000));
        settle(s, pack + " by night", 6_000);
        shown(s, pack, "night");
    }

    /** Packs adapt their exposure in seconds, not in frames. */
    private static void settle(ScenarioBuilder s, String what, long millis) {
        long[] until = {0};
        s.step("let the eye get used to " + what, ctx -> {
            if (until[0] == 0) until[0] = System.currentTimeMillis() + millis;
            if (System.currentTimeMillis() < until[0]) ctx.repeat(what);
        });
    }

    private static void time(TestContext ctx, long time) {
        var server = ctx.mc().getSingleplayerServer();
        server.execute(() -> server.overworld().setDayTime(time));
    }

    private static void shown(ScenarioBuilder s, String pack, String when) {
        String name = pack.replaceAll("[^A-Za-z0-9.]+", "_").replace(".zip", "") + "_" + when;
        boolean refused = REFUSED.contains(pack);
        int[] waited = {0};
        s.step("the clock by itself (" + name + ")", ctx -> CompositeCuts.register(CLOCK))
                .frames(30)
                .step("that took (" + name + ")", ctx -> ctx.log(name + ": nothing " + CLOCK.stop()))
                .screenshot("packscene_before_" + name)
                .frames(12)
                .screenshot("packscene_unasked_" + name)
                .step("ask (" + name + ")", ctx -> {
                    asking = true;
                    plan = null;
                    missed = false;
                })
                .step("wait for the plan (" + name + ")", ctx -> {
                    boolean settled = plan != null || String.valueOf(IrisCompat.packSceneStatus()).startsWith("not possible");
                    if (!settled && ++waited[0] < READY_WAIT_FRAMES) ctx.repeat(name);
                })
                .check(refused ? "it is refused (" + name + ")" : "the pack is understood (" + name + ")", ctx -> {
                    ctx.log("%s: %d frames, %s, %s".formatted(name, waited[0], plan, IrisCompat.packSceneStatus()));
                    return refused ? String.valueOf(IrisCompat.packSceneStatus()).startsWith("not possible") : plan != null;
                });
        if (refused) {
            s.step("stop asking (" + name + ")", ctx -> asking = false);
            return;
        }
        s.step("start the clock (" + name + ")", ctx -> CompositeCuts.register(CLOCK))
                .frames(30)
                .step("measuring took (" + name + ")", ctx -> ctx.log(name + ": measuring " + CLOCK.stop()))
                .screenshot("packscene_asked_" + name)
                .check("measuring does not show (" + name + ")", ctx -> {
                    double unasked = different(ctx, "packscene_before_" + name, "packscene_unasked_" + name);
                    double asked = different(ctx, "packscene_unasked_" + name, "packscene_asked_" + name);
                    ctx.log("%s: %.4f of the pixels change by themselves, %.4f while measuring".formatted(name, unasked, asked));
                    return asked < unasked * 1.5 + 0.02;
                })
                .step("submit black patches (" + name + ")", ctx -> submit(true))
                .frames(40)
                .screenshot("packscene_blacks_" + name)
                .step("submit (" + name + ")", ctx -> {
                    submit(false);
                    CompositeCuts.register(CLOCK);
                })
                .frames(40)
                .screenshot("packscene_layer_" + name)
                .step("stop (" + name + ")", ctx -> {
                    ctx.log(name + ": with the layer " + CLOCK.stop() + ", " + IrisCompat.packSceneStatus());
                    submitting = asking = false;
                })
                .check("the layer shows in its colours (" + name + ")", ctx -> !missed && inItsColours(ctx, name));
        // long enough to fall asleep
        s.frames(130);
    }

    private static double different(TestContext ctx, String a, String b) {
        var first = ScreenshotCompare.load(ctx, a);
        var second = ScreenshotCompare.load(ctx, b);
        ctx.require("the captures exist (" + a + ")", first != null && second != null);
        // around the middle, where the pack is measured
        return first.diff(second, 24, first.middle(0.6)).fraction();
    }

    /**
     * What the pack lays over the picture counts as right: what black patches show in the same places, and the
     * patches' own glow, as much of it as falls on what is beside them. So does an exposure that follows the patches
     * and changes the scene, but not them.
     */
    private static boolean inItsColours(TestContext ctx, String name) {
        var under = ScreenshotCompare.load(ctx, "packscene_asked_" + name);
        var blacks = ScreenshotCompare.load(ctx, "packscene_blacks_" + name);
        var shown = ScreenshotCompare.load(ctx, "packscene_layer_" + name);
        ctx.require("the captures exist (" + name + ")", under != null && blacks != null && shown != null);
        double sinceUnder = grass(shown) / grass(under), sinceBlacks = grass(shown) / grass(blacks);
        double[] errors = new double[PATCHES.length];
        var all = new StringBuilder();
        for (int i = 0; i < PATCHES.length; i++) {
            var region = patch(i, shown.whole().right(), shown.whole().bottom(), 0.5f);
            double[] was = under.mean(region), black = blacks.mean(region), is = shown.mean(region);
            double[] beside = beside(shown, i), besideBlack = beside(blacks, i);
            float[] patch = PATCHES[i];
            double[] off = new double[3];
            for (int c = 0; c < 3; c++) {
                double haze = light(black[c]) * sinceBlacks;
                double glow = Math.max(light(beside[c]) - light(besideBlack[c]) * sinceBlacks, 0);
                double scene = shownAs(Math.max(light(was[c]) * sinceUnder - haze, 0));
                double goal = Math.min(patch[c] * 255 + (1 - patch[3]) * scene, 240);
                off[c] = is[c] - Math.min(shownAs(light(goal) + haze + glow), 255);
                errors[i] = Math.max(errors[i], Math.abs(off[c]));
            }
            if (i % COLUMNS == 0) all.append("\n    ").append(ROWS[i / COLUMNS]).append(':');
            all.append(" %.0f (%+.0f %+.0f %+.0f)".formatted(errors[i], off[0], off[1], off[2]));
        }
        double[] sorted = errors.clone();
        Arrays.sort(sorted);
        double median = sorted[sorted.length / 2], most = sorted[sorted.length * 9 / 10];
        ctx.log("%s: off by %.0f, %.0f at worst but a tenth%s".formatted(name, median, most, all));
        for (var known : KNOWN) {
            if (name.matches(known.captures)) return median < known.median && most < known.most;
        }
        // half of the packs mix colours in their tone curve, and have no pure ones to show
        return median < 14 && most < 40;
    }

    /** The light of the ground below all patches. */
    private static double grass(ScreenshotCompare picture) {
        int width = picture.whole().right(), height = picture.whole().bottom();
        double[] mean = picture.mean(new ScreenshotCompare.Region(width / 10, height * 9 / 10, width * 9 / 10, height));
        return light(mean[0]) + light(mean[1]) + light(mean[2]);
    }

    /** The mean of two strips left and right of a patch. */
    private static double[] beside(ScreenshotCompare picture, int index) {
        var patch = patch(index, picture.whole().right(), picture.whole().bottom(), 1);
        int width = (patch.right() - patch.left()) / 5;
        double[] left = picture.mean(new ScreenshotCompare.Region(patch.left() - 2 * width, patch.top(), patch.left() - width, patch.bottom()));
        double[] right = picture.mean(new ScreenshotCompare.Region(patch.right() + width, patch.top(), patch.right() + 2 * width, patch.bottom()));
        for (int c = 0; c < left.length; c++) left[c] = (left[c] + right[c]) / 2;
        return left;
    }

    private static double light(double shown) {
        return Math.pow(shown / 255, 2.2);
    }

    private static double shownAs(double light) {
        return Math.pow(light, 1 / 2.2) * 255;
    }

    /** What Photon's own work at the cuts costs: it asks before the others are called and is called after them. */
    private static final class GpuClock implements CompositeCutListener {
        private final List<int[]> spans = new ArrayList<>();
        private int began;
        private long beganCpu;
        private long cpu;
        private int frames;

        @Override
        public boolean wants(String passName) {
            if (began == 0) {
                began = now();
                beganCpu = System.nanoTime();
            }
            return true;
        }

        @Override
        public void beforePass(String passName, CompositeCutContext context) {
            cpu += System.nanoTime() - beganCpu;
            spans.add(new int[]{began, now()});
            began = 0;
            if (passName.equals(CompositeCuts.FINAL)) frames++;
        }

        private static int now() {
            int query = GL15.glGenQueries();
            GL33.glQueryCounter(query, GL33.GL_TIMESTAMP);
            return query;
        }

        String stop() {
            CompositeCuts.unregister(this);
            long gpu = 0;
            for (var span : spans) {
                gpu += GL33.glGetQueryObjecti64(span[1], GL15.GL_QUERY_RESULT) - GL33.glGetQueryObjecti64(span[0], GL15.GL_QUERY_RESULT);
                GL15.glDeleteQueries(span);
            }
            var text = "%.0f us of the GPU and %.0f us of the CPU a frame, at %d cuts".formatted(gpu / 1e3 / Math.max(frames, 1),
                    cpu / 1e3 / Math.max(frames, 1), spans.size() / Math.max(frames, 1));
            spans.clear();
            began = 0;
            cpu = 0;
            frames = 0;
            return text;
        }
    }
}
