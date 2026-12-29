package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.render.OutputLook;

/** Has a particle look like a black hole, as far around it as the particle is large. The material {@code photon:black_hole} draws it. */
@UseWithContext(MeshOutputContext.class)
@NodeAttribute(name = "vfx_black_hole_look", group = "vfx_block/vfx_output", graphTypes = VFXGraph.class, priority = 13)
public class BlackHoleLookBlock extends VFXBlock {
    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "horizon", 0.032f);
        number(context, "bending", 1f);
        number(context, "diskInner", 3.6f);
        number(context, "diskOuter", 15f);
        number(context, "thickness", 0.8f);
        number(context, "density", 1f);
        number(context, "speed", 1f);
        number(context, "brightness", 1f);
        number(context, "ring", 1f);
        WaterLookBlock.color(context, "innerColor", 1f, 0.75f, 0.55f, 1f);
        WaterLookBlock.color(context, "middleColor", 0.75f, 0.36f, 0.42f, 1f);
        WaterLookBlock.color(context, "outerColor", 0.17f, 0.16f, 0.42f, 1f);
    }

    /** An output nobody has given a look yet gets this one. */
    @Override
    public void added(ContextNodeModel context) {
        if (!(VFXContext.of(context) instanceof OutputContext output) || !output.look().equals(OutputLook.defaultValue())) return;
        VFXGraph.setOption(context, OutputContext.LOOK, look());
    }

    public static OutputLook look() {
        var setting = OutputLook.defaultValue().with(new CustomShaderMaterial(Photon.id("black_hole")), BlendMode.Preset.ALPHA).copy();
        setting.setModel(new MeshData(new ObjModelSource(Photon.id("models/cube.obj"))));
        var slot = setting.getMaterials().getFirst();
        slot.setCull(false);
        // the camera may be inside, and the shader looks itself what is in front
        slot.setDepthTest(false);
        return new OutputLook(setting);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        ctx.line(vfx.write(VFXAttributes.CUSTOM_DATA_0) + " = vec4(max(" + ctx.input("horizon") + ", 1e-4), " + ctx.input("bending") + ", max(" + ctx.input("diskInner") + ", 1.0), " + ctx.input("diskOuter") + ");");
        // the last one has the material know that there is a block
        ctx.line(vfx.write(VFXAttributes.CUSTOM_DATA_1) + " = vec4(max(" + ctx.input("thickness") + ", 1e-3), " + ctx.input("density") + ", " + vfx.system(SystemValue.TIME) + " * " + ctx.input("speed")
                + ", max(" + ctx.input("brightness") + ", 1e-6));");
        ctx.line(vfx.write(VFXAttributes.CUSTOM_DATA_2) + " = vec4(" + ctx.input("innerColor") + ".rgb, " + ctx.input("ring") + ");");
        var middle = ctx.temp(GlslType.VEC3, "floor(clamp(" + ctx.input("middleColor") + ".rgb, 0.0, 1.0) * 255.0 + 0.5)");
        ctx.line(vfx.write(VFXAttributes.CUSTOM_DATA_3) + " = vec4(" + ctx.input("outerColor") + ".rgb, dot(" + middle + ", vec3(1.0, 256.0, 65536.0)));");
    }
}
