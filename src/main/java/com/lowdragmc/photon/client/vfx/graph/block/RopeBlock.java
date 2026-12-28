package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.StripData.Link;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import java.util.List;

/**
 * Keeps the particles of a ribbon a length apart. All move at once, each by where the others were before, so it takes
 * several rounds; what they moved by becomes speed.
 */
@UseWithContext(SimulationStageContext.class)
@NodeAttribute(name = "vfx_rope", group = "vfx_block/vfx_force", graphTypes = VFXGraph.class, priority = 24)
public class RopeBlock extends VFXBlock {
    public static final String HOLD = "hold";
    public static final String FIRST = "First";
    public static final String FIRST_TWO = "First Two";
    public static final String BOTH_ENDS = "Both Ends";
    public static final String NOTHING = "Nothing";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, HOLD, List.of(FIRST, FIRST_TWO, BOTH_ENDS, NOTHING));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "length", 0.1f);
        number(context, "stiffness", 1f);
        number(context, "bend", 0f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var strips = vfx.strips();
        var particles = vfx.own();
        var hold = option(HOLD, String.class, FIRST);
        int held = hold.equals(NOTHING) ? 0 : hold.equals(FIRST_TWO) ? 2 : 1;
        boolean both = hold.equals(BOTH_ENDS);
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        vfx.include("photon:vfx/rope.glsl");

        ctx.line("{");
        ctx.line("int slots[5] = int[5](-1, -1, int(pv_slot), -1, -1);");
        var self = new ShaderExpr("slots[2]", GlslType.INT);
        ctx.line("int place = " + strips.link(self, Link.PLACE) + ", count = " + strips.link(self, Link.COUNT) + ";");
        for (int i : new int[]{1, 0, 3, 4}) {
            var link = i < 2 ? Link.PREVIOUS : Link.NEXT;
            ctx.line("slots[" + i + "] = " + particles.living(strips.link(new ShaderExpr("slots[" + (i < 2 ? i + 1 : i - 1) + "]", GlslType.INT), link)) + ";");
        }
        ctx.line("PD_Rope rope;");
        ctx.line("for (int i = 0; i < 5; i++) {");
        ctx.line("rope.there[i] = slots[i] >= 0;");
        ctx.line("rope.at[i] = " + particles.read(VFXAttributes.POSITION, new ShaderExpr("slots[i]", GlslType.INT)) + ";");
        ctx.line("rope.held[i] = place + i - 2 < " + held + (both ? " || place + i - 2 == count - 1;" : ";"));
        ctx.line("}");
        ctx.line("rope.at[2] = " + vfx.readStart(VFXAttributes.POSITION) + ";");
        ctx.line("if (rope.held[2]) {");
        // forces do nothing to what is held; whoever sets its position does
        ctx.line(vfx.write(VFXAttributes.POSITION) + " -= " + velocity + " * " + vfx.deltaTime() + ";");
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = vec3(0.0);");
        ctx.line(vfx.writeStart(VFXAttributes.VELOCITY) + " = vec3(0.0);");
        ctx.line("} else {");
        ctx.line("rope.length = max(" + ctx.input("length") + ", 1e-5);");
        ctx.line("rope.stiffness = clamp(" + ctx.input("stiffness") + ", 0.0, 1.0);");
        ctx.line("rope.bend = clamp(" + ctx.input("bend") + ", 0.0, 1.0);");
        ctx.line("rope.luck = vec3(pv_random(1u), pv_random(2u), pv_random(3u)) - 0.5;");
        ctx.line("vec3 there = pd_ropeSolve(rope, place, " + (held > 0 && !both) + ");");
        if (held > 0) reach(ctx, vfx, strips.link(self, Link.FIRST), "place");
        if (both) reach(ctx, vfx, strips.link(self, Link.LAST), "count - 1 - place");
        ctx.line("vec3 move = there - rope.at[2];");
        ctx.line(vfx.write(VFXAttributes.POSITION) + " += move;");
        // it is not on its way there: what is in between would keep a rope caught behind it for good
        ctx.line(vfx.writeStart(VFXAttributes.POSITION) + " += move;");
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " += move / max(pv_stepTime, 1e-4);");
        ctx.line("}");
        ctx.line("}");
    }

    private static void reach(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr end, String places) {
        ctx.line("{");
        ctx.line("int end = " + vfx.own().living(end) + ";");
        ctx.line("if (end >= 0) there = pd_ropeReach(rope, there, " + vfx.own().read(VFXAttributes.POSITION, new ShaderExpr("end", GlslType.INT)) + ", " + places + ");");
        ctx.line("}");
    }
}
