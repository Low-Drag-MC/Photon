package com.lowdragmc.photon.client.vfx.graph;

import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.circle;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.down;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.fade;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.gradient;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.overLife;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.puffs;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.texture;

import com.lowdragmc.lowdraglib2.editor.resource.BuiltinPath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlockTextureSheetMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.AbstractForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttractBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CarriedBySmokeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FlockBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillInBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LimitSpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ScreenSizeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VortexBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.circle;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.down;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.fade;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.gradient;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.overLife;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.puffs;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.texture;

/** The graphs Photon brings along, built in code so that they follow changes to the nodes. */
public final class VFXPresets {
    /** The page of the library everybody sees first. */
    public static final String BASICS = "built-in";
    /** The graph a new object plays. */
    public static final String FIRST = "fountain";
    private static final Map<String, Map<String, Consumer<VFXGraph>>> GROUPS = new LinkedHashMap<>();
    private static final Map<String, IResourcePath> PATHS = new HashMap<>();

    static {
        var basics = group(BASICS);
        basics.put("sparks", VFXPresets::sparks);
        basics.put("fireworks", VFXPresets::fireworks);
        basics.put("vortex", VFXPresets::vortex);
        basics.put("ribbons", VFXPresets::ribbons);
        basics.put("mesh_dust", VFXPresets::meshDust);
        basics.put("flock", VFXPresets::flock);
        basics.put("colliding_balls", SwarmPresets::collidingBalls);
        var fire = group("fire");
        fire.put("fire", VFXPresets::fire);
        fire.put("explosion", VFXPresets::explosion);
        fire.put("meteor_impact", MeteorPreset::build);
        fire.put("cartoon_blasts", BlastsPreset::build);
        fire.put("smoke", VFXPresets::smoke);
        fire.put("tactical_smoke", TacticalSmokePreset::build);
        fire.put("burning_gas", VFXPresets::burningGas);
        fire.put("missile_swarm", MissileSwarmPreset::build);
        fire.put("fire_ribbons", FireRibbonsPreset::build);
        fire.put("rotor_wash", RotorWashPreset::build);
        var water = group("water");
        water.put("pond", PondPreset::build);
        water.put("sea_shore", ShorePreset::build);
        water.put("water_jet", LiquidPresets::jet);
        water.put("force_field", LiquidPresets::forceField);
        water.put("floodgate", LiquidPresets::floodgate);
        water.put("sand", LiquidPresets::sand);
        var nature = group("nature");
        nature.put("rain", VFXPresets::rain);
        nature.put("snow", VFXPresets::snow);
        nature.put("wind_field", WindPreset::build);
        nature.put("sandstorm", SandstormPreset::build);
        nature.put("fish_school", FishPreset::build);
        nature.put("silverfish_horde", HordePreset::build);
        nature.put("swimming_cells", CellsPreset::build);
        nature.put("anemones", RopesPreset::anemones);
        nature.put("mycelium", MyceliumPreset::build);
        nature.put("stone_patterns", StonesPreset::patterns);
        var creatures = group("creatures");
        creatures.put("gommage", CreaturePresets::gommage);
        creatures.put("ink_dissolve", CreaturePresets::inkDissolve);
        creatures.put("teleport_out", CreaturePresets::teleportOut);
        creatures.put("teleport_in", CreaturePresets::teleportIn);
        creatures.put("afterimage", CreaturePresets::afterimage);
        creatures.put("polygon_swap", PolygonSwapPreset::build);
        creatures.put("living_lightning", LivingLightningPreset::build);
        var magic = group("magic");
        magic.put("guardian", GuardianPreset::build);
        magic.put("hammer_strike", HammerPreset::build);
        magic.put("chain_lightning", LightningPreset::chain);
        magic.put("smoke_portal", PortalPreset::build);
        magic.put("reactive_smoke", ReactiveSmokePreset::build);
        magic.put("haunted_shelf", BooksPreset::build);
        magic.put("breaking_statue", BreakingStatuePreset::build);
        magic.put("frost_prison", FrostPrisonPreset::build);
        magic.put("black_hole", BlackHolePreset::build);
        magic.put("incinerator_beam", IncineratorPreset::build);
        var tech = group("tech");
        tech.put("lidar", LidarPreset::build);
        tech.put("laser_smoke", LaserPreset::build);
        tech.put("hologram_map", HologramPreset::build);
        tech.put("scan_morph", PointsPreset::build);
        tech.put("strand_curtain", RopesPreset::curtain);
        tech.put("living_picture", SwarmPresets::livingPicture);
        PATHS.put(FIRST, new BuiltinPath(BASICS + ":" + FIRST));
        GROUPS.forEach((group, graphs) -> graphs.keySet().forEach(name -> PATHS.put(name, new BuiltinPath(group + ":" + name))));
    }

    private VFXPresets() {
    }

    private static Map<String, Consumer<VFXGraph>> group(String name) {
        return GROUPS.computeIfAbsent(name, any -> new LinkedHashMap<>());
    }

    /** By group, a page of the library each, and by name. No two of them have the same name. */
    public static Map<String, Map<String, Supplier<VFXGraph>>> groups() {
        var groups = new LinkedHashMap<String, Map<String, Supplier<VFXGraph>>>();
        GROUPS.forEach((group, builders) -> {
            var graphs = groups.computeIfAbsent(group, any -> new LinkedHashMap<>());
            if (group.equals(BASICS)) graphs.put(FIRST, () -> prepared(new VFXGraph(), FIRST));
            builders.forEach((name, builder) -> graphs.put(name, () -> {
                var graph = new VFXGraph(false);
                builder.accept(graph);
                graph.arrange();
                return prepared(graph, name);
            }));
        });
        return groups;
    }

    public static Map<String, Supplier<VFXGraph>> all() {
        var presets = new LinkedHashMap<String, Supplier<VFXGraph>>();
        groups().values().forEach(presets::putAll);
        return presets;
    }

    public static boolean isOne(String name) {
        return PATHS.containsKey(name);
    }

    /** Where the library has it. */
    public static IResourcePath path(String name) {
        var path = PATHS.get(name);
        if (path == null) throw new IllegalArgumentException("No graph " + name);
        return path;
    }

    private static VFXGraph prepared(VFXGraph graph, String name) {
        ((VFXGraphModel) graph.graphModel).setPreview(PreviewSettings.builtIn(name));
        return graph;
    }

    // ---- the graphs --------------------------------------------------------------------------

    private static void sparks(VFXGraph graph) {
        var sparks = graph.system().capacity(4096).world();
        sparks.spawn(SpawnPeriodicBlock.class).input("count", 220f).input("period", 1.2f);
        sparks.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 65f).input("min", 2f).input("max", 8f);
        sparks.start(SetAttributeBlock.Lifetime.class).onTheWay(0.5f, 1.6f);
        sparks.start(SetAttributeBlock.Size.class).onTheWay(0.02f, 0.05f);
        sparks.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 3));
        sparks.update(GravityBlock.class).input("force", down(12));
        sparks.update(DragBlock.class).input("drag", 0.6f);
        sparks.update(CollideBlocksBlock.class).input("bounce", 0.45f).input("friction", 0.25f);
        var streaks = sparks.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        streaks.block(StretchBlock.class).input("bySpeed", 0.9f).input("most", 9f);
        fade(streaks, 0xFFFFF4D8, 0xFFFFB347, 0xFFFF5A1E, 0x00C01800);
    }

    private static void fire(VFXGraph graph) {
        var flames = graph.system().named("flames").capacity(1024).world();
        flames.spawn(SpawnRateBlock.class).input("rate", 130f);
        flames.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.35f);
        flames.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.15f, 1.3f, -0.15f), new Vector3f(0.15f, 2.7f, 0.15f));
        flames.start(SetAttributeBlock.Lifetime.class).onTheWay(0.45f, 0.95f);
        flames.start(SetAttributeBlock.Size.class).onTheWay(0.5f, 0.9f);
        flames.start(SetAttributeBlock.Angle.class).between(new Vector3f(), new Vector3f(0, 0, 360));
        flames.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 0.34f, 1.3f));
        flames.update(TurbulenceBlock.class).input("strength", 2.2f).input("frequency", 0.9f).input("evolution", 1.2f);
        flames.update(AttractBlock.class).input("center", new Vector3f(0, 1.6f, 0)).input("strength", 1.8f);
        var burning = puffs(flames, BlendMode.Preset.ADDITIVE);
        overLife(burning, "size", 1f, 0.25f);
        fade(burning, 0x00FFE9A0, 0xFFFFC04A, 0xFFFF6A14, 0x80B01C04, 0x00300400);
        flames.output(LightOutputContext.class).option(LightOutputContext.MOST, 4).input("range", 7f).input("intensity", 1.4f)
                .block(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.55f, 0.2f, 1, 1));

        var smoke = graph.system().named("smoke").capacity(512).world();
        smoke.spawn(SpawnRateBlock.class).input("rate", 16f);
        smoke.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.3f).input("center", new Vector3f(0, 1, 0));
        smoke.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.1f, 0.8f, -0.1f), new Vector3f(0.1f, 1.3f, 0.1f));
        smoke.start(SetAttributeBlock.Lifetime.class).onTheWay(1.8f, 3f);
        smoke.start(SetAttributeBlock.Size.class).onTheWay(0.6f, 0.9f);
        smoke.start(SetAttributeBlock.Angle.class).between(new Vector3f(), new Vector3f(0, 0, 360));
        smoke.start(SetAttributeBlock.AngularVelocity.class).between(new Vector3f(0, 0, -30), new Vector3f(0, 0, 30));
        smoke.update(TurbulenceBlock.class).input("strength", 0.5f).input("frequency", 0.5f);
        var clouds = puffs(smoke, BlendMode.Preset.ALPHA).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        overLife(clouds, "size", 1f, 2.6f);
        fade(clouds, 0x00302A26, 0x70383430, 0x50484440, 0x00585450);

        var embers = graph.system().named("embers").capacity(512).world();
        embers.spawn(SpawnRateBlock.class).input("rate", 22f);
        embers.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.4f);
        embers.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.3f, 1.4f, -0.3f), new Vector3f(0.3f, 2.6f, 0.3f));
        embers.start(SetAttributeBlock.Lifetime.class).onTheWay(1.2f, 2.8f);
        embers.start(SetAttributeBlock.Size.class).onTheWay(0.02f, 0.05f);
        embers.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 3));
        embers.update(TurbulenceBlock.class).input("strength", 5f).input("frequency", 0.8f).input("octaves", 2);
        embers.update(DragBlock.class).input("drag", 0.8f);
        fade(embers.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE),
                0xFFFFD27A, 0xFFFF7A1E, 0xFFD03008, 0x00400800);
    }

    private static void explosion(VFXGraph graph) {
        var pieces = graph.system().named("pieces").capacity(256).world();
        pieces.spawn(SpawnPeriodicBlock.class).input("count", 34f).input("period", 4f);
        pieces.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 75f).input("min", 5f).input("max", 11f);
        pieces.start(SetAttributeBlock.Lifetime.class).onTheWay(2.4f, 3.6f);
        pieces.start(SetAttributeBlock.Size.class).onTheWay(0.08f, 0.24f);
        pieces.start(SetAttributeBlock.Angle.class).between(new Vector3f(), new Vector3f(360, 360, 360));
        pieces.start(SetAttributeBlock.AngularVelocity.class).between(new Vector3f(-500), new Vector3f(500));
        pieces.update(GravityBlock.class).input("force", down(18));
        pieces.update(DragBlock.class).input("drag", 0.4f);
        pieces.update(CollideBlocksBlock.class).input("bounce", 0.35f).input("friction", 0.5f);
        var cobble = pieces.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).look(setting -> {
            setting.setModel(new MeshData(new JsonModelSource(ResourceLocation.withDefaultNamespace("block/cobblestone"))));
            setting.setLayer(RendererSetting.Layer.Opaque);
        });
        cobble.material(BlockTextureSheetMaterial.INSTANCE, BlendMode.Preset.OPAQUE);
        overLife(cobble, "size", 1f, 0f, 0.8f);

        var trail = graph.system().named("trail").capacity(4096).world();
        pieces.trigger(TriggerBlock.OVER_DISTANCE, trail).input("rate", 5f);
        trail.inherit("position");
        trail.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.2f, 0, -0.2f), new Vector3f(0.2f, 0.5f, 0.2f));
        trail.start(SetAttributeBlock.Lifetime.class).onTheWay(0.4f, 1.1f);
        trail.start(SetAttributeBlock.Size.class).onTheWay(0.15f, 0.3f);
        trail.start(SetAttributeBlock.Angle.class).between(new Vector3f(), new Vector3f(0, 0, 360));
        var wisps = puffs(trail, BlendMode.Preset.ALPHA).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        overLife(wisps, "size", 1f, 2.2f);
        fade(wisps, 0xA0FFB060, 0x90605850, 0x00505050);

        var fire = graph.system().named("fire").capacity(1024).world();
        fire.spawn(SpawnPeriodicBlock.class).input("count", 130f).input("period", 4f);
        fire.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.4f);
        fire.start(SpeedBlock.class).input("min", 1f).input("max", 7f);
        fire.start(SetAttributeBlock.Lifetime.class).onTheWay(0.35f, 1.1f);
        fire.start(SetAttributeBlock.Size.class).onTheWay(0.6f, 1.4f);
        fire.start(SetAttributeBlock.Angle.class).between(new Vector3f(), new Vector3f(0, 0, 360));
        fire.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 0.8f, 2));
        fire.update(DragBlock.class).input("drag", 4.5f);
        fire.update(TurbulenceBlock.class).input("strength", 3f).input("frequency", 0.7f);
        var ball = puffs(fire, BlendMode.Preset.ADDITIVE);
        overLife(ball, "size", 0.6f, 1.6f);
        fade(ball, 0xFFFFF2C8, 0xFFFFA436, 0xC0E04A0C, 0x40701004, 0x00200000);
        fire.output(LightOutputContext.class).option(LightOutputContext.MOST, 3).input("range", 14f).input("intensity", 3f)
                .block(AttributeOverLifeBlock.class).input("gradient", gradient(0xFFFFC070, 0xC0FF8030, 0x00FF4000));

        var smoke = graph.system().named("smoke").capacity(512).world();
        smoke.spawn(SpawnPeriodicBlock.class).input("count", 60f).input("period", 4f).input("first", 0.12f);
        smoke.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.9f);
        smoke.start(SpeedBlock.class).input("min", 0.5f).input("max", 2.5f);
        smoke.start(SetAttributeBlock.Lifetime.class).onTheWay(1.6f, 3.2f);
        smoke.start(SetAttributeBlock.Size.class).onTheWay(0.9f, 1.7f);
        smoke.start(SetAttributeBlock.Angle.class).between(new Vector3f(), new Vector3f(0, 0, 360));
        smoke.start(SetAttributeBlock.AngularVelocity.class).between(new Vector3f(0, 0, -25), new Vector3f(0, 0, 25));
        smoke.update(GravityBlock.class).input("force", down(-0.9f));
        smoke.update(DragBlock.class).input("drag", 1.6f);
        var clouds = puffs(smoke, BlendMode.Preset.ALPHA).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        overLife(clouds, "size", 0.7f, 2f);
        fade(clouds, 0x00302C28, 0xB0403A36, 0x70504C48, 0x00605C58);
    }

    private static void fireworks(VFXGraph graph) {
        var shells = graph.system().named("shells").capacity(64).world();
        shells.spawn(SpawnPeriodicBlock.class).input("count", 1f).input("period", 0.9f);
        shells.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-3, 15, -3), new Vector3f(3, 19, 3));
        shells.start(SetAttributeBlock.Lifetime.class).onTheWay(1.1f, 1.5f);
        shells.start(SetAttributeBlock.Size.class).input("value", 0.25f);
        shells.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 3));
        shells.start(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "color")
                .option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.RANDOM)
                .input("gradient", gradient(0xFFFF3040, 0xFFFFB020, 0xFF60FF40, 0xFF30C8FF, 0xFF6050FF, 0xFFFF40D0));
        shells.update(GravityBlock.class).input("force", down(9));
        shells.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);

        var tail = graph.system().named("tail").capacity(4096).world();
        shells.trigger(TriggerBlock.OVER_TIME, tail).input("rate", 110f);
        tail.inherit("position");
        tail.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.5f, -1, -0.5f), new Vector3f(0.5f, 0.5f, 0.5f));
        tail.start(SetAttributeBlock.Lifetime.class).onTheWay(0.3f, 0.9f);
        tail.start(SetAttributeBlock.Size.class).onTheWay(0.06f, 0.14f);
        tail.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 2));
        tail.update(GravityBlock.class).input("force", down(3));
        fade(tail.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE),
                0xFFFFE2A0, 0xFFFF9A40, 0x00FF5010);

        var stars = graph.system().named("stars").capacity(16384).world();
        shells.trigger(TriggerBlock.DEATH, stars).input("count", 1000);
        stars.inherit("position", "color");
        stars.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.RANDOM).input("min", 8f).input("max", 10.5f);
        stars.start(SetAttributeBlock.Lifetime.class).onTheWay(1.1f, 2.1f);
        stars.start(SetAttributeBlock.Size.class).onTheWay(0.1f, 0.2f);
        stars.update(GravityBlock.class).input("force", down(3.2f));
        stars.update(DragBlock.class).input("drag", 1.7f);
        var burst = stars.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE);
        burst.block(StretchBlock.class).input("bySpeed", 0.35f).input("most", 5f);
        fade(burst, 0xFFFFFFFF, 0xFFFFFFFF, 0xC0FFFFFF, 0x00FFFFFF);
    }

    private static void snow(VFXGraph graph) {
        var snow = graph.system().capacity(16384).world();
        snow.spawn(SpawnRateBlock.class).input("rate", 1300f);
        snow.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "box").input("size", new Vector3f(28, 1, 28))
                .input("center", new Vector3f(0, 10, 0));
        snow.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.2f, -1.7f, -0.2f), new Vector3f(0.2f, -1, 0.2f));
        snow.start(SetAttributeBlock.Lifetime.class).input("value", 11f);
        snow.start(SetAttributeBlock.Size.class).onTheWay(0.04f, 0.1f);
        snow.update(TurbulenceBlock.class).input("strength", 0.7f).input("frequency", 0.25f).input("evolution", 0.2f);
        snow.update(GravityBlock.class).input("force", down(0.5f));
        snow.update(DragBlock.class).input("drag", 0.35f);
        snow.update(KillInBlocksBlock.class).option(KillInBlocksBlock.WHEN, KillInBlocksBlock.IN_EITHER);
        var flakes = snow.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .option(OutputContext.CULL, true).material(circle(), BlendMode.Preset.ALPHA);
        flakes.block(ScreenSizeBlock.class).option("mode", "At Least").input("pixels", 1.5f);
        fade(flakes, 0x00FFFFFF, 0xE6FFFFFF, 0xE6FFFFFF, 0xE6FFFFFF, 0xE6FFFFFF, 0x00FFFFFF);
    }

    private static void rain(VFXGraph graph) {
        var drops = graph.system().named("drops").capacity(8192).world();
        drops.spawn(SpawnRateBlock.class).input("rate", 2600f);
        drops.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "box").input("size", new Vector3f(24, 2, 24))
                .input("center", new Vector3f(-1, 14, 0));
        drops.start(SetAttributeBlock.Velocity.class).between(new Vector3f(1, -21, -0.3f), new Vector3f(1.6f, -17, 0.3f));
        drops.start(SetAttributeBlock.Lifetime.class).input("value", 1.6f);
        drops.start(SetAttributeBlock.Size.class).onTheWay(0.018f, 0.03f);
        drops.update(CollideBlocksBlock.class).option(CollideBlocksBlock.WITH, CollideBlocksBlock.BOTH)
                .option("kill", true).option("radiusFrom", "Nothing");
        var streaks = drops.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .option(OutputContext.CULL, true).material(circle(), BlendMode.Preset.ALPHA);
        streaks.block(StretchBlock.class).input("bySpeed", 1.4f).input("most", 30f);
        streaks.block(SetAttributeBlock.Color.class).input("value", new HDRColor(0.62f, 0.74f, 0.9f, 0.5f, 1));

        var splashes = graph.system().named("splashes").capacity(8192).world();
        drops.trigger(TriggerBlock.COLLISION, splashes).input("count", 3);
        splashes.inherit("position");
        splashes.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-1.1f, 1, -1.1f), new Vector3f(1.1f, 2.4f, 1.1f));
        splashes.start(SetAttributeBlock.Lifetime.class).onTheWay(0.15f, 0.32f);
        splashes.start(SetAttributeBlock.Size.class).onTheWay(0.02f, 0.045f);
        splashes.update(GravityBlock.class).input("force", down(14));
        fade(splashes.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .option(OutputContext.CULL, true).material(circle(), BlendMode.Preset.ALPHA), 0xB0B8D0EC, 0x00B8D0EC);
    }

    private static void vortex(VFXGraph graph) {
        var vortex = graph.system().capacity(131072);
        vortex.spawn(SpawnRateBlock.class).input("rate", 24000f);
        vortex.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "torus").input("radius", 5f).input("tubeRadius", 0.7f);
        vortex.start(SetAttributeBlock.Lifetime.class).onTheWay(3.4f, 4.8f);
        vortex.start(SetAttributeBlock.Size.class).onTheWay(0.015f, 0.035f);
        vortex.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 0.8f, 1.4f));
        vortex.update(VortexBlock.class).option(AbstractForceBlock.FLOW, AbstractForceBlock.WIND)
                .input("strength", 4f).input("pull", 2f).input("drag", 8f);
        vortex.update(TurbulenceBlock.class).input("strength", 1.6f).input("frequency", 0.45f).input("octaves", 2);
        vortex.update(KillShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.35f);
        fade(vortex.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE),
                0x001E3CFF, 0xFF2858FF, 0xFF7A3CFF, 0xFFFF5AA8, 0xFFFFE0B0);
    }

    /** A trigger leaves points behind wandering heads; those of one head are one ribbon. */
    private static void ribbons(VFXGraph graph) {
        var heads = graph.system().named("heads").capacity(64).world();
        heads.spawn(SpawnRateBlock.class).input("rate", 7f);
        heads.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.3f);
        heads.start(SpeedBlock.class).input("min", 2f).input("max", 3.5f);
        heads.start(SetAttributeBlock.Lifetime.class).onTheWay(2f, 3f);
        heads.start(SetAttributeBlock.Size.class).input("value", 0.16f);
        heads.start(SetAttributeBlock.Color.class).between(new HDRColor(0.1f, 0.5f, 1, 1, 1.5f), new HDRColor(0.7f, 1, 1, 1, 1.5f));
        heads.update(TurbulenceBlock.class).input("strength", 14f).input("frequency", 0.35f);
        heads.update(AttractBlock.class).input("center", new Vector3f(0, 0.5f, 0)).input("strength", 5f);
        heads.update(DragBlock.class).input("drag", 1f);
        overLife(heads.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE), "size", 1f, 0f);

        var points = graph.system().named("points").capacity(8192).world();
        heads.trigger(TriggerBlock.OVER_DISTANCE, points).input("rate", 14f);
        points.inherit("position", "color").inheritAs("stripIndex", "particleId");
        points.start(SetAttributeBlock.Lifetime.class).input("value", 0.9f);
        points.start(SetAttributeBlock.Size.class).input("value", 0.14f);
        var bands = points.output(RibbonOutputContext.class).material(texture("laser"), BlendMode.Preset.ADDITIVE);
        overLife(bands, "size", 1f, 0f);
        overLife(bands, "alpha", 1f, 0f);
    }

    private static void flock(VFXGraph graph) {
        var birds = graph.system().capacity(1024);
        birds.spawn(SpawnBurstBlock.class).input("count", 700f);
        birds.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 4f).input("center", new Vector3f(0, 3, 0));
        birds.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.RANDOM).input("min", 2f).input("max", 4f);
        birds.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        birds.start(SetAttributeBlock.Size.class).onTheWay(0.09f, 0.15f);
        birds.start(SetAttributeBlock.Color.class).between(new HDRColor(0.12f, 0.14f, 0.2f, 1, 1), new HDRColor(0.3f, 0.34f, 0.42f, 1, 1));
        birds.update(FlockBlock.class).input("radius", 1.1f).input("separation", 9f).input("alignment", 3f).input("cohesion", 2.5f);
        birds.update(AttractBlock.class).input("center", new Vector3f(0, 3, 0)).input("strength", 2.2f);
        birds.update(TurbulenceBlock.class).input("strength", 2.5f).input("frequency", 0.2f);
        birds.update(LimitSpeedBlock.class).input("limit", 4.5f).input("damping", 6f);
        var shapes = birds.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(circle(), BlendMode.Preset.ALPHA);
        shapes.block(StretchBlock.class).input("bySpeed", 0.5f).input("most", 4f);
    }

    private static void meshDust(VFXGraph graph) {
        var dust = graph.system().capacity(65536);
        dust.spawn(SpawnRateBlock.class).input("rate", 14000f);
        var place = dust.start(PositionMeshBlock.class).input("size", new Vector3f(3));
        graph.expose("mesh", VFXTypes.MESH, new MeshValue(new ObjModelSource(Photon.id("models/sphere.obj"))), place.model(), "mesh");
        dust.start(SpeedBlock.class).input("min", 0f).input("max", 0.25f);
        dust.start(SetAttributeBlock.Lifetime.class).onTheWay(0.8f, 2.6f);
        dust.start(SetAttributeBlock.Size.class).onTheWay(0.015f, 0.035f);
        dust.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 1.4f));
        dust.update(TurbulenceBlock.class).input("strength", 1.3f).input("frequency", 0.9f).input("octaves", 2);
        dust.update(GravityBlock.class).input("force", down(-0.5f));
        fade(dust.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE),
                0x0060FFF0, 0xFF40E8D8, 0xFF2090FF, 0x002030FF);
    }

    private static void smoke(VFXGraph graph) {
        var puffs = graph.system().capacity(128).world();
        puffs.spawn(SpawnRateBlock.class).input("rate", 24f);
        puffs.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.25f);
        puffs.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.2f, 0.8f, -0.2f), new Vector3f(0.2f, 1.6f, 0.2f));
        puffs.start(SetAttributeBlock.Lifetime.class).onTheWay(0.3f, 0.7f);
        puffs.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.62f, 0.6f, 0.58f, 1, 1));
        puffs.output(SmokeOutputContext.class).input("radius", 0.35f).input("smokeRate", 3f).input("heatRate", 1.6f)
                .option(SmokeOutputContext.DISSIPATION, 0.15f);
    }

    private static void burningGas(VFXGraph graph) {
        var flames = graph.system().capacity(256).world();
        flames.spawn(SpawnRateBlock.class).input("rate", 60f);
        flames.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.45f);
        flames.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.3f, 0.5f, -0.3f), new Vector3f(0.3f, 1.5f, 0.3f));
        flames.start(SetAttributeBlock.Lifetime.class).onTheWay(0.1f, 0.35f);
        flames.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.12f, 0.11f, 0.1f, 1, 1));
        flames.output(SmokeOutputContext.class).input("radius", 0.3f).input("smokeRate", 0.9f).input("heatRate", 5f)
                .option(SmokeOutputContext.COOLING, 1.7f).option(SmokeOutputContext.BUOYANCY, 6f).option(SmokeOutputContext.VORTICITY, 1f)
                .option(SmokeOutputContext.HOT, new HDRColor(1, 0.62f, 0.2f, 1, 3)).option(SmokeOutputContext.COOL, new HDRColor(1, 0.2f, 0.03f, 1, 2.5f))
                .option(SmokeOutputContext.HOT_AT, 1.2f);
        flames.output(LightOutputContext.class).option(LightOutputContext.MOST, 2).input("range", 9f).input("intensity", 1.5f)
                .block(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.5f, 0.18f, 1, 1));

        var embers = graph.system().named("embers").capacity(256).world();
        embers.spawn(SpawnRateBlock.class).input("rate", 35f);
        embers.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.45f);
        embers.start(SetAttributeBlock.Lifetime.class).onTheWay(0.8f, 2.6f);
        embers.start(SetAttributeBlock.Size.class).onTheWay(0.025f, 0.055f);
        embers.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 4));
        embers.update(CarriedBySmokeBlock.class).input("drag", 7f);
        embers.update(TurbulenceBlock.class).input("strength", 3f).input("frequency", 1.4f).input("evolution", 1f);
        fade(embers.output(QuadOutputContext.class).material(circle(), BlendMode.Preset.ADDITIVE), 0xFFFFE0A0, 0xFFFFA030, 0xFFFF5010, 0x00801000);
    }
}
