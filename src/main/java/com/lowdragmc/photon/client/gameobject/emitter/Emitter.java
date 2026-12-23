package com.lowdragmc.photon.client.gameobject.emitter;

import com.lowdragmc.photon.client.gameobject.particle.MemRandom;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.DummyWorld;
import com.lowdragmc.photon.client.collision.BlockBoxSource;
import com.lowdragmc.photon.client.collision.CollisionScene;
import com.lowdragmc.photon.client.collision.CollisionWorld;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.ParticleQueueRenderType;
import lombok.Getter;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;
import org.joml.Vector4f;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

@OnlyIn(Dist.CLIENT)
@ParametersAreNonnullByDefault
public abstract class Emitter extends FXObject implements IParticleEmitter {
    // runtime
    @Nullable
    protected Vector3f previousPosition;
    protected final Vector3f tickStartPosition = new Vector3f();
    protected final Vector3f tickEndPosition = new Vector3f();
    protected float tickTotalDt = 1f;
    protected float tickSubstepElapsed = 0f;
    protected Vector3f velocity = new Vector3f();
    @Getter
    protected float t;
    /** Fractional simulation age (ticks). Replaces the integer {@code age} so the speed track can advance
     *  it by a fractional {@code dt}; {@link #getAge()} exposes the rounded value for display/emission. */
    protected float ageF = 0;
    @Getter
    protected final MemRandom memRandom = new MemRandom();
    private final ConcurrentHashMap<BlockPos, Integer> lightCache = new ConcurrentHashMap<>();
    /** True while particles update on worker threads: {@link #getLightColor} must not touch the level. */
    private volatile boolean parallelLightPhase = false;
    /** Positions particles asked for during the parallel phase; refreshed on the game thread post-loop. */
    private final Set<BlockPos> lightQueryQueue = ConcurrentHashMap.newKeySet();
    /** Blocks only, for trail points: frozen at tick begin while {@link #needsBlockScene()} says so. */
    @Nullable
    private CollisionScene blockScene;
    private static final CollisionScene.Stats BLOCK_SCENE_STATS = new CollisionScene.Stats();

    protected Emitter() {
        this.friction = 1;
    }

    public RandomSource getRandomSource() {
        return random;
    }

    @Override
    protected void shiftFxSpace(float dx, float dy, float dz) {
        super.shiftFxSpace(dx, dy, dz);
        if (previousPosition != null) {
            previousPosition.add(dx, dy, dz);
            tickStartPosition.add(dx, dy, dz);
            tickEndPosition.add(dx, dy, dz);
        }
    }

    @Override
    protected void onTickBegin() {
        if (!isAlive()) {
            return;
        }
        var currentPos = fxPosition();
        if (previousPosition != null) {
            tickStartPosition.set(previousPosition);
            tickEndPosition.set(currentPos);
            float ts = simulationTimeScale();
            if (ts > 1e-6f) {
                velocity = currentPos.sub(previousPosition, new Vector3f()).div(ts);
            } else {
                velocity = new Vector3f();
            }
        } else {
            tickStartPosition.set(currentPos);
            tickEndPosition.set(currentPos);
        }
        // what tick() actually steps: the substeps stop at MAX_SUBSTEPS
        tickTotalDt = Math.min(simulationTimeScale(), MAX_SUBSTEPS);
        tickSubstepElapsed = 0f;
        previousPosition = new Vector3f(currentPos);

        if (clearsLightCacheOnTickBegin()) {
            lightCache.clear();
        }
        var level = getLevel();
        blockScene = needsBlockScene() && level != null
                ? new CollisionScene(CollisionWorld.of(level), BlockBoxSource.BLOCKS, null, CollisionScene.NO_ENTITIES,
                CollisionScene.NO_COLLIDERS, BLOCK_SCENE_STATS)
                : null;
        updateOrigin(); // snapshot render origin once per tick (see FXObject.tick)
    }

    /** Whether something this emitter drives (trail points) collides with blocks this tick. */
    protected boolean needsBlockScene() {
        return false;
    }

    /** The blocks-only scene for this tick, or null; see {@link #needsBlockScene()}. */
    @Nullable
    public CollisionScene blockScene() {
        return blockScene;
    }

    @Override
    public final void updateTick(float dt) {
        super.updateTick(dt);
        if (!isAlive()) {
            return;
        }
        update(dt);
    }

    @Override
    public void setPos(double x, double y, double z) {
        //noinspection ConstantValue
        if (this.transform == null) return;
        var position = new Vector3f((float)x, (float)y, (float)z);
        if (originFor(position.x) == 0 && originFor(position.z) == 0 || !followsFxOrigin()) {
            transform.position(position);
        } else {
            setWorldPosition(x, y, z);
        }
    }

    @Override
    public Vector3f getVelocity() {
        return new Vector3f(velocity);
    }

    protected void update(float dt) {
        this.ageF += dt;
        this.age = (int) this.ageF;
        if (this.ageF >= getLifetime() && !isLooping()) {
            this.remove(false);
        }
        if (getLifetime() > 0) {
            if(isLooping())
                t = (this.ageF % getLifetime()) / getLifetime();
            else
                t = Math.clamp(this.ageF / getLifetime(), 0f, 1f);
        }
    }

    protected void updateOrigin() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        this.oRoll = this.roll;
    }

    /** @deprecated Photon no longer calls this; use {@link #getLightColor(BlockPos)}. */
    @Deprecated
    protected int getLightColor(float partialTick) {
        BlockPos blockPos = new BlockPos((int) this.x, (int) this.y, (int) this.z);
        var level = getLevel();
        if (level != null && (level.isLoaded(blockPos) || level instanceof DummyWorld)) {
            return LevelRenderer.getLightColor(level, blockPos);
        }
        return 0;
    }

    public float getT(float partialTicks) {
        if (this.lifetime > 0){
            if (!isLooping()) return Math.clamp(t + partialTicks / this.lifetime, 0f, 1f);
            return t + partialTicks / this.lifetime;
        }
        return 0;
    }

    public float getMemRandom(Object object) {
        return getMemRandom(object, RandomSource::nextFloat);
    }

    public float getMemRandom(Object object, Function<RandomSource, Float> randomFunc) {
        float value = memRandom.get(object);
        if (!Float.isNaN(value)) return value;
        return memRandom.computeIfAbsent(object, o -> randomFunc.apply(getRandomSource()));
    }

    public void reset() {
        super.reset();
        this.memRandom.clear();
        this.previousPosition = null;
        this.tickStartPosition.zero();
        this.tickEndPosition.zero();
        this.tickTotalDt = 1f;
        this.tickSubstepElapsed = 0f;
        this.velocity.zero();
        this.t = 0;
        this.ageF = 0;
    }

    public boolean useTranslucentPipeline() {
        return true;
    }

    @Nonnull
    public final ParticleRenderType getRenderType() {
        return useTranslucentPipeline() ? ParticleQueueRenderType.TRANSLUCENT_QUEUE : ParticleQueueRenderType.OPAQUE_QUEUE;
    }

    /** This emitter's own contribution: active AND (still emitting or still showing particles). */
    protected boolean isEmitting() {
        return isActive() && (!removed || getParticleAmount() != 0);
    }

    /**
     * Whether the particle engine must retain this emitter on its own. A stopped or dormant
     * ({@code playOnAwake = false}) emitter is not: only the runtime's keep-alive holds it.
     */
    protected boolean isRetained() {
        return isEmitting();
    }

    /**
     * Engine retention: an emitter that is still doing/showing something must also be active — a
     * timeline-deactivated emitter is frozen+hidden and survives clip gaps only through the runtime
     * keep-alive (in {@code super.isAlive()}), then dies with the timeline instead of lingering forever.
     */
    @Override
    public boolean isAlive() {
        return isRetained() || super.isAlive(); // super = runtime keep-alive || live children
    }

    @Override
    public boolean isPlaying() {
        return isEmitting() || super.isPlaying();
    }

    @Override
    public int getLightColor(BlockPos pos) {
        return getLightColor(pos, 0);
    }

    @Override
    public int getLightColor(BlockPos pos, int lastLight) {
        if (parallelLightPhase) {
            // worker thread: read-only on the level. Record the position (on hit AND miss, so the
            // wanted-set tracks live particles) and fall back to the caller's last value on a miss;
            // rebuildLightCache() fills it on the game thread — correct next tick (1-tick latency).
            lightQueryQueue.add(pos);
            var cached = lightCache.get(pos);
            return cached != null ? cached : lastLight;
        }
        return lightCache.computeIfAbsent(pos, this::computeLightColor);
    }

    /** Game-thread only: the actual level/light-engine query. */
    private int computeLightColor(BlockPos pos) {
        var level = getLevel();
        if (level != null && (level.isLoaded(pos) || level instanceof DummyWorld)) {
            return LevelRenderer.getLightColor(level, pos);
        }
        return 0;
    }

    /**
     * Whether the light cache resets at tick begin (default). Emitters that update particles on
     * worker threads must return false — a begin-clear would guarantee a miss on every parallel
     * read — and call {@link #rebuildLightCache()} at tick end instead.
     */
    protected boolean clearsLightCacheOnTickBegin() {
        return true;
    }

    /** Toggled by the owning emitter around its worker-thread particle update phase. */
    protected void setParallelLightPhase(boolean value) {
        this.parallelLightPhase = value;
    }

    /**
     * Game-thread only: recompute every position requested this tick and evict the rest, so light
     * stays fresh (≤1 tick stale) and the cache stays bounded to positions actually in use.
     */
    protected void rebuildLightCache() {
        lightCache.clear();
        for (var pos : lightQueryQueue) {
            lightCache.put(pos, computeLightColor(pos));
        }
        lightQueryQueue.clear();
    }

    @Override
    @Nonnull
    public AABB getRenderBoundingBox(float partialTicks) {
        var cullBox = getCullBox(partialTicks);
        return cullBox == null ? AABB.INFINITE : cullBox;
    }

    public int getAge() {
        return (int) ageF;
    }

    /** Fractional simulation age (ticks), used by dt-aware emission cadence. */
    public float getAgeF() {
        return ageF;
    }

    public void setAge(int age) {
        this.ageF = age;
        this.age = age;
    }

    public boolean isLooping() {
        return false;
    }

    /**
     * Configured start delay in ticks before this emitter begins. Used (with {@link #getLifetime()})
     * to compute a sensible default timeline clip length. Defaults to 0; emitter types with a start
     * delay override this.
     */
    public int getStartDelay() {
        return 0;
    }

    public void setRGBAColor(Vector4f color) {
        this.rCol = color.x;
        this.gCol = color.y;
        this.bCol = color.z;
        this.alpha = color.w;
    }

    public Vector4f getRGBAColor() {
        return new Vector4f(rCol, gCol, bCol, alpha);
    }
}
