package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.ColorBytes;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailHistoryWindow;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.Arrays;
import java.util.Collection;

/**
 * Renders {@link TrailParticle}s as a camera-facing ribbon. The CPU path ({@link #renderQueue})
 * emits a triangle strip with degenerate-triangle stitching between trails. The GPU-instanced path
 * ({@link #uploadInstances}/{@link #drawInstanced}, backed by {@link TrailInstanceRenderer}) uploads
 * one instance per segment via {@link #collectRenderPoints}, which replicates the CPU point selection
 * (head push with the oldest tail's color/width, and for per-vertex lifetimes the dead-prefix skipping
 * and oldest-live-tail partial-tick lerp); the ribbon expansion itself is mirrored in the
 * TRAIL_INSTANCE branch of photon:particle.glsl. Both paths skip segments shorter than
 * {@link TrailHistoryWindow#COINCIDENT_DISTANCE_SQ}, keeping the later point. Render-thread only
 * (scratch state).
 */
@OnlyIn(Dist.CLIENT)
@ParametersAreNonnullByDefault
public class TrailParticleRenderer {

    private final TrailConfig config;
    private final TrailInstanceRenderer instanceBackend;

    // ------------------------------------------------------------------
    // per-trail collection scratch (reused; render thread only)
    // ------------------------------------------------------------------
    private float[] px = new float[0], py = new float[0], pz = new float[0];
    private float[] width = new float[0];
    private float[] cr = new float[0], cg = new float[0], cb = new float[0], ca = new float[0];
    private float[] u = new float[0];
    private float[] pointT = new float[0], pointLife = new float[0];
    private float scratchV0, scratchV1;
    private int scratchLight;
    // GPU path: the side reach of each collected point (+, -) and the solver's input
    private float[] pointSides = new float[0], sidePositions = new float[0], sideOffsets = new float[0],
            sideView = new float[0], segmentSides = new float[0];
    // CPU path: the strip's sections, held until their side reach is known
    private float[] stripPos = new float[0], stripOffset = new float[0], stripView = new float[0], stripFace = new float[0],
            stripUv = new float[0], stripSides = new float[0];
    private int[] stripColor = new int[0];
    private int stripCount;
    private final Vector3f scratchPosition = new Vector3f(), scratchNext = new Vector3f();
    private final Vector4f scratchColor = new Vector4f(), scratchUvs = new Vector4f();

    public TrailParticleRenderer(TrailConfig config) {
        this.config = config;
        this.instanceBackend = new TrailInstanceRenderer(TrailInstanceRenderer.Records.of(config));
    }

    // ---------------------------------------------------------------------
    // CPU path (unchanged strip emission)
    // ---------------------------------------------------------------------

    public void renderQueue(VertexConsumer buffer, Collection<IParticle> particles, Camera camera, float partialTicks) {
        var cameraPos = new Vector3f();
        for (var particle : particles) {
            if (particle instanceof TrailParticle trailParticle && trailParticle.getDelay() <= 0) {
                trailParticle.getEmitter().fxCameraPosition(camera, cameraPos);
                trailParticle.prepareForRender(partialTicks);
                renderTrail(buffer, trailParticle, cameraPos, partialTicks);
            }
        }
    }

    void renderTrail(VertexConsumer buffer, TrailParticle particle, Vector3f cameraPos, float partialTicks) {
        var tails = particle.getFxRenderTails();
        boolean legacyLerp = !particle.isFrameProjected();
        var color = particle.getRealColor(partialTicks);
        var light = particle.getRealLight(partialTicks);

        stripCount = 0;

        int tailSize = tails.size();
        Vector3f headPos = legacyLerp ? particle.getHeadFxPosition(partialTicks) : null;
        boolean pushHead = legacyLerp;
        if (pushHead && tailSize > 0) {
            Vector3f lastPos = tails.getPosition(tailSize - 1);
            if (lastPos.equals(headPos)) {
                pushHead = false;
            }
        }

        if (pushHead) {
            // the oldest tail's color/width, as per-vertex trails always drew their live head
            var headColor = tailSize > 0 ? particle.getPushedHeadColor(tails) : new Vector4f(1, 1, 1, 1);
            var headWidth = tailSize > 0 ? tails.getWidth(0) : 0f;
            var headTail = new TrailParticle.Tail(headPos, 100, headColor, headWidth);
            tails.add(headTail);
        }

        try {
        var lerpDur = 0f;
        var t = 0f;
        if (legacyLerp) {
            var rawTails = particle.getFxRawTails();
            if (rawTails.size() > 1) {
                lerpDur = rawTails.getLifeTime(1) - rawTails.getLifeTime(0);
                if (lerpDur > 1e-6f) {
                    t = 1 - (rawTails.getLifeTime(0) + 1 - partialTicks) / lerpDur;
                }
            }
        }
        int size = tails.size();
        var pos = scratchPosition;
        var next = scratchNext;
        var tailColor = scratchColor;
        var uvs = scratchUvs;
        boolean hasSide = false;
        float widthSum = 0;
        float lastX = 0, lastY = 0, lastZ = 0;
        float faceX = 0, faceY = 1, faceZ = 0;
        for (int i = 0; i < size - 1; i++) {
            // skip dead tails
            if (legacyLerp && (tails.getLifeTime(i) - partialTicks < 0f && tails.getLifeTime(i + 1) - partialTicks < 0)) {
                continue;
            }
            var currT = 0f;
            var nextT = 0f;
            if (lerpDur > 1e-6f) {
                currT = tails.getLifeTime(i) / lerpDur;
                nextT = tails.getLifeTime(i + 1) / lerpDur;
                if (nextT < t) continue;
            }

            tails.getPosition(i, pos);
            tails.getPosition(i + 1, next);
            if (lerpDur > 1e-6f && currT <= t && t <= nextT && nextT - currT > 1e-6f) {
                pos.lerp(next, (t - currT) / (nextT - currT));
            }
            float vx = next.x - pos.x, vy = next.y - pos.y, vz = next.z - pos.z;
            if (!(vx * vx + vy * vy + vz * vz > TrailHistoryWindow.COINCIDENT_DISTANCE_SQ)) {
                continue;
            }
            float x = pos.x - cameraPos.x, y = pos.y - cameraPos.y, z = pos.z - cameraPos.z;
            float sx = vy * z - vz * y, sy = vz * x - vx * z, sz = vx * y - vy * x;
            float length = sx * sx + sy * sy + sz * sz;
            if (length > 0f && Float.isFinite(length)) {
                float inverse = (float) (1 / Math.sqrt(length));
                sx *= inverse;
                sy *= inverse;
                sz *= inverse;
            } else {
                // the segment points straight at the camera
                if (!hasSide) continue;
                sx = lastX;
                sy = lastY;
                sz = lastZ;
            }
            if (!hasSide) {
                lastX = sx;
                lastY = sy;
                lastZ = sz;
                hasSide = true;
            }
            float ax = (lastX + sx) * 0.5f, ay = (lastY + sy) * 0.5f, az = (lastZ + sz) * 0.5f;
            float fx = ay * vz - az * vy, fy = az * vx - ax * vz, fz = ax * vy - ay * vx;
            length = fx * fx + fy * fy + fz * fz;
            if (length > 0f && Float.isFinite(length)) {
                float inverse = (float) (1 / Math.sqrt(length));
                faceX = fx * inverse;
                faceY = fy * inverse;
                faceZ = fz * inverse;
            }
            float width = tails.getWidth(i);
            widthSum += width;
            particle.getUVs(i, size, partialTicks, uvs);
            stripSection(x, y, z, ax * width, ay * width, az * width, faceX, faceY, faceZ,
                    color, tails.getColor(i, tailColor), uvs.x, uvs.y, uvs.w);
            lastX = sx;
            lastY = sy;
            lastZ = sz;
        }

        int headIndex = size - 1;
        if (headIndex > 0 && hasSide) {
            tails.getPosition(headIndex, pos);
            float width = tails.getWidth(headIndex);
            particle.getUVs(headIndex - 1, size, partialTicks, uvs);
            // the head takes the last segment's side as it is, and continues with its u1
            stripSection(pos.x - cameraPos.x, pos.y - cameraPos.y, pos.z - cameraPos.z, lastX * width, lastY * width, lastZ * width,
                    faceX, faceY, faceZ, color, tails.getColor(headIndex, tailColor), uvs.z, uvs.y, uvs.w);
        }
        flushStrip(buffer, light, !particle.getConfig().isSquashTextureInTurns(), widthSum < 0 ? -1 : 1);

        } finally {
            if (pushHead) {
                tails.removeLast();
            }
        }
    }

    private void stripSection(float x, float y, float z, float offsetX, float offsetY, float offsetZ,
                              float faceX, float faceY, float faceZ, Vector4f color, Vector4f tailColor, float u, float v0, float v1) {
        ensureStrip(stripCount + 1);
        int p = 3 * stripCount;
        stripPos[p] = x;
        stripPos[p + 1] = y;
        stripPos[p + 2] = z;
        stripOffset[p] = offsetX;
        stripOffset[p + 1] = offsetY;
        stripOffset[p + 2] = offsetZ;
        view(stripView, p, x, y, z);
        stripFace[p] = faceX;
        stripFace[p + 1] = faceY;
        stripFace[p + 2] = faceZ;
        int c = 4 * stripCount;
        stripColor[c] = ColorBytes.vertex(color.x * tailColor.x);
        stripColor[c + 1] = ColorBytes.vertex(color.y * tailColor.y);
        stripColor[c + 2] = ColorBytes.vertex(color.z * tailColor.z);
        stripColor[c + 3] = ColorBytes.vertex(color.w * tailColor.w);
        stripUv[p] = u;
        stripUv[p + 1] = v0;
        stripUv[p + 2] = v1;
        stripCount++;
    }

    /** Pushes the held sections as one strip, each side pulled in where the turn is too tight for it. */
    private void flushStrip(VertexConsumer buffer, int light, boolean cropTexture, float facing) {
        int n = stripCount;
        stripCount = 0;
        if (n == 0) return;
        RibbonSides.scales(stripPos, stripOffset, stripView, n, facing, stripSides);
        float lastX = 0, lastY = 0, lastZ = 0;
        for (int k = 0; k < n; k++) {
            int p = 3 * k, c = 4 * k;
            float plus = stripSides[2 * k], minus = stripSides[2 * k + 1];
            float upX = stripPos[p] + stripOffset[p] * plus, upY = stripPos[p + 1] + stripOffset[p + 1] * plus,
                    upZ = stripPos[p + 2] + stripOffset[p + 2] * plus;
            float v0 = stripUv[p + 1], v1 = stripUv[p + 2];
            if (cropTexture) {
                float mid = (v0 + v1) * 0.5f;
                v0 = RibbonSides.cut(v0, mid, plus);
                v1 = RibbonSides.cut(v1, mid, minus);
            }
            if (k == 0) {
                pushVertex(buffer, light, upX, upY, upZ, p, c, stripUv[p], v0);
                pushVertex(buffer, light, upX, upY, upZ, p, c, stripUv[p], v0);
            }
            pushVertex(buffer, light, upX, upY, upZ, p, c, stripUv[p], v0);
            pushVertex(buffer, light, stripPos[p] - stripOffset[p] * minus, stripPos[p + 1] - stripOffset[p + 1] * minus,
                    stripPos[p + 2] - stripOffset[p + 2] * minus, p, c, stripUv[p], v1);
            lastX = upX;
            lastY = upY;
            lastZ = upZ;
        }
        // degenerate end
        int p = 3 * (n - 1);
        for (int i = 0; i < 2; i++) {
            buffer.addVertex(lastX, lastY, lastZ).setUv(0, 0).setColor(0, 0, 0, 0).setLight(light)
                    .setNormal(stripFace[p], stripFace[p + 1], stripFace[p + 2]);
        }
    }

    private void pushVertex(VertexConsumer buffer, int light, float x, float y, float z, int p, int c, float u, float v) {
        buffer.addVertex(x, y, z).setUv(u, v)
                .setColor(stripColor[c], stripColor[c + 1], stripColor[c + 2], stripColor[c + 3])
                .setLight(light).setNormal(stripFace[p], stripFace[p + 1], stripFace[p + 2]);
    }

    /** The unit direction from the camera to a camera-relative point. */
    private static void view(float[] out, int p, float x, float y, float z) {
        float distance = (float) Math.sqrt(x * x + y * y + z * z);
        float inverse = distance > 0f ? 1f / distance : 0f;
        out[p] = x * inverse;
        out[p + 1] = y * inverse;
        out[p + 2] = z * inverse;
    }

    private void ensureStrip(int count) {
        if (stripSides.length >= 2 * count) return;
        int capacity = Math.max(count, Math.max(stripSides.length, 64));
        stripPos = Arrays.copyOf(stripPos, 3 * capacity);
        stripOffset = Arrays.copyOf(stripOffset, 3 * capacity);
        stripView = Arrays.copyOf(stripView, 3 * capacity);
        stripFace = Arrays.copyOf(stripFace, 3 * capacity);
        stripColor = Arrays.copyOf(stripColor, 4 * capacity);
        stripUv = Arrays.copyOf(stripUv, 3 * capacity);
        stripSides = Arrays.copyOf(stripSides, 2 * capacity);
    }

    // ---------------------------------------------------------------------
    // instanced path
    // ---------------------------------------------------------------------

    /**
     * Fill and upload one instance per rendered trail segment, with the per-point data uploaded
     * once into the point buffer texture (vertex pulling). Returns true if any instance was
     * uploaded (the VAO is left bound for {@link #drawInstanced}). Like the tile path, the
     * additional-data selection comes from the pass-owning config (batched passes share it).
     */
    public boolean uploadInstances(Collection<IParticle> particles, Camera camera, float partialTicks) {
        // capacity pre-scan (upper bounds: one segment per tail incl. the pushed head;
        // points = tails + pushed head + 2 pads)
        var instanceCapacity = 0;
        var pointCapacity = 0;
        for (var p : particles) {
            if (p instanceof TrailParticle trail && trail.getDelay() <= 0) {
                trail.prepareForRender(partialTicks);
                instanceCapacity += trail.getFxRenderTails().size();
                pointCapacity += trail.getFxRenderTails().size() + 3;
            }
        }
        if (instanceCapacity == 0) return false;

        var buffer = instanceBackend.beginUpload(instanceCapacity);
        if (buffer == null) return false;
        var pointBuffer = instanceBackend.beginPointUpload(pointCapacity);
        if (pointBuffer == null) return false;

        var setting = config.additionalGPUDataSetting;
        var dataBuffer = setting.hasDataRecord() ? instanceBackend.beginDataUpload(instanceCapacity) : null;
        var customBuffer = setting.hasCustomRecord() ? instanceBackend.beginCustomUpload(instanceCapacity) : null;
        var instanceCount = 0;
        var pointCount = 0;
        var cameraPos = new Vector3f();
        for (var p : particles) {
            if (!(p instanceof TrailParticle trail) || trail.getDelay() > 0) continue;
            trail.getEmitter().fxCameraPosition(camera, cameraPos);
            var count = collectFxRenderPoints(trail, cameraPos, partialTicks);
            if (count < 2) continue;
            collectSides(count);
            float cropTexture = trail.getConfig().isSquashTextureInTurns() ? 0 : 1;

            // padded point block: bitwise copies of the first/last point keep the shader's
            // neighbor fetches (c-1 / c+2) inside this trail and make its endpoint-fallback
            // equality tests hold
            putPointTexels(pointBuffer, 0, cropTexture);
            for (int j = 0; j < count; j++) {
                putPointTexels(pointBuffer, j, cropTexture);
            }
            putPointTexels(pointBuffer, count - 1, cropTexture);
            var base = pointCount + 1; // index of the first real point
            pointCount += count + 2;

            for (int i = 0; i < count - 1; i++) {
                // iSeg ivec2 (point index of the segment's curr point, packed light)
                buffer.put(Float.intBitsToFloat(base + i)).put(Float.intBitsToFloat(scratchLight));
                // iSegV vec2 (v0, v1)
                buffer.put(scratchV0).put(scratchV1);

                // stage the per-point channel pair (point_t/point_life) before any upload — this is also
                // the representative segment t/length the per-segment custom-data sampling reads (curr end)
                if (setting.hasAttribs() || dataBuffer != null || customBuffer != null) {
                    setting.setSegmentValues(pointT[i], pointT[i + 1], pointLife[i], pointLife[i + 1]);
                }
                if (setting.hasAttribs()) {
                    setting.uploadAttribs(trail, buffer, partialTicks);
                }
                if (dataBuffer != null) {
                    setting.uploadDataRecord(trail, dataBuffer, partialTicks);
                }
                if (customBuffer != null) {
                    setting.uploadCustomRecord(trail, customBuffer, partialTicks);
                }
                instanceCount++;
            }
        }

        if (dataBuffer != null) {
            instanceBackend.endDataUpload(dataBuffer);
        }
        if (customBuffer != null) {
            instanceBackend.endCustomUpload(customBuffer);
        }
        instanceBackend.endPointUpload(pointBuffer);
        instanceBackend.endUpload(buffer, instanceCount);
        return instanceCount > 0;
    }

    /** Writes one point's {@link TrailInstanceRenderer#POINT_TEXELS} texels from the scratch arrays. */
    private void putPointTexels(java.nio.FloatBuffer pointBuffer, int j, float cropTexture) {
        // T0: pos + width
        pointBuffer.put(px[j]).put(py[j]).put(pz[j]).put(width[j]);
        // T1: premultiplied color
        pointBuffer.put(cr[j]).put(cg[j]).put(cb[j]).put(ca[j]);
        // T2: u, how far the up / down side reaches, whether v is cut with them
        pointBuffer.put(u[j]).put(pointSides[2 * j]).put(pointSides[2 * j + 1]).put(cropTexture);
    }

    /**
     * The side reach of each collected point into {@link #pointSides}, from the sections TRAIL_INSTANCE builds: the mean
     * of the neighbouring segments' camera-facing sides (not renormalized) times the width, with the shader's
     * fallbacks for a segment pointing at the camera; the ends take their one segment's side.
     */
    private void collectSides(int count) {
        if (pointSides.length < 2 * count) {
            int capacity = Math.max(count, Math.max(pointSides.length, 64));
            pointSides = new float[2 * capacity];
            sidePositions = new float[3 * capacity];
            sideOffsets = new float[3 * capacity];
            sideView = new float[3 * capacity];
            segmentSides = new float[3 * capacity];
        }
        for (int j = 0; j + 1 < count; j++) {
            float sx = px[j + 1] - px[j], sy = py[j + 1] - py[j], sz = pz[j + 1] - pz[j];
            // cross(segment, point)
            float cx = sy * pz[j] - sz * py[j], cy = sz * px[j] - sx * pz[j], cz = sx * py[j] - sy * px[j];
            float length = cx * cx + cy * cy + cz * cz;
            float inverse = length > 1e-30f ? (float) (1 / Math.sqrt(length)) : 0f;
            segmentSides[3 * j] = cx * inverse;
            segmentSides[3 * j + 1] = cy * inverse;
            segmentSides[3 * j + 2] = cz * inverse;
        }
        var current = scratchPosition;
        var previous = scratchNext;
        float widthSum = 0;
        for (int j = 0; j < count; j++) {
            int segment = Math.min(j, count - 2);
            segmentSide(segment, count, current);
            // the shader's nPrev: the previous segment's own side, else this one's (and the ends have just the one)
            boolean end = j == 0 || j == count - 1;
            if (end || !side(j - 1, previous)) previous.set(current);
            int p = 3 * j;
            sidePositions[p] = px[j];
            sidePositions[p + 1] = py[j];
            sidePositions[p + 2] = pz[j];
            sideOffsets[p] = (previous.x + current.x) * 0.5f * width[j];
            sideOffsets[p + 1] = (previous.y + current.y) * 0.5f * width[j];
            sideOffsets[p + 2] = (previous.z + current.z) * 0.5f * width[j];
            view(sideView, p, px[j], py[j], pz[j]);
            widthSum += width[j];
        }
        RibbonSides.scales(sidePositions, sideOffsets, sideView, count, widthSum < 0 ? -1 : 1, pointSides);
    }

    /** The shader's nCurr of segment {@code s}: its own side, else the previous one's, else the next one's, else any. */
    private void segmentSide(int s, int count, Vector3f dest) {
        if (side(s, dest) || side(Math.max(s - 1, 0), dest) || side(Math.min(s + 1, count - 2), dest)) return;
        float sx = px[s + 1] - px[s], sy = py[s + 1] - py[s], sz = pz[s + 1] - pz[s];
        dest.set(sx, sy, sz);
        if (dest.lengthSquared() > 1e-30f) dest.normalize();
        else dest.set(0, 1, 0);
        float nx = dest.x;
        dest.cross(Math.abs(nx) > 0.9f ? 0 : 1, Math.abs(nx) > 0.9f ? 1 : 0, 0).negate().normalize();
    }

    private boolean side(int s, Vector3f dest) {
        float x = segmentSides[3 * s], y = segmentSides[3 * s + 1], z = segmentSides[3 * s + 2];
        if (x == 0f && y == 0f && z == 0f) return false;
        dest.set(x, y, z);
        return true;
    }

    /**
     * Builds the camera-relative render-point list of one trail into the scratch arrays,
     * mirroring the CPU strip's point selection exactly: pushed head (lifeTime 100, oldest
     * tail's color/width), dead-prefix + passed-segment skipping, the partial-tick lerp of
     * the oldest live point, and coincident points merged into the later one. Returns the
     * number of points (0 or 1 = nothing to render).
     *
     * @deprecated Photon no longer calls this; use {@link #collectFxRenderPoints}.
     */
    @Deprecated
    public int collectRenderPoints(TrailParticle particle, Vector3f cameraPos, float partialTicks) {
        var emitter = particle.getEmitter();
        var cameraFx = emitter.isFxOriginZero() ? cameraPos
                : emitter.worldToFx(cameraPos.x, cameraPos.y, cameraPos.z, new Vector3f());
        return collectFxRenderPoints(particle, cameraFx, partialTicks);
    }

    /** {@link #collectRenderPoints} with the camera in the FX space of the trail's effect ({@link IFXObject#fxCameraPosition}). */
    public int collectFxRenderPoints(TrailParticle particle, Vector3f cameraPos, float partialTicks) {
        var tails = particle.getFxRenderTails();
        boolean legacyLerp = !particle.isFrameProjected();
        var color = particle.getRealColor(partialTicks);
        scratchLight = particle.getRealLight(partialTicks);

        int tailSize = tails.size();
        Vector3f headPos = legacyLerp ? particle.getHeadFxPosition(partialTicks) : null;
        boolean pushHead = legacyLerp;
        if (pushHead && tailSize > 0) {
            Vector3f lastPos = tails.getPosition(tailSize - 1);
            if (lastPos.equals(headPos)) {
                pushHead = false;
            }
        }
        // logical point list = tails plus (optionally) the head; n mirrors the CPU strip's size
        int n = tailSize + (pushHead ? 1 : 0);
        if (n < 2) return 0;

        var lerpDur = 0f;
        var t = 0f;
        if (legacyLerp) {
            var rawTails = particle.getFxRawTails();
            // the CPU path pushes the head into the tails it draws; when those are the raw tails, the head
            // (lifeTime 100) takes part in this lerp
            int rawSize = rawTails.size() + (pushHead && rawTails == tails ? 1 : 0);
            if (rawSize > 1) {
                float life1 = rawTails.size() > 1 ? rawTails.getLifeTime(1) : 100;
                lerpDur = life1 - rawTails.getLifeTime(0);
                if (lerpDur > 1e-6f) {
                    t = 1 - (rawTails.getLifeTime(0) + 1 - partialTicks) / lerpDur;
                }
            }
        }

        // first rendered segment k — the skipped segments form a prefix (lifetimes grow with index)
        int k = -1;
        boolean lerpFirst = false;
        float lerpFactor = 0;
        for (int i = 0; i < n - 1; i++) {
            float lifeI = (pushHead && i == n - 1) ? 100 : tails.getLifeTime(i);
            float lifeI1 = (pushHead && i + 1 == n - 1) ? 100 : tails.getLifeTime(i + 1);
            if (legacyLerp && lifeI - partialTicks < 0f && lifeI1 - partialTicks < 0) continue;
            if (lerpDur > 1e-6f) {
                var currT = lifeI / lerpDur;
                var nextT = lifeI1 / lerpDur;
                if (nextT < t) continue;
                k = i;
                if (currT <= t && t <= nextT && nextT - currT > 1e-6f) {
                    lerpFirst = true;
                    lerpFactor = (t - currT) / (nextT - currT);
                }
            } else {
                k = i;
            }
            break;
        }
        if (k == -1) return 0;

        ensureScratch(n - k);
        float lifetime = Math.max(particle.getLifetimeSupplier().get(), 1.0E-5f);
        float uLast = 0;
        int idx = -1;
        float prevX = 0, prevY = 0, prevZ = 0;

        for (int j = k; j < n; j++) {
            boolean isPushedHead = pushHead && j == n - 1;

            Vector3f pos = isPushedHead ? scratchPosition.set(headPos) : tails.getPosition(j, scratchPosition);
            if (j == k && lerpFirst) {
                pos.lerp((pushHead && j + 1 == n - 1) ? headPos : tails.getPosition(j + 1, scratchNext), lerpFactor);
            }
            if (idx < 0 || !(pos.distanceSquared(prevX, prevY, prevZ) <= TrailHistoryWindow.COINCIDENT_DISTANCE_SQ)) {
                idx++;
            }
            prevX = pos.x;
            prevY = pos.y;
            prevZ = pos.z;
            px[idx] = pos.x - cameraPos.x;
            py[idx] = pos.y - cameraPos.y;
            pz[idx] = pos.z - cameraPos.z;

            // the pushed head takes the OLDEST tail's color/width, matching the CPU path
            float tcr, tcg, tcb, tca, tw;
            if (isPushedHead) {
                if (tailSize > 0) {
                    var headColor = particle.getPushedHeadColor(tails);
                    tcr = headColor.x();
                    tcg = headColor.y();
                    tcb = headColor.z();
                    tca = headColor.w();
                    tw = tails.getWidth(0);
                } else {
                    tcr = tcg = tcb = tca = 1;
                    tw = 0;
                }
            } else {
                var tailColor = tails.getColor(j, scratchColor);
                tcr = tailColor.x();
                tcg = tailColor.y();
                tcb = tailColor.z();
                tca = tailColor.w();
                tw = tails.getWidth(j);
            }
            cr[idx] = color.x() * tcr;
            cg[idx] = color.y() * tcg;
            cb[idx] = color.z() * tcb;
            ca[idx] = color.w() * tca;
            width[idx] = tw;

            // per-point u: segment j's u0; the head point continues with the last segment's u1
            if (j <= n - 2) {
                var uvs = particle.getUVs(j, n, partialTicks, scratchUvs);
                u[idx] = uvs.x();
                if (j == k) {
                    scratchV0 = uvs.y();
                    scratchV1 = uvs.w();
                }
                if (j == n - 2) {
                    uLast = uvs.z();
                }
            } else {
                u[idx] = uLast;
            }

            // per-point channels
            pointT[idx] = j / (n - 1f);
            float life = isPushedHead ? 100 : tails.getLifeTime(j);
            pointLife[idx] = 1 - Math.min(Math.max(life / lifetime, 0f), 1f);
        }
        return idx + 1;
    }

    /** Point {@code index} of the last {@link #collectRenderPoints} call, camera-relative. */
    public Vector3f renderPoint(int index, Vector3f dest) {
        return dest.set(px[index], py[index], pz[index]);
    }

    private void ensureScratch(int count) {
        if (px.length >= count) return;
        int capacity = Math.max(count, Math.max(px.length * 2, 64));
        px = new float[capacity];
        py = new float[capacity];
        pz = new float[capacity];
        width = new float[capacity];
        cr = new float[capacity];
        cg = new float[capacity];
        cb = new float[capacity];
        ca = new float[capacity];
        u = new float[capacity];
        pointT = new float[capacity];
        pointLife = new float[capacity];
    }

    public void drawInstanced(ShaderInstance shader) {
        instanceBackend.drawWithShader(shader);
    }

    /**
     * Full GL teardown of the instanced resources. Call when the instance layout changes
     * (not for capacity growth).
     */
    public void dispose() {
        instanceBackend.dispose();
    }
}
