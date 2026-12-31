package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MeshPieces;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.particle.renderer.GpuParticleRenderer;
import com.lowdragmc.photon.client.gameobject.particle.renderer.VertexCapture;
import com.lowdragmc.photon.client.gameobject.particle.renderer.ParticleInstanceSource;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSort;
import com.lowdragmc.photon.client.gpu.gl.GlDevice;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.compiler.RibbonGlsl;
import com.lowdragmc.photon.client.vfx.compiler.SurfaceGlsl;
import com.lowdragmc.photon.client.vfx.data.mesh.PieceTable;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2i;
import org.joml.Vector3f;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.*;

/** All an output draws, or what it draws with one of its meshes: the geometry, and the kernels and buffers for its instances. */
final class VFXOutputPart implements VFXScheduler.FrameWork, AutoCloseable {
    private static final int DRAW_ARGUMENT_BYTES = 20;
    /** As many numbers as the light of an instance has room for. */
    private static final int MOST_PIECES = 1 << 16;
    /** What the PHOTON_VAT variant of particle.glsl fetches for its phase. */
    private static final long ANIMATION_CHANNELS = PhotonGpuChannels.maskOf(PhotonGpuChannels.Kind.TILE_MODEL,
            List.of("addition_gpu_data.random", "addition_gpu_data.t"));
    private static final long FRAME_CHANNELS = PhotonGpuChannels.maskOf(PhotonGpuChannels.Kind.TILE,
            List.of("addition_gpu_data.uv_frame", "addition_gpu_data.uv_blend"));

    /** The GL side, apart so that it can outlive a forgotten draw by one cleaning. */
    private static final class Buffers implements AutoCloseable {
        @Nullable
        GpuParticleRenderer geometry;
        @Nullable
        GpuBuffer arguments;
        @Nullable
        GpuBuffer order;
        @Nullable
        GpuSort.Job sort;
        /** Ribbons only: what goes from one kernel to the next. */
        @Nullable
        GpuBuffer points;

        @Override
        public void close() {
            if (geometry != null) geometry.dispose();
            if (sort != null) sort.close();
            if (order != null) order.close();
            if (arguments != null) arguments.close();
            if (points != null) points.close();
            geometry = null;
            sort = null;
            order = null;
            arguments = null;
            points = null;
        }
    }

    /** From the middle of a cube of size one to its corner. */
    static final float HALF_DIAGONAL = 0.87f;

    private final VFXOutputDraw draw;
    private final VFXInstance instance;
    private final VFXProgram.SystemProgram system;
    private final CompiledVFX.Output output;
    private final VFXOutputSetting.Runtime renderer;
    private final Buffers buffers = new Buffers();

    private MeshShare share = MeshShare.ALL;
    private boolean ready;
    // what the geometry was built with
    @Nullable
    private Look look;
    private final Source source;
    private int uploadedIndexCount = -1;
    private GpuParticleRenderer.Buffers wrappedIds = GpuParticleRenderer.Buffers.NONE;
    @Nullable
    private GpuBuffer instances, records, customRecords, texels;
    // for record(), decided in order()
    private OutputGlsl.Variant variant = new OutputGlsl.Variant(0, false, false);
    @Nullable
    private CommandList.UniformRange view;

    /** Columns and rows of the sheet of pictures. */
    private final Vector2i sheet = new Vector2i(1);
    /** Whether the particles tell the material which picture of its own sheet to show. */
    private boolean framed;

    private record Look(@Nullable IModelSource model, boolean shade, boolean blockUV) {
    }

    VFXOutputPart(VFXOutputDraw draw, int mesh) {
        this.draw = draw;
        this.instance = draw.instance();
        this.system = draw.system();
        this.output = draw.output();
        this.renderer = draw.renderer();
        this.source = new Source(output, renderer, system.system().capacity(), mesh);
        AutoCloseCleaner.registerRenderThread(this, buffers);
    }

    void preload() {
        settleVariant();
        system.prepareOutput(output, variant);
        if (output.ribbon() == null && variant.ordered()) system.prepareOrder(output, sort(), culls(), pick());
    }

    boolean isReady() {
        return ready;
    }

    @Override
    public VFXInstance instance() {
        return instance;
    }

    @Override
    @Nullable
    public VFXInstance.SystemState owner() {
        return instance.systems().isEmpty() ? null : draw.state();
    }

    @Override
    public void failed() {
        ready = false;
        uploadedIndexCount = -1;
    }

    void take(MeshShare share) {
        this.share = share;
    }

    /** Asks for the instances of the particles that are its share. */
    void request() {
        ready = false;
        boolean indexed = pick() == OutputGlsl.Pick.SHARE && system.system().layout().has(VFXAttributes.MESH_INDEX);
        if (share.isLucky() || indexed) VFXScheduler.afterSteps(this);
    }

    @Nullable
    GpuBuffer instances() {
        return ready ? instances : null;
    }

    @Nullable
    GpuBuffer segments() {
        return ready ? texels : null;
    }

    @Nullable
    GpuBuffer arguments() {
        return ready ? buffers.arguments : null;
    }

    MaterialContext context(MaterialContext context, IMaterial material) {
        return framed && material.sheet() != null ? context.framed() : context;
    }

    boolean usesVertexAnimation() {
        return buffers.geometry != null && buffers.geometry.usesVertexAnimation();
    }

    /** The one that is on its model, 0 when no material shows it. */
    int ownTexture() {
        return source.ownTexture ? source.modelSource().texture() : 0;
    }

    void draw(ShaderInstance shader) {
        draw(shader, null);
    }

    /** @param capture see {@link GpuParticleRenderer#draw} */
    void draw(ShaderInstance shader, @Nullable VertexCapture capture) {
        if (buffers.geometry == null || buffers.arguments == null) return;
        Runnable drawing = () -> buffers.geometry.draw(shader, GlDevice.idOf(buffers.arguments), draws(), capture);
        var meter = draw.state().meter();
        if (meter == null) drawing.run();
        else meter.draw(device(), drawing);
    }

    /** How many vertices {@code particles} of them are at the most. */
    long vertices(int particles) {
        if (buffers.geometry == null) return 0;
        return (long) buffers.geometry.indexCount() * Math.min(particles, system.system().capacity());
    }

    private int draws() {
        return output.pieces() ? Math.min(system.system().capacity(), MOST_PIECES) : 1;
    }

    private OutputGlsl.Pick pick() {
        return share.isAll() ? OutputGlsl.Pick.ALL : output.meshSizes() != null ? OutputGlsl.Pick.SIZE : OutputGlsl.Pick.SHARE;
    }

    @Nullable
    private ComputePipeline orderKernel() {
        return system.order(output, sort(), culls(), pick());
    }

    @Override
    @Nullable
    public GpuSort.Job order(CommandList commands, VFXScheduler.Recorder recorder) {
        if (draw.frame() == null || !recorder.hasParticles(instance)) return null;
        var state = draw.state();
        if (state.isResting()) return null;
        if (!prepareGeometry()) return null;
        writeArguments(commands);
        view = commands.uniforms(VIEW.size(), (buffer, base) -> writeView(buffer, base, recorder));

        ready = true;
        if (!variant.ordered()) return null;
        var ribbon = output.ribbon();
        var kernel = ribbon != null ? system.ribbonOrder(ribbon) : orderKernel();
        if (kernel == null) {
            if (ribbon != null || !share.isAll() || !system.isBuilt()) ready = false;
            if (!system.isBuilt()) return null;
            variant = new OutputGlsl.Variant(variant.channels(), variant.custom(), false);
            return null;
        }
        int capacity = system.system().capacity();
        var items = ribbon != null ? GpuSort.Items.QUADS : GpuSort.Items.PAIRS;
        if (buffers.order == null) {
            buffers.order = device().createBuffer("vfx order", OutputGlsl.ORDER_HEADER + (long) capacity * items.bytes());
        }
        commands.fill(buffers.order.slice(0, OutputGlsl.ORDER_HEADER), 0);
        var dispatch = ribbon == null && output.places() ? recorder.bindOutput(instance, state, kernel, output.kernel()) : commands.kernel(kernel);
        if (dispatch == null) {
            ready = false;
            return null;
        }
        dispatch.storage(ATTRIBUTES, state.attributes().all(), GpuAccess.READ)
                .storage(LISTS, state.lists().all(), GpuAccess.READ)
                .storage(STATE, state.state().all(), GpuAccess.READ)
                .storage(ORDER, buffers.order.all(), GpuAccess.READ_WRITE)
                .uniform(VIEW_BINDING, view)
                .dispatchIndirect(state.groups());
        if (ribbon == null && (sort().equals(OutputContext.SORT_OFF) || capacity == 1)) return null;
        var sorter = GpuSort.get(device());
        if (sorter == null) {
            // unsorted particles still look like something, an unsorted ribbon does not
            if (ribbon != null) ready = false;
            return null;
        }
        if (buffers.sort == null) buffers.sort = sorter.job(buffers.order.all(), capacity, items);
        return buffers.sort;
    }

    @Override
    public void record(CommandList commands, VFXScheduler.Recorder recorder) {
        if (!ready || view == null || buffers.arguments == null || instances == null) return;
        var kernel = system.output(output, variant);
        var state = draw.state();
        var dispatch = kernel == null ? null : recorder.bindOutput(instance, state, kernel, output.kernel());
        if (dispatch == null) {
            ready = false;
            return;
        }
        if (output.ribbon() != null) {
            recordPoints(commands, dispatch, state);
            return;
        }
        dispatch.uniform(VIEW_BINDING, view)
                .storage(ATTRIBUTES, state.attributes().all(), GpuAccess.READ)
                .storage(LISTS, state.lists().all(), GpuAccess.READ)
                .storage(STATE, state.state().all(), GpuAccess.READ)
                .storage(INSTANCES, instances.all(), GpuAccess.WRITE)
                .storage(DRAW_ARGUMENTS, buffers.arguments.all(), GpuAccess.READ_WRITE);
        if (variant.channels() != 0 && records != null) dispatch.storage(RECORDS, records.all(), GpuAccess.WRITE);
        if (variant.custom() && customRecords != null) {
            dispatch.storage(CUSTOM_RECORDS, customRecords.all(), GpuAccess.WRITE);
        }
        if (output.pieces()) dispatch.storage(PIECES, PieceTable.of(source.pieces(), commands).all(), GpuAccess.READ);
        if (output.surface() != null && texels != null) dispatch.storage(SurfaceGlsl.TEXELS, texels.all(), GpuAccess.WRITE);
        if (variant.ordered() && buffers.order != null) {
            dispatch.storage(ORDER, buffers.order.all(), GpuAccess.READ);
        }
        dispatch.dispatchIndirect(state.groups());
    }

    private void recordPoints(CommandList commands, CommandList.DispatchBuilder dispatch, VFXInstance.SystemState state) {
        long bytes = 4L * RibbonGlsl.pointWords(Objects.requireNonNull(output.ribbon()), variant.custom()) * system.system().capacity();
        if (buffers.points == null || buffers.points.size() < bytes) {
            if (buffers.points != null) commands.closeAfter(buffers.points);
            buffers.points = device().createBuffer("vfx ribbon points", bytes);
        }
        dispatch.uniform(VIEW_BINDING, Objects.requireNonNull(view))
                .storage(ATTRIBUTES, state.attributes().all(), GpuAccess.READ)
                .storage(LISTS, state.lists().all(), GpuAccess.READ)
                .storage(STATE, state.state().all(), GpuAccess.READ)
                .storage(INSTANCES, buffers.points.all(), GpuAccess.WRITE)
                .storage(DRAW_ARGUMENTS, Objects.requireNonNull(buffers.arguments).all(), GpuAccess.READ_WRITE)
                .storage(ORDER, Objects.requireNonNull(buffers.order).all(), GpuAccess.READ)
                .dispatchIndirect(state.groups());
    }

    @Override
    public void finish(CommandList commands, VFXScheduler.Recorder recorder) {
        if (!ready || output.ribbon() == null || view == null || buffers.points == null || buffers.arguments == null
                || instances == null || texels == null) return;
        var kernel = system.segments(output, variant);
        var step = recorder.latestStep(instance);
        if (kernel == null || step == null) {
            ready = false;
            return;
        }
        if (output.ribbon().carried()) {
            var carried = system.carried(output.ribbon(), variant);
            if (carried == null) {
                ready = false;
                return;
            }
            commands.kernel(carried).storage(RibbonGlsl.POINTS, buffers.points.all(), GpuAccess.READ_WRITE)
                    .storage(DRAW_ARGUMENTS, buffers.arguments.all(), GpuAccess.READ).dispatchIndirect(draw.state().groups());
        }
        var dispatch = commands.kernel(kernel).uniform(VIEW_BINDING, view).uniform(STEP_BINDING, step)
                .storage(RibbonGlsl.POINTS, buffers.points.all(), GpuAccess.READ)
                .storage(INSTANCES, instances.all(), GpuAccess.WRITE)
                .storage(DRAW_ARGUMENTS, buffers.arguments.all(), GpuAccess.READ)
                .storage(RibbonGlsl.TEXELS, texels.all(), GpuAccess.WRITE);
        if (variant.channels() != 0 && records != null) dispatch.storage(RECORDS, records.all(), GpuAccess.WRITE);
        if (variant.custom() && customRecords != null) {
            dispatch.storage(CUSTOM_RECORDS, customRecords.all(), GpuAccess.WRITE);
        }
        dispatch.dispatchIndirect(draw.state().groups());
    }

    private static GpuDevice device() {
        return Objects.requireNonNull(GpuDevice.get());
    }

    private boolean isMesh() {
        return output.shape() == CompiledVFX.Shape.MESH;
    }

    private boolean settleVariant() {
        boolean mesh = isMesh();
        source.settle(instance);
        var kind = OutputGlsl.kind(output);
        var animation = mesh ? source.modelSource().vertexAnimation() : null;
        long channels = 0;
        boolean custom = animation != null && animation.usesCustomPhase();
        boolean meshAttributes = false;
        Vector2i own = null;
        for (var setting : renderer.getMaterials()) {
            var material = setting.getMaterial();
            if (own == null) own = material.sheet();
            channels |= material.getUsedChannelMask();
            custom |= material.usesCustomData();
            meshAttributes |= material.usesMeshAttributes();
        }
        if (draw.eye() != null) {
            // none of the materials is there, and none of what they do
            channels = 0;
            custom = animation != null && animation.usesCustomPhase();
        }
        if (animation != null) channels |= ANIMATION_CHANNELS;
        long supported = PhotonGpuChannels.supportedMask(kind);
        framed = own != null && draw.eye() == null && output.written().contains(VFXAttributes.TEX_INDEX) && (supported & FRAME_CHANNELS) == FRAME_CHANNELS;
        if (framed) channels |= FRAME_CHANNELS;
        if (own == null) sheet.set(output.columns(), output.rows());
        else if (framed || draw.eye() != null) sheet.set(own);
        else sheet.set(1);
        channels &= supported;
        variant = new OutputGlsl.Variant(channels, custom,
                output.ribbon() != null || culls() || output.range() != null || !share.isAll() || !sort().equals(OutputContext.SORT_OFF));
        source.dataTexels = OutputGlsl.recordTexels(output, channels);
        source.customTexels = custom ? 4 : 0;
        return meshAttributes;
    }

    private boolean prepareGeometry() {
        boolean meshAttributes = settleVariant();
        boolean mesh = isMesh();
        long recordBytes = Math.max(1, source.dataTexels) * 16L * system.system().capacity();

        var wanted = mesh ? new Look(source.modelSource(), renderer.isShade(), renderer.isUseBlockUV())
                : new Look(null, false, false);
        if (buffers.geometry == null) {
            var source = this.source;
            buffers.geometry = output.ribbon() != null ? GpuParticleRenderer.ribbons(output.ribbon().section(), source::dataTexels, source::customTexels)
                    : output.surface() != null ? GpuParticleRenderer.surface(source::dataTexels, source::customTexels) : GpuParticleRenderer.tiles(source);
        } else if (!wanted.equals(look)) {
            buffers.geometry.dispose();
        }
        look = wanted;
        int capacity = system.system().capacity();
        int points = output.ribbon() != null ? RibbonGlsl.segmentPoints(output.ribbon()) : output.surface() != null ? 1 : 0;
        var ids = buffers.geometry.prepare(capacity, points, mesh && renderer.isTangent(), meshAttributes,
                !framed && sheet.x * sheet.y > 1 ? 1 : 0);
        if (ids == null) return false;
        if (!ids.equals(wrappedIds) || instances == null) {
            var gl = (GlDevice) device();
            instances = gl.wrap("vfx instances", ids.instances(), OutputGlsl.instanceWords(output) * 4L * capacity);
            records = ids.records() == 0 ? null : gl.wrap("vfx records", ids.records(), recordBytes);
            customRecords = ids.customRecords() == 0 ? null : gl.wrap("vfx custom records", ids.customRecords(), 4 * 16L * capacity);
            int texelsEach = output.ribbon() != null ? RibbonGlsl.segmentTexels(output.ribbon()) : SurfaceGlsl.POINT_TEXELS;
            texels = ids.points() == 0 ? null : gl.wrap("vfx points", ids.points(), texelsEach * 16L * capacity);
            wrappedIds = ids;
        } else if (records != null && records.size() != recordBytes) {
            records = ((GlDevice) device()).wrap("vfx records", ids.records(), recordBytes);
        }
        return true;
    }

    private void writeArguments(CommandList commands) {
        if (buffers.arguments == null) {
            buffers.arguments = device().createBuffer("vfx draw arguments", (long) DRAW_ARGUMENT_BYTES * draws());
            uploadedIndexCount = -1;
        }
        if (output.pieces()) {
            commands.fill(buffers.arguments.all(), 0);
            return;
        }
        int indexCount = Objects.requireNonNull(buffers.geometry).indexCount();
        if (indexCount == uploadedIndexCount) return;
        uploadedIndexCount = indexCount;
        var arguments = ByteBuffer.allocateDirect(DRAW_ARGUMENT_BYTES).order(ByteOrder.nativeOrder());
        arguments.putInt(0, indexCount);
        commands.upload(buffers.arguments.all(), arguments);
    }

    private void writeView(ByteBuffer buffer, int base, VFXScheduler.Recorder recorder) {
        var camera = recorder.camera();
        var eye = draw.eye() != null ? draw.eye() : new Eye(Objects.requireNonNull(camera).getPosition(), camera.rotation());
        writeView(buffer, base, eye, draw, Objects.requireNonNull(draw.frame()), draw.clip());
        put(buffer, base, "pv_modelPivot", isMesh() ? renderer.getModelPivot() : new Vector3f());
        VIEW.put(buffer, base, "pv_modelReach", isMesh() ? reach(source.modelSource()) : HALF_DIAGONAL);
        VIEW.putInts(buffer, base, "pv_columns", sheet.x);
        VIEW.putInts(buffer, base, "pv_rows", sheet.y);
        VIEW.putInts(buffer, base, "pv_wholeSheet", framed ? 1 : 0);
        VIEW.putInts(buffer, base, "pv_meshes", share.count());
        VIEW.putInts(buffer, base, "pv_mesh", share.index());
        VIEW.put(buffer, base, "pv_meshFrom", share.from());
        VIEW.put(buffer, base, "pv_meshTo", share.to());
        VIEW.putInts(buffer, base, "pv_meshSeed", instance.seed());
        if (pick() == OutputGlsl.Pick.SIZE) VIEW.put(buffer, base, "pv_firstReach", meshReach(renderer.getModelSource()));
    }

    /** All of it that is the same for every kind of output. */
    static void writeView(ByteBuffer buffer, int base, Eye camera, Measured shown, ObjectFrame frame, Matrix4f clip) {
        var space = shown.system().system().space();
        boolean local = space == VFXSpace.LOCAL;
        // world positions count from the origin of the last step, wherever the object is by now
        var pose = local ? frame.pose() : Objects.requireNonNull(shown.instance().latestPose());
        var eye = camera.position();
        var origin = frame.pose().origin();
        var at = frame.pose().localToWorld().getTranslation(new Vector3f());
        put(buffer, base, "pv_toCamera", VFXScheduler.toCamera(space, pose, eye));
        put(buffer, base, "pv_clip", clip);
        put(buffer, base, "pv_cameraRotation", camera.rotation());
        put(buffer, base, "pv_spaceRotation", local ? frame.rotation() : new Quaternionf());
        put(buffer, base, "pv_spaceScale", local ? frame.scale() : new Vector3f(1));
        VIEW.putInts(buffer, base, "pv_objectLight", frame.light());
        VIEW.put(buffer, base, "pv_cameraPosition", (float) eye.x, (float) eye.y, (float) eye.z);
        VIEW.put(buffer, base, "pv_objectT", frame.t());
        var range = shown.output().range();
        VIEW.put(buffer, base, "pv_nearest", range == null ? 0 : range.nearest());
        VIEW.put(buffer, base, "pv_farthest", range == null ? CompiledVFX.Range.ENDLESS : range.farthest());
        VIEW.put(buffer, base, "pv_spread", shown.output().spread());
        VIEW.put(buffer, base, "pv_objectAge", frame.age());
        VIEW.put(buffer, base, "pv_objectPosition", (float) (origin.x + at.x), (float) (origin.y + at.y), (float) (origin.z + at.z));
        put(buffer, base, "pv_objectRotation", frame.rotation());
    }

    /** The farthest a vertex gets from the middle of the model; out of all bounds for one that moves by itself. */
    private static float reach(IModelSource model) {
        return moves(model) ? 1e6f : model.getMesh().reach();
    }

    private static boolean moves(IModelSource model) {
        return model.asDynamic() != null || model.vertexAnimation() != null;
    }

    /** The same as a guess, going by what a model that moves looks like at rest. Of several meshes, of the first. */
    static float meshReach(IModelSource model) {
        var several = model.asMultiMesh();
        if (several != null) model = several.meshAt(0);
        float reach = model.getMesh().reach();
        return moves(model) ? Math.max(reach, HALF_DIAGONAL) : reach;
    }

    private static void put(ByteBuffer buffer, int base, String name, Matrix4f value) {
        VIEW.put(buffer, base, name, value.get(new float[16]));
    }

    private static void put(ByteBuffer buffer, int base, String name, Quaternionf value) {
        VIEW.put(buffer, base, name, value.x, value.y, value.z, value.w);
    }

    private static void put(ByteBuffer buffer, int base, String name, Vector3f value) {
        VIEW.put(buffer, base, name, value.x, value.y, value.z);
    }

    /** The output's order, with Auto decided by how the materials blend. */
    private String sort() {
        if (draw.eye() != null) return OutputContext.SORT_OFF;
        if (!output.sort().equals(OutputContext.SORT_AUTO)) return output.sort();
        for (var material : renderer.getMaterials()) {
            if (dependsOnOrder(material)) return OutputContext.SORT_FAR_FIRST;
        }
        return OutputContext.SORT_OFF;
    }

    private boolean culls() {
        return output.culls() && draw.eye() == null;
    }

    private static boolean dependsOnOrder(MaterialSetting material) {
        var blend = BlendMode.Preset.of(material.getEffectiveBlendMode());
        return blend != BlendMode.Preset.ADDITIVE && blend != BlendMode.Preset.MULTIPLY && blend != BlendMode.Preset.OPAQUE;
    }

    private record PieceSource(MeshPieces pieces, boolean hasAtlasUV, IModelSource whole) implements IModelSource {
        @Override
        public PhotonMesh getMesh() {
            return pieces.mesh();
        }

        @Override
        public int texture() {
            return whole.texture();
        }

        @Override
        public void invalidate() {
        }

        @Override
        public IModelSource copy() {
            return this;
        }
    }

    /** Apart from the draw: the geometry keeps it, and must not keep a forgotten draw alive. */
    private static final class Source implements ParticleInstanceSource {
        private final CompiledVFX.Output output;
        private final VFXOutputSetting.Runtime renderer;
        private final int capacity;
        private final int mesh;
        private int dataTexels;
        private int customTexels;
        /** The pieces of the mesh as the effect took it; each particle shows one of them. */
        @Nullable
        private PieceSource pieces;
        /** The same for one that is shown as a whole, when it is something the effect had to take. */
        @Nullable
        private IModelSource whole;
        private boolean ownTexture;

        private Source(CompiledVFX.Output output, VFXOutputSetting.Runtime renderer, int capacity, int mesh) {
            this.output = output;
            this.renderer = renderer;
            this.capacity = capacity;
            this.mesh = mesh;
        }

        @Override
        public boolean isModel() {
            return output.shape() == CompiledVFX.Shape.MESH;
        }

        private void settle(VFXInstance instance) {
            ownTexture = isModel() && renderer.showsOwnTexture();
            var model = renderer.getModelSource();
            if (!output.pieces()) {
                // an entity goes on moving, a mesh of it does not: that stays the figure of its kind
                var now = !isModel() || model.asEntityModel() != null ? model : instance.taken(model);
                whole = now == model ? null : now;
                return;
            }
            var taken = instance.taken(model);
            if (ownTexture) taken = taken.textured();
            var now = new PieceSource(MeshPieces.of(taken.getMesh()), taken.hasAtlasUV(), taken);
            if (!now.equals(pieces)) pieces = now;
        }

        private MeshPieces pieces() {
            return pieces == null ? MeshPieces.of(PhotonMesh.EMPTY) : pieces.pieces;
        }

        @Override
        public IModelSource modelSource() {
            if (pieces != null) return pieces;
            var model = whole == null ? renderer.getModelSource() : whole;
            var several = model.asMultiMesh();
            var one = several == null ? model : several.meshAt(mesh);
            return ownTexture ? one.textured() : one;
        }

        @Override
        public boolean isShade() {
            return renderer.isShade();
        }

        @Override
        public boolean isUseBlockUV() {
            return renderer.isUseBlockUV();
        }

        @Override
        public int initialCapacity() {
            return capacity;
        }

        @Override
        public int dataTexels() {
            return dataTexels;
        }

        @Override
        public int customTexels() {
            return customTexels;
        }
    }

    @Override
    public void close() {
        ready = false;
        buffers.close();
        instances = null;
        records = null;
        customRecords = null;
        texels = null;
        wrappedIds = GpuParticleRenderer.Buffers.NONE;
    }
}
