package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.utils.ValueIONbt;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.gameobject.EmptyFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.aratrail.AraTrailEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.beam.BeamEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.CustomData;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.ForceOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.InheritVelocitySetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.TrailsSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.ValueSpace;
import com.lowdragmc.photon.client.gameobject.emitter.data.VelocityOverLifetimeSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.VertexAnimation;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Circle;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.ShapeArcMode;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.particle.BeamParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.TrailParticle;
import com.lowdragmc.photon.client.gameobject.particle.aratrail.AraTrailParticle;
import com.lowdragmc.photon.gui.editor.FXProject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * In-client verification of Phase 0 native Photon/LDLib2 bug fixes (A1–A9, B1–B5, C1–C2, V5→V6 DataFix).
 */
@LDLRegisterClient(name = "native_bug_fixes", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class NativeBugFixesScenario implements UIScenario {

    @Override
    public void define(ScenarioBuilder s) {
        s.step("A1: shallow copyTransformFrom preserves parent hierarchy and isolates local TRS", ctx -> {
            var parent = new EmptyFXObject();
            var child = new ParticleEmitter();
            child.transform().parent(parent.transform());
            child.transform().localPosition(new Vector3f(1f, 2f, 3f));

            var copy = (ParticleEmitter) child.copy(false);
            ctx.check("parent still has exactly 1 child", parent.transform().children().size() == 1,
                    1, parent.transform().children().size());
            ctx.check("copy has no live parent link", copy.transform().parent() == null,
                    "null", String.valueOf(copy.transform().parent()));
            ctx.check("copy keeps saved internal parentId",
                    parent.id().equals(copy.transform()._getInternalParentID()),
                    parent.id(), copy.transform()._getInternalParentID());

            copy.transform().localPosition(new Vector3f(9f, 9f, 9f));
            ctx.check("mutating copy localPosition does not mutate source",
                    child.transform().localPosition().distance(new Vector3f(1f, 2f, 3f)) < 1e-5f,
                    "(1,2,3)", child.transform().localPosition());
        })

        .step("A2: AdditionalGPUDataSetting reads particle-owned customData and zero-pads missing streams", ctx -> {
            var passEmitter = new ParticleEmitter();
            passEmitter.config.additionalGPUDataSetting.setEnable(true);
            var s0 = new CustomData();
            s0.setChannelCount(4);
            s0.getChannels().set(0, NumberFunction.constant(1f));
            s0.getChannels().set(1, NumberFunction.constant(2f));
            s0.getChannels().set(2, NumberFunction.constant(3f));
            s0.getChannels().set(3, NumberFunction.constant(4f));
            var s1 = new CustomData();
            s1.setChannelCount(4);
            s1.getChannels().set(0, NumberFunction.constant(5f));
            s1.getChannels().set(1, NumberFunction.constant(6f));
            s1.getChannels().set(2, NumberFunction.constant(7f));
            s1.getChannels().set(3, NumberFunction.constant(8f));
            passEmitter.config.additionalGPUDataSetting.customDataStreams().addAll(List.of(s0, s1));

            // Second emitter batched into the same pass has only 1 custom stream with different values
            var otherEmitter = new ParticleEmitter();
            otherEmitter.config.additionalGPUDataSetting.setEnable(true);
            var o0 = new CustomData();
            o0.setChannelCount(4);
            o0.getChannels().set(0, NumberFunction.constant(9f));
            o0.getChannels().set(1, NumberFunction.constant(10f));
            o0.getChannels().set(2, NumberFunction.constant(11f));
            o0.getChannels().set(3, NumberFunction.constant(12f));
            otherEmitter.config.additionalGPUDataSetting.customDataStreams().add(o0);

            var particle = new TileParticle(otherEmitter, otherEmitter.config);
            var gpuData = passEmitter.config.additionalGPUDataSetting;
            // Upload custom TBO record: must read from particle's own emitter (9,10,11,12), zero-padded for slots 1..3
            FloatBuffer customBuf = MemoryUtil.memAllocFloat(16);
            try {
                gpuData.uploadCustomRecord(particle, customBuf, 0f);
                customBuf.flip();
                ctx.check("custom record slot 0 reads owner emitter value x=9", Math.abs(customBuf.get(0) - 9f) < 1e-5f, 9f, customBuf.get(0));
                ctx.check("custom record slot 0 reads owner emitter value w=12", Math.abs(customBuf.get(3) - 12f) < 1e-5f, 12f, customBuf.get(3));
                ctx.check("custom record slot 1 zero-padded when owner lacks stream", Math.abs(customBuf.get(4)) < 1e-5f, 0f, customBuf.get(4));

                // Also verify Trail, AraTrail, and Beam customDataOwner routing
                var trailPass = new TrailEmitter();
                var trailOwner = new TrailEmitter();
                trailOwner.config.additionalGPUDataSetting.setEnable(true);
                var ts = new CustomData();
                ts.getChannels().set(0, NumberFunction.constant(42f));
                trailOwner.config.additionalGPUDataSetting.customDataStreams().add(ts);
                customBuf.clear();
                trailPass.config.additionalGPUDataSetting.uploadCustomRecord(new TrailParticle(trailOwner, trailOwner.config), customBuf, 0f);
                ctx.check("trail custom record routes to trail's own config (42)", Math.abs(customBuf.get(0) - 42f) < 1e-5f, 42f, customBuf.get(0));

                var araPass = new AraTrailEmitter();
                var araOwner = new AraTrailEmitter();
                araOwner.config.additionalGPUDataSetting.setEnable(true);
                var as = new CustomData();
                as.getChannels().set(0, NumberFunction.constant(55f));
                araOwner.config.additionalGPUDataSetting.customDataStreams().add(as);
                customBuf.clear();
                araPass.config.additionalGPUDataSetting.uploadCustomRecord(new AraTrailParticle(araOwner, araOwner.config), customBuf, 0f);
                ctx.check("ara-trail custom record routes to ara-trail's own config (55)", Math.abs(customBuf.get(0) - 55f) < 1e-5f, 55f, customBuf.get(0));

                var beamPass = new BeamEmitter();
                var beamOwner = new BeamEmitter();
                beamOwner.getConfig().additionalGPUDataSetting.setEnable(true);
                var bs = new CustomData();
                bs.getChannels().set(0, NumberFunction.constant(77f));
                beamOwner.getConfig().additionalGPUDataSetting.customDataStreams().add(bs);
                customBuf.clear();
                beamPass.getConfig().additionalGPUDataSetting.uploadCustomRecord(new BeamParticle(beamOwner, beamOwner.getConfig()), customBuf, 0f);
                ctx.check("beam custom record routes to beam's own config (77)", Math.abs(customBuf.get(0) - 77f) < 1e-5f, 77f, customBuf.get(0));
            } finally {
                MemoryUtil.memFree(customBuf);
            }
        })

        // 1.21's A3 (the VAT upload clobbering GL_TEXTURE_BINDING_BUFFER) cannot happen on 26.1: the table is a
        // GpuBuffer the render pass binds, with no raw texture binding to restore. What is left to pin is the buffer.
        .step("A3: the VAT table is one texel buffer, uploaded whole and made once", ctx -> {
            VertexAnimation vat = new VertexAnimation(new float[12], 1, 1);
            try {
                var buffer = vat.buffer();
                ctx.check("VAT created its table buffer", buffer != null && !buffer.isClosed(), "open buffer", buffer);
                ctx.check("the whole table is uploaded", buffer != null && buffer.size() == 12L * Float.BYTES,
                        12L * Float.BYTES, buffer == null ? -1 : buffer.size());
                ctx.check("asking again reuses it", vat.buffer() == buffer, buffer, vat.buffer());
            } finally {
                vat.dispose();
            }
        })

        .step("A7: ParticleEmitter updates primary particles before trails (same-tick death & position sync)", ctx -> {
            var emitter = baseEmitter();
            emitter.config.setStartLifetime(NumberFunction.constant(2));
            emitter.config.setStartSpeed(NumberFunction.constant(0f));
            emitter.config.forceOverLifetime.setEnable(true);
            emitter.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Velocity);
            emitter.config.forceOverLifetime.setForce(new NumberFunction3(20f, 0f, 0f)); // 1 block/tick along +X
            emitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
            var burst = new EmissionSetting.Burst();
            burst.time = 0;
            burst.setCount(NumberFunction.constant(1));
            emitter.config.emission.getBursts().add(burst);
            emitter.config.trails.setEnable(true);
            emitter.config.trails.setTrailType(TrailsSetting.TrailType.TRAIL);
            emitter.config.trails.setRatio(1f);
            emitter.config.trails.setDieWithParticles(true);
            emitter.config.trails.config.setMinVertexDistance(0.01f);

            // Tick 1 & 2: particle moves 0 -> 1 -> 2, trail tracks tile.getWorldPos(0) cleanly for partialTick interpolation
            emitter.tick();
            emitter.tick();
            var tile = (TileParticle) emitter.getParticles().get(emitter.config.particleRenderType).peek();
            var trailQueue = emitter.getParticles().get(emitter.config.trails.config.particleRenderType);
            ctx.check("tile particle spawned", tile != null);
            ctx.check("trail particle spawned", trailQueue != null && !trailQueue.isEmpty());
            if (tile != null && trailQueue != null && !trailQueue.isEmpty()) {
                var trail = (TrailParticle) trailQueue.peek();
                var tileStartPos = tile.getWorldPos(0);
                var trailLastPos = trail.getTails().getPosition(trail.getTails().size() - 1);
                ctx.check("trail newest stored vertex matches particle tick-start position for smooth interpolation",
                        tileStartPos.distance(trailLastPos) < 1e-4f, tileStartPos, trailLastPos);
                ctx.check("trail live head at partialTicks=1 matches particle end-of-tick position",
                        tile.getWorldPos(1).distance(trail.getHeadPosition(1f)) < 1e-4f, tile.getWorldPos(1), trail.getHeadPosition(1f));

                // Tick 3: tile reaches age == lifetime (2) and dies; because primary queue updates BEFORE trails,
                // trail must observe tile.isRemoved() on the VERY SAME tick (not 1 tick later).
                emitter.tick();
                ctx.check("tile particle died on tick 3", tile.isRemoved());
                ctx.check("trail observed particle death on the exact same tick (no 1-tick lag)", trail.isRemoved());
            }
        })

        .step("A9: Circle BurstSpread hits endpoints on open arc (<360) and avoids overlap on closed arc (360)", ctx -> {
            // Open arc 180 deg, 5 particles -> theta = 0, 45, 90, 135, 180 deg -> x = 1, ..., -1
            var openEmitter = baseEmitter();
            var openCircle = new Circle();
            openCircle.setRadius(1f);
            openCircle.setRadiusThickness(0f);
            openCircle.setArc(180f);
            openCircle.getShapeArc().setArcMode(ShapeArcMode.BurstSpread);
            openEmitter.config.shape.setShape(openCircle);
            openEmitter.config.shape.setScale(new NumberFunction3(1f, 1f, 1f));
            openEmitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
            var burst5 = new EmissionSetting.Burst();
            burst5.time = 0;
            burst5.setCount(NumberFunction.constant(5));
            openEmitter.config.emission.getBursts().add(burst5);
            openEmitter.tick();

            var openParticles = new ArrayList<>(openEmitter.getParticles().get(openEmitter.config.particleRenderType));
            ctx.check("5 open-arc particles spawned", openParticles.size() == 5, 5, openParticles.size());
            if (openParticles.size() == 5) {
                var first = ((TileParticle) openParticles.getFirst()).getSimPosWithoutNoise(1);
                var last = ((TileParticle) openParticles.getLast()).getSimPosWithoutNoise(1);
                ctx.check("first open-arc particle at 0 deg (+1, 0, 0)", first.distance(new Vector3f(1, 0, 0)) < 1e-4f, "(1,0,0)", first);
                ctx.check("last open-arc particle reaches 180 deg (-1, 0, 0)", last.distance(new Vector3f(-1, 0, 0)) < 1e-4f, "(-1,0,0)", last);
            }

            // Closed arc 360 deg, 4 particles -> 0, 90, 180, 270 deg (last is at (0, 0, -1), NOT (1, 0, 0))
            var closedEmitter = baseEmitter();
            var closedCircle = new Circle();
            closedCircle.setRadius(1f);
            closedCircle.setRadiusThickness(0f);
            closedCircle.setArc(360f);
            closedCircle.getShapeArc().setArcMode(ShapeArcMode.BurstSpread);
            closedEmitter.config.shape.setShape(closedCircle);
            closedEmitter.config.shape.setScale(new NumberFunction3(1f, 1f, 1f));
            closedEmitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
            var burst4 = new EmissionSetting.Burst();
            burst4.time = 0;
            burst4.setCount(NumberFunction.constant(4));
            closedEmitter.config.emission.getBursts().add(burst4);
            closedEmitter.tick();

            var closedParticles = new ArrayList<>(closedEmitter.getParticles().get(closedEmitter.config.particleRenderType));
            ctx.check("4 closed-arc particles spawned", closedParticles.size() == 4, 4, closedParticles.size());
            if (closedParticles.size() == 4) {
                var last = ((TileParticle) closedParticles.getLast()).getSimPosWithoutNoise(1);
                ctx.check("last closed-arc particle at 270 deg (0, 0, -1)", last.distance(new Vector3f(0, 0, -1)) < 1e-4f, "(0,0,-1)", last);
            }
        })

        .step("B1: ForceOverLifetime Acceleration mode integrates dv=a*dt_sec; Velocity mode stays legacy", ctx -> {
            // Acceleration mode (default), Physics module OFF
            var accelEmitter = baseEmitter();
            accelEmitter.config.physics.setEnable(false);
            accelEmitter.config.forceOverLifetime.setEnable(true);
            accelEmitter.config.forceOverLifetime.setForce(new NumberFunction3(0f, 4f, 0f)); // 4 blocks/s^2
            ctx.check("default ForceOverLifetime mode is Acceleration",
                    accelEmitter.config.forceOverLifetime.getMode() == ForceOverLifetimeSetting.Mode.Acceleration);

            var accelParticle = new TileParticle(accelEmitter, accelEmitter.config);
            for (int i = 0; i < 40; i++) accelParticle.updateTick(0.5f); // 20 ticks = 1.0 sec
            // v = a * t = 4 blocks/s = 0.2 blocks/tick
            ctx.check("acceleration mode reaches 0.2 blocks/tick after 1s",
                    Math.abs(accelParticle.getStoredVelocity().y - 0.2f) < 1e-5f, 0.2f, accelParticle.getStoredVelocity().y);

            // Velocity mode (legacy)
            var velEmitter = baseEmitter();
            velEmitter.config.forceOverLifetime.setEnable(true);
            velEmitter.config.forceOverLifetime.setMode(ForceOverLifetimeSetting.Mode.Velocity);
            velEmitter.config.forceOverLifetime.setForce(new NumberFunction3(0f, 4f, 0f));
            var velParticle = new TileParticle(velEmitter, velEmitter.config);
            for (int i = 0; i < 10; i++) velParticle.updateTick(1f);
            ctx.check("velocity mode does not accumulate stored velocity",
                    Math.abs(velParticle.getStoredVelocity().y) < 1e-6f, 0f, velParticle.getStoredVelocity().y);
            ctx.check("velocity mode moves 2.0 blocks in 10 ticks at 0.2/tick",
                    Math.abs(velParticle.getSimPosWithoutNoise(1).y - 2.0f) < 1e-4f, 2.0f, velParticle.getSimPosWithoutNoise(1).y);

            // Serialization roundtrip preserves Velocity mode
            var nbt = ValueIONbt.toTag(velEmitter.config, Platform.getFrozenRegistry());
            var reloaded = new ParticleConfig();
            ValueIONbt.fromTag(reloaded, Platform.getFrozenRegistry(), nbt);
            ctx.check("ForceOverLifetime.Mode.Velocity survives NBT roundtrip",
                    reloaded.forceOverLifetime.getMode() == ForceOverLifetimeSetting.Mode.Velocity,
                    ForceOverLifetimeSetting.Mode.Velocity, reloaded.forceOverLifetime.getMode());
        })

        .step("B2: VelocityOverLifetime radial uses offset+0.05 scale without noise, orbital preserves radius", ctx -> {
            var radialEmitter = baseEmitter();
            radialEmitter.config.velocityOverLifetime.setEnable(true);
            radialEmitter.config.velocityOverLifetime.setSpace(ValueSpace.Local);
            radialEmitter.config.velocityOverLifetime.setOffset(new NumberFunction3(2f, 0f, 0f));
            radialEmitter.config.velocityOverLifetime.setRadial(NumberFunction.constant(4f)); // 4 blocks/s = 0.2/tick
            radialEmitter.config.noise.setEnable(true);
            radialEmitter.config.noise.setPosition(new NumberFunction3(5f, 5f, 5f));

            var radialParticle = new TileParticle(radialEmitter, radialEmitter.config);
            radialParticle.setSimPos(0f, 0f, 0f, true);
            var vRad = radialParticle.getRealVelocity(1f);
            ctx.check("radial velocity points away from offset (2,0,0) at 0.2 blocks/tick, unaffected by noise",
                    vRad.distance(new Vector3f(-0.2f, 0f, 0f)) < 1e-4f, "(-0.2,0,0)", vRad);

            var orbitalEmitter = baseEmitter();
            orbitalEmitter.config.velocityOverLifetime.setEnable(true);
            orbitalEmitter.config.velocityOverLifetime.setOrbitalMode(VelocityOverLifetimeSetting.OrbitalMode.AngularVelocity);
            orbitalEmitter.config.velocityOverLifetime.setOffset(new NumberFunction3(1f, 0f, 0f));
            orbitalEmitter.config.velocityOverLifetime.setOrbital(new NumberFunction3(2f, 3f, 1.5f));

            var orbitalParticle = new TileParticle(orbitalEmitter, orbitalEmitter.config);
            orbitalParticle.setSimPos(3f, 1f, -1f, true);
            var center = new Vector3f(1f, 0f, 0f);
            float r0 = new Vector3f(3f, 1f, -1f).sub(center).length();
            for (int i = 0; i < 40; i++) orbitalParticle.updateTick(0.5f);
            float r1 = orbitalParticle.getSimPosWithoutNoise(1).sub(center).length();
            ctx.check("multi-axis 3D orbital rotation at dt=0.5 preserves exact radius",
                    Math.abs(r1 - r0) < 1e-3f, r0, r1);
        })

        .step("B3: no phantom setup tick, InheritVelocity order/Local-skip, and timeScale-normalized emitter velocity", ctx -> {
            // No phantom update(1f) during setup()
            var delayEmitter = baseEmitter();
            delayEmitter.config.setStartSpeed(NumberFunction.constant(2f));
            delayEmitter.config.setDelayMode(ParticleConfig.DelayMode.Particle);
            delayEmitter.config.setStartDelay(NumberFunction.constant(5));
            delayEmitter.config.physics.setEnable(true);
            delayEmitter.config.setGravityModifier(NumberFunction.constant(2f));
            var delayParticle = new TileParticle(delayEmitter, delayEmitter.config);
            ctx.check("particle spawns at exact origin without phantom tick displacement",
                    delayParticle.getSimPosWithoutNoise(1).length() < 1e-6f, "(0,0,0)", delayParticle.getSimPosWithoutNoise(1));
            delayParticle.updateTick(1f);
            ctx.check("delayed particle stays stationary during delay",
                    delayParticle.getSimPosWithoutNoise(1).length() < 1e-6f, "(0,0,0)", delayParticle.getSimPosWithoutNoise(1));

            // Emitter.velocity normalized by timeScale() so distance emission is exact under slow-mo
            var movingEmitter = baseEmitter();
            movingEmitter.config.setSimulationSpace(ParticleConfig.Space.World);
            movingEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            movingEmitter.config.emission.setDistanceMode(EmissionSetting.DistanceMode.Spacing);
            movingEmitter.config.emission.setDistanceRate(NumberFunction.constant(10f));
            movingEmitter.config.inheritVelocity.setEnable(true);
            movingEmitter.config.inheritVelocity.setMode(InheritVelocitySetting.Mode.INITIAL);
            movingEmitter.config.inheritVelocity.setMultiply(NumberFunction.constant(1f));
            movingEmitter.setSelfTimeScale(0.5f);
            movingEmitter.transform().position(new Vector3f(0f, 0f, 0f));
            movingEmitter.tick(); // initializes previousPosition
            movingEmitter.transform().position(new Vector3f(0.5f, 0f, 0f));
            movingEmitter.tick(); // moved 0.5 blocks in 0.5 sim-ticks -> velocity = 1.0 blocks/sim-tick
            ctx.check("emitter velocity divided by timeScale (0.5 / 0.5 = 1.0)",
                    Math.abs(movingEmitter.getVelocity().x - 1.0f) < 1e-5f, 1.0f, movingEmitter.getVelocity().x);
            ctx.check("accumulatedDistance matches true 0.5-block move (not 0.25)",
                    Math.abs(movingEmitter.getAccumulatedDistance() - 0.5f) < 1e-5f, 0.5f, movingEmitter.getAccumulatedDistance());

            // World space + startSpeed == 0: INITIAL inherit velocity must NOT be wiped to 0!
            var inheritedParticle = new TileParticle(movingEmitter, movingEmitter.config);
            ctx.check("World INITIAL inheritVelocity survives startSpeed=0",
                    Math.abs(inheritedParticle.getStoredVelocity().x - 1.0f) < 1e-5f, 1.0f, inheritedParticle.getStoredVelocity().x);

            // Local space: inherit velocity must be skipped
            var localEmitter = baseEmitter();
            localEmitter.config.setSimulationSpace(ParticleConfig.Space.Local);
            localEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            localEmitter.config.inheritVelocity.setEnable(true);
            localEmitter.config.inheritVelocity.setMode(InheritVelocitySetting.Mode.INITIAL);
            localEmitter.transform().position(new Vector3f(0f, 0f, 0f));
            localEmitter.tick();
            localEmitter.transform().position(new Vector3f(1f, 0f, 0f));
            localEmitter.tick();
            var localParticle = new TileParticle(localEmitter, localEmitter.config);
            ctx.check("Local space skips InheritVelocity",
                    Math.abs(localParticle.getStoredVelocity().x) < 1e-6f, 0f, localParticle.getStoredVelocity().x);
        })

        .step("B5: NoiseSetting rotates Z roll and scales size multiplicatively without going negative", ctx -> {
            var emitter = baseEmitter();
            emitter.config.setStartSize(new NumberFunction3(2f, 4f, 6f));
            emitter.config.noise.setEnable(true);
            emitter.config.noise.setFrequency(3f);
            emitter.config.noise.setSize(NumberFunction.constant(5f));
            emitter.config.noise.setRotation(NumberFunction.constant(90f));

            var particle = new TileParticle(emitter, emitter.config);
            boolean allNonNegative = true;
            boolean ratiosPreserved = true;
            for (int i = 0; i < 30; i++) {
                particle.updateTick(1f);
                var sz = particle.getRealSize(1f);
                if (sz.x < 0f || sz.y < 0f || sz.z < 0f) allNonNegative = false;
                if (sz.x > 1e-4f && (Math.abs(sz.y - sz.x * 2f) > 1e-3f || Math.abs(sz.z - sz.x * 3f) > 1e-3f)) {
                    ratiosPreserved = false;
                }
            }
            var rot = particle.getRealRotation(1f);
            ctx.check("noise size never goes negative", allNonNegative);
            ctx.check("noise size preserves initialSize axis ratios (multiplicative)", ratiosPreserved);
            ctx.check("noise rotation leaves X and Y zero", Math.abs(rot.x) < 1e-5f && Math.abs(rot.y) < 1e-5f,
                    "(0,0,*)", rot);
        })

        .step("V5->V6 DataFix via FXHelper.applyVersionFixes handles versioned V5 and unversioned legacy .fx", ctx -> {
            // Build a real serialized ParticleEmitter, then strip/mutate it back to V5 shape
            var emitter = baseEmitter();
            emitter.config.forceOverLifetime.setEnable(true);
            emitter.config.velocityOverLifetime.setEnable(true);
            emitter.config.velocityOverLifetime.setRadial(NumberFunction.constant(5f));
            float p0y = 0.1f, c0y = 0.85f, c1y = 0.15f, p1y = 0.9f;
            var seg = new ListTag();
            for (float f : new float[]{0f, p0y, 0.05f, c0y, 0.95f, c1y, 1f, p1y}) seg.add(FloatTag.valueOf(f));
            var curves = new ListTag();
            curves.add(seg);
            var fx = new FX();
            fx.getFxData().objects().add(emitter);
            var fxTag = fx.serializeNBT(Platform.getFrozenRegistry());
            var cfgTag = fxTag.getCompoundOrEmpty("fxData").getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                    .getCompoundOrEmpty("data").getCompoundOrEmpty("config");
            // Simulate a V5 save: no mode on forceOverLifetime, non-1/3 curve handles on startSpeed
            cfgTag.getCompoundOrEmpty("forceOverLifetime").remove("mode");
            var speedCurveData = new CompoundTag();
            speedCurveData.putFloat("min", 0f);
            speedCurveData.putFloat("max", 10f);
            speedCurveData.putFloat("lower", 0f);
            speedCurveData.putFloat("upper", 10f);
            speedCurveData.put("curves", curves);
            var speedCurve = new CompoundTag();
            speedCurve.putString("type", "curve");
            speedCurve.put("data", speedCurveData);
            cfgTag.put("startSpeed", speedCurve);

            // Test BOTH versioned V5 AND unversioned legacy .fx
            for (boolean versioned : new boolean[]{true, false}) {
                var input = fxTag.copy();
                if (versioned) input.putInt("version", 5);
                else input.remove("version");
                var inputSnapshot = input.copy();

                var fixed = FXHelper.applyVersionFixes(input);
                String label = versioned ? "V5" : "unversioned";
                ctx.check(label + " input tag was not mutated in place", input.equals(inputSnapshot));
                ctx.check(label + " stamped to current VERSION", fixed.getIntOr("version", -1) == FXProject.VERSION,
                        FXProject.VERSION, fixed.getIntOr("version", -1));

                var loaded = new FX();
                loaded.deserializeNBT(Platform.getFrozenRegistry(), fixed);
                var loadedEmitter = (ParticleEmitter) loaded.getFxData().objects().getFirst();
                ctx.check(label + " ForceOverLifetime migrated to Velocity",
                        loadedEmitter.config.forceOverLifetime.getMode() == ForceOverLifetimeSetting.Mode.Velocity,
                        ForceOverLifetimeSetting.Mode.Velocity, loadedEmitter.config.forceOverLifetime.getMode());
                float radialVal = ((Constant) loadedEmitter.config.velocityOverLifetime.getRadial()).getNumber().floatValue();
                ctx.check(label + " radial scaled 5 -> 1", Math.abs(radialVal - 1f) < 1e-5f, 1f, radialVal);

                var loadedCurve = (Curve) loadedEmitter.config.getStartSpeed();
                var loadedSeg = loadedCurve.getCurves().getSegments().getFirst();
                float t = 0.35f;
                float u = 1f - t;
                float oldV5Y = u * u * u * p0y + 3 * u * u * t * c0y + 3 * u * t * t * c1y + t * t * t * p1y;
                float newV6Y = loadedSeg.getPoint(t).y;
                ctx.check(label + " Bezier curve matches V5 bit-for-bit at t=0.35",
                        Math.abs(newV6Y - oldV5Y) < 1e-5f, oldV5Y, newV6Y);
                // re-exported the way FXFileActions writes a .fx: the stamp keeps the fixes from running twice
                var exported = loaded.serializeNBT(Platform.getFrozenRegistry());
                exported.putInt("version", FXProject.VERSION);
                var reloaded = new FX();
                reloaded.deserializeNBT(Platform.getFrozenRegistry(), FXHelper.applyVersionFixes(exported));
                var reloadedEmitter = (ParticleEmitter) reloaded.getFxData().objects().getFirst();
                float reloadedRadial = ((Constant) reloadedEmitter.config.velocityOverLifetime.getRadial()).getNumber().floatValue();
                ctx.check(label + " re-exported effect reloads without scaling radial again",
                        Math.abs(reloadedRadial - 1f) < 1e-5f, 1f, reloadedRadial);
                float reloadedY = ((Curve) reloadedEmitter.config.getStartSpeed()).getCurves().getSegments().getFirst().getPoint(t).y;
                ctx.check(label + " re-exported curve still matches V5", Math.abs(reloadedY - oldV5Y) < 1e-5f, oldV5Y, reloadedY);
            }
        });
    }

    private static ParticleEmitter baseEmitter() {
        var emitter = new ParticleEmitter();
        emitter.config.setSimulationSpace(ParticleConfig.Space.Local);
        emitter.config.setStartSpeed(NumberFunction.constant(0f));
        emitter.config.setStartLifetime(NumberFunction.constant(100));
        emitter.config.setStartSize(new NumberFunction3(1f, 1f, 1f));
        emitter.config.shape.setPosition(new NumberFunction3(0f, 0f, 0f));
        emitter.config.shape.setScale(new NumberFunction3(0f, 0f, 0f));
        return emitter;
    }
}
