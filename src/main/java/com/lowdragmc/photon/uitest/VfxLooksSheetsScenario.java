package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.GameRules;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Pictures of every material of the library, by day before a light wall and by night before a dark one: as sprites, as
 * ribbons, flat on the ground, and on spheres. {@code -Dlooks=fire,trail} shows these groups only.
 */
@LDLRegisterClient(name = "vfx_looks_sheets", group = "photon_tools", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxLooksSheetsScenario implements UIScenario {
    private static final int WALL = 13;
    private static final AtomicReference<Long> DAY_TIME = new AtomicReference<>();
    private static final Map<BlockPos, BlockState> BEFORE = new LinkedHashMap<>();

    private enum Way {
        SPRITE, RIBBON, GROUND, MESH
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "render").requiresWorld(true).scenarioTimeoutMs(290_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no shader pack", ctx -> LightTestConfig.selectShaderPack(null));
        var wanted = System.getProperty("looks", "");
        for (boolean night : new boolean[]{false, true}) {
            var when = night ? "night" : "day";
            s.server(when, sc -> {
                        var level = sc.level();
                        if (DAY_TIME.get() == null) DAY_TIME.set(level.getDayTime());
                        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                        level.setDayTime(night ? 18000 : 6000);
                        var player = sc.player();
                        var ahead = player.getDirection();
                        for (int across = -15; across <= 15; across++) {
                            for (int up = 0; up <= 11; up++) {
                                put(level, player.blockPosition().relative(ahead, WALL).relative(ahead.getClockWise(), across).above(up),
                                        (night ? Blocks.DEEPSLATE_TILES : Blocks.SMOOTH_STONE).defaultBlockState());
                            }
                            // steps for what is painted onto the ground
                            if (across == 1 || across == -5) put(level, player.blockPosition().relative(ahead, 5).relative(ahead.getClockWise(), across),
                                    Blocks.STONE_SLAB.defaultBlockState());
                        }
                    })
                    .ticks(30)
                    .waitUntil("the wall is drawn", ctx -> ctx.mc().levelRenderer.hasRenderedAllSections())
                    .ticks(5);
            for (var group : MaterialLibrary.materials().keySet()) {
                if (!wanted.isEmpty() && !List.of(wanted.split(",")).contains(group)) continue;
                for (var way : Way.values()) {
                    if (way == Way.MESH && !List.of("surface", "fire", "nature").contains(group)) continue;
                    var name = group + "_" + way.name().toLowerCase(Locale.ROOT) + "_" + when;
                    s.step("put up " + name, ctx -> show(ctx, group, way))
                            .ticks(26)
                            .screenshot(name)
                            .step("take down " + name, ctx -> VfxTest.stop());
                }
            }
        }
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("clean up", ctx -> {
                    VfxTest.clean();
                    ctx.requirePlayer().setXRot(0);
                    LightTestConfig.restore();
                })
                .teardownServer("put the world back", sc -> {
                    BEFORE.forEach((pos, state) -> sc.level().setBlockAndUpdate(pos, state));
                    BEFORE.clear();
                    if (DAY_TIME.get() != null) sc.level().setDayTime(DAY_TIME.get());
                    DAY_TIME.set(null);
                    sc.level().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true, sc.level().getServer());
                });
    }

    private static void put(ServerLevel level, BlockPos pos, BlockState state) {
        BEFORE.putIfAbsent(pos, level.getBlockState(pos));
        level.setBlockAndUpdate(pos, state);
    }

    private static void show(TestContext ctx, String group, Way way) {
        var player = ctx.requirePlayer();
        float pitch = way == Way.GROUND ? 30 : 0;
        player.setXRot(pitch);
        player.xRotO = pitch;
        var names = new ArrayList<>(MaterialLibrary.materials().get(group).keySet());
        int columns = (names.size() + 1) / 2, rows = names.size() > 1 ? 2 : 1;
        var ahead = player.getDirection();
        var right = ahead.getClockWise();
        for (int i = 0; i < names.size(); i++) {
            double across = (i % columns - (columns - 1) / 2.0) * (way == Way.GROUND ? 2.7 : 3.4), along = 9, up;
            if (way == Way.GROUND) {
                along = i / columns == 0 ? 5.6 : 2.9;
                up = 0;
            } else up = i / columns == 0 ? 4 : 0.9;
            var graph = graph(group + ":" + names.get(i), way);
            var root = VfxTest.play(ctx, player.blockPosition(), VfxTest.emitter(graph)).getRuntime().root;
            root.updatePos(new Vector3f((float) (player.getX() + ahead.getStepX() * along + right.getStepX() * across), (float) (player.getY() + up),
                    (float) (player.getZ() + ahead.getStepZ() * along + right.getStepZ() * across)));
            // x of the effect to the right of the picture
            root.updateRotation(new Quaternionf().rotationY((float) Math.toRadians(180 - player.getYRot())));
        }
    }

    private static IResourcePath graph(String path, Way way) {
        var material = MaterialLibrary.get(path);
        var made = (KilaMaterial) MaterialLibrary.materials()
                .get(path.substring(0, path.indexOf(':'))).get(path.substring(path.indexOf(':') + 1)).get();
        boolean several = made.sheet() != null && made.main.randomStart && way != Way.RIBBON && !path.contains("fire:") && !path.endsWith("glitch");
        // as they are used: what is white in a colour
        boolean tinted = List.of("light", "magic", "trail", "ground").contains(path.substring(0, path.indexOf(':'))) && !made.ramp.isEnable()
                && made.blend == BlendMode.Preset.ADDITIVE;
        return VfxTest.graph(path.replace(':', '_') + "_" + way.ordinal(), graph -> {
            for (int i = 0; i < (several ? 4 : 1); i++) {
                var at = several ? new Vector3f(i % 2 - 0.5f, i / 2 - 0.5f, 0).mul(1.25f) : new Vector3f();
                if (way == Way.GROUND) at.set(at.x, 0.03f, at.y);
                one(graph.system().capacity(128), way, at, several ? 1.1f : 2.6f, material, tinted);
            }
        });
    }

    private static void one(VFXSystemBuilder system, Way way, Vector3f at, float size, IMaterial material, boolean tinted) {
        if (tinted) system.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.3f, 0.65f, 1, 1, 1.5f));
        if (way == Way.RIBBON) {
            system.world().spawn(SpawnRateBlock.class).input("rate", 40f);
            system.start(SetAttributeBlock.Position.class).input("value", new Vector3f(1.4f, 0, 0));
            system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(-2.4f, 0, 0));
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1.2f);
            system.start(SetAttributeBlock.Size.class).input("value", 0.7f);
            system.update(TurbulenceBlock.class).input("strength", 2f).input("frequency", 0.5f);
            system.output(RibbonOutputContext.class).material(material, BlendMode.Preset.ALPHA);
            return;
        }
        system.spawn(SpawnPeriodicBlock.class).input("count", 1f).input("period", 2f);
        system.start(SetAttributeBlock.Position.class).input("value", at);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 2.6f);
        system.start(SetAttributeBlock.Size.class).input("value", way == Way.MESH ? size * 0.7f : size);
        if (way == Way.MESH) {
            system.output(MeshOutputContext.class).look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/sphere.obj")))))
                    .material(material, BlendMode.Preset.ALPHA);
            return;
        }
        if (way == Way.GROUND) system.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.GROUND);
        system.output(QuadOutputContext.class).material(material, BlendMode.Preset.ALPHA);
    }
}
