package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Border;
import com.lowdragmc.photon.client.vfx.compiler.GridCells.Change;
import com.lowdragmc.photon.client.vfx.compiler.GridCells;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import net.minecraft.network.chat.Component;
import org.joml.Vector4f;

/**
 * Has the sheet over a grid look like water: at its level, with ripples, foam and colors by how deep it is. What is
 * finer than a cell the material {@code photon:water} draws by what this gives it as custom data.
 */
@UseWithContext(SurfaceOutputContext.class)
@NodeAttribute(name = "vfx_water_look", group = "vfx_block/vfx_output", graphTypes = VFXGraph.class, priority = 12)
public class WaterLookBlock extends GridBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        color(context, "shallowColor", 0.62f, 0.95f, 0.88f, 1f);
        color(context, "deepColor", 0.06f, 0.36f, 0.44f, 1f);
        number(context, "clarity", 1.33f);
        number(context, "depth", 1f);
        number(context, "ripples", 1f);
        number(context, "lightNet", 1f);
        number(context, "foamSize", 0.4f);
        number(context, "rim", 1f);
    }

    /** An output nobody has given a look yet gets the one of water. */
    @Override
    public void added(ContextNodeModel context) {
        if (!(VFXContext.of(context) instanceof OutputContext output) || !output.look().equals(OutputLook.defaultValue())) return;
        VFXGraph.setOption(context, OutputContext.LOOK, output.look().with(new CustomShaderMaterial(Photon.id("water")), BlendMode.Preset.ALPHA));
        VFXGraph.setOption(context, OutputContext.LIGHTING, OutputContext.LIGHT_WORLD);
    }

    static void color(IPortDefinitionContext context, String port, float r, float g, float b, float a) {
        context.addInputPort(port, TypeHandles.HDR_COLOR).withDefaultValue(new HDRColor(new Vector4f(r, g, b, a), 1f));
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx, GridCells grid) {
        if (grid.shape().spans(1)) {
            ctx.error(Component.translatable("vfx.error.not_level"));
            return;
        }
        vfx.include(Water.LIBRARY);
        boolean shallow = Water.isShallow(vfx), water = shallow || Water.hasWaves(vfx);
        var position = vfx.read(VFXAttributes.POSITION);
        var time = vfx.system(SystemValue.TIME);
        var cell = new ShaderExpr("cell", GlslType.IVEC3);
        ctx.line("float size = " + vfx.worldLength() + ", level = " + (water ? vfx.read(Water.LEVEL) : position + ".y") + ", shows = 1.0;");
        ctx.line("float depth = " + (shallow ? vfx.read(ShallowWaterBlock.DEPTH) + " * size"
                : vfx.isWritten(ShallowWaterBlock.GROUND) ? "max(level - " + vfx.read(ShallowWaterBlock.GROUND) + ", 0.0) * size" : ctx.input("depth")) + ";");
        // how much light its bulges gather on the ground
        ctx.line("float focus = 0.0;");
        if (water) {
            ctx.line("focus = (" + vfx.read(Water.LEVEL) + " - " + grid.change(Change.AVERAGE, Water.LEVEL, cell, Border.CLAMP) + ") * 4.0 / (PV_CELL.x * PV_CELL.z * size);");
            // right under the surface it is not gathered yet, and far below it has parted again
            ctx.line("focus = clamp(focus * " + (shallow ? "0.15" : "0.3") + " * depth * exp(-2.0 * depth), -0.5, 1.6);");
        }
        ctx.line("vec3 pattern = " + Water.pattern(vfx) + ", drift = "
                + (vfx.isWritten(FoamBlock.DRIFT) ? vfx.simulationToWorld(vfx.read(FoamBlock.DRIFT), Meaning.DIRECTION) : "vec3(0.0)") + ";");
        if (shallow) {
            // the sheet runs on into the shore as high as the water next to it stands, and ends where there is none
            ctx.line("if (" + vfx.read(ShallowWaterBlock.DEPTH) + " <= PV_DRY) {");
            ctx.line("float near = 0.0, levels = 0.0;");
            ctx.line("for (int i = 0; i < 25; i++) {");
            ctx.line("ivec3 off = ivec3(i % 5 - 2, 0, i / 5 - 2), next = cell + off;");
            ctx.line("if (" + grid.in(ShallowWaterBlock.DEPTH, new ShaderExpr("next", GlslType.IVEC3), Border.NOTHING) + " <= PV_DRY) continue;");
            ctx.line("float weight = 1.0 / float(off.x * off.x + off.z * off.z);");
            ctx.line("near += weight;");
            ctx.line("levels += weight * " + grid.in(Water.LEVEL, new ShaderExpr("next", GlslType.IVEC3), Border.NOTHING) + ";");
            ctx.line("}");
            ctx.line("float below = " + vfx.read(ShallowWaterBlock.GROUND) + " - 0.05 / size;");
            ctx.line("level = near > 0.0 ? min(levels / near, below) : below;");
            ctx.line("if (near <= 0.0) shows = 0.0;");
            ctx.line("} else {");
            // the edges between single cells are of the grid, not of the water
            ctx.line("float levels = 0.0, weights = 0.0;");
            ctx.line("for (int i = 0; i < 9; i++) {");
            ctx.line("ivec3 off = ivec3(i % 3 - 1, 0, i / 3 - 1), next = cell + off;");
            ctx.line("if (" + grid.in(ShallowWaterBlock.DEPTH, new ShaderExpr("next", GlslType.IVEC3), Border.NOTHING) + " <= PV_DRY) continue;");
            ctx.line("float weight = float((2 - abs(off.x)) * (2 - abs(off.z)));");
            ctx.line("weights += weight;");
            ctx.line("levels += weight * " + grid.in(Water.LEVEL, new ShaderExpr("next", GlslType.IVEC3), Border.NOTHING) + ";");
            ctx.line("}");
            ctx.line("if (weights > 0.0) level = levels / weights;");
            ctx.line("}");
        }
        ctx.line("if (depth > 0.0) level += pv_ripples(pattern.xz - drift.xz * 0.5, " + time + ", max(PV_CELL.x, PV_CELL.z) * size) * " + ctx.input("ripples") + " * smoothstep(0.05, 0.8, depth) / size;");
        ctx.line(vfx.write(VFXAttributes.POSITION) + ".y = level;");
        ctx.line("float rim = " + ctx.input("rim") + ";");
        ctx.line("vec2 inwards = vec2(min(cell.xz, PV_CELLS.xz - 1 - cell.xz)) * PV_CELL.xz * size;");
        ctx.line("if (rim > 0.0) shows *= smoothstep(0.0, rim, min(inwards.x, inwards.y));");
        ctx.line("float clarity = max(" + ctx.input("clarity") + ", 0.01);");
        ctx.line("vec4 tone = mix(" + ctx.input("shallowColor") + ", " + ctx.input("deepColor") + ", 1.0 - exp(-depth / clarity));");
        ctx.line(vfx.write(VFXAttributes.COLOR) + " = " + vfx.read(VFXAttributes.COLOR) + " * vec4(tone.rgb, tone.a * shows);");
        ctx.line(vfx.write(VFXAttributes.CUSTOM_DATA_0) + " = vec4(pattern.xz, " + (vfx.isWritten(FoamBlock.FOAM) ? vfx.read(FoamBlock.FOAM) : "0.0") + ", focus);");
        ctx.line(vfx.write(VFXAttributes.CUSTOM_DATA_1) + " = vec4(drift.xz, " + time + ", max(PV_CELL.x, PV_CELL.z) * size);");
        ctx.line(vfx.write(VFXAttributes.CUSTOM_DATA_2) + " = vec4(" + ctx.input("ripples") + ", " + ctx.input("lightNet") + ", " + ctx.input("foamSize") + ", clarity);");
    }
}
