package com.lowdragmc.photon.client.compat.iris;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    @Test
    void sourcesWithoutMainReachNothing() {
        assertTrue(GlslReach.of("float f() { return 1.0; }").functions().isEmpty());
        assertTrue(GlslReach.of("").functions().isEmpty());
        assertFalse(GlslReach.of("void main() {}").functions().isEmpty());
    }
}
