package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.CurveGlsl;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslFormat;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.GradientGlsl;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * The numbers someone chose in a graph, in a block instead of in the code: a graph that is being worked on plays on
 * while one of them is dragged. The place of each follows from what it belongs to, so that a change elsewhere in the
 * graph leaves the code that reads it, and the kernel built from that, as they are.
 */
final class TunedValues {
    static final String NAME = "pv_tuned";
    /** Vectors of four. Every driver allows blocks of 16 KB, and the graph's own variables are in this one, too. */
    static final int SLOTS = 960;

    static final String GRADIENT_FUNCTION = """
            KG_Gradient pv_tunedGradient(int at) {
                KG_Gradient g;
                g.header = pv_tuned[at];
                for (int i = 0; i < 8; i++) {
                    g.colors[i] = pv_tuned[at + 1 + i];
                    g.alphas[i] = pv_tuned[at + 9 + i];
                }
                return g;
            }""";
    static final String CURVE_FUNCTION = """
            KG_Curve pv_tunedCurve(int at) {
                KG_Curve c;
                c.header = pv_tuned[at];
                for (int i = 0; i < 16; i++) c.segments[i] = pv_tuned[at + 1 + i];
                return c;
            }""";

    private record Key(UUID node, String id, GlslType type) {
        int hash() {
            return (node.hashCode() * 31 + id.hashCode()) * 31 + type.name().hashCode();
        }
    }

    private final float[] values = new float[SLOTS * 4];
    private final BitSet taken = new BitSet(SLOTS);
    private final Map<Key, Integer> places = new HashMap<>();

    float[] values() {
        return values;
    }

    /** Null when there is no more room, or it is of a kind that has no place here. */
    @Nullable
    ShaderExpr place(UUID node, String id, GlslType type, @Nullable Object value) {
        int slots = switch (type) {
            case FLOAT, INT, BOOL, VEC2, VEC3, VEC4 -> 1;
            case GRADIENT -> GradientGlsl.PACKED_FLOATS / 4;
            case CURVE -> CurveGlsl.PACKED_FLOATS / 4;
            default -> 0;
        };
        if (slots == 0) return null;
        var key = new Key(node, id, type);
        var known = places.get(key);
        int at = known != null ? known : free(Math.floorMod(key.hash(), SLOTS - slots + 1), slots);
        if (at < 0) return null;
        places.put(key, at);
        taken.set(at, at + slots);
        var components = components(value, type);
        System.arraycopy(components, 0, values, at * 4, components.length);
        var there = NAME + "[" + at + "]";
        return new ShaderExpr(switch (type) {
            case FLOAT -> there + ".x";
            // a float has no room for all of one
            case INT -> "(int(" + there + ".x) | int(" + there + ".y) << 16)";
            case BOOL -> "(" + there + ".x > 0.5)";
            case VEC2 -> there + ".xy";
            case VEC3 -> there + ".xyz";
            case GRADIENT -> "pv_tunedGradient(" + at + ")";
            case CURVE -> "pv_tunedCurve(" + at + ")";
            default -> there;
        }, type);
    }

    private int free(int from, int slots) {
        for (int i = 0; i <= SLOTS - slots; i++) {
            int at = (from + i) % (SLOTS - slots + 1);
            int next = taken.nextSetBit(at);
            if (next < 0 || next >= at + slots) return at;
        }
        return -1;
    }

    /** What {@link GlslFormat#literal} would have written. */
    private static float[] components(@Nullable Object value, GlslType type) {
        var components = GlslFormat.components(value, type);
        if (type == GlslType.INT) {
            int whole = value instanceof Integer number ? number : (int) components[0];
            return new float[]{whole & 0xFFFF, whole >> 16};
        }
        // one number stands for all of a vector, but for a colour, which is one as well
        if (type.isFloatVector() && value instanceof Number number && !(type == GlslType.VEC4 && value instanceof Integer)) {
            Arrays.fill(components, number.floatValue());
        }
        for (int i = 0; i < components.length; i++) {
            if (Float.isNaN(components[i])) components[i] = 0;
        }
        return components;
    }
}
