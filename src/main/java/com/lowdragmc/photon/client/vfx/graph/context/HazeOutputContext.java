package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.LightGlsl;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;

/**
 * Whoever stands near a particle sees less far: the fog of the world itself comes closer and takes the particle's colour,
 * as thick as the particle is opaque. Blocks, creatures, particles and smoke all fade in it alike, and it costs nothing.
 */
@NodeAttribute(name = "vfx_output_haze", group = "vfx_context", graphTypes = VFXGraph.class, priority = 64)
public class HazeOutputContext extends OutputContext {
    private static final int MOST = 64;

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("").build();
        choices.add(context, LIGHTING, List.of(LIGHT_WORLD, LIGHT_FULL));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        super.onDefinePorts(context);
        context.addInputPort("radius", TypeHandles.FLOAT).withDefaultValue(16f);
        context.addInputPort("edge", TypeHandles.FLOAT).withDefaultValue(6f);
        context.addInputPort("begins", TypeHandles.FLOAT).withDefaultValue(0f);
        context.addInputPort("sight", TypeHandles.FLOAT).withDefaultValue(24f);
    }

    /** Which light it has is no matter of its kernel. */
    @Override
    public String lighting() {
        return LIGHT_FULL;
    }

    public LightGlsl.Settings settings() {
        return new LightGlsl.Settings(MOST, false, false);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        boolean lit = !option(LIGHTING, String.class, LIGHT_WORLD).equals(LIGHT_FULL);
        LightGlsl.emit(ctx, new LightGlsl.Haze(vfx.simulationToWorld(vfx.read(VFXAttributes.POSITION), Meaning.POSITION), vfx.read(VFXAttributes.COLOR),
                vfx.simulationToWorld(vfx.read(VFXAttributes.VELOCITY), Meaning.DIRECTION), ctx.input("radius"), ctx.input("edge"), ctx.input("begins"), ctx.input("sight"),
                new ShaderExpr(lit ? "1.0" : "0.0", GlslType.FLOAT)));
    }

    @Override
    public String sort() {
        return SORT_OFF;
    }

    @Override
    public CompiledVFX.Shape shape() {
        return CompiledVFX.Shape.HAZE;
    }
}
