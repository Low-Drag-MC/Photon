package com.lowdragmc.photon.client.vfx.data.points;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.StringTokenizer;
import net.minecraft.network.chat.Component;

/** Reads the points of a Stanford polygon file, in letters or in bytes. What else is in it is left out. */
public final class PlyFile {
    public static final int MOST = 1_000_000;

    /** Why it is no use, said so that who picked it understands. */
    public static final class Refused extends IOException {
        public final transient Component reason;

        private Refused(String key, Object... with) {
            super("photon.points.refused." + key + " " + Arrays.toString(with));
            reason = Component.translatable("photon.points.refused." + key, with);
        }
    }

    private record Property(String name, String type, String counted) {
        boolean list() {
            return !counted.isEmpty();
        }
    }

    private record Element(String name, long count, List<Property> properties) {
    }

    private interface Numbers {
        /** NaN when there is none left. */
        double next(String type) throws Refused;
    }

    private PlyFile() {
    }

    public static PointCloud read(byte[] file) throws Refused {
        if (file.length < 4 || file[0] != 'p' || file[1] != 'l' || file[2] != 'y') throw new Refused("no_ply");
        var elements = new ArrayList<Element>();
        var format = "";
        int at = 0;
        while (true) {
            int end = at;
            while (end < file.length && file[end] != '\n') end++;
            if (end >= file.length) throw new Refused("no_header_end");
            var words = new String(file, at, end - at, StandardCharsets.US_ASCII).trim().split("\\s+");
            at = end + 1;
            if (words[0].equals("end_header")) break;
            switch (words[0]) {
                case "format" -> format = words.length > 1 ? words[1] : "";
                case "element" -> elements.add(new Element(words.length > 1 ? words[1] : "", count(words), new ArrayList<>()));
                case "property" -> {
                    if (elements.isEmpty() || words.length < 3 || words[1].equals("list") && words.length < 5) throw new Refused("bad_header", String.join(" ", words));
                    boolean list = words[1].equals("list");
                    elements.getLast().properties.add(new Property(words[words.length - 1], words[list ? 3 : 1], list ? words[2] : ""));
                }
                default -> { }
            }
        }
        var numbers = switch (format) {
            case "ascii" -> letters(new String(file, at, file.length - at, StandardCharsets.US_ASCII));
            case "binary_little_endian" -> bytes(ByteBuffer.wrap(file, at, file.length - at).order(ByteOrder.LITTLE_ENDIAN));
            case "binary_big_endian" -> bytes(ByteBuffer.wrap(file, at, file.length - at).order(ByteOrder.BIG_ENDIAN));
            default -> throw new Refused("format", format);
        };
        for (var element : elements) {
            if (element.name.equals("vertex")) return points(element, numbers);
            if (element.properties.isEmpty()) continue;
            for (long i = 0; i < element.count; i++) {
                for (var property : element.properties) if (Double.isNaN(skip(property, numbers))) throw new Refused("no_points");
            }
        }
        throw new Refused("no_points");
    }

    private static long count(String[] words) throws Refused {
        try {
            long count = Long.parseLong(words[2]);
            if (count >= 0) return count;
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException ignored) {
            // told below
        }
        throw new Refused("bad_header", String.join(" ", words));
    }

    private static double skip(Property property, Numbers numbers) throws Refused {
        if (!property.list()) return numbers.next(property.type);
        double left = numbers.next(property.counted);
        for (; left > 0; left--) if (Double.isNaN(numbers.next(property.type))) return Double.NaN;
        return left;
    }

    private static PointCloud points(Element vertex, Numbers numbers) throws Refused {
        if (vertex.count == 0) throw new Refused("no_points");
        if (vertex.count > MOST) throw new Refused("too_many", "%,d".formatted(vertex.count), "%,d".formatted(MOST));
        var what = vertex.properties.stream().mapToInt(property -> property.list() ? -1 : place(property.name)).toArray();
        for (int axis = 0; axis < 3; axis++) {
            int wanted = axis;
            if (Arrays.stream(what).noneMatch(is -> is == wanted)) throw new Refused("no_axis", String.valueOf("xyz".charAt(axis)));
        }
        int count = (int) vertex.count, kept = 0;
        var places = new float[count * 3];
        var colors = new int[count];
        var point = new double[7];
        for (int i = 0; i < count; i++) {
            Arrays.fill(point, 3, 7, 1);
            for (int p = 0; p < what.length; p++) {
                var property = vertex.properties.get(p);
                double value = skip(property, numbers);
                if (Double.isNaN(value)) throw new Refused("ends_early", i, count);
                if (what[p] >= 0) point[what[p]] = what[p] < 3 ? value : value / whole(property.type);
            }
            // a scanner says so where it saw nothing
            if (!Float.isFinite((float) (point[0] + point[1] + point[2]))) continue;
            for (int axis = 0; axis < 3; axis++) places[kept * 3 + axis] = (float) point[axis];
            for (int c = 0; c < 4; c++) colors[kept] |= (int) Math.round(Math.clamp(point[3 + c], 0, 1) * 255) << c * 8;
            kept++;
        }
        if (kept == 0) throw new Refused("no_points");
        return PointCloud.of(kept == count ? places : Arrays.copyOf(places, kept * 3), kept == count ? colors : Arrays.copyOf(colors, kept));
    }

    /** 0 to 2 for where it is, 3 to 6 for its colour. */
    private static int place(String property) {
        return switch (property) {
            case "x" -> 0;
            case "y" -> 1;
            case "z" -> 2;
            case "red", "r", "diffuse_red" -> 3;
            case "green", "g", "diffuse_green" -> 4;
            case "blue", "b", "diffuse_blue" -> 5;
            case "alpha", "a", "diffuse_alpha" -> 6;
            default -> -1;
        };
    }

    private static double whole(String type) {
        return switch (type) {
            case "float", "float32", "double", "float64" -> 1;
            case "ushort", "uint16", "short", "int16" -> 65535;
            default -> 255;
        };
    }

    private static Numbers letters(String text) {
        var words = new StringTokenizer(text);
        return type -> {
            if (!words.hasMoreTokens()) return Double.NaN;
            var word = words.nextToken();
            try {
                double value = Double.parseDouble(word);
                return Double.isNaN(value) ? Double.POSITIVE_INFINITY : value;
            } catch (NumberFormatException e) {
                throw new Refused("no_number", word);
            }
        };
    }

    private static Numbers bytes(ByteBuffer bytes) {
        return type -> {
            int size = switch (type) {
                case "char", "int8", "uchar", "uint8" -> 1;
                case "short", "int16", "ushort", "uint16" -> 2;
                case "int", "int32", "uint", "uint32", "float", "float32" -> 4;
                case "double", "float64" -> 8;
                default -> throw new Refused("type", type);
            };
            if (bytes.remaining() < size) return Double.NaN;
            double value = switch (type) {
                case "char", "int8" -> bytes.get();
                case "uchar", "uint8" -> bytes.get() & 0xFF;
                case "short", "int16" -> bytes.getShort();
                case "ushort", "uint16" -> bytes.getShort() & 0xFFFF;
                case "int", "int32" -> bytes.getInt();
                case "uint", "uint32" -> bytes.getInt() & 0xFFFFFFFFL;
                case "float", "float32" -> bytes.getFloat();
                default -> bytes.getDouble();
            };
            return Double.isNaN(value) ? Double.POSITIVE_INFINITY : value;
        };
    }
}
