package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.SystemValue;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.Per;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;

@NodeAttribute(name = "vfx_chance", group = "vfx_operator/vfx_particle", graphTypes = VFXGraph.class, priority = 5)
public class ChanceNode extends VFXOperator {
    public static final String HOW = "how";
    public static final String SOME = "Some of Them";
    public static final String PER_SECOND = "Per Second";
    public static final String EVERY_STEP = "Every Step";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, HOW, List.of(SOME, PER_SECOND, EVERY_STEP));
        perOption(context);
    }

    private String how() {
        return option(HOW, String.class, SOME);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        if (how().equals(PER_SECOND)) number(context, "rate", 1f);
        else number(context, "chance", 0.5f);
        context.addOutputPort("yes", TypeHandles.BOOL);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var chance = how().equals(PER_SECOND) ? "1.0 - exp(-max(" + ctx.input("rate") + ", 0.0) * " + vfx.deltaTime() + ")" : ctx.input("chance").code();
        var luck = how().equals(SOME) ? vfx.random(0).code() : !Per.STRIP.equals(option(Per.OPTION, String.class, Per.PARTICLE)) ? vfx.randomEachStep(0).code()
                : "pv_randomOf(" + vfx.stripKey() + ", pv_hash(" + vfx.salt(0) + " ^ uint(" + vfx.system(SystemValue.STEP_INDEX) + ")))";
        ctx.output("yes", new ShaderExpr("(" + luck + " < " + chance + ")", GlslType.BOOL));
    }
}
