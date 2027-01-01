package com.lowdragmc.photon.client.vfx.liquid;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;

/**
 * The liquid that the particles of a system are, as its latest step left it. {@code pd_<name>Has} is whether a place is
 * where there could be any, {@code pd_<name>At} how it moves there and how full it is, and which way it gets fuller.
 * {@code pd_<name>Spread} is how what is around a place lies there: the way it is thinnest in, or longest, and in w from
 * -1 for a sheet over 0 for a heap to 1 for a thread. All along the world's axes.
 *
 * @param system its place among those of the effect
 */
public record LiquidFlow(int system) implements VFXData {

    public String name() {
        return "liquid" + system;
    }

    @Override
    public int storages() {
        return 1;
    }

    @Override
    public int uniforms() {
        return 1;
    }

    private Std140Layout block() {
        return new Std140Layout().add("pd_" + name() + "Cells", GlslType.MAT4).add("pd_" + name() + "World", GlslType.MAT4)
                .add("pd_" + name() + "Size", GlslType.VEC3).add("pd_" + name() + "Rate", GlslType.FLOAT);
    }

    @Override
    public String declare(Slots slots) {
        return block().declare("PD_" + name(), slots.uniform()) + """
                layout(std430, binding = @nodes) readonly buffer PD_@nameNodes { vec4 pd_@nameNodes[]; };
                bool pd_@nameHas(vec3 world) {
                    if (pd_@nameRate == 0.0) return false;
                    vec3 at = (pd_@nameCells * vec4(world, 1.0)).xyz;
                    return all(greaterThanEqual(at, vec3(1.0))) && all(lessThan(at, pd_@nameSize - 1.0));
                }
                vec4 pd_@nameAt(vec3 world, out vec3 fuller) {
                    fuller = vec3(0.0);
                    if (!pd_@nameHas(world)) return vec4(0.0);
                    vec3 at = (pd_@nameCells * vec4(world, 1.0)).xyz;
                    vec3 off = fract(at) - 0.5;
                    ivec3 first = ivec3(floor(at)) - 1;
                    ivec3 size = ivec3(pd_@nameSize);
                    vec3 shares[3] = vec3[](0.5 * (0.5 - off) * (0.5 - off), 0.75 - off * off, 0.5 * (0.5 + off) * (0.5 + off));
                    vec3 slopes[3] = vec3[](off - 0.5, -2.0 * off, off + 0.5);
                    vec4 sum = vec4(0.0);
                    for (int z = 0; z < 3; z++) for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++) {
                        ivec3 c = first + ivec3(x, y, z);
                        vec4 node = pd_@nameNodes[(c.z * size.y + c.y) * size.x + c.x];
                        vec3 share = vec3(shares[x].x, shares[y].y, shares[z].z);
                        sum += node * (share.x * share.y * share.z);
                        fuller += node.w * vec3(slopes[x].x * share.y * share.z, share.x * slopes[y].y * share.z, share.x * share.y * slopes[z].z);
                    }
                    fuller = pv_direction(mat3(pd_@nameWorld) * fuller) * length(fuller);
                    return vec4(mat3(pd_@nameWorld) * sum.xyz * pd_@nameRate, sum.w);
                }
                vec3 pd_@nameAxis(mat3 m, float length_) {
                    m -= mat3(length_);
                    vec3 a = cross(m[0], m[1]), b = cross(m[1], m[2]), c = cross(m[2], m[0]);
                    float x = dot(a, a), y = dot(b, b), z = dot(c, c);
                    return x >= y && x >= z ? a : y >= z ? b : c;
                }
                vec4 pd_@nameSpread(vec3 world) {
                    if (!pd_@nameHas(world)) return vec4(0.0);
                    vec3 at = (pd_@nameCells * vec4(world, 1.0)).xyz;
                    ivec3 first = ivec3(floor(at)) - 1;
                    ivec3 size = ivec3(pd_@nameSize);
                    float all_ = 0.0;
                    vec3 middle = vec3(0.0), squares = vec3(0.0), products = vec3(0.0);
                    for (int z = 0; z < 3; z++) for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++) {
                        ivec3 c = first + ivec3(x, y, z);
                        float full = min(pd_@nameNodes[(c.z * size.y + c.y) * size.x + c.x].w, 1.0);
                        vec3 off = vec3(x, y, z) - 1.0;
                        all_ += full;
                        middle += full * off;
                        squares += full * off * off;
                        products += full * off * off.yzx;
                    }
                    if (all_ < 1e-5) return vec4(0.0);
                    middle /= all_;
                    squares = squares / all_ - middle * middle;
                    products = products / all_ - middle * middle.yzx;
                    mat3 m = mat3(squares.x, products.x, products.z, products.x, squares.y, products.y, products.z, products.y, squares.z);
                    // the lengths of its axes
                    float mean = (squares.x + squares.y + squares.z) / 3.0;
                    vec3 rest = squares - mean;
                    float wide = sqrt((dot(rest, rest) + 2.0 * dot(products, products)) / 6.0);
                    if (wide < 1e-4 * mean || mean < 1e-5) return vec4(0.0);
                    float turn = acos(clamp(determinant((m - mat3(mean)) / wide) * 0.5, -1.0, 1.0)) / 3.0;
                    float most = mean + 2.0 * wide * cos(turn), least = mean + 2.0 * wide * cos(turn + 2.0943951);
                    float between = 3.0 * mean - most - least;
                    float sheet = (between - least) / most, thread = (most - between) / most;
                    vec3 axis = pd_@nameAxis(m, sheet > thread ? least : most);
                    if (dot(axis, axis) < 1e-14) return vec4(0.0);
                    return vec4(pv_direction(mat3(pd_@nameWorld) * normalize(axis)), sheet > thread ? -sheet : thread);
                }
                """.replace("@nodes", "" + slots.storage()).replace("@name", name());
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        LiquidGrid grid = context.instance().systems().get(system).existing(LiquidGrid.class);
        boolean there = grid != null && grid.holds(context.life());
        var block = block();
        kernel.uniform(slots.uniform(), commands.uniforms(block.size(), (buffer, base) -> {
            if (!there) return;
            var toWorld = grid.place().toWorld(context.localToWorld(), context.origin());
            block.put(buffer, base, "pd_" + name() + "Cells", VFXPose.inverse(toWorld).get(new float[16]));
            block.put(buffer, base, "pd_" + name() + "World", grid.place().velocityToWorld(context.localToWorld()).get(new float[16]));
            block.put(buffer, base, "pd_" + name() + "Size", grid.place().width, grid.place().height, grid.place().depth);
            block.put(buffer, base, "pd_" + name() + "Rate", grid.place().cell / grid.turnTime());
        }));
        if (there) kernel.storage(slots.storage(), grid.nodes().all(), GpuAccess.READ);
    }
}
