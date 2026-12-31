package com.lowdragmc.photon.client.vfx.data.mesh;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityForm;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IDynamicMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.FixedKernels;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.gl.GlDevice;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.Objects;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** A mesh the way {@link MeshSurfaces} describes, in the pose it is in now. One that moves has a buffer of its own. */
public final class PosedMesh implements AutoCloseable {
    private static final Std140Layout UNPACKING = new Std140Layout().add("from", GlslType.INT).add("to", GlslType.INT).add("vertices", GlslType.INT);

    private final int across;
    @Nullable
    private GpuBuffer shown;
    @Nullable
    private GpuBuffer own;
    @Nullable
    private PhotonMesh ownOf;
    private PhotonMesh topology = PhotonMesh.EMPTY;
    @Nullable
    private PhotonMesh pose;
    /** What the pose with that {@link #given} came from. */
    @Nullable
    private Object posedBy;
    private long given;
    private final Matrix4f placed = new Matrix4f();
    private final Vector3f from = new Vector3f();
    private final Vector3f low = new Vector3f();
    private final Vector3f high = new Vector3f();
    private int revision;

    /** @param across see {@link MeshSurfaceData} */
    public PosedMesh(int across) {
        this.across = across;
    }

    public GpuBuffer buffer() {
        return Objects.requireNonNull(shown);
    }

    /** What {@link #buffer} is a pose of. */
    public PhotonMesh topology() {
        return topology;
    }

    /** Another number for another pose or another mesh. */
    public int revision() {
        return revision;
    }

    /** What all of it counts from. */
    public Vector3fc from() {
        return from;
    }

    /** The lower corner of the box around it. */
    public Vector3fc low() {
        return low;
    }

    public Vector3fc high() {
        return high;
    }

    /** How much larger it is than it was built. */
    public float scale() {
        return (float) Math.cbrt(Math.abs(placed.determinant3x3()));
    }

    /** @param space where it is when it is that of an entity; any other mesh is where it is put */
    public void update(IModelSource source, VFXDataContext context, VFXSpace space, CommandList commands) {
        var entity = source.asEntityModel();
        if (entity == null) {
            update(context.instance().taken(source), commands);
            return;
        }
        context.instance().hides(entity);
        // the numbers of a far away place in the world are too coarse
        var from = space == VFXSpace.WORLD ? new Vector3f().set(context.origin()) : new Vector3f();
        var form = entity.find(context.level(), context.host().owner(), context.place(), context.instance().clock(), context.instance());
        if (form != null) {
            update(form, place(context, space, form.place()), from, commands);
        } else {
            update(entity.figure(), space == VFXSpace.LOCAL ? new Matrix4f() : context.localToWorld(), from, commands);
        }
    }

    /** From an entity's own frame, which is that of the world but for where it is, to the {@code space}, there counted from the effect. */
    private static Matrix4f place(VFXDataContext context, VFXSpace space, Vector3d entity) {
        var fromOrigin = new Matrix4f().translation(new Vector3f().set(entity.sub(context.origin(), new Vector3d())));
        if (space == VFXSpace.WORLD) return fromOrigin;
        // an effect scaled down to nothing has no inside to be put in
        return context.localToWorld().determinant() == 0 ? fromOrigin : context.localToWorld().invert(new Matrix4f()).mul(fromOrigin);
    }

    /** @param from what {@code place} counts from */
    private void update(@Nullable EntityForm form, Matrix4f place, Vector3f from, CommandList commands) {
        if (form == null) {
            show(MeshSurfaces.of(PhotonMesh.EMPTY, false, across, commands), PhotonMesh.EMPTY);
            return;
        }
        var mesh = form.mesh();
        if (own == null || ownOf != mesh) {
            if (own != null) commands.closeAfter(own);
            own = MeshSurfaces.create(mesh, form.textures()::get, across, commands);
            ownOf = mesh;
        }
        show(own, mesh);
        if (mesh.isEmpty() || posedBy == form && given == form.pose() && placed.equals(place) && this.from.equals(from)) return;
        var geometry = form.geometry().clone();
        var normals = place.normal(new Matrix3f());
        var at = new Vector3f();
        for (int i = 0; i < geometry.length; i += PhotonMesh.FLOATS_PER_GEOMETRY) {
            place.transformPosition(at.set(geometry[i], geometry[i + 1], geometry[i + 2]));
            geometry[i] = at.x;
            geometry[i + 1] = at.y;
            geometry[i + 2] = at.z;
            normals.transform(at.set(geometry[i + 3], geometry[i + 4], geometry[i + 5]));
            geometry[i + 3] = at.x;
            geometry[i + 4] = at.y;
            geometry[i + 5] = at.z;
        }
        posed(MeshSurfaces.pose(commands, own, mesh, geometry, from));
        posedBy = form;
        given = form.pose();
        placed.set(place);
        this.from.set(from);
        pose = null;
    }

    private void update(IModelSource source, CommandList commands) {
        var mesh = source.getMesh();
        var whole = MeshSurfaces.of(mesh.topology(), source.hasAtlasUV(), across, commands);
        var moving = source.asDynamic();
        if (moving != null) moving.onDrawn();
        // its pose may be on the GPU alone
        boolean there = moving != null && moving.glBuffer() != 0;
        placed.identity();
        from.zero();
        if (mesh == mesh.topology() && !there) {
            show(whole, mesh);
            return;
        }
        if (own == null || ownOf != mesh.topology()) {
            if (own != null) commands.closeAfter(own);
            own = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx posed mesh", whole.size());
            commands.copy(whole.all(), own.all());
            ownOf = mesh.topology();
        }
        show(own, mesh.topology());
        if (there) {
            if (posedBy == moving && given == moving.revision()) return;
            take(moving, mesh, commands);
            given = moving.revision();
            posedBy = moving;
            pose = null;
        } else if (pose != mesh) {
            posed(MeshSurfaces.pose(commands, own, mesh, mesh.geometry(), from));
            pose = mesh;
            posedBy = null;
        }
    }

    private void take(IDynamicMesh moving, PhotonMesh mesh, CommandList commands) {
        var target = MeshSurfaces.geometry(Objects.requireNonNull(own), mesh);
        var device = (GlDevice) Objects.requireNonNull(GpuDevice.get());
        if (moving.glPackedNormals()) {
            var buffer = device.wrap("vfx given pose", moving.glBuffer(), moving.glByteOffset() + mesh.vertexCount() * 16L);
            commands.kernel(FixedKernels.get("vfx_pose", "VFX_POSE")).storage(0, buffer.all(), GpuAccess.READ).storage(1, own.all(), GpuAccess.WRITE)
                    .uniform(0, commands.uniforms(UNPACKING.size(), (block, base) -> {
                        UNPACKING.putInts(block, base, "from", (int) (moving.glByteOffset() / 4));
                        UNPACKING.putInts(block, base, "to", (int) (target.offset() / 4));
                        UNPACKING.putInts(block, base, "vertices", mesh.vertexCount());
                    })).dispatch(Mth.positiveCeilDiv(mesh.vertexCount(), 64));
        } else {
            var buffer = device.wrap("vfx given pose", moving.glBuffer(), moving.glByteOffset() + target.size());
            commands.copy(buffer.slice(moving.glByteOffset(), target.size()), target);
        }
        posed(MeshSurfaces.bounds(mesh.topology().geometry()));
        if (moving.bounds(low, high)) return;
        var room = new Vector3f(high).sub(low).mul(0.5f);
        low.sub(room);
        high.add(room);
    }

    private void show(GpuBuffer buffer, PhotonMesh mesh) {
        if (shown == buffer && topology == mesh) return;
        shown = buffer;
        topology = mesh;
        pose = null;
        posedBy = null;
        posed(MeshSurfaces.bounds(mesh.geometry()));
    }

    private void posed(float[] corners) {
        low.set(corners[0], corners[1], corners[2]);
        high.set(corners[4], corners[5], corners[6]);
        revision++;
    }

    @Override
    public void close() {
        if (own != null) own.close();
        own = null;
    }
}
