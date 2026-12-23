package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.lowdraglib2.utils.Vector3fHelper;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.render.PhotonWorldRenderState;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.ColorBytes;
import com.lowdragmc.photon.client.gameobject.emitter.data.AdditionalGPUDataSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RotationOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.VertexAnimation;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.skin.VertexAnimationBake;
import com.lowdragmc.photon.client.gameobject.emitter.particle.FacingMode;
import com.lowdragmc.photon.client.gameobject.emitter.particle.FacingOrientationHelper;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRuntime;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.render.PhotonReversedIndices;
import com.lowdragmc.photon.client.render.PhotonCameraUtils;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * Renders {@link TileParticle}s: the single entry point for both the CPU vertex path
 * ({@link #renderQueue}) and the GPU-instanced path ({@link #fillInstances} /
 * {@link #fillInstancesModel} + {@link #modelBuffers}, laid out by {@code PhotonInstanceLayouts}).
 * Both paths share the same billboard/stretched/model orientation math, so they stay visually
 * identical by construction. The particle itself only holds data and simulation.
 * <p>
 * Vertices are written relative to the render origin ({@code camera.position()}), which is ZERO in an editor
 * scene; everything that depends on where the viewer is — stretching, Max Particle Size, sorting — measures from
 * the true eye ({@link PhotonCameraUtils#facingEye}). In the world the two are the same point.
 */
@ParametersAreNonnullByDefault
public class TileParticleRenderer {
    /** {@code iRot.w} of an instance that carries its quad as two axes — MIRRORED BY photon_explicitAxes(). */
    public static final float AXES_MARKER = 2f;

    /** The renderer runtime this pass draws with (slot-or-config per field): the config's default runtime
     *  for the shared pass, or a per-emitter overriding runtime for an override pass. */
    private final ParticleRendererSetting.Runtime renderer;
    /** The emitter's additional GPU data: a VAT phase can be driven by its first custom-data stream. */
    private final AdditionalGPUDataSetting gpuData;
    private final ParticleSorter particleSorter = new ParticleSorter();

    /** Set while a bake collects per-particle records alongside the vertices. */
    @Nullable
    private CpuParticleRecords activeRecords;
    /** Set while a bake writes geometry that is drawn with records collected by another bake of the same particles. */
    private boolean linedUp;

    /** Per-frame camera state read by every billboard of a queue; see {@link #beginFrame}. */
    private float frameM00;
    private boolean frameOrthographic;
    private final Vector3f frameForward = new Vector3f();
    private final Vector3f frameUp = new Vector3f();
    /** The eye relative to the render origin: zero in the world, the scene eye in an editor scene. */
    private final Vector3f frameEye = new Vector3f();
    private Vec3 frameOrigin = Vec3.ZERO;
    private float frameMaxParticleSize;
    private final BillboardQuad quad = new BillboardQuad();
    private final Vector3f quadNormal = new Vector3f();
    private final Vector3f stretchVelocity = new Vector3f();
    /** The camera's velocity this frame, sampled at the first particle that asks. */
    private final Vector3f frameCameraVelocity = new Vector3f();
    private boolean frameCameraVelocitySampled;
    private final Vector3f relative = new Vector3f();
    private final Vector3f scaledAxis = new Vector3f();
    private final float[] uvFrame = new float[9];
    /** The simulation space of the emitter the previous particle came from: a queue holds runs of one emitter. */
    @Nullable
    private IParticleEmitter spaceEmitter;
    @Nullable
    private Matrix4f spaceTransform;
    private final Vector3f spaceScale = new Vector3f();
    // the render origin in the FX space of the emitter the previous particle came from
    private double spaceOriginX, spaceOriginY, spaceOriginZ;
    private final Vector3f particleRotation = new Vector3f();
    private final Vector3f particleSize = new Vector3f();
    private final Vector4f particleColor = new Vector4f();
    private final Vector4f particleUvs = new Vector4f();
    private final Matrix4f modelTransform = new Matrix4f();
    private final Matrix3f modelNormal = new Matrix3f();
    /** The last particle's render-relative position, where its multi-mesh padding goes; see {@link #drawCpu}. */
    private final Vector3f padPoint = new Vector3f();

    public TileParticleRenderer(ParticleRendererSetting.Runtime renderer, AdditionalGPUDataSetting gpuData) {
        this.renderer = renderer;
        this.gpuData = gpuData;
        // a world FX drops its emitters without destroying them, and a GPU buffer outlives the object that dropped it
        AutoCloseCleaner.registerRenderThread(this, closer(modelBuffers));
    }

    private void beginFrame(Camera camera) {
        var projection = PhotonCameraUtils.projection(camera);
        frameM00 = projection.m00();
        frameOrthographic = ParticleSorter.isOrthographic(projection);
        frameForward.set(camera.forwardVector());
        frameUp.set(camera.upVector());
        frameOrigin = camera.position();
        frameEye.set(PhotonCameraUtils.facingEye(camera)).sub(PhotonCameraUtils.renderOrigin(camera));
        frameMaxParticleSize = renderer.getMaxParticleSize();
        frameCameraVelocitySampled = false;
        spaceEmitter = null;
    }

    private Vector3f frameCameraVelocity(Camera camera) {
        if (!frameCameraVelocitySampled) {
            CameraMotion.velocity(camera, frameCameraVelocity);
            frameCameraVelocitySampled = true;
        }
        return frameCameraVelocity;
    }

    private void resolveSpace(TileParticle particle) {
        var emitter = particle.getEmitter();
        if (emitter != spaceEmitter || spaceTransform == null) {
            spaceTransform = particle.getSpaceToFx();
            spaceScale.set(particle.getSpaceScale());
            spaceOriginX = frameOrigin.x - emitter.fxOriginX();
            spaceOriginY = frameOrigin.y - emitter.fxOriginY();
            spaceOriginZ = frameOrigin.z - emitter.fxOriginZ();
            spaceEmitter = emitter;
        }
    }

    /** A remembered emitter would otherwise stay reachable for as long as this renderer is not drawn again. */
    private void releaseSpace() {
        spaceEmitter = null;
        spaceTransform = null;
    }

    // ---------------------------------------------------------------------
    // CPU path
    // ---------------------------------------------------------------------

    /**
     * Write one queue's quads. A sort mode that orders particles ({@code SortMode.ordersParticles}) is applied here,
     * before the vertices exist; plain distance is left to the bake's per-quad sort.
     */
    public void renderQueue(VertexConsumer buffer, Collection<IParticle> particles, Camera camera, float partialTicks) {
        if (renderer.getRenderMode() == ParticleRendererSetting.Mode.None) {
            return;
        }
        beginFrame(camera);
        ModelPass model = null;
        ModelPass[] multiModels = null;
        MultiMeshModelSource multiSource = null;
        int primitives = 1;
        if (renderer.getRenderMode() == ParticleRendererSetting.Mode.Model) {
            var source = renderer.getModelSource();
            var multi = source.asMultiMesh();
            if (multi != null && multi.meshCount() > 1) {
                multiSource = multi;
                multiModels = new ModelPass[multi.meshCount()];
                for (int i = 0; i < multiModels.length; i++) {
                    var sub = multi.meshAt(i);
                    notifyDynamicMesh(sub);
                    multiModels[i] = modelPassFor(sub);
                    primitives = Math.max(primitives, primitiveCount(multiModels[i].mesh()));
                }
            } else {
                notifyDynamicMesh(source);
                model = modelPassFor(source);
                primitives = primitiveCount(model.mesh());
            }
        }
        var records = activeRecords;
        // ⚠️ records are found by vertex / verts-per-particle, so every particle of a multi-mesh queue is padded
        // with degenerate quads to the largest sub-mesh — both in the bake collecting the records and in every bake
        // drawn with them
        int padTo = multiModels != null && (records != null || linedUp) ? primitives : 0;
        if (records != null) {
            records.setVertsPerParticle(4 * primitives);
        }
        int uvMask = 0;
        if (renderer.getVertexSortingMode().ordersParticles()) {
            int sortedCount = particleSorter.sort(particles, renderer.getVertexSortingMode(), camera, partialTicks,
                    frameOrthographic);
            try {
                for (int i = 0; i < sortedCount; i++) {
                    var tile = particleSorter.get(i);
                    var pass = multiModels != null ? multiModels[pickMesh(multiSource, tile)] : model;
                    uvMask |= drawCpu(buffer, tile, camera, partialTicks, pass, padTo, records);
                }
            } finally {
                particleSorter.releaseReferences();
            }
        } else {
            for (var particle : particles) {
                if (particle instanceof TileParticle tile && tile.getDelay() <= 0) {
                    var pass = multiModels != null ? multiModels[pickMesh(multiSource, tile)] : model;
                    uvMask |= drawCpu(buffer, tile, camera, partialTicks, pass, padTo, records);
                }
            }
        }
        releaseSpace();
        if (records != null) {
            // a bake may hold several queues: the mask covers them all
            records.setUvAnimMask(records.uvAnimMask() | uvMask);
        }
    }

    private static int pickMesh(MultiMeshModelSource multi, TileParticle tile) {
        return Math.clamp(multi.pickMeshIndex(tile), 0, multi.meshCount() - 1);
    }

    /** Returns the UV0 bit of the particle's sheet mask when records are written, for photon_next_uv. */
    private int drawCpu(VertexConsumer buffer, TileParticle tile, Camera camera, float partialTicks,
                        @Nullable ModelPass pass, int padTo, @Nullable CpuParticleRecords records) {
        int emitted = renderParticle(buffer, tile, camera, partialTicks, pass);
        // degenerate quads AT the particle: the bake's distance sort keys a particle by the centroid of all
        // its vertices, which padding at the render origin would drag towards the camera
        for (int i = emitted; i < padTo; i++) {
            for (int v = 0; v < 4; v++) {
                buffer.addVertex(padPoint.x, padPoint.y, padPoint.z).setUv(0, 0).setColor(0, 0, 0, 0).setLight(0)
                        .setNormal(0, 0, 1);
            }
        }
        if (records == null) return 0;
        records.write(tile, camera, partialTicks);
        var uvAnimation = tile.getRuntime().uvAnimation;
        if (pass == null) return uvAnimation.uvChannelMask(false) & 1;
        return pass.uvAnim() ? uvAnimation.uvChannelMask(true) & 1 : 0;
    }

    /**
     * Collect per-particle records during the next {@link #renderQueue}s, for a {@code PHOTON_CPU_DATA} draw; null
     * stops. The caller owns the records and uploads them — see {@code Emitter.bakeGroup}.
     */
    public void setCpuRecords(@Nullable CpuParticleRecords records) {
        activeRecords = records;
    }

    /** While on, the next {@link #renderQueue}s lay out every particle as a records bake does, without collecting. */
    public void setLinedUp(boolean linedUp) {
        this.linedUp = linedUp;
    }

    /** ⚠️ MIRRORS the primitive walk in {@link #renderParticle}: four vertices per emitted primitive. */
    private static int primitiveCount(PhotonMesh mesh) {
        int primitives = 0;
        int triangle = 0;
        while (triangle < mesh.triangleCount()) {
            triangle += mesh.quadPaired(triangle) ? 2 : 1;
            primitives++;
        }
        return primitives;
    }

    /**
     * What the model branch needs that does not vary per particle. Resolving it per particle costs a mesh
     * cache lookup each time — and for an animated source a pose lookup and a clip-by-name scan.
     *
     * @param table  the baked poses, or null to draw {@code mesh}'s own geometry
     * @param uvAnim whether a texture sheet may remap UV0: not over block-atlas UVs, which are no 0..1 square
     */
    private record ModelPass(PhotonMesh mesh, boolean remapUV, boolean shade, Vector3f pivot,
                             @Nullable VertexAnimation animation, @Nullable float[] table, boolean uvAnim) {
    }

    private ModelPass modelPassFor(IModelSource source) {
        var mesh = source.getMesh();
        var animation = vertexAnimationFor(source, mesh);
        return new ModelPass(mesh,
                source.hasAtlasUV() && !renderer.isUseBlockUV() && mesh.spriteBounds().length > 0,
                renderer.isShade(), resolvedModelPivot(mesh),
                animation, animation == null ? null : animation.table(),
                !blockAtlasUV(source));
    }

    private boolean blockAtlasUV(IModelSource source) {
        return source.hasAtlasUV() && renderer.isUseBlockUV();
    }

    /** The model pivot, in model units — or, normalized, in shares of the mesh's own bounds. */
    private Vector3f resolvedModelPivot(PhotonMesh mesh) {
        var raw = renderer.getModelPivot();
        if (!renderer.isNormalizeModelPivot() || (raw.x == 0f && raw.y == 0f && raw.z == 0f)) {
            return raw;
        }
        var ext = mesh.boundsSize();
        return new Vector3f(raw.x * ext.x, raw.y * ext.y, raw.z * ext.z);
    }

    /** @return the primitives (quads) written */
    private int renderParticle(@Nonnull VertexConsumer buffer, TileParticle particle, Camera camera,
                               float partialTicks, @Nullable ModelPass model) {
        resolveSpace(particle);
        var localPos = particle.getRawSimPos(partialTicks, relative).mulPosition(spaceTransform);
        var x = (float) (localPos.x - spaceOriginX);
        var y = (float) (localPos.y - spaceOriginY);
        var z = (float) (localPos.z - spaceOriginZ);
        padPoint.set(x, y, z);

        var color = particle.getRealColor(partialTicks, particleColor);
        var r = vertexColor(color.x());
        var g = vertexColor(color.y());
        var b = vertexColor(color.z());
        int alpha = ColorBytes.vertex(color.w());

        var light = particle.getRealLight(partialTicks);
        var rotation = particle.getRealRotation(partialTicks, particleRotation);
        var renderMode = renderer.getRenderMode();
        var size = particle.getRealSize(partialTicks, particleSize);

        if (model != null) { // non-null exactly in Model mode; see renderQueue
            // mesh positions are already in centered model space (PhotonMesh convention)
            var transform = modelTransform.identity().translate(x, y, z)
                    .rotate(computeModelQuaternion(particle, rotation, camera, partialTicks))
                    .scale(size.mul(spaceScale));
            var mesh = model.mesh();
            // ⚠️ A baked pose table is not only the instanced path's business: GPU instancing is off by
            // default, and without this a per-particle-phase model drew its rest pose and never moved.
            int poseBase = poseBaseFor(model.animation(), particle, partialTicks);
            var table = poseBase < 0 ? null : model.table();
            var modelUvRect = model.uvAnim() && (particle.getRuntime().uvAnimation.uvChannelMask(true) & 1) != 0
                    ? particle.getRealUVs(partialTicks, particleUvs) : null;
            // the normal matrix depends on the particle, not the face — it used to be rebuilt per quad
            var normalMat = transform.normal(modelNormal);
            var indices = mesh.indices();
            int triangle = 0;
            int primitives = 0;
            while (triangle < mesh.triangleCount()) {
                int i = triangle * 3;
                int va = indices[i], vb = indices[i + 1], vc = indices[i + 2];
                // ⚠️ a QUADS-mode buffer, so four vertices a primitive: an authored quad goes out
                // whole (its second triangle is (c, d, a)), a lone triangle repeats its last corner
                if (mesh.quadPaired(triangle)) {
                    int vd = indices[i + 4];
                    putMeshVertex(transform, normalMat, buffer, model, table, poseBase, va, modelUvRect, r, g, b, alpha, light);
                    putMeshVertex(transform, normalMat, buffer, model, table, poseBase, vb, modelUvRect, r, g, b, alpha, light);
                    putMeshVertex(transform, normalMat, buffer, model, table, poseBase, vc, modelUvRect, r, g, b, alpha, light);
                    putMeshVertex(transform, normalMat, buffer, model, table, poseBase, vd, modelUvRect, r, g, b, alpha, light);
                    triangle += 2;
                } else {
                    putMeshVertex(transform, normalMat, buffer, model, table, poseBase, va, modelUvRect, r, g, b, alpha, light);
                    putMeshVertex(transform, normalMat, buffer, model, table, poseBase, vb, modelUvRect, r, g, b, alpha, light);
                    putMeshVertex(transform, normalMat, buffer, model, table, poseBase, vc, modelUvRect, r, g, b, alpha, light);
                    putMeshVertex(transform, normalMat, buffer, model, table, poseBase, vc, modelUvRect, r, g, b, alpha, light);
                    triangle++;
                }
                primitives++;
            }
            return primitives;
        }

        computeQuad(particle, renderMode, camera, partialTicks, x, y, z, size, spaceScale, rotation);
        var normal = quad.normal(quadNormal);
        realUVs(particle, partialTicks);
        float u0 = quad.flipU ? uvFrame[2] : uvFrame[0];
        float u1 = quad.flipU ? uvFrame[0] : uvFrame[2];
        float v0 = uvFrame[1];
        float v1 = uvFrame[3];
        int red = ColorBytes.vertex(r), green = ColorBytes.vertex(g), blue = ColorBytes.vertex(b);
        putQuadCorner(buffer, 1, -1, u1, v1, red, green, blue, alpha, light, normal);
        putQuadCorner(buffer, 1, 1, u1, v0, red, green, blue, alpha, light, normal);
        putQuadCorner(buffer, -1, 1, u0, v0, red, green, blue, alpha, light, normal);
        putQuadCorner(buffer, -1, -1, u0, v1, red, green, blue, alpha, light, normal);
        return 1;
    }

    /**
     * A colour channel for the CPU vertex path, clamped to [0, 1]: the vertex format stores it in a byte and
     * {@code setColor(float...)} converts with a bare {@code (int) (c * 255)}, so an HDR value past 1 would
     * wrap around (1.5 comes out darker than 1). Only the instanced path, whose colour is a float attribute, keeps
     * the HDR range.
     */
    public static float vertexColor(float value) {
        return value > 0 ? Math.min(value, 1f) : 0f;
    }

    private void putQuadCorner(VertexConsumer buffer, float cx, float cy, float u, float v,
                               int red, int green, int blue, int alpha, int light, Vector3f normal) {
        var corner = quad.corner(cx, cy);
        buffer.addVertex(corner.x, corner.y, corner.z).setUv(u, v).setColor(red, green, blue, alpha).setLight(light)
                .setNormal(normal.x, normal.y, normal.z);
    }

    /** {@link TileParticle#getRealUVs} into {@link #uvFrame} (u0, v0, u1, v1), without allocating. */
    private void realUVs(TileParticle particle, float partialTicks) {
        var uvAnimation = particle.getRuntime().uvAnimation;
        if ((uvAnimation.uvChannelMask(false) & 1) != 0) {
            uvAnimation.evaluateFrameInto(particle, partialTicks, uvFrame);
        } else {
            uvFrame[0] = 0f;
            uvFrame[1] = 0f;
            uvFrame[2] = 1f;
            uvFrame[3] = 1f;
        }
    }

    /** Scratch; render-thread only, and a large mesh would otherwise allocate two per corner. */
    private final Vector4f meshPos = new Vector4f();
    private final Vector3f meshNormal = new Vector3f();
    /** Scratch for the per-instance model pivot; see {@link #writeInstance}. */
    private final Vector3f instancePivot = new Vector3f();
    /** The second half of {@link #poseBaseFor}'s answer, read by the {@link #putMeshVertex} calls that
     *  follow it. Fields rather than a returned record: this is per particle, per frame. */
    private float poseBlend;
    private int poseNextBase;
    private final float[] unpackedNormal = new float[3];

    /**
     * Where this particle's pose starts in the baked table, in texels, or {@code -1} when there is none.
     * MIRRORED FROM the PHOTON_VAT block of particle.glsl.
     */
    private int poseBaseFor(@Nullable VertexAnimation animation, TileParticle particle, float partialTicks) {
        poseBlend = 0f; // reset before the early return, so a stale blend cannot outlive its table
        if (animation == null) return -1;
        var phase = animation.phase();
        float raw;
        if (animation.usesCustomPhase()) {
            raw = phase[0] + gpuData.sampleCustomStream0X(particle, partialTicks) * phase[2];
        } else {
            raw = phase[0] + particle.getMemRandom("instance_random") * phase[1]
                    + particle.getT(partialTicks) * phase[2];
        }
        int frames = animation.frames();
        float cursor = VertexAnimationBake.cursor(raw, frames, animation.clamps());
        int frame = VertexAnimationBake.frameAt(cursor, frames);
        poseBlend = VertexAnimationBake.blendAt(cursor, frame, animation.interpolates());
        poseNextBase = (frame + 1) * animation.vertexCount();
        return frame * animation.vertexCount();
    }

    private void putMeshVertex(Matrix4f transform, Matrix3f normalMat, VertexConsumer buffer,
                               ModelPass model, @Nullable float[] table, int poseBase, int vertex,
                               @Nullable Vector4f uvRect,
                               float red, float green, float blue, int alpha, int light) {
        var mesh = model.mesh();
        var pivot = model.pivot();
        var geometry = mesh.geometry();
        var attributes = mesh.attributes();
        int g = PhotonMesh.geometryOffset(vertex);
        int at = PhotonMesh.attributeOffset(vertex);

        float u = attributes[at];
        float v = attributes[at + 1];
        if (model.remapUV()) {
            var bounds = mesh.spriteBounds();
            int s = PhotonMesh.spriteOffset(vertex);
            float u0 = bounds[s], v0 = bounds[s + 1];
            float uw = bounds[s + 2] - u0, vh = bounds[s + 3] - v0;
            if (uw != 0f) u = (u - u0) / uw;
            if (vh != 0f) v = (v - v0) / vh;
        }
        if (uvRect != null) {
            u = uvRect.x + u * (uvRect.z - uvRect.x);
            v = uvRect.y + v * (uvRect.w - uvRect.y);
        }
        float brightness = model.shade() ? attributes[at + 2] : 1f;

        if (table != null) {
            int texel = (poseBase + vertex) * VertexAnimationBake.FLOATS_PER_TEXEL;
            float encodedN = table[texel + 3];
            VertexAnimationBake.unpackNormal(encodedN, unpackedNormal);
            float px = table[texel], py = table[texel + 1], pz = table[texel + 2];
            float nx = unpackedNormal[0], ny = unpackedNormal[1], nz = unpackedNormal[2];
            // a vertex baked to snap (a hard cut in the clip) jumps at the half rather than gliding
            float vertBlend = VertexAnimationBake.isSnap(encodedN) ? (poseBlend >= 0.5f ? 1f : 0f) : poseBlend;
            if (vertBlend > 0f) {
                int next = (poseNextBase + vertex) * VertexAnimationBake.FLOATS_PER_TEXEL;
                VertexAnimationBake.unpackNormal(table[next + 3], unpackedNormal);
                px += (table[next] - px) * vertBlend;
                py += (table[next + 1] - py) * vertBlend;
                pz += (table[next + 2] - pz) * vertBlend;
                nx += (unpackedNormal[0] - nx) * vertBlend;
                ny += (unpackedNormal[1] - ny) * vertBlend;
                nz += (unpackedNormal[2] - nz) * vertBlend;
            }
            meshPos.set(px + pivot.x, py + pivot.y, pz + pivot.z, 1.0F);
            meshNormal.set(nx, ny, nz);
        } else {
            meshPos.set(geometry[g] + pivot.x, geometry[g + 1] + pivot.y, geometry[g + 2] + pivot.z, 1.0F);
            meshNormal.set(geometry[g + 3], geometry[g + 4], geometry[g + 5]);
        }
        var pos = transform.transform(meshPos);
        var normal = meshNormal.mul(normalMat).normalize();

        buffer.addVertex(pos.x, pos.y, pos.z);
        buffer.setColor(ColorBytes.vertex(red * brightness), ColorBytes.vertex(green * brightness),
                ColorBytes.vertex(blue * brightness), alpha);
        buffer.setUv(u, v);
        buffer.setLight(light);
        buffer.setNormal(normal.x, normal.y, normal.z);
    }

    // ---------------------------------------------------------------------
    // instanced path
    // ---------------------------------------------------------------------

    /** Floats per billboard instance (pos3 size2 scale3 rot4 color4
     *  uv4 light1) — MIRRORED IN particle.glsl; keep in lockstep. An explicit-axes quad
     *  ({@link #AXES_MARKER}) carries its two half axes in scale3 and rot.xyz instead. */
    public static final int INSTANCE_FLOATS = 21;

    /** Floats per Model-mode instance (pos3 scale3 rot4 color4 light1) — MIRRORED IN the shader. */
    public static final int MODEL_INSTANCE_FLOATS = 15;

    /**
     * The UV channels a texture sheet drives across these particles (see UVAnimationSetting#channelMask), for the
     * shader's {@code PhotonUvAnimMask}. One mask per draw: particles whose sheet is off upload the identity frame,
     * so they are unaffected by another emitter's mask in the same draw. Over block-atlas UVs, which are no 0..1
     * square, a model's UV0 is never remapped.
     */
    public int uvAnimMask(Collection<IParticle> particles, @Nullable IModelSource model) {
        boolean isModel = renderer.getRenderMode() == ParticleRendererSetting.Mode.Model;
        int full = isModel ? 15 : 1;
        int mask = 0;
        ParticleRuntime last = null;
        for (var p : particles) {
            if (p instanceof TileParticle tile) {
                var runtime = tile.getRuntime();
                if (runtime == last) continue;
                last = runtime;
                mask |= runtime.uvAnimation.uvChannelMask(isModel);
                if (mask == full) break;
            }
        }
        return isModel && model != null && blockAtlasUV(model) ? mask & ~1 : mask;
    }

    /**
     * The billboard instanced fill: {@value #INSTANCE_FLOATS} floats per live particle appended to {@code out}
     * (plus the attribute tail and the records, in the same order). A sort mode that orders particles is applied
     * here; plain distance is the bake's record permutation. Returns the appended instance count.
     */
    public int fillInstances(Collection<IParticle> particles, Camera camera, float partialTicks,
                             FloatBuffer out, AdditionalGPUDataSetting setting,
                             @Nullable FloatBuffer dataBuffer,
                             @Nullable FloatBuffer customBuffer) {
        var renderMode = renderer.getRenderMode();
        if (renderMode == ParticleRendererSetting.Mode.None || renderMode == ParticleRendererSetting.Mode.Model) {
            return 0;
        }
        return fill(particles, renderMode, renderer.getModelPivot(), camera, partialTicks, out, setting,
                dataBuffer, customBuffer);
    }

    /** The Model-mode instanced fill (one source): {@value #MODEL_INSTANCE_FLOATS} floats per live particle. */
    public int fillInstancesModel(Collection<IParticle> particles, Camera camera, float partialTicks,
                                  FloatBuffer out, AdditionalGPUDataSetting setting,
                                  @Nullable FloatBuffer dataBuffer,
                                  @Nullable FloatBuffer customBuffer) {
        var source = renderer.getModelSource();
        notifyDynamicMesh(source); // this frame's draw read from the provider — its cue to keep the allocation
        return fill(particles, ParticleRendererSetting.Mode.Model, resolvedModelPivot(source.getMesh()), camera,
                partialTicks, out, setting, dataBuffer, customBuffer);
    }

    private int fill(Collection<IParticle> particles, ParticleRendererSetting.Mode renderMode, Vector3f modelPivot,
                     Camera camera, float partialTicks, FloatBuffer out, AdditionalGPUDataSetting setting,
                     @Nullable FloatBuffer dataBuffer, @Nullable FloatBuffer customBuffer) {
        beginFrame(camera);
        var count = 0;
        var sortMode = renderer.getVertexSortingMode();
        if (sortMode.ordersParticles()) {
            int sortedCount = particleSorter.sort(particles, sortMode, camera, partialTicks, frameOrthographic);
            try {
                for (int i = 0; i < sortedCount; i++) {
                    writeInstance(particleSorter.get(i), renderMode, modelPivot, camera, partialTicks, out, setting,
                            dataBuffer, customBuffer);
                    count++;
                }
            } finally {
                particleSorter.releaseReferences();
            }
        } else {
            for (var p : particles) {
                if (!(p instanceof TileParticle particle) || particle.getDelay() > 0) continue;
                writeInstance(particle, renderMode, modelPivot, camera, partialTicks, out, setting, dataBuffer,
                        customBuffer);
                count++;
            }
        }
        releaseSpace();
        return count;
    }

    private void writeInstance(TileParticle particle, ParticleRendererSetting.Mode renderMode, Vector3f modelPivot,
                               Camera camera, float partialTicks, FloatBuffer out, AdditionalGPUDataSetting setting,
                               @Nullable FloatBuffer dataBuffer, @Nullable FloatBuffer customBuffer) {
        resolveSpace(particle);
        var localPos = particle.getRawSimPos(partialTicks, relative).mulPosition(spaceTransform);
        var x = (float) (localPos.x - spaceOriginX);
        var y = (float) (localPos.y - spaceOriginY);
        var z = (float) (localPos.z - spaceOriginZ);

        var color = particle.getRealColor(partialTicks, particleColor);
        var rotation = particle.getRealRotation(partialTicks, particleRotation);
        var size = particle.getRealSize(partialTicks, particleSize);
        var scale = spaceScale;
        var light = particle.getRealLight(partialTicks);

        if (renderMode == ParticleRendererSetting.Mode.Model) {
            var quaternion = computeModelQuaternion(particle, rotation, camera, partialTicks);
            float scaleX = scale.x * size.x, scaleY = scale.y * size.y, scaleZ = scale.z * size.z;
            // ⚠️ applied here rather than baked into the mesh buffer, so the geometry holds nothing but
            // the mesh. The shader does rot * (aPos * iScale) + iPos, so a baked aPos + pivot is exactly
            // rot * (pivot * iScale) added to iPos — and this way a pose table, whose positions never pass
            // through the mesh buffer, gets the pivot too.
            if (modelPivot.x != 0f || modelPivot.y != 0f || modelPivot.z != 0f) {
                var offset = quaternion.transform(
                        instancePivot.set(modelPivot.x * scaleX, modelPivot.y * scaleY, modelPivot.z * scaleZ));
                x += offset.x;
                y += offset.y;
                z += offset.z;
            }
            out.put(x).put(y).put(z);
            out.put(scaleX).put(scaleY).put(scaleZ);
            out.put(quaternion.x).put(quaternion.y).put(quaternion.z).put(quaternion.w);
            out.put(color.x).put(color.y).put(color.z).put(color.w);
            out.put(Float.intBitsToFloat(light));
        } else {
            realUVs(particle, partialTicks);
            computeQuad(particle, renderMode, camera, partialTicks, x, y, z, size, scale, rotation);
            var q = quad;
            out.put(q.center.x).put(q.center.y).put(q.center.z);
            if (q.explicit) {
                // iSize is unused; iScale and iRot.xyz carry the two half axes
                out.put(1f).put(1f);
                out.put(q.axisX.x).put(q.axisX.y).put(q.axisX.z);
                out.put(q.axisY.x).put(q.axisY.y).put(q.axisY.z).put(AXES_MARKER);
            } else {
                out.put(q.sizeX).put(q.sizeY);
                out.put(q.scale.x).put(q.scale.y).put(q.scale.z);
                out.put(q.rotation.x).put(q.rotation.y).put(q.rotation.z).put(q.rotation.w);
            }
            out.put(color.x).put(color.y).put(color.z).put(color.w);
            // uv vec4 (u0, v1, u1, v0): flip v
            out.put(q.flipU ? uvFrame[2] : uvFrame[0]).put(uvFrame[3])
                    .put(q.flipU ? uvFrame[0] : uvFrame[2]).put(uvFrame[1]);
            out.put(Float.intBitsToFloat(light));
        }

        // legacy per-channel attributes (custom shaders) + the packed records (shadergraph) — 1.21 parity
        if (setting.hasAttribs()) {
            setting.uploadAttribs(particle, out, camera, partialTicks);
        }
        if (dataBuffer != null) {
            setting.uploadDataRecord(particle, dataBuffer, camera, partialTicks);
        }
        if (customBuffer != null) {
            setting.uploadCustomRecord(particle, customBuffer, partialTicks);
        }
    }

    // ---- multi-mesh instancing ----

    private TileParticle[] multiOrder = new TileParticle[0];
    private int[] multiMesh = new int[0];
    private int multiCount;

    /**
     * Lay out a multi-mesh queue for instancing: the particles in draw order, each with the sub-mesh it picked. The
     * sub-meshes then fill one at a time ({@link #fillSubMesh}), each into a group of its own, and
     * {@link #multiRuns} says how to draw them so a sorted queue keeps its order across sub-meshes. Every sort
     * mode orders here — plain distance included, as the per-record permutation could only sort within one
     * sub-mesh.
     *
     * @return per sub-mesh, how many particles picked it
     */
    public int[] collectMultiOrder(MultiMeshModelSource multi, Collection<IParticle> particles, Camera camera,
                                   float partialTicks) {
        beginFrame(camera);
        int capacity = particles.size();
        if (multiOrder.length < capacity) {
            multiOrder = new TileParticle[capacity];
            multiMesh = new int[capacity];
        }
        int count = 0;
        var sortMode = renderer.getVertexSortingMode();
        if (sortMode != com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting.SortMode.NONE) {
            int sorted = particleSorter.sort(particles, sortMode, camera, partialTicks, frameOrthographic);
            try {
                for (int i = 0; i < sorted; i++) multiOrder[count++] = particleSorter.get(i);
            } finally {
                particleSorter.releaseReferences();
            }
        } else {
            for (var p : particles) {
                if (p instanceof TileParticle tile && tile.getDelay() <= 0) multiOrder[count++] = tile;
            }
        }
        multiCount = count;
        var counts = new int[multi.meshCount()];
        for (int i = 0; i < count; i++) {
            multiMesh[i] = pickMesh(multi, multiOrder[i]);
            counts[multiMesh[i]]++;
        }
        return counts;
    }

    /** Sub-mesh {@code mesh}'s particles, in draw order, as model instances. Returns the instance count. */
    public int fillSubMesh(int mesh, IModelSource source, Camera camera, float partialTicks, FloatBuffer out,
                           AdditionalGPUDataSetting setting, @Nullable FloatBuffer dataBuffer,
                           @Nullable FloatBuffer customBuffer) {
        notifyDynamicMesh(source);
        beginFrame(camera);
        var pivot = resolvedModelPivot(source.getMesh());
        int count = 0;
        for (int i = 0; i < multiCount; i++) {
            if (multiMesh[i] != mesh) continue;
            writeInstance(multiOrder[i], ParticleRendererSetting.Mode.Model, pivot, camera, partialTicks, out,
                    setting, dataBuffer, customBuffer);
            count++;
        }
        releaseSpace();
        return count;
    }

    /**
     * Draw ranges as (mesh, first, count) triples. Unsorted: one per sub-mesh. Sorted: one per run of consecutive
     * same-mesh particles of the sorted order, {@code first} counting that sub-mesh's earlier particles.
     * {@code drawn[m]} false drops sub-mesh {@code m}'s ranges (it had nothing to draw with).
     */
    public int[] multiRuns(int[] counts, boolean[] drawn) {
        int meshCount = counts.length;
        boolean sorted = renderer.getVertexSortingMode()
                != com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting.SortMode.NONE;
        var runs = new int[Math.max(3, (sorted ? multiCount : meshCount) * 3)];
        int n = 0;
        if (!sorted) {
            for (int m = 0; m < meshCount; m++) {
                if (counts[m] == 0 || !drawn[m]) continue;
                runs[n++] = m;
                runs[n++] = 0;
                runs[n++] = counts[m];
            }
            return Arrays.copyOf(runs, n);
        }
        var uploaded = new int[meshCount];
        int i = 0;
        while (i < multiCount) {
            int mesh = multiMesh[i];
            int end = i + 1;
            while (end < multiCount && multiMesh[end] == mesh) end++;
            if (drawn[mesh]) {
                runs[n++] = mesh;
                runs[n++] = uploaded[mesh];
                runs[n++] = end - i;
            }
            uploaded[mesh] += end - i;
            i = end;
        }
        return Arrays.copyOf(runs, n);
    }

    /** Drop the references {@link #collectMultiOrder} kept, once the sub-meshes are filled. */
    public void releaseMultiOrder() {
        Arrays.fill(multiOrder, 0, multiCount, null);
        multiCount = 0;
    }

    // ---- model base meshes ----

    /**
     * One model's instanced base mesh: 9 floats a vertex (pos3 uv2 normal3 brightness1), 13 with tangents (normal4
     * with brightness in w, tangent4) — MIRRORED IN particle.glsl / {@code PhotonInstanceLayouts.MODEL*}. Drawn
     * through the mesh's own indices (a welded mesh has no four-per-face grouping). The model pivot is a per-instance
     * offset ({@link #writeInstance}), not baked in.
     */
    public static final class ModelBuffers {
        @Nullable
        private GpuBuffer vertices;
        @Nullable
        private GpuBuffer indices;
        /** {@link #indices} wound the other way, for back-faces-first materials. */
        @Nullable
        private GpuBuffer reversed;
        @Nullable
        private PhotonMesh builtMesh;
        /** What {@link #indices} were built for: a posed mesh shares them with its topology. */
        @Nullable
        private PhotonMesh builtTopology;
        private int vertexBytes;
        private long verticesFrame = -1;
        private boolean builtTangent;
        private boolean builtRemap;
        private boolean builtShade;
        private int indexCount;
        /** The mesh's extra attributes ({@code PhotonMeshAttr}): built on first ask, for the mesh it was built for. */
        @Nullable
        private GpuBuffer meshAttributes;
        @Nullable
        private PhotonMesh attributesMesh;
        private boolean hasMeshAttributes;

        @Nullable
        public GpuBuffer vertices() {
            return vertices;
        }

        /** The mesh's own triangle indices; always present alongside {@link #vertices}. */
        @Nullable
        public GpuBuffer indices() {
            return indices;
        }

        /** {@link #indices} wound the other way; always present alongside them. */
        @Nullable
        public GpuBuffer reversedIndices() {
            return reversed;
        }

        public int indexCount() {
            return indexCount;
        }

        /** Whether {@link #meshAttributes} holds the mesh's own attributes rather than a stand-in. */
        public boolean hasMeshAttributes() {
            return hasMeshAttributes;
        }

        /**
         * The {@code PhotonMeshAttr} texel buffer — the mesh's COLOR_0 and TEXCOORD_1..3 as 3 RGBA32F texels a
         * vertex, or one zero texel when the mesh has none (a declared buffer must be bound;
         * {@code PhotonHasMeshAttr} keeps the shader from reading it).
         */
        @Nullable
        public GpuBuffer meshAttributes(PhotonMesh mesh) {
            if (meshAttributes == null || attributesMesh != mesh.topology()) {
                closeAtFrameEnd(meshAttributes);
                hasMeshAttributes = mesh.hasExtraAttributes();
                var floats = hasMeshAttributes ? mesh.packExtraAttributes() : new float[4];
                var bytes = MemoryUtil.memAlloc(floats.length * Float.BYTES);
                try {
                    bytes.asFloatBuffer().put(floats);
                    meshAttributes = RenderSystem.getDevice().createBuffer(() -> "Photon mesh attributes",
                            GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER, bytes);
                } finally {
                    MemoryUtil.memFree(bytes);
                }
                attributesMesh = mesh.topology();
            }
            return meshAttributes;
        }

        @Nullable
        GpuBuffer build(PhotonMesh mesh, boolean remapUV, boolean shade, boolean withTangent) {
            if (vertices != null && builtMesh == mesh && builtTangent == withTangent && builtRemap == remapUV
                    && builtShade == shade) {
                return vertices;
            }
            if (builtTopology != mesh.topology()) {
                closeMesh();
            }
            var geometry = mesh.geometry();
            var attributes = mesh.attributes();
            var bounds = mesh.spriteBounds();
            // only touched when the emitter asked for tangents — the mesh generates them on first access
            var tangents = withTangent ? mesh.tangents() : null;
            // pos 3, uv 2, normal 3, brightness 1 — the 1.21 layout; with tangents the brightness rides in
            // the normal's w and a tangent4 follows (MIRRORED FROM particle.glsl; keep in lockstep)
            var floatsPerVertex = withTangent ? 3 + 2 + 4 + 4 : 3 + 2 + 3 + 1;
            var vertexCount = mesh.vertexCount();
            var meshIndices = mesh.indices();
            if (vertexCount == 0 || meshIndices.length == 0) {
                closeMesh();
                indexCount = 0;
                return null;
            }
            var size = vertexCount * floatsPerVertex * Float.BYTES;
            var bytes = MemoryUtil.memAlloc(size);
            try {
                for (int vertex = 0; vertex < vertexCount; vertex++) {
                    int g = PhotonMesh.geometryOffset(vertex);
                    int at = PhotonMesh.attributeOffset(vertex);
                    var u = attributes[at];
                    var v = attributes[at + 1];
                    if (remapUV) {
                        int s = PhotonMesh.spriteOffset(vertex);
                        float u0 = bounds[s], v0 = bounds[s + 1];
                        float uw = bounds[s + 2] - u0, vh = bounds[s + 3] - v0;
                        if (uw != 0f) u = (u - u0) / uw;
                        if (vh != 0f) v = (v - v0) / vh;
                    }
                    bytes.putFloat(geometry[g]).putFloat(geometry[g + 1]).putFloat(geometry[g + 2]);
                    bytes.putFloat(u).putFloat(v);
                    bytes.putFloat(geometry[g + 3]).putFloat(geometry[g + 4]).putFloat(geometry[g + 5]);
                    bytes.putFloat(shade ? attributes[at + 2] : 1f); // aNormal.w when tangents are on
                    if (tangents != null) {
                        // tangent.xyz + handedness in w. The atlas->sprite UV remap above is a positive
                        // per-axis scale, so it can't rotate the tangent — no remap needed here.
                        int tan = PhotonMesh.tangentOffset(vertex);
                        bytes.putFloat(tangents[tan]).putFloat(tangents[tan + 1])
                                .putFloat(tangents[tan + 2]).putFloat(tangents[tan + 3]);
                    }
                }
                bytes.flip();
                // another pose of the same topology: written in place, unless a view of this frame already drew the
                // buffer's last pose (a mesh that changed between two views)
                var frame = PhotonWorldRenderState.frame();
                if (vertices != null && vertexBytes == size && verticesFrame != frame) {
                    RenderSystem.getDevice().createCommandEncoder().writeToBuffer(vertices.slice(), bytes);
                } else {
                    closeAtFrameEnd(vertices);
                    vertices = RenderSystem.getDevice().createBuffer(() -> "Photon model mesh",
                            GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, bytes);
                    vertexBytes = size;
                }
                verticesFrame = frame;
            } finally {
                MemoryUtil.memFree(bytes);
            }
            if (indices == null) {
                var indexBytes = MemoryUtil.memAlloc(meshIndices.length * Integer.BYTES);
                try {
                    for (var index : meshIndices) {
                        indexBytes.putInt(index);
                    }
                    indexBytes.flip();
                    indices = RenderSystem.getDevice().createBuffer(
                            () -> "Photon model indices", GpuBuffer.USAGE_INDEX, indexBytes);
                    reversed = PhotonReversedIndices.reverse("Photon model indices (reversed)",
                            indexBytes.rewind().asIntBuffer());
                } finally {
                    MemoryUtil.memFree(indexBytes);
                }
                indexCount = meshIndices.length;
                builtTopology = mesh.topology();
            }
            builtMesh = mesh;
            builtTangent = withTangent;
            builtRemap = remapUV;
            builtShade = shade;
            return vertices;
        }

        /** A job queued earlier this frame may still draw from them, so they go at the frame's end. */
        private void closeMesh() {
            closeAtFrameEnd(vertices);
            closeAtFrameEnd(indices);
            closeAtFrameEnd(reversed);
            vertices = indices = reversed = null;
            builtMesh = null;
            builtTopology = null;
        }

        void close() {
            closeMesh();
            closeAtFrameEnd(meshAttributes);
            meshAttributes = null;
            attributesMesh = null;
        }

        private static void closeAtFrameEnd(@Nullable GpuBuffer buffer) {
            if (buffer != null) PhotonWorldRenderState.closeAtFrameEnd(buffer);
        }
    }

    /** Per sub-mesh slot (slot 0 for a single model). */
    private final List<ModelBuffers> modelBuffers = new ArrayList<>();

    /**
     * The base mesh buffers of {@code source}, kept in {@code slot}, rebuilt when its mesh or the layout changed.
     * Null when the source has no mesh.
     *
     * @param withTangent upload the mesh tangent as vertex data. Decided per bake by the emitter's Tangent renderer
     *                    setting, and it must agree with the {@code InstancedVariant} the group draws with — the two
     *                    describe the same attribute layout.
     */
    @Nullable
    public ModelBuffers modelBuffers(int slot, IModelSource source, boolean withTangent) {
        var mesh = source.getMesh();
        if (mesh == null || mesh.isEmpty()) return null;
        while (modelBuffers.size() <= slot) modelBuffers.add(new ModelBuffers());
        var buffers = modelBuffers.get(slot);
        var remapUV = source.hasAtlasUV() && !renderer.isUseBlockUV() && mesh.spriteBounds().length > 0;
        return buffers.build(mesh, remapUV, renderer.isShade(), withTangent) == null ? null : buffers;
    }

    /** Free every GPU buffer this renderer built; they are rebuilt if it draws again. */
    public void close() {
        closeAll(modelBuffers);
    }

    private static AutoCloseable closer(List<ModelBuffers> slots) {
        return () -> closeAll(slots);
    }

    private static void closeAll(List<ModelBuffers> slots) {
        for (var buffers : slots) buffers.close();
        slots.clear();
    }

    /** Free the sub-mesh slots past {@code meshCount} (a multi-mesh source lost entries). */
    public void trimModelBuffers(int meshCount) {
        while (modelBuffers.size() > Math.max(1, meshCount)) {
            modelBuffers.removeLast().close();
        }
    }

    /** Whether this pass draws from a baked pose table, which picks the shader variant. */
    public boolean usesVertexAnimation() {
        return vertexAnimation() != null;
    }

    /** The pose table this pass would draw from, or null for an ordinary (or mismatched) model. */
    @Nullable
    public VertexAnimation vertexAnimation() {
        return vertexAnimationOf(renderer);
    }

    /** The pose table {@code renderer} draws from, or null for an ordinary (or mismatched) model. */
    @Nullable
    public static VertexAnimation vertexAnimationOf(ParticleRendererSetting.Runtime renderer) {
        var source = renderer.getModelSource();
        if (source == null || renderer.getRenderMode() != ParticleRendererSetting.Mode.Model) {
            return null;
        }
        return vertexAnimationFor(source, source.getMesh());
    }

    /** The source's pose table, but only when it matches the mesh it would be indexed against — a table
     *  baked for a different vertex count would be read past its end, and the rest pose is the safe
     *  reading of "these two disagree". */
    @Nullable
    public static VertexAnimation vertexAnimationFor(IModelSource source, @Nullable PhotonMesh mesh) {
        if (mesh == null) {
            return null;
        }
        var animation = source.vertexAnimation();
        return animation != null && animation.vertexCount() == mesh.vertexCount() ? animation : null;
    }

    /** Tell a provider this frame's draw read from it — its cue to keep the allocation alive. */
    private static void notifyDynamicMesh(IModelSource source) {
        var dynamic = source.asDynamic();
        if (dynamic != null) {
            dynamic.onDrawn();
        }
    }

    // ---------------------------------------------------------------------
    // shared orientation math (used by BOTH the CPU and instanced paths)
    // ---------------------------------------------------------------------

    /** One billboard into {@link #quad}; {@code x, y, z} is the particle relative to the render origin. */
    private void computeQuad(TileParticle particle, ParticleRendererSetting.Mode renderMode, Camera camera,
                             float partialTicks, float x, float y, float z, Vector3f size, Vector3f spaceScale,
                             Vector3f rotation) {
        var q = quad;
        q.center.set(x, y, z);
        q.scale.set(spaceScale);
        q.explicit = false;
        q.flipU = false;
        if (renderMode == ParticleRendererSetting.Mode.StretchedBillboard) {
            if (renderer.isLegacyStretch()) {
                legacyStretch(particle, camera, size, spaceScale);
            } else {
                unityStretch(particle, camera, size, spaceScale, rotation);
            }
            return;
        }
        q.rotation.set(computeBillboardQuaternion(particle, renderMode, camera, partialTicks, rotation));
        // Max Particle Size shrinks the whole quad, before the pivot measures it
        float ratio = widthCapRatio(q, 1, 0, 2 * size.x);
        q.sizeX = size.x * ratio;
        q.sizeY = size.y * ratio;
        applyPivot(q, facesCamera(renderMode, particle.getRuntime().renderer.getFacingMode()) ? -1f : 1f);
    }

    /** Whether the quad's local +Z points back at the eye, as every camera-facing alignment's does. */
    private static boolean facesCamera(ParticleRendererSetting.Mode renderMode, FacingMode facing) {
        if (renderMode == ParticleRendererSetting.Mode.VerticalBillboard) return true;
        if (renderMode != ParticleRendererSetting.Mode.Billboard) return false;
        return switch (facing) {
            case DEFAULT, FACING_CAMERA, ROTATE_Y, LOOKAT_XYZ, LOOKAT_Y, LOOKAT_DIRECTION -> true;
            default -> false;
        };
    }

    /**
     * Unity's pivot, in sizes: x and y along the quad's own axes, z along its local +Z and measured by the
     * width. A camera-facing quad's +Z points at the eye while Unity's points along the view, so those pass
     * {@code zSign = -1}: there +z moves the particle away from the camera.
     */
    private void applyPivot(BillboardQuad q, float zSign) {
        var pivot = renderer.getPivot();
        if (pivot.x == 0f && pivot.y == 0f && pivot.z == 0f) return;
        var offset = q.rotation.transform(instancePivot.set(
                pivot.x * q.sizeX * 2f, pivot.y * q.sizeY * 2f, zSign * pivot.z * q.sizeX * 2f)).mul(q.scale);
        q.center.add(offset);
    }

    /**
     * {@code min(1, cap / width)} for Max Particle Size, a fraction of the viewport width at the particle's depth.
     * The width is measured along the quad's local axis {@code (ax, ay)} after the space scale.
     */
    private float widthCapRatio(BillboardQuad q, float ax, float ay, float size) {
        float max = frameMaxParticleSize;
        if (!(max > 0f) || !Float.isFinite(max) || !(Math.abs(frameM00) > 0f)) return 1f;
        // the depth along the view, from the eye — not the render origin, which in an editor scene is elsewhere
        float depth = Math.abs(frameForward.x * (q.center.x - frameEye.x) + frameForward.y * (q.center.y - frameEye.y)
                + frameForward.z * (q.center.z - frameEye.z));
        float viewportWidth = 2f * (frameOrthographic ? 1f : depth) / Math.abs(frameM00);
        float absWidth = Math.abs(size) * q.rotation.transform(scaledAxis.set(ax, ay, 0)).mul(q.scale).length();
        float cap = viewportWidth * max;
        return absWidth > cap && absWidth > 0f ? cap / absWidth : 1f;
    }

    private Vector3f cameraVelocity(Camera camera, float scale) {
        return stretchVelocity.zero().fma(scale, frameCameraVelocity(camera));
    }

    /** Unity's stretched billboard: speed in blocks/second, Size Y stretched, the particle at the head. */
    private void unityStretch(TileParticle particle, Camera camera, Vector3f size, Vector3f spaceScale, Vector3f rotation) {
        var velocity = stretchVelocity.set(particle.getRealVelocity()).mul(20f);
        float camVelScale = renderer.getCameraVelocityScale();
        if (camVelScale != 0f && Float.isFinite(camVelScale)) {
            velocity.fma(-camVelScale, frameCameraVelocity(camera));
        }
        if (!velocity.isFinite()) velocity.zero();
        var q = quad;
        // the geometry wants the particle relative to the eye; the offset it adds lands on the render-relative centre
        StretchedBillboardGeometry.unity(q, relative.set(q.center).sub(frameEye), frameForward, frameUp, frameM00,
                frameOrthographic, velocity, 2 * size.x, 2 * size.y, spaceScale, rotation.z,
                renderer.getLengthScale(), renderer.getVelocityScale(), frameMaxParticleSize,
                renderer.isFreeformStretching(), renderer.isRotateWithStretchDirection(), renderer.getPivot());
    }

    /**
     * The stretched billboard of pre-V9 saves, unchanged: Size X stretched along the velocity in
     * blocks/tick, facing the eye, no rotation. Max Particle Size caps its width (Size Y).
     */
    private void legacyStretch(TileParticle particle, Camera camera, Vector3f size, Vector3f spaceScale) {
        var q = quad;
        var vel = new Vector3f(particle.getRealVelocity());
        float camVelScale = renderer.getCameraVelocityScale();
        if (camVelScale != 0f && Float.isFinite(camVelScale)) {
            vel.sub(cameraVelocity(camera, camVelScale / 20f));
        }
        float speed = vel.length();

        Vector3f right = new Vector3f();
        if (speed > 1e-5f) {
            right.set(vel).div(speed);
        } else {
            right.set(1, 0, 0);
        }

        Vector3f dirToCam = new Vector3f(frameEye).sub(q.center);
        if (dirToCam.lengthSquared() > 1e-5f) {
            dirToCam.normalize();
        } else {
            dirToCam.set(0, 0, 1);
        }

        Vector3f up = new Vector3f();
        dirToCam.cross(right, up);

        if (up.lengthSquared() < 1e-5f) {
            if (Math.abs(right.y) > 0.99f) {
                up.set(0, 0, 1).cross(right).normalize();
            } else {
                up.set(0, 1, 0).cross(right).normalize();
            }
        } else {
            up.normalize();
        }

        Vector3f forward = new Vector3f();
        right.cross(up, forward).normalize();

        Matrix3f mat = new Matrix3f(
                right.x,   right.y,   right.z,
                up.x,      up.y,      up.z,
                forward.x, forward.y, forward.z
        );
        q.rotation.setFromNormalized(mat);

        float stretch = renderer.getLengthScale() + speed * renderer.getVelocityScale();
        float stretchedSizeX = size.x * stretch;
        float offsetAmount = (stretchedSizeX - size.x) * spaceScale.x;
        q.center.sub(right.x * offsetAmount, right.y * offsetAmount, right.z * offsetAmount);
        q.sizeX = stretchedSizeX;
        q.sizeY = size.y * widthCapRatio(q, 0, 1, 2 * size.y);
        applyPivot(q, -1f);
    }

    private static Quaternionf computeBillboardQuaternion(TileParticle particle, ParticleRendererSetting.Mode renderMode,
                                                          Camera camera, float partialTicks, Vector3f rotation) {
        var quaternion = renderMode.quaternion.apply(particle, camera, partialTicks);
        if (!Vector3fHelper.isZero(rotation)) {
            quaternion = new Quaternionf(quaternion).mul(eulerRotation(rotation));
        }
        if (renderMode == ParticleRendererSetting.Mode.Horizontal || renderMode == ParticleRendererSetting.Mode.Vertical
                || renderMode == ParticleRendererSetting.Mode.None) {
            quaternion = applyOuterRotation(particle, partialTicks, quaternion);
        }
        return quaternion;
    }

    /** World / Custom rotation over lifetime: {@code F * euler * F⁻¹ * orientation}; Local is already in the particle's euler. */
    private static Quaternionf applyOuterRotation(TileParticle particle, float partialTicks, Quaternionf orientation) {
        var rotationOverLifetime = particle.getRuntime().rotationOverLifetime;
        if (rotationOverLifetime.isLocal()) {
            return orientation;
        }
        Vector3f spinEuler;
        if (rotationOverLifetime.getMode() == RotationOverLifetimeSetting.Mode.AngularVelocity) {
            spinEuler = particle.getOuterRotation(partialTicks);
            if (spinEuler.x == 0f && spinEuler.y == 0f && spinEuler.z == 0f) {
                return orientation;
            }
        } else {
            if (!rotationOverLifetime.isEnable()) {
                return orientation;
            }
            spinEuler = rotationOverLifetime.getRotation(particle, partialTicks);
        }
        var spin = eulerRotation(spinEuler);
        var frame = rotationOverLifetime.getFrameRotation(particle.getEmitter().getScene());
        if (frame != null) {
            spin = new Quaternionf(frame).mul(spin).mul(frame.conjugate());
        }
        return spin.mul(orientation);
    }

    /**
     * A particle's own euler rotation (radians) as a quaternion, in <b>Unity's ZXY order</b>: roll,
     * then pitch, then yaw.
     *
     * <p>NOT JOML's {@code rotateXYZ}, which was used here before: with {@code (90, y, 0)} the X term
     * lays a mesh flat and ZXY makes Y a yaw <b>of that flat mesh</b>, where XYZ yaws it while still
     * upright and lands it at a tilt. Roll is innermost either way, so rotation-over-lifetime keeps
     * spinning a flat mesh in its own plane.</p>
     */
    public static Quaternionf eulerRotation(Vector3f rotation) {
        return new Quaternionf().rotateY(rotation.y).rotateX(rotation.x).rotateZ(rotation.z);
    }

    /**
     * A model particle's world orientation: an outer term composed <b>outside</b> its own euler
     * (inside — {@code euler * space} — made a rotated parent skew the mesh instead of carrying it).
     * The outer term is the simulation space's rotation, unless a {@link FacingMode} replaces it;
     * {@code DEFAULT} is "no facing" for a model, where on a billboard it means "face the camera".
     */
    public static Quaternionf computeModelQuaternion(TileParticle particle, Vector3f rotation,
                                                     Camera camera, float partialTicks) {
        // the particle's own runtime, as the Billboard lambda does: a facing override needs no extra pass
        var renderer = particle.getRuntime().renderer;
        var facing = renderer.getFacingMode();
        var outer = facing == FacingMode.DEFAULT
                ? particle.getSpaceRotation()
                : new Quaternionf(FacingOrientationHelper.compute(
                        facing, renderer.getFacingDirection(), particle, camera, partialTicks));
        return applyOuterRotation(particle, partialTicks, outer.mul(eulerRotation(rotation)));
    }
}
