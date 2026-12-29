package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BrokenModelSource;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;

/** A graph read from a file before anything else has to do with graphs: to be the first one its client runs. */
@LDLRegisterClient(name = "vfx_first_load", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxFirstLoadScenario implements UIScenario {
    private static final String MESH = """
            {data:{_additional:{source:{data:{modelLocation:"photon:vfx/lion"},type:"json_model"}},block:{Name:"minecraft:stone"},
            brightness:0.7f,focus:[0f,0f,0f],gathered:0f,inside:"Block",pieces:800,repeat:1f,seed:3,uneven:0.6f},type:"broken"}""";

    @Override
    public void define(ScenarioBuilder s) {
        s.step("load", ctx -> {
            var graph = new VFXGraph(false);
            graph.graphModel.deserializeNBT(Platform.getFrozenRegistry(), saved());
            var variables = graph.graphModel.getGraphVariableModels();
            equal(ctx, "variables", 2, variables.size());
            var mesh = variables.getFirst().getInitializationModel().getValue();
            ctx.check("the model it was saved with", mesh instanceof MeshValue value && value.source() instanceof BrokenModelSource, "a broken model", mesh);
            var again = graph.graphModel.serializeNBT(Platform.getFrozenRegistry()).getCompound("_additional").getList("variables", Tag.TAG_COMPOUND);
            equal(ctx, "saved again", value(saved(), 0), value(again.getCompound(0)));
            equal(ctx, "a value of somebody who is not there", value(saved(), 1), value(again.getCompound(1)));
        });
    }

    private static CompoundTag saved() {
        try {
            return TagParser.parseTag("{_additional:{variables:[" + variable("mesh", "PHOTON_MESH", MESH) + "," + variable("other", "SOMEBODY_ELSES", "{a:1}") + "]}}");
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String variable(String name, String type, String value) {
        return "{_additional:{dataTypeId:\"" + type + "\",initializationModel:{type:\"" + type + "\",value:" + value + "}},name:\"" + name + "\",scope:\"EXPOSED\"}";
    }

    private static Tag value(CompoundTag graph, int variable) {
        return value(graph.getCompound("_additional").getList("variables", Tag.TAG_COMPOUND).getCompound(variable));
    }

    private static Tag value(CompoundTag variable) {
        return variable.getCompound("_additional").getCompound("initializationModel").get("value");
    }

    private static void equal(TestContext ctx, String what, Object expected, Object actual) {
        ctx.check(what, expected.equals(actual), expected, actual);
    }
}
