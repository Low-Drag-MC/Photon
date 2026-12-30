package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.math.interpolation.LerpNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaDissolve;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOverLifeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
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

    /** White where there is foam: custom data 0 x says how little of it is left, 0 for a cover and 1 for none. */
    protected static KilaMaterial foam(float across, float along, float scrollAcross, float scrollAlong) {
        var material = picture("noise_value");
        material.main.texture.texture = KilaTextures.WHITE;
        material.additive = 0.25f;
        dissolves(material, "foam", across, along);
        material.dissolve.texture.scroll(scrollAcross, scrollAlong);
        material.dissolve.softness = 0.09f;
        return material;
    }

    /** A little of everything between the darkest and the lightest water. */
    protected static KilaMaterial water(KilaMaterial material) {
        return ramp(material, 0xFF404040, 0xFFA0A0A0, 0xFFE8E8E8, 0xFFFFFFFF);
    }

    /** Tongues of water out of a place, the way {@code direction} goes. */
    protected final VFXSystemBuilder.Context jets(VFXSystemBuilder jets, Object wide, Value length, float gone) {
        var output = quad(jets, dissolves(ramp(oneOf(picture("water_jets"), 4, 1), 0xFF989898, 0xFFD8D8D8, 0xFFFFFFFF, 0xFFFFFFFF), "foam", 0.7f, 1.4f), COVERS);
        output.option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL);
        var half = graph.node(LerpNode.class).input("t", 0.5f);
        tint(tint(half, "a", WATER, water), "b", FOAM, white);
        change(output, SetAttributeBlock.Color.class, Composition.MULTIPLY, new Value(half, "out"));
        brighter(output, 1.3f);
        faces(output, OrientBlock.DIRECTION);
        var grown = lerp(0.2f, 1f, easedOut(lived()));
        large(output, 1f);
        scaled(output, vec3(wide, times(length, grown), 1f));
        change(output, SetAttributeBlock.Position.class, Composition.ADD, sum(times(get("direction"), times(times(length, grown), sum(0.5f, times(lived(), 0.35f)))), times(UP, times(times(lived(), lived()), -0.8f))));
        data(output, lerp(-0.1f, 1.05f, smoothstep(gone, 1f, lived())), 0f);
        return output;
    }

    /** Drops that fly, fall and are gone where they land. */
    protected final void drops(VFXSystemBuilder drops, float shortest, float longest, float wide) {
        lives(drops, shortest, longest);
        drops.start(SetAttributeBlock.Size.class).onTheWay(wide * 0.5f, wide * 1.6f);
        drops.update(GravityBlock.class);
        drops.update(DragBlock.class).input("drag", 0.7f);
        drops.update(CollideBlocksBlock.class).input("bounce", 0f).input("lifetimeLoss", 1f);
        var output = foamy(quad(drops, "water:drop", COVERS)).option(OutputContext.LIGHTING, OutputContext.LIGHT_FULL);
        faces(output, OrientBlock.VELOCITY);
        scaled(output, vec3(1f, sum(1f, times(length(get("velocity")), 0.32f)), 1f));
        waxes(output, "alpha", 0, 0.9f, 0.7f, 0.9f, 1, 0);
    }

    protected final void spray(VFXSystemBuilder mist, float smallest, float largest, float alpha) {
        mist.start(SetAttributeBlock.Size.class).onTheWay(smallest, largest);
        turned(mist, new Vector3f(), new Vector3f(0, 0, 360));
        mist.update(DragBlock.class).input("drag", 2.2f);
        mist.update(TurbulenceBlock.class).input("strength", 0.8f).input("frequency", 0.5f);
        var output = wet(quad(mist, ramp(soft(oneOf(picture("smoke_puff"), 2, 2), 0.8f), 0xFF9FE0E8, 0xFFFFFFFF), COVERS));
        waxes(output, "alpha", 0, 0, 0.08f, alpha, 0.45f, alpha * 0.5f, 1, 0);
        overLife(output, "size", 0.35f, 1).input("curve", slowing());
    }
}
