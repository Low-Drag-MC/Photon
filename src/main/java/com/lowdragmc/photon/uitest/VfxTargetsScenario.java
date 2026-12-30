package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.EntityEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Rotations;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Presets made after what others did with Niagara, each in a place like the one it was shown in. */
@LDLRegisterClient(name = "vfx_targets", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxTargetsScenario implements UIScenario {
    static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    /** {@code -Dphoton.vfx.targets=anemones,curtain} for some of them alone. */
    static final String WANTED = "photon.vfx.targets";
    static final int WIDE = 14, LONG = 30, HIGH = 14;

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(400_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        script(s, false);
    }

    /** A picture taken on the way must not stop a video. */
    static boolean filming;

    static void script(ScenarioBuilder s, boolean films) {
        filming = films;
        var pack = System.getProperty("photon.vfx.pack", "");
        s.step("what it costs", ctx -> VfxCost.listen());
        s.step("shader pack " + pack, ctx -> LightTestConfig.selectShaderPack(pack.isEmpty() ? null : pack)).ticks(pack.isEmpty() ? 0 : 100);
        var wanted = List.of(System.getProperty(WANTED, "").split(","));
        var scenes = new LinkedHashMap<String, Consumer<ScenarioBuilder>>() {
            @Override
            public Consumer<ScenarioBuilder> put(String name, Consumer<ScenarioBuilder> scene) {
                if (containsKey(name)) throw new IllegalArgumentException("Two scenes are called " + name);
                return super.put(name, scene);
            }
        };
        scenes.put("stones", VfxTargetsScenario::stones);
        scenes.put("lightning", VfxTargetsScenario::lightning);
        scenes.put("missiles", VfxTargetsScenario::missiles);
        scenes.put("lidar", VfxTargetsScenario::lidar);
        scenes.put("anemones", VfxTargetsScenario::anemones);
        scenes.put("curtain", VfxTargetsScenario::curtain);
        scenes.put("gommage", VfxTargetsScenario::gommage);
        scenes.put("ink", VfxTargetsScenario::ink);
        scenes.put("teleport", VfxTargetsScenario::teleport);
        scenes.put("afterimage", VfxTargetsScenario::afterimage);
        scenes.put("pond", VfxTargetsScenario::pond);
        scenes.put("mycelium", VfxTargetsScenario::mycelium);
        scenes.put("hologram", VfxTargetsScenario::hologram);
        scenes.put("wind", VfxTargetsScenario::wind);
        scenes.put("shore", VfxTargetsScenario::shore);
        scenes.put("rotor", VfxTargetsScenario::rotor);
        scenes.put("hammer", VfxTargetsScenario::hammer);
        VfxSwarmTargets.put(scenes);
        VfxBlastsTargets.put(scenes);
        scenes.put("jet", VfxTargetsScenario::jet);
        scenes.put("force_field", VfxTargetsScenario::forceField);
        scenes.put("floodgate", VfxTargetsScenario::floodgate);
        scenes.put("sand", VfxTargetsScenario::sand);
        VfxPiecesTargets.put(scenes);
        VfxMagicTargets.put(scenes);
        scenes.forEach((name, scene) -> {
            if (wanted.contains("") || wanted.contains(name)) scene.accept(s);
        });
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    VfxTest.clean();
                    LightTestConfig.restore();
                })
                .server("put the player back", sc -> {
                    clear(sc.level());
                    LightSite.release(sc.player());
                });
    }

    /** A video of its own when this runs as {@link VfxTargetsRecording}, nothing more than its steps otherwise. */
    static void film(ScenarioBuilder s, String name, Consumer<ScenarioBuilder> body) {
        s.take(name, options -> options.size(1920, 1080).cursor(false).noPoster(), take -> body.accept(take.hold(500)));
    }

    // ---- places ------------------------------------------------------------------------------

    static void clear(ServerLevel level) {
        var origin = ORIGIN.get();
        for (var entity : level.getEntitiesOfClass(Entity.class, new AABB(origin).inflate(48), entity -> !(entity instanceof ServerPlayer))) entity.discard();
        for (var pos : BlockPos.betweenClosed(origin.offset(-LONG, -1, -LONG), origin.offset(LONG, HIGH, LONG))) set(level, pos, Blocks.AIR.defaultBlockState());
    }

    static void set(ServerLevel level, BlockPos pos, BlockState state) {
        if (level.getBlockState(pos) != state) level.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }

    static void look(ServerPlayer player, Vec3 from, Vec3 at) {
        var way = at.subtract(from);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(player.serverLevel(), from.x, from.y - player.getEyeHeight(), from.z,
                (float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
    }

    /** The same at once and for every frame, for a camera that goes along with something. */
    static void stare(Vec3 from, Vec3 at) {
        var player = Minecraft.getInstance().player;
        var way = at.subtract(from);
        player.setPos(from.x, from.y - player.getEyeHeight(), from.z);
        player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        player.setXRot((float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
        player.setOldPosAndRot();
        player.setDeltaMovement(Vec3.ZERO);
    }

    /** What goes on every frame, or before every tick of the client. */
    @Nullable
    private static Runnable eachFrame, eachTick;
    private static boolean listens;

    private static void listen() {
        if (listens) return;
        listens = true;
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> {
            if (eachFrame != null) eachFrame.run();
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre event) -> {
            if (eachTick != null) eachTick.run();
        });
    }

    private static double clock(TestContext ctx) {
        if (VfxTest.isPlaying()) return VfxTest.playing().instance().clock();
        var instance = instance(ctx);
        return instance == null ? 0 : instance.clock();
    }

    /** Calls {@code how} with 0 to 1 for so many seconds of the effect, every frame: what is moved once a tick jerks in a video. */
    static void glides(ScenarioBuilder s, String name, float seconds, int pictures, Consumer<Float> how) {
        lasts(s, name, seconds, pictures, how, way -> eachFrame = way);
    }

    private static void lasts(ScenarioBuilder s, String name, float seconds, int pictures, Consumer<Float> how, Consumer<Runnable> when) {
        // some frames pass between two steps
        int parts = filming ? 1 : pictures;
        var began = new double[1];
        s.step(name + " begins", ctx -> {
            listen();
            began[0] = clock(ctx);
            when.accept(() -> how.accept(Math.min((float) (clock(ctx) - began[0]) / seconds, 1)));
        });
        for (int i = 1; i <= parts; i++) {
            float until = seconds * i / parts;
            s.timeoutMs(20_000).waitUntil(name + " " + i, ctx -> clock(ctx) - began[0] >= until);
            if (!filming) s.screenshot(name + "_%02d".formatted(i));
        }
        s.step(name + " ends", ctx -> {
            when.accept(null);
            how.accept(1f);
        });
    }

    /** Looks at it from there, which a video goes to and a picture has at once. */
    static void view(ScenarioBuilder s, String name, Vec3 from, Vec3 to) {
        if (!filming) {
            s.server(name, sc -> look(sc.player(), at(from.x, from.y, from.z), at(to.x, to.y, to.z)));
            return;
        }
        var was = new Vec3[2];
        s.step(name, ctx -> {
            was[0] = ctx.requirePlayer().getEyePosition();
            was[1] = was[0].add(ctx.requirePlayer().getLookAngle().scale(from.distanceTo(to)));
        });
        glides(s, name, 1.1f, 1, way -> {
            double eased = way * way * (3 - 2 * way);
            stare(was[0].lerp(at(from.x, from.y, from.z), eased), was[1].lerp(at(to.x, to.y, to.z), eased));
        });
    }

    /** Creatures walk along {@code way}, from 0 to 1 in so many seconds. The client alone moves them, once a tick, and draws them in between. */
    static void walks(ScenarioBuilder s, String name, float seconds, int pictures, Supplier<List<? extends LivingEntity>> who, Function<Float, Vec3> way) {
        lasts(s, name, seconds, pictures, part -> {
            var to = way.apply(part);
            for (var one : who.get()) {
                var ahead = to.subtract(one.position());
                float turn = ahead.horizontalDistanceSqr() < 1e-6 ? one.getYRot() : (float) Math.toDegrees(Math.atan2(-ahead.x, ahead.z));
                one.lerpTo(to.x, to.y, to.z, turn, 0, 1);
                one.lerpHeadTo(turn, 1);
            }
        }, tick -> eachTick = tick);
        s.server(name + " stays there", sc -> {
            var to = way.apply(1f);
            for (var one : who.get()) if (sc.level().getEntity(one.getId()) instanceof Mob mob) mob.moveTo(to.x, to.y, to.z, one.getYRot(), 0);
        });
    }

    static void walks(ScenarioBuilder s, String name, float seconds, int pictures, Function<Float, Vec3> way) {
        walks(s, name, seconds, pictures, () -> Minecraft.getInstance().level.getEntitiesOfClass(Mob.class, new AABB(ORIGIN.get()).inflate(48)), way);
    }

    static Vec3 at(double x, double y, double z) {
        return Vec3.atBottomCenterOf(ORIGIN.get()).add(x, y, z);
    }

    static void stand(ServerLevel level, EntityType<? extends Mob> type, double x, double z, float turn) {
        var mob = type.create(level);
        if (mob == null) return;
        var at = at(x, 0, z);
        mob.moveTo(at.x, at.y, at.z, turn, 0);
        mob.setYHeadRot(turn);
        mob.setYBodyRot(turn);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
    }

    static void build(ScenarioBuilder s, String name, Consumer<ServerLevel> build, Vec3 from, Vec3 to) {
        s.server(name, sc -> {
            ORIGIN.set(LightSite.claim(sc.player()).above(40));
            clear(sc.level());
            sc.level().setDayTime(18000);
            build.accept(sc.level());
            look(sc.player(), at(from.x, from.y, from.z), at(to.x, to.y, to.z));
        }).serverTicks(30).ticks(20).timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null
                && IntStream.range(-5, 0).anyMatch(y -> !ctx.level().getBlockState(ORIGIN.get().offset(0, y, 0)).isAir()));
    }

    // ---- 08 ----------------------------------------------------------------------------------

    private static void missiles(ScenarioBuilder s) {
        build(s, "an empty stage", level -> {
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ((x >> 1) + (z >> 1) & 1) == 0 ? Blocks.GRAY_CONCRETE.defaultBlockState() : Blocks.CYAN_TERRACOTTA.defaultBlockState());
            }
            for (int x = -8; x <= 8; x += 8) for (int z = -8; z <= 8; z += 8) {
                set(level, ORIGIN.get().offset(x, 9, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 13));
            }
            set(level, ORIGIN.get().above(), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 11));
            stand(level, EntityType.VILLAGER, 0.3, 0.2, 200);
        }, new Vec3(0, 1.6, 7.4), new Vec3(0, 3.1, 0));
        builds(s, "missile_swarm");
        film(s, "missiles", t -> {
            t.step("play the missiles", ctx -> {
                VfxTest.glError();
                VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("missile_swarm")));
            });
            for (var moment : new float[]{0.7f, 1f, 1.3f, 1.7f, 2.2f, 3f, 4.5f}) {
                t.waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                        .screenshot("missiles_%03.1f".formatted(moment));
            }
            t.hold(2500);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    static void builds(ScenarioBuilder s, String name) {
        s.step(name + " builds", ctx -> {
            long start = System.nanoTime();
            var problems = VFXPrograms.get(VFXPresets.path(name)).program().problems();
            ctx.check(name + " builds", problems.isEmpty(), List.of(), problems);
            ctx.log(name + " took " + (System.nanoTime() - start) / 1_000_000 + " ms to build");
        }).timeoutMs(60_000);
    }

    // ---- 34 ----------------------------------------------------------------------------------


    private static void hall(ServerLevel level, int half, int high, BlockState wall) {
        for (int x = -half; x <= half; x++) for (int z = -half; z <= half; z++) {
            set(level, ORIGIN.get().offset(x, -1, z), wall);
            set(level, ORIGIN.get().offset(x, high, z), wall);
        }
        for (int i = -half; i <= half; i++) for (int y = 0; y < high; y++) {
            for (var pos : new BlockPos[]{new BlockPos(i, y, -half), new BlockPos(-half, y, i), new BlockPos(half, y, i)}) set(level, ORIGIN.get().offset(pos), wall);
        }
        for (int x = -half; x <= half; x += 4) for (int z = -half; z <= half; z += 4) {
            set(level, ORIGIN.get().offset(x, high - 1, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 6));
        }
    }

    /** Someone walks through from one side to the other. */
    private static void crossed(ScenarioBuilder s, String name, double from, double to, double z) {
        s.ticks(60).screenshot(name + "_rests");
        walks(s, name + "_walk", 3.2f, 4, way -> at(from + (to - from) * way, 0, z));
        s.ticks(30).screenshot(name + "_after");
        s.step("stop", ctx -> VfxTest.stop());
    }

    private static void anemones(ScenarioBuilder s) {
        build(s, "a dark hall", level -> {
            hall(level, 7, 6, Blocks.BLACK_CONCRETE.defaultBlockState());
            set(level, ORIGIN.get().offset(0, 2, 2), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 13));
            stand(level, EntityType.VILLAGER, -4, 0, 90);
        }, new Vec3(0.2, 1.6, 3.3), new Vec3(-0.1, 0.7, 0));
        builds(s, "anemones");
        film(s, "anemones", t -> {
            t.step("play them", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("anemones"))));
            crossed(t, "anemones", -3, 3, -0.2);
        });
    }

    private static void curtain(ScenarioBuilder s) {
        build(s, "a darker one", level -> {
            hall(level, 7, 4, Blocks.BLACK_CONCRETE.defaultBlockState());
            stand(level, EntityType.VILLAGER, 0, -4, 0);
        }, new Vec3(0.4, 1.5, 4.3), new Vec3(0, 1.9, 0));
        builds(s, "strand_curtain");
        film(s, "curtain", t -> {
            t.step("play it", ctx -> VfxTest.play(ctx, ORIGIN.get().above(3), VfxTest.emitter(VFXPresets.path("strand_curtain"))));
            t.ticks(60).screenshot("curtain_rests");
            walks(t, "curtain_walk", 3.2f, 4, way -> at(Math.sin(-3 + way * 6) * 0.8, 0, -3 + way * 6));
            t.ticks(30).screenshot("curtain_after").step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 05 ----------------------------------------------------------------------------------

    private static void pond(ScenarioBuilder s) {
        build(s, "a plaza at noon", level -> {
            level.setDayTime(6000);
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ((x >> 1) + (z >> 1) & 1) == 0 ? Blocks.SMOOTH_STONE.defaultBlockState() : Blocks.POLISHED_ANDESITE.defaultBlockState());
            }
            stand(level, EntityType.VILLAGER, -2.5, 3, 150);
        }, new Vec3(-1.5, 4.6, 8.2), new Vec3(-0.3, 0, 0.6));
        builds(s, "pond");
        film(s, "pond", t -> {
            t.step("play it", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("pond"))));
            t.ticks(40).screenshot("pond_rests");
            walks(t, "pond_wade", 4, 4, way -> at(-2.5 + way * 5.1, 0, 3 - Math.sin(way * 3.2) * 2.6));
            t.ticks(60).screenshot("pond_after");
            view(t, "look along it", new Vec3(-4.5, 1.5, 5.5), new Vec3(1, 0.2, 0));
            t.ticks(6).screenshot("pond_low").hold(2000);
            t.server("a pillar", sc -> {
                for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) set(sc.level(), ORIGIN.get().offset(x, y, 1), Blocks.QUARTZ_PILLAR.defaultBlockState());
            }).ticks(60).screenshot("pond_pillar");
            t.hold(1500);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 45 ----------------------------------------------------------------------------------

    private static void mycelium(ScenarioBuilder s) {
        build(s, "a studio", level -> {
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), Blocks.SPRUCE_PLANKS.defaultBlockState());
                if (z == -2) for (int y = 0; y < 8; y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState());
            }
        }, new Vec3(0, 3.5, 3.9), new Vec3(0, 3.5, 0));
        builds(s, "mycelium");
        film(s, "mycelium", t -> {
            t.step("play it", ctx -> VfxTest.play(ctx, ORIGIN.get().above(3), VfxTest.emitter(VFXPresets.path("mycelium"))));
            for (var moment : new float[]{1.5f, 3f, 5f, 8f, 12f, 18f, 25f}) {
                t.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                        .screenshot("mycelium_%04.1f".formatted(moment));
            }
            view(t, "look closely", new Vec3(1.4, 3.2, 1.5), new Vec3(0.6, 3.2, 0));
            t.ticks(6).screenshot("mycelium_close");
            t.hold(2500);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 38 ----------------------------------------------------------------------------------

    private static void wind(ScenarioBuilder s) {
        build(s, "dunes in the evening", level -> {
            level.setDayTime(11200);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
                double tall = 2.2 * Math.sin(x * 0.17 + 1) * Math.cos(z * 0.13) * Mth.clamp((Math.hypot(x, z) - 7) * 0.12, 0, 1.6);
                for (int y = -2; y < Math.max(0, tall); y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.SMOOTH_SANDSTONE.defaultBlockState());
            }
            for (int y = 0; y < 3; y++) for (int x = 4; x < 7 - y / 2; x++) for (int z = -5; z < -2; z++) set(level, ORIGIN.get().offset(x, y, z), Blocks.STONE.defaultBlockState());
            stand(level, EntityType.VILLAGER, -6, 1, 270);
        }, new Vec3(-1, 4.2, 10.5), new Vec3(0.3, 0.2, 0));
        builds(s, "wind_field");
        film(s, "wind", t -> {
            t.step("play it", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("wind_field"))));
            t.ticks(80).screenshot("wind_breeze");
            walks(t, "wind_run", 2.4f, 3, way -> at(-6 + way * 10, 0, 1 + Math.sin(-6 + way * 10) * 0.6));
            t.ticks(10).screenshot("wind_wake");
            t.step("strike", ctx -> VfxTest.playing().send("slash", 1200, null, Map.of())).ticks(3).screenshot("wind_slash").ticks(8).screenshot("wind_slashed");
            t.ticks(40).step("blast", ctx -> VfxTest.playing().send("blast", 3000, null, Map.of())).ticks(4).screenshot("wind_blast04")
                    .ticks(6).screenshot("wind_blast10").ticks(12).screenshot("wind_blast22").ticks(30).screenshot("wind_after");
            t.step("show the wind", ctx -> {
                VfxTest.playing().getRuntime().setVariable("showWind", true);
                VfxTest.playing().send("blast", 3000, null, Map.of());
            }).ticks(6).screenshot("wind_shown06").ticks(10).screenshot("wind_shown16").hold(1500);
            view(t, "look along the ground", new Vec3(-5, 1.3, 5), new Vec3(1, 0.4, 0));
            t.step("hide it", ctx -> VfxTest.playing().getRuntime().setVariable("showWind", null)).ticks(40).screenshot("wind_low");
            t.hold(2000);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 04 ----------------------------------------------------------------------------------

    private static double shore(double x, double z) {
        return Mth.clamp(-0.4 + (x - 3 + 1.6 * Math.sin(z * 0.3)) * 0.3, -3.5, 2.5);
    }

    /** Where feet are there, without jumping from one step of the ground to the next. */
    private static Vec3 wade(double x, double z) {
        double high = 0;
        for (int i = -3; i <= 3; i++) high += Math.floor(shore(Math.floor(x + i * 0.12 + 0.5), Math.floor(z + 0.5)) * 2) / 14;
        return at(x, high, z);
    }

    private static void shore(ScenarioBuilder s) {
        build(s, "a cove", level -> {
            level.setDayTime(3500);
            for (int x = -16; x <= 18; x++) for (int z = -16; z <= 16; z++) {
                double tall = shore(x, z);
                int half = (int) Math.floor(tall * 2);
                for (int y = -5; y < Math.floorDiv(half, 2); y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.SMOOTH_SANDSTONE.defaultBlockState());
                if (Math.floorMod(half, 2) == 1) set(level, ORIGIN.get().offset(x, Math.floorDiv(half, 2), z), Blocks.SMOOTH_SANDSTONE_SLAB.defaultBlockState());
                double cliff = Math.max(Math.abs(z) - 12.5, -x - 12.5) * 2.4 + 1.2 * Math.sin(x * 0.7) + Math.sin(z * 0.9);
                for (int y = -4; y < Math.min(cliff, 5); y++) set(level, ORIGIN.get().offset(x, y, z), (x * 7 + y * 3 + z * 5 & 7) == 0 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.STONE.defaultBlockState());
            }
            int[][] rocks = {{-3, -5, 2, 1}, {1, 3, 1, 1}, {-7, 4, 2, 2}, {4, -4, 1, 2}};
            for (var rock : rocks) for (int x = 0; x < rock[2]; x++) for (int z = 0; z < rock[2]; z++) for (int y = -4; y < rock[3] - (x + z) / 2; y++) {
                set(level, ORIGIN.get().offset(rock[0] + x, y, rock[1] + z), (x + y + z & 1) == 0 ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : Blocks.STONE.defaultBlockState());
            }
            for (int y = -4; y < 2; y++) for (int z = -9; z <= -8; z++) set(level, ORIGIN.get().offset(-2, y, z), Blocks.STRIPPED_OAK_LOG.defaultBlockState());
            stand(level, EntityType.VILLAGER, 7, 1, 90);
        }, new Vec3(10.5, 4.6, 7.5), new Vec3(-2, -0.6, -1));
        builds(s, "sea_shore");
        film(s, "shore", t -> {
            t.step("play it", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("sea_shore"))));
            t.ticks(20).screenshot("shore_begins").ticks(100);
            for (int i = 0; i < 6; i++) t.ticks(14).screenshot("shore_waves" + i);
            walks(t, "shore_wade", 4.4f, 4, way -> wade(7 - way * 8.8, 1 + Math.sin(7 - way * 8.8) * 0.5));
            view(t, "look along the water", new Vec3(5.5, 1.5, 4.5), new Vec3(-4, -0.2, -3));
            for (int i = 0; i < 4; i++) t.ticks(14).screenshot("shore_low" + i);
            t.step("the tide rises", ctx -> VfxTest.playing().getRuntime().setVariable("tide", 0.9f));
            view(t, "look from above", new Vec3(9, 9, 9), new Vec3(-1, -1, -1));
            for (int i = 0; i < 3; i++) t.ticks(60).screenshot("shore_tide" + i);
            t.hold(1000);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 06 ----------------------------------------------------------------------------------

    private static void rotor(ScenarioBuilder s) {
        build(s, "a desert", level -> {
            level.setDayTime(2500);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
                double tall = 2.5 * Math.sin(x * 0.15 + 1) * Math.cos(z * 0.12) * Mth.clamp((Math.hypot(x, z) - 14) * 0.1, 0, 2);
                for (int y = -2; y < Math.max(0, tall); y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.ORANGE_TERRACOTTA.defaultBlockState());
            }
            var dark = Blocks.BLACK_CONCRETE.defaultBlockState();
            for (int x = -1; x <= 0; x++) for (int z = -1; z <= 2; z++) for (int y = 5; y < 7; y++) set(level, ORIGIN.get().offset(x, y, z), z == 2 ? Blocks.TINTED_GLASS.defaultBlockState() : dark);
            for (int z = -6; z < -1; z++) set(level, ORIGIN.get().offset(0, 6, z), dark);
            set(level, ORIGIN.get().offset(0, 7, -6), dark);
            for (int i = -5; i <= 5; i++) set(level, ORIGIN.get().offset(i, 7, 0), Blocks.BLACKSTONE_SLAB.defaultBlockState());
            stand(level, EntityType.VILLAGER, 6, 6, 60);
        }, new Vec3(12, 9, 15), new Vec3(0, 1.5, 0));
        builds(s, "rotor_wash");
        film(s, "rotor", t -> {
            t.step("play it", ctx -> VfxTest.play(ctx, ORIGIN.get().above(4), VfxTest.emitter(VFXPresets.path("rotor_wash"))));
            for (var moment : new float[]{0.6f, 1.5f, 3f, 5f}) {
                t.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                        .screenshot("rotor_%04.1f".formatted(moment));
            }
            view(t, "from the ground", new Vec3(9, 1.6, 9), new Vec3(0, 2.6, 0));
            t.ticks(20).screenshot("rotor_low").ticks(60).screenshot("rotor_low_later");
            t.hold(1500);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 49 ----------------------------------------------------------------------------------

    private static void hammer(ScenarioBuilder s) {
        build(s, "a plain at night", level -> {
            level.setDayTime(13900);
            for (int x = -LONG; x <= LONG; x += 4) for (int z = -LONG; z <= LONG; z += 4) {
                set(level, ORIGIN.get().offset(x, 3, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 6));
            }
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), (x * 13 + z * 7 + x * z & 7) < 2 ? Blocks.TUFF.defaultBlockState() : Blocks.DEEPSLATE.defaultBlockState());
            }
        }, new Vec3(0, 1.8, 13.5), new Vec3(0, 11, 0));
        builds(s, "hammer_strike");
        film(s, "hammer", t -> {
            t.step("play it", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("hammer_strike"))));
            for (var moment : new float[]{0.5f, 1.1f, 1.4f, 1.76f, 1.85f, 2.1f, 2.6f, 3.4f, 3.8f, 4.6f, 5.4f, 7f}) {
                t.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment);
                if (!filming) t.screenshot("hammer_%04.2f".formatted(moment));
                if (moment == 1.4f) t.server("from above", sc -> look(sc.player(), at(0, 6, 13.5), at(0, 2.6, 0)));
            }
            t.hold(2000);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 02 ----------------------------------------------------------------------------------

    private static void statue(ServerLevel level, double x, double z, float turn, boolean pushes) {
        var stand = EntityType.ARMOR_STAND.create(level);
        if (stand == null) return;
        var at = at(x, 0, z);
        stand.moveTo(at.x, at.y, at.z, turn, 0);
        stand.setYBodyRot(turn);
        stand.setYHeadRot(turn);
        stand.setShowArms(true);
        stand.setNoBasePlate(true);
        stand.setNoGravity(true);
        var worn = pushes ? new Item[]{Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS}
                : new Item[]{Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS};
        var slots = new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < 4; i++) stand.setItemSlot(slots[i], new ItemStack(worn[i]));
        stand.setRightArmPose(pushes ? new Rotations(-88, -8, 0) : new Rotations(-20, 0, 25));
        stand.setLeftArmPose(pushes ? new Rotations(-88, 8, 0) : new Rotations(-20, 0, -25));
        if (pushes) {
            stand.setRightLegPose(new Rotations(30, 0, 0));
            stand.setLeftLegPose(new Rotations(-30, 0, 0));
        }
        level.addFreshEntity(stand);
    }

    private static void jet(ScenarioBuilder s) {
        build(s, "a dark court", level -> {
            level.setDayTime(3200);
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), Blocks.BROWN_TERRACOTTA.defaultBlockState());
                if (x < -8) for (int y = 0; y < 9; y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.BLACK_CONCRETE.defaultBlockState());
            }
            statue(level, 0, -1, 0, true);
            statue(level, 0, 2.6, 180, false);
        }, new Vec3(4.6, 1.75, 2.9), new Vec3(0, 1.15, 2));
        builds(s, "water_jet");
        film(s, "jet", t -> {
            t.step("play it", ctx -> VfxTest.play(ctx, ORIGIN.get().above(), VfxTest.emitter(VFXPresets.path("water_jet"))));
            for (var moment : new float[]{0.2f, 0.4f, 0.7f, 1.1f, 1.6f, 2.2f, 3f, 4f}) {
                t.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                        .screenshot("jet_%04.2f".formatted(moment));
            }
            costs(t, "water_jet");
            t.hold(2000);
            t.step("stop", ctx -> VfxTest.stop());
        });
        VfxTest.ball(s, "a ball instead", 0.55f);
        s.server("no one there", sc -> sc.level().getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(9)).stream()
                .filter(stand -> stand.getZ() > ORIGIN.get().getZ() + 1).forEach(Entity::discard));
        film(s, "jet_ball", t -> {
            t.step("play it on the ball", ctx -> {
                var ball = VfxTest.solidBall(0.55f);
                ball.transform().position(new Vector3f(0, 0.1f, 2.4f));
                var shown = VfxTest.emitter(VfxTest.path("ball"));
                shown.transform().position(new Vector3f(0, 0.1f, 2.4f));
                VfxTest.play(ctx, ORIGIN.get().above(), VfxTest.emitter(VFXPresets.path("water_jet")), ball, shown);
            });
            t.ticks(30).screenshot("jet_ball_1").ticks(20).screenshot("jet_ball_2");
            t.hold(1000);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 01 ----------------------------------------------------------------------------------

    private static void forceField(ScenarioBuilder s) {
        build(s, "a canyon", level -> {
            level.setDayTime(2600);
            var rocks = new BlockState[]{Blocks.TERRACOTTA.defaultBlockState(), Blocks.ORANGE_TERRACOTTA.defaultBlockState(), Blocks.RED_SANDSTONE.defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState()};
            for (int x = -16; x <= 16; x++) for (int z = -20; z <= 20; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), Blocks.BROWN_TERRACOTTA.defaultBlockState());
                double bank = Math.abs(x) - 4.4 - 0.9 * Math.sin(z * 0.9 + (x > 0 ? 1.3 : 0)) - 0.5 * Math.sin(z * 2.3);
                int tall = bank < 0 ? 0 : (int) (1.6 + bank * 0.9 + Math.sin(z * 1.7 + x) * 0.8);
                for (int y = 0; y < Math.min(tall, 9); y++) set(level, ORIGIN.get().offset(x, y, z), rocks[(y + (z >> 2) & 3)]);
            }
            for (int x = -5; x <= 5; x++) for (int z = -9; z <= 14; z++) {
                if ((x * 7 + z * 13 + x * z * 3 & 15) == 0 && Math.hypot(x, z) > 2) set(level, ORIGIN.get().offset(x, 0, z), Blocks.RED_SANDSTONE_SLAB.defaultBlockState());
            }
            for (var rock : new int[][]{{-4, 4}, {4, -3}, {4, 5}}) for (int y = 0; y < 2; y++) set(level, ORIGIN.get().offset(rock[0], y, rock[1]), rocks[2]);
            statue(level, 0, 0, 200, true);
        }, new Vec3(4, 8, 7.5), new Vec3(-0.3, 0, -0.4));
        builds(s, "force_field");
        film(s, "force_field", t -> {
            t.step("play it", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("force_field"))));
            for (var moment : new float[]{0.6f, 1.2f, 2f, 3f, 5f, 6f}) {
                t.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                        .screenshot("force_field_%04.2f".formatted(moment));
            }
            costs(t, "force_field");
            for (int i = 0; i < 12; i++) t.ticks(2).screenshot("force_field_close_%02d".formatted(i));
            view(t, "from close by", new Vec3(2.8, 1.9, 5.2), new Vec3(-0.6, 0.2, 0));
            t.ticks(15).screenshot("force_field_near").ticks(5).screenshot("force_field_nearer");
            view(t, "from above", new Vec3(4, 8, 7.5), new Vec3(-0.3, 0, -0.4));
            t.ticks(10);
            t.step("by its speed", ctx -> VfxTest.playing().getRuntime().setVariable("showSpeed", true)).ticks(20).screenshot("force_field_speed");
            t.hold(1500);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 03 ----------------------------------------------------------------------------------

    private static double hollow(double x, double z, double atX, double atZ, double wide, double deep) {
        return Math.hypot((x - atX) / wide, (z - atZ) / deep) - 1;
    }

    /** How high the ground is where a creek goes down from one pool to the next, around a rock. */
    private static int creek(int x, int z) {
        double wobble = 0.12 * Math.sin(x * 1.7 + z * 0.8) + 0.1 * Math.sin(z * 1.9 - x);
        if (Math.hypot(x, z - 6) < 1.9) return z < 7 ? 6 : 5;
        if (Math.hypot(x + 1.5, z - 12.5) < 1.2) return 2;
        if (z > 11 && Math.abs(x - 4.5 - (z - 12) * 0.5) < 1.6) return 0;
        if (hollow(x, z, 0, 10.5, 6.5, 4) + wobble < 0 && z > 7) return 1;
        if (hollow(x, z, 0, 3, 5.4, 4.2) + wobble < 0 || z > 3 && z < 8 && Math.abs(x) < 4.4) return 4;
        return (int) Math.max(z > 14 ? 2 : 3, Math.min(6, 15 - z) + wobble * 3);
    }

    private static void floodgate(ScenarioBuilder s) {
        build(s, "a creek", level -> {
            level.setDayTime(3500);
            var sides = new BlockState[]{Blocks.DIRT.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState(), Blocks.COARSE_DIRT.defaultBlockState(), Blocks.ROOTED_DIRT.defaultBlockState()};
            for (int x = -14; x <= 14; x++) for (int z = -3; z <= 18; z++) {
                int tall = creek(x, z);
                for (int y = -1; y < tall; y++) set(level, ORIGIN.get().offset(x, y, z), sides[(x * 5 + y * 3 + z * 7 & 7) % 4]);
                if (tall > 2 && tall != 4) {
                    set(level, ORIGIN.get().offset(x, tall, z), Blocks.GRASS_BLOCK.defaultBlockState());
                    if ((x * 11 + z * 5 & 7) == 0) set(level, ORIGIN.get().offset(x, tall + 1, z), Blocks.SHORT_GRASS.defaultBlockState());
                }
            }
            for (int x = -5; x <= 5; x++) for (int y = 0; y < 12; y++) {
                boolean open = Math.abs(x) <= 1 && y >= 6 && y <= 7;
                set(level, ORIGIN.get().offset(x, y, -1), open ? Blocks.AIR.defaultBlockState() : Math.abs(x) <= 2 ? Blocks.SPRUCE_PLANKS.defaultBlockState() : Blocks.MOSSY_STONE_BRICKS.defaultBlockState());
            }
            statue(level, 1.6, 10.3, 160, false);
            for (var stand : level.getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(20))) stand.setPos(stand.getX(), stand.getY() + 1, stand.getZ());
        }, new Vec3(0.6, 7.6, 17), new Vec3(0, 2.4, 7));
        builds(s, "floodgate");
        film(s, "floodgate", t -> {
            t.step("play it", ctx -> VfxTest.play(ctx, ORIGIN.get().above(6), VfxTest.emitter(VFXPresets.path("floodgate"))));
            for (var moment : new float[]{1f, 2f, 3.5f, 6f, 9f}) {
                t.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                        .screenshot("floodgate_%04.2f".formatted(moment));
            }
            costs(t, "floodgate");
            for (int i = 0; i < 12; i++) t.ticks(2).screenshot("floodgate_close_%02d".formatted(i));
            view(t, "from close by", new Vec3(2.5, 4.4, 14), new Vec3(-0.2, 2.4, 6));
            t.ticks(15).screenshot("floodgate_near");
            view(t, "from above", new Vec3(6, 14, 16), new Vec3(0.6, 1.5, 6.5));
            t.ticks(15).screenshot("floodgate_above");
            t.hold(1500);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 39 ----------------------------------------------------------------------------------

    private static void sand(ScenarioBuilder s) {
        var playing = new AtomicReference<BlockEffectExecutor>();
        build(s, "a tiled floor", level -> {
            level.setDayTime(1100);
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ((x >> 1) + (z >> 1) & 1) == 0 ? Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState() : Blocks.SMOOTH_STONE.defaultBlockState());
            }
            stand(level, EntityType.IRON_GOLEM, 7, 0.9, 90);
        }, new Vec3(2.4, 2.7, 5.4), new Vec3(-0.5, 0, 0));
        VfxTest.ball(s, "a ball", 0.5f);
        builds(s, "sand");
        film(s, "sand", t -> {
            t.step("play it", ctx -> {
                var ball = VfxTest.solidBall(0.5f);
                var shown = VfxTest.emitter(VfxTest.path("ball"));
                for (var one : new IFXObject[]{ball, shown}) {
                    one.setName("ball");
                    one.transform().position(new Vector3f(1.6f, 0.05f, -5));
                }
                playing.set(VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("sand")), ball, shown));
            });
            for (var moment : new float[]{0.4f, 1.2f, 3f, 5f}) {
                t.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                        .screenshot("sand_%04.2f".formatted(moment));
            }
            costs(t, "sand");
            walks(t, "sand_close", 5.5f, 12, way -> at(5.2 - way * 10, 0, 0.9));
            glides(t, "sand_roll", 1.8f, 4, way -> playing.get().getRuntime().objects.values().stream().filter(one -> "ball".equals(one.getName()))
                    .forEach(one -> one.transform().localPosition(new Vector3f(1.6f, 0.05f, -5 + way * 10.5f))));
            view(t, "from close by", new Vec3(-0.6, 1.7, 2.9), new Vec3(-1.6, 0.4, -0.4));
            t.ticks(12).screenshot("sand_near");
            t.hold(1500);
            t.step("stop", ctx -> VfxTest.stop()).ticks(10).screenshot("sand_stops");
        });
    }

    private static void costs(ScenarioBuilder s, String name) {
        s.step(name + " is measured", ctx -> VfxTest.playing().instance().setMeasured(true)).ticks(20).step(name + " costs", ctx -> {
            int index = 0;
            for (var system : VfxTest.playing().instance().systems()) {
                ctx.log("cost of %s: %.2f ms to move and %.2f ms to draw %d of emitter %d at %d frames a second".formatted(name, system.meter().simulation(),
                        system.meter().drawing(), system.alive(), index++, ctx.mc().getFps()));
            }
        });
    }

    // ---- 41 ----------------------------------------------------------------------------------

    private static void hologram(ScenarioBuilder s) {
        build(s, "hills around a table", level -> {
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
                double away = Math.hypot(x, z), mountain = Math.hypot(x + 15, z + 13);
                double tall = Mth.clamp((away - 9) * 0.2, 0, 3) * (1 + Math.sin(x * 0.35) * Math.cos(z * 0.29)) + 13 * Math.exp(-mountain * mountain / 45)
                        + 6 * Math.exp(-(Math.pow(x - 17, 2) + Math.pow(z + 9, 2)) / 40);
                for (int y = -1; y < Math.min((int) tall, HIGH); y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.DEEPSLATE.defaultBlockState());
            }
            set(level, ORIGIN.get(), Blocks.CHISELED_DEEPSLATE.defaultBlockState());
            stand(level, EntityType.VILLAGER, 5, -4, 20);
            stand(level, EntityType.IRON_GOLEM, -7, 3, 20);
            stand(level, EntityType.COW, 3, 8, 20);
        }, new Vec3(0.8, 2.3, 2.7), new Vec3(0, 0.95, 0));
        builds(s, "hologram_map");
        film(s, "hologram", t -> {
            t.step("play it", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("hologram_map"))));
            for (var moment : new float[]{1.2f, 2.5f, 5f, 7.3f}) {
                t.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                        .screenshot("hologram_%04.1f".formatted(moment));
            }
            view(t, "from the side", new Vec3(-3.2, 1.6, 1.6), new Vec3(0, 0.95, 0));
            t.ticks(6).screenshot("hologram_side").hold(2000);
            view(t, "look closely", new Vec3(0.3, 2, 1.9), new Vec3(-0.5, 1, -0.4));
            t.ticks(6).screenshot("hologram_close");
            t.hold(2000);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 33 ----------------------------------------------------------------------------------

    private static void stones(ScenarioBuilder s) {
        build(s, "a dark floor", level -> {
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) set(level, ORIGIN.get().offset(x, -1, z), Blocks.BLACK_CONCRETE.defaultBlockState());
            for (int x = -12; x <= 12; x += 3) for (int z = -12; z <= 12; z += 3) {
                set(level, ORIGIN.get().offset(x, 1, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15));
            }
        }, new Vec3(0, 7.2, 0.05), new Vec3(0, 0, 0));
        builds(s, "stone_patterns");
        film(s, "stones", t -> {
            t.step("play them", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path("stone_patterns"))));
            // the later patterns only for one who asks for this scene
            for (var moment : System.getProperty(WANTED, "").isEmpty() ? new float[]{1f, 3f, 8.8f, 10.5f} : new float[]{1f, 3f, 8.8f, 10.5f, 17.8f, 26.8f, 35.8f}) {
                t.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment)
                        .screenshot("stones_%04.1f".formatted(moment));
                if (moment == 8.8f) {
                    view(t, "look closely", new Vec3(2.2, 1.75, 2.2), new Vec3(0.9, 0, 0.5));
                    t.ticks(6).screenshot("stones_close").hold(1500);
                    view(t, "look down again", new Vec3(0, 7.2, 0.05), new Vec3(0, 0, 0));
                }
            }
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 35 ----------------------------------------------------------------------------------

    private static void lightning(ScenarioBuilder s) {
        build(s, "a wide floor", level -> {
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) set(level, ORIGIN.get().offset(x, -1, z), Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            var caster = VfxMagicTargets.figure(level, "caster", -5.1, 0, -2.6, -80, Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS);
            caster.setRightArmPose(new Rotations(-90, 10, 0));
            caster.setLeftArmPose(new Rotations(-75, -20, 0));
            stand(level, EntityType.WANDERING_TRADER, -0.4, -3, 100);
            stand(level, EntityType.VILLAGER, -1.8, 1.2, 160);
            stand(level, EntityType.VILLAGER, 3.6, 0.7, 90);
        }, new Vec3(-0.6, 5.4, 4.6), new Vec3(-0.75, 0.2, -1));
        builds(s, "chain_lightning");
        film(s, "lightning", t -> {
            t.step("cast it", ctx -> VfxTest.play(ctx, ORIGIN.get().offset(-4, 1, -3), VfxTest.emitter(VFXPresets.path("chain_lightning"))));
            for (var moment : new float[]{0.16f, 0.3f, 0.6f, 1f, 1.35f, 1.8f}) {
                t.waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment);
                if (!filming) t.screenshot("lightning_%04.2f".formatted(moment));
            }
            t.waitUntil("dark", ctx -> VfxTest.playing().instance().clock() >= 2.4f)
                    .server("look closely", sc -> look(sc.player(), at(2.6, 2.4, 5.4), at(0.4, 0.9, 0.4))).waitUntil("the next one", ctx -> VfxTest.playing().instance().clock() >= 3.2f)
                    .screenshot("lightning_close");
            t.hold(1500);
            t.step("stop", ctx -> VfxTest.stop());
        });
    }

    // ---- 26, 27, 28 --------------------------------------------------------------------------

    static void stage(ScenarioBuilder s, EntityType<? extends Mob> type, int light, Vec3 from, Vec3 to) {
        build(s, "a stage", level -> {
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ((x + z & 1) == 0 ? Blocks.POLISHED_DEEPSLATE : Blocks.DEEPSLATE_TILES).defaultBlockState());
                if (x == -WIDE || z == -WIDE) for (int y = 0; y < 6; y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            }
            for (int x = -9; x <= 9; x += 6) for (int z = -9; z <= 9; z += 6) {
                set(level, ORIGIN.get().offset(x, 4, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, light));
            }
            stand(level, type, 0, 0, 20);
        }, from, to);
        s.waitUntil("someone is there", ctx -> someone(ctx) != null);
    }

    static Entity someone(TestContext ctx) {
        return ctx.level().getEntities(null, new AABB(ORIGIN.get()).inflate(48)).stream().filter(Mob.class::isInstance).findFirst().orElse(null);
    }

    static void playOn(ScenarioBuilder s, String name) {
        playOn(s, name, VfxTargetsScenario::someone);
    }

    static void playOn(ScenarioBuilder s, String name, Function<TestContext, Entity> whom) {
        s.step("play " + name, ctx -> {
            VfxCost.begin();
            var fx = new FX();
            fx.getFxData().objects().add(VfxTest.emitter(VFXPresets.path(name)));
            var executor = new EntityEffectExecutor(fx, ctx.level(), whom.apply(ctx), EntityEffectExecutor.AutoRotate.NONE);
            executor.setAllowMulti(true);
            executor.start();
            ctx.put("effect", executor);
        });
    }

    static VFXInstance instance(TestContext ctx) {
        return ctx.<EntityEffectExecutor>get("effect").getRuntime().getObjects().values().stream()
                .filter(VFXEmitter.class::isInstance).map(VFXEmitter.class::cast).findFirst().orElseThrow().instance();
    }

    static void moments(ScenarioBuilder s, String name, float... moments) {
        for (var moment : moments) {
            s.waitUntil(moment + " s into it", ctx -> instance(ctx) != null && instance(ctx).clock() >= moment).screenshot(name + "_%03.1f".formatted(moment));
        }
    }

    static void stopIt(ScenarioBuilder s) {
        s.step("stop it", ctx -> {
            VfxCost.end("on a creature");
            ctx.<EntityEffectExecutor>get("effect").getRuntime().destroy(true);
        }).ticks(3);
    }

    private static void gommage(ScenarioBuilder s) {
        stage(s, EntityType.VILLAGER, 15, new Vec3(-0.6, 1.5, 2.1), new Vec3(0.55, 1.5, 0));
        builds(s, "gommage");
        film(s, "gommage", t -> {
            t.screenshot("gommage_before");
            playOn(t, "gommage");
            moments(t, "gommage", 0.3f, 1f, 1.8f, 2.6f, 3.4f, 4.2f, 5.2f, 6.5f);
            t.hold(800);
            stopIt(t);
        });
    }

    private static void ink(ScenarioBuilder s) {
        build(s, "a light floor at noon", level -> {
            level.setDayTime(6000);
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ((x >> 1) + (z >> 1) & 1) == 0 ? Blocks.SMOOTH_QUARTZ.defaultBlockState() : Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
            }
            stand(level, EntityType.WANDERING_TRADER, 0, 0, 20);
        }, new Vec3(-0.9, 1.7, 3), new Vec3(0.1, 1.15, 0));
        s.waitUntil("someone is there", ctx -> someone(ctx) != null);
        builds(s, "ink_dissolve");
        film(s, "ink", t -> {
            t.screenshot("ink_before");
            playOn(t, "ink_dissolve");
            moments(t, "ink", 0.1f, 0.4f, 1.2f, 2f, 2.7f, 3.1f, 3.4f, 3.9f, 4.6f, 5.4f, 6.4f);
            t.hold(800);
            stopIt(t);
        });
    }

    private static void teleport(ScenarioBuilder s) {
        stage(s, EntityType.WANDERING_TRADER, 12, new Vec3(-0.8, 1.7, 3.8), new Vec3(0.1, 1.5, 0));
        builds(s, "teleport_out");
        builds(s, "teleport_in");
        film(s, "teleport", t -> {
            playOn(t, "teleport_out");
            moments(t, "teleport_out", 0.2f, 0.5f, 0.8f, 1.1f, 1.4f, 1.8f);
            t.hold(600).step("while that goes on", ctx -> ctx.put("first", ctx.get("effect")));
            playOn(t, "teleport_in");
            t.step("stop the first", ctx -> ctx.<EntityEffectExecutor>get("first").getRuntime().destroy(true));
            moments(t, "teleport_in", 0.2f, 0.5f, 0.8f, 1.1f, 1.4f, 1.8f);
            t.hold(800);
            stopIt(t);
        });
    }

    private static void afterimage(ScenarioBuilder s) {
        build(s, "a light floor by day", level -> {
            level.setDayTime(3000);
            for (int x = -WIDE; x <= WIDE; x++) for (int z = -WIDE; z <= WIDE; z++) {
                set(level, ORIGIN.get().offset(x, -1, z), ((x >> 1) + (z >> 1) & 1) == 0 ? Blocks.SMOOTH_QUARTZ.defaultBlockState() : Blocks.WHITE_CONCRETE.defaultBlockState());
                if (z == -8) for (int y = 0; y < 8; y++) set(level, ORIGIN.get().offset(x, y, z), Blocks.GRAY_CONCRETE.defaultBlockState());
            }
        }, new Vec3(0.2, 1.9, 3.7), new Vec3(0, 0.8, -0.4));
        builds(s, "afterimage");
        film(s, "afterimage", t -> {
            t.step("somebody is there", ctx -> VfxSwarmTargets.visitor(0, 0, 1, 90, false)).ticks(4);
            playOn(t, "afterimage", ctx -> VfxSwarmTargets.visitor(0, 0, 1, 90, false));
            t.timeoutMs(20_000).waitUntil("it plays", ctx -> instance(ctx) != null);
            walks(t, "afterimage", 7.5f, 12, VfxSwarmTargets::visitors, way -> at(-Math.sin(way * 17) * 3.4, 0, Math.cos(way * 17) * 0.9));
            t.hold(1200);
            stopIt(t);
            t.step("nobody", ctx -> VfxSwarmTargets.leave());
        });
    }

    // ---- 42 ----------------------------------------------------------------------------------

    private static void house(ServerLevel level, int side, int from, int to, int high, BlockState wall) {
        for (int z = from; z <= to; z++) for (int y = 0; y < high; y++) {
            boolean pillar = z == from || z == to;
            boolean window = !pillar && (z - from) % 3 != 0 && y % 4 >= 1 && y % 4 <= 2;
            var front = ORIGIN.get().offset(side * 7, y, z);
            set(level, front, window ? ((z * 7 + y * 3 + from) % 5 == 0 ? Blocks.SHROOMLIGHT : Blocks.BLACK_STAINED_GLASS).defaultBlockState() : wall);
            if (window) set(level, front.offset(side, 0, 0), Blocks.BLACK_CONCRETE.defaultBlockState());
            else if (pillar) set(level, front.offset(-side, 0, 0), wall);
        }
        for (int z = from; z <= to; z++) {
            set(level, ORIGIN.get().offset(side * 6, high, z), Blocks.STONE_BRICK_SLAB.defaultBlockState());
            set(level, ORIGIN.get().offset(side * 7, high, z), Blocks.STONE_BRICKS.defaultBlockState());
        }
    }

    private static void car(ServerLevel level, int x, int z, BlockState paint) {
        for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) {
            set(level, ORIGIN.get().offset(x + j, 0, z + i), paint);
            if (i == 1 || i == 2) set(level, ORIGIN.get().offset(x + j, 1, z + i), Blocks.TINTED_GLASS.defaultBlockState());
        }
    }

    private static void street(ServerLevel level) {
        for (int x = -8; x <= 8; x++) for (int z = -LONG; z <= LONG; z++) {
            set(level, ORIGIN.get().offset(x, -1, z), (Math.abs(x) <= 4 ? Blocks.GRAY_CONCRETE : Blocks.STONE_BRICKS).defaultBlockState());
        }
        var walls = List.of(Blocks.BRICKS, Blocks.TERRACOTTA, Blocks.MUD_BRICKS, Blocks.GRANITE);
        for (int side = -1; side <= 1; side += 2) for (int i = 0; i < 7; i++) {
            int from = -LONG + i * 9;
            house(level, side, from, Math.min(from + 7, LONG), 8 + (i * 5 + side * 2 + 7) % 5, walls.get((i + side + 1) % 4).defaultBlockState());
        }
        for (int z = -24; z <= 24; z += 12) for (int side = -1; side <= 1; side += 2) {
            for (int y = 0; y < 4; y++) set(level, ORIGIN.get().offset(side * 5, y, z), Blocks.DARK_OAK_FENCE.defaultBlockState());
            set(level, ORIGIN.get().offset(side * 5, 4, z), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));
        }
        car(level, 3, 4, Blocks.YELLOW_CONCRETE.defaultBlockState());
        car(level, -4, -4, Blocks.WHITE_CONCRETE.defaultBlockState());
        car(level, -4, 12, Blocks.RED_CONCRETE.defaultBlockState());
        stand(level, EntityType.VILLAGER, 3.2, 0, 90);
        stand(level, EntityType.IRON_GOLEM, -2.6, 6, 220);
        stand(level, EntityType.HORSE, 2.4, 10, 30);
        for (int z = -LONG; z <= LONG; z++) set(level, ORIGIN.get().offset(0, 0, z), Blocks.RAIL.defaultBlockState());
        var cart = EntityType.MINECART.create(level);
        if (cart == null) return;
        var start = at(0, 0.1, -16);
        cart.moveTo(start.x, start.y, start.z, 0, 0);
        level.addFreshEntity(cart);
    }

    private static Entity cart(TestContext ctx) {
        return ctx.level().getEntities(null, new AABB(ORIGIN.get()).inflate(48)).stream()
                .filter(entity -> entity.getType() == EntityType.MINECART).findFirst().orElse(null);
    }

    private static void drive(ServerLevel level, double speed) {
        level.getEntitiesOfClass(Entity.class, new AABB(ORIGIN.get()).inflate(48), entity -> entity.getType() == EntityType.MINECART)
                .forEach(cart -> cart.setDeltaMovement(0, 0, speed));
    }

    private static void lidar(ScenarioBuilder s) {
        build(s, "a street at night", VfxTargetsScenario::street, new Vec3(2.2, 4.2, -25), new Vec3(0, 0.8, -8));
        builds(s, "lidar");
        film(s, "lidar", t -> {
            t.waitUntil("there is a cart", ctx -> cart(ctx) != null).step("play the scanner", ctx -> {
                var fx = new FX();
                fx.getFxData().objects().add(VfxTest.emitter(VFXPresets.path("lidar")));
                var executor = new EntityEffectExecutor(fx, ctx.level(), cart(ctx), EntityEffectExecutor.AutoRotate.NONE);
                executor.start();
                VfxCost.begin();
                ctx.put("effect", executor);
            });
            t.ticks(12).screenshot("lidar_begins").ticks(40).screenshot("lidar_behind");
            for (int i = 0; i < 6; i++) t.server("drive on", sc -> drive(sc.level(), 0.35)).ticks(12);
            t.screenshot("lidar_drives");
            view(t, "look down on it", new Vec3(0.5, 24, -6), new Vec3(0, 0, 3));
            t.ticks(10).screenshot("lidar_above").hold(2000);
            view(t, "look along the street", new Vec3(-1.5, 1.8, 17), new Vec3(0.6, 2.4, 0));
            t.ticks(10).screenshot("lidar_ahead").hold(2000);
            view(t, "look at the creatures", new Vec3(1.2, 2.2, 1.5), new Vec3(-1, 1.2, 8));
            t.ticks(6).screenshot("lidar_creatures").hold(2000);
            t.step("stop it", ctx -> {
                VfxCost.end("lidar");
                ctx.<EntityEffectExecutor>get("effect").getRuntime().destroy(true);
            }).ticks(3);
        });
    }
}
