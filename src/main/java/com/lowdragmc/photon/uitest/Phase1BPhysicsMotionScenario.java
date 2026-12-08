package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.TransformRef;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.math.Range;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.utils.ValueIONbt;
import com.lowdragmc.photon.client.gameobject.EmptyFXObject;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.collider.ColliderConfig;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Dot;
import com.lowdragmc.photon.client.gameobject.emitter.particle.EmitParams;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import static com.lowdragmc.photon.uitest.KilaUiTestKit.*;

/**
 * In-client verification of all Phase 1B features (1B-1 through 1B-8) plus FXEditor inspector UI
 * layout checks and EN/ZH screenshots.
 */
@LDLRegisterClient(name = "phase1b_physics_motion", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class Phase1BPhysicsMotionScenario implements UIScenario {

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(240_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("1B-1: ForceOverLifetime.randomized resamples per step deterministically", ctx -> {
            var fixed = forceEmitter(false, 777L);
            var randA = forceEmitter(true, 777L);
            var randB = forceEmitter(true, 777L);
            fixed.reset();
            randA.reset();
            randB.reset();
            fixed.emit(1);
            randA.emit(1);
            randB.emit(1);

            List<Float> fixedDeltas = new ArrayList<>();
            List<Float> randADeltas = new ArrayList<>();
            List<Float> randBDeltas = new ArrayList<>();
            float prevFixed = 0f, prevA = 0f, prevB = 0f;
            for (int i = 0; i < 6; i++) {
                fixed.tick();
                randA.tick();
                randB.tick();
                float vf = tiles(fixed).getFirst().getStoredVelocity().x;
                float va = tiles(randA).getFirst().getStoredVelocity().x;
                float vb = tiles(randB).getFirst().getStoredVelocity().x;
                fixedDeltas.add(vf - prevFixed);
                randADeltas.add(va - prevA);
                randBDeltas.add(vb - prevB);
                prevFixed = vf;
                prevA = va;
                prevB = vb;
            }
            // Non-randomized: every step adds the exact same delta
            boolean fixedConstant = fixedDeltas.stream().allMatch(d -> Math.abs(d - fixedDeltas.getFirst()) < 1e-6f);
            ctx.check("randomized=false applies constant force per step", fixedConstant, true, fixedConstant);
            // Randomized: deltas vary across steps AND match identically under same seed
            boolean randVaries = randADeltas.stream().anyMatch(d -> Math.abs(d - randADeltas.getFirst()) > 1e-4f);
            ctx.check("randomized=true resamples force across steps", randVaries, true, randVaries);
            boolean deterministic = true;
            for (int i = 0; i < randADeltas.size(); i++) {
                if (Math.abs(randADeltas.get(i) - randBDeltas.get(i)) > 1e-6f) deterministic = false;
            }
            ctx.check("randomized=true is deterministic with fixed seed", deterministic, true, deterministic);
        })

        .step("1B-2: LimitVelocity clamps scalar, separate axes in rotated space, and applies drag without Physics", ctx -> {
            // Scalar limit (physics OFF)
            var scalar = new ParticleEmitter();
            scalar.config.setPlayOnAwake(false);
            scalar.config.physics.setEnable(false);
            scalar.config.limitVelocity.setEnable(true);
            scalar.config.limitVelocity.setSeparateAxes(false);
            scalar.config.limitVelocity.setLimit(NumberFunction.constant(4f)); // 4 blocks/s = 0.2 blocks/tick
            scalar.config.limitVelocity.setDampen(1f);
            scalar.reset();
            scalar.emit(EmitParams.create().velocity(1.0f, 0f, 0f)); // 20 blocks/s
            scalar.tick();
            float speed = tiles(scalar).getFirst().getStoredVelocity().length() * 20f;
            ctx.check("scalar LimitVelocity clamps speed to 4 blocks/s with physics OFF",
                    Math.abs(speed - 4f) < 1e-3f, 4f, speed);

            // Separate axes in World space with emitter rotated 90 deg around Y (Local sim space)
            var sep = new ParticleEmitter();
            sep.config.setPlayOnAwake(false);
            sep.config.setSimulationSpace(ParticleConfig.Space.Local);
            sep.transform().localRotation(new Quaternionf().rotateY((float) (Math.PI / 2.0)));
            sep.config.limitVelocity.setEnable(true);
            sep.config.limitVelocity.setSeparateAxes(true);
            sep.config.limitVelocity.setSpace(ValueSpace.World);
            sep.config.limitVelocity.setLimitAxes(new NumberFunction3(100f, 100f, 2f)); // World Z capped at 2 blocks/s
            sep.config.limitVelocity.setDampen(1f);
            sep.reset();
            // Sim +X rotated +90 around Y points along World -Z!
            sep.emit(EmitParams.create().velocity(0.5f, 0f, 0f)); // 10 blocks/s along World -Z
            sep.tick();
            float simVx = tiles(sep).getFirst().getStoredVelocity().x * 20f;
            ctx.check("separateAxes World space clamps sim +X (= world -Z) to 2 blocks/s",
                    Math.abs(simVx - 2f) < 1e-3f, 2f, simVx);

            // Drag scaled by size & velocity
            var dragEmitter = new ParticleEmitter();
            dragEmitter.config.setPlayOnAwake(false);
            dragEmitter.config.limitVelocity.setEnable(true);
            dragEmitter.config.limitVelocity.setDampen(0f);
            dragEmitter.config.limitVelocity.setDrag(NumberFunction.constant(1.0f));
            dragEmitter.config.limitVelocity.setMultiplyDragBySize(true);
            dragEmitter.config.limitVelocity.setMultiplyDragByVelocity(true);
            dragEmitter.reset();
            dragEmitter.emit(EmitParams.create().velocity(0.5f, 0f, 0f).startSize3D(2f, 2f, 2f));
            dragEmitter.tick();
            float afterDrag = tiles(dragEmitter).getFirst().getStoredVelocity().x * 20f;
            // v = 10 blocks/s, dt = 0.05s, dragStep = 1 * 0.05 * 100 * (pi/4 * 4) = 5*pi? Wait: 5*pi = 15.7 > 10 -> clamps to 0!
            ctx.check("drag by size & velocity^2 slows particle cleanly without reversing",
                    afterDrag >= 0f && afterDrag < 10f, "[0, 10)", afterDrag);
        })

        .step("1B-3: RotationOverLifetime & RotationBySpeed integrate AngularVelocity in Local and World space", ctx -> {
            // Local AngularVelocity: 180 deg/s over 10 ticks (= 0.5 s) = 90 deg = PI/2 rad
            var rolLocal = new ParticleEmitter();
            rolLocal.config.setPlayOnAwake(false);
            rolLocal.config.rotationOverLifetime.setEnable(true);
            rolLocal.config.rotationOverLifetime.setMode(RotationOverLifetimeSetting.Mode.AngularVelocity);
            rolLocal.config.rotationOverLifetime.setSpace(ValueSpace.Local);
            rolLocal.config.rotationOverLifetime.setRoll(NumberFunction.constant(180f));
            rolLocal.reset();
            rolLocal.emit(1);
            for (int i = 0; i < 10; i++) rolLocal.tick();
            float zRad = tiles(rolLocal).getFirst().getRealRotation(1f).z;
            ctx.check("Local AngularVelocity 180 deg/s * 0.5s = PI/2",
                    Math.abs(zRad - (float) (Math.PI / 2.0)) < 1e-3f, (float) (Math.PI / 2.0), zRad);

            // World AngularVelocity on Model render mode integrates into outer rotation (own euler stays 0)
            var rolWorld = new ParticleEmitter();
            rolWorld.config.setPlayOnAwake(false);
            rolWorld.config.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
            rolWorld.config.rotationOverLifetime.setEnable(true);
            rolWorld.config.rotationOverLifetime.setMode(RotationOverLifetimeSetting.Mode.AngularVelocity);
            rolWorld.config.rotationOverLifetime.setSpace(ValueSpace.World);
            rolWorld.config.rotationOverLifetime.setRoll(NumberFunction.constant(180f));
            rolWorld.reset();
            rolWorld.emit(1);
            for (int i = 0; i < 10; i++) rolWorld.tick();
            var wp = tiles(rolWorld).getFirst();
            ctx.check("World AngularVelocity Model leaves own euler roll at 0",
                    Math.abs(wp.getRealRotation(1f).z) < 1e-5f, 0f, wp.getRealRotation(1f).z);
            ctx.check("World AngularVelocity Model integrates outer roll to PI/2",
                    Math.abs(wp.getOuterRotation(1f).z - (float) (Math.PI / 2.0)) < 1e-3f,
                    (float) (Math.PI / 2.0), wp.getOuterRotation(1f).z);

            // RotationBySpeed AngularVelocity: speed = 10 blocks/s -> t = 1.0 -> 360 deg/s * 0.25s (5 ticks) = 90 deg
            var rbs = new ParticleEmitter();
            rbs.config.setPlayOnAwake(false);
            rbs.config.rotationBySpeed.setEnable(true);
            rbs.config.rotationBySpeed.setMode(RotationBySpeedSetting.Mode.AngularVelocity);
            rbs.config.rotationBySpeed.setSpeedRange(Range.of(0f, 10f));
            rbs.config.rotationBySpeed.setRoll(NumberFunction.constant(360f));
            rbs.reset();
            rbs.emit(EmitParams.create().velocity(0.5f, 0f, 0f)); // 10 blocks/s
            for (int i = 0; i < 5; i++) rbs.tick();
            float rbsRoll = tiles(rbs).getFirst().getRealRotation(1f).z;
            ctx.check("RotationBySpeed AngularVelocity 360 deg/s * 0.25s = PI/2",
                    Math.abs(rbsRoll - (float) (Math.PI / 2.0)) < 1e-3f, (float) (Math.PI / 2.0), rbsRoll);
        })

        .step("1B-4: ParticleConfig.gravityModifier uses Unity 9.81 m/s^2 and works with Physics disabled", ctx -> {
            var emitter = new ParticleEmitter();
            emitter.config.setPlayOnAwake(false);
            emitter.config.physics.setEnable(false);
            emitter.config.setGravityModifier(NumberFunction.constant(1f)); // 9.81 m/s^2 = 0.024525 blocks/tick^2
            emitter.reset();
            emitter.emit(EmitParams.create().velocity(0f, 0f, 0f));
            for (int i = 0; i < 20; i++) emitter.tick(); // 1 second -> vy should be -9.81/20 = -0.4905 blocks/tick
            float vyBlocksPerSec = tiles(emitter).getFirst().getStoredVelocity().y * 20f;
            ctx.check("gravityModifier=1 after 1s gives vy = -9.81 blocks/s with Physics OFF",
                    Math.abs(vyBlocksPerSec - (-9.81f)) < 1e-3f, -9.81f, vyBlocksPerSec);
        })

        .step("1B-5: EmitterVelocityMode Custom drives InheritVelocity & LifetimeByEmitterSpeed without false distance emission", ctx -> {
            var emitter = new ParticleEmitter();
            emitter.config.setSimulationSpace(ParticleConfig.Space.World);
            emitter.config.setStartSpeed(NumberFunction.constant(0f));
            emitter.config.setStartLifetime(NumberFunction.constant(10f));
            emitter.config.setEmitterVelocityMode(ParticleConfig.EmitterVelocityMode.Custom);
            emitter.config.setCustomEmitterVelocity(new Vector3f(10f, 0f, 0f)); // 10 blocks/s
            emitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
            emitter.config.emission.setDistanceRate(NumberFunction.constant(5f)); // stationary emitter must NOT distance-emit!
            emitter.config.inheritVelocity.setEnable(true);
            emitter.config.inheritVelocity.setMode(InheritVelocitySetting.Mode.INITIAL);
            emitter.config.inheritVelocity.setMultiply(NumberFunction.constant(1f));
            emitter.config.lifetimeByEmitterSpeed.setEnable(true);
            emitter.config.lifetimeByEmitterSpeed.setSpeedRange(Range.of(0f, 10f));
            emitter.config.lifetimeByEmitterSpeed.setMultiplier(NumberFunction.constant(2f));
            emitter.reset();
            emitter.tick();
            ctx.check("stationary Custom velocity does NOT trigger distance emission",
                    emitter.getParticleAmount() == 0, 0, emitter.getParticleAmount());

            // Imperative emit inherits Custom velocity (10 blocks/s = 0.5 blocks/tick) and 2x lifetime (20f)
            emitter.emit(1);
            emitter.tick();
            var p = tiles(emitter).getFirst();
            ctx.check("Custom velocity inherited (10 blocks/s)",
                    Math.abs(p.getStoredVelocity().x * 20f - 10f) < 1e-3f, 10f, p.getStoredVelocity().x * 20f);
            ctx.check("Custom velocity drives LifetimeByEmitterSpeed (20 ticks)",
                    Math.abs(p.getLifetime() - 20f) < 1e-3f, 20f, p.getLifetime());

            // Programmatic override setCustomEmitterVelocity
            emitter.setCustomEmitterVelocity(0f, 6f, 0f);
            emitter.tick();
            ctx.check("setCustomEmitterVelocity overrides runtime velocity (6 blocks/s = 0.3/tick)",
                    Math.abs(emitter.getVelocity().y * 20f - 6f) < 1e-3f, 6f, emitter.getVelocity().y * 20f);
        })

        .step("1B-6: ScalingMode Hierarchy, Local, and Shape in Local and World simulation spaces", ctx -> {
            // Parent scale = 3, Emitter localScale = 2 -> Hierarchy = 6, Local = 2, Shape = pos*6 & size*1
            for (var simSpace : List.of(ParticleConfig.Space.Local, ParticleConfig.Space.World)) {
                for (var scalingMode : ParticleConfig.ScalingMode.values()) {
                    var parent = new EmptyFXObject();
                    parent.transform().localScale(new Vector3f(3f, 3f, 3f));
                    var emitter = new ParticleEmitter();
                    emitter.transform().parent(parent.transform());
                    emitter.transform().localScale(new Vector3f(2f, 2f, 2f));
                    emitter.config.setPlayOnAwake(false);
                    emitter.config.setSimulationSpace(simSpace);
                    emitter.config.setScalingMode(scalingMode);
                    emitter.config.setStartSize(new NumberFunction3(1f, 1f, 1f));
                    emitter.config.setStartSpeed(NumberFunction.constant(0f));
                    emitter.config.shape.setShape(new Dot());
                    emitter.config.shape.setPosition(new NumberFunction3(1f, 0f, 0f)); // shape offset +1 along X
                    emitter.reset();
                    emitter.emit(1);
                    emitter.tick();
                    var p = tiles(emitter).getFirst();
                    float worldX = p.getWorldPos(1f).x;
                    var worldSize = p.getRealSize(1f).mul(p.getSpaceScale());
                    float expectedPos = scalingMode == ParticleConfig.ScalingMode.Local ? 2f : 6f;
                    float expectedSize = switch (scalingMode) {
                        case Hierarchy -> 6f;
                        case Local -> 2f;
                        case Shape -> 1f;
                    };
                    String tag = simSpace + "/" + scalingMode;
                    ctx.check(tag + " world spawn X", Math.abs(worldX - expectedPos) < 1e-3f, expectedPos, worldX);
                    ctx.check(tag + " world render size X", Math.abs(worldSize.x - expectedSize) < 1e-3f, expectedSize, worldSize.x);
                }
            }
        })

        .step("1B-7: Capsule Collider physics bounce & standalone Triggers module (with Physics OFF)", ctx -> {
            var level = ctx.level();
            ctx.require("client level available", level != null);

            // A) Capsule Collider physics bounce
            var capBounceEmitter = new ParticleEmitter();
            capBounceEmitter.config.setPlayOnAwake(false);
            capBounceEmitter.config.setSimulationSpace(ParticleConfig.Space.World);
            capBounceEmitter.config.setStartSize(new NumberFunction3(0.2f, 0.2f, 0.2f));
            capBounceEmitter.config.physics.setEnable(true);
            capBounceEmitter.config.physics.setHasCollision(true);
            capBounceEmitter.config.physics.setBounceChance(NumberFunction.constant(1f));
            capBounceEmitter.config.physics.setBounceRate(NumberFunction.constant(1f));
            capBounceEmitter.config.physics.collision.setBlocks(false);
            capBounceEmitter.config.physics.collision.setColliders(true);

            var capsule = new ColliderObject();
            capsule.config.setShape(ColliderConfig.Shape.Capsule);
            capsule.config.setRadius(0.5f);
            capsule.config.setHeight(3.0f);
            capsule.config.setDirection(ColliderConfig.Axis.Y);
            capsule.transform().position(new Vector3f(0f, 0f, 0f));

            var fxA = new FX();
            fxA.getFxData().objects().add(capBounceEmitter);
            fxA.getFxData().objects().add(capsule);
            var rtA = fxA.createInternalRuntime();
            var exec = new CollisionBenchScenario.BenchExecutor(level, RandomSource.create(11L));
            for (var obj : rtA.objects.values()) {
                obj.setEffect(exec);
                obj.reset();
                obj.setLevel(level);
            }
            try {
                // Fire particle horizontally toward cylinder side of capsule (x=2 -> -0.5/tick)
                capBounceEmitter.emit(EmitParams.create().position(2f, 0.5f, 0f).velocity(-0.5f, 0f, 0f));
                for (int i = 0; i < 6; i++) {
                    for (var obj : rtA.objects.values()) {
                        if (obj instanceof FXObject fxObj) fxObj.tick();
                    }
                }
                var bounced = tiles(capBounceEmitter).getFirst();
                ctx.check("Capsule Collider bounces particle back along +X",
                        bounced.getStoredVelocity().x > 0.1f, "> 0.1", bounced.getStoredVelocity().x);
            } finally {
                for (var obj : rtA.objects.values()) if (obj instanceof FXObject fxObj) fxObj.remove(true);
            }

            // B) Standalone TriggersSetting (Physics OFF!) with Enter/Inside/Exit/Outside callbacks + Kill + ColliderQuery.All
            var trigEmitter = new ParticleEmitter();
            trigEmitter.config.setPlayOnAwake(false);
            trigEmitter.config.setSimulationSpace(ParticleConfig.Space.World);
            trigEmitter.config.setStartSize(new NumberFunction3(0.2f, 0.2f, 0.2f));
            trigEmitter.config.physics.setEnable(false); // Explicitly OFF!
            trigEmitter.config.triggers.setEnable(true);
            trigEmitter.config.triggers.setInside(TriggersSetting.Action.Callback);
            trigEmitter.config.triggers.setOutside(TriggersSetting.Action.Callback);
            trigEmitter.config.triggers.setEnter(TriggersSetting.Action.Callback);
            trigEmitter.config.triggers.setExit(TriggersSetting.Action.Callback);
            trigEmitter.config.triggers.setColliderQuery(TriggersSetting.ColliderQuery.All);

            var trigCap = new ColliderObject();
            trigCap.config.setShape(ColliderConfig.Shape.Capsule);
            trigCap.config.setRadius(1.0f);
            trigCap.config.setHeight(3.0f);
            trigCap.transform().position(new Vector3f(2f, 0f, 0f));

            var trigBox = new ColliderObject();
            trigBox.config.setShape(ColliderConfig.Shape.Box);
            trigBox.config.setSize(new Vector3f(2f, 2f, 2f));
            trigBox.transform().position(new Vector3f(2f, 0f, 0f));

            trigEmitter.config.triggers.getColliders().add(new TransformRef(trigCap.transform()));
            trigEmitter.config.triggers.getColliders().add(new TransformRef(trigBox.transform()));
            trigEmitter.config.triggers.getColliders().add(new TransformRef(trigCap.transform())); // duplicate entry

            // Verify TriggersSetting NBT roundtrip of List<TransformRef>
            var reg = Platform.getFrozenRegistry();
            var trigTag = ValueIONbt.toTag(trigEmitter.config.triggers, reg);
            var restoredTrig = new TriggersSetting();
            ValueIONbt.fromTag(restoredTrig, reg, trigTag);
            ctx.check("TriggersSetting colliders List<TransformRef> roundtrips through NBT",
                    restoredTrig.getColliders().size() == 3
                            && trigCap.transform().id().equals(restoredTrig.getColliders().get(0).getTransformId())
                            && trigBox.transform().id().equals(restoredTrig.getColliders().get(1).getTransformId()),
                    3, restoredTrig.getColliders().size());

            var fxB = new FX();
            fxB.getFxData().objects().add(trigEmitter);
            fxB.getFxData().objects().add(trigCap);
            fxB.getFxData().objects().add(trigBox);
            var rtB = fxB.createInternalRuntime();
            for (var obj : rtB.objects.values()) {
                obj.setEffect(exec);
                obj.reset();
                obj.setLevel(level);
            }
            var enterHits = new AtomicInteger();
            var insideHits = new AtomicInteger();
            var exitHits = new AtomicInteger();
            var outsideHits = new AtomicInteger();
            var maxMatchedColliders = new AtomicInteger();
            trigEmitter.addTriggerListener((em, ev) -> {
                switch (ev.type()) {
                    case Enter -> {
                        enterHits.addAndGet(ev.particles().size());
                        for (var cols : ev.colliders()) {
                            maxMatchedColliders.set(Math.max(maxMatchedColliders.get(), cols.size()));
                        }
                    }
                    case Inside -> insideHits.addAndGet(ev.particles().size());
                    case Exit -> exitHits.addAndGet(ev.particles().size());
                    case Outside -> outsideHits.addAndGet(ev.particles().size());
                }
            });
            try {
                // Particle flies from x = -1 across overlapping capsule+box at x = 2 to x = +5 (speed +1/tick)
                trigEmitter.emit(EmitParams.create().position(-1f, 0f, 0f).velocity(1f, 0f, 0f));
                for (int i = 0; i < 8; i++) {
                    for (var obj : rtB.objects.values()) {
                        if (obj instanceof FXObject fxObj) fxObj.tick();
                    }
                }
                ctx.check("Triggers Enter fired", enterHits.get() >= 1, ">=1", enterHits.get());
                ctx.check("Triggers Inside fired", insideHits.get() >= 1, ">=1", insideHits.get());
                ctx.check("Triggers Exit fired", exitHits.get() >= 1, ">=1", exitHits.get());
                ctx.check("Triggers Outside fired", outsideHits.get() >= 1, ">=1", outsideHits.get());
                ctx.check("ColliderQuery.All reported both overlapping colliders",
                        maxMatchedColliders.get() == 2, 2, maxMatchedColliders.get());

                // Now test Inside = Kill with Physics OFF
                trigEmitter.config.triggers.setInside(TriggersSetting.Action.Kill);
                trigEmitter.emit(EmitParams.create().position(2f, 0f, 0f).velocity(0f, 0f, 0f));
                for (var obj : rtB.objects.values()) {
                    if (obj instanceof FXObject fxObj) fxObj.tick();
                }
                // Only the first particle (now outside at x=7) survives; the newborn particle inside was killed
                ctx.check("Triggers Inside=Kill removes particle even with Physics OFF",
                        tiles(trigEmitter).size() == 1, 1, tiles(trigEmitter).size());

                // Deactivating all colliders while a particle is inside fires Exit and refreshes prevWorld
                trigEmitter.config.triggers.setInside(TriggersSetting.Action.Callback);
                int exitsBeforeDeactivate = exitHits.get();
                trigEmitter.emit(EmitParams.create().position(2f, 0f, 0f).velocity(0f, 0f, 0f));
                for (var obj : rtB.objects.values()) if (obj instanceof FXObject fxObj) fxObj.tick();
                trigCap.setSelfActive(false);
                trigBox.setSelfActive(false);
                for (var obj : rtB.objects.values()) if (obj instanceof FXObject fxObj) fxObj.tick();
                ctx.check("deactivating all colliders fires Exit for inside particle",
                        exitHits.get() > exitsBeforeDeactivate, "> " + exitsBeforeDeactivate, exitHits.get());
            } finally {
                for (var obj : rtB.objects.values()) if (obj instanceof FXObject fxObj) fxObj.remove(true);
            }

            // C) Parallel update (>= 128 particles) with LimitVelocity Custom space + Noise + Triggers
            var parEmitter = new ParticleEmitter();
            parEmitter.config.setPlayOnAwake(false);
            parEmitter.config.setParallelUpdate(true);
            parEmitter.config.setSimulationSpace(ParticleConfig.Space.World);
            parEmitter.config.setStartLifetime(NumberFunction.constant(40f));
            var customRefObj = new EmptyFXObject();
            customRefObj.transform().localRotation(new Quaternionf().rotateY((float) (Math.PI / 4.0)));
            parEmitter.config.limitVelocity.setEnable(true);
            parEmitter.config.limitVelocity.setSeparateAxes(true);
            parEmitter.config.limitVelocity.setSpace(ValueSpace.Custom);
            parEmitter.config.limitVelocity.customSpace.setTransformId(customRefObj.transform().id());
            parEmitter.config.limitVelocity.setLimitAxes(new NumberFunction3(2f, 2f, 2f));
            parEmitter.config.noise.setEnable(true);
            parEmitter.config.noise.setOctaves(2);
            var fxC = new FX();
            fxC.getFxData().objects().add(parEmitter);
            fxC.getFxData().objects().add(customRefObj);
            var rtC = fxC.createInternalRuntime();
            for (var obj : rtC.objects.values()) {
                obj.setEffect(exec);
                obj.reset();
                obj.setLevel(level);
            }
            try {
                parEmitter.emit(EmitParams.create().position(0f, 0f, 0f).velocity(1f, 0f, 0f), 160);
                for (int i = 0; i < 3; i++) {
                    for (var obj : rtC.objects.values()) if (obj instanceof FXObject fxObj) fxObj.tick();
                }
                var parParticles = tiles(parEmitter);
                boolean allFinite = parParticles.size() == 160
                        && parParticles.stream().allMatch(p -> p.getStoredVelocity().isFinite() && p.getSimPos(1f).isFinite());
                ctx.check("parallelUpdate (>=128) with LimitVelocity Custom space + Noise stays finite",
                        allFinite, true, allFinite);
            } finally {
                for (var obj : rtC.objects.values()) if (obj instanceof FXObject fxObj) fxObj.remove(true);
            }
        })

        .step("1B-8: Curl noise moves particles like a velocity: coherent, scrolling, never stored", ctx -> {
            var emitter = noiseEmitter(0f, 1f, 0f);
            emitter.emit(EmitParams.create().position(1.0f, 0.5f, 0.0f).velocity(0f, 0f, 0f));
            emitter.emit(EmitParams.create().position(1.02f, 0.5f, 0.0f).velocity(0f, 0f, 0f));
            emitter.emit(EmitParams.create().position(12.0f, -5.0f, 7.0f).velocity(0f, 0f, 0f));
            emitter.tick();
            var ps = tiles(emitter);
            var start = ps.stream().map(p -> p.getSimPos(1f)).toList();
            for (int i = 0; i < 20; i++) emitter.tick();
            var d0 = ps.get(0).getSimPos(1f).sub(start.get(0));
            var d1 = ps.get(1).getSimPos(1f).sub(start.get(1));
            var d2 = ps.get(2).getSimPos(1f).sub(start.get(2));
            ctx.check("a particle at rest drifts along the field with no scrolling (1 s at up to 2 blocks/s an axis)",
                    d0.length() > 0.05f && d0.length() < 3.6f, "0.05 .. 3.6", d0.length());
            ctx.check("nearby particles drift together", d0.distance(d1) < 0.1f, "< 0.1", d0.distance(d1));
            ctx.check("distant particles drift differently", d0.distance(d2) > d0.distance(d1) + 0.02f,
                    "> " + d0.distance(d1), d0.distance(d2));
            ctx.check("noise never ends up in the stored velocity", ps.get(0).getStoredVelocity().length() < 1e-6f,
                    0, ps.get(0).getStoredVelocity().length());

            var still = noiseEmitter(0f, 1f, 0f);
            var scrolled = noiseEmitter(4f, 1f, 0f);
            still.emit(EmitParams.create().position(3f, 1f, -2f).velocity(0f, 0f, 0f));
            scrolled.emit(EmitParams.create().position(3f, 1f, -2f).velocity(0f, 0f, 0f));
            for (int i = 0; i < 10; i++) {
                still.tick();
                scrolled.tick();
            }
            float apart = tiles(still).getFirst().getSimPos(1f).distance(tiles(scrolled).getFirst().getSimPos(1f));
            ctx.check("scrollSpeed moves the field under the particle", apart > 1e-3f, "> 1e-3", apart);

            var spinner = noiseEmitter(0f, 0f, 360f);
            spinner.emit(EmitParams.create().position(0.3f, 0.7f, 0.1f).velocity(0f, 0f, 0f));
            spinner.tick();
            var spinning = tiles(spinner).getFirst();
            float roll0 = spinning.getRealRotation(1f).z;
            for (int i = 0; i < 10; i++) spinner.tick();
            float roll10 = spinning.getRealRotation(1f).z - roll0;
            for (int i = 0; i < 10; i++) spinner.tick();
            float roll20 = spinning.getRealRotation(1f).z - roll0;
            ctx.check("rotation amount is an angular velocity: the roll keeps growing at a steady rate",
                    Math.abs(roll10) > 1e-3f && Math.abs(roll20 - 2 * roll10) < 1e-3f + Math.abs(roll10) * 0.01f,
                    "roll(20) = 2 roll(10)", roll10 + " / " + roll20);

            // Prewarm syncs scrollOffsetO so first frame has no interpolation jump; RandomConstant scrollSpeed randomizes
            var prewarmNoise = new ParticleEmitter();
            prewarmNoise.config.setLooping(true);
            prewarmNoise.config.setPrewarm(10);
            prewarmNoise.config.noise.setEnable(true);
            prewarmNoise.config.noise.setScrollSpeed(new RandomConstant(1.0f, 10.0f));
            prewarmNoise.config.setAutoRandomSeed(false);
            prewarmNoise.config.setRandomSeed(42L);
            prewarmNoise.reset();
            prewarmNoise.tick();
            float s0 = prewarmNoise.runtime().noise.getScrollOffset(0f);
            float s1 = prewarmNoise.runtime().noise.getScrollOffset(1f);
            ctx.check("prewarm syncs noise scroll origin cleanly (one-tick delta on first tick, not prewarm jump)",
                    Math.abs(s1 - s0) <= 0.55f && s1 > 0.6f, "s0~s1", "s0=" + s0 + ", s1=" + s1);
            ctx.check("RandomConstant scrollSpeed samples above lower bound",
                    s1 > 11 * 1.0f * 0.05f + 1e-3f, "> 0.55", s1);
        })

        .step("1B-8b: Field noise moves, spins and scales in Unity's units", ctx -> {
            // a flat remap makes the field exactly 0.6 everywhere; undamped at frequency 2 the gain is 2
            var plain = unitsEmitter(false);
            var modified = unitsEmitter(true);
            plain.emit(EmitParams.create().position(0.3f, 0.2f, -0.4f).velocity(0f, 0f, 0f));
            modified.emit(EmitParams.create().position(0.3f, 0.2f, -0.4f).velocity(0f, 0f, 0f));
            plain.tick();
            modified.tick();
            var particle = tiles(plain).getFirst();
            var other = tiles(modified).getFirst();
            var start = particle.getSimPos(1f);
            var otherStart = other.getSimPos(1f);
            float roll0 = particle.getRealRotation(1f).z;
            for (int i = 0; i < 10; i++) {
                plain.tick();
                modified.tick();
            }
            // 2 * field 0.6 * strength (1, 2, 0.5) * position 0.5 * gain 2 blocks/s, for 0.5 s
            var moved = particle.getSimPos(1f).sub(start);
            ctx.check("position: 2 x field x strength x amount x gain blocks per second",
                    moved.distance(new Vector3f(0.6f, 1.2f, 0.3f)) < 1e-3f, "(0.6, 1.2, 0.3)", moved);
            var otherMoved = other.getSimPos(1f).sub(otherStart);
            ctx.check("the speed modifier leaves the noise alone", otherMoved.distance(moved) < 1e-4f, moved, otherMoved);
            // field 0.6 * strength z 0.5 * 90 deg/s * gain 2 = 54 deg/s, for 0.5 s
            float roll = particle.getRealRotation(1f).z - roll0;
            ctx.check("rotation: field x strength x amount x gain degrees per second",
                    Math.abs(roll - (float) Math.toRadians(27)) < 1e-3f, Math.toRadians(27), roll);
            // 1 + field 0.6 * strength x 1 * size 0.5 * gain 2
            var size = particle.getRealSize(1f);
            ctx.check("size: multiplied by 1 + field x strength x amount x gain",
                    size.distance(new Vector3f(1.6f)) < 1e-4f, "(1.6, 1.6, 1.6)", size);
        })

        // ---- Real FXEditor UI inspection & screenshots (EN + ZH) ----
        .openModularUI("photon editor", ctx -> new ModularUI(UI.of(
                        EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                .shouldCloseOnEsc(false)
                .shouldCloseOnKeyInventory(false))
        .awaitScreen(ModularUIScreen.class)
        .awaitModularUI()
        .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
        .step("build Phase 1B showcase project with ParticleEmitter + Capsule Collider", ctx -> {
            var project = new FXProject();
            var capsule = new ColliderObject();
            capsule.setName("capsule_trigger");
            capsule.config.setShape(ColliderConfig.Shape.Capsule);
            capsule.config.setRadius(0.6f);
            capsule.config.setHeight(2.4f);
            capsule.config.setDirection(ColliderConfig.Axis.Y);
            capsule.config.setTrigger(true);
            capsule.transform().localPosition(new Vector3f(0f, 1.4f, 0f));

            var emitter = new ParticleEmitter();
            emitter.setName("phase1b_demo");
            emitter.config.setGravityModifier(NumberFunction.constant(1.0f));
            emitter.config.setScalingMode(ParticleConfig.ScalingMode.Shape);
            emitter.config.setEmitterVelocityMode(ParticleConfig.EmitterVelocityMode.Custom);
            emitter.config.setCustomEmitterVelocity(new Vector3f(2.5f, 0f, -1.0f));

            emitter.config.limitVelocity.setEnable(true);
            emitter.config.limitVelocity.setSeparateAxes(true);
            emitter.config.limitVelocity.setLimitAxes(new NumberFunction3(5f, 3f, 5f));
            emitter.config.limitVelocity.setDampen(0.75f);
            emitter.config.limitVelocity.setDrag(NumberFunction.constant(0.5f));

            emitter.config.forceOverLifetime.setEnable(true);
            emitter.config.forceOverLifetime.setRandomized(true);

            emitter.config.rotationOverLifetime.setEnable(true);
            emitter.config.rotationOverLifetime.setMode(RotationOverLifetimeSetting.Mode.AngularVelocity);
            emitter.config.rotationOverLifetime.setRoll(NumberFunction.constant(90f));

            emitter.config.triggers.setEnable(true);
            emitter.config.triggers.getColliders().add(new TransformRef(capsule.transform()));
            emitter.config.triggers.setInside(TriggersSetting.Action.Kill);
            emitter.config.triggers.setEnter(TriggersSetting.Action.Callback);
            emitter.config.triggers.setColliderQuery(TriggersSetting.ColliderQuery.All);

            emitter.config.noise.setEnable(true);
            emitter.config.noise.setQuality(NoiseSetting.Quality.Noise3D);
            emitter.config.noise.setFrequency(1.2f);
            emitter.config.noise.setScrollSpeed(NumberFunction.constant(0.5f));
            emitter.config.noise.setOctaves(3);

            project.getFx().getFxData().objects().add(emitter);
            project.getFx().getFxData().objects().add(capsule);
            editor(ctx).loadProject(project, null);
            editor(ctx).sceneView.setShapeVisible(true);
            ctx.put("uiEmitter", emitter);
            ctx.put("uiCapsule", capsule);
            editor(ctx).inspectorView.inspect(emitter);
        })
        .frames(6)
        .step("EN: verify main options visibility & scroll to Gravity Modifier / ScalingMode / EmitterVelocity", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN main: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            ctx.check("EN main: Custom Velocity visible when EmitterVelocity=Custom",
                    shown(fieldRow(ctx, "customEmitterVelocity")), true, shown(fieldRow(ctx, "customEmitterVelocity")));
            var gravRow = fieldRow(ctx, "gravityModifier");
            ctx.require("gravityModifier row exists", gravRow != null);
            scrollToTop(gravRow);
        })
        .frames(4)
        .screenshot("en_main_physics_opts")

        .step("EN: expand Limit Velocity (separateAxes) & Force Over Lifetime (randomized)", ctx -> {
            var lvLabel = label(ctx, "Limit Velocity");
            ctx.require("Limit Velocity group visible", lvLabel != null);
            var lvGroup = Objects.requireNonNull(groupOf(lvLabel));
            lvGroup.setCollapse(false);
            var folLabel = label(ctx, "Force Over Lifetime");
            if (folLabel != null && groupOf(folLabel) != null) groupOf(folLabel).setCollapse(false);
        })
        .frames(4)
        .step("EN: verify Limit Velocity & Force rows and scroll cleanly to Limit Velocity", ctx -> {
            ctx.check("EN Limit Velocity: scalar limit hidden when separateAxes=true",
                    !shown(fieldRow(ctx, "limit")), false, shown(fieldRow(ctx, "limit")));
            ctx.check("EN Limit Velocity: limitAxes visible when separateAxes=true",
                    shown(fieldRow(ctx, "limitAxes")), true, shown(fieldRow(ctx, "limitAxes")));
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN LimitVelocity+Force: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var lvLabel = label(ctx, "Limit Velocity");
            if (lvLabel != null && groupOf(lvLabel) != null) scrollToTop(groupOf(lvLabel));
        })
        .frames(4)
        .screenshot("en_limit_velocity")

        .step("EN: collapse Limit Velocity/Force, expand Triggers module", ctx -> {
            collapseIfPresent(ctx, "Limit Velocity");
            collapseIfPresent(ctx, "Force Over Lifetime");
            var trigLabel = label(ctx, "Triggers");
            ctx.require("Triggers group visible", trigLabel != null);
            var trigGroup = Objects.requireNonNull(groupOf(trigLabel));
            trigGroup.setCollapse(false);
            var colsLabel = label(ctx, "Colliders");
            if (colsLabel != null && groupOf(colsLabel) != null) groupOf(colsLabel).setCollapse(false);
        })
        .frames(4)
        .step("EN: scroll cleanly to Triggers module", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN Triggers: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var trigLabel = label(ctx, "Triggers");
            if (trigLabel != null && groupOf(trigLabel) != null) scrollToTop(groupOf(trigLabel));
        })
        .frames(4)
        .screenshot("en_triggers_module")

        .step("EN: collapse Triggers, expand Rotation Over Lifetime & Noise (3D Curl + 3 octaves)", ctx -> {
            collapseIfPresent(ctx, "Triggers");
            var rolLabel = label(ctx, "Rotation Over Lifetime");
            if (rolLabel != null && groupOf(rolLabel) != null) groupOf(rolLabel).setCollapse(false);
            var noiseLabel = label(ctx, "Noise");
            ctx.require("Noise group visible", noiseLabel != null);
            Objects.requireNonNull(groupOf(noiseLabel)).setCollapse(false);
        })
        .frames(4)
        .step("EN: verify Rotation & Noise rows and scroll to Rotation Over Lifetime", ctx -> {
            ctx.check("EN Noise: octaveMultiplier visible when octaves=3",
                    shown(fieldRow(ctx, "octaveMultiplier")), true, shown(fieldRow(ctx, "octaveMultiplier")));
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN Rotation+Noise: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var rolLabel = label(ctx, "Rotation Over Lifetime");
            if (rolLabel != null && groupOf(rolLabel) != null) scrollToTop(groupOf(rolLabel));
        })
        .frames(4)
        .screenshot("en_rotation_and_noise")

        .step("EN: scroll to Noise to show preview + octaves cleanly", ctx -> {
            var noiseLabel = label(ctx, "Noise");
            if (noiseLabel != null && groupOf(noiseLabel) != null) scrollToTop(groupOf(noiseLabel));
        })
        .frames(4)
        .screenshot("en_noise_module")

        .step("EN: inspect Capsule ColliderObject and verify conditional fields", ctx -> {
            ColliderObject capsule = ctx.get("uiCapsule");
            editor(ctx).inspectorView.inspect(capsule);
        })
        .frames(6)
        .step("EN Capsule Collider: verify Box Size hidden and Radius/Height/Direction visible", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN Capsule Collider: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            ctx.check("EN Capsule: Box Size hidden", !shown(fieldRow(ctx, "size")), false, shown(fieldRow(ctx, "size")));
            ctx.check("EN Capsule: Radius visible", shown(fieldRow(ctx, "radius")), true, shown(fieldRow(ctx, "radius")));
            ctx.check("EN Capsule: Height visible", shown(fieldRow(ctx, "height")), true, shown(fieldRow(ctx, "height")));
            ctx.check("EN Capsule: Direction visible", shown(fieldRow(ctx, "direction")), true, shown(fieldRow(ctx, "direction")));
        })
        .screenshot("en_capsule_collider")

        // Switch to Chinese and capture matching Chinese UI screenshots + layout checks
        .step("switch to zh_cn for Chinese UI review", ctx -> switchLanguage(ctx, "zh_cn"))
        .waitUntil("zh_cn resources loaded", ctx -> ctx.mc().gui.overlay() == null)
        .frames(4)
        .step("ZH: inspect ParticleEmitter main options", ctx -> {
            ParticleEmitter emitter = ctx.get("uiEmitter");
            editor(ctx).inspectorView.inspect(emitter);
        })
        .frames(6)
        .step("ZH: check no checkbox clipped and scroll to Gravity Modifier", ctx -> {
            ctx.input().moveTo(10, 10);
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("ZH main: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var gravRow = fieldRow(ctx, "gravityModifier");
            if (gravRow != null) scrollToTop(gravRow);
        })
        .frames(4)
        .screenshot("zh_main_physics_opts")

        .step("ZH: expand Limit Velocity & Force Over Lifetime", ctx -> {
            var lvLabel = label(ctx, Component.translatable("ParticleConfig.limitVelocity").getString());
            ctx.require("ZH Limit Velocity group visible", lvLabel != null);
            Objects.requireNonNull(groupOf(lvLabel)).setCollapse(false);
            var folLabel = label(ctx, Component.translatable("ParticleConfig.forceOverLifetime").getString());
            if (folLabel != null && groupOf(folLabel) != null) groupOf(folLabel).setCollapse(false);
        })
        .frames(4)
        .step("ZH: check Limit Velocity & Force checkboxes and scroll to Limit Velocity", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("ZH LimitVelocity+Force: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var lvLabel = label(ctx, Component.translatable("ParticleConfig.limitVelocity").getString());
            if (lvLabel != null && groupOf(lvLabel) != null) scrollToTop(groupOf(lvLabel));
        })
        .frames(4)
        .screenshot("zh_limit_velocity")

        .step("ZH: collapse Limit Velocity/Force and expand Triggers module", ctx -> {
            collapseIfPresent(ctx, Component.translatable("ParticleConfig.limitVelocity").getString());
            collapseIfPresent(ctx, Component.translatable("ParticleConfig.forceOverLifetime").getString());
            var trigLabel = label(ctx, Component.translatable("ParticleConfig.triggers").getString());
            ctx.require("ZH Triggers group visible", trigLabel != null);
            Objects.requireNonNull(groupOf(trigLabel)).setCollapse(false);
            var colsLabel = label(ctx, Component.translatable("TriggersSetting.colliders").getString());
            if (colsLabel != null && groupOf(colsLabel) != null) groupOf(colsLabel).setCollapse(false);
        })
        .frames(4)
        .step("ZH: scroll cleanly to Triggers module", ctx -> {
            var trigLabel = label(ctx, Component.translatable("ParticleConfig.triggers").getString());
            if (trigLabel != null && groupOf(trigLabel) != null) scrollToTop(groupOf(trigLabel));
        })
        .frames(4)
        .screenshot("zh_triggers_module")

        .step("ZH: collapse Triggers and expand Rotation Over Lifetime & Noise", ctx -> {
            collapseIfPresent(ctx, Component.translatable("ParticleConfig.triggers").getString());
            var rolLabel = label(ctx, Component.translatable("ParticleConfig.rotationOverLifetime").getString());
            if (rolLabel != null && groupOf(rolLabel) != null) groupOf(rolLabel).setCollapse(false);
            var noiseLabel = label(ctx, Component.translatable("ParticleConfig.noise").getString());
            ctx.require("ZH Noise group visible", noiseLabel != null);
            Objects.requireNonNull(groupOf(noiseLabel)).setCollapse(false);
        })
        .frames(4)
        .step("ZH: scroll cleanly to Noise module", ctx -> {
            var noiseLabel = label(ctx, Component.translatable("ParticleConfig.noise").getString());
            if (noiseLabel != null && groupOf(noiseLabel) != null) scrollToTop(groupOf(noiseLabel));
        })
        .frames(4)
        .screenshot("zh_noise_module")

        .step("ZH: inspect Capsule ColliderObject", ctx -> {
            ColliderObject capsule = ctx.get("uiCapsule");
            editor(ctx).inspectorView.inspect(capsule);
        })
        .frames(6)
        .step("ZH: check Capsule Collider checkboxes", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("ZH Capsule Collider: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
        })
        .screenshot("zh_capsule_collider")

        .teardown("close editor", ctx -> ctx.mc().gui.setScreen(null))
        .teardown("restore en_us language", ctx -> switchLanguage(ctx, "en_us"));
    }

    private static ParticleEmitter forceEmitter(boolean randomized, long seed) {
        var emitter = new ParticleEmitter();
        emitter.config.setPlayOnAwake(false);
        emitter.config.setAutoRandomSeed(false);
        emitter.config.setRandomSeed(seed);
        emitter.config.setStartSpeed(NumberFunction.constant(0f));
        emitter.config.forceOverLifetime.setEnable(true);
        emitter.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Acceleration);
        emitter.config.forceOverLifetime.setRandomized(randomized);
        emitter.config.forceOverLifetime.setForce(new NumberFunction3(
                new RandomConstant(-20f, 20f), NumberFunction.constant(0f), NumberFunction.constant(0f)));
        return emitter;
    }

    private static void collapseIfPresent(TestContext ctx, String labelText) {
        var el = label(ctx, labelText);
        if (el != null && groupOf(el) != null) {
            groupOf(el).setCollapse(true);
        }
    }

    private static ParticleEmitter noiseEmitter(float scroll, float amount, float degreesPerSecond) {
        var emitter = new ParticleEmitter();
        emitter.config.setPlayOnAwake(false);
        emitter.config.setStartLifetime(NumberFunction.constant(200f));
        emitter.config.noise.setEnable(true);
        emitter.config.noise.setQuality(NoiseSetting.Quality.Noise3D);
        emitter.config.noise.setFrequency(1.0f);
        emitter.config.noise.setOctaves(3);
        emitter.config.noise.setScrollSpeed(NumberFunction.constant(scroll));
        emitter.config.noise.setPosition(new NumberFunction3(amount, amount, amount));
        emitter.config.noise.setRotation(NumberFunction.constant(degreesPerSecond));
        emitter.reset();
        return emitter;
    }

    private static ParticleEmitter unitsEmitter(boolean zeroSpeedModifier) {
        var emitter = noiseEmitter(0f, 0.5f, 90f);
        emitter.config.setStartSize(new NumberFunction3(1f, 1f, 1f));
        var noise = emitter.config.noise;
        noise.setStrength(new NumberFunction3(1f, 2f, 0.5f));
        noise.setDamping(false);
        noise.setFrequency(2f);
        noise.setSize(NumberFunction.constant(0.5f));
        noise.getRemap().setEnable(true);
        noise.getRemap().setRemapCurve(new Curve(-1, 1, -1, 1, 0.6f, "base noise", "remap result"));
        if (zeroSpeedModifier) {
            emitter.config.velocityOverLifetime.setEnable(true);
            emitter.config.velocityOverLifetime.setSpeedModifier(NumberFunction.constant(0f));
        }
        emitter.reset();
        return emitter;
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
