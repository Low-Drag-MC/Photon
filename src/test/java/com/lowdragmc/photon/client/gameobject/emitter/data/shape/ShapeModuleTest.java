package com.lowdragmc.photon.client.gameobject.emitter.data.shape;

import com.lowdragmc.photon.client.gameobject.emitter.data.model.GltfMeshParser;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class ShapeModuleTest {

    @Test
    void shapeTextureImageDataNearestBilinearWrapAndClamp() {
        // 2x2 image:
        // (0,0)=red opaque, (1,0)=green opaque
        // (0,1)=blue half-alpha, (1,1)=white transparent
        int[] pixels = {
                0xFFFF0000, 0xFF00FF00,
                0x800000FF, 0x00FFFFFF
        };
        var img = new ShapeTextureCache.ImageData(2, 2, pixels);

        assertEquals(0xFFFF0000, img.sample(0f, 0f, false, false));
        assertEquals(0xFF00FF00, img.sample(0.99f, 0f, false, false));
        assertEquals(0x800000FF, img.sample(0f, 0.99f, false, false));
        assertEquals(0x00FFFFFF, img.sample(0.99f, 0.99f, false, false));

        // Clamp out-of-range UVs vs wrap UVs
        assertEquals(0xFFFF0000, img.sample(-0.25f, 0f, false, false));
        assertEquals(0xFF00FF00, img.sample(-0.25f, 0f, false, true)); // -0.25 wraps to 0.75 -> x=1

        // Bilinear center of 2x2 averages all four corners:
        // R=(255+0+0+255)/4=128, G=(0+255+0+255)/4=128, B=(0+0+255+255)/4=128, A=(255+255+128+0)/4=160
        int mid = img.sample(0.5f, 0.5f, true, false);
        assertEquals(160, (mid >>> 24) & 0xFF, 2);
        assertEquals(128, (mid >>> 16) & 0xFF, 2);
        assertEquals(128, (mid >>> 8) & 0xFF, 2);
        assertEquals(128, mid & 0xFF, 2);
    }

    @Test
    void shapeTextureSettingClipChannelsAndColorAlphaMasks() {
        int[] pixels = {0x40C08020}; // A=64 (~0.25), R=192 (~0.75), G=128 (~0.50), B=32 (~0.125)
        var img = new ShapeTextureCache.ImageData(1, 1, pixels);

        var setting = new ShapeTextureSetting();
        setting.setBilinear(false);
        setting.setClipChannel(ShapeTextureSetting.ClipChannel.Alpha);
        setting.setClipThreshold(0.3f);
        assertNull(setting.evaluate(img, 0.5f, 0.5f, false), "Alpha 0.25 <= 0.3 should clip");

        setting.setClipChannel(ShapeTextureSetting.ClipChannel.Red);
        setting.setClipThreshold(0.5f);
        Integer passRed = setting.evaluate(img, 0.5f, 0.5f, false);
        assertNotNull(passRed, "Red 0.75 > 0.5 should pass");
        assertEquals(0x40C08020, passRed.intValue());

        setting.setColorAffectsParticles(false);
        setting.setAlphaAffectsParticles(true);
        assertEquals(0x40FFFFFF, setting.evaluate(img, 0.5f, 0.5f, false).intValue());

        setting.setColorAffectsParticles(true);
        setting.setAlphaAffectsParticles(false);
        assertEquals(0xFFC08020, setting.evaluate(img, 0.5f, 0.5f, false).intValue());

        assertNull(setting.evaluate(img, Float.NaN, 0.5f, false));

        // clipThreshold == 0 must NOT reject alpha=0 pixels even when wrap=true (Mesh parity)
        var transparentImg = new ShapeTextureCache.ImageData(1, 1, new int[]{0x00112233});
        var noClip = new ShapeTextureSetting();
        noClip.setClipThreshold(0f);
        noClip.setAlphaAffectsParticles(true);
        assertEquals(0x00112233, noClip.evaluate(transparentImg, 0.5f, 0.5f, true).intValue());
        assertEquals(0x00112233, noClip.evaluate(transparentImg, 0.5f, 0.5f, false).intValue());
    }

    @Test
    void shapeTextureCacheBoundsOverflowAndNanSafety() {
        var img = new ShapeTextureCache.ImageData(2, 2, new int[]{0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFFFF});
        assertEquals(0, img.sample(Float.NaN, 0.5f, true, false));
        assertEquals(0, img.sample(0.5f, Float.POSITIVE_INFINITY, false, true));
        assertThrows(IllegalArgumentException.class,
                () -> new ShapeTextureCache.ImageData(Integer.MAX_VALUE, 2, new int[4]));

        ShapeTextureCache.clear();
        try {
            var tiny = new ShapeTextureCache.ImageData(1, 1, new int[]{0xFF123456});
            for (int i = 0; i < 40; i++) {
                ShapeTextureCache.putSynthetic(ResourceLocation.fromNamespaceAndPath("photon", "lru_" + i), tiny);
            }
            // Most recent entries remain cached; earliest evicted when > MAX_ENTRIES (32)
            assertSame(tiny, ShapeTextureCache.get(ResourceLocation.fromNamespaceAndPath("photon", "lru_39")));
            assertNull(ShapeTextureCache.get(ResourceLocation.fromNamespaceAndPath("photon", "lru_0")));
        } finally {
            ShapeTextureCache.clear();
        }
    }

    @Test
    void aShapeTextureThatFailedIsDecodedAgainOnlyOnceTheRetryDelayPassed() {
        var location = ResourceLocation.fromNamespaceAndPath("photon", "late_pack");
        var image = new ShapeTextureCache.ImageData(1, 1, new int[]{0xFF654321});
        var decodes = new int[1];
        var available = new boolean[1];
        java.util.function.Function<ResourceLocation, ShapeTextureCache.ImageData> decoder = loc -> {
            decodes[0]++;
            return available[0] ? image : null;
        };
        ShapeTextureCache.clear();
        try {
            assertNull(ShapeTextureCache.get(location, decoder, () -> 0L));
            available[0] = true;
            assertNull(ShapeTextureCache.get(location, decoder, () -> ShapeTextureCache.RETRY_NANOS - 1));
            assertEquals(1, decodes[0], "a failure is not decoded again every spawn");
            assertSame(image, ShapeTextureCache.get(location, decoder, () -> ShapeTextureCache.RETRY_NANOS));
            assertSame(image, ShapeTextureCache.get(location, decoder, () -> 10 * ShapeTextureCache.RETRY_NANOS));
            assertEquals(2, decodes[0], "a success stays cached");
        } finally {
            ShapeTextureCache.clear();
        }
    }

    @Test
    void aShapeTextureThatIsThereButUnreadableIsNotDecodedAgainUntilTheCacheClears() {
        var location = ResourceLocation.fromNamespaceAndPath("photon", "huge_or_corrupt");
        var decodes = new int[1];
        java.util.function.Function<ResourceLocation, ShapeTextureCache.ImageData> decoder = loc -> {
            decodes[0]++;
            return ShapeTextureCache.UNREADABLE;
        };
        ShapeTextureCache.clear();
        try {
            assertNull(ShapeTextureCache.get(location, decoder, () -> 0L));
            assertNull(ShapeTextureCache.get(location, decoder, () -> 100 * ShapeTextureCache.RETRY_NANOS));
            assertEquals(1, decodes[0], "a texture that can't be used is not decoded every two seconds");
            ShapeTextureCache.clear();
            assertNull(ShapeTextureCache.get(location, decoder, () -> 0L));
            assertEquals(2, decodes[0], "a resource reload tries it again");
        } finally {
            ShapeTextureCache.clear();
        }
    }

    @Test
    void aDecodeThatStartedBeforeAResourceReloadDoesNotCacheTheOldImage() {
        var location = ResourceLocation.fromNamespaceAndPath("photon", "reloaded_mid_decode");
        var stale = new ShapeTextureCache.ImageData(1, 1, new int[]{0xFF000001});
        var fresh = new ShapeTextureCache.ImageData(1, 1, new int[]{0xFF000002});
        var decodes = new int[1];
        ShapeTextureCache.clear();
        try {
            assertSame(stale, ShapeTextureCache.get(location, loc -> {
                decodes[0]++;
                ShapeTextureCache.clear(); // the reload lands while this decode is under way
                return stale;
            }, () -> 0L), "the caller still gets what it decoded");
            assertSame(fresh, ShapeTextureCache.get(location, loc -> {
                decodes[0]++;
                return fresh;
            }, () -> 0L));
            assertEquals(2, decodes[0], "the image read before the reload was not kept");
        } finally {
            ShapeTextureCache.clear();
        }
    }

    @Test
    void invalidatingOneShapeTextureDecodesItAgainAndKeepsTheOthers() {
        var changed = ResourceLocation.fromNamespaceAndPath("photon", "edited_in_place");
        var unusable = ResourceLocation.fromNamespaceAndPath("photon", "fixed_in_place");
        var other = ResourceLocation.fromNamespaceAndPath("photon", "untouched");
        var before = new ShapeTextureCache.ImageData(1, 1, new int[]{0xFF000001});
        var after = new ShapeTextureCache.ImageData(1, 1, new int[]{0xFF000002});
        var current = new ShapeTextureCache.ImageData[]{before};
        var decodes = new int[1];
        java.util.function.Function<ResourceLocation, ShapeTextureCache.ImageData> decoder = loc -> {
            decodes[0]++;
            return loc.equals(unusable) && current[0] == before ? ShapeTextureCache.UNREADABLE : current[0];
        };
        ShapeTextureCache.clear();
        try {
            assertSame(before, ShapeTextureCache.get(changed, decoder, () -> 0L));
            assertNull(ShapeTextureCache.get(unusable, decoder, () -> 0L));
            assertSame(before, ShapeTextureCache.get(other, decoder, () -> 0L));
            current[0] = after;
            ShapeTextureCache.invalidate(changed);
            ShapeTextureCache.invalidate(unusable);
            assertSame(after, ShapeTextureCache.get(changed, decoder, () -> 0L));
            assertSame(after, ShapeTextureCache.get(unusable, decoder, () -> 0L));
            assertSame(before, ShapeTextureCache.get(other, decoder, () -> 0L));
            assertEquals(5, decodes[0], "only the invalidated two were decoded again");

            assertSame(before, ShapeTextureCache.get(ResourceLocation.fromNamespaceAndPath("photon", "mid_decode"), loc -> {
                ShapeTextureCache.invalidate(loc);
                return before;
            }, () -> 0L), "the caller still gets what it decoded");
            assertSame(after, ShapeTextureCache.get(ResourceLocation.fromNamespaceAndPath("photon", "mid_decode"),
                    decoder, () -> 0L), "but the image read before the invalidation was not kept");
        } finally {
            ShapeTextureCache.clear();
        }
    }

    @Test
    void gltfMixedPrimitiveAttributesVec3NormalizedColorAndFlipV() throws IOException {
        byte[] glb = buildMixedAttributeGlb();
        PhotonMesh mesh = GltfMeshParser.parse(new ByteArrayInputStream(glb), true);

        assertEquals(2, mesh.submeshCount());
        float[] colors = mesh.vertexColors();
        assertNotNull(colors);
        assertEquals(mesh.vertexCount() * 4, colors.length);
        // Primitive 0 lacked COLOR_0 -> padded with opaque white (1,1,1,1)
        assertEquals(1f, colors[0], 1e-4f);
        assertEquals(1f, colors[1], 1e-4f);
        assertEquals(1f, colors[2], 1e-4f);
        assertEquals(1f, colors[3], 1e-4f);
        // Primitive 1 had UNSIGNED_BYTE normalized VEC3 (255, 0, 128) -> (1, 0, ~0.502, 1)
        int v3 = 3 * 4;
        assertEquals(1f, colors[v3], 1e-3f);
        assertEquals(0f, colors[v3 + 1], 1e-3f);
        assertEquals(128f / 255f, colors[v3 + 2], 1e-3f);
        assertEquals(1f, colors[v3 + 3], 1e-4f);

        // TEXCOORD_1 padded with (0,0) for primitive 0 and flipV applied (1 - 0.25 = 0.75) for primitive 1
        float[] uv1 = mesh.extraUv(1);
        assertNotNull(uv1);
        assertEquals(0f, uv1[0], 1e-4f);
        assertEquals(0f, uv1[1], 1e-4f);
        assertEquals(0.4f, uv1[3 * 2], 1e-4f);
        assertEquals(0.75f, uv1[3 * 2 + 1], 1e-4f);
    }

    @Test
    void builderClosesTrailingSubmeshAutomatically() {
        var b = new PhotonMesh.Builder();
        int a0 = b.vertex(0, 0, 0, 0, 0, 0, 0, 1, 1f);
        int a1 = b.vertex(1, 0, 0, 1, 0, 0, 0, 1, 1f);
        int a2 = b.vertex(0, 1, 0, 0, 1, 0, 0, 1, 1f);
        b.triangle(a0, a1, a2).endSubmesh();
        int b0 = b.vertex(0, 0, 1, 0, 0, 0, 0, 1, 1f);
        int b1 = b.vertex(1, 0, 1, 1, 0, 0, 0, 1, 1f);
        int b2 = b.vertex(0, 1, 1, 0, 1, 0, 0, 1, 1f);
        b.triangle(b0, b1, b2); // intentionally omit final endSubmesh()
        PhotonMesh mesh = b.build();
        assertEquals(2, mesh.submeshCount());
        assertEquals(0, mesh.submeshIndexStart(0));
        assertEquals(3, mesh.submeshIndexEnd(0));
        assertEquals(3, mesh.submeshIndexStart(1));
        assertEquals(6, mesh.submeshIndexEnd(1));
    }

    @Test
    void photonMeshOptionalStreamsAndGltfMultiSubmeshColorsExtraUv() throws IOException {
        byte[] glb = buildTwoPrimitiveGlb();
        PhotonMesh mesh = GltfMeshParser.parse(new ByteArrayInputStream(glb), false);

        assertEquals(2, mesh.submeshCount());
        assertEquals(0, mesh.submeshIndexStart(0));
        assertEquals(3, mesh.submeshIndexEnd(0));
        assertEquals(3, mesh.submeshIndexStart(1));
        assertEquals(6, mesh.submeshIndexEnd(1));

        float[] colors = mesh.vertexColors();
        assertNotNull(colors);
        // Primitive 0 vertex 0 color: red (1, 0, 0, 1)
        assertEquals(1f, colors[0], 1e-4f);
        assertEquals(0f, colors[1], 1e-4f);
        assertEquals(0f, colors[2], 1e-4f);
        assertEquals(1f, colors[3], 1e-4f);
        // Primitive 1 vertex 3 color: green half-alpha (0, 1, 0, 0.5)
        assertEquals(0f, colors[3 * 4], 1e-4f);
        assertEquals(1f, colors[3 * 4 + 1], 1e-4f);
        assertEquals(0.5f, colors[3 * 4 + 3], 1e-4f);

        // TEXCOORD_1 present, TEXCOORD_2 absent
        float[] uv1 = mesh.extraUv(1);
        assertNotNull(uv1);
        assertNull(mesh.extraUv(2));
        assertEquals(0.25f, uv1[0], 1e-4f);
        assertEquals(0.75f, uv1[1], 1e-4f);

        // withGeometry shares optional topology/color/extraUv streams without copying
        PhotonMesh skinned = mesh.withGeometry(mesh.geometry(), null, 1L);
        assertEquals(2, skinned.submeshCount());
        assertSame(colors, skinned.vertexColors());
        assertSame(uv1, skinned.extraUv(1));
    }

    private static byte[] buildTwoPrimitiveGlb() throws IOException {
        // Binary buffer layout (all 4-byte aligned):
        // 0:  6 * vec3 positions  (72 bytes)  offset 0
        // 1:  6 * vec3 normals    (72 bytes)  offset 72
        // 2:  6 * vec2 uv0        (48 bytes)  offset 144
        // 3:  6 * vec2 uv1        (48 bytes)  offset 192
        // 4:  6 * vec4 color0     (96 bytes)  offset 240
        // 5:  3 * uint16 indices  (6 bytes + 2 pad = 8 bytes) offset 336
        // 6:  3 * uint16 indices  (6 bytes + 2 pad = 8 bytes) offset 344
        // Total = 352 bytes
        var bin = ByteBuffer.allocate(352).order(ByteOrder.LITTLE_ENDIAN);
        float[] pos = {
                0, 0, 0,  1, 0, 0,  0, 1, 0,
                0, 0, 2,  1, 0, 2,  0, 1, 2
        };
        for (float f : pos) bin.putFloat(f);
        float[] nrm = {
                0, 0, 1,  0, 0, 1,  0, 0, 1,
                0, 1, 0,  0, 1, 0,  0, 1, 0
        };
        for (float f : nrm) bin.putFloat(f);
        float[] uv0 = {
                0, 0,  1, 0,  0, 1,
                0, 0,  1, 0,  0, 1
        };
        for (float f : uv0) bin.putFloat(f);
        float[] uv1 = {
                0.25f, 0.75f,  0.5f, 0.5f,  0.75f, 0.25f,
                0.1f, 0.9f,    0.2f, 0.8f,  0.3f, 0.7f
        };
        for (float f : uv1) bin.putFloat(f);
        float[] col = {
                1, 0, 0, 1,  1, 0, 0, 1,  1, 0, 0, 1,
                0, 1, 0, 0.5f,  0, 1, 0, 0.5f,  0, 1, 0, 0.5f
        };
        for (float f : col) bin.putFloat(f);
        bin.putShort((short) 0).putShort((short) 1).putShort((short) 2).putShort((short) 0);
        bin.putShort((short) 0).putShort((short) 1).putShort((short) 2).putShort((short) 0);

        String json = """
                {
                  "asset": { "version": "2.0" },
                  "buffers": [ { "byteLength": 352 } ],
                  "bufferViews": [
                    { "buffer": 0, "byteOffset": 0,   "byteLength": 36 },
                    { "buffer": 0, "byteOffset": 36,  "byteLength": 36 },
                    { "buffer": 0, "byteOffset": 72,  "byteLength": 36 },
                    { "buffer": 0, "byteOffset": 108, "byteLength": 36 },
                    { "buffer": 0, "byteOffset": 144, "byteLength": 24 },
                    { "buffer": 0, "byteOffset": 168, "byteLength": 24 },
                    { "buffer": 0, "byteOffset": 192, "byteLength": 24 },
                    { "buffer": 0, "byteOffset": 216, "byteLength": 24 },
                    { "buffer": 0, "byteOffset": 240, "byteLength": 48 },
                    { "buffer": 0, "byteOffset": 288, "byteLength": 48 },
                    { "buffer": 0, "byteOffset": 336, "byteLength": 6 },
                    { "buffer": 0, "byteOffset": 344, "byteLength": 6 }
                  ],
                  "accessors": [
                    { "bufferView": 0,  "componentType": 5126, "count": 3, "type": "VEC3" },
                    { "bufferView": 1,  "componentType": 5126, "count": 3, "type": "VEC3" },
                    { "bufferView": 2,  "componentType": 5126, "count": 3, "type": "VEC3" },
                    { "bufferView": 3,  "componentType": 5126, "count": 3, "type": "VEC3" },
                    { "bufferView": 4,  "componentType": 5126, "count": 3, "type": "VEC2" },
                    { "bufferView": 5,  "componentType": 5126, "count": 3, "type": "VEC2" },
                    { "bufferView": 6,  "componentType": 5126, "count": 3, "type": "VEC2" },
                    { "bufferView": 7,  "componentType": 5126, "count": 3, "type": "VEC2" },
                    { "bufferView": 8,  "componentType": 5126, "count": 3, "type": "VEC4" },
                    { "bufferView": 9,  "componentType": 5126, "count": 3, "type": "VEC4" },
                    { "bufferView": 10, "componentType": 5123, "count": 3, "type": "SCALAR" },
                    { "bufferView": 11, "componentType": 5123, "count": 3, "type": "SCALAR" }
                  ],
                  "meshes": [{
                    "primitives": [
                      { "attributes": { "POSITION": 0, "NORMAL": 2, "TEXCOORD_0": 4, "TEXCOORD_1": 6, "COLOR_0": 8 }, "indices": 10 },
                      { "attributes": { "POSITION": 1, "NORMAL": 3, "TEXCOORD_0": 5, "TEXCOORD_1": 7, "COLOR_0": 9 }, "indices": 11 }
                    ]
                  }],
                  "nodes": [ { "mesh": 0 } ],
                  "scenes": [ { "nodes": [ 0 ] } ],
                  "scene": 0
                }
                """;
        byte[] jsonBytes = json.getBytes(StandardCharsets.UTF_8);
        int jsonPad = (4 - (jsonBytes.length & 3)) & 3;
        int jsonChunkLen = jsonBytes.length + jsonPad;
        byte[] binBytes = bin.array();
        int totalLen = 12 + 8 + jsonChunkLen + 8 + binBytes.length;

        var out = new ByteArrayOutputStream(totalLen);
        var hdr = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN);
        hdr.putInt(0x46546C67).putInt(2).putInt(totalLen);
        out.write(hdr.array());

        var jHdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        jHdr.putInt(jsonChunkLen).putInt(0x4E4F534A);
        out.write(jHdr.array());
        out.write(jsonBytes);
        for (int i = 0; i < jsonPad; i++) out.write(' ');

        var bHdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        bHdr.putInt(binBytes.length).putInt(0x004E4942);
        out.write(bHdr.array());
        out.write(binBytes);
        return out.toByteArray();
    }

    private static byte[] buildMixedAttributeGlb() throws IOException {
        // 0..71: 6 * vec3 positions
        // 72..95: 3 * vec2 uv1 (for primitive 1 only)
        // 96..107: 3 * ubyte3 color0 (9 bytes + 3 pad = 12 bytes, primitive 1 only)
        // 108..115: 3 * uint16 indices (6 + 2 pad)
        // Total = 116 bytes
        var bin = ByteBuffer.allocate(116).order(ByteOrder.LITTLE_ENDIAN);
        float[] pos = {
                0, 0, 0,  1, 0, 0,  0, 1, 0,
                0, 0, 2,  1, 0, 2,  0, 1, 2
        };
        for (float f : pos) bin.putFloat(f);
        float[] uv1 = {0.4f, 0.25f, 0.6f, 0.25f, 0.5f, 0.75f};
        for (float f : uv1) bin.putFloat(f);
        for (int i = 0; i < 3; i++) {
            bin.put((byte) 255).put((byte) 0).put((byte) 128);
        }
        bin.put((byte) 0).put((byte) 0).put((byte) 0);
        bin.putShort((short) 0).putShort((short) 1).putShort((short) 2).putShort((short) 0);

        String json = """
                {
                  "asset": { "version": "2.0" },
                  "buffers": [ { "byteLength": 116 } ],
                  "bufferViews": [
                    { "buffer": 0, "byteOffset": 0,   "byteLength": 36 },
                    { "buffer": 0, "byteOffset": 36,  "byteLength": 36 },
                    { "buffer": 0, "byteOffset": 72,  "byteLength": 24 },
                    { "buffer": 0, "byteOffset": 96,  "byteLength": 9 },
                    { "buffer": 0, "byteOffset": 108, "byteLength": 6 }
                  ],
                  "accessors": [
                    { "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3" },
                    { "bufferView": 1, "componentType": 5126, "count": 3, "type": "VEC3" },
                    { "bufferView": 2, "componentType": 5126, "count": 3, "type": "VEC2" },
                    { "bufferView": 3, "componentType": 5121, "normalized": true, "count": 3, "type": "VEC3" },
                    { "bufferView": 4, "componentType": 5123, "count": 3, "type": "SCALAR" }
                  ],
                  "meshes": [{
                    "primitives": [
                      { "attributes": { "POSITION": 0 }, "indices": 4 },
                      { "attributes": { "POSITION": 1, "TEXCOORD_1": 2, "COLOR_0": 3 }, "indices": 4 }
                    ]
                  }],
                  "nodes": [ { "mesh": 0 } ],
                  "scenes": [ { "nodes": [ 0 ] } ],
                  "scene": 0
                }
                """;
        byte[] jsonBytes = json.getBytes(StandardCharsets.UTF_8);
        int jsonPad = (4 - (jsonBytes.length & 3)) & 3;
        int jsonChunkLen = jsonBytes.length + jsonPad;
        byte[] binBytes = bin.array();
        int totalLen = 12 + 8 + jsonChunkLen + 8 + binBytes.length;

        var out = new ByteArrayOutputStream(totalLen);
        var hdr = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN);
        hdr.putInt(0x46546C67).putInt(2).putInt(totalLen);
        out.write(hdr.array());
        var jHdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        jHdr.putInt(jsonChunkLen).putInt(0x4E4F534A);
        out.write(jHdr.array());
        out.write(jsonBytes);
        for (int i = 0; i < jsonPad; i++) out.write(' ');
        var bHdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        bHdr.putInt(binBytes.length).putInt(0x004E4942);
        out.write(bHdr.array());
        out.write(binBytes);
        return out.toByteArray();
    }
}
