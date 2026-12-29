package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.gui.ChoiceConfigurator;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.graph.Choices;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

public final class AttributeOption {
    public static final String ATTRIBUTE = "attribute";
    public static final String CUSTOM = "Custom";
    public static final String NAME = "name";
    public static final String TYPE = "type";
    public static final List<String> TYPES = List.of("Float", "Vec2", "Vec3", "Vec4", "Int", "Bool");

    private AttributeOption() {
    }

    public static void define(IOptionDefinitionContext context) {
        define(context, VFXAttributes.POSITION);
    }

    public static void define(IOptionDefinitionContext context, VFXAttribute initial) {
        context.addOption(ATTRIBUTE, TypeHandles.STRING).withDefaultValue(initial.name())
                .withConfigurable((value, type) -> ChoiceConfigurator.build(value, choices(), AttributeOption::label)).build();
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("value").build();
        context.addOption(TYPE, TypeHandles.STRING).withDefaultValue(TYPES.getFirst())
                .withConfigurable((value, type) -> ChoiceConfigurator.build(value, TYPES, Choices::label)).build();
    }

    private static List<String> choices() {
        var names = new ArrayList<String>();
        names.add(CUSTOM);
        for (var attribute : VFXAttributes.all()) {
            names.add(attribute.name());
        }
        return names;
    }

    /** Those that a graph has for itself are called what the graph calls them. */
    public static Component nameOf(VFXAttribute attribute) {
        var key = label(attribute.name());
        return I18n.exists(key) ? Component.translatable(key) : Component.literal(attribute.name().replaceFirst("^custom_", ""));
    }

    private static String label(String name) {
        return "vfx.attribute." + name;
    }

    public static VFXAttribute of(@Nullable AbstractNodeModel node) {
        var name = VFXContext.optionOf(node, ATTRIBUTE, String.class, VFXAttributes.POSITION.name());
        if (CUSTOM.equals(name)) {
            return VFXAttribute.custom(VFXContext.optionOf(node, NAME, String.class, "value"),
                    type(VFXContext.optionOf(node, TYPE, String.class, "")));
        }
        var attribute = VFXAttributes.byName(name);
        // of a mod that is not here: keeps its place without meaning anything
        return attribute != null ? attribute : VFXAttribute.custom(name, GlslType.FLOAT);
    }

    public static TypeHandle portType(GlslType type) {
        return switch (type) {
            case FLOAT -> TypeHandles.FLOAT;
            case INT -> TypeHandles.INT;
            case BOOL -> TypeHandles.BOOL;
            case VEC2 -> RenderTypeGraphTypes.VEC2;
            case VEC3 -> RenderTypeGraphTypes.VEC3;
            case VEC4 -> RenderTypeGraphTypes.VEC4;
            default -> throw new IllegalArgumentException("No particle attribute is a " + type);
        };
    }

    public static Object all(GlslType type, float value) {
        return switch (type) {
            case INT -> (int) value;
            case BOOL -> value != 0f;
            case VEC2 -> new Vector2f(value);
            case VEC3 -> new Vector3f(value);
            case VEC4 -> new Vector4f(value);
            default -> value;
        };
    }

    public static GlslType type(String name) {
        return switch (name) {
            case "Vec2" -> GlslType.VEC2;
            case "Vec3" -> GlslType.VEC3;
            case "Vec4" -> GlslType.VEC4;
            case "Int" -> GlslType.INT;
            case "Bool" -> GlslType.BOOL;
            default -> GlslType.FLOAT;
        };
    }
}
