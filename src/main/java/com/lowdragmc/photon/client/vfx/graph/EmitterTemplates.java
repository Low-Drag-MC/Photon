package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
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
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.KillInBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnDistanceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnPeriodicBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.StretchBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VortexBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.util.function.Consumer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/** Emitters to start one's own from: small, of modules only, and nothing in them needs another emitter. */
public final class EmitterTemplates {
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
        ALL.put("glow", EmitterTemplates::glow);
        ALL.put("ring", EmitterTemplates::ring);
        ALL.put("trail", EmitterTemplates::trail);
        ALL.put("surface", EmitterTemplates::surface);
        ALL.put("light", EmitterTemplates::light);
        ALL.put("fluid", EmitterTemplates::fluid);
    }

    private EmitterTemplates() {
    }

    /** By their ids, each to be built into an emitter that is new. */
    public static Map<String, Consumer<VFXSystemBuilder>> all() {
        return ALL;
    }

    private static HDRColor bright(float r, float g, float b, float intensity) {
        return new HDRColor(r, g, b, 1, intensity);
    }

    private static void turned(VFXSystemBuilder system) {
        system.start(SetAttributeBlock.Angle.class).between(new Vector3f(), new Vector3f(0, 0, 360));
    }

    private static void fountain(VFXSystemBuilder system) {
        system.world().capacity(1024).spawn(SpawnRateBlock.class).input("rate", 120f);
        system.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 14f).input("min", 5f).input("max", 7f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(1f, 1.6f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.04f, 0.09f);
        system.update(GravityBlock.class).input("force", PresetBuilder.down(9.8f));
        PresetBuilder.fade(system.output(QuadOutputContext.class).material(PresetBuilder.circle(), BlendMode.Preset.ADDITIVE),
                0xFFE6F6FF, 0xFF60B8FF, 0x002060FF);
    }

    private static void burst(VFXSystemBuilder system) {
        system.world().capacity(512).spawn(SpawnBurstBlock.class).input("count", 160f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.1f);
        system.start(SpeedBlock.class).input("min", 2f).input("max", 8f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(0.4f, 1.1f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.03f, 0.07f);
        system.start(SetAttributeBlock.Color.class).input("value", bright(1, 1, 1, 2));
        system.update(DragBlock.class).input("drag", 3f);
        system.update(GravityBlock.class).input("force", PresetBuilder.down(3));
        var output = system.output(QuadOutputContext.class).material(PresetBuilder.circle(), BlendMode.Preset.ADDITIVE);
        output.block(StretchBlock.class).input("bySpeed", 0.6f).input("most", 8f);
        PresetBuilder.fade(output, 0xFFFFFFFF, 0xFFFFC860, 0xFFFF6A20, 0x00C02000);
    }

    private static void sparks(VFXSystemBuilder system) {
        system.world().capacity(2048).spawn(SpawnRateBlock.class).input("rate", 150f);
        system.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 40f).input("min", 3f).input("max", 8f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(0.6f, 1.6f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.02f, 0.04f);
        system.start(SetAttributeBlock.Color.class).input("value", bright(1, 1, 1, 3));
        system.update(GravityBlock.class).input("force", PresetBuilder.down(12));
        system.update(CollideBlocksBlock.class).input("bounce", 0.45f).input("friction", 0.25f);
        var output = system.output(QuadOutputContext.class).material(PresetBuilder.circle(), BlendMode.Preset.ADDITIVE);
        output.block(StretchBlock.class).input("bySpeed", 0.9f).input("most", 9f);
        PresetBuilder.fade(output, 0xFFFFF4D8, 0xFFFFB347, 0xFFFF5A1E, 0x00C01800);
    }

    private static void flames(VFXSystemBuilder system) {
        system.world().capacity(512).spawn(SpawnRateBlock.class).input("rate", 90f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.3f);
        system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.15f, 1.2f, -0.15f), new Vector3f(0.15f, 2.4f, 0.15f));
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(0.45f, 0.95f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.45f, 0.8f);
        turned(system);
        system.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 1, 1, 0.4f, 1.3f));
        system.update(TurbulenceBlock.class).input("strength", 2.2f).input("frequency", 0.9f).input("evolution", 1.2f);
        var output = PresetBuilder.puffs(system, BlendMode.Preset.ADDITIVE);
        PresetBuilder.overLife(output, "size", 1f, 0.25f);
        PresetBuilder.fade(output, 0x00FFE9A0, 0xFFFFC04A, 0xFFFF6A14, 0x80B01C04, 0x00300400);
    }

    private static void puffs(VFXSystemBuilder system) {
        system.world().capacity(256).spawn(SpawnRateBlock.class).input("rate", 18f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.25f);
        system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.1f, 0.8f, -0.1f), new Vector3f(0.1f, 1.4f, 0.1f));
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(1.8f, 3f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.5f, 0.8f);
        turned(system);
        system.start(SetAttributeBlock.AngularVelocity.class).between(new Vector3f(0, 0, -30), new Vector3f(0, 0, 30));
        system.update(TurbulenceBlock.class).input("strength", 0.5f).input("frequency", 0.5f);
        var output = PresetBuilder.puffs(system, BlendMode.Preset.ALPHA).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
        PresetBuilder.overLife(output, "size", 1f, 2.6f);
        PresetBuilder.fade(output, 0x00D0D0D0, 0xA0C8C8C8, 0x60C0C0C0, 0x00B8B8B8);
    }

    private static void dust(VFXSystemBuilder system) {
        system.world().capacity(1024).spawn(SpawnRateBlock.class).input("rate", 60f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "box").input("size", new Vector3f(10, 5, 10)).input("center", new Vector3f(0, 2, 0));
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(4f, 8f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.015f, 0.04f);
        system.update(TurbulenceBlock.class).input("strength", 0.25f).input("frequency", 0.3f).input("evolution", 0.2f);
        system.update(DragBlock.class).input("drag", 0.5f);
        PresetBuilder.fade(system.output(QuadOutputContext.class).material(PresetBuilder.circle(), BlendMode.Preset.ADDITIVE),
                0x00FFF0D0, 0xB0FFF0D0, 0xB0FFE8C0, 0x00FFE8C0);
    }

    private static void falling(VFXSystemBuilder system) {
        system.world().capacity(8192).spawn(SpawnRateBlock.class).input("rate", 500f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "box").input("size", new Vector3f(16, 1, 16)).input("center", new Vector3f(0, 8, 0));
        system.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.2f, -1.7f, -0.2f), new Vector3f(0.2f, -1.1f, 0.2f));
        system.start(SetAttributeBlock.Lifetime.class).input("value", 8f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.04f, 0.1f);
        system.update(TurbulenceBlock.class).input("strength", 0.7f).input("frequency", 0.25f);
        system.update(KillInBlocksBlock.class).option(KillInBlocksBlock.WHEN, KillInBlocksBlock.IN_EITHER);
        PresetBuilder.fade(system.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD)
                .material(PresetBuilder.circle(), BlendMode.Preset.ALPHA), 0x00FFFFFF, 0xE6FFFFFF, 0xE6FFFFFF, 0xE6FFFFFF, 0x00FFFFFF);
    }

    private static void swirl(VFXSystemBuilder system) {
        system.capacity(8192).spawn(SpawnRateBlock.class).input("rate", 1500f);
        system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "torus").input("radius", 2f).input("tubeRadius", 0.25f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(1.6f, 2.6f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.02f, 0.045f);
        system.update(VortexBlock.class).option(AbstractForceBlock.FLOW, AbstractForceBlock.WIND)
                .input("strength", 3f).input("pull", 0.8f).input("drag", 8f);
        system.update(TurbulenceBlock.class).input("strength", 0.8f).input("frequency", 0.6f);
        PresetBuilder.fade(system.output(QuadOutputContext.class).material(PresetBuilder.circle(), BlendMode.Preset.ADDITIVE),
                0x003C6CFF, 0xFF3C8CFF, 0xFF8A5CFF, 0x00FF7AD8);
    }

    private static void debris(VFXSystemBuilder system) {
        system.world().capacity(128).spawn(SpawnBurstBlock.class).input("count", 30f);
        system.start(SpeedBlock.class).option(SpeedBlock.MODE, SpeedBlock.VECTOR).input("spread", 60f).input("min", 4f).input("max", 9f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(2f, 3.5f);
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
        PresetBuilder.overLife(output, "size", 1f, 0f, 0.8f);
    }

    private static void glow(VFXSystemBuilder system) {
        system.capacity(4).spawn(SpawnPeriodicBlock.class).input("count", 1f).input("period", 1f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 2f);
        system.start(SetAttributeBlock.Size.class).input("value", 1.6f);
        system.start(SetAttributeBlock.Color.class).input("value", bright(1, 1, 1, 1.5f));
        var output = system.output(QuadOutputContext.class).material(PresetBuilder.circle(), BlendMode.Preset.ADDITIVE);
        PresetBuilder.fade(output, 0x0060C8FF, 0xFF60C8FF, 0x0060C8FF);
    }

    private static void ring(VFXSystemBuilder system) {
        system.world().capacity(16).spawn(SpawnBurstBlock.class).input("count", 1f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 0.7f);
        system.start(SetAttributeBlock.Size.class).input("value", 6f);
        system.start(SetAttributeBlock.Color.class).input("value", bright(1, 1, 1, 2));
        var output = system.output(QuadOutputContext.class).material(PresetBuilder.texture("ring"), BlendMode.Preset.ADDITIVE);
        output.block(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.AXES).input("forward", new Vector3f(0, 1, 0)).input("up", new Vector3f(0, 0, 1));
        PresetBuilder.overLife(output, "size", 0.05f, 1f).input("curve", new CurveValue(List.of(PresetBuilder.easeOut()), 0, 1));
        PresetBuilder.fade(output, 0xFFFFFFFF, 0xFFA0D8FF, 0x003080FF);
    }

    private static void trail(VFXSystemBuilder system) {
        system.world().capacity(1024).spawn(SpawnDistanceBlock.class).input("perBlock", 8f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1f);
        system.start(SetAttributeBlock.Size.class).input("value", 0.3f);
        system.start(SetAttributeBlock.Color.class).input("value", bright(0.4f, 0.8f, 1, 1.5f));
        var output = system.output(RibbonOutputContext.class).material(PresetBuilder.texture("laser"), BlendMode.Preset.ADDITIVE);
        PresetBuilder.overLife(output, "size", 1f, 0f);
        PresetBuilder.overLife(output, "alpha", 1f, 0f);
    }

    private static void surface(VFXSystemBuilder system) {
        system.capacity(8192).spawn(SpawnRateBlock.class).input("rate", 2000f);
        system.start(PositionMeshBlock.class).input("mesh", new MeshValue(new ObjModelSource(Photon.id("models/sphere.obj")))).input("size", new Vector3f(2));
        system.start(SpeedBlock.class).input("min", 0f).input("max", 0.3f);
        system.start(SetAttributeBlock.Lifetime.class).onTheWay(0.6f, 1.8f);
        system.start(SetAttributeBlock.Size.class).onTheWay(0.015f, 0.035f);
        system.update(TurbulenceBlock.class).input("strength", 1f).input("frequency", 0.9f);
        PresetBuilder.fade(system.output(QuadOutputContext.class).material(PresetBuilder.circle(), BlendMode.Preset.ADDITIVE),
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
                .option(SmokeOutputContext.DISSIPATION, 0.15f);
    }
}
