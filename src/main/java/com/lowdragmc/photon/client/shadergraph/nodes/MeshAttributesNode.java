package com.lowdragmc.photon.client.shadergraph.nodes;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.shadergraph.PhotonShaderCompiler;
import com.lowdragmc.photon.client.shadergraph.PhotonShaderFunctionGraph;
import com.lowdragmc.photon.client.shadergraph.ShaderGraph;

@NodeAttribute(name = "photon_mesh_attributes", group = "photon_input",
        graphTypes = {ShaderGraph.class, PhotonShaderFunctionGraph.class})
public class MeshAttributesNode extends ShaderNode {

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addOutputPort("vertexColor", RenderTypeGraphTypes.VEC4);
        context.addOutputPort("uv1", RenderTypeGraphTypes.VEC2);
        context.addOutputPort("uv2", RenderTypeGraphTypes.VEC2);
        context.addOutputPort("uv3", RenderTypeGraphTypes.VEC2);
    }

    @Override
    public void compile(ShaderCompileContext ctx) {
        var white = new ShaderExpr("vec4(1.0)", GlslType.VEC4);
        var zero2 = new ShaderExpr("vec2(0.0)", GlslType.VEC2);
        if (ctx.isPreview()) {
            ctx.output("vertexColor", white);
            ctx.output("uv1", zero2);
            ctx.output("uv2", zero2);
            ctx.output("uv3", zero2);
            return;
        }
        var compiler = PhotonShaderCompiler.current();
        if (compiler != null) {
            compiler.markMeshAttributesUsed();
        }
        ctx.output("vertexColor", ctx.varyingInput("photon_v_mesh_col", GlslType.VEC4,
                () -> new ShaderExpr("photon_mesh_color()", GlslType.VEC4), white));
        ctx.output("uv1", ctx.varyingInput("photon_v_mesh_uv1", GlslType.VEC2,
                () -> new ShaderExpr("photon_mesh_uv1()", GlslType.VEC2), zero2));
        ctx.output("uv2", ctx.varyingInput("photon_v_mesh_uv2", GlslType.VEC2,
                () -> new ShaderExpr("photon_mesh_uv2()", GlslType.VEC2), zero2));
        ctx.output("uv3", ctx.varyingInput("photon_v_mesh_uv3", GlslType.VEC2,
                () -> new ShaderExpr("photon_mesh_uv3()", GlslType.VEC2), zero2));
    }

    @Override
    protected String previewOutputPortId() {
        return "vertexColor";
    }
}
