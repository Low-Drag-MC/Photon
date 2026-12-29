package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.List;

@NodeAttribute(name = "vfx_spawn", group = "vfx_context", graphTypes = VFXGraph.class, priority = 100)
public class SpawnContext extends VFXContext {
    /** For how long its modules bring particles, and how often that begins anew. */
    public static final String RUNS = "runs";
    public static final String ENDLESS = "Without End";
    public static final String ONCE = "Once";
    public static final String AGAIN = "Again and Again";
    public static final String SEVERAL = "Several Times";
    public static final String DURATION = "duration";
    public static final String LOOPS = "loops";
    public static final String DELAY_BEFORE = "delayBefore";
    public static final String DELAY_AFTER = "delayAfter";
    /** Whether an effect that is far away may have fewer of these particles. */
    public static final String THINS = "thins";

    public String runs() {
        return option(RUNS, String.class, ENDLESS);
    }

    public boolean thins() {
        return option(THINS, Boolean.class, true);
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choices.add(context, RUNS, List.of(ENDLESS, ONCE, AGAIN, SEVERAL));
        context.addOption(THINS, TypeHandles.BOOL).withDefaultValue(true).build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        flowOut(context);
        context.addInputPort(DELAY_BEFORE, TypeHandles.FLOAT).withDefaultValue(0f);
        var runs = runs();
        if (runs.equals(ENDLESS)) return;
        context.addInputPort(DURATION, TypeHandles.FLOAT).withDefaultValue(1f);
        if (runs.equals(ONCE)) return;
        context.addInputPort(DELAY_AFTER, TypeHandles.FLOAT).withDefaultValue(0f);
        if (runs.equals(SEVERAL)) context.addInputPort(LOOPS, TypeHandles.INT).withDefaultValue(3);
    }

    /** Below zero for what has no end. */
    public String duration(ShaderCompileContext ctx) {
        return runs().equals(ENDLESS) ? "-1.0" : "max(" + ctx.input(DURATION) + ", 0.0)";
    }

    public String delayAfter(ShaderCompileContext ctx) {
        return runs().equals(AGAIN) || runs().equals(SEVERAL) ? "max(" + ctx.input(DELAY_AFTER) + ", 0.0)" : "0.0";
    }

    /** Below zero for what has no end. */
    public String loops(ShaderCompileContext ctx) {
        return switch (runs()) {
            case ONCE -> "1";
            case SEVERAL -> "max(" + ctx.input(LOOPS) + ", 0)";
            default -> "-1";
        };
    }

    @Override
    public VFXStage stage() {
        return VFXStage.SPAWN;
    }

    @Override
    public boolean acceptsFlow(PortModel source) {
        return false;
    }
}
