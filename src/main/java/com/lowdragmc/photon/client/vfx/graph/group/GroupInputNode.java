package com.lowdragmc.photon.client.vfx.graph.group;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.operator.VFXOperator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Something a {@link GroupContext} asks of whoever uses it. Two of one name are the same input. */
@NodeAttribute(name = "vfx_group_input", group = "vfx_operator/vfx_group", graphTypes = VFXGraph.class, priority = 10)
public class GroupInputNode extends VFXOperator {
    public static final String NAME = "name";
    public static final String TYPE = "type";
    public static final String DEFAULT = "default";
    public static final String VALUE = "value";

    private static final Map<String, TypeHandle> HANDLES = new LinkedHashMap<>();

    static {
        HANDLES.put("Float", TypeHandles.FLOAT);
        HANDLES.put("Int", TypeHandles.INT);
        HANDLES.put("Bool", TypeHandles.BOOL);
        HANDLES.put("Vec2", RenderTypeGraphTypes.VEC2);
        HANDLES.put("Vec3", RenderTypeGraphTypes.VEC3);
        HANDLES.put("Vec4", RenderTypeGraphTypes.VEC4);
        HANDLES.put("Color", TypeHandles.HDR_COLOR);
        HANDLES.put("Curve", RenderTypeGraphTypes.CURVE);
        HANDLES.put("Gradient", RenderTypeGraphTypes.GRADIENT);
        HANDLES.put("Texture", RenderTypeGraphTypes.SAMPLER2D);
        HANDLES.put("Mesh", VFXTypes.MESH);
        HANDLES.put("Volume", VFXTypes.VOLUME);
        HANDLES.put("Points", VFXTypes.POINTS);
        HANDLES.put("List", VFXTypes.LIST);
    }

    public static final List<String> TYPES = List.copyOf(HANDLES.keySet());

    public static TypeHandle typeOf(String type) {
        return HANDLES.getOrDefault(type, TypeHandles.FLOAT);
    }

    /** The one of {@link #TYPES} whose values {@code handle} can have as they are. */
    public static String nameOf(TypeHandle handle) {
        if (handle.equals(TypeHandles.COLOR)) return "Color";
        for (var entry : HANDLES.entrySet()) {
            if (entry.getValue().equals(handle)) return entry.getKey();
        }
        var type = GlslType.of(handle);
        for (var entry : HANDLES.entrySet()) {
            if (type != null && GlslType.of(entry.getValue()) == type) return entry.getKey();
        }
        return TYPES.getFirst();
    }

    /** Whether values of this kind can be one. */
    public static boolean isInput(TypeHandle handle) {
        return HANDLES.containsValue(handle) || GlslType.of(handle) != null && HANDLES.values().stream().anyMatch(known -> GlslType.of(known) == GlslType.of(handle));
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("value").build();
        choice(context, TYPE, TYPES);
    }

    public String name() {
        return option(NAME, String.class, "").strip();
    }

    public String type() {
        return option(TYPE, String.class, TYPES.getFirst());
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort(DEFAULT, typeOf(type()));
        context.addOutputPort(VALUE, typeOf(type()));
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        if (GlslType.of(typeOf(type())) == null) return;
        var given = vfx.given(name());
        ctx.output(VALUE, given != null ? given : ctx.input(DEFAULT));
    }
}
