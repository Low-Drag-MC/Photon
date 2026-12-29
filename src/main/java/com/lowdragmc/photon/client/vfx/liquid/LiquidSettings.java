package com.lowdragmc.photon.client.vfx.liquid;

import com.lowdragmc.photon.client.vfx.box.BoxSettings;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;

/**
 * The options of a {@link LiquidBlock}.
 *
 * @param perCell  how many particles there are in a cell that is full
 * @param turns    how often a second it is moved on; the more often, the stiffer and faster it can be
 * @param friction how much what is in the way holds it back, for how hard it is pressed against that
 * @param cohesion how much it holds together where it is thin
 * @param mixing   how fast the colours of its particles run into each other, a second
 */
public record LiquidSettings(Material material, BoxSettings box, Outside outside, float perCell, float turns, float friction, float cohesion,
                             float mixing) {

    LiquidSettings with(float friction, float cohesion, float mixing) {
        return new LiquidSettings(material, box, outside, perCell, turns, friction, cohesion, mixing);
    }

    public enum Material {
        LIQUID,
        /** Slides over itself where it is steeper than some angle, and lies still otherwise. */
        SAND,
        /** Can be pressed together, and breaks. */
        SNOW,
        /** Goes back to the shape it was born in. */
        JELLY
    }

    /** What becomes of what gets out of the box. */
    public enum Outside {
        /** It does not get out. */
        STAYS,
        ENDS,
        /** It flies on as if there was nothing else, and is part of it again once back. */
        FLIES
    }
}
