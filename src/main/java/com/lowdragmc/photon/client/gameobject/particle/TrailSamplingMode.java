package com.lowdragmc.photon.client.gameobject.particle;

/**
 * When a trail records a point of its emitter's path.
 * <ul>
 *     <li>{@link #Tick}: once a game tick (20 Hz), as trails always did.</li>
 *     <li>{@link #Frame}: every tick and every rendered frame, at the pose drawn. A tick that only
 *     sees the pose of the last frame records nothing.</li>
 *     <li>{@link #FixedRate}: at a fixed rate on the effect's clock, catching up on every point owed since the last one,
 *     between ticks too. A {@link TrailPoseSampler} supplies the real pose of each; without one it is interpolated.</li>
 * </ul>
 * The plain trail samples this way in the Window lifetime mode only.
 */
public enum TrailSamplingMode {
    Tick,
    Frame,
    FixedRate
}
