package com.lowdragmc.photon.client.vfx.shape;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.util.Mth;
import org.joml.Vector2f;
import org.joml.Vector3f;

public final class VFXShapes {
    private static final Map<String, VFXShape> BY_ID = new LinkedHashMap<>();
    private static final String LIBRARY = "photon:vfx/shapes.glsl";

    public static final VFXShape SPHERE = own("sphere", true, lines -> lines.ball(lines.number("radius"), lines.number("arc")),
            number("radius", 1f), number("arc", 360f));
    public static final VFXShape BOX = own("box", true, lines -> lines.box(lines.vector("size")),
            vector("size", 1f, 1f, 1f));
    /** A cylinder when both radii are the same. */
    public static final VFXShape CONE = own("cone", true, VFXShapes::cone,
            number("radius", 0.5f), number("topRadius", 0.5f),
            number("height", 1f), number("arc", 360f));
    public static final VFXShape TORUS = own("torus", true, VFXShapes::torus,
            number("radius", 1f), number("tubeRadius", 0.25f),
            number("arc", 360f));
    public static final VFXShape CIRCLE = own("circle", false, lines -> spokes(lines, lines.number("arc")).ring(lines.number("radius"), 0, lines.number("arc")),
            number("radius", 1f), number("arc", 360f));
    public static final VFXShape LINE = own("line", false, lines -> lines.line(lines.vector("from"), lines.vector("to")),
            vector("from", 0f, 0f, 0f), vector("to", 0f, 1f, 0f));
    public static final VFXShape PLANE = own("plane", true, lines -> lines.rectangle(lines.vector("size")).line(new Vector3f(), new Vector3f(0, 0.5f, 0)),
            new VFXShape.Parameter("size", RenderTypeGraphTypes.VEC2, new Vector2f(1f)));

    // figures of lines, lying flat
    public static final VFXShape RINGS = figure("rings", false, VFXShapes::rings,
            number("radius", 1f), count("rings", 3));
    public static final VFXShape ROWS = figure("rows", false, VFXShapes::rows,
            new VFXShape.Parameter("size", RenderTypeGraphTypes.VEC2, new Vector2f(2f)), count("rows", 5));
    public static final VFXShape STAR = figure("star", false, VFXShapes::star,
            number("radius", 1f), count("tips", 5), count("skip", 2));
    public static final VFXShape ARMS = figure("arms", false, VFXShapes::arms,
            number("radius", 1f), count("arms", 3), number("turns", 0.5f));
    public static final VFXShape COMB = figure("comb", false, lines -> lines.ring(lines.number("radius"), 0, 360),
            number("radius", 1f), number("cellWidth", 0.4f));
    public static final VFXShape SAND = figure("sand", true, lines -> lines.rectangle(new Vector3f(lines.number("side"))),
            number("side", 2f), number("across", 3f), number("other", 5f), number("lineDensity", 0f));
    public static final VFXShape WEAVE = figure("weave", true, lines -> lines.ring(lines.number("radius"), 0, 360),
            number("radius", 1.5f), count("sides", 5), number("waveLength", 0.8f), number("lineDensity", 2.6f));

    public static final VFXShape VOLUME = register(new VolumeShape());

    private VFXShapes() {
    }

    private static VFXShape.Parameter number(String port, float initial) {
        return new VFXShape.Parameter(port, TypeHandles.FLOAT, initial);
    }

    private static VFXShape.Parameter vector(String port, float x, float y, float z) {
        return new VFXShape.Parameter(port, RenderTypeGraphTypes.VEC3, new Vector3f(x, y, z));
    }

    private static VFXShape own(String id, boolean encloses, Consumer<ShapeLines> lines, VFXShape.Parameter... parameters) {
        return register(new GlslShape(id, LIBRARY, "pv_" + id + "Distance", "pv_" + id + "Point", null, encloses, List.of(parameters), lines));
    }

    private static VFXShape figure(String id, boolean slope, Consumer<ShapeLines> lines, VFXShape.Parameter... parameters) {
        return register(new GlslShape(id, "photon:vfx/patterns.glsl", "pv_" + id + "Distance", "pv_" + id + "Point", slope ? "pv_" + id + "Slope" : null,
                false, List.of(parameters), lines));
    }

    private static VFXShape.Parameter count(String port, int initial) {
        return new VFXShape.Parameter(port, TypeHandles.INT, initial);
    }

    // ---- lines -------------------------------------------------------------------------------

    private static void cone(ShapeLines lines) {
        float radius = Math.max(lines.number("radius"), 0), top = Math.max(lines.number("topRadius"), 0), height = lines.number("height"), arc = lines.number("arc");
        lines.ring(radius, 0, arc).ring(top, height, arc);
        lines.quarters(arc, degrees -> lines.line(ShapeLines.around(radius, 0, degrees), ShapeLines.around(top, height, degrees)));
    }

    private static void torus(ShapeLines lines) {
        float radius = lines.number("radius"), tube = lines.number("tubeRadius"), arc = lines.number("arc");
        lines.ring(radius + tube, 0, arc).ring(radius - tube, 0, arc).ring(radius, tube, arc).ring(radius, -tube, arc);
        lines.quarters(arc, degrees -> lines.curve(24, share -> ShapeLines.around(radius + tube * Mth.cos(share * Mth.TWO_PI), tube * Mth.sin(share * Mth.TWO_PI), degrees)));
    }

    /** From the middle to both ends of what is no whole circle. */
    private static ShapeLines spokes(ShapeLines lines, float arc) {
        if (Math.abs(arc) >= 360) return lines;
        float radius = lines.number("radius");
        return lines.line(new Vector3f(), ShapeLines.around(radius, 0, 0)).line(new Vector3f(), ShapeLines.around(radius, 0, arc));
    }

    private static void rings(ShapeLines lines) {
        int rings = lines.count("rings");
        for (int i = 1; i <= rings; i++) lines.ring(lines.number("radius") * i / rings, 0, 360);
    }

    private static void rows(ShapeLines lines) {
        int rows = lines.count("rows");
        var size = lines.vector("size");
        for (int i = 0; i < rows; i++) {
            float z = rows > 1 ? ((float) i / (rows - 1) - 0.5f) * size.z : 0;
            lines.line(new Vector3f(-size.x / 2, 0, z), new Vector3f(size.x / 2, 0, z));
        }
    }

    private static void star(ShapeLines lines) {
        int tips = Math.max(lines.count("tips"), 2), skip = (int) lines.number("skip");
        for (int i = 0; i < tips; i++) {
            lines.line(ShapeLines.around(lines.number("radius"), 0, 360f * i / tips), ShapeLines.around(lines.number("radius"), 0, 360f * (i + skip) / tips));
        }
    }

    private static void arms(ShapeLines lines) {
        int arms = lines.count("arms");
        float radius = lines.number("radius"), turns = lines.number("turns");
        for (int i = 0; i < arms; i++) {
            float begin = 360f * i / arms;
            lines.curve(32, share -> ShapeLines.around(radius * share, 0, begin + 360 * turns * share));
        }
    }

    public static VFXShape register(VFXShape shape) {
        if (BY_ID.putIfAbsent(shape.id(), shape) != null) {
            throw new IllegalArgumentException("Shape " + shape.id() + " is already there");
        }
        return shape;
    }

    /** The shape, or a sphere where a mod's own is missing. */
    public static VFXShape byId(String id) {
        return BY_ID.getOrDefault(id, SPHERE);
    }

    public static List<String> ids() {
        return List.copyOf(BY_ID.keySet());
    }

    public static String label(String id) {
        return "vfx.shape." + id;
    }
}
