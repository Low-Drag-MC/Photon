package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;

/** Which mesh is part of its look, like the material. */
@NodeAttribute(name = "vfx_output_mesh", group = "vfx_context", graphTypes = VFXGraph.class, priority = 69)
public class MeshOutputContext extends OutputContext {
    /** How particles choose among the meshes of a model that has several. */
    public static final String MESH_BY = "meshBy";
    public static final String WEIGHT = "Weight";
    public static final String SCREEN_SIZE = "Screen Size";
    /** One part of the mesh each: that with its mesh index or, when nothing sets that, any. It fills the particle's box. */
    public static final String PIECE = "Piece";
    /** Drawn instead of the model of its look. */
    public static final String MESH = "mesh";
    /** The share of the picture's height a particle takes up at least with the first mesh, the second.. */
    public static final String SIZES = "meshSizes";
    private static final Vector4f DEFAULT_SIZES = new Vector4f(0.1f, 0.03f, 0.01f, 0);

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        super.onDefineOptions(context);
        choices.add(context, MESH_BY, List.of(WEIGHT, SCREEN_SIZE, PIECE));
        if (goBySize()) context.addOption(SIZES, RenderTypeGraphTypes.VEC4).withDefaultValue(new Vector4f(DEFAULT_SIZES)).build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        super.onDefinePorts(context);
        context.addInputPort(MESH, VFXTypes.MESH).withoutConfigurator();
    }

    @Override
    protected OutputLook firstLook() {
        return OutputLook.defaultValue().with(MaterialLibrary.get("surface:own"), BlendMode.Preset.OPAQUE);
    }

    @Override
    protected boolean isGivenMesh() {
        var port = getNodeModel() instanceof NodeModel model ? model.getInputsById().get(MESH) : null;
        return port != null && (port.isConnected() || showsPieces() && port.getNodeModel() instanceof ContextNodeModel output && VFXOutline.placesPieces(output));
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        if (ctx.isConnected(MESH)) vfx.draws(vfx.object(MESH));
        else if (showsPieces() && vfx.pieces() != null) vfx.draws(vfx.pieces());
    }

    private boolean goBySize() {
        return option(MESH_BY, String.class, WEIGHT).equals(SCREEN_SIZE);
    }

    public boolean showsPieces() {
        return option(MESH_BY, String.class, WEIGHT).equals(PIECE);
    }

    @Nullable
    public Vector4f sizes() {
        return goBySize() ? new Vector4f(option(SIZES, Vector4f.class, DEFAULT_SIZES)) : null;
    }

    @Override
    public CompiledVFX.Shape shape() {
        return CompiledVFX.Shape.MESH;
    }
}
