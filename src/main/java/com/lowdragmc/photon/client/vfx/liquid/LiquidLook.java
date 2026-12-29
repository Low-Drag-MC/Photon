package com.lowdragmc.photon.client.vfx.liquid;

import com.lowdragmc.photon.client.vfx.data.SharedInputs;
import com.lowdragmc.photon.client.vfx.graph.context.LiquidOutputContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import org.joml.Vector3f;

/** What is set on a {@link LiquidOutputContext}. */
public record LiquidLook(boolean grains, Surface surface, Clear clear, Foam foam, Grains grain) {

    /** What it is made from: the options, and the inputs effects can have a say in. */
    public record Source(boolean grains, float flatness, boolean half, boolean mirrors, SharedInputs inputs) {
        public LiquidLook of(VFXInstance instance) {
            return new LiquidLook(grains, new Surface(inputs.number(instance, LiquidOutputContext.SMOOTHING, 0, 4), flatness, half),
                    new Clear(inputs.color(instance, LiquidOutputContext.TINT), inputs.number(instance, LiquidOutputContext.ABSORPTION, 0, 100), inputs.number(instance, LiquidOutputContext.MURK, 0, 100),
                            inputs.number(instance, LiquidOutputContext.REFRACTION, 0, 4), inputs.number(instance, LiquidOutputContext.MIRRORING, 0, 4), mirrors,
                            inputs.number(instance, LiquidOutputContext.SHINE, 0, 100), inputs.number(instance, LiquidOutputContext.ROUGHNESS, 0.02f, 1)),
                    new Foam(inputs.color(instance, LiquidOutputContext.FOAM_TINT), inputs.number(instance, LiquidOutputContext.FOAM_EDGE, 0, 1), inputs.number(instance, LiquidOutputContext.FROTH, 0, 1)),
                    new Grains(inputs.number(instance, LiquidOutputContext.GRAIN_SIZE, 0.001f, 1), inputs.number(instance, LiquidOutputContext.RELIEF, 0, 2), inputs.number(instance, LiquidOutputContext.SPARKLE, 0, 10)));
        }

        /** Whether the one can go over into the other while it is on the screen. */
        public boolean isLike(Source other) {
            return grains == other.grains;
        }

        /** Whether it has to know what is behind it. */
        public boolean seesThrough() {
            return !grains;
        }
    }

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
}
