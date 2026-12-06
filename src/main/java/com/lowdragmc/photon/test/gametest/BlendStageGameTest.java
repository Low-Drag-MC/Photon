package com.lowdragmc.photon.test.gametest;

import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.render.FXCompositeMode;
import com.lowdragmc.photon.client.render.PhotonStage;
import com.lowdragmc.photon.client.render.PremultipliedBlendPlan;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * Whether a late-composited renderer goes into the late layer is decided by its materials' blends as authored, and
 * the layer pass draws exactly those blends as their premultiplied form ({@code PassForm.LAYER}). For every preset:
 * the ones that read or replace the destination stay in place, and every one that defers keeps its colour factors in
 * the layer — the look is reproduced, only the coverage the composite reads changes.
 */
public final class BlendStageGameTest {

    private static final String LAYER_STAGE_BY_AUTHORED_BLEND = "fx_layer_stage_by_authored_blend";

    private BlendStageGameTest() {}

    public static void registerFunctions() {
        PhotonGameTests.registerFunction(LAYER_STAGE_BY_AUTHORED_BLEND, helper -> {
            for (var preset : BlendMode.Preset.values()) {
                // reading the destination or replacing it has no equivalent in a transparent layer
                var expected = preset == BlendMode.Preset.OPAQUE || preset == BlendMode.Preset.MULTIPLY
                        ? RendererSetting.Layer.Translucent.stage : PhotonStage.DEFERRED;
                var material = material(preset);
                var stage = late(material).effectiveStage();
                if (stage != expected) {
                    helper.fail(Component.literal("a late " + preset + " renderer goes to " + stage + ", not "
                            + expected));
                    return;
                }
                if (stage != PhotonStage.DEFERRED) continue;
                var key = material.pipelineKey(VertexFormat.Mode.QUADS);
                var layer = PremultipliedBlendPlan.premultiply(key.blend(), key.blendEquation());
                if (key.blend() == null || layer.function() == null
                        || layer.function().sourceColor() != key.blend().sourceColor()
                        || layer.function().destColor() != key.blend().destColor()
                        || layer.equation() != key.blendEquation()) {
                    helper.fail(Component.literal("a deferred " + preset + " renderer blends " + key.blend() + " / "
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

    private static RendererSetting.Runtime late(MaterialSetting material) {
        var emitter = new ParticleEmitter();
        var renderer = emitter.config.renderer;
        renderer.setLayer(RendererSetting.Layer.Translucent);
        renderer.setCompositeMode(FXCompositeMode.LATE);
        renderer.getMaterials().clear();
        renderer.getMaterials().add(material);
        return emitter.config.defaultRenderRuntime;
    }

    public static void register(RegisterGameTestsEvent event,
                                Holder<TestEnvironmentDefinition<?>> environment) {
        PhotonGameTests.registerFunctionTest(event, LAYER_STAGE_BY_AUTHORED_BLEND,
                PhotonGameTests.defaultTestData(environment));
    }
}
