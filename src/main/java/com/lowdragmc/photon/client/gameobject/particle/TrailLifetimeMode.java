package com.lowdragmc.photon.client.gameobject.particle;

/**
 * How a {@link TrailParticle} decides which part of its path is still visible.
 * <ul>
 *     <li>{@link #Window}: the trail shows the path recorded during the last {@code lifetime} ticks, with the
 *     lifetime read every tick, so a changing lifetime grows or shrinks the whole trail at once.</li>
 *     <li>{@link #PerVertex}: every vertex keeps the lifetime it was given when recorded and counts it down
 *     (the behaviour of files saved before the window existed).</li>
 * </ul>
 * Ribbon strips ignore it: they join live particles rather than a recorded path.
 */
public enum TrailLifetimeMode {
    Window,
    PerVertex
}
