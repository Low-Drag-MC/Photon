package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.nodes.math.interpolation.LerpNode;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.DragBlock;
import com.lowdragmc.photon.client.vfx.graph.block.GravityBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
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
        drops.update(CollideBlocksBlock.class).input("bounce", 0.1f).input("lifetimeLoss", 0.7f);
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
