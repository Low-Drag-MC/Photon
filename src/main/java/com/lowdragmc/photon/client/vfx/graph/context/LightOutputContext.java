package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.LightGlsl;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.List;
import net.minecraft.util.Mth;

/**
 * Has particles light the world around them, in their own colour and as strong as they are opaque. The lights are
 * Photon's dynamic lights, which the CPU keeps: they come a few frames after the particles, moved on by their speed.
 */
@NodeAttribute(name = "vfx_output_light", group = "vfx_context", graphTypes = VFXGraph.class, priority = 65)
public class LightOutputContext extends OutputContext {
    /** Lights at once; with more particles than that every second, third... has one. */
    public static final String MOST = "most";
    public static final String SHADOWS = "shadows";
    /** A cone along {@code direction}, or the way the particle flies, in place of light all around. */
    public static final String SPOT = "spot";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("").build();
        context.addOption(MOST, TypeHandles.INT).withDefaultValue(32).build();
        context.addOption(SHADOWS, TypeHandles.BOOL).withDefaultValue(false).build();
        context.addOption(SPOT, TypeHandles.BOOL).withDefaultValue(false).build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        super.onDefinePorts(context);
        context.addInputPort("intensity", TypeHandles.FLOAT).withDefaultValue(4f);
        context.addInputPort("range", TypeHandles.FLOAT).withDefaultValue(4f);
        context.addInputPort("sourceRadius", TypeHandles.FLOAT).withDefaultValue(0.1f);
        context.addInputPort("volumetric", TypeHandles.FLOAT).withDefaultValue(0f);
        if (spot()) {
            context.addInputPort("direction", RenderTypeGraphTypes.VEC3).withoutConfigurator();
            context.addInputPort("innerAngle", TypeHandles.FLOAT).withDefaultValue(20f);
            context.addInputPort("outerAngle", TypeHandles.FLOAT).withDefaultValue(35f);
        }
    }

    public boolean spot() {
        return option(SPOT, Boolean.class, false);
    }

    public LightGlsl.Settings settings() {
        return new LightGlsl.Settings(Mth.clamp(option(MOST, Integer.class, 32), 1, 1024), option(SHADOWS, Boolean.class, false), spot());
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        var direction = spot() && ctx.isConnected("direction") ? vfx.toSimulation(ctx.input("direction"), Meaning.DIRECTION, VFXSpace.LOCAL)
                : velocity;
        LightGlsl.emit(ctx, new LightGlsl.Light(vfx.simulationToWorld(vfx.read(VFXAttributes.POSITION), Meaning.POSITION),
                ctx.input("range"), vfx.read(VFXAttributes.COLOR), ctx.input("intensity"),
                vfx.simulationToWorld(velocity, Meaning.DIRECTION), ctx.input("sourceRadius"),
                vfx.simulationToWorld(direction, Meaning.DIRECTION), ctx.input("volumetric"),
                spot() ? ctx.input("innerAngle") : new ShaderExpr("0.0", GlslType.FLOAT),
                spot() ? ctx.input("outerAngle") : new ShaderExpr("0.0", GlslType.FLOAT)));
    }

    @Override
    public String sort() {
        return SORT_OFF;
    }

    @Override
    public List<String> optionChoices(String optionId) {
        return List.of();
    }

    @Override
    public CompiledVFX.Shape shape() {
        return CompiledVFX.Shape.LIGHT;
    }
}
