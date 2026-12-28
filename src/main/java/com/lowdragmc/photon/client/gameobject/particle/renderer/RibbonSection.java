package com.lowdragmc.photon.client.gameobject.particle.renderer;

/**
 * What a ribbon looks like where it is cut across: planes through its middle, or a polygon around it.
 *
 * @param count planes, or sides of the polygon
 */
public record RibbonSection(boolean tube, int count) {
    /** The smallest turn after which it lies on itself again. */
    public double step() {
        return tube ? 2 * Math.PI / count : Math.PI / count;
    }
}
