package com.lowdragmc.photon.client.vfx.data.mesh;

import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.data.VFXInput;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.List;

/**
 * The surface of a mesh, in the pose it is in. {@code pd_<name>Surface}, {@code pd_<name>Edge} and
 * {@code pd_<name>Vertex} pick a {@code PD_Surface} of it for three numbers in 0..1 and one of its parts, all for -1.
 *
 * @param space where the picks are when the mesh is that of an entity; any other mesh is where it is put
 * @param across how many texels each way a pick by {@link #TEXEL} takes together
 */
public record MeshSurfaceData(VFXInput mesh, VFXSpace space, int across) implements VFXData {
    public static final String SURFACE = "Surface";
    public static final String EDGE = "Edge";
    public static final String VERTEX = "Vertex";
    /** One after the other for the first number: those of the texture, so there are none without one. */
    public static final String TEXEL = "Texel";
    public static final List<String> PLACES = List.of(SURFACE, EDGE, VERTEX, TEXEL);
    /** The option for {@link #across} of what picks a place. */
    public static final String ACROSS = "texelsAcross";
    private static final int MOST_ACROSS = 16;

    public MeshSurfaceData {
        across = Math.clamp(across, 1, MOST_ACROSS);
    }

    public MeshSurfaceData(VFXInput mesh, VFXSpace space) {
        this(mesh, space, 1);
    }

    public String pick(String place, String numbers, String part) {
        return "pd_" + name() + place + "(" + numbers + ", " + part + ")";
    }

    /** How many faces, edges, vertices or texels there are to pick, as an int. */
    public String count(String place, String part) {
        return "pd_" + name() + "Count(" + part + ", " + PLACES.indexOf(place) + "u)";
    }

    /** The lower corner of the box around it, or the upper one, both without {@link #from}. That of a mesh posed on the GPU is of its rest pose. */
    public String corner(boolean upper) {
        return "pd_" + name() + (upper ? "High" : "Low") + ".xyz";
    }

    /** What all its places count from. Nothing but for a creature in the world. */
    public String from() {
        return "pd_" + name() + "From.xyz";
    }

    /** Blocks squared, when nothing makes it larger. */
    public String area() {
        return "pd_" + name() + "Area";
    }

    public String name() {
        return "mesh" + Integer.toUnsignedString(mesh.hashCode(), 36) + (space == VFXSpace.WORLD ? "w" : "") + (across > 1 ? "x" + across : "");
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
                    uint pd_@nameGeometryAt, pd_@nameAttributesAt, pd_@nameTrianglesAt, pd_@nameEdgesAt, pd_@nameListAt, pd_@nameTilesAt, pd_@nameTexelsAt;
                    float pd_@nameArea, pd_@nameEdgeLength;
                    uint pd_@nameUnused;
                    vec4 pd_@nameLow, pd_@nameHigh, pd_@nameFrom;
                    uint pd_@name[];
                };
                uvec2 pd_@nameRange(int part, uint kind) {
                    uint at = (part < 0 ? 0u : uint(min(part, pd_@nameParts - 1) + 1)) * 8u + kind * 2u;
                    return uvec2(pd_@name[at], pd_@name[at + 1u]);
                }
                int pd_@nameCount(int part, uint kind) {
                    uvec2 range = pd_@nameRange(part, kind);
                    return int(range.y - range.x);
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
                vec3 pd_@nameCorner(uint corner) {
                    uint g = pd_@nameGeometryAt + corner * 6u;
                    return uintBitsToFloat(uvec3(pd_@name[g], pd_@name[g + 1u], pd_@name[g + 2u]));
                }
                vec2 pd_@nameUv(uint corner) {
                    uint a = pd_@nameAttributesAt + corner * 4u;
                    return uintBitsToFloat(uvec2(pd_@name[a], pd_@name[a + 1u]));
                }
                uint pd_@nameTile(uint corner) {
                    return pd_@name[pd_@nameAttributesAt + corner * 4u + 3u];
                }
                vec4 pd_@nameColor(uint tile, vec2 uv) {
                    if (tile == 0u) return vec4(1.0);
                    uint at = pd_@nameTilesAt + (tile - 1u) * 6u;
                    ivec2 size = ivec2(pd_@name[at + 1u] & 0xFFFFu, pd_@name[at + 1u] >> 16u);
                    vec2 from = uintBitsToFloat(uvec2(pd_@name[at + 2u], pd_@name[at + 3u]));
                    vec2 texels = uintBitsToFloat(uvec2(pd_@name[at + 4u], pd_@name[at + 5u]));
                    ivec2 texel = clamp(ivec2(floor((uv - from) * texels)), ivec2(0), size - 1);
                    return unpackUnorm4x8(pd_@name[pd_@name[at] + uint(texel.y * size.x + texel.x)]);
                }
                PD_Surface pd_@nameBlend(uvec3 corners, vec3 weights, out vec4 texel) {
                    PD_Surface surface = PD_NO_SURFACE;
                    surface.there = true;
                    surface.normal = vec3(0.0);
                    surface.color = vec4(0.0);
                    for (int i = 0; i < 3; i++) {
                        uint g = pd_@nameGeometryAt + corners[i] * 6u;
                        uint a = pd_@nameAttributesAt + corners[i] * 4u;
                        surface.position += weights[i] * uintBitsToFloat(uvec3(pd_@name[g], pd_@name[g + 1u], pd_@name[g + 2u]));
                        surface.normal += weights[i] * uintBitsToFloat(uvec3(pd_@name[g + 3u], pd_@name[g + 4u], pd_@name[g + 5u]));
                        surface.uv += weights[i] * uintBitsToFloat(uvec2(pd_@name[a], pd_@name[a + 1u]));
                        surface.color += weights[i] * unpackUnorm4x8(pd_@name[a + 2u]);
                    }
                    surface.normal = pv_direction(surface.normal);
                    uint tile = pd_@nameTile(corners.x);
                    texel = pd_@nameColor(tile, surface.uv);
                    surface.color *= texel;
                    vec2 u = pd_@nameUv(corners.y) - pd_@nameUv(corners.x), v = pd_@nameUv(corners.z) - pd_@nameUv(corners.x);
                    float turned = u.x * v.y - v.x * u.y;
                    if (abs(turned) > 1e-12) {
                        vec3 a = pd_@nameCorner(corners.y) - pd_@nameCorner(corners.x), b = pd_@nameCorner(corners.z) - pd_@nameCorner(corners.x);
                        surface.up = pv_direction((a * v.x - b * u.x) / turned);
                        if (tile != 0u) {
                            uint texels = pd_@nameTilesAt + (tile - 1u) * 6u + 4u;
                            surface.texel = vec2(length(a * v.y - b * u.y), length(a * v.x - b * u.x)) / abs(turned)
                                    / uintBitsToFloat(uvec2(pd_@name[texels], pd_@name[texels + 1u]));
                        }
                    }
                    return surface;
                }
                PD_Surface pd_@nameSurface(vec3 numbers, int part) {
                    uvec2 range = pd_@nameRange(part, 0u);
                    PD_Surface surface = PD_NO_SURFACE;
                    if (range.x >= range.y) return surface;
                    // where the texture is see-through there is no surface: the next place then
                    for (int i = 0; i < 12; i++) {
                        vec3 picked = fract(numbers + vec3(0.8191725, 0.6710436, 0.5497005) * float(i));
                        if (i == 0) picked = numbers;
                        uint at = pd_@nameFind(pd_@nameTrianglesAt, 4u, range, picked.x);
                        float far = sqrt(clamp(picked.y, 0.0, 1.0));
                        vec4 texel;
                        surface = pd_@nameBlend(uvec3(pd_@name[at], pd_@name[at + 1u], pd_@name[at + 2u]),
                                vec3(1.0 - far, far * (1.0 - picked.z), far * picked.z), texel);
                        if (texel.a > 0.1) break;
                    }
                    return surface;
                }
                PD_Surface pd_@nameEdge(vec3 numbers, int part) {
                    uvec2 range = pd_@nameRange(part, 1u);
                    if (range.x >= range.y) return PD_NO_SURFACE;
                    uint at = pd_@nameFind(pd_@nameEdgesAt, 3u, range, numbers.x);
                    vec4 texel;
                    return pd_@nameBlend(uvec3(pd_@name[at], pd_@name[at + 1u], 0u), vec3(1.0 - numbers.x, numbers.x, 0.0), texel);
                }
                PD_Surface pd_@nameVertex(vec3 numbers, int part) {
                    uvec2 range = pd_@nameRange(part, 2u);
                    if (range.x >= range.y) return PD_NO_SURFACE;
                    uint picked = min(range.x + uint(numbers.x * float(range.y - range.x)), range.y - 1u);
                    vec4 texel;
                    return pd_@nameBlend(uvec3(pd_@name[pd_@nameListAt + picked], 0u, 0u), vec3(1.0, 0.0, 0.0), texel);
                }
                PD_Surface pd_@nameTexel(vec3 numbers, int part) {
                    uvec2 range = pd_@nameRange(part, 3u);
                    if (range.x >= range.y) return PD_NO_SURFACE;
                    uint listed = min(range.x + uint(numbers.x * float(range.y - range.x)), range.y - 1u);
                    uint picked = pd_@name[pd_@nameTexelsAt + listed];
                    @size
                    uint at = pd_@nameTrianglesAt + (picked >> 14u) * 4u;
                    uvec3 corners = uvec3(pd_@name[at], pd_@name[at + 1u], pd_@name[at + 2u]);
                    uint tile = pd_@nameTilesAt + (pd_@nameTile(corners.x) - 1u) * 6u;
                    vec2 uv = uintBitsToFloat(uvec2(pd_@name[tile + 2u], pd_@name[tile + 3u]))
                            + (vec2(picked & 127u, picked >> 7u & 127u) + vec2(size) * 0.5) / uintBitsToFloat(uvec2(pd_@name[tile + 4u], pd_@name[tile + 5u]));
                    vec2 from = pd_@nameUv(corners.x), u = pd_@nameUv(corners.y) - from, v = pd_@nameUv(corners.z) - from, way = uv - from;
                    float whole = u.x * v.y - v.x * u.y;
                    float b = (way.x * v.y - v.x * way.y) / whole, c = (u.x * way.y - way.x * u.y) / whole;
                    vec4 texel;
                    PD_Surface surface = pd_@nameBlend(corners, vec3(1.0 - b - c, b, c), texel);
                    surface.there = texel.a > 0.1;
                    @together
                    return surface;
                }
                """.replace("@size", across > 1 ? SIZE : "const ivec2 size = ivec2(1);").replace("@together", across > 1 ? TOGETHER : "")
                .replace("@binding", "" + slots.storage()).replace("@name", name());
    }

    private static final String SIZE = """
            uint wide = pd_@name[pd_@nameTexelsAt + pd_@nameRange(-1, 3u).y + listed];
                    ivec2 size = ivec2(wide & 0xFFu, wide >> 8u);""";
    private static final String TOGETHER = """
            surface.texel *= vec2(size);
                    ivec2 first = ivec2(picked & 127u, picked >> 7u & 127u);
                    int across = int(pd_@name[tile + 1u] & 0xFFFFu);
                    vec4 all = vec4(0.0);
                    for (int i = 0; i < size.x * size.y; i++) {
                        ivec2 one = first + ivec2(i % size.x, i / size.x);
                        vec4 color = unpackUnorm4x8(pd_@name[pd_@name[tile] + uint(one.y * across + one.x)]);
                        if (color.a > 0.1) all += vec4(color.rgb, 1.0);
                    }
                    surface.there = all.a * 2.0 >= float(size.x * size.y);
                    surface.color = vec4(0.0);
                    for (int i = 0; i < 3; i++) {
                        surface.color += vec3(1.0 - b - c, b, c)[i] * unpackUnorm4x8(pd_@name[pd_@nameAttributesAt + corners[i] * 4u + 2u]);
                    }
                    surface.color *= vec4(all.rgb / max(all.a, 1.0), 1.0);""";

    private PosedMesh posed(VFXDataContext context) {
        return context.system().extra(this, () -> new PosedMesh(across));
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        posed(context).update(MeshValue.of(mesh, context.instance()), context, space, commands);
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        kernel.storage(slots.storage(), posed(context).buffer().all(), GpuAccess.READ);
    }
}
