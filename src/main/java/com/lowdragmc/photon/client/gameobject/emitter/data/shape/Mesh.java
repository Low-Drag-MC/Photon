package com.lowdragmc.photon.client.gameobject.emitter.data.shape;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib2.utils.Vector3fHelper;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import lombok.Getter;
import lombok.Setter;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import oshi.util.tuples.Pair;

import java.util.List;

@LDLRegisterClient(name = "mesh", registry = "photon:shape")
public class Mesh implements IShape {
    public enum Type {
        Vertex,
        Edge,
        Triangle
    }

    @Getter @Setter
    @Configurable(name = "Mesh.type", tips = "photon.emitter.config.shape.mesh.type")
    private Type type = Type.Triangle;

    @Getter
    @Configurable(name = "Mesh.spawnMode", subConfigurable = true, tips = "photon.emitter.config.shape.mesh.spawnMode")
    private final ShapeArcSetting spawnMode = new ShapeArcSetting();

    @Getter @Setter
    @Configurable(name = "Mesh.useNormals", tips = "photon.emitter.config.shape.mesh.useNormals")
    private boolean useNormals = true;

    @Getter @Setter
    @Configurable(name = "Mesh.normalOffset", tips = "photon.emitter.config.shape.mesh.normalOffset")
    @ConfigNumber(range = {-100, 100}, wheel = 0.05)
    private float normalOffset = 0f;

    @Getter @Setter
    @Configurable(name = "Mesh.useMeshColors", tips = "photon.emitter.config.shape.mesh.useMeshColors")
    private boolean useMeshColors = true;

    @Getter @Setter
    @Configurable(name = "Mesh.singleMaterial", tips = "photon.emitter.config.shape.mesh.singleMaterial")
    private boolean singleMaterial = false;

    @Getter @Setter
    @Configurable(name = "Mesh.materialIndex", tips = "photon.emitter.config.shape.mesh.materialIndex")
    @ConfigNumber(range = {0, 1024}, wheel = 1)
    private int materialIndex = 0;

    @Getter @Setter
    @Persisted
    private MeshData meshData = new MeshData();

    @Override
    public void preload(PreloadContext context) {
        meshData.getSource().preload(context);
    }

    @Override
    public void nextPosVel(TileParticle particle, IParticleEmitter emitter, Vector3f position, Vector3f rotation, Vector3f scale) {
        sample(particle, emitter, position, rotation, scale, null);
    }

    @Override
    public void sample(TileParticle particle, IParticleEmitter emitter, Vector3f position, Vector3f rotation, Vector3f scale,
                       @Nullable ShapeSampleContext context) {
        var random = particle.getRandomSource();
        var data = getMeshData();
        var submesh = singleMaterial ? data.getSubmeshDomain(materialIndex) : null;
        boolean ordered = spawnMode.getArcMode() != ShapeArcMode.Random;
        boolean burst = spawnMode.getArcMode() == ShapeArcMode.BurstSpread;
        // a random pick draws a float, as before spawn modes, so seeded effects keep their placement
        double rawFrac = ordered ? spawnMode.sampleArcFraction(particle, emitter, random, 180.0f)
                : ShapeArcMode.Random.sample(spawnMode.getArcSpread(), 1f, 0f, 0, 1, random.nextFloat(), false);
        float fraction = Double.isFinite(rawFrac) ? (float) Math.clamp(rawFrac, 0.0, 1.0) : 0f;
        var emitType = type == null ? Type.Triangle : type;

        Vector3f pos = null;
        int ia = -1, ib = -1, ic = -1;
        float wa = 0f, wb = 0f, wc = 0f;

        if (emitType == Type.Vertex) {
            var verts = data.getVertices();
            if (submesh != null) {
                int[] vIdx = submesh.vertexIndices();
                if (vIdx.length > 0) {
                    int slot = pickIndex(fraction, vIdx.length, burst);
                    ia = vIdx[slot];
                    pos = new Vector3f(verts.get(ia));
                    wa = 1f;
                }
            } else if (!verts.isEmpty()) {
                ia = pickIndex(fraction, verts.size(), burst);
                pos = new Vector3f(verts.get(ia));
                wa = 1f;
            }
        } else if (emitType == Type.Edge) {
            MeshData.Edge edge;
            float along;
            if (ordered) {
                var edges = submesh != null ? submesh.edges() : data.getEdges();
                double totalLen = submesh != null ? submesh.edgeSumLength() : data.getEdgeSumLength();
                if (!edges.isEmpty() && totalLen > 0) {
                    double target = fraction * totalLen;
                    double acc = 0;
                    edge = edges.getLast();
                    along = 1f;
                    for (var e : edges) {
                        if (target <= acc + e.length) {
                            edge = e;
                            along = e.length > 1e-12 ? (float) ((target - acc) / e.length) : 0f;
                            break;
                        }
                        acc += e.length;
                    }
                } else {
                    edge = null;
                    along = 0f;
                }
            } else {
                edge = submesh != null ? submesh.getEdgeAt(fraction) : data.getRandomEdge(fraction);
                along = random.nextFloat();
            }
            if (edge != null) {
                pos = new Vector3f(edge.b).sub(edge.a).mul(along).add(edge.a);
                ia = edge.ia;
                ib = edge.ib;
                wa = 1f - along;
                wb = along;
            }
        } else if (emitType == Type.Triangle) {
            MeshData.Triangle tri = submesh != null ? submesh.getTriangleAt(fraction) : data.getRandomTriangle(fraction);
            if (tri != null) {
                float sqrtR = (float) Math.sqrt(random.nextFloat());
                wa = 1f - sqrtR;
                float r2 = random.nextFloat();
                wb = sqrtR * (1f - r2);
                wc = sqrtR * r2;
                pos = new Vector3f(
                        wa * tri.a.x + wb * tri.b.x + wc * tri.c.x,
                        wa * tri.a.y + wb * tri.b.y + wc * tri.c.y,
                        wa * tri.a.z + wb * tri.b.z + wc * tri.c.z);
                ia = tri.ia;
                ib = tri.ib;
                ic = tri.ic;
            }
        }

        if (pos == null) return;

        Vector3f normal = null;
        boolean hasOffset = Float.isFinite(normalOffset) && normalOffset != 0f;
        if (useNormals || hasOffset) {
            normal = scaledNormal(data.sampleNormal(ia, ib, ic, wa, wb, wc, new Vector3f()), scale);
        }
        if (context != null) {
            if (useMeshColors) {
                data.sampleColor(ia, ib, ic, wa, wb, wc, context);
            }
            data.sampleUv(ia, ib, ic, wa, wb, wc, context.uvChannel, context);
        }

        pos.mul(scale);
        if (hasOffset && normal != null) {
            pos.fma(normalOffset, normal);
        }
        particle.setSimPos(Vector3fHelper.rotateYXY(new Vector3f(pos), rotation).add(position).add(particle.getSimPosWithoutNoise()), true);
        if (useNormals && normal != null) {
            particle.setInternalVelocity(Vector3fHelper.rotateYXY(new Vector3f(normal).mul(0.05f), rotation));
        } else {
            particle.setInternalVelocity(new Vector3f(0, 0, 0));
        }
    }

    /** A normal of the mesh scaled by {@code scale}: the inverse transpose, which keeps it off the surface. */
    static Vector3f scaledNormal(Vector3f normal, Vector3f scale) {
        float det = scale.x * scale.y * scale.z;
        // the cofactors: the inverse up to the determinant, so a zero scale does not divide
        var scaled = new Vector3f(normal.x * scale.y * scale.z, normal.y * scale.x * scale.z, normal.z * scale.x * scale.y);
        if (det < 0) scaled.negate();
        return scaled.lengthSquared() > 1e-12f ? scaled.normalize() : normal;
    }

    /** {@code endpoints}: a burst spread lands on the first and last; anything else gives each the same share. */
    static int pickIndex(float fraction, int count, boolean endpoints) {
        if (count <= 1) return 0;
        int idx = endpoints ? Math.round(fraction * (count - 1)) : (int) (fraction * count);
        return Math.clamp(idx, 0, count - 1);
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        int startIndex = father.getConfigurators().size();
        IShape.super.buildConfigurator(father);
        Configurator matIndexRow = null;
        var configurators = father.getConfigurators();
        for (int i = startIndex; i < configurators.size(); i++) {
            var row = configurators.get(i);
            var field = row.getSourceField();
            if (field != null && "materialIndex".equals(field.getName())) {
                matIndexRow = row;
                break;
            }
        }
        if (matIndexRow != null) {
            var finalMat = matIndexRow;
            boolean[] last = {singleMaterial};
            finalMat.setDisplay(last[0]);
            father.addEventListener(UIEvents.TICK, e -> {
                if (last[0] != singleMaterial) {
                    last[0] = singleMaterial;
                    finalMat.setDisplay(singleMaterial);
                }
            });
        }
        father.addConfigurator(new MeshDataConfigurator("mesh", this::getMeshData, this::setMeshData, new MeshData(), true));
    }

    @Override
    public List<Pair<Vector3f, Vector3f>> getGuideLines(IParticleEmitter emitter, Vector3f position, Vector3f rotation, Vector3f scale) {
        var data = getMeshData();
        var submesh = singleMaterial ? data.getSubmeshDomain(materialIndex) : null;
        var edges = submesh != null ? submesh.edges() : data.getEdges();
        return edges.stream().map(edge -> {
            var a = new Vector3f(edge.a).mul(scale);
            var b = new Vector3f(edge.b).mul(scale);
            a = Vector3fHelper.rotateYXY(a, rotation).add(position);
            b = Vector3fHelper.rotateYXY(b, rotation).add(position);
            return new Pair<>(a, b);
        }).toList();
    }
}
