package com.lowdragmc.photon.client.vfx.attribute;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * The attributes stages and renderers understand. Lengths are blocks, times seconds, angles degrees. A mod adds its
 * own with {@link #register}.
 */
public final class VFXAttributes {
    private static final Map<String, VFXAttribute> BY_NAME = new LinkedHashMap<>();

    public static final VFXAttribute POSITION = spatial("position", Meaning.POSITION);
    public static final VFXAttribute VELOCITY = spatial("velocity", Meaning.DIRECTION);
    public static final VFXAttribute PREVIOUS_POSITION = spatial("previousPosition", Meaning.POSITION);
    /** What a shape block found out besides the position; forces and velocity blocks read it. */
    public static final VFXAttribute DIRECTION = spatial("direction", Meaning.DIRECTION);
    public static final VFXAttribute TARGET_POSITION = spatial("targetPosition", Meaning.POSITION);
    public static final VFXAttribute AGE = plain("age", GlslType.FLOAT, "0.0");
    public static final VFXAttribute LIFETIME = plain("lifetime", GlslType.FLOAT, "1.0");
    public static final VFXAttribute COLOR = plain("color", GlslType.VEC4, "vec4(1.0)");
    public static final VFXAttribute ALPHA = register(new VFXAttribute("alpha", GlslType.FLOAT, "1.0", Meaning.PLAIN,
            new VFXAttribute.Alias(COLOR, "w")));
    /** The full edge length. */
    public static final VFXAttribute SIZE = plain("size", GlslType.FLOAT, "0.1");
    public static final VFXAttribute SCALE = plain("scale", GlslType.VEC3, "vec3(1.0)");
    /** Turns about the particle's own axes, on top of {@link #ORIENTATION}. */
    public static final VFXAttribute ANGLE = plain("angle", GlslType.VEC3, "vec3(0.0)");
    public static final VFXAttribute ANGULAR_VELOCITY = plain("angularVelocity", GlslType.VEC3, "vec3(0.0)");
    public static final VFXAttribute ORIENTATION = register(new VFXAttribute("orientation", GlslType.VEC4,
            "vec4(0.0, 0.0, 0.0, 1.0)", Meaning.ROTATION, null));
    /** How it turns: the axis, as long as the turn about it is fast, in degrees a second. */
    public static final VFXAttribute SPIN = spatial("spin", Meaning.DIRECTION);
    public static final VFXAttribute PIVOT = plain("pivot", GlslType.VEC3, "vec3(0.0)");
    public static final VFXAttribute MASS = plain("mass", GlslType.FLOAT, "1.0");
    /** How full a liquid is around it: 1 as at rest, less at its surface and in the air. */
    public static final VFXAttribute DENSITY = plain("density", GlslType.FLOAT, "0.0");
    /** How much of a liquid it is foam at that place, up to 1. */
    public static final VFXAttribute FOAM = plain("foam", GlslType.FLOAT, "0.0");
    /** The frame of a sprite sheet, with the way to the next one as its fraction. */
    public static final VFXAttribute TEX_INDEX = plain("texIndex", GlslType.FLOAT, "0.0");
    /** Counts up over the life of the system; what all of a particle's random numbers come from. */
    public static final VFXAttribute PARTICLE_ID = plain("particleId", GlslType.INT, "0");
    /** Whether it touched something in this step. */
    public static final VFXAttribute COLLIDED = plain("collided", GlslType.BOOL, "false");
    /** How often it has hit something. What it goes on touching counts once. */
    public static final VFXAttribute COLLISIONS = plain("collisions", GlslType.INT, "0");
    /** Whether it hit something in this step, rather than lie on it. */
    public static final VFXAttribute HIT = plain("hit", GlslType.BOOL, "false");
    /** Block and sky light, 0..15, for an output that lights particles one by one. */
    public static final VFXAttribute LIGHT = plain("light", GlslType.VEC2, "vec2(15.0)");
    /** Which ribbon it is a point of. */
    public static final VFXAttribute STRIP_INDEX = plain("stripIndex", GlslType.INT, "0");
    /** Where along its ribbon, for one that does not simply join particles in the order they were born. */
    public static final VFXAttribute STRIP_POSITION = plain("stripPosition", GlslType.FLOAT, "0.0");
    /** The texture coordinate along a ribbon, for one that takes it from its particles. */
    public static final VFXAttribute STRIP_COORDINATE = plain("stripCoordinate", GlslType.FLOAT, "0.0");
    /** How far along the way its strip follows a point is, 0..1. Below zero for one that is on no way. */
    public static final VFXAttribute STRIP_SHARE = plain("stripShare", GlslType.FLOAT, "-1.0");
    /** How much of its way a strip has come. */
    public static final VFXAttribute STRIP_GROWN = plain("stripGrown", GlslType.FLOAT, "1.0");
    /** Which mesh it has where an output draws several. Left to luck when nothing sets it. */
    public static final VFXAttribute MESH_INDEX = plain("meshIndex", GlslType.INT, "0");
    /** The length of the way it has come. Kept up by the system once anything reads it. */
    public static final VFXAttribute TRAVELLED = plain("travelled", GlslType.FLOAT, "0.0");
    /** Seconds since what held it let it go, below zero until then. */
    public static final VFXAttribute SINCE_RELEASE = plain("sinceRelease", GlslType.FLOAT, "0.0");
    /** Seconds it has not moved from where it lies, for those that come to rest. */
    public static final VFXAttribute RESTING_FOR = plain("restingFor", GlslType.FLOAT, "0.0");
    public static final VFXAttribute CUSTOM_DATA_0 = plain("customData0", GlslType.VEC4, "vec4(0.0)");
    public static final VFXAttribute CUSTOM_DATA_1 = plain("customData1", GlslType.VEC4, "vec4(0.0)");
    public static final VFXAttribute CUSTOM_DATA_2 = plain("customData2", GlslType.VEC4, "vec4(0.0)");
    public static final VFXAttribute CUSTOM_DATA_3 = plain("customData3", GlslType.VEC4, "vec4(0.0)");

    /**
     * What the forces of a step have done to the velocity, kept apart for what moves particles itself: see
     * {@code VFXBlock.carries}. No graph gets to see it.
     */
    public static final VFXAttribute PUSH = internal("push", GlslType.VEC3, "vec3(0.0)", Meaning.DIRECTION);
    /** Seconds since it last touched something. */
    public static final VFXAttribute SINCE_TOUCH = internal("sinceTouch", GlslType.FLOAT, "1e3", Meaning.PLAIN);
    /** Whose trigger brought it: slot, id and system, below zero for nobody's. */
    public static final VFXAttribute SOURCE = internal("source", GlslType.VEC3, "vec3(-1.0)", Meaning.PLAIN);
    /** Where that one was, first when it did so and then when it was last looked at. */
    public static final VFXAttribute SOURCE_PLACE = internal("sourcePlace", GlslType.VEC3, "vec3(0.0)", Meaning.POSITION);

    private VFXAttributes() {
    }

    /** One a block keeps for itself. No graph can name it, and nobody looks at it. */
    public static VFXAttribute internal(String name, GlslType type, String initial, Meaning meaning) {
        return new VFXAttribute("own_" + name, type, initial, meaning, null);
    }

    public static boolean isInternal(VFXAttribute attribute) {
        return attribute.name().startsWith("own_");
    }

    private static VFXAttribute plain(String name, GlslType type, String initial) {
        return register(VFXAttribute.of(name, type, initial));
    }

    private static VFXAttribute spatial(String name, Meaning meaning) {
        return register(new VFXAttribute(name, GlslType.VEC3, "vec3(0.0)", meaning, null));
    }

    public static VFXAttribute register(VFXAttribute attribute) {
        if (BY_NAME.putIfAbsent(attribute.name(), attribute) != null) {
            throw new IllegalArgumentException("Attribute " + attribute.name() + " is already there");
        }
        return attribute;
    }

    @Nullable
    public static VFXAttribute byName(String name) {
        return BY_NAME.get(name);
    }

    public static Collection<VFXAttribute> all() {
        return Collections.unmodifiableCollection(BY_NAME.values());
    }
}
