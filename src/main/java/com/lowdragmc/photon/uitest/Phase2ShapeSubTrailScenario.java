package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.client.scene.ParticleManager;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.TransformRef;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.DummyWorld;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.FXSceneOptions;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.IEffectExecutor;
import com.lowdragmc.photon.client.gameobject.collider.ColliderConfig;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.DynamicMeshSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IDynamicMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.*;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.RibbonTrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.render.PhotonParticleGroup;
import com.lowdragmc.photon.core.mixins.accessor.ParticleEngineAccessor;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.utils.ValueIONbt;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import static com.lowdragmc.photon.uitest.KilaUiTestKit.*;

/**
 * In-client verification of all Phase 2 features (2A Shape, 2B SubEmitters, 2C Trails)
 * plus FXEditor inspector UI layout checks and EN/ZH screenshots.
 */
@LDLRegisterClient(name = "phase2_shape_sub_trail", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class Phase2ShapeSubTrailScenario implements UIScenario {

    private static final Identifier SYNTHETIC_SHAPE_TEX =
            Identifier.fromNamespaceAndPath(Photon.MOD_ID, "uitest/phase2_shape_mask");

    private record DummyExecutor(Level level) implements IEffectExecutor {
        @Override
        public Level getLevel() {
            return level;
        }
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(240_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("2A-1: Shape toggle (+Y default), alignToDirection, and direction/position modifiers", ctx -> {
            // Disabled shape spawns at (0,0,0) moving along +Y at 0.05 * startSpeed
            var disabled = baseEmitter();
            disabled.config.shape.setEnable(false);
            disabled.config.setStartSpeed(NumberFunction.constant(4f));
            disabled.reset();
            disabled.emit(3);
            disabled.tick();
            var dp = tiles(disabled);
            ctx.check("disabled shape spawned 3 particles", dp.size() == 3, 3, dp.size());
            boolean allPlusY = dp.stream().allMatch(p ->
                    Math.abs(p.getStoredVelocity().x) < 1e-5f
                            && Math.abs(p.getStoredVelocity().y - 0.2f) < 1e-5f
                            && Math.abs(p.getStoredVelocity().z) < 1e-5f);
            ctx.check("disabled shape emits along +Y (0.05 * startSpeed)", allPlusY, true, allPlusY);

            // alignToDirection aligns rotation to launch direction and flips on negative startSpeed
            var alignPos = baseEmitter();
            var edge = new Edge();
            edge.setRadius(0f);
            alignPos.config.shape.setShape(edge); // emits along +Y
            alignPos.config.shape.setAlignToDirection(true);
            alignPos.config.setStartSpeed(NumberFunction.constant(1f));
            alignPos.reset();
            alignPos.emit(1);
            alignPos.tick();
            var rotUp = tiles(alignPos).getFirst().getRealRotation(1f);
            ctx.check("alignToDirection (+Y) pitches by -PI/2",
                    Math.abs(rotUp.x + Mth.HALF_PI) < 1e-3f, -Mth.HALF_PI, rotUp.x);

            var alignNeg = baseEmitter();
            alignNeg.config.shape.setShape(edge);
            alignNeg.config.shape.setAlignToDirection(true);
            alignNeg.config.setStartSpeed(NumberFunction.constant(-1f));
            alignNeg.reset();
            alignNeg.emit(1);
            alignNeg.tick();
            var rotDown = tiles(alignNeg).getFirst().getRealRotation(1f);
            ctx.check("alignToDirection with negative speed flips pitch to +PI/2",
                    Math.abs(rotDown.x - Mth.HALF_PI) < 1e-3f, Mth.HALF_PI, rotDown.x);

            // Spherize direction bends Box (+Y) emission radially outward from origin
            var sph = baseEmitter();
            var box = new Box();
            box.setEmitFrom(Box.Type.Shell);
            sph.config.shape.setShape(box);
            sph.config.shape.setScale(new NumberFunction3(2f, 2f, 2f));
            sph.config.shape.setSphericalDirectionAmount(1f);
            sph.config.setStartSpeed(NumberFunction.constant(1f));
            sph.reset();
            sph.emit(16);
            sph.tick();
            boolean allRadial = tiles(sph).stream().allMatch(p -> {
                var pos = p.getSimPosWithoutNoise(0);
                var vel = p.getStoredVelocity();
                if (pos.lengthSquared() < 1e-4f || vel.lengthSquared() < 1e-6f) return true;
                return new Vector3f(pos).normalize().dot(new Vector3f(vel).normalize()) > 0.99f;
            });
            ctx.check("sphericalDirectionAmount=1 aligns velocity radially outward", allRadial, true, allRadial);

            // randomDirectionAmount & randomPositionAmount jitter direction and spawn position
            var jitter = baseEmitter();
            jitter.config.shape.setShape(new Dot());
            jitter.config.shape.setRandomDirectionAmount(1f);
            jitter.config.shape.setRandomPositionAmount(2f);
            jitter.config.setStartSpeed(NumberFunction.constant(2f));
            jitter.reset();
            jitter.emit(24);
            jitter.tick();
            var jp = tiles(jitter);
            boolean withinRadius = jp.stream().allMatch(p -> p.getSimPosWithoutNoise(0).length() <= 2.001f);
            boolean hasInterior = jp.stream().anyMatch(p -> p.getSimPosWithoutNoise(0).length() < 1.85f);
            boolean spreadPos = jp.stream().anyMatch(p -> p.getSimPosWithoutNoise(0).length() > 0.3f);
            boolean spreadDir = jp.stream().anyMatch(p -> Math.abs(p.getStoredVelocity().x) > 0.02f);
            ctx.check("randomPositionAmount keeps spawn inside jitter ball", withinRadius, true, withinRadius);
            ctx.check("randomPositionAmount samples ball interior (not hollow shell)", hasInterior, true, hasInterior);
            ctx.check("randomPositionAmount actually jitters spawn positions", spreadPos, true, spreadPos);
            ctx.check("randomDirectionAmount spreads velocity directions", spreadDir, true, spreadDir);
        })

        .step("2A-2: Cone Volume (length), Hemisphere, and Edge shapes", ctx -> {
            // Cone Volume
            var coneEmitter = baseEmitter();
            var cone = new Cone();
            cone.setEmitFrom(Cone.EmitFrom.Volume);
            cone.setLength(4f);
            cone.setAngle(0f);
            cone.setRadius(0f);
            coneEmitter.config.shape.setShape(cone);
            coneEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            coneEmitter.reset();
            coneEmitter.emit(32);
            coneEmitter.tick();
            var cp = tiles(coneEmitter);
            float maxY = (float) cp.stream().mapToDouble(p -> p.getSimPosWithoutNoise(0).y).max().orElse(0);
            float minY = (float) cp.stream().mapToDouble(p -> p.getSimPosWithoutNoise(0).y).min().orElse(0);
            ctx.check("Cone Volume spawns across height (0..length)", minY >= -1e-4f && maxY > 2.0f && maxY <= 4.001f,
                    "0..4", minY + ".." + maxY);

            var tiltedEmitter = baseEmitter();
            var tilted = new Cone();
            tilted.setEmitFrom(Cone.EmitFrom.Volume);
            tilted.setLength(2f);
            tilted.setAngle(60f);
            tilted.setRadius(1f);
            tiltedEmitter.config.shape.setShape(tilted);
            tiltedEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            tiltedEmitter.reset();
            tiltedEmitter.emit(400);
            tiltedEmitter.tick();
            var heights = tiles(tiltedEmitter).stream().mapToDouble(p -> p.getSimPosWithoutNoise(0).y).toArray();
            double meanHeight = java.util.Arrays.stream(heights).average().orElse(0);
            double top = java.util.Arrays.stream(heights).max().orElse(0);
            // along a tilted direction too, the volume fills up to the flat top the guide draws, evenly
            ctx.check("a wide Cone Volume fills evenly up to its flat top",
                    heights.length == 400 && Math.abs(meanHeight - 1) < 0.1 && top <= 2.001, "mean 1, top <= 2",
                    heights.length + " particles, mean " + meanHeight + ", top " + top);

            var cone90 = new Cone();
            cone90.setAngle(90f);
            cone90.setEmitFrom(Cone.EmitFrom.Volume);
            cone90.setLength(3f);
            var lines90 = cone90.getGuideLines(coneEmitter, new Vector3f(), new Vector3f(), new Vector3f(1f));
            boolean finiteLines = !lines90.isEmpty() && lines90.stream().allMatch(l ->
                    l.getA().isFinite() && l.getB().isFinite() && l.getB().length() < 1e4f);
            ctx.check("Cone angle=90 guideLines stay finite and bounded", finiteLines, true, finiteLines);

            // Hemisphere (y >= 0, shell radius = 2)
            var hemiEmitter = baseEmitter();
            var hemi = new Hemisphere();
            hemi.setRadius(2f);
            hemi.setRadiusThickness(0f);
            hemiEmitter.config.shape.setShape(hemi);
            hemiEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            hemiEmitter.reset();
            hemiEmitter.emit(32);
            hemiEmitter.tick();
            var hp = tiles(hemiEmitter);
            boolean validHemi = hp.size() == 32 && hp.stream().allMatch(p -> {
                var pos = p.getSimPosWithoutNoise(0);
                return pos.y >= -1e-4f && Math.abs(pos.length() - 2f) < 1e-3f;
            });
            ctx.check("Hemisphere shell spawns on upper hemisphere (y>=0, r=2)", validHemi, true, validHemi);

            // Edge BurstSpread across [-3, +3] along X emitting +Y
            var edgeEmitter = baseEmitter();
            var edge = new Edge();
            edge.setRadius(3f);
            edge.getShapeArc().setArcMode(ShapeArcMode.BurstSpread);
            edgeEmitter.config.shape.setShape(edge);
            edgeEmitter.config.setStartSpeed(NumberFunction.constant(2f));
            edgeEmitter.reset();
            edgeEmitter.emit(5);
            edgeEmitter.tick();
            var ep = tiles(edgeEmitter);
            ep.sort(Comparator.comparing(p -> p.getSimPosWithoutNoise(0).x));
            ctx.check("Edge BurstSpread spawned 5 particles", ep.size() == 5, 5, ep.size());
            if (ep.size() == 5) {
                ctx.check("Edge BurstSpread starts at -radius (-3)",
                        Math.abs(ep.get(0).getSimPosWithoutNoise(0).x + 3f) < 1e-3f, -3f, ep.get(0).getSimPosWithoutNoise(0).x);
                ctx.check("Edge BurstSpread midpoint at 0",
                        Math.abs(ep.get(2).getSimPosWithoutNoise(0).x) < 1e-3f, 0f, ep.get(2).getSimPosWithoutNoise(0).x);
                ctx.check("Edge BurstSpread ends at +radius (+3)",
                        Math.abs(ep.get(4).getSimPosWithoutNoise(0).x - 3f) < 1e-3f, 3f, ep.get(4).getSimPosWithoutNoise(0).x);
                ctx.check("Edge emits along +Y",
                        Math.abs(ep.get(0).getStoredVelocity().y - 0.1f) < 1e-4f, 0.1f, ep.get(0).getStoredVelocity().y);
            }
        })

        .step("2A-3: Mesh shape (normals, normalOffset, vertex colors, submesh) + ShapeTexture clip/tint", ctx -> {
            // Synthetic 2-submesh PhotonMesh:
            // Submesh 0: triangle at z=0, normal (0,0,1), red vertex color (1,0,0,1), UV0=(0.1,0.5)
            // Submesh 1: triangle at z=5, normal (0,1,0), green vertex color (0,1,0,1), UV0=(0.9,0.5)
            var b = new PhotonMesh.Builder();
            int a0 = b.vertex(0, 0, 0, 0.1f, 0.5f, 0, 0, 1, 1f);
            int a1 = b.vertex(1, 0, 0, 0.1f, 0.5f, 0, 0, 1, 1f);
            int a2 = b.vertex(0, 1, 0, 0.1f, 0.5f, 0, 0, 1, 1f);
            b.color(a0, 1f, 0f, 0f, 1f);
            b.color(a1, 1f, 0f, 0f, 1f);
            b.color(a2, 1f, 0f, 0f, 1f);
            b.triangle(a0, a1, a2);
            b.endSubmesh();

            int b0 = b.vertex(0, 0, 5, 0.9f, 0.5f, 0, 1, 0, 1f);
            int b1 = b.vertex(1, 0, 5, 0.9f, 0.5f, 0, 1, 0, 1f);
            int b2 = b.vertex(0, 1, 5, 0.9f, 0.5f, 0, 1, 0, 1f);
            b.color(b0, 0f, 1f, 0f, 1f);
            b.color(b1, 0f, 1f, 0f, 1f);
            b.color(b2, 0f, 1f, 0f, 1f);
            b.triangle(b0, b1, b2);
            b.endSubmesh();

            PhotonMesh twoSubmesh = b.build();
            var dynSource = new DynamicMeshSource(new IDynamicMesh() {
                @Override public PhotonMesh topology() { return twoSubmesh; }
                @Override public long revision() { return 0L; }
            });

            // Single material index 1: spawns at z=5, offset +0.5 along normal (0,1,0), emits +Y, green vertex color
            var meshEmitter = baseEmitter();
            var meshShape = new Mesh();
            meshShape.setMeshData(new MeshData(dynSource));
            meshShape.setType(Mesh.Type.Triangle);
            meshShape.setUseNormals(true);
            meshShape.setNormalOffset(0.5f);
            meshShape.setUseMeshColors(true);
            meshShape.setSingleMaterial(true);
            meshShape.setMaterialIndex(1);
            meshEmitter.config.shape.setShape(meshShape);
            meshEmitter.config.setStartSpeed(NumberFunction.constant(2f));
            meshEmitter.reset();
            meshEmitter.emit(8);
            meshEmitter.tick();
            var mp = tiles(meshEmitter);
            ctx.check("Mesh submesh 1 spawned 8 particles", mp.size() == 8, 8, mp.size());
            boolean submeshOk = mp.stream().allMatch(p -> {
                var pos = p.getSimPosWithoutNoise(0);
                var vel = p.getStoredVelocity();
                var col = p.getRealColor(1f);
                return Math.abs(pos.z - 5f) < 1e-3f
                        && pos.y >= 0.499f // normalOffset +0.5 along +Y
                        && Math.abs(vel.y - 0.1f) < 1e-4f
                        && col.x < 0.01f && col.y > 0.99f && col.z < 0.01f;
            });
            ctx.check("Mesh submesh 1 applies normal velocity, normalOffset, and vertex color", submeshOk, true, submeshOk);

            // ShapeTexture mask: 2x1 image (left=opaque blue 0xFF0000FF, right=transparent 0x00000000)
            // Using Edge along X [-1, +1] with BurstSpread (4 points: u = 0, 1/3, 2/3, 1) -> left 2 pass & tint blue, right 2 clipped!
            ShapeTextureCache.putSynthetic(SYNTHETIC_SHAPE_TEX,
                    new ShapeTextureCache.ImageData(2, 1, new int[]{0xFF0000FF, 0x00000000}));
            var texEmitter = baseEmitter();
            var texEdge = new Edge();
            texEdge.setRadius(1f);
            texEdge.getShapeArc().setArcMode(ShapeArcMode.BurstSpread);
            texEmitter.config.shape.setShape(texEdge);
            texEmitter.config.shape.getTexture().setEnable(true);
            texEmitter.config.shape.getTexture().setTexture(SYNTHETIC_SHAPE_TEX);
            texEmitter.config.shape.getTexture().setBilinear(false);
            texEmitter.config.shape.getTexture().setClipChannel(ShapeTextureSetting.ClipChannel.Alpha);
            texEmitter.config.shape.getTexture().setClipThreshold(0.5f);
            texEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            texEmitter.reset();
            texEmitter.emit(4);
            texEmitter.tick();
            var tp = tiles(texEmitter);
            ctx.check("ShapeTexture clips transparent right half (2 of 4 survive)", tp.size() == 2, 2, tp.size());
            boolean allBlueLeft = tp.stream().allMatch(p ->
                    p.getSimPosWithoutNoise(0).x < 0f
                            && p.getRealColor(1f).x < 0.01f
                            && p.getRealColor(1f).z > 0.99f);
            ctx.check("ShapeTexture tints surviving particles blue", allBlueLeft, true, allBlueLeft);

            // Dot has no UV mapping: enabling ShapeTexture must not kill its particles
            var dotTex = baseEmitter();
            dotTex.config.shape.setShape(new Dot());
            dotTex.config.shape.getTexture().setEnable(true);
            dotTex.config.shape.getTexture().setTexture(SYNTHETIC_SHAPE_TEX);
            dotTex.config.shape.getTexture().setClipThreshold(0.5f);
            dotTex.reset();
            dotTex.emit(3);
            dotTex.tick();
            ctx.check("ShapeTexture does not kill UV-less Dot particles", tiles(dotTex).size() == 3, 3, tiles(dotTex).size());

            // Mesh with useNormals=false emits zero shape velocity; Vertex BurstSpread hits all vertices
            var meshNoNorm = baseEmitter();
            var ms = new Mesh();
            ms.setMeshData(new MeshData(dynSource));
            ms.setType(Mesh.Type.Vertex);
            ms.getSpawnMode().setArcMode(ShapeArcMode.BurstSpread);
            ms.setUseNormals(false);
            ms.setUseMeshColors(false);
            ms.setSingleMaterial(true);
            ms.setMaterialIndex(0);
            meshNoNorm.config.shape.setShape(ms);
            meshNoNorm.config.setStartSpeed(NumberFunction.constant(5f));
            meshNoNorm.reset();
            meshNoNorm.emit(3);
            meshNoNorm.tick();
            var vn = tiles(meshNoNorm);
            boolean zeroVel = vn.size() == 3 && vn.stream().allMatch(p -> p.getStoredVelocity().lengthSquared() < 1e-6f);
            ctx.check("Mesh useNormals=false gives zero shape velocity", zeroVel, true, zeroVel);

            var picks = new Mesh();
            picks.setMeshData(new MeshData(dynSource));
            picks.setType(Mesh.Type.Vertex);
            picks.setUseNormals(false);
            var pickHost = baseEmitter();
            pickHost.config.shape.setShape(picks);
            pickHost.reset();
            var verts = picks.getMeshData().getVertices();
            int legacyPicks = 0;
            for (long seed = 1; seed <= 16; seed++) {
                var particle = new TileParticle(pickHost, pickHost.config);
                var before = new Vector3f(particle.getSimPosWithoutNoise());
                particle.getRandomSource().setSeed(seed);
                picks.nextPosVel(particle, pickHost, new Vector3f(), new Vector3f(), new Vector3f(1f));
                var old = verts.get((int) (verts.size() * net.minecraft.util.RandomSource.create(seed).nextFloat()));
                if (new Vector3f(particle.getSimPosWithoutNoise()).sub(before).distance(old) < 1e-5f) legacyPicks++;
            }
            ctx.check("a random Mesh pick lands on the vertex the same seed picked before spawn modes", legacyPicks == 16, 16, legacyPicks);

            ShapeTextureCache.clear();
        })

        .step("2B-1: Hierarchy SubEmitter template suppression, Birth followParent, alignToVelocity, and Particle inheritance", ctx -> {
            var world = new DummyWorld();
            var pm = new PhotonParticleManager(FXSceneOptions.DEFAULT);
            pm.play();
            world.setParticleManager(pm);
            // 26.1: LDLib2's manager only builds its engine (and ticks) once it has a ClientLevel, which DummyWorld
            // wires lazily in tickWorld(); these steps tick the manager directly, so wire it here
            pm.setLevel(DummyWorld.ClientSupport.asClientWorld(world));
            var executor = new DummyExecutor(world);

            var childTemplate = baseEmitter();
            childTemplate.setName("child_template");
            childTemplate.config.setDuration(60);
            childTemplate.config.setLooping(true);
            childTemplate.config.setStartLifetime(NumberFunction.constant(20f)); // 20 ticks base
            childTemplate.config.setStartSpeed(NumberFunction.constant(0f));
            childTemplate.config.setStartSize(new NumberFunction3(1f, 1f, 1f));
            childTemplate.config.setStartColor(NumberFunction.constant(0xFFFFFFFF));
            childTemplate.config.emission.setEmissionRate(NumberFunction.constant(20f)); // 1/tick

            var parent = baseEmitter();
            parent.setName("parent_emitter");
            parent.config.setDuration(40);
            parent.config.setStartLifetime(NumberFunction.constant(10f)); // 10 ticks = 0.5 seconds
            parent.config.setStartSpeed(NumberFunction.constant(20f)); // 1 block/tick along +Y (shape disabled)
            parent.config.shape.setEnable(false);
            parent.config.setStartSize(new NumberFunction3(2f, 2f, 2f));
            parent.config.setStartColor(NumberFunction.constant(0xFFFF0000)); // red
            var burst = new EmissionSetting.Burst();
            burst.time = 0;
            burst.setCount(NumberFunction.constant(1));
            parent.config.emission.getBursts().add(burst);

            parent.config.subEmitters.setEnable(true);
            var subEntry = new SubEmittersSetting.Emitter();
            subEntry.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
            subEntry.setHierarchyTarget(new TransformRef(childTemplate.transform()));
            subEntry.setEvent(SubEmittersSetting.Event.Birth);
            subEntry.setEmitProbability(NumberFunction.constant(1f));
            subEntry.setFollowParent(true);
            subEntry.setAlignToVelocity(true);
            subEntry.setInheritMode(SubEmittersSetting.InheritMode.Particle);
            subEntry.setInheritColor(true);
            subEntry.setInheritSize(true);
            subEntry.setInheritLifetime(true);
            parent.config.subEmitters.getEmitters().add(subEntry);

            var fx = new FX();
            fx.getFxData().objects().add(parent);
            fx.getFxData().objects().add(childTemplate);
            var runtime = fx.createInternalRuntime();
            runtime.emit(executor);

            ctx.check("hierarchy template suppressed from auto-play",
                    runtime.isSubEmitterTemplate(childTemplate.id()) && !childTemplate.isSelfActive(),
                    true, runtime.isSubEmitterTemplate(childTemplate.id()) && !childTemplate.isSelfActive());

            // Tick 1 emits parent particle & schedules Birth sub-emitter; tick 2 drains childCopy from particlesToAdd
            pm.tick();
            pm.tick();
            var liveChildren = findEmittersByName(pm, "child_template");
            ctx.check("Birth spawned 1 live hierarchy child copy", liveChildren.size() == 1, 1, liveChildren.size());
            if (liveChildren.size() == 1) {
                var childCopy = liveChildren.getFirst();
                // Tick 3..4: parent moves along +Y, followParent root tracks parent position and child spawns inherited particles
                pm.tick();
                pm.tick();
                var parentTile = tiles(parent).getFirst();
                var childRootPos = childCopy.transform().parent().position();
                ctx.check("followParent root tracks live parent world position",
                        childRootPos.distance(parentTile.getWorldPos(1f)) < 1.1f && childRootPos.y > 1.5f,
                        parentTile.getWorldPos(1f), childRootPos);

                var up = childCopy.transform().parent().rotation().transform(new Vector3f(0f, 1f, 0f));
                ctx.check("alignToVelocity turns the copy's emitting axis along the parent's flight",
                        up.distance(0f, 1f, 0f) < 1e-3f, "(0,1,0)", up);

                var childParticles = tiles(childCopy);
                ctx.check("hierarchy child emitted particles", !childParticles.isEmpty(), ">0", childParticles.size());
                if (!childParticles.isEmpty()) {
                    var cp0 = childParticles.getFirst();
                    var col = cp0.getRealColor(1f);
                    var sz = cp0.getRealSize(1f);
                    ctx.check("Particle inheritMode tinted child particle red",
                            col.x > 0.95f && col.y < 0.05f && col.z < 0.05f, "(1,0,0)", col);
                    ctx.check("Particle inheritMode scaled child particle size by 2x",
                            Math.abs(sz.x - 2f) < 1e-3f, 2f, sz.x);
                    // Parent had ~9-10 ticks remaining (~0.45-0.5s), child base lifetime 20 -> inherited ~9-10 ticks (< 15)
                    ctx.check("Particle inheritMode scaled child lifetime by parent remaining seconds",
                            cp0.getLifetime() > 1f && cp0.getLifetime() < 15f, "~9-10", cp0.getLifetime());
                }

                // Advance until parent dies (total 12 ticks): followParent should wind down child emitter gracefully
                for (int i = 0; i < 10; i++) pm.tick();
                ctx.check("followParent wound down child copy after parent died",
                        childCopy.isPlaybackStopped() || !childCopy.isAlive(),
                        true, childCopy.isPlaybackStopped() || !childCopy.isAlive());
            }
            pm.clear();
        })

        .step("2B-2: Shared maxParticles pool, Triggers->SubEmitters, Manual snapshot, and depth guard", ctx -> {
            var world = new DummyWorld();
            var pm = new PhotonParticleManager(FXSceneOptions.DEFAULT);
            pm.play();
            world.setParticleManager(pm);
            // 26.1: LDLib2's manager only builds its engine (and ticks) once it has a ClientLevel, which DummyWorld
            // wires lazily in tickWorld(); these steps tick the manager directly, so wire it here
            pm.setLevel(DummyWorld.ClientSupport.asClientWorld(world));
            var executor = new DummyExecutor(world);

            // 1. Shared maxParticles = 3 across 2 spawned copies of the same hierarchy template
            var poolTemplate = baseEmitter();
            poolTemplate.setName("pool_template");
            poolTemplate.config.setMaxParticles(3);
            poolTemplate.config.setStartLifetime(NumberFunction.constant(50f));
            poolTemplate.config.emission.setEmissionRate(NumberFunction.constant(40f)); // 2/tick each

            var spawner = baseEmitter();
            spawner.setName("pool_spawner");
            spawner.config.setStartLifetime(NumberFunction.constant(30f));
            var spBurst = new EmissionSetting.Burst();
            spBurst.time = 0;
            spBurst.setCount(NumberFunction.constant(2));
            spawner.config.emission.getBursts().add(spBurst);
            spawner.config.subEmitters.setEnable(true);
            var poolEntry = new SubEmittersSetting.Emitter();
            poolEntry.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
            poolEntry.setHierarchyTarget(new TransformRef(poolTemplate.transform()));
            poolEntry.setEvent(SubEmittersSetting.Event.Birth);
            poolEntry.setShareMaxParticles(true);
            poolEntry.setFollowParent(false);
            spawner.config.subEmitters.getEmitters().add(poolEntry);

            var fx1 = new FX();
            fx1.getFxData().objects().add(spawner);
            fx1.getFxData().objects().add(poolTemplate);
            fx1.createInternalRuntime().emit(executor);
            for (int i = 0; i < 6; i++) pm.tick();
            var poolCopies = findEmittersByName(pm, "pool_template");
            int totalPoolParticles = poolCopies.stream().mapToInt(ParticleEmitter::getParticleAmount).sum();
            ctx.check("shared maxParticles spawned 2 copies", poolCopies.size() == 2, 2, poolCopies.size());
            ctx.check("shared maxParticles enforces combined budget <= 3", totalPoolParticles == 3, 3, totalPoolParticles);
            pm.clear();

            // 2. Standalone TriggersSetting -> SubEmitters TriggerEnter & TriggerExit + Manual snapshot
            var enterTemplate = baseEmitter();
            enterTemplate.setName("trig_enter_sub");
            var exitTemplate = baseEmitter();
            exitTemplate.setName("trig_exit_sub");
            var manualTemplate = baseEmitter();
            manualTemplate.setName("manual_sub");

            var boxCollider = new ColliderObject();
            boxCollider.config.setShape(ColliderConfig.Shape.Box);
            boxCollider.config.setSize(new Vector3f(2f, 2f, 2f)); // x in [1, 3]
            boxCollider.transform().localPosition(new Vector3f(2f, 0f, 0f));

            var mover = baseEmitter();
            mover.setName("trig_mover");
            mover.config.physics.setEnable(false);
            mover.config.shape.setEnable(false);
            mover.config.setStartLifetime(NumberFunction.constant(40f));
            mover.config.setStartSpeed(NumberFunction.constant(0f));
            mover.config.forceOverLifetime.setEnable(true);
            mover.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Velocity);
            mover.config.forceOverLifetime.setForce(new NumberFunction3(20f, 0f, 0f)); // +1 block/tick along +X
            var mb = new EmissionSetting.Burst();
            mb.time = 0;
            mb.setCount(NumberFunction.constant(1));
            mover.config.emission.getBursts().add(mb);

            mover.config.triggers.setEnable(true);
            mover.config.triggers.getColliders().add(new TransformRef(boxCollider.transform()));
            mover.config.triggers.setInside(TriggersSetting.Action.Ignore);
            mover.config.triggers.setEnter(TriggersSetting.Action.Callback);
            mover.config.triggers.setExit(TriggersSetting.Action.Callback);

            mover.config.subEmitters.setEnable(true);
            var eEnter = new SubEmittersSetting.Emitter();
            eEnter.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
            eEnter.setHierarchyTarget(new TransformRef(enterTemplate.transform()));
            eEnter.setEvent(SubEmittersSetting.Event.TriggerEnter);
            eEnter.setSurface(SubEmittersSetting.Surface.Blocks); // must be ignored for non-contact TriggerEnter
            mover.config.subEmitters.getEmitters().add(eEnter);

            var eExit = new SubEmittersSetting.Emitter();
            eExit.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
            eExit.setHierarchyTarget(new TransformRef(exitTemplate.transform()));
            eExit.setEvent(SubEmittersSetting.Event.TriggerExit);
            mover.config.subEmitters.getEmitters().add(eExit);

            var eManual = new SubEmittersSetting.Emitter();
            eManual.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
            eManual.setHierarchyTarget(new TransformRef(manualTemplate.transform()));
            eManual.setEvent(SubEmittersSetting.Event.Manual);
            mover.config.subEmitters.getEmitters().add(eManual);

            var fx2 = new FX();
            fx2.getFxData().objects().add(mover);
            fx2.getFxData().objects().add(boxCollider);
            fx2.getFxData().objects().add(enterTemplate);
            fx2.getFxData().objects().add(exitTemplate);
            fx2.getFxData().objects().add(manualTemplate);
            fx2.createInternalRuntime().emit(executor);

            for (int i = 0; i < 8; i++) pm.tick(); // x goes 0 -> 1 -> ... -> 7 (enters [1,3], exits, and drains sub-emitter)
            ctx.check("TriggersSetting fired TriggerEnter sub-emitter",
                    findEmittersByName(pm, "trig_enter_sub").size() == 1, 1, findEmittersByName(pm, "trig_enter_sub").size());
            ctx.check("TriggersSetting fired TriggerExit sub-emitter",
                    findEmittersByName(pm, "trig_exit_sub").size() == 1, 1, findEmittersByName(pm, "trig_exit_sub").size());
            ctx.check("Manual sub-emitter did NOT auto-fire",
                    findEmittersByName(pm, "manual_sub").isEmpty(), 0, findEmittersByName(pm, "manual_sub").size());

            mover.triggerSubEmitter(2, SubEmitterSnapshot.at(new Vector3f(7f, 8f, 9f)));
            pm.tick();
            var manualCopies = findEmittersByName(pm, "manual_sub");
            ctx.check("Manual triggerSubEmitter(snapshot) spawned 1 copy", manualCopies.size() == 1, 1, manualCopies.size());
            if (manualCopies.size() == 1) {
                var pos = manualCopies.getFirst().transform().position();
                ctx.check("Manual sub-emitter spawned at snapshot (7,8,9)",
                        pos.distance(new Vector3f(7f, 8f, 9f)) < 1e-3f, "(7,8,9)", pos);
            }

            // 3. Depth guard blocks spawns once depth reaches MAX_SUB_EMITTER_DEPTH
            mover.setSubEmitterSpawnDepth(SubEmittersSetting.MAX_SUB_EMITTER_DEPTH);
            mover.triggerSubEmitter(2, SubEmitterSnapshot.at(new Vector3f(1f, 2f, 3f)));
            pm.tick();
            ctx.check("depth guard blocks sub-emitter spawn at MAX_SUB_EMITTER_DEPTH",
                    findEmittersByName(pm, "manual_sub").size() == 1, 1, findEmittersByName(pm, "manual_sub").size());
            pm.clear();

            // 4. Nested hierarchy A -> B -> C (where C is a child of B targeted by B):
            // C must NOT auto-play when B spawns, and MUST spawn when B's particle triggers it.
            var grandChild = baseEmitter();
            grandChild.setName("nested_c");
            grandChild.config.setStartLifetime(NumberFunction.constant(30f));

            var midChild = baseEmitter();
            midChild.setName("nested_b");
            midChild.config.setStartLifetime(NumberFunction.constant(30f));
            var midBurst = new EmissionSetting.Burst();
            midBurst.time = 0;
            midBurst.setCount(NumberFunction.constant(1));
            midChild.config.emission.getBursts().add(midBurst);
            midChild.config.subEmitters.setEnable(true);
            var midToC = new SubEmittersSetting.Emitter();
            midToC.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
            midToC.setHierarchyTarget(new TransformRef(grandChild.transform()));
            midToC.setEvent(SubEmittersSetting.Event.Manual);
            midChild.config.subEmitters.getEmitters().add(midToC);
            grandChild.transform().parent(midChild.transform(), false);

            var topParent = baseEmitter();
            topParent.setName("nested_a");
            topParent.config.setStartLifetime(NumberFunction.constant(30f));
            var topBurst = new EmissionSetting.Burst();
            topBurst.time = 0;
            topBurst.setCount(NumberFunction.constant(1));
            topParent.config.emission.getBursts().add(topBurst);
            topParent.config.subEmitters.setEnable(true);
            var topToB = new SubEmittersSetting.Emitter();
            topToB.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
            topToB.setHierarchyTarget(new TransformRef(midChild.transform()));
            topToB.setEvent(SubEmittersSetting.Event.Birth);
            topToB.setFollowParent(false);
            topParent.config.subEmitters.getEmitters().add(topToB);

            var fx3 = new FX();
            fx3.getFxData().objects().add(topParent);
            fx3.getFxData().objects().add(midChild);
            fx3.getFxData().objects().add(grandChild);
            fx3.createInternalRuntime().emit(executor);

            for (int i = 0; i < 4; i++) pm.tick();
            var bCopies = findEmittersByName(pm, "nested_b");
            ctx.check("nested hierarchy spawned B copy", bCopies.size() == 1, 1, bCopies.size());
            ctx.check("nested child template C did NOT auto-play when B spawned",
                    findEmittersByName(pm, "nested_c").isEmpty(), 0, findEmittersByName(pm, "nested_c").size());
            if (bCopies.size() == 1) {
                bCopies.getFirst().triggerSubEmitter(0, SubEmitterSnapshot.at(new Vector3f()));
                pm.tick();
                ctx.check("nested B can trigger its child template C on demand",
                        findEmittersByName(pm, "nested_c").size() == 1, 1, findEmittersByName(pm, "nested_c").size());
            }
            pm.clear();
        })

        .step("2C-1: Trails Ribbon mode (ribbonCount, attachRibbonsToTransform, no per-particle trails)", ctx -> {
            var emitter = baseEmitter();
            emitter.config.setStartLifetime(NumberFunction.constant(40f));
            emitter.config.setStartSpeed(NumberFunction.constant(0f));
            emitter.config.forceOverLifetime.setEnable(true);
            emitter.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Velocity);
            emitter.config.forceOverLifetime.setForce(new NumberFunction3(20f, 0f, 0f)); // +1/tick
            emitter.config.trails.setEnable(true);
            emitter.config.trails.setTrailType(TrailsSetting.TrailType.TRAIL);
            emitter.config.trails.setMode(TrailsSetting.Mode.Ribbon);
            emitter.config.trails.setRibbonCount(2);
            emitter.config.trails.setAttachRibbonsToTransform(false);
            emitter.reset();

            // Emit 1 particle per tick for 6 ticks -> 6 distinct ages/positions along X
            for (int i = 0; i < 6; i++) {
                emitter.emit(1);
                emitter.tick();
            }
            ctx.check("Ribbon mode spawns NO per-particle TrailParticle into particles map",
                    emitter.getParticles().get(emitter.config.trails.config.particleRenderType) == null,
                    true, emitter.getParticles().get(emitter.config.trails.config.particleRenderType) == null);

            var strips = emitter.ribbonTrails().prepare(emitter, 2, false);
            ctx.check("ribbonCount=2 produces 2 interleaved strips", strips.size() == 2, 2, strips.size());
            if (strips.size() == 2) {
                var r0 = (RibbonTrailParticle) strips.get(0);
                var r1 = (RibbonTrailParticle) strips.get(1);
                r0.prepareForRender(1f);
                r1.prepareForRender(1f);
                ctx.check("strip 0 links 3 strided particles", r0.getTails().size() == 3, 3, r0.getTails().size());
                ctx.check("strip 1 links 3 strided particles", r1.getTails().size() == 3, 3, r1.getTails().size());
                // Oldest particle traveled farthest along +X, newest least -> x descends along strip
                ctx.check("strip ordered oldest -> newest",
                        r0.getTails().getPosition(0).x > r0.getTails().getPosition(2).x,
                        "p0.x > p2.x", r0.getTails().getPosition(0).x + " vs " + r0.getTails().getPosition(2).x);
            }

            // Single particle with attachRibbonsToTransform=true connects to emitter transform position
            var single = baseEmitter();
            single.transform().localPosition(new Vector3f(10f, 0f, 0f));
            single.config.setStartLifetime(NumberFunction.constant(40f));
            single.config.setStartSpeed(NumberFunction.constant(20f));
            single.config.shape.setEnable(false);
            single.config.trails.setEnable(true);
            single.config.trails.setMode(TrailsSetting.Mode.Ribbon);
            single.config.trails.setAttachRibbonsToTransform(true);
            single.reset();
            single.emit(1);
            single.tick();
            var attached = single.ribbonTrails().prepare(single, 1, true);
            ctx.check("attachRibbonsToTransform=true builds strip for 1 particle", attached.size() == 1, 1, attached.size());
            if (attached.size() == 1) {
                var strip = (RibbonTrailParticle) attached.getFirst();
                strip.prepareForRender(1f);
                ctx.check("attached strip has 2 vertices (particle + emitter transform)",
                        strip.getTails().size() == 2, 2, strip.getTails().size());
                ctx.check("attached strip head sits at emitter transform (10,0,0)",
                        strip.getTails().getPosition(1).distance(new Vector3f(10f, 0f, 0f)) < 1e-3f,
                        "(10,0,0)", strip.getTails().getPosition(1));
            }
        })

        .step("2C-2: Trails worldSpace=false (Local space) vs true + rising lifetime window", ctx -> {
            // Local space emitter, default worldSpace=false: moving emitter moves entire trail
            var localEmitter = baseEmitter();
            localEmitter.config.setSimulationSpace(ParticleConfig.Space.Local);
            localEmitter.config.setStartLifetime(NumberFunction.constant(40f));
            localEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            localEmitter.config.forceOverLifetime.setEnable(true);
            localEmitter.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Velocity);
            localEmitter.config.forceOverLifetime.setForce(new NumberFunction3(20f, 0f, 0f));
            localEmitter.config.trails.setEnable(true);
            localEmitter.config.trails.setWorldSpace(false);
            localEmitter.config.trails.config.setMinVertexDistance(0.05f);
            localEmitter.reset();
            localEmitter.emit(1);
            for (int i = 0; i < 4; i++) localEmitter.tick();
            var localTrail = (TrailParticle) localEmitter.getParticles()
                    .get(localEmitter.config.trails.config.particleRenderType).peek();
            ctx.require("local trail spawned", localTrail != null);
            float beforeX = localTrail.getTails().getPosition(0).x;
            localEmitter.transform().localPosition(new Vector3f(10f, 0f, 0f));
            float afterX = localTrail.getTails().getPosition(0).x;
            ctx.check("worldSpace=false shifts stored trail vertices rigidly with moved emitter (+10)",
                    Math.abs((afterX - beforeX) - 10f) < 1e-3f, 10f, afterX - beforeX);

            // Same emitter with worldSpace=true: moving emitter leaves recorded vertices fixed in world space
            var worldEmitter = baseEmitter();
            worldEmitter.config.setSimulationSpace(ParticleConfig.Space.Local);
            worldEmitter.config.setStartLifetime(NumberFunction.constant(40f));
            worldEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            worldEmitter.config.forceOverLifetime.setEnable(true);
            worldEmitter.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Velocity);
            worldEmitter.config.forceOverLifetime.setForce(new NumberFunction3(20f, 0f, 0f));
            worldEmitter.config.trails.setEnable(true);
            worldEmitter.config.trails.setWorldSpace(true);
            worldEmitter.config.trails.config.setMinVertexDistance(0.05f);
            worldEmitter.reset();
            worldEmitter.emit(1);
            for (int i = 0; i < 4; i++) worldEmitter.tick();
            var worldTrail = (TrailParticle) worldEmitter.getParticles()
                    .get(worldEmitter.config.trails.config.particleRenderType).peek();
            ctx.require("world trail spawned", worldTrail != null);
            float wBeforeX = worldTrail.getTails().getPosition(0).x;
            worldEmitter.transform().localPosition(new Vector3f(10f, 0f, 0f));
            float wAfterX = worldTrail.getTails().getPosition(0).x;
            ctx.check("worldSpace=true keeps recorded trail vertices fixed in world space",
                    Math.abs(wAfterX - wBeforeX) < 1e-3f, wBeforeX, wAfterX);

            // Dynamic rising lifetime curve reveals earlier recorded path non-destructively
            var curveEmitter = baseEmitter();
            curveEmitter.config.setStartLifetime(NumberFunction.constant(20f));
            curveEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            curveEmitter.config.forceOverLifetime.setEnable(true);
            curveEmitter.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Velocity);
            curveEmitter.config.forceOverLifetime.setForce(new NumberFunction3(20f, 0f, 0f));
            curveEmitter.config.trails.setEnable(true);
            curveEmitter.config.trails.config.setMinVertexDistance(0.05f);
            // Step-rising curve via two keyframes: 0.1 at t=0..0.4, rising to 1.0 by t=0.8
            var rising = new Curve(0f, 1f, 0f, 1f, 1f, "lifetime", "trail length");
            var lines = rising.getCurves().getSegments();
            lines.clear();
            lines.add(new com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2(
                    new org.joml.Vector2f(0f, 0.1f), new org.joml.Vector2f(0.2f, 0.1f),
                    new org.joml.Vector2f(0.3f, 0.1f), new org.joml.Vector2f(0.4f, 0.1f)));
            lines.add(new com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2(
                    new org.joml.Vector2f(0.4f, 0.1f), new org.joml.Vector2f(0.6f, 0.55f),
                    new org.joml.Vector2f(0.7f, 1.0f), new org.joml.Vector2f(1.0f, 1.0f)));
            curveEmitter.config.trails.setLifetime(rising);
            curveEmitter.reset();
            curveEmitter.emit(1);
            for (int i = 0; i < 8; i++) curveEmitter.tick(); // t = 0.4, window = 2 ticks -> ~3 samples
            var curveTrail = (TrailParticle) curveEmitter.getParticles()
                    .get(curveEmitter.config.trails.config.particleRenderType).peek();
            ctx.require("curve trail spawned", curveTrail != null);
            int earlyVisible = curveTrail.getRawTails().size();
            float earlyTailX = curveTrail.getRawTails().getPosition(0).x;

            for (int i = 0; i < 6; i++) curveEmitter.tick(); // t = 0.7, window = 20 ticks -> reveals back to x=0!
            int lateVisible = curveTrail.getRawTails().size();
            float lateTailX = curveTrail.getRawTails().getPosition(0).x;
            ctx.check("rising lifetime curve reveals earlier hidden path (tail moves backward toward origin)",
                    lateVisible > earlyVisible + 6 && lateTailX < earlyTailX - 1f,
                    "tailX < " + (earlyTailX - 1f), "early(" + earlyVisible + ",x=" + earlyTailX + ") -> late(" + lateVisible + ",x=" + lateTailX + ")");

            // dieWithParticles=false lets trail survive owner death and fade cleanly to !isAlive()
            var fadeEmitter = baseEmitter();
            fadeEmitter.config.setStartLifetime(NumberFunction.constant(4f));
            fadeEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            fadeEmitter.config.forceOverLifetime.setEnable(true);
            fadeEmitter.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Velocity);
            fadeEmitter.config.forceOverLifetime.setForce(new NumberFunction3(20f, 0f, 0f));
            fadeEmitter.config.trails.setEnable(true);
            fadeEmitter.config.trails.setDieWithParticles(false);
            fadeEmitter.config.trails.setLifetime(NumberFunction.constant(1f)); // 4 ticks window
            fadeEmitter.config.trails.config.setMinVertexDistance(0.05f);
            fadeEmitter.reset();
            fadeEmitter.emit(1);
            for (int i = 0; i < 6; i++) fadeEmitter.tick(); // particle died at tick 4, trail still fading
            var fadeQueue = fadeEmitter.getParticles().get(fadeEmitter.config.trails.config.particleRenderType);
            ctx.check("dieWithParticles=false keeps trail alive after particle dies",
                    fadeQueue != null && !fadeQueue.isEmpty(), true, fadeQueue != null && !fadeQueue.isEmpty());
            for (int i = 0; i < 6; i++) fadeEmitter.tick(); // trail window expires completely
            var fadeAfter = fadeEmitter.getParticles().get(fadeEmitter.config.trails.config.particleRenderType);
            ctx.check("dieWithParticles=false trail finishes cleanly once window expires",
                    fadeAfter == null || fadeAfter.isEmpty(), true, fadeAfter == null || fadeAfter.isEmpty());

            // TrailsSetting disabled-mode worldSpace NBT round-trip (resets cleanly on reuse)
            var ts = new TrailsSetting();
            ts.setEnable(false);
            ts.setWorldSpace(true);
            var saved = ValueIONbt.toTag(ts, net.minecraft.core.RegistryAccess.EMPTY);
            var reloaded = new TrailsSetting();
            ValueIONbt.fromTag(reloaded, net.minecraft.core.RegistryAccess.EMPTY, saved);
            ctx.check("TrailsSetting preserves worldSpace=true while disabled", reloaded.isWorldSpace(), true, reloaded.isWorldSpace());
            var disabledWithoutWs = new net.minecraft.nbt.CompoundTag();
            disabledWithoutWs.putBoolean("_enable", false);
            ValueIONbt.fromTag(reloaded, net.minecraft.core.RegistryAccess.EMPTY, disabledWithoutWs);
            ctx.check("TrailsSetting resets stale worldSpace to false on disabled reload without key",
                    !reloaded.isWorldSpace(), true, !reloaded.isWorldSpace());
        })

        // ---- FXEditor UI layout inspection & EN/ZH screenshots ------------------------------------
        .openModularUI("photon editor", ctx -> new ModularUI(UI.of(
                        EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                .shouldCloseOnEsc(false)
                .shouldCloseOnKeyInventory(false))
        .awaitScreen(ModularUIScreen.class)
        .awaitModularUI()
        .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
        .frames(4)
        .step("load Phase 2 showcase project (Shape Cone Volume + Texture, SubEmitters Hierarchy, Trails Ribbon)", ctx -> {
            var project = new FXProject();

            var subTarget = baseEmitter();
            subTarget.setName("SparkTemplate");

            var emitter = baseEmitter();
            emitter.setName("Phase2Emitter");

            var cone = new Cone();
            cone.setEmitFrom(Cone.EmitFrom.Volume);
            cone.setLength(4.5f);
            emitter.config.shape.setShape(cone);
            emitter.config.shape.setAlignToDirection(true);
            emitter.config.shape.setRandomDirectionAmount(0.25f);
            emitter.config.shape.setSphericalDirectionAmount(0.5f);
            emitter.config.shape.setRandomPositionAmount(0.2f);
            emitter.config.shape.getTexture().setEnable(true);
            emitter.config.shape.getTexture().setClipThreshold(0.25f);

            emitter.config.subEmitters.setEnable(true);
            var sub = new SubEmittersSetting.Emitter();
            sub.setTargetType(SubEmittersSetting.TargetType.Hierarchy);
            sub.setHierarchyTarget(new TransformRef(subTarget.transform()));
            sub.setEvent(SubEmittersSetting.Event.Birth);
            sub.setFollowParent(true);
            sub.setAlignToVelocity(true);
            sub.setShareMaxParticles(true);
            sub.setInheritMode(SubEmittersSetting.InheritMode.Particle);
            sub.setInheritColor(true);
            emitter.config.subEmitters.getEmitters().add(sub);

            emitter.config.trails.setEnable(true);
            emitter.config.trails.setTrailType(TrailsSetting.TrailType.TRAIL);
            emitter.config.trails.setMode(TrailsSetting.Mode.Ribbon);
            emitter.config.trails.setRibbonCount(3);
            emitter.config.trails.setAttachRibbonsToTransform(true);

            project.getFx().getFxData().objects().add(emitter);
            project.getFx().getFxData().objects().add(subTarget);
            editor(ctx).loadProject(project, null);
            editor(ctx).sceneView.setShapeVisible(true);
            ctx.put("uiEmitter", emitter);
            editor(ctx).inspectorView.inspect(emitter);
        })
        .frames(6)
        .step("EN: expand Shape (Cone Volume)", ctx -> {
            var shapeLabel = label(ctx, "Shape");
            ctx.require("EN Shape group visible", shapeLabel != null);
            Objects.requireNonNull(groupOf(shapeLabel)).setCollapse(false);
        })
        .frames(4)
        .step("EN: verify Shape Cone Volume layout & scroll to Shape", ctx -> {
            ctx.check("EN Cone Volume: length visible", shown(fieldRow(ctx, "length")), true, shown(fieldRow(ctx, "length")));
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN Shape: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var shapeLabel = label(ctx, "Shape");
            if (shapeLabel != null && groupOf(shapeLabel) != null) scrollToTop(groupOf(shapeLabel));
        })
        .frames(4)
        .screenshot("en_shape_module")

        .step("EN: expand Shape Texture sub-panel", ctx -> {
            var texLabel = label(ctx, "Texture");
            ctx.require("EN Shape Texture group visible", texLabel != null);
            Objects.requireNonNull(groupOf(texLabel)).setCollapse(false);
        })
        .frames(4)
        .step("EN: verify Shape Texture checkboxes & scroll to Texture", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN Shape Texture: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            ctx.check("EN Shape Texture: clipThreshold visible",
                    shown(fieldRow(ctx, "clipThreshold")), true, shown(fieldRow(ctx, "clipThreshold")));
            var texLabel = label(ctx, "Texture");
            if (texLabel != null && groupOf(texLabel) != null) scrollToTop(groupOf(texLabel));
        })
        .frames(4)
        .screenshot("en_shape_texture")

        .step("EN: collapse Shape, expand Sub Emitters (Hierarchy)", ctx -> {
            collapseIfPresent(ctx, "Shape");
            var subLabel = label(ctx, "Sub Emitters");
            ctx.require("EN Sub Emitters group visible", subLabel != null);
            Objects.requireNonNull(groupOf(subLabel)).setCollapse(false);
        })
        .frames(4)
        .step("EN: expand Sub Emitters list", ctx -> {
            var emittersRow = fieldRow(ctx, "emitters");
            ctx.require("EN emitters list configurator exists", emittersRow instanceof com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup);
            ((com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup) emittersRow).setCollapse(false);
        })
        .frames(4)
        .step("EN: verify Sub Emitters conditional fields & scroll to Sub Emitters", ctx -> {
            ctx.check("EN SubEmitters: followParent visible for Birth",
                    shown(fieldRow(ctx, "followParent")), true, shown(fieldRow(ctx, "followParent")));
            ctx.check("EN SubEmitters: shareMaxParticles visible for Hierarchy",
                    shown(fieldRow(ctx, "shareMaxParticles")), true, shown(fieldRow(ctx, "shareMaxParticles")));
            ctx.check("EN SubEmitters: tickInterval hidden for Birth",
                    !shown(fieldRow(ctx, "tickInterval")), false, shown(fieldRow(ctx, "tickInterval")));
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN SubEmitters: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var subLabel = label(ctx, "Sub Emitters");
            if (subLabel != null && groupOf(subLabel) != null) scrollToTop(groupOf(subLabel));
        })
        .frames(4)
        .screenshot("en_sub_emitters")

        .step("EN: collapse Sub Emitters, expand Trails (Ribbon)", ctx -> {
            collapseIfPresent(ctx, "Sub Emitters");
            var trailsLabel = label(ctx, "Trails");
            ctx.require("EN Trails group visible", trailsLabel != null);
            Objects.requireNonNull(groupOf(trailsLabel)).setCollapse(false);
        })
        .frames(4)
        .step("EN: verify Trails Ribbon conditional fields & scroll to Trails", ctx -> {
            ctx.check("EN Trails Ribbon: ribbonCount visible",
                    shown(fieldRow(ctx, "ribbonCount")), true, shown(fieldRow(ctx, "ribbonCount")));
            ctx.check("EN Trails Ribbon: attachRibbonsToTransform visible",
                    shown(fieldRow(ctx, "attachRibbonsToTransform")), true, shown(fieldRow(ctx, "attachRibbonsToTransform")));
            ctx.check("EN Trails Ribbon: ratio hidden in Ribbon mode",
                    !shown(fieldRow(ctx, "ratio")), false, shown(fieldRow(ctx, "ratio")));
            ctx.check("EN Trails Ribbon: worldSpace hidden in Ribbon mode",
                    !shown(fieldRow(ctx, "worldSpace")), false, shown(fieldRow(ctx, "worldSpace")));
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN Trails Ribbon: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var trailsLabel = label(ctx, "Trails");
            if (trailsLabel != null && groupOf(trailsLabel) != null) scrollToTop(groupOf(trailsLabel));
        })
        .frames(4)
        .screenshot("en_trails_ribbon")

        // Switch to Chinese and capture matching ZH screenshots + layout checks
        .step("switch to zh_cn for Chinese UI review", ctx -> switchLanguage(ctx, "zh_cn"))
        .waitUntil("zh_cn resources loaded", ctx -> ctx.mc().gui.overlay() == null)
        .frames(4)
        .step("ZH: re-inspect emitter", ctx -> {
            ParticleEmitter emitter = ctx.get("uiEmitter");
            editor(ctx).inspectorView.inspect(emitter);
        })
        .frames(6)
        .step("ZH: expand Shape", ctx -> {
            ctx.input().moveTo(10, 10);
            var shapeLabel = label(ctx, Component.translatable("ParticleConfig.shape").getString());
            ctx.require("ZH Shape group visible", shapeLabel != null);
            Objects.requireNonNull(groupOf(shapeLabel)).setCollapse(false);
        })
        .frames(4)
        .step("ZH: check Shape checkboxes and scroll to Shape", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("ZH Shape: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var shapeLabel = label(ctx, Component.translatable("ParticleConfig.shape").getString());
            if (shapeLabel != null && groupOf(shapeLabel) != null) scrollToTop(groupOf(shapeLabel));
        })
        .frames(4)
        .screenshot("zh_shape_module")

        .step("ZH: expand Shape Texture", ctx -> {
            var texLabel = label(ctx, Component.translatable("ShapeSetting.texture").getString());
            ctx.require("ZH Shape Texture group visible", texLabel != null);
            Objects.requireNonNull(groupOf(texLabel)).setCollapse(false);
        })
        .frames(4)
        .step("ZH: check Shape Texture checkboxes and scroll to Texture", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("ZH Shape Texture: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var texLabel = label(ctx, Component.translatable("ShapeSetting.texture").getString());
            if (texLabel != null && groupOf(texLabel) != null) scrollToTop(groupOf(texLabel));
        })
        .frames(4)
        .screenshot("zh_shape_texture")

        .step("ZH: collapse Shape, expand Sub Emitters", ctx -> {
            collapseIfPresent(ctx, Component.translatable("ParticleConfig.shape").getString());
            var subLabel = label(ctx, Component.translatable("ParticleConfig.subEmitters").getString());
            ctx.require("ZH Sub Emitters group visible", subLabel != null);
            Objects.requireNonNull(groupOf(subLabel)).setCollapse(false);
        })
        .frames(4)
        .step("ZH: expand Sub Emitters list", ctx -> {
            var emittersRow = fieldRow(ctx, "emitters");
            ctx.require("ZH emitters list configurator exists", emittersRow instanceof com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup);
            ((com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup) emittersRow).setCollapse(false);
        })
        .frames(4)
        .step("ZH: check Sub Emitters checkboxes and scroll to Sub Emitters", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("ZH SubEmitters: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var subLabel = label(ctx, Component.translatable("ParticleConfig.subEmitters").getString());
            if (subLabel != null && groupOf(subLabel) != null) scrollToTop(groupOf(subLabel));
        })
        .frames(4)
        .screenshot("zh_sub_emitters")

        .step("ZH: collapse Sub Emitters, expand Trails (Ribbon)", ctx -> {
            collapseIfPresent(ctx, Component.translatable("ParticleConfig.subEmitters").getString());
            var trailsLabel = label(ctx, Component.translatable("ParticleConfig.trails").getString());
            ctx.require("ZH Trails group visible", trailsLabel != null);
            Objects.requireNonNull(groupOf(trailsLabel)).setCollapse(false);
        })
        .frames(4)
        .step("ZH: check Trails checkboxes and scroll to Trails", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("ZH Trails Ribbon: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var trailsLabel = label(ctx, Component.translatable("ParticleConfig.trails").getString());
            if (trailsLabel != null && groupOf(trailsLabel) != null) scrollToTop(groupOf(trailsLabel));
        })
        .frames(4)
        .screenshot("zh_trails_ribbon")

        .teardown("clear synthetic shape texture cache", ctx -> ShapeTextureCache.clear())
        .teardown("close editor", ctx -> ctx.mc().gui.setScreen(null))
        .teardown("restore en_us language", ctx -> switchLanguage(ctx, "en_us"));
    }

    private static ParticleEmitter baseEmitter() {
        var emitter = new ParticleEmitter();
        emitter.config.setPlayOnAwake(true);
        emitter.config.setAutoRandomSeed(false);
        emitter.config.setRandomSeed(12345L);
        emitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
        return emitter;
    }

    private static List<ParticleEmitter> findEmittersByName(PhotonParticleManager pm, String name) {
        var out = new ArrayList<ParticleEmitter>();
        // the scene's particles live in LDLib2's own ParticleEngine, bucketed into ParticleGroups; Photon's own group
        // holds the FX objects
        if (sceneEngine(pm) instanceof ParticleEngineAccessor engine) {
            for (var group : engine.getParticles().values()) {
                if (!(group instanceof PhotonParticleGroup photon)) continue;
                for (var object : photon.objects()) {
                    if (object instanceof ParticleEmitter pe && name.equals(pe.getName())) {
                        out.add(pe);
                    }
                }
            }
        }
        return out;
    }

    /** The scene manager's engine — LDLib2 keeps it private, and it only exists once a level is set. */
    @Nullable
    private static ParticleEngine sceneEngine(ParticleManager pm) {
        try {
            var field = ParticleManager.class.getDeclaredField("engine");
            field.setAccessible(true);
            return (ParticleEngine) field.get(pm);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("LDLib2's ParticleManager no longer holds its engine in 'engine'", e);
        }
    }

    private static List<TileParticle> tiles(ParticleEmitter emitter) {
        var out = new ArrayList<TileParticle>();
        for (var queue : emitter.getParticles().values()) {
            for (IParticle p : queue) {
                if (p instanceof TileParticle tile && !tile.isRemoved()) {
                    out.add(tile);
                }
            }
        }
        return out;
    }

    private static void collapseIfPresent(TestContext ctx, String labelText) {
        var el = label(ctx, labelText);
        if (el != null && groupOf(el) != null) {
            groupOf(el).setCollapse(true);
        }
    }

    private static Configurator fieldRow(TestContext ctx, String fieldName) {
        return ctx.query().type(Configurator.class).list().stream()
                .map(ref -> ref.as(Configurator.class))
                .filter(c -> c.getSourceField() != null && fieldName.equals(c.getSourceField().getName()))
                .findFirst().orElse(null);
    }

    private static void switchLanguage(TestContext ctx, String code) {
        var mc = ctx.mc();
        mc.options.languageCode = code;
        mc.getLanguageManager().setSelected(code);
        mc.reloadResourcePacks();
    }
}
