package com.lowdragmc.photon.client.shadergraph.nodes;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderNode;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.shadergraph.PhotonShaderCompiler;
import com.lowdragmc.photon.client.shadergraph.PhotonShaderFunctionGraph;
import com.lowdragmc.photon.client.shadergraph.ShaderGraph;

/**
 * Exposes UV sheet frame-blending inputs for smooth flipbook transitions:
 * current frame {@code uv}, next frame {@code nextUv}, and fractional {@code blend} in {@code [0, 1)}.
 */
@NodeAttribute(name = "photon_uv_animation", group = "photon_input",
        graphTypes = {ShaderGraph.class, PhotonShaderFunctionGraph.class})
public class UVAnimationNode extends ShaderNode {

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addOutputPort("uv", RenderTypeGraphTypes.VEC2);
        context.addOutputPort("nextUv", RenderTypeGraphTypes.VEC2);
        context.addOutputPort("blend", TypeHandles.FLOAT);
    }

    @Override
    public void compile(ShaderCompileContext ctx) {
        var meshUv = ctx.meshUv();
        ctx.output("uv", meshUv);
        if (ctx.isPreview()) {
            ctx.output("nextUv", meshUv);
            ctx.output("blend", new ShaderExpr("0.0", GlslType.FLOAT));
            return;
        }
        var compiler = PhotonShaderCompiler.current();
        if (compiler != null) {
            mark(compiler, "addition_gpu_data.uv_frame");
            mark(compiler, "addition_gpu_data.uv_frame_next");
            mark(compiler, "addition_gpu_data.uv_blend");
        }
        ctx.output("nextUv", ctx.varyingInput("photon_v_next_uv", GlslType.VEC2,
                () -> new ShaderExpr("photon_next_uv()", GlslType.VEC2), meshUv));
        ctx.output("blend", ctx.varyingInput("photon_v_uv_blend", GlslType.FLOAT,
                () -> new ShaderExpr("photon_data_uv_blend()", GlslType.FLOAT),
                new ShaderExpr("0.0", GlslType.FLOAT)));
    }

    private static void mark(PhotonShaderCompiler compiler, String id) {
        var channel = PhotonGpuChannels.byId(id);
        if (channel != null) {
            compiler.markChannelUsed(channel);
        }
    }

    @Override
    protected String previewOutputPortId() {
        return "uv";
    }
}
