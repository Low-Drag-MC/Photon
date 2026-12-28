package com.lowdragmc.photon.client.gameobject.particle.renderer;

import static org.lwjgl.opengl.GL30.*;

/**
 * A sheet of points joined by one quad for each four of them, for the SURFACE_INSTANCE branch of
 * {@code photon:particle.glsl}. An instance only says which point its quad begins at; a kernel fills in the points.
 */
class SurfaceRenderer extends InstancedRenderBackend {
    /** iCell: the point, points in a row, rows. */
    static final int INSTANCE_FLOATS = 3;
    static final int POINT_TEXELS = 3;

    private final TrailInstanceRenderer.Records records;

    SurfaceRenderer(TrailInstanceRenderer.Records records) {
        this.records = records;
    }

    @Override
    protected int initialInstanceCapacity() {
        return 256;
    }

    @Override
    protected int pointTexelsPerPoint() {
        return POINT_TEXELS;
    }

    @Override
    protected void createStaticGeometry(InstanceResource resource) {
        float[] corners = {0, 0, 1, 0, 1, 1, 0, 1};
        int[] indices = {0, 3, 2, 2, 1, 0};
        resource.modelVbo = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, resource.modelVbo);
        glBufferData(GL_ARRAY_BUFFER, corners, GL_STATIC_DRAW);
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 2 * Float.BYTES, 0);
        glEnableVertexAttribArray(0);
        resource.modelEbo = glGenBuffers();
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, resource.modelEbo);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, indices, GL_STATIC_DRAW);
        modelEboSize = indices.length;
    }

    @Override
    protected int instanceFloats() {
        return INSTANCE_FLOATS;
    }

    @Override
    protected int dataTexelsPerInstance() {
        return records.dataTexels();
    }

    @Override
    protected int customTexelsPerInstance() {
        return records.customTexels();
    }

    @Override
    protected void defineInstanceAttributes(int stride) {
        intInstanceAttrib(1, 3, stride, 0);
    }
}
