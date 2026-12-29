package com.lowdragmc.photon.client.gameobject.particle;

import com.lowdragmc.photon.client.gameobject.FXObject;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;

/**
 * Decides when a trail sampling faster than the tick records a point, and where its emitter was then. Times are the
 * trail's own simulation clock, in ticks. A call records only what is owed since the last one, so a frame drawn twice
 * (several passes, a mask pass, the instanced pre-scan) records nothing twice.
 */
public final class TrailSampleClock {
    /** The fastest rate sampled; the editor offers no more. */
    public static final float MAX_RATE = 1000;
    /** The most points one call records, more than a tick at the fastest rate and time scale owes. */
    public static final int MAX_CATCH_UP = 1024;
    /** As many ticks as one frame runs. */
    private static final int MAX_HELD_TICKS = 10;
    private static final double EPSILON = 1e-6;

    @FunctionalInterface
    public interface Sink {
        void sample(double time, Vector3f position, Quaternionf rotation);
    }

    @Nullable
    private TrailSamplingMode mode;
    private double cursor = Double.NaN;
    // the newest pose seen for real, which owed samples are interpolated from
    private double anchorTime = Double.NaN;
    private final Vector3f anchorPosition = new Vector3f();
    private final Quaternionf anchorRotation = new Quaternionf();
    private final Vector3f cursorPosition = new Vector3f();
    private final Quaternionf cursorRotation = new Quaternionf();
    private final Vector3f position = new Vector3f();
    private final Quaternionf rotation = new Quaternionf();
    // what carries the head, as the latest tick and frame saw it
    @Nullable
    private Matrix4f tickCarrier, frameCarrier;
    private boolean framed;
    private int heldTicks;
    private long heldFrame;
    private double heldTime;
    @Nullable
    private Vector3f heldPosition;

    public void reset() {
        cursor = Double.NaN;
        anchorTime = Double.NaN;
        heldTicks = 0;
        heldPosition = null;
    }

    /** Moves the poses it holds: the space they are in moved by {@code -(dx, dy, dz)}. */
    public void translate(float dx, float dy, float dz) {
        if (!Double.isNaN(anchorTime)) anchorPosition.add(dx, dy, dz);
        if (!Double.isNaN(cursor)) cursorPosition.add(dx, dy, dz);
        if (heldPosition != null) heldPosition.add(dx, dy, dz);
    }

    /** The time of the newest point recorded, NaN before the first. */
    public double cursor() {
        return cursor;
    }

    /** The time of the newest pose seen, NaN before the first. */
    public double anchorTime() {
        return anchorTime;
    }

    /** Whether {@link #catchUp} would record anything up to {@code now}, so a caller can skip asking for the pose. */
    public boolean owes(TrailSamplingMode mode, double now) {
        return mode != TrailSamplingMode.Tick && Double.isFinite(now)
                && (mode != this.mode || Double.isNaN(anchorTime) || now > anchorTime + EPSILON);
    }

    /** To call before a frame records; {@code carrier} as for {@link #holdsTick}. */
    public void beginFrame(@Nullable Matrix4f carrier) {
        if (tickCarrier == null) tickCarrier = carrier;
        frameCarrier = carrier;
        framed = true;
        heldTicks = 0;
        heldPosition = null;
    }

    /**
     * Whether a tick, asking once before it records, should leave that to the next frame: the pose it sees is the one the
     * last frame drew, and recorded for now it would bend the path. The next frame interpolates between two real poses.
     *
     * @param carrier        the transform that moves the head, null when it only moves by itself
     * @param placedByFrames {@link FXObject#isPlacedByFrames()}
     * @param frame          a count of all frames: with none since the last tick this is a hitch and the wait goes on,
     *                       else the trail is out of view and only ticks record it
     */
    public boolean holdsTick(@Nullable Matrix4f carrier, boolean placedByFrames, long frame, double now, Vector3f position) {
        boolean holds = carrier != null && (framed
                ? !carrier.equals(tickCarrier) && (placedByFrames || carrier.equals(frameCarrier))
                : heldTicks > 0 && heldTicks < MAX_HELD_TICKS && frame == heldFrame);
        tickCarrier = carrier;
        framed = false;
        heldTicks = holds ? heldTicks + 1 : 0;
        heldFrame = frame;
        heldTime = now;
        heldPosition = holds ? new Vector3f(position) : null;
        return holds;
    }

    /** The position of the latest tick while a frame is still to record it, else null; live. */
    @Nullable
    public Vector3f heldPosition() {
        return heldPosition;
    }

    /** The time of {@link #heldPosition()}. */
    public double heldTime() {
        return heldTime;
    }

    /** Stretches the times after {@code origin} by {@code ratio}: a tick turned out to span another time than its frames took. */
    public void retime(double origin, double ratio) {
        if (cursor > origin) cursor = origin + (cursor - origin) * ratio;
        if (anchorTime > origin) anchorTime = origin + (anchorTime - origin) * ratio;
    }

    /**
     * Records everything owed up to {@code now}, where the emitter is at {@code nowPosition} / {@code nowRotation}.
     * {@code tickTime} is the time the latest tick stands for (partial ticks 0) and {@code tickSpan} the time one tick
     * covers: together they turn a sample's time into the sampler's partial ticks.
     */
    public void catchUp(TrailSamplingMode mode, float rate, double now, double tickTime, float tickSpan,
                        Vector3f nowPosition, Quaternionfc nowRotation, @Nullable TrailPoseSampler sampler, Sink sink) {
        // the newest pose seen is never older than the newest sample: a frame drawn again changes nothing
        if (!owes(mode, now) || !nowPosition.isFinite()) return;
        if (mode != this.mode) {
            reset();
            this.mode = mode;
        }
        if (mode == TrailSamplingMode.Frame || Double.isNaN(cursor) || !(rate > 0f)) {
            rotation.set(nowRotation).normalize();
            sink.sample(now, nowPosition, rotation);
            cursor = now;
            cursorPosition.set(nowPosition);
            cursorRotation.set(rotation);
        } else {
            double step = 20.0 / Math.min(rate, MAX_RATE);
            double first = (Math.floor(cursor / step + EPSILON) + 1) * step;
            long count = first > now + EPSILON ? 0 : (long) Math.floor((now - first) / step + EPSILON) + 1;
            if (count > MAX_CATCH_UP) {
                first += (count - MAX_CATCH_UP) * step;
                count = MAX_CATCH_UP;
            }
            for (long i = 0; i < count; i++) {
                double time = Math.min(first + i * step, now);
                poseAt(time, now, tickTime, tickSpan, nowPosition, nowRotation, sampler);
                sink.sample(time, position, rotation);
                cursor = time;
                cursorPosition.set(position);
                cursorRotation.set(rotation);
            }
        }
        anchorTime = now;
        anchorPosition.set(nowPosition);
        anchorRotation.set(nowRotation).normalize();
    }

    private void poseAt(double time, double now, double tickTime, float tickSpan, Vector3f nowPosition,
                        Quaternionfc nowRotation, @Nullable TrailPoseSampler sampler) {
        if (sampler != null && tickSpan > 1e-6f
                && sampler.samplePose((float) ((time - tickTime) / tickSpan), position, rotation)
                && position.isFinite() && rotation.isFinite() && rotation.lengthSquared() > 1e-12f) {
            rotation.normalize();
            return;
        }
        if (time < anchorTime && cursor < anchorTime) {
            // a retimed tick stretched past the steps its frames took: between the newest sample and the newest pose
            float f = (float) ((time - cursor) / (anchorTime - cursor));
            position.set(cursorPosition).lerp(anchorPosition, f);
            cursorRotation.slerp(anchorRotation, f, rotation).normalize();
            return;
        }
        double span = now - anchorTime;
        float f = Double.isNaN(anchorTime) || !(span > EPSILON) ? 1f : (float) Math.clamp((time - anchorTime) / span, 0, 1);
        position.set(anchorPosition).lerp(nowPosition, f);
        anchorRotation.slerp(nowRotation, f, rotation).normalize();
    }
}
