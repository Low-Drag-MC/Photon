package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.VertexFormat;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL40;
import org.lwjgl.opengl.GL43;

import javax.annotation.Nullable;
import java.lang.ref.Cleaner;
import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL33.*;

/**
 * Shared GL-resource backend for instanced particle rendering: owns the VAO, the static base
 * geometry (VBO/EBO) and the per-instance VBO (divisor-1 attributes), and issues the instanced
 * draw call. Subclasses define the base mesh ({@link #createStaticGeometry}) and the per-instance
 * attribute layout ({@link #instanceFloats}/{@link #defineInstanceAttributes}); the per-particle
 * fill math lives in the owning renderer ({@link #beginUpload}/{@link #endUpload}).
 */
abstract class InstancedRenderBackend {
    protected static class InstanceResource implements AutoCloseable {
        protected int vao = -1;
        protected int modelVbo = -1;
        protected int modelEbo = -1;
        // extra static streams, used only by backends whose base mesh is split into more than one
        // buffer (the model path: geometry / attributes / tangents — see ParticleInstanceRenderer)
        protected int attributeVbo = -1;
        protected int tangentVbo = -1;
        protected int instanceVbo = -1;
        /** ⚠️ Not inferred from {@code modelVbo != -1}: a backend can source geometry from a buffer
         *  it does not own, and would then rebuild every frame. */
        protected boolean staticCreated;
        // optional per-point buffer texture (vertex pulling), see pointTexelsPerPoint()
        protected int pointTbo = -1;
        protected int pointTex = -1;
        // optional per-instance additional-data buffer texture (shadergraph), see dataTexelsPerInstance()
        protected int dataTbo = -1;
        protected int dataTex = -1;
        // optional per-instance custom-data buffer texture (shadergraph CustomDataNode), see customTexelsPerInstance()
        protected int customTbo = -1;
        protected int customTex = -1;
        protected int meshAttrTbo = -1;
        protected int meshAttrTex = -1;

        /** Delete just the base-mesh buffers, for a static rebuild that keeps the instance data. */
        void closeStatic() {
            if (modelVbo != -1) {
                glDeleteBuffers(modelVbo);
                modelVbo = -1;
            }

            if (attributeVbo != -1) {
                glDeleteBuffers(attributeVbo);
                attributeVbo = -1;
            }

            if (tangentVbo != -1) {
                glDeleteBuffers(tangentVbo);
                tangentVbo = -1;
            }

            if (modelEbo != -1) {
                glDeleteBuffers(modelEbo);
                modelEbo = -1;
            }

            if (meshAttrTex != -1) {
                glDeleteTextures(meshAttrTex);
                meshAttrTex = -1;
            }

            if (meshAttrTbo != -1) {
                glDeleteBuffers(meshAttrTbo);
                meshAttrTbo = -1;
            }

            staticCreated = false;
        }

        @Override
        public void close() {
            if (vao != -1) {
                glDeleteVertexArrays(vao);
                vao = -1;
            }

            closeStatic();

            if (instanceVbo != -1) {
                glDeleteBuffers(instanceVbo);
                instanceVbo = -1;
            }

            if (pointTex != -1) {
                glDeleteTextures(pointTex);
                pointTex = -1;
            }

            if (pointTbo != -1) {
                glDeleteBuffers(pointTbo);
                pointTbo = -1;
            }

            if (dataTex != -1) {
                glDeleteTextures(dataTex);
                dataTex = -1;
            }

            if (dataTbo != -1) {
                glDeleteBuffers(dataTbo);
                dataTbo = -1;
            }

            if (customTex != -1) {
                glDeleteTextures(customTex);
                customTex = -1;
            }

            if (customTbo != -1) {
                glDeleteBuffers(customTbo);
                customTbo = -1;
            }
        }
    }

    /** Vertex-shader sampler name of the per-point buffer texture (vertex pulling). */
    public static final String POINT_SAMPLER = "PhotonPoints";
    /** Vertex-shader sampler name of the per-instance additional-data buffer texture. */
    public static final String DATA_SAMPLER = "PhotonData";
    /** Vertex-shader sampler name of the per-instance custom-data buffer texture. */
    public static final String CUSTOM_SAMPLER = "PhotonCustomData";
    /** Vertex-shader sampler name of the baked pose table. */
    public static final String VAT_SAMPLER = "PhotonVat";
    public static final String MESH_ATTR_SAMPLER = "PhotonMeshAttr";
    /**
     * Texture units the buffer textures bind to, resolved once against the driver limit instead of
     * hardcoded.
     *
     * <p>These do not have to dodge a shader pack: {@code GL_TEXTURE_BUFFER} and
     * {@code GL_TEXTURE_2D} are separate binding points on the same unit, and the pack's samplers
     * live in its own programs, not ours. What they do have to dodge is the sampler numbering of the
     * <b>Photon material program itself</b> — vanilla assigns {@code Sampler0..N} upward from 0, so
     * a material with many textures could otherwise reach these units and end up sampling two
     * targets from one unit in a single program, which is undefined.
     */
    private static int pointSamplerUnit = -1;
    private static int dataSamplerUnit = -1;
    private static int customSamplerUnit = -1;
    private static int vatSamplerUnit = -1;

    private static void resolveSamplerUnits() {
        if (pointSamplerUnit >= 0) return;
        int limit = GlStateManager._getInteger(GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS);
        // 16 is the GL 3.3 floor, and the four units below it are exactly the four above MC's own 0-11.
        // The floor is 16 rather than the count we need: dipping lower would collide with MC's range,
        // which samples two targets from one unit in one program — undefined, and invisible until it is not.
        int top = Math.max(16, Math.min(limit, 16)) - 1;
        pointSamplerUnit = top;
        dataSamplerUnit = top - 1;
        customSamplerUnit = top - 2;
        vatSamplerUnit = top - 3;
    }

    private static int dummyBufferTexture = -1;

    /**
     * A one-texel zero buffer texture for a declared sampler with nothing to read this draw.
     *
     * <p>⚠️ Not optional: an active {@code samplerBuffer} left unbound stays on unit 0 next to the
     * {@code sampler2D Sampler0}, and strict drivers fail the draw with GL_INVALID_OPERATION.</p>
     */
    static int dummyBufferTexture() {
        if (dummyBufferTexture == -1) {
            RenderSystem.assertOnRenderThread();
            int tbo = glGenBuffers();
            glBindBuffer(GL_TEXTURE_BUFFER, tbo);
            glBufferData(GL_TEXTURE_BUFFER, new float[4], GL_STATIC_DRAW);
            glBindBuffer(GL_TEXTURE_BUFFER, 0);
            int tex = glGenTextures();
            int previous = glGetInteger(GL_TEXTURE_BINDING_BUFFER);
            glBindTexture(GL_TEXTURE_BUFFER, tex);
            glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, tbo);
            glBindTexture(GL_TEXTURE_BUFFER, previous);
            dummyBufferTexture = tex;
        }
        return dummyBufferTexture;
    }

    /** Logged once: a stride mismatch repeats every frame, and one line is enough to name it. */
    private boolean strideReported;

    /**
     * How many floats the upload actually wrote, against the stride the VAO's attribute pointers were
     * built with. They have to agree exactly.
     *
     * <p>⚠️ When they do not, nothing throws and nothing looks obviously broken in the code — every
     * per-instance attribute simply reads from the wrong offset, so scale picks up a light value or a
     * colour and the models draw enormous and misplaced. That is a very hard symptom to reason back from,
     * hence the check.</p>
     */
    void checkInstanceStride(int floatsWritten, int instanceCount) {
        if (strideReported || instanceCount <= 0) return;
        int expected = instanceFloats() * instanceCount;
        if (floatsWritten == expected) return;
        strideReported = true;
        Photon.LOGGER.error("[instancing] wrote {} floats for {} instances but the layout declares {} "
                        + "per instance ({} total). Every per-instance attribute after the mismatch reads "
                        + "from the wrong offset.",
                floatsWritten, instanceCount, instanceFloats(), expected);
    }

    /** The unit {@link #VAT_SAMPLER} binds to, for a subclass that has a table to bind. */
    protected static int vatSamplerUnit() {
        resolveSamplerUnits();
        return vatSamplerUnit;
    }

    /** Model passes never use PhotonPoints, so PhotonMeshAttr shares unit 15 cleanly within the GL 3.3 16-unit budget. */
    protected static int meshAttrSamplerUnit() {
        resolveSamplerUnits();
        return pointSamplerUnit;
    }

    static int dataUnit() {
        resolveSamplerUnits();
        return dataSamplerUnit;
    }

    static int customUnit() {
        resolveSamplerUnits();
        return customSamplerUnit;
    }

    @Getter
    private boolean initialized = false;

    @Nullable
    private InstanceResource resource;
    @Nullable
    private Cleaner.Cleanable cleanable;

    protected int modelEboSize = 0;
    protected int instanceDataSize = 0; // number of floats per instance
    private int maxInstancesSize = 0;
    private int maxPointsSize = 0;
    /** In floats: the record stride varies with the channels a pass reads. */
    private long maxDataFloats = 0;
    private int dataTexels = 1;
    private int maxCustomSize = 0;
    private int instanceCount = 0;
    /** The instance the attribute pointers currently start at; see {@link #drawRange}. */
    private int pointedBase = 0;
    @Nullable
    private static FloatBuffer instanceDataBuffer = null;
    @Nullable
    private static FloatBuffer pointDataBuffer = null;
    @Nullable
    private static FloatBuffer recordDataBuffer = null;
    @Nullable
    private static FloatBuffer customDataBuffer = null;

    /** The GL handles, or null before {@link #init()} / after {@link #dispose()}. */
    @Nullable
    protected InstanceResource resource() {
        return resource;
    }

    /** Uploads the static base mesh into {@code resource.modelVbo}/{@code modelEbo} (the VAO is bound), sets the static attribute pointers and {@link #modelEboSize}. */
    protected abstract void createStaticGeometry(InstanceResource resource);

    /** Total floats per instance, including any custom-data tail. Sampled whenever the VBO is (re)created or grown. */
    protected abstract int instanceFloats();

    /** Defines the divisor-1 instance attribute pointers (the instance VBO is bound; called only for a fresh VBO). */
    protected abstract void defineInstanceAttributes(int stride);

    /** Instance capacity to allocate on first init (the buffer grows on demand afterwards). */
    protected abstract int initialInstanceCapacity();

    /**
     * RGBA32F texels per point in the {@value #POINT_SAMPLER} buffer texture, or 0 for backends
     * without vertex pulling. Instances then reference points by index and the vertex shader
     * texelFetches them (note: GL guarantees only 65536 texels — ~16k+ points per batch — the
     * practical driver limits are far higher).
     */
    protected int pointTexelsPerPoint() {
        return 0;
    }

    /**
     * RGBA32F texels per instance in the {@value #DATA_SAMPLER} buffer texture (the packed
     * additional-data record), or 0 for backends without it. Fixed per config; the shadergraph
     * {@code photon_data_*()} accessors read it by {@code gl_InstanceID}.
     */
    protected int dataTexelsPerInstance() {
        return 0;
    }

    /**
     * RGBA32F texels per instance in the {@value #CUSTOM_SAMPLER} buffer texture (the user custom-data
     * record), or 0 for backends without it / when no shadergraph on the pass reads custom data. The
     * shadergraph {@code photon_custom_data(i)} accessor reads it by {@code gl_InstanceID} with a
     * constant stride (see {@code AdditionalGPUDataSetting.MAX_CUSTOM_DATA}).
     */
    protected int customTexelsPerInstance() {
        return 0;
    }

    public void init() {
        if (initialized) return;
        ensureCreated(initialInstanceCapacity());
        initialized = true;
    }

    /**
     * Resize only the instance buffer capacity; do not recreate VAO/static buffers.
     */
    public void resize(int size) {
        RenderSystem.assertOnRenderThread();
        ensureCreated(size);
    }

    private void ensureCreated(int instanceCapacity) {
        RenderSystem.assertOnRenderThread();

        if (resource == null) {
            resource = new InstanceResource();
            cleanable = AutoCloseCleaner.registerRenderThread(this, resource);
        }

        if (resource.vao == -1) {
            resource.vao = glGenVertexArrays();
        }

        glBindVertexArray(resource.vao);

        if (!resource.staticCreated) {
            createStaticGeometry(resource);
            resource.staticCreated = true;
        }

        // create instance data + grow capacity if needed
        createOrResizeInstanceData(instanceCapacity);

        unbindVertexArray();
    }

    /** Vanilla skips binding the vertex array it believes to be bound still. */
    private static void unbindVertexArray() {
        glBindVertexArray(0);
        BufferUploader.invalidate();
    }

    private void createOrResizeInstanceData(int requestedMaxSize) {
        if (resource == null) return;

        var newVBO = false;
        if (resource.instanceVbo == -1) {
            resource.instanceVbo = glGenBuffers();
            newVBO = true;
        }

        instanceDataSize = instanceFloats();

        glBindBuffer(GL_ARRAY_BUFFER, resource.instanceVbo);

        boolean needGrow = requestedMaxSize > maxInstancesSize;
        if (needGrow || newVBO) {
            // grow with 1.5x headroom: trails add points every tick during their growth phase,
            // 1:1 growth would reallocate the buffer once per tick
            maxInstancesSize = Math.max(requestedMaxSize, maxInstancesSize + (maxInstancesSize >> 1));
            glBufferData(GL_ARRAY_BUFFER, ((long) maxInstancesSize) * instanceDataSize * Float.BYTES, GL_STREAM_DRAW);
        }

        if (newVBO) {
            defineInstanceAttributes(instanceDataSize * Float.BYTES);
        }

        glBindBuffer(GL_ARRAY_BUFFER, 0);
    }

    /** Defines one divisor-1 float attribute and returns the offset advanced past it. */
    protected static int floatInstanceAttrib(int attribIndex, int size, int stride, int offset) {
        glVertexAttribPointer(attribIndex, size, GL_FLOAT, false, stride, offset);
        glEnableVertexAttribArray(attribIndex);
        // ⚠️ not GL33.glVertexAttribDivisor: Minecraft's 3.2 core context has no 3.3 entry points
        // loaded, and the call aborted the JVM on Windows/NVIDIA — see GlInstancing
        GlInstancing.vertexAttribDivisor(attribIndex, 1);
        return offset + size * Float.BYTES;
    }

    /** Defines one divisor-1 uint attribute (int-bits packed into the float stream) and returns the advanced offset. */
    protected static int intInstanceAttrib(int attribIndex, int stride, int offset) {
        return intInstanceAttrib(attribIndex, 1, stride, offset);
    }

    /** Defines one divisor-1 integer attribute of {@code size} components (int-bits in the float stream). */
    protected static int intInstanceAttrib(int attribIndex, int size, int stride, int offset) {
        glVertexAttribIPointer(attribIndex, size, GL_UNSIGNED_INT, stride, offset);
        glEnableVertexAttribArray(attribIndex);
        GlInstancing.vertexAttribDivisor(attribIndex, 1);
        return offset + size * Float.BYTES;
    }

    /**
     * Re-create the base mesh alone, keeping the VAO, the instance VBO and every buffer texture — for
     * when the geometry changed but the layouts did not. {@link #dispose()} drops the instance VBO and
     * all three TBOs with it, which is affordable on a reload and not once a frame.
     *
     * <p>⚠️ The instance attribute pointers survive because {@code glVertexAttribPointer} captures the
     * buffer bound when it ran, so re-specifying 0..3 cannot disturb 4..8.</p>
     */
    public void rebuildStaticGeometry() {
        if (resource == null || !initialized) return;
        RenderSystem.assertOnRenderThread();
        glBindVertexArray(resource.vao);
        resource.closeStatic();
        createStaticGeometry(resource);
        resource.staticCreated = true;
        unbindVertexArray();
    }

    /**
     * Full cleanup: delete VAO/VBO/EBO etc.
     * Call this when render mode/layout changes, not for instance capacity growth.
     */
    public void dispose() {
        if (cleanable != null) {
            cleanable.clean();
            cleanable = null;
        }

        resource = null;

        modelEboSize = 0;
        maxInstancesSize = 0;
        maxPointsSize = 0;
        maxDataFloats = 0;
        dataTexels = 1;
        maxCustomSize = 0;
        instanceCount = 0;
        pointedBase = 0;
        memoUniformShader = null;
        lastPointSamplerShader = null;
        lastPointSamplerLocation = -1;
        lastDataSamplerShader = null;
        lastDataSamplerLocation = -1;
        lastCustomSamplerShader = null;
        lastCustomSamplerLocation = -1;
        lastVatSamplerShader = null;
        lastVatSamplerLocation = -1;

        initialized = false;
    }

    private static FloatBuffer getInstanceDataBuffer(int requiredCapacity) {
        if (instanceDataBuffer == null || instanceDataBuffer.capacity() < requiredCapacity) {
            int newCapacity = instanceDataBuffer == null ?
                    Math.max(requiredCapacity, 10000) :
                    Math.max(requiredCapacity, instanceDataBuffer.capacity() * 2);

            instanceDataBuffer = BufferUtils.createFloatBuffer(newCapacity);
        }
        return instanceDataBuffer;
    }

    private static FloatBuffer getPointDataBuffer(int requiredCapacity) {
        if (pointDataBuffer == null || pointDataBuffer.capacity() < requiredCapacity) {
            int newCapacity = pointDataBuffer == null ?
                    Math.max(requiredCapacity, 10000) :
                    Math.max(requiredCapacity, pointDataBuffer.capacity() * 2);

            pointDataBuffer = BufferUtils.createFloatBuffer(newCapacity);
        }
        return pointDataBuffer;
    }

    private static FloatBuffer getRecordDataBuffer(int requiredCapacity) {
        if (recordDataBuffer == null || recordDataBuffer.capacity() < requiredCapacity) {
            int newCapacity = recordDataBuffer == null ?
                    Math.max(requiredCapacity, 10000) :
                    Math.max(requiredCapacity, recordDataBuffer.capacity() * 2);

            recordDataBuffer = BufferUtils.createFloatBuffer(newCapacity);
        }
        return recordDataBuffer;
    }

    private static FloatBuffer getCustomDataBuffer(int requiredCapacity) {
        if (customDataBuffer == null || customDataBuffer.capacity() < requiredCapacity) {
            int newCapacity = customDataBuffer == null ?
                    Math.max(requiredCapacity, 10000) :
                    Math.max(requiredCapacity, customDataBuffer.capacity() * 2);

            customDataBuffer = BufferUtils.createFloatBuffer(newCapacity);
        }
        return customDataBuffer;
    }

    /**
     * Prepare the custom-data buffer texture for a fresh upload: (lazy-)create/grow the TBO and
     * return the cleared shared custom staging buffer ({@link #customTexelsPerInstance()} x 4 floats
     * per instance). Call after {@link #beginUpload}. Null when unsupported or GL unavailable.
     */
    @Nullable
    FloatBuffer beginCustomUpload(int instanceCapacity) {
        if (!reserveCustom(instanceCapacity)) return null;
        var buffer = getCustomDataBuffer(instanceCapacity * customTexelsPerInstance() * 4);
        buffer.clear();
        return buffer;
    }

    private boolean reserveCustom(int instanceCapacity) {
        var texels = customTexelsPerInstance();
        if (resource == null || texels <= 0) return false;

        var newTbo = resource.customTbo == -1;
        if (newTbo) {
            resource.customTbo = glGenBuffers();
        }
        if (newTbo || instanceCapacity > maxCustomSize) {
            maxCustomSize = Math.max(instanceCapacity, maxCustomSize + (maxCustomSize >> 1));
            glBindBuffer(GL_TEXTURE_BUFFER, resource.customTbo);
            glBufferData(GL_TEXTURE_BUFFER, ((long) maxCustomSize) * texels * 4 * Float.BYTES, GL_STREAM_DRAW);
            glBindBuffer(GL_TEXTURE_BUFFER, 0);
        }
        if (resource.customTex == -1) {
            resource.customTex = glGenTextures();
            glBindTexture(GL_TEXTURE_BUFFER, resource.customTex);
            glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, resource.customTbo);
            glBindTexture(GL_TEXTURE_BUFFER, 0);
        }
        return true;
    }

    /** Flip and upload the filled custom-data staging buffer into the TBO. */
    void endCustomUpload(FloatBuffer buffer) {
        if (resource == null || resource.customTbo == -1) return;
        buffer.flip();
        glBindBuffer(GL_TEXTURE_BUFFER, resource.customTbo);
        glBufferSubData(GL_TEXTURE_BUFFER, 0, buffer);
        glBindBuffer(GL_TEXTURE_BUFFER, 0);
    }

    /**
     * Prepare the additional-data buffer texture for a fresh upload: (lazy-)create/grow the TBO and
     * return the cleared shared record staging buffer ({@link #dataTexelsPerInstance()} x 4 floats
     * per instance). Call after {@link #beginUpload}. Null when unsupported or GL unavailable.
     */
    @Nullable
    FloatBuffer beginDataUpload(int instanceCapacity) {
        if (!reserveData(instanceCapacity)) return null;
        var buffer = getRecordDataBuffer(instanceCapacity * dataTexels * 4);
        buffer.clear();
        return buffer;
    }

    private boolean reserveData(int instanceCapacity) {
        var texels = dataTexelsPerInstance();
        if (resource == null || texels <= 0) return false;

        var newTbo = resource.dataTbo == -1;
        if (newTbo) {
            resource.dataTbo = glGenBuffers();
        }
        long floats = (long) instanceCapacity * texels * 4;
        if (newTbo || floats > maxDataFloats) {
            maxDataFloats = Math.max(floats, maxDataFloats + (maxDataFloats >> 1));
            glBindBuffer(GL_TEXTURE_BUFFER, resource.dataTbo);
            glBufferData(GL_TEXTURE_BUFFER, maxDataFloats * Float.BYTES, GL_STREAM_DRAW);
            glBindBuffer(GL_TEXTURE_BUFFER, 0);
        }
        dataTexels = texels;
        if (resource.dataTex == -1) {
            resource.dataTex = glGenTextures();
            glBindTexture(GL_TEXTURE_BUFFER, resource.dataTex);
            glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, resource.dataTbo);
            glBindTexture(GL_TEXTURE_BUFFER, 0);
        }
        return true;
    }

    /** Flip and upload the filled additional-data staging buffer into the TBO. */
    void endDataUpload(FloatBuffer buffer) {
        if (resource == null || resource.dataTbo == -1) return;
        buffer.flip();
        glBindBuffer(GL_TEXTURE_BUFFER, resource.dataTbo);
        glBufferSubData(GL_TEXTURE_BUFFER, 0, buffer);
        glBindBuffer(GL_TEXTURE_BUFFER, 0);
    }

    /**
     * Prepare the point buffer texture for a fresh upload: (lazy-)create/grow the TBO and return
     * the cleared shared point staging buffer ({@link #pointTexelsPerPoint()} x 4 floats per
     * point). Call after {@link #beginUpload} (the GL_TEXTURE_BUFFER binding point is independent
     * of the VAO/ARRAY_BUFFER state beginUpload sets up). Null when unsupported or GL unavailable.
     */
    @Nullable
    FloatBuffer beginPointUpload(int pointCapacity) {
        if (!reservePoints(pointCapacity)) return null;
        var buffer = getPointDataBuffer(pointCapacity * pointTexelsPerPoint() * 4);
        buffer.clear();
        return buffer;
    }

    private boolean reservePoints(int pointCapacity) {
        var texels = pointTexelsPerPoint();
        if (resource == null || texels <= 0) return false;

        var newTbo = resource.pointTbo == -1;
        if (newTbo) {
            resource.pointTbo = glGenBuffers();
        }
        if (newTbo || pointCapacity > maxPointsSize) {
            // grow with 1.5x headroom (see createOrResizeInstanceData)
            maxPointsSize = Math.max(pointCapacity, maxPointsSize + (maxPointsSize >> 1));
            glBindBuffer(GL_TEXTURE_BUFFER, resource.pointTbo);
            glBufferData(GL_TEXTURE_BUFFER, ((long) maxPointsSize) * texels * 4 * Float.BYTES, GL_STREAM_DRAW);
            glBindBuffer(GL_TEXTURE_BUFFER, 0);
        }
        if (resource.pointTex == -1) {
            resource.pointTex = glGenTextures();
            glBindTexture(GL_TEXTURE_BUFFER, resource.pointTex);
            // the texture tracks the buffer store, re-specification (growth) included
            glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, resource.pointTbo);
            glBindTexture(GL_TEXTURE_BUFFER, 0);
        }
        return true;
    }

    /** Flip and upload the filled point staging buffer into the TBO. */
    void endPointUpload(FloatBuffer buffer) {
        if (resource == null || resource.pointTbo == -1) return;
        buffer.flip();
        glBindBuffer(GL_TEXTURE_BUFFER, resource.pointTbo);
        glBufferSubData(GL_TEXTURE_BUFFER, 0, buffer);
        glBindBuffer(GL_TEXTURE_BUFFER, 0);
    }

    /**
     * Prepare the buffers for a fresh instance-data upload: (lazy-)create GL resources, grow the
     * instance VBO if needed, bind the VAO/VBO and return the cleared shared staging buffer the
     * caller fills ({@code instanceDataSize} floats per instance). Returns null when GL resources
     * are unavailable. Safe to share the staging buffer across backends: passes upload and draw
     * strictly sequentially on the render thread.
     */
    @Nullable
    FloatBuffer beginUpload(int instanceCapacity) {
        init();
        if (resource == null) return null;

        if (instanceCapacity > maxInstancesSize) {
            resize(instanceCapacity);
        }

        var required = instanceCapacity * instanceDataSize;
        var buffer = getInstanceDataBuffer(required);
        buffer.clear();

        glBindVertexArray(resource.vao);
        glBindBuffer(GL_ARRAY_BUFFER, resource.instanceVbo);
        return buffer;
    }

    /**
     * Flip and upload the filled staging buffer; remembers the instance count for the draw call.
     */
    void endUpload(FloatBuffer buffer, int instanceCount) {
        this.instanceCount = instanceCount;
        buffer.flip();
        glBufferSubData(GL_ARRAY_BUFFER, 0, buffer);
        if (pointedBase != 0 && resource != null) {
            redefineInstanceAttributes(instanceDataSize * Float.BYTES, 0);
            pointedBase = 0;
        }
    }

    /** Uploads nothing: a compute kernel fills the buffers. */
    void reserve(int instances, int points) {
        init();
        if (resource == null) return;
        if (instances > maxInstancesSize) resize(instances);
        reserveData(instances);
        reserveCustom(instances);
        reservePoints(points);
    }

    public void drawWithShader(ShaderInstance shader) {
        drawRange(shader, 0, instanceCount);
    }

    void drawIndirect(ShaderInstance shader, int arguments, long offset) {
        if (resource == null || modelEboSize == 0) return;
        prepareDraw(shader, 0);
        glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, arguments);
        GL40.glDrawElementsIndirect(GL_TRIANGLES, GL_UNSIGNED_INT, offset);
        glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, 0);
        drawCalls++;
    }

    void drawIndirect(ShaderInstance shader, int arguments, int count) {
        if (resource == null || modelEboSize == 0) return;
        prepareDraw(shader, 0);
        glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, arguments);
        if (GL.getCapabilities().glMultiDrawElementsIndirect != 0) {
            GL43.glMultiDrawElementsIndirect(GL_TRIANGLES, GL_UNSIGNED_INT, 0, count, 0);
        } else {
            for (int i = 0; i < count; i++) GL40.glDrawElementsIndirect(GL_TRIANGLES, GL_UNSIGNED_INT, i * 20L);
        }
        glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, 0);
        drawCalls++;
    }

    public int instanceCount() {
        return instanceCount;
    }

    /**
     * Draw instances {@code [first, first + count)} of the last upload. Without base-instance draws
     * (GL 4.2) the instance attribute pointers are re-pointed at {@code first} and the shader adds
     * {@code PhotonInstanceBase} to {@code gl_InstanceID} for the record buffers.
     */
    public void drawRange(ShaderInstance shader, int first, int count) {
        if (count <= 0) return;
        if (!prepareDraw(shader, first)) return;
        glDrawElementsInstanced(GL_TRIANGLES, modelEboSize, GL_UNSIGNED_INT, 0, count);
        drawCalls++;
    }

    /** False when this backend cannot start at {@code first}. */
    private boolean prepareDraw(ShaderInstance shader, int first) {
        if (resource != null) glBindVertexArray(resource.vao);
        if (first != pointedBase && resource != null) {
            if (!supportsRangeDraw()) return false;
            glBindBuffer(GL_ARRAY_BUFFER, resource.instanceVbo);
            redefineInstanceAttributes(instanceDataSize * Float.BYTES, first * instanceDataSize * Float.BYTES);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            pointedBase = first;
        }
        shader.setDefaultUniforms(
                VertexFormat.Mode.QUADS,
                RenderSystem.getModelViewMatrix(),
                RenderSystem.getProjectionMatrix(),
                Minecraft.getInstance().getWindow()
        );
        shader.apply();

        if (resource != null) {
            resolveSamplerUnits();
            // One active-unit save/restore around all three: the unit alternates away from and back
            // to 0 on each bind, so a per-sampler save/restore misses GlStateManager's redundancy
            // cache every time and issues two real glActiveTexture calls per sampler.
            int previousUnit = GlStateManager._getActiveTexture();
            bindBufferSampler(shader, POINT_SAMPLER, pointSamplerUnit, resource.pointTex, POINT_MEMO);
            bindBufferSampler(shader, DATA_SAMPLER, dataSamplerUnit, resource.dataTex, DATA_MEMO);
            bindBufferSampler(shader, CUSTOM_SAMPLER, customSamplerUnit, resource.customTex, CUSTOM_MEMO);
            bindExtraBuffers(shader);
            GlStateManager._activeTexture(previousUnit);
        }
        memoUniforms(shader);
        if (dataTexelsLocation >= 0) glUniform1i(dataTexelsLocation, Math.max(1, dataTexels));
        if (instanceBaseLocation >= 0) glUniform1i(instanceBaseLocation, first);
        return true;
    }

    /** Diagnostic: instanced draw calls issued since start-up. */
    private static long drawCalls;

    public static long drawCalls() {
        return drawCalls;
    }

    /** Whether {@link #redefineInstanceAttributes} is implemented, i.e. {@link #drawRange} can start past 0. */
    protected boolean supportsRangeDraw() {
        return false;
    }

    /** Re-point the divisor-1 attributes at {@code baseOffset} bytes into the instance VBO (bound). */
    protected void redefineInstanceAttributes(int stride, int baseOffset) {
    }

    @Nullable
    private ShaderInstance memoUniformShader;
    private int dataTexelsLocation = -1;
    private int instanceBaseLocation = -1;

    private void memoUniforms(ShaderInstance shader) {
        if (shader == memoUniformShader) return;
        memoUniformShader = shader;
        dataTexelsLocation = glGetUniformLocation(shader.getId(), DATA_TEXELS_UNIFORM);
        instanceBaseLocation = glGetUniformLocation(shader.getId(), "PhotonInstanceBase");
    }

    /** The record stride uniform of the tile variants; trail and beam strides are constants in GLSL. */
    public static final String DATA_TEXELS_UNIFORM = "PhotonDataTexels";

    /** Bind whatever else this backend samples, inside the one active-unit save/restore. */
    protected void bindExtraBuffers(ShaderInstance shader) {
    }

    private static final int POINT_MEMO = 0;
    private static final int DATA_MEMO = 1;
    private static final int CUSTOM_MEMO = 2;
    protected static final int VAT_MEMO = 3;
    protected static final int MESH_ATTR_MEMO = 4;
    @Nullable
    private ShaderInstance lastPointSamplerShader;
    private int lastPointSamplerLocation = -1;
    @Nullable
    private ShaderInstance lastDataSamplerShader;
    private int lastDataSamplerLocation = -1;
    @Nullable
    private ShaderInstance lastCustomSamplerShader;
    private int lastCustomSamplerLocation = -1;
    @Nullable
    private ShaderInstance lastVatSamplerShader;
    private int lastVatSamplerLocation = -1;
    @Nullable
    private ShaderInstance lastMeshAttrSamplerShader;
    private int lastMeshAttrSamplerLocation = -1;

    /**
     * Binds a buffer texture to {@code samplerName} via raw GL (after apply(), the program is bound).
     * Raw lookup works uniformly for core-shader JSONs and KilaGraph-compiled programs — no sampler
     * metadata needed. A missing uniform (location < 0) just skips — shaders that don't pull are
     * unaffected.
     *
     * <p>Leaves the active texture unit changed; the caller restores it once for the whole group.
     * The binding itself is deliberately left in place after the draw: {@code GL_TEXTURE_BUFFER} is
     * a separate binding point from the {@code GL_TEXTURE_2D} that everything else uses, so a stale
     * buffer-texture binding cannot affect any other program, and clearing it would double this
     * method's GL traffic on every instanced draw.
     */
    protected void bindBufferSampler(ShaderInstance shader, String samplerName, int unit, int tex, int memo) {
        int location;
        if (memo == POINT_MEMO) {
            if (shader != lastPointSamplerShader) {
                lastPointSamplerShader = shader;
                lastPointSamplerLocation = glGetUniformLocation(shader.getId(), samplerName);
            }
            location = lastPointSamplerLocation;
        } else if (memo == DATA_MEMO) {
            if (shader != lastDataSamplerShader) {
                lastDataSamplerShader = shader;
                lastDataSamplerLocation = glGetUniformLocation(shader.getId(), samplerName);
            }
            location = lastDataSamplerLocation;
        } else if (memo == CUSTOM_MEMO) {
            if (shader != lastCustomSamplerShader) {
                lastCustomSamplerShader = shader;
                lastCustomSamplerLocation = glGetUniformLocation(shader.getId(), samplerName);
            }
            location = lastCustomSamplerLocation;
        } else if (memo == VAT_MEMO) {
            if (shader != lastVatSamplerShader) {
                lastVatSamplerShader = shader;
                lastVatSamplerLocation = glGetUniformLocation(shader.getId(), samplerName);
            }
            location = lastVatSamplerLocation;
        } else {
            if (shader != lastMeshAttrSamplerShader) {
                lastMeshAttrSamplerShader = shader;
                lastMeshAttrSamplerLocation = glGetUniformLocation(shader.getId(), samplerName);
            }
            location = lastMeshAttrSamplerLocation;
        }
        if (location < 0) return;
        glUniform1i(location, unit);
        GlStateManager._activeTexture(GL_TEXTURE0 + unit);
        glBindTexture(GL_TEXTURE_BUFFER, tex == -1 ? dummyBufferTexture() : tex);
    }
}
