package com.lowdragmc.photon.client.gameobject.particle.renderer;

import java.util.function.IntSupplier;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;

/** Particles or ribbons that never were on the CPU: a kernel writes the buffers and the number of instances. */
public final class GpuParticleRenderer {
    private final InstancedRenderBackend backend;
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

    /** @param section null for bands that face the camera */
    public static GpuParticleRenderer ribbons(@Nullable RibbonSection section, IntSupplier dataTexels, IntSupplier customTexels) {
        var records = records(dataTexels, customTexels);
        return new GpuParticleRenderer(section == null ? new TrailInstanceRenderer(records) : new RibbonShapeRenderer(section, records));
    }

    public static GpuParticleRenderer surface(IntSupplier dataTexels, IntSupplier customTexels) {
        return new GpuParticleRenderer(new SurfaceRenderer(records(dataTexels, customTexels)));
    }

    private static TrailInstanceRenderer.Records records(IntSupplier dataTexels, IntSupplier customTexels) {
        return new TrailInstanceRenderer.Records() {
            @Override
            public int dataTexels() {
                return dataTexels.getAsInt();
            }

            @Override
            public int customTexels() {
                return customTexels.getAsInt();
            }
        };
    }

    /**
     * The buffers stay the same objects until {@link #dispose}, their contents do not survive growing.
     *
     * @param points points per instance, for ribbons and surfaces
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

    /** That many draws, each with its own five uints, all of them given to the driver at once. */
    public void draw(ShaderInstance shader, int arguments, int count) {
        backend.drawIndirect(shader, arguments, count);
    }

    public void dispose() {
        backend.dispose();
    }
}
