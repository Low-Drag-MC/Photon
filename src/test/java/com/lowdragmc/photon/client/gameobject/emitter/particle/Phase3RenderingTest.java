package com.lowdragmc.photon.client.gameobject.emitter.particle;

import com.lowdragmc.lowdraglib2.registry.AutoRegistry;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.render.PhotonInstanceUniforms;
import com.lowdragmc.photon.client.gameobject.emitter.data.UVAnimationSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.VertexAnimation;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.skin.AnimationClip;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.skin.MeshSkin;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.skin.Skeleton;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.skin.SkinnedModel;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.skin.VertexAnimationBake;
import com.lowdragmc.photon.client.gameobject.particle.renderer.ParticleSorter;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TileParticleRenderer;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class Phase3RenderingTest {
    /** A sheet holds number functions: without the registry their class fails to load, for every later test too. */
    @BeforeAll
    static void initNumberFunctionRegistry() {
        if (PhotonRegistries.NUMBER_FUNCTIONS == null) {
            PhotonRegistries.NUMBER_FUNCTIONS = AutoRegistry.LDLibRegisterClient.create(
                    Identifier.fromNamespaceAndPath("photon", "number_function"),
                    NumberFunction.class, AutoRegistry::noArgsCreator);
        }
    }

    // ---------------------------------------------------------------------
    // VELOCITY facing
    // ---------------------------------------------------------------------

    private static void assertNormalAlong(Vector3f velocity) {
        var q = FacingOrientationMath.computeVelocity(velocity);
        var normal = q.transform(new Vector3f(0, 0, 1));
        var expected = new Vector3f(velocity).normalize();
        assertEquals(0f, normal.distance(expected), 1e-4f, () -> "+Z of " + velocity + " is " + normal);
        // no roll: the quad's local X stays level
        assertEquals(0f, q.transform(new Vector3f(1, 0, 0)).y, 1e-4f, () -> "roll for " + velocity);
    }

    @Test
    void velocityFacingPointsAlongTheVelocityStraightUpAndDown() {
        assertNormalAlong(new Vector3f(0, 2, 0));
        assertNormalAlong(new Vector3f(0, -2, 0));
        assertNormalAlong(new Vector3f(1e-4f, 1, 0));
        assertNormalAlong(new Vector3f(0, -1, 1e-4f));
        assertNormalAlong(new Vector3f(3, 1, -2));
        // straight up keeps yaw 0 rather than an arbitrary one
        var up = FacingOrientationMath.computeVelocity(new Vector3f(0, 5, 0));
        assertEquals(0f, up.transform(new Vector3f(0, 1, 0)).distance(0, 0, -1), 1e-4f);
    }

    @Test
    void slowVelocityStillFacesItAndOnlyNoneFallsBack() {
        assertNormalAlong(new Vector3f(1e-3f, 0, 0));
        assertNormalAlong(new Vector3f(0, -1e-5f, 0));
        var still = FacingOrientationMath.computeVelocity(new Vector3f(1e-7f, 0, 0));
        assertEquals(0f, still.transform(new Vector3f(0, 0, 1)).distance(0, 0, 1), 1e-6f);
        var nan = FacingOrientationMath.computeVelocity(new Vector3f(Float.NaN, 0, 0));
        assertEquals(0f, nan.transform(new Vector3f(0, 0, 1)).distance(0, 0, 1), 1e-6f);
    }

    // ---------------------------------------------------------------------
    // 3A: ParticleSorter projection detection
    // ---------------------------------------------------------------------

    @Test
    void particleSorterDetectsOrthographicProjection() {
        var ortho = new Matrix4f().ortho(-10, 10, -10, 10, 0.1f, 100f);
        var persp = new Matrix4f().perspective((float) Math.toRadians(70), 16f / 9f, 0.05f, 256f);
        assertTrue(ParticleSorter.isOrthographic(ortho));
        assertFalse(ParticleSorter.isOrthographic(persp));
        assertFalse(ParticleSorter.isOrthographic(null));
    }

    // ---------------------------------------------------------------------
    // 3B: FacingOrientationMath & PhotonMesh extra attrs / boundsSize
    // ---------------------------------------------------------------------

    @Test
    void facingCameraPreservesCameraRollAndHandlesCollinearUp() {
        var particlePos = new Vector3f(0, 0, 0);
        var cameraPos = new Vector3f(0, 0, 5);
        float angle = (float) Math.toRadians(45);
        var rolledUp = new Vector3f((float) Math.sin(angle), (float) Math.cos(angle), 0f);

        var q = FacingOrientationMath.computeLookAtWithUp(particlePos, cameraPos, rolledUp);
        var quadNormal = q.transform(new Vector3f(0, 0, 1));
        var quadUp = q.transform(new Vector3f(0, 1, 0));

        assertEquals(0f, quadNormal.x, 1e-4f);
        assertEquals(0f, quadNormal.y, 1e-4f);
        assertEquals(1f, quadNormal.z, 1e-4f);
        assertEquals(rolledUp.x, quadUp.x, 1e-4f);
        assertEquals(rolledUp.y, quadUp.y, 1e-4f);
        assertEquals(0f, quadUp.z, 1e-4f);

        // Collinear up (looking straight up at camera) must not produce NaN
        var qStraightUp = FacingOrientationMath.computeLookAtWithUp(
                new Vector3f(0, 0, 0), new Vector3f(0, 5, 0), new Vector3f(0, 1, 0));
        assertTrue(Float.isFinite(qStraightUp.x) && Float.isFinite(qStraightUp.y)
                && Float.isFinite(qStraightUp.z) && Float.isFinite(qStraightUp.w));
        var normalUp = qStraightUp.transform(new Vector3f(0, 0, 1));
        assertEquals(1f, normalUp.y, 1e-4f);
    }

    @Test
    void photonMeshBoundsSizeAndExtraAttributePacking() {
        var plain = new PhotonMesh.Builder().triangle(
                new float[]{0, 0, 0, 0, 0, 0, 0, 1},
                new float[]{1, 0, 0, 1, 0, 0, 0, 1},
                new float[]{0, 1, 0, 0, 1, 0, 0, 1}).build();
        assertFalse(plain.hasExtraAttributes());

        var builder = new PhotonMesh.Builder();
        builder.triangle(
                new float[]{-1f, 0f, -2f, 0f, 0f, 0f, 0f, 1f},
                new float[]{3f, 0f, -2f, 1f, 0f, 0f, 0f, 1f},
                new float[]{1f, 4f, 6f, 0.5f, 1f, 0f, 0f, 1f});
        builder.color(0, 1f, 0f, 0f, 0.5f);
        builder.color(1, 0f, 1f, 0f, 1f);
        builder.color(2, 0f, 0f, 1f, 0.75f);
        builder.extraUv(1, 0, 0.1f, 0.2f);
        builder.extraUv(2, 1, 0.3f, 0.4f);
        builder.extraUv(3, 2, 0.5f, 0.6f);

        var mesh = builder.build();
        assertTrue(mesh.hasExtraAttributes());

        var size = mesh.boundsSize();
        assertEquals(4f, size.x, 1e-5f);
        assertEquals(4f, size.y, 1e-5f);
        assertEquals(8f, size.z, 1e-5f);
        assertSame(size, mesh.boundsSize());

        var packed = mesh.packExtraAttributes();
        assertEquals(3 * PhotonMesh.EXTRA_ATTR_TEXELS_PER_VERTEX * 4, packed.length);
        // vertex 0: color=(1,0,0,0.5), uv1=(0.1,0.2), uv2=(0,0), uv3=(0,0)
        assertEquals(1f, packed[0], 1e-6f);
        assertEquals(0.5f, packed[3], 1e-6f);
        assertEquals(0.1f, packed[4], 1e-6f);
        assertEquals(0.2f, packed[5], 1e-6f);
        // vertex 1: color=(0,1,0,1), uv2=(0.3,0.4) at offset +12 + 6..7
        assertEquals(1f, packed[12 + 1], 1e-6f);
        assertEquals(0.3f, packed[12 + 6], 1e-6f);
        assertEquals(0.4f, packed[12 + 7], 1e-6f);
        // vertex 2: color=(0,0,1,0.75), uv3=(0.5,0.6) at offset +24 + 8..9
        assertEquals(0.75f, packed[24 + 3], 1e-6f);
        assertEquals(0.5f, packed[24 + 8], 1e-6f);
        assertEquals(0.6f, packed[24 + 9], 1e-6f);
    }

    @Test
    void aPosedMeshReportsItsRestPoseBounds() {
        var rest = new PhotonMesh.Builder().triangle(
                new float[]{-1, 0, 0, 0, 0, 0, 0, 1},
                new float[]{1, 0, 0, 1, 0, 0, 0, 1},
                new float[]{0, 2, 0, 0, 1, 0, 0, 1}).build();
        var restSize = new Vector3f(rest.boundsSize());
        var geometry = new float[rest.vertexCount() * PhotonMesh.FLOATS_PER_GEOMETRY];
        for (int v = 0; v < rest.vertexCount(); v++) {
            geometry[v * PhotonMesh.FLOATS_PER_GEOMETRY] = v * 10f;
            geometry[v * PhotonMesh.FLOATS_PER_GEOMETRY + 1] = v * 10f;
            geometry[v * PhotonMesh.FLOATS_PER_GEOMETRY + 5] = 1f;
        }
        var posed = rest.withGeometry(geometry, null, 1);
        // a pivot normalised by the bounds must not wobble with the animation
        assertEquals(restSize, posed.boundsSize());
        assertEquals(new Vector3f(2, 2, 0), restSize);
    }

    // ---------------------------------------------------------------------
    // 3C: PhotonGpuChannels, SpriteRect NBT, VertexAnimation / Snap, GLSL lockstep
    // ---------------------------------------------------------------------

    @Test
    void gpuChannelsPackUvAndPoseSlots() {
        // record texels, not vertex attributes: the slots are not held to the 16-attribute budget
        assertEquals(12, PhotonGpuChannels.declaredSlotCount(PhotonGpuChannels.Kind.TILE));
        assertEquals(12, PhotonGpuChannels.declaredSlotCount(PhotonGpuChannels.Kind.TILE_MODEL));
        for (var kind : List.of(PhotonGpuChannels.Kind.TILE, PhotonGpuChannels.Kind.TILE_MODEL)) {
            assertEquals(new PhotonGpuChannels.SlotRef(7, 0), slot(kind, "addition_gpu_data.world_position"));
            assertEquals(new PhotonGpuChannels.SlotRef(8, 0), slot(kind, "addition_gpu_data.size"));
            assertEquals(new PhotonGpuChannels.SlotRef(9, 0), slot(kind, "addition_gpu_data.rotation"));
            assertEquals(new PhotonGpuChannels.SlotRef(10, 0), slot(kind, "addition_gpu_data.emitter_rotation"));
            assertEquals(new PhotonGpuChannels.SlotRef(11, 0), slot(kind, "addition_gpu_data.camera_relative_position"));
        }
        for (var kind : List.of(PhotonGpuChannels.Kind.TRAIL, PhotonGpuChannels.Kind.ARA_TRAIL, PhotonGpuChannels.Kind.BEAM)) {
            assertEquals(0L, PhotonGpuChannels.supportedMask(kind) & Objects.requireNonNull(
                    PhotonGpuChannels.byId("addition_gpu_data.world_position")).bit(), "pose channels are tile-only: " + kind);
            assertEquals(0L, PhotonGpuChannels.supportedMask(kind) & Objects.requireNonNull(
                    PhotonGpuChannels.byId("addition_gpu_data.camera_relative_position")).bit(), "pose channels are tile-only: " + kind);
        }

        var uvBlend = PhotonGpuChannels.byId("addition_gpu_data.uv_blend");
        var uvFrame = PhotonGpuChannels.byId("addition_gpu_data.uv_frame");
        var uvNext = PhotonGpuChannels.byId("addition_gpu_data.uv_frame_next");
        assertNotNull(uvBlend);
        assertNotNull(uvFrame);
        assertNotNull(uvNext);

        assertEquals(new PhotonGpuChannels.SlotRef(4, 3), PhotonGpuChannels.slotOf(PhotonGpuChannels.Kind.TILE, uvBlend));
        assertEquals(new PhotonGpuChannels.SlotRef(5, 0), PhotonGpuChannels.slotOf(PhotonGpuChannels.Kind.TILE, uvFrame));
        assertEquals(new PhotonGpuChannels.SlotRef(6, 0), PhotonGpuChannels.slotOf(PhotonGpuChannels.Kind.TILE, uvNext));
        assertEquals(new PhotonGpuChannels.SlotRef(4, 3), PhotonGpuChannels.slotOf(PhotonGpuChannels.Kind.TILE_MODEL, uvBlend));
        assertEquals(new PhotonGpuChannels.SlotRef(5, 0), PhotonGpuChannels.slotOf(PhotonGpuChannels.Kind.TILE_MODEL, uvFrame));
        assertEquals(new PhotonGpuChannels.SlotRef(6, 0), PhotonGpuChannels.slotOf(PhotonGpuChannels.Kind.TILE_MODEL, uvNext));
    }

    private static PhotonGpuChannels.SlotRef slot(PhotonGpuChannels.Kind kind, String id) {
        return PhotonGpuChannels.slotOf(kind, Objects.requireNonNull(PhotonGpuChannels.byId(id)));
    }

    @Test
    void recordStrideCoversOnlyTheHighestUsedSlot() {
        var kind = PhotonGpuChannels.Kind.TILE;
        var uvFrame = PhotonGpuChannels.byId("addition_gpu_data.uv_frame");
        var uvNext = PhotonGpuChannels.byId("addition_gpu_data.uv_frame_next");
        assertNotNull(uvFrame);
        assertNotNull(uvNext);
        assertEquals(1, PhotonGpuChannels.usedSlotCount(kind, 0L), "an empty record still has its base slot");
        assertEquals(6, PhotonGpuChannels.usedSlotCount(kind, uvFrame.bit()));
        assertEquals(7, PhotonGpuChannels.usedSlotCount(kind, uvFrame.bit() | uvNext.bit()));
        assertEquals(PhotonGpuChannels.declaredSlotCount(kind),
                PhotonGpuChannels.usedSlotCount(kind, PhotonGpuChannels.supportedMask(kind)));
    }

    @Test
    void sheetChannelsKeepThePreV9MeaningWhenLegacy() {
        // legacy: the sheet drove a billboard's UV0 and never a model, whatever the channel toggles said
        assertEquals(1, UVAnimationSetting.channelMask(true, false, false, false, false, false));
        assertEquals(0, UVAnimationSetting.channelMask(true, true, true, true, true, true));
        // new: a billboard has UV0 only; a model takes every ticked channel
        assertEquals(1, UVAnimationSetting.channelMask(false, true, true, true, true, false));
        assertEquals(0, UVAnimationSetting.channelMask(false, false, true, true, true, false));
        assertEquals(0b1111, UVAnimationSetting.channelMask(false, true, true, true, true, true));
        assertEquals(0b1010, UVAnimationSetting.channelMask(false, false, true, false, true, true));

        var fresh = new UVAnimationSetting();
        assertFalse(fresh.isLegacyChannels());
        assertEquals(0b1111, fresh.uvChannelMask(true), "a new sheet defaults to Everything, like Unity");
    }

    @Test
    void spriteRectRoundTripsThroughNbt() {
        var rect = new UVAnimationSetting.SpriteRect(0.125f, 0.25f, 0.75f, 0.875f);
        var copy = rect.copy();
        assertEquals(rect, copy);
        assertEquals(rect.hashCode(), copy.hashCode());

        var restored = UVAnimationSetting.SpriteRect.fromNBT(rect.toNBT());
        assertEquals(rect, restored);
    }

    @Test
    void vertexAnimationPhaseFlagsAreIndependentBits() {
        var va = new VertexAnimation(new float[8], 1, 1);
        for (int mask = 0; mask < 8; mask++) {
            boolean interp = (mask & 1) != 0;
            boolean clamp = (mask & 2) != 0;
            boolean custom = (mask & 4) != 0;
            va.setPhase(0.25f, 0.5f, 1.5f, interp, clamp, custom);
            assertEquals(interp, va.interpolates(), "interp mismatch for mask=" + mask);
            assertEquals(clamp, va.clamps(), "clamp mismatch for mask=" + mask);
            assertEquals(custom, va.usesCustomPhase(), "custom mismatch for mask=" + mask);
        }
    }

    @Test
    void vertexAnimationSnapFlagRoundTripsNormalAndDetectsDiscontinuity() {
        float[][] normals = {
                {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1},
                {0.57735f, 0.57735f, 0.57735f}, {-0.57735f, 0.57735f, -0.57735f}
        };
        float[] out = new float[3];
        for (float[] n : normals) {
            float plain = VertexAnimationBake.packNormal(n[0], n[1], n[2], false);
            float snapped = VertexAnimationBake.packNormal(n[0], n[1], n[2], true);
            assertFalse(VertexAnimationBake.isSnap(plain));
            assertTrue(VertexAnimationBake.isSnap(snapped));

            VertexAnimationBake.unpackNormal(snapped, out);
            float dot = out[0] * n[0] + out[1] * n[1] + out[2] * n[2];
            assertTrue(dot > 0.9995f, "Snap normal round-trip drifted: dot=" + dot);
        }

        // Bake a 1-joint skinned triangle jumping by 10 blocks between frames 1 and 2
        var skBuilder = new Skeleton.Builder();
        skBuilder.joint(0, -1, "root", new float[]{0, 0, 0, 0, 0, 0, 1, 1, 1, 1}, 0);
        skBuilder.inverseBind(0, new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0}, 0);
        var skeleton = new Skeleton[1];
        skBuilder.sortInto(skeleton);

        var mesh = new PhotonMesh.Builder().triangle(
                new float[]{0, 0, 0, 0, 0, 0, 0, 1},
                new float[]{1, 0, 0, 1, 0, 0, 0, 1},
                new float[]{0, 1, 0, 0, 1, 0, 0, 1}).build();
        var joints = new int[mesh.vertexCount() * MeshSkin.INFLUENCES];
        var weights = new float[joints.length];
        for (int v = 0; v < mesh.vertexCount(); v++) {
            weights[v * MeshSkin.INFLUENCES] = 1f;
        }
        var channel = new AnimationClip.Channel(
                0,
                AnimationClip.Path.TRANSLATION,
                AnimationClip.Interpolation.STEP,
                new float[]{0f, 0.5f, 1.0f},
                new float[]{0, 0, 0, 0, 0.1f, 0, 0, 10f, 0});
        var clip = new AnimationClip("jump", List.of(channel));
        var skinned = new SkinnedModel(mesh, new MeshSkin(joints, weights), skeleton[0], List.of(clip));

        var tableNoSnap = VertexAnimationBake.bake(skinned, clip, 2, 0f);
        var tableWithSnap = VertexAnimationBake.bake(skinned, clip, 2, 1.0f);
        assertNotNull(tableNoSnap);
        assertNotNull(tableWithSnap);

        int rowStride = mesh.vertexCount() * VertexAnimationBake.FLOATS_PER_TEXEL;
        assertFalse(VertexAnimationBake.isSnap(tableWithSnap[3]));
        assertTrue(VertexAnimationBake.isSnap(tableWithSnap[rowStride + 3]));
        assertFalse(VertexAnimationBake.isSnap(tableNoSnap[rowStride + 3]));
    }

    /** Every tile channel's accessor reads the slot and components the registry packs it at, in every variant. */
    @Test
    void everyTileChannelAccessorReadsItsSlot() throws IOException {
        String glsl;
        try (var in = Objects.requireNonNull(
                Phase3RenderingTest.class.getResourceAsStream("/assets/photon/shaders/include/particle.glsl"))) {
            glsl = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        int start = glsl.indexOf("#if defined(PARTICLE_INSTANCE) || defined(PARTICLE_MODEL_INSTANCE) || defined(PHOTON_CPU_DATA)");
        assertTrue(start >= 0);
        var tile = glsl.substring(start, glsl.indexOf("#elif", start));
        for (var channel : PhotonGpuChannels.CHANNELS) {
            var accessor = channel.glslAccessor() + "()";
            var declaration = Pattern.compile("(?m)^(float|int|vec3|vec4)\\s+" + channel.glslAccessor() + "\\(\\)\\s*\\{");
            assertEquals(4, declaration.matcher(glsl).results().count(), accessor + " is declared once in each of the four accessor blocks");
            if (!channel.uploadable() || !channel.supported().contains(PhotonGpuChannels.Kind.TILE)) continue;
            var ref = PhotonGpuChannels.slotOf(PhotonGpuChannels.Kind.TILE, channel);
            var read = "PHOTON_DATA_SLOT(" + ref.slot() + ")" + (channel.floats() == 4 ? ";"
                    : "." + "xyzw".substring(ref.component(), ref.component() + channel.floats()) + ";");
            int line = tile.indexOf(" " + accessor);
            assertTrue(line >= 0, accessor);
            var body = tile.substring(line, tile.indexOf('\n', line));
            assertTrue(body.contains("return " + read), accessor + " reads " + read + ": " + body.trim());
        }
    }

    /** The names and markers the Java side writes and the shader reads; a rename on one side alone draws garbage. */
    @Test
    void particleGlslReadsWhatTheJavaSideWrites() throws IOException {
        try (var in = Objects.requireNonNull(
                Phase3RenderingTest.class.getResourceAsStream("/assets/photon/shaders/include/particle.glsl"))) {
            var glsl = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(glsl.contains("iRot.w == " + TileParticleRenderer.AXES_MARKER),
                    "the explicit-axes marker must match TileParticleRenderer.AXES_MARKER");
            // 26.1: the per-draw values are members of the draw's PhotonInstanceInfo block (PhotonInstanceUniforms),
            // not loose uniforms
            // every declaration of the block: the four ints in the order PhotonInstanceUniforms.Values writes them
            var header = "layout(std140) uniform " + PhotonInstanceUniforms.BLOCK + " {";
            int blocks = 0;
            for (int at = glsl.indexOf(header); at >= 0; at = glsl.indexOf(header, at + 1)) {
                var body = glsl.substring(at, glsl.indexOf("};", at));
                int last = -1;
                for (var member : List.of("PhotonDataTexels", "PhotonUvAnimMask", "PhotonInstanceBase",
                        "PhotonHasMeshAttr")) {
                    int index = body.indexOf("int " + member + ";");
                    assertTrue(index > last, member + " out of order in block " + blocks);
                    last = index;
                }
                blocks++;
            }
            assertEquals(2, blocks, "the quad's and the model's blocks");
            assertTrue(glsl.contains("gl_InstanceIndex + PhotonInstanceBase"));
            var uvFrame = PhotonGpuChannels.slotOf(PhotonGpuChannels.Kind.TILE,
                    Objects.requireNonNull(PhotonGpuChannels.byId("addition_gpu_data.uv_frame")));
            var uvNext = PhotonGpuChannels.slotOf(PhotonGpuChannels.Kind.TILE,
                    Objects.requireNonNull(PhotonGpuChannels.byId("addition_gpu_data.uv_frame_next")));
            assertTrue(glsl.contains("photon_data_uv_frame()        { return PHOTON_DATA_SLOT(" + uvFrame.slot() + "); }"));
            assertTrue(glsl.contains("photon_data_uv_frame_next()   { return PHOTON_DATA_SLOT(" + uvNext.slot() + "); }"));
        }
    }
}
