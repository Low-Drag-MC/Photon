package com.lowdragmc.photon.client.render;

import com.lowdragmc.kilagraph.rendertype.compiler.CompiledShaderGraph;
import com.lowdragmc.kilagraph.rendertype.compiler.MaterialUniformLayout;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderGraphCompiler;
import com.lowdragmc.kilagraph.rendertype.runtime.DynamicShaderSourceRegistry;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.LitParticles;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.shadergraph.PhotonShaderCompiler;
import com.lowdragmc.photon.core.mixins.accessor.GlDeviceAccessor;
import com.lowdragmc.photon.core.mixins.accessor.GpuDeviceAccessor;
import com.lowdragmc.photon.core.mixins.accessor.ShaderKeyAccessor;
import com.lowdragmc.photon.client.render.pass.PassForms;
import com.mojang.blaze3d.opengl.GlShaderModule;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.platform.PolygonMode;
import com.mojang.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Photon's render pipelines (26.1 model: pipeline state lives in code, shader assets are bare
 * .vsh/.fsh with std140 includes). MaterialSetting state (blend/cull/depth) is no longer imperative
 * GL state but a pipeline property, so pipelines are derived per state combination from the shared
 * snippet and cached — the device compiles unregistered pipelines lazily on first setPipeline
 * (KilaGraph's RenderTypeFactory relies on the same behavior).
 */
public final class PhotonPipelines {

    /** The GL blend equation (glBlendEquation enum). 26.1 pipelines can't express it — Photon's
     *  own drain applies non-ADD equations as a raw-GL escape around the draw (M3 decision D4-C,
     *  same accepted debt as the bloom composite). It is still the pipeline's: recorded with the
     *  pipeline built from a key ({@link #blendEquation}), so every draw reads it off what it draws with. */
    public static final int BLEND_EQUATION_ADD = 32774; // GL14.GL_FUNC_ADD

    /** The pipelines blending by another equation than {@link #BLEND_EQUATION_ADD}, and which. */
    private static final Map<RenderPipeline, Integer> EQUATIONS = new ConcurrentHashMap<>();

    /** The blend equation {@code pipeline} draws with: what its key asked for, ADD for one Photon did not build. */
    public static int blendEquation(RenderPipeline pipeline) {
        return EQUATIONS.getOrDefault(pipeline, BLEND_EQUATION_ADD);
    }

    /** Record that {@code pipeline} blends by {@code equation}; returns it. */
    public static RenderPipeline withBlendEquation(RenderPipeline pipeline, int equation) {
        if (equation == BLEND_EQUATION_ADD) {
            EQUATIONS.remove(pipeline);
        } else {
            EQUATIONS.put(pipeline, equation);
        }
        return pipeline;
    }

    /**
     * What a pipeline derived from {@code base} ({@code PassForms}) draws the way {@code base} does: its lights, its
     * wireframe overlay's scene capture. The equation and a stacked distortion's mark are the form's to decide.
     */
    public static void inheritTraits(RenderPipeline base, RenderPipeline derived) {
        if (isLit(base)) markLit(derived);
        if (isWireframe(base)) WIREFRAME_PIPELINES.add(derived);
    }

    /** Enables the mesh tangent attribute — MIRRORED IN {@code photon:particle.glsl}, where it repacks
     *  the model path's vertex layout (brightness moves into {@code aNormal.w}, location 3 becomes the
     *  tangent). See {@link InstancedVariant#MODEL_TANGENT}. */
    public static final String TANGENT_DEFINE = "PHOTON_TANGENT";

    /**
     * Compiles the depth fade into a material's fragment stage — {@code photon:soft_particle.glsl} is a
     * no-op function without it. MIRRORED IN that file.
     * <p>
     * A define rather than a branch on a uniform, because the branch is not the cost: the SAMPLER is. A
     * pipeline that declares {@code SamplerSceneDepth} must have it bound at every draw, and what binds it
     * is the drain noticing a job asked for it — which is also what makes the drain take a full-screen
     * depth copy that frame. Declaring it unconditionally would put that copy on every frame with any
     * particle in it, so the whole "a frame nothing wants one in pays nothing" property of 1.21's
     * pull-based capture lives or dies on this being a separate variant.
     */
    public static final String SOFT_PARTICLE_DEFINE = "PHOTON_SOFT";

    /** Poses the model from the baked pose table rather than the mesh buffer's own positions.
     *  See {@link InstancedVariant#MODEL_VAT}; MIRRORED IN {@code photon:particle.glsl}. */
    public static final String VAT_DEFINE = "PHOTON_VAT";

    /**
     * Compiles the dynamic lights into a material's fragment stage — {@code photon:lit_particle.glsl} declares
     * nothing and lights nothing without it. MIRRORED IN that file. A variant for the reason soft particles are
     * one: the light buffers it declares must be bound at every draw, so an unlit material must not carry them.
     */
    public static final String LIT_DEFINE = "PHOTON_LIT";

    /**
     * The CPU tile path with per-particle records ({@code CpuParticleRecords}): same vertices as the plain CPU
     * path, plus the record buffers read by {@code gl_VertexID}. MIRRORED IN {@code photon:particle.glsl}.
     */
    public static final String CPU_DATA_DEFINE = "PHOTON_CPU_DATA";
    /** The block telling a {@link #CPU_DATA_DEFINE} draw how its vertices map to records. */
    public static final String CPU_DATA_BLOCK = "PhotonCpuData";

    /** Declare what a {@link #CPU_DATA_DEFINE} vertex stage reads: the records it uses, and the block. */
    public static RenderPipeline.Builder declareCpuData(RenderPipeline.Builder builder, boolean data, boolean custom) {
        builder.withShaderDefine(CPU_DATA_DEFINE).withUniform(CPU_DATA_BLOCK, UniformType.UNIFORM_BUFFER);
        if (data) builder.withUniform("PhotonData", UniformType.TEXEL_BUFFER, TextureFormat.RGBA8);
        if (custom) builder.withUniform("PhotonCustomData", UniformType.TEXEL_BUFFER, TextureFormat.RGBA8);
        return builder;
    }

    /** The light list, cluster lists and visibility maps a lit pipeline declares — see {@code dynamic_light.glsl};
     *  bound by {@code DynamicLightRenderer.bindLights}. */
    public static final String LIGHT_DATA = "PhotonLightData";
    public static final String CLUSTER_GRID = "PhotonClusterGrid";
    public static final String CLUSTER_INDICES = "PhotonClusterIndices";
    public static final String VISIBILITY_ATLAS = "PhotonVisibilityAtlas";
    public static final String LIGHTS_BLOCK = "PhotonLights";

    /** Pipelines that read the dynamic lights — the drain binds them for exactly these. */
    private static final Set<RenderPipeline> LIT_PIPELINES = ConcurrentHashMap.newKeySet();

    public static boolean isLit(RenderPipeline pipeline) {
        return LIT_PIPELINES.contains(pipeline);
    }

    /** Declare what {@code photon:lit_particle.glsl} reads under {@link #LIT_DEFINE}. The caller registers the
     *  built pipeline with {@link #markLit}. */
    public static RenderPipeline.Builder declareLights(RenderPipeline.Builder builder) {
        return builder.withShaderDefine(LIT_DEFINE)
                .withUniform(LIGHT_DATA, UniformType.TEXEL_BUFFER, TextureFormat.RGBA8)
                .withUniform(CLUSTER_GRID, UniformType.TEXEL_BUFFER, TextureFormat.RGBA8)
                .withUniform(CLUSTER_INDICES, UniformType.TEXEL_BUFFER, TextureFormat.RGBA8)
                .withSampler(VISIBILITY_ATLAS)
                .withUniform(LIGHTS_BLOCK, UniformType.UNIFORM_BUFFER);
    }

    public static RenderPipeline markLit(RenderPipeline pipeline) {
        LIT_PIPELINES.add(pipeline);
        return pipeline;
    }

    /**
     * Forget a pipeline nothing draws again: its traits and stacked mark, the forms passes derived from it, and the
     * program and shader objects the device compiled for it, which 26.1 otherwise holds until the next resource
     * reload. It must not be drawn afterwards.
     * Render thread.
     */
    public static void release(RenderPipeline pipeline) {
        RenderSystem.assertOnRenderThread();
        LIT_PIPELINES.remove(pipeline);
        WIREFRAME_PIPELINES.remove(pipeline);
        EQUATIONS.remove(pipeline);
        StackedDistortion.unmark(pipeline);
        PassForms.release(pipeline);
        var device = RenderSystem.tryGetDevice();
        if (device == null) return;
        if (!(((GpuDeviceAccessor) device).photon$backend() instanceof GlDeviceAccessor gl)) return;
        var compiled = gl.photon$pipelineCache().remove(pipeline);
        if (compiled == null) return;
        if (compiled.isValid()) compiled.program().close();
        var defines = pipeline.getShaderDefines();
        var others = gl.photon$pipelineCache().keySet();
        gl.photon$shaderCache().entrySet().removeIf(entry -> {
            var key = (ShaderKeyAccessor) entry.getKey();
            var type = key.photon$type();
            var id = key.photon$id();
            if (!key.photon$defines().equals(defines) || !id.equals(shader(pipeline, type))) return false;
            // shader objects are shared by every pipeline with the same source and defines
            for (var other : others) {
                if (other.getShaderDefines().equals(defines) && id.equals(shader(other, type))) return false;
            }
            if (entry.getValue() != GlShaderModule.INVALID_SHADER) entry.getValue().close();
            return true;
        });
    }

    private static Identifier shader(RenderPipeline pipeline, ShaderType type) {
        return type == ShaderType.VERTEX ? pipeline.getVertexShader() : pipeline.getFragmentShader();
    }

    /** Whether {@code key} asks for the lights and the stage that would read them is the material's own — the
     *  wireframe overlay's {@code core/inverse} fragment reads none. */
    private static boolean usesLitParticles(ParticlePipelineKey key) {
        return key.litParticles() && !key.wireframe();
    }

    /** Whether {@code key} asks for the fade, and the stage that would read it is the material's own —
     *  the wireframe overlay replaces the fragment stage with {@code core/inverse}, which has no fade and
     *  would leave {@code SamplerSceneDepth} declared but never bound. */
    private static boolean usesSoftParticles(ParticlePipelineKey key) {
        return key.softParticles() && !key.wireframe();
    }

    /**
     * Declare everything an instanced variant's vertex stage reads besides the material's own uniforms: the
     * per-point buffer, the baked pose table, the {@code PhotonInstanceInfo} block and the additional-data texel
     * buffers. ONE place, because 26.1 holds a pipeline to "declared means bound": the drain binds by the same rules
     * ({@code PhotonWorldRenderState.bindVariantInputs}), standing in an empty buffer for a record nothing uploaded.
     * <p>
     * Some reads sit behind a runtime branch rather than a define, which makes the sampler active in EVERY program
     * of the variant, read or not — and an active sampler nobody declared is never bound:
     * <ul>
     *   <li>a model variant remaps UV0 by the texture sheet out of {@code PhotonData} ({@code PhotonUvAnimMask}),
     *       and a VAT one takes its phase's random and t from there too — so they always declare it;</li>
     *   <li>a VAT variant may drive the phase by the first custom-data stream instead (flag +4) — so it always
     *       declares {@code PhotonCustomData}.</li>
     * </ul>
     *
     * @param data     the program reads the additional GPU data through the accessors
     * @param custom   the program reads custom data through {@code photon_custom_data}
     * @param meshAttr the program reads the mesh's own attributes through {@code photon_mesh_*}
     */
    private static void applyVariantInputs(RenderPipeline.Builder builder, InstancedVariant variant,
                                           boolean data, boolean custom, boolean meshAttr) {
        if (variant.usesPoints) {
            builder.withUniform("PhotonPoints", UniformType.TEXEL_BUFFER, TextureFormat.RGBA8);
        }
        if (variant.usesVat()) {
            builder.withUniform("PhotonVat", UniformType.TEXEL_BUFFER, TextureFormat.RGBA8)
                    .withUniform("PhotonVatInfo", UniformType.UNIFORM_BUFFER);
        }
        if (variant.usesInstanceInfo()) {
            builder.withUniform(PhotonInstanceUniforms.BLOCK, UniformType.UNIFORM_BUFFER);
        }
        if (data || variant.alwaysReadsData()) {
            builder.withUniform("PhotonData", UniformType.TEXEL_BUFFER, TextureFormat.RGBA8);
        }
        if ((custom && variant.usesCustomData) || variant.alwaysReadsCustomData()) {
            builder.withUniform("PhotonCustomData", UniformType.TEXEL_BUFFER, TextureFormat.RGBA8);
        }
        if (meshAttr && variant.kind == PhotonGpuChannels.Kind.TILE_MODEL) {
            builder.withUniform(MESH_ATTR, UniformType.TEXEL_BUFFER, TextureFormat.RGBA8);
        }
    }

    /** The mesh's own extra attributes of a model variant, 3 RGBA32F texels a vertex — {@code particle.glsl}. */
    public static final String MESH_ATTR = "PhotonMeshAttr";

    /** Declare what the fade reads: the scene depth capture and the block carrying the inverse projection
     *  it reconstructs eye depth through. Both are bound by the drain / the preview renderer. */
    private static void applySoftParticles(RenderPipeline.Builder builder, ParticlePipelineKey key) {
        if (usesSoftParticles(key)) {
            builder.withShaderDefine(SOFT_PARTICLE_DEFINE)
                    .withSampler(PhotonShaderCompiler.SCENE_DEPTH)
                    .withUniform("PhotonEngine", UniformType.UNIFORM_BUFFER);
        }
    }

    /** The state that selects a pipeline variant: MaterialSetting blend/cull/depth + the emitter's
     *  primitive mode (quads for tiles/beams, TRIANGLE_STRIP for trails, TRIANGLES for ara-trails)
     *  + the editor wireframe overlay flag. Blend null = no blending; it does NOT decide when the draw
     *  happens — that is {@code RendererSetting.Layer} / {@link PhotonStage}, per emitter. */
    public record ParticlePipelineKey(@Nullable BlendFunction blend, int blendEquation,
                                      boolean cull, boolean depthTest,
                                      boolean depthMask, VertexFormat.Mode mode, boolean wireframe,
                                      boolean softParticles, boolean litParticles) {
        public static final ParticlePipelineKey DEFAULT = new ParticlePipelineKey(
                BlendFunction.TRANSLUCENT, BLEND_EQUATION_ADD, true, true, false, VertexFormat.Mode.QUADS,
                false, false, false);

        public ParticlePipelineKey(@Nullable BlendFunction blend, int blendEquation,
                                   boolean cull, boolean depthTest,
                                   boolean depthMask, VertexFormat.Mode mode, boolean wireframe) {
            this(blend, blendEquation, cull, depthTest, depthMask, mode, wireframe, false, false);
        }

        /** The editor wireframe overlay: unculled, undepth-tested lines over the same geometry. */
        public static ParticlePipelineKey wireframe(VertexFormat.Mode mode) {
            return new ParticlePipelineKey(BlendFunction.TRANSLUCENT, BLEND_EQUATION_ADD,
                    false, false, false, mode, true, false, false);
        }

        /** This key with the soft-particle fade compiled in — a MATERIAL property, unlike the rest of the
         *  key, which is the emitter's {@code MaterialSetting}. See {@link #SOFT_PARTICLE_DEFINE}. */
        public ParticlePipelineKey withSoftParticles(boolean soft) {
            return soft == softParticles ? this : new ParticlePipelineKey(
                    blend, blendEquation, cull, depthTest, depthMask, mode, wireframe, soft, litParticles);
        }

        /** This key with the dynamic lights compiled in — a MATERIAL property like the fade. See
         *  {@link #LIT_DEFINE}. */
        public ParticlePipelineKey withLitParticles(boolean lit) {
            return lit == litParticles ? this : new ParticlePipelineKey(
                    blend, blendEquation, cull, depthTest, depthMask, mode, wireframe, softParticles, lit);
        }
    }

    /**
     * The CPU-baked particle vertex format: {@code DefaultVertexFormat.BLOCK} <b>plus a Normal</b>.
     * <p>
     * 1.21's stock {@code BLOCK} carried a Normal and Photon's geometry relied on it — the CPU bakers
     * write one ({@code TileParticleRenderer}) and {@code photon:particle.glsl} declares {@code in vec3
     * Normal} on the non-instanced branch. 26.1's {@code BLOCK} dropped that element, so continuing to
     * name the same constant silently discarded every normal (written into a slot the format no longer
     * has, read from an attribute nothing binds). It also made the stride disagree with KilaGraph, whose
     * "Block" preset still includes Normal: baking 28-byte vertices for a pipeline that strides 32 made
     * shader-graph materials read every vertex misaligned.
     * <p>
     * Element order/types mirror {@code VertexFormatPresets.BLOCK} on the KilaGraph side — keep in lockstep.
     */
    public static final VertexFormat PARTICLE_FORMAT = VertexFormat.builder()
            .add("Position", VertexFormatElement.POSITION)
            .add("Color", VertexFormatElement.COLOR)
            .add("UV0", VertexFormatElement.UV0)
            .add("UV2", VertexFormatElement.UV2)
            .add("Normal", VertexFormatElement.NORMAL)
            .padding(1) // MC requires the vertex size to be a multiple of 4 (31 -> 32)
            .build();

    /** The particle base: {@link #PARTICLE_FORMAT} geometry with the vanilla matrices/fog stack and the
     *  texture + lightmap samplers. */
    public static final RenderPipeline.Snippet HDR_PARTICLE_SNIPPET = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
            .withVertexShader(Photon.id("core/particle"))
            .withFragmentShader(Photon.id("core/hdr_particle"))
            .withSampler("Sampler0")
            .withSampler("Sampler2")
            .withUniform("PhotonMaterial", UniformType.UNIFORM_BUFFER)
            .withVertexFormat(PARTICLE_FORMAT, VertexFormat.Mode.QUADS)
            .buildSnippet();

    private static final Map<HdrPipelineKey, RenderPipeline> HDR_PARTICLE_VARIANTS = new ConcurrentHashMap<>();
    private static final AtomicInteger VARIANT_ID = new AtomicInteger();

    /** Wireframe pipelines sample the scene capture (the 1.21 inverse shader) — the drain must
     *  capture before drawing them and bind {@code SamplerScene}. */
    private static final Set<RenderPipeline> WIREFRAME_PIPELINES = ConcurrentHashMap.newKeySet();

    public static boolean isWireframe(RenderPipeline pipeline) {
        return WIREFRAME_PIPELINES.contains(pipeline);
    }

    /**
     * Build, applying the editor wireframe overlay when the key asks for it: polygon mode plus the 1.21
     * {@code inverse} fragment stage over the captured scene color, tracked so the drain knows to capture
     * and bind it. The overlay is ALWAYS Photon's own program — see {@code Emitter.bakeGroup} /
     * {@code bakeInstancedGroup}, which build it from a dedicated wireframe key rather than from a
     * material's — so only these two builders ever see {@code wireframe == true}.
     */
    private static RenderPipeline build(RenderPipeline.Builder builder, ParticlePipelineKey key) {
        var wireframe = key.wireframe();
        if (wireframe) {
            builder.withPolygonMode(PolygonMode.WIREFRAME)
                    .withFragmentShader(Photon.id("core/inverse"))
                    // PhotonEngine, not Globals: inverse.fsh divides gl_FragCoord by U_ViewPort.zw (the
                    // size of the target it is drawing into), which is what the scene capture is sized to
                    .withUniform("PhotonEngine", UniformType.UNIFORM_BUFFER)
                    .withSampler("SamplerSceneColor");
        }
        var pipeline = withBlendEquation(builder.build(), key.blendEquation());
        if (wireframe) {
            WIREFRAME_PIPELINES.add(pipeline);
        }
        if (usesLitParticles(key)) {
            markLit(pipeline);
        }
        return pipeline;
    }

    /** Declare what the lights read, for a key that asks for them. Bound by the drain / the preview renderer. */
    private static void applyLitParticles(RenderPipeline.Builder builder, ParticlePipelineKey key) {
        if (usesLitParticles(key)) {
            declareLights(builder);
        }
    }

    private PhotonPipelines() {
    }

    /** Fragment-stage selection restores the 1.21 three-program structure (hdr / pixel / sprite
     *  variants are separate fsh files sharing the PhotonMaterial block). */
    public record HdrPipelineKey(Identifier fragmentShader, ParticlePipelineKey key) {
    }

    public static RenderPipeline hdrParticle(ParticlePipelineKey key) {
        return hdrParticle(Photon.id("core/hdr_particle"), key);
    }

    public static RenderPipeline hdrParticle(Identifier fragmentShader, ParticlePipelineKey key) {
        return HDR_PARTICLE_VARIANTS.computeIfAbsent(new HdrPipelineKey(fragmentShader, key), hk -> {
            var k = hk.key();
            var builder = RenderPipeline.builder(HDR_PARTICLE_SNIPPET)
                    // unique location per variant: it's the pipeline's identity in debug output/caches
                    .withLocation(Photon.id("pipeline/hdr_particle_" + VARIANT_ID.getAndIncrement()))
                    .withFragmentShader(hk.fragmentShader())
                    .withColorTargetState(k.blend() == null ? ColorTargetState.DEFAULT : new ColorTargetState(k.blend()))
                    .withDepthStencilState(new DepthStencilState(
                            k.depthTest() ? CompareOp.LESS_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS,
                            k.depthMask()))
                    .withCull(k.cull())
                    .withVertexFormat(PARTICLE_FORMAT, k.mode());
            applySoftParticles(builder, k);
            applyLitParticles(builder, k);
            return build(builder, k);
        });
    }

    /** The instanced geometry families: same fragment stage and PhotonMaterial UBO as
     *  {@link #hdrParticle}, but per-instance data arrives as a divisor-stepped vertex stream
     *  ({@link PhotonInstancedDrawState}) and the shader define selects the getParticleData
     *  expansion; TRAIL/ARA additionally pull per-point data from the PhotonPoints texel buffer
     *  (RGBA8-declared — 26.1 texel buffers have no float format; {@code GlConstMixin} remaps it). */
    public enum InstancedVariant {
        // DEDICATED formats (unique element names -> value-unequal -> exclusive VAOs) so the
        // divisor mixin never touches shared VAOs; real pointers are applied by the mixin
        TILE(List.of("PARTICLE_INSTANCE"), instancedFormat("PhotonTileCorner"), false, true, true,
                PhotonGpuChannels.Kind.TILE, PhotonInstancedDrawState.TILE),
        MODEL(List.of("PARTICLE_MODEL_INSTANCE"), instancedFormat("PhotonModelVertex"), false, true, true,
                PhotonGpuChannels.Kind.TILE_MODEL, PhotonInstancedDrawState.MODEL),
        /**
         * {@link #MODEL} with the mesh tangent uploaded as vertex data — the emitter's {@code Tangent}
         * renderer setting. A SEPARATE variant rather than a flag on the draw, because the tangent changes
         * the base-mesh attribute layout ({@code aNormal} widens to vec4 and location 3 becomes the
         * tangent, see {@code particle.glsl}), and in 26.1 an attribute layout IS a vertex format, which is
         * what picks the VAO and the pipeline. Every material and sub-pass on the group therefore compiles
         * against the same layout by construction — a per-material define could not guarantee that.
         */
        MODEL_TANGENT(List.of("PARTICLE_MODEL_INSTANCE", TANGENT_DEFINE),
                instancedFormat("PhotonModelVertexTangent"), false, true, true,
                PhotonGpuChannels.Kind.TILE_MODEL, PhotonInstancedDrawState.MODEL_TANGENT),
        /**
         * {@link #MODEL} posed from a baked pose table ({@code PhotonVat}) instead of the mesh buffer's own
         * positions, so every particle can sit at its own frame of the animation. Separate variants for the
         * same reason the tangent has them: the define changes what the vertex stage reads, and in 26.1 that
         * is a pipeline, not a bind-time choice — so the material pass, the mask sub-pass and the wireframe
         * overlay all derive from one decision and cannot disagree.
         * <p>
         * The BASE mesh layout is unchanged from {@link #MODEL}/{@link #MODEL_TANGENT} (the table supplies
         * position and normal; uv/brightness/tangent still come from the buffer), so the same
         * {@code PhotonInstancedDrawState} layouts serve. The format name still differs, because the VAO
         * must not be shared with a non-VAT draw of the same mesh.
         */
        MODEL_VAT(List.of("PARTICLE_MODEL_INSTANCE", VAT_DEFINE),
                instancedFormat("PhotonModelVertexVat"), false, true, true,
                PhotonGpuChannels.Kind.TILE_MODEL, PhotonInstancedDrawState.MODEL),
        MODEL_VAT_TANGENT(List.of("PARTICLE_MODEL_INSTANCE", VAT_DEFINE, TANGENT_DEFINE),
                instancedFormat("PhotonModelVertexVatTangent"), false, true, true,
                PhotonGpuChannels.Kind.TILE_MODEL, PhotonInstancedDrawState.MODEL_TANGENT),
        TRAIL(List.of("TRAIL_INSTANCE"), instancedFormat("PhotonTrailCorner"), true, true, false,
                PhotonGpuChannels.Kind.TRAIL, PhotonInstancedDrawState.TRAIL),
        ARA(List.of("ARA_TRAIL_INSTANCE"), instancedFormat("PhotonAraCorner"), true, true, false,
                PhotonGpuChannels.Kind.ARA_TRAIL, PhotonInstancedDrawState.ARA),
        ARA_TUBE(List.of("ARA_TRAIL_TUBE_INSTANCE"), instancedFormat("PhotonAraTubeCorner"), true, true, false,
                PhotonGpuChannels.Kind.ARA_TRAIL, PhotonInstancedDrawState.ARA_TUBE),
        BEAM(List.of("BEAM_INSTANCE"), instancedFormat("PhotonBeamCorner"), false, true, true,
                PhotonGpuChannels.Kind.BEAM, PhotonInstancedDrawState.BEAM);

        /** Every {@code #define} this variant's shaders compile with: the geometry-family selector that
         *  makes {@code getParticleData()} expand to the instanced read, plus any layout modifier. */
        public final List<String> defines;
        final VertexFormat format;
        public final boolean usesPoints;
        /** Whether {@code particle.glsl} declares {@code PhotonCustomData} for this define. Every instanced kind
         *  does: a trail/ara/beam instance carries its owner's record too (one per segment/beam, written by
         *  the fills in the same order as the instances). */
        public final boolean usesCustomData;
        /**
         * Whether this variant's instance record STARTS with the instance's own position, which is what
         * lets {@code Emitter.bakeInstancedGroup} honour {@code SortMode.DISTANCE} by permuting whole
         * records far-to-near. False for trail/ara: their records lead with a PhotonPoints index (the
         * position lives in that buffer), and their instances are consecutive segments of one ribbon,
         * where the emit order is the meaningful one anyway. Always false when {@link #usesPoints} is
         * true — a permutation must not reorder records that index a shared point block.
         */
        public final boolean positionAtRecordHead;
        /** The additional-GPU-data kind this variant's instances are, which fixes the record packing and
         *  the base location of the attribute tail. */
        public final PhotonGpuChannels.Kind kind;
        public final PhotonInstancedDrawState.Layout layout;

        /** Whether the vertex stage poses from the baked table, which is what makes every pipeline built
         *  for this variant declare {@code PhotonVat} + {@code PhotonVatInfo}. Derived from the defines so
         *  a new VAT variant cannot forget to say so. */
        public boolean usesVat() {
            return defines.contains(VAT_DEFINE);
        }

        /** Whether the vertex stage reads the {@code PhotonInstanceInfo} block — the tile and model variants, whose
         *  record stride, texture-sheet channels and first record are per draw. */
        public boolean usesInstanceInfo() {
            return kind == PhotonGpuChannels.Kind.TILE || kind == PhotonGpuChannels.Kind.TILE_MODEL;
        }

        /** Whether every program of this variant reads {@code PhotonData}, whatever its material asks for — see
         *  {@code applyVariantInputs}. */
        public boolean alwaysReadsData() {
            return kind == PhotonGpuChannels.Kind.TILE_MODEL;
        }

        /** Whether every program of this variant reads {@code PhotonCustomData} — see {@code applyVariantInputs}. */
        public boolean alwaysReadsCustomData() {
            return usesVat();
        }

        InstancedVariant(List<String> defines, VertexFormat format, boolean usesPoints,
                         boolean usesCustomData, boolean positionAtRecordHead, PhotonGpuChannels.Kind kind,
                         PhotonInstancedDrawState.Layout layout) {
            this.defines = defines;
            this.format = format;
            this.usesPoints = usesPoints;
            this.usesCustomData = usesCustomData;
            this.positionAtRecordHead = positionAtRecordHead;
            this.kind = kind;
            this.layout = layout;
        }
    }

    private static VertexFormat instancedFormat(String name) {
        return VertexFormat.builder().add(name, VertexFormatElement.POSITION).build();
    }

    private record InstancedKey(InstancedVariant variant, Identifier fragmentShader, ParticlePipelineKey key) {
    }

    private static final Map<InstancedKey, RenderPipeline> INSTANCED_VARIANTS = new ConcurrentHashMap<>();

    public static RenderPipeline instancedHdrParticle(InstancedVariant variant, ParticlePipelineKey key) {
        return instancedHdrParticle(variant, Photon.id("core/hdr_particle"), key);
    }

    public static RenderPipeline instancedHdrParticle(InstancedVariant variant,
                                                      @Nullable Identifier fragmentShader,
                                                      ParticlePipelineKey key) {
        var fragment = fragmentShader != null ? fragmentShader : Photon.id("core/hdr_particle");
        return INSTANCED_VARIANTS.computeIfAbsent(new InstancedKey(variant, fragment, key), ik -> {
            var k = ik.key();
            var builder = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
                    .withLocation(Photon.id("pipeline/hdr_particle_instanced_" + VARIANT_ID.getAndIncrement()))
                    .withVertexShader(Photon.id("core/particle"))
                    .withFragmentShader(ik.fragmentShader())
                    .withSampler("Sampler0")
                    .withSampler("Sampler2")
                    .withUniform("PhotonMaterial", UniformType.UNIFORM_BUFFER)
                    .withVertexFormat(ik.variant().format, VertexFormat.Mode.QUADS)
                    .withColorTargetState(k.blend() == null ? ColorTargetState.DEFAULT : new ColorTargetState(k.blend()))
                    .withDepthStencilState(new DepthStencilState(
                            k.depthTest() ? CompareOp.LESS_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS,
                            k.depthMask()))
                    .withCull(k.cull());
            ik.variant().defines.forEach(builder::withShaderDefine);
            applyVariantInputs(builder, ik.variant(), false, false, false);
            applySoftParticles(builder, k);
            applyLitParticles(builder, k);
            return build(builder, k);
        });
    }

    private record MaskKey(@Nullable InstancedVariant variant, VertexFormat.Mode mode) {
    }

    private static final Map<MaskKey, RenderPipeline> MASK_VARIANTS = new ConcurrentHashMap<>();

    /**
     * The CustomMask sub-pass pipeline: the flat-id shader over the SAME geometry the material pass
     * drew, so it needs the same format/variant combination. {@code variant} null = CPU-baked
     * {@link #PARTICLE_FORMAT} geometry in the emitter's own primitive mode.
     * <p>
     * State is fixed rather than taken from the material: the mask draws opaque (an id is not a colour
     * to blend), unculled (a billboard's winding is arbitrary), and depth-tests <b>and writes</b> against
     * the mask target's own depth — that write is what makes the buffer a custom depth an effect can read.
     */
    public static RenderPipeline mask(@Nullable InstancedVariant variant, VertexFormat.Mode mode) {
        return MASK_VARIANTS.computeIfAbsent(new MaskKey(variant, mode), mk -> {
            var builder = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
                    .withLocation(Photon.id("pipeline/mask_" + VARIANT_ID.getAndIncrement()))
                    .withVertexShader(Photon.id("core/mask"))
                    .withFragmentShader(Photon.id("core/mask"))
                    .withSampler("Sampler0")
                    .withUniform("PhotonMask", UniformType.UNIFORM_BUFFER)
                    .withVertexFormat(mk.variant() == null ? PARTICLE_FORMAT : mk.variant().format,
                            mk.variant() == null ? mk.mode() : VertexFormat.Mode.QUADS)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withDepthStencilState(new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true))
                    .withCull(false);
            if (mk.variant() != null) {
                mk.variant().defines.forEach(builder::withShaderDefine);
                applyVariantInputs(builder, mk.variant(), false, false, false);
            }
            return builder.build();
        });
    }

    private record InstancedCustomKey(InstancedVariant variant, CustomShaderKey key) {
    }

    private static final Map<InstancedCustomKey, RenderPipeline> INSTANCED_CUSTOM_VARIANTS = new ConcurrentHashMap<>();

    /** The user's own vertex+fragment stages compiled with the engine instance define + dedicated
     *  vertex format (the 1.21 combination — a custom vsh calls {@code getParticleData()} which
     *  expands to the instanced read under the define; {@code tornado_body.vsh} even branches on
     *  {@code PARTICLE_MODEL_INSTANCE}). Falls back to the shared vsh when the JSON declared none. */
    public static RenderPipeline instancedCustomShader(InstancedVariant variant, CustomShaderKey key) {
        return INSTANCED_CUSTOM_VARIANTS.computeIfAbsent(new InstancedCustomKey(variant, key), ik -> {
            var k = ik.key();
            var pk = k.pipelineKey();
            var builder = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
                    .withLocation(Photon.id("pipeline/custom_instanced_" + VARIANT_ID.getAndIncrement()))
                    .withVertexShader(k.vertexShader())
                    .withFragmentShader(k.fragmentShader())
                    .withSampler("Sampler0")
                    .withSampler("Sampler2")
                    .withUniform("Globals", UniformType.UNIFORM_BUFFER)
                    .withUniform("PhotonEngine", UniformType.UNIFORM_BUFFER)
                    .withUniform("PhotonCustomMaterial", UniformType.UNIFORM_BUFFER)
                    // the instanced vertex stage still reads the PhotonMaterial block
                    .withUniform("PhotonMaterial", UniformType.UNIFORM_BUFFER)
                    .withVertexFormat(ik.variant().format, VertexFormat.Mode.QUADS)
                    .withColorTargetState(pk.blend() == null ? ColorTargetState.DEFAULT : new ColorTargetState(pk.blend()))
                    .withDepthStencilState(new DepthStencilState(
                            pk.depthTest() ? CompareOp.LESS_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS,
                            pk.depthMask()))
                    .withCull(pk.cull());
            ik.variant().defines.forEach(builder::withShaderDefine);
            applyVariantInputs(builder, ik.variant(), false, false, false);
            k.defines().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(e -> builder.withShaderDefine(e.getKey(), e.getValue()));
            k.samplerNames().forEach(builder::withSampler);
            k.sceneSamplers().forEach(builder::withSampler);
            return buildCustom(builder, pk);
        });
    }

    // ---- KilaGraph shader graphs ----------------------------------------------------------------
    //
    // 1.21 kept the same split we restore here: KilaGraph is the GLSL GENERATOR, Photon owns the draw.
    // There, KG produced a CompiledShaderGraph and Photon built an LDShaderInstance per #define variant
    // (KGShaderResourceProvider), then drew it through its own pass — so graph materials automatically got
    // MaterialSetting's blend/depth/cull, bloom and GPU instancing, exactly like every other material.
    // Using KG's own RenderType instead (the shortcut this replaces) moved the draw into KilaGraph and lost
    // all three. So: KG's generated source is registered under an Identifier
    // (DynamicShaderSourceRegistry.shaderId) and we compile OUR pipeline from it, declaring the blocks and
    // samplers the generated GLSL references (the material binds their values at draw).

    private record GraphKey(String contentHash, @Nullable InstancedVariant variant, ParticlePipelineKey key,
                            boolean cpuData) {
    }

    private static final Map<GraphKey, RenderPipeline> GRAPH_VARIANTS = new ConcurrentHashMap<>();

    /**
     * A Photon pipeline over a compiled shader graph. {@code variant} null = the CPU-baked
     * {@link #PARTICLE_FORMAT} geometry; otherwise the instanced format + its {@code #define}, which is what
     * lets {@code getParticleData()} in {@code photon:particle.glsl} expand to the instanced attribute read.
     * <p>
     * {@code usedChannelMask}/{@code usesCustomData} come from the same compile as {@code compiled} (they are
     * a function of its {@code contentHash}, so they need no place in the cache key) and decide whether the
     * additional-data texel buffers are declared.
     */
    public static RenderPipeline graphShader(CompiledShaderGraph compiled,
                                             @Nullable InstancedVariant variant, ParticlePipelineKey key,
                                             long usedChannelMask, boolean usesCustomData) {
        return graphShader(compiled, variant, key, usedChannelMask, usesCustomData, false);
    }

    /** {@code cpuData}: the CPU geometry ({@code variant} null) with the per-particle records bound — what lets a
     *  graph read particle data on a group that is not instanced. */
    public static RenderPipeline graphShader(CompiledShaderGraph compiled,
                                             @Nullable InstancedVariant variant, ParticlePipelineKey key,
                                             long usedChannelMask, boolean usesCustomData, boolean cpuData) {
        var cpu = cpuData && variant == null;
        return GRAPH_VARIANTS.computeIfAbsent(new GraphKey(compiled.contentHash(), variant, key, cpu), gk -> {
            var k = gk.key();
            var builder = RenderPipeline.builder()
                    .withLocation(Photon.id("pipeline/graph_" + VARIANT_ID.getAndIncrement()))
                    .withVertexShader(DynamicShaderSourceRegistry
                            .shaderId(compiled.contentHash()))
                    .withFragmentShader(DynamicShaderSourceRegistry
                            .shaderId(compiled.contentHash()))
                    // CPU geometry keeps the emitter's primitive mode (trails are strips, ara-trails
                    // triangles); the instanced variants always expand a quad-indexed base mesh
                    .withVertexFormat(variant == null ? PARTICLE_FORMAT : variant.format,
                            variant == null ? key.mode() : VertexFormat.Mode.QUADS)
                    .withColorTargetState(k.blend() == null ? ColorTargetState.DEFAULT : new ColorTargetState(k.blend()))
                    .withDepthStencilState(new DepthStencilState(
                            k.depthTest() ? CompareOp.LESS_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS,
                            k.depthMask()))
                    .withCull(k.cull());
            // exactly what the generated GLSL references — mirrors KilaGraph's own RenderTypeFactory
            for (var ubo : compiled.builtinUniforms()) {
                builder.withUniform(ubo, UniformType.UNIFORM_BUFFER);
            }
            if (!compiled.layout().isEmpty()) {
                builder.withUniform(MaterialUniformLayout.UBO_NAME,
                        UniformType.UNIFORM_BUFFER);
            }
            for (var block : compiled.uniformBlocks()) {
                builder.withUniform(block.uboName(), UniformType.UNIFORM_BUFFER);
            }
            for (var sampler : compiled.layout().samplers()) {
                builder.withSampler(sampler);
            }
            // Photon-named scene captures (PhotonShaderCompiler renames them off KilaGraph's own for
            // non-preview compiles) — bound by the drain from its pre-fx capture
            if (compiled.usesSceneColor()) {
                builder.withSampler(PhotonShaderCompiler.SCENE_COLOR);
            }
            if (compiled.usesSceneDepth()) {
                builder.withSampler(PhotonShaderCompiler.SCENE_DEPTH);
            }
            // a Dynamic Light node pulled the lights in — a function of the source, so the content hash keys it
            var lit = LitParticles.includedBy(compiled.fragmentSource());
            if (lit) {
                declareLights(builder);
            }
            if (variant != null) {
                variant.defines.forEach(builder::withShaderDefine);
                // Additional GPU data — declared ONLY when the generated GLSL reads it (or the variant always
                // does), because a declared uniform must be bound at draw. The emitter's want-decision uses the
                // same graph flags (unioned across the pass's materials), so "declared" always implies "bound".
                // The mesh attributes are a function of the source like the rest, so the content hash keys them.
                applyVariantInputs(builder, variant, usedChannelMask != 0L, usesCustomData,
                        compiled.vertexSource().contains("photon_mesh_"));
            } else if (cpu) {
                declareCpuData(builder, usedChannelMask != 0L, usesCustomData);
            }
            var pipeline = withBlendEquation(builder.build(), k.blendEquation());
            return lit ? markLit(pipeline) : pipeline;
        });
    }

    private static final Map<String, RenderPipeline> FULLSCREEN_GRAPHS = new ConcurrentHashMap<>();

    /**
     * A Photon pipeline over a compiled FULLSCREEN shader graph — one post-effect pass. Same GLSL source
     * KilaGraph registered for the graph, but our own state, taken from {@link PhotonFullscreenPass#builder()}
     * so there is one definition of what a fullscreen pipeline is. KilaGraph's own pipeline for the same
     * graph cannot be reused: its {@code depthState} is never null, and a post-effect target has no depth
     * attachment, so every draw would warn.
     */
    public static RenderPipeline fullscreenGraph(
            CompiledShaderGraph compiled) {
        return FULLSCREEN_GRAPHS.computeIfAbsent(compiled.contentHash(), hash -> {
            var shaderId = DynamicShaderSourceRegistry.shaderId(hash);
            var builder = PhotonFullscreenPass.builder()
                    .withLocation(Photon.id("pipeline/postfx_graph_" + VARIANT_ID.getAndIncrement()))
                    .withVertexShader(shaderId)
                    .withFragmentShader(shaderId)
                    .withColorTargetState(ColorTargetState.DEFAULT);
            // Exactly what the generated GLSL references — and here that must be taken literally, because
            // 26.1 validates every DECLARED uniform at draw and a fullscreen pass binds nothing of
            // Minecraft's. The one block that can still show up is DynamicTransforms (the unconnected
            // normal/viewDir port defaults import it for ModelViewMat); RenderGraphExecutor.dispatchGraph
            // binds a neutral one. FullscreenShaderGraph excludes every node that would pull in the others.
            for (var ubo : compiled.builtinUniforms()) {
                builder.withUniform(ubo, UniformType.UNIFORM_BUFFER);
            }
            if (!compiled.layout().isEmpty()) {
                builder.withUniform(MaterialUniformLayout.UBO_NAME,
                        UniformType.UNIFORM_BUFFER);
            }
            for (var block : compiled.uniformBlocks()) {
                builder.withUniform(block.uboName(), UniformType.UNIFORM_BUFFER);
            }
            for (var sampler : compiled.layout().samplers()) {
                builder.withSampler(sampler);
            }
            // a fullscreen graph keeps KilaGraph's own scene-sampler names (PhotonShaderCompiler's
            // rename is particle-side only), so KilaGraph's bindCustomUniforms binds them for us
            if (compiled.usesSceneColor()) {
                builder.withSampler(ShaderGraphCompiler.SCENE_COLOR_SAMPLER);
            }
            if (compiled.usesSceneDepth()) {
                builder.withSampler(ShaderGraphCompiler.SCENE_DEPTH_SAMPLER);
            }
            return builder.build();
        });
    }

    // ---- for materials that build their own pipelines -------------------------------------------

    /** The emitter's half of a pipeline: {@code key}'s blend, depth and cull. */
    public static RenderPipeline.Builder applyState(RenderPipeline.Builder builder, ParticlePipelineKey key) {
        return builder
                .withColorTargetState(key.blend() == null ? ColorTargetState.DEFAULT : new ColorTargetState(key.blend()))
                .withDepthStencilState(new DepthStencilState(
                        key.depthTest() ? CompareOp.LESS_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS, key.depthMask()))
                .withCull(key.cull());
    }

    /**
     * The geometry half: {@link #PARTICLE_FORMAT} in {@code cpuMode} when {@code variant} is null (with the records
     * bound when {@code cpuData} asks), else the variant's instanced stream and everything its vertex stage reads.
     * {@code data}/{@code custom} say whether the program reads the additional GPU data and the custom data — declared
     * only then, as {@link #graphShader} does, because a declared uniform must be bound at draw.
     */
    public static RenderPipeline.Builder applyGeometry(RenderPipeline.Builder builder, @Nullable InstancedVariant variant,
                                                       VertexFormat.Mode cpuMode, boolean data, boolean custom,
                                                       boolean cpuData) {
        if (variant == null) {
            builder.withVertexFormat(PARTICLE_FORMAT, cpuMode);
            if (cpuData) declareCpuData(builder, data, custom);
            return builder;
        }
        builder.withVertexFormat(variant.format, VertexFormat.Mode.QUADS);
        variant.defines.forEach(builder::withShaderDefine);
        applyVariantInputs(builder, variant, data, custom, false);
        return builder;
    }

    public static void register(RegisterRenderPipelinesEvent event) {
        // pre-register the default-material variant so startup precompiles the common case;
        // every other variant lazy-compiles on first draw
        event.registerPipeline(hdrParticle(ParticlePipelineKey.DEFAULT));
    }

    // ---- custom user shaders (26.1 contract: user vsh + fsh, 1.21 JSON is the metadata) ----

    /** The PURELY STRUCTURAL pipeline identity for a custom-shader material — everything that
     *  affects COMPILATION, nothing that is a runtime value:
     *  <ul>
     *    <li>{@code vertexShader}/{@code fragmentShader}: the 1.21 JSON's own {@code vertex}/{@code
     *        fragment} programs (custom vsh restored — was hardcoded to {@code core/particle});</li>
     *    <li>{@code defines}: compile-time VARIANTS only (the engine instance/mode selection — the
     *        1.21 {@code getShader(defines)} derivation);</li>
     *    <li>{@code samplerNames}: sampler DECLARATIONS (sorted names) — never the bound textures;
     *        texture bindings are dynamic per-material state applied at draw;</li>
     *    <li>{@code sceneSamplers}: {@code SamplerScene*} declaration names (drain binds the capture);</li>
     *    <li>{@code pipelineKey}: MaterialSetting blend/cull/depth/mode state.</li>
     *  </ul>
     *  So ONE pipeline is shared across every material instance and every uniform/texture value using
     *  the same shader+mode+state — editing a uniform or swapping a sampler texture never recompiles. */
    public record CustomShaderKey(Identifier vertexShader,
                                  Identifier fragmentShader,
                                  Map<String, Float> defines,
                                  List<String> samplerNames,
                                  List<String> sceneSamplers,
                                  ParticlePipelineKey pipelineKey) {
    }

    private static final Map<CustomShaderKey, RenderPipeline> CUSTOM_SHADER_VARIANTS = new ConcurrentHashMap<>();

    /**
     * A pipeline over the user's own vertex stage ({@code key.vertexShader()}; the shared
     * {@code photon:core/particle} when the JSON declares no custom vsh) with the user's fragment
     * stage. Custom uniform VALUES live in the per-material {@code PhotonCustomMaterial} UBO (bound at
     * draw), textures bind per-material at draw — neither is part of this key, so the pipeline is
     * shared and value edits never recompile.
     */
    public static RenderPipeline customShader(CustomShaderKey key) {
        return CUSTOM_SHADER_VARIANTS.computeIfAbsent(key, k -> {
            var builder = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
                    .withLocation(Photon.id("pipeline/custom_shader_" + VARIANT_ID.getAndIncrement()))
                    .withVertexShader(k.vertexShader())
                    .withFragmentShader(k.fragmentShader())
                    .withSampler("Sampler0")
                    .withSampler("Sampler2")
                    // GameTime/ScreenSize for user shaders (bound by bindDefaultUniforms when declared)
                    .withUniform("Globals", UniformType.UNIFORM_BUFFER)
                    // the 1.21 U_* dynamic uniforms (photon:engine.glsl; bound by RenderTypeMixin)
                    .withUniform("PhotonEngine", UniformType.UNIFORM_BUFFER)
                    .withUniform("PhotonCustomMaterial", UniformType.UNIFORM_BUFFER)
                    .withVertexFormat(PARTICLE_FORMAT, k.pipelineKey().mode())
                    .withColorTargetState(k.pipelineKey().blend() == null
                            ? ColorTargetState.DEFAULT : new ColorTargetState(k.pipelineKey().blend()))
                    .withDepthStencilState(new DepthStencilState(
                            k.pipelineKey().depthTest() ? CompareOp.LESS_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS,
                            k.pipelineKey().depthMask()))
                    .withCull(k.pipelineKey().cull());
            // sorted for a deterministic define order (the map's own equality drives the cache)
            k.defines().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(e -> builder.withShaderDefine(e.getKey(), e.getValue()));
            k.samplerNames().forEach(builder::withSampler);
            k.sceneSamplers().forEach(builder::withSampler);
            return buildCustom(builder, k.pipelineKey());
        });
    }

    /**
     * A custom shader is lit when it imports {@code photon:lit_particle.glsl}, and fades when it imports
     * {@code photon:soft_particle.glsl} and lists the scene depth — see {@code CustomShaderMaterial}. The depth sampler
     * and the engine block are already the custom pipeline's, so the fade only needs its define.
     */
    private static RenderPipeline buildCustom(RenderPipeline.Builder builder, ParticlePipelineKey key) {
        applyLitParticles(builder, key);
        if (usesSoftParticles(key)) builder.withShaderDefine(SOFT_PARTICLE_DEFINE);
        var pipeline = withBlendEquation(builder.build(), key.blendEquation());
        return usesLitParticles(key) ? markLit(pipeline) : pipeline;
    }
}
