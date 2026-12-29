package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.lowdraglib2.utils.Vector3fHelper;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.OwnTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.ColorBytes;
import com.lowdragmc.photon.client.gameobject.emitter.data.AdditionalGPUDataSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RotationOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.VertexAnimation;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.skin.VertexAnimationBake;
import com.lowdragmc.photon.client.gameobject.emitter.particle.FacingMode;
import com.lowdragmc.photon.client.gameobject.emitter.particle.FacingOrientationHelper;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRuntime;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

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
 * ({@link #renderQueue}) and the GPU-instanced path ({@link #uploadInstances}/{@link #drawInstanced},
 * backed by {@link ParticleInstanceRenderer} for GL resources). Both paths share the same
 * billboard/stretched/model orientation math, so they stay visually identical by construction.
 * The particle itself only holds data and simulation.
 */
@OnlyIn(Dist.CLIENT)
@ParametersAreNonnullByDefault
public class TileParticleRenderer {
    /** {@code iRot.w} of an instance that carries its quad as two axes — MIRRORED BY photon_explicitAxes(). */
    public static final float AXES_MARKER = 2f;

    private final ParticleConfig config;
    /** The renderer runtime this pass draws with (slot-or-config per field): the config's default runtime
     *  for the shared pass, or a per-emitter overriding runtime for an override pass. Custom GPU data
     *  still comes from the config. */
    private final ParticleRendererSetting.Runtime renderer;
    private final ParticleInstanceRenderer instanceBackend;
    private final List<ParticleInstanceRenderer> multiBackends = new ArrayList<>();
    private final CpuParticleRecords cpuRecords = new CpuParticleRecords();
    private final ParticleSorter particleSorter = new ParticleSorter();
    private boolean wantsTangent;
    private boolean wantsMeshAttr;
    /** Set between {@link #beginCpuRecords} and {@link #endCpuRecords}: the CPU queue writes records too. */
    @Nullable
    private CpuParticleRecords activeRecords;

    /** Per-frame camera state read by every billboard of a queue; see {@link #beginFrame}. */
    private float frameM00;
    private boolean frameOrthographic;
    private final Vector3f frameForward = new Vector3f();
    private final Vector3f frameUp = new Vector3f();
    private final BillboardQuad quad = new BillboardQuad();
    private final Vector3f quadNormal = new Vector3f();
    private final Vector3f stretchVelocity = new Vector3f();
    private final Vector3f relative = new Vector3f();
    private final Vector3f scaledAxis = new Vector3f();
    private final float[] uvFrame = new float[9];
    private float frameMaxParticleSize;
    /** The simulation space of the emitter the previous particle came from: a queue holds runs of one emitter. */
    @Nullable
    private IParticleEmitter spaceEmitter;
    private Matrix4f spaceTransform;
    private final Vector3f spaceScale = new Vector3f();
    private double frameCameraX, frameCameraY, frameCameraZ;
    // the camera relative to the FX origin of the emitter the previous particle came from
    private double spaceCameraX, spaceCameraY, spaceCameraZ;
    private final Vector3f particleRotation = new Vector3f();
    private final Vector3f particleSize = new Vector3f();

    public TileParticleRenderer(ParticleConfig config, ParticleRendererSetting.Runtime renderer) {
        this.config = config;
        this.renderer = renderer;
        this.instanceBackend = new ParticleInstanceRenderer(config, renderer);
    }

    private void beginFrame(Camera camera) {
        var projection = RenderSystem.getProjectionMatrix();
        frameM00 = projection.m00();
        frameOrthographic = ParticleSorter.isOrthographic(projection);
        frameForward.set(camera.getLookVector());
        frameUp.set(camera.getUpVector());
        frameMaxParticleSize = renderer.getMaxParticleSize();
        var cameraPosition = camera.getPosition();
        frameCameraX = cameraPosition.x;
        frameCameraY = cameraPosition.y;
        frameCameraZ = cameraPosition.z;
        spaceEmitter = null;
    }

    private void resolveSpace(TileParticle particle) {
        var emitter = particle.getEmitter();
        if (emitter != spaceEmitter) {
            spaceTransform = particle.getSpaceToFx();
            spaceScale.set(particle.getSpaceScale());
            spaceCameraX = frameCameraX - emitter.fxOriginX();
            spaceCameraY = frameCameraY - emitter.fxOriginY();
            spaceCameraZ = frameCameraZ - emitter.fxOriginZ();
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
            var src = renderer.getModelSource();
            var multi = src.asMultiMesh();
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
                notifyDynamicMesh(src);
                model = modelPassFor(src);
                primitives = primitiveCount(model.mesh());
            }
        }
        var records = activeRecords;
        // ⚠️ records are found by gl_VertexID / verts-per-particle, so every particle of a multi-mesh
        // queue is padded with degenerate quads to the largest sub-mesh
        int padTo = records != null && multiModels != null ? primitives : 0;
        if (records != null) {
            records.setVertsPerParticle(4 * primitives);
        }
        int uvMask = 0;
        var sortMode = renderer.getVertexSortingMode();
        // DISTANCE is left to vanilla's per-quad sort (see getSorting)
        if (sortMode != null && sortMode != RendererSetting.SortMode.NONE && sortMode != RendererSetting.SortMode.DISTANCE) {
            int sortedCount = particleSorter.sort(particles, sortMode, camera, partialTicks, frameOrthographic);
            try {
                for (int i = 0; i < sortedCount; i++) {
                    var tile = particleSorter.get(i);
                    var pass = multiModels != null ? multiModels[multiSource.pickMeshIndex(tile)] : model;
                    uvMask |= drawCpu(buffer, tile, camera, partialTicks, pass, padTo, records);
                }
            } finally {
                particleSorter.releaseReferences();
            }
        } else {
            for (var particle : particles) {
                if (particle instanceof TileParticle tile && tile.getDelay() <= 0) {
                    var pass = multiModels != null ? multiModels[multiSource.pickMeshIndex(tile)] : model;
                    uvMask |= drawCpu(buffer, tile, camera, partialTicks, pass, padTo, records);
                }
            }
        }
        releaseSpace();
        if (records != null) {
            records.setUvAnimMask(uvMask);
        }
    }

    /** Returns the UV0 bit of the particle's sheet mask when records are written, for photon_next_uv. */
    private int drawCpu(VertexConsumer buffer, TileParticle tile, Camera camera, float partialTicks,
                        @Nullable ModelPass pass, int padTo, @Nullable CpuParticleRecords records) {
        int emitted = renderParticle(buffer, tile, camera, partialTicks, pass);
        if (records == null) return 0;
        for (int i = emitted; i < padTo; i++) {
            for (int v = 0; v < 4; v++) {
                buffer.addVertex(0, 0, 0).setColor(0, 0, 0, 0).setUv(0, 0).setLight(0).setNormal(0, 0, 1);
            }
        }
        records.write(tile, partialTicks);
        var uvAnimation = tile.getRuntime().uvAnimation;
        if (pass == null) return uvAnimation.uvChannelMask(false) & 1;
        return pass.uvAnim() ? uvAnimation.uvChannelMask(true) & 1 : 0;
    }

    /** Collect per-particle records during the next {@link #renderQueue}, for a {@code PHOTON_CPU_DATA} draw. */
    public void beginCpuRecords(int particleCapacity) {
        cpuRecords.begin(config.additionalGPUDataSetting, particleCapacity);
        activeRecords = cpuRecords;
    }

    public void endCpuRecords() {
        if (activeRecords != null) {
            activeRecords.end();
            activeRecords = null;
        }
    }

    /** Bind the records {@link #endCpuRecords} uploaded — after {@code apply()}, the program bound. */
    public void bindCpuRecords(ShaderInstance shader) {
        cpuRecords.bind(shader);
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
        var animation = source.vertexAnimation();
        // a table baked for a different vertex count would be indexed past its end; the rest pose is the
        // safe reading of "these two disagree"
        boolean usable = animation != null && animation.vertexCount() == mesh.vertexCount();
        return new ModelPass(mesh,
                source.hasAtlasUV() && !renderer.isUseBlockUV() && mesh.spriteBounds().length > 0,
                renderer.isShade(), resolvedModelPivot(mesh),
                usable ? animation : null, usable ? animation.table() : null,
                !blockAtlasUV(source));
    }

    private boolean blockAtlasUV(IModelSource source) {
        return source.hasAtlasUV() && renderer.isUseBlockUV();
    }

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
        var x = (float) (localPos.x - spaceCameraX);
        var y = (float) (localPos.y - spaceCameraY);
        var z = (float) (localPos.z - spaceCameraZ);

        var color = particle.getRealColor(partialTicks);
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
            var transform = new Matrix4f().translate(x, y, z)
                    .rotate(computeModelQuaternion(particle, rotation, camera, partialTicks))
                    .scale(size.mul(spaceScale));
            var mesh = model.mesh();
            // ⚠️ A baked pose table is not only the instanced path's business: GPU instancing is off by
            // default, and without this a per-particle-phase model drew its rest pose and never moved.
            int poseBase = poseBaseFor(model.animation(), particle, partialTicks);
            var table = poseBase < 0 ? null : model.table();
            var modelUvRect = model.uvAnim() && (particle.getRuntime().uvAnimation.uvChannelMask(true) & 1) != 0
                    ? particle.getRealUVs(partialTicks) : null;
            // the normal matrix depends on the particle, not the face — it used to be rebuilt per quad
            var normalMat = transform.normal(new Matrix3f());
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
     * A colour channel for the CPU vertex path, clamped to [0, 1]: the vanilla vertex formats store it in a
     * byte, so an HDR value past 1 would otherwise wrap around (1.5 comes out darker than 1). Only the
     * instanced path, whose colour is a float attribute, keeps the HDR range.
     */
    static float vertexColor(float value) {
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
    /** Scratch for the per-instance model pivot; see {@link #uploadInstances}. */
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
            float customX = config.additionalGPUDataSetting.sampleCustomStream0X(particle, partialTicks);
            raw = phase[0] + customX * phase[2];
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

    /** Set by the render pass each frame from the emitter's Tangent renderer setting; see {@link #uploadInstances}. */
    public void setWantsTangent(boolean wantsTangent) {
        this.wantsTangent = wantsTangent;
        instanceBackend.setWantsTangent(wantsTangent);
        for (var b : multiBackends) b.setWantsTangent(wantsTangent);
    }

    public void setWantsMeshAttributes(boolean wantsMeshAttr) {
        this.wantsMeshAttr = wantsMeshAttr;
        instanceBackend.setWantsMeshAttributes(wantsMeshAttr);
        for (var b : multiBackends) b.setWantsMeshAttributes(wantsMeshAttr);
    }

    /**
     * The UV channels a texture sheet drives across these particles (see UVAnimationSetting#channelMask),
     * for the shader's {@code PhotonUvAnimMask}. One mask per draw: particles whose sheet is off upload
     * the identity frame, so they are unaffected by another emitter's mask in the same pass.
     */
    public int uvAnimMask(Collection<IParticle> particles) {
        boolean model = renderer.getRenderMode() == ParticleRendererSetting.Mode.Model;
        int full = model ? 15 : 1;
        int mask = 0;
        ParticleRuntime last = null;
        for (var p : particles) {
            if (p instanceof TileParticle tile) {
                var runtime = tile.getRuntime();
                if (runtime == last) continue;
                last = runtime;
                mask |= runtime.uvAnimation.uvChannelMask(model);
                if (mask == full) break;
            }
        }
        return mask;
    }

    public void setUvAnimMask(int uvAnimMask) {
        instanceBackend.setUvAnimMask(uvAnimMaskFor(instanceBackend, uvAnimMask));
        for (var b : multiBackends) b.setUvAnimMask(uvAnimMaskFor(b, uvAnimMask));
    }

    private int uvAnimMaskFor(ParticleInstanceRenderer backend, int mask) {
        return renderer.getRenderMode() == ParticleRendererSetting.Mode.Model && blockAtlasUV(backend.modelSource())
                ? mask & ~1 : mask;
    }

    /** Whether this pass draws from a baked pose table, which picks the shader variant. */
    public boolean usesVertexAnimation() {
        return instanceBackend.vertexAnimation() != null;
    }

    public boolean usesCustomVatPhase() {
        var anim = instanceBackend.vertexAnimation();
        return anim != null && anim.usesCustomPhase();
    }

    /** Tell a provider this frame's draw read from it — its cue to keep the allocation alive. */
    private static void notifyDynamicMesh(IModelSource source) {
        var dynamic = source.asDynamic();
        if (dynamic != null) {
            dynamic.onDrawn();
        }
    }

    private void syncBackend(ParticleInstanceRenderer backend, ParticleRendererSetting.Mode renderMode) {
        backend.setWantsTangent(wantsTangent);
        backend.setWantsMeshAttributes(wantsMeshAttr);
        if (backend.isInitialized()) {
            if (backend.wasBuiltForModel() != (renderMode == ParticleRendererSetting.Mode.Model)) {
                // a runtime renderMode override crossed the Model/non-Model boundary: the PER-INSTANCE
                // layout differs too, so everything goes
                backend.dispose();
            } else if (backend.staticGeometryStale()) {
                backend.rebuildStaticGeometry();
            } else if (backend.geometryStale()) {
                backend.updateGeometry(); // same model, new pose
            }
        }
        if (renderMode == ParticleRendererSetting.Mode.Model) {
            notifyDynamicMesh(backend.modelSource());
        }
    }

    private ParticleInstanceRenderer multiBackend(int index) {
        while (multiBackends.size() <= index) {
            int slot = multiBackends.size();
            var b = new ParticleInstanceRenderer(config, renderer, () -> {
                var src = renderer.getModelSource();
                var multi = src.asMultiMesh();
                if (multi == null) return src;
                return renderer.showsOwnTexture() ? multi.meshAt(slot).textured() : multi.meshAt(slot);
            });
            b.setWantsTangent(wantsTangent);
            b.setWantsMeshAttributes(wantsMeshAttr);
            multiBackends.add(b);
        }
        return multiBackends.get(index);
    }

    private TileParticle[] multiOrder = new TileParticle[0];
    private int[] multiMesh = new int[0];
    private int lastMultiUploads;
    private int lastMultiDraws;

    /** Diagnostics: sub-mesh uploads and instanced draws of the last {@link #drawMultiInstanced}. */
    public int lastMultiUploads() {
        return lastMultiUploads;
    }

    public int lastMultiDraws() {
        return lastMultiDraws;
    }

    /**
     * One instanced backend per sub-mesh, uploaded once and drawn per material pass: unsorted, one draw per
     * sub-mesh; sorted, one draw per run of consecutive same-mesh particles, which keeps the cross-mesh order.
     */
    public boolean drawMultiInstanced(MultiMeshModelSource multi, List<MaterialSetting> materials,
                                      Collection<IParticle> particles, Camera camera, float partialTicks,
                                      long baseChannelMask, long vatChannelMask, boolean baseCustomUsed,
                                      int uvAnimMask) {
        lastMultiUploads = 0;
        lastMultiDraws = 0;
        int meshCount = multi.meshCount();
        if (meshCount <= 0 || particles.isEmpty()) return false;
        while (multiBackends.size() > meshCount) {
            multiBackends.removeLast().dispose();
        }
        beginFrame(camera);

        // one record layout for every sub-mesh: a mask that flipped per sub-mesh would relayout every frame
        boolean anyVat = false, anyCustomVat = false;
        for (int m = 0; m < meshCount; m++) {
            var anim = multi.meshAt(m).vertexAnimation();
            if (anim != null) {
                anyVat = true;
                anyCustomVat |= anim.usesCustomPhase();
            }
        }
        var setting = config.additionalGPUDataSetting;
        setting.setMaterialMask(baseChannelMask | (anyVat ? vatChannelMask : 0L));
        setting.setCustomDataMaterialUsed(baseCustomUsed || anyCustomVat);
        if (setting.attribRelayoutNeeded()) {
            dispose();
        }

        int count = collectMultiOrder(multi, particles, camera, partialTicks);
        try {
            var counts = new int[meshCount];
            for (int i = 0; i < count; i++) counts[multiMesh[i]]++;
            var contexts = new MaterialContext[meshCount];
            for (int m = 0; m < meshCount; m++) {
                if (counts[m] == 0) continue;
                var backend = multiBackend(m);
                backend.setUvAnimMask(uvAnimMaskFor(backend, uvAnimMask));
                syncBackend(backend, ParticleRendererSetting.Mode.Model);
                if (!uploadSubMesh(backend, m, count, camera, partialTicks, setting)) {
                    counts[m] = 0;
                    continue;
                }
                lastMultiUploads++;
                boolean vat = backend.vertexAnimation() != null;
                boolean tangent = renderer.isTangent();
                contexts[m] = vat
                        ? (tangent ? MaterialContext.PARTICLE_MODEL_INSTANCE_VAT_TANGENT : MaterialContext.PARTICLE_MODEL_INSTANCE_VAT)
                        : (tangent ? MaterialContext.PARTICLE_MODEL_INSTANCE_TANGENT : MaterialContext.PARTICLE_MODEL_INSTANCE);
            }
            var runs = multiRuns(count, counts, meshCount);
            if (runs.length == 0) return false;
            var textures = renderer.showsOwnTexture() ? new int[meshCount] : null;
            for (int m = 0; textures != null && m < meshCount; m++) {
                if (counts[m] > 0) textures[m] = multiBackends.get(m).modelSource().texture();
            }
            for (var materialSetting : materials) {
                for (int pass = 0, passes = materialSetting.passes(); pass < passes; pass++) {
                    materialSetting.pre(pass);
                    var material = materialSetting.getMaterial();
                    MaterialContext current = null;
                    ShaderInstance shader = null;
                    for (int r = 0; r < runs.length; r += 3) {
                        int mesh = runs[r];
                        var ctx = contexts[mesh];
                        if (ctx != current || textures != null) {
                            if (current != null) material.end(current);
                            if (textures != null) OwnTexture.show(textures[mesh]);
                            current = ctx;
                            var begun = material.begin(ctx);
                            RenderSystem.setShader(() -> begun);
                            shader = begun;
                        }
                        multiBackends.get(mesh).drawRange(shader, runs[r + 1], runs[r + 2]);
                        lastMultiDraws++;
                    }
                    if (current != null) material.end(current);
                    materialSetting.post();
                }
            }
            return true;
        } finally {
            Arrays.fill(multiOrder, 0, count, null);
            releaseSpace();
        }
    }

    /** The draw order into {@link #multiOrder}, each particle's sub-mesh into {@link #multiMesh}. */
    private int collectMultiOrder(MultiMeshModelSource multi, Collection<IParticle> particles, Camera camera,
                                  float partialTicks) {
        int capacity = particles.size();
        if (multiOrder.length < capacity) {
            multiOrder = new TileParticle[capacity];
            multiMesh = new int[capacity];
        }
        int count = 0;
        var sortMode = renderer.getVertexSortingMode();
        if (sortMode != null && sortMode != RendererSetting.SortMode.NONE) {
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
        int meshCount = multi.meshCount();
        for (int i = 0; i < count; i++) {
            multiMesh[i] = Math.clamp(multi.pickMeshIndex(multiOrder[i]), 0, meshCount - 1);
        }
        return count;
    }

    /** Sub-mesh {@code mesh}'s particles, in draw order, into its backend. */
    private boolean uploadSubMesh(ParticleInstanceRenderer backend, int mesh, int count, Camera camera,
                                  float partialTicks, AdditionalGPUDataSetting setting) {
        var photonMesh = backend.modelSource().getMesh();
        if (photonMesh.isEmpty()) return false;
        int instances = 0;
        for (int i = 0; i < count; i++) if (multiMesh[i] == mesh) instances++;
        var buffer = backend.beginUpload(instances);
        if (buffer == null) return false;
        var dataBuffer = setting.hasDataRecord() ? backend.beginDataUpload(instances) : null;
        var customBuffer = setting.hasCustomRecord() ? backend.beginCustomUpload(instances) : null;
        var pivot = resolvedModelPivot(photonMesh);
        for (int i = 0; i < count; i++) {
            if (multiMesh[i] != mesh) continue;
            writeInstance(multiOrder[i], ParticleRendererSetting.Mode.Model, pivot, camera, partialTicks,
                    buffer, setting, dataBuffer, customBuffer);
        }
        if (dataBuffer != null) backend.endDataUpload(dataBuffer);
        if (customBuffer != null) backend.endCustomUpload(customBuffer);
        backend.checkInstanceStride(buffer.position(), instances);
        backend.endUpload(buffer, instances);
        return true;
    }

    /**
     * Draw ranges as (mesh, first, count) triples. Unsorted: one per sub-mesh. Sorted: one per run of the
     * sorted order, {@code first} counting that sub-mesh's earlier particles.
     */
    private int[] multiRuns(int count, int[] counts, int meshCount) {
        var sortMode = renderer.getVertexSortingMode();
        var runs = new int[Math.max(3, (sortMode != null && sortMode != RendererSetting.SortMode.NONE ? count : meshCount) * 3)];
        int n = 0;
        if (sortMode == null || sortMode == RendererSetting.SortMode.NONE) {
            for (int m = 0; m < meshCount; m++) {
                if (counts[m] == 0) continue;
                runs[n++] = m;
                runs[n++] = 0;
                runs[n++] = counts[m];
            }
            return Arrays.copyOf(runs, n);
        }
        var uploaded = new int[meshCount];
        int i = 0;
        while (i < count) {
            int mesh = multiMesh[i];
            int end = i + 1;
            while (end < count && multiMesh[end] == mesh) end++;
            if (counts[mesh] > 0) {
                runs[n++] = mesh;
                runs[n++] = uploaded[mesh];
                runs[n++] = end - i;
            }
            uploaded[mesh] += end - i;
            i = end;
        }
        return Arrays.copyOf(runs, n);
    }

    /**
     * Fill and upload the per-instance data for this pass's particles. Returns true if any
     * instance was uploaded (the VAO is left bound for {@link #drawInstanced}).
     */
    public boolean uploadInstances(Collection<IParticle> particles, Camera camera, float partialTicks) {
        var renderMode = renderer.getRenderMode();
        syncBackend(instanceBackend, renderMode);
        var buffer = instanceBackend.beginUpload(particles.size());
        if (buffer == null) return false;
        beginFrame(camera);
        var setting = config.additionalGPUDataSetting;
        var dataBuffer = setting.hasDataRecord() ? instanceBackend.beginDataUpload(particles.size()) : null;
        var customBuffer = setting.hasCustomRecord() ? instanceBackend.beginCustomUpload(particles.size()) : null;
        var modelPivot = renderMode == ParticleRendererSetting.Mode.Model
                ? resolvedModelPivot(instanceBackend.modelSource().getMesh())
                : renderer.getModelPivot();

        var instanceCount = 0;
        var sortMode = renderer.getVertexSortingMode();
        if (sortMode != null && sortMode != RendererSetting.SortMode.NONE) {
            int sortedCount = particleSorter.sort(particles, sortMode, camera, partialTicks, frameOrthographic);
            try {
                for (int i = 0; i < sortedCount; i++) {
                    writeInstance(particleSorter.get(i), renderMode, modelPivot, camera, partialTicks,
                            buffer, setting, dataBuffer, customBuffer);
                    instanceCount++;
                }
            } finally {
                particleSorter.releaseReferences();
            }
        } else {
            for (var p : particles) {
                if (!(p instanceof TileParticle particle) || particle.getDelay() > 0) continue;
                writeInstance(particle, renderMode, modelPivot, camera, partialTicks,
                        buffer, setting, dataBuffer, customBuffer);
                instanceCount++;
            }
        }
        releaseSpace();

        if (dataBuffer != null) {
            instanceBackend.endDataUpload(dataBuffer);
        }
        if (customBuffer != null) {
            instanceBackend.endCustomUpload(customBuffer);
        }
        instanceBackend.checkInstanceStride(buffer.position(), instanceCount);
        instanceBackend.endUpload(buffer, instanceCount);
        return instanceCount > 0;
    }

    private void writeInstance(TileParticle particle, ParticleRendererSetting.Mode renderMode,
                               Vector3f modelPivot, Camera camera,
                               float partialTicks, FloatBuffer buffer, AdditionalGPUDataSetting setting,
                               @Nullable FloatBuffer dataBuffer, @Nullable FloatBuffer customBuffer) {
        resolveSpace(particle);
        var localPos = particle.getRawSimPos(partialTicks, relative).mulPosition(spaceTransform);
        var x = (float) (localPos.x - spaceCameraX);
        var y = (float) (localPos.y - spaceCameraY);
        var z = (float) (localPos.z - spaceCameraZ);

        var color = particle.getRealColor(partialTicks);
        var rotation = particle.getRealRotation(partialTicks, particleRotation);
        var size = particle.getRealSize(partialTicks, particleSize);
        var scale = spaceScale;
        var light = particle.getRealLight(partialTicks);

        if (renderMode == ParticleRendererSetting.Mode.Model) {
            var quaternion = computeModelQuaternion(particle, rotation, camera, partialTicks);
            float scaleX = scale.x * size.x, scaleY = scale.y * size.y, scaleZ = scale.z * size.z;
            // ⚠️ applied here rather than baked, so the geometry buffer holds nothing but the
            // mesh. The shader does rot * (aPos * iScale) + iPos, so a baked aPos + pivot is
            // exactly rot * (pivot * iScale) added to iPos.
            if (modelPivot.x != 0f || modelPivot.y != 0f || modelPivot.z != 0f) {
                var offset = quaternion.transform(
                        instancePivot.set(modelPivot.x * scaleX, modelPivot.y * scaleY, modelPivot.z * scaleZ));
                x += offset.x;
                y += offset.y;
                z += offset.z;
            }
            buffer.put(x).put(y).put(z);
            buffer.put(scaleX).put(scaleY).put(scaleZ);
            buffer.put(quaternion.x).put(quaternion.y).put(quaternion.z).put(quaternion.w);
            buffer.put(color.x).put(color.y).put(color.z).put(color.w);
            buffer.put(Float.intBitsToFloat(light));
        } else {
            realUVs(particle, partialTicks);
            computeQuad(particle, renderMode, camera, partialTicks, x, y, z, size, scale, rotation);
            var q = quad;
            buffer.put(q.center.x).put(q.center.y).put(q.center.z);
            if (q.explicit) {
                // iSize is unused; iScale and iRot.xyz carry the two half axes
                buffer.put(1f).put(1f);
                buffer.put(q.axisX.x).put(q.axisX.y).put(q.axisX.z);
                buffer.put(q.axisY.x).put(q.axisY.y).put(q.axisY.z).put(AXES_MARKER);
            } else {
                buffer.put(q.sizeX).put(q.sizeY);
                buffer.put(q.scale.x).put(q.scale.y).put(q.scale.z);
                buffer.put(q.rotation.x).put(q.rotation.y).put(q.rotation.z).put(q.rotation.w);
            }
            buffer.put(color.x).put(color.y).put(color.z).put(color.w);
            // uv vec4 (u0, v1, u1, v0): flip v
            buffer.put(q.flipU ? uvFrame[2] : uvFrame[0]).put(uvFrame[3])
                    .put(q.flipU ? uvFrame[0] : uvFrame[2]).put(uvFrame[1]);
            buffer.put(Float.intBitsToFloat(light));
        }

        // legacy per-channel attributes (custom shaders), + packed record for the data TBO (shadergraph)
        if (setting.hasAttribs()) {
            setting.uploadAttribs(particle, buffer, partialTicks);
        }
        if (dataBuffer != null) {
            setting.uploadDataRecord(particle, dataBuffer, partialTicks);
        }
        if (customBuffer != null) {
            setting.uploadCustomRecord(particle, customBuffer, partialTicks);
        }
    }

    public void drawInstanced(ShaderInstance shader) {
        instanceBackend.drawWithShader(shader);
    }

    /**
     * Full GL teardown of the instanced resources. Call when the render mode / model / instance
     * layout changes (not for capacity growth).
     */
    public void dispose() {
        instanceBackend.dispose();
        for (var b : multiBackends) b.dispose();
        multiBackends.clear();
        cpuRecords.close();
    }

    // ---------------------------------------------------------------------
    // shared orientation math (used by BOTH the CPU and instanced paths)
    // ---------------------------------------------------------------------

    /** One billboard into {@link #quad}; {@code x, y, z} is the particle relative to the camera. */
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
        float ratio = widthCapRatio(q, 1, 0, 2 * size.x, x, y, z);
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
    private float widthCapRatio(BillboardQuad q, float ax, float ay, float size, float x, float y, float z) {
        float max = frameMaxParticleSize;
        if (!(max > 0f) || !Float.isFinite(max) || !(Math.abs(frameM00) > 0f)) return 1f;
        float depth = Math.abs(frameForward.x * x + frameForward.y * y + frameForward.z * z);
        float viewportWidth = 2f * (frameOrthographic ? 1f : depth) / Math.abs(frameM00);
        float absWidth = Math.abs(size) * q.rotation.transform(scaledAxis.set(ax, ay, 0)).mul(q.scale).length();
        float cap = viewportWidth * max;
        return absWidth > cap && absWidth > 0f ? cap / absWidth : 1f;
    }

    private Vector3f cameraVelocity(Camera camera, float scale) {
        return stretchVelocity.zero().fma(scale, CameraMotion.velocity(camera));
    }

    /** Unity's stretched billboard: speed in blocks/second, Size Y stretched, the particle at the head. */
    private void unityStretch(TileParticle particle, Camera camera, Vector3f size, Vector3f spaceScale, Vector3f rotation) {
        var velocity = stretchVelocity.set(particle.getRealVelocity()).mul(20f);
        float camVelScale = renderer.getCameraVelocityScale();
        if (camVelScale != 0f && Float.isFinite(camVelScale)) {
            velocity.fma(-camVelScale, CameraMotion.velocity(camera));
        }
        if (!velocity.isFinite()) velocity.zero();
        var q = quad;
        StretchedBillboardGeometry.unity(q, relative.set(q.center), frameForward, frameUp, frameM00, frameOrthographic,
                velocity, 2 * size.x, 2 * size.y, spaceScale, rotation.z,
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

        Vector3f dirToCam = new Vector3f(q.center).negate();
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
        q.sizeY = size.y * widthCapRatio(q, 0, 1, 2 * size.y, q.center.x, q.center.y, q.center.z);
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
