package com.lowdragmc.photon.client.shadergraph;

import com.lowdragmc.kilagraph.rendertype.compiler.CompiledShaderGraph;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderGraphCompiler;
import com.lowdragmc.kilagraph.rendertype.compiler.TangentBasis;
import com.lowdragmc.kilagraph.rendertype.format.KGVertexElement;
import com.lowdragmc.kilagraph.rendertype.format.KGVertexElements;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.render.CustomShaderAdapter;
import lombok.Getter;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * The Photon compile target: identical node semantics to KilaGraph's compiler, but the vertex stage reads
 * its inputs from {@code photon:particle.glsl}'s {@code ParticleData} instead of raw {@code in} attributes.
 * That include declares the attribute layout for all three Photon paths — plain {@code BLOCK} attributes
 * (CPU quads / trails / beams), {@code PARTICLE_INSTANCE} (billboard instancing) and
 * {@code PARTICLE_MODEL_INSTANCE} (model instancing) — selected by {@code #define}s injected at shader
 * build, so ONE compiled source pair serves every path.
 *
 * <p>Scene color/depth read Photon's own pre-fx capture ({@code SamplerSceneColor}/{@code SamplerSceneDepth},
 * taken by {@link com.lowdragmc.photon.client.render.PhotonSceneCapture} before any fx draws) instead of
 * KilaGraph's {@code SceneCaptureManager}. The screen UV is window-relative {@code gl_FragCoord.xy / ScreenSize}
 * (see {@link #screenUv()}) — the immediate editor scene renders into a sub-viewport of the window-sized
 * capture, so window-relative sampling is correct there and in-world alike.</p>
 */
public class PhotonShaderCompiler extends ShaderGraphCompiler {

    /** The vertex-stage {@code ParticleData} local every attribute read resolves through. */
    private static final String PARTICLE_DATA = "kg_pd";

    /** Engine-driven sampler names, bound by ShaderGraphMaterial from the render pipeline's scene sampler. */
    public static final String SCENE_COLOR = "SamplerSceneColor";
    public static final String SCENE_DEPTH = "SamplerSceneDepth";
    /** Engine-driven viewport uniform (x, y, width, height), bound by ShaderGraphMaterial. */
    public static final String VIEWPORT = "U_ViewPort";

    /**
     * The viewport rect {@code (x, y, width, height)} from Photon's own {@code PhotonEngine} std140 block
     * ({@code photon:engine.glsl}), staged per world frame / per editor-scene render by
     * {@code PhotonEngineUniforms}.
     * <p>
     * 1.21 pushed {@code U_ViewPort} as a dynamic uniform through the {@code ShaderInstance} path; since 26.1
     * it has to be a declared block, so the graph registers it as a builtin UBO exactly like it does
     * {@code Fog}/{@code Projection}. Declaring it as a MATERIAL uniform instead (the M2 stopgap) put the
     * field in KilaGraph's own value store, which nothing ever wrote — it read as zeros.
     */
    public static ShaderExpr viewport(
            ShaderCompileContext ctx) {
        ctx.useMinecraftUniform("PhotonEngine", "photon:engine.glsl");
        return new ShaderExpr(
                VIEWPORT, GlslType.VEC4);
    }

    /** The compiler currently running {@link #compile()} (render thread only) — lets nodes without
     *  compiler access (e.g. AdditionalDataNode) report metadata like used data channels. */
    @Nullable
    private static PhotonShaderCompiler CURRENT;

    /** {@link PhotonGpuChannels} bits of every additional-data channel the graph reads. */
    @Getter
    private long usedChannelMask;

    /** Whether the graph reads any user custom-data stream (a {@code CustomDataNode}). */
    @Getter
    private boolean usesCustomData;
    @Getter
    private boolean usesMeshAttributes;

    public PhotonShaderCompiler(ShaderGraph graph) {
        super(graph);
    }

    @Nullable
    public static PhotonShaderCompiler current() {
        return CURRENT;
    }

    public void markChannelUsed(PhotonGpuChannels.Channel channel) {
        usedChannelMask |= channel.bit();
    }

    public void markCustomDataUsed() {
        usesCustomData = true;
    }

    public void markMeshAttributesUsed() {
        usesMeshAttributes = true;
    }

    @Override
    public CompiledShaderGraph compile() {
        var previous = CURRENT;
        CURRENT = this;
        try {
            return super.compile();
        } finally {
            CURRENT = previous;
        }
    }

    @Override
    protected String vertexInputsBlock(Locations locations) {
        // particle.glsl declares the per-define attribute layouts (with their locations) and getParticleData().
        locations.take(CustomShaderAdapter.PARTICLE_INPUT_LOCATIONS);
        return "#include <photon:particle.glsl>\n";
    }

    @Override
    protected String vertexPrologue() {
        return "    ParticleData " + PARTICLE_DATA + " = getParticleData();\n";
    }

    /** Route every raw attribute read through the {@code ParticleData} struct. */
    @Override
    protected String attributeRef(KGVertexElement element) {
        if (element == KGVertexElements.POSITION) return PARTICLE_DATA + ".Position";
        if (element == KGVertexElements.COLOR) return PARTICLE_DATA + ".Color";
        if (element == KGVertexElements.UV0) return PARTICLE_DATA + ".UV";
        if (element == KGVertexElements.UV2) return PARTICLE_DATA + ".LightUV";
        if (element == KGVertexElements.NORMAL) return PARTICLE_DATA + ".Normal";
        return super.attributeRef(element);
    }

    // modelPosition() is deliberately NOT overridden: the base composes it from attributeRef(POSITION)
    // (= kg_pd.Position, our single input seam) + ModelOffset — which KGBuiltinUniforms binds to 0 for
    // particles (they carry no chunk offset) — AND it honors a driven VertexModelPositionBlock's displaced
    // position. So the whole vertex stage (gl_Position, the kg_modelPos varying, fog distances, view dir)
    // follows vertex animation uniformly. Overriding it to return kg_pd.Position directly silently dropped
    // that displacement, making world-position-offset / vsh position animation a no-op.

    // ---- coordinate-space seams --------------------------------------------------------------
    // Photon's vertices arrive already in (camera-relative) WORLD space via getParticleData(), and the
    // object->world transform lives in that GPU expansion (rotMat/iScale/iPos), NOT in a per-draw matrix. So
    // WORLD is the primary space and OBJECT is a SEPARATE source (ParticleData.ObjectPosition/ObjectNormal)
    // — the *SpacePosition/*SpaceNormal seams below read that source directly rather than deriving it.
    // worldSpaceNormal is inherited: the base's mat3(IViewMat·ModelViewMat)·objectNormal round-trips an
    // already-world normal back to world and honors a driven VertexModelNormalBlock.
    //
    // The object<->view MATRIX seams (objectToViewMatrix/viewToObjectMatrix) are what the Transform and View
    // Direction nodes read — those need the expansion as an actual matrix, which particle.glsl provides per
    // instance. They are deliberately NOT wired into viewSpacePosition/viewSpaceNormal/worldSpaceNormal:
    // those are already overridden (or, for worldSpaceNormal, rely on objectNormal() being a WORLD normal
    // here), so folding the instance matrix in there too would apply it twice.

    /**
     * {@code object → view} = {@code ModelViewMat · ObjectToWorld}. Photon has no per-draw model matrix, so
     * KilaGraph's default (bare {@code ModelViewMat}) would make "object" silently mean camera-relative
     * world — the Transform node's {@code object → X} would treat a mesh-local vertex as a world one, and
     * {@code X → object} could never return one. The real object→world is the per-instance GPU expansion,
     * which {@code particle.glsl} exposes as {@code photon_objectToWorld()}; folding it in here makes the
     * Transform / View Direction nodes agree with {@link #objectSpacePosition()} and the Position/Normal
     * nodes' "Object" outputs. The Transform node's <b>tangent</b> endpoint rides along, since its basis is
     * derived in object space (see {@link #tangentBasis(String)}) and reaches view through this matrix.
     */
    @Override
    protected ShaderExpr objectToViewMatrix() {
        return new ShaderExpr("(" + transformField("ModelViewMat", GlslType.MAT4).code()
                + " * " + objectToWorldMatrix().code() + ")", GlslType.MAT4);
    }

    /** {@code view → object} = {@code WorldToObject · IModelViewMat} — the exact inverse of
     *  {@link #objectToViewMatrix()} (Photon's {@code IModelViewMat} is view→camera-relative-world). */
    @Override
    protected ShaderExpr viewToObjectMatrix() {
        return new ShaderExpr("(" + worldToObjectMatrix().code()
                + " * " + transformField("IModelViewMat", GlslType.MAT4).code() + ")", GlslType.MAT4);
    }

    /**
     * {@code particle.glsl}'s per-instance object→world, as a stage-agnostic value: the raw function call in
     * the vertex stage, an auto-declared {@code mat4} varying in the fragment stage (the include is
     * vertex-only, so the fragment stage cannot call it). Lazily built by {@code varyingInput}, so a graph
     * that never converts spaces declares no varying and costs nothing — which matters, because a {@code mat4}
     * varying is 4 interpolator slots and a graph converting both ways spends 8. (Passing
     * {@code iRot}/{@code iScale}/{@code iPos} instead would be 3, at the price of teaching the fragment stage
     * every path's expansion; not worth it until a graph actually runs out.) Preview compiles have no Photon
     * vertex stage at all — identity there, which is exactly the pre-seam behaviour.
     * <p>
     * The varying is named {@code photon_o2w}, NOT {@code photon_objectToWorld}: GLSL puts functions and
     * globals in one namespace, so reusing the function's name would be a redefinition error in the vsh.
     */
    private ShaderExpr objectToWorldMatrix() {
        return varyingInput("photon_o2w", GlslType.MAT4,
                () -> new ShaderExpr("photon_objectToWorld()", GlslType.MAT4),
                new ShaderExpr("mat4(1.0)", GlslType.MAT4));
    }

    /** The inverse of {@link #objectToWorldMatrix()}, same varying treatment ({@code photon_w2o}). */
    private ShaderExpr worldToObjectMatrix() {
        return varyingInput("photon_w2o", GlslType.MAT4,
                () -> new ShaderExpr("photon_worldToObject()", GlslType.MAT4),
                new ShaderExpr("mat4(1.0)", GlslType.MAT4));
    }

    /** Object/model space (model instancing = mesh-local; billboards = centered quad coord; else world),
     *  from {@code ParticleData.ObjectPosition}. */
    @Override
    protected ShaderExpr objectSpacePosition() {
        return varyingInput("photon_objectPos", GlslType.VEC3,
                () -> new ShaderExpr(PARTICLE_DATA + ".ObjectPosition", GlslType.VEC3),
                new ShaderExpr("vPos", GlslType.VEC3));
    }

    /** Absolute world = camera-relative world ({@code kg_pd.Position} via {@code meshPosition()}, honoring vsh
     *  displacement) + the camera world position (KG's precision-split transform fields). */
    @Override
    protected ShaderExpr worldSpacePosition() {
        return new ShaderExpr("(" + meshPosition().code() + " + (vec3("
                + transformField("CameraBlockPos", GlslType.VEC3).code() + ") - "
                + transformField("CameraOffset", GlslType.VEC3).code() + "))", GlslType.VEC3);
    }

    /** Eye/view space: {@code ModelViewMat · <camera-relative world>} (ModelViewMat is world→view for particles). */
    @Override
    protected ShaderExpr viewSpacePosition() {
        String mv = transformField("ModelViewMat", GlslType.MAT4).code();
        return new ShaderExpr("(" + mv + " * vec4(" + meshPosition().code() + ", 1.0)).xyz", GlslType.VEC3);
    }

    /** Object/model-space normal (model instancing = mesh-local {@code aNormal}; else world), from
     *  {@code ParticleData.ObjectNormal}, normalized. */
    @Override
    protected ShaderExpr objectSpaceNormal() {
        ShaderExpr n = varyingInput("photon_objectNormal", GlslType.VEC3,
                () -> new ShaderExpr(PARTICLE_DATA + ".ObjectNormal", GlslType.VEC3),
                new ShaderExpr("vNormal", GlslType.VEC3));
        return new ShaderExpr("normalize(" + n.code() + ")", GlslType.VEC3);
    }

    // ---- tangent basis seam ------------------------------------------------------------------
    // KilaGraph derives its basis in OBJECT space and rotates it into view/world, because Minecraft
    // carries no tangent attribute. ParticleData always has one: the uploaded aTangent for model
    // instancing, and an exact closed-form dP/du on the paths whose geometry the vertex shader builds
    // itself (billboards, trails, beams). Like the position/normal seams above, Photon's object->world
    // transform is the per-instance GPU expansion inside getParticleData(), NOT a matrix.
    // The base's mat3(IViewMat * ModelViewMat) rotation is the identity for particles, so inheriting it
    // would hand back a mesh-local frame labelled "world" with the particle's own rotation silently
    // dropped. Read each space from its own ParticleData source instead.

    /** Per-space, per-stage basis memo. The base's own map lives on its private stage scope, and the
     *  columns are hoisted temps — reusing a vertex-stage temp in the fragment stage would not compile,
     *  hence the stage in the key. */
    private final Map<String, TangentBasis> tangentBases = new HashMap<>();

    @Override
    protected TangentBasis tangentBasis(String space) {
        // A per-node preview has no vertex stage (so no ParticleData at all); the base's uv cotangent
        // frame off the preview quad is exactly right there.
        if (isPreview()) {
            return super.tangentBasis(space);
        }
        var key = space + (isFragmentStage() ? "|f" : "|v");
        var cached = tangentBases.get(key);
        if (cached != null) {
            return cached;
        }
        var basis = buildBasis(space);
        tangentBases.put(key, basis);
        return basis;
    }

    /**
     * The basis for one space. N comes from the normal seam for that space so tangent and normal always
     * agree; T from {@code ParticleData}'s matching tangent. The Gram-Schmidt + {@code sign(w)} mirror
     * KilaGraph's own per-vertex-tangent tier: interpolation across a triangle leaves T neither unit
     * length nor perpendicular to N, and w must not scale B if it drifts off ±1 in the varying.
     */
    private TangentBasis buildBasis(String space) {
        var n = hoist(GlslType.VEC3, switch (space) {
            case "object" -> objectSpaceNormal().code();
            case "view" -> viewSpaceNormal().code();
            default -> worldSpaceNormal().code();
        });
        // object reads the mesh-local tangent; world/view read the already-rotated one (view is world
        // turned by ModelViewMat, the same rotation viewSpaceNormal uses).
        var tangent4 = "object".equals(space) ? objectTangent() : worldTangent();
        var raw = "view".equals(space)
                ? "(mat3(" + transformField("ModelViewMat", GlslType.MAT4).code() + ") * " + tangent4.code() + ".xyz)"
                : tangent4.code() + ".xyz";
        var t3 = hoist(GlslType.VEC3, raw);
        var proj = hoist(GlslType.VEC3, t3.code() + " - " + n.code()
                + " * dot(" + n.code() + ", " + t3.code() + ")");

        // Gram-Schmidt can collapse: whenever the tangent ends up parallel to the normal the projection is
        // zero and normalize() would hand back NaN for the whole frame. That is not hypothetical — the two
        // paths with nothing to report (the CPU path, and model instancing with the Tangent setting off)
        // hand back the constant PHOTON_NO_TANGENT (+X), so every surface facing along world X hits it.
        // Fall back to the same branchless Duff frame KilaGraph's own basis-from-normal tier uses
        // (TangentGlsl#FROM_NORMAL, inlined because addFunction is not visible here): arbitrary around the
        // normal, but orthonormal and finite.
        var s = hoist(GlslType.FLOAT, "(" + n.code() + ".z >= 0.0 ? 1.0 : -1.0)");
        var a = hoist(GlslType.FLOAT, "(-1.0 / (" + s.code() + " + " + n.code() + ".z))");
        var fallback = hoist(GlslType.VEC3, "vec3("
                + "1.0 + " + s.code() + " * " + n.code() + ".x * " + n.code() + ".x * " + a.code() + ", "
                + s.code() + " * (" + n.code() + ".x * " + n.code() + ".y * " + a.code() + "), "
                + "-" + s.code() + " * " + n.code() + ".x)");

        var usable = "dot(" + proj.code() + ", " + proj.code() + ") > 1.0e-12";
        var t = hoist(GlslType.VEC3,
                "(" + usable + " ? normalize(" + proj.code() + ") : " + fallback.code() + ")");
        // the fallback frame has no uv to be handed by, so it is simply right-handed
        var b = hoist(GlslType.VEC3, "(cross(" + n.code() + ", " + t.code() + ") * ("
                + usable + " ? sign(" + tangent4.code() + ".w) : 1.0))");
        return new TangentBasis(t, b, n);
    }

    /** {@code ParticleData.Tangent} — already camera-relative world, like {@code ParticleData.Normal}. */
    private ShaderExpr worldTangent() {
        return varyingInput("photon_worldTangent", GlslType.VEC4,
                () -> new ShaderExpr(PARTICLE_DATA + ".Tangent", GlslType.VEC4),
                new ShaderExpr("vec4(1.0, 0.0, 0.0, 1.0)", GlslType.VEC4));
    }

    /** The mesh-local tangent, mirroring {@link #objectSpaceNormal()}. {@code ParticleData} carries it as
     *  a vec4 so the handedness comes along without reaching into the world tangent. */
    private ShaderExpr objectTangent() {
        return varyingInput("photon_objectTangent", GlslType.VEC4,
                () -> new ShaderExpr(PARTICLE_DATA + ".ObjectTangent", GlslType.VEC4),
                new ShaderExpr("vec4(1.0, 0.0, 0.0, 1.0)", GlslType.VEC4));
    }

    /** Eye/view-space normal: the world normal rotated world→view. */
    @Override
    protected ShaderExpr viewSpaceNormal() {
        String mv = transformField("ModelViewMat", GlslType.MAT4).code();
        return new ShaderExpr("normalize(mat3(" + mv + ") * " + worldSpaceNormal().code() + ")", GlslType.VEC3);
    }

    /**
     * Real compiles read Photon's pipeline capture; <b>preview</b> compiles fall back to KilaGraph's
     * {@code KG_SceneColor}/{@code KG_SceneDepth} (bound from {@code SceneCaptureManager} by the preview
     * material) — the editor has no Photon render pass, so this is what lets the Scene Color/Depth nodes
     * show the captured world behind the editor instead of black. (No world rendering = still black.)
     * <p>
     * Do NOT "unify" these onto Photon's names: the preview branch serves KilaGraph's own node previews,
     * which bind KG's sampler themselves. Photon's {@code MaterialPreviewRenderer} is unaffected either
     * way — it renders the REAL compile ({@code resolve} calls {@code material.getRenderType}), never a
     * preview one.
     */
    @Override
    protected String sceneColorSamplerName() {
        return (isPreview() || isEditorPreview()) ? super.sceneColorSamplerName() : SCENE_COLOR;
    }

    @Override
    protected String sceneDepthSamplerName() {
        return (isPreview() || isEditorPreview()) ? super.sceneDepthSamplerName() : SCENE_DEPTH;
    }
}
