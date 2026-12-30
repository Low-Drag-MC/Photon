package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.gui.ExpressionConfigurator;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode.ExpressionSpec;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode.PortSpec;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.Problem;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * GLSL of the user's own. Its outputs are attributes by name, which the code finds with the particle's value in them.
 * A name no built-in attribute has makes one of the graph's own.
 */
@UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
@NodeAttribute(name = "vfx_custom", group = "vfx_block", graphTypes = VFXGraph.class, priority = 1)
public class CustomBlock extends VFXBlock {
    public static final String SPEC = "spec";
    /** Where places, ways and turns are given to the code. */
    public static final String SIMULATED = "As Simulated";
    private static final ExpressionSpec INITIAL = new ExpressionSpec(List.of(new PortSpec("strength", "FLOAT")),
            List.of(new PortSpec("velocity", "VEC3")), "velocity += strength * sin(velocity.zxy);");

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(SPEC, TypeHandles.STRING).withDefaultValue(ExpressionNode.toJson(INITIAL))
                .withDisplayName(Component.empty())
                .withConfigurable((value, type) -> ExpressionConfigurator.build(value)).build();
        choice(context, SPACE, List.of(SIMULATED, VFXSpace.LOCAL.id(), VFXSpace.WORLD.id()));
    }

    private ExpressionSpec spec() {
        var saved = option(SPEC, String.class, "");
        return saved.isEmpty() ? INITIAL : ExpressionNode.fromJson(saved);
    }

    private static GlslType type(PortSpec port) {
        try {
            return GlslType.valueOf(port.type().trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return GlslType.FLOAT;
        }
    }

    private static boolean isName(String name) {
        return name.matches("[A-Za-z][A-Za-z0-9_]*");
    }

    /** Whether the code ends the braces and comments it begins, and none of those around it. */
    static boolean isClosed(String code) {
        code = code.replaceAll("(?s)/\\*.*?\\*/|//[^\n]*", " ");
        int depth = 0;
        for (int i = 0; i < code.length() && depth >= 0; i++) {
            depth += code.charAt(i) == '{' ? 1 : code.charAt(i) == '}' ? -1 : 0;
        }
        return depth == 0 && !code.contains("/*");
    }

    @Override
    public float extraHeight() {
        return listHeight(Math.max(spec().inputs().size(), spec().outputs().size()));
    }

    /** @param entries of the longer one of the two lists */
    public static float listHeight(int entries) {
        return 80 + 58 * entries;
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        var names = new LinkedHashSet<String>();
        for (var port : spec().inputs()) {
            var type = type(port);
            if (!isName(port.name()) || !names.add(port.name()) || type.components() == 0) continue;
            context.addInputPort(port.name(), portType(type)).withDefaultValue(AttributeOption.all(type, 0f));
        }
    }

    @Override
    public boolean mayEnd() {
        return true;
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var parameters = new ArrayList<String>();
        var arguments = new ArrayList<String>();
        var after = new ArrayList<String>();
        var names = new LinkedHashSet<String>();
        var given = option(SPACE, String.class, SIMULATED);
        var space = given.equals(SIMULATED) ? vfx.space() : VFXSpace.of(given);
        for (var port : spec().inputs()) {
            var type = type(port);
            if (!isName(port.name()) || !names.add(port.name()) || type.components() == 0) continue;
            parameters.add("in " + type.glsl() + " " + port.name());
            arguments.add(ctx.input(port.name()).code());
        }
        for (var port : spec().outputs()) {
            var known = VFXAttributes.byName(port.name());
            var type = known != null ? known.type() : type(port);
            if (!isName(port.name()) || !names.add(port.name()) || type.components() == 0) {
                ctx.error(Component.translatable("vfx.error.custom_name", port.name()));
                return;
            }
            var attribute = known != null ? known : VFXAttribute.custom(port.name(), type);
            parameters.add("inout " + type.glsl() + " " + port.name());
            // through a variable: part of a vector cannot be passed for changing
            boolean converted = !given.equals(SIMULATED) && attribute.meaning() != VFXAttribute.Meaning.PLAIN;
            var value = ctx.temp(type, (converted ? vfx.fromSimulation(vfx.read(attribute), attribute.meaning(), space) : vfx.read(attribute)).code());
            arguments.add(value.code());
            after.add(vfx.write(attribute) + " = " + (converted ? vfx.toSimulation(value, attribute.meaning(), space) : value) + ";");
        }
        if (!isClosed(spec().body()) || !isClosed(spec().functions())) {
            ctx.error(Component.translatable("vfx.error.braces"));
            return;
        }
        var function = Problem.CUSTOM_FUNCTION + ctx.node().getUid().toString().replace("-", "");
        spec().declareFunctions(ctx);
        ctx.function(function, "void " + function + "(" + String.join(", ", parameters) + ") {\n" + spec().body() + "\n}");
        ctx.line(function + "(" + String.join(", ", arguments) + ");");
        after.forEach(ctx::line);
    }
}
