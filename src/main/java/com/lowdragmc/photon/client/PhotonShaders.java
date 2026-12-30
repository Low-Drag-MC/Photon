package com.lowdragmc.photon.client;

import com.lowdragmc.lowdraglib2.client.shader.LDLibShaders;
import com.lowdragmc.lowdraglib2.client.shader.management.Shader;
import com.lowdragmc.lowdraglib2.client.shader.management.ShaderProgram;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShaders;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import lombok.Getter;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

import java.io.IOException;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Stream;

@OnlyIn(Dist.CLIENT)
public class PhotonShaders {
    private static int shaderInstancesCreated;
    private static Shader CATMULL_ROM;
    private static ShaderProgram CATMULL_ROM_PROGRAM;
    @Getter
    private static ShaderInstance HDRParticleShader;
    @Getter
    private static ShaderInstance spriteHDRParticleShader;
    @Getter
    private static ShaderInstance pixelHDRParticleShader;
    @Getter
    private static ShaderInstance brightPassShader;
    @Getter
    private static ShaderInstance downSamplingShader;
    @Getter
    private static ShaderInstance upSamplingShader;
//    @Getter
//    private static ShaderInstance separableBlurShader;
//    @Getter
//    private static ShaderInstance bloomAddPassShader;
//    @Getter
//    private static ShaderInstance bloomScatterPassShader;
    @Getter
    private static ShaderInstance bloomFinalScatterPassShader;
    @Getter
    private static ShaderInstance weightMixShader;
    @Getter
    private static ShaderInstance weightMaskMixShader;
    @Getter
    private static ShaderInstance entityMaskShader;
    @Getter
    private static ShaderInstance maskUnionShader;
    @Getter
    private static ShaderInstance irisCompositeShader;
    @Getter
    private static ShaderInstance dynamicLightPassShader;
    @Getter
    private static ShaderInstance dynamicLightBlurShader;
    @Getter
    private static ShaderInstance dynamicLightCompositeShader;
    @Getter
    private static ShaderInstance dynamicLightVolumeShader;
    @Getter
    private static ShaderInstance dynamicLightVisibilityShader;
    @Getter
    private static ShaderInstance dynamicLightHazeShader;
    @Getter
    private static ShaderInstance dynamicLightFogShader;
    @Getter
    private static ShaderInstance scaledDepthShader;
    @Getter
    private static ShaderInstance modelLayerShader;
    @Getter
    private static ShaderInstance kilaPreviewShader;
    @Getter
    private static ShaderInstance kilaStackShader;
    @Getter
    private static ShaderInstance portalShader;
    @Getter
    private static ShaderInstance smokeShader;
    @Getter
    private static ShaderInstance liquidFrontShader, liquidSumShader, liquidSmoothShader, liquidShader;
    @Getter
    private static ShaderInstance tonePatchesShader;
    @Getter
    private static ShaderInstance toneGatherShader;
    @Getter
    private static ShaderInstance toneDenoiseShader;
    @Getter
    private static ShaderInstance toneSmoothShader;
    @Getter
    private static ShaderInstance toneInvertShader;
    @Getter
    private static ShaderInstance toneOverviewShader;
    @Getter
    private static ShaderInstance toneOutcomeShader;
    @Getter
    private static ShaderInstance toneDistancesShader;
    @Getter
    private static ShaderInstance cutNearShader;
    @Getter
    private static ShaderInstance cutLayerShader;
    @Getter
    private static ShaderInstance cutBendShader;
    @Getter
    private static ShaderInstance cutShownShader;

    /** How many {@link ShaderInstance}s were created this session; a draw that raises it compiled on the spot. */
    public static int shaderInstancesCreated() {
        return shaderInstancesCreated;
    }

    /** Called by {@code ShaderInstanceMixin} for every created {@link ShaderInstance}. */
    public static void onShaderInstanceCreated() {
        shaderInstancesCreated++;
    }

    public static void init() {
        if (LDLibShaders.supportComputeShader()) {
            CATMULL_ROM = LDLibShaders.load(Shader.ShaderType.COMPUTE, Photon.id("catmull_rom"));
        }
    }

    public static ShaderProgram getCatmullRomProgram() {
        if (CATMULL_ROM_PROGRAM == null) {
            CATMULL_ROM_PROGRAM = new ShaderProgram();
            CATMULL_ROM_PROGRAM.attach(CATMULL_ROM);
        }
        return CATMULL_ROM_PROGRAM;
    }

    public static void registerShaders(RegisterShadersEvent registerShadersEvent) {
        // fires on every resource reload — drop lazily-loaded custom pass shaders so they re-resolve,
        // and compact the mask-group id table (ids are per-frame-resolved, safe to reassign)
        com.lowdragmc.photon.client.postfx.runtime.CustomShaderPass.clearAll();
        ShaderBuild.clear();
        KilaShaders.clearAll();
        com.lowdragmc.photon.client.postfx.runtime.MaskGroups.clearAll();
        // compiled effects embed custom-shader port bindings — recompile against the fresh files
        com.lowdragmc.photon.client.postfx.runtime.RenderGraphRuntime.invalidateAll();
        // a resource reload can follow a shader-pack reload, which recreates every Iris render
        // target — drop the resolved layout and the composite framebuffer with it
        IrisCompat.invalidate();
        var resourceProvider = registerShadersEvent.getResourceProvider();
        try {
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("hdr_particle"), DefaultVertexFormat.BLOCK),
                    shaderInstance -> HDRParticleShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("sprite_hdr_particle"), DefaultVertexFormat.BLOCK),
                    shaderInstance -> spriteHDRParticleShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("pixel_hdr_particle"), DefaultVertexFormat.BLOCK),
                    shaderInstance -> pixelHDRParticleShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("bright_pass"), DefaultVertexFormat.POSITION),
                    shaderInstance -> brightPassShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("down_sampling"), DefaultVertexFormat.POSITION),
                    shaderInstance -> downSamplingShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("up_sampling"), DefaultVertexFormat.POSITION),
                    shaderInstance -> upSamplingShader = shaderInstance);
//            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
//                            Photon.id("separable_blur"), DefaultVertexFormat.POSITION),
//                    shaderInstance -> separableBlurShader = shaderInstance);
//            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
//                            Photon.id("bloom_add_pass"), DefaultVertexFormat.POSITION),
//                    shaderInstance -> bloomAddPassShader = shaderInstance);
//            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
//                            Photon.id("bloom_scatter_pass"), DefaultVertexFormat.POSITION),
//                    shaderInstance -> bloomScatterPassShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("bloom_final_scatter_pass"), DefaultVertexFormat.POSITION),
                    shaderInstance -> bloomFinalScatterPassShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("weight_mix"), DefaultVertexFormat.POSITION),
                    shaderInstance -> weightMixShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("weight_mask_mix"), DefaultVertexFormat.POSITION),
                    shaderInstance -> weightMaskMixShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("entity_mask"), DefaultVertexFormat.POSITION_TEX),
                    shaderInstance -> entityMaskShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("mask_union"), DefaultVertexFormat.POSITION),
                    shaderInstance -> maskUnionShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("iris_composite"), DefaultVertexFormat.POSITION),
                    shaderInstance -> irisCompositeShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("dynamic_light_pass"), DefaultVertexFormat.POSITION),
                    shaderInstance -> dynamicLightPassShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("dynamic_light_blur"), DefaultVertexFormat.POSITION),
                    shaderInstance -> dynamicLightBlurShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("dynamic_light_composite"), DefaultVertexFormat.POSITION),
                    shaderInstance -> dynamicLightCompositeShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("dynamic_light_volume"), DefaultVertexFormat.POSITION),
                    shaderInstance -> dynamicLightVolumeShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("dynamic_light_visibility"), DefaultVertexFormat.POSITION),
                    shaderInstance -> dynamicLightVisibilityShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("dynamic_light_haze"), DefaultVertexFormat.POSITION),
                    shaderInstance -> dynamicLightHazeShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("dynamic_light_fog"), DefaultVertexFormat.POSITION),
                    shaderInstance -> dynamicLightFogShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("scaled_depth"), DefaultVertexFormat.POSITION),
                    shaderInstance -> scaledDepthShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("model_layer"), DefaultVertexFormat.POSITION),
                    shaderInstance -> modelLayerShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("kila_preview"), DefaultVertexFormat.POSITION_TEX),
                    shaderInstance -> kilaPreviewShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("kila_stack"), DefaultVertexFormat.POSITION),
                    shaderInstance -> kilaStackShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("portal"), DefaultVertexFormat.POSITION),
                    shaderInstance -> portalShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("smoke"), DefaultVertexFormat.POSITION),
                    shaderInstance -> smokeShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("liquid_front"), DefaultVertexFormat.POSITION),
                    shaderInstance -> liquidFrontShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("liquid_sum"), DefaultVertexFormat.POSITION),
                    shaderInstance -> liquidSumShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("liquid_smooth"), DefaultVertexFormat.POSITION),
                    shaderInstance -> liquidSmoothShader = shaderInstance);
            registerShadersEvent.registerShader(new ShaderInstance(resourceProvider,
                            Photon.id("liquid"), DefaultVertexFormat.POSITION),
                    shaderInstance -> liquidShader = shaderInstance);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        registerForPacks(registerShadersEvent);
    }

    /** The game goes on without these: one that does not compile only takes {@link #canDrawIntoPacks()} away. */
    private static void registerForPacks(RegisterShadersEvent event) {
        tonePatchesShader = toneGatherShader = toneDenoiseShader = toneSmoothShader = toneInvertShader = toneOverviewShader = null;
        toneOutcomeShader = toneDistancesShader = cutNearShader = cutLayerShader = cutBendShader = cutShownShader = null;
        if (!IrisCompat.isModInstalled()) return;
        try {
            registerForPacks(event, "tone_patches", shader -> tonePatchesShader = shader);
            registerForPacks(event, "tone_gather", shader -> toneGatherShader = shader);
            registerForPacks(event, "tone_denoise", shader -> toneDenoiseShader = shader);
            registerForPacks(event, "tone_smooth", shader -> toneSmoothShader = shader);
            registerForPacks(event, "tone_invert", shader -> toneInvertShader = shader);
            registerForPacks(event, "tone_overview", shader -> toneOverviewShader = shader);
            registerForPacks(event, "tone_outcome", shader -> toneOutcomeShader = shader);
            registerForPacks(event, "tone_distances", shader -> toneDistancesShader = shader);
            registerForPacks(event, "cut_near", shader -> cutNearShader = shader);
            registerForPacks(event, "cut_layer", shader -> cutLayerShader = shader);
            registerForPacks(event, "cut_bend", shader -> cutBendShader = shader);
            registerForPacks(event, "cut_shown", shader -> cutShownShader = shader);
        } catch (IOException | RuntimeException e) {
            Photon.LOGGER.error("Nothing can be drawn into shader packs", e);
        }
    }

    private static void registerForPacks(RegisterShadersEvent event, String name, Consumer<ShaderInstance> loaded) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), Photon.id(name), DefaultVertexFormat.POSITION), loaded);
    }

    /** Whether everything it takes to draw into a shader pack's own picture is there. */
    public static boolean canDrawIntoPacks() {
        return Stream.of(tonePatchesShader, toneGatherShader, toneDenoiseShader, toneSmoothShader, toneInvertShader,
                toneOverviewShader, toneOutcomeShader, toneDistancesShader, cutNearShader, cutLayerShader, cutBendShader,
                cutShownShader).allMatch(Objects::nonNull);
    }
}
