package com.lowdragmc.photon.client.gameobject.particle.aratrail;

import com.lowdragmc.photon.client.gameobject.particle.MemRandom;
import com.lowdragmc.lowdraglib2.math.Transform;
import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailRuntime;
import com.lowdragmc.photon.client.gameobject.emitter.data.CustomSpace;
import com.lowdragmc.photon.client.gameobject.emitter.data.ValueSpace;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailPoseSampler;
import com.lowdragmc.photon.client.gameobject.particle.TrailSampleClock;
import com.lowdragmc.photon.client.gameobject.particle.TrailSamplingMode;
import com.lowdragmc.photon.client.gameobject.particle.renderer.CameraMotion;
import it.unimi.dsi.fastutil.floats.Float2ObjectFunction;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.joml.*;

import javax.annotation.Nullable;
import java.lang.Math;
import java.util.function.Function;
import java.util.function.Supplier;


public class AraTrailParticle implements IParticle {
    public final static float EPSILON = 0.00001f;

    public final IParticleEmitter emitter;
    public final AraTrailConfig config;
    /** The owning emitter's per-instance runtime layer (timeline overrides + moved value behaviour). */
    public final AraTrailRuntime runtime;

    // runtime
    private float initialThickness = 1;
    private Vector4f initialColor = new Vector4f(1);
    private Vector3f initialVelocity = new Vector3f();
    @Getter
    private final RandomSource randomSource;
    private final ElasticArray<Point> points = new ElasticArray<>(Point.class);
    @Getter
    private final MemRandom memRandom = new MemRandom();
    @Getter
    protected boolean isRemoved;
    @Getter @Setter
    protected boolean dieWhenAllTailsRemoved = true;

    @Setter
    private Vector3f velocity = new Vector3f();
    private Vector3f prevPosition = new Vector3f();
    private final Vector3f lastStep = new Vector3f();
    @Getter @Setter
    private float accumTime = 0;

    // for trails setting
    @Getter @Setter @Nullable
    private Runnable onUpdate;
    @Getter @Nullable
    private Float2ObjectFunction<Vector3f> worldPositionSupplier;
    /** Overrides {@link #worldPositionSupplier}: the head position in FX space ({@link FXObject#fxPosition}). */
    @Getter @Nullable
    private Float2ObjectFunction<Vector3f> fxPositionSupplier;
    @Getter @Setter @Nullable
    private Float2ObjectFunction<Vector3f> worldForwardSupplier;
    @Getter @Setter @Nullable
    private Float2ObjectFunction<Vector3f> worldUpSupplier;
    @Getter @Setter @Nullable
    private Float2ObjectFunction<Vector3f> worldRightSupplier;
    @Getter @Setter @Nullable
    private Float2ObjectFunction<Vector4f> colorMultiplierSupplier;
    @Getter @Setter @Nullable
    private Supplier<Float> lifetimeSupplier;
    @Getter @Setter @Nullable
    private Float2ObjectFunction<Float> thicknessMultiplierSupplier;

    private Vector3f fxPosition = new Vector3f();
    private Vector3f worldForward = new Vector3f();
    private Vector3f worldUp = new Vector3f();
    private Vector3f worldRight = new Vector3f();
    @Getter
    private Vector4f colorMultiplier = new Vector4f(1, 1, 1, 1);
    @Getter
    private float thicknessMultiplier = 1;
    @Getter
    private float lifeTime = 1;

    // Frame / Fixed Rate sampling: the simulation time (ticks) stepped to, and where the current game tick ends
    private double clock, tickEnd;
    private boolean tickPending = true, pendingBirths, lateBirths, posedSpace;
    // the tick span the frames since the latest tick assumed; the next tick tells the real one
    private float frameSpan = Float.NaN;
    private final TrailSampleClock sampleClock = new TrailSampleClock();
    private final TrailSampleClock.Sink sampleSink = this::takeSample;
    private final Vector3f nowPosition = new Vector3f(), lastSampled = new Vector3f();
    private final Quaternionf nowRotation = new Quaternionf();
    private final Matrix3f basis = new Matrix3f();
    // a trail space that moves on its own, at the newest pose seen and now: samples between take it as it was then
    private final Matrix4f spaceThen = new Matrix4f(), spaceNow = new Matrix4f(), spaceBetween = new Matrix4f();
    private double spaceThenTime = Double.NaN, spaceNowTime;
    /** Where the emitter was between ticks, in FX space; null for a particle's trail, whose path between ticks is a straight line. */
    @Nullable
    private TrailPoseSampler poseSampler;

    public AraTrailParticle(IParticleEmitter emitter, AraTrailConfig config) {
        this.emitter = emitter;
        this.config = config;
        this.runtime = emitter instanceof AraTrailEmitter e ? e.runtime() : new AraTrailRuntime(config);
        this.randomSource = RandomSource.create(emitter.getRandomSource().nextLong());
        setup();
    }

    public void setRemoved(boolean removed) {
        if (removed) recordHeld();
        isRemoved = removed;
    }

    @Override
    public PhotonFXRenderPass getRenderType() {
        return config.particleRenderType;
    }

    @Override
    public boolean isAlive() {
        if (isRemoved) {
            return dieWhenAllTailsRemoved && points.size() > 1;
        }
        return true;
    }

    @Override
    public float getT() {
        return emitter.getT();
    }

    @Override
    public float getT(float partialTicks) {
        return emitter.getT(partialTicks);
    }

    @Override
    public float getMemRandom(Object object) {
        return getMemRandom(object, RandomSource::nextFloat);
    }

    @Override
    public float getMemRandom(Object object, Function<RandomSource, Float> randomFunc) {
        float value = memRandom.get(object);
        if (!Float.isNaN(value)) return value;
        return memRandom.computeIfAbsent(object, o -> randomFunc.apply(randomSource));
    }

    public Vector3f getVelocity() {
        return new Vector3f(velocity);
    }

    public Vector3f getPrevPosition() {
        return emitter.fxToWorldFloat(new Vector3f(prevPosition));
    }

    public void setPrevPosition(Vector3f prevPosition) {
        var self = emitter;
        this.prevPosition = self.isFxOriginZero() ? prevPosition
                : self.worldToFx(prevPosition.x, prevPosition.y, prevPosition.z, new Vector3f());
    }

    /**
     * The points in the space {@link #getWorldToTrail} maps to; far from the world origin a World-space trail answers
     * with a copy.
     * @deprecated Photon no longer calls this; use {@link #getFxPoints}.
     */
    @Deprecated
    public ElasticArray<Point> getPoints() {
        var self = emitter;
        if (self.isFxOriginZero() || !pointsInFxSpace()) return points;
        float x = (float) self.fxOriginX(), y = (float) self.fxOriginY(), z = (float) self.fxOriginZ();
        var copy = new ElasticArray<>(Point.class);
        for (int i = 0; i < points.size(); i++) {
            var point = points.get(i);
            var moved = new Point(new Vector3f(point.position).add(x, y, z), new Vector3f(point.velocity),
                    new Vector3f(point.tangent), new Vector3f(point.normal), new Vector4f(point.color),
                    point.thickness, point.texcoord, point.life);
            moved.discontinuous = point.discontinuous;
            moved.bornAfter = point.bornAfter;
            copy.add(moved);
        }
        return copy;
    }

    /** The points in the space {@link #getFxToTrail} maps to, live. */
    public ElasticArray<Point> getFxPoints() {
        return points;
    }

    @Override
    public void shiftFxSpace(float dx, float dy, float dz) {
        boolean fxPoints = pointsInFxSpace();
        if (fxPoints) {
            for (int i = 0; i < points.size(); i++) {
                var point = points.get(i);
                point.position = new Vector3f(point.position).add(dx, dy, dz);
            }
        }
        prevPosition = new Vector3f(prevPosition).add(dx, dy, dz);
        fxPosition = new Vector3f(fxPosition).add(dx, dy, dz);
        // what the frame sampling holds, once it has sampled
        if (!Double.isNaN(sampleClock.cursor())) lastSampled.add(dx, dy, dz);
        sampleClock.translate(dx, dy, dz);
        if (!posedSpace && !Double.isNaN(sampleClock.anchorTime())) {
            // FX space -> the space the points are in, which moves with FX space when that is where they are
            for (var space : new Matrix4f[]{spaceThen, spaceNow}) {
                space.translate(-dx, -dy, -dz);
                if (fxPoints) space.translateLocal(dx, dy, dz);
            }
        }
    }

    private boolean pointsInFxSpace() {
        return trailSpace() == null;
    }

    /** The transform whose space the points are in, null for World. */
    @Nullable
    private Transform trailSpace() {
        if (config.space == null) return null;
        return switch (config.space) {
            case World -> null;
            case Local -> getTransform();
            case Custom -> config.customSpace.getTransform(emitter.getScene());
        };
    }

    private float getFixedDeltaTime() {
//        return timescale == Timescale.Unscaled ? Time.getFixedUnscaledDeltaTime() : Time.getFixedDeltaTime();
        return 0.05f; // 1 / 20f;
    }

    /**
     * From world space to the space of {@link #getPoints}.
     * @deprecated Photon no longer calls this, so overriding it moves nothing; use {@link #getFxToTrail}.
     */
    @Deprecated
    public Matrix4f getWorldToTrail() {
        var fxToTrail = getFxToTrail();
        var self = emitter;
        if (self.isFxOriginZero() || pointsInFxSpace()) return fxToTrail;
        return new Matrix4f(fxToTrail).translate((float) -self.fxOriginX(), (float) -self.fxOriginY(), (float) -self.fxOriginZ());
    }

    /**
     * The space the points are in, from FX space ({@link FXObject#fxPosition}): what {@link #getWorldToTrail} is near the
     * world origin. Read-only.
     */
    public Matrix4f getFxToTrail() {
        if (config.space == null) return new Matrix4f(); // null = World (identity); guards a bad/legacy config
        return switch (config.space) {
            case World -> new Matrix4f(); // identity matrix
            case Local -> FXObject.fxWorldToLocal(getTransform());
            case Custom -> {
                var transform = config.customSpace.getTransform(emitter.getScene());
                yield transform != null ? FXObject.fxWorldToLocal(transform, emitter) : new Matrix4f();
            }
        };
    }

    /**
     * Where the emitter was between ticks, in world space; null for a particle's trail.
     * @deprecated Use {@link #setFxPoseSampler}: world positions in floats are coarse far from the world origin.
     */
    @Deprecated
    public void setPoseSampler(@Nullable TrailPoseSampler sampler) {
        this.poseSampler = sampler == null ? null : (partialTicks, position, rotation) -> {
            if (!sampler.samplePose(partialTicks, position, rotation)) return false;
            emitter.worldToFx(position.x, position.y, position.z, position);
            return true;
        };
    }

    /** {@link #setPoseSampler} for a sampler answering in FX space ({@link FXObject#fxPosition}). */
    public void setFxPoseSampler(@Nullable TrailPoseSampler sampler) {
        this.poseSampler = sampler;
    }

    public void setWorldPositionSupplier(@Nullable Float2ObjectFunction<Vector3f> supplier) {
        this.worldPositionSupplier = supplier;
        this.fxPositionSupplier = null;
    }

    /** {@link #setWorldPositionSupplier} for a supplier answering in FX space. */
    public void setFxPositionSupplier(@Nullable Float2ObjectFunction<Vector3f> supplier) {
        this.fxPositionSupplier = supplier;
    }

    public Transform getTransform() {
        return emitter.transform();
    }

    /** Refresh the head pose / multipliers from the emitter or the TrailsSetting suppliers.
     *  Called by the tick sim (partialTicks 1, or 0 sampling by Frame / Fixed Rate) and by the renderer before each mesh build. */
    public void updateDynamicData(float partialTicks) {
        var transform = getTransform();
        if (fxPositionSupplier != null) {
            this.fxPosition = fxPositionSupplier.get(partialTicks);
        } else if (worldPositionSupplier != null) {
            var world = worldPositionSupplier.get(partialTicks);
            this.fxPosition = emitter.worldToFx(world.x, world.y, world.z, new Vector3f());
        } else {
            this.fxPosition = emitter.fxPosition();
        }
        this.worldForward = worldForwardSupplier == null ? transform.forward() : worldForwardSupplier.get(partialTicks);
        this.worldUp = worldUpSupplier == null ? transform.up() : worldUpSupplier.get(partialTicks);
        this.worldRight = worldRightSupplier == null ? transform.right() : worldRightSupplier.get(partialTicks);
        this.colorMultiplier = colorMultiplierSupplier == null ? new Vector4f(1) : colorMultiplierSupplier.get(partialTicks);
        this.thicknessMultiplier = thicknessMultiplierSupplier == null ? 1 : thicknessMultiplierSupplier.get(partialTicks);
        this.lifeTime = lifetimeSupplier == null ? runtime.time.get() : lifetimeSupplier.get();
    }
    
    public Vector3f getWorldPosition() {
        return emitter.fxToWorldFloat(new Vector3f(fxPosition));
    }

    /** The head position in FX space ({@link FXObject#fxPosition}). */
    public Vector3f getFxPosition() {
        return new Vector3f(fxPosition);
    }
    
    public Vector3f getWorldForward() {
        return new Vector3f(worldForward);
    }
    
    public Vector3f getWorldUp() {
        return new Vector3f(worldUp);
    }
    
    public Vector3f getWorldRight() {
        return new Vector3f(worldRight);
    }

    private void setup() {
        // initialize previous position, for correct velocity estimation in the first frame:
        warmup();
        prevPosition = getFxPosition();
        velocity = new Vector3f();
        initialVelocity = config.initialVelocity;
        initialThickness = runtime.initialThickness.get();
        initialColor = new Vector4f(
                ColorUtils.red(config.initialColor),
                ColorUtils.green(config.initialColor),
                ColorUtils.blue(config.initialColor),
                ColorUtils.alpha(config.initialColor)
        );
    }

    /**
     * Removes all points in the trail, effectively removing any rendered trail segments.
     */
    public void clear() {
        points.clear();
        resetSampling();
        pendingBirths = lateBirths = false;
    }

    private void updateVelocity(float deltaTime) {
        Vector3f deltaPosition = getFxPosition().sub(prevPosition);
        // a sped-up tick's later substeps may not move it: they keep the way it went
        if (deltaPosition.lengthSquared() > 0) lastStep.set(deltaPosition);
        if (deltaTime > 0) {
            Vector3f currentVelocity = deltaPosition.div(deltaTime);
            velocity = velocity.lerp(currentVelocity, runtime.physics.velocitySmoothing.get());
        }

        prevPosition = getFxPosition();
    }

    /**
     * Advances the whole trail simulation once per tick, aligned to MC's 20 TPS like every other particle; {@code dt} is
     * in ticks and already carries the speed-track {@code timeScale}. Tick sampling reads the emitter's current-tick pose
     * ({@code partialTicks} 1) and mirrors {@link #warmup()}'s step order, so {@code simulateTo} reproduces it exactly.
     * Frame / Fixed Rate sampling also records from the frames ({@link #sampleFrame}): seeked without them, the trail
     * interpolates between the tick poses unless a pose sampler answers.
     */
    @Override
    public void updateTick(float dt) {
        if (dt <= 0) return;
        if (onUpdate != null) onUpdate.run();
        float timeStep = dt / 20f;      // 1/20 s per tick, already timeScale-scaled via dt
        // a trail born part way through a sped-up tick learns where game ticks begin from the next syncOrigin
        boolean tickBegins = tickPending || !(clock < tickEnd - 1e-4);
        tickPending = false;
        if (samplingMode() == TrailSamplingMode.Tick) {
            resetSampling(); // switched to sampling faster later, it starts from the pose then
            updateDynamicData(1);           // current-tick emitter pose (no head lag)
            if (!isRemoved) {
                updateVelocity(timeStep);
                if (runtime.physics.isEnable()) physicsStep(timeStep);
                emissionStep(timeStep);
                snapLastPointToTransform();
            } else if (runtime.physics.isEnable()) {
                physicsStep(timeStep);
            }
        } else {
            // the pose now is the one a frame at partial ticks 0 draws: where the whole game tick ends. A sped-up tick
            // runs in substeps, so it is sampled once, up to there, by the first of them.
            updateDynamicData(0);
            if (tickBegins) {
                tickEnd = clock + Math.max(dt, tickSpan());
                retimeFrameSamples((float) (tickEnd - clock));
            }
            if (!isRemoved) {
                prevPosition = getFxPosition(); // the velocity comes from the samples
                if (!config.emit) {
                    recordHeld();
                    resetSampling(); // emission picks up again where the emitter is then, not with a line from here
                } else if (tickBegins) {
                    sampleUntil(tickEnd, tickEnd, (float) (tickEnd - clock), true);
                }
                if (runtime.physics.isEnable()) physicsStep(timeStep);
                if (!config.emit && !points.isEmpty()) points.getLast().discontinuous = true;
            } else if (runtime.physics.isEnable()) {
                physicsStep(timeStep);
            }
        }
        updatePointsLifecycle(timeStep);
        clock += dt;
        if (pendingBirths) ageBirths(dt);
    }

    public TrailSamplingMode samplingMode() {
        return config.samplingMode == null ? TrailSamplingMode.Tick : config.samplingMode;
    }

    /**
     * Records the points Frame / Fixed Rate sampling owes up to this frame, at the pose {@link #updateDynamicData} read for
     * it. The renderers call it before they read the points; calling it again for the same frame records nothing.
     */
    public void sampleFrame(float partialTicks) {
        if (isRemoved || samplingMode() == TrailSamplingMode.Tick) return;
        if (!config.emit) recordHeld();
        sampleClock.beginFrame(headCarrier());
        if (!config.emit) return;
        float span = tickSpan();
        if (!(span > 0f)) return;
        frameSpan = span;
        sampleUntil(clock + Mth.clamp(partialTicks, 0f, 1f) * span, clock, span, false);
    }

    @Override
    public void syncOrigin() {
        tickPending = true;
    }

    /** How far one game tick steps this trail: the time scale, as far as {@link FXObject#tick()}'s substeps go. */
    public float tickSpan() {
        return Math.min(emitter.simulationTimeScale(), FXObject.MAX_SUBSTEPS);
    }

    private void resetSampling() {
        sampleClock.reset();
        frameSpan = Float.NaN;
    }

    // the time scale changed between ticks: stretch what the frames sampled onto the span the tick really took
    private void retimeFrameSamples(float span) {
        float taken = frameSpan;
        frameSpan = Float.NaN;
        if (!(taken > 0f) || Math.abs(span - taken) < 1e-6f) return;
        float ratio = span / taken;
        for (Point point : points) {
            if (point.bornAfter > 0f) {
                float bornAfter = point.bornAfter * ratio;
                point.life += (bornAfter - point.bornAfter) / 20f;
                point.bornAfter = bornAfter;
            }
        }
        sampleClock.retime(clock, ratio);
    }

    // the sampler's pose wins over the transform: an executor following a body by frame has not moved it yet at the tick
    private void sampleUntil(double now, double tickTime, float tickSpan, boolean tick) {
        var mode = samplingMode();
        if (!sampleClock.owes(mode, now)) return;
        boolean answered = poseSampler != null && tickSpan > 1e-6f
                && poseSampler.samplePose((float) ((now - tickTime) / tickSpan), nowPosition, nowRotation)
                && nowPosition.isFinite() && nowRotation.isFinite() && nowRotation.lengthSquared() > 1e-12f;
        if (!answered) {
            nowPosition.set(fxPosition);
            // right, up and back are the rotation's columns, as Transform.right/up/forward read them
            basis.set(worldRight.x, worldRight.y, worldRight.z, worldUp.x, worldUp.y, worldUp.z,
                    -worldForward.x, -worldForward.y, -worldForward.z).getNormalizedRotation(nowRotation);
            if (!nowRotation.isFinite()) nowRotation.identity();
        }
        nowRotation.normalize();
        if (tick && sampleClock.holdsTick(answered ? null : headCarrier(), emitter.self().isPlacedByFrames(), CameraMotion.frame(),
                now, nowPosition)) {
            return;
        }
        recordUntil(now, tickTime, tickSpan);
    }

    // up to the pose in nowPosition and nowRotation
    private void recordUntil(double now, double tickTime, float tickSpan) {
        posedSpace = config.space == AraTrailConfig.TrailSpace.Local && worldPositionSupplier == null && fxPositionSupplier == null;
        if (!posedSpace) {
            spaceNow.set(getFxToTrail());
            spaceThenTime = sampleClock.anchorTime();
            spaceNowTime = now;
        }
        sampleClock.catchUp(samplingMode(), config.sampleRate, now, tickTime, tickSpan, nowPosition, nowRotation, poseSampler, sampleSink);
        if (!posedSpace && sampleClock.anchorTime() == now) spaceThen.set(spaceNow);
        if (lateBirths) flyLateBirths();
    }

    /** The latest tick waits for a frame that won't record it: the trail would end short of where it was drawn. */
    private void recordHeld() {
        var held = sampleClock.heldPosition();
        if (held == null) return;
        nowPosition.set(held); // nowRotation is still that tick's
        recordUntil(sampleClock.heldTime(), sampleClock.heldTime(), tickSpan());
    }

    /** What moves the head through the trail's space besides the particle itself; null for nothing, or in a seek. */
    @Nullable
    private Matrix4f headCarrier() {
        if (PhotonParticleManager.isFastSimulation()) return null;
        var head = emitter instanceof ParticleEmitter particles ? particles.resolveSimSpaceTransform() : getTransform();
        var trail = trailSpace();
        // in the head's own space only inertia still tells how that space moves
        if (head == trail && (head == null || runtime.physics.inertia.get() == 0)) return null;
        return FXObject.fxLocalToWorld(head != null ? head : trail, emitter);
    }

    // Unity Ara's Min Distance rule: from the newest point left behind, not the head, so a fast rate still spaces its points
    private void takeSample(double time, Vector3f fxPos, Quaternionf rotation) {
        var fxToTrail = posedSpace ? posedSpaceAt(fxPos, rotation) : spaceAt(time);
        var position = fxToTrail.transformPosition(fxPos, new Vector3f());
        var normal = fxToTrail.transformDirection(rotation.transform(new Vector3f(0, 0, -1)));
        var tangent = fxToTrail.transformDirection(rotation.transform(new Vector3f(1, 0, 0)));
        int count = points.size();
        Point head = count == 0 ? null : points.getLast();
        boolean emit;
        if (head == null) {
            emit = true;
        } else if (position.distanceSquared(head.position) < EPSILON) {
            emit = head.discontinuous;
        } else if (head.discontinuous || count < 2 || points.get(count - 2).discontinuous) {
            emit = true;
        } else {
            emit = position.distance(points.get(count - 2).position) >= runtime.minDistance.get();
        }
        // the emitter's velocity between samples, smoothed as the tick smooths it once a tick
        double since = time - sampleClock.cursor();
        if (since > 1e-6) {
            float kept = (float) Math.pow(1 - Mth.clamp(runtime.physics.velocitySmoothing.get(), 0f, 1f), since);
            velocity.lerp(lastSampled.sub(fxPos).mul((float) (-20 / since)), 1 - kept);
        }
        lastSampled.set(fxPos);
        float bornAfter = (float) (time - clock);
        if (emit) {
            float texcoord = head == null ? 0 : head.texcoord + position.distance(head.position);
            head = new Point(position, pointVelocity(), tangent, normal, initialColor, initialThickness, texcoord, lifeTime + bornAfter / 20f);
            points.add(head);
        } else {
            head.position = position;
            head.normal = normal;
            head.tangent = tangent;
            head.velocity = pointVelocity();
            if (count > 1) head.texcoord = points.get(count - 2).texcoord + position.distance(points.get(count - 2).position);
        }
        head.bornAfter = bornAfter;
        pendingBirths |= bornAfter > 0f;
        lateBirths |= bornAfter < 0f;
    }

    private Vector3f pointVelocity() {
        return new Vector3f(velocity).mul(runtime.physics.inertia.get()).add(initialVelocity);
    }

    // points recorded after the tick they belong to: the flight they missed
    private void flyLateBirths() {
        lateBirths = false;
        boolean physics = runtime.physics.isEnable();
        var gravity = physics ? getTrailGravity() : null;
        float damping = runtime.physics.damping.get();
        var collision = physics ? collision() : null;
        for (Point point : points) {
            if (point.bornAfter >= 0f) continue;
            if (physics) {
                for (float owed = -point.bornAfter; owed > 1e-6f; owed -= 1f) {
                    integrate(point.position, point.velocity, gravity, damping, Math.min(owed, 1f) / 20f, collision);
                }
            }
            point.bornAfter = 0f;
        }
    }

    // a Local trail is its emitter's own space, which moved with the pose
    private Matrix4f posedSpaceAt(Vector3f fxPos, Quaternionf rotation) {
        return new Matrix4f().translationRotateScale(fxPos, rotation, getTransform().scale()).invert();
    }

    private Matrix4f spaceAt(double time) {
        double span = spaceNowTime - spaceThenTime;
        if (!(span > 1e-6)) return spaceNow;
        return spaceThen.lerp(spaceNow, (float) Mth.clamp((time - spaceThenTime) / span, 0, 1), spaceBetween);
    }

    private void ageBirths(float dt) {
        boolean pending = false;
        for (Point point : points) {
            if (point.bornAfter > 0f) {
                point.bornAfter = Math.max(0f, point.bornAfter - dt);
                pending |= point.bornAfter > 0f;
            }
        }
        pendingBirths = pending;
    }

    private void emissionStep(float time) {
        // Acumulate the amount of time passed:
        accumTime += time;

        // If enough time has passed since the last emission (>= timeInterval), consider emitting new points.
        if (accumTime >= runtime.timeInterval.get()) {
            if (config.emit) {
                var position = getFxToTrail().transformPosition(getFxPosition());

                // If there's less than 2 points, or if the last 2 points are too far apart, spawn a new one:
                if (points.isEmpty() || (
                        position.distance(points.getLast().position) >= runtime.minDistance.get()
                )) {
                    emitFxPoint(position, false);
                    accumTime = 0;
                }
            }
        }
    }

    private void warmup() {
        if (!runtime.physics.isEnable()) return;
        float simulatedTime = runtime.physics.warmup.get();
        var fixedDeltaTime = getFixedDeltaTime();
        updateDynamicData(0);
        while (simulatedTime > fixedDeltaTime) {
            physicsStep(fixedDeltaTime);
            emissionStep(fixedDeltaTime);
            snapLastPointToTransform();
            updatePointsLifecycle(fixedDeltaTime);
            simulatedTime -= fixedDeltaTime;
        }
    }

    private void physicsStep(float timestep) {
        var gravity = getTrailGravity();
        float damping = runtime.physics.damping.get();
        var collision = collision();
        for (Point point : points) {
            if (point.bornAfter > 0f) {
                // recorded part way through this step: it only lives the rest
                float lived = timestep - point.bornAfter / 20f;
                if (lived > 0f) integrate(point.position, point.velocity, gravity, damping, lived, collision);
            } else {
                integrate(point.position, point.velocity, gravity, damping, timestep, collision);
            }
        }
    }

    /** Render-only: advances positions {@code ticks} into the coming tick, sub-stepped like {@code FXObject.tick}; the caller restores them. */
    public void extrapolatePhysics(float ticks) {
        var gravity = getTrailGravity();
        float damping = runtime.physics.damping.get();
        var collision = collision();
        var velocity = new Vector3f();
        for (Point point : points) {
            velocity.set(point.velocity);
            for (float owed = ticks - point.bornAfter; owed > 1e-6f; owed -= 1f) {
                integrate(point.position, velocity, gravity, damping, Math.min(owed, 1f) / 20f, collision);
            }
        }
    }

    /** Ground collision for this step, or null while it is off (or the emitter has no scene yet). */
    @Nullable
    private TrailPointCollision collision() {
        if (!runtime.physics.collides()) return null;
        var scene = emitter.self().blockScene();
        if (scene == null) return null;
        var fxToTrail = getFxToTrail();
        // a zero-scale trail space has no way back to world space
        if (!(Math.abs(fxToTrail.determinant()) > 1e-12)) return null;
        return new TrailPointCollision(scene, fxToTrail, emitter.fxOriginX(), emitter.fxOriginY(), emitter.fxOriginZ(),
                runtime.physics.config());
    }

    private static void integrate(Vector3f position, Vector3f velocity, Vector3f gravity, float damping, float timestep,
                                  @Nullable TrailPointCollision collision) {
        velocity.fma(timestep, gravity).mul((float) Math.pow(1 - Mth.clamp(damping, 0, 1), timestep));
        if (collision != null) {
            collision.move(position, velocity, timestep);
        } else {
            position.fma(timestep, velocity);
        }
    }

    private Vector3f getTrailGravity() {
        var gravity = new Vector3f(runtime.physics.gravity.get());
        var space = runtime.physics.gravitySpace.get();
        if (space == ValueSpace.Local) {
            getTransform().localToWorldMatrix().transformDirection(gravity);
        } else if (space == ValueSpace.Custom) {
            CustomSpace.dirToWorld(config.physicsSetting.gravityCustomSpace, emitter.getScene(), gravity);
        }
        return getFxToTrail().transformDirection(gravity);
    }


    /** @deprecated Photon no longer calls this; use {@link #emitFxPoint}. */
    @Deprecated
    public void emitPoint(Vector3f position) {
        emitPoint(position, false);
    }

    /**
     * Spawns a new point in the trail, at a position in the space of {@link #getPoints}.
     * @deprecated Photon no longer calls this, so overriding it adds nothing; use {@link #emitFxPoint}.
     */
    @Deprecated
    public void emitPoint(Vector3f position, boolean skipLast) {
        var self = emitter;
        if (!self.isFxOriginZero() && pointsInFxSpace()) {
            position = new Vector3f(position).sub((float) self.fxOriginX(), (float) self.fxOriginY(), (float) self.fxOriginZ());
        }
        emitFxPoint(position, skipLast);
    }

    /** Spawns a new point in the trail, at a position in the space of {@link #getFxPoints}. */
    public void emitFxPoint(Vector3f position, boolean skipLast) {
        // Adjust the current end of the trail, if any:
//        if (adjustEnd && points.size() > 1) {
//            Point lastPoint = points[points.Count - 1];
//            lastPoint.position = (position + points[points.Count - 2].position) * 0.5f;
//            points[points.Count - 1] = lastPoint;
//        }

        float texcoord = 0;

        // if there's a previous point in the trail, use its texcoord to calculate ours.
        if (!points.isEmpty())
            texcoord = points.getLast().texcoord + position.distance(points.getLast().position);

        var fxToTrail = getFxToTrail();
        var nrm = fxToTrail.transformDirection(getWorldForward());
        var tgt = fxToTrail.transformDirection(getWorldRight());

        var point = new Point(position, pointVelocity(), tgt, nrm, initialColor, initialThickness, texcoord, lifeTime);
        if (skipLast && points.size() > 1) {
            points.add(points.size() - 1, point);
        } else {
            points.add(point);
        }
    }

    /** Keeps the newest point on the emitter while emitting; otherwise it ends the span. */
    private void snapLastPointToTransform() {
        if (points.isEmpty()) return;
        Point lastPoint = points.getLast();
        if (!config.emit) lastPoint.discontinuous = true;
        if (!lastPoint.discontinuous) snapHeadFx(getFxToTrail());
    }

    /**
     * Draws the head at the frame's pose. It gets a point of its own there when the newest point stays where it is:
     * Frame / Fixed Rate sampling past the newest sample, or Tick sampling when the coming tick emits at the emitter and
     * the frame isn't drawn behind this tick's pose (moving the newest point up to the emitter instead would drop it back
     * at that tick). That point is returned for the caller to take off {@link #getFxPoints} again (far from the world
     * origin {@link #getPoints} is a copy); otherwise the newest point is posed there ({@link #snapHead}) and null is
     * returned.
     *
     * @deprecated Photon no longer calls this; use {@link #placeFrameHeadFx}.
     */
    @Deprecated
    @Nullable
    public Point placeFrameHead(Matrix4f worldToTrail, float partialTicks) {
        return placeFrameHeadFx(worldToFxSpace(worldToTrail), partialTicks);
    }

    /** {@link #placeFrameHead} taking {@link #getFxToTrail}. */
    @Nullable
    public Point placeFrameHeadFx(Matrix4f fxToTrail, float partialTicks) {
        Point newest = points.getLast();
        var position = fxToTrail.transformPosition(getFxPosition());
        boolean ownPoint;
        float life = lifeTime;
        if (samplingMode() != TrailSamplingMode.Tick) {
            double frameTime = clock + Mth.clamp(partialTicks, 0f, 1f) * tickSpan();
            ownPoint = sampleClock.cursor() < frameTime - 1e-6;
        } else {
            // emissionStep's test on the coming tick's pose, the way the two are drawing apart since this tick. A frame
            // drawn behind the tick's pose, against the way the emitter last moved (a particle's lerp from the last one),
            // keeps the newest point on the head
            boolean behind = getFxPosition().sub(prevPosition).dot(lastStep) < 0f;
            ownPoint = !behind && accumTime + tickSpan() / 20f >= runtime.timeInterval.get()
                    && position.distance(newest.position) >= runtime.minDistance.get() * Mth.clamp(partialTicks, 0f, 1f);
            // as old as the point that tick emits there is once the tick has aged it, so the head doesn't age at the tick
            life = lifeTime - tickSpan() / 20f;
        }
        if (ownPoint && position.distanceSquared(newest.position) >= EPSILON) {
            var head = new Point(position, new Vector3f(), fxToTrail.transformDirection(getWorldRight()),
                    fxToTrail.transformDirection(getWorldForward()), initialColor, initialThickness,
                    newest.texcoord + position.distance(newest.position), life);
            points.add(head);
            return head;
        }
        snapHeadFx(fxToTrail);
        return null;
    }

    /**
     * Poses the newest point like the emitter: position, orientation, and its texcoord run on from the previous point.
     * @deprecated Photon no longer calls this; use {@link #snapHeadFx}.
     */
    @Deprecated
    public void snapHead(Matrix4f worldToTrail) {
        snapHeadFx(worldToFxSpace(worldToTrail));
    }

    // world -> the space of getPoints, as FX space -> the space the points are kept in
    private Matrix4f worldToFxSpace(Matrix4f worldToTrail) {
        var self = emitter;
        if (self.isFxOriginZero()) return worldToTrail;
        float x = (float) self.fxOriginX(), y = (float) self.fxOriginY(), z = (float) self.fxOriginZ();
        var fxToTrail = new Matrix4f(worldToTrail).translate(x, y, z);
        return pointsInFxSpace() ? fxToTrail.translateLocal(-x, -y, -z) : fxToTrail;
    }

    /** {@link #snapHead} taking {@link #getFxToTrail}. */
    public void snapHeadFx(Matrix4f fxToTrail) {
        Point head = points.getLast();
        head.position = fxToTrail.transformPosition(getFxPosition());
        head.normal = fxToTrail.transformDirection(getWorldForward());
        head.tangent = fxToTrail.transformDirection(getWorldRight());
        if (points.size() > 1) {
            Point previous = points.get(points.size() - 2);
            head.texcoord = previous.texcoord + head.position.distance(previous.position);
        }
    }

    /**
     * Updated trail lifetime and removes dead points.
     */
    private void updatePointsLifecycle(float deltaTime) {
        for (int i = points.size() - 1; i >= 0; --i)
        {

            var point = points.get(i);
            point.life -= deltaTime;

            if (point.life <= 0)
            {

                // Unsmoothed trails: wait until the next (newer) point is also dead, so the render can cut this
                // segment where life crosses 0 until it has shrunk away. Removing at life<=0 would pop a whole
                // segment when the emission interval > 1 tick.
                if (config.smoothness <= 1)
                {
                    if (points.get(Math.min(i + 1, points.size() - 1)).life <= 0)
                        points.removeAt(i);
                }
                // Smoothed trails however, should wait until the next 2 points are dead too. This ensures spline continuity.
                else
                {
                    if (points.get(Math.min(i + 1, points.size() - 1)).life <= 0 &&
                            points.get(Math.min(i + 2, points.size() - 1)).life <= 0)
                        points.removeAt(i);
                }

            }
        }
    }

    /**
     * Spatial frame, consisting of a point an three axis. This is used to implement the parallel transport method
     * along the curve defined by the trail points. Using this instead of a Frenet-esque method avoids flipped frames
     * at points where the curvature changes.
     */
    public static class CurveFrame {
        public Vector3f position;
        public Vector3f normal;
        public Vector3f bitangent;
        public Vector3f tangent;

        public CurveFrame(Vector3f position, Vector3f normal, Vector3f bitangent, Vector3f tangent) {
            this.position = position;
            this.normal = normal;
            this.bitangent = bitangent;
            this.tangent = tangent;
        }

        public Vector3f transport(Vector3f newTangent, Vector3f newPosition) {
            // double-reflection rotation-minimizing frame transport:
            Vector3f v1 = new Vector3f(newPosition).sub(position);
            float c1 = v1.dot(v1);

            Vector3f rL = new Vector3f(normal).sub(
                    new Vector3f(v1).mul(2 / (c1 + EPSILON) * v1.dot(normal))
            );
            Vector3f tL = new Vector3f(tangent).sub(
                    new Vector3f(v1).mul(2 / (c1 + EPSILON) * v1.dot(tangent))
            );

            Vector3f v2 = new Vector3f(newTangent).sub(tL);
            float c2 = v2.dot(v2);

            Vector3f r1 = new Vector3f(rL).sub(
                    new Vector3f(v2).mul(2 / (c2 + EPSILON) * v2.dot(rL))
            );
            Vector3f s1 = new Vector3f(newTangent).cross(r1);

            normal = r1;
            bitangent = s1;
            tangent = newTangent;
            position = newPosition;

            return normal;
        }
    }

    /**
     * Holds information for each point in a trail: position, velocity and remaining lifetime. Points
     * can be added or subtracted, and interpolated using Catmull-Rom spline interpolation.
     */
    public static class Point {
        public Vector3f position;
        public Vector3f velocity;
        public Vector3f tangent;
        public Vector3f normal;
        public Vector4f color;
        public float thickness;
        public float life;
        public float texcoord;
        public boolean discontinuous;
        /** Ticks of the trail's clock still to come before the time this point was sampled for: its physics starts then. */
        public float bornAfter;

        public Point(Vector3f position, Vector3f velocity, Vector3f tangent, Vector3f normal, Vector4f color, float thickness, float texcoord, float lifetime) {
            this.position = position;
            this.velocity = velocity;
            this.tangent = tangent;
            this.normal = normal;
            this.color = color;
            this.thickness = thickness;
            this.life = lifetime;
            this.texcoord = texcoord;
            this.discontinuous = false;
        }

        public static float catmullRom(float p0, float p1, float p2, float p3, float t) {
            // in differences, so equal points give that point back exactly: a constant colour keeps its 8-bit value
            float d01 = p0 - p1, d12 = p1 - p2, d23 = p2 - p3;
            return p1 + 0.5f * t * ((p2 - p0) + t * ((2 * d01 - 3 * d12 + d23) + t * (3 * d12 + (p3 - p0))));
        }

        public static Point add(Point p1, Point p2) {
            return new Point(
                    new Vector3f(p1.position).add(p2.position),
                    new Vector3f(p1.velocity).add(p2.velocity),
                    new Vector3f(p1.tangent).add(p2.tangent),
                    new Vector3f(p1.normal).add(p2.normal),
                    new Vector4f(p1.color).add(p2.color),
                    p1.thickness + p2.thickness,
                    p1.texcoord + p2.texcoord,
                    p1.life + p2.life
            );
        }

        public static Point subtract(Point p1, Point p2) {
            return new Point(
                    new Vector3f(p1.position).sub(p2.position),
                    new Vector3f(p1.velocity).sub(p2.velocity),
                    new Vector3f(p1.tangent).sub(p2.tangent),
                    new Vector3f(p1.normal).sub(p2.normal),
                    new Vector4f(p1.color).sub(p2.color),
                    p1.thickness - p2.thickness,
                    p1.texcoord - p2.texcoord,
                    p1.life - p2.life
            );
        }

        public static Point lerp(Point a, Point b, float t) {
            return new Point(
                    new Vector3f(a.position).lerp(b.position, t),
                    new Vector3f(a.velocity).lerp(b.velocity, t),
                    new Vector3f(a.tangent).lerp(b.tangent, t),
                    new Vector3f(a.normal).lerp(b.normal, t),
                    new Vector4f(a.color).lerp(b.color, t),
                    Mth.lerp(t, a.thickness, b.thickness),
                    Mth.lerp(t, a.texcoord, b.texcoord),
                    Mth.lerp(t, a.life, b.life)
            );
        }

        public Point copy() {
            return new Point(
                    new Vector3f(position),
                    new Vector3f(velocity),
                    new Vector3f(tangent),
                    new Vector3f(normal),
                    new Vector4f(color),
                    thickness,
                    texcoord,
                    life
            );
        }

    }
}
