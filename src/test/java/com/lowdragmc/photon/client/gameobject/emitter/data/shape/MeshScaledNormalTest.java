package com.lowdragmc.photon.client.gameobject.emitter.data.shape;

import com.lowdragmc.lowdraglib2.registry.AutoRegistry;
import com.lowdragmc.photon.PhotonRegistries;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MeshScaledNormalTest {

    @BeforeAll
    static void initShapeRegistry() {
        if (PhotonRegistries.SHAPES == null) {
            PhotonRegistries.SHAPES = AutoRegistry.LDLibRegisterClient.create(
                    ResourceLocation.fromNamespaceAndPath("photon", "shape"), IShape.class, AutoRegistry::noArgsCreator);
        }
    }

    private static void assertVector(Vector3f expected, Vector3f actual) {
        assertEquals(expected.x, actual.x, 1e-5f, () -> expected + " vs " + actual);
        assertEquals(expected.y, actual.y, 1e-5f, () -> expected + " vs " + actual);
        assertEquals(expected.z, actual.z, 1e-5f, () -> expected + " vs " + actual);
    }

    @Test
    void aStretchedSurfaceKeepsItsNormalPerpendicular() {
        // the plane x + y = 1 stretched 2x along x becomes X/2 + Y = 1
        var normal = new Vector3f(1, 1, 0).normalize();
        var scaled = Mesh.scaledNormal(new Vector3f(normal), new Vector3f(2, 1, 1));
        assertVector(new Vector3f(0.5f, 1, 0).normalize(), scaled);
        var edge = new Vector3f(2, -1, 0); // (1,-1,0) on the original plane, stretched
        assertEquals(0f, scaled.dot(edge), 1e-5f);
    }

    @Test
    void aMirroredMeshStillPointsOutward() {
        var scaled = Mesh.scaledNormal(new Vector3f(1, 0, 0), new Vector3f(-1, 1, 1));
        assertVector(new Vector3f(-1, 0, 0), scaled);
        // mirrored twice is a half turn about z, which carries the normal round with it
        var twice = Mesh.scaledNormal(new Vector3f(1, 0, 0), new Vector3f(-1, -1, 1));
        assertVector(new Vector3f(-1, 0, 0), twice);
    }

    @Test
    void uniformAndFlattenedScalesStayFinite() {
        var normal = new Vector3f(0, 0.6f, 0.8f);
        assertVector(normal, Mesh.scaledNormal(new Vector3f(normal), new Vector3f(3, 3, 3)));
        var flat = Mesh.scaledNormal(new Vector3f(0, 1, 0), new Vector3f(0, 1, 1));
        assertTrue(flat.isFinite());
        assertEquals(1f, flat.length(), 1e-5f);
    }

    @Test
    void vertexPicksGiveEveryVertexTheSameShareButABurstSpreadReachesBothEnds() {
        int[] hits = new int[4];
        for (int i = 0; i < 400; i++) hits[Mesh.pickIndex(i / 400f, 4, false)]++;
        assertArrayEquals(new int[]{100, 100, 100, 100}, hits);
        assertEquals(3, Mesh.pickIndex(0.9999f, 4, false));
        assertEquals(0, Mesh.pickIndex(0f, 4, true));
        assertEquals(3, Mesh.pickIndex(1f, 4, true));
        assertEquals(0, Mesh.pickIndex(0.7f, 1, false));
    }
}
