package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.gui.ChoiceConfigurator;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/** The options of a node that are one of a few words, remembered for its documentation. */
public final class Choices {
    private final Map<String, List<String>> all = new LinkedHashMap<>();
    private final Map<String, Function<String, String>> labels = new HashMap<>();

    public void add(IOptionDefinitionContext context, String id, List<String> values) {
        add(context, id, values, Choices::label);
    }

    public void add(IOptionDefinitionContext context, String id, List<String> values, Function<String, String> label) {
        all.put(id, values);
        labels.put(id, label);
        option(context, id, values, label);
    }

    public List<String> of(String id) {
        return all.getOrDefault(id, List.of());
    }

    public Component shown(String id, String value) {
        return Component.translatable(labels.getOrDefault(id, Choices::label).apply(value));
    }

    public static void option(IOptionDefinitionContext context, String id, List<String> values, Function<String, String> label) {
        context.addOption(id, TypeHandles.STRING).withDefaultValue(values.getFirst())
                .withConfigurable((value, type) -> ChoiceConfigurator.build(value, values, label)).build();
    }

    /** Some words mean something else in some nodes: those have a text of their own. */
    public static Component field(Object node, String id) {
        var attribute = node.getClass().getAnnotation(NodeAttribute.class);
        var own = attribute == null ? "" : "vfx.port." + attribute.name() + "." + id;
        return I18n.exists(own) ? Component.translatable(own) : field(id);
    }

    /** Ports a user made up have no translation. */
    public static Component field(String id) {
        return Component.translatableWithFallback("vfx.port." + id, id);
    }

    /** What is saved is the word itself; this is the key to what is shown for it. */
    public static String label(String value) {
        return "vfx.choice." + value.toLowerCase(Locale.ROOT).replace(' ', '_');
    }
}
