package com.lowdragmc.photon.client.vfx.attribute;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import org.jetbrains.annotations.Nullable;

/**
 * A value every particle of a system has: a built-in one ({@link VFXAttributes}) or one a graph makes up. Only what a
 * later stage needs is stored; the rest lives in a local variable for the length of a kernel.
 *
 * @param initial the GLSL a new particle starts with
 * @param meaning how it follows a change of space
 * @param alias   the part of another attribute this is a name for, null for one of its own
 * @param title   what a graph calls it
 */
public record VFXAttribute(String name, GlslType type, String initial, Meaning meaning, @Nullable Alias alias, String title) {

    public enum Meaning {
        PLAIN,
        /** A point in simulation space: moves along when that space's origin does. */
        POSITION,
        /** A direction or an offset in simulation space. */
        DIRECTION,
        /** A quaternion that turns something into simulation space. */
        ROTATION
    }

    /** @param swizzle the components of {@code of} */
    public record Alias(VFXAttribute of, String swizzle) {
    }

    public VFXAttribute {
        if (words(type) == 0) throw new IllegalArgumentException("A particle cannot carry a " + type);
    }

    public VFXAttribute(String name, GlslType type, String initial, Meaning meaning, @Nullable Alias alias) {
        this(name, type, initial, meaning, alias, name);
    }

    public static VFXAttribute of(String name, GlslType type, String initial) {
        return new VFXAttribute(name, type, initial, Meaning.PLAIN, null);
    }

    /** Its name lives apart from the built-in ones. */
    public static VFXAttribute custom(String name, GlslType type) {
        var title = name.strip();
        var body = title.replaceAll("[^A-Za-z0-9]+", "_").replaceAll("^_+|_+$", "");
        // a name GLSL cannot spell still has to be its own
        if (!body.equals(title)) body = (body.isEmpty() ? "" : body + "_") + Integer.toHexString(title.hashCode());
        return new VFXAttribute("custom_" + body, type, zero(type), Meaning.PLAIN, null, title);
    }

    /** What an event calls it: as the graph does, unless a built-in one has that name. */
    public String key() {
        return VFXAttributes.byName(title) == null ? title : name;
    }

    public VFXAttribute stored() {
        return alias == null ? this : alias.of;
    }

    public String variable() {
        return variable("p_");
    }

    public String variable(String prefix) {
        return alias == null ? prefix + name : alias.of.variable(prefix) + "." + alias.swizzle;
    }

    public float[] initialValue() {
        var numbers = new float[words()];
        if (type == GlslType.BOOL) {
            numbers[0] = initial.equals("true") ? 1 : 0;
            return numbers;
        }
        var parts = initial.replaceFirst("^\\w+\\(", "").replace(")", "").split(",");
        for (int i = 0; i < numbers.length; i++) {
            numbers[i] = Float.parseFloat(parts[Math.min(i, parts.length - 1)].strip());
        }
        return numbers;
    }

    /** 32-bit words it takes in a buffer. */
    public int words() {
        return words(type);
    }

    static int words(GlslType type) {
        return switch (type) {
            case FLOAT, INT, BOOL -> 1;
            case VEC2 -> 2;
            case VEC3 -> 3;
            case VEC4 -> 4;
            default -> 0;
        };
    }

    private static String zero(GlslType type) {
        return switch (type) {
            case FLOAT -> "0.0";
            case INT -> "0";
            case BOOL -> "false";
            default -> type.glsl() + "(0.0)";
        };
    }
}
