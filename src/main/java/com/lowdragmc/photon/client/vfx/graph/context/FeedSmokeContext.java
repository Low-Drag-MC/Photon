package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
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
        choices.add(context, SmokeOutputContext.ALONG, SmokeOutputContext.ALONGS);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        super.onDefinePorts(context);
        SmokeOutputContext.defineSource(context, along());
    }

    private String along() {
        return option(SmokeOutputContext.ALONG, String.class, SmokeOutputContext.AT_PLACE);
    }

    @Override
    public boolean fills() {
        return along().equals(SmokeOutputContext.IN_SPACE);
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
        SmokeOutputContext.emit(ctx, vfx, (value, meaning) -> {
            var world = vfx.simulationToWorld(value, meaning);
            return new ShaderExpr(meaning == Meaning.POSITION ? "(ps_fromWorld * vec4(" + world + ", 1.0)).xyz" : "(mat3(ps_fromWorld) * " + world + ")", GlslType.VEC3);
        }, " * " + vfx.worldLength() + " * length(ps_fromWorld[1].xyz)", along());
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
