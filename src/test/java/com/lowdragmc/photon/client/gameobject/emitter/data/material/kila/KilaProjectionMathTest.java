package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The decal and screen-push maths of kila.fsh, run on the CPU: each helper below is the GLSL line it names, word for
 * word, and the lockstep test checks those lines are still what the shader says.
 */
class KilaProjectionMathTest {

    private static String shader(String path) throws IOException {
        try (InputStream in = Objects.requireNonNull(
                KilaProjectionMathTest.class.getResourceAsStream("/assets/photon/shaders/" + path), path + " missing")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // ---- the GLSL, transliterated ------------------------------------------------------------------

    /** engine.glsl photon_eye_depth, U_DepthParams.xy as PhotonEngineUniforms sets them for the device */
    private static float eyeDepth(Matrix4f inverseProjection, float depth, boolean zeroToOne) {
        float ndcZ = depth * (zeroToOne ? 1f : 2f) + (zeroToOne ? 0f : -1f);
        var view = inverseProjection.transform(new Vector4f(0, 0, ndcZ, 1));
        return -view.z / view.w;
    }

    /** kila.fsh kila_scene_rel */
    private static Vector3f sceneRel(Matrix4f inverseProjection, Matrix4f modelView, Vector3f relPos, Vector3f viewPos,
                                     float sceneEye) {
        if (Math.abs(inverseProjection.m23()) > 1e-6f) return new Vector3f(relPos).mul(sceneEye / -viewPos.z);
        var back = new Matrix3f().set(modelView).invert().transform(new Vector3f(0, 0, -viewPos.z - sceneEye));
        return new Vector3f(relPos).add(back);
    }

    /** the perspective-only reconstruction kila_project used before */
    private static Vector3f oldSceneRel(Vector3f relPos, Vector3f viewPos, float sceneEye) {
        return new Vector3f(relPos).mul(sceneEye / -viewPos.z);
    }

    /** kila.fsh kila_rotate */
    private static Vector3f rotate(Vector4f q, Vector3f v) {
        var axis = new Vector3f(q.x, q.y, q.z);
        var inner = new Vector3f(axis).cross(v).add(new Vector3f(v).mul(q.w));
        return new Vector3f(v).add(new Vector3f(axis).cross(inner).mul(2));
    }

    /** kila.fsh kila_project's box branch: x, y = uv, z = h */
    private static Vector3f boxUv(Vector3f scene, Vector3f centre, Quaternionf rotation, Vector3f extent) {
        var d = rotate(new Vector4f(-rotation.x, -rotation.y, -rotation.z, rotation.w), new Vector3f(scene).sub(centre));
        return new Vector3f(d.x / (2 * Math.abs(extent.x)) + 0.5f, d.z / (2 * Math.abs(extent.z)) + 0.5f,
                Math.abs(d.y) / Math.abs(extent.y));
    }

    /** kila.fsh kila_project's GROUND branch for a quad of the given width: uv only */
    private static Vector2f groundUv(Vector3f d, float quadWidth, float share) {
        return new Vector2f(d.x / (quadWidth * share) + 0.5f, d.z / (quadWidth * share) + 0.5f);
    }

    /** kila.fsh kila_screen_push, unencoded: {@code (n * 2.0 - 1.0) * KILA_SCREEN_STRENGTH} */
    private static Vector2f plainPush(Vector2f n, float strength) {
        return new Vector2f((n.x * 2f - 1f) * strength, (n.y * 2f - 1f) * strength);
    }

    /** kila.fsh kila_screen_push, encoded */
    private static Vector2f encodedPush(Vector4f sampled, float strength, Vector4f encode) {
        float weight = encode.w > 0.5f ? sampled.w : 1f;
        return new Vector2f((sampled.x - encode.x) * 2f * weight * strength * encode.y,
                (sampled.y - encode.x) * 2f * weight * strength * encode.z);
    }

    @Test
    void theHelpersAreWhatTheShaderSays() throws IOException {
        var fsh = shader("core/kila.fsh");
        for (var line : List.of(
                "if (abs(U_InverseProjectionMatrix[2][3]) > 1e-6) return kilaRelPos * (sceneEye / -kilaViewPos.z);",
                "return kilaRelPos + inverse(mat3(ModelViewMat)) * vec3(0.0, 0.0, -kilaViewPos.z - sceneEye);",
                "return v + 2.0 * cross(q.xyz, cross(q.xyz, v) + q.w * v);",
                "vec3 d = kila_rotate(vec4(-kilaBoxRotation.xyz, kilaBoxRotation.w), scene - kilaBoxCentre);",
                "vec3 up = kila_rotate(kilaBoxRotation, vec3(0.0, 1.0, 0.0));",
                "vec2 uv = d.xz / (2.0 * abs(extent.xz)) + 0.5;",
                "float h = abs(d.y) / abs(extent.y);",
                "vec3 extent = kilaBoxSize * share;",
                "vec3 extent = vec3(kilaBoxSize.x * share, KilaProjection.x, kilaBoxSize.z * share);",
                "uv = d.xz / (length(t) * share) + 0.5;",
                "vec2 push = (n * 2.0 - 1.0) * KILA_SCREEN_STRENGTH;",
                "float weight = KilaScreenEncode.w > 0.5 ? sampled.a : 1.0;",
                "vec2 push = (sampled.rg - KilaScreenEncode.x) * 2.0 * weight * KILA_SCREEN_STRENGTH * KilaScreenEncode.yz;")) {
            assertTrue(fsh.contains(line), line);
        }
        // 26.2 reconstructs every eye depth in one place, the depth value turned to NDC there (reverse-Z)
        var engine = shader("include/engine.glsl");
        assertTrue(engine.contains("vec4 view = U_InverseProjectionMatrix * vec4(0.0, 0.0, photon_ndc_depth(depth), 1.0);"));
        assertTrue(engine.contains("return -view.z / view.w;"));
        assertTrue(shader("include/soft_particle.glsl").contains("float sceneEye = photon_eye_depth(texture(SamplerSceneDepth, uv).r);"));
    }

    // ---- depth reconstruction ----------------------------------------------------------------------

    /**
     * A camera at the origin looking somewhere off-axis, and a fragment in front of the surface it shows. The
     * projection is reverse-Z, as 26.2 builds it: the planes swapped, in the device's clip range.
     */
    private record Setup(Matrix4f projection, boolean zeroToOne, Matrix4f modelView, Vector3f surface,
                         Vector3f fragment) {
        Vector3f reconstruct(boolean old) {
            var inverse = new Matrix4f(projection).invert();
            var clip = projection.transform(new Vector4f(modelView.transformPosition(new Vector3f(surface)), 1));
            // through the depth texture, as the shader reads it
            float ndcZ = clip.z / clip.w;
            float depth = zeroToOne ? ndcZ : ndcZ * 0.5f + 0.5f;
            float sceneEye = eyeDepth(inverse, depth, zeroToOne);
            var viewPos = modelView.transformPosition(new Vector3f(fragment));
            return old ? oldSceneRel(fragment, viewPos, sceneEye) : sceneRel(inverse, modelView, fragment, viewPos, sceneEye);
        }
    }

    private static Matrix4f view() {
        return new Matrix4f().rotateX((float) Math.toRadians(35)).rotateY((float) Math.toRadians(-60));
    }

    private static Vector3f forward(Matrix4f modelView) {
        return new Matrix3f().set(modelView).invert().transform(new Vector3f(0, 0, -1));
    }

    private static Matrix4f perspective(boolean zeroToOne) {
        return new Matrix4f().setPerspective((float) Math.toRadians(70), 16 / 9f, 512f, 0.05f, zeroToOne);
    }

    private static Matrix4f orthographic(boolean zeroToOne) {
        return new Matrix4f().setOrtho(-8, 8, -4.5f, 4.5f, 50, -50, zeroToOne);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theProjectionsAreReversed(boolean zeroToOne) {
        for (var projection : List.of(perspective(zeroToOne), orthographic(zeroToOne))) {
            var near = projection.transform(new Vector4f(0, 0, -1, 1));
            var far = projection.transform(new Vector4f(0, 0, -40, 1));
            assertTrue(near.z / near.w > far.z / far.w, "nearer is greater");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void perspectiveFindsTheSurfaceAlongTheEyeRay(boolean zeroToOne) {
        var modelView = view();
        var surface = forward(modelView).mul(9).add(1.5f, -2f, 0.75f);
        var setup = new Setup(perspective(zeroToOne), zeroToOne, modelView, surface, new Vector3f(surface).mul(0.55f));
        var found = setup.reconstruct(false);
        assertEquals(0, found.distance(surface), 2e-3f, found + " vs " + surface);
        assertEquals(setup.reconstruct(true), found, "perspective keeps the reconstruction it had");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void orthographicFindsTheSurfaceStraightDownTheViewAxis(boolean zeroToOne) {
        var modelView = view();
        var forward = forward(modelView);
        var surface = new Vector3f(forward).mul(6).add(2.5f, -1f, 3f);
        // on the same pixel: straight back along the view axis, not towards the eye
        var fragment = new Vector3f(surface).sub(new Vector3f(forward).mul(2.25f));
        var setup = new Setup(orthographic(zeroToOne), zeroToOne, modelView, surface, fragment);
        var found = setup.reconstruct(false);
        assertEquals(0, found.distance(surface), 2e-3f, found + " vs " + surface);
        assertTrue(setup.reconstruct(true).distance(surface) > 0.5f, "the eye-ray scaling misses under an orthographic view");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void orthographicIgnoresTheViewTranslation(boolean zeroToOne) {
        var modelView = view().translate(-3, 1, 7);
        var rotationOnly = view();
        var forward = forward(rotationOnly);
        var surface = new Vector3f(1, 2, 3);
        var fragment = new Vector3f(surface).sub(new Vector3f(forward).mul(1.5f));
        var found = new Setup(orthographic(zeroToOne), zeroToOne, modelView, surface, fragment).reconstruct(false);
        assertEquals(0, found.distance(surface), 2e-3f);
    }

    // ---- the decal box -----------------------------------------------------------------------------

    @Test
    void theShaderRotationIsTheQuaternionsOwn() {
        var random = new Random(4);
        for (int i = 0; i < 64; i++) {
            var q = new Quaternionf().rotateXYZ(random.nextFloat() * 7, random.nextFloat() * 7, random.nextFloat() * 7);
            var v = new Vector3f(random.nextFloat() * 4 - 2, random.nextFloat() * 4 - 2, random.nextFloat() * 4 - 2);
            var expected = q.transform(new Vector3f(v));
            assertEquals(0, rotate(new Vector4f(q.x, q.y, q.z, q.w), v).distance(expected), 1e-5f);
            var back = rotate(new Vector4f(-q.x, -q.y, -q.z, q.w), expected);
            assertEquals(0, back.distance(v), 1e-5f, "the conjugate turns it back");
        }
    }

    @Test
    void anUnturnedEmitterBoxIsTheGroundDecal() {
        // a billboard of size s is a quad 2s wide; the box's half extent is s * share
        float size = 1.3f;
        float share = 0.5f;
        var centre = new Vector3f(4, 70, -2);
        var extent = new Vector3f(size * share, 1.5f, size * share);
        var random = new Random(9);
        for (int i = 0; i < 32; i++) {
            var scene = new Vector3f(centre).add(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f);
            var box = boxUv(scene, centre, new Quaternionf(), extent);
            var ground = groundUv(new Vector3f(scene).sub(centre), 2 * size, share);
            assertEquals(ground.x, box.x, 1e-5f);
            assertEquals(ground.y, box.y, 1e-5f);
        }
    }

    @Test
    void aTurnedBoxMapsItsOwnFaces() {
        var rotation = new Quaternionf().rotateY((float) Math.toRadians(30)).rotateX((float) Math.toRadians(70));
        var centre = new Vector3f(-3, 64, 9);
        var extent = new Vector3f(0.5f, 0.25f, 1f);
        var right = rotation.transform(new Vector3f(extent.x, 0, 0)).add(centre);
        assertEquals(0, boxUv(right, centre, rotation, extent).distance(1, 0.5f, 0), 1e-5f);
        var lowCorner = rotation.transform(new Vector3f(-extent.x, 0, -extent.z)).add(centre);
        assertEquals(0, boxUv(lowCorner, centre, rotation, extent).distance(0, 0, 0), 1e-5f);
        var top = rotation.transform(new Vector3f(0, extent.y, 0)).add(centre);
        var mapped = boxUv(top, centre, rotation, extent);
        assertEquals(1, mapped.z, 1e-5f, "the top face is the edge of the reach");
        assertEquals(0.5f, mapped.x, 1e-5f);
        // the same point, read by an unturned box, lands elsewhere
        assertTrue(boxUv(right, centre, new Quaternionf(), extent).distance(1, 0.5f, 0) > 0.1f);
    }

    // ---- the screen push ---------------------------------------------------------------------------

    @Test
    void theEncodingAtItsDefaultsIsTheOldPushToTheBit() {
        var defaults = new KilaScreenDistortion();
        var encode = new Vector4f(defaults.neutral, defaults.gainX, defaults.gainY, defaults.textureAlpha ? 1 : 0);
        for (float strength : new float[]{0.02f, -0.37f, 0.5f, 0.0013f}) {
            for (int r = 0; r < 256; r++) {
                int g = (r * 37 + 11) & 255;
                var n = new Vector2f(r / 255f, g / 255f);
                var plain = plainPush(n, strength);
                var encoded = encodedPush(new Vector4f(n.x, n.y, 0, 1), strength, encode);
                assertEquals(Float.floatToIntBits(plain.x), Float.floatToIntBits(encoded.x), "r " + r);
                assertEquals(Float.floatToIntBits(plain.y), Float.floatToIntBits(encoded.y), "g " + g);
            }
        }
    }

    @Test
    void neutralGainsAndAlphaShapeThePush() {
        var at = new Vector4f(0.3f, 0.8f, 0, 0.25f);
        // the neutral value pushes nothing
        assertEquals(0, encodedPush(at, 0.1f, new Vector4f(0.3f, 1, 1, 0)).x, 0);
        assertEquals(0, encodedPush(new Vector4f(0.3f, 0.3f, 0, 1), 0.1f, new Vector4f(0.3f, 1, 1, 0)).length(), 0);
        // each axis has its own gain; 0 stills it, -1 turns it round
        var plain = encodedPush(at, 0.1f, new Vector4f(0.5f, 1, 1, 0));
        var scaled = encodedPush(at, 0.1f, new Vector4f(0.5f, 0, -1, 0));
        assertEquals(0, scaled.x, 0);
        assertEquals(-plain.y, scaled.y, 1e-7f);
        // the alpha weighs it only when asked to
        var weighed = encodedPush(at, 0.1f, new Vector4f(0.5f, 1, 1, 1));
        assertEquals(plain.x * 0.25f, weighed.x, 1e-7f);
        assertEquals(plain.y * 0.25f, weighed.y, 1e-7f);
    }
}
