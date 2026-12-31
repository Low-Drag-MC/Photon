#ifdef PARTICLE_INSTANCE

layout(location = 0) in vec3 aPos;

layout(location = 1) in vec3 iPos;
layout(location = 2) in vec2 iSize;
layout(location = 3) in vec3 iScale;
layout(location = 4) in vec4 iRot;
layout(location = 5) in vec4 iColor;
layout(location = 6) in vec4 iUV;
layout(location = 7) in int iLight;

// additional GPU data: pulled from PhotonData by gl_InstanceID (see photon_data_*()); the raw
// vertex attributes above stop at iLight — custom shaders declare their own legacy channel
// attributes at location 8+. Slot layout MIRRORED FROM PhotonGpuChannels (keep in lockstep); the record
// stride is set per draw, so a pass uploads only up to the last slot it reads.
uniform samplerBuffer PhotonData;
uniform int PhotonDataTexels;
#define PHOTON_DATA_TEXELS PhotonDataTexels
// bit 0: the texture-sheet frame drives UV0 (photon_next_uv follows the sheet only then)
uniform int PhotonUvAnimMask;

// user custom data: pulled from PhotonCustomData by gl_InstanceID (see photon_custom_data()).
// Constant stride — MIRRORED FROM AdditionalGPUDataSetting.MAX_CUSTOM_DATA (keep in lockstep).
uniform samplerBuffer PhotonCustomData;
#define PHOTON_CUSTOM_TEXELS 4

#elif defined(PARTICLE_MODEL_INSTANCE)

// The mesh arrives as THREE separate buffers, one per PhotonMesh stream, because only the geometry one
// changes when a mesh deforms (see PhotonMesh / ParticleInstanceRenderer). Locations are unaffected by
// that split — a VAO can source each attribute from a different buffer — so the per-instance attributes
// stay at 4..8 and PhotonGpuChannels.Kind.TILE_MODEL's channel base stays at 9, which is what the
// additional-data attributes a hand-written shader declares are numbered against.
layout(location = 0) in vec3 aPos;     // geometry stream
// attribute stream: xy = uv, z = per-face shade brightness. Brightness rides here rather than taking a
// location of its own for the reason above — 4..8 and 9+ are not ours to shift.
layout(location = 1) in vec3 aUV;
layout(location = 2) in vec3 aNormal;  // geometry stream
#ifdef PHOTON_TANGENT
// The emitter's "Tangent" renderer setting is ON, so the tangent stream is uploaded and bound.
layout(location = 3) in vec4 aTangent; // xyz = tangent (dP/du), w = handedness
#endif

#ifdef PHOTON_VAT
// A baked pose table: one texel per vertex per frame, so every particle can be at its own frame of the
// animation without anything being deformed per frame. MIRRORED FROM VertexAnimationBake.
uniform samplerBuffer PhotonVat;
uniform ivec2 PhotonVatSize;   // x = vertices a frame, y = frames (intervals; the table has y + 1 rows)
// xyz = (shared clip position, weight on the per-particle random, weight on the particle's own t) — the
// two weights are how "a flock, each at its own offset" and "plays once over a lifetime" are the same
// expression rather than two shader variants.
// w = flags: +1 blend adjacent frames (else snap), +2 clamp the phase (else wrap).
uniform vec4 PhotonVatParams;
#endif

layout(location = 4) in vec3 iPos;
layout(location = 5) in vec3 iScale;
layout(location = 6) in vec4 iRot;
layout(location = 7) in vec4 iColor;
layout(location = 8) in int iLight;

// additional GPU data: pulled from PhotonData by PHOTON_RECORD_INDEX; custom shaders declare their own
// legacy channel attributes at location 9+. Slot layout MIRRORED FROM PhotonGpuChannels, stride per draw.
uniform samplerBuffer PhotonData;
uniform int PhotonDataTexels;
#define PHOTON_DATA_TEXELS PhotonDataTexels
// A multi-mesh draw of instances [base, base + count) re-points the instance attributes, not
// gl_InstanceID, so the records are read at gl_InstanceID + PhotonInstanceBase.
uniform int PhotonInstanceBase;

// user custom data: pulled from PhotonCustomData by gl_InstanceID (see photon_custom_data()).
// Constant stride — MIRRORED FROM AdditionalGPUDataSetting.MAX_CUSTOM_DATA (keep in lockstep).
uniform samplerBuffer PhotonCustomData;
#define PHOTON_CUSTOM_TEXELS 4

// optional per-vertex mesh attributes (COLOR_0, TEXCOORD_1..3), 3 RGBA32F texels per vertex
uniform samplerBuffer PhotonMeshAttr;
uniform int PhotonHasMeshAttr;
// bitmask of UV0..UV3 remapped by PhotonData slot 5 (uv_frame); 0 when UV animation is off
uniform int PhotonUvAnimMask;

#elif defined(TRAIL_INSTANCE)

// one instance per trail segment; aPos.x in {0,1} selects curr/next, aPos.y in {-1,+1} the ribbon
// side. Point data is pulled from the PhotonPoints buffer texture (3 texels per point:
// pos+width / premultiplied color / u+side reach); each trail's block is padded with bitwise copies of its
// first/last point, so the c-1 / c+2 neighbor fetches stay in-trail and the endpoint-fallback
// equality tests hold.
layout(location = 0) in vec2 aPos;

layout(location = 1) in ivec2 iSeg;  // (point index of curr, packed light)
layout(location = 2) in vec2 iSegV;  // (v0, v1)

uniform samplerBuffer PhotonPoints;
// additional GPU data: pulled from PhotonData by gl_InstanceID; custom shaders declare their own
// legacy channel attributes at location 3+. Record = 4 texels — MIRRORED FROM PhotonGpuChannels.
uniform samplerBuffer PhotonData;
#define PHOTON_DATA_TEXELS 4

// user custom data, one record per instance — stride MIRRORED FROM AdditionalGPUDataSetting.MAX_CUSTOM_DATA
uniform samplerBuffer PhotonCustomData;
#define PHOTON_CUSTOM_TEXELS 4

#elif defined(ARA_TRAIL_INSTANCE)

// one instance per AraTrail flat segment; aPos.x in {0,1} selects the segment's curr/next point
// (walk order, newest-first), aPos.y in {-1,+1} the +/- bitangent side. Point data is pulled from
// PhotonPoints (4 texels per point: pos+u / offset+reach / normal+reach / color); the per-point frames are
// CPU-computed, so there are no neighbor fetches and no padding.
layout(location = 0) in vec2 aPos;

layout(location = 1) in int iSeg;    // point index of curr
layout(location = 2) in vec3 iSegV;  // (vA, vB): cross-ribbon v of the +side / -side; z = 1 cuts v with the side reach

uniform samplerBuffer PhotonPoints;
// additional GPU data: pulled from PhotonData by gl_InstanceID; custom shaders declare their own
// legacy channel attributes at location 3+. Record = 4 texels — MIRRORED FROM PhotonGpuChannels.
uniform samplerBuffer PhotonData;
#define PHOTON_DATA_TEXELS 4

// user custom data, one record per instance — stride MIRRORED FROM AdditionalGPUDataSetting.MAX_CUSTOM_DATA
uniform samplerBuffer PhotonCustomData;
#define PHOTON_CUSTOM_TEXELS 4

#elif defined(ARA_TRAIL_TUBE_INSTANCE)

// one instance per AraTrail ring pair; aPos = (x: curr/next ring, y/z: section polygon vertex,
// w: uAround, all baked from the section config). Point data is pulled from PhotonPoints
// (4 texels per point: pos+thickness / bitangent+vCoord / tangent(UNNORMALIZED) / color).
layout(location = 0) in vec4 aPos;

layout(location = 1) in int iSeg;    // point index of curr

uniform samplerBuffer PhotonPoints;
// additional GPU data: pulled from PhotonData by gl_InstanceID; custom shaders declare their own
// legacy channel attributes at location 3+. Record = 4 texels — MIRRORED FROM PhotonGpuChannels.
uniform samplerBuffer PhotonData;
#define PHOTON_DATA_TEXELS 4

// user custom data, one record per instance — stride MIRRORED FROM AdditionalGPUDataSetting.MAX_CUSTOM_DATA
uniform samplerBuffer PhotonCustomData;
#define PHOTON_CUSTOM_TEXELS 4

#elif defined(RIBBON_SHAPE_INSTANCE)

// one instance per segment of a ribbon with a section of its own (RibbonShapeRenderer). aPos = (x: curr/next point,
// y/z: place on the section, w: v there), aNormal = the way the section faces there. Every segment brings its own two
// points in PhotonPoints, 5 texels each: pos+half width / side+reach / up+reach / color / u.
layout(location = 0) in vec4 aPos;

layout(location = 1) in ivec2 iSeg;  // (point index of curr, packed light)
layout(location = 2) in vec2 aNormal;

uniform samplerBuffer PhotonPoints;
// Record = 4 texels — MIRRORED FROM PhotonGpuChannels.
uniform samplerBuffer PhotonData;
#define PHOTON_DATA_TEXELS 4

// user custom data, one record per instance — stride MIRRORED FROM AdditionalGPUDataSetting.MAX_CUSTOM_DATA
uniform samplerBuffer PhotonCustomData;
#define PHOTON_CUSTOM_TEXELS 4

#elif defined(SURFACE_INSTANCE)

// one instance per quad between four neighbouring points of a sheet (SurfaceRenderer). aPos = which of them, 0 or 1
// along both ways. The points are shared, 3 texels each: pos+light / color / uv.
layout(location = 0) in vec2 aPos;

layout(location = 1) in ivec3 iCell;  // (the first of the four, points in a row, rows: below zero for a sheet that faces the other way)

uniform samplerBuffer PhotonPoints;
// the records are those of tiles, one for each point: what a material reads runs evenly from one to the next
uniform samplerBuffer PhotonData;
uniform int PhotonDataTexels;
#define PHOTON_DATA_TEXELS PhotonDataTexels

// one record per point — stride MIRRORED FROM AdditionalGPUDataSetting.MAX_CUSTOM_DATA
uniform samplerBuffer PhotonCustomData;
#define PHOTON_CUSTOM_TEXELS 4

#elif defined(BEAM_INSTANCE)

// one instance per beam; aPos.x in {0,1} selects start/end, aPos.y in {-1,+1} the width side
layout(location = 0) in vec2 aPos;

layout(location = 1) in vec4 iStart; // xyz = start (camera-relative), w = half-width
layout(location = 2) in vec3 iEnd;
layout(location = 3) in vec4 iColor;
layout(location = 4) in vec4 iUV;    // (u0, v0, u1, v1), uv-scroll baked in
layout(location = 5) in int iLight;

// additional GPU data: pulled from PhotonData by gl_InstanceID; custom shaders declare their own
// legacy channel attributes at location 6+. Record = 3 texels — MIRRORED FROM PhotonGpuChannels.
uniform samplerBuffer PhotonData;
#define PHOTON_DATA_TEXELS 3

// user custom data, one record per instance — stride MIRRORED FROM AdditionalGPUDataSetting.MAX_CUSTOM_DATA
uniform samplerBuffer PhotonCustomData;
#define PHOTON_CUSTOM_TEXELS 4

#else

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

#ifdef PHOTON_CPU_DATA
// CPU tile path: a particle's record is gl_VertexID / PhotonVertsPerParticle (every particle writes as many
// vertices; sorting reorders the index buffer only). Tile record layout — MIRRORED FROM PhotonGpuChannels /
// AdditionalGPUDataSetting.MAX_CUSTOM_DATA.
uniform samplerBuffer PhotonData;
uniform samplerBuffer PhotonCustomData;
uniform int PhotonVertsPerParticle;
uniform int PhotonDataTexels;
uniform int PhotonUvAnimMask;
#define PHOTON_DATA_TEXELS PhotonDataTexels
#define PHOTON_CUSTOM_TEXELS 4
#endif

#endif

#ifdef PHOTON_CPU_DATA
#define PHOTON_RECORD_INDEX (gl_VertexID / max(PhotonVertsPerParticle, 1))
#elif defined(PARTICLE_MODEL_INSTANCE)
// a draw that is for one instance alone has the number of that where the light has bits to spare
#define PHOTON_RECORD_INDEX (gl_InstanceID + PhotonInstanceBase + ((iLight >> 8) & 0xFF) + ((iLight >> 16) & 0xFF00))
#elif defined(SURFACE_INSTANCE)
// the other way round for a sheet that faces the other way, or its front would count as its back
#define PHOTON_CORNER ivec2(iCell.z < 0 ? aPos.yx : aPos)
#define PHOTON_RECORD_INDEX (iCell.x + PHOTON_CORNER.x + PHOTON_CORNER.y * iCell.y)
#else
#define PHOTON_RECORD_INDEX gl_InstanceID
#endif

#ifdef PARTICLE_INSTANCE
// iRot.w == 2 (never a unit quaternion's w) marks a quad carried as two world-space half axes (a stretched
// parallelogram): iScale = X axis, iRot.xyz = Y axis. MIRRORED FROM TileParticleRenderer.AXES_MARKER.
bool photon_explicitAxes() {
    return iRot.w == 2.0;
}

mat3 photon_axesBasis() {
    vec3 n = cross(iScale, iRot.xyz);
    float n2 = dot(n, n);
    n = n2 > 1e-20 ? n * inversesqrt(n2) : vec3(0.0, 0.0, 1.0);
    return mat3(iScale, iRot.xyz, n);
}
#endif

/**
 * The value ParticleData.Tangent carries where there is genuinely nothing to report — only the CPU path,
 * whose DefaultVertexFormat.BLOCK has no tangent element and whose geometry comes from a vertex buffer
 * this shader cannot see behind. Deliberately an inert constant rather than a guess.
 */
#define PHOTON_NO_TANGENT vec4(1.0, 0.0, 0.0, 1.0)

/**
 * A normal out of one float, octahedral at 12 bits a component — MIRRORED FROM
 * VertexAnimationBake.packNormal, whose sign convention is `>= 0 ? 1 : -1` and not sign(), which
 * answers zero at zero.
 */
vec3 photon_unpack_normal(float encoded) {
    // ⚠️ NOT named `packed`: that is a reserved word in GLSL, and the compiler reports it as
    // "abstract parameters not allowed" plus a cascade of undefined variables
    if (encoded < 0.0) {
        encoded = -encoded - 1.0;
    }
    float qy = mod(encoded, 4096.0);
    float qx = floor(encoded / 4096.0);
    vec2 e = vec2(qx, qy) / 4095.0 * 2.0 - 1.0;
    vec3 n = vec3(e.x, e.y, 1.0 - abs(e.x) - abs(e.y));
    if (n.z < 0.0) {
        n.xy = (1.0 - abs(n.yx)) * vec2(n.x >= 0.0 ? 1.0 : -1.0, n.y >= 0.0 ? 1.0 : -1.0);
    }
    return normalize(n);
}

/** Any unit vector perpendicular to n, for a dP/du that collapsed (a zero-length segment). */
vec3 photon_any_perpendicular(vec3 n) {
    vec3 axis = abs(n.x) > 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
    return normalize(cross(axis, n));
}

/**
 * normalize(v), falling back to an arbitrary perpendicular when v collapses. Callers pass dP/du already
 * scaled by its uv delta, so v is a product of two possibly-small numbers — the threshold only has to
 * reject a true zero, not "small".
 */
vec3 photon_safe_tangent(vec3 v, vec3 n) {
    return dot(v, v) > 1.0e-30 ? normalize(v) : photon_any_perpendicular(n);
}

/**
 * The tangent frame's handedness: +1 when cross(N, T) already points along dP/dv, -1 when the uv layout
 * is mirrored. n and b need not be unit — only the sign of the triple product matters.
 */
float photon_handedness(vec3 n, vec3 t, vec3 b) {
    return dot(cross(n, t), b) < 0.0 ? -1.0 : 1.0;
}

mat3 quatToMat(vec4 q) {
    float x2 = q.x + q.x, y2 = q.y + q.y, z2 = q.z + q.z;
    float xx = q.x * x2, yy = q.y * y2, zz = q.z * z2;
    float xy = q.x * y2, xz = q.x * z2, yz = q.y * z2;
    float wx = q.w * x2, wy = q.w * y2, wz = q.w * z2;

    return mat3(
    1.0 - (yy + zz), xy + wz, xz - wy,
    xy - wz, 1.0 - (xx + zz), yz + wx,
    xz + wy, yz - wx, 1.0 - (xx + yy)
    );
}

struct ParticleData {
    vec3 Position;
    vec4 Color;
    vec2 UV;
    ivec2 LightUV;
    vec3 Normal;
    // surface tangent: xyz = dP/du, w = handedness (bitangent = cross(Normal, Tangent.xyz) * w).
    // Model instancing reads it from the aTangent attribute (the emitter's "Tangent" renderer setting).
    // The other instanced paths build their geometry here in the vertex shader, so dP/du and dP/dv are
    // exactly known and the frame is derived from values already in registers — no extra fetch, no extra
    // attribute, no varying unless a node actually reads it. Only the CPU path has nothing to report.
    vec4 Tangent;
    // object/local space: the mesh vertex BEFORE the per-instance rotate/scale/translate that getParticleData
    // bakes into Position. Meaningful on the instanced paths (model instancing = mesh-local; billboards =
    // centered quad coord); degenerates to Position/Normal (world) on the CPU/trail/beam paths.
    vec3 ObjectPosition;
    vec3 ObjectNormal;
    // The mesh-local tangent, xyz + handedness — the object-space counterpart of Tangent, carrying its
    // own w so a shader reading only this still has a complete frame.
    vec4 ObjectTangent;
};

#ifdef PHOTON_PARALLEL_VIEW
uniform vec3 ViewWay;
#define PHOTON_FROM_EYE(p) ViewWay
#else
#define PHOTON_FROM_EYE(p) (p)
#endif

ParticleData getParticleData() {
    ParticleData data;

#ifdef PARTICLE_INSTANCE

    bool photonAxes = photon_explicitAxes();
    mat3 rotMat = photonAxes ? photon_axesBasis() : quatToMat(iRot);
    data.Position = photonAxes ? rotMat * aPos + iPos
            : (rotMat * vec3(aPos.xy * iSize, aPos.z)) * iScale + iPos;
    data.Color = iColor;
    data.UV = mix(iUV.xy, iUV.zw, aPos.xy * 0.5 + 0.5);
    // vanilla UV2 order is (block, sky); java packs sky<<20 | block<<4
    data.LightUV = ivec2(iLight & 0xFFFF, (iLight >> 16) & 0xFFFF);
    data.Normal = photonAxes ? rotMat[2] : normalize(rotMat * vec3(0, 0, 1));
    // The quad's uv is axis-aligned: u runs along local +X, v along local +Y. Which WAY each runs is read
    // off the packed frame rather than assumed — the uploader packs iUV as (u0, v1, u1, v0) ("flip v"), so
    // v normally decreases with +Y, and a mirrored sprite frame reverses either axis.
    float uDir = (iUV.z < iUV.x) ? -1.0 : 1.0;
    float vDir = (iUV.w < iUV.y) ? -1.0 : 1.0;
    // cross(N, T) = uDir * +Y while dP/dv = vDir * +Y, so the handedness is just their product.
    vec3 photonTangent = rotMat * vec3(uDir, 0, 0);
    data.Tangent = vec4(dot(photonTangent, photonTangent) > 1e-20 ? normalize(photonTangent) : vec3(uDir, 0.0, 0.0),
            uDir * vDir);
    // object space: the local billboard corner (aPos.xy = centered quad coord), facing +z pre-rotation
    data.ObjectPosition = aPos;
    data.ObjectNormal = vec3(0.0, 0.0, 1.0);
    data.ObjectTangent = vec4(uDir, 0.0, 0.0, uDir * vDir);

#elif defined(PARTICLE_MODEL_INSTANCE)

    mat3 rotMat = quatToMat(iRot);
#ifdef PHOTON_VAT
    // gl_VertexID is the value read out of the index buffer, which is the mesh vertex number the table
    // was baked against
    // ⚠️ fetched inline rather than through photon_data_random()/photon_data_t(), which are declared
    // further down this file than getParticleData — slot 0 xy, LOCKSTEP with those accessors
    int photonVatFlags = int(PhotonVatParams.w + 0.5);
    bool photonVatInterp = (photonVatFlags & 1) != 0;
    bool photonVatClamp = (photonVatFlags & 2) != 0;
    bool photonVatCustom = (photonVatFlags & 4) != 0;
    float photonVatRaw;
    if (photonVatCustom) {
        float customPhase = texelFetch(PhotonCustomData, PHOTON_RECORD_INDEX * PHOTON_CUSTOM_TEXELS).x;
        photonVatRaw = PhotonVatParams.x + customPhase * PhotonVatParams.z;
    } else {
        vec4 photonVatData = texelFetch(PhotonData, PHOTON_RECORD_INDEX * PHOTON_DATA_TEXELS);
        photonVatRaw = PhotonVatParams.x
                + photonVatData.x * PhotonVatParams.y
                + photonVatData.y * PhotonVatParams.z;
    }
    // MIRRORED FROM VertexAnimationBake.cursor/frameAt/blendAt; the end row means frame + 1 always exists
    float photonVatPhase = photonVatClamp ? clamp(photonVatRaw, 0.0, 1.0) : fract(photonVatRaw);
    float photonVatCursor = photonVatPhase * float(PhotonVatSize.y);
    int photonVatFrame = clamp(int(photonVatCursor), 0, PhotonVatSize.y - 1);
    float photonVatBlend = photonVatCursor - float(photonVatFrame);
    if (!photonVatInterp) {
        photonVatBlend = step(1.0, photonVatBlend);
    }
    vec4 photonVatTexel = texelFetch(PhotonVat, photonVatFrame * PhotonVatSize.x + gl_VertexID);
    if (photonVatTexel.w < 0.0) {
        photonVatBlend = step(0.5, photonVatBlend);
    }
    vec3 photonPos = photonVatTexel.xyz;
    vec3 photonNormal = photon_unpack_normal(photonVatTexel.w);
    if (photonVatBlend > 0.0) {
        vec4 photonVatTexelNext = texelFetch(PhotonVat, (photonVatFrame + 1) * PhotonVatSize.x + gl_VertexID);
        photonPos = mix(photonPos, photonVatTexelNext.xyz, photonVatBlend);
        // the packed normals cannot be mixed as scalars; unpack both, then renormalise the blend
        photonNormal = normalize(mix(photonNormal,
                photon_unpack_normal(photonVatTexelNext.w), photonVatBlend));
    }
#else
    vec3 photonPos = aPos;
    vec3 photonNormal = aNormal;
#endif
    // aPos is already in centered model space (PhotonMesh convention); the model pivot is folded into
    // iPos on the CPU (TileParticleRenderer.uploadInstances), so the mesh buffer holds only the mesh
    data.Position = (rotMat * (photonPos * iScale)) + iPos;
    vec2 photonModelUv0 = aUV.xy;
    if ((PhotonUvAnimMask & 1) != 0) {
        // slot 5 = uv_frame, LOCKSTEP with photon_data_uv_frame() further down
        vec4 uvRect = texelFetch(PhotonData, PHOTON_RECORD_INDEX * PHOTON_DATA_TEXELS + 5);
        photonModelUv0 = mix(uvRect.xy, uvRect.zw, photonModelUv0);
    }
    data.UV = photonModelUv0;
    // vanilla UV2 order is (block, sky); java packs sky<<20 | block<<4
    data.LightUV = ivec2(iLight & 0xFF, (iLight >> 16) & 0xFF);
    // object space: the mesh's own centered model-space vertex + normal
    data.ObjectPosition = photonPos;
    data.Color = vec4(iColor.rgb * aUV.z, iColor.a);
    data.Normal = normalize(rotMat * photonNormal);
    data.ObjectNormal = photonNormal;
#ifdef PHOTON_TANGENT
    // Like Normal above, the tangent is ROTATED but not scaled — iScale is deliberately left out of
    // both (a long-standing simplification; the CPU path uses a real normal matrix). The frame therefore
    // lives in the mesh's own unscaled space and keeps the mesh's own handedness. Flipping w for a
    // negative-determinant iScale would only be right if the tangent had been mirrored along with it;
    // doing it here inverted the bitangent instead. (glTF node mirroring IS handled, in GltfMeshParser,
    // where the tangent really is transformed by the mirroring matrix.)
    data.Tangent = vec4(normalize(rotMat * aTangent.xyz), aTangent.w);
    data.ObjectTangent = aTangent;
#else
    // the emitter's Tangent setting is off, so no tangent stream was uploaded
    data.Tangent = PHOTON_NO_TANGENT;
    data.ObjectTangent = data.Tangent;
#endif

#elif defined(TRAIL_INSTANCE)

    // camera-relative expansion: the camera sits at the origin, so "point - cameraPos" is the
    // point itself. Padded endpoints (prev==curr / next2==next, bitwise copies from upload)
    // mark the trail ends and fall back to the segment's own normal — mirrors the CPU strip.
    int c = iSeg.x;
    vec4 pC = texelFetch(PhotonPoints, c * 3);           // xyz = pos, w = width
    vec4 pN = texelFetch(PhotonPoints, (c + 1) * 3);
    vec3 pPrev = texelFetch(PhotonPoints, (c - 1) * 3).xyz;
    vec3 pNext2 = texelFetch(PhotonPoints, (c + 2) * 3).xyz;
    vec3 seg = pN.xyz - pC.xyz;
    vec3 sCurr = cross(seg, PHOTON_FROM_EYE(pC.xyz));
    vec3 sPrev = (pPrev == pC.xyz) ? sCurr : cross(pC.xyz - pPrev, PHOTON_FROM_EYE(pPrev));
    vec3 sNext = (pNext2 == pN.xyz) ? sCurr : cross(pNext2 - pN.xyz, PHOTON_FROM_EYE(pN.xyz));
    // a segment pointing straight at the camera has no side of its own: it borrows a neighbour's, as the CPU strip does
    vec3 nCurr = dot(sCurr, sCurr) > 1.0e-30 ? normalize(sCurr)
            : dot(sPrev, sPrev) > 1.0e-30 ? normalize(sPrev)
            : dot(sNext, sNext) > 1.0e-30 ? normalize(sNext)
            : photon_any_perpendicular(dot(seg, seg) > 1.0e-30 ? normalize(seg) : vec3(0.0, 1.0, 0.0));
    vec3 nPrev = dot(sPrev, sPrev) > 1.0e-30 ? normalize(sPrev) : nCurr;
    vec3 nNext = dot(sNext, sNext) > 1.0e-30 ? normalize(sNext) : nCurr;
    // averaged like the CPU path: (a + b) / 2, NOT renormalized
    vec3 avg = mix((nPrev + nCurr) * 0.5, (nCurr + nNext) * 0.5, aPos.x);
    vec4 tC = texelFetch(PhotonPoints, c * 3 + 2);       // x = u, y / z = how far the up / down side reaches, w = 1 cuts v with them
    vec4 tN = texelFetch(PhotonPoints, (c + 1) * 3 + 2);
    // below 1 on the inside of a turn too sharp for the width, so the strip closes up there instead of folding
    float reach = aPos.y > 0.0 ? mix(tC.y, tN.y, aPos.x) : mix(tC.z, tN.z, aPos.x);
    data.Position = mix(pC.xyz, pN.xyz, aPos.x) + avg * (mix(pC.w, pN.w, aPos.x) * aPos.y * reach);
    vec3 fnVec = (aPos.x < 0.5 || pNext2 == pN.xyz) ? seg : (pNext2 - pN.xyz);
    vec3 face = cross(avg, fnVec);
    data.Normal = dot(face, face) > 1.0e-30 ? normalize(face) : vec3(0.0, 1.0, 0.0);
    data.Color = mix(texelFetch(PhotonPoints, c * 3 + 1), texelFetch(PhotonPoints, (c + 1) * 3 + 1), aPos.x);
    float uC = tC.x;
    float uN = tN.x;
    // up (+1) uses v0 (iSegV.x), down (-1) uses v1 (iSegV.y), cut about the middle with a side that closes up
    float uvReach = mix(1.0, reach, tC.w);
    data.UV = vec2(mix(uC, uN, aPos.x), mix(iSegV.y, iSegV.x, aPos.y * uvReach * 0.5 + 0.5));
    data.LightUV = ivec2(iSeg.y & 0xFFFF, (iSeg.y >> 16) & 0xFFFF);
    // u runs along the trail, v across it — both scaled by their own uv delta so a reversed walk order
    // reverses the frame with it. Every term here is already in registers.
    vec3 tDir = photon_safe_tangent(seg * (uN - uC), data.Normal);
    data.Tangent = vec4(tDir, photon_handedness(data.Normal, tDir, avg * (iSegV.x - iSegV.y)));

#elif defined(ARA_TRAIL_INSTANCE)

    // camera-relative flat ribbon; the per-point frames (offset = bitangent * thickness, normal)
    // are CPU-computed — the expansion is a pure lerp. Light is hardcoded FULL_BRIGHT like the
    // CPU path.
    int c = iSeg;
    vec4 t0C = texelFetch(PhotonPoints, c * 4);           // xyz = pos, w = u (vCoord)
    vec4 t0N = texelFetch(PhotonPoints, (c + 1) * 4);
    vec4 t1C = texelFetch(PhotonPoints, c * 4 + 1);       // xyz = offset, w = how far the + side reaches
    vec4 t1N = texelFetch(PhotonPoints, (c + 1) * 4 + 1);
    vec4 t2C = texelFetch(PhotonPoints, c * 4 + 2);       // xyz = normal, w = how far the - side reaches
    vec4 t2N = texelFetch(PhotonPoints, (c + 1) * 4 + 2);
    vec3 off = mix(t1C.xyz, t1N.xyz, aPos.x);
    // below 1 on the inside of a turn too sharp for the width, so the ribbon closes up there instead of folding
    float reach = aPos.y > 0.0 ? mix(t1C.w, t1N.w, aPos.x) : mix(t2C.w, t2N.w, aPos.x);
    data.Position = mix(t0C.xyz, t0N.xyz, aPos.x) + off * (aPos.y * reach);
    // raw mix — the CPU path never renormalizes after the renderMatrix transform
    data.Normal = mix(t2C.xyz, t2N.xyz, aPos.x);
    // u runs along the ribbon (t0C.w -> t0N.w), v across it along the CPU-computed offset
    vec3 tDir = photon_safe_tangent((t0N.xyz - t0C.xyz) * (t0N.w - t0C.w), data.Normal);
    data.Tangent = vec4(tDir, photon_handedness(data.Normal, tDir, off * (iSegV.x - iSegV.y)));
    data.Color = mix(texelFetch(PhotonPoints, c * 4 + 3), texelFetch(PhotonPoints, (c + 1) * 4 + 3), aPos.x);
    // +side (+1) uses vA (iSegV.x), -side (-1) uses vB (iSegV.y), cut about the middle with a side that closes up
    float uvReach = mix(1.0, reach, iSegV.z);
    data.UV = vec2(mix(t0C.w, t0N.w, aPos.x), mix(iSegV.y, iSegV.x, aPos.y * uvReach * 0.5 + 0.5));
    data.LightUV = ivec2(240, 240);                       // LightTexture.FULL_BRIGHT

#elif defined(ARA_TRAIL_TUBE_INSTANCE)

    // ring offset = (sx * bitangent + sy * tangent) * thickness — tangent stays UNNORMALIZED and
    // the vertex normal is the UNNORMALIZED scaled offset, both mirroring the CPU path exactly.
    int c = iSeg;
    vec4 t0C = texelFetch(PhotonPoints, c * 4);           // xyz = pos, w = thickness
    vec4 t0N = texelFetch(PhotonPoints, (c + 1) * 4);
    vec4 t1C = texelFetch(PhotonPoints, c * 4 + 1);       // xyz = bitangent, w = vCoord
    vec4 t1N = texelFetch(PhotonPoints, (c + 1) * 4 + 1);
    vec3 secBitangent = mix(t1C.xyz, t1N.xyz, aPos.x);
    vec3 secTangent = mix(texelFetch(PhotonPoints, c * 4 + 2).xyz,
                          texelFetch(PhotonPoints, (c + 1) * 4 + 2).xyz, aPos.x);
    vec3 off = (aPos.y * secBitangent + aPos.z * secTangent) * mix(t0C.w, t0N.w, aPos.x);
    data.Position = mix(t0C.xyz, t0N.xyz, aPos.x) + off;
    data.Normal = off;
    // NOTE the swap versus the flat ribbon: here u goes AROUND the ring (aPos.w) and v runs along the
    // curve. (aPos.y, aPos.z) IS this vertex's position on the section polygon, so travelling around the
    // ring is that point rotated 90 degrees in the section basis — exact for the default circular
    // section, correctly signed for any counter-clockwise one, and off the same two texels `off` uses.
    vec3 tDir = photon_safe_tangent(-aPos.z * secBitangent + aPos.y * secTangent, data.Normal);
    data.Tangent = vec4(tDir, photon_handedness(data.Normal, tDir,
                                                (t0N.xyz - t0C.xyz) * (t1N.w - t1C.w)));
    data.Color = mix(texelFetch(PhotonPoints, c * 4 + 3), texelFetch(PhotonPoints, (c + 1) * 4 + 3), aPos.x);
    data.UV = vec2(aPos.w, mix(t1C.w, t1N.w, aPos.x));
    data.LightUV = ivec2(240, 240);                       // LightTexture.FULL_BRIGHT

#elif defined(RIBBON_SHAPE_INSTANCE)

    int c = iSeg.x * 5;
    vec4 pC = texelFetch(PhotonPoints, c);
    vec4 pN = texelFetch(PhotonPoints, c + 5);
    vec4 side = mix(texelFetch(PhotonPoints, c + 1), texelFetch(PhotonPoints, c + 6), aPos.x);
    vec4 up = mix(texelFetch(PhotonPoints, c + 2), texelFetch(PhotonPoints, c + 7), aPos.x);
    float uC = texelFetch(PhotonPoints, c + 4).x;
    float uN = texelFetch(PhotonPoints, c + 9).x;
    // below 1 on the inside of a turn too sharp for the width, so a flat section closes up there instead of folding
    float reach = aPos.y > 0.0 ? side.w : up.w;
    vec4 at = mix(pC, pN, aPos.x);
    data.Position = at.xyz + (side.xyz * (aPos.y * reach) + up.xyz * aPos.z) * at.w;
    vec3 face = side.xyz * aNormal.x + up.xyz * aNormal.y;
    data.Normal = dot(face, face) > 1.0e-30 ? normalize(face) : vec3(0.0, 1.0, 0.0);
    data.Color = mix(texelFetch(PhotonPoints, c + 3), texelFetch(PhotonPoints, c + 8), aPos.x);
    data.UV = vec2(mix(uC, uN, aPos.x), mix(0.5, aPos.w, reach));
    data.LightUV = ivec2(iSeg.y & 0xFFFF, (iSeg.y >> 16) & 0xFFFF);
    vec3 tDir = photon_safe_tangent((pN.xyz - pC.xyz) * (uN - uC), data.Normal);
    // v runs the way that is a quarter turn on from the normal, for the rim of a tube and for a plane alike
    data.Tangent = vec4(tDir, photon_handedness(data.Normal, tDir, up.xyz * aNormal.x - side.xyz * aNormal.y));

#elif defined(SURFACE_INSTANCE)

    int c = PHOTON_RECORD_INDEX;
    ivec2 at = ivec2(c % iCell.y, c / iCell.y);
    int left = at.x > 0 ? c - 1 : c, right = at.x < iCell.y - 1 ? c + 1 : c;
    int above = at.y > 0 ? c - iCell.y : c, below = at.y < abs(iCell.z) - 1 ? c + iCell.y : c;
    vec4 here = texelFetch(PhotonPoints, c * 3);
    data.Position = here.xyz;
    data.Color = texelFetch(PhotonPoints, c * 3 + 1);
    data.UV = texelFetch(PhotonPoints, c * 3 + 2).xy;
    int light = int(here.w + 0.5);
    data.LightUV = ivec2(light & 0xFFFF, (light >> 16) & 0xFFFF);
    vec3 across = texelFetch(PhotonPoints, right * 3).xyz - texelFetch(PhotonPoints, left * 3).xyz;
    vec3 down = texelFetch(PhotonPoints, below * 3).xyz - texelFetch(PhotonPoints, above * 3).xyz;
    vec3 face = cross(down, across) * (iCell.z < 0 ? -1.0 : 1.0);
    data.Normal = dot(face, face) > 1.0e-30 ? normalize(face) : vec3(0.0, 1.0, 0.0);
    // which of the two ways u and v run along
    vec2 uvAcross = texelFetch(PhotonPoints, right * 3 + 2).xy - texelFetch(PhotonPoints, left * 3 + 2).xy;
    vec2 uvDown = texelFetch(PhotonPoints, below * 3 + 2).xy - texelFetch(PhotonPoints, above * 3 + 2).xy;
    vec3 tDir = photon_safe_tangent(across * uvAcross.x + down * uvDown.x, data.Normal);
    data.Tangent = vec4(tDir, photon_handedness(data.Normal, tDir, across * uvAcross.y + down * uvDown.y));

#elif defined(BEAM_INSTANCE)

    vec3 beamDir = iEnd - iStart.xyz;
    // toO = start - cameraPos = start (camera at origin)
    vec3 beamN = normalize(cross(iStart.xyz, beamDir)) * iStart.w;
    data.Position = mix(iStart.xyz, iEnd, aPos.x) + beamN * aPos.y;
    data.Color = iColor;
    // -n side (-1) uses v0 (iUV.y), +n side (+1) uses v1 (iUV.w)
    data.UV = vec2(mix(iUV.x, iUV.z, aPos.x), mix(iUV.y, iUV.w, aPos.y * 0.5 + 0.5));
    data.LightUV = ivec2(iLight & 0xFFFF, (iLight >> 16) & 0xFFFF);
    data.Normal = normalize(cross(beamDir, beamN));
    // u runs start -> end along the beam, v across its width along beamN; both scaled by their own uv
    // delta so a reversed (uv-scrolled) frame reverses the tangent frame with it
    vec3 tDir = photon_safe_tangent(beamDir * (iUV.z - iUV.x), data.Normal);
    data.Tangent = vec4(tDir, photon_handedness(data.Normal, tDir, beamN * (iUV.w - iUV.y)));

#else

    data.Position = Position;
    data.Color = Color;
    data.UV = UV0;
    data.LightUV = UV2;
    data.Normal = Normal;
    data.Tangent = PHOTON_NO_TANGENT; // DefaultVertexFormat.BLOCK has no tangent element

#endif

    // Paths with no meaningful object space (CPU quads, trails, beams) degenerate object -> world.
#if !defined(PARTICLE_INSTANCE) && !defined(PARTICLE_MODEL_INSTANCE)
    data.ObjectPosition = data.Position;
    data.ObjectNormal = data.Normal;
    data.ObjectTangent = data.Tangent;
#endif

    return data;
}

// ---------------------------------------------------------------------------
// object <-> (camera-relative) world matrices.
//
// Photon has NO per-draw model matrix: getParticleData() already yields camera-relative WORLD vertices,
// so this pipeline's ModelViewMat is the VIEW matrix. The object->world transform lives in the
// per-instance GPU expansion (quatToMat(iRot) / iScale / iPos / iSize) instead. These accessors expose
// that expansion as an affine matrix pair so the shadergraph's object-space seams
// (PhotonShaderCompiler.objectToViewMatrix/viewToObjectMatrix, read by the Transform and View Direction
// nodes) can mean the mesh's own local space -- the same thing ParticleData.ObjectPosition/ObjectNormal
// and the Position/Normal nodes' "Object" outputs mean. MIRRORED FROM the getParticleData() expansions
// above (keep in lockstep).
//
// Paths with no meaningful object space (CPU quads, trails, beams) return identity, matching the
// object -> world degeneration getParticleData() applies there.
//
// Deliberately functions rather than ParticleData fields: a graph that never converts spaces must not
// pay for the matrix build (and its inverse) on every vertex.
// ---------------------------------------------------------------------------

/** Per-component reciprocal that collapses a degenerate (zero) axis to 0 rather than propagating inf/NaN
 *  -- a zero scale/size is a legitimate particle state (spawn/despawn keyframes). */
vec3 photon_safeRcp(vec3 v) {
    bvec3 ok = greaterThan(abs(v), vec3(1e-6));
    return vec3(ok.x ? 1.0 / v.x : 0.0, ok.y ? 1.0 / v.y : 0.0, ok.z ? 1.0 / v.z : 0.0);
}

/** object -> camera-relative world (affine). */
mat4 photon_objectToWorld() {
#if defined(PARTICLE_INSTANCE)
    // world = iScale * (quatToMat(iRot) * vec3(aPos.xy * iSize, aPos.z)) + iPos
    //       = diag(iScale) . R . diag(iSize.x, iSize.y, 1) . aPos + iPos
    // NOTE the asymmetry: iSize applies BEFORE the rotation, iScale AFTER (mirrors getParticleData()).
    // M . diag(d) scales COLUMN i by d[i]; diag(s) . M scales every column componentwise by s.
    mat3 R = quatToMat(iRot);
    mat3 L = photon_explicitAxes() ? photon_axesBasis()
            : mat3(R[0] * iSize.x * iScale, R[1] * iSize.y * iScale, R[2] * iScale);
    return mat4(vec4(L[0], 0.0), vec4(L[1], 0.0), vec4(L[2], 0.0), vec4(iPos, 1.0));
#elif defined(PARTICLE_MODEL_INSTANCE)
    // world = quatToMat(iRot) * (aPos * iScale) + iPos = R . diag(iScale) . aPos + iPos
    mat3 R = quatToMat(iRot);
    mat3 L = mat3(R[0] * iScale.x, R[1] * iScale.y, R[2] * iScale.z);
    return mat4(vec4(L[0], 0.0), vec4(L[1], 0.0), vec4(L[2], 0.0), vec4(iPos, 1.0));
#else
    return mat4(1.0);
#endif
}

/** camera-relative world -> object (the exact inverse of photon_objectToWorld()). The rotation is a unit
 *  quaternion on every path that writes iRot (JOML, normalized on the CPU), so transpose == inverse. */
mat4 photon_worldToObject() {
#if defined(PARTICLE_INSTANCE)
    // L = diag(iScale) . R . diag(size)  ->  L^-1 = diag(1/size) . R^T . diag(1/iScale)
    mat3 Rt = transpose(quatToMat(iRot));
    vec3 rs = photon_safeRcp(iScale);
    vec3 rz = photon_safeRcp(vec3(iSize, 1.0));
    mat3 Li = mat3(Rt[0] * rs.x * rz, Rt[1] * rs.y * rz, Rt[2] * rs.z * rz);
    if (photon_explicitAxes()) {
        mat3 basis = photon_axesBasis();
        Li = abs(determinant(basis)) > 1e-12 ? inverse(basis) : mat3(0.0);
    }
    return mat4(vec4(Li[0], 0.0), vec4(Li[1], 0.0), vec4(Li[2], 0.0), vec4(-(Li * iPos), 1.0));
#elif defined(PARTICLE_MODEL_INSTANCE)
    // L = R . diag(iScale)  ->  L^-1 = diag(1/iScale) . R^T
    mat3 Rt = transpose(quatToMat(iRot));
    vec3 rs = photon_safeRcp(iScale);
    mat3 Li = mat3(Rt[0] * rs, Rt[1] * rs, Rt[2] * rs);
    return mat4(vec4(Li[0], 0.0), vec4(Li[1], 0.0), vec4(Li[2], 0.0), vec4(-(Li * iPos), 1.0));
#else
    return mat4(1.0);
#endif
}

// ---------------------------------------------------------------------------
// additional GPU data accessors — MIRRORED FROM PhotonGpuChannels packing (keep in lockstep).
// Instanced variants pull the packed record from the PhotonData buffer texture by gl_InstanceID, the
// CPU tile path with PHOTON_CPU_DATA by gl_VertexID (VERTEX STAGE ONLY — the shadergraph routes these
// through a varying). Channels a variant doesn't support, and the plain CPU path, read 0.
// ---------------------------------------------------------------------------
#if defined(PARTICLE_INSTANCE) || defined(PARTICLE_MODEL_INSTANCE) || defined(TRAIL_INSTANCE) \
 || defined(ARA_TRAIL_INSTANCE) || defined(ARA_TRAIL_TUBE_INSTANCE) || defined(RIBBON_SHAPE_INSTANCE) \
 || defined(BEAM_INSTANCE) || defined(SURFACE_INSTANCE) \
 || defined(PHOTON_CPU_DATA)
#define PHOTON_DATA_SLOT(slot) texelFetch(PhotonData, PHOTON_RECORD_INDEX * PHOTON_DATA_TEXELS + (slot))
#endif

#if defined(PARTICLE_INSTANCE) || defined(PARTICLE_MODEL_INSTANCE) || defined(SURFACE_INSTANCE) || defined(PHOTON_CPU_DATA)

float photon_data_random()          { return PHOTON_DATA_SLOT(0).x; }
float photon_data_t()               { return PHOTON_DATA_SLOT(0).y; }
float photon_data_age()             { return PHOTON_DATA_SLOT(0).z; }
float photon_data_lifetime()        { return PHOTON_DATA_SLOT(0).w; }
vec3  photon_data_position()        { return PHOTON_DATA_SLOT(1).xyz; }
float photon_data_isCollided()      { return PHOTON_DATA_SLOT(1).w; }
vec3  photon_data_velocity()        { return PHOTON_DATA_SLOT(2).xyz; }
float photon_data_emitter_t()       { return PHOTON_DATA_SLOT(2).w; }
float photon_data_emitter_age()     { return PHOTON_DATA_SLOT(3).x; }
vec3  photon_data_emitter_position(){ return PHOTON_DATA_SLOT(3).yzw; }
vec3  photon_data_emitter_velocity(){ return PHOTON_DATA_SLOT(4).xyz; }
float photon_data_point_t()         { return 0.0; }
float photon_data_point_life()      { return 0.0; }
vec3  photon_data_beam_direction()  { return vec3(0.0); }
float photon_data_beam_length()     { return 0.0; }
float photon_data_uv_blend()        { return PHOTON_DATA_SLOT(4).w; }
vec4  photon_data_uv_frame()        { return PHOTON_DATA_SLOT(5); }
vec4  photon_data_uv_frame_next()   { return PHOTON_DATA_SLOT(6); }
vec3  photon_data_world_position()  { return PHOTON_DATA_SLOT(7).xyz; }
vec3  photon_data_size()            { return PHOTON_DATA_SLOT(8).xyz; }
vec4  photon_data_rotation()        { return PHOTON_DATA_SLOT(9); }
vec4  photon_data_emitter_rotation(){ return PHOTON_DATA_SLOT(10); }
vec3  photon_data_camera_relative_position() { return PHOTON_DATA_SLOT(11).xyz; }

#elif defined(TRAIL_INSTANCE) || defined(ARA_TRAIL_INSTANCE) || defined(ARA_TRAIL_TUBE_INSTANCE) || defined(RIBBON_SHAPE_INSTANCE)

float photon_data_random()          { return PHOTON_DATA_SLOT(0).x; }
float photon_data_t()               { return PHOTON_DATA_SLOT(0).y; }
float photon_data_age()             { return 0.0; }
float photon_data_lifetime()        { return 0.0; }
vec3  photon_data_position()        { return vec3(0.0); }
float photon_data_isCollided()      { return 0.0; }
vec3  photon_data_velocity()        { return vec3(0.0); }
float photon_data_emitter_t()       { return PHOTON_DATA_SLOT(0).z; }
float photon_data_emitter_age()     { return PHOTON_DATA_SLOT(0).w; }
vec3  photon_data_emitter_position(){ return PHOTON_DATA_SLOT(1).xyz; }
vec3  photon_data_emitter_velocity(){ return PHOTON_DATA_SLOT(2).xyz; }
// per-point channels: (value at curr, value at next) mixed by the corner
float photon_data_point_t()         { return mix(PHOTON_DATA_SLOT(3).x, PHOTON_DATA_SLOT(3).y, aPos.x); }
float photon_data_point_life()      { return mix(PHOTON_DATA_SLOT(3).z, PHOTON_DATA_SLOT(3).w, aPos.x); }
vec3  photon_data_beam_direction()  { return vec3(0.0); }
float photon_data_beam_length()     { return 0.0; }
float photon_data_uv_blend()        { return 0.0; }
vec4  photon_data_uv_frame()        { return vec4(0.0, 0.0, 1.0, 1.0); }
vec4  photon_data_uv_frame_next()   { return vec4(0.0, 0.0, 1.0, 1.0); }
vec3  photon_data_world_position()  { return vec3(0.0); }
vec3  photon_data_size()            { return vec3(0.0); }
vec4  photon_data_rotation()        { return vec4(0.0, 0.0, 0.0, 1.0); }
vec4  photon_data_emitter_rotation(){ return vec4(0.0, 0.0, 0.0, 1.0); }
vec3  photon_data_camera_relative_position() { return vec3(0.0); }

#elif defined(BEAM_INSTANCE)

float photon_data_random()          { return PHOTON_DATA_SLOT(0).x; }
float photon_data_t()               { return PHOTON_DATA_SLOT(0).y; }
float photon_data_age()             { return 0.0; }
float photon_data_lifetime()        { return 0.0; }
vec3  photon_data_position()        { return vec3(0.0); }
float photon_data_isCollided()      { return 0.0; }
vec3  photon_data_velocity()        { return vec3(0.0); }
float photon_data_emitter_t()       { return PHOTON_DATA_SLOT(0).z; }
float photon_data_emitter_age()     { return PHOTON_DATA_SLOT(0).w; }
vec3  photon_data_emitter_position(){ return PHOTON_DATA_SLOT(1).xyz; }
vec3  photon_data_emitter_velocity(){ return PHOTON_DATA_SLOT(2).xyz; }
float photon_data_point_t()         { return 0.0; }
float photon_data_point_life()      { return 0.0; }
// derived from the base beam attributes, nothing uploaded
vec3  photon_data_beam_direction()  { return iEnd - iStart.xyz; }
float photon_data_beam_length()     { return length(iEnd - iStart.xyz); }
float photon_data_uv_blend()        { return 0.0; }
vec4  photon_data_uv_frame()        { return vec4(0.0, 0.0, 1.0, 1.0); }
vec4  photon_data_uv_frame_next()   { return vec4(0.0, 0.0, 1.0, 1.0); }
vec3  photon_data_world_position()  { return vec3(0.0); }
vec3  photon_data_size()            { return vec3(0.0); }
vec4  photon_data_rotation()        { return vec4(0.0, 0.0, 0.0, 1.0); }
vec4  photon_data_emitter_rotation(){ return vec4(0.0, 0.0, 0.0, 1.0); }
vec3  photon_data_camera_relative_position() { return vec3(0.0); }

#else

float photon_data_random()          { return 0.0; }
float photon_data_t()               { return 0.0; }
float photon_data_age()             { return 0.0; }
float photon_data_lifetime()        { return 0.0; }
vec3  photon_data_position()        { return vec3(0.0); }
float photon_data_isCollided()      { return 0.0; }
vec3  photon_data_velocity()        { return vec3(0.0); }
float photon_data_emitter_t()       { return 0.0; }
float photon_data_emitter_age()     { return 0.0; }
vec3  photon_data_emitter_position(){ return vec3(0.0); }
vec3  photon_data_emitter_velocity(){ return vec3(0.0); }
float photon_data_point_t()         { return 0.0; }
float photon_data_point_life()      { return 0.0; }
vec3  photon_data_beam_direction()  { return vec3(0.0); }
float photon_data_beam_length()     { return 0.0; }
float photon_data_uv_blend()        { return 0.0; }
vec4  photon_data_uv_frame()        { return vec4(0.0, 0.0, 1.0, 1.0); }
vec4  photon_data_uv_frame_next()   { return vec4(0.0, 0.0, 1.0, 1.0); }
vec3  photon_data_world_position()  { return vec3(0.0); }
vec3  photon_data_size()            { return vec3(0.0); }
vec4  photon_data_rotation()        { return vec4(0.0, 0.0, 0.0, 1.0); }
vec4  photon_data_emitter_rotation(){ return vec4(0.0, 0.0, 0.0, 1.0); }
vec3  photon_data_camera_relative_position() { return vec3(0.0); }

#endif

// The next texture-sheet frame at this vertex. When the sheet does not drive UV0 (bit 0 of
// PhotonUvAnimMask clear) UV0 is the plain uv, and so is its "next frame".
#if defined(PARTICLE_INSTANCE) || defined(PHOTON_CPU_DATA)
// Where this vertex sits inside the current frame, carried over to the next one. Read back from the uv
// rather than the corner, so a quad whose u runs backwards (Unity's stretched billboard) keeps doing so.
vec2 photon_frame_to_next(vec2 uv) {
    vec4 cur = PHOTON_DATA_SLOT(5);
    vec4 nxt = PHOTON_DATA_SLOT(6);
    vec2 span = cur.zw - cur.xy;
    vec2 localUv = vec2(
        abs(span.x) > 1e-6 ? (uv.x - cur.x) / span.x : uv.x,
        abs(span.y) > 1e-6 ? (uv.y - cur.y) / span.y : uv.y
    );
    return mix(nxt.xy, nxt.zw, localUv);
}
#endif
#if defined(PARTICLE_INSTANCE)
vec2 photon_next_uv() {
    vec2 uv = mix(iUV.xy, iUV.zw, aPos.xy * 0.5 + 0.5);
    return (PhotonUvAnimMask & 1) == 0 ? uv : photon_frame_to_next(uv);
}
#elif defined(PARTICLE_MODEL_INSTANCE)
vec2 photon_next_uv() {
    if ((PhotonUvAnimMask & 1) == 0) return aUV.xy;
    vec4 nxt = PHOTON_DATA_SLOT(6);
    return mix(nxt.xy, nxt.zw, aUV.xy);
}
#elif defined(PHOTON_CPU_DATA)
vec2 photon_next_uv() {
    return (PhotonUvAnimMask & 1) == 0 ? UV0 : photon_frame_to_next(UV0);
}
#else
// no texture sheet on these paths: the next frame is the vertex's own uv
vec2 photon_next_uv() { return getParticleData().UV; }
#endif

// ---------------------------------------------------------------------------
// user custom data accessor — one vec4 per stream, pulled from PhotonCustomData by the record index
// with a config-independent constant stride (PHOTON_CUSTOM_TEXELS). Streams beyond what the emitter
// defines and the plain CPU path read vec4(0). (VERTEX STAGE ONLY — the shadergraph routes it through
// a varying.)
// ---------------------------------------------------------------------------
#if defined(PARTICLE_INSTANCE) || defined(PARTICLE_MODEL_INSTANCE) || defined(TRAIL_INSTANCE) \
 || defined(ARA_TRAIL_INSTANCE) || defined(ARA_TRAIL_TUBE_INSTANCE) || defined(RIBBON_SHAPE_INSTANCE) \
 || defined(BEAM_INSTANCE) || defined(SURFACE_INSTANCE) \
 || defined(PHOTON_CPU_DATA)
vec4 photon_custom_data(int i) {
    return (i < 0 || i >= PHOTON_CUSTOM_TEXELS) ? vec4(0.0)
        : texelFetch(PhotonCustomData, PHOTON_RECORD_INDEX * PHOTON_CUSTOM_TEXELS + i);
}
#else
vec4 photon_custom_data(int i) { return vec4(0.0); }
#endif

#ifdef PARTICLE_MODEL_INSTANCE
vec2 photon_remap_mesh_uv(vec2 uv, int bit) {
    if ((PhotonUvAnimMask & bit) != 0) {
        vec4 uvRect = PHOTON_DATA_SLOT(5);
        return mix(uvRect.xy, uvRect.zw, uv);
    }
    return uv;
}
vec4 photon_mesh_color() {
    return PhotonHasMeshAttr != 0 ? texelFetch(PhotonMeshAttr, gl_VertexID * 3) : vec4(1.0);
}
vec2 photon_mesh_uv1() {
    vec2 raw = PhotonHasMeshAttr != 0 ? texelFetch(PhotonMeshAttr, gl_VertexID * 3 + 1).xy : vec2(0.0);
    return photon_remap_mesh_uv(raw, 2);
}
vec2 photon_mesh_uv2() {
    vec2 raw = PhotonHasMeshAttr != 0 ? texelFetch(PhotonMeshAttr, gl_VertexID * 3 + 1).zw : vec2(0.0);
    return photon_remap_mesh_uv(raw, 4);
}
vec2 photon_mesh_uv3() {
    vec2 raw = PhotonHasMeshAttr != 0 ? texelFetch(PhotonMeshAttr, gl_VertexID * 3 + 2).xy : vec2(0.0);
    return photon_remap_mesh_uv(raw, 8);
}
#else
vec4 photon_mesh_color() { return vec4(1.0); }
vec2 photon_mesh_uv1() { return vec2(0.0); }
vec2 photon_mesh_uv2() { return vec2(0.0); }
vec2 photon_mesh_uv3() { return vec2(0.0); }
#endif
