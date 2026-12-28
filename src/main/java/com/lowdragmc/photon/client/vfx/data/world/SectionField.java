package com.lowdragmc.photon.client.vfx.data.world;

import net.minecraft.world.level.Level;

/**
 * Something the world has one of for every block, copied to the GPU 16x16x16 at a time: collision shapes, light, or
 * what a mod keeps. {@link SectionData} makes it readable for kernels.
 */
public interface SectionField {

    /** Uints per section. */
    int words();

    /** Changes at least whenever a section might be out of date. */
    long version(Level level);

    /** What a copy of a section depends on. As long as it stays {@link Object#equals equal} the copy is good. */
    Object stamp(Level level, int x, int y, int z);

    /** Writes a section, given by its section coordinates, into {@code target}, all of which is to be set. */
    void fill(Level level, int x, int y, int z, int[] target);
}
