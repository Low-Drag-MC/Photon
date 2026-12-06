package com.lowdragmc.photon.test.gametest;

import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.render.PremultipliedBlendPlan;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * Whether a late-composited renderer may go into the late layer is decided by its materials' blends as authored, and
 * the layer pass draws exactly those blends as their premultiplied form ({@code PassForm.LAYER}). For every preset:
 * the ones that read or replace the destination are not layer-safe, and every one that is keeps its colour factors in
 * the layer — the look is reproduced, only the coverage the composite reads changes. The stage a renderer then takes
 * needs its render types, which only a client builds: the {@code pass_forms} uitest checks it.
 */
public final class BlendStageGameTest {

    private static final String LAYER_STAGE_BY_AUTHORED_BLEND = "fx_layer_stage_by_authored_blend";

    private BlendStageGameTest() {}

    public static void registerFunctions() {
        PhotonGameTests.registerFunction(LAYER_STAGE_BY_AUTHORED_BLEND, helper -> {
            for (var preset : BlendMode.Preset.values()) {
                // reading the destination or replacing it has no equivalent in a transparent layer
                var expected = preset != BlendMode.Preset.OPAQUE && preset != BlendMode.Preset.MULTIPLY;
                var key = material(preset).pipelineKey(VertexFormat.Mode.QUADS);
                if (PremultipliedBlendPlan.isLayerSafe(key) != expected) {
                    helper.fail(Component.literal("a " + preset + " blend is " + (expected ? "not " : "")
                            + "layer-safe"));
                    return;
                }
                if (!expected) continue;
                var layer = PremultipliedBlendPlan.premultiply(key.blend(), key.blendEquation());
                if (key.blend() == null || layer.function() == null
                        || layer.function().sourceColor() != key.blend().sourceColor()
                        || layer.function().destColor() != key.blend().destColor()
                        || layer.equation() != key.blendEquation()) {
                    helper.fail(Component.literal("a layer-safe " + preset + " material blends " + key.blend() + " / "
                            + key.blendEquation() + " but draws " + layer + " in the layer"));
                    return;
                }
            }
            helper.succeed();
        });
    }

    private static MaterialSetting material(BlendMode.Preset preset) {
        var material = new MaterialSetting(new TextureMaterial());
        material.setBlend(preset.create());
        return material;
    }

    public static void register(RegisterGameTestsEvent event,
                                Holder<TestEnvironmentDefinition<?>> environment) {
        PhotonGameTests.registerFunctionTest(event, LAYER_STAGE_BY_AUTHORED_BLEND,
                PhotonGameTests.defaultTestData(environment));
    }
}
