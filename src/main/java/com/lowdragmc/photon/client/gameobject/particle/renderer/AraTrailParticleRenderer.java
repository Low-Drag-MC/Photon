package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailAdditionalGPUDataSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.ColorBytes;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailConfig;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailSamplingMode;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle.CurveFrame;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle.Point;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.ElasticArray;
import com.lowdragmc.photon.client.render.PhotonWorldRenderState;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.Camera;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

import javax.annotation.ParametersAreNonnullByDefault;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;

import static com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle.EPSILON;

/**
 * Renders {@link AraTrailParticle}s: builds the trail-space triangle mesh from the simulated
 * points each frame and emits it camera-relative. STATEFUL (mesh scratch buffers) — one instance
 * per config's render pass; rendering is confined to the render thread, so shared scratch is safe.
 * The particle itself only simulates points; all mesh generation lives here.
 */
@ParametersAreNonnullByDefault
public class AraTrailParticleRenderer {

    private final AraTrailConfig config;

    public AraTrailParticleRenderer(AraTrailConfig config) {
        this.config = config;
        // a world FX drops its emitters without destroying them, and a GL buffer outlives the object that dropped it
        AutoCloseCleaner.registerRenderThread(this, tubeBuffers);
    }

    // ---- mesh scratch (rebuilt per trail per frame) ----
    private final List<Vector3f> vertices = new ArrayList<>();
    private final List<Vector3f> normals = new ArrayList<>();
    private final List<Vector4f> tangents = new ArrayList<>();
    private final List<Vector2f> uvs = new ArrayList<>();
    private final List<Vector4f> vertColors = new ArrayList<>();
    private final IntList tris = new IntArrayList();
    private final IntList discontinuities = new IntArrayList();
    private final ElasticArray<Point> renderablePoints = new ElasticArray<>(Point.class);

    // ---- per-point frame state (mutated while walking the trail) ----
    private final Vector3f nextV = new Vector3f(0);
    private final Vector3f prevV = new Vector3f(0);
    private final Vector3f vertex = new Vector3f(0);
    private Vector3f normal = new Vector3f(0);
    private Vector3f bitangent = new Vector3f(0);
    private Vector4f tangent = new Vector4f(0, 0, 0, 1);
    private final Vector4f texTangent = new Vector4f(0);
    private final Vector2f uv = new Vector2f(0);
    private Vector4f color;
    // ---- per-point walk outputs shared between the mesh path and the instanced collector ----
    private float walkSectionThickness;
    private float walkNormalizedLength;
    private float walkNormalizedSegmentLife;
    private int flatVa;
    private int flatVb;
    // per walked point of a flat ribbon: RibbonSides.scales' input and result, and where the sink put the point
    private float[] walkPositions = new float[0];
    private float[] walkOffsets = new float[0];
    private float[] walkNormals = new float[0];
    private float[] walkSides = new float[0];
    private int[] walkTargets = new int[0];
    private int walkSideCount;

    // reused per-trail life snapshot for renderAgedSpans (render thread only)
    private float[] savedLivesPool = new float[0];
    private float[] savedPositionsPool = new float[0];
    // how far along the drawn trail each span's newest point lies from the head
    private float[] spanHeadDistance = new float[0];
    private float walkHeadDistance;

    // ---- instanced-collection scratch (active during fillInstances; render thread only) ----
    private final Matrix4f collectMatrix = new Matrix4f();
    private final Vector3f collectTmp = new Vector3f();
    @Nullable
    private FloatBuffer collectPointBuffer;
    @Nullable
    private FloatBuffer collectDataBuffer;
    @Nullable
    private FloatBuffer collectCustomBuffer;
    private boolean collectTube;
    private int collectPointCount;
    private int collectSpanBase;
    private int collectSpanCount;
    private int collectInstanceCount;
    private float[] spanPointT = new float[0];
    private float[] spanPointLife = new float[0];

    /** Visits one discontinuity-delimited span [start..end] (inclusive) of the aged point list. */
    private interface SpanVisitor {
        void visit(int start, int end);
    }

    /** Receives one walked point of a span, with the frame state staged in the walk fields. */
    private interface PointSink {
        void point(AraTrailParticle particle, Point[] data, int i, int count, CurveFrame frame, float vCoord);
    }

    public void renderQueue(VertexConsumer buffer, Collection<IParticle> particles, Camera camera, float partialTicks) {
        for (var particle : particles) {
            if (particle instanceof AraTrailParticle trail) {
                renderTrail(buffer, trail, camera, partialTicks);
            }
        }
    }

    /**
     * Updates the trail mesh to be seen from the camera and emits it. The trail is simulated in the particle's updateTick;
     * the only change made here is what Frame / Fixed Rate sampling records up to this frame.
     */
    private void renderTrail(VertexConsumer buffer, AraTrailParticle particle, Camera camera, float partialTicks) {
        particle.updateDynamicData(partialTicks);
        particle.sampleFrame(partialTicks);
        clearMeshData();

        var points = particle.getFxPoints();

        // We need at least two points to create a trail mesh.
        if (points.size() > 1) {
            var fxToTrail = particle.getFxToTrail();
            // facing math needs the true eye (the editor SceneCamera's position() is intentionally ZERO)
            Vector3f localCamPosition = fxToTrail.transformPosition(particle.emitter.fxCameraPosition(camera, new Vector3f()));

            renderAgedSpans(particle, fxToTrail, partialTicks,
                    (start, end) -> updateSegmentMesh(particle, start, end, localCamPosition));

            // safe after the state restore: reads only the mesh lists, fxToTrail and the camera
            renderMesh(particle, buffer, particle.emitter.fxRenderOrigin(camera, new Vector3f()));
        }
    }

    /**
     * Runs the render-time point mutations (partial-tick aging, physics extrapolation, head snap), visits
     * every discontinuity-delimited span, and restores the points — shared by the CPU mesh build
     * and the instanced collector so both see identical aged point state.
     */
    private void renderAgedSpans(AraTrailParticle particle, Matrix4f fxToTrail, float partialTicks, SpanVisitor visitor) {
        var config = particle.config;
        var points = particle.getFxPoints();

        // ---- per-frame tail smoothing (render-only, non-destructive; restored in finally) ----
        // The sim removes points at the 20 TPS tick, so the tail would pop a whole segment each 0.05s.
        // Here we "age" the trail by the current frame fraction so the tail recedes continuously between
        // ticks: getRenderablePoints cuts the trail where life crosses 0, so its last segment shrinks to zero
        // instead of vanishing, and segment-over-time tapers advance smoothly. Reverted after the mesh build.
        float elapsedTicks = partialTicks * particle.tickSpan();
        float ageAmt = elapsedTicks / 20f;   // life (seconds) elapsed since last tick
        if (savedLivesPool.length < points.size()) {
            savedLivesPool = new float[Math.max(points.size(), savedLivesPool.length * 2)];
        }
        float[] savedLives = savedLivesPool; // scoped to this trail: restored in the finally below
        for (int i = 0; i < points.size(); ++i) savedLives[i] = points.get(i).life;
        // physics only steps at the tick: carry the points the elapsed fraction further so they don't hop at 20 Hz
        boolean extrapolated = elapsedTicks > 0 && particle.runtime.physics.isEnable();
        if (extrapolated) {
            if (savedPositionsPool.length < points.size() * 3) {
                savedPositionsPool = new float[Math.max(points.size() * 3, savedPositionsPool.length * 2)];
            }
            for (int i = 0; i < points.size(); ++i) {
                var position = points.get(i).position;
                savedPositionsPool[i * 3] = position.x;
                savedPositionsPool[i * 3 + 1] = position.y;
                savedPositionsPool[i * 3 + 2] = position.z;
            }
        }
        // Keep the head smooth between ticks: snap the stored last point to the partial-tick emitter pose (position,
        // orientation, texcoord) for the mesh build only, then restore it so the tick sim never sees it (render
        // and tick are both on the client thread, sequential — no concurrent observation). Where the newest point is to
        // stay put, the frame draws a point of its own there instead (placeFrameHeadFx), taken off again below.
        Point head = (!particle.isRemoved() && config.emit && !points.getLast().discontinuous) ? points.getLast() : null;
        Point frameHead = null;
        Vector3f savedHead = null, savedNormal = null, savedTangent = null;
        float savedTexcoord = 0;
        if (head != null) {
            savedHead = head.position;
            savedNormal = head.normal;
            savedTangent = head.tangent;
            savedTexcoord = head.texcoord;
        }
        try {
            for (int i = 0; i < points.size(); ++i) points.get(i).life -= ageAmt;
            if (extrapolated) particle.extrapolatePhysics(elapsedTicks);
            if (head != null) frameHead = particle.placeFrameHeadFx(fxToTrail, partialTicks);
            // get discontinuous point indices:
            discontinuities.clear();
            for (int i = 0; i < points.size(); ++i)
                if (points.get(i).discontinuous || i == points.size() - 1) discontinuities.add(i);

            float maxLength = particle.runtime.maxLength.get();
            boolean limited = maxLength > 0f && Float.isFinite(maxLength);
            if (limited) measureSpans(points);
            // visit each trail segment span:
            int start = 0;
            for (int i = 0; i < discontinuities.size(); ++i) {
                walkHeadDistance = limited ? spanHeadDistance[i] : 0;
                if (!limited || walkHeadDistance < maxLength) visitor.visit(start, discontinuities.getInt(i));
                start = discontinuities.getInt(i) + 1;
            }
        } finally {
            if (frameHead != null) points.removeLast();
            for (int i = 0; i < points.size(); ++i) points.get(i).life = savedLives[i];
            if (head != null) { // restore before any tick observes it
                head.position = savedHead;
                head.normal = savedNormal;
                head.tangent = savedTangent;
                head.texcoord = savedTexcoord;
            }
            if (extrapolated) {
                // by value and last: the head restore above may have swapped the vector instances
                for (int i = 0; i < points.size(); ++i) {
                    points.get(i).position.set(savedPositionsPool[i * 3], savedPositionsPool[i * 3 + 1], savedPositionsPool[i * 3 + 2]);
                }
            }
        }
    }

    /**
     * Clears all mesh data: vertices, normals, tangents, etc. Called at the beginning of every trail.
     */
    private void clearMeshData() {
        vertices.clear();
        normals.clear();
        tangents.clear();
        uvs.clear();
        vertColors.clear();
        tris.clear();
    }

    private ElasticArray<Point> getRenderablePoints(AraTrailParticle particle, int start, int end) {
        var config = particle.config;
        var points = particle.getFxPoints();
        renderablePoints.clear();

        if (config.smoothness <= 1) {
            // the dead end is kept until the point after it dies too (and float lives can keep it a tick longer): cut it
            // where life crosses 0, as the spline below does
            Point culled = null;
            for (int i = start; i <= end; ++i)
                culled = appendAlive(points.get(i), culled, false);
            return renderablePoints;
        }

        var data = points.getData();

        // calculate sample size in normalized coordinates:
        float samplesize = 1.0f / config.smoothness;

        Point interpolated = new Point(new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f(), new Vector4f(1, 1, 1, 1), 0, 0, 0);
        Point culled = null;

        for (int i = start; i < end; ++i) {

            int i_1 = i == start ? start : i - 1;
            int i2 = i == end - 1 ? end : i + 2;
            int i1 = i + 1;

            float pax = data[i_1].position.x(), pay = data[i_1].position.y(), paz = data[i_1].position.z();
            float vax = data[i_1].velocity.x(), vay = data[i_1].velocity.y(), vaz = data[i_1].velocity.z();
            float tax = data[i_1].tangent.x(), tay = data[i_1].tangent.y(), taz = data[i_1].tangent.z();
            float nax = data[i_1].normal.x(), nay = data[i_1].normal.y(), naz = data[i_1].normal.z();
            float cax = data[i_1].color.x();
            float cay = data[i_1].color.y();
            float caz = data[i_1].color.z();
            float caw = data[i_1].color.w();

            float pbx = data[i].position.x(), pby = data[i].position.y(), pbz = data[i].position.z();
            float vbx = data[i].velocity.x(), vby = data[i].velocity.y(), vbz = data[i].velocity.z();
            float tbx = data[i].tangent.x(), tby = data[i].tangent.y(), tbz = data[i].tangent.z();
            float nbx = data[i].normal.x(), nby = data[i].normal.y(), nbz = data[i].normal.z();
            float cbx = data[i].color.x();
            float cby = data[i].color.y();
            float cbz = data[i].color.z();
            float cbw = data[i].color.w();

            float pcx = data[i1].position.x(), pcy = data[i1].position.y(), pcz = data[i1].position.z();
            float vcx = data[i1].velocity.x(), vcy = data[i1].velocity.y(), vcz = data[i1].velocity.z();
            float tcx = data[i1].tangent.x(), tcy = data[i1].tangent.y(), tcz = data[i1].tangent.z();
            float ncx = data[i1].normal.x(), ncy = data[i1].normal.y(), ncz = data[i1].normal.z();
            float ccx = data[i1].color.x();
            float ccy = data[i1].color.y();
            float ccz = data[i1].color.z();
            float ccw = data[i1].color.w();

            float pdx = data[i2].position.x(), pdy = data[i2].position.y(), pdz = data[i2].position.z();
            float vdx = data[i2].velocity.x(), vdy = data[i2].velocity.y(), vdz = data[i2].velocity.z();
            float tdx = data[i2].tangent.x(), tdy = data[i2].tangent.y(), tdz = data[i2].tangent.z();
            float ndx = data[i2].normal.x(), ndy = data[i2].normal.y(), ndz = data[i2].normal.z();
            float cdx = data[i2].color.x();
            float cdy = data[i2].color.y();
            float cdz = data[i2].color.z();
            float cdw = data[i2].color.w();

            for (int j = 0; j < config.smoothness; ++j)
            {
                float t = j * samplesize;

                if (Float.isInfinite(data[i_1].life) || Float.isInfinite(data[i].life) ||
                        Float.isInfinite(data[i1].life) || Float.isInfinite(data[i2].life))
                    interpolated.life = Float.POSITIVE_INFINITY;
                else
                    interpolated.life = Point.catmullRom(data[i_1].life, data[i].life, data[i1].life, data[i2].life, t);

                float dx = pcx - pbx;
                float dy = pcy - pby;
                float dz = pcz - pbz;
                if (dx * dx + dy * dy + dz * dz < config.smoothingDistance * config.smoothingDistance)
                {
                    culled = appendAlive(data[i], culled, false);
                    break;
                }

                interpolated.position.x = Point.catmullRom(pax, pbx, pcx, pdx, t);
                interpolated.position.y = Point.catmullRom(pay, pby, pcy, pdy, t);
                interpolated.position.z = Point.catmullRom(paz, pbz, pcz, pdz, t);

                interpolated.velocity.x = Point.catmullRom(vax, vbx, vcx, vdx, t);
                interpolated.velocity.y = Point.catmullRom(vay, vby, vcy, vdy, t);
                interpolated.velocity.z = Point.catmullRom(vaz, vbz, vcz, vdz, t);

                interpolated.tangent.x = Point.catmullRom(tax, tbx, tcx, tdx, t);
                interpolated.tangent.y = Point.catmullRom(tay, tby, tcy, tdy, t);
                interpolated.tangent.z = Point.catmullRom(taz, tbz, tcz, tdz, t);

                interpolated.normal.x = Point.catmullRom(nax, nbx, ncx, ndx, t);
                interpolated.normal.y = Point.catmullRom(nay, nby, ncy, ndy, t);
                interpolated.normal.z = Point.catmullRom(naz, nbz, ncz, ndz, t);

                interpolated.color = new Vector4f(
                        Point.catmullRom(cax, cbx, ccx, cdx, t),
                        Point.catmullRom(cay, cby, ccy, cdy, t),
                        Point.catmullRom(caz, cbz, ccz, cdz, t),
                        Point.catmullRom(caw, cbw, ccw, cdw, t));

                interpolated.thickness = Point.catmullRom(data[i_1].thickness, data[i].thickness, data[i1].thickness, data[i2].thickness, t);
                interpolated.texcoord = Point.catmullRom(data[i_1].texcoord, data[i].texcoord, data[i1].texcoord, data[i2].texcoord, t);

                culled = appendAlive(interpolated, culled, true);
            }

        }

        appendAlive(points.get(end), culled, false);

        return renderablePoints;
    }

    /**
     * Drops the oldest end of a renderable span (oldest first) so it is at most {@code maxLength} long, cutting a new
     * oldest point in where the limit falls. The span may hold the simulated points themselves: they are never mutated.
     */
    static void trimToLength(ElasticArray<Point> trail, float maxLength) {
        if (!(maxLength > 0f) || !Float.isFinite(maxLength)) return;
        var data = trail.getData();
        int size = trail.size();
        float remaining = maxLength;
        for (int j = size - 2; j >= 0; j--) {
            float segment = data[j].position.distance(data[j + 1].position);
            if (segment > remaining) {
                float f = remaining / segment;
                int keepFrom = j + 1;
                if (f > 1e-6f) {
                    data[j] = Point.lerp(data[j + 1], data[j], f);
                    keepFrom = j;
                }
                System.arraycopy(data, keepFrom, data, 0, size - keepFrom);
                trail.setCount(size - keepFrom);
                return;
            }
            remaining -= segment;
        }
    }

    /**
     * The oldest of points {@code start..end} a span cut to {@code maxLength} needs: the one before the segment the cut
     * falls in, which the smoothing spline still takes its tangent from. The spline is never shorter than the polyline.
     */
    static int oldestWithin(ElasticArray<Point> points, int start, int end, float maxLength) {
        if (!(maxLength > 0f) || !Float.isFinite(maxLength)) return start;
        float length = 0;
        for (int j = end - 1; j > start; j--) {
            length += points.get(j).position.distance(points.get(j + 1).position);
            if (length > maxLength) return j - 1;
        }
        return start;
    }

    /** Fills {@link #spanHeadDistance}: the gaps between spans aren't drawn, so they don't count. */
    private void measureSpans(ElasticArray<Point> points) {
        int spans = discontinuities.size();
        if (spanHeadDistance.length < spans) spanHeadDistance = new float[Math.max(spans, spanHeadDistance.length * 2)];
        float distance = 0;
        for (int i = spans - 1; i >= 0; i--) {
            spanHeadDistance[i] = distance;
            int end = discontinuities.getInt(i);
            for (int j = i == 0 ? 0 : discontinuities.getInt(i - 1) + 1; j < end; j++) {
                distance += points.get(j).position.distance(points.get(j + 1).position);
            }
        }
    }

    /**
     * Merges neighbours too close for {@link #walkSpan} to take a direction from, keeping the newer one: a zero-length
     * end segment (the head drawn back onto the last emitted point, a fully retracted tail) has no tangent and made NaN.
     */
    static void dropCoincident(ElasticArray<Point> trail) {
        var data = trail.getData();
        int size = trail.size();
        int kept = 0;
        for (int i = 0; i < size; i++) {
            if (i < size - 1 && data[i].position.distanceSquared(data[i + 1].position) < EPSILON) continue;
            data[kept++] = data[i];
        }
        trail.setCount(kept);
    }

    /** Adds a live sample, first cutting the tail exactly where life crossed 0 since the last culled one; returns the sample if culled. */
    @javax.annotation.Nullable
    private Point appendAlive(Point sample, @javax.annotation.Nullable Point culled, boolean scratch) {
        if (sample.life <= 0) {
            return scratch ? sample.copy() : sample;
        }
        if (culled != null) {
            renderablePoints.add(Point.lerp(culled, sample, culled.life / (culled.life - sample.life)));
        }
        renderablePoints.add(scratch ? sample.copy() : sample);
        return null;
    }

    /**
     * Initializes the frame used to generate the locally aligned trail mesh.
     */
    private CurveFrame initializeCurveFrame(AraTrailParticle particle, Vector3f point, Vector3f nextPoint) {
        Vector3f tgnt = new Vector3f(nextPoint).sub(point);

        // Calculate tangent proximity to the normal vector of the frame (transform.forward).
        float tangentProximity = Math.abs(tgnt.normalize(new Vector3f()).dot(particle.getWorldForward()));

        // If both vectors are dangerously close, skew the tangent a bit so that a proper frame can be formed:
        if (Math.abs(tangentProximity - 1.0f) < 0.0001f) {
            Vector3f rightVector = particle.getWorldRight();
            Vector3f offset = rightVector.mul(0.01f, new Vector3f());
            tgnt.add(offset);
        }

        // Generate and return the frame:
        return new CurveFrame(point, particle.getWorldForward(), particle.getWorldUp(), tgnt);
    }

    private void renderMesh(AraTrailParticle particle, VertexConsumer buffer, Vector3f renderOrigin) {
        if (vertices.isEmpty() || tris.isEmpty()) {
            return;
        }

        var renderMatrix = particle.getFxToTrail().invert(new Matrix4f()).translateLocal(renderOrigin.negate());

        for (int i = 0; i < tris.size(); i += 3) {
            int i0 = tris.getInt(i);
            int i1 = tris.getInt(i + 1);
            int i2 = tris.getInt(i + 2);

            // Render each vertex of the triangle
            renderVertex(buffer, renderMatrix, i0);
            renderVertex(buffer, renderMatrix, i1);
            renderVertex(buffer, renderMatrix, i2);
        }
    }

    private void renderVertex(VertexConsumer buffer, Matrix4f renderMatrix, int vertexIndex) {
        if (vertexIndex >= vertices.size()) return;

        var pos = new Vector3f(vertices.get(vertexIndex));
        renderMatrix.transformPosition(pos);

        var normal = vertexIndex < normals.size() ?
                new Vector3f(normals.get(vertexIndex)) : new Vector3f(0, 1, 0);
        renderMatrix.transformDirection(normal);

        var uv = vertexIndex < uvs.size() ?
                new Vector2f(uvs.get(vertexIndex)) : new Vector2f(0);

        var color = vertexIndex < vertColors.size() ?
                vertColors.get(vertexIndex) : new Vector4f(1);

        // Add vertex to buffer
        buffer.addVertex(pos.x, pos.y, pos.z)
                .setUv(uv.x, uv.y)
                .setColor(ColorBytes.vertex(color.x), ColorBytes.vertex(color.y), ColorBytes.vertex(color.z),
                        ColorBytes.vertex(color.w))
                .setLight(LightCoordsUtil.FULL_BRIGHT)
                .setNormal(normal.x, normal.y, normal.z);
    }

    /**
     * Updates mesh for one trail segment:
     */
    private void updateSegmentMesh(AraTrailParticle particle, int start, int end, Vector3f localCamPosition) {
        walkSpan(particle, start, end, localCamPosition, this::appendMeshPoint);
        boolean cropTexture = !particle.config.squashTextureInTurns;
        for (int k = 0; k < walkSideCount; k++) {
            float plus = walkSides[2 * k], minus = walkSides[2 * k + 1];
            if (plus == 1f && minus == 1f) continue;
            if (cropTexture) {
                // cut about the middle: same texel density, centre line still on the path
                var a = uvs.get(walkTargets[k]);
                var b = uvs.get(walkTargets[k] + 1);
                float mid = (a.y + b.y) * 0.5f;
                a.y = RibbonSides.cut(a.y, mid, plus);
                b.y = RibbonSides.cut(b.y, mid, minus);
            }
            int p = 3 * k;
            vertices.get(walkTargets[k]).set(walkPositions[p] + walkOffsets[p] * plus,
                    walkPositions[p + 1] + walkOffsets[p + 1] * plus, walkPositions[p + 2] + walkOffsets[p + 2] * plus);
            vertices.get(walkTargets[k] + 1).set(walkPositions[p] - walkOffsets[p] * minus,
                    walkPositions[p + 1] - walkOffsets[p + 1] * minus, walkPositions[p + 2] - walkOffsets[p + 2] * minus);
        }
    }

    /** The mesh path's point sink: appends the walked point's ribbon pair or tube ring. */
    private void appendMeshPoint(AraTrailParticle particle, Point[] data, int i, int count, CurveFrame frame, float vCoord) {
        var config = particle.config;
        if (config.section.isEnable()) {
            appendSection(config, data, frame, i, count, walkSectionThickness, vCoord);
        } else {
            if (walkSideCount > 0) walkTargets[count - 1 - i] = vertices.size();
            var modified = appendFlatTrail(config, data, i, count, walkSectionThickness, vCoord, flatVa, flatVb);
            flatVa = modified[0];
            flatVb = modified[1];
        }
    }

    /**
     * Walks one span's renderable points (newest→oldest, after the optional NewerOnTop reverse),
     * computing the per-point frame (tangent/normal/bitangent), composed color, thickness and
     * texture coordinate exactly as the historical mesh build did, and hands each point to the
     * sink. Shared by the CPU mesh path and the instanced collector so the math cannot diverge.
     * Per-point results are staged in the walk fields ({@link #walkSectionThickness},
     * {@link #walkNormalizedLength}, {@link #walkNormalizedSegmentLife}, tangent/normal/bitangent/color).
     */
    private void walkSpan(AraTrailParticle particle, int start, int end, Vector3f localCamPosition, PointSink sink) {
        var config = particle.config;
        var runtime = particle.runtime;

        float maxLength = runtime.maxLength.get();
        float spanLength = maxLength - walkHeadDistance;
        // Get a list of the actual points to render: either the original, unsmoothed points or the smoothed curve.
        ElasticArray<Point> trail = getRenderablePoints(particle, oldestWithin(particle.getFxPoints(), start, end, spanLength), end);
        trimToLength(trail, spanLength);
        dropCoincident(trail);

        if (config.sorting == AraTrailConfig.TrailSorting.NewerOnTop)
            trail.reverse();

        var data = trail.getData();
        // flat ribbons only: the tube and the high-quality corner fans have their own vertex layouts
        boolean flat = !config.section.isEnable()
                && !(config.highQualityCorners && config.alignment != AraTrailConfig.TrailAlignment.Local);
        walkSideCount = flat && trail.size() > 1 ? trail.size() : 0;
        if (walkSideCount > 0) ensureWalkCapacity(walkSideCount);

        if (trail.size() > 1) {
            float normalizedLife = Math.clamp(particle.emitter.getT(), 0, 1);
            float thicknessMultiplier = particle.getThicknessMultiplier();
            float baseThickness = runtime.thickness.get();
            float timeThickness = runtime.thicknessOverTime.get().getFloat(normalizedLife, () -> particle.getMemRandom("trails-thicknessOverTime"));
            boolean newestFirst = config.sorting == AraTrailConfig.TrailSorting.OlderOnTop;
            if (walkSideCount > 0 && config.alignment == AraTrailConfig.TrailAlignment.View) {
                // a point drifting onto the head, or a curl narrower than the ribbon, has no direction to face the camera
                // across: from frame to frame it would swing the tip round or fold it shut
                easeHeadOntoChord(trail, newestFirst, Math.abs(baseThickness * thicknessMultiplier * timeThickness
                        * data[newestFirst ? trail.size() - 1 : 0].thickness));
            }

            float totalLength = 0;
            for (int i = 0; i < trail.size() - 1; ++i)
                totalLength += data[i].position.distance(data[i + 1].position); // read-only, no copy needed

            totalLength = Math.max(totalLength, EPSILON);
            float partialLength = 0;
            // U runs along the trail length. Anchor U at the head (newest point) and decrease toward the
            // tail so the direction matches TrailParticle: head -> U=1, tail -> U=0 (WorldTile derives U
            // from texcoord below and is unaffected).
            float vCoord = config.textureMode == AraTrailConfig.TextureMode.Stretch ?
                    config.uvFactor :
                    config.uvFactor * totalLength * (1 - config.tileAnchor);

            if (config.sorting == AraTrailConfig.TrailSorting.NewerOnTop)
                vCoord = 1 - vCoord;

            // Initialize curve frame using the first two points to calculate the first tangent vector:
            CurveFrame frame = initializeCurveFrame(particle, data[trail.size() - 1].position,
                    data[trail.size() - 2].position);

            flatVa = 1;
            flatVb = 0;

            // ---- hoisted loop invariants (bit-identical: these were recomputed per point) ----
            float lifeTime = particle.getLifeTime();
            var colorMultiplier = particle.getColorMultiplier();
            var colorOverLength = runtime.colorOverLength.get();
            var colorOverSegmentTime = runtime.colorOverSegmentTime.get();
            var thicknessOverSegmentTime = runtime.thicknessOverSegmentTime.get();
            var thicknessOverLength = runtime.thicknessOverLength.get();
            Supplier<Float> lengthColorRandom = () -> particle.getMemRandom("trails-colorOverLength");
            Supplier<Float> segmentColorRandom = () -> particle.getMemRandom("trails-colorOverSegmentTime");
            Supplier<Float> segmentThicknessRandom = () -> particle.getMemRandom("trails-thicknessOverSegmentTime");
            Supplier<Float> lengthThicknessRandom = () -> particle.getMemRandom("trails-thicknessOverLength");
            // colorOverTime / thicknessOverTime sample the (per-trail constant) emitter T
            var timeColor = runtime.colorOverTime.get().get(normalizedLife, () -> particle.getMemRandom("trails-colorOverTime")).intValue();
            float timeColorR = ColorUtils.red(timeColor);
            float timeColorG = ColorUtils.green(timeColor);
            float timeColorB = ColorUtils.blue(timeColor);
            float timeColorA = ColorUtils.alpha(timeColor);
            float lengthFade = runtime.lengthFade.get();

            for (int i = trail.size() - 1; i >= 0; --i)
            {

                // Calculate next and previous point indices:
                int nextIndex = Math.max(i - 1, 0);
                int prevIndex = Math.min(i + 1, trail.size() - 1);

                // Calculate next and previous trail vectors:
                nextV.x = data[nextIndex].position.x - data[i].position.x;
                nextV.y = data[nextIndex].position.y - data[i].position.y;
                nextV.z = data[nextIndex].position.z - data[i].position.z;

                prevV.x = data[i].position.x - data[prevIndex].position.x;
                prevV.y = data[i].position.y - data[prevIndex].position.y;
                prevV.z = data[i].position.z - data[prevIndex].position.z;

                float sectionLength = nextIndex == i ? prevV.length() : nextV.length();
                // at the point after the oldest segment: how long that segment is beside the one after it
                float endRatio = trail.size() < 3 ? 1f
                        : newestFirst && i == 1 ? nextV.length() / prevV.length()
                        : !newestFirst && i == trail.size() - 2 ? prevV.length() / nextV.length() : 1f;
                float fromSpanHead = newestFirst ? partialLength : totalLength - partialLength;

                // Guard the trail ends: nextIndex/prevIndex clamp to i there, so one neighbour vector is
                // (0,0,0), and normalize((0,0,0)) yields NaN which poisons the tangent/bitangent -> NaN
                // end-cap vertices. Fall back to the available direction so the end cap keeps a valid frame.
                boolean nextZero = nextV.lengthSquared() < EPSILON;
                boolean prevZero = prevV.lengthSquared() < EPSILON;
                if (nextZero && prevZero) {
                    // the points either side lie on this one (a fold drawn onto the head): the nearest ones off it decide
                    nextZero = !awayTo(data, trail.size(), i, -1, nextV);
                    if (awayTo(data, trail.size(), i, 1, prevV)) {
                        prevV.negate();
                        prevZero = false;
                    }
                }
                if (!nextZero) nextV.normalize();
                if (!prevZero) prevV.normalize();
                if (nextZero) nextV.set(prevV);   // tail end: reuse the (normalized) prev direction
                if (prevZero) prevV.set(nextV);   // head end: reuse the (normalized) next direction
                // the oldest segment shrinks away as the tail dies: it bends the point next to it only as far as it is long
                // beside the segment after, or that point's section swings round the moment the segment is gone
                if (endRatio < 1f) {
                    if (newestFirst) {
                        shortEnd(nextV, prevV, endRatio);
                    } else {
                        shortEnd(prevV, nextV, endRatio);
                    }
                }

                // Calculate tangent vector:
                if (config.alignment == AraTrailConfig.TrailAlignment.Local)
                    tangent = new Vector4f(data[i].tangent.normalize(new Vector3f()), 0);
                else if (walkSideCount > 0 && config.alignment == AraTrailConfig.TrailAlignment.View)
                {
                    facingTangent(localCamPosition, data[i].position, nextV, prevV, vertex);
                    tangent.set(vertex.x, vertex.y, vertex.z, tangent.w);
                }
                else
                {
                    tangent.x = (nextV.x + prevV.x) * 0.5f;
                    tangent.y = (nextV.y + prevV.y) * 0.5f;
                    tangent.z = (nextV.z + prevV.z) * 0.5f;
                    // the trail turns straight back on itself: the two directions cancel (NaN frame)
                    if (tangent.x * tangent.x + tangent.y * tangent.y + tangent.z * tangent.z < 1e-8f) {
                        tangent.set(prevV.x, prevV.y, prevV.z, tangent.w);
                    }
                }

                // Calculate normal vector:
                normal = new Vector3f(data[i].normal);
                if (config.alignment != AraTrailConfig.TrailAlignment.Local)
                    normal = config.alignment == AraTrailConfig.TrailAlignment.View ?
                            new Vector3f(localCamPosition).sub(data[i].position) :
                            frame.transport(new Vector3f(tangent.x, tangent.y, tangent.z), data[i].position);
                normal.normalize();

                // Calculate bitangent vector:
                if (config.alignment == AraTrailConfig.TrailAlignment.Velocity)
                    bitangent = frame.bitangent;
                else
                {
                    // cross(tangent, normal):
                    bitangent.x = tangent.y * normal.z - tangent.z * normal.y;
                    bitangent.y = tangent.z * normal.x - tangent.x * normal.z;
                    bitangent.z = tangent.x * normal.y - tangent.y * normal.x;
                    if (bitangent.lengthSquared() < 1e-12f) {
                        // heading straight at the camera: any section across the view will do
                        bitangent.set(Math.abs(normal.y) < 0.9f ? 0 : 1, Math.abs(normal.y) < 0.9f ? 1 : 0, 0).cross(normal);
                    }
                }
                bitangent.normalize();

                // Calculate this point's normalized (0,1) lenght and life.
                walkNormalizedLength = config.sorting == AraTrailConfig.TrailSorting.OlderOnTop ?
                        partialLength / totalLength :
                        (totalLength - partialLength) / totalLength;
                partialLength += sectionLength;
                walkNormalizedSegmentLife = Float.isInfinite(lifeTime) ? 1 : Mth.clamp(1 - data[i].life / lifeTime, 0, 1);

                // Calculate vertex color:
                var lengthColor = colorOverLength.get(walkNormalizedLength, lengthColorRandom).intValue();
                var segmentColor = colorOverSegmentTime.get(walkNormalizedSegmentLife, segmentColorRandom).intValue();
                color = new Vector4f(data[i].color).mul(colorMultiplier).mul(
                        timeColorR * ColorUtils.red(lengthColor) * ColorUtils.red(segmentColor),
                        timeColorG * ColorUtils.green(lengthColor) * ColorUtils.green(segmentColor),
                        timeColorB * ColorUtils.blue(lengthColor) * ColorUtils.blue(segmentColor),
                        timeColorA * ColorUtils.alpha(lengthColor) * ColorUtils.alpha(segmentColor)
                                * lengthFadeAlpha(walkHeadDistance + fromSpanHead, maxLength, lengthFade)
                );

                // Calculate final thickness:
                walkSectionThickness = baseThickness * thicknessMultiplier * data[i].thickness *
                        timeThickness *
                        thicknessOverSegmentTime.get(walkNormalizedSegmentLife, segmentThicknessRandom).floatValue() *
                        thicknessOverLength.get(walkNormalizedLength, lengthThicknessRandom).floatValue();

                // In world tile mode, override texture coordinate with the point's one:
                if (config.textureMode == AraTrailConfig.TextureMode.WorldTile)
                    vCoord = config.tileAnchor + data[i].texcoord * config.uvFactor;

                if (walkSideCount > 0) {
                    int p = 3 * (trail.size() - 1 - i);
                    walkPositions[p] = data[i].position.x;
                    walkPositions[p + 1] = data[i].position.y;
                    walkPositions[p + 2] = data[i].position.z;
                    walkOffsets[p] = bitangent.x * walkSectionThickness;
                    walkOffsets[p + 1] = bitangent.y * walkSectionThickness;
                    walkOffsets[p + 2] = bitangent.z * walkSectionThickness;
                    walkNormals[p] = normal.x;
                    walkNormals[p + 1] = normal.y;
                    walkNormals[p + 2] = normal.z;
                }
                sink.point(particle, data, i, trail.size(), frame, vCoord);

                // Update vcoord:
                float uvDelta = (config.textureMode == AraTrailConfig.TextureMode.Stretch ? sectionLength / totalLength : sectionLength);
                vCoord += config.uvFactor * (config.sorting == AraTrailConfig.TrailSorting.NewerOnTop ? uvDelta : -uvDelta);
            }
            if (walkSideCount > 0) {
                float facing = config.alignment == AraTrailConfig.TrailAlignment.View
                        ? Math.signum(baseThickness * thicknessMultiplier * timeThickness) : 0;
                RibbonSides.scales(walkPositions, walkOffsets, walkNormals, walkSideCount, facing, walkSides);
            }
        }
    }

    /** Sets {@code dest} to the way from point {@code i} to the nearest point off it stepping by {@code step}; false if none is. */
    static boolean awayTo(Point[] data, int count, int i, int step, Vector3f dest) {
        var at = data[i].position;
        for (int k = i + step; k >= 0 && k < count; k += step) {
            if (data[k].position.distanceSquared(at) >= EPSILON) {
                data[k].position.sub(at, dest).normalize();
                return true;
            }
        }
        return false;
    }

    /** Leans the end segment's direction onto the other one by how much shorter it is ({@code ratio} below 1). */
    static void shortEnd(Vector3f end, Vector3f other, float ratio) {
        if (!(ratio < 1f)) return;
        end.lerp(other, 1f - Math.max(ratio, 0f));
        if (end.lengthSquared() < 1e-12f) {
            end.set(other);
        } else {
            end.normalize();
        }
    }

    /** How opaque a point {@code fromHead} along the trail stays as it nears the Max Length cut. */
    static float lengthFadeAlpha(float fromHead, float maxLength, float fade) {
        if (!(maxLength > 0f) || !Float.isFinite(maxLength) || !(fade > 0f)) return 1;
        return Mth.clamp((maxLength - fromHead) / (Math.min(fade, 1f) * maxLength), 0f, 1f);
    }

    /**
     * A camera-facing flat ribbon's tangent: the bisector of the two directions as they look on screen. The plain average
     * leans towards a segment heading at or away from the camera, far enough that the section crosses the other segment.
     */
    static void facingTangent(Vector3f camera, Vector3f position, Vector3f next, Vector3f prev, Vector3f dest) {
        float vx = camera.x - position.x, vy = camera.y - position.y, vz = camera.z - position.z;
        float view = vx * vx + vy * vy + vz * vz;
        if (!(view > 1e-12f)) {
            dest.set(next).add(prev).mul(0.5f);
            return;
        }
        float inverseView = 1f / view;
        float along = (next.x * vx + next.y * vy + next.z * vz) * inverseView;
        float nx = next.x - vx * along, ny = next.y - vy * along, nz = next.z - vz * along;
        along = (prev.x * vx + prev.y * vy + prev.z * vz) * inverseView;
        float px = prev.x - vx * along, py = prev.y - vy * along, pz = prev.z - vz * along;
        float nextLength = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        float prevLength = (float) Math.sqrt(px * px + py * py + pz * pz);
        // a segment heading straight at the camera has no direction on screen: the other one decides
        if (nextLength < 1e-6f && prevLength < 1e-6f) {
            dest.set(next).add(prev).mul(0.5f);
            return;
        }
        if (nextLength < 1e-6f) {
            nx = px; ny = py; nz = pz; nextLength = prevLength;
        } else if (prevLength < 1e-6f) {
            px = nx; py = ny; pz = nz; prevLength = nextLength;
        }
        float halfNext = 0.5f / nextLength, halfPrev = 0.5f / prevLength;
        dest.set(nx * halfNext + px * halfPrev, ny * halfNext + py * halfPrev, nz * halfNext + pz * halfPrev);
        if (dest.lengthSquared() < 1e-8f) {
            dest.set(vy * pz - vz * py, vz * px - vx * pz, vx * py - vy * px).normalize();
        }
    }

    /**
     * Draws the newest {@code reach} of a span eased onto the chord across it: the point {@code s} along is pulled
     * {@code 1 - (s / reach)²} of the way to the chord at the same fraction, so the head lies along the chord and the far
     * end stays where it is.
     * Eased points are replaced by copies sharing everything but the position (the span may hold the simulated points).
     */
    static void easeHeadOntoChord(ElasticArray<Point> trail, boolean newestFirst, float reach) {
        int count = trail.size();
        if (count < 3 || !(reach > 0f) || !Float.isFinite(reach)) return;
        var data = trail.getData();
        int head = newestFirst ? count - 1 : 0, step = newestFirst ? -1 : 1, end = newestFirst ? 0 : count - 1;
        var from = data[head].position;
        float farX = data[end].position.x, farY = data[end].position.y, farZ = data[end].position.z;
        float length = 0;
        int last = end - step;
        for (int j = head; j != end; j += step) {
            var a = data[j].position;
            var b = data[j + step].position;
            float segment = a.distance(b);
            if (length + segment >= reach) {
                float f = segment > 0 ? (reach - length) / segment : 0;
                farX = a.x + (b.x - a.x) * f;
                farY = a.y + (b.y - a.y) * f;
                farZ = a.z + (b.z - a.z) * f;
                length = reach;
                last = j;
                break;
            }
            length += segment;
        }
        if (!(length > 0f)) return;
        float s = 0;
        var previous = from;
        for (int j = head + step; j != last + step; j += step) {
            var point = data[j];
            var at = point.position;
            s += previous.distance(at);
            previous = at;
            float along = Math.min(s / length, 1f), pull = 1f - along * along;
            var eased = new Vector3f(
                    at.x + (from.x + (farX - from.x) * along - at.x) * pull,
                    at.y + (from.y + (farY - from.y) * along - at.y) * pull,
                    at.z + (from.z + (farZ - from.z) * along - at.z) * pull);
            data[j] = new Point(eased, point.velocity, point.tangent, point.normal, point.color, point.thickness,
                    point.texcoord, point.life);
        }
    }

    private void ensureWalkCapacity(int count) {
        if (walkTargets.length >= count) return;
        int capacity = Math.max(count, walkTargets.length * 2);
        walkPositions = new float[capacity * 3];
        walkOffsets = new float[capacity * 3];
        walkNormals = new float[capacity * 3];
        walkSides = new float[capacity * 2];
        walkTargets = new int[capacity];
    }

    private void appendSection(AraTrailConfig config, Point[] data, CurveFrame frame, int i, int count, float sectionThickness, float vCoord) {
        var section = config.section;
        // Loop around each segment:
        int sectionSegments = section.getSegments();
        int verticesPerSection = sectionSegments + 1;

        int vc = vertices.size();
        var color = new Vector4f(this.color);
        for (int j = 0; j <= sectionSegments; ++j) {
            // calculate normal using section vertex, curve normal and binormal:
            normal.x = (section.vertices.get(j).x * bitangent.x + section.vertices.get(j).y * tangent.x) * sectionThickness;
            normal.y = (section.vertices.get(j).x * bitangent.y + section.vertices.get(j).y * tangent.y) * sectionThickness;
            normal.z = (section.vertices.get(j).x * bitangent.z + section.vertices.get(j).y * tangent.z) * sectionThickness;

            // offset curve position by normal:
            vertex.x = data[i].position.x + normal.x;
            vertex.y = data[i].position.y + normal.y;
            vertex.z = data[i].position.z + normal.z;

            // cross(normal, curve tangent)
            texTangent.x = -(normal.y * frame.tangent.z - normal.z * frame.tangent.y);
            texTangent.y = -(normal.z * frame.tangent.x - normal.x * frame.tangent.z);
            texTangent.z = -(normal.x * frame.tangent.y - normal.y * frame.tangent.x);
            texTangent.w = 1;

            uv.x = (j / (float) sectionSegments) * config.uvWidthFactor;
            uv.y = vCoord;

            vertices.add(new Vector3f(vertex));
            normals.add(new Vector3f(normal));
            tangents.add(new Vector4f(texTangent));
            uvs.add(new Vector2f(uv));
            vertColors.add(color);

            if (j < sectionSegments && i < count - 1) {
                tris.add(vc + j);
                tris.add(vc + (j + 1));
                tris.add(vc - verticesPerSection + j);

                tris.add(vc + (j + 1));
                tris.add(vc - verticesPerSection + (j + 1));
                tris.add(vc - verticesPerSection + j);
            }
        }
    }

    private int[] appendFlatTrail(AraTrailConfig config, Point[] data, int i, int count, float sectionThickness, float vCoord, int va, int vb) {
        boolean hqCorners = config.highQualityCorners && config.alignment != AraTrailConfig.TrailAlignment.Local;

        Quaternionf q = new Quaternionf();
        Vector3f corner = new Vector3f();
        float curvatureSign = 0;
        float correctedThickness = sectionThickness;
        Vector3f prevSectionBitangent = bitangent;

        // High-quality corners:
        if (hqCorners) {

            Vector3f nextSectionBitangent = i == 0 ? bitangent :
                    nextV.cross(bitangent.cross(new Vector3f(tangent.x, tangent.y, tangent.z), new Vector3f()), new Vector3f()).normalize();

            // If round corners are enabled:
            if (config.cornerRoundness > 0) {

                prevSectionBitangent = i == count - 1 ? bitangent.negate(new Vector3f()) :
                        prevV.cross(bitangent.cross(new Vector3f(tangent.x, tangent.y, tangent.z), new Vector3f()), new Vector3f()).normalize();

                // Calculate "elbow" angle:
                curvatureSign = (i == 0 || i == count - 1) ? 1 : Math.signum(nextV.dot(prevSectionBitangent.negate(new Vector3f())));
                float angle = (i == 0 || i == count - 1) ? (float) Math.PI :
                        (float) Math.acos(Math.max(-1, Math.min(1, nextSectionBitangent.dot(prevSectionBitangent))));

                // Prepare a quaternion for incremental rotation of the corner vector:
                q.fromAxisAngleRad(normal.mul(curvatureSign, new Vector3f()), angle / config.cornerRoundness);
                corner = prevSectionBitangent.mul(sectionThickness * curvatureSign, new Vector3f());
            }

            // Calculate correct thickness by projecting corner bitangent onto the next section bitangent. This prevents "squeezing"
            if (nextSectionBitangent.lengthSquared() > 0.1f)
                correctedThickness = sectionThickness / Math.max(bitangent.dot(nextSectionBitangent), 0.15f);

        }

        // Append straight section mesh data:
        if (hqCorners && config.cornerRoundness > 0) {
            // bitangents are slightly asymmetrical in case of high-quality round or sharp corners:
            if (curvatureSign > 0) {
                vertices.add(data[i].position.add(prevSectionBitangent.mul(sectionThickness, new Vector3f()), new Vector3f()));
                vertices.add(data[i].position.sub(bitangent.mul(correctedThickness, new Vector3f()), new Vector3f()));
            } else {
                vertices.add(data[i].position.add(bitangent.mul(correctedThickness, new Vector3f()), new Vector3f()));
                vertices.add(data[i].position.sub(prevSectionBitangent.mul(sectionThickness, new Vector3f()), new Vector3f()));
            }
        } else {
            vertices.add(data[i].position.add(bitangent.mul(correctedThickness, new Vector3f()), new Vector3f()));
            vertices.add(data[i].position.sub(bitangent.mul(correctedThickness, new Vector3f()), new Vector3f()));
        }

        var normal = new Vector3f(this.normal);
        normals.add(normal);
        normals.add(normal);

        var tangent = new Vector4f(this.tangent);
        tangents.add(tangent);
        tangents.add(tangent);

        var color = new Vector4f(this.color);
        vertColors.add(color);
        vertColors.add(color);

        uv.set(vCoord, config.sorting == AraTrailConfig.TrailSorting.NewerOnTop ? config.uvWidthFactor : 0);
        uvs.add(new Vector2f(uv));
        uv.set(vCoord, config.sorting == AraTrailConfig.TrailSorting.NewerOnTop ? 0 : config.uvWidthFactor);
        uvs.add(new Vector2f(uv));

        if (i < count - 1) {
            int vc = vertices.size() - 1;
            tris.add(vc);
            tris.add(va);
            tris.add(vb);

            tris.add(vb);
            tris.add(vc - 1);
            tris.add(vc);
        }

        va = vertices.size() - 1;
        vb = vertices.size() - 2;

        // Append smooth corner mesh data:
        if (hqCorners && config.cornerRoundness > 0) {
            for (int p = 0; p <= config.cornerRoundness; ++p) {
                vertices.add(data[i].position.add(corner, new Vector3f()));
                normals.add(normal);
                tangents.add(tangent);
                vertColors.add(color);
                uv.set(vCoord, curvatureSign > 0 ? 0 : 1);
                uvs.add(new Vector2f(uv));

                int vc = vertices.size() - 1;

                tris.add(vc);
                tris.add(va);
                tris.add(vb);

                if (curvatureSign > 0)
                    vb = vc;
                else va = vc;

                // rotate corner point:
                corner = q.transform(corner);
            }
        }
        return new int[]{va, vb};
    }

    // ---------------------------------------------------------------------
    // instanced path
    // ---------------------------------------------------------------------

    /**
     * Records what Frame / Fixed Rate sampling owes up to this frame, and returns how many points {@code particles} can
     * draw, the bound the instanced capacities are sized from: {@code size * smoothness + 2} a trail, its size counting
     * the head the frame may draw past the newest point.
     */
    public static int prepareAll(Iterable<IParticle> particles, float partialTicks) {
        int points = 0;
        for (var p : particles) {
            if (!(p instanceof AraTrailParticle trail)) continue;
            if (trail.samplingMode() != TrailSamplingMode.Tick) {
                trail.updateDynamicData(partialTicks);
                trail.sampleFrame(partialTicks);
            }
            int size = trail.getFxPoints().size();
            if (size > 1) points += (size + 1) * Math.max(1, trail.config.smoothness) + 2;
        }
        return points;
    }

    /**
     * The 26.1 instanced fill: one instance per consecutive point pair, 16 floats per point (4 packed
     * vec4s, tube or flat layout) into {@code points}, plus the per-segment attribute tail /
     * additional-data records ({@code emitSpanInstances} stages each segment's point-channel pair first).
     * Instance floats: 4 flat (point index, vA, vB, texture crop), 1 tube (point index — the ring pair IS the base mesh,
     * see {@link #tubeMesh()}).
     */
    public int fillInstances(Collection<IParticle> particles, Camera camera, float partialTicks,
                             boolean tube,
                             FloatBuffer instances, FloatBuffer points,
                             @Nullable FloatBuffer dataBuffer,
                             @Nullable FloatBuffer customBuffer) {
        collectTube = tube;
        collectPointBuffer = points;
        collectDataBuffer = dataBuffer;
        collectCustomBuffer = customBuffer;
        collectPointCount = 0;
        collectInstanceCount = 0;
        var setting = config.additionalGPUDataSetting;
        // frames face the TRUE eye (editor SceneCamera position() is ZERO); positions stay origin-relative
        var eye = new Vector3f();
        var origin = new Vector3f();
        for (var p : particles) {
            if (!(p instanceof AraTrailParticle trail) || trail.getFxPoints().size() <= 1) continue;
            trail.updateDynamicData(partialTicks);
            var fxToTrail = trail.getFxToTrail();
            Vector3f localCamPosition = fxToTrail.transformPosition(trail.emitter.fxCameraPosition(camera, eye), new Vector3f());
            trail.emitter.fxRenderOrigin(camera, origin);
            fxToTrail.invert(collectMatrix).translateLocal(-origin.x, -origin.y, -origin.z);
            renderAgedSpans(trail, fxToTrail, partialTicks, (start, end) -> {
                collectSpanBase = collectPointCount;
                collectSpanCount = 0;
                walkSpan(trail, start, end, localCamPosition, this::collectPoint);
                if (!collectTube) {
                    for (int k = 0; k < walkSideCount; k++) {
                        points.put(walkTargets[k] + 7, walkSides[2 * k]);
                        points.put(walkTargets[k] + 11, walkSides[2 * k + 1]);
                    }
                }
                emitSpanInstances(instances, trail, camera, partialTicks, setting);
            });
        }
        collectPointBuffer = null;
        return collectInstanceCount;
    }

    /**
     * The collector's point sink: writes one point's 4 texels (camera-relative, dest-arg JOML
     * only — in-place ops would corrupt the sim points or {@code frame.bitangent}) and stages the
     * per-point channel values.
     */
    private void collectPoint(AraTrailParticle particle, Point[] data, int i, int count, CurveFrame frame, float vCoord) {
        var pointBuffer = collectPointBuffer;
        assert pointBuffer != null;

        var pos = collectMatrix.transformPosition(data[i].position, collectTmp);
        if (collectTube) {
            // T0: pos + thickness
            pointBuffer.put(pos.x).put(pos.y).put(pos.z).put(walkSectionThickness);
            // T1: bitangent (direction-transformed) + vCoord
            var direction = collectMatrix.transformDirection(bitangent, collectTmp);
            pointBuffer.put(direction.x).put(direction.y).put(direction.z).put(vCoord);
            // T2: tangent — UNNORMALIZED, as the CPU ring formula uses it
            collectTmp.set(tangent.x, tangent.y, tangent.z);
            direction = collectMatrix.transformDirection(collectTmp);
            pointBuffer.put(direction.x).put(direction.y).put(direction.z).put(0f);
        } else {
            if (walkSideCount > 0) walkTargets[count - 1 - i] = pointBuffer.position();
            // T0: pos + u (vCoord runs along the trail)
            pointBuffer.put(pos.x).put(pos.y).put(pos.z).put(vCoord);
            // T1: ribbon offset = bitangent * thickness (direction-transformed) + how far the + side reaches
            collectTmp.set(bitangent).mul(walkSectionThickness);
            var offset = collectMatrix.transformDirection(collectTmp);
            pointBuffer.put(offset.x).put(offset.y).put(offset.z).put(1f);
            // T2: frame normal (direction-transformed, not renormalized — mirrors renderVertex) + how far the - side reaches
            var pointNormal = collectMatrix.transformDirection(normal, collectTmp);
            pointBuffer.put(pointNormal.x).put(pointNormal.y).put(pointNormal.z).put(1f);
        }
        // T3: composed color
        pointBuffer.put(color.x).put(color.y).put(color.z).put(color.w);

        if (spanPointT.length <= collectSpanCount) {
            var capacity = Math.max(collectSpanCount + 1, Math.max(spanPointT.length * 2, 64));
            spanPointT = Arrays.copyOf(spanPointT, capacity);
            spanPointLife = Arrays.copyOf(spanPointLife, capacity);
        }
        spanPointT[collectSpanCount] = 1 - walkNormalizedLength; // head = 1, tail = 0 (arc length)
        spanPointLife[collectSpanCount] = walkNormalizedSegmentLife;
        collectSpanCount++;
        collectPointCount++;
    }

    // ---- tube base mesh (ARA_TRAIL_TUBE_INSTANCE) -----------------------------------------------

    @Nullable
    private Emitter.BaseMesh tubeMesh;
    private final TubeBuffers tubeBuffers = new TubeBuffers();
    private Vector2f[] tubeSection = new Vector2f[0];
    private float tubeUvWidthFactor;

    /**
     * The section-polygon ring pair every tube instance expands over: two rings of {@code segments + 1}
     * vertices ({@code x = 0} curr point, then {@code x = 1} next point), vertex =
     * {@code (x, sectionVert.xy, uAround)} — the 1.21 static geometry verbatim, baked from the section
     * config and rebuilt when it changes ({@link #tubeGeometryStale}).
     * <p>
     * Ships its OWN index buffer, {@code (N_j, N_j+1, C_j), (N_j+1, C_j+1, C_j)} per section edge — also
     * 1.21's. Adjacent edges share their ring vertices, which the shared sequential-quad pattern cannot
     * express: expressing it as independent quads would cost {@code segments*4} vertices instead of
     * {@code 2*(segments+1)} (32 vs 18 for the default 8-gon), i.e. ~1.8x the vertex-shader invocations,
     * and this stage does 8 texelFetches per vertex.
     * <p>
     * Null when the polygon is degenerate (the CPU path renders nothing there either).
     */
    @Nullable
    public Emitter.BaseMesh tubeMesh() {
        if (tubeMesh != null && !tubeGeometryStale()) {
            return tubeMesh;
        }
        closeTubeMesh();
        var section = config.section;
        var vertices = section.vertices;
        var segments = section.getSegments();
        tubeSection = new Vector2f[vertices == null ? 0 : vertices.size()];
        for (int i = 0; i < tubeSection.length; i++) {
            tubeSection[i] = new Vector2f(vertices.get(i));
        }
        tubeUvWidthFactor = config.uvWidthFactor;
        if (segments < 1) {
            return null;
        }
        var ringVertices = segments + 1;
        var device = RenderSystem.getDevice();

        var vertexBytes = MemoryUtil.memAlloc(2 * ringVertices * 4 * Float.BYTES);
        GpuBuffer vertexBuffer;
        try {
            for (int ring = 0; ring <= 1; ring++) {
                for (int j = 0; j <= segments; j++) {
                    var vertex = tubeSection[j];
                    // mirrors the CPU uv: (j / (float) segments) * uvWidthFactor
                    vertexBytes.putFloat(ring).putFloat(vertex.x).putFloat(vertex.y)
                            .putFloat((j / (float) segments) * tubeUvWidthFactor);
                }
            }
            vertexBytes.flip();
            vertexBuffer = device.createBuffer(() -> "Photon ara tube ring",
                    GpuBuffer.USAGE_VERTEX, vertexBytes);
        } finally {
            MemoryUtil.memFree(vertexBytes);
        }

        var indexBytes = MemoryUtil.memAlloc(segments * 6 * Integer.BYTES);
        GpuBuffer indexBuffer;
        try {
            for (int j = 0; j < segments; j++) {
                indexBytes.putInt(ringVertices + j).putInt(ringVertices + j + 1).putInt(j);
                indexBytes.putInt(ringVertices + j + 1).putInt(j + 1).putInt(j);
            }
            indexBytes.flip();
            indexBuffer = device.createBuffer(() -> "Photon ara tube ring indices",
                    GpuBuffer.USAGE_INDEX, indexBytes);
        } finally {
            MemoryUtil.memFree(indexBytes);
        }

        tubeBuffers.vertices = vertexBuffer;
        tubeBuffers.indices = indexBuffer;
        tubeMesh = new Emitter.BaseMesh(vertexBuffer, segments * 6, indexBuffer);
        return tubeMesh;
    }

    /** Free the previous ring. Deferred to the frame boundary: a job queued earlier this frame (the
     *  world pass, when the editor re-extracts after a section edit) may still reference it. */
    private void closeTubeMesh() {
        if (tubeMesh == null) {
            return;
        }
        PhotonWorldRenderState.closeAtFrameEnd(tubeBuffers.take());
        tubeMesh = null;
    }

    private static final class TubeBuffers implements AutoCloseable {
        @Nullable
        GpuBuffer vertices;
        @Nullable
        GpuBuffer indices;

        TubeBuffers take() {
            var taken = new TubeBuffers();
            taken.vertices = vertices;
            taken.indices = indices;
            vertices = null;
            indices = null;
            return taken;
        }

        @Override
        public void close() {
            if (vertices != null) vertices.close();
            if (indices != null) indices.close();
            vertices = null;
            indices = null;
        }
    }

    /** Whether the baked ring no longer matches the config (section polygon / uv width factor). */
    private boolean tubeGeometryStale() {
        var vertices = config.section.vertices;
        var size = vertices == null ? 0 : vertices.size();
        if (tubeSection.length != size || tubeUvWidthFactor != config.uvWidthFactor) {
            return true;
        }
        for (int i = 0; i < size; i++) {
            if (!tubeSection[i].equals(vertices.get(i))) {
                return true;
            }
        }
        return false;
    }

    /** Emits one instance per consecutive point pair of the just-collected span. */
    private void emitSpanInstances(FloatBuffer buffer, AraTrailParticle trail, Camera camera, float partialTicks,
                                   AraTrailAdditionalGPUDataSetting setting) {
        if (collectSpanCount < 2) return;
        // cross-ribbon v pair, per particle — mirrors appendFlatTrail's +side / -side uv.y
        var particleConfig = trail.config;
        var newerOnTop = particleConfig.sorting == AraTrailConfig.TrailSorting.NewerOnTop;
        float vA = newerOnTop ? particleConfig.uvWidthFactor : 0;
        float vB = newerOnTop ? 0 : particleConfig.uvWidthFactor;
        float cropTexture = particleConfig.squashTextureInTurns ? 0 : 1;

        for (int w = 0; w < collectSpanCount - 1; w++) {
            // iSeg int (point index of the segment's curr point)
            buffer.put(Float.intBitsToFloat(collectSpanBase + w));
            if (!collectTube) {
                // iSegV vec3 (vA, vB, whether v follows the side reach)
                buffer.put(vA).put(vB).put(cropTexture);
            }
            // stage the per-point channel pair before any upload — also the representative segment
            // t/length the per-segment custom-data sampling reads (curr endpoint)
            if (setting.hasAttribs() || collectDataBuffer != null || collectCustomBuffer != null) {
                setting.setSegmentValues(spanPointT[w], spanPointT[w + 1], spanPointLife[w], spanPointLife[w + 1]);
            }
            if (setting.hasAttribs()) {
                setting.uploadAttribs(trail, buffer, camera, partialTicks);
            }
            if (collectDataBuffer != null) {
                setting.uploadDataRecord(trail, collectDataBuffer, camera, partialTicks);
            }
            if (collectCustomBuffer != null) {
                setting.uploadCustomRecord(trail, collectCustomBuffer, partialTicks);
            }
            collectInstanceCount++;
        }
    }

}
