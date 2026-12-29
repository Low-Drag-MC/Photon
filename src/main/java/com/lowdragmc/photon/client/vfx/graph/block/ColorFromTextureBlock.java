package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes.Sampler2DValue;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.joml.Vector2f;

/** Gives each particle the colour a picture has where it is. */
@UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
@NodeAttribute(name = "vfx_color_from_texture", group = "vfx_block/vfx_attribute", graphTypes = VFXGraph.class, priority = 4)
public class ColorFromTextureBlock extends VFXBlock {
    public static final String TEXTURE = "texture";
    public static final String WHERE = "where";
    /** Laid out over a rectangle in space. */
    public static final String PLACE = "Place";
    public static final String CELL = "Grid Cell";
    public static final String UV = "UV";
    public static final String PLANE = "plane";
    public static final String UPRIGHT = "Upright";
    public static final String FLAT = "Flat";

    private String where() {
        return option(WHERE, String.class, PLACE);
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(TEXTURE, RenderTypeGraphTypes.SAMPLER2D).withDefaultValue(Sampler2DValue.defaultValue()).build();
        choice(context, Composition.OPTION, Composition.ALL);
        choice(context, WHERE, List.of(PLACE, CELL, UV));
        if (where().equals(PLACE)) {
            choice(context, PLANE, List.of(UPRIGHT, FLAT));
            spaceOption(context);
        }
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("sampler", RenderTypeGraphTypes.SAMPLER2D).withoutConfigurator();
        switch (where()) {
            case PLACE -> {
                vector(context, "center", 0, 0, 0);
                context.addInputPort("extent", RenderTypeGraphTypes.VEC2).withDefaultValue(new Vector2f(2));
            }
            case UV -> context.addInputPort("uv", RenderTypeGraphTypes.VEC2).withDefaultValue(new Vector2f(0.5f));
            default -> {
            }
        }
        Composition.ports(context, option(Composition.OPTION, String.class, Composition.OVERWRITE));
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var texture = ctx.isConnected("sampler") ? ctx.input("sampler")
                : ctx.textureSampler(option(TEXTURE, Sampler2DValue.class, Sampler2DValue.defaultValue()));
        var color = ctx.temp(GlslType.VEC4, "texture(" + texture + ", " + place(ctx, vfx) + ")");
        Composition.write(ctx, vfx, VFXAttributes.COLOR, option(Composition.OPTION, String.class, Composition.OVERWRITE), color.code());
    }

    private String place(ShaderCompileContext ctx, VFXScope vfx) {
        switch (where()) {
            case UV -> {
                return ctx.input("uv").code();
            }
            case CELL -> {
                var grid = vfx.grid();
                if (grid == null) {
                    ctx.error(Component.translatable("vfx.error.no_grid"));
                    return ctx.unavailable(GlslType.VEC2).code();
                }
                var share = ctx.temp(GlslType.VEC3, "(vec3(" + vfx.cell() + ") + 0.5) / vec3(PV_CELLS)");
                return grid.y() == 1 && grid.z() > 1 ? share + ".xz" : "vec2(" + share + ".x, 1.0 - " + share + ".y)";
            }
            default -> {
                var at = vfx.fromSimulation(vfx.read(VFXAttributes.POSITION), Meaning.POSITION, space());
                var from = ctx.temp(GlslType.VEC3, at + " - " + ctx.input("center"));
                var plane = FLAT.equals(option(PLANE, String.class, UPRIGHT)) ? from + ".xz" : "vec2(" + from + ".x, -" + from + ".y)";
                return "(" + plane + " / max(" + ctx.input("extent") + ", 1e-6) + 0.5)";
            }
        }
    }
}
