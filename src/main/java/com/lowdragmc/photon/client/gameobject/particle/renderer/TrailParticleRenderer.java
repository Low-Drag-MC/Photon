package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailAdditionalGPUDataSetting;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailHistoryWindow;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.render.PhotonCameraUtils;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;
import javax.annotation.ParametersAreNonnullByDefault;
import java.nio.FloatBuffer;
import java.util.Collection;

/**
 * Renders {@link TrailParticle}s as a camera-facing ribbon. The CPU path ({@link #renderQueue})
 * emits a triangle strip with degenerate-triangle stitching between trails. The 26.1 GPU-instanced path
 * ({@link #fillInstances}) uploads one instance per segment via {@link #collectRenderPoints}, which
 * replicates the CPU point selection (head push with the oldest tail's color/width, and for per-vertex
 * lifetimes the dead-prefix skipping and oldest-live-tail partial-tick lerp); the ribbon expansion itself
 * is mirrored in the TRAIL_INSTANCE branch of photon:particle.glsl. Both paths skip segments shorter than
 * {@link TrailHistoryWindow#COINCIDENT_DISTANCE_SQ}, keeping the later point. Every trail must have had
 * {@link TrailParticle#prepareForRender} called for the frame first ({@link #prepareAll}). Render-thread
 * only (scratch state).
 */
@ParametersAreNonnullByDefault
public class TrailParticleRenderer {

    // ------------------------------------------------------------------
    // per-trail collection scratch (reused; render thread only)
    // ------------------------------------------------------------------
    private float[] px = new float[0], py = new float[0], pz = new float[0];
    private float[] width = new float[0];
    private float[] cr = new float[0], cg = new float[0], cb = new float[0], ca = new float[0];
    private float[] u = new float[0];
    /** Per-point channel pair staged into the setting before each segment's upload (1.21 parity). */
    private float[] pointT = new float[0], pointLife = new float[0];
    private float scratchV0, scratchV1;
    private int scratchLight;

    public TrailParticleRenderer() {
    }

    // ---------------------------------------------------------------------
    // CPU path (unchanged strip emission)
    // ---------------------------------------------------------------------

    /**
     * Readies every live trail of {@code particles} for this frame ({@link TrailParticle#prepareForRender}) and
     * returns how many render tails they hold, the bound the instanced capacities are sized from.
     */
    public static int prepareAll(Iterable<IParticle> particles, float partialTicks) {
        int tails = 0;
        for (var p : particles) {
            if (p instanceof TrailParticle trail && trail.getDelay() <= 0) {
                trail.prepareForRender(partialTicks);
                tails += trail.getRenderTails().size();
            }
        }
        return tails;
    }

    public void renderQueue(VertexConsumer buffer, Collection<IParticle> particles, Camera camera, float partialTicks) {
        for (var particle : particles) {
            if (particle instanceof TrailParticle trailParticle && trailParticle.getDelay() <= 0) {
                trailParticle.prepareForRender(partialTicks);
                renderTrail(buffer, trailParticle,
                        PhotonCameraUtils.facingEye(camera),
                        PhotonCameraUtils.renderOrigin(camera),
                        partialTicks);
            }
        }
    }

    /** {@code eye} drives the ribbon-facing math; {@code origin} is what emitted positions are relative
     *  to — distinct in the editor scene, where the camera's position() is intentionally ZERO. */
    void renderTrail(VertexConsumer buffer, TrailParticle particle, Vector3f eye, Vector3f origin, float partialTicks) {
        var tails = particle.getRenderTails();
        boolean legacyLerp = !particle.isFrameProjected();
        var color = particle.getRealColor(partialTicks);
        var light = particle.getRealLight(partialTicks);

        Vector3f lastNormal = null;
        Vector3f lastFaceNormal = null;
        Vector3f lastUp = null;

        int tailSize = tails.size();
        Vector3f headPos = legacyLerp ? particle.getHeadPosition(partialTicks) : null;
        boolean pushHead = legacyLerp;
        if (pushHead && tailSize > 0) {
            Vector3f lastPos = tails.getPosition(tailSize - 1);
            if (lastPos.equals(headPos)) {
                pushHead = false;
            }
        }

        if (pushHead) {
            // the oldest tail's color/width, as per-vertex trails always drew their live head
            var headColor = tailSize > 0 ? tails.getColor(0) : new Vector4f(1, 1, 1, 1);
            var headWidth = tailSize > 0 ? tails.getWidth(0) : 0f;
            var headTail = new TrailParticle.Tail(headPos, 100, headColor, headWidth);
            tails.add(headTail);
        }

        try {
        var lerpDur = 0f;
        var t = 0f;
        if (legacyLerp) {
            var rawTails = particle.getRawTails();
            if (rawTails.size() > 1) {
                lerpDur = rawTails.getLifeTime(1) - rawTails.getLifeTime(0);
                if (lerpDur > 1e-6f) {
                    t = 1 - (rawTails.getLifeTime(0) + 1 - partialTicks) / lerpDur;
                }
            }
        }
        int size = tails.size();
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

            // basic
            Vector3f tailPos = tails.getPosition(i);
            Vector3f next = tails.getPosition(i + 1);
            // apply interpolation for tail
            if (lerpDur > 1e-6f) {
                if (currT <= t && t <= nextT && nextT - currT > 1e-6f) {
                    tailPos = tailPos.lerp(next, (t - currT) / (nextT - currT));
                }
            }

            Vector3f curr = new Vector3f(tailPos);
            Vector3f vec = new Vector3f(next).sub(curr);
            if (!(vec.lengthSquared() > TrailHistoryWindow.COINCIDENT_DISTANCE_SQ)) {
                continue;
            }
            Vector3f toTail = new Vector3f(curr).sub(eye);
            Vector3f normal = new Vector3f(vec).cross(toTail).normalize();
            if (!normal.isFinite()) {
                // the segment points straight at the camera
                if (lastNormal == null) continue;
                normal = lastNormal;
            }

            if (lastNormal == null) lastNormal = normal;

            Vector3f avgNormal = new Vector3f(lastNormal).add(normal).div(2);
            Vector3f up = new Vector3f(tailPos).add(new Vector3f(avgNormal).mul(tails.getWidth(i))).sub(origin);
            Vector3f down = new Vector3f(tailPos).add(new Vector3f(avgNormal).mul(-tails.getWidth(i))).sub(origin);
            Vector3f faceNormal = new Vector3f(avgNormal).cross(vec).normalize();
            if (!faceNormal.isFinite()) {
                faceNormal = lastFaceNormal != null ? lastFaceNormal : new Vector3f(0, 1, 0);
            }

            var tailColor = tails.getColor(i);
            float ta = color.w() * tailColor.w();
            float tr = color.x() * tailColor.x();
            float tg = color.y() * tailColor.y();
            float tb = color.z() * tailColor.z();

            Vector4f uvs = particle.getUVs(i, size, partialTicks);
            float u0 = uvs.x(), u1 = uvs.z(), v0 = uvs.y(), v1 = uvs.w();

            // 1. push first strip segment
            if (lastUp == null) {
                pushVertex(buffer, light, up, faceNormal, tr, tg, tb, ta, u0, v0);
                pushVertex(buffer, light, up, faceNormal, tr, tg, tb, ta, u0, v0);
            }

            // 2. push next segment
            pushVertex(buffer, light, up, faceNormal, tr, tg, tb, ta, u0, v0);
            pushVertex(buffer, light, down, faceNormal, tr, tg, tb, ta, u0, v1);

            // 保留 last
            lastUp = up;
            lastNormal = normal;
            lastFaceNormal = faceNormal;
        }

        // handle head segment
        int headIndex = size - 1;
        // 修改 head segment 处理
        if (headIndex > 0 && lastNormal != null) {
            Vector3f head = tails.getPosition(headIndex);

            // 注意这里，直接用 lastNormal

            Vector3f up = new Vector3f(head).add(new Vector3f(lastNormal).mul(tails.getWidth(headIndex))).sub(origin);
            Vector3f down = new Vector3f(head).add(new Vector3f(lastNormal).mul(-tails.getWidth(headIndex))).sub(origin);

            var headColor = tails.getColor(headIndex);
            float ta = color.w() * headColor.w();
            float tr = color.x() * headColor.x();
            float tg = color.y() * headColor.y();
            float tb = color.z() * headColor.z();

            Vector4f uvs = particle.getUVs(headIndex - 1, size, partialTicks);
            float u1 = uvs.z(), v0 = uvs.y(), v1 = uvs.w();

            // 继续用之前的 u1、v0、v1
            pushVertex(buffer, light, up, lastFaceNormal, tr, tg, tb, ta, u1, v0);
            pushVertex(buffer, light, down, lastFaceNormal, tr, tg, tb, ta, u1, v1);
            lastUp = up;
        }

        // 3. **Degenerate triangle 插入**
        if (lastUp != null) {
            pushVertex(buffer, light, lastUp, lastFaceNormal, 0, 0, 0, 0, 0, 0); // 重复点1
            pushVertex(buffer, light, lastUp, lastFaceNormal, 0, 0, 0, 0, 0, 0); // 重复点2
        }

        } finally {
            if (pushHead) {
                tails.removeLast();
            }
        }
    }

    private static void pushVertex(VertexConsumer buffer, int light, Vector3f pos, Vector3f normal, float r, float g, float b, float a, float u, float v) {
        buffer.addVertex(pos.x, pos.y, pos.z).setUv(u, v)
                .setColor(TileParticleRenderer.vertexColor(r), TileParticleRenderer.vertexColor(g),
                        TileParticleRenderer.vertexColor(b), TileParticleRenderer.vertexColor(a))
                .setLight(light).setNormal(normal.x, normal.y, normal.z);
    }

    // ---------------------------------------------------------------------
    // instanced path
    // ---------------------------------------------------------------------

    /** Instanced fill: 4 floats per segment (point index, packed light, v0, v1) into {@code instances}, 12 per point
     *  (pos+width, premultiplied colour, u; endpoint-padded) into {@code points}, plus the data records. */
    public int fillInstances(Collection<IParticle> particles, Camera camera, float partialTicks,
                             FloatBuffer instances, FloatBuffer points,
                             TrailAdditionalGPUDataSetting setting,
                             @Nullable FloatBuffer dataBuffer,
                             @Nullable FloatBuffer customBuffer) {
        var instanceCount = 0;
        var pointCount = 0;
        // EYE-relative points: the shader's facing math treats point coords as eye→point vectors
        // (editor SceneCamera position() is ZERO); ModelOffset shifts back to render-origin space
        var cameraPos = PhotonCameraUtils.facingEye(camera);
        for (var p : particles) {
            if (!(p instanceof TrailParticle trail) || trail.getDelay() > 0) continue;
            var count = collectRenderPoints(trail, cameraPos, partialTicks);
            if (count < 2) continue;
            // padded point block: bitwise copies of the first/last point keep the shader's neighbor
            // fetches (c-1 / c+2) inside this trail and its endpoint-fallback equality tests holding
            putPointTexels(points, 0);
            for (int j = 0; j < count; j++) {
                putPointTexels(points, j);
            }
            putPointTexels(points, count - 1);
            var base = pointCount + 1;
            pointCount += count + 2;
            for (int i = 0; i < count - 1; i++) {
                instances.put(Float.intBitsToFloat(base + i)).put(Float.intBitsToFloat(scratchLight));
                instances.put(scratchV0).put(scratchV1);
                // stage the per-point channel pair before any upload — also the representative segment
                // t/length the per-segment custom-data sampling reads (curr endpoint)
                if (setting.hasAttribs() || dataBuffer != null || customBuffer != null) {
                    setting.setSegmentValues(pointT[i], pointT[i + 1], pointLife[i], pointLife[i + 1]);
                }
                if (setting.hasAttribs()) {
                    setting.uploadAttribs(trail, instances, camera, partialTicks);
                }
                if (dataBuffer != null) {
                    setting.uploadDataRecord(trail, dataBuffer, camera, partialTicks);
                }
                if (customBuffer != null) {
                    setting.uploadCustomRecord(trail, customBuffer, partialTicks);
                }
                instanceCount++;
            }
        }
        return instanceCount;
    }

    /** Writes one point's 3 texels (12 floats: pos+width / premultiplied color / u,v0,v1 padding)
     *  from the scratch arrays — mirrors the TRAIL point layout read by photon:particle.glsl. */
    private void putPointTexels(FloatBuffer pointBuffer, int j) {
        // T0: pos + width
        pointBuffer.put(px[j]).put(py[j]).put(pz[j]).put(width[j]);
        // T1: premultiplied color
        pointBuffer.put(cr[j]).put(cg[j]).put(cb[j]).put(ca[j]);
        // T2: u + spare
        pointBuffer.put(u[j]).put(0f).put(0f).put(0f);
    }

    /**
     * Builds the camera-relative render-point list of one trail into the scratch arrays,
     * mirroring the CPU strip's point selection exactly: pushed head (lifeTime 100, oldest
     * tail's color/width), dead-prefix + passed-segment skipping, the partial-tick lerp of
     * the oldest live point, and coincident points merged into the later one. Returns the
     * number of points (0 or 1 = nothing to render).
     */
    public int collectRenderPoints(TrailParticle particle, Vector3f cameraPos, float partialTicks) {
        var tails = particle.getRenderTails();
        boolean legacyLerp = !particle.isFrameProjected();
        var color = particle.getRealColor(partialTicks);
        scratchLight = particle.getRealLight(partialTicks);

        int tailSize = tails.size();
        Vector3f headPos = legacyLerp ? particle.getHeadPosition(partialTicks) : null;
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
            var rawTails = particle.getRawTails();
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

            Vector3f pos = isPushedHead ? headPos : tails.getPosition(j);
            if (j == k && lerpFirst) {
                Vector3f next = (pushHead && j + 1 == n - 1) ? headPos : tails.getPosition(j + 1);
                pos = new Vector3f(pos).lerp(next, lerpFactor);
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
                    var headColor = tails.getColor(0);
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
                var tailColor = tails.getColor(j);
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
                var uvs = particle.getUVs(j, n, partialTicks);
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
}
