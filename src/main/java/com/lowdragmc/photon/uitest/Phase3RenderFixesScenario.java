package com.lowdragmc.photon.uitest;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.SelectorConfigurator;
import com.lowdragmc.lowdraglib2.editor.resource.FilePath;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Selector;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.instance.InstanceRecord;
import com.lowdragmc.photon.client.fx.instance.NbtPatch;
import com.lowdragmc.photon.client.gameobject.CameraAnchorObject;
import com.lowdragmc.photon.client.gameobject.FXInstanceObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.SortingGroupObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.UVAnimationSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.ShaderGraphMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaPresets;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ResourceMeshSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Box;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Dot;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.particle.FacingMode;
import com.lowdragmc.photon.client.gameobject.emitter.particle.FacingOrientationHelper;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.render.PhotonDrawOrder;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.CameraMotion;
import com.lowdragmc.photon.client.gameobject.particle.renderer.ParticleSorter;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TileParticleRenderer;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.resource.MeshResource;
import com.lowdragmc.photon.gui.editor.resource.ShaderGraphResource;
import com.lowdragmc.photon.utils.ValueIONbt;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2i;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.render.PhotonInstanceUniforms;
import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.lowdragmc.photon.client.render.PhotonRenderTypes;
import com.lowdragmc.photon.client.render.PhotonVatUniforms;
import com.lowdragmc.photon.client.render.PhotonViewSettings;
import com.lowdragmc.photon.client.render.PhotonWorldRenderState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.lowdragmc.photon.client.gameobject.particle.renderer.CpuParticleRecords;
import com.lowdragmc.photon.client.render.PhotonCameraUtils;
import org.lwjgl.opengl.GL11;

import java.nio.ByteBuffer;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import static com.lowdragmc.photon.uitest.Phase3RenderPipelineScenario.*;

/**
 * The Phase 3 review fixes, each against the behaviour it restores: pre-V9 saves (and instance overrides,
 * and a sheet a timeline switches on) drawing as they did, the shader link matrix, GL errors after model /
 * VAT / multi-mesh draws, the bucket and particle order, billboard pivot / Max Particle Size / Unity
 * stretching measured on the vertices the CPU path writes, CPU-vs-GPU parity of the same frozen frame, and
 * the camera anchor syncing once a frame.
 */
@LDLRegisterClient(name = "phase3_render_fixes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class Phase3RenderFixesScenario implements UIScenario {
    private static final float EPS = 2e-3f;
    private static final UUID SRC_EMIT = UUID.nameUUIDFromBytes("phase3_render_fixes/src_emit".getBytes());

    private final List<BlockEffectExecutor> executors = new ArrayList<>();
    private final List<File> tempFiles = new ArrayList<>();
    private String fxDir = "uitest_p3fix";
    @Nullable
    private File uvBlendGraph;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "render").requiresWorld(true).scenarioTimeoutMs(600_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("setup: quadrant texture, a UV-data ShaderGraph, the fox fixture", ctx -> {
            registerQuadrantTexture();
            var dir = new File(LDLib2.getAssetsDir(), "ldlib2/resources/global");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            uvBlendGraph = writeGraph(new File(dir, "uitest_p3fix_uv_blend" + ShaderGraphResource.INSTANCE.getFileExtension()));
            var fox = AnimatedGltfRenderScenario.readFixture();
            if (fox != null) {
                var target = new File(LDLib2.getAssetsDir(), "photon/models/uitest_phase3_fox.glb");
                try {
                    Files.createDirectories(target.getParentFile().toPath());
                    Files.write(target.toPath(), fox);
                    tempFiles.add(target);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
            ctx.put("fox", fox != null);
            aimSkyward(ctx, 0f);
        })
        .frames(2)
        .step("new particle configs take Unity's defaults", this::checkDefaults)
        .step("a pre-V9 save loads and draws as before: model + sheet, stretched, a switched-off sheet", this::checkLegacyLoad)
        .step("pre-V9 instance overrides carrying a whole sheet / renderer keep the old meaning", this::checkInstanceOverrides)
        .step("every material links in every particle variant", this::checkShaderMatrix)
        .step("bucket order: transitive, sort-by-distance is opt-in, groups by identity", this::checkBucketOrder)
        .step("particle order: DISTANCE / DEPTH / orthographic, CPU DISTANCE left to vanilla", this::checkParticleOrder)
        .step("billboard pivot and Max Particle Size on the CPU vertices", this::checkBillboardGeometry)
        .step("Unity stretched billboard on the CPU vertices; a standing camera adds no stretch", this::checkStretchGeometry)
        .step("LOCAL facing follows the emitter in World simulation space", this::checkLocalFacing)
        .step("pivot z leaves the eye for every camera-facing mode; VELOCITY facing up and down", this::checkPivotDepthAndVelocityFacing)
        .step("Max Particle Size under a x4 scaled space; sheets on different channels never share a pass", this::checkScaledCapAndSheetPasses)
        .step("the camera anchor syncs once a frame, outside a client level too", this::checkCameraAnchor)
        .step("a frame's uniform blocks are written again after any submit", this::checkFrameBlocks)
        .step("multi-mesh: CPU records padding, a library reference, a reference cycle", this::checkMultiMesh)
        .step("sheet frames: Lifetime truncates, the new time modes floor; atlas UVs are left alone", this::checkSheetDetails)

        // ---- real draws: GL errors, multi-mesh counts, model UV on the GPU ----
        .step("drain GL errors, spawn models / VAT / multi-mesh / Kila / texture draws", this::spawnDrawMatrix)
        .ticks(6)
        .frames(4)
        .screenshot("p3fix_draws")
        .step("no GL error; multi-mesh uploads once per sub-mesh; model sheet on the GPU", this::verifyDrawMatrix)

        // ---- CPU vs GPU on one frozen frame ----
        .step("spawn the parity scene on the CPU path", this::spawnParity)
        .ticks(3)
        .step("pause the game", ctx -> ctx.mc().gui.setScreen(new FreezeScreen()))
        .ticks(2)
        .step("place the frozen particles", this::placeParity)
        .frames(4)
        .screenshot("p3fix_parity_cpu")
        .step("switch every parity emitter to GPU instancing", ctx -> {
            var instanced = new ArrayList<String>();
            forEachRuntimeEmitter(e -> {
                if (path(e) != Path.CPU) instanced.add(e.getName() + "=" + path(e));
            });
            ctx.check("the CPU capture made no instanced draw", instanced.isEmpty(), "none", instanced);
            forEachRuntimeEmitter(e -> e.config.renderer.setUseGPUInstance(true));
        })
        .frames(4)
        .screenshot("p3fix_parity_gpu")
        .step("CPU and GPU draw the same frame", this::verifyParity)
        .step("unpause and stop", ctx -> {
            ctx.mc().gui.setScreen(null);
            stopAll();
        });

        s.teardown("stop effects, unpause, delete fixtures", ctx -> {
            if (ctx.mc().gui.screen() instanceof FreezeScreen) ctx.mc().gui.setScreen(null);
            stopAll();
            for (var f : tempFiles) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
            deleteTree(new File(LDLib2.getAssetsDir(), Photon.MOD_ID + "/fx/uitest_p3fix"));
            FXHelper.clearCache();
        });
    }

    // ---- defaults + pre-V9 saves -----------------------------------------------------------------

    private void checkDefaults(TestContext ctx) {
        var config = new ParticleConfig();
        ctx.check("maxParticleSize defaults to 0.5", config.renderer.getMaxParticleSize() == 0.5f, 0.5f, config.renderer.getMaxParticleSize());
        ctx.check("rotateWithStretchDirection defaults on", config.renderer.isRotateWithStretchDirection(), true, false);
        ctx.check("a new renderer is not legacy", !config.renderer.isLegacyStretch(), false, true);
        var sheet = config.uvAnimation;
        ctx.check("a new sheet drives every UV channel (Everything)",
                !sheet.isLegacyChannels() && sheet.isApplyToUV0() && sheet.isApplyToUV1() && sheet.isApplyToUV2() && sheet.isApplyToUV3(),
                "UV0..UV3", sheet.uvChannelMask(true));
    }

    private void checkLegacyLoad(TestContext ctx) {
        var model = configured(new ParticleEmitter(), "legacy_model", c -> {
            modelQuad(c);
            sheet(c, true);
        });
        var stretched = configured(new ParticleEmitter(), "legacy_stretch", c -> {
            c.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
            c.renderer.setLengthScale(1.5f);
            c.renderer.setVelocityScale(4f);
            c.setStartSize(new NumberFunction3(0.3f, 0.2f, 0.3f));
        });
        var dormant = configured(new ParticleEmitter(), "legacy_dormant", c -> {
            modelQuad(c);
            sheet(c, false);
        });
        var fx = new FX();
        fx.getFxData().objects().addAll(List.of(model, stretched, dormant));
        var tag = fx.serializeNBT(Platform.getFrozenRegistry());
        downgradeToV8(tag);
        tag.putInt("version", 8);
        var fixed = FXHelper.applyVersionFixes(tag);
        ctx.check("the save is migrated to the current version", fixed.getIntOr("version", -1) == FXProject.VERSION,
                FXProject.VERSION, fixed.getIntOr("version", -1));
        var loaded = new FX();
        loaded.deserializeNBT(Platform.getFrozenRegistry(), fixed);
        var oldModel = byName(loaded, "legacy_model");
        var oldStretch = byName(loaded, "legacy_stretch");
        var oldDormant = byName(loaded, "legacy_dormant");

        ctx.check("pre-V9 renderer: legacy stretch, no size cap",
                oldModel.config.renderer.isLegacyStretch() && oldModel.config.renderer.getMaxParticleSize() == 0f,
                "legacy, 0", oldModel.config.renderer.isLegacyStretch() + ", " + oldModel.config.renderer.getMaxParticleSize());
        ctx.check("pre-V9 sheet keeps its old channels", oldModel.config.uvAnimation.isLegacyChannels(), true, false);
        ctx.check("a switched-off pre-V9 sheet keeps the stamp",
                !oldDormant.config.uvAnimation.isEnable() && oldDormant.config.uvAnimation.isLegacyChannels(),
                "disabled + legacy", oldDormant.config.uvAnimation.isEnable() + " / " + oldDormant.config.uvAnimation.isLegacyChannels());

        withProjection(perspective(), () -> {
            var cam = camera(ctx);
            var at = ahead(cam, 6, 0, 0);
            // the model's own UVs, untouched by the sheet
            spawnAt(ctx, oldModel, at, new Vector3f());
            ctx.check("pre-V9 model: the sheet maps no channel", uvMask(oldModel) == 0,
                    0, uvMask(oldModel));
            var oldUv = capture(oldModel, cam);
            ctx.check("pre-V9 model: the CPU path keeps the mesh UVs", uvsAreCorners(oldUv), "u, v in {0, 1}", oldUv.describeUvs());

            var fresh = live(ctx, "fresh_model", c -> {
                modelQuad(c);
                sheet(c, true);
            });
            spawnAt(ctx, fresh, at, new Vector3f());
            ctx.check("a new model: the sheet maps UV0", (uvMask(fresh) & 1) == 1,
                    1, uvMask(fresh));
            var freshUv = capture(fresh, cam);
            ctx.check("a new model: UV0 lands in frame 1", uvsWithin(freshUv, 0.5f, 1f, 0f, 0.5f),
                    "u in [0.5, 1], v in [0, 0.5]", freshUv.describeUvs());

            // a timeline track switching the sheet on goes through this binding
            spawnAt(ctx, oldDormant, at, new Vector3f());
            enableSheet(oldDormant);
            ctx.check("the timeline switches the pre-V9 sheet on", oldDormant.runtime().uvAnimation.isEnable(), true, false);
            ctx.check("... and it still leaves the model alone", oldDormant.runtime().uvAnimation.uvChannelMask(true) == 0
                            && uvsAreCorners(capture(oldDormant, cam)),
                    "mask 0, corner UVs", oldDormant.runtime().uvAnimation.uvChannelMask(true));
            var freshDormant = live(ctx, "fresh_dormant", c -> {
                modelQuad(c);
                sheet(c, false);
            });
            spawnAt(ctx, freshDormant, at, new Vector3f());
            enableSheet(freshDormant);
            ctx.check("a new switched-off sheet switched on maps the model", uvsWithin(capture(freshDormant, cam), 0.5f, 1f, 0f, 0.5f),
                    "frame 1", capture(freshDormant, cam).describeUvs());

            // the stretched quad, against the Phase 2 code
            var velocity = new Vector3f(0.1f, 0.04f, -0.03f);
            var tile = spawnAt(ctx, oldStretch, ahead(cam, 6, 1, 0.5f), velocity);
            var got = capture(oldStretch, cam);
            var expected = phase2Stretched(tile, cam, oldStretch.config.renderer.getLengthScale(),
                    oldStretch.config.renderer.getVelocityScale());
            float error = maxError(got, expected);
            ctx.check("pre-V9 stretched billboard matches the Phase 2 geometry", error < EPS, "< " + EPS, error);
            oldStretch.config.renderer.setLegacyStretch(false);
            float unity = maxError(capture(oldStretch, cam), expected);
            oldStretch.config.renderer.setLegacyStretch(true);
            ctx.check("... and the stamp is what keeps it (Unity's quad differs)", unity > 0.05f, "> 0.05", unity);
        });
    }

    private void checkInstanceOverrides(TestContext ctx) {
        fxDir = "uitest_p3fix/" + Long.toString(System.nanoTime() & 0xffffffL, 36);
        FXHelper.clearCache();
        try {
            var source = configured(new ParticleEmitter(), "p3fix_inst_emit", c -> { });
            source.transform()._setInternalID(SRC_EMIT);
            var src = new FX();
            src.getFxData().objects().add(source);
            writeFx("src", src.serializeNBT(Platform.getFrozenRegistry()), 9);

            var stretchedRenderer = configured(new ParticleEmitter(), "tmp", c ->
                    c.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard))
                    .serializeWrapper().getCompoundOrEmpty("data").getCompoundOrEmpty("config").getCompoundOrEmpty("renderer").copy();
            stripPhase3Renderer(stretchedRenderer);
            var sheet = new CompoundTag();
            sheet.put("_enable", ByteTag.ONE);
            var record = new InstanceRecord(List.of(
                    new InstanceRecord.Modification(SRC_EMIT, NbtPatch.Change.set(List.of("config", "uvAnimation"), sheet)),
                    new InstanceRecord.Modification(SRC_EMIT, NbtPatch.Change.set(List.of("config", "renderer"), stretchedRenderer))),
                    List.of(), List.of());
            for (int version : new int[]{8, 9}) {
                var host = new FX();
                var instance = new FXInstanceObject(Photon.id(fxDir + "/src"));
                instance.setName("p3fix_instance");
                instance.setOverrides(record.write());
                host.getFxData().objects().add(instance);
                writeFx("host" + version, host.serializeNBT(Platform.getFrozenRegistry()), version);
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        var v8 = placedEmitter(ctx, "host8");
        var v9 = placedEmitter(ctx, "host9");
        ctx.check("V8 override: the whole sheet keeps the old channels",
                v8.config.uvAnimation.isEnable() && v8.config.uvAnimation.isLegacyChannels(),
                "enabled + legacy", v8.config.uvAnimation.isEnable() + " / " + v8.config.uvAnimation.isLegacyChannels());
        ctx.check("V8 override: the whole renderer keeps the old stretch and no cap",
                v8.config.renderer.getRenderMode() == ParticleRendererSetting.Mode.StretchedBillboard
                        && v8.config.renderer.isLegacyStretch() && v8.config.renderer.getMaxParticleSize() == 0f,
                "Stretched, legacy, 0", v8.config.renderer.getRenderMode() + ", " + v8.config.renderer.isLegacyStretch()
                        + ", " + v8.config.renderer.getMaxParticleSize());
        ctx.check("the same override saved by V9 takes the new defaults",
                !v9.config.uvAnimation.isLegacyChannels() && !v9.config.renderer.isLegacyStretch()
                        && v9.config.renderer.getMaxParticleSize() == 0.5f,
                "new defaults", v9.config.uvAnimation.isLegacyChannels() + " / " + v9.config.renderer.isLegacyStretch()
                        + " / " + v9.config.renderer.getMaxParticleSize());
    }

    private ParticleEmitter placedEmitter(TestContext ctx, String host) {
        var fx = FXHelper.getFX(Photon.id(fxDir + "/" + host));
        ctx.require("the " + host + " effect loads", fx != null);
        for (var object : fx.getFxData().objects()) {
            if (object instanceof ParticleEmitter e && "p3fix_inst_emit".equals(e.getName())) return e;
        }
        throw new IllegalStateException(host + " placed no emitter");
    }

    // ---- shaders -----------------------------------------------------------------------------------

    private void checkShaderMatrix(TestContext ctx) {
        // 1.21 linked a ShaderInstance per MaterialContext. Now the drain derives the pipelines from the material's
        // render type: its own over the CPU vertices, the per-particle-records form, and per GPU vertex layout one
        // without records and one with every record — each precompiled here, and read for samplers left without a
        // unit of their own
        var materials = new ArrayList<Map.Entry<String, IMaterial>>();
        materials.add(Map.entry("TextureMaterial", new TextureMaterial(QUADRANT_TEX)));
        materials.add(Map.entry("CustomShader circle", new CustomShaderMaterial(Photon.id("circle"))));
        materials.add(Map.entry("CustomShader hdr_particle", new CustomShaderMaterial(Photon.id("hdr_particle"))));
        materials.add(Map.entry("ShaderGraph uv_blend", new ShaderGraphMaterial(new FilePath(uvBlendGraph))));
        for (var preset : KilaPresets.ALL) {
            materials.add(Map.entry("Kila " + preset.id(), preset.create()));
        }
        drainGlErrors();
        var failures = new ArrayList<String>();
        var unitless = new ArrayList<String>();
        int linked = 0;
        for (var material : materials) {
            var pipelines = new java.util.LinkedHashMap<String, RenderPipeline>();
            try {
                var renderType = new MaterialSetting(material.getValue()).getRenderType(PrimitiveTopology.QUADS);
                var info = renderType == null ? null : PhotonRenderTypes.drawInfo(renderType);
                if (info == null) {
                    failures.add(material.getKey() + " has no Photon render type");
                    continue;
                }
                pipelines.put("CPU", info.programs().main());
                var cpuData = PhotonRenderTypes.cpuDataPipeline(info);
                if (cpuData != null) pipelines.put("CPU_DATA", cpuData);
                if (info.instanced() == null) {
                    failures.add(material.getKey() + " has no instanced form");
                } else {
                    for (var variant : PhotonPipelines.InstancedVariant.values()) {
                        for (var geometry : List.of(PhotonPipelines.InstancedGeometryKey.of(variant),
                                PipelineChecks.fullGeometry(variant))) {
                            var form = geometry.data() ? variant + "+records" : variant.name();
                            var pipeline = Emitter.instancedPipeline(info, geometry);
                            if (pipeline == null) {
                                failures.add(material.getKey() + "@" + form + " derived no pipeline");
                            } else {
                                pipelines.put(form, pipeline);
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                failures.add(material.getKey() + " " + t);
                continue;
            }
            for (var pipeline : pipelines.entrySet()) {
                var name = material.getKey() + "@" + pipeline.getKey();
                if (!PhotonPipelines.compile(pipeline.getValue())) {
                    failures.add(name);
                    continue;
                }
                linked++;
                for (var sampler : PipelineChecks.undeclaredSamplers(pipeline.getValue())) {
                    unitless.add(name + ": " + sampler);
                }
            }
        }
        ctx.check("every material links in every particle variant (" + linked + " programs)", failures.isEmpty(),
                "none failed", failures);
        // what a lenient driver forgives: Blaze3D gives a unit only to the samplers a pipeline declares, so an
        // undeclared one (1.21: a samplerBuffer) stays on unit 0 beside Sampler0
        ctx.check("every sampler a linked program reads is declared, so it gets a unit of its own", unitless.isEmpty(),
                "none", unitless);
        checkNoGlError(ctx, "compiling the matrix raised no GL error");
    }

    // ---- ordering ----------------------------------------------------------------------------------

    private void checkBucketOrder(TestContext ctx) {
        var eye = new Vector3f();
        // one emitter opting into distance sorting cannot move two plain ones
        for (float d : new float[]{1f, 10f, 100f}) {
            var a = bucket(0, 0, 0f, false, List.of(), 0, new Vector3f(0, 0, 50));
            var b = bucket(0, 0, 0f, false, List.of(), 1, new Vector3f(0, 0, 2));
            var c = bucket(0, 0, 0f, true, List.of(), 2, new Vector3f(0, 0, d));
            for (var order : List.of(List.of(a, b, c), List.of(c, b, a), List.of(b, c, a))) {
                var sorted = sorted(order, eye, null);
                ctx.check("plain buckets keep submission order next to a sorted one at " + d,
                        sorted.indexOf(a) < sorted.indexOf(b), "a before b", names(sorted, a, b, c));
            }
        }
        // two groups that share an id (two runtimes of one effect) stay two groups
        var id = UUID.randomUUID();
        var g1 = makeGroup(0, 0, 0, 0, 5);
        var g2 = makeGroup(0, 0, 0, 0, 5);
        g1.transform()._setInternalID(id);
        g2.transform()._setInternalID(id);
        var b0 = bucket(0, 0, 0f, false, List.of(g1), 0, null);
        var b1 = bucket(0, 0, 0f, false, List.of(g2), 1, null);
        var b2 = bucket(0, 0, 0f, false, List.of(g1), 2, null);
        var b3 = bucket(0, 0, 0f, false, List.of(g2), 3, null);
        var grouped = sorted(List.of(b3, b1, b2, b0), eye, null);
        ctx.check("groups with one id still draw each as a unit", grouped.equals(List.of(b0, b2, b1, b3)),
                "[b0, b2, b1, b3]", names(grouped, b0, b1, b2, b3));
        // equal keys and equal distance: submission order, whatever the list order
        var t1 = bucket(0, 0, 0f, true, List.of(), 5, new Vector3f(0, 0, 7));
        var t2 = bucket(0, 0, 0f, true, List.of(), 3, new Vector3f(7, 0, 0));
        ctx.check("a distance tie falls back to submission order",
                sorted(List.of(t1, t2), eye, null).equals(List.of(t2, t1)) && sorted(List.of(t2, t1), eye, null).equals(List.of(t2, t1)),
                "t2 (3) then t1 (5)", "");
        // a group is not forced ahead of plain buckets; layer order still decides first
        var group = makeGroup(0, 0, 0, 0, 3);
        var inGroup = bucket(0, 0, 0f, false, List.of(group), 0, null);
        var plain = bucket(0, 0, 0f, false, List.of(), 1, new Vector3f(0, 0, 3));
        ctx.check("a plain bucket is not pushed behind a group of the same layer order",
                sorted(List.of(inGroup, plain), eye, null).equals(List.of(plain, inGroup)), "plain, group", "");
        var later = bucket(0, 1, 0f, false, List.of(), 1, new Vector3f(0, 0, 3));
        ctx.check("order in layer still wins over sortedness",
                sorted(List.of(later, inGroup), eye, null).equals(List.of(inGroup, later)), "group, plain(order 1)", "");
        // orthographic: distance means depth along the view
        var p = bucket(0, 0, 0f, true, List.of(), 0, new Vector3f(10, 0, 5));
        var q = bucket(0, 0, 0f, true, List.of(), 1, new Vector3f(0, 0, 6));
        ctx.check("perspective: farther by distance first", sorted(List.of(q, p), eye, null).equals(List.of(p, q)), "p, q", "");
        ctx.check("orthographic: farther by depth first",
                sorted(List.of(p, q), eye, new Vector3f(0, 0, 1)).equals(List.of(q, p)), "q, p", "");
    }

    private void checkParticleOrder(TestContext ctx) {
        var cam = camera(ctx);
        var e = live(ctx, "order", c -> { });
        var wide = spawnAt(ctx, e, ahead(cam, 5, 5, 0), new Vector3f()); // depth 5, distance 7.07
        var deep = spawnAt(ctx, e, ahead(cam, 6, 0, 0), new Vector3f()); // depth 6, distance 6
        var sorter = new ParticleSorter();
        var list = List.<IParticle>of(deep, wide);
        try {
            sorter.sort(list, RendererSetting.SortMode.DISTANCE, cam, 0f, false);
            ctx.check("DISTANCE draws the farther one (by distance) first", sorter.get(0) == wide, "wide", "deep");
            sorter.sort(list, RendererSetting.SortMode.DEPTH, cam, 0f, false);
            ctx.check("DEPTH draws the deeper one first", sorter.get(0) == deep, "deep", "wide");
            sorter.sort(list, RendererSetting.SortMode.DISTANCE, cam, 0f, true);
            ctx.check("orthographic DISTANCE sorts by depth", sorter.get(0) == deep, "deep", "wide");
        } finally {
            sorter.releaseReferences();
        }

        // the CPU path leaves DISTANCE to vanilla's per-quad sort and does not pre-sort
        var cpu = live(ctx, "cpu_distance", c -> c.renderer.setVertexSortingMode(RendererSetting.SortMode.DISTANCE));
        spawnAt(ctx, cpu, ahead(cam, 3, 0, 0), new Vector3f());
        spawnAt(ctx, cpu, ahead(cam, 10, 0, 0), new Vector3f());
        ctx.check("CPU DISTANCE hands the quads to the per-quad sort", sortsQuads(cpu.config.renderer.getVertexSortingMode(), true),
                true, false);
        withProjection(perspective(), () -> {
            var near = depthOfQuad(capture(cpu, cam), 0, cam);
            ctx.check("... and writes them in spawn order", Math.abs(near - 3f) < 0.01f, 3f, near);
            cpu.config.renderer.setVertexSortingMode(RendererSetting.SortMode.DEPTH);
            var first = depthOfQuad(capture(cpu, cam), 0, cam);
            ctx.check("CPU DEPTH writes the far quad first", Math.abs(first - 10f) < 0.01f, 10f, first);
            ctx.check("CPU DEPTH needs no per-quad sort", !sortsQuads(cpu.config.renderer.getVertexSortingMode(), true),
                    false, true);
        });

        // a trail has no particles to order by depth or age: it keeps vanilla's distance sort, and only offers that
        var trail = new TrailEmitter();
        trail.config.renderer.setVertexSortingMode(RendererSetting.SortMode.DEPTH);
        ctx.check("a trail pass sorts DEPTH by the per-quad distance", sortsQuads(trail.config.renderer.getVertexSortingMode(), false),
                true, false);
        trail.config.renderer.setVertexSortingMode(RendererSetting.SortMode.NONE);
        ctx.check("... and NONE not at all", !sortsQuads(trail.config.renderer.getVertexSortingMode(), false), false, true);
        var group = new ConfiguratorGroup();
        trail.config.renderer.buildConfigurator(group);
        List<?> offered = null;
        for (var row : group.getConfigurators()) {
            var field = row.getSourceField();
            if (row instanceof SelectorConfigurator<?> selector && field != null && field.getName().equals("vertexSortingMode")) {
                try {
                    var candidates = Selector.class.getDeclaredField("candidates");
                    candidates.setAccessible(true);
                    offered = (List<?>) candidates.get(selector.selector);
                } catch (ReflectiveOperationException ex) {
                    throw new IllegalStateException(ex);
                }
            }
        }
        ctx.check("the trail inspector offers only NONE and DISTANCE",
                List.of(RendererSetting.SortMode.NONE, RendererSetting.SortMode.DISTANCE).equals(offered),
                "[NONE, DISTANCE]", offered);
    }

    // ---- geometry ----------------------------------------------------------------------------------

    private void checkBillboardGeometry(TestContext ctx) {
        var cam = camera(ctx);
        withProjection(perspective(), () -> {
            var pivotY = live(ctx, "pivot_y", c -> {
                c.setStartSize(new NumberFunction3(0.5f, 0.5f, 0.5f));
                c.renderer.setPivot(new Vector3f(0, 0.5f, 0));
            });
            var p = spawnAt(ctx, pivotY, ahead(cam, 6, 0, 0), new Vector3f());
            var q = capture(pivotY, cam);
            var rel = relative(p, cam);
            ctx.check("pivot (0, 0.5): the particle sits on the quad's bottom edge",
                    q.mid(0, 3).distance(rel) < EPS, rel, q.mid(0, 3));
            ctx.check("... and the quad keeps its size", Math.abs(q.pos(1).distance(q.pos(0)) - 1f) < EPS, 1f, q.pos(1).distance(q.pos(0)));

            pivotY.config.renderer.setPivot(new Vector3f(0.5f, 0, 0));
            var x = capture(pivotY, cam);
            ctx.check("pivot (0.5, 0): the particle sits on the quad's -X edge", x.mid(2, 3).distance(rel) < EPS, rel, x.mid(2, 3));

            var capped = live(ctx, "capped", c -> {
                c.setStartSize(new NumberFunction3(2f, 2f, 2f));
                c.renderer.setMaxParticleSize(0.1f);
            });
            // depth 6 off to the side: the viewport at that depth is 2 * 6 / m00 = 12 wide, 10 % of it 1.2
            var off = spawnAt(ctx, capped, ahead(cam, 6, 4, 0), new Vector3f());
            var c1 = capture(capped, cam);
            float width = c1.pos(0).distance(c1.pos(3));
            float height = c1.pos(1).distance(c1.pos(0));
            ctx.check("Max Particle Size caps by the view depth, not the distance", Math.abs(width - 1.2f) < EPS, 1.2f, width);
            ctx.check("... uniformly", Math.abs(height - 1.2f) < EPS, 1.2f, height);
            capped.config.renderer.setPivot(new Vector3f(0, 0.5f, 0));
            var c2 = capture(capped, cam);
            ctx.check("the pivot measures the capped quad", c2.mid(0, 3).distance(relative(off, cam)) < EPS,
                    relative(off, cam), c2.mid(0, 3));
            capped.config.renderer.setPivot(new Vector3f());
            capped.config.renderer.setMaxParticleSize(0f);
            var free = capture(capped, cam);
            ctx.check("0 = no limit", Math.abs(free.pos(0).distance(free.pos(3)) - 4f) < EPS, 4f, free.pos(0).distance(free.pos(3)));
        });
        // orthographic: m00 = 1/6, the viewport is 12 wide at any depth
        withProjection(new Matrix4f().ortho(-6, 6, -6, 6, 0.05f, 1000f), () -> {
            var capped = live(ctx, "capped_ortho", c -> {
                c.setStartSize(new NumberFunction3(2f, 2f, 2f));
                c.renderer.setMaxParticleSize(0.1f);
            });
            spawnAt(ctx, capped, ahead(cam, 12, 0, 0), new Vector3f());
            var q = capture(capped, cam);
            float width = q.pos(0).distance(q.pos(3));
            ctx.check("orthographic: the cap ignores depth", Math.abs(width - 1.2f) < EPS, 1.2f, width);
        });
    }

    private void checkStretchGeometry(TestContext ctx) {
        var cam = camera(ctx);
        var still = CameraMotion.velocity(cam, new Vector3f()).length();
        ctx.check("the standing player's camera does not move", still < 1e-3f, 0f, still);
        var left = new Vector3f(cam.leftVector());
        withProjection(perspective(), () -> {
            var e = live(ctx, "unity_stretch", c -> {
                c.setStartSize(new NumberFunction3(0.25f, 0.25f, 0.25f));
                c.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
                c.renderer.setLengthScale(2f);
                c.renderer.setVelocityScale(0.5f);
                c.renderer.setMaxParticleSize(0f);
            });
            // 0.1 blocks/tick = 2 blocks/s: L = U.y * lengthScale + speed * velocityScale = 0.5 * 2 + 2 * 0.5 = 2
            var tile = spawnAt(ctx, e, ahead(cam, 6, 0, 0), new Vector3f(left).mul(0.1f));
            var q = capture(e, cam);
            var p = relative(tile, cam);
            var tail = new Vector3f(p).fma(-2f, left);
            ctx.check("Unity stretch: the particle is the head", q.mid(0, 1).distance(p) < EPS, p, q.mid(0, 1));
            ctx.check("... the tail is L = 2 behind it", q.mid(2, 3).distance(tail) < EPS, tail, q.mid(2, 3));
            ctx.check("... the width is U.x = 0.5", Math.abs(q.pos(1).distance(q.pos(0)) - 0.5f) < EPS, 0.5f, q.pos(1).distance(q.pos(0)));
            ctx.check("... the texture runs from the head back", q.u(0) == 0f && q.u(1) == 0f && q.u(2) == 1f && q.u(3) == 1f,
                    "head u = 0, tail u = 1", q.describeUvs());

            e.config.renderer.setMaxParticleSize(0.02f); // 2 % of 12 = 0.24
            var capped = capture(e, cam);
            ctx.check("Max Particle Size caps only the width",
                    Math.abs(capped.pos(1).distance(capped.pos(0)) - 0.24f) < EPS && capped.mid(2, 3).distance(tail) < EPS,
                    "width 0.24, tail unchanged", capped.pos(1).distance(capped.pos(0)));
            e.config.renderer.setMaxParticleSize(0f);

            e.config.renderer.setCameraVelocityScale(1f);
            var withCamera = capture(e, cam);
            ctx.check("camera velocity scale with a standing camera adds no stretch", maxError(withCamera, q) < 1e-4f,
                    "same quad", maxError(withCamera, q));
            tile.setInternalVelocity(new Vector3f());
            var rest = capture(e, cam);
            float extent = rest.pos(0).distance(rest.pos(2)) + rest.pos(1).distance(rest.pos(3));
            ctx.check("a particle at rest under a standing camera draws nothing", extent < 1e-5f, 0f, extent);
        });
    }

    private void checkLocalFacing(TestContext ctx) {
        var cam = camera(ctx);
        var e = live(ctx, "local_facing", c -> c.renderer.setFacingMode(FacingMode.LOCAL));
        var rotation = new Quaternionf().rotateY((float) Math.toRadians(90)).rotateX((float) Math.toRadians(20));
        e.transform().rotation(rotation);
        var tile = spawnAt(ctx, e, ahead(cam, 6, 0, 0), new Vector3f());
        var q = FacingOrientationHelper.compute(FacingMode.LOCAL, e.config.renderer.getFacingDirection(), tile, cam, 0f);
        var expected = new Quaternionf(e.transform().rotation());
        float angle = Math.abs(new Quaternionf(q).difference(expected).angle());
        angle = Math.min(angle, (float) (2 * Math.PI) - angle);
        ctx.check("LOCAL facing is the emitter's rotation in World space", angle < 1e-3f, 0f, angle);
    }

    private record PivotCase(String name, ParticleRendererSetting.Mode mode, FacingMode facing) {
    }

    private void checkPivotDepthAndVelocityFacing(TestContext ctx) {
        var cam = camera(ctx);
        withProjection(perspective(), () -> {
            for (var c : List.of(
                    new PivotCase("Billboard DEFAULT", ParticleRendererSetting.Mode.Billboard, FacingMode.DEFAULT),
                    new PivotCase("Billboard FACING_CAMERA", ParticleRendererSetting.Mode.Billboard, FacingMode.FACING_CAMERA),
                    new PivotCase("Billboard LOOKAT_XYZ", ParticleRendererSetting.Mode.Billboard, FacingMode.LOOKAT_XYZ),
                    new PivotCase("VerticalBillboard", ParticleRendererSetting.Mode.VerticalBillboard, FacingMode.DEFAULT))) {
                var e = live(ctx, "pivot_z", cfg -> {
                    cfg.setStartSize(new NumberFunction3(0.5f, 0.5f, 0.5f));
                    cfg.renderer.setRenderMode(c.mode());
                    cfg.renderer.setFacingMode(c.facing());
                    cfg.renderer.setPivot(new Vector3f(0, 0, 0.5f));
                });
                var tile = spawnAt(ctx, e, ahead(cam, 6, 1, 0.5f), new Vector3f());
                var p = relative(tile, cam);
                var offset = capture(e, cam).mid(0, 2).sub(p);
                // half the 1-block width, along Unity's +Z: the view direction
                ctx.check(c.name() + ": pivot z 0.5 moves the quad half its width away from the eye",
                        Math.abs(offset.length() - 0.5f) < EPS && offset.dot(p) > 0.1f,
                        "0.5 away", offset + ", toward the eye if < 0: " + offset.dot(p));
            }
            var world = live(ctx, "pivot_z_world", cfg -> {
                cfg.setStartSize(new NumberFunction3(0.5f, 0.5f, 0.5f));
                cfg.renderer.setFacingMode(FacingMode.WORLD);
                cfg.renderer.setPivot(new Vector3f(0, 0, 0.5f));
            });
            var tile = spawnAt(ctx, world, ahead(cam, 6, 0, 0), new Vector3f());
            var offset = capture(world, cam).mid(0, 2).sub(relative(tile, cam));
            ctx.check("WORLD facing: pivot z runs along the quad's own +Z", offset.distance(0, 0, 0.5f) < EPS,
                    "(0, 0, 0.5)", offset);
        });

        var e = live(ctx, "velocity_facing", c -> c.renderer.setFacingMode(FacingMode.VELOCITY));
        var tile = spawnAt(ctx, e, ahead(cam, 6, 0, 0), new Vector3f());
        var facing = e.config.renderer.getFacingDirection();
        for (var velocity : List.of(new Vector3f(0, 0.2f, 0), new Vector3f(0, -0.2f, 0),
                new Vector3f(1e-5f, 0.2f, 0), new Vector3f(0.2f, 0.2f, -0.1f), new Vector3f(0, 0, 1e-3f))) {
            tile.setInternalVelocity(velocity);
            var normal = FacingOrientationHelper.compute(FacingMode.VELOCITY, facing, tile, cam, 0f)
                    .transform(new Vector3f(0, 0, 1));
            var expected = new Vector3f(velocity).normalize();
            ctx.check("VELOCITY facing: the quad's +Z runs along " + velocity, normal.distance(expected) < 1e-3f,
                    expected, normal);
        }
        tile.setInternalVelocity(new Vector3f());
        var still = FacingOrientationHelper.compute(FacingMode.VELOCITY, facing, tile, cam, 0f).transform(new Vector3f(0, 0, 1));
        ctx.check("VELOCITY facing at rest keeps the world axes", still.distance(0, 0, 1) < 1e-5f, "(0, 0, 1)", still);
        var worldAxes = FacingOrientationHelper.compute(FacingMode.WORLD, facing, tile, cam, 0f).transform(new Vector3f(0, 0, 1));
        ctx.check("WORLD facing keeps the world axes", worldAxes.distance(0, 0, 1) < 1e-5f, "(0, 0, 1)", worldAxes);
    }

    private void checkScaledCapAndSheetPasses(TestContext ctx) {
        var cam = camera(ctx);
        withProjection(perspective(), () -> {
            // a 1-block quad drawn 4 wide; the cap is 10 % of the 12-block viewport at depth 6
            var scaled = live(ctx, "capped_x4", c -> {
                c.setSimulationSpace(ParticleConfig.Space.Local);
                c.setStartSize(new NumberFunction3(0.5f, 0.5f, 0.5f));
                c.renderer.setMaxParticleSize(0.1f);
            });
            scaled.transform().position(ahead(cam, 6, 0, 0));
            scaled.transform().scale(new Vector3f(4, 4, 4));
            spawnAt(ctx, scaled, new Vector3f(), new Vector3f());
            var q = capture(scaled, cam);
            float width = q.pos(0).distance(q.pos(3));
            float height = q.pos(1).distance(q.pos(0));
            ctx.check("x4 space: Max Particle Size caps the drawn quad", Math.abs(width - 1.2f) < EPS
                    && Math.abs(height - 1.2f) < EPS, 1.2f, width + " x " + height);
            scaled.config.renderer.setMaxParticleSize(0f);
            var free = capture(scaled, cam);
            float freeWidth = free.pos(0).distance(free.pos(3));
            ctx.check("... which draws 4 wide uncapped", Math.abs(freeWidth - 4f) < EPS, 4f, freeWidth);
        });

        Consumer<ParticleConfig> onlyUv0 = c -> {
            modelQuad(c);
            sheet(c, true);
            c.uvAnimation.setApplyToUV1(false);
            c.uvAnimation.setApplyToUV2(false);
            c.uvAnimation.setApplyToUV3(false);
        };
        var uv0 = live(ctx, "sheet_uv0", onlyUv0);
        var uv1 = live(ctx, "sheet_uv1", c -> {
            onlyUv0.accept(c);
            c.uvAnimation.setApplyToUV0(false);
            c.uvAnimation.setApplyToUV1(true);
        });
        var uv0Again = live(ctx, "sheet_uv0_again", onlyUv0);
        shareMaterials(uv0, uv1, uv0Again);
        // 1.21 keyed its render passes by the sheet's channels, so two emitters sharing materials could not share one
        // pass mask. 26.1 has no shared pass: every draw carries its own mask (the GPU draw's instance info, the CPU
        // draw's records, which never merge), so the checks are each emitter's own mask
        spawnAt(ctx, uv0, ahead(cam, 6, 0, 0), new Vector3f());
        spawnAt(ctx, uv1, ahead(cam, 6, 1, 0), new Vector3f());
        spawnAt(ctx, uv0Again, ahead(cam, 6, -1, 0), new Vector3f());
        int mask0 = uvMask(uv0);
        int mask1 = uvMask(uv1);
        ctx.check("each draw animates only its own channel", mask0 == 1 && mask1 == 2, "1 / 2", mask0 + " / " + mask1);
        int maskAgain = uvMask(uv0Again);
        ctx.check("the same channels make the same mask", maskAgain == mask0, mask0, maskAgain);

        var on = live(ctx, "billboard_sheet_on", c -> sheet(c, true));
        var off = live(ctx, "billboard_sheet_off", c -> sheet(c, false));
        var offUv0 = live(ctx, "billboard_sheet_off_uv0", c -> {
            sheet(c, true);
            c.uvAnimation.setApplyToUV0(false);
        });
        shareMaterials(on, off, offUv0);
        spawnAt(ctx, on, ahead(cam, 6, 0, 1), new Vector3f());
        spawnAt(ctx, off, ahead(cam, 6, 1, 1), new Vector3f());
        spawnAt(ctx, offUv0, ahead(cam, 6, -1, 1), new Vector3f());
        int onMask = uvMask(on), offMask = uvMask(off), offUv0Mask = uvMask(offUv0);
        ctx.check("a billboard sheet animates UV0; a switched-off one and one kept off UV0 animate nothing",
                onMask == 1 && offMask == 0 && offUv0Mask == 0, "1 / 0 / 0", onMask + " / " + offMask + " / " + offUv0Mask);
    }

    private static void shareMaterials(ParticleEmitter base, ParticleEmitter... others) {
        for (var other : others) {
            var materials = other.config.renderer.getMaterials();
            materials.clear();
            materials.addAll(base.config.renderer.getMaterials());
        }
    }

    private void checkFrameBlocks(TestContext ctx) {
        var instance = new PhotonInstanceUniforms.Values(3, 0, 17, true);
        var vat = PhotonVatUniforms.Values.of(12, 4, new float[]{0.25f, 0, 1, 0});
        var first = PhotonInstanceUniforms.sliceFor(instance);
        var firstVat = PhotonVatUniforms.sliceFor(vat);
        ctx.check("one block per value", first == PhotonInstanceUniforms.sliceFor(instance)
                && firstVat == PhotonVatUniforms.sliceFor(vat), "the same slices", "new ones");
        // what an LDLib2 window does after Photon's frame has ended
        RenderSystem.getDevice().createCommandEncoder().submit();
        ctx.check("a submit reclaims them", first.buffer().isClosed() && firstVat.buffer().isClosed(), "closed",
                "live");
        var second = PhotonInstanceUniforms.sliceFor(instance);
        var secondVat = PhotonVatUniforms.sliceFor(vat);
        ctx.check("so the next draw gets them written again", !second.buffer().isClosed()
                && !secondVat.buffer().isClosed(), "live slices", "the reclaimed ones");
    }

    private void checkCameraAnchor(TestContext ctx) {
        var anchor = new CameraAnchorObject();
        anchor.setFollowPosition(true);
        anchor.setFollowRotation(false);
        anchor.setPositionOffset(new Vector3f());
        var child = new ParticleEmitter();
        child.transform().parent(anchor.transform());
        var camera = new TestCamera();
        camera.at(1, 2, 3);
        CameraMotion.beginFrame();
        CameraAnchorObject.syncAncestors(child, camera);
        var first = new Vector3f(anchor.transform().position());
        ctx.check("the anchor syncs with no client level (the editor's case)", first.distance(1, 2, 3) < 1e-4f, "(1, 2, 3)", first);
        camera.at(5, 5, 5);
        CameraAnchorObject.syncAncestors(child, camera);
        var same = new Vector3f(anchor.transform().position());
        ctx.check("a second ask in the same frame does no work", same.distance(first) < 1e-4f, first, same);
        CameraMotion.beginFrame();
        CameraAnchorObject.syncAncestors(child, camera);
        var next = new Vector3f(anchor.transform().position());
        ctx.check("the next frame syncs again", next.distance(5, 5, 5) < 1e-4f, "(5, 5, 5)", next);
        var other = new TestCamera();
        other.at(-4, 0, 0);
        CameraAnchorObject.syncAncestors(child, other);
        var switched = new Vector3f(anchor.transform().position());
        ctx.check("another camera in the same frame syncs", switched.distance(-4, 0, 0) < 1e-4f, "(-4, 0, 0)", switched);
        anchor.reset();
        other.at(3, 3, 3);
        anchor.updateTick(0.05f);
        var replayed = new Vector3f(anchor.transform().position());
        ctx.check("a reset keeps the camera: an editor seek's replayed ticks follow it", replayed.distance(3, 3, 3) < 1e-4f,
                "(3, 3, 3)", replayed);
        var unplaced = new CameraAnchorObject();
        unplaced.setFollowPosition(true);
        unplaced.setPositionOffset(new Vector3f());
        unplaced.updateTick(0.05f);
        var stayed = new Vector3f(unplaced.transform().position());
        ctx.check("an anchor outside the world never takes the player's camera", stayed.length() < 1e-4f, "(0, 0, 0)",
                stayed);
    }

    private void checkMultiMesh(TestContext ctx) {
        var cam = camera(ctx);
        var box = staticMeshSource(buildBoxMesh(0.5f, 0.5f, 0.5f));
        var quad = staticMeshSource(buildUnitQuadMesh());
        var multi = new MultiMeshModelSource();
        multi.addSource(box, 1f);
        multi.addSource(quad, 1f);
        var e = live(ctx, "cpu_multi", c -> {
            c.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
            c.renderer.setModel(new MeshData(multi));
        });
        for (int i = 0; i < 16; i++) spawnAt(ctx, e, ahead(cam, 6, i * 0.3f - 2.4f, 0), new Vector3f());
        var meshes = new HashSet<Integer>();
        int expectedVerts = 0;
        for (var p : particles(e)) {
            int index = multi.pickMeshIndex((TileParticle) p);
            meshes.add(index);
            expectedVerts += 4 * (index == 0 ? 6 : 1);
        }
        ctx.require("both sub-meshes are picked", meshes.size() == 2);
        final int ownVerts = expectedVerts;
        withProjection(perspective(), () -> {
            var plain = capture(e, cam);
            ctx.check("CPU multi-mesh writes each particle's own sub-mesh", plain.size() == ownVerts, ownVerts, plain.size());
            var renderer = tpr(e);
            var records = new CpuParticleRecords();
            records.begin(e.config.additionalGPUDataSetting, 64);
            renderer.setCpuRecords(records);
            var padded = new Capture();
            try {
                RuntimeValue.advance(); // as a bake begins (see capture)
                renderer.renderQueue(padded, particles(e), cam, 0f);
            } finally {
                renderer.setCpuRecords(null);
                records.end();
            }
            int n = particles(e).size();
            ctx.check("with records, every particle is padded to the largest sub-mesh", padded.size() == n * 4 * 6,
                    n * 4 * 6, padded.size());
        });

        // the records are collected by a bake of their own: the material reading them draws over geometry laid out
        // the same, the other over each particle's own sub-mesh
        var baked = live(ctx, "cpu_multi_baked", c -> {
            c.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
            c.renderer.setModel(new MeshData(multi));
            c.renderer.setUseGPUInstance(false);
            c.renderer.getMaterials().clear();
            c.renderer.getMaterials().add(unlitSolidMaterial(true));
            c.renderer.getMaterials().add(new MaterialSetting(new ShaderGraphMaterial(new FilePath(uvBlendGraph))));
            sheet(c, true);
        });
        for (var p : particles(e)) spawnAt(ctx, baked, new Vector3f(((TileParticle) p).getSimPos()), new Vector3f());
        int bakedVerts = 0;
        for (var p : particles(baked)) bakedVerts += 4 * (multi.pickMeshIndex((TileParticle) p) == 0 ? 6 : 1);
        final int ownBakedVerts = bakedVerts;
        withProjection(perspective(), () -> {
            var jobs = bake(baked, cam);
            try {
                PhotonWorldRenderState.Job withRecords = null, plain = null;
                for (var job : jobs) {
                    if (!(job instanceof PhotonWorldRenderState.Job cpu)) continue;
                    if (cpu.records() != null) withRecords = cpu;
                    else plain = cpu;
                }
                ctx.require("the bake draws one material with records and one without", withRecords != null && plain != null);
                int expected = particles(baked).size() * withRecords.records().vertsPerParticle();
                int drawn = withRecords.mesh().drawState().vertexCount();
                ctx.check("the geometry drawn with records is laid out like them", drawn == expected, expected, drawn);
                // one bake serves every material of a group, laid out like the records; the padding is degenerate
                ctx.check("the other material draws the same upload", plain.mesh() == withRecords.mesh(), "shared",
                        "a mesh of its own");
                int own = drawnQuads(plain.mesh()) * 4;
                ctx.check("the other material's geometry is each particle's own sub-mesh", own == ownBakedVerts,
                        ownBakedVerts, own);
            } finally {
                for (var job : jobs) {
                    release(job);
                }
            }
        });

        var entries = MeshResource.INSTANCE.getResourceInstance().listAllResources();
        var entry = entries.stream().filter(en -> en.getValue() != null).findFirst().orElse(null);
        if (entry == null) {
            ctx.log("the mesh library is empty; skipping the reference checks");
            return;
        }
        var original = entry.getValue().getSource();
        try {
            entry.getValue().setSource(multi);
            var reference = new ResourceMeshSource(entry.getKey());
            ctx.check("a library reference forwards its multi-mesh", reference.asMultiMesh() == multi, multi, reference.asMultiMesh());
            var viaReference = live(ctx, "ref_multi", c -> {
                c.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
                c.renderer.setModel(new MeshData(new ResourceMeshSource(entry.getKey())));
            });
            for (var p : particles(e)) {
                spawnAt(ctx, viaReference, new Vector3f(((TileParticle) p).getSimPos()), new Vector3f());
            }
            int refVerts = 0;
            for (var p : particles(viaReference)) refVerts += 4 * (multi.pickMeshIndex((TileParticle) p) == 0 ? 6 : 1);
            final int expected = refVerts;
            withProjection(perspective(), () -> {
                var drawn = capture(viaReference, cam);
                ctx.check("an emitter on a library multi-mesh draws its sub-meshes", drawn.size() == expected, expected, drawn.size());
            });

            var loop = new MultiMeshModelSource();
            for (int i = 0; i < 3; i++) loop.addSource(new ResourceMeshSource(entry.getKey()), 1f);
            loop.addSource(quad, 1f);
            entry.getValue().setSource(loop);
            Throwable error = null;
            long start = System.nanoTime();
            try {
                reference.getMesh();
                reference.asMultiMesh();
                loop.getMesh();
                reference.hasAtlasUV();
                loop.invalidate();
                reference.invalidate();
            } catch (Throwable t) {
                error = t;
            }
            float millis = (System.nanoTime() - start) / 1e6f;
            ctx.check("a library multi-mesh that lists itself terminates", error == null, "no error", String.valueOf(error));
            ctx.check("its self-references are empty slots, the inline entry is its mesh",
                    loop.meshAt(0).getMesh().isEmpty() && loop.meshAt(2).getMesh().isEmpty()
                            && !loop.getMesh().isEmpty() && loop.getMesh().vertexCount() == quad.getMesh().vertexCount(),
                    "empty, empty, quad", loop.meshAt(0).getMesh().vertexCount() + ", " + loop.getMesh().vertexCount());
            ctx.check("three self-references are not walked entries^depth times", millis < 50f, "< 50 ms", millis + " ms");
        } finally {
            entry.getValue().setSource(original);
        }
    }

    private void checkSheetDetails(TestContext ctx) {
        var cam = camera(ctx);
        var e = live(ctx, "sheet_frames", c -> { });
        var tile = spawnAt(ctx, e, ahead(cam, 6, 0, 0), new Vector3f());
        var sheet = new UVAnimationSetting();
        sheet.setEnable(true);
        sheet.setTiles(new Vector2i(4, 1));
        sheet.setStartFrame(NumberFunction.constant(-0.5f));
        sheet.setFrameOverTime(NumberFunction.constant(0f));
        sheet.setTimeMode(UVAnimationSetting.TimeMode.Lifetime);
        var lifetime = sheet.evaluateFrame(tile, 0f);
        ctx.check("Lifetime truncates a fractional frame toward zero, as before", Math.abs(lifetime.u0()) < 1e-5f, 0f, lifetime.u0());
        sheet.setTimeMode(UVAnimationSetting.TimeMode.FPS);
        sheet.setFps(0f);
        var fps = sheet.evaluateFrame(tile, 0f);
        ctx.check("FPS floors it (frame -1 wraps to the last)", Math.abs(fps.u0() - 0.75f) < 1e-5f, 0.75f, fps.u0());
        // a sheet without sprites saves none: reading it over one that has some must not keep them
        var registries = Platform.getFrozenRegistry();
        var read = new UVAnimationSetting();
        read.getSprites().add(new UVAnimationSetting.SpriteRect(0, 0, 0.5f, 0.5f));
        ValueIONbt.fromTag(read, registries, ValueIONbt.toTag(new UVAnimationSetting(), registries));
        ctx.check("reading a sheet without sprites drops the ones it had", read.getSprites().isEmpty(), 0,
                read.getSprites().size());

        // a block model's atlas UVs are no 0..1 square: the sheet leaves them unless Use Block UV is off
        var block = live(ctx, "block_sheet", c -> {
            c.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
            c.renderer.setModel(new MeshData(new JsonModelSource(Identifier.withDefaultNamespace("block/stone"))));
        });
        spawnAt(ctx, block, ahead(cam, 6, 0, 0), new Vector3f());
        withProjection(perspective(), () -> {
            var plain = capture(block, cam);
            block.config.uvAnimation.setEnable(true);
            block.config.uvAnimation.setTiles(new Vector2i(2, 2));
            block.config.uvAnimation.setStartFrame(NumberFunction.constant(1));
            var sheetOn = capture(block, cam);
            ctx.check("Use Block UV: the sheet leaves atlas UVs alone", uvError(plain, sheetOn) < 1e-6f, 0f, uvError(plain, sheetOn));
            block.config.renderer.setUseBlockUV(false);
            var remapped = capture(block, cam);
            ctx.check("without it the sheet maps the sprite-local UVs", uvsWithin(remapped, 0.5f, 1f, 0f, 0.5f),
                    "frame 1", remapped.describeUvs());
        });
    }

    // ---- real draws ----------------------------------------------------------------------------------

    private void spawnDrawMatrix(TestContext ctx) {
        stopAll();
        aimSkyward(ctx, 0f);
        int pending = drainGlErrors();
        if (pending != 0) ctx.log("GL error pending before the draw matrix: 0x" + Integer.toHexString(pending));
        var basis = cameraBasis(ctx);
        var fx = new FX();
        // top row: GPU new, GPU pre-V9, CPU new, CPU pre-V9 model + sheet (frame 1 = green)
        String[] names = {"gpu_new", "gpu_legacy", "cpu_new", "cpu_legacy"};
        for (int i = 0; i < 4; i++) {
            boolean gpu = i < 2;
            boolean legacy = i % 2 == 1;
            var e = configured(new ParticleEmitter(), names[i], c -> {
                modelQuad(c);
                sheet(c, true);
                c.uvAnimation.setLegacyChannels(legacy);
                c.setStartSize(new NumberFunction3(1.2f, 1.2f, 1.2f));
                c.renderer.setUseGPUInstance(gpu);
                c.renderer.setFacingMode(FacingMode.FACING_CAMERA);
                c.renderer.setShade(false);
                textured(c);
            });
            burst(e, 1);
            e.transform().position(toLocalOffset(basis, MODEL_X[i], 1.2f, 6f));
            fx.getFxData().objects().add(e);
        }
        // bottom row: GPU multi-mesh unsorted, GPU multi-mesh sorted, CPU multi-mesh with records
        for (int i = 0; i < 3; i++) {
            var multi = new MultiMeshModelSource();
            multi.addSource(staticMeshSource(buildBoxMesh(0.3f, 0.8f, 0.3f)), 1f);
            multi.addSource(staticMeshSource(buildBoxMesh(0.8f, 0.2f, 0.3f)), 1f);
            multi.addSource(staticMeshSource(buildUnitQuadMesh()), 1f);
            int index = i;
            var e = configured(new ParticleEmitter(), "multi_" + i, c -> {
                c.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
                c.renderer.setModel(new MeshData(multi));
                c.renderer.setUseGPUInstance(index < 2);
                if (index == 1) c.renderer.setVertexSortingMode(RendererSetting.SortMode.DEPTH);
                c.setStartSize(new NumberFunction3(0.5f, 0.5f, 0.5f));
                c.setMaxParticles(32);
                var shape = new Box();
                c.shape.setShape(shape);
                c.shape.setScale(new NumberFunction3(1.2f, 0.8f, 0.6f));
                c.renderer.getMaterials().clear();
                if (index == 2) {
                    c.renderer.getMaterials().add(new MaterialSetting(new ShaderGraphMaterial(new FilePath(uvBlendGraph))));
                    sheet(c, true);
                } else {
                    c.renderer.getMaterials().add(unlitSolidMaterial(true));
                }
            });
            burst(e, 24);
            e.transform().position(toLocalOffset(basis, -2.4f + i * 2.4f, -1.2f, 7f));
            fx.getFxData().objects().add(e);
        }
        // GPU billboards: a plain texture (samplers it never reads) and a Kila preset
        var texture = configured(new ParticleEmitter(), "gpu_texture", c -> {
            c.renderer.setUseGPUInstance(true);
            textured(c);
        });
        burst(texture, 1);
        texture.transform().position(toLocalOffset(basis, -3.6f, 0f, 6f));
        var kila = configured(new ParticleEmitter(), "gpu_kila", c -> {
            c.renderer.setUseGPUInstance(true);
            c.renderer.getMaterials().clear();
            c.renderer.getMaterials().add(new MaterialSetting(KilaPresets.GLOW.create()));
        });
        burst(kila, 1);
        kila.transform().position(toLocalOffset(basis, 3.6f, 0f, 6f));
        // the only draws of this program carry no particle data, so nothing else sets its PhotonData unit
        var plainModel = configured(new ParticleEmitter(), "gpu_model_no_data", c -> {
            modelQuad(c);
            c.renderer.setUseGPUInstance(true);
            c.renderer.getMaterials().clear();
            c.renderer.getMaterials().add(new MaterialSetting(new CustomShaderMaterial(Photon.id("circle"))));
        });
        burst(plainModel, 1);
        plainModel.transform().position(toLocalOffset(basis, 3.6f, 1.6f, 6f));
        fx.getFxData().objects().addAll(List.of(texture, kila, plainModel));
        if (Boolean.TRUE.equals(ctx.get("fox"))) {
            fx.getFxData().objects().add(makeVatCustomFoxEmitter(0.25f, toLocalOffset(basis, 0f, -2.6f, 8f)));
        }
        start(ctx, fx);
    }

    private static final float[] MODEL_X = {-2.4f, -0.8f, 0.8f, 2.4f};

    private void verifyDrawMatrix(TestContext ctx) {
        checkNoGlError(ctx, "model, VAT, multi-mesh, Kila and texture draws raise no GL error");
        var notInstanced = new ArrayList<String>();
        forEachRuntimeEmitter(e -> {
            if (e.config.renderer.isUseGPUInstance() && path(e) != Path.GPU) notInstanced.add(e.getName() + "=" + path(e));
        });
        ctx.check("the GPU emitters really drew instanced", notInstanced.isEmpty(), "all", notInstanced);
        // 1.21 read the sampler units the draws left behind; on 26.1 Blaze3D sets every declared sampler's unit
        // at each draw, and checkShaderMatrix reads each linked program for an undeclared one instead

        for (int i = 0; i < 3; i++) {
            var e = runtimeEmitter("multi_" + i);
            var multi = (MultiMeshModelSource) e.config.renderer.getModel().getSource();
            var picked = new HashSet<Integer>();
            for (var p : particles(e)) picked.add(multi.pickMeshIndex((TileParticle) p));
            int n = particles(e).size();
            if (i == 2) continue;
            // 1.21 counted the last draw's uploads and draws. Each sub-mesh's records are staged once, and its runs
            // draw consecutive slices of that one upload: an upload per run would leave the other sub-meshes' runs
            // between them. Keyed by the sub-mesh's base mesh
            record Run(ByteBuffer staged, int first, int count) {}
            var runSlices = new IdentityHashMap<GpuBuffer, List<Run>>();
            int runs = 0, instances = 0;
            for (var job : bake(e, camera(ctx))) {
                if (!(job instanceof PhotonWorldRenderState.InstancedJob instanced)) {
                    release(job);
                    continue;
                }
                runSlices.computeIfAbsent(instanced.geometry().vertices(), ignored -> new ArrayList<>())
                        .add(new Run(instanced.geometry().instances(), instanced.geometry().instanceFirst(),
                                instanced.geometry().instanceCount()));
                runs++;
                instances += instanced.geometry().instanceCount();
            }
            var scattered = new ArrayList<String>();
            for (var slices : runSlices.values()) {
                var ordered = slices.stream().sorted(Comparator.comparingInt(Run::first)).toList();
                for (int k = 1; k < ordered.size(); k++) {
                    var previous = ordered.get(k - 1);
                    var next = ordered.get(k);
                    if (next.staged() != previous.staged() || next.first() != previous.first() + previous.count()) {
                        scattered.add(previous.first() + "+" + previous.count() + " then " + next.first());
                    }
                }
            }
            ctx.check("multi_" + i + ": a sub-mesh's runs draw consecutive slices of one upload", scattered.isEmpty(),
                    "none", scattered);
            ctx.check("multi_" + i + ": every particle drawn once", instances == n, n, instances);
            ctx.check("multi_" + i + ": one upload per sub-mesh drawn", runSlices.size() == picked.size(), picked.size(),
                    runSlices.size());
            if (i == 0) {
                ctx.check("multi_0 (unsorted): one draw per sub-mesh", runs == picked.size(), picked.size(), runs);
            } else {
                ctx.check("multi_1 (sorted): the sub-meshes interleave, one draw per run, never more than the particles",
                        runs > picked.size() && runs <= n, "(" + picked.size() + ", " + n + "]", runs);
            }
        }

        var img = ScreenshotCompare.load(ctx, "p3fix_draws");
        ctx.require("loaded p3fix_draws", img != null);
        var basisSize = 1.2f;
        for (int i = 0; i < 4; i++) {
            var colors = new ArrayList<String>();
            for (float dx : new float[]{-0.25f, 0.25f}) {
                for (float dy : new float[]{-0.25f, 0.25f}) {
                    colors.add(classify(sample(ctx, img, MODEL_X[i] + dx * basisSize, 1.2f + dy * basisSize, 6f)));
                }
            }
            boolean legacy = i % 2 == 1;
            String path = i < 2 ? "GPU" : "CPU";
            if (legacy) {
                long distinct = colors.stream().filter(c -> !c.equals("other")).distinct().count();
                ctx.check(path + " pre-V9 model: the whole texture, the sheet ignored", distinct >= 3, ">= 3 quadrant colours", colors);
            } else {
                ctx.check(path + " new model: frame 1 (green) only", colors.stream().allMatch("green"::equals), "4x green", colors);
            }
        }
    }

    // ---- CPU vs GPU parity -------------------------------------------------------------------------

    private void spawnParity(TestContext ctx) {
        stopAll();
        aimSkyward(ctx, 0f);
        var fx = new FX();
        fx.getFxData().objects().add(parityEmitter("pivot", c -> {
            c.setStartSize(new NumberFunction3(0.5f, 0.5f, 0.5f));
            c.renderer.setPivot(new Vector3f(0.5f, 0.5f, 0));
        }));
        fx.getFxData().objects().add(parityEmitter("capped", c -> {
            c.setStartSize(new NumberFunction3(4f, 4f, 4f));
            c.renderer.setMaxParticleSize(0.08f);
        }));
        fx.getFxData().objects().add(parityEmitter("classic", c -> {
            c.setStartSize(new NumberFunction3(0.3f, 0.3f, 0.3f));
            c.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
            c.renderer.setLengthScale(2f);
            c.renderer.setVelocityScale(0.3f);
            c.renderer.setPivot(new Vector3f(0, 0.2f, 0));
        }));
        fx.getFxData().objects().add(parityEmitter("freeform", c -> {
            c.setStartSize(new NumberFunction3(0.4f, 0.25f, 0.4f));
            c.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
            c.renderer.setFreeformStretching(true);
            c.renderer.setRotateWithStretchDirection(true);
            c.renderer.setLengthScale(1.5f);
            c.renderer.setVelocityScale(0.2f);
            c.setStartRotation(new NumberFunction3(0f, 0f, 25f));
        }));
        fx.getFxData().objects().add(parityEmitter("legacy", c -> {
            c.setStartSize(new NumberFunction3(0.3f, 0.2f, 0.3f));
            c.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
            c.renderer.setLegacyStretch(true);
            c.renderer.setLengthScale(1.5f);
            c.renderer.setVelocityScale(3f);
        }));
        start(ctx, fx);
    }

    private ParticleEmitter parityEmitter(String name, Consumer<ParticleConfig> setup) {
        var e = configured(new ParticleEmitter(), name, c -> {
            textured(c);
            c.renderer.setUseGPUInstance(false);
            setup.accept(c);
        });
        burst(e, 1);
        return e;
    }

    private void placeParity(TestContext ctx) {
        ctx.require("the game is paused, so nothing moves between the two captures", ctx.mc().isPaused());
        var basis = cameraBasis(ctx);
        var eye = basis.eye();
        place(runtimeEmitter("pivot"), eye, toLocalOffset(basis, -2.6f, 0.9f, 6f), new Vector3f());
        place(runtimeEmitter("capped"), eye, toLocalOffset(basis, 0f, 0.9f, 6f), new Vector3f());
        place(runtimeEmitter("classic"), eye, toLocalOffset(basis, -2.2f, -0.9f, 6f), toLocalOffset(basis, 0.12f, 0.03f, 0f));
        place(runtimeEmitter("freeform"), eye, toLocalOffset(basis, 0.3f, -0.9f, 6f), toLocalOffset(basis, 0.06f, 0.08f, -0.05f));
        place(runtimeEmitter("legacy"), eye, toLocalOffset(basis, 2.6f, -0.9f, 6f), toLocalOffset(basis, 0.05f, 0.02f, 0f));
    }

    private void verifyParity(TestContext ctx) {
        var cpu = ScreenshotCompare.load(ctx, "p3fix_parity_cpu");
        var gpu = ScreenshotCompare.load(ctx, "p3fix_parity_gpu");
        ctx.require("loaded both parity captures", cpu != null && gpu != null && cpu.sameSizeAs(gpu));
        var cpuOnly = new ArrayList<String>();
        forEachRuntimeEmitter(e -> {
            if (path(e) != Path.GPU) cpuOnly.add(e.getName() + "=" + path(e));
        });
        ctx.check("the GPU capture drew every parity emitter instanced", cpuOnly.isEmpty(), "all", cpuOnly);
        int coloured = 0;
        var whole = cpu.whole();
        for (int y = 0; y < whole.bottom(); y++) {
            for (int x = 0; x < whole.right(); x++) {
                var c = classify(cpu.rgb(x, y));
                if (c.equals("red") || c.equals("green") || c.equals("yellow")) coloured++;
            }
        }
        ctx.check("the CPU frame shows the particles", coloured > 400, "> 400 quadrant pixels", coloured);
        var diff = cpu.diff(gpu, 48, whole);
        int allowed = Math.max(60, coloured / 50);
        ctx.check("the GPU draws the same pixels as the CPU", diff.count() <= allowed, "<= " + allowed + " differing", diff.count() + " " + diff.box());
        checkNoGlError(ctx, "no GL error while instancing the stretched quads");
    }

    // ---- helpers -----------------------------------------------------------------------------------

    private static final class FreezeScreen extends Screen {
        FreezeScreen() {
            super(Component.empty());
        }

        @Override
        public boolean isPauseScreen() {
            return true;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        }

        @Override
        public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        }
    }

    private static final class TestCamera extends Camera {
        void at(double x, double y, double z) {
            setPosition(x, y, z);
        }
    }

    /** What the CPU path writes: camera-relative positions and UV0, four vertices a quad. */
    private static final class Capture implements VertexConsumer {
        private final List<float[]> vertices = new ArrayList<>();
        private float[] current = new float[5];

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            current = new float[]{x, y, z, 0, 0};
            vertices.add(current);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            current[3] = u;
            current[4] = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }

        int size() {
            return vertices.size();
        }

        Vector3f pos(int i) {
            var v = vertices.get(i);
            return new Vector3f(v[0], v[1], v[2]);
        }

        float u(int i) {
            return vertices.get(i)[3];
        }

        float v(int i) {
            return vertices.get(i)[4];
        }

        Vector3f mid(int a, int b) {
            return pos(a).add(pos(b)).mul(0.5f);
        }

        String describeUvs() {
            var sb = new StringBuilder();
            for (int i = 0; i < Math.min(8, vertices.size()); i++) {
                sb.append(String.format("(%.3f, %.3f) ", u(i), v(i)));
            }
            return sb.toString();
        }
    }

    /** The quads of {@code mesh} that cover any area: a padding quad has its four corners on one point. */
    private static int drawnQuads(com.mojang.blaze3d.vertex.MeshData mesh) {
        var vertices = mesh.vertexBuffer();
        int stride = mesh.drawState().format().getVertexSize();
        int base = vertices.position();
        int drawn = 0;
        for (int quad = 0; quad < mesh.drawState().vertexCount() / 4; quad++) {
            int first = base + quad * 4 * stride;
            boolean collapsed = true;
            for (int corner = 1; corner < 4 && collapsed; corner++) {
                for (int axis = 0; axis < 3; axis++) {
                    if (vertices.getFloat(first + corner * stride + axis * 4) != vertices.getFloat(first + axis * 4)) {
                        collapsed = false;
                        break;
                    }
                }
            }
            if (!collapsed) drawn++;
        }
        return drawn;
    }

    private static Capture capture(ParticleEmitter emitter, Camera camera) {
        RuntimeValue.advance(); // as a bake begins: the steps edit the config between captures
        var capture = new Capture();
        tpr(emitter).renderQueue(capture, particles(emitter), camera, 0f);
        return capture;
    }

    /** The draws a view draining {@code emitter} would get. */
    private static List<PhotonWorldRenderState.DrawJob> bake(ParticleEmitter emitter, Camera camera) {
        RuntimeValue.advance(); // as a bake begins (see capture)
        var out = new ArrayList<PhotonWorldRenderState.DrawJob>();
        try {
            var method = ParticleEmitter.class.getDeclaredMethod("bakeBatches", PhotonViewSettings.class, List.class,
                    Camera.class, float.class);
            method.setAccessible(true);
            method.invoke(emitter, PhotonViewSettings.DEFAULT, out, camera, 0f);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return out;
    }

    /** The emitter's tile renderer (26.1 keeps it on the emitter; 1.21 on the config's render pass). */
    private static TileParticleRenderer tpr(ParticleEmitter emitter) {
        try {
            var method = ParticleEmitter.class.getDeclaredMethod("tileRenderer");
            method.setAccessible(true);
            return (TileParticleRenderer) method.invoke(emitter);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<IParticle> particles(ParticleEmitter emitter) {
        var out = new ArrayList<IParticle>();
        for (var queue : emitter.getParticles().values()) out.addAll(queue);
        return out;
    }

    private static Matrix4f perspective() {
        // m00 = 1: the viewport is 2 * depth wide
        return new Matrix4f().perspective((float) Math.toRadians(90), 1f, 0.05f, 1000f);
    }

    /** {@code body} with {@code projection} as the world's: what the CPU path reads (1.21: RenderSystem's). */
    private static void withProjection(Matrix4f projection, Runnable body) {
        var previous = new Matrix4f(PhotonCameraUtils.levelProjection());
        PhotonCameraUtils.setLevelProjection(projection);
        try {
            body.run();
        } finally {
            PhotonCameraUtils.setLevelProjection(previous);
        }
    }

    private static int uvMask(ParticleEmitter emitter) {
        return tpr(emitter).uvAnimMask(particles(emitter), emitter.config.renderer.getModel().getSource());
    }

    /**
     * Whether the bake sorts a pass's quads by distance (1.21: the pass handed vanilla a VertexSorting). A tile pass
     * whose mode orders particles writes them in order itself; anything else sorts the quads unless the mode is NONE.
     */
    private static boolean sortsQuads(RendererSetting.SortMode mode, boolean tilePass) {
        return !(tilePass && mode.ordersParticles()) && mode.sortOrigin(new Vector3f()) != null;
    }

    private static Camera camera(TestContext ctx) {
        return ctx.mc().gameRenderer.mainCamera();
    }

    /** {@code depth} along the view, {@code left} along the camera's left, {@code up} along its up. */
    private static Vector3f ahead(Camera camera, float depth, float left, float up) {
        var eye = camera.position();
        return new Vector3f((float) eye.x, (float) eye.y, (float) eye.z)
                .fma(depth, camera.forwardVector()).fma(left, camera.leftVector()).fma(up, camera.upVector());
    }

    private static Vector3f relative(TileParticle tile, Camera camera) {
        var eye = camera.position();
        return tile.getSimPos(0f).sub((float) eye.x, (float) eye.y, (float) eye.z);
    }

    private static float depthOfQuad(Capture capture, int quad, Camera camera) {
        var center = capture.pos(quad * 4).add(capture.pos(quad * 4 + 2)).mul(0.5f);
        return center.dot(camera.forwardVector());
    }

    private static ParticleEmitter configured(ParticleEmitter e, String name, Consumer<ParticleConfig> setup) {
        e.setName(name);
        var c = e.config;
        c.setLooping(true);
        c.setDuration(2000);
        c.setStartLifetime(NumberFunction.constant(2000));
        c.setStartSpeed(NumberFunction.constant(0));
        c.setMaxParticles(64);
        c.shape.setShape(new Dot());
        c.emission.setEmissionRate(NumberFunction.constant(0));
        c.setSimulationSpace(ParticleConfig.Space.World);
        setup.accept(c);
        return e;
    }

    private static ParticleEmitter live(TestContext ctx, String name, Consumer<ParticleConfig> setup) {
        var e = configured(new ParticleEmitter(), name, setup);
        e.setLevel(ctx.mc().level);
        e.reset();
        return e;
    }

    private static TileParticle spawnAt(TestContext ctx, ParticleEmitter emitter, Vector3f world, Vector3f velocityPerTick) {
        if (emitter.getLevel() == null) {
            emitter.setLevel(ctx.mc().level);
            emitter.reset();
        }
        var before = new HashSet<IParticle>(particles(emitter));
        RuntimeValue.advance(); // the emit reads the config as edited, as one in a tick would
        emitter.emit(1);
        emitter.tick();
        TileParticle spawned = null;
        for (var p : particles(emitter)) {
            if (!before.contains(p) && p instanceof TileParticle tile) spawned = tile;
        }
        if (spawned == null) throw new IllegalStateException("no particle spawned on " + emitter.getName());
        spawned.setSimPos(world, true);
        spawned.setInternalVelocity(velocityPerTick);
        return spawned;
    }

    private static void place(ParticleEmitter emitter, Vec3 eye, Vector3f offset, Vector3f velocity) {
        for (var p : particles(emitter)) {
            if (p instanceof TileParticle tile) {
                tile.setSimPos(new Vector3f((float) eye.x, (float) eye.y, (float) eye.z).add(offset), true);
                tile.setInternalVelocity(velocity);
            }
        }
    }

    private static void modelQuad(ParticleConfig c) {
        c.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
        c.renderer.setModel(new MeshData(new ObjModelSource(Photon.id("models/quad.obj"))));
    }

    private static void sheet(ParticleConfig c, boolean enabled) {
        c.uvAnimation.setEnable(enabled);
        c.uvAnimation.setTiles(new Vector2i(2, 2));
        c.uvAnimation.setStartFrame(NumberFunction.constant(1));
        c.uvAnimation.setFrameOverTime(NumberFunction.constant(0));
    }

    private static void textured(ParticleConfig c) {
        c.renderer.getMaterials().clear();
        c.renderer.getMaterials().add(new MaterialSetting(new TextureMaterial(QUADRANT_TEX)).setDepthMask(true).setCull(false));
    }

    private static void burst(ParticleEmitter e, int count) {
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(count));
        burst.cycles = 1;
        e.config.emission.getBursts().add(burst);
    }

    @SuppressWarnings("unchecked")
    private static void enableSheet(ParticleEmitter emitter) {
        for (var binding : ParticleEmitter.RUNTIME_BINDINGS) {
            if (binding.path.equals("uvAnimation.enable")) {
                ((RuntimeValue<Object>) binding.slot(emitter)).setRaw(true);
                return;
            }
        }
        throw new IllegalStateException("no uvAnimation.enable binding");
    }

    private static ParticleEmitter byName(FX fx, String name) {
        for (var object : fx.getFxData().objects()) {
            if (object instanceof ParticleEmitter e && name.equals(e.getName())) return e;
        }
        throw new IllegalStateException("no emitter " + name);
    }

    /** What a Phase 2 build saved: none of the Phase 3 renderer or sheet keys, a switched-off sheet as {@code _enable} alone. */
    private static void downgradeToV8(CompoundTag fxTag) {
        var objects = fxTag.getCompoundOrEmpty("fxData").getListOrEmpty("fxObjects");
        for (int i = 0; i < objects.size(); i++) {
            var config = objects.getCompoundOrEmpty(i).getCompoundOrEmpty("data").getCompoundOrEmpty("config");
            stripPhase3Renderer(config.getCompoundOrEmpty("renderer"));
            var uv = config.getCompoundOrEmpty("uvAnimation");
            if (!uv.getBooleanOr("_enable", false)) {
                config.put("uvAnimation", new CompoundTag());
                config.getCompoundOrEmpty("uvAnimation").putBoolean("_enable", false);
            } else {
                for (var key : List.of("legacyChannels", "applyToUV0", "applyToUV1", "applyToUV2", "applyToUV3")) uv.remove(key);
            }
        }
    }

    private static void stripPhase3Renderer(CompoundTag renderer) {
        for (var key : List.of("legacyStretch", "maxParticleSize", "rotateWithStretchDirection", "freeformStretching",
                "cameraVelocityScale", "pivot")) {
            renderer.remove(key);
        }
    }

    /** The Phase 2 (e6d2f2a) stretched billboard, verbatim: Size X stretched along the velocity, blocks per tick. */
    private static Capture phase2Stretched(TileParticle particle, Camera camera, float lengthScale, float velocityScale) {
        var cam = camera.position();
        var worldPos = particle.getSimPos(0f).mulPosition(particle.getSpaceTransform());
        var size = particle.getRealSize(0f);
        var spaceScale = particle.getSpaceScale();
        Vector3f vel = particle.getRealVelocity();
        float speed = vel.length();
        Vector3f right = new Vector3f();
        if (speed > 1e-5f) right.set(vel).div(speed);
        else right.set(1, 0, 0);
        Vector3f dirToCam = new Vector3f((float) (cam.x - worldPos.x), (float) (cam.y - worldPos.y), (float) (cam.z - worldPos.z));
        if (dirToCam.lengthSquared() > 1e-5f) dirToCam.normalize();
        else dirToCam.set(0, 0, 1);
        Vector3f up = new Vector3f();
        dirToCam.cross(right, up);
        if (up.lengthSquared() < 1e-5f) {
            if (Math.abs(right.y) > 0.99f) up.set(0, 0, 1).cross(right).normalize();
            else up.set(0, 1, 0).cross(right).normalize();
        } else {
            up.normalize();
        }
        Vector3f forward = new Vector3f();
        right.cross(up, forward).normalize();
        var quaternion = new Quaternionf().setFromNormalized(new org.joml.Matrix3f(
                right.x, right.y, right.z, up.x, up.y, up.z, forward.x, forward.y, forward.z));
        float stretch = lengthScale + speed * velocityScale;
        float stretchedSizeX = size.x * stretch;
        float offset = (stretchedSizeX - size.x) * spaceScale.x;
        float x = (float) (worldPos.x - cam.x) - right.x * offset;
        float y = (float) (worldPos.y - cam.y) - right.y * offset;
        float z = (float) (worldPos.z - cam.z) - right.z * offset;
        var out = new Capture();
        float[][] corners = {{1, -1}, {1, 1}, {-1, 1}, {-1, -1}};
        float[][] uvs = {{1, 1}, {1, 0}, {0, 0}, {0, 1}};
        for (int i = 0; i < 4; i++) {
            var v = quaternion.transform(new Vector3f(corners[i][0] * stretchedSizeX, corners[i][1] * size.y, 0)).mul(spaceScale).add(x, y, z);
            out.addVertex(v.x, v.y, v.z).setUv(uvs[i][0], uvs[i][1]);
        }
        return out;
    }

    private static float maxError(Capture a, Capture b) {
        if (a.size() != b.size()) return Float.MAX_VALUE;
        float max = 0;
        for (int i = 0; i < a.size(); i++) {
            max = Math.max(max, a.pos(i).distance(b.pos(i)));
            max = Math.max(max, Math.abs(a.u(i) - b.u(i)) + Math.abs(a.v(i) - b.v(i)));
        }
        return max;
    }

    private static float uvError(Capture a, Capture b) {
        if (a.size() != b.size()) return Float.MAX_VALUE;
        float max = 0;
        for (int i = 0; i < a.size(); i++) max = Math.max(max, Math.abs(a.u(i) - b.u(i)) + Math.abs(a.v(i) - b.v(i)));
        return max;
    }

    private static boolean uvsAreCorners(Capture capture) {
        if (capture.size() == 0) return false;
        for (int i = 0; i < capture.size(); i++) {
            if (!corner(capture.u(i)) || !corner(capture.v(i))) return false;
        }
        return true;
    }

    private static boolean corner(float value) {
        return Math.abs(value) < 1e-4f || Math.abs(value - 1f) < 1e-4f;
    }

    private static boolean uvsWithin(Capture capture, float u0, float u1, float v0, float v1) {
        if (capture.size() == 0) return false;
        for (int i = 0; i < capture.size(); i++) {
            if (capture.u(i) < u0 - 1e-4f || capture.u(i) > u1 + 1e-4f || capture.v(i) < v0 - 1e-4f || capture.v(i) > v1 + 1e-4f) {
                return false;
            }
        }
        return true;
    }

    /** One draw of the bucket-order checks, as 1.21 built a DrawBucket: a pass of its own, its groups, its submission. */
    private static final class Bucket {
        final int layer, orderInLayer, submissionOrder;
        final float fudge;
        final boolean sortByDistance;
        final List<SortingGroupObject> groups;
        @Nullable
        final Vector3f position;

        Bucket(int layer, int orderInLayer, float fudge, boolean sortByDistance, List<SortingGroupObject> groups,
               int submissionOrder, @Nullable Vector3f position) {
            this.layer = layer;
            this.orderInLayer = orderInLayer;
            this.fudge = fudge;
            this.sortByDistance = sortByDistance;
            this.groups = groups;
            this.submissionOrder = submissionOrder;
            this.position = position;
        }
    }

    private static Bucket bucket(int layer, int orderInLayer, float fudge, boolean sortByDistance,
                                 List<SortingGroupObject> groups, int submission, @Nullable Vector3f position) {
        return new Bucket(layer, orderInLayer, fudge, sortByDistance, groups, submission, position);
    }

    /** The draws in their submission order, sorted as 26.1's drain sorts a stage's ({@link PhotonDrawOrder}). */
    private static List<Bucket> sorted(List<Bucket> buckets, Vector3f eye, @Nullable Vector3f orthographicForward) {
        var list = new ArrayList<>(buckets);
        list.sort(java.util.Comparator.comparingInt(b -> b.submissionOrder));
        var orders = new java.util.IdentityHashMap<Bucket, PhotonDrawOrder>();
        for (var b : list) {
            var positions = new ArrayList<Vector3fc>();
            for (var group : b.groups) positions.add(group.transform().position());
            orders.put(b, PhotonDrawOrder.of(b.layer, b.orderInLayer, b.sortByDistance, b.fudge, eye,
                    orthographicForward, b.position == null ? new Vector3f() : b.position, b.groups, positions, b));
        }
        // a 1.21 bucket was a render pass of its own: each is its own batch here
        PhotonDrawOrder.sort(list, orders::get, b -> b);
        return list;
    }

    private static String names(List<Bucket> sorted, Bucket... named) {
        var out = new ArrayList<String>();
        for (var b : sorted) {
            for (int i = 0; i < named.length; i++) {
                if (named[i] == b) out.add("b" + i + "@" + b.submissionOrder);
            }
        }
        return out.toString();
    }

    enum Path { GPU, CPU, MIXED, NONE }

    /**
     * The path the emitter's particles take as it stands: the jobs its bake hands the drain, instanced or not. 26.1
     * keeps no instanced draw counter (1.21's InstancedRenderBackend.drawCalls), and the bake decides afresh each
     * frame, falling back to the CPU when the instanced path cannot draw a group.
     */
    static Path path(ParticleEmitter emitter) {
        boolean gpu = false, cpu = false;
        for (var job : bake(emitter, Minecraft.getInstance().gameRenderer.mainCamera())) {
            if (job instanceof PhotonWorldRenderState.InstancedJob) {
                gpu = true;
            } else {
                cpu = true;
                release(job);
            }
        }
        return gpu ? cpu ? Path.MIXED : Path.GPU : cpu ? Path.CPU : Path.NONE;
    }

    private static void release(PhotonWorldRenderState.DrawJob job) {
        if (job instanceof PhotonWorldRenderState.Job cpu) {
            cpu.mesh().close();
            cpu.buffer().close();
        }
    }

    /** Vulkan has no error queue to drain: its validation layer reports instead. */
    private static void checkNoGlError(TestContext ctx, String description) {
        if (LightTestConfig.onVulkan()) {
            ctx.log("n/a on Vulkan: " + description);
            return;
        }
        int error = drainGlErrors();
        ctx.check(description, error == 0, 0, "0x" + Integer.toHexString(error));
    }

    /** The GL backend's first pending error, 0 for none. */
    private static int drainGlErrors() {
        if (LightTestConfig.onVulkan()) return 0;
        int first = 0;
        for (int i = 0; i < 64; i++) {
            int error = GL11.glGetError();
            if (error == GL11.GL_NO_ERROR) break;
            if (first == 0) first = error;
        }
        return first;
    }

    private void start(TestContext ctx, FX fx) {
        var player = ctx.mc().player;
        ctx.require("client player exists", player != null);
        Vec3 eye = player.getEyePosition(1f);
        BlockPos bp = BlockPos.containing(eye);
        var exec = new BlockEffectExecutor(fx, player.level(), bp);
        exec.setOffset(eye.x - (bp.getX() + 0.5), eye.y - (bp.getY() + 0.5), eye.z - (bp.getZ() + 0.5));
        exec.setAllowMulti(true);
        exec.start();
        executors.add(exec);
        ctx.require("FX executor started", exec.getRuntime() != null);
    }

    private void stopAll() {
        for (var exec : executors) {
            if (exec.getRuntime() != null) exec.getRuntime().destroy(true);
        }
        executors.clear();
    }

    private ParticleEmitter runtimeEmitter(String name) {
        for (var exec : executors) {
            if (exec.getRuntime() == null) continue;
            for (IFXObject object : exec.getRuntime().objects.values()) {
                if (object instanceof ParticleEmitter e && name.equals(e.getName())) return e;
            }
        }
        throw new IllegalStateException("no running emitter " + name);
    }

    private void forEachRuntimeEmitter(Consumer<ParticleEmitter> action) {
        for (var exec : executors) {
            if (exec.getRuntime() == null) continue;
            for (IFXObject object : exec.getRuntime().objects.values()) {
                if (object instanceof ParticleEmitter e) action.accept(e);
            }
        }
    }

    private static int sample(TestContext ctx, ScreenshotCompare img, float right, float up, float depth) {
        var projection = PhotonCameraUtils.levelProjection();
        float nx = right * projection.m00() / depth;
        float ny = up * projection.m11() / depth;
        var whole = img.whole();
        int cx = (int) ((nx * 0.5f + 0.5f) * whole.right());
        int cy = (int) ((0.5f - ny * 0.5f) * whole.bottom());
        var mean = img.mean(new ScreenshotCompare.Region(cx - 3, cy - 3, cx + 3, cy + 3));
        return ((int) mean[0] << 16) | ((int) mean[1] << 8) | (int) mean[2];
    }

    private static String classify(int rgb) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        if (r > 140 && g > 140 && b < 90) return "yellow";
        if (r > 140 && g < 90 && b < 90) return "red";
        if (g > 140 && r < 90 && b < 90) return "green";
        if (b > 140 && r < 90 && g < 120) return "blue";
        return "other";
    }

    private File writeGraph(File file) {
        var tag = new CompoundTag();
        tag.put("data", ShaderGraphResource.INSTANCE.serializeGraph(buildUvBlendGraph()));
        tag.putString("type", ShaderGraphResource.INSTANCE.getName());
        try {
            NbtIo.write(tag, file.toPath());
        } catch (IOException e) {
            throw new IllegalStateException("failed to write " + file, e);
        }
        tempFiles.add(file);
        return file;
    }

    private void writeFx(String name, CompoundTag tag, int version) throws IOException {
        tag.putInt("version", version);
        var file = new File(LDLib2.getAssetsDir(), Photon.MOD_ID + "/fx/" + fxDir + "/" + name + FX.SUFFIX);
        Files.createDirectories(file.getParentFile().toPath());
        NbtIo.writeCompressed(tag, file.toPath());
    }

    private static void deleteTree(File file) {
        var children = file.listFiles();
        if (children != null) for (var child : children) deleteTree(child);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
