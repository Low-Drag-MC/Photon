package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Plays the sprite sheet of a quad output, by the second or over the particle's life. */
@UseWithContext({UpdateContext.class, OutputContext.class})
@NodeAttribute(name = "vfx_flipbook", group = "vfx_block/vfx_output", graphTypes = VFXGraph.class, priority = 10)
public class FlipbookBlock extends VFXBlock {
    private static final String BY = "by";
    private static final String LIFE = "Life";
    private static final String TIME = "Time";
    private static final String RANDOM_START = "randomStart";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, BY, List.of(LIFE, TIME));
        flag(context, RANDOM_START, false);
    }

    private boolean overLife() {
        return LIFE.equals(option(BY, String.class, LIFE));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "frames", 4f);
        number(context, overLife() ? "cycles" : "framesPerSecond", overLife() ? 1f : 12f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var frames = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("frames") + ", 1.0)");
        // short of the end, or the last moment would show the first frame again
        var at = overLife() ? ctx.input("cycles") + " * " + frames + " * clamp(" + vfx.read(VFXAttributes.AGE) + " / max("
                + vfx.read(VFXAttributes.LIFETIME) + ", 1e-6), 0.0, 0.9999)"
                : vfx.read(VFXAttributes.AGE) + " * " + ctx.input("framesPerSecond");
        if (option(RANDOM_START, Boolean.class, false)) at += " + floor(" + vfx.random(0) + " * " + frames + ")";
        ctx.line(vfx.write(VFXAttributes.TEX_INDEX) + " = mod(" + at + ", " + frames + ");");
    }
}
