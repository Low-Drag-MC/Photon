package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.photon.client.vfx.data.BodyData;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import java.util.List;

/** Which entities a node is about. */
public final class EntityOptions {
    public static final String WHO = "who";
    public static final String RANGE = "range";
    public static final String OWNER = "owner";
    public static final String ALL = "All";
    public static final String LIVING = "Living";
    public static final String PLAYERS = "Players";

    /** How the node offers a choice. */
    public interface Choice {
        void add(IOptionDefinitionContext context, String id, List<String> values);
    }

    private EntityOptions() {
    }

    public static void define(IOptionDefinitionContext context, Choice choice) {
        choice.add(context, WHO, List.of(ALL, LIVING, PLAYERS));
        context.addOption(RANGE, TypeHandles.FLOAT).withDefaultValue(16f).build();
        context.addOption(OWNER, TypeHandles.BOOL).withDefaultValue(false).build();
    }

    public static BodyData read(AbstractNodeModel node) {
        var source = switch (VFXContext.optionOf(node, WHO, String.class, ALL)) {
            case LIVING -> BodyData.Source.LIVING;
            case PLAYERS -> BodyData.Source.PLAYERS;
            default -> BodyData.Source.ENTITIES;
        };
        return new BodyData(source, Math.clamp(VFXContext.optionOf(node, RANGE, Float.class, 16f), 0f, 256f),
                VFXContext.optionOf(node, OWNER, Boolean.class, false));
    }
}
