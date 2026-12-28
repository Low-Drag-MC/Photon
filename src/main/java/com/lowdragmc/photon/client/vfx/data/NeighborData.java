package com.lowdragmc.photon.client.vfx.data;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.ComputeCompileException;
import com.lowdragmc.photon.client.gpu.ComputePipeline;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.ShaderSource;
import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * The other particles of the system, found by where they are. In {@code vfx/neighbors.glsl} there is what
 * {@code pd_<name>Around} and {@code pd_<name>Push} tell about them. Places are in simulation space, as everything was
 * when the stage began; it only works while particles are updated.
 *
 * @param radius how far is looked, if that is known; the grid then fits from the start. Two radii are two grids.
 */
public record NeighborData(float radius) implements VFXData {
    private static final int HEADER = 16;
    private static final int RECORD = 32;
    private static final int MOST_BUCKETS = 1 << 20;
    private static final Std140Layout SETTINGS = new Std140Layout().add("shift", GlslType.VEC3).add("firstCell", GlslType.FLOAT)
            .add("tableSize", GlslType.INT).add("capacity", GlslType.INT).add("stride", GlslType.INT).add("positionAt", GlslType.INT)
            .add("velocityAt", GlslType.INT).add("sizeAt", GlslType.INT).add("massAt", GlslType.INT);

    private record Kernels(ComputePipeline clear, ComputePipeline fill) {
        @Nullable
        private static Kernels instance;

        private static Kernels get(GpuDevice device) {
            if (instance == null) {
                try {
                    instance = new Kernels(kernel(device, "CROWD_CLEAR"), kernel(device, "CROWD_FILL"));
                } catch (ComputeCompileException e) {
                    throw new IllegalStateException("The kernels that find neighbours do not build", e);
                }
            }
            return instance;
        }

        private static void drop() {
            if (instance == null) return;
            instance.clear.close();
            instance.fill.close();
            instance = null;
        }

        private static ComputePipeline kernel(GpuDevice device, String part) throws ComputeCompileException {
            return device.createPipeline(part, ShaderSource.kernel(Photon.id("vfx_neighbors"), part));
        }
    }

    private static final class Grid implements AutoCloseable {
        private final int buckets;
        private final GpuBuffer buffer;
        private boolean used;

        private Grid(int capacity) {
            buckets = Math.min(Integer.highestOneBit(Math.max(capacity - 1, 63)) * 2, MOST_BUCKETS);
            buffer = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx neighbours", HEADER + buckets * 4L + capacity * (long) RECORD);
        }

        @Override
        public void close() {
            buffer.close();
        }
    }

    /** Its shader file may be another one now. */
    public static void reload() {
        Kernels.drop();
    }

    public String name() {
        return "crowd" + Integer.toUnsignedString(Float.hashCode(radius), 36);
    }

    @Override
    public int storages() {
        return 1;
    }

    @Override
    public int preparations() {
        return 2;
    }

    @Override
    public String declare(Slots slots) {
        return """
                #moj_import <photon:vfx/neighbors.glsl>
                layout(std430, binding = @binding) buffer PD_@name {
                    float pd_@nameCell;
                    uint pd_@nameWanted;
                    uint pd_@nameBuckets;
                    uint pd_@nameLargest;
                    uint pd_@name[];
                };
                vec3 pd_@nameVec(uint at) {
                    return uintBitsToFloat(uvec3(pd_@name[at], pd_@name[at + 1u], pd_@name[at + 2u]));
                }
                // the next grid is made for it; most particles only have to look
                void pd_@nameWant(float radius) {
                    uint bits = floatBitsToUint(max(radius, 0.0));
                    if (bits > pd_@nameWanted) atomicMax(pd_@nameWanted, bits);
                }
                PD_Crowd pd_@nameAround(vec3 p, float radius, uint self, int most) {
                    PD_Crowd crowd = PD_Crowd(0, vec3(0.0), vec3(0.0), vec3(0.0), p, radius);
                    pd_@nameWant(radius);
                    ivec3 lo = ivec3(floor((p - radius) / pd_@nameCell));
                    // a radius that has just grown a lot sees less for one step
                    ivec3 hi = min(ivec3(floor((p + radius) / pd_@nameCell)), lo + 4);
                    int looks = most * 8;
                    PD_Cells cells = pd_cells(lo, hi, ivec3(floor(p / pd_@nameCell)), self);
                    for (int c = 0; c < cells.count; c++) {
                        ivec3 cell = pd_cell(cells, c);
                        uint i = pd_@name[pd_bucket(cell, pd_@nameBuckets)];
                        while (i != PD_NOBODY && looks > 0 && crowd.count < most) {
                            looks--;
                            uint at = pd_@nameBuckets + i * PD_CROWD_WORDS;
                            vec3 other = pd_@nameVec(at);
                            vec3 way = p - other;
                            float distance = length(way);
                            // cells share lists: one of another cell would be met twice
                            if (i != self && distance <= radius && ivec3(floor(other / pd_@nameCell)) == cell) {
                                crowd.count++;
                                crowd.positions += way;
                                crowd.velocities += pd_@nameVec(at + 4u);
                                crowd.away += pd_apart(way, distance, self, i) * (1.0 - distance / max(radius, 1e-9));
                                if (distance <= crowd.distance) {
                                    crowd.distance = distance;
                                    crowd.nearest = other;
                                }
                            }
                            i = pd_@name[at + 3u];
                        }
                    }
                    // summed up from here, where the numbers are small
                    crowd.positions = p * float(crowd.count) - crowd.positions;
                    return crowd;
                }
                PD_Push pd_@namePush(vec3 p, vec3 v, float radius, float mass, float bounce, uint self, int most) {
                    PD_Push push = PD_Push(vec3(0.0), vec3(0.0), 0);
                    float reach = radius + uintBitsToFloat(pd_@nameLargest);
                    pd_@nameWant(reach);
                    ivec3 lo = ivec3(floor((p - reach) / pd_@nameCell));
                    ivec3 hi = min(ivec3(floor((p + reach) / pd_@nameCell)), lo + 4);
                    int looks = most * 8;
                    PD_Cells cells = pd_cells(lo, hi, ivec3(floor(p / pd_@nameCell)), self);
                    for (int c = 0; c < cells.count; c++) {
                        ivec3 cell = pd_cell(cells, c);
                        uint i = pd_@name[pd_bucket(cell, pd_@nameBuckets)];
                        while (i != PD_NOBODY && looks > 0 && push.count < most) {
                            looks--;
                            uint at = pd_@nameBuckets + i * PD_CROWD_WORDS;
                            vec3 other = pd_@nameVec(at);
                            vec2 body = unpackHalf2x16(pd_@name[at + 7u]);
                            vec3 way = p - other;
                            float distance = length(way);
                            float overlap = radius + body.x - distance;
                            if (i != self && overlap > 0.0 && ivec3(floor(other / pd_@nameCell)) == cell) {
                                vec3 normal = pd_apart(way, distance, self, i);
                                float share = body.y / max(body.y + mass, 1e-6);
                                push.count++;
                                push.move += normal * overlap * share;
                                push.kick += normal * max(-dot(v - pd_@nameVec(at + 4u), normal), 0.0) * (1.0 + bounce) * share;
                            }
                            i = pd_@name[at + 3u];
                        }
                    }
                    // each knows of the others only what they were: all of it at once would be too much
                    float part = min(1.0, 1.5 / float(max(push.count, 1)));
                    push.move *= part;
                    push.kick *= part;
                    return push;
                }
                """.replace("@binding", "" + slots.storage()).replace("@name", name());
    }

    private Grid grid(VFXDataContext context) {
        return context.system().extra(this, () -> new Grid(context.system().program().system().capacity()));
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        var grid = grid(context);
        var kernels = Kernels.get(Objects.requireNonNull(GpuDevice.get()));
        var system = context.system();
        var compiled = system.program().system();
        var layout = compiled.layout();
        if (!grid.used) commands.fill(grid.buffer.slice(0, HEADER), 0);
        grid.used = true;
        var settings = commands.uniforms(SETTINGS.size(), (buffer, base) -> {
            var shift = context.shift();
            if (compiled.space() == VFXSpace.WORLD) SETTINGS.put(buffer, base, "shift", shift.x, shift.y, shift.z);
            SETTINGS.put(buffer, base, "firstCell", radius > 0 ? radius : 1);
            SETTINGS.putInts(buffer, base, "tableSize", grid.buckets);
            SETTINGS.putInts(buffer, base, "capacity", compiled.capacity());
            SETTINGS.putInts(buffer, base, "stride", layout.stride());
            SETTINGS.putInts(buffer, base, "positionAt", offset(layout, VFXAttributes.POSITION));
            SETTINGS.putInts(buffer, base, "velocityAt", offset(layout, VFXAttributes.VELOCITY));
            SETTINGS.putInts(buffer, base, "sizeAt", offset(layout, VFXAttributes.SIZE));
            SETTINGS.putInts(buffer, base, "massAt", offset(layout, VFXAttributes.MASS));
        });
        if (round == 0) {
            commands.kernel(kernels.clear).storage(0, grid.buffer.all(), GpuAccess.READ_WRITE).uniform(0, settings)
                    .dispatch((grid.buckets + 63) / 64);
        } else {
            commands.kernel(kernels.fill).storage(0, grid.buffer.all(), GpuAccess.READ_WRITE)
                    .storage(1, system.attributes().all(), GpuAccess.READ).storage(2, system.lists().all(), GpuAccess.READ)
                    .storage(3, system.state().all(), GpuAccess.READ).uniform(0, settings).dispatchIndirect(system.groups());
        }
    }

    private static int offset(AttributeLayout layout, VFXAttribute attribute) {
        return layout.has(attribute) ? layout.offset(attribute) : -1;
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        kernel.storage(slots.storage(), grid(context).buffer.all(), GpuAccess.READ_WRITE);
    }
}
