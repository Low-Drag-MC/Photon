package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.IrisCompositeMode;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.light.DynamicLight;
import com.lowdragmc.photon.client.light.FogVolume;
import com.lowdragmc.photon.client.light.PhotonLights;
import com.lowdragmc.photon.client.postfx.runtime.PostEffectStack;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Photon's own effects inside the picture of every pack in {@code shaderpacks/}, against the same effects laid over
 * the finished frame: their colours, what stands in front of them, the hand too, soft particles, distortion, dynamic
 * lights, and that a frame whose cut does not come still shows them.
 */
@LDLRegisterClient(name = "iris_fx_in_pack", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class IrisFxInPackScenario implements UIScenario {
    private static final int LOAD_WAIT_FRAMES = 1200;
    private static final int READY_WAIT_MILLIS = 60_000;
    private static final int MOVE_WAIT_MILLIS = 5_000;

    private static final int[] COLOURS = {0xFF4D4D4D, 0xFFB3B3B3, 0xFFCC1A1A, 0xFF1A1ACC, 0xFF66B333, 0x80E68019};
    /** All positions are blocks from the player's feet, which stand on the floor. */
    private static final double EYE = 1.62, FAR = 6, NEAR = 5.5;
    private static final double ROW = 4.3;
    private static final Vec3 EDGE = new Vec3(-3.9, 1.9, NEAR), DEEP = new Vec3(0, 1.7, NEAR), SOFT = new Vec3(3.4, 0.2, NEAR);
    private static final Vec3 SMOKE = new Vec3(-1.5, 1.7, NEAR), LAMP = new Vec3(0, 1.7, 9);
    private static final Vec3 PILLAR = new Vec3(-4.5, 0, 3.5);
    private static final Vec3 PANE = new Vec3(0, 2.1, 5);
    private static final Vec3 HAZE = new Vec3(-2.6, 1.9, 3);
    private static final int WALL = 11;
    /** Until a pack's exposure has followed something bright. */
    private static final long ADAPTED_MILLIS = 1000;
    private static final double[] SPARKS = {0.04, 0.08, 0.16};
    /** In blocks a second, and blocks. */
    private static final double SPARK_SPEED = 4, SPARK_WAY = 5;

    private static BlockPos origin = BlockPos.ZERO;
    private static final List<BlockEffectExecutor> EFFECTS = new ArrayList<>();
    private static final DynamicLight LIGHT = new DynamicLight().color(1f, 0.9f, 0.7f).intensity(30).range(12).shadows(false);
    /** Hides what is behind it, and takes no light. */
    private static final FogVolume FOG = new FogVolume().size(12, 8, 2).density(3).absorption(1).color(0, 0, 0);

    private static final Matrix4f VIEW = new Matrix4f(), PROJECTION = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;
    private static boolean outlined;
    private static final Consumer<RenderLevelStageEvent> CAMERA = event -> {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        if (outlined) PostEffectStack.GLOBAL.submit(BuiltinResourceProvider.TYPE.createFullPath("mask_outline"), Map.of(), 1);
        VIEW.set(event.getModelViewMatrix());
        PROJECTION.set(event.getProjectionMatrix());
        camera = event.getCamera().getPosition();
    };

    /** Which frames had their effects inside of the pack. */
    private static final class Watch implements Consumer<RenderLevelStageEvent> {
        private boolean isInside;
        private int frames;
        private int inside;
        /** And in every frame from that one on. */
        private int insideSince = -1;
        private @Nullable Vec3 probe;
        private float depthScale = 1;
        private double probed;

        void restart() {
            frames = inside = 0;
            insideSince = -1;
        }

        /** Bright ones are in it for some frames before it is known that they have to wait. */
        boolean isInsideToStay() {
            return insideSince >= 0 && frames - insideSince > 20;
        }

        @Override
        public void accept(RenderLevelStageEvent event) {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
                isInside = false;
                // goes the way of the effects, and only gets there with them
                if (!EFFECTS.isEmpty()) {
                    PackScene.drawInto(PackScene.EFFECTS + 1, picture -> isInside = !PackScene.drawnLayers().isEmpty());
                }
            }
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
            frames++;
            if (isInside) {
                inside++;
                if (insideSince < 0) insideSince = frames;
            } else {
                insideSince = -1;
            }
            if (probe != null) {
                probed = distance(probe);
                probe = null;
            }
        }

        /** How far from the camera the pack's depth buffer has the surface seen at {@code at}. */
        private double distance(Vec3 at) {
            var target = IrisCompat.diagnosticsTarget();
            if (target == null) return 0;
            var clip = clip(at);
            int x = (int) ((clip.x / clip.w * 0.5 + 0.5) * target.bufferWidth() * depthScale);
            int y = (int) ((clip.y / clip.w * 0.5 + 0.5) * target.bufferHeight() * depthScale);
            int bound = GlStateManager.getBoundFramebuffer();
            int framebuffer = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D,
                    target.sceneDepthTexture(), 0);
            GL11.glReadBuffer(GL11.GL_NONE);
            float[] depth = new float[1];
            GL11.glReadPixels(x, y, 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, depth);
            GlStateManager._glDeleteFramebuffers(framebuffer);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, bound);
            return PROJECTION.m32() / (depth[0] * 2 - 1 + PROJECTION.m22());
        }
    }

    private static final Watch WATCH = new Watch();

    /** Takes what was submitted before the cut it was meant for, as if that had not come. */
    private static final Consumer<RenderLevelStageEvent> THIEF = event -> {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) return;
        for (var layer : PackScene.layers(PackScene.take())) PackScene.drawOver(layer.order(), layer.missed());
    };

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(2_400_000).defaultTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("set up", ctx -> {
                    ctx.put("hideGui", ctx.mc().options.hideGui);
                    ctx.mc().options.hideGui = true;
                    LightTestConfig.set(ctx.mc().options.bobView(), false);
                    LightTestConfig.set(ctx.mc().options.fovEffectScale(), 0.0);
                    LightTestConfig.set(ctx.mc().options.fov(), 70);
                    LightTestConfig.set(PhotonConfig.INSTANCE.dynamicLights, true);
                    LightTestConfig.set(PhotonConfig.INSTANCE.volumetricLights, true);
                    LightTestConfig.set(PhotonConfig.INSTANCE.volumetricWithShaderPacks, true);
                    NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, CAMERA);
                    NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, WATCH);
                })
                .server("build the stage", sc -> {
                    var player = sc.player();
                    var level = sc.level();
                    origin = LightSite.claim(player);
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
                    level.setWeatherParameters(1_000_000, 0, false, false);
                    for (int x = -14; x <= 14; x++) {
                        for (int z = -2; z <= WALL; z++) {
                            for (int y = 0; y < 13; y++) {
                                var block = y == 0 ? Blocks.SMOOTH_STONE : z < WALL || y > 10 ? Blocks.AIR
                                        : Math.floorMod(x, 4) < 2 ? Blocks.GRAY_CONCRETE : Blocks.LIGHT_GRAY_CONCRETE;
                                if (x == -4 && z == 4 && y > 0 && y < 5) block = Blocks.BLACK_CONCRETE;
                                level.setBlockAndUpdate(origin.offset(x, y, z), block.defaultBlockState());
                            }
                        }
                    }
                    player.teleportTo(level, origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5, 0, 0);
                    // not so bright that a pack has it glow
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Blocks.RED_CONCRETE));
                })
                .serverTicks(60);
        IrisPackSceneScenario.packs(s).forEach(pack -> define(s, pack));
        s.teardown("stop everything", ctx -> {
            stop();
            outlined = false;
            PhotonLights.remove(LIGHT);
            PhotonLights.removeFog(FOG);
            NeoForge.EVENT_BUS.unregister(THIEF);
            NeoForge.EVENT_BUS.unregister(WATCH);
            NeoForge.EVENT_BUS.unregister(CAMERA);
            IrisCompat.setModeOverride(null);
            Boolean hideGui = ctx.get("hideGui");
            ctx.mc().options.hideGui = hideGui != null && hideGui;
            LightTestConfig.restore();
        }).teardownServer("go home", sc -> {
            sc.player().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            LightSite.release(sc.player());
        });
    }

    private static void define(ScenarioBuilder s, String pack) {
        String name = pack.replaceAll("[^A-Za-z0-9.]+", "_").replace(".zip", "");
        int[] waited = {0};
        s.step("load " + name, ctx -> {
                    stop();
                    time(ctx, 6000);
                    inPack(true);
                    IrisCompat.setModeOverride(null);
                    LightTestConfig.selectShaderPack(pack);
                })
                .step("wait for " + name, ctx -> {
                    if (!IrisCompat.isUsingShaderPack() && ++waited[0] < LOAD_WAIT_FRAMES) ctx.repeat(name);
                });
        // some write their name across the picture first
        IrisPackSceneScenario.settle(s, name + " by day", 10_000);
        s.step("the scene as the pack takes it (" + name + ")", ctx -> {
                    scene();
                    WATCH.restart();
                })
                .frames(30)
                .screenshot("fxpack_own_" + name)
                .step("behind the pack (" + name + ")", ctx -> {
                    var target = IrisCompat.diagnosticsTarget();
                    ctx.log("%s: Photon itself takes %s".formatted(name, target == null ? "nothing" : target.compositeMode()));
                    IrisCompat.setModeOverride(IrisCompositeMode.AFTER_PACK);
                    if (WATCH.inside == 0) WATCH.restart();
                });
        untilInside(s, "the first time (" + name + ")");
        if (IrisPackSceneScenario.REFUSED.containsKey(pack)) {
            s.screenshot("fxpack_refused_" + name)
                    .check("effects show over the finished frame of a pack that is refused (" + name + ")", ctx -> {
                        var shown = load(ctx, "fxpack_refused_" + name);
                        // up there nothing can hide it, wherever the pack draws its world
                        return WATCH.inside == 0 && Math.abs(shown.mean(square(colourAt(1), 0.3))[0] - 0xB3) < 12;
                    });
            return;
        }
        s.frames(60)
                .screenshot("fxpack_in_" + name)
                .step("look at the pack's depth (" + name + ")", ctx -> {
                    var plan = PackScene.planned();
                    WATCH.depthScale = plan == null ? 1 : plan.depthScale();
                    WATCH.probe = DEEP;
                    WATCH.restart();
                })
                .frames(10)
                .check("effects are in every frame of the pack's, and leave its depth alone (" + name + ")", ctx -> {
                    ctx.log("%s: %s of %s frames inside, the pack has a surface %.1f blocks away behind the opaque effect".formatted(
                            name, WATCH.inside, WATCH.frames, WATCH.probed));
                    return WATCH.inside == WATCH.frames && WATCH.probed > (NEAR + WALL) / 2;
                })
                .step("over the finished frame (" + name + ")", ctx -> inPack(false))
                .frames(30)
                .screenshot("fxpack_over_" + name)
                .step("a pack that never gets to the cut (" + name + ")", ctx -> {
                    inPack(true);
                    NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, THIEF);
                })
                .frames(30)
                .screenshot("fxpack_missed_" + name)
                .step("it does again (" + name + ")", ctx -> NeoForge.EVENT_BUS.unregister(THIEF))
                .check("the pictures (" + name + ")", ctx -> compare(ctx, name));

        both(s, "haze", name, IrisFxInPackScenario::haze);
        s.check("the haze bends the picture inside as it does outside (" + name + ")", ctx -> {
            var region = square(new Vec3(1, 3.4, 4), 1.2);
            double bent = load(ctx, "fxpack_haze_over_" + name).diff(load(ctx, "fxpack_over_" + name), 40, region).fraction();
            double apart = load(ctx, "fxpack_haze_in_" + name).diff(load(ctx, "fxpack_haze_over_" + name), 40, region).fraction();
            double before = load(ctx, "fxpack_in_" + name).diff(load(ctx, "fxpack_over_" + name), 40, region).fraction();
            ctx.log("%s: the haze changes %.2f of the pixels, inside and outside differ in %.2f, and in %.2f without it".formatted(
                    name, bent, apart, before));
            return bent > 0.05 && apart < before + bent / 2 + 0.05;
        });
        both(s, "glow", name, IrisFxInPackScenario::glow);

        s.step("nothing (" + name + ")", ctx -> stop())
                .frames(40)
                .screenshot("fxpack_none_" + name);
        both(s, "behind", name, () -> pane(false));
        both(s, "pane", name, () -> pane(true));
        s.check("a pane that shows what is behind it is not seen (" + name + ")", ctx -> alike(ctx, name, "pane", "behind", 1.9));
        both(s, "outlined", name, IrisFxInPackScenario::outlinedPane);
        s.step("no more outline (" + name + ")", ctx -> outlined = false)
                .check("nor is one that is masked for an outline, which is (" + name + ")", ctx -> {
                    boolean outline = true;
                    for (var route : List.of("in", "over")) {
                        double changed = load(ctx, "fxpack_outlined_" + route + "_" + name)
                                .diff(load(ctx, "fxpack_pane_" + route + "_" + name), 40, square(PANE, 2.2)).fraction();
                        ctx.log("%s: the outline (%s) is %.4f of the picture".formatted(name, route, changed));
                        outline &= changed > 0.001;
                    }
                    return alike(ctx, name, "outlined", "pane", 1.7) && outline;
                });

        s.step("a player's frame rate (" + name + ")", ctx -> {
            LightTestConfig.set(ctx.mc().options.framerateLimit(), 60);
            sparks();
        });
        IrisPackSceneScenario.settle(s, name + " while the rows of sparks fill up", (long) (SPARK_WAY / SPARK_SPEED * 1000) + 500);
        both(s, "sparks", name, () -> {
        });
        s.check("moving sparks are not lost to the pack's anti-aliasing (" + name + ")", ctx -> {
            LightTestConfig.set(ctx.mc().options.framerateLimit(), 260);
            var none = load(ctx, "fxpack_none_" + name);
            var inside = load(ctx, "fxpack_sparks_in_" + name);
            var over = load(ctx, "fxpack_sparks_over_" + name);
            var all = new StringBuilder();
            boolean kept = true;
            for (int i = 0; i < SPARKS.length; i++) {
                double light = light(inside, none, sparkRow(i)) / light(over, none, sparkRow(i));
                double peak = (double) brightest(inside, sparkRow(i)) / brightest(over, sparkRow(i));
                all.append(" %.0f%% (at the brightest %.0f%%)".formatted(light * 100, peak * 100));
                // some lose most of a spark of a few pixels, their own particles too
                kept &= light > 0.4 || SPARKS[i] < 0.08;
            }
            ctx.log("%s: of the light of sparks of %s blocks remains%s".formatted(name, Arrays.toString(SPARKS), all));
            return kept;
        });

        s.step("the hand (" + name + ")", ctx -> {
                    stop();
                    ctx.mc().options.hideGui = false;
                })
                .frames(40)
                .screenshot("fxpack_hand_" + name);
        both(s, "behindhand", name, IrisFxInPackScenario::behindHand);
        s.step("no hand (" + name + ")", ctx -> ctx.mc().options.hideGui = true)
                .frames(40)
                .screenshot("fxpack_nohand_" + name)
                .check("the hand hides an effect drawn with the opaque world (" + name + ")", ctx -> handHides(ctx, name));

        s.step("another size (" + name + ")", ctx -> {
                    var window = ctx.mc().getWindow();
                    ctx.put("width", window.getWidth());
                    ctx.put("height", window.getHeight());
                    scene();
                    window.setWindowed(1280, 720);
                    WATCH.restart();
                });
        // a pack that keeps its exposure in a buffer of the window's size begins it again, and bright effects wait for it
        untilInside(s, "in a window of another size (" + name + ")");
        s.step("watch (" + name + ")", ctx -> WATCH.restart())
                .frames(10)
                .screenshot("fxpack_small_" + name)
                .check("effects stay inside in a window of another size (" + name + ")", ctx -> {
                    ctx.log("%s: %d of %d frames inside at %dx%d".formatted(name, WATCH.inside, WATCH.frames,
                            ctx.mc().getWindow().getWidth(), ctx.mc().getWindow().getHeight()));
                    return WATCH.inside == WATCH.frames && WATCH.frames > 0;
                })
                .step("back (" + name + ")", ctx -> {
                    ctx.mc().getWindow().setWindowed(ctx.<Integer>get("width"), ctx.<Integer>get("height"));
                    stop();
                    time(ctx, 18000);
                });
        IrisPackSceneScenario.settle(s, name + " by night", 5_000);
        both(s, "smoke", name, ADAPTED_MILLIS, IrisFxInPackScenario::smoke);
        s.step("light the wall (" + name + ")", ctx -> light())
                .frames(40)
                .screenshot("fxpack_lit_" + name);
        both(s, "litsmoke", name, IrisFxInPackScenario::litSmoke);
        both(s, "litbehind", name, ADAPTED_MILLIS, () -> pane(false));
        both(s, "litpane", name, ADAPTED_MILLIS, () -> pane(true));
        both(s, "lithalf", name, ADAPTED_MILLIS, IrisFxInPackScenario::halfPane);
        s.check("a pane shows the light on what is behind it (" + name + ")", ctx -> showsLight(ctx, name, "litpane", "litbehind"))
                .check("and a faint one does not add it twice (" + name + ")", ctx -> showsLight(ctx, name, "lithalf", "litbehind"))
                .check("nor spoils the colour of the wall (" + name + ")", ctx -> {
                    double other = load(ctx, "fxpack_lithalf_in_" + name).outside(load(ctx, "fxpack_litpane_in_" + name),
                            load(ctx, "fxpack_litbehind_in_" + name), 16, 15, square(PANE, 1.9));
                    ctx.log("%s: %.3f of the faint pane is neither the wall nor the pane".formatted(name, other));
                    return other < 0.06;
                })
                .step("fog before the wall (" + name + ")", ctx -> PhotonLights.addFog(FOG.at(
                        origin.getX() + 0.5, origin.getY() + 3, origin.getZ() + 9.5)));
        both(s, "foggy", name, ADAPTED_MILLIS, () -> pane(false));
        both(s, "foggypane", name, ADAPTED_MILLIS, () -> pane(true));
        s.check("a pane shows the wall as dark as fog makes it (" + name + ")", ctx -> {
                    double clear = load(ctx, "fxpack_litbehind_over_" + name).mean(square(LAMP, 0.4))[1];
                    double foggy = load(ctx, "fxpack_foggy_over_" + name).mean(square(LAMP, 0.4))[1];
                    ctx.log("%s: the wall is at %.0f, and at %.0f behind the fog".formatted(name, clear, foggy));
                    return foggy < clear - 25 && showsLight(ctx, name, "foggypane", "foggy");
                })
                .step("the light alone (" + name + ")", ctx -> PhotonLights.removeFog(FOG));
        both(s, "litedge", name, IrisFxInPackScenario::stop);
        both(s, "lithaze", name, IrisFxInPackScenario::hazeAtEdge);
        s.check("the light bends with the wall it is on (" + name + ")", ctx -> bendsLight(ctx, name));
        s.step("dark again (" + name + ")", ctx -> {
                    PhotonLights.remove(LIGHT);
                    stop();
                })
                .check("it falls on smoke that takes it, waiting for the scene to be read (" + name + ")", ctx -> {
                    double in = load(ctx, "fxpack_litsmoke_in_" + name).mean(square(SMOKE, 0.4))[1]
                            - load(ctx, "fxpack_smoke_in_" + name).mean(square(SMOKE, 0.4))[1];
                    double over = load(ctx, "fxpack_litsmoke_over_" + name).mean(square(SMOKE, 0.4))[1]
                            - load(ctx, "fxpack_smoke_over_" + name).mean(square(SMOKE, 0.4))[1];
                    ctx.log("%s: smoke that takes the light gets %.0f brighter inside and %.0f over the frame".formatted(name, in, over));
                    return in > 10 && over > 10;
                })
                .check("the light falls on the wall and not on the smoke before it (" + name + ")", ctx -> {
                    var dark = load(ctx, "fxpack_smoke_in_" + name);
                    var lit = load(ctx, "fxpack_lit_" + name);
                    double wall = lit.mean(square(LAMP, 0.4))[1] - dark.mean(square(LAMP, 0.4))[1];
                    double smoke = lit.mean(square(SMOKE, 0.4))[1] - dark.mean(square(SMOKE, 0.4))[1];
                    ctx.log("%s: the wall gets %.0f brighter, the smoke %.0f".formatted(name, wall, smoke));
                    return wall > 25 && smoke < wall / 4;
                })
                // long enough to fall asleep
                .frames(140)
                .step("after a pause (" + name + ")", ctx -> {
                    scene();
                    WATCH.restart();
                });
        untilInside(s, "after a pause (" + name + ")");
    }

    private static void both(ScenarioBuilder s, String what, String name, Runnable start) {
        both(s, what, name, 0, start);
    }

    /** The same effects inside the pack's picture and over the finished frame. */
    private static void both(ScenarioBuilder s, String what, String name, long millis, Runnable start) {
        s.step(what + " (" + name + ")", ctx -> {
            inPack(true);
            start.run();
        }).frames(40);
        untilWhole(s, what);
        IrisPackSceneScenario.settle(s, what, millis);
        s.screenshot("fxpack_" + what + "_in_" + name)
                .step(what + " over the finished frame (" + name + ")", ctx -> inPack(false))
                .frames(30);
        IrisPackSceneScenario.settle(s, what + " over the finished frame", millis);
        s.screenshot("fxpack_" + what + "_over_" + name)
                .step("no more " + what + " (" + name + ")", ctx -> inPack(true));
    }

    /** What was over the finished frame goes in bit by bit, unless it covers too much to go in at all. */
    private static void untilWhole(ScenarioBuilder s, String what) {
        long[] until = {0};
        s.step("until all of it is inside, " + what, ctx -> {
            if (until[0] == 0) until[0] = Util.getMillis() + MOVE_WAIT_MILLIS;
            var status = String.valueOf(IrisCompat.packSceneStatus());
            boolean isMoving = status.startsWith("not yet") || status.contains("over the finished frame");
            if (isMoving && Util.getMillis() < until[0]) ctx.repeat(what);
        });
    }

    private static void untilInside(ScenarioBuilder s, String when) {
        long[] began = {0};
        s.step("until they are inside, " + when, ctx -> {
            if (began[0] == 0) began[0] = Util.getMillis();
            boolean refused = String.valueOf(IrisCompat.packSceneStatus()).startsWith("not possible");
            if (!WATCH.isInsideToStay() && !refused && Util.getMillis() - began[0] < READY_WAIT_MILLIS) {
                ctx.repeat(when);
                return;
            }
            ctx.log("%s: inside from frame %d on, after %d ms; %s".formatted(when, WATCH.insideSince, Util.getMillis() - began[0],
                    IrisCompat.packSceneStatus()));
        });
    }

    private static void time(TestContext ctx, long time) {
        var server = ctx.mc().getSingleplayerServer();
        server.execute(() -> server.overworld().setDayTime(time));
    }

    static void inPack(boolean inside) {
        LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, inside);
    }

    // ---- the effects

    private static KilaMaterial unlit() {
        var material = new KilaMaterial();
        material.worldLight = false;
        material.fog = false;
        material.main.texture.texture = KilaTextures.WHITE;
        return material;
    }

    private static Vec3 colourAt(int i) {
        return new Vec3(2 * i - 3.5, ROW, FAR);
    }

    static void at(BlockPos at) {
        origin = at;
    }

    static void scene() {
        stop();
        for (int i = 0; i < COLOURS.length; i++) quad(colourAt(i), 1, COLOURS[i], unlit());
        quad(EDGE, 2, 0xFFE6CC33, unlit());
        var deep = unlit();
        deep.depthWrite = true;
        quad(DEEP, 1, 0xFF808080, deep);
        var soft = unlit();
        soft.depth.setEnable(true);
        soft.depth.soft = true;
        soft.depth.distance = 1;
        quad(SOFT, 2, 0xFFCC4DCC, soft);
    }

    private static void haze() {
        scene();
        stackedHaze(new Vec3(1, 3.4, 4));
    }

    /** Where the wall, which the light falls on, is seen past the pillar, which it does not reach. */
    private static void hazeAtEdge() {
        stop();
        stackedHaze(HAZE);
    }

    /** Held still, so captures compare. */
    private static void stackedHaze(Vec3 at) {
        var material = unlit();
        material.screenDistortion.setEnable(true);
        material.screenDistortion.texture.noise(KilaTexture.Noise.GRADIENT, 3);
        material.screenDistortion.texture.scroll(0, 0);
        material.screenDistortion.strength.value = 0.06f;
        material.screenDistortion.stack = true;
        quad(at, 3, -1, material);
    }

    private static void glow() {
        stop();
        var material = unlit();
        material.color = new HDRColor(1, 0.6f, 0.2f, 1, 6);
        quad(DEEP, 1, -1, material);
    }

    private static void smoke() {
        stop();
        quad(SMOKE, 1.5, 0xFF1A1A1A, unlit());
    }

    /** Reads the scene, with the effects behind it, and puts it out where it was. */
    private static KilaMaterial glass() {
        var material = unlit();
        material.screenDistortion.setEnable(true);
        material.screenDistortion.strength.value = 0;
        material.screenDistortion.stack = false;
        return material;
    }

    static void light() {
        PhotonLights.add(LIGHT.at(origin.getX() + 0.5 + LAMP.x, origin.getY() + 1 + LAMP.y, origin.getZ() + 0.5 + LAMP.z));
    }

    static void dark() {
        PhotonLights.remove(LIGHT);
    }

    static void pane(boolean there) {
        stop();
        quad(PANE.add(-0.8, 0, 1), 1, 0xFFCC1A1A, unlit());
        if (there) quad(PANE, 4, -1, glass());
    }

    private static void halfPane() {
        pane(false);
        quad(PANE, 4, 0x80FFFFFF, glass());
    }

    private static void outlinedPane() {
        pane(false);
        quad(PANE, 4, -1, glass(), config -> config.renderer.getCustomMask().setEnable(true));
        outlined = true;
    }

    /** The smoke, now one that takes the light, seen through the pane, which makes the whole layer wait. */
    private static void litSmoke() {
        stop();
        var material = unlit();
        material.lit.setEnable(true);
        quad(SMOKE, 1.5, 0xFF1A1A1A, material);
        quad(PANE, 4, -1, glass());
    }

    /** All over the corner of the picture the hand is in. */
    private static void behindHand() {
        stop();
        quad(new Vec3(-1.8, 1, 2.5), 4, 0xFF1A1ACC, unlit(), config -> config.renderer.setLayer(RendererSetting.Layer.Opaque));
    }

    /** A stream of bright squares to the left for each of the sizes. */
    private static void sparks() {
        stop();
        for (int i = 0; i < SPARKS.length; i++) {
            quad(sparkRow(i).add(-SPARK_WAY / 2, 0, 0), SPARKS[i], 0xFFFFE6B3, unlit(), config -> {
                config.setStartLifetime(NumberFunction.constant((float) (SPARK_WAY / SPARK_SPEED * 20)));
                config.setMaxParticles(100);
                config.emission.getBursts().clear();
                config.emission.setEmissionRate(NumberFunction.constant(0.5f));
                config.velocityOverLifetime.setEnable(true);
                config.velocityOverLifetime.setLinear(new NumberFunction3((float) SPARK_SPEED, 0f, 0f));
            });
        }
    }

    private static Vec3 sparkRow(int i) {
        return new Vec3(0, 1.4 + 0.7 * i, NEAR);
    }

    private static void quad(Vec3 at, double size, int argb, KilaMaterial material) {
        quad(at, size, argb, material, config -> {
        });
    }

    private static void quad(Vec3 at, double size, int argb, KilaMaterial material, Consumer<ParticleConfig> more) {
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setLooping(true);
        config.setDuration(20_000);
        config.setStartLifetime(NumberFunction.constant(20_000));
        config.setStartSpeed(NumberFunction.constant(0));
        config.setStartSize(new NumberFunction3(size / 2, size / 2, size / 2));
        config.setStartColor(NumberFunction.color(argb));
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
        more.accept(config);
        var fx = new FX();
        fx.getFxData().objects().add(emitter);
        var executor = new BlockEffectExecutor(fx, Minecraft.getInstance().level, origin.above());
        // from the middle of the block
        executor.setOffset(at.x, at.y - 0.5, at.z);
        executor.setAllowMulti(true);
        executor.start();
        EFFECTS.add(executor);
    }

    static void stop() {
        for (var executor : EFFECTS) {
            if (executor.getRuntime() != null) executor.getRuntime().destroy(true);
        }
        EFFECTS.clear();
    }

    // ---- the pictures

    private static ScreenshotCompare load(TestContext ctx, String name) {
        var picture = ScreenshotCompare.load(ctx, name);
        ctx.require("the capture exists (" + name + ")", picture != null);
        return picture;
    }

    private static Vector4f clip(Vec3 at) {
        var eye = VIEW.transform(new Vector4f((float) (origin.getX() + 0.5 + at.x - camera.x), (float) (origin.getY() + 1 + at.y - camera.y),
                (float) (origin.getZ() + 0.5 + at.z - camera.z), 1));
        return PROJECTION.transform(eye);
    }

    /** In pixels of the window, y down. */
    private static double[] onScreen(Vec3 at) {
        var clip = clip(at);
        var window = Minecraft.getInstance().getWindow();
        return new double[]{(clip.x / clip.w * 0.5 + 0.5) * window.getWidth(), (0.5 - clip.y / clip.w * 0.5) * window.getHeight()};
    }

    /** Around a place, {@code half} blocks at its distance each way. */
    private static ScreenshotCompare.Region square(Vec3 at, double half) {
        double[] middle = onScreen(at), corner = onScreen(at.add(half, half, 0));
        int across = (int) Math.abs(corner[0] - middle[0]);
        return new ScreenshotCompare.Region((int) middle[0] - across, (int) middle[1] - across, (int) middle[0] + across,
                (int) middle[1] + across);
    }

    /** Whether two of the scenes look the same within {@code half} blocks of the pane's middle, on both routes. */
    private static boolean alike(TestContext ctx, String name, String what, String as, double half) {
        boolean alike = true;
        for (var route : List.of("in", "over")) {
            var picture = load(ctx, "fxpack_" + what + "_" + route + "_" + name);
            var goal = load(ctx, "fxpack_" + as + "_" + route + "_" + name);
            var region = square(PANE, half);
            double[] is = picture.mean(region), was = goal.mean(region);
            double other = picture.diff(goal, 24, region).fraction();
            ctx.log("%s: the %s (%s) is off by %+.1f %+.1f %+.1f, and by more than 24 in %.3f of it".formatted(name, what, route,
                    is[0] - was[0], is[1] - was[1], is[2] - was[2], other));
            alike &= apart(is, was) < 4 && other < 0.03;
        }
        return alike;
    }

    /**
     * Whether the light on the wall is as bright in {@code what} as in {@code as}. Not to the last bit inside: what a pane
     * shows takes part in the pack's bloom and exposure, the light on the wall itself does not.
     */
    private static boolean showsLight(TestContext ctx, String name, String what, String as) {
        boolean shows = true;
        for (var route : List.of("in", "over")) {
            double shown = lightLeft(ctx, name, what, as, route, square(PANE, 1.9));
            double around = lightLeft(ctx, name, what, as, route, square(PANE.add(0, -2.5, 0), 0.3));
            ctx.log("%s: of the light on the wall %s (%s) shows %.0f%%, and the pack %.0f%% of that beside it".formatted(
                    name, what, route, 100 * shown, 100 * around));
            shows &= shown > 0.75 * Math.min(1, around) && shown < 1.3 * Math.max(1, around);
        }
        return shows;
    }

    private static double lightLeft(TestContext ctx, String name, String what, String of, String route, ScreenshotCompare.Region region) {
        double dark = brightness(ctx, "fxpack_smoke_" + route + "_" + name, region);
        return (brightness(ctx, "fxpack_" + what + "_" + route + "_" + name, region) - dark)
                / Math.max(brightness(ctx, "fxpack_" + of + "_" + route + "_" + name, region) - dark, 1);
    }

    private static double brightness(TestContext ctx, String picture, ScreenshotCompare.Region region) {
        return Arrays.stream(load(ctx, picture).mean(region)).limit(3).average().orElse(0);
    }

    private static boolean bendsLight(TestContext ctx, String name) {
        var region = square(HAZE, 1);
        double bent = load(ctx, "fxpack_lithaze_over_" + name).diff(load(ctx, "fxpack_litedge_over_" + name), 16, region).fraction();
        double apart = load(ctx, "fxpack_lithaze_in_" + name).diff(load(ctx, "fxpack_lithaze_over_" + name), 24, region).fraction();
        double before = load(ctx, "fxpack_litedge_in_" + name).diff(load(ctx, "fxpack_litedge_over_" + name), 24, region).fraction();
        ctx.log("%s: the haze changes %.3f of the pixels at the lit edge, inside and outside differ in %.3f, and in %.3f without it"
                .formatted(name, bent, apart, before));
        return bent > 0.05 && apart < before + bent / 8 + 0.01;
    }

    /** Whether the hand looks as it does without the effect that would cover it, on both routes. */
    private static boolean handHides(TestContext ctx, String name) {
        var none = load(ctx, "fxpack_none_" + name);
        var hand = load(ctx, "fxpack_hand_" + name);
        var effect = load(ctx, "fxpack_nohand_" + name);
        var window = ctx.mc().getWindow();
        boolean hides = true;
        for (var route : List.of("in", "over")) {
            var both = load(ctx, "fxpack_behindhand_" + route + "_" + name);
            int ofHand = 0, seen = 0;
            for (int y = window.getHeight() / 2; y < window.getHeight() * 9 / 10; y++) {
                for (int x = window.getWidth() * 6 / 10; x < window.getWidth(); x++) {
                    if (apart(hand, none, x, y) < 40 || apart(hand, effect, x, y) < 40) continue;
                    ofHand++;
                    if (apart(both, hand, x, y) < apart(both, effect, x, y)) seen++;
                }
            }
            ctx.log("%s: of %d pixels of the hand before the effect (%s) %d show".formatted(name, ofHand, route, seen));
            hides &= ofHand > 2000 && seen > ofHand * 0.9;
        }
        return hides;
    }

    private static int apart(ScreenshotCompare a, ScreenshotCompare b, int x, int y) {
        int one = a.rgb(x, y), other = b.rgb(x, y), most = 0;
        for (int shift = 0; shift < 24; shift += 8) most = Math.max(most, Math.abs((one >> shift & 0xFF) - (other >> shift & 0xFF)));
        return most;
    }

    private static double apart(double[] a, double[] b) {
        return Math.max(Math.abs(a[0] - b[0]), Math.max(Math.abs(a[1] - b[1]), Math.abs(a[2] - b[2])));
    }

    private static boolean compare(TestContext ctx, String name) {
        var inside = load(ctx, "fxpack_in_" + name);
        var over = load(ctx, "fxpack_over_" + name);
        var missed = load(ctx, "fxpack_missed_" + name);
        double[] errors = new double[COLOURS.length];
        double worstMissed = 0;
        var all = new StringBuilder();
        for (int i = 0; i < COLOURS.length; i++) {
            var region = square(colourAt(i), 0.3);
            double[] is = inside.mean(region), goal = over.mean(region);
            errors[i] = apart(is, goal);
            worstMissed = Math.max(worstMissed, apart(missed.mean(region), goal));
            all.append(" %.0f (%+.0f %+.0f %+.0f)".formatted(errors[i], is[0] - goal[0], is[1] - goal[1], is[2] - goal[2]));
        }
        double[] sorted = errors.clone();
        Arrays.sort(sorted);
        double median = (sorted[2] + sorted[3]) / 2;
        double edgeIn = edge(inside), edgeOver = edge(over), edge = onScreen(PILLAR.add(1, 1.9, 1))[0];
        double[] softIn = soft(inside), softOver = soft(over);
        ctx.log(("%s: colours off by%s; a missed cut by %.0f; the pillar ends at %.0f, seen at %.0f inside and %.0f over; "
                + "the soft effect is there to %.2f at the floor and %.2f above it, over the frame %.2f and %.2f").formatted(name, all,
                worstMissed, edge, edgeIn, edgeOver, softIn[0], softIn[1], softOver[0], softOver[1]));
        // iris_pack_scene judges how close the colours come: some packs cannot show pure ones
        return median < 25 && sorted[sorted.length - 1] < 70 && worstMissed < 6 && Math.abs(edgeIn - edge) < 4
                && softIn[0] < 0.6 && softIn[1] > 0.8;
    }

    /** Where, from left to right, the bright effect gives way to the dark pillar before it. */
    private static double edge(ScreenshotCompare picture) {
        double[] at = onScreen(PILLAR.add(1, 1.9, 1));
        int y = (int) at[1], reach = 25;
        double bright = red(picture, (int) at[0] - reach, y), dark = red(picture, (int) at[0] + reach, y);
        for (int x = (int) at[0] - reach; bright > dark + 60 && x < at[0] + reach; x++) {
            if (red(picture, x, y) < (dark + bright) / 2) return x;
        }
        return -1;
    }

    /** What a row of sparks adds to the picture. */
    private static double light(ScreenshotCompare picture, ScreenshotCompare without, Vec3 row) {
        var region = rowRegion(row);
        double[] is = picture.mean(region), was = without.mean(region);
        return is[0] + is[1] + is[2] - was[0] - was[1] - was[2];
    }

    private static int brightest(ScreenshotCompare picture, Vec3 row) {
        var region = rowRegion(row);
        int most = 0;
        for (int y = region.top(); y < region.bottom(); y++) {
            for (int x = region.left(); x < region.right(); x++) most = Math.max(most, picture.rgb(x, y) >> 8 & 0xFF);
        }
        return most;
    }

    private static ScreenshotCompare.Region rowRegion(Vec3 row) {
        double[] middle = onScreen(row), corner = onScreen(row.add(-1.5, 0.2, 0));
        int across = (int) Math.abs(corner[0] - middle[0]), up = (int) Math.abs(corner[1] - middle[1]);
        return new ScreenshotCompare.Region((int) middle[0] - across, (int) middle[1] - up, (int) middle[0] + across, (int) middle[1] + up);
    }

    private static double red(ScreenshotCompare picture, int x, int y) {
        return picture.mean(new ScreenshotCompare.Region(x, y - 5, x + 1, y + 5))[0];
    }

    /** How much of the soft effect shows right above the floor and further up, 0 to 1. */
    private static double[] soft(ScreenshotCompare picture) {
        double[] full = picture.mean(square(SOFT.add(0, 0.75, 0), 0.1));
        double[] result = new double[2];
        for (int i = 0; i < 2; i++) {
            double height = i == 0 ? 0.05 : 0.6;
            var place = new Vec3(SOFT.x, height, SOFT.z);
            double[] is = picture.mean(square(place, 0.03));
            double[] behind = picture.mean(square(place.add(1.3, 0, 0), 0.03));
            result[i] = 1 - apart(is, full) / Math.max(apart(behind, full), 1);
        }
        return result;
    }
}
