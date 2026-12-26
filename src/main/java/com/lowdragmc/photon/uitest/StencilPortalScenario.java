package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.IrisCompositeMode;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.PortalRole;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.FXCompositeMode;
import net.minecraft.world.level.GameRules;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntPredicate;

/**
 * Stencil portals in the world: a disc on the ground opens onto a red floor sunk under it, a magenta sheet above
 * it is cut where the disc is. Colours are told apart by hue, and only where the frame changed, so the grass, the
 * sky and the flowers never count. Runs on the plain path in both composite modes, then under the shader packs
 * found in {@code shaderpacks/}.
 */
@LDLRegisterClient(name = "stencil_portal", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class StencilPortalScenario implements UIScenario {
    private static final int LOAD_WAIT_FRAMES = 600;
    private static final int MIN_PIXELS = 2_000;
    private static final double MASK_HEIGHT = 0.05;
    private static final double COVER_HEIGHT = 0.3;
    private static final double PIT_HEIGHT = -1.5;

    private enum Piece {
        MASK, PIT, SOFT_PIT, COVER
    }

    private record Part(Piece piece, @Nullable PortalRole role) {
    }

    private record Round(String tag, FXCompositeMode mode, List<Part> parts) {
    }

    private record Setup(String tag, String pack, @Nullable IrisCompositeMode mode) {
    }

    private static Part part(Piece piece, @Nullable PortalRole role) {
        return new Part(piece, role);
    }

    private static final List<Round> ROUNDS = List.of(
            new Round("pit_plain", FXCompositeMode.LATE, List.of(part(Piece.PIT, null))),
            new Round("mask_plain", FXCompositeMode.LATE, List.of(part(Piece.MASK, null))),
            new Round("hidden_mask", FXCompositeMode.LATE, List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK))),
            new Round("inside", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.PIT, PortalRole.INSIDE))),
            new Round("inside_inline", FXCompositeMode.VANILLA,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.PIT, PortalRole.INSIDE))),
            new Round("inside_soft", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.SOFT_PIT, PortalRole.INSIDE))),
            new Round("inside_shown", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.MASK), part(Piece.PIT, PortalRole.INSIDE))),
            new Round("cover_plain", FXCompositeMode.LATE, List.of(part(Piece.COVER, null))),
            new Round("outside", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.COVER, PortalRole.OUTSIDE))),
            new Round("outside_inline", FXCompositeMode.VANILLA,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.COVER, PortalRole.OUTSIDE))));

    private static final List<String> PACK_ROUNDS = List.of("mask_plain", "inside", "inside_soft", "cover_plain", "outside");

    private static final List<Setup> SETUPS = List.of(
            new Setup("complementary_auto", "ComplementaryReimagined_r5.5.1.zip", null),
            new Setup("bsl_auto", "BSL_v10.1.3.zip", null),
            new Setup("bsl_in_place", "BSL_v10.1.3.zip", IrisCompositeMode.PREMULTIPLIED_ACCUM));

    private static final AtomicReference<Long> DAY_TIME = new AtomicReference<>();
    private static final AtomicReference<Boolean> DAYLIGHT = new AtomicReference<>(true);

    private static final IntPredicate RED = c -> red(c) > green(c) + 70 && red(c) > blue(c) + 70;
    private static final IntPredicate YELLOW = c -> red(c) > 110 && green(c) > 110 && blue(c) < Math.min(red(c), green(c)) - 60;
    private static final IntPredicate MAGENTA = c -> red(c) > 110 && blue(c) > 110 && green(c) < Math.min(red(c), blue(c)) - 60;

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(600_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.server("pin the sun at noon", sc -> {
                    var level = sc.level();
                    DAY_TIME.set(level.getDayTime());
                    DAYLIGHT.set(level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT));
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.setDayTime(6000);
                })
                .step("hide the gui", ctx -> {
                    ctx.put("hideGui", ctx.mc().options.hideGui);
                    ctx.mc().options.hideGui = true;
                })
                .ticks(2)
                .waitUntil("noon reached the client", ctx -> ctx.mc().level != null
                        && Math.abs(ctx.mc().level.getDayTime() % 24000 - 6000) < 40)
                .ticks(10)
                .step("look down at the ground ahead", ctx -> {
                    var player = ctx.requirePlayer();
                    player.setXRot(30);
                    player.xRotO = 30;
                    player.yRotO = player.getYRot();
                })
                .step("no shader pack", ctx -> {
                    ctx.put("waited", 0);
                    LightTestConfig.selectShaderPack(null);
                })
                .step("wait for the plain path", ctx -> {
                    int waited = ctx.<Integer>get("waited");
                    ctx.put("waited", waited + 1);
                    if (IrisCompat.isUsingShaderPack() && waited < LOAD_WAIT_FRAMES) ctx.repeat("plain");
                })
                .frames(20)
                .screenshot("portal_base");
        for (var round : ROUNDS) {
            s.step("start " + round.tag(), ctx -> start(ctx, round))
                    .frames(10)
                    .screenshot("portal_" + round.tag())
                    .step("stop " + round.tag(), StencilPortalScenario::stop);
        }
        s.step("the pictures", ctx -> compare(ctx, ""));

        for (var setup : SETUPS) {
            if (!LightTestConfig.hasShaderPack(setup.pack())) continue;
            int[] waited = {0};
            s.step("load " + setup.tag(), ctx -> {
                        waited[0] = 0;
                        IrisCompat.setModeOverride(setup.mode());
                        LightTestConfig.selectShaderPack(setup.pack());
                    })
                    .step("wait for " + setup.tag(), ctx -> {
                        boolean loaded = IrisCompat.isUsingShaderPack() && IrisCompat.packName().contains(setup.pack());
                        if (!loaded && ++waited[0] < LOAD_WAIT_FRAMES) ctx.repeat(setup.tag());
                    })
                    .frames(120)
                    .screenshot("portal_base_" + setup.tag());
            for (var round : ROUNDS) {
                if (!PACK_ROUNDS.contains(round.tag())) continue;
                s.step("start " + round.tag() + " " + setup.tag(), ctx -> start(ctx, round))
                        .frames(20)
                        .screenshot("portal_" + round.tag() + "_" + setup.tag())
                        .step("stop " + round.tag() + " " + setup.tag(), StencilPortalScenario::stop);
            }
            s.step("the pictures (" + setup.tag() + ")", ctx -> compare(ctx, "_" + setup.tag()));
        }

        s.teardown("stop any effect", StencilPortalScenario::stop)
                .teardown("restore", ctx -> {
                    ctx.mc().options.hideGui = ctx.get("hideGui", false);
                    ctx.requirePlayer().setXRot(0);
                    IrisCompat.setModeOverride(null);
                    LightTestConfig.restore();
                })
                .teardownServer("let the sun move again", sc -> {
                    if (DAY_TIME.get() == null) return;
                    var level = sc.level();
                    level.setDayTime(DAY_TIME.get());
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(DAYLIGHT.get(), level.getServer());
                    DAY_TIME.set(null);
                });
    }

    // ---- effects -----------------------------------------------------------------------------------

    private static void start(TestContext ctx, Round round) {
        stop(ctx);
        var fx = new FX();
        for (var part : round.parts()) {
            fx.getFxData().objects().add(emitter(part, round.mode()));
        }
        var player = ctx.requirePlayer();
        var pos = player.blockPosition().relative(player.getDirection(), 3);
        var executor = new BlockEffectExecutor(fx, player.level(), pos);
        executor.setOffset(0.5, 0, 0.5);
        executor.setAllowMulti(false);
        executor.start();
        ctx.put("executor", executor);
        ctx.check("the effect started (" + round.tag() + ")", executor.getRuntime() != null, "a runtime", "null");
    }

    private static ParticleEmitter emitter(Part part, FXCompositeMode mode) {
        var material = new KilaMaterial();
        material.worldLight = false;
        material.fog = false;
        material.doubleSided = true;
        double size;
        double height;
        switch (part.piece()) {
            case MASK -> {
                material.main.texture.texture = KilaTextures.SOFT_CIRCLE;
                material.color = new HDRColor(1f, 1f, 0f, 1f, 1f);
                size = 2.5;
                height = MASK_HEIGHT;
            }
            case COVER -> {
                material.main.texture.texture = KilaTextures.WHITE;
                material.color = new HDRColor(1f, 0f, 1f, 1f, 1f);
                size = 6;
                height = COVER_HEIGHT;
            }
            default -> {
                material.main.texture.texture = KilaTextures.WHITE;
                material.color = new HDRColor(1f, 0f, 0f, 1f, 1f);
                if (part.piece() == Piece.SOFT_PIT) {
                    material.depth.setEnable(true);
                    material.depth.soft = true;
                    material.depth.distance = 1;
                }
                size = 24;
                height = PIT_HEIGHT;
            }
        }
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setLooping(true);
        config.setDuration(200);
        config.setStartLifetime(NumberFunction.constant(200));
        config.setStartSpeed(NumberFunction.constant(0));
        config.setStartSize(new NumberFunction3(size, size, size));
        config.setMaxParticles(1);
        config.shape.setScale(new NumberFunction3(0, 0, 0));
        config.emission.setEmissionRate(NumberFunction.constant(0));
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(1));
        burst.cycles = 1;
        config.emission.getBursts().add(burst);
        config.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        // the floor is far wider than the screen
        config.renderer.setMaxParticleSize(100);
        config.renderer.setCompositeMode(mode);
        config.renderer.getMaterials().clear();
        config.renderer.getMaterials().add(new MaterialSetting(material));
        if (part.role() != null) {
            var portal = config.renderer.getPortal();
            portal.setEnable(true);
            portal.setRole(part.role());
            portal.setGroup("pit");
        }
        emitter.transform().localPosition(new Vector3f(0, (float) height, 0));
        return emitter;
    }

    private static void stop(TestContext ctx) {
        var executor = ctx.<BlockEffectExecutor>get("executor");
        if (executor != null && executor.getRuntime() != null) {
            executor.getRuntime().destroy(true);
        }
        ctx.state().remove("executor");
    }

    // ---- pictures ----------------------------------------------------------------------------------

    private static ScreenshotCompare capture(TestContext ctx, String name) {
        var capture = ScreenshotCompare.load(ctx, "portal_" + name);
        ctx.require("the " + name + " capture exists", capture != null);
        return capture;
    }

    /** {@code suffix}: "" on the plain path, "_pack" under one. */
    private static void compare(TestContext ctx, String suffix) {
        boolean pack = !suffix.isEmpty();
        var window = ctx.mc().getWindow();
        var region = new ScreenshotCompare.Region(window.getWidth() / 8, window.getHeight() / 8,
                window.getWidth() * 7 / 8, window.getHeight() * 7 / 8);
        var base = capture(ctx, "base" + suffix);

        // the disc: where the plain one tints the frame, its faint rim included
        var maskShot = capture(ctx, "mask_plain" + suffix);
        var disc = select(maskShot, base, region, YELLOW, null);
        ctx.require("the disc is on screen" + suffix, disc.count > MIN_PIXELS);
        var around = disc.grow(6);

        // the opening: where the floor under the ground shows, which is only where the disc is above the cutoff
        var opening = select(capture(ctx, "inside" + suffix), base, region, RED, null);
        ctx.check("the sunk floor shows through the opening" + suffix, opening.count > disc.count / 5,
                "> " + disc.count / 5 + " px", opening.count + " px");
        int stray = opening.outside(around);
        ctx.check("and nowhere else" + suffix, stray < opening.count / 20 + 20,
                "< " + (opening.count / 20 + 20) + " px", stray + " px");
        if (opening.count <= MIN_PIXELS) return;
        var openingAround = opening.grow(4);

        var soft = select(capture(ctx, "inside_soft" + suffix), base, region, RED, null);
        ctx.check("a soft particle behind the opening is not faded by the ground" + suffix,
                soft.count > opening.count * 7 / 10, "> " + opening.count * 7 / 10 + " px", soft.count + " px");

        var coverPlain = select(capture(ctx, "cover_plain" + suffix), base, region, MAGENTA, null);
        ctx.require("the sheet is on screen" + suffix, coverPlain.count > MIN_PIXELS);
        int coveredOpening = coverPlain.inside(opening);
        ctx.check("the plain sheet covers the opening" + suffix, coveredOpening > opening.count * 8 / 10,
                "> " + opening.count * 8 / 10 + " px", coveredOpening + " px");
        var outside = select(capture(ctx, "outside" + suffix), base, region, MAGENTA, null);
        int inOpening = outside.inside(opening);
        ctx.check("an outside sheet is cut where the opening is" + suffix, inOpening < opening.count / 20 + 20,
                "< " + (opening.count / 20 + 20) + " px", inOpening + " px");
        int rest = outside.outside(openingAround);
        int restPlain = coverPlain.outside(openingAround);
        ctx.check("and drawn everywhere else" + suffix, rest > restPlain * 9 / 10,
                "> " + restPlain * 9 / 10 + " px", rest + " px");

        if (pack) return;
        int pitPlain = select(capture(ctx, "pit_plain"), base, region, RED, null).count;
        ctx.check("without a portal the floor stays under the ground", pitPlain < 50, "< 50 px", pitPlain + " px");
        int hidden = capture(ctx, "hidden_mask").diff(base, 24, region).count();
        ctx.check("a hidden mask draws nothing", hidden < disc.count / 50 + 50,
                "< " + (disc.count / 50 + 50) + " px", hidden + " px");

        var inline = capture(ctx, "inside_inline");
        int apart = inline.diff(capture(ctx, "inside"), 24, region).count();
        ctx.check("in place and late open the same portal", apart < opening.count / 20 + 50,
                "< " + (opening.count / 20 + 50) + " px", apart + " px");
        int outsideApart = capture(ctx, "outside_inline").diff(capture(ctx, "outside"), 24, region).count();
        ctx.check("in place and late cut the same sheet", outsideApart < opening.count / 20 + 50,
                "< " + (opening.count / 20 + 50) + " px", outsideApart + " px");

        var shown = capture(ctx, "inside_shown");
        var shownYellow = select(shown, base, region, YELLOW, null);
        ctx.check("a visible mask draws over what it opened", shownYellow.count > disc.count / 3,
                "> " + disc.count / 3 + " px", shownYellow.count + " px");
        int shownApart = shown.diff(maskShot, 24, region).count();
        ctx.check("and the floor still shows at its soft edge", shownApart > opening.count / 10,
                "> " + opening.count / 10 + " px", shownApart + " px");
    }

    /** The pixels of {@code shot} in {@code region} that changed from {@code base} and are {@code color}. */
    private static Pixels select(ScreenshotCompare shot, ScreenshotCompare base, ScreenshotCompare.Region region,
                                 IntPredicate color, @Nullable Pixels within) {
        var whole = shot.whole();
        var pixels = new Pixels(whole.right(), whole.bottom());
        for (int y = region.top(); y < region.bottom(); y++) {
            for (int x = region.left(); x < region.right(); x++) {
                int c = shot.rgb(x, y);
                int b = base.rgb(x, y);
                if (!color.test(c) || !changed(c, b)) continue;
                if (within != null && !within.has(x, y)) continue;
                pixels.set(x, y);
            }
        }
        return pixels;
    }

    private static boolean changed(int a, int b) {
        return Math.abs(red(a) - red(b)) > 24 || Math.abs(green(a) - green(b)) > 24 || Math.abs(blue(a) - blue(b)) > 24;
    }

    private static int red(int c) {
        return (c >> 16) & 0xFF;
    }

    private static int green(int c) {
        return (c >> 8) & 0xFF;
    }

    private static int blue(int c) {
        return c & 0xFF;
    }

    private static final class Pixels {
        final int width;
        final int height;
        final boolean[] set;
        int count;

        Pixels(int width, int height) {
            this.width = width;
            this.height = height;
            this.set = new boolean[width * height];
        }

        void set(int x, int y) {
            if (!set[y * width + x]) {
                set[y * width + x] = true;
                count++;
            }
        }

        boolean has(int x, int y) {
            return x >= 0 && y >= 0 && x < width && y < height && set[y * width + x];
        }

        Pixels grow(int radius) {
            var grown = new Pixels(width, height);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (!set[y * width + x]) continue;
                    for (int dy = -radius; dy <= radius; dy++) {
                        for (int dx = -radius; dx <= radius; dx++) {
                            int nx = x + dx;
                            int ny = y + dy;
                            if (nx >= 0 && ny >= 0 && nx < width && ny < height) grown.set(nx, ny);
                        }
                    }
                }
            }
            return grown;
        }

        int inside(Pixels other) {
            int n = 0;
            for (int i = 0; i < set.length; i++) {
                if (set[i] && other.set[i]) n++;
            }
            return n;
        }

        int outside(Pixels other) {
            return count - inside(other);
        }
    }
}
