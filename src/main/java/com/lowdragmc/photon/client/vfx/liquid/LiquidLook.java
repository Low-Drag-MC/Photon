package com.lowdragmc.photon.client.vfx.liquid;

import com.lowdragmc.photon.client.vfx.graph.context.LiquidOutputContext;
import org.joml.Vector3f;

/** The options of a {@link LiquidOutputContext}. */
public record LiquidLook(boolean grains, Surface surface, Clear clear, Foam foam, Grains grain) {

    /**
     * @param smoothing how much of single drops is evened out
     * @param flatness  how much drops at the surface lie down flat along it
     * @param half      drawn with half as many pixels each way, all but the last look at it
     */
    public record Surface(float smoothing, float flatness, boolean half) {
    }

    /**
     * What is seen through it and in it.
     *
     * @param tint       what is left of white light after a block of it
     * @param absorption how much faster than that
     * @param murk       how soon only the liquid itself is seen
     * @param mirrors    whether what is on the screen shows in it, and not the sky alone
     * @param shine      of the sun and of lamps in it
     */
    public record Clear(Vector3f tint, float absorption, float murk, float refraction, float mirroring, boolean mirrors, float shine, float roughness) {
    }

    /**
     * @param edge  how sharp its outline is
     * @param froth how much of single bubbles shows, without them it is as soft as painted
     */
    public record Foam(Vector3f tint, float edge, float froth) {
    }

    /** @param size of a grain, in blocks: a particle stands for many of them */
    public record Grains(float size, float relief, float sparkle) {
    }

    /** Whether the one can go over into the other while it is on the screen. */
    public boolean isLike(LiquidLook other) {
        return grains == other.grains;
    }

    /** Whether it has to know what is behind it. */
    public boolean seesThrough() {
        return !grains;
    }
}
