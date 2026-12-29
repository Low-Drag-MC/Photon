package com.lowdragmc.photon.client.vfx.graph;

/** A node that goes by another particle system of the graph, which it knows by name. */
public interface SystemReference {
    /** The option with the name. */
    String SYSTEM = "system";

    String system();

    /** Whether it is about the smoke that system feeds; without a name it is that of its own system then, or else of any. */
    default boolean isToSmoke() {
        return false;
    }

    /** The same for the liquid that the particles of a system are. */
    default boolean isToLiquid() {
        return false;
    }
}
