package com.lowdragmc.photon.client.vfx.data.volume;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class DistanceBakerTest {
    /** A box around the middle, each side from {@code -half} to {@code half}. */
    private static PhotonMesh box(float half) {
        var mesh = new PhotonMesh.Builder();
        int[][] sides = {{0, 1, 2}, {1, 2, 0}, {2, 0, 1}};
        for (var side : sides) {
            for (int sign = -1; sign <= 1; sign += 2) {
                var corners = new int[4];
                for (int i = 0; i < 4; i++) {
                    var at = new float[3];
                    at[side[0]] = sign * half;
                    at[side[1]] = (i == 0 || i == 3 ? -1 : 1) * half;
                    at[side[2]] = (i < 2 ? -1 : 1) * half * sign;
                    corners[i] = mesh.vertex(at[0], at[1], at[2], 0, 0, 0, 1, 0, 1);
                }
                mesh.quad(corners[0], corners[1], corners[2], corners[3]);
            }
        }
        return mesh.build();
    }

    private static Vector3f place(Volume volume, int x, int y, int z) {
        var size = new Vector3f(volume.max).sub(volume.min);
        return new Vector3f((x + 0.5f) / volume.width, (y + 0.5f) / volume.height, (z + 0.5f) / volume.depth).mul(size).add(volume.min);
    }

    @Test
    void theDistanceToABoxIsRightEverywhereInAndOut() {
        float half = 0.5f;
        var volume = DistanceBaker.bake(box(half), 24, 0);
        double worst = 0;
        for (int z = 0; z < volume.depth; z++) {
            for (int y = 0; y < volume.height; y++) {
                for (int x = 0; x < volume.width; x++) {
                    var at = place(volume, x, y, z).absolute().sub(half, half, half);
                    double inside = Math.min(Math.max(at.x, Math.max(at.y, at.z)), 0);
                    double outside = new Vector3f(Math.max(at.x, 0), Math.max(at.y, 0), Math.max(at.z, 0)).length();
                    worst = Math.max(worst, Math.abs(volume.get(x, y, z, 0) - (inside + outside)));
                }
            }
        }
        assertEquals(0, worst, 1e-4);
        assertTrue(volume.lowest < -0.45, "its middle is deep inside: " + volume.lowest);
    }

    @Test
    void aSheetGetsThickRatherThanFull() {
        var sheet = new PhotonMesh.Builder();
        int a = sheet.vertex(-1, 0, -1, 0, 0, 0, 1, 0, 1), b = sheet.vertex(1, 0, -1, 0, 0, 0, 1, 0, 1);
        int c = sheet.vertex(1, 0, 1, 0, 0, 0, 1, 0, 1), d = sheet.vertex(-1, 0, 1, 0, 0, 0, 1, 0, 1);
        sheet.quad(a, b, c, d);
        var volume = DistanceBaker.bake(sheet.build(), 32, 0.2f);
        int x = volume.width / 2, z = volume.depth / 2;
        for (int y = 0; y < volume.height; y++) {
            assertEquals(Math.abs(place(volume, x, y, z).y) - 0.2f, volume.get(x, y, z, 0), 1e-4);
        }
    }

    @Test
    void aMeshWithoutTrianglesIsNothingToCrashOn() {
        var volume = DistanceBaker.bake(PhotonMesh.EMPTY, 8, 0);
        assertTrue(volume.values.length > 0);
    }
}
