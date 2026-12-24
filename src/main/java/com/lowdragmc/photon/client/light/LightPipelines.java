package com.lowdragmc.photon.client.light;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.render.PhotonFullscreenPass;
import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendEquation;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendOp;
import com.mojang.renderpearl.api.pipeline.CompareOp;

import java.util.Optional;
import java.util.function.Function;

/**
 * The dynamic-light passes, each declaring exactly what its shader declares: Vulkan keeps a declaration the program
 * never reads, so a pass importing {@code photon:dynamic_light.glsl} declares — and binds — the whole light list even
 * where it only reads the block.
 */
final class LightPipelines {
    static final String VIEW_BLOCK = "PhotonLightView";
    static final String STEP_BLOCK = "PhotonLightStep";
    static final String SCENE_DEPTH = "SceneDepthSampler";
    static final String SCENE_COLOR = "SceneColorSampler";
    static final String LIGHTMAP = "LightmapSampler";
    static final String IRRADIANCE = "IrradianceSampler";
    static final String VOLUME = "VolumeSampler";
    static final String VOXEL_PAGES = "VoxelPages";
    static final String VOXEL_BRICKS = "VoxelBricks";
    static final String VISIBILITY_LIGHTS = "VisibilityLights";
    static final String VOLUME_LIGHT_DATA = "VolumeLightData";
    static final String VOLUME_TILE_GRID = "VolumeTileGrid";
    static final String VOLUME_TILE_INDICES = "VolumeTileIndices";
    static final String FOG_DATA = "FogData";
    static final String DEPTH = "DepthSampler";

    /** Light, blur and volume buffers. */
    static final GpuFormat BUFFER_FORMAT = PhotonPipelines.HDR_FORMAT;
    /** A visibility map texel is how far the light gets, in blocks. */
    static final GpuFormat VISIBILITY_FORMAT = GpuFormat.R16_FLOAT;

    static final RenderPipeline VISIBILITY = build("visibility", ColorTargetState.DEFAULT, layout -> layout
            .texel(VOXEL_PAGES).sampler(VOXEL_BRICKS).texel(VISIBILITY_LIGHTS));

    static final RenderPipeline PASS = build("pass", ColorTargetState.DEFAULT, layout -> lights(layout)
            .sampler(SCENE_DEPTH).sampler(LIGHTMAP).texel(VOXEL_PAGES).sampler(VOXEL_BRICKS));

    static final RenderPipeline BLUR = build("blur", ColorTargetState.DEFAULT, layout -> layout
            .sampler(IRRADIANCE).sampler(SCENE_DEPTH));

    static final RenderPipeline VOLUME_PASS = build("volume", ColorTargetState.DEFAULT, layout -> lights(layout)
            .sampler(SCENE_DEPTH).texel(VOLUME_LIGHT_DATA).texel(VOLUME_TILE_GRID).texel(VOLUME_TILE_INDICES));

    /** rgb adds to the haze, alpha multiplies into the transmittance. */
    static final RenderPipeline FOG = build("fog", new ColorTargetState(Optional.of(new BlendFunction(
                    new BlendEquation(BlendFactor.ONE, BlendFactor.ONE, BlendOp.ADD),
                    new BlendEquation(BlendFactor.ZERO, BlendFactor.SRC_ALPHA, BlendOp.ADD))),
                    ColorTargetState.WRITE_ALL),
            layout -> lights(layout).sampler(SCENE_DEPTH).texel(FOG_DATA));

    /** Over the frame's own colour, which keeps its alpha. */
    static final RenderPipeline COMPOSITE = build("composite",
            new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_COLOR), layout -> layout
                    .uniform("Fog").sampler(SCENE_COLOR).sampler(SCENE_DEPTH).sampler(IRRADIANCE).sampler(LIGHTMAP));

    /** The soft add {@code 1 - (1 - frame) * exp(-haze)}, without reading the frame back. */
    static final RenderPipeline HAZE_ADD = haze("add", new BlendEquation(BlendFactor.ONE,
            BlendFactor.ONE_MINUS_SRC_COLOR, BlendOp.ADD));

    /** The frame times the fog's transmittance. */
    static final RenderPipeline HAZE_ABSORB = haze("absorb", new BlendEquation(BlendFactor.ZERO,
            BlendFactor.SRC_COLOR, BlendOp.ADD));

    /** Writes depth only, everywhere: its pass has no colour attachment. */
    static final RenderPipeline DEPTH_SCALE = depthScale();

    private LightPipelines() {
    }

    private static RenderPipeline haze(String name, BlendEquation color) {
        return build("haze_" + name, new ColorTargetState(Optional.of(new BlendFunction(color,
                        new BlendEquation(BlendFactor.ZERO, BlendFactor.ONE, BlendOp.ADD))), ColorTargetState.WRITE_COLOR),
                "dynamic_light_haze", layout -> layout.sampler(SCENE_DEPTH).sampler(VOLUME));
    }

    private static RenderPipeline depthScale() {
        var builder = base("depth_scale", "dynamic_light_depth_scale")
                .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true));
        viewLayout().sampler(DEPTH).applyTo(builder);
        return builder.build();
    }

    private static RenderPipeline build(String name, ColorTargetState color,
                                        Function<PhotonPipelines.LayoutBuilder, PhotonPipelines.LayoutBuilder> resources) {
        return build(name, color, "dynamic_light_" + name, resources);
    }

    private static RenderPipeline build(String name, ColorTargetState color, String shader,
                                        Function<PhotonPipelines.LayoutBuilder, PhotonPipelines.LayoutBuilder> resources) {
        var builder = base(name, shader).withColorTargetState(color);
        resources.apply(viewLayout()).applyTo(builder);
        return builder.build();
    }

    private static RenderPipeline.Builder base(String name, String shader) {
        return PhotonFullscreenPass.builder(Photon.id("core/" + shader))
                .withLocation(Photon.id("pipeline/dynamic_light_" + name));
    }

    /** The two blocks of {@code photon:dynamic_light_frame.glsl}, which every pass imports. */
    private static PhotonPipelines.LayoutBuilder viewLayout() {
        return PhotonPipelines.LayoutBuilder.standalone().uniform(VIEW_BLOCK).uniform(STEP_BLOCK);
    }

    /** What {@code photon:dynamic_light.glsl} declares; see {@code DynamicLightRenderer.bindLightList}. */
    private static PhotonPipelines.LayoutBuilder lights(PhotonPipelines.LayoutBuilder layout) {
        return layout.texel(PhotonPipelines.LIGHT_DATA).texel(PhotonPipelines.CLUSTER_GRID)
                .texel(PhotonPipelines.CLUSTER_INDICES).sampler(PhotonPipelines.VISIBILITY_ATLAS)
                .uniform(PhotonPipelines.LIGHTS_BLOCK);
    }
}
