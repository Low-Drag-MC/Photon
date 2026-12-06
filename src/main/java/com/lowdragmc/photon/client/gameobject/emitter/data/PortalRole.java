package com.lowdragmc.photon.client.gameobject.emitter.data;

/** What an emitter does in a stencil portal: mark where it opens, or draw only inside or outside it. */
public enum PortalRole {
    /** draws itself and marks where it is seen */
    MASK,
    /** marks where it is seen without drawing */
    HIDDEN_MASK,
    /** draws only where a mask of its group is seen, past anything the mask covers */
    INSIDE,
    /** draws only where no mask of its group is seen */
    OUTSIDE;

    public boolean isMask() {
        return this == MASK || this == HIDDEN_MASK;
    }
}
