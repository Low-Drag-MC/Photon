package com.lowdragmc.photon.client.gameobject.particle;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpawnFrameTest {

    private static SpawnFrame frame(Matrix4f emitterToWorld) {
        return new SpawnFrame(emitterToWorld, new Matrix4f(emitterToWorld).invert(), new Matrix4f(), new Matrix4f());
    }

    private static void assertTurnsLike(Quaternionf expected, Quaternionf actual) {
        for (var axis : List.of(new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1))) {
            var want = expected.transform(new Vector3f(axis));
            var got = actual.transform(new Vector3f(axis));
            assertEquals(0f, want.distance(got), 1e-5f, () -> axis + ": " + want + " vs " + got);
        }
    }

    @Test
    void aScaledEmitterKeepsItsRotation() {
        var turn = new Quaternionf().rotationXYZ(0.3f, 1.1f, -0.4f);
        assertTurnsLike(turn, frame(new Matrix4f().rotate(turn).scale(2, 0.5f, 3)).emitterToSimRotation());
    }

    @Test
    void aMirroredEmitterStillTurnsDirectionsByItsRotation() {
        var turn = new Quaternionf().rotationXYZ(0.3f, 1.1f, -0.4f);
        assertTurnsLike(turn, frame(new Matrix4f().rotate(turn).scale(-1, 1, 1)).emitterToSimRotation());
        // mirrored along another axis it is still a rotation, keeping the axis no flip touched
        var other = frame(new Matrix4f().rotate(turn).scale(2, -3, 1)).emitterToSimRotation();
        assertEquals(1f, other.lengthSquared(), 1e-5f);
        assertEquals(0f, turn.transform(new Vector3f(0, 0, 1)).distance(other.transform(new Vector3f(0, 0, 1))), 1e-5f);
    }
}
