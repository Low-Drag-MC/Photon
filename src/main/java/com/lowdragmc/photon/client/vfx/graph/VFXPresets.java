package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.editor.resource.BuiltinPath;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlockTextureSheetMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.AnimatedEntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.AbstractForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttractBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CarriedBySmokeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.FlockBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillInBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LimitSpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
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
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import org.joml.Vector3f;

import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.circle;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.down;
import static com.lowdragmc.photon.client.vfx.graph.PresetBuilder.easeOut;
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
        magic.put("chain_lightning", LightningPreset::chain);
        magic.put("smoke_portal", PortalPreset::build);
        magic.put("reactive_smoke", ReactiveSmokePreset::build);
        magic.put("haunted_shelf", BooksPreset::build);
        magic.put("breaking_statue", BreakingStatuePreset::build);
        magic.put("frost_prison", FrostPrisonPreset::build);
        magic.put("black_hole", BlackHolePreset::build);
        magic.put("incinerator_beam", IncineratorPreset::build);
        magic.put("holy_swords", HolySwordsPreset::build);
        magic.put("breaking_shield", ShieldPreset::build);
        magic.put("water_storm", WaterStormPreset::build);
        magic.put("spark_portal", SparkPortalPreset::build);
        magic.put("spirit_serpent", SerpentPreset::build);
        magic.put("ward_orb", WardPreset::build);
        magic.put("boiling_dome", VoidPreset::dome);
        magic.put("dark_whirlwind", VoidPreset::whirlwind);
        var melee = group("melee");
        melee.put("hammer_strike", HammerPreset::build);
        melee.put("great_sword", GreatSwordPreset::build);
        melee.put("water_slash", WaterSlashPreset::build);
        melee.put("impact_frames", ImpactFramesPreset::build);
        var tech = group("tech");
        tech.put("lidar", LidarPreset::build);
        tech.put("laser_smoke", LaserPreset::build);
        tech.put("hologram_map", HologramPreset::build);
        tech.put("scan_morph", PointsPreset::build);
        tech.put("strand_curtain", RopesPreset::curtain);
        tech.put("living_picture", SwarmPresets::livingPicture);
        tech.put("music_ring", MusicPreset::build);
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

    /** What there is to see and to learn from it. */
    public static Component about(String name) {
        return Component.translatable("photon.vfx.preset." + name + ".about");
    }

    /** Where the library has it. */
    public static IResourcePath path(String name) {
        var path = PATHS.get(name);
        if (path == null) throw new IllegalArgumentException("No graph " + name);
        return path;
    }

    /** The key of what a variable of a graph does. */
    public static String about(String name, String variable) {
        return "photon.vfx.preset." + name + "." + variable;
    }

    private static VFXGraph prepared(VFXGraph graph, String name) {
        ((VFXGraphModel) graph.graphModel).setPreview(PreviewSettings.builtIn(name));
        for (var variable : graph.graphModel.getGraphVariableModels()) variable.setDescription(about(name, variable.getName()));
        return graph;
    }

    // ---- the graphs --------------------------------------------------------------------------

    /** Sprites of a material of the library. */
    private static VFXSystemBuilder.Context quads(VFXSystemBuilder system, String material) {
        return system.output(QuadOutputContext.class).material(MaterialLibrary.get(material), BlendMode.Preset.ALPHA);
    }

    /** Each another way up, and turning by up to {@code most} degrees in a second. */
    private static void turned(VFXSystemBuilder system, float most) {
        system.start(SetAttributeBlock.Angle.class).between(new Vector3f(), new Vector3f(0, 0, 360));
        if (most > 0) system.start(SetAttributeBlock.AngularVelocity.class).between(new Vector3f(0, 0, -most), new Vector3f(0, 0, most));
    }

    /** The {@code most} brightest of them light up what is around them, in these colors over their life. */
    private static void light(VFXSystemBuilder system, int most, float range, float intensity, int... argb) {
        var light = system.output(LightOutputContext.class).option(LightOutputContext.MOST, most).input("range", range).input("intensity", intensity);
        fade(light, argb);
    }

    private static void sparks(VFXGraph graph) {
        var sparks = graph.system().capacity(4096).world();
        sparks.spawn(SpawnPeriodicBlock.class).input("count", 260f).input("period", 1.2f);
        sparks.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 65f).input("min", 2f).input("max", 8f);
        sparks.start(SetAttributeBlock.Lifetime.class).onTheWay(0.5f, 1.8f);
        sparks.start(SetAttributeBlock.Size.class).onTheWay(0.05f, 0.12f);
        sparks.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 2.5f));
        sparks.update(GravityBlock.class).input("force", down(12));
        sparks.update(DragBlock.class).input("drag", 0.6f);
        sparks.update(CollideBlocksBlock.class).input("bounce", 0.45f).input("friction", 0.25f);
        var streaks = quads(sparks, "light:streak");
        streaks.block(StretchBlock.class).input("bySpeed", 0.5f).input("most", 6f);
        fade(streaks, 0xFFFFF4D8, 0xFFFFB347, 0xFFFF5A1E, 0x00C01800);
        light(sparks, 2, 5, 0.6f, 0xFFFFC070, 0x40FF7020, 0x00FF4000);
    }

    private static void fire(VFXGraph graph) {
        var flames = graph.system().named("flames").capacity(512).world();
        flames.spawn(SpawnRateBlock.class).input("rate", 34f);
        flames.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.35f).input("center", new Vector3f(0, 0.15f, 0));
        flames.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.15f, 0.4f, -0.15f), new Vector3f(0.15f, 1.3f, 0.15f));
        flames.start(SetAttributeBlock.Lifetime.class).onTheWay(0.7f, 1.2f);
        flames.start(SetAttributeBlock.Size.class).onTheWay(1f, 1.9f);
        flames.start(SetAttributeBlock.Angle.class).between(new Vector3f(0, 0, -14), new Vector3f(0, 0, 14));
        flames.update(TurbulenceBlock.class).input("strength", 1.2f).input("frequency", 0.9f).input("evolution", 1.2f);
        flames.update(AttractBlock.class).input("center", new Vector3f(0, 1.6f, 0)).input("strength", 1.2f);
        var burning = quads(flames, "fire:flame");
        overLife(burning, "size", 0.3f, 1f).input("curve", new CurveValue(List.of(easeOut()), 0, 1));
        fade(burning, 0xFFFFE8C8, 0xFFFFE0B8);
        light(flames, 4, 7, 1.4f, 0xFFFF8C33);

        var smoke = graph.system().named("smoke").capacity(512).world();
        smoke.spawn(SpawnRateBlock.class).input("rate", 11f);
        smoke.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.3f).input("center", new Vector3f(0, 1.5f, 0));
        smoke.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.1f, 0.8f, -0.1f), new Vector3f(0.1f, 1.3f, 0.1f));
        smoke.start(SetAttributeBlock.Lifetime.class).onTheWay(1.8f, 3f);
        smoke.start(SetAttributeBlock.Size.class).onTheWay(0.6f, 0.9f);
        turned(smoke, 30);
        smoke.update(TurbulenceBlock.class).input("strength", 0.5f).input("frequency", 0.5f);
        var clouds = quads(smoke, "fire:smoke_cloud").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        overLife(clouds, "size", 1f, 2.6f);
        fade(clouds, 0x00504A46, 0x80504A46, 0x50605C58, 0x00706C68);

        var embers = graph.system().named("embers").capacity(512).world();
        embers.spawn(SpawnRateBlock.class).input("rate", 26f);
        embers.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.4f);
        embers.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.3f, 1.4f, -0.3f), new Vector3f(0.3f, 2.6f, 0.3f));
        embers.start(SetAttributeBlock.Lifetime.class).onTheWay(1.2f, 2.8f);
        embers.start(SetAttributeBlock.Size.class).onTheWay(0.03f, 0.08f);
        embers.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 2.5f));
        embers.update(TurbulenceBlock.class).input("strength", 5f).input("frequency", 0.8f).input("octaves", 2);
        embers.update(DragBlock.class).input("drag", 0.8f);
        fade(quads(embers, "light:spark"), 0xFFFFD27A, 0xFFFF7A1E, 0xFFD03008, 0x00400800);
    }

    private static void explosion(VFXGraph graph) {
        final float period = 4;
        var flash = graph.system().named("flash").capacity(8).world();
        flash.spawn(SpawnPeriodicBlock.class).input("count", 1f).input("period", period);
        flash.start(SetAttributeBlock.Lifetime.class).input("value", 0.22f);
        flash.start(SetAttributeBlock.Size.class).input("value", 7f);
        flash.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.86f, 0.62f, 1, 2));
        var glare = quads(flash, "light:burst");
        overLife(glare, "size", 0.6f, 1.2f);
        overLife(glare, "alpha", 1f, 0f);
        light(flash, 1, 16, 4, 0xFFFFD090, 0x00FF7020);

        var fire = graph.system().named("fire").capacity(256).world();
        fire.spawn(SpawnPeriodicBlock.class).input("count", 16f).input("period", period);
        fire.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.7f).input("center", new Vector3f(0, 0.8f, 0));
        fire.start(SpeedBlock.class).input("min", 0.5f).input("max", 3.5f);
        fire.start(SetAttributeBlock.Lifetime.class).onTheWay(0.9f, 1.5f);
        fire.start(SetAttributeBlock.Size.class).onTheWay(1.8f, 3f);
        turned(fire, 20);
        fire.update(DragBlock.class).input("drag", 3f);
        fire.update(GravityBlock.class).input("force", down(-1.2f));
        overLife(quads(fire, "fire:explosion"), "size", 0.8f, 1.25f);
        light(fire, 3, 12, 1.6f, 0xFFFFB060, 0xC0FF7028, 0x00FF4000);

        var smoke = graph.system().named("smoke").capacity(512).world();
        smoke.spawn(SpawnPeriodicBlock.class).input("count", 34f).input("period", period).input("first", 0.25f);
        smoke.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 1.1f).input("center", new Vector3f(0, 1.1f, 0));
        smoke.start(SpeedBlock.class).input("min", 0.4f).input("max", 1.8f);
        smoke.start(SetAttributeBlock.Lifetime.class).onTheWay(1.6f, 3.2f);
        smoke.start(SetAttributeBlock.Size.class).onTheWay(0.9f, 1.7f);
        turned(smoke, 25);
        smoke.update(GravityBlock.class).input("force", down(-0.9f));
        smoke.update(DragBlock.class).input("drag", 1.6f);
        var clouds = quads(smoke, "fire:smoke_cloud").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        overLife(clouds, "size", 0.7f, 2f);
        fade(clouds, 0x00585048, 0x90504A44, 0x60646058, 0x00706C68);

        var ring = graph.system().named("shock wave").capacity(8).world();
        ring.spawn(SpawnPeriodicBlock.class).input("count", 1f).input("period", period);
        ring.start(SetAttributeBlock.Lifetime.class).input("value", 0.6f);
        ring.start(SetAttributeBlock.Size.class).input("value", 12f);
        var wave = quads(ring, "ground:shockwave");
        wave.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.GROUND);
        overLife(wave, "size", 0.05f, 1f).input("curve", new CurveValue(List.of(easeOut()), 0, 1));
        fade(wave, 0xFFFFE8C0, 0xA0FFB070, 0x00FF7030);

        var sparks = graph.system().named("sparks").capacity(1024).world();
        sparks.spawn(SpawnPeriodicBlock.class).input("count", 120f).input("period", period);
        sparks.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.4f).input("center", new Vector3f(0, 0.6f, 0));
        sparks.start(SpeedBlock.class).input("min", 5f).input("max", 15f);
        sparks.start(SetAttributeBlock.Lifetime.class).onTheWay(0.5f, 1.3f);
        sparks.start(SetAttributeBlock.Size.class).onTheWay(0.06f, 0.14f);
        sparks.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 2.5f));
        sparks.update(GravityBlock.class).input("force", down(9));
        sparks.update(DragBlock.class).input("drag", 1.6f);
        var streaks = quads(sparks, "light:streak");
        streaks.block(StretchBlock.class).input("bySpeed", 0.35f).input("most", 6f);
        fade(streaks, 0xFFFFF4D8, 0xFFFFB347, 0xFFFF5A1E, 0x00C01800);

        var pieces = graph.system().named("pieces").capacity(256).world();
        pieces.spawn(SpawnPeriodicBlock.class).input("count", 34f).input("period", period);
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
        pieces.trigger(TriggerBlock.OVER_DISTANCE, trail).input("rate", 4f);
        trail.inherit("position");
        trail.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.2f, 0, -0.2f), new Vector3f(0.2f, 0.5f, 0.2f));
        trail.start(SetAttributeBlock.Lifetime.class).onTheWay(0.4f, 1.1f);
        trail.start(SetAttributeBlock.Size.class).onTheWay(0.15f, 0.3f);
        turned(trail, 0);
        var wisps = quads(trail, "fire:smoke_cloud").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        overLife(wisps, "size", 1f, 2.2f);
        fade(wisps, 0x90FFC890, 0x70807468, 0x00706C68);
    }

    private static void fireworks(VFXGraph graph) {
        var shells = graph.system().named("shells").capacity(64).world();
        shells.spawn(SpawnPeriodicBlock.class).input("count", 1f).input("period", 0.9f);
        shells.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-3, 15, -3), new Vector3f(3, 19, 3));
        shells.start(SetAttributeBlock.Lifetime.class).onTheWay(1.1f, 1.5f);
        shells.start(SetAttributeBlock.Size.class).input("value", 0.6f);
        shells.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 2.5f));
        shells.start(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "color")
                .option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.RANDOM)
                .input("gradient", gradient(0xFFFF3040, 0xFFFFB020, 0xFF60FF40, 0xFF30C8FF, 0xFF6050FF, 0xFFFF40D0));
        shells.update(GravityBlock.class).input("force", down(9));
        quads(shells, "light:orb");

        var tail = graph.system().named("tail").capacity(4096).world();
        shells.trigger(TriggerBlock.OVER_TIME, tail).input("rate", 110f);
        tail.inherit("position");
        tail.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.5f, -1, -0.5f), new Vector3f(0.5f, 0.5f, 0.5f));
        tail.start(SetAttributeBlock.Lifetime.class).onTheWay(0.3f, 0.9f);
        tail.start(SetAttributeBlock.Size.class).onTheWay(0.1f, 0.24f);
        tail.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 2));
        tail.update(GravityBlock.class).input("force", down(3));
        fade(quads(tail, "light:spark"), 0xFFFFE2A0, 0xFFFF9A40, 0x00FF5010);

        var stars = graph.system().named("stars").capacity(16384).world();
        shells.trigger(TriggerBlock.DEATH, stars).input("count", 900);
        stars.inherit("position", "color");
        stars.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.RANDOM).input("min", 7f).input("max", 10.5f);
        stars.start(SetAttributeBlock.Lifetime.class).onTheWay(1.1f, 2.3f);
        stars.start(SetAttributeBlock.Size.class).onTheWay(0.16f, 0.32f);
        stars.update(GravityBlock.class).input("force", down(3.2f));
        stars.update(DragBlock.class).input("drag", 1.7f);
        var burst = quads(stars, "light:streak");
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
        snow.start(SetAttributeBlock.Size.class).onTheWay(0.09f, 0.2f);
        turned(snow, 60);
        snow.update(TurbulenceBlock.class).input("strength", 0.7f).input("frequency", 0.25f).input("evolution", 0.2f);
        snow.update(GravityBlock.class).input("force", down(0.5f));
        snow.update(DragBlock.class).input("drag", 0.35f);
        snow.update(KillInBlocksBlock.class).option(KillInBlocksBlock.WHEN, KillInBlocksBlock.IN_EITHER);
        var flakes = quads(snow, "nature:snowflake").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).option(OutputContext.CULL, true);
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
        drops.start(SetAttributeBlock.Size.class).onTheWay(0.03f, 0.05f);
        drops.update(CollideBlocksBlock.class).option(CollideBlocksBlock.WITH, CollideBlocksBlock.BOTH)
                .option("kill", true).option("radiusFrom", "Nothing");
        var streaks = drops.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .option(OutputContext.CULL, true).material(circle(), BlendMode.Preset.ALPHA);
        streaks.block(StretchBlock.class).input("bySpeed", 0.9f).input("most", 18f);
        streaks.block(SetAttributeBlock.Color.class).input("value", new HDRColor(0.62f, 0.74f, 0.9f, 0.5f, 1));

        var splashes = graph.system().named("splashes").capacity(4096).world();
        drops.trigger(TriggerBlock.COLLISION, splashes).input("count", 1);
        splashes.inherit("position");
        splashes.start(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).input("value", new Vector3f(0, 0.12f, 0));
        splashes.start(SetAttributeBlock.Lifetime.class).onTheWay(0.25f, 0.4f);
        splashes.start(SetAttributeBlock.Size.class).onTheWay(0.22f, 0.4f);
        splashes.start(SetAttributeBlock.Alpha.class).input("value", 0.7f);
        quads(splashes, "water:splash").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).option(OutputContext.CULL, true);

        var ripples = graph.system().named("ripples").capacity(4096).world();
        drops.trigger(TriggerBlock.COLLISION, ripples).input("count", 1);
        ripples.inherit("position");
        ripples.start(SetAttributeBlock.Lifetime.class).onTheWay(0.4f, 0.7f);
        ripples.start(SetAttributeBlock.Size.class).onTheWay(0.35f, 0.7f);
        var rings = quads(ripples, "water:ripples").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).option(OutputContext.CULL, true);
        rings.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.GROUND);
        overLife(rings, "size", 0.2f, 1f);
        fade(rings, 0x90FFFFFF, 0x00FFFFFF);
    }

    private static void vortex(VFXGraph graph) {
        var vortex = graph.system().capacity(65536);
        vortex.spawn(SpawnRateBlock.class).input("rate", 12000f);
        vortex.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "torus").input("radius", 5f).input("tubeRadius", 0.7f);
        vortex.start(SetAttributeBlock.Lifetime.class).onTheWay(3.4f, 4.8f);
        vortex.start(SetAttributeBlock.Size.class).onTheWay(0.04f, 0.1f);
        vortex.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 0.8f, 1));
        vortex.update(VortexBlock.class).option(AbstractForceBlock.FLOW, AbstractForceBlock.WIND)
                .input("strength", 4f).input("pull", 2f).input("drag", 8f);
        vortex.update(TurbulenceBlock.class).input("strength", 1.6f).input("frequency", 0.45f).input("octaves", 2);
        vortex.update(KillShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.35f);
        fade(quads(vortex, "light:spark"),
                0x001E3CFF, 0xFF2858FF, 0xFF7A3CFF, 0xFFFF5AA8, 0xFFFFE0B0);
    }

    /** A trigger leaves points behind wandering heads; those of one head are one ribbon. */
    private static void ribbons(VFXGraph graph) {
        var heads = graph.system().named("heads").capacity(64).world();
        heads.spawn(SpawnRateBlock.class).input("rate", 7f);
        heads.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.3f);
        heads.start(SpeedBlock.class).input("min", 2f).input("max", 3.5f);
        heads.start(SetAttributeBlock.Lifetime.class).onTheWay(2f, 3f);
        heads.start(SetAttributeBlock.Size.class).input("value", 0.3f);
        heads.start(SetAttributeBlock.Color.class).between(new HDRColor(0.1f, 0.5f, 1, 1, 1.5f), new HDRColor(0.7f, 1, 1, 1, 1.5f));
        heads.update(TurbulenceBlock.class).input("strength", 14f).input("frequency", 0.35f);
        heads.update(AttractBlock.class).input("center", new Vector3f(0, 0.5f, 0)).input("strength", 5f);
        heads.update(DragBlock.class).input("drag", 1f);
        overLife(quads(heads, "light:orb"), "size", 1f, 0f);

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
        var birds = graph.system().named("birds").capacity(1024);
        birds.spawn(SpawnBurstBlock.class).input("count", 420f);
        birds.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 5f).input("center", new Vector3f(0, 5, 0));
        birds.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.RANDOM).input("min", 3f).input("max", 5f);
        birds.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        birds.start(SetAttributeBlock.Size.class).onTheWay(0.8f, 1.1f);
        birds.start(AttributeOverLifeBlock.class).option(AttributeOverLifeBlock.ATTRIBUTE, "color").option(AttributeOverLifeBlock.BY, AttributeOverLifeBlock.RANDOM)
                .input("gradient", gradient(0xFFFF7050, 0xFFFFC040, 0xFFFFF6E8, 0xFF60D8C0, 0xFF50A0FF));
        birds.update(FlockBlock.class).input("radius", 2.2f).input("separation", 22f).input("alignment", 2f).input("cohesion", 3f);
        birds.update(AttractBlock.class).input("center", new Vector3f(0, 5, 0)).input("strength", 5f);
        birds.update(TurbulenceBlock.class).input("strength", 6f).input("frequency", 0.22f).input("evolution", 0.2f);
        birds.update(LimitSpeedBlock.class).option(LimitSpeedBlock.KEEPS_MOVING, true).input("limit", 5.5f).input("least", 3f).input("damping", 0.9f);
        var shapes = birds.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .look(look -> look.setModel(new MeshData(new AnimatedEntityModelSource(EntityType.PARROT).setFlies(true))));
        var feathers = PresetBuilder.lit(0.6f, 0.25f);
        feathers.main.texture.texture = ResourceLocation.withDefaultNamespace("textures/entity/parrot/parrot_grey.png");
        feathers.main.texture.nearest = true;
        feathers.alphaClip = 0.5f;
        shapes.material(feathers, BlendMode.Preset.OPAQUE);
        graph.connect(graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "velocity").model(), "value",
                shapes.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES).model(), "forward");
    }

    private static void meshDust(VFXGraph graph) {
        var dust = graph.system().capacity(65536);
        dust.spawn(SpawnRateBlock.class).input("rate", 14000f);
        var place = dust.start(PositionMeshBlock.class).input("size", new Vector3f(3));
        graph.expose("mesh", VFXTypes.MESH, new MeshValue(new ObjModelSource(Photon.id("models/sphere.obj"))), place.model(), "mesh");
        dust.start(SpeedBlock.class).input("min", 0f).input("max", 0.25f);
        dust.start(SetAttributeBlock.Lifetime.class).onTheWay(0.8f, 2.6f);
        dust.start(SetAttributeBlock.Size.class).onTheWay(0.03f, 0.07f);
        dust.update(TurbulenceBlock.class).input("strength", 1.3f).input("frequency", 0.9f).input("octaves", 2);
        dust.update(GravityBlock.class).input("force", down(-0.5f));
        fade(quads(dust, "light:spark"), 0x0060FFF0, 0xFF40E8D8, 0xFF2090FF, 0x002030FF);
    }

    private static void smoke(VFXGraph graph) {
        var puffs = graph.system().capacity(128).world();
        puffs.spawn(SpawnRateBlock.class).input("rate", 24f);
        puffs.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.25f);
        puffs.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.2f, 0.8f, -0.2f), new Vector3f(0.2f, 1.6f, 0.2f));
        puffs.start(SetAttributeBlock.Lifetime.class).onTheWay(0.3f, 0.7f);
        graph.expose("color", TypeHandles.HDR_COLOR, new HDRColor(0.62f, 0.6f, 0.58f, 1, 1), puffs.start(SetAttributeBlock.Color.class).model(), "value");
        var output = puffs.output(SmokeOutputContext.class).input("radius", 0.35f).input("smokeRate", 3f).input("heatRate", 1.6f)
                .input(SmokeOutputContext.DISSIPATION, 0.15f).option(SmokeOutputContext.WIND_SPACE, VFXSpace.WORLD.id()).model();
        graph.expose("wind", RenderTypeGraphTypes.VEC3, new Vector3f(), output, SmokeOutputContext.WIND);
        graph.expose("thickness", TypeHandles.FLOAT, 5f, output, SmokeOutputContext.THICKNESS);
    }

    private static void burningGas(VFXGraph graph) {
        var flames = graph.system().capacity(256).world();
        flames.spawn(SpawnRateBlock.class).input("rate", 60f);
        flames.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.45f);
        flames.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.3f, 0.5f, -0.3f), new Vector3f(0.3f, 1.5f, 0.3f));
        flames.start(SetAttributeBlock.Lifetime.class).onTheWay(0.1f, 0.35f);
        flames.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.12f, 0.11f, 0.1f, 1, 1));
        var gas = flames.output(SmokeOutputContext.class).input("radius", 0.3f).input("smokeRate", 0.9f).input("heatRate", 5f)
                .input(SmokeOutputContext.COOLING, 1.7f).input(SmokeOutputContext.BUOYANCY, 6f).input(SmokeOutputContext.VORTICITY, 1f)
                .input(SmokeOutputContext.HOT_AT, 1.2f).option(SmokeOutputContext.WIND_SPACE, VFXSpace.WORLD.id()).model();
        graph.expose("fireColor", TypeHandles.HDR_COLOR, new HDRColor(1, 0.62f, 0.2f, 1, 3), gas, SmokeOutputContext.HOT);
        graph.expose("dyingFireColor", TypeHandles.HDR_COLOR, new HDRColor(1, 0.2f, 0.03f, 1, 2.5f), gas, SmokeOutputContext.COOL);
        graph.expose("wind", RenderTypeGraphTypes.VEC3, new Vector3f(), gas, SmokeOutputContext.WIND);
        flames.output(LightOutputContext.class).option(LightOutputContext.MOST, 2).input("range", 9f).input("intensity", 1.5f)
                .block(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.5f, 0.18f, 1, 1));

        var embers = graph.system().named("embers").capacity(256).world();
        embers.spawn(SpawnRateBlock.class).input("rate", 35f);
        embers.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.45f);
        embers.start(SetAttributeBlock.Lifetime.class).onTheWay(0.8f, 2.6f);
        embers.start(SetAttributeBlock.Size.class).onTheWay(0.035f, 0.08f);
        embers.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 1, 3));
        embers.update(CarriedBySmokeBlock.class).input("drag", 7f);
        embers.update(TurbulenceBlock.class).input("strength", 3f).input("frequency", 1.4f).input("evolution", 1f);
        fade(quads(embers, "light:spark"), 0xFFFFE0A0, 0xFFFFA030, 0xFFFF5010, 0x00801000);
    }
}
