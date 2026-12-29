package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlockTextureSheetMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BrokenModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.AbstractForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ComeToRestBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.Contact;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.JaggedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillInBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidFoamBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PathBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionPieceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnDistanceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VortexBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.LiquidOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshInfoNode;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/** Emitters to start one's own from: small, hardly more than modules. The first emitter of one that has several is the one to start with. */
public final class EmitterTemplates {
    /** Of the object by itself, and of each particle once those of another emitter bring its own. */
    public static final String TRAIL = "trail";
    private static final Map<String, Consumer<VFXSystemBuilder>> ALL = new LinkedHashMap<>();

    static {
        ALL.put("fountain", EmitterTemplates::fountain);
        ALL.put("burst", EmitterTemplates::burst);
        ALL.put("sparks", EmitterTemplates::sparks);
        ALL.put("flames", EmitterTemplates::flames);
        ALL.put("puffs", EmitterTemplates::puffs);
        ALL.put("dust", EmitterTemplates::dust);
        ALL.put("falling", EmitterTemplates::falling);
        ALL.put("swirl", EmitterTemplates::swirl);
        ALL.put("debris", EmitterTemplates::debris);
        ALL.put("breaking", EmitterTemplates::breaking);
        ALL.put("glow", EmitterTemplates::glow);
        ALL.put("ring", EmitterTemplates::ring);
        ALL.put(TRAIL, EmitterTemplates::trail);
        ALL.put("trails", EmitterTemplates::trails);
        ALL.put("beam", EmitterTemplates::beam);
        ALL.put("lightning", EmitterTemplates::lightning);
        ALL.put("surface", EmitterTemplates::surface);
        ALL.put("light", EmitterTemplates::light);
        ALL.put("fluid", EmitterTemplates::fluid);
        ALL.put("water", EmitterTemplates::water);
        ALL.put("sand", EmitterTemplates::sand);
    }

    private EmitterTemplates() {
    }

    /** By their ids, each to be built into an emitter that is new. */
    public static Map<String, Consumer<VFXSystemBuilder>> all() {
        return ALL;
    }

    public static Component nameOf(String id) {
        return Component.translatable("photon.vfx.template." + id);
    }

    private static HDRColor bright(float r, float g, float b, float intensity) {
        return new HDRColor(r, g, b, 1, intensity);
    }

    /** Sprites of a material of the library. */
    private static VFXSystemBuilder.Context sprites(VFXSystemBuilder system, String material) {
        return system.output(QuadOutputContext.class).material(MaterialLibrary.get(material), BlendMode.Preset.ALPHA);
    }

    private static void turned(VFXSystemBuilder system) {
        system.start(SetAttributeBlock.Angle.class).between(new Vector3f(), new Vector3f(0, 0, 360));
    }

    private static void fountain(VFXSystemBuilder system) {
        system.world().capacity(1024).spawn(SpawnRateBlock.class).input("rate", 160f);
        system.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 14f).input("min", 5f).input("max", 7f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(1f, 1.6f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.07f, 0.17f);
        system.update(GravityBlock.class).input("force", PresetBuilder.down(9.8f));
        var output = sprites(system, "water:drop").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        output.block(StretchBlock.class).input("bySpeed", 0.12f).input("most", 2f);
        PresetBuilder.fade(output, 0xFFFFFFFF, 0xFFE0F4FF, 0x00C8ECFF);
    }

    private static void burst(VFXSystemBuilder system) {
        system.world().capacity(512).spawn(SpawnBurstBlock.class).input("count", 160f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.1f);
        system.start(SpeedBlock.class).input("min", 2f).input("max", 9f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(0.4f, 1.1f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.08f, 0.2f);
        system.start(SetAttributeBlock.Color.class).input("value", bright(1, 1, 1, 2));
        system.update(DragBlock.class).input("drag", 3f);
        system.update(GravityBlock.class).input("force", PresetBuilder.down(3));
        var output = sprites(system, "light:streak");
        output.block(StretchBlock.class).input("bySpeed", 0.35f).input("most", 5f);
        PresetBuilder.fade(output, 0xFFFFFFFF, 0xFFFFC860, 0xFFFF6A20, 0x00C02000);
    }

    private static void sparks(VFXSystemBuilder system) {
        system.world().capacity(2048).spawn(SpawnRateBlock.class).input("rate", 150f);
        system.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 40f).input("min", 3f).input("max", 8f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(0.6f, 1.6f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.05f, 0.11f);
        system.start(SetAttributeBlock.Color.class).input("value", bright(1, 1, 1, 2.5f));
        system.update(GravityBlock.class).input("force", PresetBuilder.down(12));
        system.update(CollideBlocksBlock.class).input("bounce", 0.45f).input("friction", 0.25f);
        var output = sprites(system, "light:streak");
        output.block(StretchBlock.class).input("bySpeed", 0.5f).input("most", 6f);
        PresetBuilder.fade(output, 0xFFFFF4D8, 0xFFFFB347, 0xFFFF5A1E, 0x00C01800);
    }

    private static void flames(VFXSystemBuilder system) {
        system.world().capacity(512).spawn(SpawnRateBlock.class).input("rate", 28f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.22f).input("center", new Vector3f(0, 0.15f, 0));
        system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.1f, 0.3f, -0.1f), new Vector3f(0.1f, 1f, 0.1f));
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(0.7f, 1.2f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.8f, 1.5f);
        system.start(SetAttributeBlock.Angle.class).between(new Vector3f(0, 0, -14), new Vector3f(0, 0, 14));
        system.update(TurbulenceBlock.class).input("strength", 0.9f).input("frequency", 0.9f).input("evolution", 1.2f);
        var output = sprites(system, "fire:flame");
        PresetBuilder.overLife(output, "size", 0.3f, 1f).input("curve", new CurveValue(List.of(PresetBuilder.easeOut()), 0, 1));
        PresetBuilder.fade(output, 0xFFFFE8C8, 0xFFFFE0B8);
    }

    private static void puffs(VFXSystemBuilder system) {
        system.world().capacity(256).spawn(SpawnRateBlock.class).input("rate", 14f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.25f);
        system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.1f, 0.8f, -0.1f), new Vector3f(0.1f, 1.4f, 0.1f));
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(1.8f, 3.2f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.7f, 1.1f);
        turned(system);
        system.start(SetAttributeBlock.AngularVelocity.class).between(new Vector3f(0, 0, -25), new Vector3f(0, 0, 25));
        system.update(TurbulenceBlock.class).input("strength", 0.5f).input("frequency", 0.5f);
        var output = sprites(system, "fire:smoke_cloud").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        PresetBuilder.overLife(output, "size", 1f, 2.6f);
        PresetBuilder.fade(output, 0x00FFFFFF, 0xC0FFFFFF, 0x70FFFFFF, 0x00FFFFFF);
    }

    private static void dust(VFXSystemBuilder system) {
        system.world().capacity(1024).spawn(SpawnRateBlock.class).input("rate", 120f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "box").input("size", new Vector3f(10, 5, 10)).input("center", new Vector3f(0, 2, 0));
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(4f, 8f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.04f, 0.12f);
        system.update(TurbulenceBlock.class).input("strength", 0.25f).input("frequency", 0.3f).input("evolution", 0.2f);
        system.update(DragBlock.class).input("drag", 0.5f);
        PresetBuilder.fade(sprites(system, "light:glow"),
                0x00FFF0D0, 0xB0FFF0D0, 0xB0FFE8C0, 0x00FFE8C0);
    }

    private static void falling(VFXSystemBuilder system) {
        system.world().capacity(8192).spawn(SpawnRateBlock.class).input("rate", 500f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "box").input("size", new Vector3f(16, 1, 16)).input("center", new Vector3f(0, 8, 0));
        system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.2f, -1.7f, -0.2f), new Vector3f(0.2f, -1.1f, 0.2f));
        system.start(SetAttributeBlock.Lifetime.class).input("value", 8f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.07f, 0.17f);
        turned(system);
        system.start(SetAttributeBlock.AngularVelocity.class).between(new Vector3f(0, 0, -60), new Vector3f(0, 0, 60));
        system.update(TurbulenceBlock.class).input("strength", 0.7f).input("frequency", 0.25f);
        system.update(KillInBlocksBlock.class).option(KillInBlocksBlock.WHEN, KillInBlocksBlock.IN_EITHER);
        PresetBuilder.fade(sprites(system, "nature:snowflake").option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD),
                0x00FFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0x00FFFFFF);
    }

    private static void swirl(VFXSystemBuilder system) {
        system.capacity(8192).spawn(SpawnRateBlock.class).input("rate", 1500f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "torus").input("radius", 2f).input("tubeRadius", 0.25f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(1.6f, 2.6f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.03f, 0.08f);
        system.update(VortexBlock.class).option(AbstractForceBlock.FLOW, AbstractForceBlock.WIND)
                .input("strength", 3f).input("pull", 0.8f).input("drag", 8f);
        system.update(TurbulenceBlock.class).input("strength", 0.8f).input("frequency", 0.6f);
        PresetBuilder.fade(sprites(system, "light:spark"),
                0x003C6CFF, 0xFF3C8CFF, 0xFF8A5CFF, 0x00FF7AD8);
    }

    private static void debris(VFXSystemBuilder system) {
        system.world().capacity(128).spawn(SpawnBurstBlock.class).input("count", 30f);
        system.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 60f).input("min", 4f).input("max", 9f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(4f, 6f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.08f, 0.22f);
        system.start(SetAttributeBlock.Angle.class).between(new Vector3f(), new Vector3f(360, 360, 360));
        system.start(SetAttributeBlock.AngularVelocity.class).between(new Vector3f(-500), new Vector3f(500));
        system.update(GravityBlock.class).input("force", PresetBuilder.down(18));
        system.update(CollideBlocksBlock.class).input("bounce", 0.35f).input("friction", 0.5f);
        var output = system.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).look(setting -> {
            setting.setModel(new MeshData(new JsonModelSource(ResourceLocation.withDefaultNamespace("block/cobblestone"))));
            setting.setLayer(RendererSetting.Layer.Opaque);
        });
        output.material(BlockTextureSheetMaterial.INSTANCE, BlendMode.Preset.OPAQUE);
        PresetBuilder.overLife(output, "size", 1f, 0f, 0.95f);
    }

    private static void breaking(VFXSystemBuilder system) {
        var graph = system.graph();
        var model = new BrokenModelSource(new JsonModelSource(ResourceLocation.withDefaultNamespace("block/bookshelf")), 60);
        var burst = system.world().capacity(1024).spawn(SpawnBurstBlock.class);
        var place = system.start(PositionPieceBlock.class).input("center", new Vector3f(0, 0.5f, 0));
        system.start(SpeedBlock.class).input("min", 0.4f).input("max", 2.6f);
        system.start(SetAttributeBlock.AngularVelocity.class).between(new Vector3f(-240), new Vector3f(240));
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(3f, 5f);
        system.update(GravityBlock.class);
        system.update(CollideBlocksBlock.class).option(Contact.RADIUS, Contact.BOX).input("bounce", 0.25f).input("friction", 0.4f);
        system.update(ComeToRestBlock.class);
        var output = system.output(MeshOutputContext.class).option(MeshOutputContext.MESH_BY, MeshOutputContext.PIECE)
                .option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(MaterialLibrary.get("surface:own"), BlendMode.Preset.OPAQUE);
        PresetBuilder.overLife(output, "size", 1f, 0f, 0.85f);

        var mesh = graph.expose("mesh", VFXTypes.MESH, new MeshValue(model), place.model(), "mesh");
        var info = graph.node(MeshInfoNode.class);
        graph.read(mesh, info.model(), "mesh");
        graph.connect(info.model(), MeshInfoNode.PIECES, burst.model(), "count");
    }

    private static void glow(VFXSystemBuilder system) {
        system.capacity(4).spawn(SpawnPeriodicBlock.class).input("count", 1f).input("period", 1f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 2f);
        system.start(SetAttributeBlock.Size.class).input("value", 1.8f);
        system.start(SetAttributeBlock.Color.class).input("value", bright(1, 1, 1, 1.5f));
        PresetBuilder.fade(sprites(system, "light:glow"), 0x0060C8FF, 0xFF60C8FF, 0x0060C8FF);
    }

    private static void ring(VFXSystemBuilder system) {
        system.world().capacity(16).spawn(SpawnBurstBlock.class).input("count", 1f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 0.7f);
        system.start(SetAttributeBlock.Size.class).input("value", 6f);
        system.start(SetAttributeBlock.Color.class).input("value", bright(1, 1, 1, 2));
        var output = sprites(system, "ground:shockwave");
        output.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.GROUND);
        PresetBuilder.overLife(output, "size", 0.05f, 1f).input("curve", new CurveValue(List.of(PresetBuilder.easeOut()), 0, 1));
        PresetBuilder.fade(output, 0xFFFFFFFF, 0xFFA0D8FF, 0x003080FF);
    }

    private static void trail(VFXSystemBuilder system) {
        system.world().capacity(1024).spawn(SpawnDistanceBlock.class).input("perBlock", 8f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1f);
        system.start(SetAttributeBlock.Size.class).input("value", 0.3f);
        system.start(SetAttributeBlock.Color.class).input("value", bright(0.4f, 0.8f, 1, 1.5f));
        var output = system.output(RibbonOutputContext.class).material(MaterialLibrary.get("trail:streaks"), BlendMode.Preset.ALPHA);
        PresetBuilder.overLife(output, "size", 1f, 0f);
        PresetBuilder.overLife(output, "alpha", 1f, 0f);
    }

    /** Sparks, and a ribbon behind each of them. */
    private static void trails(VFXSystemBuilder heads) {
        heads.world().capacity(256).spawn(SpawnRateBlock.class).input("rate", 30f);
        heads.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 45f).input("min", 5f).input("max", 9f);
        heads.start(SetAttributeBlock.Lifetime.class).onTheWay(1f, 1.8f);
        heads.start(SetAttributeBlock.Size.class).input("value", 0.16f);
        heads.start(SetAttributeBlock.Color.class).between(new HDRColor(1, 0.45f, 0.12f, 1, 2), new HDRColor(1, 0.8f, 0.3f, 1, 2));
        heads.update(GravityBlock.class).input("force", PresetBuilder.down(9));
        PresetBuilder.overLife(sprites(heads, "light:glow"), "size", 1f, 0f);

        var points = heads.graph().system().named(nameOf(TRAIL).getString()).world().capacity(8192);
        points.inherit("position", "color").inheritAs("stripIndex", "particleId");
        points.start(SetAttributeBlock.Lifetime.class).input("value", 0.45f);
        points.start(SetAttributeBlock.Size.class).input("value", 0.09f);
        var ribbons = points.output(RibbonOutputContext.class).material(MaterialLibrary.get("trail:soft"), BlendMode.Preset.ALPHA);
        PresetBuilder.overLife(ribbons, "size", 1f, 0f);
        PresetBuilder.overLife(ribbons, "alpha", 1f, 0f);
        heads.trigger(TriggerBlock.OVER_DISTANCE, points).input("rate", 8f);
    }

    /** One line of particles that never end, laid along the way anew in every step. */
    private static VFXSystemBuilder.Node line(VFXSystemBuilder system, int strips, int points, Vector3f to) {
        system.strips(strips, points).spawn(SpawnBurstBlock.class).input("count", (float) strips);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        return system.update(PathBlock.class).input("to", to);
    }

    private static void beam(VFXSystemBuilder system) {
        line(system, 1, 16, new Vector3f(0, 0, 6));
        system.start(SetAttributeBlock.Size.class).input("value", 0.35f);
        system.start(SetAttributeBlock.Color.class).input("value", bright(0.35f, 0.75f, 1, 2));
        system.output(RibbonOutputContext.class).material(MaterialLibrary.get("trail:beam"), BlendMode.Preset.ALPHA);
        halo(system, 4);
    }

    private static void halo(VFXSystemBuilder system, float wider) {
        var halo = system.output(RibbonOutputContext.class).material(MaterialLibrary.get("trail:soft"), BlendMode.Preset.ALPHA);
        halo.block(SetAttributeBlock.Size.class).option(Composition.OPTION, Composition.MULTIPLY).input("value", wider);
        halo.block(SetAttributeBlock.Alpha.class).input("value", 0.25f);
    }

    private static void lightning(VFXSystemBuilder system) {
        line(system, 4, 32, new Vector3f(0, -3, 0)).input("from", new Vector3f(0, 2, 0));
        system.update(JaggedBlock.class).input("rate", 12f).input("amplitude", 0.5f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.04f, 0.14f);
        system.start(SetAttributeBlock.Color.class).input("value", bright(0.35f, 0.55f, 1, 3));
        system.output(RibbonOutputContext.class).material(MaterialLibrary.get("trail:soft"), BlendMode.Preset.ALPHA);
        halo(system, 6);
    }

    private static void surface(VFXSystemBuilder system) {
        system.capacity(8192).spawn(SpawnRateBlock.class).input("rate", 2000f);
        system.start(PositionMeshBlock.class).input("mesh", new MeshValue(new ObjModelSource(Photon.id("models/sphere.obj")))).input("size", new Vector3f(2));
        system.start(SpeedBlock.class).input("min", 0f).input("max", 0.3f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(0.6f, 1.8f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.025f, 0.06f);
        system.update(TurbulenceBlock.class).input("strength", 1f).input("frequency", 0.9f);
        PresetBuilder.fade(sprites(system, "light:spark"),
                0x0060FFF0, 0xFF40E8D8, 0xFF2090FF, 0x002030FF);
    }

    private static void light(VFXSystemBuilder system) {
        system.capacity(16).spawn(SpawnRateBlock.class).input("rate", 8f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(0.25f, 0.45f);
        system.start(SetAttributeBlock.Color.class).between(new HDRColor(1, 0.45f, 0.15f, 1, 1), new HDRColor(1, 0.65f, 0.3f, 1, 1));
        PresetBuilder.overLife(system.output(LightOutputContext.class).option(LightOutputContext.MOST, 4).input("range", 7f).input("intensity", 1f), "alpha", 1f, 0f);
    }

    private static void fluid(VFXSystemBuilder system) {
        system.world().capacity(128).spawn(SpawnRateBlock.class).input("rate", 24f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.25f);
        system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.2f, 0.8f, -0.2f), new Vector3f(0.2f, 1.6f, 0.2f));
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(0.3f, 0.7f);
        system.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.62f, 0.6f, 0.58f, 1, 1));
        system.output(SmokeOutputContext.class).input("radius", 0.35f).input("smokeRate", 3f).input("heatRate", 1.6f)
                .input(SmokeOutputContext.DISSIPATION, 0.15f);
    }

    // As many come a second as fill what they come through at their speed, with eight of them to a cell.

    private static void water(VFXSystemBuilder system) {
        system.world().capacity(24_000).spawn(SpawnRateBlock.class).input("rate", 3000f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").option(Sampling.OPTION, Sampling.EVEN).input("radius", 0.25f);
        system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(0, 4, 0));
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(5f, 7f);
        system.update(GravityBlock.class).input("force", PresetBuilder.down(9.8f));
        system.update(LiquidFoamBlock.class).input("amount", 0.25f).input("speed", 3f);
        system.update(LiquidBlock.class).option(LiquidBlock.BOX_SIZE, new Vector3f(6, 4, 6)).option(LiquidBlock.BOX_CENTER, new Vector3f(0, 1, 0));
        system.output(LiquidOutputContext.class);
    }

    private static void sand(VFXSystemBuilder system) {
        system.world().capacity(16_000).spawn(SpawnRateBlock.class).input("rate", 1200f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").option(Sampling.OPTION, Sampling.EVEN)
                .input("radius", 0.13f).input("center", new Vector3f(0, 1.4f, 0));
        system.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(0, -1.5f, 0));
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(8f, 11f);
        system.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.78f, 0.6f, 0.4f, 1, 1), new HDRColor(0.94f, 0.83f, 0.64f, 1, 1));
        system.update(GravityBlock.class).input("force", PresetBuilder.down(9.8f));
        system.update(LiquidBlock.class).option(LiquidBlock.MATERIAL, LiquidBlock.SAND).option(LiquidBlock.BOX_SIZE, new Vector3f(4, 3.5f, 4))
                .option(LiquidBlock.BOX_CENTER, new Vector3f(0, 1, 0));
        system.output(LiquidOutputContext.class).option(LiquidOutputContext.KIND, LiquidOutputContext.GRAINS);
    }
}
