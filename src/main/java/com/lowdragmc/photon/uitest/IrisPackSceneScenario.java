package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.lowdragmc.photon.client.compat.iris.cut.TonePatches;
import com.lowdragmc.photon.client.postfx.runtime.SceneBlit;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FogType;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * A layer of known colours, laid over the scene inside every pack in {@code shaderpacks/}, has to come out on the
 * screen in those colours, by day and by night, in a cave and in the Nether, and roughly so before a dark or a rainy sky;
 * and measuring what the pack makes of them must not show.
 */
@LDLRegisterClient(name = "iris_pack_scene", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class IrisPackSceneScenario implements UIScenario {
    private static final int LOAD_WAIT_FRAMES = 1200;
    private static final int READY_WAIT_MILLIS = 60_000;
    /** Pictures taken in the first moments under water. */
    private static final int UNDER_WATER = 6;
    /** One keeps no unprocessed scene, one keeps it in a quarter of the buffer, one changes it before it shows it. */
    static final Map<String, String> REFUSED = Map.of("miniature-shader-2.18.11.zip", "no pass has a tone curve",
            "SEUS PTGI HRR Test 2.1 GFME v1.9.zip", "is not the picture on the screen",
            "Revoxelation Primitive Demo V.zip", "are not the ones it shows");
    /** Checked one by one with a marker painted there. */
    private static final Map<String, String> CUTS = Map.ofEntries(
            Map.entry("BSL_v10.0.zip", "composite1 into colortex0"),
            Map.entry("BSL_v10.1.3.zip", "composite1 into colortex0"),
            Map.entry("Bliss_v2.1.2_(Chocapic13_Shaders_edit).zip", "composite5 into colortex3"),
            Map.entry("ComplementaryReimagined_r5.5.1.zip", "composite3 into colortex0"),
            Map.entry("Derivative Main d24.4.14.zip", "composite3 into colortex4"),
            Map.entry("KappaPT_v18.13_2026-5-13_13.21.zip", "composite4 into colortex0"),
            Map.entry("Kappa_v5.4_T2.zip", "composite4 into colortex0"),
            Map.entry("NostalgiaVX_v11.15_2026-5-13_13.35.zip", "composite5 into colortex0"),
            Map.entry("Nostalgia_v5.2_T2.zip", "composite4 into colortex0"),
            Map.entry("Potato_v1.0b.zip", "composite3 into colortex0"),
            Map.entry("RRe36-shader_v10.1.zip", "composite2 into colortex0"),
            Map.entry("Robobo1221s shaders V 6.0 Extreme.zip", "final into colortex0"),
            Map.entry("Solas Shader V3.6.zip", "composite13 into colortex0"),
            Map.entry("Sundial Dev Build 2026-07-04.zip", "composite8 into colortex5"),
            Map.entry("iterationRP Alpha 0.8.25.zip", "composite65 into colortex6"),
            Map.entry("iterationRP Alpha 0.8.26 hotfix.zip", "composite65 into colortex6"),
            Map.entry("iterationT 3.2.0.zip", "composite7 into colortex1"),
            Map.entry("photon_v1.3b.zip", "composite4 into colortex0"),
            Map.entry("rethinking-voxels_r0.1-beta9.zip", "composite3 into colortex0"));
    /** One has its fog in the last pass that still knows the world. */
    private static final Map<String, String> REFUSED_IN_THE_NETHER = Map.of("Derivative Main d24.4.14.zip",
            "no pass between the world's buffers and the post effects");

    /** What a pack does to anything of that colour in that place, its own lamps and walls included. */
    private record Known(String captures, double median, double most, double bright) {
    }

    private static final List<Known> KNOWN = List.of(
            // blooms whatever is bright in the dark, most of all inside of it; the second one also washes pure colours out
            new Known("Robobo.*_(night|cave|nether)", 36, 64, 100),
            new Known("Bliss.*_(night|cave|nether)", 36, 60, 75),
            // cannot show pure ones, least of all once its exposure has followed them
            new Known("iterationRP.*_nether", 18, 46, 50));

    /**
     * Next to nothing comes through before the sky, and in the first one the falling rain leaves the greys out of order
     * on the ground.
     */
    private static final Pattern MAY_STAY_OUT = Pattern.compile("(Bliss|Sundial).*_rain");

    private static final List<Block> BLOCKS = List.of(Blocks.WHITE_CONCRETE, Blocks.RED_CONCRETE, Blocks.ORANGE_CONCRETE,
            Blocks.YELLOW_CONCRETE, Blocks.LIME_CONCRETE, Blocks.GREEN_CONCRETE, Blocks.CYAN_CONCRETE, Blocks.BLUE_CONCRETE,
            Blocks.PURPLE_CONCRETE, Blocks.MAGENTA_CONCRETE, Blocks.PINK_CONCRETE, Blocks.BROWN_CONCRETE, Blocks.GRAY_CONCRETE,
            Blocks.BLACK_CONCRETE, Blocks.OBSIDIAN);

    /** At the edges, and one behind a patch: their bloom rightly lies over whatever is near them. */
    private static boolean isLamp(int x, int y) {
        return x == 8 || x == -9 ? y % 2 == 0 : x == 0 && y == 1;
    }

    private static final int COLUMNS = 8;
    private static final String[] ROWS = {"bright", "greys", "colours", "half", "added"};
    /** Of their middles, from the top: between the lamps at the edges of the wall. */
    private static final float[] ROW_HEIGHTS = {0.07f, 0.2f, 0.4f, 0.6f, 0.8f};
    /** Row by row: red, green, blue, multiplied by the coverage, which comes last. */
    private static final float[][] PATCHES = {
            {1.5f, .35f, .05f, 1}, {2, .6f, .1f, 1}, {3, 1.2f, .2f, 1}, {4, 2, .5f, 1},
            {.3f, 1.2f, 4, 1}, {2, .3f, 3, 1}, {1.5f, .6f, .1f, .5f}, {1.5f, 1.5f, 1.5f, 1},
            {.05f, .05f, .05f, 1}, {.15f, .15f, .15f, 1}, {.3f, .3f, .3f, 1}, {.45f, .45f, .45f, 1},
            {.6f, .6f, .6f, 1}, {.75f, .75f, .75f, 1}, {.85f, .85f, .85f, 1}, {.92f, .92f, .92f, 1},
            {.8f, .1f, .1f, 1}, {.1f, .8f, .1f, 1}, {.1f, .1f, .8f, 1}, {.8f, .8f, .1f, 1},
            {.1f, .7f, .8f, 1}, {.7f, .1f, .7f, 1}, {.9f, .5f, .1f, 1}, {.4f, .2f, .1f, 1},
            {0, 0, 0, .5f}, {.2f, .2f, .2f, .5f}, {.4f, .4f, .4f, .5f}, {.4f, .05f, .05f, .5f},
            {.05f, .4f, .05f, .5f}, {.05f, .05f, .4f, .5f}, {.4f, .3f, .05f, .5f}, {.05f, .1f, .1f, .2f},
            {.05f, .05f, .05f, 0}, {.1f, .1f, .1f, 0}, {.2f, .2f, .2f, 0}, {.3f, .3f, .3f, 0},
            {.3f, 0, 0, 0}, {0, .3f, 0, 0}, {0, 0, .3f, 0}, {.2f, .1f, 0, 0}};

    /** The bright row by itself: in the dark its light alone turns down the exposure of all the others. */
    private enum Painted {
        BLACK, OTHERS, BRIGHT;

        private boolean has(int patch) {
            return this == BLACK || (patch < COLUMNS) == (this == BRIGHT);
        }
    }

    private static boolean asking;
    private static boolean submitting;
    private static Painted painted;
    /** One patch over much of the view instead of the others, bright enough to set the pack's exposure. */
    private enum Large {
        MIDDLE(0.25f, 0.1f, 0.75f, 0.75f), ALL(0, 0, 1, 1), HALF(0, 0, 0.5f, 1), THIRD(0, 0, 0.35f, 1), QUARTER(0, 0, 0.25f, 1);

        private final float left, top, right, bottom;

        Large(float left, float top, float right, float bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        private ScreenshotCompare.Region of(int width, int height) {
            return new ScreenshotCompare.Region((int) (left * width), (int) (top * height), (int) (right * width),
                    (int) (bottom * height));
        }
    }

    private static @Nullable Large large;
    private static final float[] LARGE = {1, .6f, .9f, 1}, SMOKE = {.02f, .02f, .02f, .5f};
    private static float[] largeColor = LARGE;
    private static final long FADING_MILLIS = 700;
    /** When it is all there, painted anew every frame until then. */
    private static long fadedIn;
    /** How often it was to go over the finished frame, though there was a plan. */
    private static int misses;
    /** How often what changes the picture itself was done to the picture and to the frame. */
    private static int bentTwice;
    private static PackScene.Plan plan;
    /** How often there was a plan again after there was none. */
    private static int returns;
    /** What there was to say each time there was none any more. */
    private static final List<String> REASONS = new ArrayList<>();
    /** The upper half of the patches, and the lower one with what is still seen through them for alpha. */
    private static final HDRTarget[] LAYERS = new HDRTarget[2];
    private static final Errors ERRORS = new Errors();

    private static final Consumer<RenderLevelStageEvent> SUBMIT = event -> {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !asking) return;
        boolean none = plan == null;
        plan = PackScene.planned();
        if (none && plan != null) returns++;
        if (!none && plan == null) REASONS.add(IrisCompat.packSceneStatus());
        if (!submitting || plan == null) return;
        int bound = GlStateManager.getBoundFramebuffer();
        boolean fading = fadedIn != 0;
        var frame = Minecraft.getInstance().getMainRenderTarget();
        // what may go over the frame is as large as that
        int width = large == null ? plan.width() : frame.width, height = large == null ? plan.height() : frame.height;
        if (fading || LAYERS[0] == null || LAYERS[0].width != width || LAYERS[0].height != height) paint(width, height);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        PackScene.submit(1, LAYERS[1].getColorTextureId(), PackScene.LayerAlpha.SEEN_THROUGH, () -> {
        });
        PackScene.submit(PackScene.EFFECTS, LAYERS[0].getColorTextureId(), PackScene.LayerAlpha.COVERAGE, () -> {
            misses++;
            int layer = LAYERS[0].getColorTextureId();
            if (large != null) SceneBlit.compositePremultipliedToBound(layer, false);
        });
        PackScene.drawInto(PackScene.EFFECTS - 1, picture -> disturb());
        boolean[] isInside = {false};
        PackScene.drawInto(2, picture -> isInside[0] = true, () -> {
            if (isInside[0]) bentTwice++;
        });
    };

    /** All that a mod may leave behind it in the pack's picture: neither the layers after it nor the pack are to notice. */
    private static void disturb() {
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE);
        RenderSystem.blendEquation(GL14.GL_MAX);
        RenderSystem.enableCull();
        GL11.glCullFace(GL11.GL_FRONT);
        RenderSystem.enablePolygonOffset();
        RenderSystem.enableScissor(0, 0, 1, 1);
        RenderSystem.viewport(0, 0, 1, 1);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        RenderSystem.activeTexture(GL13.GL_TEXTURE7);
    }

    private static void submit(Painted what) {
        submitting = true;
        painted = what;
        forget();
    }

    private static void forget() {
        for (int i = 0; i < LAYERS.length; i++) {
            if (LAYERS[i] != null) LAYERS[i].destroyBuffers();
            LAYERS[i] = null;
        }
    }

    private static void paint(int width, int height) {
        forget();
        float shown = Math.clamp(1 - (fadedIn - System.currentTimeMillis()) / (float) FADING_MILLIS, 0, 1);
        if (shown == 1) fadedIn = 0;
        RenderSystem.colorMask(true, true, true, true);
        for (int l = 0; l < LAYERS.length; l++) {
            LAYERS[l] = new HDRTarget(width, height, GL11.GL_LINEAR, false);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, LAYERS[l].frameBufferId);
            GL30.glClearBufferfv(GL11.GL_COLOR, 0, new float[]{0, 0, 0, l});
            if (large != null) {
                float[] color = largeColor.clone();
                for (int c = 0; c < 4; c++) color[c] *= shown;
                if (l == 0) fill(height, large.of(width, height), color);
                continue;
            }
            for (int i = l * PATCHES.length / 2; i < (l + 1) * PATCHES.length / 2; i++) {
                if (!painted.has(i)) continue;
                float[] color = painted == Painted.BLACK ? new float[]{0, 0, 0, 1} : PATCHES[i].clone();
                if (l == 1) color[3] = 1 - color[3];
                fill(height, patch(i, width, height, 1), color);
            }
        }
    }

    /** @param height of the framebuffer bound */
    private static void fill(int height, ScreenshotCompare.Region at, float[] color) {
        RenderSystem.enableScissor(at.left(), height - at.bottom(), at.right() - at.left(), at.bottom() - at.top());
        GL30.glClearBufferfv(GL11.GL_COLOR, 0, color);
        RenderSystem.disableScissor();
    }

    /** @param fraction of the patch, around its middle; y goes down */
    private static ScreenshotCompare.Region patch(int index, int width, int height, float fraction) {
        float x = 0.15f + 0.7f * (index % COLUMNS) / (COLUMNS - 1);
        float y = ROW_HEIGHTS[index / COLUMNS];
        float half = width * 0.02f * fraction;
        return new ScreenshotCompare.Region((int) (x * width - half), (int) (y * height - half), (int) (x * width + half),
                (int) (y * height + half));
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(3_600_000).defaultTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("a colourful view", ctx -> {
            ctx.put("hideGui", ctx.mc().options.hideGui);
            ctx.mc().options.hideGui = true;
            LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, true);
            var player = ctx.requirePlayer();
            var server = ctx.mc().getSingleplayerServer();
            var level = server.overworld();
            var at = player.blockPosition();
            ctx.put("home", at);
            server.execute(() -> {
                level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
                level.setWeatherParameters(1_000_000, 0, false, false);
                buildWall(level, at);
            });
            player.setYRot(0);
            player.setXRot(-8);
            NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, SUBMIT);
            NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, ERRORS);
        });
        packs(s).forEach(pack -> define(s, pack));
        s.teardown("nothing is submitted any more", ctx -> {
            NeoForge.EVENT_BUS.unregister(SUBMIT);
            NeoForge.EVENT_BUS.unregister(ERRORS);
            asking = submitting = false;
            large = null;
            largeColor = LARGE;
            forget();
        }).teardown("restore", ctx -> {
            Boolean hideGui = ctx.get("hideGui");
            ctx.mc().options.hideGui = hideGui != null && hideGui;
            LightTestConfig.restore();
            rain(ctx, false);
            if (ctx.get("home") == null) return;
            goBack(ctx);
            // the next scenario may count colours in the same place
            BlockPos home = ctx.get("home");
            var level = ctx.mc().getSingleplayerServer().overworld();
            level.getServer().execute(() -> {
                BlockPos.betweenClosed(home.offset(-9, 0, 4), home.offset(8, 6, 9)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
                level.setRainLevel(0);
            });
        });
    }

    private static void buildWall(ServerLevel level, BlockPos at) {
        for (int x = -9; x < 9; x++) {
            for (int y = 0; y < 6; y++) {
                var block = isLamp(x, y) ? Blocks.SEA_LANTERN : BLOCKS.get(Math.floorMod(x + 9 + y * 5, BLOCKS.size()));
                level.setBlockAndUpdate(at.offset(x, y, 9), block.defaultBlockState());
            }
        }
        // a roofed corner for the darks
        for (int x = 2; x < 9; x++) {
            for (int z = 4; z < 9; z++) level.setBlockAndUpdate(at.offset(x, 6, z), Blocks.STONE.defaultBlockState());
        }
    }

    /** The packs a developer put into {@code shaderpacks/}, or the ones of them that match {@code PHOTON_TEST_PACKS}. */
    static List<String> packs(ScenarioBuilder s) {
        String only = System.getenv("PHOTON_TEST_PACKS");
        List<String> packs;
        try (var files = Files.list(Minecraft.getInstance().gameDirectory.toPath().resolve("shaderpacks"))) {
            packs = files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".zip") && (only == null || name.matches(only))).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (packs.isEmpty()) s.check("there are shader packs to try", ctx -> false);
        return packs;
    }

    private static void define(ScenarioBuilder s, String pack) {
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
        if (REFUSED.containsKey(pack)) return;
        s.step("night", ctx -> time(ctx, 18000));
        settle(s, pack + " by night", 6_000);
        shown(s, pack, "night");
        withTheLight(s, pack);
        muchOfThePicture(s, pack);
        s.step("into a cave", ctx -> {
            time(ctx, 18000);
            go(ctx, Level.OVERWORLD, Blocks.STONE, Blocks.AIR);
        });
        settle(s, pack + " in a cave", 8_000);
        shown(s, pack, "cave");
        // where a pack may have other programs
        s.step("to the Nether", ctx -> go(ctx, Level.NETHER, null, Blocks.AIR))
                .waitUntil("in the Nether", ctx -> ctx.mc().level != null && ctx.mc().level.dimension() == Level.NETHER);
        settle(s, pack + " in the Nether", 10_000);
        shown(s, pack, "nether");
        s.step("back, by day", ctx -> {
            time(ctx, 6000);
            goBack(ctx);
        }).waitUntil("in the overworld", ctx -> ctx.mc().level != null && ctx.mc().level.dimension() == Level.OVERWORLD);
        intoTheWater(s, pack);
        beforeTheSky(s, pack, "night_clear", 18000, false);
        beforeTheSky(s, pack, "night_rain", 18000, true);
        beforeTheSky(s, pack, "day_rain", 6000, true);
        s.step("no more rain (" + pack + ")", ctx -> rain(ctx, false));
    }

    /**
     * Where many packs show little but the light around a place, that of the layer itself included, and where it
     * already is in the picture when the camera turns there.
     */
    private static void beforeTheSky(ScenarioBuilder s, String pack, String when, long time, boolean rains) {
        String name = pack.replaceAll("[^A-Za-z0-9.]+", "_").replace(".zip", "") + "_" + when;
        s.step(when + " (" + name + ")", ctx -> {
            time(ctx, time);
            rain(ctx, rains);
            asking = true;
        });
        settle(s, name, 9_000);
        s.step("the layer (" + name + ")", ctx -> submit(Painted.OTHERS));
        settle(s, name + " with the layer", 2_500);
        s.step("a look at the sky (" + name + ")", ctx -> {
            returns = misses = 0;
            turn(ctx, 180, -50);
        });
        settle(s, name + " before the sky", 3_000);
        s.check("it does not come and go (" + name + ")", ctx -> {
            ctx.log("%s: out and in again %d times, over the frame %d times".formatted(name, returns, misses));
            return returns <= 1 && misses <= 3;
        }).step("from here on (" + name + ")", ctx -> misses = 0);
        settle(s, name + " before the sky still", 500);
        aboutAsMeant(s, name, "sky");
        s.step("back to the ground with it (" + name + ")", ctx -> turn(ctx, 0, -8));
        settle(s, name + " before the ground", 1_000);
        aboutAsMeant(s, name, "ground");
        s.step("the sky without it (" + name + ")", ctx -> {
            submitting = false;
            misses = 0;
            turn(ctx, 180, -50);
        });
        settle(s, name + " without it", 1_000);
        s.step("something new there (" + name + ")", ctx -> submit(Painted.OTHERS)).frames(6);
        aboutAsMeant(s, name, "new");
        s.step("no more of it (" + name + ")", ctx -> {
            submitting = asking = false;
            turn(ctx, 0, -8);
        }).frames(130);
    }

    /** In colours that are at least alike; or over the finished frame, where nothing can be measured. */
    private static void aboutAsMeant(ScenarioBuilder s, String name, String what) {
        s.screenshot("packscene_" + what + "_" + name).check("it shows in its colours, " + what + " (" + name + ")", ctx -> {
            var status = IrisCompat.packSceneStatus();
            if (plan == null || misses > 0) {
                ctx.log("%s, %s: over the frame, %s".formatted(name, what, status));
                return MAY_STAY_OUT.matcher(name).matches();
            }
            var shown = ScreenshotCompare.load(ctx, "packscene_" + what + "_" + name);
            ctx.require("the capture exists (" + name + ", " + what + ")", shown != null);
            double off = 0;
            boolean sameHues = true;
            for (int i = 2 * COLUMNS; i < 3 * COLUMNS; i++) {
                double[] is = shown.mean(patch(i, shown.whole().right(), shown.whole().bottom(), 0.5f));
                for (int c = 0; c < 3; c++) {
                    int next = (c + 1) % 3;
                    off += (is[c] - PATCHES[i][c] * 255) / 3 / COLUMNS;
                    if (Math.abs(PATCHES[i][c] - PATCHES[i][next]) > 0.3) {
                        sameHues &= (PATCHES[i][c] > PATCHES[i][next]) == (is[c] > is[next]);
                    }
                }
            }
            double[] greys = new double[COLUMNS];
            int outOfOrder = 0;
            for (int i = 0; i < COLUMNS; i++) {
                double[] is = shown.mean(patch(COLUMNS + i, shown.whole().right(), shown.whole().bottom(), 0.5f));
                greys[i] = (is[0] + is[1] + is[2]) / 3;
                if (i > 0 && greys[i] < greys[i - 1] - 20) outOfOrder++;
            }
            // one for a splash on the wall, which glares in some packs. On the ground the fourth is the first before
            // the sky, the others lie before a roof: a pack that fades with the distance shows it here
            boolean inOrder = outOfOrder <= (name.endsWith("_rain") ? 1 : 0) && greys[COLUMNS - 1] - greys[0] > 60;
            ctx.log("%s, %s: %+.0f too bright, greys %s, %s".formatted(name, what, off, Arrays.stream(greys)
                    .mapToObj("%.0f"::formatted).toList(), status));
            // see KNOWN; by day the packs lay much of the light of the rain over it
            double limit = name.matches("Robobo.*") ? 90
                    : name.endsWith("_day_rain") ? 70 : 50;
            return sameHues && inOrder && Math.abs(off) < limit;
        });
    }

    private static void turn(TestContext ctx, float yaw, float pitch) {
        ctx.requirePlayer().setYRot(yaw);
        ctx.requirePlayer().setXRot(pitch);
    }

    private static void rain(TestContext ctx, boolean rains) {
        var server = ctx.mc().getSingleplayerServer();
        server.execute(() -> server.overworld().setWeatherParameters(rains ? 0 : 1_000_000, rains ? 1_000_000 : 0, rains, false));
    }

    /**
     * A layer that sets the exposure itself keeps the one it comes to. When it comes with the light that must not be the
     * one the pack had in the dark, or both the layer and the scene stay in the wrong light for as long as it is there.
     */
    private static void withTheLight(ScenarioBuilder s, String pack) {
        String name = pack.replaceAll("[^A-Za-z0-9.]+", "_").replace(".zip", "") + "_noon";
        s.step("noon (" + name + ")", ctx -> time(ctx, 6000))
                // the client is only told once a second
                .waitUntil("light (" + name + ")", ctx -> Math.floorMod(ctx.mc().level.getDayTime(), 24000) < 12000)
                .step("a large bright layer with it (" + name + ")", ctx -> {
                    asking = true;
                    large = Large.MIDDLE;
                    plan = null;
                    returns = 0;
                    submit(Painted.OTHERS);
                });
        settle(s, pack + " with it", 9_000);
        s.screenshot("packscene_with_" + name).check("it is in (" + name + ")", ctx -> {
            ctx.log("%s: went in %d times, %s".formatted(name, returns, IrisCompat.packSceneStatus()));
            return plan != null;
        });
        goesInOnce(s, pack, name, "at once", 0);
        goesInOnce(s, pack, name, "fading in", FADING_MILLIS);
        s.screenshot("packscene_after_" + name).check("it looks as if it had come later (" + name + ")", ctx -> {
            asking = submitting = false;
            large = null;
            var with = ScreenshotCompare.load(ctx, "packscene_with_" + name);
            var after = ScreenshotCompare.load(ctx, "packscene_after_" + name);
            ctx.require("the captures exist (" + name + ")", with != null && after != null);
            var middle = Large.MIDDLE.of(with.whole().right(), with.whole().bottom());
            double[] is = with.mean(middle), later = after.mean(middle);
            double ground = shownAs(grass(with) / 3), groundLater = shownAs(grass(after) / 3);
            ctx.log("%s: %.0f %.0f %.0f and the ground %.0f; come later %.0f %.0f %.0f and %.0f".formatted(name, is[0], is[1], is[2],
                    ground, later[0], later[1], later[2], groundLater));
            double off = Math.abs(ground - groundLater);
            for (int c = 0; c < 3; c++) off = Math.max(off, Math.abs(is[c] - later[c]));
            // it never comes to quite the same bloom; in the wrong exposure it was off by 48 and more
            return off < 32;
        }).frames(130);
    }

    /**
     * With little of the scene left to see, a pack that sets its exposure by the picture shows no layer in its colours:
     * it goes over the finished frame then, and into the picture again once there is enough of the scene.
     */
    private static void muchOfThePicture(ScenarioBuilder s, String pack) {
        String name = pack.replaceAll("[^A-Za-z0-9.]+", "_").replace(".zip", "") + "_full";
        s.step("a layer that hides everything (" + name + ")", ctx -> {
            asking = true;
            plan = null;
            large = Large.ALL;
            submit(Painted.OTHERS);
        }).waitUntil("the plan (" + name + ")", ctx -> plan != null);
        settle(s, name, 3_000);
        fills(s, name, Large.ALL, true, 3);
        fills(s, name, Large.HALF, true, 3);
        fills(s, name, Large.THIRD, true, 3);
        // the exposure follows such a layer, as it does a bright sky
        fills(s, name, Large.QUARTER, false, 50);
        fills(s, name, Large.THIRD, false, 50);
        fills(s, name, Large.HALF, true, 3);
        s.step("one the scene is seen through (" + name + ")", ctx -> {
            largeColor = SMOKE;
            large = Large.ALL;
            forget();
        });
        settle(s, name + " with that", 3_000);
        goesOver(s, name, Large.HALF, false);
        settle(s, name + " in the picture", 3_000);
        goesOver(s, name, Large.ALL, true);
        s.step("the scene again (" + name + ")", ctx -> {
            asking = submitting = false;
            large = null;
            largeColor = LARGE;
        }).frames(130);
    }

    /**
     * Drawn both ways on its way from the frame to the picture or back, a layer must not hide twice as much, and what
     * bends the picture must not bend it twice as far.
     */
    private static void goesOver(ScenarioBuilder s, String name, Large what, boolean overFrame) {
        String way = (overFrame ? "over the frame" : "into the picture") + " (" + name + ")";
        List<Double> seen = new ArrayList<>();
        long[] until = {0};
        s.step(way, ctx -> {
            seen.add(brightness());
            if (until[0] == 0) {
                bentTwice = 0;
                until[0] = System.currentTimeMillis() + 1_000;
                large = what;
                forget();
            }
            if (System.currentTimeMillis() < until[0]) ctx.repeat(way);
        }).check("it is as much of a layer all the way " + way, ctx -> {
            double before = seen.getFirst(), after = seen.getLast();
            double darkest = seen.stream().mapToDouble(d -> d).min().getAsDouble();
            double brightest = seen.stream().mapToDouble(d -> d).max().getAsDouble();
            ctx.log("%s: from %.1f to %.1f, between %.1f and %.1f in %d frames, bent twice in %d, %s".formatted(way, before, after,
                    darkest, brightest, seen.size(), bentTwice, IrisCompat.packSceneStatus()));
            // the pack's exposure follows what changes, a layer that hides twice as much would be 25 of it
            return bentTwice == 0 && darkest > Math.min(before, after) - 10 && brightest < Math.max(before, after) + 10;
        });
    }

    /** Of the wall on the left, in the last frame. */
    private static double brightness() {
        var frame = Minecraft.getInstance().getMainRenderTarget();
        int width = frame.width / 4, height = frame.height / 4;
        var pixels = BufferUtils.createByteBuffer(width * height * 4);
        int bound = GlStateManager.getBoundFramebuffer();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, frame.frameBufferId);
        GlStateManager._readPixels(frame.width / 8, frame.height / 2, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
        double sum = 0;
        for (int i = 0; i < pixels.capacity(); i++) {
            if (i % 4 != 3) sum += pixels.get(i) & 0xFF;
        }
        return sum / (width * height * 3);
    }

    /** @param limit how far off its colours it may be */
    private static void fills(ScenarioBuilder s, String name, Large what, boolean overFrame, double limit) {
        String capture = "packscene_" + what.name().toLowerCase(Locale.ROOT) + (overFrame ? "_over_" : "_in_") + name;
        s.step(capture, ctx -> {
            large = what;
            forget();
        });
        // in the picture the exposure has to come to rest first
        settle(s, capture, overFrame ? 700 : 3_000);
        s.step("from here on (" + capture + ")", ctx -> misses = 0).frames(10).screenshot(capture)
                .check("it shows in its colours (" + capture + ")", ctx -> {
                    var picture = ScreenshotCompare.load(ctx, capture);
                    ctx.require("the capture exists (" + capture + ")", picture != null);
                    double[] is = picture.mean(what.of(picture.whole().right(), picture.whole().bottom()));
                    double off = 0;
                    for (int c = 0; c < 3; c++) off = Math.max(off, Math.abs(is[c] - LARGE[c] * 255));
                    ctx.log("%s: %.0f %.0f %.0f, off by %.0f, over the frame %d times, %s".formatted(capture, is[0], is[1], is[2],
                            off, misses, IrisCompat.packSceneStatus()));
                    return plan != null && misses > 0 == overFrame && off < limit;
                });
    }

    /** Taken away until the pack is at rest, and there again. */
    private static void goesInOnce(ScenarioBuilder s, String pack, String name, String how, long fading) {
        s.step("without it (" + name + ")", ctx -> submitting = false);
        settle(s, pack + " without it", 5_000);
        s.step("there again, " + how + " (" + name + ")", ctx -> {
            returns = misses = 0;
            fadedIn = fading == 0 ? 0 : System.currentTimeMillis() + fading;
            submit(Painted.OTHERS);
        });
        settle(s, pack + " with it again", 5_000);
        s.check("it goes in once, " + how + " (" + name + ")", ctx -> {
            ctx.log("%s, %s: out and in again %d times, over the frame %d times, %s".formatted(name, how, returns, misses, plan));
            return plan != null && returns == 0 && misses == 0;
        });
    }

    /**
     * With the layer on the screen, into water and out again. Many packs bend the whole picture there, and none of the
     * patches it is measured with is where it was drawn: the scene must never glow because of that.
     */
    private static void intoTheWater(ScenarioBuilder s, String pack) {
        String name = pack.replaceAll("[^A-Za-z0-9.]+", "_").replace(".zip", "") + "_water";
        settle(s, pack + " out of the water", 4_000);
        s.step("ask by day (" + name + ")", ctx -> {
                    asking = true;
                    plan = null;
                    submit(Painted.OTHERS);
                })
                .waitUntil("the plan (" + name + ")", ctx -> plan != null)
                .step("into the water (" + name + ")", ctx -> go(ctx, Level.OVERWORLD, Blocks.STONE, Blocks.WATER))
                .waitUntil("in the water (" + name + ")", ctx -> eyesInWater(ctx))
                .step("count (" + name + ")", ctx -> {
                    returns = 0;
                    REASONS.clear();
                });
        for (int i = 0; i < UNDER_WATER; i++) {
            s.frames(6).screenshot("packscene_dive" + i + "_" + name);
        }
        settle(s, pack + " under water", 5_000);
        s.screenshot("packscene_layer_" + name).check("the layer does not come and go (" + name + ")", ctx -> {
            ctx.log(name + ": there again " + returns + " times, out of it with " + REASONS);
            // the waves of one go through all of the picture every few seconds; and it is dark in there, which is waited
            // for if the layer is bright enough
            return returns <= 2;
        }).step("no layer (" + name + ")", ctx -> {
            ctx.log(name + ": " + plan + ", " + IrisCompat.packSceneStatus());
            submitting = false;
        }).frames(40).screenshot("packscene_asked_" + name).check("the layer lights nothing else up (" + name + ")", ctx -> {
            double without = ground(ctx, "packscene_asked_" + name);
            var with = new StringBuilder();
            double most = ground(ctx, "packscene_layer_" + name);
            for (int i = 0; i < UNDER_WATER; i++) {
                double ground = ground(ctx, "packscene_dive" + i + "_" + name);
                with.append(" %.0f".formatted(ground));
                most = Math.max(most, ground);
            }
            ctx.log("%s: the ground at %.0f without the layer, with it%s and then %.0f".formatted(name, without, with,
                    ground(ctx, "packscene_layer_" + name)));
            return most < without + 40;
        }).step("out of the water (" + name + ")", ctx -> {
            goBack(ctx);
            plan = null;
        }).waitUntil("out of it (" + name + ")", ctx -> !eyesInWater(ctx)).frames(60)
                // with water running down the screen for a while in some
                .waitUntil("it is measured again (" + name + ")", ctx -> plan != null)
                .step("no more asking (" + name + ")", ctx -> asking = false)
                .frames(130);
    }

    private static boolean eyesInWater(TestContext ctx) {
        return ctx.mc().gameRenderer.getMainCamera().getFluidInCamera() == FogType.WATER;
    }

    /** How bright the bottom edge of the picture is, below all patches. */
    private static double ground(TestContext ctx, String capture) {
        var picture = ScreenshotCompare.load(ctx, capture);
        ctx.require("the capture exists (" + capture + ")", picture != null);
        return shownAs(grass(picture) / 3);
    }

    private static void goBack(TestContext ctx) {
        go(ctx, Level.OVERWORLD, null, Blocks.AIR);
    }

    /**
     * Before another wall as the first one: at the first one again, or if {@code around} it is to be in a closed room
     * of that full of {@code inside}, or in a hollow of another dimension.
     */
    private static void go(TestContext ctx, ResourceKey<Level> dimension, @Nullable Block around, Block inside) {
        BlockPos home = ctx.get("home");
        var server = ctx.mc().getSingleplayerServer();
        var player = server.getPlayerList().getPlayer(ctx.requirePlayer().getUUID());
        server.execute(() -> {
            var level = server.getLevel(dimension);
            boolean elsewhere = around != null || dimension != Level.OVERWORLD;
            var at = elsewhere ? new BlockPos(home.getX() + 80, dimension == Level.NETHER ? 64 : home.getY(), home.getZ()) : home;
            if (elsewhere) {
                for (var pos : BlockPos.betweenClosed(at.offset(-12, -1, -5), at.offset(12, 8, 12))) {
                    boolean isInside = pos.getY() >= at.getY() && (around == null || pos.getY() < at.getY() + 8
                            && Math.abs(pos.getX() - at.getX()) < 12 && pos.getZ() > at.getZ() - 5 && pos.getZ() < at.getZ() + 12);
                    var block = isInside ? inside : around == null ? Blocks.NETHERRACK : around;
                    level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                buildWall(level, at);
            }
            player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, -8);
        });
    }

    /** Packs adapt their exposure in seconds, not in frames. */
    static void settle(ScenarioBuilder s, String what, long millis) {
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
        String refusal = (when.equals("nether") ? REFUSED_IN_THE_NETHER : REFUSED).get(pack);
        int[] waited = {0};
        long[] began = {0};
        int[] ownErrors = {0};
        s.step("look at the pack by itself (" + name + ")", ctx -> ERRORS.most = 0)
                .frames(30)
                .step("that is how it is (" + name + ")", ctx -> ownErrors[0] = ERRORS.most)
                .screenshot("packscene_before_" + name)
                .frames(12)
                .screenshot("packscene_unasked_" + name)
                .step("ask (" + name + ")", ctx -> {
                    asking = true;
                    plan = null;
                    misses = 0;
                    ERRORS.most = 0;
                    began[0] = System.currentTimeMillis();
                })
                // while it is still found out how the pack works
                .screenshot("packscene_checking1_" + name)
                .screenshot("packscene_checking2_" + name)
                .step("wait for the plan (" + name + ")", ctx -> {
                    boolean settled = plan != null || String.valueOf(IrisCompat.packSceneStatus()).startsWith("not possible");
                    if (settled || System.currentTimeMillis() - began[0] > READY_WAIT_MILLIS) return;
                    waited[0]++;
                    ctx.repeat(name);
                })
                .check(refusal != null ? "it is refused (" + name + ")" : "the pack is understood (" + name + ")", ctx -> {
                    var status = String.valueOf(IrisCompat.packSceneStatus());
                    ctx.log("%s: %d frames, %s, %s".formatted(name, waited[0], plan, status));
                    if (refusal != null) return status.startsWith("not possible") && status.endsWith(refusal);
                    return plan != null && status.startsWith("before " + (when.equals("day") ? CUTS.getOrDefault(pack, "") : ""));
                });
        if (refusal != null) {
            s.step("stop asking (" + name + ")", ctx -> asking = false)
                    .check("no GL errors (" + name + ")", ctx -> noErrors(ctx, name, ownErrors[0]));
            return;
        }
        s.frames(35)
                .screenshot("packscene_asked_" + name)
                .check("measuring does not show (" + name + ")", ctx -> {
                    double unasked = different(ctx, "packscene_before_" + name, "packscene_unasked_" + name);
                    double checking1 = different(ctx, "packscene_unasked_" + name, "packscene_checking1_" + name);
                    double checking2 = different(ctx, "packscene_unasked_" + name, "packscene_checking2_" + name);
                    double asked = different(ctx, "packscene_unasked_" + name, "packscene_asked_" + name);
                    ctx.log("%s: %.3f of a square changes by itself, %.3f and %.3f while checking, %.3f while measuring".formatted(
                            name, unasked, checking1, checking2, asked));
                    return Math.max(asked, Math.max(checking1, checking2)) < unasked * 1.5 + 0.05;
                })
                .step("submit black patches (" + name + ")", ctx -> submit(Painted.BLACK))
                .frames(40)
                .screenshot("packscene_blacks_" + name)
                .check("no GL errors (" + name + ")", ctx -> noErrors(ctx, name, ownErrors[0]))
                .step("submit (" + name + ")", ctx -> submit(Painted.OTHERS))
                .frames(40)
                .screenshot("packscene_layer_" + name)
                .step("so far (" + name + ")", ctx -> ctx.log(name + ": with the layer " + IrisCompat.packSceneStatus()))
                .check("the layer shows in its colours (" + name + ")", ctx -> misses == 0 && inItsColours(ctx, name, "layer"));
        // it moves the exposure of some
        settle(s, name + " with the layer", 2_500);
        s.screenshot("packscene_later_" + name)
                .check("and does so later (" + name + ")", ctx -> misses == 0 && inItsColours(ctx, name, "later"))
                .step("only the bright ones (" + name + ")", ctx -> {
                    ctx.log(name + ": later " + IrisCompat.packSceneStatus());
                    submit(Painted.BRIGHT);
                });
        settle(s, name + " with the bright ones", 1_500);
        s.screenshot("packscene_bright_" + name)
                .step("stop (" + name + ")", ctx -> submitting = asking = false)
                .check("the bright ones show in theirs (" + name + ")", ctx -> misses == 0 && inItsColours(ctx, name, "bright"));
        // long enough to fall asleep
        s.frames(130);
    }

    /** How much of the square that changes most, of the 3 x 3 the pack is measured in. */
    private static double different(TestContext ctx, String a, String b) {
        var first = ScreenshotCompare.load(ctx, a);
        var second = ScreenshotCompare.load(ctx, b);
        ctx.require("the captures exist (" + a + ")", first != null && second != null);
        int width = first.whole().right(), height = first.whole().bottom();
        double most = 0;
        for (int i = 0; i < 9; i++) {
            int x = (int) (width * 0.2 + (width * 0.6 - TonePatches.SIZE) * (i % 3) / 2);
            int y = (int) (height * 0.2 + (height * 0.6 - TonePatches.SIZE) * (i / 3) / 2);
            var square = new ScreenshotCompare.Region(x, y, x + TonePatches.SIZE, y + TonePatches.SIZE);
            most = Math.max(most, first.diff(second, 24, square).fraction());
        }
        return most;
    }

    /**
     * What the pack lays over the picture counts as right: what black patches show in the same places, and the
     * patches' own glow, as much of it as falls on what is beside them. So does an exposure that follows the patches
     * and changes the scene, but not them.
     */
    private static boolean inItsColours(TestContext ctx, String name, String capture) {
        var under = ScreenshotCompare.load(ctx, "packscene_asked_" + name);
        var blacks = ScreenshotCompare.load(ctx, "packscene_blacks_" + name);
        var shown = ScreenshotCompare.load(ctx, "packscene_" + capture + "_" + name);
        ctx.require("the captures exist (" + name + ")", under != null && blacks != null && shown != null);
        double sinceUnder = grass(shown) / grass(under), sinceBlacks = grass(shown) / grass(blacks);
        boolean bright = capture.equals("bright");
        boolean sameHues = true;
        double[] errors = new double[PATCHES.length];
        var all = new StringBuilder();
        for (int i = bright ? 0 : COLUMNS; i < (bright ? COLUMNS : PATCHES.length); i++) {
            var region = patch(i, shown.whole().right(), shown.whole().bottom(), 0.5f);
            double[] was = under.mean(region), black = blacks.mean(region), is = shown.mean(region);
            double[] beside = beside(shown, i), besideBlack = beside(blacks, i);
            float[] patch = PATCHES[i];
            double[] off = new double[3], goals = new double[3];
            for (int c = 0; c < 3; c++) {
                double haze = light(black[c]) * sinceBlacks;
                double glow = Math.max(light(beside[c]) - light(besideBlack[c]) * sinceBlacks, 0);
                double scene = shownAs(Math.max(light(was[c]) * sinceUnder - haze, 0));
                goals[c] = Math.min(patch[c] * 255 + (1 - patch[3]) * scene, 240);
                off[c] = is[c] - Math.min(shownAs(light(goals[c]) + haze + glow), 255);
                errors[i] = Math.max(errors[i], Math.abs(off[c]));
            }
            // a cloud in the sun may be white many times over, and half of it still is
            boolean whiteBehind = patch[3] < 1 && Math.min(was[0], Math.min(was[1], was[2])) > 240;
            for (int c = 0; c < 3 && !whiteBehind; c++) {
                int next = (c + 1) % 3;
                if (Math.abs(goals[c] - goals[next]) > 40) sameHues &= (goals[c] > goals[next]) == (is[c] > is[next]);
            }
            if (i % COLUMNS == 0) all.append("\n    ").append(ROWS[i / COLUMNS]).append(':');
            all.append(" %.0f (%+.0f %+.0f %+.0f)".formatted(errors[i], off[0], off[1], off[2]));
        }
        double[] sorted = Arrays.stream(errors, bright ? 0 : COLUMNS, bright ? COLUMNS : errors.length).sorted().toArray();
        double median = sorted[sorted.length / 2], most = sorted[sorted.length * 9 / 10];
        ctx.log("%s, %s: off by %.0f, %.0f at worst but a tenth%s".formatted(name, capture, median, most, all));
        // half of the packs mix colours in their tone curve, and have no pure ones to show
        // and how far the exposure moved what is seen through, only the ground tells
        double medianLimit = 18, mostLimit = 40, brightLimit = 50;
        for (var known : KNOWN) {
            if (!name.matches(known.captures)) continue;
            medianLimit = known.median;
            mostLimit = known.most;
            brightLimit = known.bright;
        }
        // of the bright ones least of all: fire may be pale, but not pink
        return bright ? sameHues && median < brightLimit : median < medianLimit && most < mostLimit;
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

    private static boolean noErrors(TestContext ctx, String name, int ownErrors) {
        ctx.log("%s: at most %d GL errors in a frame, %d of the pack by itself".formatted(name, ERRORS.most, ownErrors));
        return ERRORS.most <= ownErrors;
    }

    /** The kinds of GL error in a frame of the level, whoever made them. */
    private static final class Errors implements Consumer<RenderLevelStageEvent> {
        private int most;

        private static int next() {
            // each kind of error is told once; a lost context has no end of them
            int found = 0;
            while (found < 16 && GL11.glGetError() != GL11.GL_NO_ERROR) found++;
            return found;
        }

        @Override
        public void accept(RenderLevelStageEvent event) {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) next();
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) most = Math.max(most, next());
        }
    }
}
