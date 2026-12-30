package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.channel.CombineNode;
import com.lowdragmc.kilagraph.rendertype.nodes.channel.SplitNode;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaLayer;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.postfx.PhotonPostFX;
import com.lowdragmc.photon.client.postfx.runtime.PostEffectStack;
import com.lowdragmc.photon.client.postfx.runtime.PostFXCamera;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionRowsBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CameraNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Rotations;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxTargetsScenario.*;

/** The scenes of {@link VfxTargetsScenario} for the presets of spells and swords. */
final class VfxMagicTargets {
    private VfxMagicTargets() {
    }

    static void put(Map<String, Consumer<ScenarioBuilder>> scenes) {
        scenes.put("swords", VfxMagicTargets::swords);
        scenes.put("shield", VfxMagicTargets::shield);
        scenes.put("water_storm", VfxMagicTargets::storm);
        scenes.put("void", VfxMagicTargets::dark);
        scenes.put("slash", VfxMagicTargets::slash);
        scenes.put("great", VfxMagicTargets::great);
        scenes.put("spark_portal", VfxMagicTargets::portal);
        scenes.put("serpent", VfxMagicTargets::serpent);
        scenes.put("ward", VfxMagicTargets::ward);
        scenes.put("impact", VfxMagicTargets::impact);
    }

    // ---- what they have in common ------------------------------------------------------------

    private static void until(ScenarioBuilder s, float moment) {
        s.timeoutMs(20_000).waitUntil(moment + " s into it", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() >= moment);
    }

    /** It stands still for it: a picture takes longer than what it shows. */
    private static void shot(ScenarioBuilder s, String name, float moment) {
        if (VfxTargetsScenario.filming) {
            until(s, moment);
            return;
        }
        // it stops with the next tick, and the frame after that shows it
        until(s, moment - 0.08f);
        s.step("still", ctx -> VfxTest.rate(0)).screenshot(name + "_%05.2f".formatted(moment)).step("on", ctx -> {
            ctx.log("%s %.2f was taken at %.2f".formatted(name, moment, VfxTest.playing().instance().clock()));
            VfxTest.rate(1);
        });
    }

    /** How much the camera sees, in degrees: less from farther away looks the way it does in films. */
    private static void lens(ScenarioBuilder s, int degrees) {
        s.step("a lens of " + degrees + " degrees", ctx -> LightTestConfig.set(Minecraft.getInstance().options.fov(), degrees));
    }

    private static void play(ScenarioBuilder s, String preset) {
        s.step("play it", ctx -> {
            VfxTest.glError();
            VfxCost.begin();
            VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VFXPresets.path(preset)));
            // it has to begin for its shaders to be made, which takes longer than a tick
            VfxTest.rate(0.0001f);
        }).ticks(20).step("go", ctx -> VfxTest.rate(1));
    }

    private static void ends(ScenarioBuilder s, String name) {
        s.step("stop", ctx -> {
            VfxCost.end(name);
            VfxTest.stop();
            acting = null;
        });
    }

    /** With {@code -Dphoton.vfx.motion=true}: one picture after the other from here on, slowed down, to see it move. */
    private static void closely(ScenarioBuilder s, String name, int pictures, float pace) {
        if (!Boolean.getBoolean("photon.vfx.motion")) return;
        s.step("slowly", ctx -> VfxTest.rate(pace));
        for (int i = 0; i < pictures; i++) s.screenshot(name + "_motion_%02d".formatted(i));
        s.step("as fast as before", ctx -> VfxTest.rate(1));
    }

    private static void block(ServerLevel level, int x, int y, int z, Block block) {
        set(level, ORIGIN.get().offset(x, y, z), block.defaultBlockState());
    }

    private static void lamp(ServerLevel level, int x, int y, int z, int brightness) {
        set(level, ORIGIN.get().offset(x, y, z), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, brightness));
    }

    static ArmorStand figure(ServerLevel level, String name, double x, double y, double z, float turn, Item head, Item chest, Item legs, Item feet) {
        var stand = new ArmorStand(EntityType.ARMOR_STAND, level);
        var at = at(x, y, z);
        stand.moveTo(at.x, at.y, at.z, turn, 0);
        stand.setNoGravity(true);
        stand.setNoBasePlate(true);
        stand.setShowArms(true);
        stand.addTag(name);
        stand.setItemSlot(EquipmentSlot.HEAD, head.getDefaultInstance());
        stand.setItemSlot(EquipmentSlot.CHEST, chest.getDefaultInstance());
        stand.setItemSlot(EquipmentSlot.LEGS, legs.getDefaultInstance());
        stand.setItemSlot(EquipmentSlot.FEET, feet.getDefaultInstance());
        level.addFreshEntity(stand);
        FIGURES.put(name, stand.getId());
        return stand;
    }

    private static final Map<String, Integer> FIGURES = new HashMap<>();

    /** What the figures do, told by the time of the effect. */
    private interface Acting {
        void at(float time);
    }

    @Nullable
    private static Acting acting;
    private static boolean listens;

    /** From here on in every tick, until nothing plays any more: for the client alone, which has it at once. */
    private static void act(ScenarioBuilder s, Acting how) {
        s.step("they act", ctx -> {
            acting = how;
            if (listens) return;
            listens = true;
            NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> {
                if (acting != null && VfxTest.playing().instance() != null) acting.at((float) VfxTest.playing().instance().clock());
            });
        });
    }

    private static void with(String name, Consumer<ArmorStand> what) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(FIGURES.getOrDefault(name, -1)) instanceof ArmorStand stand) what.accept(stand);
    }

    private static void put(ArmorStand stand, double x, double y, double z) {
        var at = at(x, y, z);
        stand.setPos(at.x, at.y, at.z);
        stand.setOldPosAndRot();
    }

    /** From {@code first} on, one after the other: when, how long it takes, and to what. */
    private static float moves(float time, float first, float... each) {
        for (int i = 0; i < each.length; i += 3) first = Mth.lerp(Mth.clamp(Mth.inverseLerp(time, each[i], each[i] + each[i + 1]), 0, 1), first, each[i + 2]);
        return first;
    }

    /** Without a step on the server, which takes its time. */
    private static void move(ScenarioBuilder s, String name, double x, double y, double z) {
        s.step(name + " moves", ctx -> {
            var server = ctx.mc().getSingleplayerServer();
            if (server != null) server.execute(() -> move(server.getLevel(ctx.level().dimension()), name, x, y, z));
        });
    }

    private static void move(ServerLevel level, String name, double x, double y, double z) {
        var at = at(x, y, z);
        level.getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(48), each -> each.getTags().contains(name)).forEach(each -> each.teleportTo(at.x, at.y, at.z));
    }

    // ---- 48 ----------------------------------------------------------------------------------

    private static void temple(ServerLevel level) {
        for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= WIDE + 6; z++) {
            double away = Math.hypot(x, z), turn = Math.atan2(z, x) / Math.PI * 4 + 8.5;
            double off = Math.abs(turn - Math.floor(turn) - 0.5) * Math.PI / 4 * away;
            var floor = away < 6.6 ? (Math.floorMod(x * 7 + z * 13, 11) == 0 ? Blocks.CUT_SANDSTONE : Blocks.SMOOTH_SANDSTONE)
                    : away < 8.6 ? Blocks.POLISHED_BLACKSTONE
                    : off < 1.4 ? Blocks.SMOOTH_SANDSTONE : off < 2.2 ? Blocks.MOSSY_STONE_BRICKS : off < 3.4 ? Blocks.SANDSTONE : Blocks.BLACKSTONE;
            if (away > 19) floor = Blocks.DEEPSLATE_TILES;
            block(level, x, -1, z, floor);
            int high = z < 6 ? Mth.clamp((int) ((away - 19) / 1.5), 0, 8) : 0;
            for (int y = 0; y < high; y++) block(level, x, y, z, y % 2 == 0 ? Blocks.DEEPSLATE_TILES : Blocks.SMOOTH_SANDSTONE);
            if (Math.floorMod(x, 6) == 0 && Math.floorMod(z, 6) == 0) lamp(level, x, high + 4, z, 13);
        }
        // a gate behind it
        for (int side = -1; side <= 1; side += 2) for (int y = 0; y < 13; y++) for (int i = 0; i < 2; i++) {
            block(level, side * (3 + i) + (y > 9 ? -side : 0), y, -15 - i, Blocks.DEEPSLATE_BRICKS);
        }
        for (int x = -4; x <= 4; x++) block(level, x, 13, -15, Blocks.DEEPSLATE_BRICKS);
    }

    private static void swords(ScenarioBuilder s) {
        build(s, "a temple", level -> {
            temple(level);
            figure(level, "caster", 0, 0, 0, 0, Items.GOLDEN_HELMET, Items.ELYTRA, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS)
                    .setRightArmPose(new Rotations(-20, 0, 25));
        }, new Vec3(0, 8.6, 10.6), new Vec3(0, 0.4, -0.7));
        builds(s, "holy_swords");
        film(s, "swords", t -> {
            play(t, "holy_swords");
            for (var moment : new float[]{0.15f, 0.35f, 0.75f}) shot(t, "swords", moment);
            for (int i = 1; i <= 8; i++) {
                until(t, 0.75f + i * 0.13f);
                move(t, "caster", 0, i * 0.4, 0);
                if (i == 4) shot(t, "swords", 1.3f);
            }
            until(t, OPENS - 0.05f);
            closely(t, "swords_a", 16, 0.1f);
            for (var moment : new float[]{2.05f, 2.15f, 2.4f, 2.8f, 3.3f}) shot(t, "swords", moment);
            closely(t, "swords_b", 24, 0.2f);
            for (var moment : new float[]{3.8f, 4.3f, 4.7f, 5f, 5.4f, 5.6f}) shot(t, "swords", moment);
            closely(t, "swords_c", 24, 0.15f);
            for (var moment : new float[]{5.7f, 5.8f, 6f, 6.33f}) shot(t, "swords", moment);
            for (int i = 3; i >= 0; i--) {
                until(t, 6.35f + 0.08f * (3 - i));
                move(t, "caster", 0, i * 0.8, 0);
            }
            for (var moment : new float[]{6.8f, 7.3f, 7.7f, 8f, 8.7f, 9.1f}) shot(t, "swords", moment);
            ends(t, "holy_swords");
        });
    }

    private static final float OPENS = 1.95f;

    // ---- 14 ----------------------------------------------------------------------------------

    /** A dark floor of large slabs, under a dim light. */
    private static void floor(ServerLevel level, Block block, Block joints, int every, int light) {
        for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
            block(level, x, -1, z, Math.floorMod(x, every) == 0 || Math.floorMod(z, every) == 0 ? joints : block);
            if (light > 0 && Math.floorMod(x, 6) == 3 && Math.floorMod(z, 6) == 3) lamp(level, x, 8, z, light);
        }
    }

    private static void shield(ScenarioBuilder s) {
        lens(s, 40);
        s.step("a floor", ctx -> VfxTest.graph("floor", graph -> {
            joints(graph, new HDRColor(0.27f, 0.27f, 0.28f, 0.6f, 1), 7);
            shade(graph);
            pool(graph);
        }));
        build(s, "a dark floor", level -> {
            level.setDayTime(18000);
            floor(level, Blocks.GRAY_CONCRETE, Blocks.GRAY_CONCRETE, 7, 7);
            // out of the blue light of the night
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) block(level, x, 14, z, Blocks.BLACK_CONCRETE);
            figure(level, "caster", 0, 0, 0, -50, Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS)
                    .setLeftArmPose(new Rotations(-70, 0, -40));
            var other = figure(level, "other", 6.6, 0, 7.6, 140, Items.IRON_HELMET, Items.NETHERITE_CHESTPLATE, Items.IRON_LEGGINGS, Items.NETHERITE_BOOTS);
            other.setItemSlot(EquipmentSlot.MAINHAND, Items.IRON_SWORD.getDefaultInstance());
            other.setRightArmPose(new Rotations(-80, 0, 20));
        }, new Vec3(3.4, 7.9, 14.8), new Vec3(3.4, 0, 2.7));
        builds(s, "breaking_shield");
        film(s, "shield", t -> {
            t.step("light the floor", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VfxTest.path("floor"))));
            act(t, VfxMagicTargets::fights);
            play(t, "breaking_shield");
            for (var moment : new float[]{0.3f, 0.6f, 1f, 1.4f, 1.55f, 1.8f, 2.4f, 3.1f, 3.25f, 3.4f, 3.8f, 4.3f}) shot(t, "shield", moment);
            closely(t, "shield_a", 24, 0.15f);
            for (var moment : new float[]{4.45f, 4.6f, 5.2f, 6.1f, 6.35f, 6.6f, 7.2f, 7.7f}) shot(t, "shield", moment);
            closely(t, "shield_b", 24, 0.15f);
            for (var moment : new float[]{7.83f, 7.95f, 8.1f, 8.3f, 8.6f, 9.2f, 10.2f, 11.4f}) shot(t, "shield", moment);
            ends(t, "breaking_shield");
        });
        lens(s, 70);
    }

    /** The one floats up into the middle and is thrown back in the end, the other strikes three times. */
    private static void fights(float time) {
        with("caster", stand -> {
            float up = moves(time, 0, 0.6f, 0.15f, -0.1f, 0.75f, 0.5f, 1.2f, 1.6f, 0.4f, 1.35f, 7.8f, 0.25f, 1.9f, 8.2f, 0.5f, 0), back = moves(time, 0, 7.8f, 0.5f, 1, 8.3f, 0.5f, 1.25f);
            put(stand, -2.6 * back, up + (time > 2 && time < 7.8f ? 0.06 * Math.sin(time * 2.4) : 0), -1.8 * back);
            stand.setBodyPose(new Rotations(moves(time, 0, 7.8f, 0.2f, -50, 8.3f, 0.4f, -88), 0, 0));
        });
        with("other", stand -> {
            float turn = moves(time, 0, 2.5f, 0.3f, 60, 2.88f, 0.1f, -50, 3.2f, 0.3f, 0, 3.8f, 0.25f, 60, 4.08f, 0.1f, -50, 4.4f, 0.3f, 0, 5.4f, 0.4f, 80, 5.98f, 0.1f, -60, 6.4f, 0.5f, 0);
            stand.setBodyPose(new Rotations(Math.abs(turn) * 0.15f, turn, 0));
            stand.setRightArmPose(new Rotations(-80 - turn, 0, 20));
        });
    }

    // ---- 16 ----------------------------------------------------------------------------------

    private static final double[][] VICTIMS = {{-5, -5}, {0, -6.2}, {5, -5}};

    // ---- 17 ----------------------------------------------------------------------------------

    /** Clouds before a storm, painted on a wall far behind: none of the skies of the game is as light and as dull. */
    private static void stormy(VFXGraph graph) {
        var sky = graph.system().named("sky").capacity(1).world();
        sky.spawn(SpawnBurstBlock.class).input("count", 1);
        sky.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        sky.start(SetAttributeBlock.Position.class).input("value", new Vector3f(0, 12, -29));
        sky.start(SetAttributeBlock.Size.class).input("value", 1f);
        sky.start(SetAttributeBlock.Scale.class).input("value", new Vector3f(110, 26, 1));
        for (int i = 0; i < 2; i++) {
            var material = new KilaMaterial();
            material.fog = material.worldLight = false;
            material.main.texture.texture = MaterialLibrary.texture(i == 0 ? "noise_value" : "mask_up");
            material.blend = BlendMode.Preset.ALPHA;
            if (i == 0) {
                material.main.texture.tiling(2, 1.3f).scroll(0.004f, 0);
                material.layer.setEnable(true);
                material.layer.texture.texture = MaterialLibrary.texture("noise_value");
                material.layer.texture.tiling(5, 3).scroll(0.007f, 0.001f);
                material.layer.blend = KilaLayer.Blend.LERP;
                material.layer.strength.value = 0.4f;
                material.ramp.setEnable(true);
                material.ramp.gradient.getRgbP().clear();
                material.ramp.gradient.getRgbP().addAll(new GradientColor(0xFF0E1A24, 0xFF16252F, 0xFF22343C, 0xFF35494F, 0xFF556C70).getRgbP());
            } else {
                material.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
                material.color = new HDRColor(0.24f, 0.28f, 0.29f, 0.9f, 1);
                material.vertexColor = KilaMaterial.VertexColor.IGNORE;
            }
            int order = i;
            sky.output(QuadOutputContext.class).material(material, BlendMode.Preset.ALPHA).look(look -> look.setOrderInLayer(order - 100))
                    .block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES);
        }
    }

    /** The floor gets black towards its ends. */
    private static void shade(VFXGraph graph) {
        var shade = graph.system().named("shade").capacity(1).world();
        shade.spawn(SpawnBurstBlock.class).input("count", 1);
        shade.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        shade.start(SetAttributeBlock.Position.class).input("value", new Vector3f(2, -0.4955f, 2));
        shade.start(SetAttributeBlock.Size.class).input("value", 1f);
        shade.start(SetAttributeBlock.Scale.class).input("value", new Vector3f(130, 0.01f, 130));
        var material = new KilaMaterial();
        material.worldLight = false;
        material.main.texture.texture = KilaTextures.WHITE;
        material.color = new HDRColor(0.006f, 0.006f, 0.007f, 0.97f, 1);
        material.dissolve.setEnable(true);
        material.dissolve.texture.texture = KilaTextures.WHITE;
        material.dissolve.direction = KilaDissolve.Direction.RADIAL;
        material.dissolve.directionWeight = 1;
        material.dissolve.edgeWidth.value = 0;
        material.dissolve.progress.value = 0.27f;
        material.dissolve.softness = 0.37f;
        shade.output(MeshOutputContext.class).material(material, BlendMode.Preset.ALPHA).look(look -> {
            look.setModel(new MeshData(new ObjModelSource(Photon.id("models/cube.obj"))));
            look.setOrderInLayer(-5);
        });
    }

    /** Light on the floor that fades towards the dark. */
    private static void pool(VFXGraph graph) {
        var pool = graph.system().named("pool").capacity(1).world();
        pool.spawn(SpawnBurstBlock.class).input("count", 1);
        pool.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        pool.start(SetAttributeBlock.Position.class).input("value", new Vector3f(3, -0.4985f, 3));
        pool.start(SetAttributeBlock.Size.class).input("value", 1f);
        pool.start(SetAttributeBlock.Scale.class).input("value", new Vector3f(38, 0.01f, 34));
        var material = new KilaMaterial();
        material.worldLight = false;
        material.main.texture.texture = MaterialLibrary.texture("mask_round");
        material.color = new HDRColor(0.115f, 0.108f, 0.112f, 1, 1);
        pool.output(MeshOutputContext.class).material(material, BlendMode.Preset.ADDITIVE).look(look -> {
            look.setModel(new MeshData(new ObjModelSource(Photon.id("models/cube.obj"))));
            look.setOrderInLayer(-4);
        });
    }

    /** Thin light joints between large tiles. */
    private static void joints(VFXGraph graph, HDRColor color, float apart) {
        for (int i = 0; i < 2; i++) {
            var lines = graph.system().named(i == 0 ? "along" : "across").capacity(40).world();
            lines.spawn(SpawnBurstBlock.class).input("count", 40);
            lines.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
            lines.start(PositionRowsBlock.class).input("rows", i == 0 ? new Vector3f(40, 1, 1) : new Vector3f(1, 1, 40)).input("center", new Vector3f(1, -0.497f, 0)).input("extent", new Vector3f(apart * 40, 0, apart * 40));
            lines.start(SetAttributeBlock.Size.class).input("value", 1f);
            lines.start(SetAttributeBlock.Scale.class).input("value", i == 0 ? new Vector3f(0.035f, 0.01f, 100) : new Vector3f(100, 0.01f, 0.035f));
            var material = new KilaMaterial();
            material.worldLight = false;
            material.main.texture.texture = KilaTextures.WHITE;
            material.color = color;
            lines.output(MeshOutputContext.class).material(material, BlendMode.Preset.ALPHA).look(look -> {
                look.setModel(new MeshData(new ObjModelSource(Photon.id("models/cube.obj"))));
                look.setOrderInLayer(-3);
            });
        }
    }

    /** The dull light of the sky on a floor that shines. */
    private static void sheen(VFXGraph graph) {
        var sheen = graph.system().named("sheen").capacity(1).world();
        sheen.spawn(SpawnBurstBlock.class).input("count", 1);
        sheen.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        sheen.start(SetAttributeBlock.Position.class).input("value", new Vector3f(0, -0.4985f, 0));
        sheen.start(SetAttributeBlock.Size.class).input("value", 1f);
        sheen.start(SetAttributeBlock.Scale.class).input("value", new Vector3f(100, 0.01f, 100));
        var material = new KilaMaterial();
        material.worldLight = false;
        material.main.texture.texture = KilaTextures.WHITE;
        material.color = new HDRColor(0.045f, 0.055f, 0.07f, 1, 1);
        sheen.output(MeshOutputContext.class).material(material, BlendMode.Preset.ADDITIVE).look(look -> {
            look.setModel(new MeshData(new ObjModelSource(Photon.id("models/cube.obj"))));
            look.setOrderInLayer(-4);
        });
    }

    private static void dark(ScenarioBuilder s) {
        lens(s, 40);
        s.step("a sky", ctx -> VfxTest.graph("sky", graph -> {
            stormy(graph);
            joints(graph, new HDRColor(0.3f, 0.32f, 0.36f, 0.6f, 1), 2.5f);
            sheen(graph);
        }));
        build(s, "dark tiles at dusk", level -> {
            level.setDayTime(14500);
            floor(level, Blocks.GRAY_CONCRETE, Blocks.GRAY_CONCRETE, 4, 0);
        }, new Vec3(0, 2.6, 16.4), new Vec3(0, 4, 0));
        builds(s, "boiling_dome");
        builds(s, "dark_whirlwind");
        var spells = new ArrayList<BlockEffectExecutor>();
        film(s, "void", t -> {
            t.step("play them", ctx -> {
                VfxTest.glError();
                VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VfxTest.path("sky")));
                spells.clear();
                spells.add(VfxTest.play(ctx, ORIGIN.get().offset(-6, 0, -4), VfxTest.emitter(VFXPresets.path("boiling_dome"))));
                spells.add(VfxTest.play(ctx, ORIGIN.get().offset(4, 0, 0), VfxTest.emitter(VFXPresets.path("dark_whirlwind"))));
            });
            for (var moment : new float[]{0.4f, 0.9f, 2, 2.33f, 2.67f, 3, 3.33f, 3.67f, 4, 4.5f, 5}) shot(t, "void", moment);
            closely(t, "void_a", 24, 0.25f);
            t.step("end them, not the sky", ctx -> spells.forEach(spell -> spell.getRuntime().destroy(false)));
            for (int i = 0; i < 4; i++) t.ticks(4).screenshot("void_ends_" + i);
            ends(t, "void");
        });
        lens(s, 70);
    }

    // ---- 20 ----------------------------------------------------------------------------------

    private static final double[][] STRUCK = {{0.9, 0.3}, {-2.6, 0.5}, {-0.5, 0.2}, {2.6, 0.5}};

    private static void slash(ScenarioBuilder s) {
        build(s, "a dark floor under one lamp", level -> {
            level.setDayTime(18000);
            floor(level, Blocks.POLISHED_DEEPSLATE, Blocks.POLISHED_DEEPSLATE, 9, 0);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
                block(level, x, HIGH, z, Blocks.BLACK_CONCRETE);
                if (Math.max(Math.abs(x), Math.abs(z)) == LONG) for (int y = 0; y < HIGH; y++) block(level, x, y, z, Blocks.BLACK_CONCRETE);
            }
            for (int[] lamp : new int[][]{{-4, -1}, {-1, 2}, {3, 3}, {-4, 4}}) lamp(level, lamp[0], 1, lamp[1], 13);
            figure(level, "caster", 0, 0, 0, 0, Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS)
                    .setItemSlot(EquipmentSlot.MAINHAND, Items.IRON_SWORD.getDefaultInstance());
            for (int i = 0; i < 4; i++) {
                var victim = figure(level, "victim" + i, STRUCK[i][0], 0, STRUCK[i][1] - 9, new float[]{60, -60, -60, 60}[i], Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS);
                for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    victim.getItemBySlot(slot).set(DataComponents.DYED_COLOR, new DyedItemColor(0x35302D, false));
                }
                victim.setItemSlot(EquipmentSlot.MAINHAND, Items.STONE_SWORD.getDefaultInstance());
            }
        }, new Vec3(0, 3.5, 3.4), new Vec3(0, 0.75, 0));
        builds(s, "water_slash");
        film(s, "slash", t -> {
            play(t, "water_slash");
            act(t, time -> {
                with("caster", stand -> {
                    float strikes = moves(time, 0, 4.72f, 0.3f, 1, 5.33f, 0.16f, 2), up = moves(time, 0, 5.95f, 0.22f, 1, 6.87f, 0.21f, 0), lands = moves(time, 0, 6.87f, 0.2f, 1);
                    put(stand, Mth.lerp(lands, strikes < 1 ? -1.7 * strikes : Mth.lerp(strikes - 1, -1.7, 0.4), 0.5), 2.4 * Mth.smoothstep(up), Mth.lerp(lands, 0.5 * Math.min(1, strikes), -0.2));
                    float arm = moves(time, -35, 1.4f, 0.12f, -190, 1.88f, 0.06f, -40, 1.94f, 0.06f, -170, 4.3f, 0.3f, -60, 5.3f, 0.06f, -100, 6.1f, 0.2f, -185, 7, 0.1f, -40, 8, 0.6f, -150, 10.4f, 0.8f, -30);
                    stand.setRightArmPose(new Rotations(arm, moves(time, -30, 1.88f, 0.1f, 20, 4.72f, 0.1f, 50, 5.33f, 0.12f, -50, 6, 0.2f, 0), 0));
                    stand.setLeftArmPose(new Rotations(moves(time, -40, 1.88f, 0.1f, 25), 0, -20));
                    stand.setHeadPose(new Rotations(moves(time, 12, 6.8f, 0.2f, 30, 8, 0.5f, 10), 0, 0));
                    float apart = moves(time, 8, 1.85f, 0.1f, 28, 10.4f, 0.6f, 4);
                    stand.setRightLegPose(new Rotations(-apart, 0, 3));
                    stand.setLeftLegPose(new Rotations(apart, 0, -3));
                });
                for (int i = 0; i < 4; i++) {
                    int each = i;
                    float hit = new float[]{4.95f, 5.38f, 7.12f, 7.12f}[i], comes = i < 2 ? 3.9f : 5.9f;
                    with("victim" + i, stand -> {
                        float near = moves(time, 0, comes, 0.75f, 1), thrown = moves(time, 0, hit, 0.6f, 1), gone = moves(time, 0, hit + 0.6f, 0.3f, 1), steps = Mth.sin(time * 14) * (near < 1 ? 1 : 0.15f), side = each % 3 == 0 ? 1 : -1;
                        put(stand, STRUCK[each][0] + side * 2.6 * thrown, 1.5 * Mth.sin(thrown * Mth.PI) - 4 * gone - (near > 0 ? 0 : 6), STRUCK[each][1] - 4.5 * (1 - near) - 1.5 * thrown);
                        stand.setRightArmPose(new Rotations(-80 - 60 * thrown, 0, 20 + 40 * thrown));
                        stand.setLeftArmPose(new Rotations(-20 - 90 * thrown, 0, -20 - 60 * thrown));
                        stand.setBodyPose(new Rotations(-40 * thrown, 0, side * 30 * thrown));
                        stand.setRightLegPose(new Rotations(steps * 30 - 50 * thrown, 0, 5));
                        stand.setLeftLegPose(new Rotations(steps * -30 - 20 * thrown, 0, -5));
                    });
                }
                double dash = Mth.smoothstep(moves(time, 0, 4.4f, 0.6f, 1, 5.7f, 0.5f, 0)), leap = Mth.smoothstep(moves(time, 0, 5.8f, 0.5f, 1, 7.4f, 1.2f, 0.4f));
                view(new Vec3(-0.6 * dash + 0.3 * leap, 3.5 + 0.3 * dash + leap, 3.4 + 0.8 * dash + 1.4 * leap), new Vec3(-0.7 * dash + 0.3 * leap, 0.75 + 0.7 * leap, 0.4 * dash + 0.3 * leap));
            });
            for (var moment : new float[]{0.3f, 0.8f, 1.5f, 1.9f}) shot(t, "slash", moment);
            closely(t, "slash_a", 16, 0.1f);
            for (var moment : new float[]{1.94f, 2, 2.07f, 2.14f, 2.27f, 2.4f, 2.57f, 2.77f, 3.03f, 3.3f, 3.5f, 3.77f, 4.2f, 4.9f}) shot(t, "slash", moment);
            closely(t, "slash_b", 16, 0.15f);
            for (var moment : new float[]{5, 5.07f, 5.17f, 5.4f, 5.5f, 5.65f, 5.83f, 6.23f, 6.5f, 6.94f, 7.04f}) shot(t, "slash", moment);
            closely(t, "slash_c", 16, 0.15f);
            for (var moment : new float[]{7.1f, 7.17f, 7.27f, 7.37f, 7.5f, 7.67f, 7.83f, 8.1f, 8.57f, 9, 9.5f, 10.3f}) shot(t, "slash", moment);
            ends(t, "water_slash");
        });
    }

    // ---- 22 ----------------------------------------------------------------------------------

    /** Seconds: the blows of the preset, and how long their pictures take. */
    private static final float FIRST_BLOW = 0.8f, NEXT_BLOW = 2.4f, SHOWN = 16 / 30f;

    /** The picture that is shown whatever the effect does, to look at it. */
    private static int held;

    private static void hold(RenderFrameEvent.Pre event) {
        if (held == 0 || Minecraft.getInstance().level == null) return;
        var middle = at(0, 1.3, 0);
        PostEffectStack.GLOBAL.submit(PhotonPostFX.parsePath("impact_frames"), Map.of("Picture", (float) held, "Seed", 3f,
                "Center", PostFXCamera.find(new Vector3d(middle.x, middle.y, middle.z), PostEffectStack.GLOBAL)), 1);
        for (var name : new String[]{"silver", "rose"}) with(name, stand -> PostEffectStack.GLOBAL.mask(List.of(stand), "", false));
    }

    private static void impact(ScenarioBuilder s) {
        s.step("listen", ctx -> NeoForge.EVENT_BUS.addListener(VfxMagicTargets::hold));
        build(s, "a white court", level -> {
            level.setDayTime(3000);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
                block(level, x, -1, z, Math.floorMod(x + z, 2) == 0 ? Blocks.SMOOTH_STONE : Blocks.POLISHED_ANDESITE);
            }
            for (int x = -LONG; x <= LONG; x++) for (int y = 0; y < 7; y++) for (int z : new int[]{-11, -12}) block(level, x, y, z, Blocks.QUARTZ_BLOCK);
            for (int y = 0; y < 9; y++) for (int x = -4; x <= -2; x++) for (int z = -10; z <= -8; z++) block(level, x, y, z, Blocks.SMOOTH_QUARTZ);
            figure(level, "silver", -0.62, 0, 0.1, -80, Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS);
            var rose = figure(level, "rose", 0.62, 0, -0.1, 100, Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS);
            for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                rose.getItemBySlot(slot).set(DataComponents.DYED_COLOR, new DyedItemColor(0xC08C88, false));
            }
        }, new Vec3(-0.7, 1.75, 2.9), new Vec3(-0.4, 0.95, 0));
        builds(s, "impact_frames");
        film(s, "impact", t -> {
            play(t, "impact_frames");
            t.step("when", ctx -> {
                VfxTest.playing().getRuntime().setVariable("first", FIRST_BLOW);
                VfxTest.playing().getRuntime().setVariable("every", NEXT_BLOW);
            });
            act(t, time -> {
                float next = FIRST_BLOW + NEXT_BLOW;
                float blow = Math.max(moves(time, 0, FIRST_BLOW - 0.35f, 0.2f, -0.5f, FIRST_BLOW - 0.1f, 0.1f, 1, FIRST_BLOW + SHOWN, 0.4f, 0),
                        moves(time, 0, next - 0.35f, 0.2f, -0.5f, next - 0.1f, 0.1f, 1, next + SHOWN, 0.4f, 0));
                float hit = Math.max(moves(time, 0, FIRST_BLOW - 0.02f, 0.05f, 1, FIRST_BLOW + SHOWN + 0.1f, 0.5f, 0), moves(time, 0, next - 0.02f, 0.05f, 1, next + SHOWN + 0.1f, 0.5f, 0));
                boolean left = time > FIRST_BLOW + 1.2f;
                with("silver", stand -> {
                    var out = new Rotations(-55 - 42 * blow, 18 * blow, 0);
                    var back = new Rotations(-70 + 45 * blow, -30, 0);
                    stand.setRightArmPose(left ? back : out);
                    stand.setLeftArmPose(left ? out : back);
                    stand.setBodyPose(new Rotations(10 * blow, (left ? 24 : -24) * blow, 0));
                    stand.setHeadPose(new Rotations(6 * blow, 0, 0));
                    stand.setLeftLegPose(new Rotations(left ? 26 : -30, 0, -4));
                    stand.setRightLegPose(new Rotations(left ? -30 : 26, 0, 4));
                    put(stand, -0.62 + 0.12 * blow, 0, 0.1);
                });
                with("rose", stand -> {
                    stand.setRightArmPose(new Rotations(-80 + 25 * hit, -25, 10 + 40 * hit));
                    stand.setLeftArmPose(new Rotations(-80 - 20 * hit, 25, -10 - 30 * hit));
                    stand.setHeadPose(new Rotations(-32 * hit, (left ? -35 : 35) * hit, 0));
                    stand.setBodyPose(new Rotations(-14 * hit, 0, 0));
                    stand.setLeftLegPose(new Rotations(-20 - 12 * hit, 0, -4));
                    stand.setRightLegPose(new Rotations(22, 0, 4));
                    put(stand, 0.62 + 0.18 * hit, 0, -0.1);
                });
            });
            shot(t, "impact", FIRST_BLOW - 0.15f);
            closely(t, "impact_a", 24, 0.25f);
            for (int beat : new int[]{0, 5, 7, 11, 13}) shot(t, "impact", FIRST_BLOW + (beat + 0.5f) / 30);
            for (var after : new float[]{0.06f, 0.16f, 0.4f}) shot(t, "impact", FIRST_BLOW + SHOWN + after);
            for (int beat : new int[]{0, 5, 7, 11, 13}) shot(t, "impact", FIRST_BLOW + NEXT_BLOW + (beat + 0.5f) / 30);
            if (Boolean.getBoolean("photon.vfx.motion")) {
                for (int picture : new int[]{1, 4, 5, 6, 7, 8}) {
                    t.step("hold " + picture, ctx -> {
                        VfxCost.end("before");
                        VfxCost.begin();
                        held = picture;
                    }).ticks(12).step("cost", ctx -> VfxCost.end("picture " + picture)).screenshot("impact_held_" + picture);
                }
                t.step("go on", ctx -> held = 0);
            }
            ends(t, "impact_frames");
        });
    }

    // ---- 21 ----------------------------------------------------------------------------------

    private static void great(ScenarioBuilder s) {
        build(s, "a pale floor in the dark", level -> {
            level.setDayTime(18000);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
                block(level, x, -1, z, Math.floorMod(x, 5) == 0 || Math.floorMod(z, 5) == 0 ? Blocks.STONE : Blocks.SMOOTH_STONE);
            }
            for (int x = -6; x <= 4; x += 5) for (int z = -4; z <= 4; z += 4) lamp(level, x, 6, z, 14);
            // no moon: it would make the floor blue
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) block(level, x, 17, z, Blocks.BLACK_CONCRETE);
            figure(level, "caster", 0, 0, 0, 90, Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS);
            figure(level, "victim", -3.2, 0, 0, -90, Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS);
        }, new Vec3(0.3, 2.9, 4.5), new Vec3(-1.45, 0.85, 0));
        builds(s, "great_sword");
        film(s, "great", t -> {
            play(t, "great_sword");
            act(t, time -> {
                with("caster", stand -> {
                    float pitch = moves(time, 205, 2.1f, 0.3f, 212, 2.45f, 0.13f, -27, 3.15f, 0.12f, 128, 3.95f, 0.1f, -27, 4.55f, 0.4f, 92, 6.1f, 0.35f, -2, 7.05f, 0.35f, 208, 7.55f, 0.12f, -27,
                            8.15f, 0.12f, 205, 8.8f, 0.35f, 150, 9.3f, 0.1f, 4, 10.1f, 0.45f, 96, 12, 0.5f, 208);
                    stand.setLeftArmPose(new Rotations(-90 - pitch, 0, 0));
                    stand.setRightArmPose(new Rotations(moves(time, 0, 0.2f, 0.3f, -175, 1.5f, 0.4f, -30, 5.1f, 0.15f, 30, 6.6f, 0.1f, 50), 0, 10));
                    stand.setHeadPose(new Rotations(moves(time, 10, 0.3f, 0.3f, -25, 1.6f, 0.3f, 5, 4.6f, 0.4f, -15, 6.1f, 0.3f, 5), 0, 0));
                    float lunge = moves(time, 0, 6.6f, 0.07f, 1.5f, 7.05f, 0.35f, 0);
                    stand.setRightLegPose(new Rotations(lunge * -25, 0, 0));
                    stand.setLeftLegPose(new Rotations(lunge * 25, 0, 0));
                    put(stand, -lunge, 0, 0);
                });
                with("victim", stand -> {
                    float hit = 0;
                    for (float each : new float[]{2.54f, 3.2f, 4, 6.65f, 7.64f, 8.2f, 9.38f}) if (time > each) hit = Math.max(hit, 1 - (time - each) / 0.6f);
                    stand.setBodyPose(new Rotations(-14 * hit, 8 * hit, 0));
                    stand.setHeadPose(new Rotations(-22 * hit, 0, 0));
                    stand.setRightArmPose(new Rotations(-60 - 50 * hit, 0, 14 + 40 * hit));
                    stand.setLeftArmPose(new Rotations(-60 - 40 * hit, 0, -14 - 40 * hit));
                });
            });
            t.step("on whom", ctx -> {
                var victim = ctx.level().getEntity(FIGURES.get("victim"));
                VfxTest.playing().getRuntime().setVariable("body", new EntityModelSource(victim).setHides(true).setHidesAfter(9.4f));
            });
            for (var moment : new float[]{0.3f, 0.55f, 0.8f, 1.05f}) shot(t, "great", moment);
            closely(t, "great_a", 12, 0.15f);
            for (var moment : new float[]{1.25f, 1.8f, 2.4f}) shot(t, "great", moment);
            closely(t, "great_b", 18, 0.05f);
            for (var moment : new float[]{2.52f, 2.62f, 2.8f, 3.05f, 3.25f, 3.45f, 3.8f, 4.02f, 4.12f, 4.4f, 4.9f, 5.3f}) shot(t, "great", moment);
            closely(t, "great_c", 12, 0.15f);
            for (var moment : new float[]{5.45f, 5.8f, 6.3f, 6.55f}) shot(t, "great", moment);
            closely(t, "great_d", 18, 0.1f);
            for (var moment : new float[]{6.7f, 6.85f, 7.1f, 7.68f}) shot(t, "great", moment);
            for (var moment : new float[]{7.85f, 8.25f, 8.45f, 8.9f, 9.42f, 9.6f, 10, 10.4f, 10.8f, 11.3f, 12, 13}) shot(t, "great", moment);
            ends(t, "great_sword");
        });
    }

    // ---- 18 ----------------------------------------------------------------------------------

    /** What is seen through the ring: a path between cherry trees, up to a gate, in the light of day. */
    private static void grove(ServerLevel level, int away) {
        for (int x = -24; x <= 24; x++) for (int z = -42; z <= 0; z++) {
            int high = (int) Math.max(0, (Math.abs(x) - 6 + Math.sin(z * 0.35 + x) * 1.6) / 2.2 + (z < -30 ? (-30 - z) / 2.0 : 0));
            boolean path = Math.abs(x + Math.round(Math.sin(z * 0.2) * 1.5)) < 2 && z > -32;
            for (int y = 0; y <= Math.min(high, 9); y++) block(level, x, y - 1, z - away, path ? Blocks.DIRT_PATH : y < high ? Blocks.DIRT : Blocks.MOSS_BLOCK);
            if (!path && high < 3 && Math.floorMod(x * 31 + z * 17, 23) == 0) block(level, x, high, z - away, Blocks.PINK_TULIP);
        }
        for (var tree : new int[][]{{-5, -7, 5}, {6, -11, 6}, {-7, -17, 6}, {5, -22, 5}, {-4, -27, 7}, {9, -4, 5}, {11, -18, 7}}) {
            for (int y = 0; y < tree[2]; y++) block(level, tree[0], y, tree[1] - away, Blocks.CHERRY_LOG);
            for (int x = -4; x <= 4; x++) for (int y = -1; y <= 3; y++) for (int z = -4; z <= 4; z++) {
                if (x * x + z * z + y * y * 3.2 < 14.5 + Math.floorMod(x * 7 + y * 5 + z * 3, 4)) set(level, ORIGIN.get().offset(tree[0] + x, tree[2] + y, tree[1] + z - away), Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
            }
        }
        for (int side = -1; side <= 1; side += 2) for (int y = 0; y < 8; y++) block(level, side * 3, y, -31 - away, Blocks.CRIMSON_PLANKS);
        for (int x = -5; x <= 5; x++) for (int y = 0; y < 2; y++) block(level, x, 6 + y * 2, -31 - away, y == 1 ? Blocks.POLISHED_BLACKSTONE : Blocks.CRIMSON_PLANKS);
    }

    private static void portal(ScenarioBuilder s) {
        build(s, "pale tiles at dusk", level -> {
            level.setDayTime(13100);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
                block(level, x, -1, z, Math.floorMod(Math.floorDiv(x, 3) + Math.floorDiv(z, 3), 2) == 0 ? Blocks.WHITE_CONCRETE : Blocks.LIGHT_GRAY_CONCRETE);
            }
            grove(level, -72);
        }, new Vec3(1.1, 1.8, 5.9), new Vec3(0.2, 2.35, 0));
        s.timeoutMs(30_000).waitUntil("the client has what is far away, too", ctx -> !ctx.level().getBlockState(ORIGIN.get().offset(3, 0, 41)).isAir()
                && !ctx.level().getBlockState(ORIGIN.get().offset(-20, 0, 34)).isAir());
        builds(s, "spark_portal");
        film(s, "spark_portal", t -> {
            t.step("play it", ctx -> {
                VfxTest.glError();
                VfxCost.begin();
                VfxTest.play(ctx, ORIGIN.get().above(2), VfxTest.emitter(VFXPresets.path("spark_portal")));
                VfxTest.rate(0.0001f);
            }).ticks(30).step("go", ctx -> VfxTest.rate(1));
            act(t, time -> VfxTest.playing().getRuntime().setVariable("radius", moves(time, 1.3f, 1.6f, 0.5f, 1.9f, 3.4f, 0.4f, 1, 4.4f, 0.6f, 2)));
            for (var moment : new float[]{0.25f, 0.5f, 0.8f, 1.4f, 1.9f, 2.2f, 2.8f}) shot(t, "spark_portal", moment);
            closely(t, "portal_a", 24, 0.12f);
            for (var moment : new float[]{3.3f, 3.6f, 3.9f, 4.3f, 4.7f, 5, 6}) shot(t, "spark_portal", moment);
            t.step("other colours", ctx -> {
                VfxTest.playing().getRuntime().setVariable("hot", new HDRColor(0.75f, 1, 0.35f, 1, 0.9f));
                VfxTest.playing().getRuntime().setVariable("cool", new HDRColor(0.1f, 0.9f, 0.45f, 1, 1.4f));
                VfxTest.playing().getRuntime().setVariable("glow", new HDRColor(0.1f, 0.85f, 0.4f, 1, 0.6f));
            });
            shot(t, "spark_portal", 8);
            t.step("end it", ctx -> VfxTest.leave());
            for (int i = 0; i < 4; i++) t.ticks(4).screenshot("portal_ends_" + i);
            ends(t, "spark_portal");
        });
    }

    // ---- 50 ----------------------------------------------------------------------------------

    private static void serpent(ScenarioBuilder s) {
        build(s, "dark tiles at night", level -> {
            level.setDayTime(18000);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) block(level, x, -1, z, Math.floorMod(x + z, 2) == 0 ? Blocks.POLISHED_BLACKSTONE : Blocks.POLISHED_DEEPSLATE);
            figure(level, "caster", 1.2, 1.4, -1.2, -10, Items.CHAINMAIL_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS).setRightArmPose(new Rotations(-75, -30, 0));
        }, new Vec3(-10, 5.2, 2.6), new Vec3(0, 3.5, 2.6));
        builds(s, "spirit_serpent");
        film(s, "serpent", t -> {
            play(t, "spirit_serpent");
            closely(t, "serpent_a", 24, 0.25f);
            for (var moment : new float[]{0.3f, 0.5f, 0.7f, 0.9f, 1.15f, 1.4f, 1.6f, 1.8f, 2f, 2.3f, 2.8f, 3.6f, 4.6f}) shot(t, "serpent", moment);
            until(t, 5.3f);
            closely(t, "serpent_b", 24, 0.15f);
            for (var moment : new float[]{5.6f, 5.84f, 6.0f, 6.3f, 6.8f, 7.6f, 8.6f}) shot(t, "serpent", moment);
            t.step("end it", ctx -> VfxTest.leave());
            for (int i = 0; i < 4; i++) t.ticks(6).screenshot("serpent_ends_" + i);
            ends(t, "spirit_serpent");
        });
    }

    private static void ward(ScenarioBuilder s) {
        build(s, "dark tiles at night", level -> {
            level.setDayTime(18000);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) block(level, x, -1, z, Math.floorMod(x + z, 2) == 0 ? Blocks.POLISHED_BLACKSTONE : Blocks.POLISHED_DEEPSLATE);
            for (int x = -8; x <= 8; x += 4) for (int z = -8; z <= 8; z += 4) lamp(level, x, 4, z, 7);
            figure(level, "caster", 0, 0, 0, 20, Items.CHAINMAIL_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS);
        }, new Vec3(0, 4, 6.6), new Vec3(0, 1.5, 0));
        builds(s, "ward_orb");
        film(s, "ward", t -> {
            play(t, "ward_orb");
            act(t, time -> with("caster", stand -> {
                put(stand, 0, moves(time, 0, 0.6f, 0.7f, 1.3f), 0);
                stand.setRightArmPose(new Rotations(moves(time, 0, 0.6f, 0.4f, -60, 1.5f, 0.2f, -95), 0, moves(time, 0, 0.6f, 0.4f, 60, 1.5f, 0.2f, 0)));
                stand.setLeftArmPose(new Rotations(moves(time, 0, 0.6f, 0.4f, -60), 0, moves(time, 0, 0.6f, 0.4f, -60)));
            }));
            for (var moment : new float[]{0.15f, 0.4f, 0.75f, 1, 1.25f, 1.45f, 1.55f, 1.65f, 1.8f, 1.95f, 2.2f, 2.6f, 3, 3.5f, 4}) shot(t, "ward", moment);
            closely(t, "ward_a", 12, 0.4f);
            t.step("end it", ctx -> VfxTest.leave());
            for (int i = 0; i < 5; i++) t.ticks(3).screenshot("ward_ends_" + i);
            ends(t, "ward_orb");
        });
    }

    /** Looks at it from there in this tick, on the client alone: smoothly from one to the next. */
    private static void view(Vec3 from, Vec3 to) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        var eye = at(from.x, from.y, from.z);
        var way = at(to.x, to.y, to.z).subtract(eye);
        player.setPos(eye.x, eye.y - player.getEyeHeight(), eye.z);
        player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        player.setXRot((float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
    }

    /** A bright band all around, as high as whoever looks: where the sky begins. */
    private static void horizon(ScenarioBuilder s) {
        s.step("a bright horizon", ctx -> VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VfxTest.graph("horizon", graph -> {
            var band = graph.system().named("band").capacity(1);
            band.spawn(SpawnBurstBlock.class).input("count", 1);
            band.start(SetAttributeBlock.Lifetime.class).input("value", 60f);
            var eye = graph.node(SplitNode.class);
            graph.connect(graph.node(CameraNode.class).model(), "position", eye.model(), "in");
            for (int i = 0; i < 3; i++) {
                float high = i == 0 ? 1.1f : i == 1 ? 5 : 22, bright = i == 0 ? 0.75f : i == 1 ? 0.35f : 0.5f;
                var material = new KilaMaterial();
                material.main.texture.texture = MaterialLibrary.texture("trail_soft");
                material.worldLight = false;
                material.doubleSided = true;
                material.alphaClip = 0;
                material.blend = BlendMode.Preset.ADDITIVE;
                var output = band.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(material, BlendMode.Preset.ADDITIVE)
                        .look(look -> {
                            look.setModel(new MeshData(new ObjModelSource(Photon.id("models/vfx/tube.obj"))));
                            look.setOrderInLayer(-5);
                        });
                output.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES).input("forward", new Vector3f(0, 1, 0)).input("up", new Vector3f(0, 0, 1));
                var foot = graph.node(CombineNode.class);
                graph.connect(eye.model(), "g", foot.model(), "g");
                graph.connect(foot.model(), "rgb", output.block(SetAttributeBlock.Position.class).model(), "value");
                output.block(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).input("value", new Vector3f(0, high / -2, 0));
                output.block(SetAttributeBlock.Size.class).input("value", 1f);
                output.block(SetAttributeBlock.Scale.class).input("value", new Vector3f(54, 54, high));
                output.block(SetAttributeBlock.Color.class).input("value", i < 2 ? new HDRColor(0.8f, 0.86f, 1, 1, bright) : new HDRColor(0.35f, 0.5f, 0.62f, 1, bright));
            }
            graph.arrange();
        }))));
    }

    private static void storm(ScenarioBuilder s) {
        build(s, "a dark floor under a bright horizon", level -> {
            floor(level, Blocks.GRAY_CONCRETE, Blocks.GRAY_CONCRETE, 9, 14);
            for (int x = -LONG; x <= LONG; x++) for (int z = -LONG; z <= LONG; z++) {
                double away = Math.hypot(x, z);
                if (away > LONG - 1.2 && away < LONG + 0.5) for (int y = 0; y < HIGH; y++) block(level, x, y, z, Blocks.BLACK_CONCRETE);
            }
            for (int[] lamp : new int[][]{{-5, 1}, {5, 1}, {0, -4}, {-7, -7}, {7, -7}}) lamp(level, lamp[0], 1, lamp[1], 12);
            figure(level, "caster", 0, 0, 0, 180, Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS)
                    .setItemSlot(EquipmentSlot.MAINHAND, Items.TRIDENT.getDefaultInstance());
            for (int i = 0; i < 3; i++) {
                var victim = figure(level, "victim" + i, VICTIMS[i][0], 0, VICTIMS[i][1], i * 40 - 40, Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS);
                for (var slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    victim.getItemBySlot(slot).set(DataComponents.DYED_COLOR, new DyedItemColor(0xB02A18, false));
                }
            }
        }, new Vec3(0, 2.1, 5.2), new Vec3(0, 2.2, -3));
        builds(s, "water_storm");
        horizon(s);
        film(s, "water_storm", t -> {
            play(t, "water_storm");
            t.step("who is in it", ctx -> {
                var runtime = VfxTest.playing().getRuntime();
                runtime.setVariable("caster", new EntityModelSource(ctx.level().getEntity(FIGURES.get("caster"))));
                for (int i = 0; i < 3; i++) runtime.setVariable(new String[]{"first", "second", "third"}[i] + "Body", new EntityModelSource(ctx.level().getEntity(FIGURES.get("victim" + i))));
            });
            act(t, time -> {
                with("caster", stand -> {
                    float up = moves(time, 0, 2.55f, 0.5f, 1), sways = Mth.sin(time * 1.7f);
                    put(stand, 0, 2 * Mth.smoothstep(up) + up * sways * 0.06 - 1.7 * Mth.smoothstep(moves(time, 0, 7.73f, 0.07f, 1)), 0);
                    float reach = moves(time, 0, 0, 0.1f, 1, 0.5f, 0.2f, 0.4f, 0.8f, 0.1f, 1, 1.4f, 0.2f, 0.2f), wide = moves(time, 0, 2.6f, 0.4f, 1, 6.2f, 1.2f, 0.25f, 7.72f, 0.08f, 1.25f, 8.6f, 0.4f, 0.4f);
                    stand.setRightArmPose(new Rotations(-85 * reach - 20 * wide, 0, 75 * wide));
                    stand.setLeftArmPose(new Rotations(-85 * reach - 20 * wide, 0, -75 * wide));
                    stand.setHeadPose(new Rotations(-18 * wide, 0, 0));
                });
                for (int i = 0; i < 3; i++) {
                    int each = i;
                    with("victim" + i, stand -> {
                        float up = (float) Mth.smoothstep(moves(time, 0, 0.35f, 0.5f, 1)) - moves(time, 0, 1.55f, 0.35f, 1), flails = Mth.sin(time * 7 + each * 2), caught = moves(time, 0, 0.1f, 0.2f, 1);
                        put(stand, VICTIMS[each][0], 3.2 * up + 0.08 * up * Mth.sin(time * 4 + each), VICTIMS[each][1]);
                        stand.setRightArmPose(new Rotations(caught * (-60 + 25 * flails), 0, 14 + 60 * caught));
                        stand.setLeftArmPose(new Rotations(caught * (-40 - 25 * flails), 0, -14 - 50 * caught));
                        stand.setRightLegPose(new Rotations(caught * 22 * flails, 0, 4 + 8 * caught));
                        stand.setLeftLegPose(new Rotations(caught * -22 * flails, 0, -4 - 8 * caught));
                        stand.setHeadPose(new Rotations(caught * -20, 0, 0));
                    });
                }
                double back = Mth.smoothstep(moves(time, 0, 2.05f, 0.9f, 1));
                view(new Vec3(0, Mth.lerp(back, 2.1, 6.2), Mth.lerp(back, 5.2, 7)), new Vec3(0, Mth.lerp(back, 2.2, 1.9), Mth.lerp(back, -3, -0.4)));
            });
            for (var moment : new float[]{0.13f, 0.3f, 0.55f, 1f, 1.42f, 1.52f, 1.6f, 1.75f, 1.95f, 2.8f, 3.05f}) shot(t, "water_storm", moment);
            closely(t, "storm_a", 24, 0.15f);
            for (var moment : new float[]{3.3f, 3.6f, 4.2f, 5f, 5.8f, 6.8f, 7.3f, 7.7f}) shot(t, "water_storm", moment);
            closely(t, "storm_b", 24, 0.1f);
            for (var moment : new float[]{7.79f, 7.85f, 7.95f, 8.1f, 8.3f, 8.6f, 9f}) shot(t, "water_storm", moment);
            ends(t, "water_storm");
        });
    }
}
