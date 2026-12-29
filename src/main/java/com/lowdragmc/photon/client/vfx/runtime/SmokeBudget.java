package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import java.util.List;

/**
 * Makes the cells of all smoke in the world larger while the graphics card needs longer for it than the player allows,
 * and smaller again once there is time for that. The time goes with about the third power of their number along an edge.
 */
public final class SmokeBudget {
    private static final double LEAST = 0.35;
    /** Below this share of the time allowed there is room for more. */
    private static final double CALM = 0.5;
    /** Every so many frames one is timed. */
    private static final int TIMED = 6;
    /** Frames until the times say what the last change has brought. */
    private static final int SETTLED = 120;

    private static double share = 1;
    private static int judgedAt;

    private SmokeBudget() {
    }

    /** Of the cells an effect asks for along each edge, the share it gets. */
    public static float detail() {
        return (float) (PhotonConfig.INSTANCE.gpuSmokeDetail.get() * share);
    }

    static boolean isTimed() {
        return VFXScheduler.frames() % TIMED == 0 && PhotonConfig.INSTANCE.gpuSmokeTime.get() > 0;
    }

    static void judge(GpuDevice device, List<VFXInstance> instances) {
        double allowed = PhotonConfig.INSTANCE.gpuSmokeTime.get();
        if (allowed <= 0) {
            share = 1;
        } else if (VFXScheduler.frames() - judgedAt >= SETTLED) {
            double needed = 0;
            for (var instance : instances) for (var system : instance.systems()) needed += system.smokeMillis();
            double wanted = needed > allowed ? Math.max(share * Math.max(Math.cbrt(allowed * 0.85 / needed), 0.6), LEAST)
                    : needed < allowed * CALM ? Math.min(share * Math.min(Math.cbrt(allowed * 0.75 / Math.max(needed, 1e-3)), 1.25), 1) : share;
            if (wanted != share) {
                share = wanted;
                judgedAt = VFXScheduler.frames();
            }
        }
        // one a frame: each takes a while to set up
        for (var instance : instances) for (var system : instance.systems()) if (system.resizeSmoke(device, detail())) return;
    }
}
