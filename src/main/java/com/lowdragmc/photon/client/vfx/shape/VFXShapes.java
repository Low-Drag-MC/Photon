package com.lowdragmc.photon.client.vfx.shape;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector2f;
import org.joml.Vector3f;

public final class VFXShapes {
    private static final Map<String, VFXShape> BY_ID = new LinkedHashMap<>();
    private static final String LIBRARY = "photon:vfx/shapes.glsl";

    public static final VFXShape SPHERE = own("sphere", true, number("radius", 1f), number("arc", 360f));
    public static final VFXShape BOX = own("box", true, vector("size", 1f, 1f, 1f));
    /** A cylinder when both radii are the same. */
    public static final VFXShape CONE = own("cone", true, number("radius", 0.5f), number("topRadius", 0.5f),
            number("height", 1f), number("arc", 360f));
    public static final VFXShape TORUS = own("torus", true, number("radius", 1f), number("tubeRadius", 0.25f),
            number("arc", 360f));
    public static final VFXShape CIRCLE = own("circle", false, number("radius", 1f), number("arc", 360f));
    public static final VFXShape LINE = own("line", false, vector("from", 0f, 0f, 0f), vector("to", 0f, 1f, 0f));
    public static final VFXShape PLANE = own("plane", true,
            new VFXShape.Parameter("size", RenderTypeGraphTypes.VEC2, new Vector2f(1f)));

    // figures of lines, lying flat
    public static final VFXShape RINGS = figure("rings", false, number("radius", 1f), count("rings", 3));
    public static final VFXShape ROWS = figure("rows", false, new VFXShape.Parameter("size", RenderTypeGraphTypes.VEC2, new Vector2f(2f)), count("rows", 5));
    public static final VFXShape STAR = figure("star", false, number("radius", 1f), count("tips", 5), count("skip", 2));
    public static final VFXShape ARMS = figure("arms", false, number("radius", 1f), count("arms", 3), number("turns", 0.5f));
    public static final VFXShape COMB = figure("comb", false, number("radius", 1f), number("cellWidth", 0.4f));
    public static final VFXShape SAND = figure("sand", true, number("side", 2f), number("across", 3f), number("other", 5f), number("lineDensity", 0f));
    public static final VFXShape WEAVE = figure("weave", true, number("radius", 1.5f), count("sides", 5), number("waveLength", 0.8f), number("lineDensity", 2.6f));

    public static final VFXShape VOLUME = register(new VolumeShape());

    private VFXShapes() {
    }

    private static VFXShape.Parameter number(String port, float initial) {
        return new VFXShape.Parameter(port, TypeHandles.FLOAT, initial);
    }

    private static VFXShape.Parameter vector(String port, float x, float y, float z) {
        return new VFXShape.Parameter(port, RenderTypeGraphTypes.VEC3, new Vector3f(x, y, z));
    }

    private static VFXShape own(String id, boolean encloses, VFXShape.Parameter... parameters) {
        return register(new GlslShape(id, LIBRARY, "pv_" + id + "Distance", "pv_" + id + "Point", null, encloses, List.of(parameters)));
    }

    private static VFXShape figure(String id, boolean slope, VFXShape.Parameter... parameters) {
        return register(new GlslShape(id, "photon:vfx/patterns.glsl", "pv_" + id + "Distance", "pv_" + id + "Point", slope ? "pv_" + id + "Slope" : null,
                false, List.of(parameters)));
    }

    private static VFXShape.Parameter count(String port, int initial) {
        return new VFXShape.Parameter(port, TypeHandles.INT, initial);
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
