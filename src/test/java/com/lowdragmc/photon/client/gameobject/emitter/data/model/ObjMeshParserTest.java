package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ObjMeshParserTest {

    /** {@code component} indexes the geometry stream: 0..2 position, 3..5 normal. */
    private static float geometry(PhotonMesh mesh, int vertex, int component) {
        return mesh.geometry()[PhotonMesh.geometryOffset(vertex) + component];
    }

    /** {@code component} indexes the attribute stream: 0 u, 1 v, 2 shade. */
    private static float attribute(PhotonMesh mesh, int vertex, int component) {
        return mesh.attributes()[PhotonMesh.attributeOffset(vertex) + component];
    }

    @Test
    void parsesTriangleWithUVsAndNormals() {
        var mesh = ObjMeshParser.parseText("""
                v 0 0 0
                v 1 0 0
                v 0 1 0
                vt 0 0
                vt 1 0
                vt 0 1
                vn 0 0 1
                f 1/1/1 2/2/1 3/3/1
                """, false);
        assertEquals(1, mesh.triangleCount());
        assertEquals(3, mesh.vertexCount());
        assertArrayEquals(new int[]{0, 1, 2}, mesh.indices());
        // raw author-space positions, no centering
        assertEquals(1f, geometry(mesh, 1, 0));
        assertEquals(0f, geometry(mesh, 1, 1));
        // uv
        assertEquals(1f, attribute(mesh, 1, 0));
        assertEquals(0f, attribute(mesh, 1, 1));
        // normal
        assertEquals(1f, geometry(mesh, 0, 5));
        assertEquals(1f, attribute(mesh, 0, 2), "OBJ carries no face shade");
    }

    @Test
    void flipVMirrorsUVs() {
        var mesh = ObjMeshParser.parseText("""
                v 0 0 0
                v 1 0 0
                v 0 1 0
                vt 0 0.25
                vt 1 0.25
                vt 0 1
                f 1/1 2/2 3/3
                """, true);
        assertEquals(0.75f, attribute(mesh, 0, 1));
        assertEquals(0f, attribute(mesh, 2, 1));
    }

    /**
     * A convex quad face stays a quad: two triangles sharing the {@code a-c} diagonal, flagged so the
     * CPU draw path can emit it as one QUADS-mode primitive instead of two degenerate ones.
     */
    @Test
    void convexQuadFaceStaysAQuadAndNegativeIndicesResolve() {
        var mesh = ObjMeshParser.parseText("""
                v 0 0 0
                v 1 0 0
                v 1 1 0
                v 0 1 0
                f -4 -3 -2 -1
                """, false);
        assertEquals(2, mesh.triangleCount());
        assertEquals(4, mesh.vertexCount(), "a quad's four corners, welded, not 2x3 loose ones");
        assertArrayEquals(new int[]{0, 1, 2, 2, 3, 0}, mesh.indices());
        assertTrue(mesh.quadPaired(0), "first half of an authored quad");
        assertFalse(mesh.quadPaired(1), "second half closes it");
    }

    /**
     * A concave quad must NOT take the quad path: {@code Builder.quad} splits on the {@code a-c}
     * diagonal, which for a reflex corner at {@code a} or {@code c} lies outside the polygon and would
     * put geometry where the author drew none.
     */
    @Test
    void concaveQuadFaceIsEarClippedInstead() {
        // corner 2 is pulled in past the 0-2 diagonal, making it reflex
        var mesh = ObjMeshParser.parseText("""
                v 0 0 0
                v 2 0 0
                v 0.6 0.6 0
                v 0 2 0
                f 1 2 3 4
                """, false);
        assertEquals(2, mesh.triangleCount());
        assertFalse(mesh.quadPaired(0), "a concave quad may not be reassembled as a quad");
        assertFalse(mesh.quadPaired(1));
    }

    /** Two faces naming the same {@code v/vt/vn} triplets are the same vertices, by definition of OBJ. */
    @Test
    void facesSharingATripletShareTheVertex() {
        var mesh = ObjMeshParser.parseText("""
                v 0 0 0
                v 1 0 0
                v 1 1 0
                v 0 1 0
                vt 0 0
                vt 1 0
                vt 1 1
                vt 0 1
                vn 0 0 1
                f 1/1/1 2/2/1 3/3/1
                f 1/1/1 3/3/1 4/4/1
                """, false);
        assertEquals(2, mesh.triangleCount());
        assertEquals(4, mesh.vertexCount(), "6 corners over 4 distinct triplets");
        assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, mesh.indices());
    }

    /**
     * ⚠️ Corners with no {@code vn} take their <b>face's</b> polygon normal, so two faces sharing a
     * {@code v/vt} but no {@code vn} are genuinely different vertices and must not weld — welding them
     * would give one of the two faces the other's normal.
     */
    @Test
    void cornersWithoutNormalsDoNotWeldAcrossFaces() {
        // two triangles sharing the edge 1-2, folded 90 degrees apart, no vn anywhere
        var mesh = ObjMeshParser.parseText("""
                v 0 0 0
                v 1 0 0
                v 0 1 0
                v 0 0 -1
                f 1 2 3
                f 1 3 4
                """, false);
        assertEquals(2, mesh.triangleCount());
        assertEquals(6, mesh.vertexCount(), "no vn: the faces cannot share a vertex");
        // first face is CCW in the XY plane -> +Z; the second lies in the YZ plane -> not +Z
        assertEquals(1f, geometry(mesh, 0, 5), 1e-6f);
        assertNotEquals(1f, geometry(mesh, 3, 5), 1e-6f);
    }

    @Test
    void missingNormalsFallBackToFaceNormal() {
        var mesh = ObjMeshParser.parseText("""
                v 0 0 0
                v 1 0 0
                v 0 1 0
                f 1 2 3
                """, false);
        // Newell's method normal of a CCW triangle in the XY plane is +Z
        assertEquals(0f, geometry(mesh, 0, 3));
        assertEquals(0f, geometry(mesh, 0, 4));
        assertEquals(1f, geometry(mesh, 0, 5));
    }

    /** Raw-UV sources record no sprite bounds at all — an empty array stands for the identity. */
    @Test
    void rawUvSourcesCarryNoSpriteBounds() {
        var mesh = ObjMeshParser.parseText("""
                v 0 0 0
                v 1 0 0
                v 0 1 0
                f 1 2 3
                """, false);
        assertEquals(0, mesh.spriteBounds().length);
    }

    /** What {@link Float#parseFloat} makes of the text, to the bit. */
    @Test
    void readsNumbersAsParseFloatDoes() {
        var values = new ArrayList<>(List.of("0", "-0", "-0.0", "+2", ".5", "5.", "1e2", "-1.5E-3", "1.0f", "NaN",
                "16777217", "0.1", "123456789012345678", "0.000000000000000000001", "1e-45", "3.5e38"));
        var random = new Random(1);
        for (int i = 0; i < 60_000; i++) {
            float f = i % 2 == 0 ? random.nextFloat() * 2 - 1 : (random.nextFloat() - 0.5f) * 2000;
            values.add(new BigDecimal(f).setScale(6, RoundingMode.HALF_EVEN).toPlainString());
            // next to halfway between two floats, where rounding to a double and then to a float can go the wrong way
            float low = 1 + random.nextFloat() * 2000;
            values.add(new BigDecimal(((double) low + Math.nextUp(low)) / 2).round(new MathContext(15)).toPlainString());
            values.add(Float.toString(low));
        }
        while (values.size() % 3 != 0) values.add("1");

        var text = new StringBuilder();
        for (int i = 0; i < values.size(); i += 3) {
            text.append("v ").append(values.get(i)).append(' ').append(values.get(i + 1)).append(' ').append(values.get(i + 2)).append('\n');
        }
        for (int i = 0; i + 2 < values.size() / 3; i += 3) {
            text.append("f ").append(i + 1).append(' ').append(i + 2).append(' ').append(i + 3).append('\n');
        }
        var mesh = ObjMeshParser.parseText(text.toString(), false);
        for (int i = 0; i < mesh.vertexCount() * 3; i++) {
            int read = Float.floatToIntBits(geometry(mesh, i / 3, i % 3));
            assertEquals(Float.floatToIntBits(Float.parseFloat(values.get(i))), read, values.get(i));
        }
        assertTrue(mesh.vertexCount() > 60_000);
    }

    @Test
    void anUnreadableNumberFails() {
        assertThrows(NumberFormatException.class, () -> ObjMeshParser.parseText("v 0 x 0\n", false));
        assertThrows(NumberFormatException.class, () -> ObjMeshParser.parseText("v 1..2 0 0\n", false));
        assertThrows(NumberFormatException.class, () -> ObjMeshParser.parseText("v - 0 0\n", false));
        // too short to be a vertex, so never read
        assertTrue(ObjMeshParser.parseText("v x 0\nvn x\n", false).isEmpty());
    }

    @Test
    void readsFacesHoweverTheyAreWritten() {
        var head = "v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 1 1\n";
        var plain = ObjMeshParser.parseText(head + "f 1 2 3\n", false);
        for (var face : new String[]{"f 1 2 3", "  f\t1  2\t 3  \r\n\r\n", "f +1 +2 +3", "f -4 -3 -2", "f 1 2 3 # note",
                "f 1 x 2 3", "f 1 99 2 3", "f 1 0 2 3", "f 1 99999999999 2 3", "f 1 - 2 3", "f 1 /1 2 3", "f 1// 2/ 3/x/y",
                "f 1/9/9 2//9 3/0"}) {
            var mesh = ObjMeshParser.parseText(head + face, false);
            assertArrayEquals(plain.indices(), mesh.indices(), face);
            assertArrayEquals(plain.geometry(), mesh.geometry(), face);
            assertArrayEquals(plain.attributes(), mesh.attributes(), face);
        }
        for (var ignored : new String[]{"fx 1 2 3", "# f 1 2 3", "#f 1 2 3", "f 1 2", "f", "l 1 2 3"}) {
            assertTrue(ObjMeshParser.parseText(head + ignored, false).isEmpty(), ignored);
        }
        var uvs = ObjMeshParser.parseText(head + "f 1/1/ 2/2 3/-1/4/5", false);
        assertEquals(1f, attribute(uvs, 1, 0));
        assertEquals(1f, attribute(uvs, 2, 1));
        // more words than a line usually has
        assertEquals(38, ObjMeshParser.parseText(head + "f" + " 1 2 3 4".repeat(10), false).triangleCount());
    }

    @Test
    void invalidAndEmptyInputYieldsEmptyMesh() {
        assertTrue(ObjMeshParser.parseText("", false).isEmpty());
        assertTrue(ObjMeshParser.parseText("# comment only\no name\n", false).isEmpty());
        // face with out-of-range index is skipped
        assertTrue(ObjMeshParser.parseText("v 0 0 0\nf 1 2 3\n", false).isEmpty());
        assertSame(PhotonMesh.EMPTY, ObjMeshParser.parseText("", false));
    }
}
