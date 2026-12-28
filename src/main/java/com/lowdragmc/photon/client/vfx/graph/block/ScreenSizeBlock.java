package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.CameraData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import java.util.List;

/** Sizes particles by the pixels they cover. */
@UseWithContext(OutputContext.class)
@NodeAttribute(name = "vfx_screen_size", group = "vfx_block/vfx_output", graphTypes = VFXGraph.class, priority = 7)
public class ScreenSizeBlock extends VFXBlock {
    private static final String MODE = "mode";
    private static final String EXACT = "Exact";
    /** Grows what gets too small, and fades it by as much: it stops flickering in and out. */
    private static final String AT_LEAST = "At Least";
    private static final String AT_MOST = "At Most";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, MODE, List.of(EXACT, AT_LEAST, AT_MOST));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "pixels", 4f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var wanted = ctx.temp(GlslType.FLOAT, "max(" + ctx.input("pixels") + ", 0.0) * " + CameraData.blocksPerPixel(vfx) + " * max("
                + CameraData.depth(ctx, vfx, vfx.read(VFXAttributes.POSITION)) + ", 0.0)");
        var size = vfx.read(VFXAttributes.SIZE);
        switch (option(MODE, String.class, EXACT)) {
            case AT_LEAST -> {
                vfx.read(VFXAttributes.ALPHA);
                ctx.line("if (" + size + " < " + wanted + ") " + vfx.write(VFXAttributes.ALPHA) + " *= (" + size + " * " + size
                        + ") / max(" + wanted + " * " + wanted + ", 1e-12);");
                ctx.line(vfx.write(VFXAttributes.SIZE) + " = max(" + size + ", " + wanted + ");");
            }
            case AT_MOST -> ctx.line(vfx.write(VFXAttributes.SIZE) + " = min(" + size + ", " + wanted + ");");
            default -> ctx.line(vfx.write(VFXAttributes.SIZE) + " = " + wanted + ";");
        }
    }
}
