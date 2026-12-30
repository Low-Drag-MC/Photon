package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.RibbonOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.RandomNode;
import net.minecraft.util.FastColor;
import org.joml.Vector3f;

/** What water is drawn with in the presets of spells: foam that is torn off a cover, jets, drops and spray. */
abstract class WaterPreset extends SpellPreset {
    protected static final String WATER = "water", FOAM = "foam";
    private final HDRColor water, white;

    protected WaterPreset(VFXGraph graph, HDRColor water, HDRColor white) {
        super(graph);
        this.water = water;
        this.white = white;
    }

    protected final VFXSystemBuilder.Context wet(VFXSystemBuilder.Context output) {
        tint(output, WATER, water);
        return output;
    }

    /** For a picture in grays, whose lightest parts are {@code bright} times the color. */
    protected final VFXSystemBuilder.Context wet(VFXSystemBuilder.Context output, float bright) {
        brighter(wet(output), bright);
        return output;
    }

    private static void brighter(VFXSystemBuilder.Context output, float times) {
        output.block(SetAttributeBlock.Color.class).option(Composition.OPTION, Composition.MULTIPLY).input("value", color(1, 1, 1, times));
    }

    protected final VFXSystemBuilder.Context foamy(VFXSystemBuilder.Context output) {
        tint(output, FOAM, white);
        return output;
    }

    /** The lightest a ramp of {@link #shades} can be, as a multiple of the water's color. */
    private static final float LIGHTEST = 2.4f;

    /** For a picture in grays, from its darkest to its lightest: what these colors are with water of the color it has at first. With another they all follow. */
    protected final KilaMaterial shades(KilaMaterial material, int... argb) {
        var tint = water.toVector4f();
        var shades = new int[argb.length];
        for (int i = 0; i < argb.length; i++) {
            shades[i] = FastColor.ARGB32.color(argb[i] >>> 24, shade(argb[i] >> 16, tint.x), shade(argb[i] >> 8, tint.y), shade(argb[i], tint.z));
        }
        return ramp(material, shades);
    }

    private static int shade(int channel, float tint) {
        return Math.min(255, Math.round((channel & 255) / (tint * LIGHTEST)));
    }

    /** What {@link #shades} is drawn with, {@code bright} times as light. */
    protected final VFXSystemBuilder.Context shaded(VFXSystemBuilder.Context output, float bright) {
        return wet(output, LIGHTEST * bright);
    }

    /** Strands of water that run along a ribbon and are torn at its sides. How little is left of them is custom data 0 x. */
    protected static KilaMaterial strands(float across, float along, float runs) {
        var material = dissolves(picture("water_whirl"), "water_strands", across * 1.7f, along * 1.4f);
        for (var texture : new KilaTexture[]{material.main.texture, material.dissolve.texture}) {
            texture.wrap(KilaTexture.Wrap.REPEAT, KilaTexture.Wrap.REPEAT);
            texture.rotation = 90;
        }
        material.main.texture.tiling(across, along).scroll(0, runs);
        material.dissolve.texture.scroll(0.03f, runs * 1.3f);
        material.dissolve.softness = 0.3f;
        fromTheSides(material, 0.6f);
        return material;
    }

    protected static void fromTheSides(KilaMaterial material, float weight) {
        material.dissolve.direction = KilaDissolve.Direction.TEXTURE;
        material.dissolve.directionTexture.texture = MaterialLibrary.texture("brush_band");
        material.dissolve.directionWeight = weight;
    }

    /** One number for all the points of a strip. */
    protected final Value eachStrip(float min, float max) {
        return new Value(graph.node(RandomNode.class).option("type", "Float").option(Per.OPTION, Per.STRIP).input("min", min).input("max", max), "value");
    }

    protected static VFXSystemBuilder.Context ribbon(VFXSystemBuilder system, KilaMaterial material, BlendMode.Preset blend) {
        return system.output(RibbonOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL).material(drawn(material, blend), blend);
    }

    /** One of four torn pieces of water, out of a place the way {@code direction} goes: thrown out fast, then falling and eaten away. */
    protected final VFXSystemBuilder.Context torn(VFXSystemBuilder pieces, KilaMaterial material, Object wide, Value length, float goes, float falls) {
        var output = quad(pieces, dissolves(material, "water_strands", 1.3f, 0.8f), BURNS);
        output.option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL);
        material.additive = 0.35f;
        material.dissolve.softness = 0.35f;
        faces(output, OrientBlock.DIRECTION);
        var out = minus(1f, times(times(minus(1f, lived()), minus(1f, lived())), minus(1f, lived()))).called("Fast, then slow");
        large(output, 1f);
        scaled(output, vec3(times(wide, lerp(0.5f, 1.15f, out)), times(length, lerp(0.3f, 1f, out)), 1f));
        change(output, SetAttributeBlock.Position.class, Composition.ADD,
                sum(times(get("direction"), times(length, sum(times(lerp(0.3f, 1f, out), 0.5f), times(out, goes)))), times(UP, times(times(lived(), lived()), -falls))));
        data(output, lerp(-0.35f, 1.05f, smoothstep(0.15f, 1f, lived())), 0f);
        return output;
    }

    /** Light on the ground, down to nothing at its edge. */
    protected static KilaMaterial lit() {
        var material = picture("glow_soft");
        material.alphaClip = 0;
        return material;
    }

    /** Clouds of the finest drops that swell and are eaten away. */
    protected final VFXSystemBuilder.Context clouds(VFXSystemBuilder clouds, float smallest, float largest, float alpha, int... shades) {
        clouds.start(SetAttributeBlock.Size.class).onTheWay(smallest, largest);
        turned(clouds, new Vector3f(), new Vector3f(0, 0, 360));
        clouds.update(DragBlock.class).input("drag", 3.2f);
        clouds.update(TurbulenceBlock.class).input("strength", 1).input("frequency", 0.5f);
        var material = dissolves(shades(soft(oneOf(picture("spray_puff"), 4, 1), 0.5f), shades), "noise_value", 1, 1);
        material.dissolve.softness = 0.5f;
        var output = shaded(quad(clouds, material, COVERS), 1);
        waxes(output, "alpha", 0, alpha, 0.3f, alpha, 1, 0);
        overLife(output, "size", 0.4f, 1).input("curve", slowing());
        data(output, lerp(-0.5f, 0.75f, lived()), 0f);
        return output;
    }

    /** Fine drops, drawn long by how fast they are. */
    protected final VFXSystemBuilder.Context fineDrops(VFXSystemBuilder drops, float shortest, float longest, float wide, float falls) {
        lives(drops, shortest, longest);
        mostly(drops.start(AttributeOverLifeBlock.class), "size", Composition.OVERWRITE, wide * 0.5f, wide * 2);
        drops.update(GravityBlock.class).input("force", new Vector3f(0, -falls, 0));
        drops.update(DragBlock.class).input("drag", 1.1f);
        var output = foamy(quad(drops, picture("glow_core"), COVERS));
        faces(output, OrientBlock.VELOCITY);
        scaled(output, vec3(1f, sum(1.2f, times(length(get("velocity")), 0.45f)), 1f));
        waxes(output, "alpha", 0, 1, 0.6f, 0.9f, 1, 0);
        return output;
    }

    protected final Value easedOut(Value share) {
        return minus(1f, times(minus(1f, share), minus(1f, share)));
    }
}
