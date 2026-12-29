package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.world.BlockData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** Finds the ground straight below and puts the particle there, or has it remember how high that is. */
@UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
@NodeAttribute(name = "vfx_on_ground", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 7)
public class OnGroundBlock extends VFXBlock {
    public static final String WHAT = "what";
    public static final String SETS = "sets";
    public static final String POSITION = "Position";
    public static final String HEIGHT = "Height";
    public static final String NAME = "name";
    public static final String WITHOUT = "without";
    public static final String LEAVE = "Leave";
    public static final String KILL = "Kill";
    public static final String AT_HEIGHT = "At Height";

    private boolean remembers() {
        return HEIGHT.equals(option(SETS, String.class, POSITION));
    }

    private String without() {
        return option(WITHOUT, String.class, LEAVE);
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WHAT, List.of(CollideBlocksBlock.BLOCKS, CollideBlocksBlock.FLUIDS, CollideBlocksBlock.BOTH));
        choice(context, SETS, List.of(POSITION, HEIGHT));
        if (remembers()) context.addOption(NAME, TypeHandles.STRING).withDefaultValue(ShallowWaterBlock.GROUND.name().replaceFirst("^custom_", "")).build();
        choice(context, WITHOUT, List.of(LEAVE, KILL, AT_HEIGHT));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "above", 2f);
        number(context, "below", 8f);
        number(context, "lift", 0f);
        if (without().equals(AT_HEIGHT)) number(context, "height", 0f);
    }

    /**
     * A float {@code height}, in simulation space, and an int {@code found}: 0 for no ground, 1 for some, 2 for a place
     * that is inside of it, whose height is as far up as was looked.
     */
    static void find(ShaderCompileContext ctx, VFXScope vfx, String what, String above, String below) {
        vfx.use(BlockData.INSTANCE);
        ctx.line("vec3 middle = " + vfx.read(VFXAttributes.POSITION) + ";");
        ctx.line("float above = max(" + above + ", 0.0), below = max(" + below + ", 0.0);");
        ctx.line("vec3 lowest = " + world(vfx, "middle - vec3(0.0, below, 0.0)") + ";");
        ctx.line("float begins = above, share = -1.0;");
        // from right inside of a ceiling: it is what is under that
        ctx.line("for (int i = 0; i < 5 && share < 0.0; i++) {");
        ctx.line("begins = above * (1.0 - 0.25 * float(i));");
        ctx.line("share = pd_groundBelow(" + world(vfx, "middle + vec3(0.0, begins, 0.0)") + ", lowest, " + what + ");");
        ctx.line("}");
        ctx.line("float height = middle.y + (share < 0.0 ? above : mix(begins, -below, min(share, 1.0)));");
        ctx.line("int found = share < 0.0 ? 2 : share <= 1.0 ? 1 : 0;");
        ctx.line("pd_blocksRequest();");
    }

    private static ShaderExpr world(VFXScope vfx, String place) {
        return vfx.simulationToWorld(new ShaderExpr(place, GlslType.VEC3), Meaning.POSITION);
    }

    @Override
    public boolean mayEnd() {
        return without().equals(KILL);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        ctx.line("{");
        var what = CollideBlocksBlock.what(option(WHAT, String.class, CollideBlocksBlock.BLOCKS));
        find(ctx, vfx, what, ctx.input("above").code(), ctx.input("below").code());
        if (!without().equals(AT_HEIGHT)) ctx.line("if (found != 0) {");
        else ctx.line("if (found == 0) height = " + ctx.input("height") + ";");
        var up = "height + " + ctx.input("lift");
        if (remembers()) ctx.line(vfx.write(VFXAttribute.custom(option(NAME, String.class, ""), GlslType.FLOAT)) + " = " + up + ";");
        else ctx.line(vfx.write(VFXAttributes.POSITION) + ".y = " + up + ";");
        if (!without().equals(AT_HEIGHT)) ctx.line("}");
        if (without().equals(KILL)) {
            ctx.line("if (found == 0) {");
            vfx.kill();
            ctx.line("}");
        }
        ctx.line("}");
    }
}
