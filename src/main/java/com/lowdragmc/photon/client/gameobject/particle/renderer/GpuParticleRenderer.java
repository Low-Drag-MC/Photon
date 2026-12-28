package com.lowdragmc.photon.client.gameobject.particle.renderer;

import java.util.function.IntSupplier;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;

/**
 * The geometry and instance layout of particles, or of ribbons, that never were on the CPU: a kernel writes the
 * instance and record buffers, and the draw takes its count from the GPU.
 */
public final class GpuParticleRenderer {
    private final InstancedRenderBackend backend;
    /** The same one, where it draws tiles. */
    @Nullable
    private final ParticleInstanceRenderer tiles;

    /** The buffer objects a kernel fills; 0 for one that is not there. */
    public record Buffers(int instances, int records, int customRecords, int points) {
        public static final Buffers NONE = new Buffers(0, 0, 0, 0);
    }

    private GpuParticleRenderer(InstancedRenderBackend backend) {
        this.backend = backend;
        this.tiles = backend instanceof ParticleInstanceRenderer renderer ? renderer : null;
    }

    public static GpuParticleRenderer tiles(ParticleInstanceSource source) {
        return new GpuParticleRenderer(new ParticleInstanceRenderer(source, null));
    }

    /** Segments of ribbons; each finds its points in the points buffer. */
    public static GpuParticleRenderer ribbons(IntSupplier dataTexels, IntSupplier customTexels) {
        return new GpuParticleRenderer(new TrailInstanceRenderer(new TrailInstanceRenderer.Records() {
            @Override
            public int dataTexels() {
                return dataTexels.getAsInt();
            }

            @Override
            public int customTexels() {
                return customTexels.getAsInt();
            }
        }));
    }

    /**
     * Brings geometry and buffers up to date for {@code capacity} instances. The buffers stay the same objects until
     * {@link #dispose}, their contents do not survive growing.
     *
     * @param points points per instance, for ribbons
     */
    @Nullable
    public Buffers prepare(int capacity, int points, boolean tangent, boolean meshAttributes, int uvAnimMask) {
        if (tiles != null) {
            tiles.setWantsTangent(tangent);
            tiles.setWantsMeshAttributes(meshAttributes);
            tiles.setUvAnimMask(uvAnimMask);
            if (tiles.isInitialized()) {
                if (tiles.staticGeometryStale()) {
                    tiles.rebuildStaticGeometry();
                } else if (tiles.geometryStale()) {
                    tiles.updateGeometry();
                }
            }
        }
        backend.reserve(capacity, capacity * points);
        var resource = backend.resource();
        return resource == null ? null : new Buffers(resource.instanceVbo, Math.max(0, resource.dataTbo),
                Math.max(0, resource.customTbo), Math.max(0, resource.pointTbo));
    }

    /** Indices of the base mesh, the first of the draw arguments. */
    public int indexCount() {
        return backend.modelEboSize;
    }

    public boolean usesVertexAnimation() {
        return tiles != null && tiles.vertexAnimation() != null;
    }

    /** @param arguments a buffer object with five uints for the draw at {@code offset} */
    public void draw(ShaderInstance shader, int arguments, long offset) {
        backend.drawIndirect(shader, arguments, offset);
    }

    public void dispose() {
        backend.dispose();
    }
}
