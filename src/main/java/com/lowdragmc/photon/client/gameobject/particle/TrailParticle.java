package com.lowdragmc.photon.client.gameobject.particle;

import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailRuntime;
import com.lowdragmc.photon.client.gameobject.particle.renderer.CameraMotion;
import it.unimi.dsi.fastutil.floats.Float2ObjectFunction;
import lombok.Getter;
import lombok.Setter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector4f;

import javax.annotation.Nonnull;
import java.util.Arrays;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * @author KilaBash
 * @date 2022/05/30
 * @implNote TrailParticle
 */
@OnlyIn(Dist.CLIENT)
public class TrailParticle implements IParticle {
    /** Points smoothed into one gap at most: a head that jumps far would otherwise interpolate millions. */
    private static final int MAX_SMOOTH_STEPS = 256;

    public enum UVMode {
        Stretch,
        Tile
    }
    /**
     * Basic data
     */
    protected float r = 1, g = 1, b = 1, a = 1; // color
    protected float ro = 1, go = 1, bo = 1, ao = 1;
    protected int light = -1;
    @Setter @Getter
    protected boolean dieWhenAllTailsRemoved = true;

    /**
     * Life cycle
     */
    @Setter @Getter
    protected float delay; // fractional ticks: consumed by dt per step, not one whole tick per substep
    @Getter
    protected boolean isRemoved;
    @Getter
    @Setter
    protected Runnable onUpdate;
    /** The head in world space; see {@link #setHeadFxPositionSupplier}. */
    @Getter
    protected Float2ObjectFunction<Vector3f> headPositionSupplier;
    /** The head in the FX space of the emitter's effect, which the points are kept in; null: {@link #headPositionSupplier}. */
    @Nullable
    protected Float2ObjectFunction<Vector3f> headFxPositionSupplier;
    private final Float2ObjectFunction<Vector3f> emitterHead;
    @Getter
    @Setter
    protected Supplier<Float> lifetimeSupplier;
    @Getter
    @Setter
    @Nullable
    protected Supplier<Float> maxRetentionSupplier;
    @Getter
    @Setter
    protected Supplier<Float> widthMultiplier;
    @Getter
    @Setter
    protected Float2ObjectFunction<Vector4f> colorMultiplier;
    @Setter
    @Nullable
    protected Supplier<TrailLifetimeMode> lifetimeModeSupplier;
    //runtime
    protected final TrailHistoryWindow history = new TrailHistoryWindow();
    protected TailArray rawTails = new TailArray();
    protected TailArray tails = new TailArray();
    @Getter
    private TrailLifetimeMode lifetimeMode = TrailLifetimeMode.Window;
    private float tickWindow = -1, frameStartWindow = -1, frameStartClock, lastTickSpan;
    /** Window mode samples the head once a tick, on its first update after {@link #syncOrigin}. */
    private boolean recordPending = true;
    /** Window mode builds {@link #rawTails} only when asked for; the renderers project their own frame. */
    private boolean tickViewStale;
    private boolean windowVisible;
    private final TailArray frameRawTails = new TailArray();
    private TailArray frameTails = frameRawTails;
    private boolean perVertexFrame;
    // the oldest point's color before the length fade: Per Vertex renderers push the live head with it
    private final Vector4f pushedHeadColor = new Vector4f();
    private boolean pushedHeadFaded;
    @Nullable
    private Matrix4f frameSpaceTransform;
    private boolean localSpace;
    @Nullable
    private Float2ObjectFunction<Vector3f> simPositionSupplier;
    @Nullable
    private Supplier<Matrix4f> spaceTransformSupplier;
    private boolean fxSimSpace;
    @Nullable
    private FxTailView fxTailsView;
    @Nullable
    private FxTailView fxRawTailsView;
    private final TrailSampleClock sampleClock = new TrailSampleClock();
    private static final Quaternionfc NO_ROTATION = new Quaternionf();
    private final Vector3f samplerPosition = new Vector3f();
    private final Quaternionf samplerRotation = new Quaternionf();
    private float recordMinDistance, recordWindow;
    private final TrailSampleClock.Sink recordSink =
            (time, position, rotation) -> history.record(position, (float) time, recordMinDistance, recordWindow);
    /** Where the head was between ticks, in FX space; only for a head that is an emitter's own position. */
    @Nullable
    private TrailPoseSampler poseSampler;
    @Getter
    protected TrailConfig config;
    /** The owning emitter's per-instance runtime layer (timeline overrides + moved value behaviour). */
    @Getter
    protected TrailRuntime runtime;
    @Getter
    protected IParticleEmitter emitter;
    @Getter
    protected final MemRandom memRandom = new MemRandom();
    @Getter
    public RandomSource randomSource;

    public TrailParticle(IParticleEmitter emitter, TrailConfig config) {
        this.emitter = emitter;
        this.config = config;
        this.runtime = emitter instanceof TrailEmitter e ? e.runtime() : new TrailRuntime(config);
        this.randomSource = RandomSource.create(emitter.getRandomSource().nextLong());
        this.emitterHead = (t) -> emitter.transform().position();
        this.headPositionSupplier = emitterHead;
        this.setup();
    }

    public void setup() {
        this.setDelay(runtime.startDelay.get());
        this.lifetimeSupplier = () -> (float) runtime.time.get();
        this.maxRetentionSupplier = this.lifetimeSupplier;
        this.lifetimeMode = currentLifetimeMode();
        update(1f);
        updateOrigin();
        clearHistory();
    }

    public void clearHistory() {
        history.clear();
        tails.clear();
        rawTails.clear();
        frameRawTails.clear();
        frameTails = frameRawTails;
        tickWindow = frameStartWindow = -1;
        frameStartClock = lastTickSpan = 0;
        recordPending = true;
        tickViewStale = false;
        windowVisible = false;
        sampleClock.reset();
        if (fxTailsView != null) fxTailsView.clear();
        if (fxRawTailsView != null) fxRawTailsView.clear();
    }

    private TrailLifetimeMode currentLifetimeMode() {
        var mode = lifetimeModeSupplier != null ? lifetimeModeSupplier.get() : config.getLifetimeMode();
        return mode == null ? TrailLifetimeMode.Window : mode;
    }

    /**
     * Keeps the points in a simulation space: {@code spaceTransformSupplier} maps it to world space.
     * @deprecated Use {@link #setLocalSpaceFx}, which stays exact far from the world origin.
     */
    @Deprecated
    public void setLocalSpace(boolean localSpace,
                              @Nullable Float2ObjectFunction<Vector3f> simPositionSupplier,
                              @Nullable Supplier<Matrix4f> spaceTransformSupplier) {
        if (spaceTransformSupplier == null) {
            // without a space the positions are world ones, drawn as they are: kept in FX space like a head's
            applyLocalSpace(localSpace, simPositionSupplier == null ? null : partialTicks -> {
                var world = simPositionSupplier.get(partialTicks);
                var self = getEmitter();
                return self.isFxOriginZero() ? world : self.worldToFx(world.x, world.y, world.z, new Vector3f());
            }, null, false);
            return;
        }
        applyLocalSpace(localSpace, simPositionSupplier, () -> {
            var simToWorld = spaceTransformSupplier.get();
            var self = getEmitter();
            if (self.isFxOriginZero()) return simToWorld;
            return new Matrix4f().translation((float) -self.fxOriginX(), (float) -self.fxOriginY(), (float) -self.fxOriginZ())
                    .mul(simToWorld);
        }, false);
    }

    /**
     * {@link #setLocalSpace} with {@code spaceTransformSupplier} mapping the simulation space to FX space. For a
     * {@link ParticleEmitter} simulating in World space, the simulation space is FX space itself.
     */
    public void setLocalSpaceFx(boolean localSpace,
                                @Nullable Float2ObjectFunction<Vector3f> simPositionSupplier,
                                @Nullable Supplier<Matrix4f> spaceTransformSupplier) {
        applyLocalSpace(localSpace, simPositionSupplier, spaceTransformSupplier, true);
    }

    private void applyLocalSpace(boolean localSpace, @Nullable Float2ObjectFunction<Vector3f> simPositionSupplier,
                                 @Nullable Supplier<Matrix4f> spaceTransformSupplier, boolean fxSimSpace) {
        this.localSpace = localSpace;
        this.simPositionSupplier = simPositionSupplier;
        this.spaceTransformSupplier = spaceTransformSupplier;
        this.fxSimSpace = fxSimSpace;
        if (localSpace && spaceTransformSupplier != null) {
            if (fxTailsView == null) fxTailsView = new FxTailView(false);
            if (fxRawTailsView == null) fxRawTailsView = new FxTailView(true);
        }
    }

    public boolean isLocalSpace() {
        return localSpace && spaceTransformSupplier != null;
    }

    // a local trail keeps its points in its simulation space, unless that is FX space: a World one given in FX terms,
    // or none at all, which draws the points as they are
    private boolean pointsInSimSpace() {
        return localSpace && simPositionSupplier != null && spaceTransformSupplier != null
                && !(fxSimSpace && getEmitter() instanceof ParticleEmitter particleEmitter && particleEmitter.simulatesInWorldSpace());
    }

    @Override
    public void shiftFxSpace(float dx, float dy, float dz) {
        if (pointsInSimSpace()) return;
        history.translate(dx, dy, dz);
        rawTails.translate(dx, dy, dz);
        if (tails != rawTails) tails.translate(dx, dy, dz);
        sampleClock.translate(dx, dy, dz);
    }

    /**
     * The recorded samples, outside local space in world space; far from the world origin a copy.
     * @deprecated Photon no longer calls this; use {@link #getFxHistory}.
     */
    @Deprecated
    public TrailHistoryWindow getHistory() {
        var self = getEmitter();
        if (self.isFxOriginZero() || pointsInSimSpace()) return history;
        return history.translated((float) self.fxOriginX(), (float) self.fxOriginY(), (float) self.fxOriginZ());
    }

    /** {@link #getHistory} as recorded: outside local space in the FX space of the emitter's effect, live. */
    public TrailHistoryWindow getFxHistory() {
        return history;
    }

    /**
     * The points in world space; far from the world origin a copy.
     * @deprecated Photon no longer calls this; use {@link #getFxRawTails}.
     */
    @Deprecated
    public TailArray getRawTails() {
        return inWorld(getFxRawTails());
    }

    /**
     * The points in world space; far from the world origin a copy.
     * @deprecated Photon no longer calls this; use {@link #getFxTails}.
     */
    @Deprecated
    public TailArray getTails() {
        return inWorld(getFxTails());
    }

    /** {@link #getRawTails} in the FX space of the emitter's effect ({@link FXObject#fxPosition}), live. */
    public TailArray getFxRawTails() {
        refreshTickView();
        return isLocalSpace() && fxRawTailsView != null ? fxRawTailsView : rawTails;
    }

    /** {@link #getTails} in the FX space of the emitter's effect ({@link FXObject#fxPosition}), live. */
    public TailArray getFxTails() {
        refreshTickView();
        return isLocalSpace() && fxTailsView != null ? fxTailsView : tails;
    }

    private TailArray inWorld(TailArray fx) {
        var self = getEmitter();
        if (self.isFxOriginZero()) return fx;
        return TailArray.translated(fx, (float) self.fxOriginX(), (float) self.fxOriginY(), (float) self.fxOriginZ());
    }

    /** The window as the next frame starts it, with no live head. */
    private void refreshTickView() {
        if (!tickViewStale) return;
        tickViewStale = false;
        history.projectFrame(frameStartClock, tickWindow, null, rawTails);
        updateRawTailsProperties(rawTails);
        tails = rawTails;
    }

    /**
     * Whether {@link #getRenderTails()} is already cut to this frame (Window mode): the renderers then skip the
     * legacy partial-tick tail lerp and dead-vertex test, and push no head of their own.
     */
    public boolean isFrameProjected() {
        return lifetimeMode == TrailLifetimeMode.Window;
    }

    /**
     * Points to draw in world space, valid after {@link #prepareForRender} for the same frame.
     * @deprecated Photon no longer calls this, so overriding it changes nothing drawn; use {@link #getFxRenderTails}.
     */
    @Deprecated
    public TailArray getRenderTails() {
        return inWorld(getFxRenderTails());
    }

    /** {@link #getRenderTails} in FX space ({@link #getHeadFxPosition}), live: what the renderers draw. */
    public TailArray getFxRenderTails() {
        return isFrameProjected() || perVertexFrame ? frameTails : getFxTails();
    }

    public void prepareForRender(float partialTicks) {
        frameSpaceTransform = isLocalSpace() ? spaceTransformSupplier.get() : null;
        perVertexFrame = false;
        pushedHeadFaded = false;
        if (isFrameProjected()) {
            sampleFrame(partialTicks);
            projectFrame(partialTicks);
        } else if (runtime.maxLength.get() > 0f) {
            projectPerVertexFrame(partialTicks);
        }
    }

    // the renderers still push the live head and lerp the tail by time; the length cut composes with both
    private void projectPerVertexFrame(float partialTicks) {
        perVertexFrame = true;
        var head = historySpaceHead(partialTicks);
        float maxLength = runtime.maxLength.get();
        frameRawTails.copyFrom(rawTails, rawTails.oldestWithin(maxLength, head));
        frameRawTails.trimToLength(maxLength, head);
        updateRawTailsProperties(frameRawTails);
        frameTails = config.isSmoothInterpolation()
                ? generateSmoothPath(frameRawTails, frameTails == frameRawTails ? null : frameTails, runtime.minVertexDistance.get())
                : frameRawTails;
        float fade = runtime.lengthFade.get();
        if (fade > 0f && frameTails.size() > 0) {
            pushedHeadColor.set(frameTails.colorR[0], frameTails.colorG[0], frameTails.colorB[0], frameTails.colorA[0]);
            pushedHeadFaded = true;
            frameTails.fadeToLength(maxLength, fade, head);
        }
        if (frameSpaceTransform != null) {
            frameTails.transformPositions(frameSpaceTransform);
        }
    }

    // A tick records the head's position at its start (partialTicks 0), stamped with the clock at that start,
    // so the head drawn at partialTicks p sits at frameStartClock + p * (the whole tick's dt) at any speed.
    private void projectFrame(float partialTicks) {
        if (tickWindow < 0) {
            frameRawTails.clear();
            frameTails = frameRawTails;
            return;
        }
        float pt = Mth.clamp(partialTicks, 0f, 1f);
        float renderClock = frameStartClock + pt * Math.max(0f, history.clock() - frameStartClock);
        float window = Mth.lerp(pt, frameStartWindow >= 0 ? frameStartWindow : tickWindow, tickWindow);
        history.projectFrame(renderClock, window, isRemoved() ? null : historySpaceHead(partialTicks), frameRawTails);
        frameRawTails.trimToLength(runtime.maxLength.get(), null);
        updateRawTailsProperties(frameRawTails);
        frameTails = config.isSmoothInterpolation()
                ? generateSmoothPath(frameRawTails, frameTails == frameRawTails ? null : frameTails, runtime.minVertexDistance.get())
                : frameRawTails;
        // on the points drawn, so smoothing can't round off where the fade starts
        frameTails.fadeToLength(runtime.maxLength.get(), runtime.lengthFade.get(), null);
        if (frameSpaceTransform != null) {
            frameTails.transformPositions(frameSpaceTransform);
        }
    }

    private void sampleFrame(float partialTicks) {
        var mode = config.getSamplingMode();
        if (mode == TrailSamplingMode.Tick || isRemoved()) return;
        sampleClock.beginFrame(headCarrier());
        if (tickWindow < 0) return;
        float span = Math.max(0f, history.clock() - frameStartClock);
        float renderClock = frameStartClock + Mth.clamp(partialTicks, 0f, 1f) * span;
        sampleHistory(mode, renderClock, frameStartClock, span, historySpaceHead(partialTicks), false);
    }

    private void sampleHistory(TrailSamplingMode mode, float now, float tickTime, float tickSpan, Vector3f head, boolean tick) {
        if (!sampleClock.owes(mode, now)) return;
        var sampler = localSpace ? null : poseSampler;
        // the sampler's pose wins over the head: an executor following a body by frame has not moved it yet at the tick
        boolean answered = sampler != null && tickSpan > 1e-6f
                && sampler.samplePose((now - tickTime) / tickSpan, samplerPosition, samplerRotation) && samplerPosition.isFinite();
        if (answered) head = samplerPosition;
        if (tick && sampleClock.holdsTick(answered ? null : headCarrier(), emitter.self().isPlacedByFrames(), CameraMotion.frame(),
                now, head)) {
            return;
        }
        recordHistory(now, tickTime, tickSpan, head);
    }

    private void recordHistory(float now, float tickTime, float tickSpan, Vector3f head) {
        recordMinDistance = runtime.minVertexDistance.get();
        recordWindow = tickWindow;
        sampleClock.catchUp(config.getSamplingMode(), config.getSampleRate(), now, tickTime, tickSpan, head, NO_ROTATION,
                localSpace ? null : poseSampler, recordSink);
    }

    /** What moves the head through the space of the points besides the particle itself; null for nothing, or in a seek. */
    @Nullable
    private Matrix4f headCarrier() {
        if (localSpace && simPositionSupplier != null || PhotonParticleManager.isFastSimulation()) return null;
        var space = emitter instanceof ParticleEmitter particles ? particles.resolveSimSpaceTransform() : emitter.transform();
        return space == null ? null : FXObject.fxLocalToWorld(space, emitter);
    }

    public void setRemoved(boolean removed) {
        // no frame records the latest tick any more: the trail would end short of where it was drawn
        var held = sampleClock.heldPosition();
        if (removed && held != null) recordHistory((float) sampleClock.heldTime(), (float) sampleClock.heldTime(), 0, held);
        isRemoved = removed;
    }

    /** The color of the live head the Per Vertex renderers push: the oldest point's, as it always was, unfaded. */
    public Vector4f getPushedHeadColor(TailArray tails) {
        return pushedHeadFaded ? new Vector4f(pushedHeadColor) : tails.getColor(0);
    }

    /**
     * Where the head was between ticks, in world space; only for a head that is an emitter's own position.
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

    private Vector3f historySpaceHead(float partialTicks) {
        return localSpace && simPositionSupplier != null ? simPositionSupplier.get(partialTicks) : getHeadFxPosition(partialTicks);
    }

    @Override
    public PhotonFXRenderPass getRenderType() {
        return config.particleRenderType;
    }

    @Override
    public boolean isAlive() {
        if (isRemoved) {
            return dieWhenAllTailsRemoved
                    && (lifetimeMode == TrailLifetimeMode.Window ? windowVisible : !tails.isEmpty());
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

    public Vector4f getRealColor(float partialTicks) {
        var emitterColor = emitter.getRGBAColor();
        var a = Mth.lerp(partialTicks, this.ao, this.a);
        var r = Mth.lerp(partialTicks, this.ro, this.r);
        var g = Mth.lerp(partialTicks, this.go, this.g);
        var b = Mth.lerp(partialTicks, this.bo, this.b);
        if (colorMultiplier != null) {
            var color = colorMultiplier.get(partialTicks);
            r *= color.x();
            g *= color.y();
            b *= color.z();
            a *= color.w();
        }
        return emitterColor.mul(r, g, b, a);
    }

    public int getRealLight(float partialTicks) {
        if (runtime.lights.isEnable()) {
            return runtime.lights.getLight(this, partialTicks);
        }
        return light;
    }

    public int getLightColor() {
        return emitter.getLightColor(TileParticle.lightBlockPos(emitter, getHeadFxPosition(0)));
    }

    /** @deprecated Photon no longer calls this; use {@link #getHeadFxPosition}. */
    @Deprecated
    public Vector3f getHeadPosition() {
        return getHeadPosition(0);
    }

    /** @deprecated Photon no longer calls this, so overriding it moves nothing; use {@link #getHeadFxPosition}. */
    @Deprecated
    public Vector3f getHeadPosition(float partialTicks) {
        return headPositionSupplier.get(partialTicks);
    }

    public void setHeadPositionSupplier(Float2ObjectFunction<Vector3f> headPositionSupplier) {
        this.headPositionSupplier = headPositionSupplier;
        this.headFxPositionSupplier = null;
    }

    /**
     * Where the head is in the FX space of the emitter's effect ({@code FXObject.getFxOrigin}), which keeps a trail
     * exact far from the world origin. Set after {@link #setHeadPositionSupplier}, which it takes the place of.
     */
    public void setHeadFxPositionSupplier(Float2ObjectFunction<Vector3f> headFxPositionSupplier) {
        this.headFxPositionSupplier = headFxPositionSupplier;
    }

    /** The head in FX space, which the trail's points are kept in. */
    public Vector3f getHeadFxPosition(float partialTicks) {
        if (headFxPositionSupplier != null) return headFxPositionSupplier.get(partialTicks);
        if (headPositionSupplier == emitterHead) return emitter.fxPosition();
        var world = headPositionSupplier.get(partialTicks);
        return emitter.worldToFx(world.x, world.y, world.z, new Vector3f());
    }

    @Override
    public void updateTick(float dt) {
        if (delay > 0) {
            delay -= dt;
            return;
        }

        update(dt);
    }

    @Override
    public void syncOrigin() {
        updateOrigin();
        lastTickSpan = history.clock() - frameStartClock;
        frameStartClock = history.clock();
        frameStartWindow = tickWindow;
        recordPending = true;
    }

    protected void updateOrigin() {
        this.ro = this.r;
        this.go = this.g;
        this.bo = this.b;
        this.ao = this.a;
    }

    protected void update(float dt) {
        updateChanges(dt);
        if (onUpdate != null) {
            onUpdate.run();
        }
    }

    protected void updateChanges(float dt) {
        updateTails(dt);
        // Window mode smooths its per-frame projection instead (see projectFrame)
        if (lifetimeMode == TrailLifetimeMode.PerVertex) {
            updateRawTailsProperties();
            this.tails = config.isSmoothInterpolation()
                    ? generateSmoothPath(rawTails, this.tails, runtime.minVertexDistance.get())
                    : rawTails;
        }
        // tails accumulate and their emptiness drives isAlive — only the (pure, per-tick) light
        // query is skippable during a fast seek replay
        if (!PhotonParticleManager.isFastSimulation()) {
            this.updateLight();
        }
    }

    protected void updateTails(float dt) {
        frameSpaceTransform = null;
        var mode = currentLifetimeMode();
        if (mode != lifetimeMode) {
            lifetimeMode = mode;
            clearHistory();
        }
        if (mode == TrailLifetimeMode.PerVertex) {
            updatePerVertexTails(dt);
        } else {
            updateWindowTails(dt);
        }
    }

    // the pre-window algorithm, kept step for step (including when the lifetime supplier is read)
    private void updatePerVertexTails(float dt) {
        rawTails.decay(dt);
        if (!isRemoved()) {
            var headPos = sampleHistoryHead();
            var shouldAdd = true;
            int last = rawTails.size() - 1;
            if (last >= 0) {
                var minVertexDistance = runtime.minVertexDistance.get();
                if (rawTails.distanceSquared(last, headPos) < minVertexDistance * minVertexDistance) {
                    shouldAdd = false;
                }
            }
            if (shouldAdd) {
                rawTails.add(headPos.x, headPos.y, headPos.z, lifetimeSupplier.get());
            } else if (rawTails.size() == 1) {
                rawTails.setPoint(0, headPos.x, headPos.y, headPos.z, lifetimeSupplier.get());
            }
        }
    }

    private void updateWindowTails(float dt) {
        float rawWindow = lifetimeSupplier.get();
        float currentWindow = Float.isFinite(rawWindow) && rawWindow > 0f ? rawWindow : 0f;
        tickWindow = currentWindow;

        // every sub-step of a tick would sample the same tick-start head, stamped later each time
        if (recordPending && !isRemoved()) {
            var mode = config.getSamplingMode();
            if (mode == TrailSamplingMode.Tick) {
                sampleClock.reset();
                history.record(sampleHistoryHead(), runtime.minVertexDistance.get(), currentWindow);
            } else {
                // what is caught up on lies in the tick just ended, whose span its frames took
                float span = lastTickSpan > 1e-6f ? lastTickSpan : Math.min(emitter.simulationTimeScale(), FXObject.MAX_SUBSTEPS);
                sampleHistory(mode, history.clock(), history.clock(), span, sampleHistoryHead(), true);
            }
        }
        recordPending = false;
        history.advance(dt);

        float rawRetention = maxRetentionSupplier != null ? maxRetentionSupplier.get() : currentWindow;
        float maxRetention = Float.isFinite(rawRetention) && rawRetention > currentWindow ? rawRetention : currentWindow;
        // retention runs from the frame start, where the drawn window ends at partialTicks 0
        history.evictOlderThan(maxRetention + (history.clock() - frameStartClock));
        windowVisible = currentWindow > 0f && history.hasSampleAtOrAfter(frameStartClock - currentWindow);
        tickViewStale = true;
    }

    private Vector3f sampleHistoryHead() {
        return localSpace && simPositionSupplier != null ? simPositionSupplier.get(0f) : getHeadFxPosition(0);
    }

    public TailArray generateSmoothPath(TailArray vertices, @Nullable TailArray lastSmooth, float distance) {
        if (vertices.size() <= 2) {
            return vertices;
        }

        TailArray smoothPath = lastSmooth != null && lastSmooth != vertices && !(lastSmooth instanceof FxTailView)
                ? lastSmooth : new TailArray();
        smoothPath.clear();
        float minDistanceSq = Math.max(distance, 0.05f) * Math.max(distance, 0.05f);
        Vector3f prevDir = null;

        for (int i = 0; i < vertices.size() - 1; i++) {
            var curr = vertices.getPosition(i);
            var next = vertices.getPosition(i + 1);
            var dir = new Vector3f(next).sub(curr);
            vertices.copyTailTo(smoothPath, i);
            if (dir.lengthSquared() <= 1e-12f || !dir.isFinite()) {
                continue;
            }
            dir.normalize();

            if (prevDir != null && dir.dot(prevDir) > 0.99f) {
                // skip interpolation if angle is small
                prevDir = dir;
                continue;
            }

            float distSq = curr.distanceSquared(next);
            if (distSq > minDistanceSq) {
                // the gap over minDistance, not its square; per-vertex trails keep the old count
                int steps = Math.min(MAX_SMOOTH_STEPS, lifetimeMode == TrailLifetimeMode.Window
                        ? (int) Math.ceil(Math.sqrt(distSq / minDistanceSq))
                        : (int) (distSq / minDistanceSq));
                for (int j = 1; j < steps; j++) {
                    float t = j / (float) steps;
                    Vector3f interpPos = catmullRomInterpolate(
                            vertices.getPosition(Math.max(i - 1, 0)),
                            curr, next,
                            vertices.getPosition(Math.min(i + 2, vertices.size() - 1)), t);
                    // build interpolated tail
                    smoothPath.add(new Tail(
                            interpPos,
                            Mth.lerp(t, vertices.lifeTime[i], vertices.lifeTime[i + 1]),
                            new Vector4f(vertices.getColor(i)).lerp(vertices.getColor(i + 1), t),
                            Mth.lerp(t, vertices.width[i], vertices.width[i + 1])
                    ));
                }
            }
            prevDir = dir;
        }
        vertices.copyTailTo(smoothPath, vertices.size() - 1);
        return smoothPath;
    }

    public static Vector3f catmullRomInterpolate(Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3, float t) {
        float t2 = t * t;
        float t3 = t2 * t;
        Vector3f result = new Vector3f();
        result.x = 0.5f * (2 * p1.x + (-p0.x + p2.x) * t + (2 * p0.x - 5 * p1.x + 4 * p2.x - p3.x) * t2 + (-p0.x + 3 * p1.x - 3 * p2.x + p3.x) * t3);
        result.y = 0.5f * (2 * p1.y + (-p0.y + p2.y) * t + (2 * p0.y - 5 * p1.y + 4 * p2.y - p3.y) * t2 + (-p0.y + 3 * p1.y - 3 * p2.y + p3.y) * t3);
        result.z = 0.5f * (2 * p1.z + (-p0.z + p2.z) * t + (2 * p0.z - 5 * p1.z + 4 * p2.z - p3.z) * t2 + (-p0.z + 3 * p1.z - 3 * p2.z + p3.z) * t3);
        return result;
    }

    protected void updateRawTailsProperties() {
        updateRawTailsProperties(rawTails);
    }

    // the curves and the multiplier are the same for every point of one pass, so they are resolved once per pass
    protected void updateRawTailsProperties(TailArray target) {
        int size = target.size();
        if (size == 0) return;
        var colorOverTrail = runtime.colorOverTrail.get();
        var widthOverTrail = runtime.widthOverTrail.get();
        Float multiplier = widthMultiplier != null ? widthMultiplier.get() : null;
        if (size > 1) {
            for (int i = 0; i < size; i++) {
                updateRawTrailProperties(target, i, size, colorOverTrail, widthOverTrail, multiplier);
            }
        } else {
            updateRawTrailProperties(target, 0, 2, colorOverTrail, widthOverTrail, multiplier);
        }
    }

    private void updateRawTrailProperties(TailArray target, int tailIndex, int tailsSize, NumberFunction colorOverTrail,
                                          NumberFunction widthOverTrail, @Nullable Float multiplier) {
        float t = ((float) tailIndex) / (tailsSize - 1);

        int colorInt = colorOverTrail.get(t, () -> getMemRandom("trails-colorOverTrail")).intValue();
        target.colorR[tailIndex] = ColorUtils.red(colorInt);
        target.colorG[tailIndex] = ColorUtils.green(colorInt);
        target.colorB[tailIndex] = ColorUtils.blue(colorInt);
        target.colorA[tailIndex] = ColorUtils.alpha(colorInt);

        float widthValue = widthOverTrail.getFloat(t, () -> getMemRandom("trails-widthOverTrail"));
        if (multiplier != null) {
            widthValue *= multiplier;
        }
        target.width[tailIndex] = widthValue;
    }

    protected void updateLight() {
        if (runtime.lights.isEnable()) return;
        // fallback keeps the last light on a (parallel-phase) cache miss; corrected next tick
        light = emitter.getLightColor(TileParticle.lightBlockPos(emitter, getHeadFxPosition(0)), Math.max(light, 0));
    }

    public Vector4f getUVs(int tailIndex, int size, float partialTicks) {
        return getUVs(tailIndex, size, partialTicks, new Vector4f());
    }

    public Vector4f getUVs(int tailIndex, int size, float partialTicks, Vector4f dest) {
        float u0, u1, v0, v1;
        var uvMode = config.getUvMode();
        if (uvMode == UVMode.Stretch) {
            u0 = tailIndex / (size - 1f);
            u1 = (tailIndex + 1f) / (size - 1f);
            v0 = 0;
            v1 = 1;

            if (runtime.uvAnimation.isEnable()) {
                var uvs = runtime.uvAnimation.getUVs(this, partialTicks);
                var x = uvs.x;
                var y = uvs.y;
                var w = uvs.z - uvs.x;
                var h = uvs.w - uvs.y;
                u0 = x + w * u0;
                v0 = y + h * v0;
                u1 = x + w * u1;
                v1 = y + h * v1;
            }
        } else {
            if (runtime.uvAnimation.isEnable()) {
                var uvs = runtime.uvAnimation.getUVs(this, partialTicks);
                u0 = uvs.x();
                v0 = uvs.y();
                u1 = uvs.z();
                v1 = uvs.w();
            } else {
                u0 = 0;
                v0 = 0;
                u1 = 1;
                v1 = 1;
            }
        }
        return dest.set(u0, v0, u1, v1);
    }

    public static class TailArray {
        private int size = 0;
        private int capacity;

        private float[] posX, posY, posZ;
        private float[] colorR, colorG, colorB, colorA;
        private float[] width, lifeTime;

        public TailArray() {
            this(16);
        }

        private TailArray(int capacity) {
            this.capacity = capacity;
            posX = new float[capacity];
            posY = new float[capacity];
            posZ = new float[capacity];
            colorR = new float[capacity];
            colorG = new float[capacity];
            colorB = new float[capacity];
            colorA = new float[capacity];
            width = new float[capacity];
            lifeTime = new float[capacity];
        }

        public void clear() {
            size = 0;
        }

        public int size() {
            return size;
        }

        public boolean isEmpty() {
            return size == 0;
        }

        public void add(Tail tail) {
            ensureCapacity();
            posX[size] = tail.position.x;
            posY[size] = tail.position.y;
            posZ[size] = tail.position.z;

            colorR[size] = tail.color.x;
            colorG[size] = tail.color.y;
            colorB[size] = tail.color.z;
            colorA[size] = tail.color.w;

            width[size] = tail.width;
            lifeTime[size] = tail.lifeTime;
            size++;
        }

        /** Appends a point with the default white color and 0.2 width. */
        public void add(float x, float y, float z, float life) {
            ensureCapacity();
            posX[size] = x;
            posY[size] = y;
            posZ[size] = z;
            colorR[size] = colorG[size] = colorB[size] = colorA[size] = 1;
            width[size] = 0.2f;
            lifeTime[size] = life;
            size++;
        }

        public void setPoint(int index, float x, float y, float z, float life) {
            posX[index] = x;
            posY[index] = y;
            posZ[index] = z;
            lifeTime[index] = life;
        }

        public float distanceSquared(int index, float x, float y, float z) {
            float dx = x - posX[index];
            float dy = y - posY[index];
            float dz = z - posZ[index];
            return dx * dx + dy * dy + dz * dz;
        }

        /** {@code position.distanceSquared(getPosition(index))} without the copy. */
        public float distanceSquared(int index, Vector3f position) {
            return position.distanceSquared(posX[index], posY[index], posZ[index]);
        }

        /** Counts every lifetime down by {@code dt} and drops the points that went below zero, keeping order. */
        public void decay(float dt) {
            int kept = 0;
            for (int i = 0; i < size; i++) {
                lifeTime[i] -= dt;
                if (lifeTime[i] >= 0) {
                    if (kept != i) {
                        posX[kept] = posX[i];
                        posY[kept] = posY[i];
                        posZ[kept] = posZ[i];
                        colorR[kept] = colorR[i];
                        colorG[kept] = colorG[i];
                        colorB[kept] = colorB[i];
                        colorA[kept] = colorA[i];
                        width[kept] = width[i];
                        lifeTime[kept] = lifeTime[i];
                    }
                    kept++;
                }
            }
            size = kept;
        }

        public void transformPositions(Matrix4f matrix) {
            var scratch = new Vector3f();
            for (int i = 0; i < size; i++) {
                scratch.set(posX[i], posY[i], posZ[i]).mulPosition(matrix);
                posX[i] = scratch.x;
                posY[i] = scratch.y;
                posZ[i] = scratch.z;
            }
        }

        public void removeLast() {
            if (size > 0) {
                size--;
            }
        }

        public void copyFrom(TailArray source, int from) {
            size = 0;
            for (int i = Math.max(from, 0); i < source.size; i++) {
                source.copyTailTo(this, i);
            }
        }

        /** The oldest point {@link #trimToLength} keeps or cuts into, so a copy can skip everything older. */
        public int oldestWithin(float maxLength, @Nullable Vector3f head) {
            if (!(maxLength > 0f) || !Float.isFinite(maxLength) || size == 0) return 0;
            boolean hasHead = head != null && head.isFinite();
            float remaining = maxLength;
            float nx = hasHead ? head.x : posX[size - 1];
            float ny = hasHead ? head.y : posY[size - 1];
            float nz = hasHead ? head.z : posZ[size - 1];
            for (int j = hasHead ? size - 1 : size - 2; j >= 0; j--) {
                float dx = posX[j] - nx, dy = posY[j] - ny, dz = posZ[j] - nz;
                float segment = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (segment > remaining) return j;
                remaining -= segment;
                nx = posX[j];
                ny = posY[j];
                nz = posZ[j];
            }
            return 0;
        }

        /**
         * Drops the oldest end so the path, continued to {@code head} when given, is at most {@code maxLength} long.
         * The new oldest point is cut in where the limit falls; returns whether anything was cut.
         */
        public boolean trimToLength(float maxLength, @Nullable Vector3f head) {
            if (!(maxLength > 0f) || !Float.isFinite(maxLength) || size == 0) return false;
            boolean hasHead = head != null && head.isFinite();
            if (!hasHead && size < 2) return false;
            float remaining = maxLength;
            float nx = hasHead ? head.x : posX[size - 1];
            float ny = hasHead ? head.y : posY[size - 1];
            float nz = hasHead ? head.z : posZ[size - 1];
            for (int j = hasHead ? size - 1 : size - 2; j >= 0; j--) {
                float dx = posX[j] - nx, dy = posY[j] - ny, dz = posZ[j] - nz;
                float segment = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (segment > remaining) {
                    int newer = j + 1;
                    float f = remaining / segment;
                    if (f <= 1e-6f && newer < size) {
                        dropPrefix(newer);
                        return true;
                    }
                    posX[j] = nx + dx * f;
                    posY[j] = ny + dy * f;
                    posZ[j] = nz + dz * f;
                    // past the stored points the head carries no attributes: the cut keeps the newest point's
                    if (newer < size) {
                        colorR[j] = Mth.lerp(f, colorR[newer], colorR[j]);
                        colorG[j] = Mth.lerp(f, colorG[newer], colorG[j]);
                        colorB[j] = Mth.lerp(f, colorB[newer], colorB[j]);
                        colorA[j] = Mth.lerp(f, colorA[newer], colorA[j]);
                        width[j] = Mth.lerp(f, width[newer], width[j]);
                        lifeTime[j] = Mth.lerp(f, lifeTime[newer], lifeTime[j]);
                    }
                    dropPrefix(j);
                    return true;
                }
                remaining -= segment;
                nx = posX[j];
                ny = posY[j];
                nz = posZ[j];
            }
            return false;
        }

        /**
         * Fades the alpha out over the last {@code fade} (a fraction) of {@code maxLength}, measured back along the
         * path from {@code head} when given, else from the newest point, so a cut tail ends at 0.
         */
        public void fadeToLength(float maxLength, float fade, @Nullable Vector3f head) {
            if (!(maxLength > 0f) || !Float.isFinite(maxLength) || !(fade > 0f) || size == 0) return;
            float span = Math.min(fade, 1f) * maxLength;
            boolean hasHead = head != null && head.isFinite();
            float nx = hasHead ? head.x : posX[size - 1];
            float ny = hasHead ? head.y : posY[size - 1];
            float nz = hasHead ? head.z : posZ[size - 1];
            float fromHead = 0;
            for (int j = size - 1; j >= 0; j--) {
                float dx = posX[j] - nx, dy = posY[j] - ny, dz = posZ[j] - nz;
                fromHead += (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                colorA[j] *= Mth.clamp((maxLength - fromHead) / span, 0f, 1f);
                nx = posX[j];
                ny = posY[j];
                nz = posZ[j];
            }
        }

        private void dropPrefix(int count) {
            if (count <= 0) return;
            int kept = size - count;
            System.arraycopy(posX, count, posX, 0, kept);
            System.arraycopy(posY, count, posY, 0, kept);
            System.arraycopy(posZ, count, posZ, 0, kept);
            System.arraycopy(colorR, count, colorR, 0, kept);
            System.arraycopy(colorG, count, colorG, 0, kept);
            System.arraycopy(colorB, count, colorB, 0, kept);
            System.arraycopy(colorA, count, colorA, 0, kept);
            System.arraycopy(width, count, width, 0, kept);
            System.arraycopy(lifeTime, count, lifeTime, 0, kept);
            size = kept;
        }

        public Vector3f getPosition(int index) {
            return getPosition(index, new Vector3f());
        }

        public Vector3f getPosition(int index, Vector3f dest) {
            return dest.set(posX[index], posY[index], posZ[index]);
        }

        public Vector4f getColor(int index) {
            return getColor(index, new Vector4f());
        }

        public Vector4f getColor(int index, Vector4f dest) {
            return dest.set(colorR[index], colorG[index], colorB[index], colorA[index]);
        }

        public float getWidth(int index) {
            return width[index];
        }

        public float getLifeTime(int index) {
            return lifeTime[index];
        }

        private void ensureCapacity() {
            if (size >= capacity) {
                int newCapacity = Math.max(16, capacity * 2);
                posX = Arrays.copyOf(posX, newCapacity);
                posY = Arrays.copyOf(posY, newCapacity);
                posZ = Arrays.copyOf(posZ, newCapacity);

                colorR = Arrays.copyOf(colorR, newCapacity);
                colorG = Arrays.copyOf(colorG, newCapacity);
                colorB = Arrays.copyOf(colorB, newCapacity);
                colorA = Arrays.copyOf(colorA, newCapacity);

                width = Arrays.copyOf(width, newCapacity);
                lifeTime = Arrays.copyOf(lifeTime, newCapacity);

                capacity = newCapacity;
            }
        }

        private void translate(float x, float y, float z) {
            for (int i = 0; i < size; i++) {
                posX[i] += x;
                posY[i] += y;
                posZ[i] += z;
            }
        }

        private static TailArray translated(TailArray source, float x, float y, float z) {
            int size = source.size();
            var copy = new TailArray(Math.max(size, 1));
            var position = new Vector3f();
            var color = new Vector4f();
            for (int i = 0; i < size; i++) {
                source.getPosition(i, position);
                source.getColor(i, color);
                copy.posX[i] = position.x + x;
                copy.posY[i] = position.y + y;
                copy.posZ[i] = position.z + z;
                copy.colorR[i] = color.x;
                copy.colorG[i] = color.y;
                copy.colorB[i] = color.z;
                copy.colorA[i] = color.w;
                copy.width[i] = source.getWidth(i);
                copy.lifeTime[i] = source.getLifeTime(i);
            }
            copy.size = size;
            return copy;
        }

        private void copyTailTo(TailArray dest, int index) {
            dest.ensureCapacity();
            dest.posX[dest.size()] = posX[index];
            dest.posY[dest.size()] = posY[index];
            dest.posZ[dest.size()] = posZ[index];

            dest.colorR[dest.size()] = colorR[index];
            dest.colorG[dest.size()] = colorG[index];
            dest.colorB[dest.size()] = colorB[index];
            dest.colorA[dest.size()] = colorA[index];

            dest.width[dest.size()] = width[index];
            dest.lifeTime[dest.size()] = lifeTime[index];
            dest.size++;
        }

    }

    // sim-space tails seen in FX space; holds the renderer's pushed head, which is already FX space
    private final class FxTailView extends TailArray {
        private final boolean raw;
        @Nullable
        private Tail renderHead;

        private FxTailView(boolean raw) {
            super(0);
            this.raw = raw;
        }

        private TailArray backing() {
            return raw ? rawTails : tails;
        }

        private boolean isRenderHead(int index) {
            return renderHead != null && index == backing().size();
        }

        @Override
        public int size() {
            return backing().size() + (renderHead == null ? 0 : 1);
        }

        @Override
        public boolean isEmpty() {
            return size() == 0;
        }

        @Override
        public Vector3f getPosition(int index, Vector3f dest) {
            if (isRenderHead(index)) return dest.set(renderHead.position);
            backing().getPosition(index, dest);
            var mat = frameSpaceTransform != null ? frameSpaceTransform
                    : spaceTransformSupplier == null ? null : spaceTransformSupplier.get();
            return mat != null ? dest.mulPosition(mat) : dest;
        }

        @Override
        public Vector4f getColor(int index, Vector4f dest) {
            return isRenderHead(index) ? dest.set(renderHead.color) : backing().getColor(index, dest);
        }

        @Override
        public float getWidth(int index) {
            return isRenderHead(index) ? renderHead.width : backing().getWidth(index);
        }

        @Override
        public float getLifeTime(int index) {
            return isRenderHead(index) ? renderHead.lifeTime : backing().getLifeTime(index);
        }

        @Override
        public void add(Tail tail) {
            renderHead = tail;
        }

        @Override
        public void clear() {
            renderHead = null;
        }

        @Override
        public void removeLast() {
            renderHead = null;
        }
    }

    public static class Tail {
        public final float lifeTime;
        public final Vector3f position;
        public final Vector4f color;
        public final float width;

        public Tail(Vector3f position, float lifeTime, Vector4f color, float width) {
            this.position = position;
            this.lifeTime = lifeTime;
            this.color = color;
            this.width = width;
        }
    }
}
