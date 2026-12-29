package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.OtherParticles;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.SystemReference;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.joml.Vector3f;

@NodeAttribute(name = "vfx_other_particle", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 1)
public class OtherParticleNode extends VFXOperator implements SystemReference {
    public static final String BY = "by";
    public static final String INDEX = "Index";
    public static final String HANDLE = "Handle";
    /** To a place, of those that come first. */
    public static final String NEAREST = "Nearest";
    /** The one that set this one off. */
    public static final String SOURCE = "Source";
    private static final int MOST = 64;

    private VFXAttribute attribute() {
        return AttributeOption.of(getNodeModel());
    }

    private boolean by(String way) {
        return way.equals(option(BY, String.class, INDEX));
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(SYSTEM, TypeHandles.STRING).withDefaultValue("").build();
        choice(context, BY, List.of(INDEX, HANDLE, NEAREST, SOURCE));
        AttributeOption.define(context);
        if (attribute().meaning() != Meaning.PLAIN || by(NEAREST)) spaceOption(context, SPACE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (by(HANDLE)) {
            context.addInputPort("handle", RenderTypeGraphTypes.VEC2).withoutConfigurator();
        } else if (by(NEAREST)) {
            context.addInputPort("position", RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f());
        } else if (by(INDEX)) {
            context.addInputPort("index", TypeHandles.INT).withDefaultValue(0);
        }
        context.addOutputPort("value", AttributeOption.portType(attribute().type()));
        context.addOutputPort("exists", TypeHandles.BOOL);
        context.addOutputPort("handle", RenderTypeGraphTypes.VEC2);
        context.addOutputPort("count", TypeHandles.INT);
        if (by(NEAREST)) context.addOutputPort("distance", TypeHandles.FLOAT);
    }

    @Override
    public String system() {
        return option(SYSTEM, String.class, "").strip();
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var other = by(SOURCE) ? vfx.source(system()) : vfx.other(system());
        if (other == null) {
            ctx.error(Component.translatable(by(SOURCE) ? "vfx.error.no_source_system" : "vfx.error.no_system"));
            ctx.output("value", ctx.unavailable(attribute().type()));
            ctx.output("exists", ctx.unavailable(GlslType.BOOL));
            ctx.output("handle", ctx.unavailable(GlslType.VEC2));
            ctx.output("count", ctx.unavailable(GlslType.INT));
            if (by(NEAREST)) ctx.output("distance", ctx.unavailable(GlslType.FLOAT));
            return;
        }
        var slot = by(NEAREST) ? nearest(ctx, vfx, other)
                : ctx.temp(GlslType.INT, (by(SOURCE) ? other.source() : by(HANDLE) ? other.find(ctx.input("handle")) : other.at(ctx.input("index"))).code());
        ctx.output("value", vfx.fromSimulation(other.read(attribute(), slot), attribute().meaning(), space(SPACE)));
        ctx.output("exists", new ShaderExpr("(" + slot + " >= 0)", GlslType.BOOL));
        ctx.output("handle", other.handle(slot));
        ctx.output("count", other.count());
    }

    private ShaderExpr nearest(ShaderCompileContext ctx, VFXScope vfx, OtherParticles other) {
        var target = ctx.temp(GlslType.VEC3, vfx.toSimulation(ctx.input("position"), Meaning.POSITION, space(SPACE)).code());
        var slot = ctx.temp(GlslType.INT, "-1");
        var least = ctx.temp(GlslType.FLOAT, "1e9");
        ctx.line("for (int other = 0; other < min(" + other.count() + ", " + MOST + "); other++) {");
        ctx.line("int candidate = " + other.at(new ShaderExpr("other", GlslType.INT)) + ";");
        ctx.line("float away = distance(" + other.read(VFXAttributes.POSITION, new ShaderExpr("candidate", GlslType.INT)) + ", " + target + ");");
        ctx.line("if (candidate >= 0 && away < " + least + ") {");
        ctx.line(slot + " = candidate;");
        ctx.line(least + " = away;");
        ctx.line("}");
        ctx.line("}");
        ctx.output("distance", new ShaderExpr("(" + least + " * " + vfx.worldLength() + ")", GlslType.FLOAT));
        return slot;
    }
}
