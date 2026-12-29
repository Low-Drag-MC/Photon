package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Border;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * Water that runs over uneven ground, as columns standing on a level grid. What passes from one to the next speeds up
 * with the difference between their surfaces, as if there were pipes between them. One iteration finds that out, the
 * next one moves the water: two are one step in time, and as many as there are share the step of the effect.
 */
@UseWithContext(SimulationStageContext.class)
@NodeAttribute(name = "vfx_shallow_water", group = "vfx_block/vfx_grid", graphTypes = VFXGraph.class, priority = 4)
public class ShallowWaterBlock extends GridBlock {
    public static final String BORDERS = "borders";
    public static final String CLOSED = "Closed";
    public static final String OPEN = "Open";
    /** How high the ground is, for the graph to set. */
    public static final VFXAttribute GROUND = VFXAttribute.custom("ground", GlslType.FLOAT);
    public static final VFXAttribute DEPTH = VFXAttribute.custom("depth", GlslType.FLOAT);
    /** Cubic blocks a second that leave over the sides at -x, +x, -z and +z. */
    private static final VFXAttribute FLUX = VFXAttribute.custom("flux", GlslType.VEC4);
    /** The velocity it left the cell with. Whatever else has become of it since pushes the water. */
    private static final VFXAttribute RAN = VFXAttribute.custom("ran", GlslType.VEC2);
    /** Where the ground is found. */
    public static final String GROUND_FROM = "ground";
    public static final String BLOCKS = "Blocks";
    public static final String ATTRIBUTE = "Attribute";
    /** Water seeps away once it is no deeper than this. */
    private static final String THIN = "0.05";

    private boolean findsGround() {
        return BLOCKS.equals(option(GROUND_FROM, String.class, BLOCKS));
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, GROUND_FROM, List.of(BLOCKS, ATTRIBUTE));
        choice(context, BORDERS, List.of(CLOSED, OPEN));
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "level", 0f);
        if (findsGround()) {
            number(context, "above", 2f);
            number(context, "below", 8f);
        }
        number(context, "gravity", 9.8f);
        number(context, "damping", 0.2f);
        number(context, "seepage", 0f);
    }

    /** A height as a node of this space takes it, in that of the simulation. */
    static String height(VFXScope vfx, ShaderExpr height, VFXSpace space) {
        return vfx.toSimulation(new ShaderExpr("vec3(0.0, " + height + ", 0.0)", GlslType.VEC3), Meaning.POSITION, space) + ".y";
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx, GridCells grid) {
        int steps = vfx.iterations() / 2;
        if (steps == 0) {
            ctx.error(Component.translatable("vfx.error.iterations", 2));
            return;
        }
        if (grid.shape().spans(1)) {
            ctx.error(Component.translatable("vfx.error.not_level"));
            return;
        }
        var next = new ShaderExpr("next", GlslType.IVEC3);
        ctx.line("const ivec3 SIDES[4] = ivec3[4](ivec3(-1, 0, 0), ivec3(1, 0, 0), ivec3(0, 0, -1), ivec3(0, 0, 1));");
        ctx.line("float share = max(" + vfx.deltaTime() + " / float(" + steps + "), 1e-6), area = PV_CELL.x * PV_CELL.z;");
        ctx.line("float deep = " + vfx.readStart(DEPTH) + ";");
        ctx.line("vec4 flux = " + vfx.readStart(FLUX) + ";");
        ctx.line("vec2 most = PV_CELL.xz / share;");
        ctx.line("if ((" + vfx.iteration() + " & 1) == 0) {");
        ctx.line("float ground = " + vfx.readStart(GROUND) + ", damping = exp(-max(" + ctx.input("damping") + ", 0.0) * share);");
        ctx.line("if (" + vfx.iteration() + " == 0) {");
        if (findsGround()) {
            OnGroundBlock.find(ctx, vfx, "PD_BLOCKS", ctx.input("above").code(), ctx.input("below").code());
            ctx.line("ground = height;");
            ctx.line(vfx.write(GROUND) + " = ground;");
        }
        ctx.line("if (" + vfx.isNewborn() + ") {");
        ctx.line("deep = max(deep, " + height(vfx, ctx.input("level"), space()) + " - ground);");
        ctx.line(vfx.write(DEPTH) + " = deep;");
        ctx.line("}");
        ctx.line("}");
        ctx.line("for (int i = 0; i < 4; i++) {");
        ctx.line("ivec3 next = cell + SIDES[i];");
        ctx.line("bool there = " + grid.has(next) + ";");
        ctx.line("float far = i < 2 ? PV_CELL.x : PV_CELL.z;");
        ctx.line("float beyond = there ? " + grid.in(GROUND, next, Border.CLAMP) + " : ground;");
        ctx.line("float level = there ? beyond + " + grid.in(DEPTH, next, Border.CLAMP) + " : " + (option(BORDERS, String.class, CLOSED).equals(OPEN) ? "ground" : "ground + deep") + ";");
        // only as much as stands over the edge between the two gets across
        ctx.line("float over = max(max(ground + deep, level) - max(ground, beyond), 0.0);");
        // a wave that crossed more than half a cell at once would grow out of nothing
        ctx.line("float pull = min(max(" + ctx.input("gravity") + ", 0.0), pow(0.5 * far / share, 2.0) / max(over, 1e-4));");
        // the two of them have one flow between them, only one way: were each to speed up on its own, it would be twice as fast
        ctx.line("float back = there ? " + grid.in(FLUX, next, Border.CLAMP) + "[i ^ 1] : 0.0;");
        ctx.line("flux[i] = max((flux[i] - back) * damping + share * pull * over * (area / far) * (ground + deep - level) / far, 0.0);");
        ctx.line("if (over <= 0.0" + (option(BORDERS, String.class, CLOSED).equals(CLOSED) ? " || !there" : "") + ") flux[i] = 0.0;");
        ctx.line("}");
        // nothing is known of the others yet
        ctx.line("if (" + vfx.isNewborn() + " && " + vfx.iteration() + " == 0) flux = vec4(0.0);");
        ctx.line("float leaves = dot(flux, vec4(1.0)) * share;");
        ctx.line(vfx.write(FLUX) + " = leaves > deep * area ? flux * (deep * area / leaves) : flux;");
        ctx.line("} else {");
        ctx.line("vec4 comes = vec4(0.0);");
        ctx.line("for (int i = 0; i < 4; i++) {");
        ctx.line("ivec3 next = cell + SIDES[i];");
        ctx.line("if (" + grid.has(next) + ") comes[i] = " + grid.in(FLUX, next, Border.CLAMP) + "[i ^ 1];");
        ctx.line("}");
        ctx.line("float after = max(deep + share * dot(comes - flux, vec4(1.0)) / area, 0.0);");
        ctx.line("if (after < " + THIN + ") after = max(after - max(" + ctx.input("seepage") + ", 0.0) * share, 0.0);");
        ctx.line(vfx.write(DEPTH) + " = after;");
        ctx.line("vec2 through = 0.5 * vec2(comes.x - flux.x + flux.y - comes.y, comes.z - flux.z + flux.w - comes.w);");
        ctx.line("float mean = 0.5 * (deep + after);");
        ctx.line("vec2 way = mean > 1e-3 ? through / (PV_CELL.zx * mean) : vec2(0.0);");
        ctx.line("way = clamp(way, -most, most);");
        // each of two neighbours adds half of what it is pushed with to the flow between them, which takes effect with the next round
        ctx.line("if (" + vfx.iteration() + " == 1) {");
        ctx.line("vec2 push = clamp(" + vfx.readStart(VFXAttributes.VELOCITY) + ".xz - " + vfx.readStart(RAN) + ", -most, most) * PV_CELL.zx * (0.5 * after);");
        ctx.line(vfx.write(FLUX) + " = flux + vec4(-push.x, push.x, -push.y, push.y);");
        ctx.line("}");
        ctx.line(vfx.write(RAN) + " = way;");
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = vec3(way.x, 0.0, way.y);");
        ctx.line(vfx.write(Water.LEVEL) + " = " + vfx.readStart(GROUND) + " + after;");
        ctx.line("}");
    }
}
