package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.CurveValue;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.LengthNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.advanced.NormalizeNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.MultiplyNode;
import com.lowdragmc.kilagraph.rendertype.nodes.math.basic.SqrtNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BlocksModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.FXCompositeMode;
import com.lowdragmc.photon.client.vfx.graph.block.AttractBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.BlackHoleLookBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ForceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OnGroundBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpinBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import java.util.List;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3f;

/** A black hole opens over the ground: a disk of clouds goes around it, the world behind it bends, and what lies there is torn away. In the end it falls in on itself. */
final class BlackHolePreset extends PresetNodes {
    private static final String SIZE = "size", HEIGHT = "height", LASTS = "lasts", BRIGHTNESS = "brightness";
    private static final float WIDE = 30, PULL = 190, FALLS_IN = 1.3f;

    private boolean sizeKnown, heightKnown, lastsKnown;

    private BlackHolePreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new BlackHolePreset(graph);
        var end = preset.hole();
        preset.debris();
        preset.dust();
        preset.end(end);
        graph.arrange();
    }

    /** What is one block at the size it comes with. */
    private Value unit() {
        var unit = graph.node(MultiplyNode.class).called("In blocks of its size").input("b", 1 / WIDE);
        if (sizeKnown) graph.read(SIZE, unit.model(), "a");
        else graph.expose(SIZE, TypeHandles.FLOAT, WIDE, unit.model(), "a");
        sizeKnown = true;
        return new Value(unit, "out");
    }

    private Value middle() {
        var high = graph.node(MultiplyNode.class);
        if (heightKnown) graph.read(HEIGHT, high.model(), "a");
        else graph.expose(HEIGHT, TypeHandles.FLOAT, 5f, high.model(), "a");
        heightKnown = true;
        put(high, "b", unit());
        return vec3(0f, new Value(high, "out"), 0f);
    }

    private Value lasts() {
        var lasts = graph.node(MultiplyNode.class).input("b", 1f);
        if (lastsKnown) graph.read(LASTS, lasts.model(), "a");
        else graph.expose(LASTS, TypeHandles.FLOAT, 14f, lasts.model(), "a");
        lastsKnown = true;
        return new Value(lasts, "out");
    }

    private Value fallsIn() {
        return smoothstep(minus(lasts(), FALLS_IN), lasts(), effectTime()).called("How far it has fallen in");
    }

    private VFXSystemBuilder hole() {
        var hole = graph.system().named("hole").capacity(1);
        hole.spawn(SpawnBurstBlock.class).input("count", 1f);
        put(hole.start(SetAttributeBlock.Lifetime.class), "value", lasts());
        put(hole.start(SetAttributeBlock.Position.class), "value", middle());
        hole.start(SetAttributeBlock.Any.class).option("attribute", "angle").input("value", new Vector3f(9, 0, 7));
        var opens = smoothstep(0f, 2.4f, effectTime());
        var in = fallsIn();
        change(hole.updater(), SetAttributeBlock.Size.class, Composition.OVERWRITE, times(times(unit(), WIDE), times(opens, minus(1f, times(in, in)))));

        var look = hole.output(MeshOutputContext.class).block(BlackHoleLookBlock.class);
        var disk = smoothstep(1.1f, 4f, effectTime());
        put(look, "diskOuter", lerp(3.6f, 15f, times(disk, minus(1f, times(in, 0.7f)))));
        put(look, "density", times(disk, 1.3f));
        var bright = graph.node(MultiplyNode.class);
        graph.expose(BRIGHTNESS, TypeHandles.FLOAT, 1f, bright.model(), "a");
        put(bright, "b", lerp(1f, 4f, times(in, in)));
        put(look, "brightness", new Value(bright, "out"));
        for (var color : new String[]{"innerColor", "middleColor", "outerColor"}) {
            graph.expose(color, TypeHandles.HDR_COLOR, switch (color) {
                case "innerColor" -> new HDRColor(1, 0.72f, 0.5f, 1, 1);
                case "middleColor" -> new HDRColor(0.68f, 0.36f, 0.5f, 1, 1);
                default -> new HDRColor(0.22f, 0.2f, 0.52f, 1, 1);
            }, look.model(), color);
        }

        var light = hole.output(LightOutputContext.class);
        put(light, "range", times(unit(), 15f));
        put(light, "intensity", times(disk, times(lerp(1f, 3f, in), 3f)));
        light.block(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.62f, 0.5f, 1, 1));
        return hole;
    }

    // ---- what it tears away ------------------------------------------------------------------

    private void onGround(VFXSystemBuilder system, float inner, float outer, float rate) {
        put(system.spawn(SpawnRateBlock.class), "rate", either(both(isLess(1.2f, effectTime()), isLess(effectTime(), minus(lasts(), 2f))), rate, 0f));
        put(system.start(PositionShapeBlock.class).option(ShapePorts.OPTION, VFXShapes.CIRCLE.id()).input("thickness", 1 - inner / outer), "radius", times(unit(), outer));
        system.start(OnGroundBlock.class).option(OnGroundBlock.WITHOUT, OnGroundBlock.KILL).input("lift", 0.15f);
    }

    /** Around it as fast as it takes not to fall right in, less and less high above the disk or below. */
    private void orbits(VFXSystemBuilder system, float share) {
        var arm = minus(get("position"), middle());
        var flat = times(arm, vec3(1f, 0f, 1f));
        var aside = value(NormalizeNode.class, "out", "v", vec3(part(flat, "b"), 0f, minus(0f, part(flat, "r"))));
        var speed = value(SqrtNode.class, "out", "a", over(PULL, most(value(LengthNode.class, "out", "v", flat), 1f)));
        change(system.starter(), SetAttributeBlock.Velocity.class, Composition.OVERWRITE, sum(times(aside, times(speed, random(share * 0.7f, share))), vec3(0f, random(0.5f, 2.5f), 0f)));

        var away = value(LengthNode.class, "out", "v", minus(get("position"), middle()));
        var strength = over(PULL, most(times(away, away), 1f));
        with(system.update(AttractBlock.class).option("kill", true), "center", middle(), "strength", times(strength, lerp(1f, 6f, fallsIn())), "killRadius", times(unit(), 1.35f));
        var above = minus(part(middle(), "g"), part(get("position"), "g"));
        put(system.update(ForceBlock.class).called("Towards the disk"), "force", vec3(0f, minus(times(above, 1.2f), times(part(get("velocity"), "g"), 0.9f)), 0f));
        system.update(DragBlock.class).input("drag", 0.16f);
    }

    /** Drawn into the world and before the hole, for the world is what that bends. */
    private static void seenByTheHole(RendererSetting look) {
        look.setCompositeMode(FXCompositeMode.VANILLA);
        look.setOrderInLayer(-1);
    }

    private void debris() {
        var debris = graph.system().named("debris").capacity(512).world();
        onGround(debris, 4, 13, 28);
        debris.start(SetAttributeBlock.Lifetime.class).input("value", 12f);
        put(mostly(debris.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, 0.12f, 0.5f), "to", times(unit(), 0.5f));
        debris.start(SetAttributeBlock.Scale.class).between(new Vector3f(0.6f), new Vector3f(1.2f));
        debris.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.RANDOM);
        orbits(debris, 0.95f);
        debris.update(SpinBlock.class).option(SpinBlock.SETTLE, SpinBlock.NEVER).input("min", 40f).input("max", 320f);
        var output = debris.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(BreakingStatuePreset.stone(InventoryMenu.BLOCK_ATLAS), BlendMode.Preset.OPAQUE).look(look -> {
            look.setModel(new MeshData(new BlocksModelSource(Blocks.END_STONE.defaultBlockState())));
            seenByTheHole(look);
        });
        var near = value(LengthNode.class, "out", "v", minus(get("position"), middle()));
        put(change(output, SetAttributeBlock.Color.class, Composition.BLEND, new HDRColor(1, 0.5f, 0.3f, 1, 2.2f)), "blend", smoothstep(times(unit(), 9f), times(unit(), 3f), near));
        change(output, SetAttributeBlock.Size.class, Composition.MULTIPLY, smoothstep(0f, 0.3f, get("age")));
    }

    private void dust() {
        var dust = graph.system().named("dust").capacity(512).world();
        onGround(dust, 2, 12, 26);
        dust.start(SetAttributeBlock.Lifetime.class).onTheWay(2f, 4f);
        dust.start(SetAttributeBlock.Size.class).onTheWay(0.8f, 2.6f);
        dust.start(SetAttributeBlock.Any.class).option("attribute", "angle").onTheWay(new Vector3f(), new Vector3f(0, 0, 360));
        dust.start(SetAttributeBlock.Color.class).onTheWay(new HDRColor(0.5f, 0.45f, 0.55f, 0.1f, 1), new HDRColor(0.75f, 0.65f, 0.6f, 0.26f, 1));
        orbits(dust, 0.8f);
        var output = dust.output(QuadOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(MaterialLibrary.get("fire:dust"), BlendMode.Preset.ALPHA)
                .look(BlackHolePreset::seenByTheHole);
        overLife(output, "alpha", 0, 1).input("curve", curve(0, 0, 0.3f, 1, 1, 0));
    }

    // ---- when it is over ---------------------------------------------------------------------

    private void end(VFXSystemBuilder hole) {
        var flash = graph.system().named("flash").capacity(4).inherit("position");
        hole.trigger(TriggerBlock.DEATH, flash).input("count", 1);
        flash.start(SetAttributeBlock.Lifetime.class).input("value", 0.6f);
        flash.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0.7f, 0.5f, 1, 2.2f));
        for (var name : new String[]{"light:glow", "light:star"}) {
            var output = flash.output(QuadOutputContext.class).called(name.substring(6)).material(MaterialLibrary.get(name), BlendMode.Preset.ADDITIVE);
            change(output, SetAttributeBlock.Size.class, Composition.OVERWRITE, times(unit(), name.endsWith("star") ? 14f : 8f));
            overLife(output, "size", 0, 1).input("curve", curve(0, 0.4f, 0.12f, 1, 1, 0));
        }
        put(flash.output(LightOutputContext.class).input("intensity", 9f), "range", times(unit(), 20f));

        var ring = graph.system().named("ring").capacity(4).inherit("position");
        hole.trigger(TriggerBlock.DEATH, ring).input("count", 1);
        ring.start(SetAttributeBlock.Lifetime.class).input("value", 0.9f);
        ring.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.7f, 0.5f, 0.9f, 1, 1.3f));
        ring.start(SetAttributeBlock.Any.class).option("attribute", "angle").input("value", new Vector3f(90 + 9, 0, 7));
        var output = ring.output(QuadOutputContext.class).material(MaterialLibrary.get("ground:shockwave"), BlendMode.Preset.ADDITIVE);
        change(output, SetAttributeBlock.Size.class, Composition.OVERWRITE, times(unit(), 34f));
        overLife(output, "size", 0.05f, 1).input("curve", new CurveValue(List.of(easeOut()), 0, 1));
        overLife(output, "alpha", 1, 0);
    }
}
