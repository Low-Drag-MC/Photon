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
import com.lowdragmc.photon.client.vfx.compiler.SmokeGlsl;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import net.minecraft.network.chat.Component;

/** Has particles feed the gas of a {@link SmokeOutputContext} that belongs to another system: one gas, sources of several kinds. */
@NodeAttribute(name = "vfx_output_feed_smoke", group = "vfx_context", graphTypes = VFXGraph.class, priority = 67)
public class FeedSmokeContext extends OutputContext implements SystemReference {
    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(SYSTEM, TypeHandles.STRING).withDefaultValue("").build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        super.onDefinePorts(context);
        SmokeOutputContext.defineSource(context);
    }

    @Override
    public String system() {
        return option(SYSTEM, String.class, "").strip();
    }

    @Override
    public boolean isToSmoke() {
        return true;
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        if (!vfx.feedSmoke(system())) {
            ctx.error(Component.translatable("vfx.error.no_smoke"));
            return;
        }
        // its box may be in the other space
        var place = vfx.simulationToWorld(vfx.read(VFXAttributes.POSITION), Meaning.POSITION);
        var velocity = vfx.simulationToWorld(vfx.read(VFXAttributes.VELOCITY), Meaning.DIRECTION);
        SmokeGlsl.emit(ctx, SmokeOutputContext.source(ctx, vfx,
                new ShaderExpr("(ps_fromWorld * vec4(" + place + ", 1.0)).xyz", GlslType.VEC3),
                new ShaderExpr("(mat3(ps_fromWorld) * " + velocity + ")", GlslType.VEC3),
                new ShaderExpr("(" + ctx.input("radius") + " * " + vfx.worldLength() + " * length(ps_fromWorld[1].xyz))", GlslType.FLOAT)));
    }

    @Override
    public String lighting() {
        return LIGHT_FULL;
    }

    @Override
    public String sort() {
        return SORT_OFF;
    }

    @Override
    public boolean culls() {
        return false;
    }

    @Override
    public CompiledVFX.Shape shape() {
        return CompiledVFX.Shape.FEED;
    }
}
