package com.lowdragmc.photon.client.gameobject;

import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.BooleanConfigurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.IScene;
import com.lowdragmc.lowdraglib2.math.Transform;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.IEffectExecutor;
import com.lowdragmc.photon.client.fx.ParticleTickHost;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.EndTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;

import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

@OnlyIn(Dist.CLIENT)
@ParametersAreNonnullByDefault
@Getter
public abstract class FXObject extends Particle implements IFXObject {
    @Setter
    @Configurable(name = "photon.fx_object.name")
    public String name = name();
    @Nullable
    private IScene scene;
    @Accessors(fluent = true)
    @Configurable(name = "FXObject.transform", subConfigurable = true, collapse = false)
    public final Transform transform = new Transform(this);
    // runtime
    @Getter
    private long lastTick;
    @Getter
    private float lastTickTime;
    @Getter
    private float deltaTime = 0;
    @Setter
    private int delay = 0;
    /** Timeline active flag (this node only; see hierarchical {@link #isActive()}). Default active. */
    @Setter
    protected boolean selfActive = true;
    /** Timeline playback-speed flag (this node only; see hierarchical {@link #timeScale()}). Default 1. */
    @Setter
    protected float selfTimeScale = 1;
    /** Max sim sub-steps per tick (bounds cost at extreme speed; speed>this is capped per tick). */
    public static final int MAX_SUBSTEPS = 16;
    /** Timeline visibility flag (this node only; folded into hierarchical {@link #isVisible()}). */
    @Setter
    protected boolean selfTimelineVisible = true;
    /** Set by {@link #windDown()}, cleared by {@link #reset()}. */
    @Setter
    protected boolean windingDown;
    /**
     * Optional per-tick callback used by {@link com.lowdragmc.photon.client.fx.FXRuntime} to drive
     * the timeline from the always-on root object. Runs after the start delay, before {@code updateTick}.
     */
    @Setter
    @Nullable
    protected Runnable onUpdateTick;
    /**
     * Optional per-frame callback (with partialTicks) used by {@code FXRuntime} to drive smooth,
     * interpolated timeline animation from the always-on root. Runs before the {@code isActive()} gate.
     */
    @Setter
    @Nullable
    protected Consumer<Float> onUpdateFrame;
    @Setter
    protected boolean hasPhysics = false;
    @Nullable
    private Level realLevel;
    @Setter
    protected boolean selfVisible = true;
    /** Saved, unlike the flags above; see {@link IFXObject#isEnabled()}. Written only when off, so files of enabled objects do not change. */
    @Setter
    protected boolean enabled = true;
    @Nullable
    @Getter
    protected IEffectExecutor effectExecutor;
    /**
     * Runtime wiring (set by {@code FXRuntime}, not persisted, not touched by {@link #reset()}): while
     * it returns true the particle engine must retain this object even if it is otherwise done — used
     * to keep timeline objects available for future clip restarts and the root alive to drive the clock.
     */
    @Setter
    @Nullable
    protected BooleanSupplier keepAlive;
    /**
     * Heartbeat wiring for {@code FXRuntime.isValid()} (set on the ROOT object only): every actual
     * tick records the host's tick counter into {@link #lastHostTick}; a stale reading means the
     * engine no longer ticks this runtime (it was discarded without notice).
     */
    @Setter
    @Nullable
    protected ParticleTickHost tickHost;
    @Setter
    protected long lastHostTick;
    /**
     * Far coordinates. Positions come in three forms: world space in double where an effect meets the world
     * (entities, blocks, collision, {@link #setWorldPosition}); FX space in float for everything it simulates, which
     * is world space minus the origin held by its {@link #fxTop() top object}; and camera-relative float for drawing.
     * The origin is a multiple of {@link #ORIGIN_GRID} picked when the effect is emitted and zero near the world
     * origin, where FX space is world space and every FX-space value is the transform's own. The float world
     * positions of the older API ({@code transform().position()}, {@code getWorldPos}) stay as they were.
     */
    @Getter(AccessLevel.NONE)
    private double originX, originY, originZ;
    // on the top: its tick when a tree that cannot follow last held the origin, so each object skips the walk
    @Getter(AccessLevel.NONE)
    private long originHeldAt = -1;
    @Getter(AccessLevel.NONE)
    private final boolean followsOwnOrigin = followsFxOrigin(getClass());
    @Getter(AccessLevel.NONE)
    private boolean holdsWorldOrigin;
    // of a top object: where its latest tick and frame left it, and which of them came last
    @Getter(AccessLevel.NONE)
    @Nullable
    private Matrix4f tickPlace, framePlace;
    @Getter(AccessLevel.NONE)
    private boolean framedLast, movedByFrames;
    @Getter(AccessLevel.NONE)
    @Nullable
    private volatile Anchor anchor;
    @Getter(AccessLevel.NONE)
    @Nullable
    private volatile FxMatrix fxLocalToWorld, fxWorldToLocal;
    // built on first use: only an effect looking at another effect's space needs them
    @Getter(AccessLevel.NONE)
    @Nullable
    private volatile ViewedSpaces viewedToFx, viewedFromFx;

    protected FXObject() {
        super(null, 0, 0, 0);
        this.hasPhysics = false;
        this.friction = 1;
    }

    @Override
    public final IFXObject copy(boolean deep) {
        var copied = IFXObject.super.copy(deep);
        if (!deep) {
            copied.setName(name);
            copied.copyTransformFrom(this);
            if (copied instanceof FXObject object) {
                object.enabled = enabled;
            }
        }
        return copied;
    }

    public static final String ENABLED_ROW = "photon_fx_object_enabled";

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        // the root is not saved, so it has no saved switch
        if (!(getScene() instanceof FXRuntime runtime && runtime.root == this)) {
            var row = new BooleanConfigurator("photon.fx_object.enabled", this::isEnabled, this::setEnabled, true, true);
            row.setId(ENABLED_ROW);
            father.addConfigurators(row);
        }
        IFXObject.super.buildConfigurator(father);
    }

    @Override
    public void beforeDeserialize() {
        // a saved enabled object has no "enabled" key, so it must not keep a value read before
        enabled = true;
    }

    @Override
    public Tag serializeAdditionalNBT(HolderLookup.Provider provider) {
        if (enabled) {
            return EndTag.INSTANCE;
        }
        var tag = new CompoundTag();
        tag.putBoolean("enabled", false);
        return tag;
    }

    @Override
    public void deserializeAdditionalNBT(Tag tag, HolderLookup.Provider provider) {
        if (tag instanceof CompoundTag compound && compound.contains("enabled")) {
            enabled = compound.getBoolean("enabled");
        }
    }

    @Override
    public void setEffect(IEffectExecutor effectExecutor) {
        this.effectExecutor = effectExecutor;
        random.setSeed(effectExecutor.getRandomSource().nextLong());
    }

    /** Reseed this object's RNG (used by control-track clips on restart). */
    public void setRandomSeed(long seed) {
        random.setSeed(seed);
    }

    @Override
    public final void setSceneInternal(IScene scene) {
        this.scene = scene;
    }

    /**
     * Vanilla-engine retention contract: "should the particle engine keep ticking me?". True while the
     * runtime keeps this object for the timeline ({@link #keepAlive}) or any child is still alive.
     * NOT the "is the FX done" signal — that is {@link #isPlaying()} (an object retained only by
     * keep-alive, e.g. deactivated during a clip gap, is alive but not playing).
     */
    @Override
    public boolean isAlive() {
        if (keepAlive != null && keepAlive.getAsBoolean()) {
            return true;
        }
        for (var child : transform.children()) {
            if (child.sceneObject() instanceof FXObject fxObject && fxObject.isAlive()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isPlaying() {
        if (!isActive()) {
            return false;
        }
        for (var child : transform.children()) {
            if (child.sceneObject() instanceof IFXObject fxObject && fxObject.isPlaying()) {
                return true;
            }
        }
        return false;
    }

    /** Whether the particle engine dropped this object's runtime; a destroyed effect's remnants still show. */
    protected boolean isDiscarded() {
        return scene instanceof FXRuntime runtime && !runtime.isTracked();
    }

    /**
     * Wind this subtree down (a non-force remove): nothing new starts, what shows ends on its own, and particles that
     * never die of age end with it.
     */
    public void windDown() {
        windingDown = true;
        remove(false);
        for (var child : transform.children()) {
            if (child.sceneObject() instanceof FXObject object) {
                object.windDown();
            }
        }
    }

    /** Whether this object stopped for good: wound down, or ended on its own. */
    public boolean hasEnded() {
        return windingDown || removed;
    }

    /** Whether nothing new should start here; an FX instance playing its own release stops the search. */
    public boolean hasWindingDownAncestor() {
        for (var parent = transform.parent(); parent != null; parent = parent.parent()) {
            if (parent.sceneObject() instanceof FXObject object) {
                if (object.windingDown) return true;
                if (object.isPlayingOwnRelease()) return false;
            }
        }
        return false;
    }

    protected boolean isPlayingOwnRelease() {
        return false;
    }

    @Override
    public void reset() {
        this.delay = 0;
        this.age = 0;
        this.removed = false;
        this.windingDown = false;
        this.onGround = false;
        // restore timeline defaults; the player re-applies gating each tick for controlled objects.
        // (objects that stop being timeline-controlled must fall back to active/visible.)
        this.selfActive = true;
        this.selfTimelineVisible = true;
        this.selfTimeScale = 1;
    }

    @Nullable
    @Override
    public Level getLevel() {
        return realLevel == null ? super.level : realLevel;
    }

    @Override
    public void setLevel(@Nullable Level level) {
        this.realLevel = level;
    }

    @Override
    public void move(double x, double y, double z) {
    }

    @Override
    protected int getLightColor(float partialTick) {
        if (this.realLevel == null) {
            return 0;
        }
        var pos = fxToWorld(fxPosition(), new Vector3d());
        BlockPos blockPos = BlockPos.containing(pos.x, pos.y, pos.z);
        return this.realLevel.isLoaded(blockPos) ? LevelRenderer.getLightColor(this.realLevel, blockPos) : 0;
    }

    /** The spacing of FX origins: whole multiples keep camera-relative float math exact between origins. */
    public static final double ORIGIN_GRID = 4096;
    // off in tests that compare an effect against one keeping its origin
    private static boolean followOrigin = true;
    private static final ClassValue<Boolean> FOLLOWS_FX_ORIGIN = new FollowsFxOrigin();

    // named, so the anonymous classes keep the binary names they had
    private static final class FollowsFxOrigin extends ClassValue<Boolean> {
        @Override
        protected Boolean computeValue(Class<?> type) {
            if (type.getName().startsWith("com.lowdragmc.photon.")) return true;
            try {
                type.getDeclaredMethod("shiftFxSpace", float.class, float.class, float.class);
                return true;
            } catch (NoSuchMethodException | LinkageError e) {
                return false;
            }
        }
    }

    /**
     * Whether objects of {@code type}, an FX object or a particle class, move what they keep in FX space when their
     * effect takes a new origin. Photon's own classes do, and a class from another mod does when it overrides
     * {@code shiftFxSpace} itself. Anything else was written for an older Photon: an effect holding it stays at the
     * world origin, where FX space is world space, as it was then.
     */
    public static boolean followsFxOrigin(Class<?> type) {
        return FOLLOWS_FX_ORIGIN.get(type);
    }

    /** Whether this object's effect can take an origin away from the world one; see {@link #followsFxOrigin(Class)}. */
    public final boolean followsFxOrigin() {
        return fxTop().followsFxOriginTree();
    }

    /**
     * Keeps this object's effect at the world origin from now on, taking it back there at its next tick: for a
     * particle written for an older Photon, which keeps world positions where Photon keeps FX ones.
     */
    protected final void holdWorldOrigin() {
        holdsWorldOrigin = true;
    }

    private boolean followsFxOriginTree() {
        if (holdsWorldOrigin || !followsOwnOrigin) return false;
        for (var child : transform.children()) {
            if (child.sceneObject() instanceof FXObject object && !object.followsFxOriginTree()) return false;
        }
        return true;
    }

    /** A world coordinate from an FX-space one: {@code origin + fx}, exactly {@code fx} (-0.0 too) when the origin is zero. */
    public static double toWorld(double origin, double fx) {
        return origin == 0 ? fx : origin + fx;
    }

    /** The origin an effect placed at {@code coordinate} simulates around: zero within {@link #ORIGIN_GRID} of 0. */
    public static double originFor(double coordinate) {
        return Math.abs(coordinate) < ORIGIN_GRID || !Double.isFinite(coordinate)
                ? 0 : Math.rint(coordinate / ORIGIN_GRID) * ORIGIN_GRID;
    }

    /** The outermost FX object above this one (itself when it has no FX parent); it owns the origin. */
    public final FXObject fxTop() {
        var top = this;
        for (var parent = transform.parent(); parent != null; parent = parent.parent()) {
            if (parent.sceneObject() instanceof FXObject object) {
                top = object;
            } else {
                break;
            }
        }
        return top;
    }

    /** Whether this object's effect simulates around the world origin, so FX space is world space. */
    public final boolean isFxOriginZero() {
        var top = fxTop();
        return top.originX == 0 && top.originY == 0 && top.originZ == 0;
    }

    /** The world position FX space is relative to. */
    public final Vector3d getFxOrigin(Vector3d dest) {
        var top = fxTop();
        return dest.set(top.originX, top.originY, top.originZ);
    }

    public final double fxOriginX() {
        return fxTop().originX;
    }

    public final double fxOriginY() {
        return fxTop().originY;
    }

    public final double fxOriginZ() {
        return fxTop().originZ;
    }

    /**
     * Sets the origin of this object's effect (held by {@link #fxTop()}). Particles already simulated in World space
     * keep their stored coordinates, so this belongs before a playback.
     */
    public final void setFxOrigin(double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("FX origin must be finite: " + x + ", " + y + ", " + z);
        }
        var top = fxTop();
        if (x == top.originX && y == top.originY && z == top.originZ) return;
        top.originX = x;
        top.originY = y;
        top.originZ = z;
        top.invalidateFxSpace();
    }

    /**
     * Called by {@link #emit} once the object is placed: a top object playing on its own picks its origin there.
     * An {@link FXRuntime}'s root has it picked by the runtime, everything else uses its top object's.
     */
    public void chooseFxOriginOnEmit() {
        if (transform.parent() != null) return;
        if (getScene() instanceof FXRuntime runtime && runtime.root == this) return;
        chooseFxOrigin();
    }

    /** Picks the origin of this object's effect from where its top object is now; see {@link #originFor}. */
    public final void chooseFxOrigin() {
        var top = fxTop();
        if (!top.followsFxOriginTree()) {
            top.setFxOrigin(0, 0, 0);
            return;
        }
        var position = top.getWorldPosition(new Vector3d());
        top.setFxOrigin(originFor(position.x), 0, originFor(position.z));
    }

    /** A root's world position in double, valid while its float transform still holds {@code (sx, sy, sz)}. */
    private record Anchor(double x, double y, double z, float sx, float sy, float sz) {
    }

    /** The root's anchor, or the float transform's position when that was written since. */
    private Anchor anchor() {
        var local = transform.localPosition();
        var anchor = this.anchor;
        if (anchor == null || anchor.sx != local.x || anchor.sy != local.y || anchor.sz != local.z) {
            anchor = new Anchor(local.x, local.y, local.z, local.x, local.y, local.z);
            this.anchor = anchor;
        }
        return anchor;
    }

    /**
     * An effect that has moved more than {@link #ORIGIN_GRID} from its origin (a teleport, a long flight) takes the one
     * where it is now, so it stays as exact as one emitted there.
     */
    private void followFxOrigin() {
        var top = fxTop();
        boolean atWorldOrigin = top.originX == 0 && top.originY == 0 && top.originZ == 0;
        // something written for an older Photon joined after the origin was picked
        if (!atWorldOrigin && (holdsWorldOrigin || !followsOwnOrigin)) {
            top.moveFxOrigin(0, 0, 0);
            return;
        }
        if (!followOrigin || top.originHeldAt == top.lastTick) return;
        double x, y, z;
        // every object of the effect checks every tick: a root reads its anchor and builds nothing
        if (top.transform.parent() == null) {
            var anchor = top.anchor();
            x = anchor.x;
            y = anchor.y;
            z = anchor.z;
        } else {
            var position = top.getWorldPosition(new Vector3d());
            x = position.x;
            y = position.y;
            z = position.z;
        }
        if (!(Math.abs(x - top.originX) > ORIGIN_GRID || Math.abs(z - top.originZ) > ORIGIN_GRID)
                || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            return;
        }
        if (!top.followsFxOriginTree()) {
            top.originHeldAt = top.lastTick;
            if (!atWorldOrigin) top.moveFxOrigin(0, 0, 0);
            return;
        }
        top.moveFxOrigin(originFor(x), top.originY, originFor(z));
        // the move can come across an old particle that got in some other way
        if (!top.followsFxOriginTree()) {
            top.originHeldAt = top.lastTick;
            top.moveFxOrigin(0, 0, 0);
        }
    }

    private void moveFxOrigin(double x, double y, double z) {
        float dx = (float) (originX - x), dy = (float) (originY - y), dz = (float) (originZ - z);
        originX = x;
        originY = y;
        originZ = z;
        invalidateFxSpace();
        shiftFxSpaceTree(dx, dy, dz);
    }

    private void shiftFxSpaceTree(float dx, float dy, float dz) {
        shiftFxSpace(dx, dy, dz);
        for (var child : transform.children()) {
            if (child.sceneObject() instanceof FXObject object) object.shiftFxSpaceTree(dx, dy, dz);
        }
    }

    /**
     * The effect's origin moved by {@code -(dx, dy, dz)}, so every FX-space position this object keeps between ticks
     * must move by {@code (dx, dy, dz)} to stay where it is in the world. Positions in its own or a simulation space,
     * and directions, stay as they are. Runs on the client thread between ticks. A class from another mod overrides
     * it (calling super) to say it keeps up with FX space, see {@link #followsFxOrigin(Class)}.
     */
    protected void shiftFxSpace(float dx, float dy, float dz) {
    }

    private void invalidateFxSpace() {
        fxLocalToWorld = null;
        fxWorldToLocal = null;
        for (var child : transform.children()) {
            if (child.sceneObject() instanceof FXObject object) object.invalidateFxSpace();
        }
    }

    @Override
    public void onTransformChanged() {
        // Transform calls this on every object of a changed subtree
        fxLocalToWorld = null;
        fxWorldToLocal = null;
    }

    /** Local to FX space. Read-only; the transform's own matrix while the origin is zero. */
    public final Matrix4f fxLocalToWorld() {
        var source = transform.localToWorldMatrix();
        var cached = fxLocalToWorld;
        if (cached != null && cached.source == source) return cached.matrix;
        var matrix = computeFxLocalToWorld();
        fxLocalToWorld = new FxMatrix(source, matrix);
        return matrix;
    }

    /** FX space to local. Read-only; the transform's own matrix while the origin is zero. */
    public final Matrix4f fxWorldToLocal() {
        var source = transform.localToWorldMatrix();
        var cached = fxWorldToLocal;
        if (cached != null && cached.source == source) return cached.matrix;
        var matrix = isFxOriginZero() ? transform.worldToLocalMatrix() : fxLocalToWorld().invert(new Matrix4f());
        fxWorldToLocal = new FxMatrix(source, matrix);
        return matrix;
    }

    // keyed on the transform's matrix, which it replaces whenever it or a parent moves
    private record FxMatrix(Matrix4f source, Matrix4f matrix) {
    }

    private Matrix4f computeFxLocalToWorld() {
        if (isFxOriginZero()) return transform.localToWorldMatrix();
        var parent = transform.parent();
        if (parent == null) {
            var anchor = anchor();
            return new Matrix4f()
                    .translate((float) (anchor.x - originX), (float) (anchor.y - originY), (float) (anchor.z - originZ))
                    .rotate(transform.localRotation())
                    .scale(transform.localScale());
        }
        if (parent.sceneObject() instanceof FXObject object) {
            return new Matrix4f(object.fxLocalToWorld()).mul(transform.localTransformMatrix());
        }
        // a top object under a foreign transform: only its float world matrix is known
        var matrix = new Matrix4f(transform.localToWorldMatrix());
        return matrix.setTranslation((float) (matrix.m30() - originX), (float) (matrix.m31() - originY), (float) (matrix.m32() - originZ));
    }

    /** This object's position in FX space, as a new vector ({@code transform().position()} while the origin is zero). */
    public final Vector3f fxPosition() {
        if (isFxOriginZero()) return transform.position();
        var parent = transform.parent();
        if (parent == null) {
            var anchor = anchor();
            return new Vector3f((float) (anchor.x - originX), (float) (anchor.y - originY), (float) (anchor.z - originZ));
        }
        if (parent.sceneObject() instanceof FXObject object) {
            return object.fxLocalToWorld().transformPosition(new Vector3f(transform.localPosition()));
        }
        var position = transform.position();
        return position.set((float) (position.x - originX), (float) (position.y - originY), (float) (position.z - originZ));
    }

    /** An FX-space point of this object's effect in world space, in double precision. */
    public final Vector3d fxToWorld(Vector3fc fx, Vector3d dest) {
        var top = fxTop();
        if (top.originX == 0 && top.originY == 0 && top.originZ == 0) return dest.set(fx.x(), fx.y(), fx.z());
        return dest.set(top.originX + fx.x(), top.originY + fx.y(), top.originZ + fx.z());
    }

    /** An FX-space point of this object's effect in world space, as a float (in place); unchanged while the origin is zero. */
    public final Vector3f fxToWorldFloat(Vector3f fx) {
        var top = fxTop();
        if (top.originX == 0 && top.originY == 0 && top.originZ == 0) return fx;
        return fx.set((float) (top.originX + fx.x), (float) (top.originY + fx.y), (float) (top.originZ + fx.z));
    }

    /** {@link #fxLocalToWorld()} of the FX object a transform belongs to, else the transform's own matrix. */
    public static Matrix4f fxLocalToWorld(Transform transform) {
        return transform.sceneObject() instanceof FXObject object ? object.fxLocalToWorld() : transform.localToWorldMatrix();
    }

    /** {@link #fxWorldToLocal()} of the FX object a transform belongs to, else the transform's own matrix. */
    public static Matrix4f fxWorldToLocal(Transform transform) {
        return transform.sceneObject() instanceof FXObject object ? object.fxWorldToLocal() : transform.worldToLocalMatrix();
    }

    /**
     * A transform's local space to the FX space of {@code viewer}'s effect, which the transform need not be part of:
     * it may belong to another effect, with an origin of its own, or be no FX object at all. Read-only.
     */
    public static Matrix4f fxLocalToWorld(Transform transform, IFXObject viewer) {
        double x, y, z;
        Matrix4f matrix;
        if (transform.sceneObject() instanceof FXObject object) {
            var top = object.fxTop();
            if (viewer instanceof FXObject fx && fx.fxTop() == top) return object.fxLocalToWorld();
            matrix = object.fxLocalToWorld();
            x = top.originX - viewer.fxOriginX();
            y = top.originY - viewer.fxOriginY();
            z = top.originZ - viewer.fxOriginZ();
        } else {
            matrix = transform.localToWorldMatrix();
            x = -viewer.fxOriginX();
            y = -viewer.fxOriginY();
            z = -viewer.fxOriginZ();
        }
        if (x == 0 && y == 0 && z == 0) return matrix;
        return viewer instanceof FXObject fx ? fx.viewedSpaces(true).get(matrix, x, y, z, true)
                : new Matrix4f().translation((float) x, (float) y, (float) z).mul(matrix);
    }

    /** The inverse of {@link #fxLocalToWorld(Transform, IFXObject)}. Read-only. */
    public static Matrix4f fxWorldToLocal(Transform transform, IFXObject viewer) {
        double x, y, z;
        Matrix4f matrix;
        if (transform.sceneObject() instanceof FXObject object) {
            var top = object.fxTop();
            if (viewer instanceof FXObject fx && fx.fxTop() == top) return object.fxWorldToLocal();
            matrix = object.fxWorldToLocal();
            x = viewer.fxOriginX() - top.originX;
            y = viewer.fxOriginY() - top.originY;
            z = viewer.fxOriginZ() - top.originZ;
        } else {
            matrix = transform.worldToLocalMatrix();
            x = viewer.fxOriginX();
            y = viewer.fxOriginY();
            z = viewer.fxOriginZ();
        }
        if (x == 0 && y == 0 && z == 0) return matrix;
        return viewer instanceof FXObject fx ? fx.viewedSpaces(false).get(matrix, x, y, z, false)
                : new Matrix4f(matrix).translate((float) x, (float) y, (float) z);
    }

    private ViewedSpaces viewedSpaces(boolean toFx) {
        var spaces = toFx ? viewedToFx : viewedFromFx;
        if (spaces != null) return spaces;
        // a race only loses one empty cache
        spaces = new ViewedSpaces();
        if (toFx) viewedToFx = spaces;
        else viewedFromFx = spaces;
        return spaces;
    }

    /** The last two spaces a viewer saw from another origin, so a lookup per particle builds no matrix. */
    private static final class ViewedSpaces {
        private record Seen(Matrix4f source, double x, double y, double z, Matrix4f matrix) {
            boolean is(Matrix4f source, double x, double y, double z) {
                return this.source == source && this.x == x && this.y == y && this.z == z;
            }
        }

        // particles update in parallel: a race only builds a matrix twice, each entry is whole once published
        @Nullable
        private volatile Seen recent, older;

        Matrix4f get(Matrix4f source, double x, double y, double z, boolean toFx) {
            var seen = recent;
            if (seen != null && seen.is(source, x, y, z)) return seen.matrix;
            seen = older;
            if (seen != null && seen.is(source, x, y, z)) return seen.matrix;
            var matrix = toFx ? new Matrix4f().translation((float) x, (float) y, (float) z).mul(source)
                    : new Matrix4f(source).translate((float) x, (float) y, (float) z);
            older = recent;
            recent = new Seen(source, x, y, z, matrix);
            return matrix;
        }
    }

    /** A world point in this object's FX space. */
    public final Vector3f worldToFx(double x, double y, double z, Vector3f dest) {
        var top = fxTop();
        return dest.set((float) (x - top.originX), (float) (y - top.originY), (float) (z - top.originZ));
    }

    /** The camera's position in this object's FX space, as float renderers use it. */
    public final Vector3f fxCameraPosition(Camera camera, Vector3f dest) {
        var position = camera.getPosition();
        return worldToFx(position.x, position.y, position.z, dest);
    }

    @Override
    public void setWorldPosition(double x, double y, double z) {
        var parent = transform.parent();
        if (parent != null && parent.sceneObject() instanceof FXObject object && !isFxOriginZero()) {
            transform.localPosition(object.fxWorldToLocal().transformPosition(worldToFx(x, y, z, new Vector3f())));
            return;
        }
        float fx = (float) x, fy = (float) y, fz = (float) z;
        if (parent == null) anchor = new Anchor(x, y, z, fx, fy, fz);
        updatePos(new Vector3f(fx, fy, fz));
    }

    @Override
    public Vector3d getWorldPosition(Vector3d dest) {
        if (transform.parent() == null) {
            var anchor = anchor();
            return dest.set(anchor.x, anchor.y, anchor.z);
        }
        return fxToWorld(fxPosition(), dest);
    }

    /**
     * Contract: {@code force} means "drop every visible remnant immediately"; non-force means "stop
     * doing new work and let remnants (live particles/trails) drain naturally". The base object has
     * no remnants, so both just mark this particle removed; emitters override to honor {@code force}.
     */
    @Override
    public void remove(boolean force) {
        remove();
    }

    @Override
    public final void tick() {
        // heartbeat first — it must beat during the start delay too
        if (tickHost != null) {
            lastHostTick = tickHost.tickCount();
        }
        lastTick++;
        followFxOrigin();
        if (delay > 0) {
            delay--;
            return;
        }
        // drive the timeline (root only) once the start delay has elapsed
        if (onUpdateTick != null) {
            onUpdateTick.run();
        }
        // inactive (timeline) nodes and their descendants neither tick nor render
        if (!isActive()) {
            return;
        }
        // snapshot the render origin (xo=x) ONCE per tick, before sub-stepping, so a frozen object holds
        // still (no xo!=x jitter) and a sped-up one interpolates the whole tick (not just the last step).
        onTickBegin();
        // this tick's scaled dt, sampled from the master clock so simulateTo stays reproducible
        float owed = simulationTimeScale();
        int guard = 0;
        while (owed > 1e-6f && guard++ < MAX_SUBSTEPS) {
            float step = Math.min(owed, 1f); // <=1 keeps integration/collision stable at high speed
            updateTick(step);
            owed -= step;
        }
        if (transform.parent() == null) {
            var place = transform.localToWorldMatrix();
            movedByFrames = place.equals(framePlace) && !place.equals(tickPlace);
            tickPlace = place;
            framedLast = false;
        }
    }

    /**
     * Whether a tick may find this object where the last frame drew it, up to a frame behind, when it moves: an executor
     * following an entity moves the effect in frames only, the root driving the timeline may tick after this object, and
     * a camera anchor knows no newer camera than the last one drawn.
     */
    public final boolean isPlacedByFrames() {
        for (var parent = transform.parent(); parent != null; parent = parent.parent()) {
            if (parent.sceneObject() instanceof CameraAnchorObject anchor && anchor.isActive()) return true;
        }
        var top = fxTop();
        return top.framedLast ? top.transform.localToWorldMatrix().equals(top.framePlace) : top.movedByFrames;
    }

    /** Per-tick render-origin snapshot (xo=x), run once before sub-stepping. Emitters override to snapshot
     *  their own and their particles' origins; default no-op. */
    protected void onTickBegin() {
    }

    @Override
    public void updateTick() {
        updateTick(1f);
    }

    /** Advance this object's simulation by {@code dt} ticks (1 = a full game tick). */
    public void updateTick(float dt) {
        if (dt > 0 && effectExecutor != null) {
            effectExecutor.updateFXObjectTick(this);
        }
    }

    @Override
    public void render(@Nonnull VertexConsumer buffer, Camera pRenderInfo, float pPartialTicks) {
        var tickTime = lastTick + pPartialTicks;
        deltaTime = tickTime - lastTickTime;
        lastTickTime = tickTime;
        if (delay > 0) return;
        CameraAnchorObject.syncAncestors(this, pRenderInfo);
        updateFrame(pPartialTicks);
        if (buffer instanceof RenderPassPipeline passBuffer) {
            passBuffer.setupRenderingState(pRenderInfo, pPartialTicks);
            prepareRenderPass(passBuffer);
        } else {
            Photon.LOGGER.error("Photon FX Object {} is not using a RenderPassBuffer. " +
                            "Please use a RenderPassBuffer to render your FX Objects.", name);
        }
    }

    public void prepareRenderPass(RenderPassPipeline buffer) {

    }

    @Override
    public void updateFrame(float partialTicks) {
        // drive the timeline's per-frame animation pass (root only), before the active gate
        if (onUpdateFrame != null) {
            onUpdateFrame.accept(partialTicks);
        }
        if (!isActive()) {
            return;
        }
        if (effectExecutor != null) {
            effectExecutor.updateFXObjectFrame(this, partialTicks);
        }
        if (transform.parent() == null) {
            framePlace = transform.localToWorldMatrix();
            framedLast = true;
        }
    }

    @Override
    @Nonnull
    public ParticleRenderType getRenderType() {
        return NO_RENDER_RENDER_TYPE;
    }

    @Override
    @Nonnull
    public AABB getRenderBoundingBox(float partialTicks) {
        return AABB.INFINITE;
    }

    public static ParticleRenderType NO_RENDER_RENDER_TYPE = new ParticleRenderType() {
        public final RenderPassPipeline pipeline = new RenderPassPipeline(new ByteBufferBuilder(1));

        @Override
        public BufferBuilder begin(Tesselator tesselator, TextureManager textureManager) {
            return pipeline;
        }

        @Override
        public boolean isTranslucent() {
            return false;
        }
    };
}
