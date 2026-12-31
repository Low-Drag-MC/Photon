package com.lowdragmc.photon.client.vfx.graph.operator;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.sound.SoundData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.sounds.SoundSource;

/** For what moves with the music, or with whatever else there is to hear. */
@NodeAttribute(name = "vfx_sound", group = "vfx_operator/vfx_world", graphTypes = VFXGraph.class, priority = 3)
public class SoundNode extends VFXOperator {
    public static final String KIND = "kind";
    public static final String ALL = "All Sounds";
    private static final Map<String, SoundSource> KINDS = new LinkedHashMap<>();

    static {
        KINDS.put("Music", SoundSource.MUSIC);
        KINDS.put("Jukebox and Note Blocks", SoundSource.RECORDS);
        KINDS.put("Weather", SoundSource.WEATHER);
        KINDS.put("Blocks", SoundSource.BLOCKS);
        KINDS.put("Hostile Creatures", SoundSource.HOSTILE);
        KINDS.put("Friendly Creatures", SoundSource.NEUTRAL);
        KINDS.put("Players", SoundSource.PLAYERS);
        KINDS.put("Ambient", SoundSource.AMBIENT);
        KINDS.put("Voice", SoundSource.VOICE);
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        var kinds = new ArrayList<>(List.of(ALL));
        kinds.addAll(KINDS.keySet());
        choice(context, KIND, kinds);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort("pitch", TypeHandles.FLOAT);
        context.addInputPort("moment", TypeHandles.FLOAT).withDefaultValue(1f).build();
        context.addOutputPort("pitchLevel", TypeHandles.FLOAT);
        context.addOutputPort("loudness", TypeHandles.FLOAT);
        context.addOutputPort("wave", TypeHandles.FLOAT);
    }

    @Override
    protected void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var sound = new SoundData(KINDS.get(option(KIND, String.class, ALL)));
        ctx.output("pitchLevel", sound.level(vfx, ctx.input("pitch")));
        ctx.output("loudness", sound.loudness(vfx));
        ctx.output("wave", sound.wave(vfx, ctx.input("moment")));
    }
}
