package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.photon.client.gameobject.emitter.data.model.IDynamicMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.VertexAnimation;
import net.minecraft.client.renderer.ShaderInstance;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.mojang.blaze3d.systems.RenderSystem;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.BufferUtils;

import java.util.function.Supplier;

import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL31.*;

/**
 * GL-resource backend of {@link TileParticleRenderer}: billboard-quad or baked-model base
 * geometry plus the tile per-instance layout. Buffers and the draw call live in
 * {@link InstancedRenderBackend}.
 *
 * <p>In Model mode the mesh's three streams become three static buffers, so a deforming mesh
 * re-uploads only the geometry one and a provider can supply it outright.</p>
 */
class ParticleInstanceRenderer extends InstancedRenderBackend {

    private final ParticleConfig config;
    /** Effective renderer runtime (slot-or-config per field); drives render-mode-dependent geometry +
     *  layout. Custom GPU data still comes from the config. */
    private final ParticleRendererSetting.Runtime renderer;
    /** One sub-mesh of a multi-mesh source, or null for the renderer's own model. */
    @Nullable
    private final Supplier<IModelSource> sourceOverride;
    /** ⚠️ The topology, not the mesh: a dynamic mesh is a new instance per pose and comparing that
     *  would rebuild every frame. */
    @Nullable
    private PhotonMesh builtTopology;
    /** Geometry revision currently in the geometry buffer; a change means re-upload, not rebuild. */
    private long builtRevision;
    /** The provider's buffer this VAO points at, or 0 when the geometry buffer is ours. */
    private int builtGlBuffer;
    private long builtGlOffset;
    private boolean builtGlPackedNormals;
    /** Whether the current static geometry/layout was baked for Model mode (vs billboard family); a
     *  runtime renderMode override crossing this boundary forces a rebuild. */
    private boolean builtModelMode;
    /** The emitter's Tangent renderer setting, refreshed per frame by the pass. */
    private boolean wantsTangent;
    /** Whether the current static geometry carries a tangent; a change against {@link #wantsTangent}
     *  forces a rebuild (the tangent stream exists or it does not). */
    private boolean builtWithTangent;
    private boolean wantsMeshAttr;
    private boolean builtWithMeshAttr;
    /** How many times the static geometry was built; read by the render-pipeline uitest. */
    private int staticBuilds;
    private int uvAnimMask;
    /** Shade / useBlockUV as the attribute stream was baked with them; both are animatable, and
     *  before this was tracked animating either did nothing. */
    private boolean builtShade;
    private boolean builtUseBlockUV;
    @Nullable
    private ShaderInstance memoShader;
    private int hasMeshAttrLocation = -1;
    private int uvAnimMaskLocation = -1;
    private int vatSizeLocation = -1;
    private int vatParamsLocation = -1;

    public ParticleInstanceRenderer(ParticleConfig config, ParticleRendererSetting.Runtime renderer) {
        this(config, renderer, null);
    }

    public ParticleInstanceRenderer(ParticleConfig config, ParticleRendererSetting.Runtime renderer,
                                    @Nullable Supplier<IModelSource> sourceOverride) {
        this.config = config;
        this.renderer = renderer;
        this.sourceOverride = sourceOverride;
    }

    IModelSource modelSource() {
        return sourceOverride != null ? sourceOverride.get() : renderer.getModelSource();
    }

    boolean wasBuiltForModel() {
        return builtModelMode;
    }

    /** The live-geometry provider behind the current model source, or null for an ordinary model. */
    @Nullable
    private IDynamicMesh dynamic() {
        return modelSource().asDynamic();
    }

    /** The baked pose table the shader samples, or null when the model is posed on this side. */
    @Nullable
    VertexAnimation vertexAnimation() {
        return renderer.getRenderMode() == ParticleRendererSetting.Mode.Model
                ? modelSource().vertexAnimation() : null;
    }

    /**
     * The mesh attributes, the uv mask, and the table plus the two uniforms the PHOTON_VAT variant reads.
     * Raw GL like the sampler binds, which is what makes it work for core-shader JSONs and KilaGraph
     * programs alike; a declared sampler always gets a texture (see {@link #dummyBufferTexture()}).
     */
    @Override
    protected void bindExtraBuffers(ShaderInstance shader) {
        if (shader != memoShader) {
            memoShader = shader;
            hasMeshAttrLocation = glGetUniformLocation(shader.getId(), "PhotonHasMeshAttr");
            uvAnimMaskLocation = glGetUniformLocation(shader.getId(), "PhotonUvAnimMask");
            vatSizeLocation = glGetUniformLocation(shader.getId(), "PhotonVatSize");
            vatParamsLocation = glGetUniformLocation(shader.getId(), "PhotonVatParams");
        }
        var resource = resource();
        int meshAttrTex = resource == null ? -1 : resource.meshAttrTex;
        if (hasMeshAttrLocation >= 0) glUniform1i(hasMeshAttrLocation, meshAttrTex != -1 ? 1 : 0);
        bindBufferSampler(shader, MESH_ATTR_SAMPLER, meshAttrSamplerUnit(), meshAttrTex, MESH_ATTR_MEMO);
        if (uvAnimMaskLocation >= 0) glUniform1i(uvAnimMaskLocation, uvAnimMask);

        var animation = vertexAnimation();
        bindBufferSampler(shader, VAT_SAMPLER, vatSamplerUnit(), animation == null ? -1 : animation.texture(), VAT_MEMO);
        if (animation == null) return;
        if (vatSizeLocation >= 0) glUniform2i(vatSizeLocation, animation.vertexCount(), animation.frames());
        if (vatParamsLocation >= 0) {
            var phase = animation.phase();
            glUniform4f(vatParamsLocation, phase[0], phase[1], phase[2], phase[3]);
        }
    }

    @Override
    protected boolean supportsRangeDraw() {
        return true;
    }

    @Override
    protected void redefineInstanceAttributes(int stride, int baseOffset) {
        defineInstanceAttributes(stride, baseOffset);
    }

    boolean staticGeometryStale() {
        if (renderer.getRenderMode() != ParticleRendererSetting.Mode.Model) {
            return false;
        }
        // mesh attributes only ever get added: the mask and wireframe sub-passes draw the same buffers
        // with materials that don't read them, and dropping them there would rebuild twice a frame
        if (builtTopology != modelSource().getMesh().topology()
                || builtWithTangent != wantsTangent
                || (wantsMeshAttr && !builtWithMeshAttr)
                || builtShade != renderer.isShade()
                || builtUseBlockUV != renderer.isUseBlockUV()) {
            return true;
        }
        var dynamic = dynamic();
        int buffer = dynamic == null ? 0 : dynamic.glBuffer();
        if (buffer != builtGlBuffer) {
            return true;
        }
        return buffer != 0 && (dynamic.glByteOffset() != builtGlOffset
                || dynamic.glPackedNormals() != builtGlPackedNormals);
    }

    boolean geometryStale() {
        return builtModelMode && builtGlBuffer == 0
                && modelSource().getMesh().geometryRevision() != builtRevision;
    }

    void updateGeometry() {
        if (!isInitialized() || builtGlBuffer != 0) return;
        var mesh = modelSource().getMesh();
        if (mesh.topology() != builtTopology) return; // a rebuild is due instead; don't write a mismatch
        RenderSystem.assertOnRenderThread();
        var resource = resource();
        if (resource == null) return;
        if (resource.modelVbo != -1) {
            glBindBuffer(GL_ARRAY_BUFFER, resource.modelVbo);
            glBufferSubData(GL_ARRAY_BUFFER, 0, mesh.geometry());
        }
        if (wantsTangent && resource.tangentVbo != -1) {
            glBindBuffer(GL_ARRAY_BUFFER, resource.tangentVbo);
            glBufferSubData(GL_ARRAY_BUFFER, 0, mesh.tangents());
        }
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        builtRevision = mesh.geometryRevision();
    }

    void setWantsTangent(boolean wantsTangent) {
        this.wantsTangent = wantsTangent;
    }

    void setWantsMeshAttributes(boolean wantsMeshAttr) {
        this.wantsMeshAttr = wantsMeshAttr;
    }

    void setUvAnimMask(int uvAnimMask) {
        this.uvAnimMask = uvAnimMask;
    }

    @Override
    protected int initialInstanceCapacity() {
        return config.getMaxParticles();
    }

    @Override
    protected void createStaticGeometry(InstanceResource resource) {
        staticBuilds++;
        this.builtModelMode = renderer.getRenderMode() == ParticleRendererSetting.Mode.Model;
        this.builtWithTangent = wantsTangent;
        this.builtWithMeshAttr = wantsMeshAttr;
        this.builtShade = renderer.isShade();
        this.builtUseBlockUV = renderer.isUseBlockUV();
        if (builtModelMode) {
            createModelGeometry(resource);
        } else {
            createBillboardGeometry(resource);
        }
    }

    /**
     * MIRRORED FROM particle.glsl's PARTICLE_MODEL_INSTANCE block: loc 0 = position and loc 2 = normal
     * from the geometry buffer, loc 1 = {@code (u, v, shade)} from the attribute buffer, loc 3 = the
     * tangent. Shade rides in the attribute vec3's z because 4..8 are per-instance and 9+ are the
     * channels a hand-written shader declares.
     *
     * <p>⚠️ The model pivot is applied per instance, not baked, so these buffers hold nothing but the
     * mesh — which is what lets a provider replace the geometry one.</p>
     */
    private void createModelGeometry(InstanceResource resource) {
        var source = modelSource();
        var mesh = source.getMesh();
        var remapUV = source.hasAtlasUV() && !builtUseBlockUV && mesh.spriteBounds().length > 0;
        int vertexCount = mesh.vertexCount();

        // ---- geometry: position 3 + normal 3 ----------------------------------------------------
        // ours, or the provider's own buffer bound straight in: a buffer object is untyped in GL, so
        // the SSBO a compute pass wrote is a perfectly good vertex buffer
        var dynamic = dynamic();
        builtGlBuffer = dynamic == null ? 0 : dynamic.glBuffer();
        if (builtGlBuffer != 0) {
            builtGlOffset = dynamic.glByteOffset();
            builtGlPackedNormals = dynamic.glPackedNormals();
            glBindBuffer(GL_ARRAY_BUFFER, builtGlBuffer);
            // packed = 16B a vertex, the layout a compute skinning pass already writes
            int stride = builtGlPackedNormals ? 3 * Float.BYTES + 4 : PhotonMesh.FLOATS_PER_GEOMETRY * Float.BYTES;
            glVertexAttribPointer(0, 3, GL_FLOAT, false, stride, builtGlOffset);
            glEnableVertexAttribArray(0);
            if (builtGlPackedNormals) {
                glVertexAttribPointer(2, 4, GL_BYTE, true, stride, builtGlOffset + 3 * Float.BYTES);
            } else {
                glVertexAttribPointer(2, 3, GL_FLOAT, false, stride, builtGlOffset + 3 * Float.BYTES);
            }
            glEnableVertexAttribArray(2);
        } else {
            builtGlOffset = 0L;
            builtGlPackedNormals = false;
            resource.modelVbo = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, resource.modelVbo);
            glBufferData(GL_ARRAY_BUFFER, mesh.geometry(), GL_DYNAMIC_DRAW);
            int geometryStride = PhotonMesh.FLOATS_PER_GEOMETRY * Float.BYTES;
            glVertexAttribPointer(0, 3, GL_FLOAT, false, geometryStride, 0);
            glEnableVertexAttribArray(0);
            glVertexAttribPointer(2, 3, GL_FLOAT, false, geometryStride, 3 * Float.BYTES);
            glEnableVertexAttribArray(2);
        }

        // ---- attributes: u, v, shade ------------------------------------------------------------
        var attributes = mesh.attributes();
        var bounds = mesh.spriteBounds();
        var attributeBuffer = BufferUtils.createFloatBuffer(vertexCount * PhotonMesh.FLOATS_PER_ATTRIBUTE);
        for (int vertex = 0; vertex < vertexCount; vertex++) {
            int off = PhotonMesh.attributeOffset(vertex);
            float u = attributes[off];
            float v = attributes[off + 1];
            if (remapUV) {
                int s = PhotonMesh.spriteOffset(vertex);
                float u0 = bounds[s], v0 = bounds[s + 1];
                float uw = bounds[s + 2] - u0, vh = bounds[s + 3] - v0;
                if (uw != 0f) u = (u - u0) / uw;
                if (vh != 0f) v = (v - v0) / vh;
            }
            attributeBuffer.put(u).put(v).put(builtShade ? attributes[off + 2] : 1f);
        }
        attributeBuffer.flip();
        resource.attributeVbo = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, resource.attributeVbo);
        glBufferData(GL_ARRAY_BUFFER, attributeBuffer, GL_STATIC_DRAW);
        glVertexAttribPointer(1, 3, GL_FLOAT, false, PhotonMesh.FLOATS_PER_ATTRIBUTE * Float.BYTES, 0);
        glEnableVertexAttribArray(1);

        // ⚠️ when off, location 3 must be left DISABLED rather than pointing at a deleted buffer:
        // the enable bit is VAO state and survives a rebuild
        glDisableVertexAttribArray(3);
        if (wantsTangent) {
            resource.tangentVbo = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, resource.tangentVbo);
            glBufferData(GL_ARRAY_BUFFER, mesh.tangents(), GL_STATIC_DRAW);
            glVertexAttribPointer(3, 4, GL_FLOAT, false, PhotonMesh.FLOATS_PER_TANGENT * Float.BYTES, 0);
            glEnableVertexAttribArray(3);
        }

        if (wantsMeshAttr && mesh.hasExtraAttributes() && vertexCount > 0) {
            var packed = mesh.packExtraAttributes();
            resource.meshAttrTbo = glGenBuffers();
            glBindBuffer(GL_TEXTURE_BUFFER, resource.meshAttrTbo);
            glBufferData(GL_TEXTURE_BUFFER, packed, GL_STATIC_DRAW);
            glBindBuffer(GL_TEXTURE_BUFFER, 0);

            resource.meshAttrTex = glGenTextures();
            int prevTex = glGetInteger(GL_TEXTURE_BINDING_BUFFER);
            glBindTexture(GL_TEXTURE_BUFFER, resource.meshAttrTex);
            glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, resource.meshAttrTbo);
            glBindTexture(GL_TEXTURE_BUFFER, prevTex);
        }

        // ---- indices ----------------------------------------------------------------------------
        var indices = mesh.indices();
        resource.modelEbo = glGenBuffers();
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, resource.modelEbo);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, indices, GL_STATIC_DRAW);
        modelEboSize = indices.length;
        builtTopology = mesh.topology();
        builtRevision = mesh.geometryRevision();
    }

    private void createBillboardGeometry(InstanceResource resource) {
        float[] quadVertices = {
                // x, y, z
                1f, -1f, 0f,
                1f, 1f, 0f,
                -1f, 1f, 0f,
                -1f, -1f, 0f,
        };
        int[] quadIndices = {
                0, 1, 2, 2, 3, 0
        };

        // bind vertex data
        resource.modelVbo = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, resource.modelVbo);
        glBufferData(GL_ARRAY_BUFFER, quadVertices, GL_STATIC_DRAW);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 3 * Float.BYTES, 0);
        glEnableVertexAttribArray(0);

        // create ebo
        resource.modelEbo = glGenBuffers();
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, resource.modelEbo);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, quadIndices, GL_STATIC_DRAW);
        modelEboSize = 6;
        builtTopology = null;
        builtRevision = 0L;
        builtGlBuffer = 0;
    }

    @Override
    protected int instanceFloats() {
        var custom = config.additionalGPUDataSetting.attribFloats();
        return custom + (renderer.getRenderMode() == ParticleRendererSetting.Mode.Model
                ? 3 + 3 + 4 + 4 + 1        // pos scale rotation color light
                : 3 + 2 + 3 + 4 + 4 + 4 + 1); // pos size scale rotation color uv light
    }

    @Override
    protected int dataTexelsPerInstance() {
        return config.additionalGPUDataSetting.dataTexels();
    }

    @Override
    protected int customTexelsPerInstance() {
        return config.additionalGPUDataSetting.hasCustomRecord()
                ? config.additionalGPUDataSetting.customDataTexels() : 0;
    }

    @Override
    protected void defineInstanceAttributes(int stride) {
        defineInstanceAttributes(stride, 0);
    }

    private void defineInstanceAttributes(int stride, int baseOffset) {
        int attribIndex;
        int offset = baseOffset;

        if (renderer.getRenderMode() == ParticleRendererSetting.Mode.Model) {
            attribIndex = 4;
            offset = floatInstanceAttrib(attribIndex++, 3, stride, offset); // pos vec3
            offset = floatInstanceAttrib(attribIndex++, 3, stride, offset); // scale vec3
            offset = floatInstanceAttrib(attribIndex++, 4, stride, offset); // rotation vec4
            offset = floatInstanceAttrib(attribIndex++, 4, stride, offset); // color vec4
            offset = intInstanceAttrib(attribIndex++, stride, offset);      // light int
        } else {
            attribIndex = 1;
            offset = floatInstanceAttrib(attribIndex++, 3, stride, offset); // pos vec3
            offset = floatInstanceAttrib(attribIndex++, 2, stride, offset); // size vec2
            offset = floatInstanceAttrib(attribIndex++, 3, stride, offset); // scale vec3
            offset = floatInstanceAttrib(attribIndex++, 4, stride, offset); // rotation vec4
            offset = floatInstanceAttrib(attribIndex++, 4, stride, offset); // color vec4
            offset = floatInstanceAttrib(attribIndex++, 4, stride, offset); // uv vec4
            offset = intInstanceAttrib(attribIndex++, stride, offset);      // light int
        }

        config.additionalGPUDataSetting.layoutAttribs(offset, stride);
    }
}
