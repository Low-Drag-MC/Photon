package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.compat.iris.IrisCompositeMode;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.PortalRole;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.render.FXCompositeMode;
import com.lowdragmc.photon.client.render.PhotonOit;
import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.lowdragmc.photon.client.render.PhotonWorldRenderState;
import com.lowdragmc.photon.client.render.StackedDistortion;
import com.lowdragmc.photon.client.render.portal.PortalPass;
import com.lowdragmc.photon.client.render.portal.PortalStencil;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.DebugPrimitiveRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntPredicate;

/**
 * Stencil portals in the world: a disc on the ground opens onto a red floor sunk under it, a magenta sheet above
 * it is cut where the disc is. Colours are told apart by hue, and only where the frame changed, so the grass, the
 * sky and the flowers never count. Runs on the plain path in both composite modes, then under the shader packs
 * found in {@code shaderpacks/}.
 * <p>
 * A LATE group draws in the deferred layer and a VANILLA one in place, and a group with one draw that stays in place
 * is held there whole ({@code PortalPass.route}) — watched where the portal phase begins
 * ({@link PortalPass#phaseObserver}), and the pictures must agree. A third party's render type, which Photon cannot
 * draw itself, is drawn by its own draw into the pass and clipped or opens a portal like Photon's own. A second group
 * draws with the very pipelines the first does: the stencil value is the pass's, no pipeline's. A stacked distortion
 * drawn as a portal's content bends the frame on its own, as 1.21 drew it, and only on its side of the opening. A
 * soft custom shader through the opening, native or legacy-depth, fades against the portal's depth, which holds what
 * the draws inside it wrote before it.
 */
@LDLRegisterClient(name = "stencil_portal", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class StencilPortalScenario implements UIScenario {
    private static final int LOAD_WAIT_FRAMES = 600;
    private static final int MIN_PIXELS = 2_000;
    private static final double MASK_HEIGHT = 0.05;
    private static final double COVER_HEIGHT = 0.3;
    private static final double PIT_HEIGHT = -1.5;
    private static final double FLOOR_HEIGHT = PIT_HEIGHT - 0.2;

    /** {@code *_PROBE}: a custom shader drawing its soft-particle fade as grey; {@code FLOOR}: solid, under the probe. */
    private enum Piece {
        MASK, PIT, SOFT_PIT, COVER, HAZE, NATIVE_PROBE, LEGACY_PROBE, FLOOR
    }

    /**
     * {@code mode}: its own composite mode, null for the round's; {@code foreign}: drawn by a third party's render type
     * ({@link ForeignMaterial}); {@code side}: blocks to the right of the effect's centre.
     */
    private record Part(Piece piece, @Nullable PortalRole role, @Nullable FXCompositeMode mode, boolean foreign,
                        String group, float side) {
        Part asForeign() {
            return new Part(piece, role, mode, true, group, side);
        }

        Part in(FXCompositeMode mode) {
            return new Part(piece, role, mode, foreign, group, side);
        }

        Part at(String group, float side) {
            return new Part(piece, role, mode, foreign, group, side);
        }
    }

    private record Round(String tag, FXCompositeMode mode, List<Part> parts) {
    }

    private record Setup(String tag, String pack, @Nullable IrisCompositeMode mode) {
    }

    private static Part part(Piece piece, @Nullable PortalRole role) {
        return new Part(piece, role, null, false, "pit", 0);
    }

    private static final float TWO_GROUPS_SIDE = 1.6f;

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
            // a group whose portal never opens: its outside is everywhere
            new Round("outside_alone", FXCompositeMode.LATE, List.of(part(Piece.COVER, PortalRole.OUTSIDE))),
            new Round("outside_inline", FXCompositeMode.VANILLA,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.COVER, PortalRole.OUTSIDE))),
            // the mask stays in place: so does the late sheet it cuts
            new Round("outside_mixed", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK).in(FXCompositeMode.VANILLA),
                            part(Piece.COVER, PortalRole.OUTSIDE))),
            new Round("cover_foreign", FXCompositeMode.VANILLA, List.of(part(Piece.COVER, null).asForeign())),
            new Round("cover_foreign_late", FXCompositeMode.LATE, List.of(part(Piece.COVER, null).asForeign())),
            new Round("inside_foreign", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.PIT, PortalRole.INSIDE).asForeign())),
            new Round("outside_foreign", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.COVER, PortalRole.OUTSIDE).asForeign())),
            new Round("mask_foreign_plain", FXCompositeMode.LATE, List.of(part(Piece.MASK, null).asForeign())),
            new Round("mask_foreign", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK).asForeign(), part(Piece.PIT, PortalRole.INSIDE))),
            new Round("inside_haze", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.HAZE, PortalRole.INSIDE))),
            new Round("outside_haze", FXCompositeMode.VANILLA,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.HAZE, PortalRole.OUTSIDE))),
            new Round("inside_two", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK).at("pit", -TWO_GROUPS_SIDE),
                            part(Piece.PIT, PortalRole.INSIDE).at("pit", -TWO_GROUPS_SIDE),
                            part(Piece.MASK, PortalRole.HIDDEN_MASK).at("pit2", TWO_GROUPS_SIDE),
                            part(Piece.PIT, PortalRole.INSIDE).at("pit2", TWO_GROUPS_SIDE))),
            new Round("probe_native", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.NATIVE_PROBE, PortalRole.INSIDE))),
            new Round("probe_legacy", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.LEGACY_PROBE, PortalRole.INSIDE))),
            new Round("probe_over_floor", FXCompositeMode.LATE,
                    List.of(part(Piece.MASK, PortalRole.HIDDEN_MASK), part(Piece.FLOOR, PortalRole.INSIDE),
                            part(Piece.NATIVE_PROBE, PortalRole.INSIDE))));

    private static final List<String> PACK_ROUNDS = List.of("mask_plain", "inside", "inside_soft", "cover_plain", "outside",
            "cover_foreign", "cover_foreign_late", "inside_foreign", "outside_foreign", "mask_foreign_plain",
            "mask_foreign", "inside_two");

    private static final List<Setup> SETUPS = List.of(
            new Setup("complementary_auto", "ComplementaryReimagined_r5.5.1.zip", null),
            new Setup("bsl_after", "BSL_v10.1.3.zip", IrisCompositeMode.AFTER_PACK),
            new Setup("bsl_auto", "BSL_v10.1.3.zip", null));

    private static final AtomicReference<Long> DAY_TIME = new AtomicReference<>();
    private static final AtomicReference<Boolean> DAYLIGHT = new AtomicReference<>(true);

    private static final IntPredicate RED = c -> red(c) > green(c) + 70 && red(c) > blue(c) + 70;
    private static final IntPredicate YELLOW = c -> red(c) > 110 && green(c) > 110 && blue(c) < Math.min(red(c), green(c)) - 60;
    private static final IntPredicate MAGENTA = c -> red(c) > 110 && blue(c) > 110 && green(c) < Math.min(red(c), blue(c)) - 60;

    /** The round drawing now, and what the plain path's rounds drew: where their portal phases ran, which pipelines. */
    private static volatile String current = "";
    private static final Map<String, Set<Boolean>> PHASES_IN_LAYER = new ConcurrentHashMap<>();
    private static final Map<String, Set<RenderPipeline>> DRAWN = new ConcurrentHashMap<>();
    /** The draws each round sent through the OIT passes, under improved transparency. */
    private static final Map<String, Integer> OIT_DRAWS = new ConcurrentHashMap<>();

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(600_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.server("pin the sun at noon", sc -> {
                    var level = sc.level();
                    DAY_TIME.set(TestClock.time(level));
                    DAYLIGHT.set(TestClock.advancing(level));
                    TestClock.setAdvancing(level, false);
                    TestClock.set(level, 6000);
                })
                .step("hide the gui", ctx -> HiddenGui.hide(ctx.mc()))
                .ticks(2)
                .waitUntil("noon reached the client", ctx -> ctx.mc().level != null
                        && Math.abs(TestClock.time(ctx.mc().level) % 24000 - 6000) < 40)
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
                .screenshot("portal_base")
                .step("watch the portal phases", ctx -> {
                    PHASES_IN_LAYER.clear();
                    DRAWN.clear();
                    PortalPass.phaseObserver = pass -> PHASES_IN_LAYER
                            .computeIfAbsent(current, k -> ConcurrentHashMap.newKeySet()).add(pass.layer());
                    PhotonWorldRenderState.drawObserver = (pipeline, records) -> DRAWN
                            .computeIfAbsent(current, k -> ConcurrentHashMap.newKeySet()).add(pipeline);
                });
        for (var round : ROUNDS) {
            s.step("start " + round.tag(), ctx -> start(ctx, round))
                    .frames(10)
                    .screenshot("portal_" + round.tag())
                    .step("stop " + round.tag(), StencilPortalScenario::stop);
        }
        s.step("stop watching", StencilPortalScenario::unwatch)
                .step("the pictures", ctx -> compare(ctx, ""));

        // the same rounds under improved transparency: only the plain sheet joins the OIT passes, the pictures match
        s.step("improved transparency on", ctx -> {
                    OIT_DRAWS.clear();
                    LightTestConfig.set(ctx.mc().options.chunkSectionFadeInTime(), 0.0);
                    LightTestConfig.set(PhotonConfig.INSTANCE.orderIndependentTransparency, true);
                    LightTestConfig.set(ctx.mc().options.improvedTransparency(), true);
                })
                .ticks(5)
                .waitUntil("sections compiled", ctx -> ctx.mc().levelRenderer.hasRenderedAllSections())
                .frames(20)
                .step("the level is drawn with order-independent transparency", ctx -> ctx.require(
                        "improved transparency is on", ctx.mc().gameRenderer.useImprovedTransparency()))
                .screenshot("portal_base_oit");
        for (var round : ROUNDS) {
            s.step("start " + round.tag() + " oit", ctx -> start(ctx, round))
                    .frames(10)
                    .step("count " + round.tag() + " oit", ctx -> OIT_DRAWS.put(round.tag(), PhotonOit.drawsLastFrame()))
                    .screenshot("portal_" + round.tag() + "_oit")
                    .step("stop " + round.tag() + " oit", StencilPortalScenario::stop);
        }
        s.step("the pictures (oit)", ctx -> {
                    compare(ctx, "_oit");
                    compareOit(ctx);
                })
                .step("improved transparency off",
                        ctx -> LightTestConfig.set(ctx.mc().options.improvedTransparency(), false))
                .ticks(5)
                .waitUntil("sections compiled again", ctx -> ctx.mc().levelRenderer.hasRenderedAllSections())
                .frames(PortalStencil.IDLE_FRAMES + 10)
                .step("the portal buffers are freed once no phase uses them", ctx -> ctx.check(
                        "no size holds portal buffers", PortalStencil.heldSizes() == 0, 0, PortalStencil.heldSizes()));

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
                    // a pack's first frames compile its programs, seconds apiece headless
                    .timeoutMs(120_000)
                    .frames(120)
                    .screenshot("portal_base_" + setup.tag());
            for (var round : ROUNDS) {
                if (!PACK_ROUNDS.contains(round.tag())) continue;
                s.step("start " + round.tag() + " " + setup.tag(), ctx -> start(ctx, round))
                        .timeoutMs(30_000)
                        .frames(20)
                        .screenshot("portal_" + round.tag() + "_" + setup.tag())
                        .step("stop " + round.tag() + " " + setup.tag(), StencilPortalScenario::stop);
            }
            s.step("the pictures (" + setup.tag() + ")", ctx -> compare(ctx, "_" + setup.tag()));
        }

        s.teardown("stop any effect", StencilPortalScenario::stop)
                .teardown("stop watching", StencilPortalScenario::unwatch)
                .teardown("restore", ctx -> {
                    HiddenGui.restore(ctx.mc());
                    var player = ctx.mc().player;
                    if (player != null) player.setXRot(0);
                    IrisCompat.setModeOverride(null);
                    LightTestConfig.restore();
                })
                .teardownServer("let the sun move again", sc -> {
                    if (DAY_TIME.get() == null) return;
                    TestClock.set(sc.level(), DAY_TIME.get());
                    TestClock.setAdvancing(sc.level(), DAYLIGHT.get());
                    DAY_TIME.set(null);
                });
    }

    // ---- effects -----------------------------------------------------------------------------------

    private static void unwatch(TestContext ctx) {
        PortalPass.phaseObserver = null;
        PhotonWorldRenderState.drawObserver = null;
        current = "";
    }

    private static void start(TestContext ctx, Round round) {
        stop(ctx);
        current = round.tag();
        var player = ctx.requirePlayer();
        var right = player.getDirection().getClockWise().getUnitVec3i();
        var fx = new FX();
        for (var part : round.parts()) {
            var side = new Vector3f(right.getX(), right.getY(), right.getZ()).mul(part.side());
            fx.getFxData().objects().add(emitter(part, part.mode() == null ? round.mode() : part.mode(), side));
        }
        var pos = player.blockPosition().relative(player.getDirection(), 3);
        var executor = new BlockEffectExecutor(fx, player.level(), pos);
        executor.setOffset(0.5, 0, 0.5);
        executor.setAllowMulti(false);
        executor.start();
        ctx.put("executor", executor);
        ctx.check("the effect started (" + round.tag() + ")", executor.getRuntime() != null, "a runtime", "null");
    }

    private static ParticleEmitter emitter(Part part, FXCompositeMode mode, Vector3f side) {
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
            case HAZE -> {
                material.main.texture.texture = KilaTextures.WHITE;
                material.color = new HDRColor(1f, 0.3f, 0.6f, 1f, 1f);
                var screen = material.screenDistortion;
                screen.setEnable(true);
                screen.stack = true;
                screen.chromatic = 0.5f;
                screen.texture.texture = KilaTextures.WHITE;
                screen.strength.value = 0.05f;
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
                if (part.piece() == Piece.FLOOR) {
                    material.blend = BlendMode.Preset.OPAQUE;
                    material.depthWrite = true;
                }
                size = 24;
                height = part.piece() == Piece.FLOOR ? FLOOR_HEIGHT : PIT_HEIGHT;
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
        if (part.foreign()) {
            // a third party's render type sees the vertex colour alone: the material's colour, as the particles'
            config.setStartColor(NumberFunction.color(material.color.toARGB()));
            config.renderer.getMaterials().add(new MaterialSetting(new ForeignMaterial()));
        } else if (part.piece() == Piece.NATIVE_PROBE || part.piece() == Piece.LEGACY_PROBE) {
            var shader = part.piece() == Piece.NATIVE_PROBE ? "devtest/soft_probe_native" : "devtest/soft_probe_legacy";
            var setting = new MaterialSetting(new CustomShaderMaterial(Photon.id(shader))).setCull(false);
            setting.getBlendMode().setEnableBlend(false);
            config.renderer.getMaterials().add(setting);
            // after the floor under it
            config.renderer.setOrderInLayer(1);
        } else {
            config.renderer.getMaterials().add(new MaterialSetting(material));
        }
        if (part.role() != null) {
            var portal = config.renderer.getPortal();
            portal.setEnable(true);
            portal.setRole(part.role());
            portal.setGroup(part.group());
        }
        emitter.transform().localPosition(new Vector3f(side).add(0, (float) height, 0));
        return emitter;
    }

    /**
     * A third party's material: its render type has no draw info, so Photon draws it as the type's own draw would
     * ({@code RenderType.prepare}), into Photon's target — position and vertex colour, blended translucent,
     * depth-tested and never written.
     */
    private static final class ForeignMaterial implements IMaterial {
        private static final Map<PrimitiveTopology, RenderType> TYPES = new ConcurrentHashMap<>();

        @Override
        public IGuiTexture preview() {
            return IGuiTexture.EMPTY;
        }

        @Override
        public RenderType getRenderType(MaterialSetting setting, PrimitiveTopology mode) {
            return TYPES.computeIfAbsent(mode, m -> RenderType.create("photon_uitest_foreign",
                    RenderSetup.nonOitBuilder(RenderPipelines.debugPrimitive(new RenderPipelines.DebugPrimitiveParameters(
                                    DebugPrimitiveRenderPipelineVariant.QUADS, null)).toBuilder()
                            .withLocation(Photon.id("pipeline/uitest_foreign_" + m.name().toLowerCase(Locale.ROOT)))
                            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                            .withCull(false)
                            .withVertexBinding(0, PhotonPipelines.PARTICLE_FORMAT)
                            .withPrimitiveTopology(m)
                            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
                            .build()).createRenderSetup()));
        }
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

        // a third party's render type: drawn into the pass in place and late, clipped and opening like Photon's own
        var foreignCover = select(capture(ctx, "cover_foreign" + suffix), base, region, MAGENTA, null);
        ctx.check("a third-party render type draws in place" + suffix, foreignCover.count > coverPlain.count * 8 / 10,
                "> " + coverPlain.count * 8 / 10 + " px", foreignCover.count + " px");
        var foreignLate = select(capture(ctx, "cover_foreign_late" + suffix), base, region, MAGENTA, null);
        ctx.check("and late" + suffix, foreignLate.count > coverPlain.count * 8 / 10,
                "> " + coverPlain.count * 8 / 10 + " px", foreignLate.count + " px");
        var insideForeign = select(capture(ctx, "inside_foreign" + suffix), base, region, RED, null);
        ctx.check("a third-party floor shows through the opening" + suffix,
                insideForeign.inside(opening) > opening.count * 7 / 10,
                "> " + opening.count * 7 / 10 + " px", insideForeign.inside(opening) + " px");
        int foreignStray = insideForeign.outside(around);
        ctx.check("and nowhere else" + suffix, foreignStray < opening.count / 20 + 20,
                "< " + (opening.count / 20 + 20) + " px", foreignStray + " px");
        var outsideForeign = select(capture(ctx, "outside_foreign" + suffix), base, region, MAGENTA, null);
        int foreignInOpening = outsideForeign.inside(opening);
        ctx.check("a third-party outside sheet is cut where the opening is" + suffix,
                foreignInOpening < opening.count / 20 + 20, "< " + (opening.count / 20 + 20) + " px",
                foreignInOpening + " px");
        int foreignRest = outsideForeign.outside(openingAround);
        int foreignRestPlain = foreignCover.outside(openingAround);
        ctx.check("and drawn everywhere else" + suffix, foreignRest > foreignRestPlain * 9 / 10,
                "> " + foreignRestPlain * 9 / 10 + " px", foreignRest + " px");
        var foreignDisc = select(capture(ctx, "mask_foreign_plain" + suffix), base, region, YELLOW, null);
        ctx.require("the third-party mask is on screen" + suffix, foreignDisc.count > MIN_PIXELS);
        var throughForeign = select(capture(ctx, "mask_foreign" + suffix), base, region, RED, null);
        ctx.check("a third-party mask opens its portal" + suffix, throughForeign.count > foreignDisc.count / 2,
                "> " + foreignDisc.count / 2 + " px", throughForeign.count + " px");
        int throughStray = throughForeign.outside(foreignDisc.grow(6));
        ctx.check("and nowhere else" + suffix, throughStray < foreignDisc.count / 20 + 20,
                "< " + (foreignDisc.count / 20 + 20) + " px", throughStray + " px");

        // two groups: two openings
        var two = select(capture(ctx, "inside_two" + suffix), base, region, RED, null);
        ctx.check("two groups open two portals" + suffix, two.count > opening.count * 3 / 2,
                "> " + opening.count * 3 / 2 + " px", two.count + " px");

        if (pack) return;
        var alone = select(capture(ctx, "outside_alone"), base, region, MAGENTA, null);
        ctx.check("an outside sheet whose portal never opens covers what a plain one does",
                alone.inside(coverPlain) > coverPlain.count * 9 / 10, "> " + coverPlain.count * 9 / 10 + " px",
                alone.inside(coverPlain) + " px");
        ctx.check("drawn unclipped", DRAWN.containsKey("outside_alone") && DRAWN.get("outside_alone").stream()
                        .noneMatch(p -> p.getLocation().getPath().contains("/form/portal_")),
                "no portal form", names(DRAWN.getOrDefault("outside_alone", Set.of())));
        for (var entry : DRAWN.entrySet()) {
            for (var pipeline : entry.getValue()) {
                var path = pipeline.getLocation().getPath();
                if (!path.contains("/form/portal_inside") && !path.contains("/form/portal_outside")) continue;
                var state = pipeline.getDepthStencilState();
                ctx.check("a clipped form tests the stencil (" + entry.getKey() + ")",
                        state != null && state.stencilTest() != null, "a stencil test", path);
            }
        }
        // a stacked distortion as a portal's content: bends the frame itself, on its side of the opening only
        var insideHaze = changedPixels(capture(ctx, "inside_haze"), base, region);
        ctx.check("a distortion through the opening bends what shows there", insideHaze.inside(opening) > opening.count / 2,
                "> " + opening.count / 2 + " px", insideHaze.inside(opening) + " px");
        int hazeStray = insideHaze.outside(around);
        ctx.check("and nowhere else", hazeStray < opening.count / 20 + 50, "< " + (opening.count / 20 + 50) + " px",
                hazeStray + " px");
        var outsideHaze = changedPixels(capture(ctx, "outside_haze"), base, region);
        int hazeInOpening = outsideHaze.inside(opening);
        ctx.check("a distortion around the opening leaves it alone", hazeInOpening < opening.count / 20 + 50,
                "< " + (opening.count / 20 + 50) + " px", hazeInOpening + " px");
        ctx.check("and bends around it", outsideHaze.outside(openingAround) > opening.count,
                "> " + opening.count + " px", outsideHaze.outside(openingAround) + " px");
        for (var round : List.of("inside_haze", "outside_haze")) {
            var drawn = DRAWN.getOrDefault(round, Set.of());
            var stacked = drawn.stream().filter(StackedDistortion::isStacked).toList();
            ctx.check("a portal's distortion does not stack (" + round + ")", !drawn.isEmpty() && stacked.isEmpty(),
                    "none stacked of " + names(drawn), names(Set.copyOf(stacked)));
        }

        var one = DRAWN.getOrDefault("inside", Set.of());
        var both = DRAWN.getOrDefault("inside_two", Set.of());
        // the stencil reference is part of a pipeline, so a second group adds its own id's
        // clipped forms of the very pipelines the first one draws with, and nothing else
        var expectedTwo = new TreeSet<String>();
        for (var pipeline : one) {
            expectedTwo.add(pipeline.getLocation().getPath());
            if (pipeline.getDepthStencilState() != null && pipeline.getDepthStencilState().stencilTest() != null
                    && pipeline.getDepthStencilState().stencilTest().front().reference() == 1) {
                expectedTwo.add(pipeline.getLocation().getPath().replaceFirst("_1$", "_2"));
            }
        }
        ctx.check("a second group draws the first one's pipelines, clipped by its own id", !one.isEmpty()
                        && expectedTwo.toString().equals(names(both)), expectedTwo.size() + " pipelines " + expectedTwo,
                both.size() + " pipelines " + names(both));
        ctx.check("a late portal group is drawn in the deferred layer",
                Set.of(true).equals(PHASES_IN_LAYER.get("inside")), "[true]", PHASES_IN_LAYER.get("inside"));
        ctx.check("a vanilla one in place",
                Set.of(false).equals(PHASES_IN_LAYER.get("inside_inline")), "[false]",
                PHASES_IN_LAYER.get("inside_inline"));
        ctx.check("a group with an in-place draw is held in place whole",
                Set.of(false).equals(PHASES_IN_LAYER.get("outside_mixed")), "[false]",
                PHASES_IN_LAYER.get("outside_mixed"));
        int mixedApart = capture(ctx, "outside_mixed").diff(capture(ctx, "outside_inline"), 24, region).count();
        ctx.check("and cuts the sheet as in place", mixedApart < opening.count / 20 + 50,
                "< " + (opening.count / 20 + 50) + " px", mixedApart + " px");
        ctx.check("a third-party content goes to the layer with its group",
                Set.of(true).equals(PHASES_IN_LAYER.get("inside_foreign")), "[true]",
                PHASES_IN_LAYER.get("inside_foreign"));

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

        // through the opening a soft draw fades against what lies behind it there: nothing, or a floor drawn earlier
        var core = opening.shrink(4);
        double nativeFade = meanGrey(capture(ctx, "probe_native"), core);
        ctx.check("a soft custom shader through the opening is not faded by the ground", nativeFade > 200, "> 200",
                nativeFade);
        double legacyFade = meanGrey(capture(ctx, "probe_legacy"), core);
        ctx.check("a legacy-depth one reads the portal's depth too", Math.abs(legacyFade - nativeFade) < 20,
                nativeFade + " ± 20", legacyFade);
        double floorFade = meanGrey(capture(ctx, "probe_over_floor"), core);
        ctx.check("one drawn after a solid floor inside the portal fades against that floor",
                floorFade < nativeFade - 30 && floorFade > 40, "40 < x < " + (nativeFade - 30), floorFade);
    }

    /** Under improved transparency: who joined the OIT passes, and that the portal opens where the classic one does. */
    private static void compareOit(TestContext ctx) {
        ctx.check("a plain sheet joins the OIT passes", OIT_DRAWS.getOrDefault("cover_plain", 0) > 0, "> 0",
                OIT_DRAWS.get("cover_plain"));
        for (var round : List.of("inside", "inside_soft", "outside", "outside_alone", "inside_two", "cover_foreign")) {
            ctx.check("a portal's or a third party's draws keep out of them (" + round + ")",
                    OIT_DRAWS.getOrDefault(round, -1) == 0, "0", OIT_DRAWS.get(round));
        }
        var window = ctx.mc().getWindow();
        var region = new ScreenshotCompare.Region(window.getWidth() / 8, window.getHeight() / 8,
                window.getWidth() * 7 / 8, window.getHeight() * 7 / 8);
        var classic = select(capture(ctx, "inside"), capture(ctx, "base"), region, RED, null);
        var oit = select(capture(ctx, "inside_oit"), capture(ctx, "base_oit"), region, RED, null);
        if (classic.count <= MIN_PIXELS) return;
        ctx.check("the portal opens where it does without improved transparency", oit.inside(classic) > classic.count * 8 / 10,
                "> " + classic.count * 8 / 10 + " px", oit.inside(classic) + " px");
        int stray = oit.outside(classic.grow(4));
        ctx.check("and no wider", stray < classic.count / 20 + 20, "< " + (classic.count / 20 + 20) + " px",
                stray + " px");
        var classicSheet = select(capture(ctx, "outside"), capture(ctx, "base"), region, MAGENTA, null);
        var oitSheet = select(capture(ctx, "outside_oit"), capture(ctx, "base_oit"), region, MAGENTA, null);
        ctx.check("an outside sheet covers what it does without", oitSheet.inside(classicSheet) > classicSheet.count * 9 / 10,
                "> " + classicSheet.count * 9 / 10 + " px", oitSheet.inside(classicSheet) + " px");
    }

    /** The probes draw their fade as grey. */
    private static double meanGrey(ScreenshotCompare shot, Pixels within) {
        long sum = 0;
        int n = 0;
        for (int y = 0; y < within.height; y++) {
            for (int x = 0; x < within.width; x++) {
                if (!within.has(x, y)) continue;
                sum += green(shot.rgb(x, y));
                n++;
            }
        }
        return n == 0 ? 0 : (double) sum / n;
    }

    private static String names(Set<RenderPipeline> pipelines) {
        var names = new TreeSet<String>();
        for (var pipeline : pipelines) names.add(pipeline.getLocation().getPath());
        return names.toString();
    }

    /** The pixels of {@code shot} in {@code region} that changed from {@code base}. */
    private static Pixels changedPixels(ScreenshotCompare shot, ScreenshotCompare base, ScreenshotCompare.Region region) {
        return select(shot, base, region, c -> true, null);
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

        /** The pixels whose whole neighbourhood of {@code radius} is set: the set without its rim. */
        Pixels shrink(int radius) {
            var shrunk = new Pixels(width, height);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (set[y * width + x] && covers(x, y, radius)) shrunk.set(x, y);
                }
            }
            return shrunk;
        }

        private boolean covers(int x, int y, int radius) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dx = -radius; dx <= radius; dx++) {
                    if (!has(x + dx, y + dy)) return false;
                }
            }
            return true;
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
