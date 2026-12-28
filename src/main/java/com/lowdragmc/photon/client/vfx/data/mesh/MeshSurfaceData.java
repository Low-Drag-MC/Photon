package com.lowdragmc.photon.client.vfx.data.mesh;

import com.lowdragmc.photon.client.gameobject.emitter.data.model.IDynamicMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.gl.GlDevice;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.data.VFXInput;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * The surface of a mesh, in the pose it is in. {@code pd_<name>Surface}, {@code pd_<name>Edge} and
 * {@code pd_<name>Vertex} pick a {@code PD_Surface} of it for three numbers in 0..1 and one of its parts, all for -1.
 */
public record MeshSurfaceData(VFXInput mesh) implements VFXData {
    public static final String SURFACE = "Surface";
    public static final String EDGE = "Edge";
    public static final String VERTEX = "Vertex";
    public static final List<String> PLACES = List.of(SURFACE, EDGE, VERTEX);

    public String pick(String place, String numbers, String part) {
        return "pd_" + name() + place + "(" + numbers + ", " + part + ")";
    }

    /** The buffer that was bound last, and for a mesh that moves one of its own. */
    private static final class Held implements AutoCloseable {
        @Nullable
        private GpuBuffer shown;
        @Nullable
        private GpuBuffer own;
        @Nullable
        private PhotonMesh topology;
        @Nullable
        private PhotonMesh pose;
        /** What the pose with that {@link #revision} came from. */
        @Nullable
        private IDynamicMesh posedBy;
        private long revision;

        private void update(IModelSource source, CommandList commands) {
            var mesh = source.getMesh();
            var whole = MeshSurfaces.of(mesh.topology(), commands);
            var moving = source.asDynamic();
            // its pose may be on the GPU alone, and then in the very form it is needed in
            boolean there = moving != null && moving.glBuffer() != 0 && !moving.glPackedNormals();
            if (moving != null) moving.onDrawn();
            if (mesh == mesh.topology() && !there) {
                shown = whole;
                return;
            }
            if (own == null || topology != mesh.topology()) {
                if (own != null) commands.closeAfter(own);
                own = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx posed mesh", whole.size());
                commands.copy(whole.all(), own.all());
                topology = mesh.topology();
                pose = null;
                posedBy = null;
            }
            if (there) {
                if (posedBy != moving || revision != moving.revision()) {
                    var target = MeshSurfaces.geometry(own, mesh);
                    var given = ((GlDevice) Objects.requireNonNull(GpuDevice.get())).wrap("vfx given pose", moving.glBuffer(),
                            moving.glByteOffset() + target.size());
                    commands.copy(given.slice(moving.glByteOffset(), target.size()), target);
                    revision = moving.revision();
                    posedBy = moving;
                    pose = null;
                }
            } else if (pose != mesh) {
                var target = MeshSurfaces.geometry(own, mesh);
                var data = ByteBuffer.allocateDirect((int) target.size()).order(ByteOrder.nativeOrder());
                data.asFloatBuffer().put(mesh.geometry());
                commands.upload(target, data);
                pose = mesh;
                posedBy = null;
            }
            shown = own;
        }

        @Override
        public void close() {
            if (own != null) own.close();
            own = null;
        }
    }

    public String name() {
        return "mesh" + Integer.toUnsignedString(mesh.hashCode(), 36);
    }

    @Override
    public int storages() {
        return 1;
    }

    @Override
    public int preparations() {
        return 1;
    }

    @Override
    public String declare(Slots slots) {
        return """
                #moj_import <photon:vfx/mesh.glsl>
                layout(std430, binding = @binding) readonly buffer PD_@name {
                    int pd_@nameVertices, pd_@nameParts;
                    uint pd_@nameGeometryAt, pd_@nameAttributesAt, pd_@nameTrianglesAt, pd_@nameEdgesAt, pd_@nameListAt, pd_@nameUnused;
                    uint pd_@name[];
                };
                uvec2 pd_@nameRange(int part, uint kind) {
                    uint at = (part < 0 ? 0u : uint(min(part, pd_@nameParts - 1) + 1)) * 6u + kind * 2u;
                    return uvec2(pd_@name[at], pd_@name[at + 1u]);
                }
                float pd_@nameShare(uint at) {
                    return uintBitsToFloat(pd_@name[at]);
                }
                // which one of those from range.x to range.y the number falls on, and where within it
                uint pd_@nameFind(uint at, uint words, uvec2 range, inout float number) {
                    uint share = at + words - 1u;
                    float from = range.x == 0u ? 0.0 : pd_@nameShare(share + (range.x - 1u) * words);
                    float to = pd_@nameShare(share + (range.y - 1u) * words);
                    float place = mix(from, to, number);
                    uint low = range.x;
                    uint high = range.y - 1u;
                    while (low < high) {
                        uint middle = (low + high) >> 1u;
                        if (pd_@nameShare(share + middle * words) <= place) low = middle + 1u; else high = middle;
                    }
                    float before = low == 0u ? 0.0 : pd_@nameShare(share + (low - 1u) * words);
                    float own = pd_@nameShare(share + low * words) - before;
                    number = own > 0.0 ? clamp((place - before) / own, 0.0, 1.0) : 0.5;
                    return at + low * words;
                }
                PD_Surface pd_@nameBlend(uvec3 corners, vec3 weights) {
                    PD_Surface surface = PD_NO_SURFACE;
                    surface.normal = vec3(0.0);
                    surface.color = vec4(0.0);
                    for (int i = 0; i < 3; i++) {
                        uint g = pd_@nameGeometryAt + corners[i] * 6u;
                        uint a = pd_@nameAttributesAt + corners[i] * 3u;
                        surface.position += weights[i] * uintBitsToFloat(uvec3(pd_@name[g], pd_@name[g + 1u], pd_@name[g + 2u]));
                        surface.normal += weights[i] * uintBitsToFloat(uvec3(pd_@name[g + 3u], pd_@name[g + 4u], pd_@name[g + 5u]));
                        surface.uv += weights[i] * uintBitsToFloat(uvec2(pd_@name[a], pd_@name[a + 1u]));
                        surface.color += weights[i] * unpackUnorm4x8(pd_@name[a + 2u]);
                    }
                    surface.normal = pv_direction(surface.normal);
                    return surface;
                }
                PD_Surface pd_@nameSurface(vec3 numbers, int part) {
                    uvec2 range = pd_@nameRange(part, 0u);
                    if (range.x >= range.y) return PD_NO_SURFACE;
                    uint at = pd_@nameFind(pd_@nameTrianglesAt, 4u, range, numbers.x);
                    float far = sqrt(clamp(numbers.y, 0.0, 1.0));
                    return pd_@nameBlend(uvec3(pd_@name[at], pd_@name[at + 1u], pd_@name[at + 2u]),
                            vec3(1.0 - far, far * (1.0 - numbers.z), far * numbers.z));
                }
                PD_Surface pd_@nameEdge(vec3 numbers, int part) {
                    uvec2 range = pd_@nameRange(part, 1u);
                    if (range.x >= range.y) return PD_NO_SURFACE;
                    uint at = pd_@nameFind(pd_@nameEdgesAt, 3u, range, numbers.x);
                    return pd_@nameBlend(uvec3(pd_@name[at], pd_@name[at + 1u], 0u), vec3(1.0 - numbers.x, numbers.x, 0.0));
                }
                PD_Surface pd_@nameVertex(vec3 numbers, int part) {
                    uvec2 range = pd_@nameRange(part, 2u);
                    if (range.x >= range.y) return PD_NO_SURFACE;
                    uint picked = min(range.x + uint(numbers.x * float(range.y - range.x)), range.y - 1u);
                    return pd_@nameBlend(uvec3(pd_@name[pd_@nameListAt + picked], 0u, 0u), vec3(1.0, 0.0, 0.0));
                }
                """.replace("@binding", "" + slots.storage()).replace("@name", name());
    }

    private Held held(VFXDataContext context) {
        return context.system().extra(this, Held::new);
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        // code may give the source itself, one that cannot be saved
        var given = mesh.of(context.instance(), Object.class, MeshValue.defaultValue());
        held(context).update(given instanceof IModelSource source ? source
                : (given instanceof MeshValue value ? value : MeshValue.defaultValue()).source(), commands);
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        kernel.storage(slots.storage(), Objects.requireNonNull(held(context).shown).all(), GpuAccess.READ);
    }
}
