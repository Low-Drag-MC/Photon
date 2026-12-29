package com.lowdragmc.photon.client.vfx.attribute;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Where a record of attributes keeps each one. Every kernel goes through {@link #load} and {@link #store}, so how the
 * buffer is arranged is decided here and nowhere else.
 */
public final class AttributeLayout {
    private final Map<VFXAttribute, Integer> offsets = new LinkedHashMap<>();
    private int stride;

    /** Aliases count as what they stand for. */
    public AttributeLayout(Collection<VFXAttribute> attributes) {
        // wide ones first: a vector then stays inside a 16-byte block when everything before it is one
        for (int words = 4; words > 0; words--) {
            for (var attribute : attributes) {
                var stored = attribute.stored();
                if (stored.words() != words || offsets.containsKey(stored)) continue;
                offsets.put(stored, stride);
                stride += words;
            }
        }
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AttributeLayout other && offsets.equals(other.offsets);
    }

    @Override
    public int hashCode() {
        return offsets.hashCode();
    }

    public Collection<VFXAttribute> attributes() {
        return offsets.keySet();
    }

    public boolean has(VFXAttribute attribute) {
        return offsets.containsKey(attribute.stored());
    }

    /** Words per record; 0 when nothing is kept. */
    public int stride() {
        return stride;
    }

    /** In words. */
    public int offset(VFXAttribute attribute) {
        return offsets.get(attribute.stored());
    }

    /** The first word of record {@code index} (a GLSL uint expression). */
    public String address(String index) {
        return "(" + index + ") * " + stride + "u";
    }

    public String load(String buffer, String address, VFXAttribute attribute) {
        var stored = attribute.stored();
        int offset = offsets.get(stored);
        if (stored.words() == 1) return decode(stored.type(), word(buffer, address, offset));
        var sb = new StringBuilder(stored.type().glsl()).append('(');
        for (int i = 0; i < stored.words(); i++) {
            if (i > 0) sb.append(", ");
            sb.append("uintBitsToFloat(").append(word(buffer, address, offset + i)).append(')');
        }
        return sb.append(')').toString();
    }

    /** Statements writing {@code value}, a variable, into the record starting at {@code address}. */
    public String store(String buffer, String address, VFXAttribute attribute, String value) {
        var stored = attribute.stored();
        int offset = offsets.get(stored);
        if (stored.words() == 1) {
            return word(buffer, address, offset) + " = " + encode(stored.type(), value) + ";\n";
        }
        var sb = new StringBuilder();
        for (int i = 0; i < stored.words(); i++) {
            sb.append(word(buffer, address, offset + i)).append(" = floatBitsToUint(").append(value).append('.')
                    .append("xyzw".charAt(i)).append(");\n");
        }
        return sb.toString();
    }

    private static String word(String buffer, String address, int offset) {
        return buffer + "[" + address + " + " + offset + "u]";
    }

    private static String decode(GlslType type, String word) {
        return switch (type) {
            case INT -> "int(" + word + ")";
            case BOOL -> "(" + word + " != 0u)";
            default -> "uintBitsToFloat(" + word + ")";
        };
    }

    private static String encode(GlslType type, String value) {
        return switch (type) {
            case INT -> "uint(" + value + ")";
            case BOOL -> "(" + value + " ? 1u : 0u)";
            default -> "floatBitsToUint(" + value + ")";
        };
    }
}
