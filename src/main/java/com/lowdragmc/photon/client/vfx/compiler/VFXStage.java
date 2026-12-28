package com.lowdragmc.photon.client.vfx.compiler;

/** When a context's blocks run. */
public enum VFXStage {
    /** Once per step, before anything is born. There is no particle to read. */
    SPAWN,
    /** Once in the life of a particle. */
    INITIALIZE,
    /** Every step, for every living particle. */
    UPDATE,
    /** Every frame and view, on a copy: what is written here is drawn and then forgotten. */
    OUTPUT
}
