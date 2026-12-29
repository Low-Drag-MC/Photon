package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.Per;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import java.util.List;
import java.util.function.IntFunction;

/**
 * Random numbers for a particle, a strip or whatever else has a number. With a {@code seed} they depend on nothing but
 * that and the number, so that several of these, even in different emitters, agree.
 */
@NodeAttribute(name = "vfx_random", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 8)
public class RandomNode extends VFXOperator {
    public static final String CHANGES = "changes";
    public static final String NEVER = "Never";
    public static final String EVERY_STEP = "Every Step";
    public static final String AT_A_RATE = "At a Rate";
    private static final String TYPE = "type";

    private GlslType type() {
        return AttributeOption.type(option(TYPE, String.class, "Float"));
    }

    private String per() {
        return option(Per.OPTION, String.class, Per.PARTICLE);
    }

    private String changes() {
        return option(CHANGES, String.class, NEVER);
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, TYPE, List.of("Float", "Vec2", "Vec3", "Vec4", "Int"));
        choice(context, Per.OPTION, List.of(Per.PARTICLE, Per.STRIP, Per.NUMBER));
        choice(context, CHANGES, List.of(NEVER, EVERY_STEP, AT_A_RATE));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        var port = AttributeOption.portType(type());
        context.addInputPort("min", port).withDefaultValue(AttributeOption.all(type(), 0f));
        context.addInputPort("max", port).withDefaultValue(AttributeOption.all(type(), 1f));
        if (per().equals(Per.NUMBER)) {
            context.addInputPort("number", TypeHandles.INT).withDefaultValue(0);
            context.addInputPort("seed", TypeHandles.INT).withDefaultValue(0);
        }
        if (changes().equals(AT_A_RATE)) number(context, "rate", 10f);
        context.addOutputPort("value", port);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var type = type();
        var by = new StringBuilder();
        var draw = draw(ctx, vfx);
        for (int i = 0; i < Math.max(1, type.components()); i++) {
            by.append(i == 0 ? "" : ", ").append(draw.apply(i));
        }
        var min = ctx.input("min");
        var max = ctx.input("max");
        ctx.output("value", new ShaderExpr(type == GlslType.INT
                ? "(" + min + " + int(floor(" + by + " * float(" + max + " - " + min + " + 1))))"
                : "mix(" + min + ", " + max + ", " + (type == GlslType.FLOAT ? by : type.glsl() + "(" + by + ")") + ")", type));
    }

    private IntFunction<String> draw(ShaderCompileContext ctx, VFXScope vfx) {
        boolean numbered = per().equals(Per.NUMBER);
        if (!numbered && changes().equals(NEVER)) return i -> vfx.random(i).code();
        if (per().equals(Per.PARTICLE) && changes().equals(EVERY_STEP)) return i -> vfx.randomEachStep(i).code();
        String key;
        if (numbered) {
            var seed = ctx.temp(GlslType.INT, ctx.input("seed").code());
            // nodes that agree on a seed must not tell each other apart, nor their emitters
            key = "int(pv_hash(uint(" + ctx.input("number") + ") ^ pv_hash(" + seed + " == 0 ? PV_SEED ^ " + vfx.salt(0) + " : uint(pv_systemSeed) + uint(" + seed + ") * 0x9E3779B9u)))";
        } else if (per().equals(Per.STRIP)) {
            key = "int(" + vfx.stripKey() + ")";
        } else if (vfx.stage() == VFXStage.SPAWN) {
            key = "int(pv_hash(PV_SEED))";
        } else {
            vfx.read(VFXAttributes.PARTICLE_ID);
            key = "int(pv_seed)";
        }
        var from = ctx.temp(GlslType.INT, key);
        var changed = changes().equals(NEVER) ? null : ctx.temp(GlslType.INT, changes().equals(EVERY_STEP)
                ? vfx.system(SystemValue.STEP_INDEX).code() : "int(pv_ticks(uint(" + from + "), " + ctx.input("rate") + "))");
        return i -> {
            var salt = numbered ? Integer.toUnsignedString((i + 1) * 0x9E3779B9) + "u" : vfx.salt(i);
            return "pv_randomOf(uint(" + from + "), " + (changed == null ? salt : "pv_hash(" + salt + " ^ uint(" + changed + "))") + ")";
        };
    }
}
