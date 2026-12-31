package com.lowdragmc.photon.client.vfx.attribute;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttributeLayoutTest {
    private static final VFXAttribute HEAT = VFXAttribute.custom("heat", GlslType.FLOAT);
    private static final VFXAttribute HOT = VFXAttribute.custom("hot", GlslType.BOOL);

    @Test
    void theWideOnesComeFirstAndNothingOverlaps() {
        var layout = new AttributeLayout(List.of(HEAT, VFXAttributes.POSITION, HOT, VFXAttributes.COLOR, VFXAttributes.VELOCITY));
        assertEquals(4 + 3 + 3 + 1 + 1, layout.stride());
        assertEquals(0, layout.offset(VFXAttributes.COLOR));
        var taken = new boolean[layout.stride()];
        for (var attribute : layout.attributes()) {
            for (int i = 0; i < attribute.words(); i++) {
                assertFalse(taken[layout.offset(attribute) + i], attribute.name());
                taken[layout.offset(attribute) + i] = true;
            }
        }
    }

    @Test
    void aNameForAPartIsKeptWithTheWhole() {
        var layout = new AttributeLayout(List.of(VFXAttributes.ALPHA));
        assertTrue(layout.has(VFXAttributes.COLOR));
        assertEquals(4, layout.stride());
        assertEquals("p_color.w", VFXAttributes.ALPHA.variable());
        assertEquals(1, new AttributeLayout(List.of(VFXAttributes.ALPHA, VFXAttributes.COLOR)).attributes().size());
    }

    @Test
    void everyTypeGoesInAndComesOutThroughWholeNumbers() {
        var layout = new AttributeLayout(List.of(VFXAttributes.POSITION, HEAT, HOT));
        assertEquals("vec3(uintBitsToFloat(b[at + 0u]), uintBitsToFloat(b[at + 1u]), uintBitsToFloat(b[at + 2u]))",
                layout.load("b", "at", VFXAttributes.POSITION));
        assertEquals("(b[at + 4u] != 0u)", layout.load("b", "at", HOT));
        assertEquals("b[at + 4u] = (v ? 1u : 0u);\n", layout.store("b", "at", HOT, "v"));
        assertEquals("b[at + 3u] = floatBitsToUint(v);\n", layout.store("b", "at", HEAT, "v"));
    }

    @Test
    void namesGlslCannotSpellStayApart() {
        var a = VFXAttribute.custom("my heat", GlslType.FLOAT);
        var b = VFXAttribute.custom("my-heat", GlslType.FLOAT);
        assertNotEquals(a.variable(), b.variable());
        assertTrue(a.variable().matches("\\w+"), a.variable());
        assertFalse(a.variable().contains("__"), "GLSL keeps those for itself");
        assertFalse(VFXAttribute.custom("\u70ed\u5ea6", GlslType.FLOAT).variable().contains("__"));
    }

    @Test
    void theirFirstValuesAreNumbersToo() {
        assertArrayEquals(new float[]{1, 1, 1, 1}, VFXAttributes.COLOR.initialValue());
        assertArrayEquals(new float[]{0, 0, 0}, VFXAttributes.POSITION.initialValue());
        assertArrayEquals(new float[]{0}, HOT.initialValue());
    }
}
