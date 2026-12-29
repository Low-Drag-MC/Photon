package com.lowdragmc.photon.client.vfx.runtime;

import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

/** What one system costs the GPU in a frame. Its work overlaps with that of others: they are close, not exact. */
public final class VFXMeter {
    private static final double KEPT = 0.92;
    /** Frames after which what was measured says nothing about now. */
    private static final int RECENT = 60;

    private final double kept;
    private final Share simulation = new Share(), drawing = new Share();

    VFXMeter() {
        this(KEPT);
    }

    /** @param kept how much of the number is still that of the frames before, after each that is measured */
    VFXMeter(double kept) {
        this.kept = kept;
    }

    private final class Share {
        private int frame = -1;
        private double sum;
        private double smoothed = -1;

        private void add(int frame, double millis) {
            if (frame != this.frame) {
                if (this.frame >= 0) smoothed = smoothed < 0 ? sum : smoothed * kept + sum * (1 - kept);
                this.frame = frame;
                sum = 0;
            }
            sum += millis;
        }

        private double recent() {
            return frame >= 0 && VFXScheduler.frames() - frame <= RECENT ? Math.max(smoothed, 0) : 0;
        }
    }

    /** Milliseconds of its steps in a frame that has some; below zero as long as nothing is known. */
    public double simulation() {
        return simulation.smoothed;
    }

    /** Milliseconds to order, write out and draw what is seen of it. */
    public double drawing() {
        return drawing.smoothed;
    }

    /** Of all of it lately. */
    double recent() {
        return simulation.recent() + drawing.recent();
    }

    void steps(CommandList commands, Runnable work) {
        around(commands::timestamp, work, simulation, 1);
    }

    void outputs(CommandList commands, Runnable work, double share) {
        around(commands::timestamp, work, drawing, share);
    }

    /** It was left out of this frame. */
    void rested() {
        int frame = VFXScheduler.frames();
        simulation.add(frame, 0);
        drawing.add(frame, 0);
    }

    /** Around what is drawn right now. */
    public void draw(GpuDevice device, Runnable work) {
        around(device::timestamp, work, drawing, 1);
    }

    /** @param share how much of the work is that of the system */
    private static void around(Consumer<LongConsumer> clock, Runnable work, Share part, double share) {
        int frame = VFXScheduler.frames();
        var start = new long[1];
        clock.accept(moment -> start[0] = moment);
        try {
            work.run();
        } finally {
            clock.accept(moment -> part.add(frame, (moment - start[0]) / 1e6 * share));
        }
    }
}
