package com.lowdragmc.photon.client.compat.iris;

import com.lowdragmc.photon.client.compat.iris.GlslReach.Storage;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlslReachTest {

    @Test
    void onlyWhatMainCallsCounts() {
        var reach = GlslReach.of("""
                #version 330
                struct Light { vec3 color; };
                layout(std140) uniform Block { mat4 view; };
                float curve(float x) { return x / (x + 1.0); }
                vec3 tonemap(vec3 c) { return vec3(curve(c.r), curve(c.g), curve(c.b)); }
                vec3 ACESFilm(vec3 c) { return tonemap(c); }
                void main() {
                    if (true) { gl_FragColor = vec4(tonemap(vec3(1.0)), 1.0); }
                }
                """);
        assertEquals(Set.of("main", "tonemap", "curve"), reach.functions());
    }

    @Test
    void overloadsAreAllFollowed() {
        var reach = GlslReach.of("""
                float lum(vec3 c) { return c.g; }
                float a() { return 1.0; }
                float lum(float c) { return a(); }
                void main() { lum(vec3(0.0)); }
                """);
        assertTrue(reach.functions().contains("a"));
    }

    @Test
    void commentsHoldNoCalls() {
        var reach = GlslReach.of("""
                void unused() { }
                void main() { // unused();
                    /* unused(); { */
                }
                """);
        assertEquals(Set.of("main"), reach.functions());
    }

    @Test
    void aMacroInFrontOfTheBodyDoesNotHideMain() {
        var reach = GlslReach.of("vec3 f(vec3 a, vec2 b) \n { return a; }\nvoid main ( ) {\n f(vec3(0), vec2(0)); }");
        assertEquals(Set.of("main", "f"), reach.functions());
    }

    @Test
    void storesAndLoadsOfImagesAreToldApart() {
        var reach = GlslReach.of("""
                layout(rgba16f) uniform image2D colorimg3;
                layout(rgba16f) uniform image2D colorimg5;
                layout(rgba16f) uniform image2D colorimg7;
                void idle() { imageStore(colorimg7, ivec2(0), vec4(0)); }
                void main() {
                    vec4 old = imageLoad(colorimg5, ivec2(0));
                    imageStore( colorimg3, ivec2(0), old);
                }
                """);
        assertEquals(Set.of(3), reach.storedImages());
        assertEquals(Set.of(5), reach.loadedImages());
    }

    private static Storage storage(String declaration, String statement) {
        String source = declaration + "\nvoid idle() { other.value = 1.0; }\nvoid main() { " + statement + " }";
        return GlslReach.of(source).storage(source);
    }

    @Test
    void writesToStorageBuffersAreSeen() {
        String named = "layout(std430, binding = 3) buffer Exposure { float value; vec4 bins[256]; } exposure;";
        assertEquals(Storage.OVERWRITTEN, storage(named, "exposure.value = 1.0;"));
        assertEquals(Storage.CARRIED_ON, storage(named, "exposure.bins[gl_FragCoord.x > 0 ? 1 : 2].x += 1.0;"));
        assertEquals(Storage.UNTOUCHED, storage(named, "float a = exposure.value; if (exposure.value == 1.0) discard;"));
        String loose = "layout(std430) coherent buffer Bins { uint count, total; uint bins[]; };";
        assertEquals(Storage.OVERWRITTEN, storage(loose, "for (int j = 0; j < 4; j++) bins[index * 4 + j] = uint(0);"));
        assertEquals(Storage.CARRIED_ON, storage(loose, "atomicAdd(bins[3], 1u);"));
        assertEquals(Storage.CARRIED_ON, storage(loose, "count++;"));
        assertEquals(Storage.CARRIED_ON, storage(loose, "uint next = ++count;"));
        assertEquals(Storage.CARRIED_ON, storage(loose, "total |= 1u;"));
        assertEquals(Storage.UNTOUCHED, storage(loose, "uint sum = count + total; bool b = count <= total;"));
    }

    @Test
    void aValueMadeFromTheOldOneIsNotJustOverwritten() {
        String block = "layout(std430) buffer Exposure { float value; float speed; };";
        assertEquals(Storage.CARRIED_ON, storage(block, "value = mix(value, 1.0, 0.1);"));
        assertEquals(Storage.CARRIED_ON, storage(block, "float old = value; value = old * 0.9;"));
        assertEquals(Storage.OVERWRITTEN, storage(block, "float a = speed; value = 1.0;"));
        assertEquals(Storage.CARRIED_ON, storage(block, "speed = 2.0; value += 1.0;"));
    }

    @Test
    void whatIsReadOnlyOrNeverReachedStoresNothing() {
        assertEquals(Storage.UNTOUCHED, storage("layout(std430) readonly buffer Exposure { float value; } exposure;", "exposure.value;"));
        assertEquals(Storage.UNTOUCHED, storage("buffer Other { float value; } other;", "discard;"));
        assertEquals(Storage.UNTOUCHED, storage("uniform Block { float value; };", "float value = 1.0;"));
    }

    /** The player waits for this: packs have programs of several hundred thousand characters, tables in them included. */
    @Test
    void longSourcesTakeNoLongerThanTheirLength() {
        String table = "const float TABLE[] = float[](" + "0.123456, ".repeat(60_000) + "0.0);\n";
        String source = table + "/* " + "* ".repeat(60_000) + "*/" + " ".repeat(200_000)
                + "layout(std430) buffer Exposure { float value; } exposure;\n" + "float f(float x) { return x * TABLE[3]; }\n".repeat(5_000)
                + "void main() { float a = " + "f(".repeat(20_000) + "1.0" + ")".repeat(20_000) + "; exposure.value = a; }";
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            var reach = GlslReach.of(source);
            assertEquals(Set.of("main", "f"), reach.functions());
            assertEquals(Storage.OVERWRITTEN, reach.storage(source));
            assertTrue(reach.storedImages().isEmpty());
            assertTrue(reach.loadedImages().isEmpty());
        });
    }

    @Test
    void sourcesWithoutMainReachNothing() {
        assertTrue(GlslReach.of("float f() { return 1.0; }").functions().isEmpty());
        assertTrue(GlslReach.of("").functions().isEmpty());
        assertFalse(GlslReach.of("void main() {}").functions().isEmpty());
    }
}
