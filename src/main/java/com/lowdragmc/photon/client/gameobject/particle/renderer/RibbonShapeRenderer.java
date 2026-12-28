package com.lowdragmc.photon.client.gameobject.particle.renderer;

import static org.lwjgl.opengl.GL30.*;

import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;

/**
 * Segments of a ribbon with a {@link RibbonSection} of its own, for the RIBBON_SHAPE_INSTANCE branch of
 * {@code photon:particle.glsl}. A kernel works out how the section lies at each point.
 */
class RibbonShapeRenderer extends InstancedRenderBackend {
    /** iSeg: point index, light. */
    static final int INSTANCE_FLOATS = 2;
    static final int POINT_TEXELS = 5;
    private static final int VERTEX_FLOATS = 6;

    private final RibbonSection section;
    private final TrailInstanceRenderer.Records records;

    RibbonShapeRenderer(RibbonSection section, TrailInstanceRenderer.Records records) {
        this.section = section;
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
        int count = section.count();
        int columns = section.tube() ? count + 1 : 2 * count;
        var vertices = BufferUtils.createFloatBuffer(2 * columns * VERTEX_FLOATS);
        for (int end = 0; end < 2; end++) {
            for (int i = 0; i < columns; i++) {
                if (section.tube()) rim(vertices, end, i);
                else edge(vertices, end, i);
            }
        }
        vertices.flip();

        // counter-clockwise from where the normal points
        var indices = new int[count * 6];
        for (int i = 0; i < count; i++) {
            int from = section.tube() ? i : 2 * i, to = from + 1;
            int[] quad = {from, to, columns + to, columns + to, columns + from, from};
            System.arraycopy(quad, 0, indices, i * 6, 6);
        }

        resource.modelVbo = glGenBuffers();
        glBindBuffer(GL_ARRAY_BUFFER, resource.modelVbo);
        glBufferData(GL_ARRAY_BUFFER, vertices, GL_STATIC_DRAW);
        glVertexAttribPointer(0, 4, GL_FLOAT, false, VERTEX_FLOATS * Float.BYTES, 0);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(2, 2, GL_FLOAT, false, VERTEX_FLOATS * Float.BYTES, 4 * Float.BYTES);
        glEnableVertexAttribArray(2);

        resource.modelEbo = glGenBuffers();
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, resource.modelEbo);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, indices, GL_STATIC_DRAW);
        modelEboSize = indices.length;
    }

    /** The seam is on the far side from where the section faces, and a side of it lies flat there. */
    private void rim(FloatBuffer vertices, int end, int i) {
        double angle = 2 * Math.PI * (i % section.count()) / section.count() - Math.PI / 2 - Math.PI / section.count();
        float x = (float) Math.cos(angle), y = (float) Math.sin(angle);
        vertices.put(end).put(x).put(y).put((float) i / section.count()).put(x).put(y);
    }

    private void edge(FloatBuffer vertices, int end, int i) {
        double angle = Math.PI * (i / 2) / section.count();
        float x = (float) Math.cos(angle), y = (float) Math.sin(angle);
        int way = i % 2 == 0 ? 1 : -1;
        vertices.put(end).put(x * way).put(y * way).put(i % 2).put(-y).put(x);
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
        intInstanceAttrib(1, 2, stride, 0);
    }
}
