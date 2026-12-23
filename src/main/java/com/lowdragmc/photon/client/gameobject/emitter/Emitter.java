package com.lowdragmc.photon.client.gameobject.emitter;

import com.lowdragmc.photon.client.gameobject.particle.MemRandom;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.DummyWorld;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.collision.BlockBoxSource;
import com.lowdragmc.photon.client.collision.CollisionScene;
import com.lowdragmc.photon.client.collision.CollisionWorld;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.SortingGroupObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.AdditionalGPUDataSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialRenderTypes;
import com.lowdragmc.photon.client.gameobject.particle.renderer.CpuParticleRecords;
import com.lowdragmc.photon.client.gameobject.particle.renderer.ParticleSorter;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.render.*;
import com.lowdragmc.photon.client.render.pass.PassForm;
import com.lowdragmc.photon.client.render.pass.PassState;
import com.lowdragmc.photon.client.render.portal.PortalPart;
import com.lowdragmc.photon.client.render.portal.PortalStencil;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import lombok.Getter;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryUtil;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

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

    @Override
    protected int getLightCoords(float partialTick) {
        BlockPos blockPos = new BlockPos((int) this.x, (int) this.y, (int) this.z);
        var level = getLevel();
        if (level != null && (level.hasChunkAt(blockPos) || level instanceof DummyWorld)) {
            return LightCoordsUtil.getLightCoords(level, blockPos);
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
        if (level != null && (level.hasChunkAt(pos) || level instanceof DummyWorld)) {
            return LightCoordsUtil.getLightCoords(level, pos);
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

    /** 26.1: no Particle render-bounding-box hook — the M1 extraction culls against this instead. */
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

    @Override
    public Vector4f getRGBAColor(Vector4f dest) {
        return dest.set(rCol, gCol, bCol, alpha);
    }

    //////////////////////////////////////
    //********    Extraction   *********//
    //////////////////////////////////////

    /** The renderer-setting runtime for this emitter (uniform slot-or-config access for extraction). */
    public abstract RendererSetting.Runtime rendererRuntime();

    /** The primitive mode this emitter's geometry is written in (1.21: quads for tiles/beams,
     *  TRIANGLE_STRIP for trails, TRIANGLES for ara-trails). */
    public PrimitiveTopology geometryMode() {
        return PrimitiveTopology.QUADS;
    }

    /** Bakes one geometry group's camera-relative vertices. An emitter may extract several groups
     *  (e.g. particle tiles + their embedded per-particle trails), each with its own renderer
     *  settings and primitive mode. */
    @FunctionalInterface
    protected interface GeometryBaker {
        void bake(VertexConsumer geometry, Camera camera, float partialTicks);
    }

    /**
     * Extraction seam: register this emitter's geometry as deferred work on the view that is
     * collecting it. Runs inside {@code PhotonParticleGroup.extractRenderState}, and only decides
     * that this emitter is visible — the vertices are generated later, in {@link #bakeBatches},
     * once the drain knows which view (and therefore which {@link PhotonViewSettings}) is asking.
     * That mirrors vanilla's extract/prepare split: a view that never drains never pays for baking.
     */
    public final void extractBatches(PhotonFXRenderState state, Camera camera, float partialTicks) {
        state.defer((settings, out) -> bakeBatches(settings, out, camera, partialTicks));
    }

    /**
     * Deferred geometry generation, run once per draining view. Emitters with GPU-instanced paths
     * override this to try {@link #bakeInstancedGroup} first and fall back to the CPU bake.
     */
    protected void bakeBatches(PhotonViewSettings settings, List<PhotonWorldRenderState.DrawJob> out,
                               Camera camera, float partialTicks) {
        bakeGroup(settings, out, camera, partialTicks, rendererRuntime(), geometryMode(), this::bakeGeometry);
    }

    /** Bake one geometry group: one job per material, plus the editor wireframe overlay. */
    protected final void bakeGroup(PhotonViewSettings settings, List<PhotonWorldRenderState.DrawJob> out,
                                   Camera camera, float partialTicks,
                                   RendererSetting.Runtime renderer, PrimitiveTopology mode,
                                   GeometryBaker baker) {
        bakeGroup(settings, out, camera, partialTicks, renderer, mode, baker, null);
    }

    /**
     * Per-particle records for a CPU group with a fixed vertex count per particle; {@code collect} points the baker
     * at them, null stops it. {@code lineUp} has the baker lay its vertices out as it does when collecting, which the
     * geometry drawn with the records needs.
     */
    public record CpuRecordSource(AdditionalGPUDataSetting setting, Consumer<CpuParticleRecords> collect,
                                  BooleanConsumer lineUp) {
        private GeometryBaker linedUp(GeometryBaker baker) {
            return (geometry, camera, partialTicks) -> {
                lineUp.accept(true);
                try {
                    baker.bake(geometry, camera, partialTicks);
                } finally {
                    lineUp.accept(false);
                }
            };
        }
    }

    /** As above, plus per-particle records for the materials that read particle data (their PHOTON_CPU_DATA
     *  pipeline). */
    protected final void bakeGroup(PhotonViewSettings settings, List<PhotonWorldRenderState.DrawJob> out,
                                   Camera camera, float partialTicks,
                                   RendererSetting.Runtime renderer, PrimitiveTopology mode,
                                   GeometryBaker baker, @Nullable CpuRecordSource recordSource) {
        bakeGroup(settings, out, camera, partialTicks, renderer, mode, baker, recordSource, false, false);
    }

    /**
     * As above. {@code selfSorted}: the baker writes its particles in draw order itself (a tile pass whose sort mode
     * orders particles — by depth, by age, or nearest first), so the per-quad distance sort must not undo it.
     * {@code parallel}: the baker may run on a worker thread ({@link PhotonBakeWork.Unit#generate}), when {@code out}
     * lets it and no material reads particle records.
     */
    protected final void bakeGroup(PhotonViewSettings settings, List<PhotonWorldRenderState.DrawJob> out,
                                   Camera camera, float partialTicks,
                                   RendererSetting.Runtime renderer, PrimitiveTopology mode,
                                   GeometryBaker baker, @Nullable CpuRecordSource recordSource,
                                   boolean selfSorted, boolean parallel) {
        // collected once and shared: bakes and sorts are deterministic, so every material sees the same order
        PhotonWorldRenderState.CpuRecords records = null;
        boolean recordsTried = false;
        // the eye in the space the bakers write: Photon bakes camera-relative, and the editor's
        // SceneCamera sits at the origin while the real viewer is elsewhere
        var sortEye = PhotonCameraUtils.facingEye(camera).sub(PhotonCameraUtils.renderOrigin(camera));
        var sortMode = renderer.getVertexSortingMode();
        var sortOrigin = selfSorted ? null : sortMode.sortOrigin(sortEye);
        var nearestFirst = sortMode.nearestFirst();
        if (settings.shaded()) {
            // the renderer's Layer picks the frame slot Photon opens its own pass at; every
            // material of the group shares it (1.21: the emitter went into one queue as a whole)
            var stage = renderer.effectiveStage();
            var order = drawOrder(camera, renderer);
            // its materials draw as authored: the pass that draws them decides their form (PassState)
            var portal = PortalPart.of(renderer);
            // every material draws the same geometry: baked, sorted and uploaded once
            var specs = new ArrayList<JobSpec>();
            for (var materialSetting : renderer.getMaterials()) {
                var renderType = renderTypeOf(renderer, materialSetting, mode);
                if (renderType == null) {
                    continue; // material not ported yet — skip rather than render wrongly
                }
                // the CustomMask sub-pass alpha-clips against the pass's OWN texture — the one this
                // material bound as Sampler0 (1.21 hunted for a TextureMaterial to the same end)
                var info = PhotonRenderTypes.drawInfo(renderType);
                var mask = PhotonWorldRenderState.MaskWrite.of(renderer,
                        info == null ? null : info.bindings().textures().get("Sampler0"));
                var recordPipeline = recordSource == null || info == null || !readsParticleRecords(materialSetting)
                        ? null : PhotonRenderTypes.cpuDataPipeline(info);
                if (recordPipeline != null && !recordsTried) {
                    recordsTried = true;
                    records = bakeRecords(recordSource, renderer.getMaterials(), mode, camera, partialTicks,
                            sortOrigin, nearestFirst, baker);
                }
                specs.add(new JobSpec(renderType, stage, order, mask, materialSetting.isBackFacesFirst(),
                        recordPipeline == null || records == null ? null : records.with(recordPipeline), portal,
                        renderer.mayJoinOit()));
            }
            // With records, the geometry is laid out as the records were collected (a multi-mesh model pads every
            // particle to the same vertex count; the padding is degenerate, so a material without records draws it
            // the same) and whole particles move: the records were permuted in the same order (bakeRecords). Records
            // are collected and uploaded here, so only a group without them may bake on a worker.
            var shared = records == null || recordSource == null ? baker : recordSource.linedUp(baker);
            bakeJobs(out, specs, mode, camera, partialTicks, sortOrigin, nearestFirst, shared,
                    records == null ? 1 : records.vertsPerParticle() / 4, parallel && records == null);
        }
        if (settings.wireframe()) {
            // overlay always on top of everything, whatever layer the emitter itself draws in; an editor overlay is
            // not content — no mask, no portal
            bakeJobs(out, List.of(new JobSpec(MaterialRenderTypes.wireframe(mode),
                            PhotonStage.AFTER_TRANSLUCENT_PARTICLES, PhotonDrawOrder.OVERLAY, null, false, null, null,
                            false)),
                    mode, camera, partialTicks, null, false, baker, 1, false);
        }
    }

    /** One material's job of a group. */
    private record JobSpec(RenderType renderType, PhotonStage stage, PhotonDrawOrder order,
                           @Nullable PhotonWorldRenderState.MaskWrite mask, boolean backFacesFirst,
                           @Nullable PhotonWorldRenderState.CpuRecords records, @Nullable PortalPart portal,
                           boolean oit) {
    }

    /**
     * Before this emitter's geometry is generated on a worker: whatever it reads that is computed on first use (the
     * simulation space's transforms), so the workers only read it.
     */
    protected void prepareParallelBake() {
        getSimToFx();
        getFxToSim();
        getSimSpaceScale();
        getSimSpaceRotation();
    }

    /** The jobs of {@code specs}, drawing one mesh, baked here or on a worker when {@code parallel} and {@code out} lets it. */
    private void bakeJobs(List<PhotonWorldRenderState.DrawJob> out, List<JobSpec> specs, PrimitiveTopology mode,
                          Camera camera, float partialTicks, @Nullable Vector3fc sortOrigin, boolean nearestFirst,
                          GeometryBaker baker, int quadsPerParticle, boolean parallel) {
        if (specs.isEmpty()) {
            return;
        }
        if (parallel && out instanceof PhotonBakeWork.Sink sink) {
            prepareParallelBake();
            var weight = getParticleAmount();
            sink.defer(new PhotonBakeWork.Unit() {
                @Nullable
                private ByteBufferBuilder buffer;
                @Nullable
                private MeshData mesh;

                @Override
                public int weight() {
                    return weight;
                }

                @Override
                public void generate() {
                    buffer = new ByteBufferBuilder(64 * 1024);
                    mesh = bakeMesh(buffer, mode, camera, partialTicks, sortOrigin, nearestFirst, baker,
                            quadsPerParticle);
                }

                @Override
                public void finish(List<PhotonWorldRenderState.DrawJob> into) {
                    if (mesh == null) {
                        if (buffer != null) buffer.close();
                        return;
                    }
                    addJobs(into, specs, mesh, Objects.requireNonNull(buffer));
                }

                @Override
                public void discard() {
                    if (mesh != null) mesh.close();
                    if (buffer != null) buffer.close();
                }
            });
            return;
        }
        var buffer = new ByteBufferBuilder(64 * 1024);
        MeshData mesh;
        try {
            mesh = bakeMesh(buffer, mode, camera, partialTicks, sortOrigin, nearestFirst, baker, quadsPerParticle);
        } catch (RuntimeException | Error e) {
            buffer.close();
            throw e;
        }
        if (mesh == null) {
            buffer.close();
            return;
        }
        addJobs(out, specs, mesh, buffer);
    }

    @Nullable
    private static MeshData bakeMesh(ByteBufferBuilder buffer, PrimitiveTopology mode, Camera camera,
                                     float partialTicks, @Nullable Vector3fc sortOrigin, boolean nearestFirst,
                                     GeometryBaker baker, int quadsPerParticle) {
        var builder = new BufferBuilder(buffer, mode, PhotonPipelines.PARTICLE_FORMAT);
        baker.bake(builder, camera, partialTicks);
        var mesh = builder.build();
        if (mesh != null && sortOrigin != null) {
            sortQuads(mesh, sortOrigin, quadsPerParticle, nearestFirst);
        }
        return mesh;
    }

    private static void addJobs(List<PhotonWorldRenderState.DrawJob> out, List<JobSpec> specs, MeshData mesh,
                                ByteBufferBuilder buffer) {
        for (var spec : specs) {
            out.add(new PhotonWorldRenderState.Job(spec.renderType(), mesh, buffer, spec.stage(), spec.order(),
                    spec.mask(), spec.backFacesFirst(), spec.records(), spec.portal(), spec.oit()));
        }
    }

    // ---- instanced bake (shared by the emitters' GPU-instanced groups) --------------------------

    /**
     * Fill the instance staging (plus the points staging when the variant pulls per-point data, and the
     * two additional-GPU-data records when a material on the pass reads them). Returns the instance count.
     * <p>
     * The records are fetched by {@code gl_InstanceID}, and the attribute tail lives in the instance record
     * itself, so a fill must append them per instance in the same order it writes the instances — exactly
     * where 1.21's {@code uploadInstances} did: {@code uploadAttribs} into {@code instances}, then
     * {@code uploadDataRecord}/{@code uploadCustomRecord} into their own buffers.
     */
    @FunctionalInterface
    protected interface InstanceFiller {
        int fill(FloatBuffer instances, @Nullable FloatBuffer points,
                 @Nullable FloatBuffer data, @Nullable FloatBuffer custom);
    }

    /**
     * The instanced base geometry: the shape one instance expands over. {@code indices} null = the shared
     * sequential-quad indices, which is every Photon base mesh except the ara tube ring — that one shares
     * vertices between adjacent section edges, so it ships its own index buffer rather than duplicating
     * them (a duplicated ring costs ~1.8x the vertex-shader invocations). {@code reversedIndices}: {@code indices}
     * wound the other way, for back-faces-first materials. {@code meshAttr}: a model mesh's own extra attributes,
     * when {@code hasMeshAttr}.
     */
    public record BaseMesh(GpuBuffer vertices, int indexCount,
                           @Nullable GpuBuffer indices,
                           @Nullable GpuBuffer vat, @Nullable GpuBufferSlice vatInfo,
                           @Nullable GpuBuffer reversedIndices,
                           @Nullable GpuBuffer meshAttr, boolean hasMeshAttr) {
        public static BaseMesh quads(GpuBuffer vertices, int indexCount) {
            return new BaseMesh(vertices, indexCount, null, null, null, null);
        }

        public BaseMesh(GpuBuffer vertices, int indexCount, @Nullable GpuBuffer indices,
                        @Nullable GpuBuffer reversedIndices) {
            this(vertices, indexCount, indices, null, null, reversedIndices);
        }

        public BaseMesh(GpuBuffer vertices, int indexCount, @Nullable GpuBuffer indices,
                        @Nullable GpuBuffer vat, @Nullable GpuBufferSlice vatInfo,
                        @Nullable GpuBuffer reversedIndices) {
            this(vertices, indexCount, indices, vat, vatInfo, reversedIndices, null, false);
        }

        /** This mesh posed from a baked pose table — {@code MODEL_VAT}/{@code MODEL_VAT_TANGENT}. */
        public BaseMesh withVat(@Nullable GpuBuffer vat, @Nullable GpuBufferSlice vatInfo) {
            return new BaseMesh(vertices, indexCount, indices, vat, vatInfo, reversedIndices, meshAttr, hasMeshAttr);
        }

        /**
         * A model mesh's own extra attributes ({@code PhotonMeshAttr}), bound where a material reads them;
         * {@code real} false = none, and the program reads the defaults ({@code PhotonHasMeshAttr}).
         */
        public BaseMesh withMeshAttr(@Nullable GpuBuffer meshAttr, boolean real) {
            return new BaseMesh(vertices, indexCount, indices, vat, vatInfo, reversedIndices, meshAttr,
                    real && meshAttr != null);
        }
    }

    /** What the {@code PHOTON_VAT} vertex stage fetches to build its per-particle phase — the
     *  per-particle random and the particle's own t, out of {@code PhotonData} slot 0. MIRRORED FROM
     *  the PHOTON_VAT block of {@code particle.glsl}. */
    private static final long VAT_PHASE_CHANNELS = PhotonGpuChannels.maskOf(
            PhotonGpuChannels.Kind.TILE_MODEL,
            List.of("addition_gpu_data.random", "addition_gpu_data.t"));

    /** Bake scratch, grown on demand and never shrunk: the thread's own, as the bake runs on workers too. */
    private static final class BakeScratch {
        FloatBuffer instances;
        FloatBuffer points;
        FloatBuffer data;
        FloatBuffer custom;
        @Nullable
        ByteBuffer quads;
    }

    private static final ThreadLocal<BakeScratch> SCRATCH = ThreadLocal.withInitial(BakeScratch::new);

    private static FloatBuffer staging(@Nullable FloatBuffer current, int floats) {
        if (current == null || current.capacity() < floats) {
            current = BufferUtils.createFloatBuffer(Math.max(floats,
                    current == null ? 10000 : current.capacity() * 2));
        }
        current.clear();
        return current;
    }

    /** Direct scratch for {@link #sortQuads}'s permutation (direct so it can be memCopy'd). */
    private static ByteBuffer quadScratch(int bytes) {
        var scratch = SCRATCH.get();
        var current = scratch.quads;
        if (current == null || current.capacity() < bytes) {
            current = BufferUtils.createByteBuffer(Math.max(bytes,
                    current == null ? 64 * 1024 : current.capacity() * 2));
            scratch.quads = current;
        }
        return current;
    }

    /**
     * Union of the additional-data channels the pass's materials read — fed into
     * {@code AdditionalGPUDataSetting.setMaterialMask} so an instanced pass auto-enables whatever they need
     * (hand-written shader materials toggle channels manually instead). Any material may ask
     * ({@link IMaterial#getUsedChannelMask}): a shader graph through its nodes, a KilaMaterial through its drivers.
     * 1.21 parity: {@code PhotonFXRenderPass.materialChannelMask}.
     */
    static long materialChannelMask(List<MaterialSetting> materials) {
        var mask = 0L;
        for (var materialSetting : materials) {
            mask |= materialSetting.getMaterial().getUsedChannelMask();
        }
        return mask;
    }

    /** Whether any material on the pass reads user custom data — 1.21 parity:
     *  {@code PhotonFXRenderPass.materialsUseCustomData}. */
    static boolean materialsUseCustomData(List<MaterialSetting> materials) {
        for (var materialSetting : materials) {
            if (materialSetting.getMaterial().usesCustomData()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a staged record buffer holds exactly one record per instance. The shader fetches it by
     * {@code gl_InstanceID * texels + slot}, so ONE missing or extra record silently misaligns every
     * instance after it — a fill that doesn't write a record per instance drops the buffer instead
     * (the accessors then read whatever the unbound sampler gives, which is 0, not garbage geometry).
     */
    private static boolean recordsComplete(@Nullable FloatBuffer records, int instanceCount,
                                           int texelsPerInstance, String name) {
        if (records == null) {
            return false;
        }
        var expected = instanceCount * texelsPerInstance * 4;
        if (records.position() == expected) {
            return true;
        }
        Photon.LOGGER.warn("{} staged {} floats for {} instances (expected {}) — skipping the upload",
                name, records.position(), instanceCount, expected);
        return false;
    }

    /**
     * The instance order for a distance sort, or null when this group draws in emit order (or its fill already
     * ordered the particles — {@code selfSorted}). The instanced twin of the CPU path's {@link #sortQuads}: instead
     * of permuting vertices it permutes whole instance records (see {@code PhotonUploads.stageRecords(..., order, ...)}),
     * so one instanced draw blends in order internally. Far-to-near, or near-to-far for the {@code *_REVERSE} modes.
     * <p>
     * Only variants with {@link PhotonPipelines.InstancedVariant#positionAtRecordHead} qualify — the
     * key is read straight out of the staged record's first three floats, which is also why this needs
     * no per-variant unpacking. Cross-emitter ordering stays with the frame's {@link PhotonDrawOrder}.
     */
    @Nullable
    private static int[] instanceDrawOrder(PhotonPipelines.InstancedVariant variant,
                                           PhotonInstanceLayouts.Layout layout,
                                           Camera camera, RendererSetting.Runtime renderer,
                                           Vector3f positionOffset, int count, boolean selfSorted,
                                           FloatBuffer records) {
        if (count < 2 || selfSorted || !variant.positionAtRecordHead) {
            return null;
        }
        // The eye in the space the records were written in. Tile/model write render-origin-relative
        // with a zero positionOffset; beam writes EYE-relative and carries the eye→origin delta as
        // its offset — so eye = sortEye - positionOffset covers both (0 in the eye-relative case).
        var eye = PhotonCameraUtils.facingEye(camera)
                .sub(PhotonCameraUtils.renderOrigin(camera))
                .sub(positionOffset);
        var sortMode = renderer.getVertexSortingMode();
        var sortOrigin = sortMode.sortOrigin(eye);
        if (sortOrigin == null) {
            return null;
        }
        var stride = layout.strideFloats();
        var keys = PhotonDistanceSort.keys(count);
        for (int i = 0; i < count; i++) {
            var base = i * stride;
            keys[i] = sortOrigin.distanceSquared(records.get(base), records.get(base + 1), records.get(base + 2));
        }
        return PhotonDistanceSort.order(count, sortMode.nearestFirst());
    }

    /**
     * What a tile or model group adds to an instanced bake.
     *
     * @param uvAnimMask    the UV channels a texture sheet drives across the group ({@code PhotonUvAnimMask})
     * @param extraChannels records the group needs whatever its materials ask for — the sheet's frame for a model
     *                      whose UV0 it remaps
     * @param selfSorted    the fill already wrote the particles in draw order (a sort mode that orders particles
     *                      itself), so no distance permutation follows
     * @param customRecord  upload the custom-data record whatever the materials ask for — a pose table whose phase
     *                      the first stream drives
     */
    public record InstancedOptions(int uvAnimMask, long extraChannels, boolean selfSorted, boolean customRecord) {
        public static final InstancedOptions NONE = new InstancedOptions(0, 0L, false, false);
    }

    /** The resolved materials of an instanced group: each one's render type, draw info and material block. */
    private record InstancedMaterials(List<RenderType> renderTypes, List<PhotonRenderTypes.PhotonDrawInfo> infos,
                                      List<GpuBufferSlice> slices) {
    }

    /**
     * One instanced group's streams for the frame, drawn as one or more ranges ({@link #addMaterialJob}). {@code count}
     * 0 = nothing alive. {@code geometry}: the records it uploaded, which are exactly what its pipelines declare.
     * {@code instances}: its instance records staged for the resolve ({@link PhotonUploads#stageRecords}), which uploads
     * them once however many draws read a range of them.
     */
    private record StagedInstances(@Nullable PhotonPipelines.InstancedGeometryKey geometry, int count,
                                   @Nullable ByteBuffer instances, @Nullable GpuBuffer points,
                                   @Nullable GpuBuffer data, @Nullable GpuBuffer custom) {
        static final StagedInstances EMPTY = new StagedInstances(null, 0, null, null, null, null);

        PhotonInstanceLayouts.Layout layout() {
            return Objects.requireNonNull(geometry).layout();
        }
    }

    /**
     * Extract one geometry group as instanced draws (one {@code InstancedJob} per material, one
     * shared instance/point buffer). Returns false when any material can't take the shared
     * instanced vertex stage — the caller then falls back to the CPU bake so every material
     * renders consistently.
     */
    protected final boolean bakeInstancedGroup(PhotonViewSettings settings,
                                               List<PhotonWorldRenderState.DrawJob> out,
                                               Camera camera,
                                               RendererSetting.Runtime renderer,
                                               AdditionalGPUDataSetting setting,
                                               PhotonPipelines.InstancedVariant variant,
                                               BaseMesh mesh,
                                               int instanceFloatCapacity, int pointFloatCapacity,
                                               Vector3f positionOffset,
                                               InstanceFiller filler) {
        return bakeInstancedGroup(settings, out, camera, renderer, setting, variant, mesh, instanceFloatCapacity,
                pointFloatCapacity, positionOffset, filler, InstancedOptions.NONE, false);
    }

    protected final boolean bakeInstancedGroup(PhotonViewSettings settings,
                                               List<PhotonWorldRenderState.DrawJob> out,
                                               Camera camera,
                                               RendererSetting.Runtime renderer,
                                               AdditionalGPUDataSetting setting,
                                               PhotonPipelines.InstancedVariant variant,
                                               BaseMesh mesh,
                                               int instanceFloatCapacity, int pointFloatCapacity,
                                               Vector3f positionOffset,
                                               InstanceFiller filler, InstancedOptions options) {
        return bakeInstancedGroup(settings, out, camera, renderer, setting, variant, mesh, instanceFloatCapacity,
                pointFloatCapacity, positionOffset, filler, options, false);
    }

    /**
     * As above; {@code parallel}: the filler may run on a worker thread ({@link PhotonBakeWork.Unit#generate}), when
     * {@code out} lets it and the group stages nothing but its instance records.
     */
    protected final boolean bakeInstancedGroup(PhotonViewSettings settings,
                                               List<PhotonWorldRenderState.DrawJob> out,
                                               Camera camera,
                                               RendererSetting.Runtime renderer,
                                               AdditionalGPUDataSetting setting,
                                               PhotonPipelines.InstancedVariant variant,
                                               BaseMesh mesh,
                                               int instanceFloatCapacity, int pointFloatCapacity,
                                               Vector3f positionOffset,
                                               InstanceFiller filler, InstancedOptions options, boolean parallel) {
        var materials = instancedMaterials(renderer);
        if (materials == null) {
            return false;
        }
        var materialMask = prepareRecords(renderer, setting, variant.usesVat(), options);
        var order = drawOrder(camera, renderer);
        var info = instanceInfo(variant, setting, options.uvAnimMask(), 0, mesh);
        if (parallel && out instanceof PhotonBakeWork.Sink sink && !variant.usesPoints && materialMask == 0L
                && !setting.hasCustomRecord() && !setting.hasAttribs()) {
            // nothing but the instance records: what draws them is known before they are filled
            var layout = instanceLayout(setting, variant);
            var geometry = new PhotonPipelines.InstancedGeometryKey(variant, layout, false, false,
                    mesh.hasMeshAttr());
            var pipelines = settings.shaded() ? pipelines(materials, geometry) : List.<RenderPipeline>of();
            if (pipelines == null) {
                return false;
            }
            prepareParallelBake();
            var instanceCapacity = instanceFloatCapacity / variant.layout.strideFloats();
            sink.defer(new PhotonBakeWork.Unit() {
                private int count;
                @Nullable
                private ByteBuffer instances;

                @Override
                public int weight() {
                    return instanceCapacity;
                }

                @Override
                public void generate() {
                    var scratch = SCRATCH.get();
                    var staging = scratch.instances = staging(scratch.instances,
                            instanceCapacity * layout.strideFloats());
                    count = filler.fill(staging, null, null, null);
                    if (count > 0) {
                        staging.flip();
                        var drawOrder = instanceDrawOrder(variant, layout, camera, renderer, positionOffset, count,
                                options.selfSorted(), staging);
                        instances = PhotonUploads.stageRecords(staging, drawOrder, count, layout.strideFloats());
                    }
                }

                @Override
                public void finish(List<PhotonWorldRenderState.DrawJob> into) {
                    if (instances != null) {
                        addGroupJobs(into, settings, renderer, materials, pipelines, mesh,
                                new StagedInstances(geometry, count, instances, null, null, null), info, order,
                                positionOffset);
                    }
                }

                @Override
                public void discard() {
                    // the records are this frame's (PhotonRecordArena)
                }
            });
            return true;
        }
        var staged = stageInstances(camera, renderer, setting, variant, mesh, materialMask, instanceFloatCapacity,
                pointFloatCapacity, positionOffset, filler, options.selfSorted());
        if (staged == null) {
            return false;
        }
        if (staged.count() == 0) {
            return true; // nothing alive — matches the CPU path's empty bake
        }
        // a material deriving its own instanced program may fail to compile one: then the group draws on the CPU
        var pipelines = settings.shaded() ? pipelines(materials, staged.geometry()) : List.<RenderPipeline>of();
        if (pipelines == null) {
            return false;
        }
        addGroupJobs(out, settings, renderer, materials, pipelines, mesh, staged, info, order, positionOffset);
        return true;
    }

    /** One job per material over all of {@code group}'s records, and the editor's wireframe. */
    private static void addGroupJobs(List<PhotonWorldRenderState.DrawJob> out, PhotonViewSettings settings,
                                     RendererSetting.Runtime renderer, InstancedMaterials materials,
                                     List<RenderPipeline> pipelines, BaseMesh mesh, StagedInstances group,
                                     @Nullable GpuBufferSlice info, PhotonDrawOrder order, Vector3f positionOffset) {
        if (settings.shaded()) {
            for (int m = 0; m < materials.infos().size(); m++) {
                addMaterialJob(out, renderer, materials, m, pipelines.get(m), mesh, group, 0, group.count(), info,
                        order, positionOffset);
            }
        }
        if (settings.wireframe()) {
            addWireframeJob(out, mesh, group, 0, group.count(), info, positionOffset);
        }
    }

    /** One sub-mesh of a multi-mesh group: its variant, base mesh and fill. */
    public record SubMesh(PhotonPipelines.InstancedVariant variant, BaseMesh mesh, int instanceFloatCapacity,
                          InstanceFiller filler) {
    }

    /**
     * A multi-mesh model group: each sub-mesh fills and uploads its own particles once ({@code subMeshes[m]}, null
     * when it has none or nothing to draw with), then {@code runs} — (sub-mesh, first, count) triples — say what to
     * draw, in order, for each material. Unsorted that is one range per sub-mesh; sorted, one per run of
     * consecutive same-mesh particles of the sorted order, which is what keeps the order across sub-meshes. The
     * fills already wrote the sorted order, so no distance permutation follows. A range draws its slice of the
     * sub-mesh's instance stream, and reads its records from {@code PhotonInstanceBase} on. False = draw on the CPU.
     */
    protected final boolean bakeInstancedMultiMesh(PhotonViewSettings settings,
                                                   List<PhotonWorldRenderState.DrawJob> out,
                                                   Camera camera,
                                                   RendererSetting.Runtime renderer,
                                                   AdditionalGPUDataSetting setting,
                                                   @Nullable SubMesh[] subMeshes, int[] runs,
                                                   int[] uvAnimMasks, InstancedOptions options) {
        var anyMesh = false;
        var anyVat = false;
        for (var sub : subMeshes) {
            if (sub == null) continue;
            anyMesh = true;
            anyVat |= sub.variant().usesVat();
        }
        if (!anyMesh) {
            return true;
        }
        var materials = instancedMaterials(renderer);
        if (materials == null) {
            return false;
        }
        // one record layout for every sub-mesh: a mask that changed per sub-mesh would relayout every draw
        var materialMask = prepareRecords(renderer, setting, anyVat, options);
        var order = drawOrder(camera, renderer);
        var staged = new StagedInstances[subMeshes.length];
        @SuppressWarnings("unchecked")
        List<RenderPipeline>[] pipelines = new List[subMeshes.length];
        for (int m = 0; m < subMeshes.length; m++) {
            var sub = subMeshes[m];
            if (sub == null) continue;
            staged[m] = stageInstances(camera, renderer, setting, sub.variant(), sub.mesh(), materialMask,
                    sub.instanceFloatCapacity(), 0, NO_OFFSET, sub.filler(), true);
            if (staged[m] == null) {
                return false; // a pose table without its records: the whole group goes to the CPU, consistently
            }
            if (staged[m].count() == 0 || !settings.shaded()) continue;
            pipelines[m] = pipelines(materials, staged[m].geometry());
            if (pipelines[m] == null) {
                return false;
            }
        }
        if (settings.shaded()) {
            for (int material = 0; material < materials.infos().size(); material++) {
                for (int r = 0; r + 2 < runs.length; r += 3) {
                    int m = runs[r];
                    var sub = subMeshes[m];
                    var group = staged[m];
                    if (sub == null || group == null || group.count() == 0) continue;
                    int first = runs[r + 1], count = Math.min(runs[r + 2], group.count() - first);
                    if (count <= 0) continue;
                    var info = instanceInfo(sub.variant(), setting, uvAnimMasks[m], first, sub.mesh());
                    addMaterialJob(out, renderer, materials, material, pipelines[m].get(material),
                            sub.mesh(), group, first, count, info, order, NO_OFFSET);
                }
            }
        }
        if (settings.wireframe()) {
            for (int m = 0; m < subMeshes.length; m++) {
                var sub = subMeshes[m];
                var group = staged[m];
                if (sub == null || group == null || group.count() == 0) continue;
                addWireframeJob(out, sub.mesh(), group, 0, group.count(),
                        instanceInfo(sub.variant(), setting, uvAnimMasks[m], 0, sub.mesh()), NO_OFFSET);
            }
        }
        return true;
    }

    private static final Vector3f NO_OFFSET = new Vector3f();

    /**
     * Every material's render type, draw info and block, or null when one of them can't take an instanced vertex
     * stage at all — the group then draws on the CPU, so every material renders consistently.
     */
    @Nullable
    private static InstancedMaterials instancedMaterials(RendererSetting.Runtime renderer) {
        var renderTypes = new ArrayList<RenderType>();
        var infos = new ArrayList<PhotonRenderTypes.PhotonDrawInfo>();
        var slices = new ArrayList<GpuBufferSlice>();
        for (var materialSetting : renderer.getMaterials()) {
            var renderType = renderTypeOf(renderer, materialSetting, PrimitiveTopology.QUADS);
            if (renderType == null) {
                return null;
            }
            var info = PhotonRenderTypes.drawInfo(renderType);
            if (info == null || info.instanced() == null) {
                return null;
            }
            renderTypes.add(renderType);
            infos.add(info);
            var slice = PhotonMaterialUniforms.sliceFor(renderType);
            // custom-shader types carry no material block — bind the default (vertex stage only)
            slices.add(slice != null ? slice
                    : PhotonMaterialUniforms.sliceFor(PhotonMaterialUniforms.Values.DEFAULT));
        }
        return new InstancedMaterials(renderTypes, infos, slices);
    }

    /**
     * Each material's pipeline over {@code geometry}, or null when one fails to compile — a material deriving its own
     * instanced program may not manage one.
     */
    @Nullable
    private static List<RenderPipeline> pipelines(InstancedMaterials materials,
                                                  PhotonPipelines.InstancedGeometryKey geometry) {
        var pipelines = new ArrayList<RenderPipeline>(materials.infos().size());
        for (var info : materials.infos()) {
            var pipeline = instancedPipeline(info, geometry);
            if (pipeline == null) {
                return null;
            }
            pipelines.add(pipeline);
        }
        return pipelines;
    }

    /**
     * Decide which records the group uploads; returns the channel mask that asks for {@code PhotonData}.
     * <p>
     * A material reads whatever channels it asks for, with no emitter toggle declaring them, so the pass
     * auto-enables their union (1.21 {@code PhotonFXRenderPass.drawInstanced} does exactly this, after the path is
     * already decided; it is not part of choosing GPU vs CPU). A VAT draw reads the random and t out of the same
     * records whether or not any material asked for them.
     */
    private static long prepareRecords(RendererSetting.Runtime renderer, AdditionalGPUDataSetting setting,
                                       boolean vat, InstancedOptions options) {
        var materialMask = materialChannelMask(renderer.getMaterials()) | options.extraChannels()
                | (vat ? VAT_PHASE_CHANNELS : 0L);
        setting.setMaterialMask(materialMask);
        setting.setCustomDataMaterialUsed(materialsUseCustomData(renderer.getMaterials()) || options.customRecord());
        return materialMask;
    }

    /**
     * Fill, order and stage one instanced group's streams for this frame: records staged in the frame's arena and
     * leased texel buffers, so several groups of one emitter, or one emitter baked for two views, never share one.
     * Null when the group can't draw instanced after all — a pose table whose records did not line up.
     */
    @Nullable
    private StagedInstances stageInstances(Camera camera, RendererSetting.Runtime renderer,
                                           AdditionalGPUDataSetting setting,
                                           PhotonPipelines.InstancedVariant variant, BaseMesh mesh,
                                           long materialMask, int instanceFloatCapacity, int pointFloatCapacity,
                                           Vector3f positionOffset, InstanceFiller filler, boolean selfSorted) {
        var layout = instanceLayout(setting, variant);
        var instanceCapacity = instanceFloatCapacity / variant.layout.strideFloats();
        var scratch = SCRATCH.get();
        var instanceStaging = scratch.instances = staging(scratch.instances, instanceCapacity * layout.strideFloats());
        var points = variant.usesPoints ? (scratch.points = staging(scratch.points, pointFloatCapacity)) : null;
        var data = materialMask != 0L
                ? (scratch.data = staging(scratch.data, instanceCapacity * setting.dataTexels() * 4)) : null;
        var custom = setting.hasCustomRecord()
                ? (scratch.custom = staging(scratch.custom, instanceCapacity * setting.customDataTexels() * 4)) : null;
        var count = filler.fill(instanceStaging, points, data, custom);
        if (count == 0) {
            return StagedInstances.EMPTY;
        }
        instanceStaging.flip();
        var order = instanceDrawOrder(variant, layout, camera, renderer, positionOffset, count, selfSorted,
                instanceStaging);
        var instances = PhotonUploads.stageRecords(instanceStaging, order, count, layout.strideFloats());
        GpuBuffer pointBuffer = null;
        if (points != null) {
            // never permuted: instances of a point-using variant index into this shared block
            points.flip();
            pointBuffer = PhotonUploads.texels("PhotonPoints", points, null, 0, 0);
        }
        GpuBuffer dataBuffer = null;
        if (recordsComplete(data, count, setting.dataTexels(), "PhotonData")) {
            data.flip();
            // fetched by gl_InstanceID → must follow the instances' permutation exactly
            dataBuffer = PhotonUploads.texels("PhotonData", data, order, count, setting.dataTexels() * 4);
        }
        if (variant.usesVat() && dataBuffer == null) {
            // The phase's random and t come out of PhotonData; without them every particle would pose at the
            // clip's start. Give the group back to the CPU path, which poses from the same table via poseBaseFor.
            return null;
        }
        GpuBuffer customBuffer = null;
        if (recordsComplete(custom, count, setting.customDataTexels(), "PhotonCustomData")) {
            custom.flip();
            customBuffer = PhotonUploads.texels("PhotonCustomData", custom, order, count,
                    setting.customDataTexels() * 4);
        }
        // declare exactly the records that were uploaded, and the mesh's own attributes where it has them
        var geometry = new PhotonPipelines.InstancedGeometryKey(variant, layout, dataBuffer != null,
                customBuffer != null, mesh.hasMeshAttr());
        return new StagedInstances(geometry, count, instances, pointBuffer, dataBuffer, customBuffer);
    }

    /** The record layout of {@code variant}: the user channels ride as an attribute tail; callers size by the base stride. */
    private static PhotonInstanceLayouts.Layout instanceLayout(AdditionalGPUDataSetting setting,
                                                               PhotonPipelines.InstancedVariant variant) {
        var tail = setting.planAttribs(variant.layout.strideFloats());
        return variant.layout.withInstanceTail(tail, setting.attribFloats());
    }

    /** The {@code PhotonInstanceInfo} block of a tile/model draw starting at record {@code first}; null for the
     *  variants that read none. */
    @Nullable
    private static GpuBufferSlice instanceInfo(PhotonPipelines.InstancedVariant variant,
                                               AdditionalGPUDataSetting setting, int uvAnimMask, int first,
                                               BaseMesh mesh) {
        if (!variant.usesInstanceInfo()) {
            return null;
        }
        return PhotonInstanceUniforms.sliceFor(new PhotonInstanceUniforms.Values(
                setting.dataTexels(), uvAnimMask, first, mesh.hasMeshAttr()));
    }

    private static PhotonWorldRenderState.InstancedGeometry geometry(BaseMesh mesh, StagedInstances group,
                                                                     int first, int count, @Nullable GpuBuffer data,
                                                                     @Nullable GpuBuffer custom,
                                                                     @Nullable GpuBufferSlice instanceInfo) {
        return new PhotonWorldRenderState.InstancedGeometry(
                mesh.vertices(), mesh.indexCount(), mesh.indices(),
                Objects.requireNonNull(group.instances()), first, count, group.points(), data, custom,
                mesh.vat(), mesh.vatInfo(), mesh.reversedIndices(), instanceInfo,
                mesh.hasMeshAttr() ? mesh.meshAttr() : null);
    }

    private static void addMaterialJob(List<PhotonWorldRenderState.DrawJob> out,
                                       RendererSetting.Runtime renderer, InstancedMaterials materials, int m,
                                       RenderPipeline pipeline, BaseMesh mesh, StagedInstances group,
                                       int first, int count, @Nullable GpuBufferSlice instanceInfo,
                                       PhotonDrawOrder order, Vector3f positionOffset) {
        var info = materials.infos().get(m);
        // the CustomMask sub-pass alpha-clips against the pass's OWN texture, which is exactly
        // what this material bound as Sampler0 (1.21 hunted for a TextureMaterial to the same end)
        var mask = PhotonWorldRenderState.MaskWrite.of(renderer,
                info.bindings().textures().get("Sampler0"));
        var customUniforms = info.bindings().customUniforms();
        out.add(new PhotonWorldRenderState.InstancedJob(
                new PhotonRenderTypes.PhotonDrawInfo.Programs(pipeline), materials.renderTypes().get(m),
                geometry(mesh, group, first, count, group.data(), group.custom(), instanceInfo),
                new PhotonWorldRenderState.DrawBindings(
                        info.bindings().textures(), materials.slices().get(m),
                        customUniforms == null ? null : customUniforms.slice(),
                        info.bindings().sceneSamplers(), info.bindings().graph(),
                        info.bindings().legacyDepth(), info.bindings().binder()),
                positionOffset, renderer.effectiveStage(), order,
                Objects.requireNonNull(group.geometry()), mask,
                renderer.getMaterials().get(m).isBackFacesFirst(), PortalPart.of(renderer), renderer.mayJoinOit()));
    }

    private static void addWireframeJob(List<PhotonWorldRenderState.DrawJob> out, BaseMesh mesh,
                                        StagedInstances group, int first, int count,
                                        @Nullable GpuBufferSlice instanceInfo, Vector3f positionOffset) {
        var staged = Objects.requireNonNull(group.geometry());
        var variant = staged.variant();
        // the overlay's own shader reads no additional data — but a VAT variant's vertex stage still poses from the
        // table, so its records ride along (the phase may come from either)
        var vat = variant.usesVat();
        var custom = vat ? group.custom() : null;
        var wfGeometryKey = new PhotonPipelines.InstancedGeometryKey(variant, staged.layout(), false,
                custom != null);
        var wfKey = PhotonPipelines.ParticlePipelineKey.wireframe(PrimitiveTopology.QUADS);
        var wfPipeline = PhotonPipelines.instancedHdrParticle(wfGeometryKey, wfKey);
        out.add(new PhotonWorldRenderState.InstancedJob(
                new PhotonRenderTypes.PhotonDrawInfo.Programs(wfPipeline), wfKey,
                geometry(mesh, group, first, count, vat ? group.data() : null, custom, instanceInfo),
                new PhotonWorldRenderState.DrawBindings(
                        Map.of("Sampler0", Photon.id("textures/particle/white.png")),
                        PhotonMaterialUniforms.sliceFor(
                                new PhotonMaterialUniforms.Values(0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 0)),
                        null, List.of(),
                        null, false), // wireframe overlay draws Photon's own shader, never a graph
                positionOffset, PhotonStage.AFTER_TRANSLUCENT_PARTICLES, PhotonDrawOrder.OVERLAY,
                wfGeometryKey, null, false, null, false)); // an editor overlay is not content — no mask, no portal
    }

    /**
     * The pipeline {@code info}'s material draws with over {@code geometry}, or null when a material deriving its
     * own failed to compile it. {@code info} must have an instanced recipe. Public for the uitests' shader matrix.
     */
    @Nullable
    public static RenderPipeline instancedPipeline(PhotonRenderTypes.PhotonDrawInfo info,
                                                   PhotonPipelines.InstancedGeometryKey geometry) {
        var recipe = Objects.requireNonNull(info.instanced());
        var key = recipe.key();
        if (info.bindings().graph() != null) {
            // shader graphs compile the same generated GLSL against the instanced format + define
            return PhotonPipelines.graphShader(info.bindings().graph().compiled(), geometry, key);
        } else if (recipe.source() != null) {
            return recipe.source().pipeline(geometry, false);
        } else if (recipe.customShaderKey() != null) {
            return PhotonPipelines.instancedCustomShader(geometry, recipe.customShaderKey());
        }
        return PhotonPipelines.instancedHdrParticle(geometry, recipe.hdrFragment(), key);
    }

    // ---- preload (FXHelper.preload) --------------------------------------------------------------------------

    /**
     * Warm what the first bake of a geometry group would build on the spot: each material's render type, the pipelines
     * it is drawn with — over the CPU geometry, with the per-particle records, instanced as {@code variant}, into the
     * custom mask, and as every pass it can land in draws them ({@link #passesOf}) — and the textures they bind.
     * Pipelines compile on their first draw (shaderc on Vulkan) and a texture loads on its first bind; that is the
     * hitch this takes ahead. Derived the way {@link #bakeGroup} and {@link #bakeInstancedGroup} derive them, so what
     * is warmed is what is drawn.
     *
     * @param setting the group's additional GPU data, which decides the instanced records and attribute tail
     * @param variant the instanced variant the group draws as, or null when it never draws instanced; a group a
     *                material of which cannot draw instanced bakes on the CPU instead, as {@link #bakeInstancedGroup}
     *                hands it back
     * @param cpu     whether the group (also) bakes on the CPU: it is not instanced, or the timeline toggles that
     * @param records whether its CPU geometry carries per-particle records ({@link CpuRecordSource})
     * @param mask    whether it writes the custom mask, now or once the timeline turns that on
     */
    protected static void preloadGroup(PreloadContext context, RendererSetting.Runtime renderer,
                                       @Nullable AdditionalGPUDataSetting setting, PrimitiveTopology mode,
                                       @Nullable PhotonPipelines.InstancedVariant variant, boolean cpu,
                                       boolean records, boolean mask) {
        context.onRenderThread(() -> {
            var passes = passesOf(renderer);
            var oit = joinsOit(renderer);
            var geometry = variant == null ? null : preloadGeometry(renderer, setting, variant);
            var instanced = geometry != null && instances(renderer, geometry);
            var onCpu = cpu || !instanced;
            for (var materialSetting : renderer.getMaterials()) {
                materialSetting.getMaterial().preload(context);
                var backFacesFirst = materialSetting.isBackFacesFirst();
                if (onCpu) {
                    var info = preloadRenderType(context, renderTypeOf(renderer, materialSetting, mode));
                    if (info != null) {
                        precompile(info.programs().main(), passes, backFacesFirst, oit);
                        if (records && readsParticleRecords(materialSetting)) {
                            precompile(PhotonRenderTypes.cpuDataPipeline(info), passes, backFacesFirst, oit);
                        }
                    }
                }
                if (instanced) {
                    var info = preloadRenderType(context, renderTypeOf(renderer, materialSetting,
                            PrimitiveTopology.QUADS));
                    if (info != null) {
                        precompile(instancedPipeline(info, geometry), passes, backFacesFirst, oit);
                    }
                }
            }
            if (mask) {
                if (onCpu) precompile(PhotonPipelines.mask(null, mode));
                if (instanced) precompile(PhotonPipelines.mask(geometry, PrimitiveTopology.QUADS));
            }
        });
    }

    /** The geometry key {@link #bakeInstancedGroup} will draw the group with, as far as it can be told ahead. */
    private static PhotonPipelines.InstancedGeometryKey preloadGeometry(RendererSetting.Runtime renderer,
                                                                        @Nullable AdditionalGPUDataSetting setting,
                                                                        PhotonPipelines.InstancedVariant variant) {
        var materials = renderer.getMaterials();
        var materialMask = materialChannelMask(materials) | (variant.usesVat() ? VAT_PHASE_CHANNELS : 0L);
        if (setting == null) {
            return new PhotonPipelines.InstancedGeometryKey(variant, variant.layout, materialMask != 0L, false);
        }
        setting.setMaterialMask(materialMask);
        setting.setCustomDataMaterialUsed(materialsUseCustomData(materials));
        var tail = setting.planAttribs(variant.layout.strideFloats());
        return new PhotonPipelines.InstancedGeometryKey(variant,
                variant.layout.withInstanceTail(tail, setting.attribFloats()),
                materialMask != 0L, setting.hasCustomRecord() && variant.usesCustomData);
    }

    @Nullable
    private static RenderType renderTypeOf(RendererSetting.Runtime renderer, MaterialSetting material,
                                           PrimitiveTopology mode) {
        return renderer.isPortal() ? material.getPortalRenderType(mode) : material.getRenderType(mode);
    }

    /** Whether every material of the group takes the instanced vertex stage — {@link #bakeInstancedGroup}'s test. */
    private static boolean instances(RendererSetting.Runtime renderer, PhotonPipelines.InstancedGeometryKey geometry) {
        for (var materialSetting : renderer.getMaterials()) {
            var renderType = renderTypeOf(renderer, materialSetting, PrimitiveTopology.QUADS);
            var info = renderType == null ? null : PhotonRenderTypes.drawInfo(renderType);
            if (info == null || info.instanced() == null || instancedPipeline(info, geometry) == null) return false;
        }
        return true;
    }

    /** The draw info of a render type a material built, its textures reported; null for none or a foreign type. */
    @Nullable
    private static PhotonRenderTypes.PhotonDrawInfo preloadRenderType(PreloadContext context,
                                                                      @Nullable RenderType renderType) {
        var info = renderType == null ? null : PhotonRenderTypes.drawInfo(renderType);
        if (info != null) {
            info.bindings().textures().values().forEach(context::texture);
        }
        return info;
    }

    /**
     * Every pass {@code renderer}'s draws can be drawn in, as what each makes of their pipelines ({@link PassState}): in
     * place, and in the deferred layer when it may go there or a shader pack takes every draw there; as a portal's, the
     * form of its part — for the first group's id, which is the one a frame with one portal group opens. A portal group
     * the view holds in place ({@code PortalPass.route}) still draws in place, so a deferrable portal warms both.
     */
    private static List<PassState> passesOf(RendererSetting.Runtime renderer) {
        var passes = new ArrayList<PassState>();
        passes.add(PassState.IN_PLACE);
        if (renderer.effectiveStage() == PhotonStage.DEFERRED || IrisCompat.isUsingShaderPack()) {
            passes.add(PassState.LAYER);
        }
        var portal = PortalPart.of(renderer);
        if (portal == null) {
            return passes;
        }
        PortalStencil.preload(PhotonPipelines.HDR_FORMAT);
        var parts = new ArrayList<PassState>();
        for (var pass : passes) {
            switch (portal.role()) {
                // a visible mask draws again over what it opened
                case MASK -> parts.add(pass);
                case INSIDE -> parts.add(pass.in(PassForm.PORTAL_INSIDE, 1));
                // a content with no portal of its group open draws outside unclipped
                case OUTSIDE -> {
                    parts.add(pass.in(PassForm.PORTAL_UNCLIPPED, 0));
                    parts.add(pass.in(PassForm.PORTAL_OUTSIDE, 1));
                }
                case HIDDEN_MASK -> {
                }
            }
        }
        if (portal.role().isMask()) {
            parts.add(PassState.COVERAGE);
        }
        return parts;
    }

    /**
     * Whether a translucent group of {@code renderer} may draw through OIT variants this frame (improved transparency
     * on, no shader pack): those are what it draws with then, so they are warmed too. A portal's parts never join.
     */
    private static boolean joinsOit(RendererSetting.Runtime renderer) {
        return renderer.effectiveStage() != PhotonStage.AFTER_OPAQUE_FEATURES && renderer.mayJoinOit()
                && PortalPart.of(renderer) == null && PhotonOit.active();
    }

    /**
     * {@code pipeline} as each of {@code passes} draws it; {@code oit}: also its order-independent variants
     * ({@link PhotonOit#set}, which compiles them), built from the pipeline as authored.
     */
    private static void precompile(@Nullable RenderPipeline pipeline, List<PassState> passes,
                                   boolean backFacesFirst, boolean oit) {
        if (pipeline == null) return;
        for (var pass : passes) {
            var drawn = pass.pipeline(pipeline);
            precompile(drawn, backFacesFirst);
            precompile(StackedDistortion.fringeOf(drawn), false);
        }
        var variants = oit ? PhotonOit.set(pipeline) : null;
        if (variants != null && backFacesFirst) {
            for (var stage : OitStage.values()) {
                precompile(variants.getPipeline(stage), true);
            }
        }
    }

    private static void precompile(@Nullable RenderPipeline pipeline) {
        precompile(pipeline, false);
    }

    private static void precompile(@Nullable RenderPipeline pipeline, boolean backFacesFirst) {
        if (pipeline == null) return;
        PhotonPipelines.compile(pipeline);
        // a stacked distortion's first draw also builds the pass that bends the frame by it
        if (StackedDistortion.isStacked(pipeline)) StackedDistortion.preload();
        if (backFacesFirst) {
            var back = PhotonPipelines.reversedWinding(pipeline);
            if (back != pipeline) PhotonPipelines.compile(back);
        }
    }

    /**
     * Where this emitter's draws sit among their stage's ({@link PhotonDrawOrder}): its renderer's sorting settings,
     * the sorting groups above it, and how far it and they are from {@code camera}'s eye — depth along the view under
     * an orthographic projection, as 1.21 measured it.
     */
    protected PhotonDrawOrder drawOrder(Camera camera, RendererSetting.Runtime renderer) {
        var groups = SortingGroupObject.ancestorsOf(this);
        var eye = PhotonCameraUtils.eye(camera);
        var origin = PhotonDrawOrder.measuringOrigin(eye);
        List<Vector3fc> groupPositions = groups.isEmpty() ? List.of() : new ArrayList<>(groups.size());
        for (var group : groups) groupPositions.add(positionFrom(group, origin));
        var forward = ParticleSorter.isOrthographic(PhotonCameraUtils.projection(camera))
                ? new Vector3f(camera.forwardVector()) : null;
        return PhotonDrawOrder.of(renderer.getSortingLayer(), renderer.getOrderInLayer(), renderer.isSortByDistance(),
                renderer.getSortingFudge(), eye.subtract(origin).toVector3f(), forward, positionFrom(this, origin), groups,
                groupPositions, this);
    }

    private static Vector3f positionFrom(FXObject object, Vec3 origin) {
        var world = object.getWorldPosition(new Vector3d());
        return new Vector3f((float) (world.x - origin.x), (float) (world.y - origin.y), (float) (world.z - origin.z));
    }

    /** Whether a material reads per-particle data, which the CPU path otherwise feeds it as zeros. */
    private static boolean readsParticleRecords(MaterialSetting materialSetting) {
        var material = materialSetting.getMaterial();
        return material.getUsedChannelMask() != 0L || material.usesCustomData();
    }

    @Nullable
    private transient CpuParticleRecords cpuRecords;

    /**
     * Bake the group once more just to collect its records in vertex order, sort them with the particles, and
     * upload them. Null when they cannot be trusted to line up with the vertices — a particle that wrote a different
     * number of vertices would shift every record after it — in which case the materials read zeros, as before.
     */
    @Nullable
    private PhotonWorldRenderState.CpuRecords bakeRecords(CpuRecordSource source, List<MaterialSetting> materials,
                                                          PrimitiveTopology mode, Camera camera, float partialTicks,
                                                          @Nullable Vector3fc sortOrigin, boolean nearestFirst,
                                                          GeometryBaker baker) {
        if (mode != PrimitiveTopology.QUADS) return null;
        var setting = source.setting();
        setting.setMaterialMask(materialChannelMask(materials));
        setting.setCustomDataMaterialUsed(materialsUseCustomData(materials));
        if (cpuRecords == null) cpuRecords = new CpuParticleRecords();
        var records = cpuRecords;
        records.begin(setting, Math.max(getParticleAmount(), 16));
        var buffer = new ByteBufferBuilder(64 * 1024);
        try {
            source.collect().accept(records);
            var builder = new BufferBuilder(buffer, mode, PhotonPipelines.PARTICLE_FORMAT);
            baker.bake(builder, camera, partialTicks);
            source.collect().accept(null);
            records.end();
            try (var mesh = builder.build()) {
                int particles = records.count();
                int verts = records.vertsPerParticle();
                if (mesh == null || particles == 0 || verts % 4 != 0
                        || mesh.drawState().vertexCount() != particles * verts) {
                    return null;
                }
                if (sortOrigin != null) {
                    var order = sortQuads(mesh, sortOrigin, verts / 4, nearestFirst);
                    if (order != null) records.permute(order, particles);
                }
            }
        } finally {
            source.collect().accept(null);
            buffer.close();
        }
        // whole-buffer texel binds: leased for the frame, so a second view's bake gets buffers of its own
        var dataRecords = records.data();
        var data = dataRecords == null ? null : PhotonUploads.texels("PhotonData", dataRecords, null, 0, 0);
        var customRecords = records.custom();
        var custom = customRecords == null ? null : PhotonUploads.texels("PhotonCustomData", customRecords, null, 0, 0);
        if (data == null && custom == null) return null;
        return new PhotonWorldRenderState.CpuRecords(null, data, custom, records.vertsPerParticle(),
                records.dataTexels(), records.uvAnimMask());
    }

    /**
     * Reorder the baked quads far-to-near (near-to-far for the {@code *_REVERSE} modes) in place,
     * {@code quadsPerGroup} at a time (a whole particle when CPU records index by vertex; they move by the returned
     * order). Vertices move rather than indices, so adjacent jobs still
     * merge into one draw. QUADS only. Null when nothing was reordered.
     */
    @Nullable
    private static int[] sortQuads(MeshData mesh, Vector3fc sortOrigin, int quadsPerGroup, boolean nearestFirst) {
        var drawState = mesh.drawState();
        if (drawState.primitiveTopology() != PrimitiveTopology.QUADS || quadsPerGroup < 1) {
            return null;
        }
        var stride = drawState.format().getVertexSize();
        var groupVertices = 4 * quadsPerGroup;
        var groups = drawState.vertexCount() / groupVertices;
        if (groups < 2) {
            return null;
        }
        var vertices = mesh.vertexBuffer();
        var keys = PhotonDistanceSort.keys(groups);
        for (int group = 0; group < groups; group++) {
            var base = group * groupVertices * stride;
            float x = 0, y = 0, z = 0;
            for (int v = 0; v < groupVertices; v++) {
                var offset = base + v * stride;
                x += vertices.getFloat(offset);
                y += vertices.getFloat(offset + Float.BYTES);
                z += vertices.getFloat(offset + 2 * Float.BYTES);
            }
            float inverse = 1f / groupVertices;
            keys[group] = sortOrigin.distanceSquared(x * inverse, y * inverse, z * inverse);
        }
        var order = PhotonDistanceSort.order(groups, nearestFirst);
        var groupBytes = groupVertices * stride;
        var totalBytes = groups * groupBytes;
        // memAddress0 = the buffer's base, matching the absolute indexing used for the centroids above
        var source = MemoryUtil.memAddress0(vertices);
        var destination = MemoryUtil.memAddress0(quadScratch(totalBytes));
        for (int i = 0; i < groups; i++) {
            MemoryUtil.memCopy(source + (long) order[i] * groupBytes,
                    destination + (long) i * groupBytes, groupBytes);
        }
        MemoryUtil.memCopy(destination, source, totalBytes);
        return order;
    }

    /** Write this emitter's camera-relative vertices for one material batch (the default group). */
    protected abstract void bakeGeometry(VertexConsumer geometry, Camera camera, float partialTicks);
}
