package com.lowdragmc.photon.client.vfx.render;

import static com.lowdragmc.photon.client.vfx.compiler.KernelInterface.*;

import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.GpuParticleRenderer;
import com.lowdragmc.photon.client.gameobject.particle.renderer.ParticleInstanceSource;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuSort;
import com.lowdragmc.photon.client.gpu.gl.GlDevice;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.OutputGlsl;
import com.lowdragmc.photon.client.vfx.compiler.RibbonGlsl;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * One output of one playing effect. In a frame that shows it, kernels turn the living particles into instances for the
 * materials at hand, sorted and culled if need be, and leave the count for the draw where the GPU finds it.
 */
public final class VFXOutputDraw implements IParticle, VFXScheduler.FrameWork, AutoCloseable {
    private static final int DRAW_ARGUMENT_BYTES = 20;
    /** What the PHOTON_VAT variant of particle.glsl fetches for its phase. */
    private static final long ANIMATION_CHANNELS = PhotonGpuChannels.maskOf(PhotonGpuChannels.Kind.TILE_MODEL,
            List.of("addition_gpu_data.random", "addition_gpu_data.t"));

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
    private static final float HALF_DIAGONAL = 0.87f;

    private final VFXInstance instance;
    private final int systemIndex;
    private final VFXProgram.SystemProgram system;
    private final CompiledVFX.Output output;
    private final VFXOutputSetting.Runtime renderer;
    private final VFXOutputPass pass;
    private final Emitter owner;
    private final Buffers buffers = new Buffers();

    @Nullable
    private ObjectFrame frame;
    private final Matrix4f clip = new Matrix4f();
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

    private record Look(@Nullable IModelSource model, boolean shade, boolean blockUV) {
    }

    /** @param owner answers for its age and randomness where the pipeline asks a particle */
    public VFXOutputDraw(VFXInstance instance, int systemIndex, CompiledVFX.Output output,
                         VFXOutputSetting.Runtime renderer, Emitter owner) {
        this.instance = instance;
        this.systemIndex = systemIndex;
        this.system = instance.program().systems().get(systemIndex);
        this.output = output;
        this.renderer = renderer;
        this.pass = new VFXOutputPass(renderer, output.shape());
        this.owner = owner;
        this.source = new Source(output, renderer, system.system().capacity());
        AutoCloseCleaner.registerRenderThread(this, buffers);
    }

    public CompiledVFX.Output output() {
        return output;
    }

    public VFXOutputSetting.Runtime renderer() {
        return renderer;
    }

    public VFXOutputPass pass() {
        return pass;
    }

    /** What the coming frame shows; before the draw is queued. */
    public void frame(ObjectFrame frame) {
        this.frame = frame;
    }

    public void preload() {
        settleVariant();
        system.output(output, variant);
        if (output.ribbon() != null) {
            system.ribbonOrder(output.ribbon());
            system.segments(output, variant);
        } else if (variant.ordered()) system.order(sort(), output.culls());
    }

    boolean isReady() {
        return ready;
    }

    @Override
    public VFXInstance instance() {
        return instance;
    }

    @Override
    public void failed() {
        ready = false;
        uploadedIndexCount = -1;
    }

    /** What the last frame drew, one after the other as {@link OutputGlsl} writes them. For tests. */
    @Nullable
    public GpuBuffer instances() {
        return ready ? instances : null;
    }

    /** The arguments of that draw: indices, instances. For tests. */
    @Nullable
    public GpuBuffer arguments() {
        return ready ? buffers.arguments : null;
    }

    boolean usesVertexAnimation() {
        return buffers.geometry != null && buffers.geometry.usesVertexAnimation();
    }

    /** Asks for its instances as the current matrices see them. */
    void request() {
        clip.set(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
        ready = false;
        VFXScheduler.afterSteps(this);
    }

    void draw(ShaderInstance shader) {
        if (buffers.geometry != null && buffers.arguments != null) {
            buffers.geometry.draw(shader, GlDevice.idOf(buffers.arguments), 0);
        }
    }

    @Override
    @Nullable
    public GpuSort.Job order(CommandList commands, VFXScheduler.Recorder recorder) {
        if (frame == null || !recorder.hasParticles(instance)) return null;
        var state = instance.systems().get(systemIndex);
        if (!prepareGeometry()) return null;
        writeArguments(commands);
        view = commands.uniforms(VIEW.size(), (buffer, base) -> writeView(buffer, base, recorder));

        ready = true;
        if (!variant.ordered()) return null;
        var ribbon = output.ribbon();
        var kernel = ribbon != null ? system.ribbonOrder(ribbon) : system.order(sort(), output.culls());
        if (kernel == null) {
            if (ribbon != null) ready = false;
            variant = new OutputGlsl.Variant(variant.channels(), variant.custom(), false);
            return null;
        }
        int capacity = system.system().capacity();
        var items = ribbon != null ? GpuSort.Items.QUADS : GpuSort.Items.PAIRS;
        if (buffers.order == null) {
            buffers.order = device().createBuffer("vfx order", OutputGlsl.ORDER_HEADER + (long) capacity * items.bytes());
        }
        commands.fill(buffers.order.slice(0, OutputGlsl.ORDER_HEADER), 0);
        commands.kernel(kernel)
                .storage(ATTRIBUTES, state.attributes().all(), GpuAccess.READ)
                .storage(LISTS, state.lists().all(), GpuAccess.READ)
                .storage(STATE, state.state().all(), GpuAccess.READ)
                .storage(ORDER, buffers.order.all(), GpuAccess.READ_WRITE)
                .uniform(VIEW_BINDING, view)
                .dispatchIndirect(state.groups());
        if (ribbon == null && sort().equals(OutputContext.SORT_OFF)) return null;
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
        var state = instance.systems().get(systemIndex);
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
        if (variant.ordered() && buffers.order != null) {
            dispatch.storage(ORDER, buffers.order.all(), GpuAccess.READ);
        }
        dispatch.dispatchIndirect(state.groups());
    }

    private void recordPoints(CommandList commands, CommandList.DispatchBuilder dispatch, VFXInstance.SystemState state) {
        long bytes = 4L * RibbonGlsl.pointWords(variant.custom()) * system.system().capacity();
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
        var dispatch = commands.kernel(kernel).uniform(VIEW_BINDING, view).uniform(STEP_BINDING, step)
                .storage(RibbonGlsl.POINTS, buffers.points.all(), GpuAccess.READ)
                .storage(INSTANCES, instances.all(), GpuAccess.WRITE)
                .storage(DRAW_ARGUMENTS, buffers.arguments.all(), GpuAccess.READ)
                .storage(RibbonGlsl.TEXELS, texels.all(), GpuAccess.WRITE);
        if (variant.channels() != 0 && records != null) dispatch.storage(RECORDS, records.all(), GpuAccess.WRITE);
        if (variant.custom() && customRecords != null) {
            dispatch.storage(CUSTOM_RECORDS, customRecords.all(), GpuAccess.WRITE);
        }
        dispatch.dispatchIndirect(instance.systems().get(systemIndex).groups());
    }

    private static GpuDevice device() {
        return Objects.requireNonNull(GpuDevice.get());
    }

    private boolean isMesh() {
        return output.shape() == CompiledVFX.Shape.MESH;
    }

    private boolean settleVariant() {
        boolean mesh = isMesh();
        var kind = OutputGlsl.kind(output);
        var animation = mesh ? renderer.getModelSource().vertexAnimation() : null;
        long channels = 0;
        boolean custom = animation != null && animation.usesCustomPhase();
        boolean meshAttributes = false;
        for (var setting : renderer.getMaterials()) {
            var material = setting.getMaterial();
            channels |= material.getUsedChannelMask();
            custom |= material.usesCustomData();
            meshAttributes |= material.usesMeshAttributes();
        }
        if (animation != null) channels |= ANIMATION_CHANNELS;
        channels &= PhotonGpuChannels.supportedMask(kind);
        variant = new OutputGlsl.Variant(channels, custom,
                output.ribbon() != null || output.culls() || !sort().equals(OutputContext.SORT_OFF));
        source.dataTexels = OutputGlsl.recordTexels(output, channels);
        source.customTexels = custom ? 4 : 0;
        return meshAttributes;
    }

    private boolean prepareGeometry() {
        boolean meshAttributes = settleVariant();
        boolean mesh = isMesh();
        long recordBytes = Math.max(1, source.dataTexels) * 16L * system.system().capacity();

        var wanted = mesh ? new Look(renderer.getModelSource(), renderer.isShade(), renderer.isUseBlockUV())
                : new Look(null, false, false);
        if (buffers.geometry == null) {
            var source = this.source;
            buffers.geometry = output.ribbon() != null ? GpuParticleRenderer.ribbons(source::dataTexels, source::customTexels)
                    : GpuParticleRenderer.tiles(source);
        } else if (!wanted.equals(look)) {
            buffers.geometry.dispose();
        }
        look = wanted;
        int capacity = system.system().capacity();
        int points = output.ribbon() != null ? 4 : 0;
        var ids = buffers.geometry.prepare(capacity, points, mesh && renderer.isTangent(), meshAttributes,
                output.columns() * output.rows() > 1 ? 1 : 0);
        if (ids == null) return false;
        if (!ids.equals(wrappedIds) || instances == null) {
            var gl = (GlDevice) device();
            instances = gl.wrap("vfx instances", ids.instances(), OutputGlsl.instanceWords(output) * 4L * capacity);
            records = ids.records() == 0 ? null : gl.wrap("vfx records", ids.records(), recordBytes);
            customRecords = ids.customRecords() == 0 ? null : gl.wrap("vfx custom records", ids.customRecords(), 4 * 16L * capacity);
            texels = ids.points() == 0 ? null : gl.wrap("vfx ribbon texels", ids.points(), RibbonGlsl.SEGMENT_TEXELS * 16L * capacity);
            wrappedIds = ids;
        } else if (records != null && records.size() != recordBytes) {
            records = ((GlDevice) device()).wrap("vfx records", ids.records(), recordBytes);
        }
        return true;
    }

    private void writeArguments(CommandList commands) {
        if (buffers.arguments == null) {
            buffers.arguments = device().createBuffer("vfx draw arguments", DRAW_ARGUMENT_BYTES);
            uploadedIndexCount = -1;
        }
        int indexCount = Objects.requireNonNull(buffers.geometry).indexCount();
        if (indexCount == uploadedIndexCount) return;
        uploadedIndexCount = indexCount;
        var arguments = ByteBuffer.allocateDirect(DRAW_ARGUMENT_BYTES).order(ByteOrder.nativeOrder());
        arguments.putInt(0, indexCount);
        commands.upload(buffers.arguments.all(), arguments);
    }

    private void writeView(ByteBuffer buffer, int base, VFXScheduler.Recorder recorder) {
        var camera = Objects.requireNonNull(recorder.camera());
        var frame = Objects.requireNonNull(this.frame);
        boolean local = system.system().space() == VFXSpace.LOCAL;
        // world positions count from the origin of the last step, wherever the object is by now
        var pose = local ? frame.pose() : Objects.requireNonNull(instance.latestPose());
        var eye = camera.getPosition();
        var origin = frame.pose().origin();
        var at = frame.pose().localToWorld().getTranslation(new Vector3f());
        put(buffer, base, "pv_toCamera", VFXScheduler.toCamera(system.system().space(), pose, camera));
        put(buffer, base, "pv_clip", clip);
        put(buffer, base, "pv_cameraRotation", camera.rotation());
        put(buffer, base, "pv_spaceRotation", local ? frame.rotation() : new Quaternionf());
        put(buffer, base, "pv_spaceScale", local ? frame.scale() : new Vector3f(1));
        VIEW.putInts(buffer, base, "pv_objectLight", frame.light());
        VIEW.put(buffer, base, "pv_cameraPosition", (float) eye.x, (float) eye.y, (float) eye.z);
        VIEW.put(buffer, base, "pv_objectT", frame.t());
        put(buffer, base, "pv_modelPivot", isMesh() ? renderer.getModelPivot() : new Vector3f());
        VIEW.put(buffer, base, "pv_modelReach", isMesh() ? reach(renderer.getModelSource()) : HALF_DIAGONAL);
        VIEW.put(buffer, base, "pv_objectAge", frame.age());
        VIEW.put(buffer, base, "pv_objectPosition", (float) (origin.x + at.x), (float) (origin.y + at.y), (float) (origin.z + at.z));
        put(buffer, base, "pv_objectRotation", frame.rotation());
    }

    /** The farthest a vertex gets from the middle of the model; out of all bounds for one that moves by itself. */
    private static float reach(IModelSource model) {
        boolean moves = model.asDynamic() != null || model.vertexAnimation() != null;
        return moves || model.asMultiMesh() != null ? 1e6f : model.getMesh().reach();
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
        if (!output.sort().equals(OutputContext.SORT_AUTO)) return output.sort();
        for (var material : renderer.getMaterials()) {
            if (dependsOnOrder(material)) return OutputContext.SORT_FAR_FIRST;
        }
        return OutputContext.SORT_OFF;
    }

    private static boolean dependsOnOrder(MaterialSetting material) {
        var blend = BlendMode.Preset.of(material.getEffectiveBlendMode());
        return blend != BlendMode.Preset.ADDITIVE && blend != BlendMode.Preset.MULTIPLY && blend != BlendMode.Preset.OPAQUE;
    }

    /** Apart from the draw: the geometry keeps it, and must not keep a forgotten draw alive. */
    private static final class Source implements ParticleInstanceSource {
        private final CompiledVFX.Output output;
        private final VFXOutputSetting.Runtime renderer;
        private final int capacity;
        private int dataTexels;
        private int customTexels;

        private Source(CompiledVFX.Output output, VFXOutputSetting.Runtime renderer, int capacity) {
            this.output = output;
            this.renderer = renderer;
            this.capacity = capacity;
        }

        @Override
        public boolean isModel() {
            return output.shape() == CompiledVFX.Shape.MESH;
        }

        @Override
        public IModelSource modelSource() {
            return renderer.getModelSource();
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

    @Override
    public PhotonFXRenderPass getRenderType() {
        return pass;
    }

    @Override
    public RandomSource getRandomSource() {
        return owner.getRandomSource();
    }

    @Override
    public boolean isRemoved() {
        return false;
    }

    @Override
    public float getT() {
        return owner.getT();
    }

    @Override
    public float getT(float partialTicks) {
        return owner.getT(partialTicks);
    }

    @Override
    public float getMemRandom(Object object) {
        return owner.getMemRandom(object);
    }

    @Override
    public float getMemRandom(Object object, Function<RandomSource, Float> randomFunc) {
        return owner.getMemRandom(object, randomFunc);
    }

    @Override
    public void updateTick(float dt) {
    }
}
