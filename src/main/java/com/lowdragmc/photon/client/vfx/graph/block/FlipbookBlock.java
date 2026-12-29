package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

@UseWithContext({UpdateContext.class, OutputContext.class})
@NodeAttribute(name = "vfx_flipbook", group = "vfx_block/vfx_output", graphTypes = VFXGraph.class, priority = 10)
public class FlipbookBlock extends VFXBlock {
    public static final String BY = "by";
    public static final String LIFE = "Life";
    public static final String TIME = "Time";
    public static final String COLUMNS = "columns";
    public static final String ROWS = "rows";
    public static final String RANDOM_START = "randomStart";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, BY, List.of(LIFE, TIME));
        context.addOption(COLUMNS, TypeHandles.INT).withDefaultValue(0).build();
        context.addOption(ROWS, TypeHandles.INT).withDefaultValue(0).build();
        flag(context, RANDOM_START, false);
        if (option(RANDOM_START, Boolean.class, false)) perOption(context);
    }

    private int count(String side) {
        return Math.max(option(side, Integer.class, 0), 0);
    }

    private boolean overLife() {
        return LIFE.equals(option(BY, String.class, LIFE));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "frames", 0f);
        number(context, overLife() ? "cycles" : "framesPerSecond", overLife() ? 1f : 12f);
    }

    /** Whether it can say by itself how many frames there are. */
    public boolean countsFrames() {
        if (Math.max(count(COLUMNS), 1) * Math.max(count(ROWS), 1) > 1) return true;
        var port = getNodeModel() instanceof NodeModel node ? node.getInputsById().get("frames") : null;
        if (port == null || port.isConnected() || port.getEmbeddedValue() == null) return true;
        return !(port.getEmbeddedValue().getValue() instanceof Number number) || number.floatValue() >= 1;
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        int columns = count(COLUMNS), rows = count(ROWS);
        var sheet = vfx.sheet(columns > 0 || rows > 0 ? Math.max(columns, 1) : 0, Math.max(rows, columns > 0 ? 1 : 0));
        if (sheet == null) sheet = new ShaderExpr("1.0", GlslType.FLOAT);
        var wanted = ctx.temp(GlslType.FLOAT, ctx.input("frames").code());
        var frames = ctx.temp(GlslType.FLOAT, "(" + wanted + " >= 1.0 ? " + wanted + " : " + sheet + ")");
        String at;
        if (overLife()) {
            var all = ctx.temp(GlslType.FLOAT, ctx.input("cycles") + " * " + frames);
            at = all + " * clamp(" + vfx.read(VFXAttributes.AGE) + " / max(" + vfx.read(VFXAttributes.LIFETIME) + ", 1e-6), 0.0, 0.9999)";
            // the last one stays, or it would blend into the first
            if (!option(RANDOM_START, Boolean.class, false)) at = "min(" + at + ", max(" + all + " - 1.0, 0.0))";
        } else at = vfx.read(VFXAttributes.AGE) + " * " + ctx.input("framesPerSecond");
        if (option(RANDOM_START, Boolean.class, false)) at += " + floor(" + vfx.random(0) + " * " + frames + ")";
        ctx.line(vfx.write(VFXAttributes.TEX_INDEX) + " = mod(" + at + ", " + frames + ");");
    }
}
