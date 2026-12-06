package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class PhotonMeshSubmeshTest {

    private static PhotonMesh.Builder threeVertices() {
        var builder = new PhotonMesh.Builder();
        builder.vertex(0, 0, 0, 0, 0, 0, 1, 0, 1);
        builder.vertex(1, 0, 0, 1, 0, 0, 1, 0, 1);
        builder.vertex(0, 0, 1, 0, 1, 0, 1, 0, 1);
        return builder;
    }

    private static int[] submesh(PhotonMesh mesh, int submesh) {
        return Arrays.copyOfRange(mesh.indices(), mesh.submeshIndexStart(submesh), mesh.submeshIndexEnd(submesh));
    }

    @Test
    void droppedFacesShrinkTheirOwnSubmeshOnly() {
        var builder = threeVertices();
        builder.triangle(0, 1, 2).endSubmesh();
        builder.triangle(0, 1, 5).triangle(0, 2, 1).endSubmesh();
        builder.triangle(1, 2, 0).endSubmesh();
        var mesh = builder.build();

        assertEquals(3, mesh.submeshCount());
        assertArrayEquals(new int[]{0, 1, 2}, submesh(mesh, 0));
        assertArrayEquals(new int[]{0, 2, 1}, submesh(mesh, 1));
        assertArrayEquals(new int[]{1, 2, 0}, submesh(mesh, 2));
    }

    @Test
    void aSubmeshThatLosesEveryFaceStaysInPlaceEmpty() {
        var builder = threeVertices();
        builder.triangle(0, 1, 2).endSubmesh();
        builder.triangle(7, 8, 9).endSubmesh();
        builder.triangle(2, 1, 0).endSubmesh();
        var mesh = builder.build();

        assertEquals(3, mesh.submeshCount());
        assertEquals(0, submesh(mesh, 1).length);
        assertArrayEquals(new int[]{2, 1, 0}, submesh(mesh, 2), "material 2 keeps its faces");
    }

    @Test
    void anEmptyPrimitiveKeepsItsMaterialSlot() {
        var builder = threeVertices();
        builder.triangle(0, 1, 2).endSubmesh();
        builder.endSubmesh();
        builder.triangle(2, 1, 0).endSubmesh();
        var mesh = builder.build();

        assertEquals(3, mesh.submeshCount());
        assertEquals(0, submesh(mesh, 1).length);
        assertArrayEquals(new int[]{2, 1, 0}, submesh(mesh, 2));
    }

    @Test
    void aQuadDroppedAsAPairShiftsLaterSubmeshesByBothHalves() {
        var builder = threeVertices();
        builder.vertex(1, 0, 1, 1, 1, 0, 1, 0, 1);
        builder.quad(0, 1, 9, 2).endSubmesh();
        builder.quad(0, 1, 3, 2).endSubmesh();
        var mesh = builder.build();

        assertEquals(2, mesh.submeshCount());
        assertEquals(0, submesh(mesh, 0).length);
        assertArrayEquals(new int[]{0, 1, 3, 3, 2, 0}, submesh(mesh, 1));
        assertTrue(mesh.quadPaired(0));
    }
}
