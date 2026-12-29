package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.grid.GridShape;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * An emitter that is a grid, looked into by place. Places in it are vec3s counted in cells from its corner, the middle
 * of the first cell being at 0.5; cells are ivec3s. Values come in the space of whoever reads.
 */
public final class GridCells {
    /** What a place outside of a grid counts as. MIRRORED IN {@link GridGlsl#geometry}. */
    public enum Border {
        CLAMP, REPEAT, NOTHING
    }

    /** What the cells next to one tell of an attribute, per block. */
    public enum Change {
        GRADIENT, DIVERGENCE, CURL,
        /** What they have between them. */
        AVERAGE
    }

    private final OtherParticles particles;
    private final GridShape shape;
    private final Map<String, String> functions = new LinkedHashMap<>();

    GridCells(OtherParticles particles, GridShape shape) {
        this.particles = particles;
        this.shape = shape;
    }

    public GridShape shape() {
        return shape;
    }

    /** Whether it is the grid the kernel goes over. */
    public boolean isOwn() {
        return particles instanceof OwnParticles;
    }

    /** @param place in the simulation space of the reading system */
    public ShaderExpr within(VFXScope scope, ShaderExpr place) {
        return new ShaderExpr(particles.name() + "_within(" + place(scope, place) + ")", GlslType.VEC3);
    }

    /** What a place of the reading system is in the space the grid keeps its own in. {@link #given} is the way back. */
    public ShaderExpr place(VFXScope scope, ShaderExpr place) {
        return particles.space == VFXSpace.LOCAL ? scope.simulationToObject(place, Meaning.POSITION) : scope.simulationToWorld(place, Meaning.POSITION);
    }

    public ShaderExpr given(ShaderExpr value, Meaning meaning) {
        return particles.given(value, meaning);
    }

    /** A direction along the axes of the grid's box, as the reading system simulates it. */
    public ShaderExpr along(ShaderExpr direction) {
        return particles.given(direction, Meaning.DIRECTION);
    }

    /** From such a place to the middle of the box. */
    public ShaderExpr toMiddle(VFXScope scope, ShaderExpr place) {
        return along(new ShaderExpr("((vec3(%d.0, %d.0, %d.0) * 0.5 - %s) * %s_CELL)".formatted(shape.x(), shape.y(), shape.z(), within(scope, place), particles.name()), GlslType.VEC3));
    }

    public ShaderExpr has(ShaderExpr cell) {
        return new ShaderExpr(particles.name() + "_has(" + cell + ")", GlslType.BOOL);
    }

    public ShaderExpr in(VFXAttribute attribute, ShaderExpr cell, Border border) {
        need(attribute);
        return call(attribute, "in", attribute.type(), cell, border);
    }

    public ShaderExpr smooth(VFXAttribute attribute, ShaderExpr within, Border border) {
        need(attribute);
        functions.putIfAbsent(attribute.name() + " smooth", GridGlsl.smooth(shape, attribute));
        return call(attribute, "smooth", attribute.type(), within, border);
    }

    public ShaderExpr sharp(VFXAttribute attribute, ShaderExpr within, Border border) {
        need(attribute);
        functions.putIfAbsent(attribute.name() + " sharp", GridGlsl.sharp(shape, attribute));
        return call(attribute, "sharp", attribute.type(), within, border);
    }

    public ShaderExpr change(Change change, VFXAttribute attribute, ShaderExpr cell, Border border) {
        need(attribute);
        functions.putIfAbsent(attribute.name() + " " + change, GridGlsl.change(shape, change, attribute));
        var value = new ShaderExpr(function(attribute, change.name().toLowerCase(Locale.ROOT)) + "(" + cell + ", " + border.ordinal() + ")",
                GridGlsl.type(change, attribute.type()));
        return particles.given(value, change == Change.GRADIENT || change == Change.CURL ? Meaning.DIRECTION
                : change == Change.AVERAGE ? attribute.meaning() : Meaning.PLAIN);
    }

    /** Whether there is such a change of an attribute of that type. */
    public static boolean takes(Change change, GlslType type) {
        return GridGlsl.takes(change, type);
    }

    public static GlslType type(Change change, GlslType of) {
        return GridGlsl.type(change, of);
    }

    private void need(VFXAttribute attribute) {
        particles.asked.add(attribute.stored());
        functions.putIfAbsent(attribute.name(), GridGlsl.in(attribute));
    }

    private String function(VFXAttribute attribute, String which) {
        return particles.name() + "_" + attribute.name() + "_" + which;
    }

    private ShaderExpr call(VFXAttribute attribute, String which, GlslType type, ShaderExpr at, Border border) {
        return particles.given(new ShaderExpr(function(attribute, which) + "(" + at + ", " + border.ordinal() + ")", type), attribute.meaning());
    }

    /** With {@code @name} for the name of the emitter. */
    String declare(String corner) {
        return GridGlsl.geometry(shape, corner) + String.join("", functions.values());
    }
}
