package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.math.interpolation.LerpNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.PortalRole;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BlocksModelSource;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CameraNode;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.OnStripNode;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import org.joml.Vector3f;
import org.joml.Vector3i;

/**
 * A ring of sparks that turns, throws them off and opens onto another place, until it is told to end. It stands upright and looks along z,
 * and what is seen in it is the blocks some way off, as if they stood behind it.
 */
final class SparkPortalPreset extends SpellPreset {
    private static final String RADIUS = "radius", SPARKS = "sparksPerSecond", SPIN = "spin", HOT = "hot", COOL = "cool", GLOW = "glow", GROUP = "spark_portal";
    private static final float OPENS = 0.9f, CLOSES = 0.7f;
    /** Blocks: how deep one can see into it, and how far away that is. */
    private static final int DEEP = 40, FAR = 72;

    private static final HDRColor YELLOW = new HDRColor(1, 0.55f, 0.16f, 1, 1.1f), ROSE = new HDRColor(1, 0.17f, 0.2f, 1, 1.6f), PINK = new HDRColor(1, 0.1f, 0.24f, 1, 0.8f);

    private SparkPortalPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new SparkPortalPreset(graph);
        preset.ring();
        preset.running();
        preset.thrown();
        preset.otherSide();
        graph.arrange();
    }

    /** As large as it is now, times that. */
    private Value radius(float times) {
        var opens = minus(1f, times(minus(1f, smoothstep(0f, OPENS, effectTime())), minus(1f, smoothstep(0f, OPENS, effectTime()))));
        var closes = minus(1f, smoothstep(0f, CLOSES, value(EffectTimeNode.class, "stopped")));
        return times(number(RADIUS, 1.4f, times), times(opens, closes)).called("How large it is now");
    }

    private Value turn(Value angle, Object far) {
        return times(vec3(cosine(angle), sine(angle), 0f), far);
    }

    // ---- the ring ----------------------------------------------------------------------------

    private void ring() {
        var ring = graph.system().named("ring").strips(1, 72).world().leaves(CLOSES);
        ring.spawn(SpawnBurstBlock.class).input("count", 1);
        var angle = times(value(OnStripNode.class, "along"), Mth.TWO_PI);
        change(ring.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, turn(angle, radius(1)));
        for (int i = 0; i < 3; i++) {
            var material = picture(i == 2 ? "trail_streaks" : "trail_soft");
            if (i == 0) {
                material.screenDistortion.setEnable(true);
                material.screenDistortion.strength.value = 0.02f;
            }
            if (i == 2) {
                material.main.texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.CLAMP);
                material.main.texture.tiling(5, 1).scroll(2.2f, 0);
            }
            var blend = i == 0 ? COVERS : GLOWS;
            var output = ring.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, blend), blend)
                    .called(i == 0 ? "bent air" : i == 1 ? "glow" : "hot");
            large(output, radius(i == 0 ? 0.5f : i == 1 ? 0.8f : 0.15f));
            if (i == 1) {
                tint(output, GLOW, PINK);
                change(output, "alpha", Composition.MULTIPLY, 0.35f);
            } else if (i == 2) {
                tint(output, HOT, YELLOW);
            }
        }

        var light = burst("light", 1, 1, 0).leaves(CLOSES);
        stands(light, new Vector3f(0, 0, 0.4f));
        var flickers = sum(1f, times(sine(times(effectTime(), 31f)), times(sine(times(effectTime(), 13f)), 0.14f)));
        tint(light(light, radius(5), times(times(radius(1), flickers), 3.5f)), HOT, YELLOW);
    }

    /** Sparks that run around in it, close together. */
    private void running() {
        var running = graph.system().named("sparks of the ring").capacity(2048).world();
        put(running.spawn(SpawnRateBlock.class), "rate", times(sparksPerSecond(0.14f), least(radius(1), 1f)));
        lives(running, 0.25f, 0.75f);
        var angle = sum(random(0f, Mth.TWO_PI), times(times(get("age"), number(SPIN, 6.2f, -1)), random(0.65f, 1.25f)));
        var place = turn(angle, sum(radius(1), times(random(-0.09f, 0.11f), sum(1f, get("age")))));
        change(running.updater(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(place, vec3(0f, 0f, random(-0.07f, 0.07f))));
        change(running.updater(), "direction", Composition.OVERWRITE, vec3(minus(0f, sine(angle)), cosine(angle), 0f));
        var output = quad(running, "light:streak", GLOWS);
        faces(output, OrientBlock.DIRECTION);
        large(output, 1f);
        scaled(output, times(vec3(random(0.05f, 0.1f), random(0.25f, 0.6f), 1f), least(1f, radius(1.2f))));
        burning(output, 0.35f, 0.9f);
        waxes(output, "alpha", 0, 0, 0.15f, 1, 0.7f, 1, 1, 0);
    }

    private Value sparksPerSecond(float times) {
        return number(SPARKS, 9000, times);
    }

    /** From one colour to the other between these shares of its life. */
    private void burning(VFXSystemBuilder.Context output, float from, float to) {
        var node = graph.node(LerpNode.class);
        tint(node, "a", HOT, YELLOW);
        tint(node, "b", COOL, ROSE);
        put(node, "t", smoothstep(from, to, lived()));
        change(output, SetAttributeBlock.Color.class, Composition.OVERWRITE, new Value(node, "out"));
    }

    // ---- what flies off ----------------------------------------------------------------------

    private void thrown() {
        var thrown = graph.system().named("sparks thrown off").capacity(16_384).world();
        put(thrown.spawn(SpawnRateBlock.class), "rate", times(sparksPerSecond(1), least(radius(0.6f), 1.5f)));
        mostly(thrown.start(AttributeOverLifeBlock.class), "lifetime", Composition.OVERWRITE, 0.22f, 2.3f);
        var angle = random(0f, Mth.TWO_PI).called("Where on the ring");
        change(thrown.starter(), SetAttributeBlock.Position.class, Composition.OVERWRITE, sum(turn(angle, sum(radius(1), random(-0.03f, 0.1f))), vec3(0f, 0f, random(-0.08f, 0.08f))));
        var along = times(vec3(sine(angle), minus(0f, cosine(angle)), 0f), times(times(number(SPIN, 6.2f, 0.8f), radius(0.6f)), random(0.55f, 1.35f)));
        var away = turn(angle, random(0.4f, 3.4f));
        flies(thrown, sum(sum(along, away), random(new Vector3f(-0.5f, -0.5f, -1.1f), new Vector3f(0.5f, 0.7f, 1.1f))));

        thrown.update(GravityBlock.class).input("force", down(4.2f));
        thrown.update(TurbulenceBlock.class).input("strength", 5f).input("frequency", 0.7f);
        thrown.update(DragBlock.class).input("drag", 1.1f);
        thrown.update(CollideBlocksBlock.class).option(CollideBlocksBlock.WITH, CollideBlocksBlock.BOTH).input("bounce", 0.42f).input("friction", 0.12f);

        var output = quad(thrown, "light:streak", GLOWS);
        faces(output, OrientBlock.VELOCITY);
        large(output, 1f);
        var wide = random(0.05f, 0.12f);
        scaled(output, vec3(wide, sum(times(wide, 1.6f), times(length(get("velocity")), 0.06f)), 1f));
        burning(output, 0.06f, 0.45f);
        waxes(output, "alpha", 0, 0, 0.04f, 1, 0.55f, 0.8f, 1, 0);
        waxes(output, "size", 0, 1, 0.5f, 0.85f, 1, 0.4f);
    }

    // ---- what is seen in it ------------------------------------------------------------------

    private static VFXSystemBuilder.Context portal(VFXSystemBuilder.Context output, PortalRole role, int order) {
        return output.look(look -> {
            look.getPortal().setEnable(true);
            look.getPortal().setRole(role);
            look.getPortal().setGroup(GROUP);
            look.setOrderInLayer(order);
        });
    }

    private void otherSide() {
        var door = graph.system().named("door").capacity(1).world().leaves(CLOSES);
        door.spawn(SpawnBurstBlock.class).input("count", 1);
        var round = picture("mask_round");
        round.main.texture.colorMode = KilaTexture.ColorMode.LUMINANCE_AS_ALPHA;
        var opening = portal(quad(door, round, COVERS), PortalRole.HIDDEN_MASK, -1).called("opening");
        opening.look(look -> look.getPortal().setCutoff(0.02f));
        large(opening, radius(2.04f));
        aims(opening, new Vector3f(0, 0, 1));

        var beyond = graph.system().named("other side").capacity(1).world().leaves(CLOSES);
        beyond.spawn(SpawnBurstBlock.class).input("count", 1);
        var sky = picture("noise_value");
        sky.main.texture.texture = KilaTextures.GRADIENT_LINEAR;
        sky.main.texture.polar = true;
        sky.fog = false;
        ramp(sky, 0xFF1C4C9C, 0xFF3A78C8, 0xFFA8CCE8, 0xFF90A4B0, 0xFF58646C);
        var heaven = portal(mesh(beyond, "vfx/shell", sky, SOLID), PortalRole.INSIDE, 0).called("sky");
        aims(heaven, UP);
        large(heaven, 3f * DEEP);
        change(heaven, SetAttributeBlock.Position.class, Composition.OVERWRITE, value(CameraNode.class, "position").called("Around whoever looks"));
        tint(heaven, "sky", new HDRColor(1, 1, 1, 1, 1));

        var there = new BlocksModelSource(new Vector3i(45, 24, DEEP), new Vector3i(0, -4, -DEEP / 2 - 1)).setAway(new Vector3i(0, 0, FAR));
        var blocks = portal(mesh(beyond, there, new TextureMaterial(InventoryMenu.BLOCK_ATLAS), SOLID), PortalRole.INSIDE, 1).called("blocks some way off");
        blocks.look(look -> look.setShade(true));
        large(blocks, 1f);
    }
}
