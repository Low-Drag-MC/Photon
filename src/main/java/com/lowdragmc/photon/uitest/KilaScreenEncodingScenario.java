package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDriver;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaProjection;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaScreenDistortion;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.StackedDistortion;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * KilaMaterial's screen distortion encoding and the stacked colour fringe in the world. The summed push and fringe are
 * read back from the stacked offsets at points inside the quad and compared with what neutral, gains, alpha and offsets
 * make of known textures; the defaults draw pixel for pixel as before; a fringe moves red and blue but not green, stays
 * out of what stands in front, and its attachment comes and goes.
 */
@LDLRegisterClient(name = "kila_screen_encoding", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class KilaScreenEncodingScenario implements UIScenario {
    private static final ResourceLocation UNIFORM = ResourceLocation.fromNamespaceAndPath("photon", "uitest/encoding_uniform");
    private static final ResourceLocation SPLIT = ResourceLocation.fromNamespaceAndPath("photon", "uitest/encoding_split");
    /** UNIFORM's texel: r 1, g 191/255, alpha 128/255 */
    private static final float UNIFORM_G = 191 / 255f;
    private static final float UNIFORM_A = 128 / 255f;
    private static final float SPLIT_G = 128 / 255f;
    private static final float STRENGTH = 0.05f;
    /** Red 128/255: what a driver bound to the vertex red reads. */
    private static final int HALF_RED = 0xFF80FFFF;
    private static final float HEIGHT = 0.6f;
    private static final float SIZE = 1.5f;
    private static final int DISTANCE = 4;
    private static final AtomicReference<Long> DAY_TIME = new AtomicReference<>();
    private static final AtomicReference<Boolean> DAYLIGHT = new AtomicReference<>(true);
    private static final AtomicReference<CloudStatus> CLOUDS = new AtomicReference<>();
    private static final List<BlockPos> BUILT = new ArrayList<>();
    /** per round, the offsets read back at the sample points: {push x, push y, tint, fringe x, fringe y} */
    private static final Map<String, List<float[]>> READ = new HashMap<>();
    private static final Map<String, Object> FACTS = new HashMap<>();

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "render").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("hide the gui and the clouds, make the textures", ctx -> {
                    ctx.mc().options.hideGui = true;
                    CLOUDS.set(ctx.mc().options.cloudStatus().get());
                    ctx.mc().options.cloudStatus().set(CloudStatus.OFF);
                    READ.clear();
                    FACTS.clear();
                    register(ctx, UNIFORM, new int[][]{{255, 191, 0, 128}});
                    register(ctx, SPLIT, new int[][]{{255, 128, 0, 255}, {0, 128, 0, 255}});
                })
                .server("pin the sun at noon", sc -> {
                    var level = sc.level();
                    DAY_TIME.set(level.getDayTime());
                    DAYLIGHT.set(level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT));
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.setDayTime(6000);
                })
                .ticks(2)
                .waitUntil("noon reached the client", ctx -> ctx.mc().level != null
                        && Math.abs(ctx.mc().level.getDayTime() % 24000 - 6000) < 40)
                .step("look down at the ground ahead", ctx -> {
                    var player = ctx.requirePlayer();
                    float yaw = player.getDirection().toYRot();
                    player.setYRot(yaw);
                    player.yRotO = yaw;
                    player.setXRot(30);
                    player.xRotO = 30;
                })
                // any fringe a stacked distortion made earlier has been released by now
                .frames(140)
                .step("the new fields save, and an old save loads as it drew", KilaScreenEncodingScenario::persistence)
                .screenshot("enc_base");
        round(s, "enc_solid", () -> solid(), false);
        s.step("where the quad is", KilaScreenEncodingScenario::locate);

        // the defaults: the encoded program at values that change nothing draws as the plain one
        round(s, "enc_plain_default", () -> noise(false, false), false);
        round(s, "enc_plain_alpha", () -> noise(false, true), false);
        round(s, "enc_stack_default", () -> noise(true, false), false);
        round(s, "enc_stack_alpha", () -> noise(true, true), false);
        round(s, "st_split", () -> haze(SPLIT, null), false);
        round(s, "st_split_alpha", () -> haze(SPLIT, m -> m.screenDistortion.textureAlpha = true), false);
        s.step("no fringe without a colour fringe", ctx -> ctx.check("stacking without a fringe makes no fringe attachment",
                StackedDistortion.fringeTexture() == 0, 0, StackedDistortion.fringeTexture()));

        round(s, "st_uniform", () -> haze(UNIFORM, null), false);
        round(s, "st_neutral", () -> haze(UNIFORM, m -> m.screenDistortion.neutral = 0.75f), false);
        round(s, "st_gains", () -> haze(UNIFORM, m -> {
            m.screenDistortion.gainX = 2;
            m.screenDistortion.gainY = -1;
        }), false);
        round(s, "st_alpha", () -> haze(UNIFORM, m -> m.screenDistortion.textureAlpha = true), false);
        round(s, "st_split_offset", () -> haze(SPLIT, m -> m.screenDistortion.offsetU.value = 0.5f), false);
        round(s, "st_split_driven", () -> haze(SPLIT, m -> m.screenDistortion.offsetU.bind(KilaDriver.Source.VERTEX_R, 1)), false,
                HALF_RED);
        round(s, "st_split_driven_gpu", () -> haze(SPLIT, m -> m.screenDistortion.offsetU.bind(KilaDriver.Source.VERTEX_R, 1)), true,
                HALF_RED);
        round(s, "st_tinted", () -> haze(UNIFORM, m -> m.color = new HDRColor(1f, 0.3f, 0.6f, 1f, 1f)), false);
        round(s, "st_vector", () -> haze(UNIFORM, m -> {
            m.color = new HDRColor(1f, 0.3f, 0.6f, 1f, 1f);
            m.screenDistortion.vectorOnly = true;
        }), false);
        round(s, "st_tinted_still", () -> haze(UNIFORM, m -> {
            m.color = new HDRColor(1f, 0.3f, 0.6f, 1f, 1f);
            m.screenDistortion.strength.value = 0;
        }), false);
        round(s, "st_vector_still", () -> haze(UNIFORM, m -> {
            m.color = new HDRColor(1f, 0.3f, 0.6f, 1f, 1f);
            m.screenDistortion.strength.value = 0;
            m.screenDistortion.vectorOnly = true;
        }), false);
        round(s, "st_chroma", () -> haze(UNIFORM, m -> m.screenDistortion.chromatic = 0.5f), false);
        s.step("the fringe attachment is made", ctx -> FACTS.put("fringe", StackedDistortion.fringeTexture()));

        // what stands in front stays out of the push and out of the fringe
        s.server("build a pillar in front", sc -> {
                    var player = sc.player();
                    var direction = player.getDirection();
                    var foot = player.blockPosition().relative(direction, 3).relative(direction.getClockWise());
                    for (var pos : new BlockPos[]{foot, foot.above()}) {
                        sc.level().setBlockAndUpdate(pos, Blocks.RED_WOOL.defaultBlockState());
                        BUILT.add(pos);
                    }
                })
                .ticks(5)
                .waitUntil("sections compiled", ctx -> ctx.mc().levelRenderer.hasRenderedAllSections())
                .frames(20)
                .screenshot("fg_pillar");
        round(s, "fg_plain", () -> haze(UNIFORM, m -> m.screenDistortion.gainY = 0), false);
        round(s, "fg_chroma", () -> haze(UNIFORM, m -> {
            m.screenDistortion.gainY = 0;
            m.screenDistortion.chromatic = 0.5f;
        }), false);

        // the attachment goes once nothing fringed draws, and on a resize
        s.frames(130)
                .step("an idle fringe is released", ctx -> ctx.check("120 frames without a fringe release the attachment",
                        StackedDistortion.fringeTexture() == 0, 0, StackedDistortion.fringeTexture()))
                .step("start a fringe again", ctx -> start(ctx, haze(UNIFORM, m -> m.screenDistortion.chromatic = 0.5f), false,
                        0xFFFFFFFF))
                .frames(5)
                .step("resize the window", ctx -> {
                    ctx.check("a fringe drawing holds the attachment", StackedDistortion.fringeTexture() != 0, "!= 0",
                            StackedDistortion.fringeTexture());
                    ctx.mc().resizeDisplay();
                    ctx.check("a resize frees every stacked target", !StackedDistortion.holdsTargets(), "none held",
                            "offsets " + StackedDistortion.offsetsFramebuffer() + ", fringe " + StackedDistortion.fringeTexture());
                })
                .frames(5)
                .step("made again on the next draw", ctx -> ctx.check("the next fringed draw makes them again",
                        StackedDistortion.fringeTexture() != 0 && StackedDistortion.offsetsFramebuffer() != 0, "both made",
                        "offsets " + StackedDistortion.offsetsFramebuffer() + ", fringe " + StackedDistortion.fringeTexture()))
                .step("stop", KilaScreenEncodingScenario::stop)
                .step("the pictures", KilaScreenEncodingScenario::compare)
                .teardown("stop any effect", KilaScreenEncodingScenario::stop)
                .teardown("restore", ctx -> {
                    ctx.mc().options.hideGui = false;
                    if (CLOUDS.get() != null) ctx.mc().options.cloudStatus().set(CLOUDS.getAndSet(null));
                    var player = ctx.mc().player;
                    if (player != null) player.setXRot(0);
                    ctx.mc().getTextureManager().release(UNIFORM);
                    ctx.mc().getTextureManager().release(SPLIT);
                })
                .teardownServer("put the world back", sc -> {
                    for (var pos : BUILT) sc.level().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                    BUILT.clear();
                    if (DAY_TIME.get() == null) return;
                    sc.level().setDayTime(DAY_TIME.get());
                    sc.level().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(DAYLIGHT.get(), sc.level().getServer());
                    DAY_TIME.set(null);
                });
    }

    private static final List<String> SCREEN_KEYS = List.of("neutral", "gainX", "gainY", "textureAlpha", "offsetU",
            "offsetV", "vectorOnly", "stackedFringe");

    private static void persistence(TestContext ctx) {
        var lookup = ctx.mc().level.registryAccess();
        var screen = new KilaScreenDistortion();
        screen.setEnable(true);
        screen.neutral = 0.25f;
        screen.gainX = -2;
        screen.gainY = 0.5f;
        screen.textureAlpha = true;
        screen.offsetU.value = 0.3f;
        screen.offsetV.bindCustom(1, 2, 0.75f);
        screen.vectorOnly = true;
        var read = new KilaScreenDistortion();
        read.deserializeNBT(lookup, screen.serializeNBT(lookup));
        ctx.check("the encoding saves and loads", read.neutral == 0.25f && read.gainX == -2 && read.gainY == 0.5f
                        && read.textureAlpha && read.offsetU.value == 0.3f && read.offsetV.code() == screen.offsetV.code()
                        && read.offsetV.scale == 0.75f && read.vectorOnly && read.stackedFringe
                        && read.structure() == screen.structure(),
                screen.serializeNBT(lookup).toString(), read.serializeNBT(lookup).toString());

        var old = new KilaScreenDistortion();
        old.setEnable(true);
        old.stack = true;
        old.chromatic = 0.4f;
        old.strength.value = 0.07f;
        var tag = old.serializeNBT(lookup);
        var missing = SCREEN_KEYS.stream().filter(key -> !tag.contains(key)).toList();
        ctx.check("the new fields save under their own names", missing.isEmpty(), SCREEN_KEYS, tag.getAllKeys());
        SCREEN_KEYS.forEach(tag::remove);
        var loaded = new KilaScreenDistortion();
        loaded.deserializeNBT(lookup, tag);
        ctx.check("a screen distortion saved before them loads with the defaults", loaded.strength.value == 0.07f
                        && loaded.stack && loaded.chromatic == 0.4f && !loaded.encoded() && !loaded.offset() && !loaded.vectorOnly
                        && loaded.structure() == old.structure(), "as saved, nothing encoded",
                loaded.serializeNBT(lookup).toString());
        ctx.check("stacked, it keeps the fringe off it never drew", !loaded.stackedFringe && loaded.stackedChromatic() == 0
                        && old.stackedChromatic() == 0.4f, "off, where a new one fringes",
                loaded.stackedFringe + " / " + loaded.stackedChromatic());

        List<String> orientations = new ArrayList<>();
        for (var orientation : KilaProjection.Orientation.values()) {
            var projection = new KilaProjection();
            projection.setEnable(true);
            projection.orientation = orientation;
            var back = new KilaProjection();
            back.deserializeNBT(lookup, projection.serializeNBT(lookup));
            if (back.orientation != orientation || back.structure() != projection.structure()) orientations.add(orientation.name());
        }
        ctx.check("every orientation saves and loads", orientations.isEmpty(), "all", orientations);

        // a whole material from before: the same program and the same particle data
        var material = new KilaMaterial();
        material.screenDistortion.setEnable(true);
        material.screenDistortion.chromatic = 0.3f;
        material.projection.setEnable(true);
        material.projection.orientation = KilaProjection.Orientation.QUAD;
        var saved = material.serializeNBT(lookup);
        int stripped = strip(saved);
        var reloaded = new KilaMaterial();
        reloaded.deserializeNBT(lookup, saved);
        ctx.check("a material saved before phase 4 compiles the program it did", stripped >= SCREEN_KEYS.size()
                        && reloaded.layout().key.equals(material.layout().key)
                        && reloaded.getUsedChannelMask() == material.getUsedChannelMask(),
                material.layout().key, stripped + " keys taken out: " + reloaded.layout().key);
    }

    /** Takes the screen distortion's new keys out wherever they nest; how many it took. */
    private static int strip(Tag tag) {
        int removed = 0;
        if (tag instanceof CompoundTag compound) {
            if (compound.contains("textureAlpha") && compound.contains("gainX")) {
                for (var key : SCREEN_KEYS) {
                    if (compound.contains(key)) {
                        compound.remove(key);
                        removed++;
                    }
                }
            }
            for (var key : compound.getAllKeys()) removed += strip(compound.get(key));
        } else if (tag instanceof ListTag list) {
            for (var element : list) removed += strip(element);
        }
        return removed;
    }

    private interface MaterialFactory {
        KilaMaterial create();
    }

    private static void round(ScenarioBuilder s, String tag, MaterialFactory material, boolean instanced) {
        round(s, tag, material, instanced, 0xFFFFFFFF);
    }

    private static void round(ScenarioBuilder s, String tag, MaterialFactory material, boolean instanced, int color) {
        s.step("start " + tag, ctx -> start(ctx, material.create(), instanced, color))
                .frames(10)
                .step("read " + tag, ctx -> read(ctx, tag))
                .screenshot(tag)
                .step("stop " + tag, KilaScreenEncodingScenario::stop);
    }

    private static void register(TestContext ctx, ResourceLocation location, int[][] texels) {
        var image = new NativeImage(NativeImage.Format.RGBA, texels.length, 1, false);
        for (int x = 0; x < texels.length; x++) {
            var t = texels[x];
            image.setPixelRGBA(x, 0, t[3] << 24 | t[2] << 16 | t[1] << 8 | t[0]);
        }
        ctx.mc().getTextureManager().register(location, new DynamicTexture(image));
    }

    private static KilaMaterial unlit() {
        var material = new KilaMaterial();
        material.worldLight = false;
        material.fog = false;
        material.main.texture.texture = KilaTextures.WHITE;
        return material;
    }

    private static KilaMaterial solid() {
        var material = unlit();
        material.color = new HDRColor(1f, 0f, 1f, 1f, 1f);
        return material;
    }

    /** A still noise haze; {@code alpha} weighs it by the noise's alpha, always 1: the encoded program, changing nothing. */
    private static KilaMaterial noise(boolean stack, boolean alpha) {
        var material = unlit();
        material.screenDistortion.setEnable(true);
        material.screenDistortion.texture.noise(KilaTexture.Noise.GRADIENT, 3);
        material.screenDistortion.texture.scroll(0, 0);
        material.screenDistortion.strength.value = 0.06f;
        material.screenDistortion.stack = stack;
        material.screenDistortion.textureAlpha = alpha;
        return material;
    }

    private static KilaMaterial haze(ResourceLocation texture, @Nullable Consumer<KilaMaterial> setup) {
        var material = unlit();
        var screen = material.screenDistortion;
        screen.setEnable(true);
        screen.stack = true;
        screen.texture.texture = texture;
        screen.texture.nearest = true;
        screen.texture.scroll(0, 0);
        screen.strength.value = STRENGTH;
        if (setup != null) setup.accept(material);
        return material;
    }

    private static void start(TestContext ctx, KilaMaterial material, boolean instanced, int color) {
        stop(ctx);
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setLooping(true);
        config.setDuration(200);
        config.setStartLifetime(NumberFunction.constant(200));
        config.setStartSpeed(NumberFunction.constant(0));
        config.setStartSize(new NumberFunction3(SIZE, SIZE, SIZE));
        config.setStartColor(NumberFunction.color(color));
        config.renderer.setMaxParticleSize(0);
        config.renderer.setUseGPUInstance(instanced);
        config.setMaxParticles(1);
        config.shape.setScale(new NumberFunction3(0, 0, 0));
        config.emission.setEmissionRate(NumberFunction.constant(0));
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(1));
        burst.cycles = 1;
        config.emission.getBursts().add(burst);
        config.renderer.getMaterials().clear();
        config.renderer.getMaterials().add(new MaterialSetting(material));
        var fx = new FX();
        fx.getFxData().objects().add(emitter);
        var player = ctx.requirePlayer();
        var pos = player.blockPosition().relative(player.getDirection(), DISTANCE);
        var executor = new BlockEffectExecutor(fx, player.level(), pos);
        executor.setOffset(0, HEIGHT - 0.5f, 0);
        executor.setAllowMulti(false);
        executor.start();
        ctx.put("executor", executor);
    }

    private static void stop(TestContext ctx) {
        var executor = ctx.<BlockEffectExecutor>get("executor");
        if (executor != null && executor.getRuntime() != null) executor.getRuntime().destroy(true);
        ctx.state().remove("executor");
    }

    private static ScreenshotCompare capture(TestContext ctx, String tag) {
        var capture = ScreenshotCompare.load(ctx, tag);
        ctx.require("the " + tag + " capture exists", capture != null);
        return capture;
    }

    /** Sample points a quarter and three quarters across the quad, clear of the split texture's seams. */
    private static void locate(TestContext ctx) {
        var window = ctx.mc().getWindow();
        var region = new ScreenshotCompare.Region(window.getWidth() / 8, window.getHeight() / 8,
                window.getWidth() * 7 / 8, window.getHeight() * 7 / 8);
        var base = capture(ctx, "enc_base");
        var solid = capture(ctx, "enc_solid");
        var located = solid.diff(base, 60, region);
        ctx.require("the solid quad is on screen", located.changed() != null && located.count() > 4000);
        var quad = located.changed();
        FACTS.put("quad", quad);
        List<int[]> points = new ArrayList<>();
        for (var fx : new float[]{0.25f, 0.75f}) {
            for (var fy : new float[]{0.2f, 0.35f, 0.5f}) {
                int x = quad.left() + Math.round((quad.right() - quad.left()) * fx);
                int y = quad.top() + Math.round((quad.bottom() - quad.top()) * fy);
                if (differs(solid.rgb(x, y), base.rgb(x, y), 60)) points.add(new int[]{x, y});
            }
        }
        ctx.require("at least four sample points show the quad", points.size() >= 4);
        FACTS.put("points", points);
    }

    private static boolean differs(int a, int b, int threshold) {
        for (int shift = 0; shift <= 16; shift += 8) {
            if (Math.abs(((a >> shift) & 0xFF) - ((b >> shift) & 0xFF)) > threshold) return true;
        }
        return false;
    }

    private static float[] readPixel(int framebuffer, int attachment, int x, int y, int height) {
        int previous = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
        GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0 + attachment);
        var out = new float[4];
        GL11.glReadPixels(x, height - 1 - y, 1, 1, GL11.GL_RGBA, GL11.GL_FLOAT, out);
        GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previous);
        return out;
    }

    /** The last frame's summed push and fringe, still in the offsets: they are cleared by the next stacked draw only. */
    private static void read(TestContext ctx, String tag) {
        var points = castPoints();
        if (points == null) return;
        int framebuffer = StackedDistortion.offsetsFramebuffer();
        if (framebuffer == 0) return;
        boolean fringe = StackedDistortion.fringeTexture() != 0;
        int height = ctx.mc().getWindow().getHeight();
        List<float[]> values = new ArrayList<>();
        for (var p : points) {
            var push = readPixel(framebuffer, 0, p[0], p[1], height);
            var fringed = fringe ? readPixel(framebuffer, 1, p[0], p[1], height) : new float[4];
            values.add(new float[]{push[0], push[1], push[2], fringed[0], fringed[1]});
        }
        READ.put(tag, values);
    }

    @SuppressWarnings("unchecked")
    private static List<int[]> castPoints() {
        return (List<int[]>) FACTS.get("points");
    }

    private static List<float[]> values(TestContext ctx, String tag) {
        var values = READ.get(tag);
        ctx.require("the offsets of " + tag + " were read back", values != null && !values.isEmpty());
        return values;
    }

    /** Every point's push is {@code (x, y)}, within half a percent of the strength. */
    private static void expectPush(TestContext ctx, String tag, String what, float x, float y) {
        float tolerance = STRENGTH * 0.005f + 1e-4f;
        List<String> off = new ArrayList<>();
        for (var v : values(ctx, tag)) {
            if (Math.abs(v[0] - x) > tolerance || Math.abs(v[1] - y) > tolerance) off.add("%.5f %.5f".formatted(v[0], v[1]));
        }
        ctx.check(what, off.isEmpty(), "%.5f %.5f".formatted(x, y), off.isEmpty() ? "all " + values(ctx, tag).size() : String.join("; ", off));
    }

    private static float maxApart(TestContext ctx, String a, String b, int from, int to) {
        var va = values(ctx, a);
        var vb = values(ctx, b);
        float apart = 0;
        for (int i = 0; i < Math.min(va.size(), vb.size()); i++) {
            for (int c = from; c < to; c++) apart = Math.max(apart, Math.abs(va.get(i)[c] - vb.get(i)[c]));
        }
        return apart;
    }

    private static void compare(TestContext ctx) {
        var quad = (ScreenshotCompare.Region) FACTS.get("quad");
        ctx.require("the quad was found", quad != null);
        var inside = new ScreenshotCompare.Region(quad.left() + 4, quad.top() + 4, quad.right() - 4, quad.bottom() - 4);
        int area = (inside.right() - inside.left()) * (inside.bottom() - inside.top());

        // defaults
        var plain = capture(ctx, "enc_plain_default");
        int moved = plain.diff(capture(ctx, "enc_base"), 12, inside).count();
        ctx.check("the noise haze bends the frame", moved > area / 20, "> " + area / 20 + " px", moved + " px");
        int plainApart = capture(ctx, "enc_plain_alpha").diff(plain, 1, inside).count();
        ctx.check("unstacked, the encoded program at neutral values draws as before, pixel for pixel", plainApart <= area / 1000,
                "<= " + area / 1000 + " px", plainApart + " px");
        int stackApart = capture(ctx, "enc_stack_alpha").diff(capture(ctx, "enc_stack_default"), 1, inside).count();
        ctx.check("stacked, too", stackApart <= area / 1000, "<= " + area / 1000 + " px", stackApart + " px");
        float pushApart = maxApart(ctx, "enc_stack_alpha", "enc_stack_default", 0, 3);
        ctx.check("and the summed push is the same", pushApart < 1e-4f, "< 1e-4", pushApart);
        int textureApart = capture(ctx, "st_split_alpha").diff(capture(ctx, "st_split"), 1, inside).count();
        ctx.check("an opaque texture weighed by its alpha draws as before", textureApart <= area / 1000,
                "<= " + area / 1000 + " px", textureApart + " px");
        ctx.check("with the same push", maxApart(ctx, "st_split_alpha", "st_split", 0, 3) < 1e-4f, "< 1e-4",
                maxApart(ctx, "st_split_alpha", "st_split", 0, 3));

        // the encoding, read back
        float s = STRENGTH;
        float g = (UNIFORM_G - 0.5f) * 2;
        expectPush(ctx, "st_uniform", "by default the push is (texture * 2 - 1) * strength", s, g * s);
        expectPush(ctx, "st_neutral", "a neutral of 0.75 pushes from there", (1 - 0.75f) * 2 * s, (UNIFORM_G - 0.75f) * 2 * s);
        expectPush(ctx, "st_gains", "the gains scale and turn each axis", 2 * s, -g * s);
        expectPush(ctx, "st_alpha", "alpha weighs the push", s * UNIFORM_A, g * s * UNIFORM_A);

        // the offset moves the texture: the split's halves swap under every point
        var split = values(ctx, "st_split");
        var offset = values(ctx, "st_split_offset");
        List<String> unswapped = new ArrayList<>();
        int left = 0;
        int right = 0;
        for (int i = 0; i < split.size(); i++) {
            float before = split.get(i)[0];
            float after = offset.get(i)[0];
            if (before > 0) left++;
            else right++;
            if (Math.abs(Math.abs(before) - s) > s * 0.01f || Math.abs(after + before) > s * 0.01f) {
                unswapped.add("%.5f -> %.5f".formatted(before, after));
            }
        }
        ctx.check("the split texture pushes both ways across the quad", left > 0 && right > 0, "both", left + " / " + right);
        ctx.check("an offset of half the texture swaps the push under every point", unswapped.isEmpty(), "-push",
                String.join("; ", unswapped));
        ctx.check("driven by the particle's colour, the offset moves it as the fixed one does",
                maxApart(ctx, "st_split_driven", "st_split_offset", 0, 2) < s * 0.01f, "< " + s * 0.01f,
                maxApart(ctx, "st_split_driven", "st_split_offset", 0, 2));
        ctx.check("instanced too", maxApart(ctx, "st_split_driven_gpu", "st_split_offset", 0, 2) < s * 0.01f,
                "< " + s * 0.01f, maxApart(ctx, "st_split_driven_gpu", "st_split_offset", 0, 2));

        // bend only
        float tint = 1;
        float bendOnly = 0;
        for (var v : values(ctx, "st_tinted")) tint = Math.min(tint, v[2]);
        for (var v : values(ctx, "st_vector")) bendOnly = Math.max(bendOnly, Math.abs(v[2]));
        ctx.check("a coloured stacked haze tints what is behind it", tint > 0.2f, "> 0.2", tint);
        ctx.check("bending only, it does not", bendOnly < 1e-4f, "< 1e-4", bendOnly);
        ctx.check("with the same push", maxApart(ctx, "st_vector", "st_tinted", 0, 2) < 1e-4f, "< 1e-4",
                maxApart(ctx, "st_vector", "st_tinted", 0, 2));
        var base = capture(ctx, "enc_base");
        int tinted = capture(ctx, "st_tinted_still").diff(base, 12, inside).count();
        int clear = capture(ctx, "st_vector_still").diff(base, 1, inside).count();
        ctx.check("still, a coloured haze still darkens the scene", tinted > area / 2, "> " + area / 2 + " px", tinted + " px");
        ctx.check("still and bending only, it leaves the frame as it was", clear <= area / 1000, "<= " + area / 1000 + " px",
                clear + " px");

        // the fringe
        ctx.check("a fringed haze makes the fringe attachment", (int) FACTS.getOrDefault("fringe", 0) != 0, "!= 0",
                FACTS.get("fringe"));
        List<String> wrongFringe = new ArrayList<>();
        for (var v : values(ctx, "st_chroma")) {
            if (Math.abs(v[3] - v[0] * 0.5f) > 1e-3f * s + 1e-5f || Math.abs(v[4] - v[1] * 0.5f) > 1e-3f * s + 1e-5f) {
                wrongFringe.add("push %.5f %.5f fringe %.5f %.5f".formatted(v[0], v[1], v[3], v[4]));
            }
        }
        ctx.check("the fringe attachment holds the push times the fringe", wrongFringe.isEmpty(), "push * 0.5",
                String.join("; ", wrongFringe));
        var chroma = capture(ctx, "st_chroma");
        var uniform = capture(ctx, "st_uniform");
        int greenMoved = 0;
        int redOrBlueMoved = 0;
        for (int y = inside.top(); y < inside.bottom(); y++) {
            for (int x = inside.left(); x < inside.right(); x++) {
                int a = chroma.rgb(x, y);
                int b = uniform.rgb(x, y);
                if (Math.abs(((a >> 8) & 0xFF) - ((b >> 8) & 0xFF)) > 2) greenMoved++;
                if (Math.abs(((a >> 16) & 0xFF) - ((b >> 16) & 0xFF)) > 8 || Math.abs((a & 0xFF) - (b & 0xFF)) > 8) redOrBlueMoved++;
            }
        }
        ctx.check("the fringe moves red and blue", redOrBlueMoved > area / 50, "> " + area / 50 + " px", redOrBlueMoved + " px");
        ctx.check("and leaves green where the push put it", greenMoved <= area / 1000, "<= " + area / 1000 + " px",
                greenMoved + " px");

        foreground(ctx, quad);
    }

    private static boolean pillar(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return r > g + 50 && r > b + 50;
    }

    /**
     * Left of the pillar, within one push of it, the push lands on the pillar: the bend must leave those pixels alone,
     * fringe and all. Further left it bends as usual.
     */
    private static void foreground(TestContext ctx, ScreenshotCompare.Region quad) {
        var base = capture(ctx, "enc_base");
        var solid = capture(ctx, "enc_solid");
        var bare = capture(ctx, "fg_pillar");
        var plain = capture(ctx, "fg_plain");
        var chroma = capture(ctx, "fg_chroma");
        int pushPx = Math.round(STRENGTH * ctx.mc().getWindow().getWidth());
        int near = 0, nearPlain = 0, nearChroma = 0, far = 0, farChroma = 0, onPillar = 0, pillarChroma = 0;
        for (int y = quad.top() + 6; y < quad.bottom() - 6; y++) {
            int edge = -1;
            for (int x = quad.left(); x < quad.right(); x++) {
                if (pillar(bare.rgb(x, y))) {
                    edge = x;
                    break;
                }
            }
            if (edge < 0 || edge - 3 * pushPx < quad.left() + 4) continue;
            for (int x = edge - 3 * pushPx; x < edge - 4; x++) {
                if (!differs(solid.rgb(x, y), base.rgb(x, y), 60)) continue;
                boolean inReach = x >= edge - pushPx + 4;
                if (!inReach && x > edge - pushPx - 4) continue;
                if (inReach) {
                    near++;
                    if (differs(plain.rgb(x, y), bare.rgb(x, y), 6)) nearPlain++;
                    if (differs(chroma.rgb(x, y), bare.rgb(x, y), 6)) nearChroma++;
                } else {
                    far++;
                    if (differs(chroma.rgb(x, y), bare.rgb(x, y), 6)) farChroma++;
                }
            }
            for (int x = edge + 4; x < Math.min(edge + pushPx, quad.right()); x++) {
                if (!pillar(bare.rgb(x, y))) continue;
                onPillar++;
                if (differs(chroma.rgb(x, y), bare.rgb(x, y), 6)) pillarChroma++;
            }
        }
        ctx.require("the pillar stands in the quad with room left of it", near > 300 && far > 300 && onPillar > 300);
        ctx.check("the push leaves what lands on the pillar alone", nearPlain <= near / 100 + 10,
                "<= " + (near / 100 + 10) + " of " + near + " px", nearPlain + " px");
        ctx.check("so does the fringe", nearChroma <= near / 100 + 10, "<= " + (near / 100 + 10) + " of " + near + " px",
                nearChroma + " px");
        ctx.check("further off it bends the frame", farChroma > far / 10, "> " + far / 10 + " of " + far + " px", farChroma + " px");
        ctx.check("and the pillar itself stays as it is", pillarChroma <= onPillar / 100 + 10,
                "<= " + (onPillar / 100 + 10) + " of " + onPillar + " px", pillarChroma + " px");
    }
}
