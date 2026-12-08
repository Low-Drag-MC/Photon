package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.nodes.fragment.FragmentAlphaBlock;
import com.lowdragmc.kilagraph.rendertype.nodes.fragment.FragmentBaseColorBlock;
import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.kilagraph.rendertype.nodes.texture.SamplerTexture2DNode;
import com.lowdragmc.kilagraph.rendertype.nodes.texture.TextureNode;
import com.lowdragmc.kilagraph.test.gametest.KGGameTestHelpers;
import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.client.scene.WorldSceneRenderer;
import com.lowdragmc.lowdraglib2.editor.resource.FilePath;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.math.Range;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.gameobject.CameraAnchorObject;
import com.lowdragmc.photon.client.gameobject.SortingGroupObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.CustomData;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialRequirements;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.UVAnimationSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.ShaderGraphMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.AnimatedGltfModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.DynamicMeshSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IDynamicMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Cone;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Dot;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.particle.FacingMode;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.ParticleSorter;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TileParticleRenderer;
import com.lowdragmc.photon.client.postfx.PhotonPostFX;
import com.lowdragmc.photon.client.postfx.runtime.PostEffectStack;
import com.lowdragmc.photon.client.render.PhotonPipelines;
import com.lowdragmc.photon.client.render.PhotonRenderTypes;
import com.lowdragmc.photon.client.render.PhotonViewSettings;
import com.lowdragmc.photon.client.render.PhotonWorldRenderState;
import com.lowdragmc.photon.client.shadergraph.PhotonShaderCompiler;
import com.lowdragmc.photon.client.shadergraph.ShaderGraph;
import com.lowdragmc.photon.client.shadergraph.nodes.MeshAttributesNode;
import com.lowdragmc.photon.client.shadergraph.nodes.UVAnimationNode;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.resource.ShaderGraphResource;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.pipeline.PolygonMode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector2i;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static com.lowdragmc.photon.uitest.KilaUiTestKit.*;

/**
 * End-to-end headless client verification of Phase 3 (3A Sorting/Groups/CameraAnchor,
 * 3B Billboard Pivot/MaxSize/Stretched/MultiMesh/MeshAttrs, 3C UVAnimation/VAT) including
 * real GLSL driver compilation, live in-world 3D rendered screenshots with pixel assertions,
 * and EN/ZH FXEditor Inspector screenshots.
 */
@LDLRegisterClient(name = "phase3_render_pipeline", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class Phase3RenderPipelineScenario implements UIScenario {

    static final Identifier QUADRANT_TEX = Photon.id("uitest/phase3_quadrants");
    static final Identifier FOX_MODEL = Photon.id("models/uitest_phase3_fox.glb");

    private final List<BlockEffectExecutor> activeExecutors = new ArrayList<>();
    private final List<File> tempFiles = new ArrayList<>();

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "render", "editor").requiresWorld(true).scenarioTimeoutMs(300_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        // ---- Setup: register 2x2 color quadrant texture & compile ShaderGraphs ----------------
        s.step("Setup: register synthetic 2x2 quadrant texture and write ShaderGraph materials", ctx -> {
            // the screen regions the render checks read are laid out for the default field of view
            LightTestConfig.set(ctx.mc().options.fov(), 70);
            registerQuadrantTexture();
            var dir = new File(LDLib2.getAssetsDir(), "ldlib2/resources/global");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();

            var meshAttrFile = writeGraphFile(dir, "uitest_phase3_mesh_attr", buildMeshAttrGraph());
            var uvBlendFile = writeGraphFile(dir, "uitest_phase3_uv_blend", buildUvBlendGraph());
            ctx.put("meshAttrFile", meshAttrFile);
            ctx.put("uvBlendFile", uvBlendFile);
            ctx.check("wrote MeshAttributes ShaderGraph file", meshAttrFile.isFile(), true, meshAttrFile.isFile());
            ctx.check("wrote UVAnimation ShaderGraph file", uvBlendFile.isFile(), true, uvBlendFile.isFile());
        })

        // ---- 1. Real OpenGL Driver GLSL Compile Matrix ---------------------------------------
        // 26.1: a material is the pipelines the drain draws, compiled at their first draw; every variant is
        // precompiled here instead of 1.21's ShaderInstance per MaterialContext
        .step("GLSL: every particle.glsl variant + MeshAttributesNode + UVAnimationNode link cleanly", ctx -> {
            ParticleShaderVariants.checkAll(ctx);

            // Compile the MeshAttributesNode graph, and link it across CPU/GPU variants
            var meshCompiler = new PhotonShaderCompiler(buildMeshAttrGraph());
            var meshCompiled = meshCompiler.compile();
            ctx.check("MeshAttributesNode graph compiled without errors", !meshCompiled.hasStageErrors(),
                    "ok", meshCompiled.stageErrors());
            ctx.check("MeshAttributesNode marks usesMeshAttributes", meshCompiler.isUsesMeshAttributes(),
                    true, meshCompiler.isUsesMeshAttributes());
            var meshAttrMat = new ShaderGraphMaterial(new FilePath(ctx.<File>get("meshAttrFile")));
            var meshGraph = graphOf(new MaterialSetting(meshAttrMat));
            ctx.require("the MeshAttributesNode material builds its graph", meshGraph != null);
            for (var variant : Arrays.asList(null, PhotonPipelines.InstancedVariant.TILE,
                    PhotonPipelines.InstancedVariant.MODEL, PhotonPipelines.InstancedVariant.MODEL_VAT)) {
                linkCheck(ctx, "MeshAttributesNode links " + variantName(variant, false), meshGraph, variant, false);
            }

            // Compile the UVAnimationNode graph, and link it across CPU-records/GPU variants
            var uvCompiler = new PhotonShaderCompiler(buildUvBlendGraph());
            var uvCompiled = uvCompiler.compile();
            ctx.check("UVAnimationNode graph compiled without errors", !uvCompiled.hasStageErrors(),
                    "ok", uvCompiled.stageErrors());
            ctx.check("UVAnimationNode marks uv channels used", uvCompiler.getUsedChannelMask() != 0L,
                    "non-zero", uvCompiler.getUsedChannelMask());
            var uvGraph = graphOf(new MaterialSetting(new ShaderGraphMaterial(new FilePath(ctx.<File>get("uvBlendFile")))));
            ctx.require("the UVAnimationNode material builds its graph", uvGraph != null);
            for (var variant : Arrays.asList(null, PhotonPipelines.InstancedVariant.TILE,
                    PhotonPipelines.InstancedVariant.MODEL, PhotonPipelines.InstancedVariant.MODEL_VAT)) {
                linkCheck(ctx, "UVAnimationNode links " + variantName(variant, true), uvGraph, variant, true);
            }

            // MaterialRequirements flags GPU instancing when MeshAttributesNode is used
            var matSetting = new MaterialSetting(meshAttrMat);
            boolean needsGpu = MaterialRequirements.needsInstancing(List.of(matSetting), true, false);
            ctx.check("MaterialRequirements leaves MeshAttributesNode on the CPU path (it reads defaults there)",
                    !needsGpu, false, needsGpu);
        })

        // ---- 2. Programmatic Runtime Checks (3A, 3B, 3C) ------------------------------------
        .step("3A+3B+3C Runtime: Sorting transitivity, ParticleSorter, MultiMesh, UVAnimation", ctx -> {
            // 3A: the n^3 strict-weak-order check of the bucket order is PhotonDrawOrderTest#theOrderIsAStrictWeakOrder

            // 3A: ParticleSorter all 7 modes on live TileParticles
            var sortEmitter = new ParticleEmitter();
            sortEmitter.setLevel(ctx.mc().level);
            sortEmitter.config.setStartSpeed(NumberFunction.constant(0));
            sortEmitter.config.setStartLifetime(NumberFunction.constant(200));
            sortEmitter.config.shape.setShape(new Dot());
            sortEmitter.config.emission.setEmissionRate(NumberFunction.constant(0));
            sortEmitter.reset();
            sortEmitter.emit(1);
            sortEmitter.tick();
            var oldP = firstTile(sortEmitter);
            oldP.setSimPos(0f, 0f, 3f, true);
            oldP.setAge(50f);
            sortEmitter.emit(1);
            sortEmitter.tick();
            var youngP = lastTile(sortEmitter);
            youngP.setSimPos(0f, 0f, 10f, true);
            youngP.setAge(5f);

            var cam = ctx.mc().gameRenderer.mainCamera();
            var sorter = new ParticleSorter();
            var list = List.<IParticle>of(oldP, youngP);
            sorter.sort(list, RendererSetting.SortMode.OLDEST_IN_FRONT, cam, 0f, false);
            ctx.check("OLDEST_IN_FRONT draws youngest first, oldest last (on top)",
                    sorter.get(0) == youngP && sorter.get(1) == oldP, "young->old",
                    sorter.get(0).getAge() + "->" + sorter.get(1).getAge());
            sorter.sort(list, RendererSetting.SortMode.YOUNGEST_IN_FRONT, cam, 0f, false);
            ctx.check("YOUNGEST_IN_FRONT draws oldest first, youngest last (on top)",
                    sorter.get(0) == oldP && sorter.get(1) == youngP, "old->young",
                    sorter.get(0).getAge() + "->" + sorter.get(1).getAge());
            sorter.releaseReferences();

            // 3B: ParticleRendererSetting.Runtime effectiveEquals/hasOverride/clear
            var rCfg = new ParticleConfig();
            var rt1 = rCfg.renderer.createRuntime();
            var rt2 = rCfg.renderer.createRuntime();
            rt1.sortingLayer.set(3);
            rt1.sortingFudge.set(2.5f);
            rt1.pivot.set(new Vector3f(0, 0.5f, 0));
            rt1.maxParticleSize.set(0.2f);
            rt1.cameraVelocityScale.set(1.0f);
            rt1.freeformStretching.set(true);
            rt1.rotateWithStretchDirection.set(true);
            rt1.normalizeModelPivot.set(true);
            ctx.check("ParticleRendererSetting.Runtime detects new overrides",
                    rt1.hasOverride() && !rt1.effectiveEquals(rt2), true, rt1.hasOverride());
            rt1.clear();
            ctx.check("ParticleRendererSetting.Runtime clears cleanly",
                    !rt1.hasOverride() && rt1.effectiveEquals(rt2), true, rt1.effectiveEquals(rt2));

            // 3C: UVAnimationSetting (Custom row, MeshIndex row, Sprites, FPS, Speed, applyToUV0..3)
            var uvCfg = new UVAnimationSetting();
            uvCfg.setEnable(true);
            uvCfg.setTiles(new Vector2i(4, 3));
            uvCfg.setAnimation(UVAnimationSetting.Animation.SingleRow);
            uvCfg.setRowMode(UVAnimationSetting.RowMode.Custom);
            uvCfg.setRowIndex(2);
            uvCfg.setFrameOverTime(NumberFunction.constant(1.25f));
            var fCustom = uvCfg.evaluateFrame(oldP, 0f);
            ctx.check("UVAnimation Custom row 2 col 1 blend 0.25",
                    Math.abs(fCustom.u0() - 0.25f) < 1e-4f && Math.abs(fCustom.v0() - 2f / 3f) < 1e-4f
                            && Math.abs(fCustom.nextU0() - 0.50f) < 1e-4f && Math.abs(fCustom.blend() - 0.25f) < 1e-4f,
                    "u0=0.25,v0=0.667,nextU0=0.5,blend=0.25", fCustom);

            uvCfg.setTimeMode(UVAnimationSetting.TimeMode.FPS);
            uvCfg.setFps(10f);
            // oldP age = 50 ticks = 2.5s -> 25 frames on 4-col row -> col 1 (25 % 4 = 1)
            var fFps = uvCfg.evaluateFrame(oldP, 0f);
            ctx.check("UVAnimation FPS time mode advances by age*fps",
                    Math.abs(fFps.u0() - 0.25f) < 1e-4f, 0.25f, fFps.u0());

            uvCfg.setTimeMode(UVAnimationSetting.TimeMode.Speed);
            uvCfg.setSpeedRange(Range.of(0f, 10f));
            oldP.setInternalVelocity(new Vector3f(0.25f, 0f, 0f)); // 0.25 * 20 = 5 blocks/s -> norm 0.5 -> frame 1.5
            var fSpeed = uvCfg.evaluateFrame(oldP, 0f);
            ctx.check("UVAnimation Speed time mode maps speedRange to frame & blend",
                    Math.abs(fSpeed.u0() - 0.25f) < 1e-4f && Math.abs(fSpeed.blend() - 0.5f) < 1e-4f,
                    "u0=0.25,blend=0.5", fSpeed);

            uvCfg.setMode(UVAnimationSetting.Mode.Sprites);
            uvCfg.setTimeMode(UVAnimationSetting.TimeMode.Lifetime);
            uvCfg.getSprites().add(new UVAnimationSetting.SpriteRect(0f, 0f, 0.5f, 0.5f));
            uvCfg.getSprites().add(new UVAnimationSetting.SpriteRect(0.5f, 0.5f, 1f, 1f));
            uvCfg.setFrameOverTime(NumberFunction.constant(1.5f));
            var fSprite = uvCfg.evaluateFrame(oldP, 0f);
            ctx.check("UVAnimation Sprites mode selects rect and wraps next rect",
                    Math.abs(fSprite.u0() - 0.5f) < 1e-4f && Math.abs(fSprite.nextU0()) < 1e-4f
                            && Math.abs(fSprite.blend() - 0.5f) < 1e-4f,
                    "u0=0.5,nextU0=0,blend=0.5", fSprite);
        })

        // ---- 3. REAL IN-WORLD 3D RENDER SCENE 1: 3A Oldest vs Youngest In Front ---------------
        .step("Render 3A-1: aim skyward and spawn Oldest-In-Front (left) vs Youngest-In-Front (right)", ctx -> {
            stopAllExecutors();
            aimSkyward(ctx, 0f);
            var basis = cameraBasis(ctx);

            var fx = new FX();
            var leftOldest = makeSortingPairEmitter(RendererSetting.SortMode.OLDEST_IN_FRONT);
            leftOldest.transform().position(toLocalOffset(basis, -1.6f, 0f, 6.0f));
            var rightYoungest = makeSortingPairEmitter(RendererSetting.SortMode.YOUNGEST_IN_FRONT);
            rightYoungest.transform().position(toLocalOffset(basis, 1.6f, 0f, 6.0f));
            fx.getFxData().objects().addAll(List.of(leftOldest, rightYoungest));

            startAtCameraOrigin(ctx, fx);
        })
        .ticks(8)
        .frames(3)
        .screenshot("render_3a_sorting_oldest_vs_youngest")
        .step("Verify 3A-1 rendered pixels: left overlap is RED on top, right overlap is BLUE on top", ctx -> {
            var img = ScreenshotCompare.load(ctx, "render_3a_sorting_oldest_vs_youngest");
            ctx.require("loaded render_3a_sorting_oldest_vs_youngest", img != null);
            var whole = img.whole();
            int w = whole.right(), h = whole.bottom();
            // Sample left half center vs right half center
            var leftRegion = new ScreenshotCompare.Region((int) (w * 0.25), (int) (h * 0.42), (int) (w * 0.40), (int) (h * 0.58));
            var rightRegion = new ScreenshotCompare.Region((int) (w * 0.60), (int) (h * 0.42), (int) (w * 0.75), (int) (h * 0.58));
            double[] leftMean = img.mean(leftRegion);
            double[] rightMean = img.mean(rightRegion);
            ctx.check("3A-1 left (OLDEST_IN_FRONT) has stronger RED than right",
                    leftMean[0] > rightMean[0] + 20.0,
                    "leftR > rightR + 20",
                    "leftRGB=(%.1f,%.1f,%.1f) rightRGB=(%.1f,%.1f,%.1f)"
                            .formatted(leftMean[0], leftMean[1], leftMean[2], rightMean[0], rightMean[1], rightMean[2]));
            ctx.check("3A-1 right (YOUNGEST_IN_FRONT) has stronger BLUE than left",
                    rightMean[2] > leftMean[2] + 20.0,
                    "rightB > leftB + 20",
                    "leftRGB=(%.1f,%.1f,%.1f) rightRGB=(%.1f,%.1f,%.1f)"
                            .formatted(leftMean[0], leftMean[1], leftMean[2], rightMean[0], rightMean[1], rightMean[2]));
        })

        // ---- 4. REAL IN-WORLD 3D RENDER SCENE 2: 3A SortingGroups + SortingFudge --------------
        .step("Render 3A-2: spawn SortingGroup layers (left) and SortingFudge distance override (right)", ctx -> {
            stopAllExecutors();
            aimSkyward(ctx, 0f);
            var basis = cameraBasis(ctx);

            var fx = new FX();
            // Left: GroupLow (layer=0, child RED order=+100) vs GroupHigh (layer=1, child GREEN order=-100)
            var gLow = new SortingGroupObject();
            gLow.setSortingLayer(0);
            gLow.transform().position(toLocalOffset(basis, -1.6f, 0f, 6.0f));
            var redInLow = makeSolidQuadEmitter(0xFFFF2020, 1.0f);
            redInLow.config.renderer.setOrderInLayer(100);
            redInLow.transform().parent(gLow.transform());
            redInLow.transform().localPosition(new Vector3f(-0.22f, 0f, 0f));

            var gHigh = new SortingGroupObject();
            gHigh.setSortingLayer(1);
            gHigh.transform().position(toLocalOffset(basis, -1.6f, 0f, 6.0f));
            var greenInHigh = makeSolidQuadEmitter(0xFF20FF30, 1.0f);
            greenInHigh.config.renderer.setOrderInLayer(-100);
            greenInHigh.transform().parent(gHigh.transform());
            greenInHigh.transform().localPosition(new Vector3f(0.22f, 0f, 0f));

            // Right: Closer MAGENTA (dist 5.5, fudge +10) vs Farther CYAN (dist 6.5, fudge -10) with sortByDistance=true
            var nearMagenta = makeSolidQuadEmitter(0xFFFF20E0, 1.0f);
            nearMagenta.config.renderer.setSortByDistance(true);
            nearMagenta.config.renderer.setSortingFudge(10f);
            nearMagenta.transform().position(toLocalOffset(basis, 1.4f, 0f, 5.5f));

            var farCyan = makeSolidQuadEmitter(0xFF20F0FF, 1.0f);
            farCyan.config.renderer.setSortByDistance(true);
            farCyan.config.renderer.setSortingFudge(-10f);
            farCyan.transform().position(toLocalOffset(basis, 1.8f, 0f, 6.5f));

            fx.getFxData().objects().addAll(List.of(gLow, redInLow, gHigh, greenInHigh, nearMagenta, farCyan));
            startAtCameraOrigin(ctx, fx);
        })
        .ticks(4)
        .frames(3)
        .screenshot("render_3a_sorting_groups_and_fudge")

        // ---- 5. REAL IN-WORLD 3D RENDER SCENE 3: 3A CameraAnchor zero-lag lock ----------------
        .step("Render 3A-3: spawn gold quad under CameraAnchor at yaw 0", ctx -> {
            stopAllExecutors();
            aimSkyward(ctx, 0f);
            var fx = new FX();
            var anchor = new CameraAnchorObject();
            anchor.setFollowPosition(true);
            anchor.setFollowRotation(true);
            anchor.setPositionOffset(new Vector3f(0f, 0f, -4.5f));
            var gold = makeSolidQuadEmitter(0xFFFFD820, 0.85f);
            gold.transform().parent(anchor.transform());
            fx.getFxData().objects().addAll(List.of(anchor, gold));
            startAtCameraOrigin(ctx, fx);
        })
        .ticks(3)
        .frames(3)
        .screenshot("render_3a_camera_anchor_yaw0")
        .step("Render 3A-3b: turn camera +90 deg yaw and verify CameraAnchor stays locked dead-center", ctx -> {
            aimSkyward(ctx, 90f);
        })
        .frames(3)
        .screenshot("render_3a_camera_anchor_yaw90")
        .step("Verify 3A-3 CameraAnchor rendered gold quad dead-center at both yaw 0 and yaw 90", ctx -> {
            for (String shot : List.of("render_3a_camera_anchor_yaw0", "render_3a_camera_anchor_yaw90")) {
                var img = ScreenshotCompare.load(ctx, shot);
                ctx.require("loaded " + shot, img != null);
                var center = img.middle(0.16);
                double[] rgb = img.mean(center);
                ctx.check(shot + " shows bright gold quad in center",
                        rgb[0] > 180.0 && rgb[1] > 150.0 && rgb[2] < 120.0,
                        "R>180,G>150,B<120",
                        "RGB=(%.1f,%.1f,%.1f)".formatted(rgb[0], rgb[1], rgb[2]));
            }
        })

        // ---- 6. REAL IN-WORLD 3D RENDER SCENE 4: 3B Pivot + MaxSize + StretchedBillboard ------
        .step("Render 3B-1: Pivot (left), MaxParticleSize clamp (center), StretchedBillboard (right)", ctx -> {
            stopAllExecutors();
            aimSkyward(ctx, 0f);
            var basis = cameraBasis(ctx);
            var fx = new FX();

            // Left: White origin marker + Cyan quad with pivot=(0, 0.5, 0) shifted upward
            var pivotMarker = makeSolidQuadEmitter(0xFFFFFFFF, 0.20f);
            pivotMarker.config.renderer.setOrderInLayer(10);
            pivotMarker.transform().position(toLocalOffset(basis, -2.0f, -0.3f, 6.0f));

            var pivotedCyan = makeSolidQuadEmitter(0xFF18E8FF, 0.65f);
            pivotedCyan.config.renderer.setPivot(new Vector3f(0f, 0.5f, 0f));
            pivotedCyan.config.renderer.setOrderInLayer(5);
            pivotedCyan.transform().position(toLocalOffset(basis, -2.0f, -0.3f, 6.0f));

            // Center: Giant 6.0-block yellow billboard clamped to maxParticleSize = 0.09
            var clampedYellow = makeSolidQuadEmitter(0xFFFFEE20, 6.0f);
            clampedYellow.config.renderer.setMaxParticleSize(0.09f);
            clampedYellow.transform().position(toLocalOffset(basis, 0f, 0f, 6.0f));

            // Right: Orange StretchedBillboard burst shooting radially with visible velocity elongation
            var stretched = new ParticleEmitter();
            stretched.config.setLooping(true);
            stretched.config.setDuration(100);
            stretched.config.setStartLifetime(NumberFunction.constant(60));
            stretched.config.setStartSpeed(NumberFunction.constant(3.0f));
            stretched.config.setStartSize(new NumberFunction3(0.20, 0.20, 0.20));
            stretched.config.setStartColor(NumberFunction.color(0xFFFF7A10));
            stretched.config.setMaxParticles(32);
            var cone = new Cone();
            cone.setRadius(0.15f);
            cone.setAngle(65f);
            stretched.config.shape.setShape(cone);
            stretched.config.emission.setEmissionRate(NumberFunction.constant(0));
            var burst = new EmissionSetting.Burst();
            burst.time = 0;
            burst.setCount(NumberFunction.constant(14));
            burst.cycles = 1;
            stretched.config.emission.getBursts().add(burst);
            stretched.config.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
            stretched.config.renderer.setLengthScale(3.0f);
            stretched.config.renderer.setVelocityScale(2.0f);
            stretched.config.renderer.setUseGPUInstance(true);
            stretched.config.renderer.getMaterials().clear();
            stretched.config.renderer.getMaterials().add(unlitSolidMaterial(true));
            stretched.transform().position(toLocalOffset(basis, 2.0f, -0.5f, 6.5f));

            fx.getFxData().objects().addAll(List.of(pivotMarker, pivotedCyan, clampedYellow, stretched));
            startAtCameraOrigin(ctx, fx);
        })
        .ticks(6)
        .frames(3)
        .screenshot("render_3b_pivot_maxsize_stretched")

        // ---- 7. REAL IN-WORLD 3D RENDER SCENE 5: 3B MultiMesh + MeshAttributesNode COLOR_0 ----
        .step("Render 3B-2: GPU MultiMesh pool (left) + MeshAttributesNode vertexColor gradient (right)", ctx -> {
            stopAllExecutors();
            aimSkyward(ctx, 0f);
            var basis = cameraBasis(ctx);
            var fx = new FX();

            // Left: MultiMeshModelSource mixing tall vertical pillars and wide horizontal slabs in one GPU emitter
            var pillar = buildBoxMesh(0.22f, 0.85f, 0.22f);
            var slab = buildBoxMesh(0.85f, 0.20f, 0.22f);
            var multi = new MultiMeshModelSource();
            multi.getEntries().clear();
            multi.getEntries().add(new MultiMeshModelSource.Entry(staticMeshSource(pillar), 1f));
            multi.getEntries().add(new MultiMeshModelSource.Entry(staticMeshSource(slab), 1f));

            var multiEmitter = new ParticleEmitter();
            multiEmitter.config.setLooping(true);
            multiEmitter.config.setDuration(200);
            multiEmitter.config.setStartLifetime(NumberFunction.constant(200));
            multiEmitter.config.setStartSpeed(NumberFunction.constant(0));
            multiEmitter.config.setStartSize(new NumberFunction3(0.7f, 0.7f, 0.7f));
            multiEmitter.config.setStartColor(NumberFunction.color(0xFF40D0FF));
            multiEmitter.config.setMaxParticles(16);
            multiEmitter.config.setAutoRandomSeed(false);
            multiEmitter.config.setRandomSeed(12345L);
            var box = new com.lowdragmc.photon.client.gameobject.emitter.data.shape.Box();
            multiEmitter.config.shape.setShape(box);
            multiEmitter.config.shape.setScale(new NumberFunction3(2.2f, 1.8f, 0.2f));
            multiEmitter.config.emission.setEmissionRate(NumberFunction.constant(0));
            var mBurst = new EmissionSetting.Burst();
            mBurst.time = 0;
            mBurst.setCount(NumberFunction.constant(10));
            mBurst.cycles = 1;
            multiEmitter.config.emission.getBursts().add(mBurst);
            multiEmitter.config.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
            multiEmitter.config.renderer.setModel(new MeshData(multi));
            multiEmitter.config.renderer.setUseGPUInstance(true);
            multiEmitter.config.renderer.setFacingMode(FacingMode.FACING_CAMERA);
            multiEmitter.config.renderer.getMaterials().clear();
            multiEmitter.config.renderer.getMaterials().add(
                    new MaterialSetting(new TextureMaterial(KilaTextures.WHITE)).setDepthMask(true).setCull(false));
            multiEmitter.transform().position(toLocalOffset(basis, -1.7f, 0f, 6.2f));

            // Right: GPU-instanced Model with per-vertex COLOR_0 rendered via MeshAttributesNode ShaderGraph
            var colorQuadMesh = buildVertexColorQuadMesh();
            var vcEmitter = new ParticleEmitter();
            vcEmitter.setName("p3_vertex_colour");
            vcEmitter.config.setLooping(true);
            vcEmitter.config.setDuration(200);
            vcEmitter.config.setStartLifetime(NumberFunction.constant(200));
            vcEmitter.config.setStartSpeed(NumberFunction.constant(0));
            vcEmitter.config.setStartSize(new NumberFunction3(1.5f, 1.5f, 1.5f));
            vcEmitter.config.setMaxParticles(1);
            vcEmitter.config.shape.setShape(new Dot());
            vcEmitter.config.emission.setEmissionRate(NumberFunction.constant(0));
            var vcBurst = new EmissionSetting.Burst();
            vcBurst.time = 0;
            vcBurst.setCount(NumberFunction.constant(1));
            vcBurst.cycles = 1;
            vcEmitter.config.emission.getBursts().add(vcBurst);
            vcEmitter.config.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
            vcEmitter.config.renderer.setModel(new MeshData(staticMeshSource(colorQuadMesh)));
            vcEmitter.config.renderer.setUseGPUInstance(true);
            vcEmitter.config.renderer.setFacingMode(FacingMode.FACING_CAMERA);
            vcEmitter.config.renderer.getMaterials().clear();
            var vcMat = new ShaderGraphMaterial(new FilePath(ctx.<File>get("meshAttrFile")));
            vcEmitter.config.renderer.getMaterials().add(new MaterialSetting(vcMat).setDepthMask(true).setCull(false));
            vcEmitter.transform().position(toLocalOffset(basis, 1.7f, 0f, 6.0f));

            fx.getFxData().objects().addAll(List.of(multiEmitter, vcEmitter));
            startAtCameraOrigin(ctx, fx);
            ctx.put("vcEmitter", vcEmitter);
        })
        .ticks(4)
        .frames(4)
        .screenshot("render_3b_multimesh_and_vertex_color")
        .step("Verify 3B-2 MeshAttributesNode rendered distinct RGBY gradient corners on screen",
                ctx -> checkVertexColourCorners(ctx, "render_3b_multimesh_and_vertex_color"))
        // 1.21 rebuilt the static geometry when a sub-pass (mask, wireframe) asked for a layout without mesh
        // attributes. On 26.1 the mesh attributes are a texel buffer of their own beside the model buffers, so every
        // pass draws the same buffers: switching both sub-passes on and off three times must leave them untouched
        .step("3B-2: the vertex-colour model's buffers are built once", ctx -> {
            var buffers = vcBuffers(ctx);
            ctx.require("3B-2 the vertex-colour model was built", buffers != null && buffers.vertices() != null);
            ctx.check("3B-2 the model carries its own mesh attributes", buffers.hasMeshAttributes(), true, false);
            ctx.put("vcVertices", buffers.vertices());
            ctx.put("vcAttributes", ctx.<Object>getField(buffers, "meshAttributes"));
        })
        .step("3B-2: a mesh posed again within a frame keeps the pose a view already drew", ctx -> {
            var box = buildBoxMesh(1, 1, 1);
            var buffers = new TileParticleRenderer.ModelBuffers();
            ctx.put("poseBox", box);
            ctx.put("poseBuffers", buffers);
            var first = buildPose(buffers, pose(box, 1));
            var second = buildPose(buffers, pose(box, 2));
            ctx.require("3B-2 both poses were built", first != null && second != null);
            ctx.check("3B-2 the second pose goes to a buffer of its own", first != second, "two buffers", "one");
            ctx.check("3B-2 the first stays open until the frame ends", !first.isClosed(), "open", "closed");
            ctx.put("poseVertices", second);
        })
        .frames(2)
        .step("3B-2: a later frame's pose is written in place", ctx -> {
            TileParticleRenderer.ModelBuffers buffers = ctx.get("poseBuffers");
            GpuBuffer second = ctx.get("poseVertices");
            var third = buildPose(buffers, pose(ctx.get("poseBox"), 3));
            ctx.check("3B-2 the same buffer, rewritten", third == second && !third.isClosed(), "the same buffer",
                    third == second ? "closed" : "another");
            invokeModelBuffers(buffers, "close");
        })
        .step("3B-2: mask and wireframe sub-passes on", ctx -> subPasses(ctx, true))
        .frames(3)
        .screenshot("render_3b_mask_view")
        .step("3B-2: both sub-passes drew the model; off", ctx -> {
            checkSubPassesDrew(ctx, "render_3b_mask_view");
            subPasses(ctx, false);
        })
        .frames(3)
        .step("3B-2: sub-passes on a second time", ctx -> subPasses(ctx, true))
        .frames(3)
        .step("3B-2: off", ctx -> subPasses(ctx, false))
        .frames(3)
        .step("3B-2: sub-passes on a third time", ctx -> subPasses(ctx, true))
        .frames(3)
        .step("3B-2: off for good", ctx -> subPasses(ctx, false))
        .frames(4)
        .screenshot("render_3b_vertex_color_after_sub_passes")
        .step("Verify 3B-2 still draws its vertex colours, from the same buffers", ctx -> {
            checkVertexColourCorners(ctx, "render_3b_vertex_color_after_sub_passes");
            var buffers = vcBuffers(ctx);
            ctx.require("3B-2 the vertex-colour model is still built", buffers != null);
            ctx.check("3B-2 the sub-passes kept the model vertices", buffers.vertices() == ctx.get("vcVertices"),
                    "same buffer", "rebuilt");
            ctx.check("3B-2 the sub-passes kept the mesh attributes",
                    ctx.<Object>getField(buffers, "meshAttributes") == ctx.get("vcAttributes"), "same buffer", "rebuilt");
        })

        // ---- 8. REAL IN-WORLD 3D RENDER SCENE 6: 3C Model UVAnimation + UVAnimationNode Blend -
        .step("Render 3C-1: GPU Model UVAnimation 2x2 quadrants (top) + UVAnimationNode frame blend (bottom)", ctx -> {
            stopAllExecutors();
            aimSkyward(ctx, 0f);
            var basis = cameraBasis(ctx);
            var fx = new FX();

            var unitQuad = buildUnitQuadMesh();
            // Top row: 4 GPU-instanced Model particles at frames 0, 1, 2, 3 -> Red, Green, Blue, Yellow!
            for (int f = 0; f < 4; f++) {
                var m = new ParticleEmitter();
                m.config.setLooping(true);
                m.config.setDuration(200);
                m.config.setStartLifetime(NumberFunction.constant(200));
                m.config.setStartSpeed(NumberFunction.constant(0));
                m.config.setStartSize(new NumberFunction3(0.85f, 0.85f, 0.85f));
                m.config.setMaxParticles(1);
                m.config.shape.setShape(new Dot());
                m.config.emission.setEmissionRate(NumberFunction.constant(0));
                var b = new EmissionSetting.Burst();
                b.time = 0;
                b.setCount(NumberFunction.constant(1));
                b.cycles = 1;
                m.config.emission.getBursts().add(b);
                m.config.uvAnimation.setEnable(true);
                m.config.uvAnimation.setTiles(new Vector2i(2, 2));
                m.config.uvAnimation.setStartFrame(NumberFunction.constant(f));
                m.config.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
                m.config.renderer.setModel(new MeshData(staticMeshSource(unitQuad)));
                m.config.renderer.setUseGPUInstance(true);
                m.config.renderer.setFacingMode(FacingMode.FACING_CAMERA);
                m.config.renderer.getMaterials().clear();
                m.config.renderer.getMaterials().add(
                        new MaterialSetting(new TextureMaterial(QUADRANT_TEX)).setDepthMask(true).setCull(false));
                m.transform().position(toLocalOffset(basis, -1.8f + f * 1.2f, 0.9f, 6.2f));
                fx.getFxData().objects().add(m);
            }

            // Bottom row: 3 GPU Billboard particles using UVAnimationNode frame blend (0.0=Red, 0.5=Red+Green mix, 1.0=Green)
            float[] blendFrames = {0.0f, 0.5f, 1.0f};
            for (int i = 0; i < 3; i++) {
                var e = new ParticleEmitter();
                e.config.setLooping(true);
                e.config.setDuration(200);
                e.config.setStartLifetime(NumberFunction.constant(200));
                e.config.setStartSpeed(NumberFunction.constant(0));
                e.config.setStartSize(new NumberFunction3(0.55f, 0.55f, 0.55f));
                e.config.setMaxParticles(1);
                e.config.shape.setShape(new Dot());
                e.config.emission.setEmissionRate(NumberFunction.constant(0));
                var b = new EmissionSetting.Burst();
                b.time = 0;
                b.setCount(NumberFunction.constant(1));
                b.cycles = 1;
                e.config.emission.getBursts().add(b);
                e.config.uvAnimation.setEnable(true);
                e.config.uvAnimation.setTiles(new Vector2i(2, 2));
                e.config.uvAnimation.setStartFrame(NumberFunction.constant(blendFrames[i]));
                e.config.renderer.setUseGPUInstance(true);
                e.config.renderer.getMaterials().clear();
                var blendMat = new ShaderGraphMaterial(new FilePath(ctx.<File>get("uvBlendFile")));
                e.config.renderer.getMaterials().add(new MaterialSetting(blendMat).setDepthMask(true).setCull(false));
                e.transform().position(toLocalOffset(basis, -1.2f + i * 1.2f, -0.8f, 6.2f));
                fx.getFxData().objects().add(e);
            }

            startAtCameraOrigin(ctx, fx);
        })
        .ticks(4)
        .frames(4)
        .screenshot("render_3c_model_uv_and_frame_blend")
        .step("Verify 3C-1 top row (Model UVAnimation 4 quadrants) and bottom row (Red, blended 0.5, Green)", ctx -> {
            var img = ScreenshotCompare.load(ctx, "render_3c_model_uv_and_frame_blend");
            ctx.require("loaded render_3c_model_uv_and_frame_blend", img != null);
            var whole = img.whole();
            int w = whole.right(), h = whole.bottom();
            // Top row: 4 GPU Model UVAnimation quadrants (Red, Green, Blue, Yellow)
            var top0 = new ScreenshotCompare.Region((int) (w * 0.36), (int) (h * 0.36), (int) (w * 0.40), (int) (h * 0.42));
            var top1 = new ScreenshotCompare.Region((int) (w * 0.44), (int) (h * 0.36), (int) (w * 0.48), (int) (h * 0.42));
            var top2 = new ScreenshotCompare.Region((int) (w * 0.52), (int) (h * 0.36), (int) (w * 0.56), (int) (h * 0.42));
            var top3 = new ScreenshotCompare.Region((int) (w * 0.60), (int) (h * 0.36), (int) (w * 0.64), (int) (h * 0.42));
            double[] t0 = img.mean(top0), t1 = img.mean(top1), t2 = img.mean(top2), t3 = img.mean(top3);
            ctx.check("3C-1 Model UV frame 0 is Red", t0[0] > 180 && t0[1] < 80, "R>180,G<80",
                    "RGB=(%.1f,%.1f,%.1f)".formatted(t0[0], t0[1], t0[2]));
            ctx.check("3C-1 Model UV frame 1 is Green", t1[1] > 180 && t1[0] < 80, "G>180,R<80",
                    "RGB=(%.1f,%.1f,%.1f)".formatted(t1[0], t1[1], t1[2]));
            ctx.check("3C-1 Model UV frame 2 is Blue", t2[2] > 180 && t2[0] < 80, "B>180,R<80",
                    "RGB=(%.1f,%.1f,%.1f)".formatted(t2[0], t2[1], t2[2]));
            ctx.check("3C-1 Model UV frame 3 is Yellow", t3[0] > 180 && t3[1] > 180 && t3[2] < 80, "R>180,G>180,B<80",
                    "RGB=(%.1f,%.1f,%.1f)".formatted(t3[0], t3[1], t3[2]));

            // Bottom row: 3 UVAnimationNode frame-blend particles (0.0=Red, 0.5=Olive mix, 1.0=Green)
            var botLeft = new ScreenshotCompare.Region((int) (w * 0.40), (int) (h * 0.55), (int) (w * 0.44), (int) (h * 0.63));
            var botMid = new ScreenshotCompare.Region((int) (w * 0.48), (int) (h * 0.55), (int) (w * 0.52), (int) (h * 0.63));
            var botRight = new ScreenshotCompare.Region((int) (w * 0.56), (int) (h * 0.55), (int) (w * 0.60), (int) (h * 0.63));
            double[] l = img.mean(botLeft);
            double[] m = img.mean(botMid);
            double[] r = img.mean(botRight);
            ctx.check("3C-1 frame 0.0 is predominantly Red",
                    l[0] > 170 && l[1] < 90, "R>170,G<90",
                    "RGB=(%.1f,%.1f,%.1f)".formatted(l[0], l[1], l[2]));
            ctx.check("3C-1 frame 0.5 blends Red and Green smoothly (both R and G > 85, B < 90)",
                    m[0] > 85 && m[1] > 85 && m[2] < 90, "R>85,G>85,B<90",
                    "RGB=(%.1f,%.1f,%.1f)".formatted(m[0], m[1], m[2]));
            ctx.check("3C-1 frame 1.0 is predominantly Green",
                    r[1] > 170 && r[0] < 90, "G>170,R<90",
                    "RGB=(%.1f,%.1f,%.1f)".formatted(r[0], r[1], r[2]));
        })

        // ---- 9. REAL IN-WORLD 3D RENDER SCENE 7: 3C VAT Custom Phase (Custom1.x) --------------
        .step("Render 3C-2: VAT PhaseSource.Custom driven by Custom1.x (0.0 vs 0.5) on fox.glb", ctx -> {
            stopAllExecutors();
            var foxBytes = AnimatedGltfRenderScenario.readFixture();
            if (foxBytes == null) {
                ctx.log("fox.glb fixture not found; skipping VAT Custom render");
                return;
            }
            var target = new File(LDLib2.getAssetsDir(), "photon/models/uitest_phase3_fox.glb");
            try {
                Files.createDirectories(target.getParentFile().toPath());
                Files.write(target.toPath(), foxBytes);
                tempFiles.add(target);
            } catch (IOException e) {
                throw new IllegalStateException("failed to stage fox.glb", e);
            }

            aimSkyward(ctx, 0f);
            var basis = cameraBasis(ctx);
            var fx = new FX();
            fx.getFxData().objects().add(makeVatCustomFoxEmitter(0.0f, toLocalOffset(basis, -1.6f, -0.3f, 6.5f)));
            fx.getFxData().objects().add(makeVatCustomFoxEmitter(0.5f, toLocalOffset(basis, 1.6f, -0.3f, 6.5f)));
            startAtCameraOrigin(ctx, fx);
        })
        .ticks(4)
        .frames(4)
        .screenshot("render_3c_vat_custom_phase")
        .step("Stop live world effects before opening FXEditor UI checks", ctx -> stopAllExecutors())

        // ---- 10. FXEditor Inspector UI Checks & EN/ZH Screenshots -----------------------------
        .openModularUI("photon editor", ctx -> new ModularUI(UI.of(
                        EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                .shouldCloseOnEsc(false)
                .shouldCloseOnKeyInventory(false))
        .awaitScreen(ModularUIScreen.class)
        .awaitModularUI()
        .waitUntil("editor laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
        .frames(3)
        .step("Load Phase 3 showcase FX in FXEditor (SortingGroup, CameraAnchor, Stretched, UVAnimation)", ctx -> {
            var project = new FXProject();

            var group = new SortingGroupObject();
            group.setName("MainSortingGroup");
            group.setSortingLayer(1);
            group.setOrderInLayer(5);

            var anchor = new CameraAnchorObject();
            anchor.setName("HudCameraAnchor");
            anchor.setPositionOffset(new Vector3f(0f, 0f, -3f));
            // an object without a living child leaves the scene: the anchor stays for what it carries
            var hud = new ParticleEmitter();
            hud.setName("HudEmitter");
            hud.transform().parent(anchor.transform());

            var emitter = new ParticleEmitter();
            emitter.setName("Phase3RendererEmitter");
            emitter.transform().parent(group.transform());
            emitter.config.renderer.setSortingLayer(1);
            emitter.config.renderer.setOrderInLayer(10);
            emitter.config.renderer.setSortingFudge(0.5f);
            emitter.config.renderer.setSortByDistance(true);
            emitter.config.renderer.setVertexSortingMode(RendererSetting.SortMode.OLDEST_IN_FRONT);
            emitter.config.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
            emitter.config.renderer.setCameraVelocityScale(0.25f);
            emitter.config.renderer.setFreeformStretching(true);
            emitter.config.renderer.setRotateWithStretchDirection(true);
            emitter.config.renderer.setPivot(new Vector3f(0f, 0.5f, 0f));
            emitter.config.renderer.setMaxParticleSize(0.5f);
            emitter.config.uvAnimation.setEnable(true);
            emitter.config.uvAnimation.setTiles(new Vector2i(4, 2));
            emitter.config.uvAnimation.setAnimation(UVAnimationSetting.Animation.SingleRow);
            emitter.config.uvAnimation.setRowMode(UVAnimationSetting.RowMode.Custom);
            emitter.config.uvAnimation.setRowIndex(1);
            emitter.config.uvAnimation.setTimeMode(UVAnimationSetting.TimeMode.FPS);
            emitter.config.uvAnimation.setFps(24f);

            project.getFx().getFxData().objects().addAll(List.of(group, anchor, hud, emitter));
            var editor = editorOf(ctx);
            editor.loadProject(project, null);
            editor.inspectorView.inspect(emitter);
            ctx.put("p3_emitter", emitter);
            ctx.put("p3_group", group);
            ctx.put("p3_anchor", anchor);
        })
        .frames(5)
        .step("EN: expand renderer and verify no clipped checkboxes", ctx -> {
            expandAndScrollTo(ctx, Component.translatable("ParticleConfig.renderer").getString());
        })
        .frames(4)
        .step("EN: check renderer layout", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN Renderer: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
        })
        .screenshot("ui_en_phase3_renderer")
        .step("EN: collapse renderer, expand uvAnimation", ctx -> {
            collapseGroup(ctx, Component.translatable("ParticleConfig.renderer").getString());
            expandAndScrollTo(ctx, Component.translatable("ParticleConfig.uvAnimation").getString());
        })
        .frames(4)
        .step("EN: check uvAnimation layout", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN UVAnimation: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
        })
        .screenshot("ui_en_phase3_uv_anim")
        .step("EN: inspect CameraAnchor and verify it follows the editor camera", ctx -> {
            var anchor = ctx.<CameraAnchorObject>get("p3_anchor");
            editorOf(ctx).inspectorView.inspect(anchor);
            var eye = editorOf(ctx).sceneView.sceneEditor.scene.<WorldSceneRenderer>getRenderer().getEyePos();
            float distance = anchor.transform().position().distance(eye);
            ctx.check("CameraAnchor follows the FXEditor camera (its offset away from the scene's eye)",
                    Math.abs(distance - 3f) < 0.05f, 3f, distance);
        })
        .frames(4)
        .screenshot("ui_en_phase3_camera_anchor")
        .step("Switch language to zh_cn", ctx -> switchLanguage(ctx, "zh_cn"))
        .waitUntil("zh_cn resources loaded", ctx -> ctx.mc().gui.overlay() == null)
        .frames(4)
        .step("ZH: re-inspect Phase 3 emitter", ctx -> {
            editorOf(ctx).inspectorView.inspect(ctx.<ParticleEmitter>get("p3_emitter"));
        })
        .frames(5)
        .step("ZH: expand renderer", ctx -> expandAndScrollTo(ctx, Component.translatable("ParticleConfig.renderer").getString()))
        .frames(4)
        .step("ZH: check renderer layout", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("ZH Renderer: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
        })
        .screenshot("ui_zh_phase3_renderer")
        .step("ZH: collapse renderer, expand uvAnimation", ctx -> {
            collapseGroup(ctx, Component.translatable("ParticleConfig.renderer").getString());
            expandAndScrollTo(ctx, Component.translatable("ParticleConfig.uvAnimation").getString());
        })
        .frames(4)
        .step("ZH: check uvAnimation layout", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("ZH UVAnimation: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
        })
        .screenshot("ui_zh_phase3_uv_anim")

        .teardown("restore English and the field of view, close editor, stop effects, remove temp files", ctx -> {
            LightTestConfig.restore();
            subPasses(ctx, false);
            stopAllExecutors();
            switchLanguage(ctx, "en_us");
            if (ctx.mc().gui.screen() instanceof ModularUIScreen) {
                ctx.mc().gui.setScreen(null);
            }
            for (var file : tempFiles) {
                if (file.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                }
            }
            tempFiles.clear();
            Minecraft.getInstance().getTextureManager().release(QUADRANT_TEX);
        });
    }

    // ---- Camera & World Positioning Helpers ------------------------------------------------

    record CameraBasis(Vec3 eye, Vec3 forward, Vec3 right, Vec3 up) {
    }

    static void aimSkyward(TestContext ctx, float yawDeg) {
        var player = ctx.mc().player;
        ctx.require("client player exists", player != null);
        player.setYRot(yawDeg);
        player.yRotO = yawDeg;
        player.setYHeadRot(yawDeg);
        player.setXRot(-30f);
        player.xRotO = -30f;
    }

    static CameraBasis cameraBasis(TestContext ctx) {
        var player = ctx.mc().player;
        ctx.require("client player exists", player != null);
        Vec3 eye = player.getEyePosition(1f);
        Vec3 fwd = Vec3.directionFromRotation(player.getXRot(), player.getYRot()).normalize();
        Vec3 right = fwd.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 up = right.cross(fwd).normalize();
        return new CameraBasis(eye, fwd, right, up);
    }

    static Vector3f toLocalOffset(CameraBasis basis, float rx, float uy, float fz) {
        Vec3 off = basis.right.scale(rx).add(basis.up.scale(uy)).add(basis.forward.scale(fz));
        return new Vector3f((float) off.x, (float) off.y, (float) off.z);
    }

    private void startAtCameraOrigin(TestContext ctx, FX fx) {
        var player = ctx.mc().player;
        ctx.require("client player exists", player != null);
        Vec3 eye = player.getEyePosition(1f);
        BlockPos bp = BlockPos.containing(eye);
        var exec = new BlockEffectExecutor(fx, player.level(), bp);
        // BlockEffectExecutor places runtime at bp + (0.5, 0.5, 0.5) + offset
        exec.setOffset(eye.x - (bp.getX() + 0.5), eye.y - (bp.getY() + 0.5), eye.z - (bp.getZ() + 0.5));
        exec.setAllowMulti(true);
        exec.start();
        activeExecutors.add(exec);
        ctx.require("FX executor started", exec.getRuntime() != null);
    }

    private void stopAllExecutors() {
        for (var exec : activeExecutors) {
            if (exec.getRuntime() != null) {
                exec.getRuntime().destroy(true);
            }
        }
        activeExecutors.clear();
    }

    // ---- Scene Builders --------------------------------------------------------------------

    static MaterialSetting unlitSolidMaterial(boolean depthMask) {
        var mat = new MaterialSetting(new TextureMaterial(KilaTextures.WHITE));
        mat.setDepthMask(depthMask);
        mat.setCull(false);
        return mat;
    }

    private static ParticleEmitter makeSolidQuadEmitter(int argb, float size) {
        var e = new ParticleEmitter();
        e.config.setLooping(true);
        e.config.setDuration(200);
        e.config.setStartLifetime(NumberFunction.constant(200));
        e.config.setStartSpeed(NumberFunction.constant(0));
        e.config.setStartSize(new NumberFunction3(size, size, size));
        e.config.setStartColor(NumberFunction.color(argb));
        e.config.setMaxParticles(4);
        e.config.shape.setShape(new Dot());
        e.config.emission.setEmissionRate(NumberFunction.constant(0));
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(1));
        burst.cycles = 1;
        e.config.emission.getBursts().add(burst);
        e.config.renderer.setUseGPUInstance(true);
        e.config.renderer.getMaterials().clear();
        e.config.renderer.getMaterials().add(unlitSolidMaterial(false));
        return e;
    }

    /** Spawns one old RED quad at tick 0 and one young BLUE quad at tick 4 overlapping at the same depth. */
    private static ParticleEmitter makeSortingPairEmitter(RendererSetting.SortMode sortMode) {
        var e = new ParticleEmitter();
        e.config.setLooping(false);
        e.config.setDuration(200);
        e.config.setStartLifetime(NumberFunction.constant(200));
        e.config.setStartSpeed(NumberFunction.constant(0));
        e.config.setStartSize(new NumberFunction3(0.95f, 0.95f, 0.95f));
        // Slight lateral drift so both Red (older) and Blue (younger) quads are visible while 80% overlapping
        e.config.velocityOverLifetime.setEnable(true);
        e.config.velocityOverLifetime.setLinear(new NumberFunction3(1.2f, 0f, 0f));
        // Gradient over emitter duration: t=0 -> bright RED, t>=0.016 (tick 4) -> bright BLUE
        var grad = new com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient();
        var gc = grad.getGradientColor();
        gc.getRgbP().clear();
        gc.getRgbP().add(new Vector4f(0.0f, 1.0f, 0.08f, 0.08f));
        gc.getRgbP().add(new Vector4f(0.012f, 1.0f, 0.08f, 0.08f));
        gc.getRgbP().add(new Vector4f(0.016f, 0.08f, 0.25f, 1.0f));
        gc.getRgbP().add(new Vector4f(1.0f, 0.08f, 0.25f, 1.0f));
        gc.getAP().clear();
        gc.getAP().add(new Vector2f(0.0f, 1.0f));
        gc.getAP().add(new Vector2f(1.0f, 1.0f));
        e.config.setStartColor(grad);
        e.config.setMaxParticles(4);
        e.config.shape.setShape(new Dot());
        e.config.emission.setEmissionRate(NumberFunction.constant(0));
        var b0 = new EmissionSetting.Burst();
        b0.time = 0;
        b0.setCount(NumberFunction.constant(1));
        b0.cycles = 1;
        var b1 = new EmissionSetting.Burst();
        b1.time = 4;
        b1.setCount(NumberFunction.constant(1));
        b1.cycles = 1;
        e.config.emission.getBursts().add(b0);
        e.config.emission.getBursts().add(b1);
        e.config.renderer.setVertexSortingMode(sortMode);
        e.config.renderer.setUseGPUInstance(true);
        e.config.renderer.getMaterials().clear();
        e.config.renderer.getMaterials().add(unlitSolidMaterial(false));
        return e;
    }

    static ParticleEmitter makeVatCustomFoxEmitter(float customPhaseValue, Vector3f pos) {
        var e = new ParticleEmitter();
        e.config.setLooping(true);
        e.config.setDuration(200);
        e.config.setStartLifetime(NumberFunction.constant(200));
        e.config.setStartSpeed(NumberFunction.constant(0));
        e.config.setStartSize(new NumberFunction3(0.018, 0.018, 0.018));
        e.config.setMaxParticles(1);
        e.config.shape.setShape(new Dot());
        e.config.emission.setEmissionRate(NumberFunction.constant(0));
        var b = new EmissionSetting.Burst();
        b.time = 0;
        b.setCount(NumberFunction.constant(1));
        b.cycles = 1;
        e.config.emission.getBursts().add(b);

        var src = new AnimatedGltfModelSource(FOX_MODEL);
        src.setPerParticlePhase(true);
        src.setPhaseSource(AnimatedGltfModelSource.PhaseSource.Custom);
        src.setSpeed(1f);
        src.setLoop(true);

        e.config.additionalGPUDataSetting.setEnable(true);
        var stream0 = new CustomData();
        stream0.setChannelCount(1);
        stream0.getChannels().set(0, NumberFunction.constant(customPhaseValue));
        e.config.additionalGPUDataSetting.customDataStreams().add(stream0);

        e.config.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
        e.config.renderer.setModel(new MeshData(src));
        e.config.renderer.setUseGPUInstance(true);
        e.config.renderer.getMaterials().clear();
        e.config.renderer.getMaterials().add(
                new MaterialSetting(new TextureMaterial(Identifier.parse("textures/block/white_concrete.png")))
                        .setDepthMask(true).setCull(true));
        e.transform().position(pos);
        return e;
    }

    // ---- Procedural Meshes, Synthetic Texture, and ShaderGraphs ----------------------------

    /** {@code topology} posed: the same vertices moved by {@code revision}. */
    private static PhotonMesh pose(PhotonMesh topology, long revision) {
        var geometry = topology.geometry().clone();
        for (int i = 0; i < geometry.length; i++) geometry[i] += revision * 0.1f;
        return topology.withGeometry(geometry, null, revision);
    }

    @Nullable
    private static GpuBuffer buildPose(TileParticleRenderer.ModelBuffers buffers, PhotonMesh mesh) {
        return (GpuBuffer) invokeModelBuffers(buffers, "build", mesh, false, true, false);
    }

    @Nullable
    private static Object invokeModelBuffers(TileParticleRenderer.ModelBuffers buffers, String name, Object... args) {
        for (var method : TileParticleRenderer.ModelBuffers.class.getDeclaredMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
            try {
                method.setAccessible(true);
                return method.invoke(buffers, args);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalStateException("no ModelBuffers." + name);
    }

    static IModelSource staticMeshSource(PhotonMesh mesh) {
        return new DynamicMeshSource(new IDynamicMesh() {
            @Override public PhotonMesh topology() { return mesh; }
            @Override public long revision() { return 0L; }
            @Override public float[] geometry() { return null; }
        });
    }

    static PhotonMesh buildBoxMesh(float w, float h, float d) {
        float hx = w * 0.5f, hy = h * 0.5f, hz = d * 0.5f;
        var b = new PhotonMesh.Builder();
        // Front (+Z)
        b.quad(new float[]{-hx, -hy, hz, 0, 1, 0, 0, 1},
                new float[]{hx, -hy, hz, 1, 1, 0, 0, 1},
                new float[]{hx, hy, hz, 1, 0, 0, 0, 1},
                new float[]{-hx, hy, hz, 0, 0, 0, 0, 1}, 1.0f);
        // Back (-Z)
        b.quad(new float[]{hx, -hy, -hz, 0, 1, 0, 0, -1},
                new float[]{-hx, -hy, -hz, 1, 1, 0, 0, -1},
                new float[]{-hx, hy, -hz, 1, 0, 0, 0, -1},
                new float[]{hx, hy, -hz, 0, 0, 0, 0, -1}, 0.8f);
        // Top (+Y)
        b.quad(new float[]{-hx, hy, hz, 0, 1, 0, 1, 0},
                new float[]{hx, hy, hz, 1, 1, 0, 1, 0},
                new float[]{hx, hy, -hz, 1, 0, 0, 1, 0},
                new float[]{-hx, hy, -hz, 0, 0, 0, 1, 0}, 1.0f);
        // Bottom (-Y)
        b.quad(new float[]{-hx, -hy, -hz, 0, 1, 0, -1, 0},
                new float[]{hx, -hy, -hz, 1, 1, 0, -1, 0},
                new float[]{hx, -hy, hz, 1, 0, 0, -1, 0},
                new float[]{-hx, -hy, hz, 0, 0, 0, -1, 0}, 0.6f);
        // Right (+X)
        b.quad(new float[]{hx, -hy, hz, 0, 1, 1, 0, 0},
                new float[]{hx, -hy, -hz, 1, 1, 1, 0, 0},
                new float[]{hx, hy, -hz, 1, 0, 1, 0, 0},
                new float[]{hx, hy, hz, 0, 0, 1, 0, 0}, 0.85f);
        // Left (-X)
        b.quad(new float[]{-hx, -hy, -hz, 0, 1, -1, 0, 0},
                new float[]{-hx, -hy, hz, 1, 1, -1, 0, 0},
                new float[]{-hx, hy, hz, 1, 0, -1, 0, 0},
                new float[]{-hx, hy, -hz, 0, 0, -1, 0, 0}, 0.85f);
        return b.build();
    }

    static PhotonMesh buildUnitQuadMesh() {
        var b = new PhotonMesh.Builder();
        b.quad(new float[]{-0.5f, -0.5f, 0f, 0, 1, 0, 0, 1},
                new float[]{0.5f, -0.5f, 0f, 1, 1, 0, 0, 1},
                new float[]{0.5f, 0.5f, 0f, 1, 0, 0, 0, 1},
                new float[]{-0.5f, 0.5f, 0f, 0, 0, 0, 0, 1}, 1.0f);
        return b.build();
    }

    /** Front-facing quad with distinct vertex COLOR_0 on all 4 corners: Red, Green, Blue, Yellow. */
    private static PhotonMesh buildVertexColorQuadMesh() {
        var b = new PhotonMesh.Builder();
        b.quad(new float[]{-0.5f, -0.5f, 0f, 0, 1, 0, 0, 1},
                new float[]{0.5f, -0.5f, 0f, 1, 1, 0, 0, 1},
                new float[]{0.5f, 0.5f, 0f, 1, 0, 0, 0, 1},
                new float[]{-0.5f, 0.5f, 0f, 0, 0, 0, 0, 1}, 1.0f);
        b.color(0, 1f, 0f, 0f, 1f);
        b.color(1, 0f, 1f, 0f, 1f);
        b.color(2, 0f, 0f, 1f, 1f);
        b.color(3, 1f, 1f, 0f, 1f);
        b.extraUv(1, 0, 0f, 0f);
        b.extraUv(1, 1, 1f, 0f);
        b.extraUv(1, 2, 1f, 1f);
        b.extraUv(1, 3, 0f, 1f);
        return b.build();
    }

    /** Registers a crisp 64x64 2x2 color quadrant texture: TL=Red, TR=Green, BL=Blue, BR=Yellow. */
    /** The graph a shader-graph material slot draws, as the drain sees it; null when it did not build. */
    @Nullable
    private static PhotonRenderTypes.GraphSource graphOf(MaterialSetting setting) {
        var renderType = setting.getRenderType(PrimitiveTopology.QUADS);
        var info = renderType == null ? null : PhotonRenderTypes.drawInfo(renderType);
        return info == null ? null : info.bindings().graph();
    }

    private static String variantName(@Nullable PhotonPipelines.InstancedVariant variant, boolean cpuData) {
        return variant != null ? variant.name() : cpuData ? "CPU + records" : "CPU";
    }

    /** {@code graph} as the drain draws it for {@code variant} (null: the CPU geometry), compiled on the driver. */
    private static void linkCheck(TestContext ctx, String name, PhotonRenderTypes.GraphSource graph,
                                  @Nullable PhotonPipelines.InstancedVariant variant, boolean cpuData) {
        var data = graph.usedChannelMask() != 0L;
        var geometry = variant == null ? null : new PhotonPipelines.InstancedGeometryKey(variant, variant.layout, data,
                graph.usesCustomData());
        var pipeline = PhotonPipelines.graphShader(graph.compiled(), geometry, PhotonPipelines.ParticlePipelineKey.DEFAULT,
                cpuData ? new PhotonPipelines.CpuData(data, graph.usesCustomData()) : null);
        boolean valid = PhotonPipelines.compile(pipeline);
        ctx.check(name, valid, "linked", "the driver rejected it (the GLSL error is in the log)");
    }

    /**
     * Slot 0 of the running 3B-2 vertex-colour emitter's model buffers, as its draws bind them; null before the first
     * build. 26.1 keeps the tile renderer on the emitter (1.21: on the config's render pass), so the runtime copy's.
     */
    @Nullable
    private TileParticleRenderer.ModelBuffers vcBuffers(TestContext ctx) {
        var emitter = vcEmitter();
        if (emitter == null) return null;
        TileParticleRenderer tpr = ctx.getField(emitter, "extractRenderer");
        if (tpr == null) return null;
        List<TileParticleRenderer.ModelBuffers> slots = ctx.getField(tpr, "modelBuffers");
        return slots.isEmpty() ? null : slots.getFirst();
    }

    @Nullable
    private ParticleEmitter vcEmitter() {
        for (var exec : activeExecutors) {
            if (exec.getRuntime() == null) continue;
            for (var object : exec.getRuntime().objects.values()) {
                if (object instanceof ParticleEmitter e && "p3_vertex_colour".equals(e.getName())) return e;
            }
        }
        return null;
    }

    private int wireframeDraws;

    /**
     * The CustomMask sub-pass (the vertex-colour model flagged, its mask shown instead of the scene) and the wireframe
     * overlay (the world's view asks for it as the editor's does), together, or neither.
     */
    private void subPasses(TestContext ctx, boolean on) {
        var emitter = vcEmitter();
        if (emitter != null) emitter.config.renderer.getCustomMask().setEnable(on);
        if (on) {
            PhotonPostFX.setTestEffect(PhotonPostFX.parsePath("show_mask"), 1f);
        } else {
            PhotonPostFX.clearTestEffect();
        }
        PhotonViewSettings.setWorld(on ? new PhotonViewSettings(true, true, true, PostEffectStack.GLOBAL, true) : null);
        wireframeDraws = 0;
        PhotonWorldRenderState.drawObserver = on ? (pipeline, records) -> {
            if (pipeline.getPolygonMode() == PolygonMode.WIREFRAME) wireframeDraws++;
        } : null;
    }

    private void checkSubPassesDrew(TestContext ctx, String screenshot) {
        ctx.check("3B-2 the wireframe overlay drew", wireframeDraws > 0, "> 0 draws", wireframeDraws);
        var img = ScreenshotCompare.load(ctx, screenshot);
        ctx.require("loaded " + screenshot, img != null);
        var whole = img.whole();
        int w = whole.right(), h = whole.bottom();
        var rightHalf = new ScreenshotCompare.Region((int) (w * 0.58), (int) (h * 0.28), (int) (w * 0.88), (int) (h * 0.72));
        int masked = 0, sampled = 0;
        for (int y = rightHalf.top(); y < rightHalf.bottom(); y += 2) {
            for (int x = rightHalf.left(); x < rightHalf.right(); x += 2) {
                sampled++;
                if ((img.rgb(x, y) & 0xFFFFFF) != 0) masked++;
            }
        }
        // the mask view is black wherever nothing flagged drew
        ctx.check("3B-2 the mask sub-pass drew the model into the mask", masked > sampled / 20,
                "> " + sampled / 20 + " px", masked);
    }

    static void registerQuadrantTexture() {
        var img = new NativeImage(64, 64, false);
        // 26.1 writes ARGB (1.21 wrote ABGR): the same four colours
        int red = ARGB.color(255, 250, 10, 10);
        int green = ARGB.color(255, 10, 250, 10);
        int blue = ARGB.color(255, 20, 40, 250);
        int yellow = ARGB.color(255, 250, 245, 10);
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                int col = y < 32 ? (x < 32 ? red : green) : (x < 32 ? blue : yellow);
                img.setPixel(x, y, col);
            }
        }
        Minecraft.getInstance().getTextureManager().register(QUADRANT_TEX, new DynamicTexture(QUADRANT_TEX::toString, img));
    }

    static ShaderGraph buildMeshAttrGraph() {
        var graph = new ShaderGraph() {
            @Override protected void initializeDefaultEntityShader() {}
        };
        var attr = KGGameTestHelpers.addRegisteredNode(graph, MeshAttributesNode.class);
        var expr = addExpression(graph,
                List.of(new ExpressionNode.PortSpec("c", GlslType.VEC4.name())),
                List.of(new ExpressionNode.PortSpec("res", GlslType.VEC3.name())),
                "res = c.rgb;");
        KGGameTestHelpers.wire(graph, expr.getInputsById().get("c"), attr.getOutputsById().get("vertexColor"));
        var stage = graph.getFragmentStageModel();
        var baseColor = KGGameTestHelpers.addBlock(graph, stage, FragmentBaseColorBlock.class);
        KGGameTestHelpers.wire(graph, baseColor.getInputsById().get("color"), expr.getOutputsById().get("res"));
        KGGameTestHelpers.setInputConstant(KGGameTestHelpers.addBlock(graph, stage, FragmentAlphaBlock.class), "alpha", 1f);
        return graph;
    }

    static ShaderGraph buildUvBlendGraph() {
        var graph = new ShaderGraph() {
            @Override protected void initializeDefaultEntityShader() {}
        };
        var tex = KGGameTestHelpers.addRegisteredNode(graph, TextureNode.class);
        for (var opt : tex.getNodeOptions()) {
            if ("texture".equals(opt.id)) {
                var c = tex.getInputConstantsById().get(opt.portModel.getUniqueName());
                if (c != null) {
                    c.setValue(RenderTypeGraphTypes.Sampler2DValue.defaultValue().withLocation(QUADRANT_TEX.toString()));
                }
                tex.defineNode();
                break;
            }
        }
        var texOut = tex.getOutputsById().values().iterator().next();
        var uvAnim = KGGameTestHelpers.addRegisteredNode(graph, UVAnimationNode.class);
        var sampleCur = KGGameTestHelpers.addRegisteredNode(graph, SamplerTexture2DNode.class);
        var sampleNext = KGGameTestHelpers.addRegisteredNode(graph, SamplerTexture2DNode.class);
        KGGameTestHelpers.wire(graph, sampleCur.getInputsById().get("sampler"), texOut);
        KGGameTestHelpers.wire(graph, sampleCur.getInputsById().get("uv"), uvAnim.getOutputsById().get("uv"));
        KGGameTestHelpers.wire(graph, sampleNext.getInputsById().get("sampler"), texOut);
        KGGameTestHelpers.wire(graph, sampleNext.getInputsById().get("uv"), uvAnim.getOutputsById().get("nextUv"));

        var mixExpr = addExpression(graph,
                List.of(new ExpressionNode.PortSpec("a", GlslType.VEC4.name()),
                        new ExpressionNode.PortSpec("b", GlslType.VEC4.name()),
                        new ExpressionNode.PortSpec("t", GlslType.FLOAT.name())),
                List.of(new ExpressionNode.PortSpec("res", GlslType.VEC3.name())),
                "res = mix(a.rgb, b.rgb, t);");
        KGGameTestHelpers.wire(graph, mixExpr.getInputsById().get("a"), sampleCur.getOutputsById().get("color"));
        KGGameTestHelpers.wire(graph, mixExpr.getInputsById().get("b"), sampleNext.getOutputsById().get("color"));
        KGGameTestHelpers.wire(graph, mixExpr.getInputsById().get("t"), uvAnim.getOutputsById().get("blend"));

        var stage = graph.getFragmentStageModel();
        var baseColor = KGGameTestHelpers.addBlock(graph, stage, FragmentBaseColorBlock.class);
        KGGameTestHelpers.wire(graph, baseColor.getInputsById().get("color"), mixExpr.getOutputsById().get("res"));
        KGGameTestHelpers.setInputConstant(KGGameTestHelpers.addBlock(graph, stage, FragmentAlphaBlock.class), "alpha", 1f);
        return graph;
    }

    private static NodeModel addExpression(ShaderGraph graph, List<ExpressionNode.PortSpec> in,
                                           List<ExpressionNode.PortSpec> out, String body) {
        var node = KGGameTestHelpers.addRegisteredNode(graph, ExpressionNode.class);
        var spec = new ExpressionNode.ExpressionSpec(in, out, body);
        KGGameTestHelpers.setOption(node, ExpressionNode.OPTION, ExpressionNode.toJson(spec));
        return node;
    }

    private File writeGraphFile(File dir, String baseName, ShaderGraph graph) {
        var file = new File(dir, baseName + ShaderGraphResource.INSTANCE.getFileExtension());
        var tag = new CompoundTag();
        tag.put("data", ShaderGraphResource.INSTANCE.serializeGraph(graph));
        tag.putString("type", ShaderGraphResource.INSTANCE.getName());
        try {
            NbtIo.write(tag, file.toPath());
        } catch (IOException e) {
            throw new IllegalStateException("failed to write " + file, e);
        }
        tempFiles.add(file);
        return file;
    }

    static SortingGroupObject makeGroup(int layer, int order, float x, float y, float z) {
        var g = new SortingGroupObject();
        g.setSortingLayer(layer);
        g.setOrderInLayer(order);
        g.transform().position(new Vector3f(x, y, z));
        return g;
    }

    static TileParticle firstTile(ParticleEmitter emitter) {
        for (var q : emitter.getParticles().values()) {
            for (var p : q) {
                if (p instanceof TileParticle tp) return tp;
            }
        }
        throw new IllegalStateException("no tile particle");
    }

    private static TileParticle lastTile(ParticleEmitter emitter) {
        TileParticle last = null;
        for (var q : emitter.getParticles().values()) {
            for (var p : q) {
                if (p instanceof TileParticle tp) last = tp;
            }
        }
        if (last == null) throw new IllegalStateException("no tile particle");
        return last;
    }

    /** The right half holds the vertex-coloured quad: its corners must show distinct R, G and B peaks. */
    private static void checkVertexColourCorners(TestContext ctx, String screenshot) {
        var img = ScreenshotCompare.load(ctx, screenshot);
        ctx.require("loaded " + screenshot, img != null);
        var whole = img.whole();
        int w = whole.right(), h = whole.bottom();
        var rightHalf = new ScreenshotCompare.Region((int) (w * 0.58), (int) (h * 0.28), (int) (w * 0.88), (int) (h * 0.72));
        int redDominant = 0, greenDominant = 0, blueDominant = 0;
        for (int y = rightHalf.top(); y < rightHalf.bottom(); y += 2) {
            for (int x = rightHalf.left(); x < rightHalf.right(); x += 2) {
                int rgb = img.rgb(x, y);
                int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
                if (r > 180 && g < 110 && b < 110) redDominant++;
                if (g > 180 && r < 110 && b < 110) greenDominant++;
                if (b > 180 && r < 110 && g < 110) blueDominant++;
            }
        }
        ctx.check("3B-2 MeshAttributesNode COLOR_0 renders red, green, and blue corners (" + screenshot + ")",
                redDominant > 25 && greenDominant > 25 && blueDominant > 25,
                "R>25, G>25, B>25",
                "R=%d, G=%d, B=%d".formatted(redDominant, greenDominant, blueDominant));
    }

    private static FXEditor editorOf(TestContext ctx) {
        return ctx.query().type(FXEditor.class).list().getFirst().as(FXEditor.class);
    }

    private static void expandAndScrollTo(TestContext ctx, String translatedLabel) {
        var lbl = label(ctx, translatedLabel);
        if (lbl != null) {
            var grp = groupOf(lbl);
            if (grp != null) {
                grp.setCollapse(false);
                scrollToTop(grp);
            }
        }
    }

    private static void collapseGroup(TestContext ctx, String translatedLabel) {
        var lbl = label(ctx, translatedLabel);
        if (lbl != null) {
            var grp = groupOf(lbl);
            if (grp != null) {
                grp.setCollapse(true);
            }
        }
    }

    private static void switchLanguage(TestContext ctx, String code) {
        var mc = ctx.mc();
        if (!code.equals(mc.options.languageCode)) {
            mc.options.languageCode = code;
            mc.getLanguageManager().setSelected(code);
            mc.reloadResourcePacks();
        }
    }
}
