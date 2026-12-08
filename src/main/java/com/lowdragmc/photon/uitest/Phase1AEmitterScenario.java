package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.NumberConfigurator;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.math.Range;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.EmptyFXObject;
import com.lowdragmc.photon.utils.ValueIONbt;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Circle;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Dot;
import com.lowdragmc.photon.client.gameobject.emitter.particle.EmitParams;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.network.chat.Component;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import static com.lowdragmc.photon.uitest.KilaUiTestKit.*;

/**
 * In-client verification of all Phase 1A features (1A-1 through 1A-8) plus FXEditor inspector UI
 * layout checks and screenshots in both English and Chinese.
 */
@LDLRegisterClient(name = "phase1a_emitter", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class Phase1AEmitterScenario implements UIScenario {

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(240_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("1A-1: simulationSpeed scales only this emitter and composes with hierarchical timeScale", ctx -> {
            var parent = new ParticleEmitter();
            parent.config.setSimulationSpeed(2f);
            parent.config.setDuration(100);
            parent.config.emission.setEmissionRate(NumberFunction.constant(0f));

            var child = new ParticleEmitter();
            child.config.setSimulationSpeed(1f);
            child.config.setDuration(100);
            child.config.emission.setEmissionRate(NumberFunction.constant(0f));
            child.transform().parent(parent.transform());

            parent.reset();
            child.reset();
            for (int i = 0; i < 5; i++) {
                parent.tick();
                child.tick();
            }
            ctx.check("parent advances 2x speed (age=10)", Math.abs(parent.getAgeF() - 10f) < 1e-4f, 10f, parent.getAgeF());
            ctx.check("child does NOT inherit parent simulationSpeed (age=5)", Math.abs(child.getAgeF() - 5f) < 1e-4f, 5f, child.getAgeF());

            // Hierarchical selfTimeScale still propagates to both
            parent.setSelfTimeScale(0.5f);
            ctx.check("parent simulationTimeScale = 0.5 * 2 = 1.0", Math.abs(parent.simulationTimeScale() - 1f) < 1e-5f, 1f, parent.simulationTimeScale());
            ctx.check("child simulationTimeScale = 0.5 * 1 = 0.5", Math.abs(child.simulationTimeScale() - 0.5f) < 1e-5f, 0.5f, child.simulationTimeScale());

            // simulationSpeed = 0 freezes emitter cleanly
            parent.config.setSimulationSpeed(0f);
            float frozenAge = parent.getAgeF();
            parent.tick();
            parent.tick();
            ctx.check("simulationSpeed=0 freezes emitter age", Math.abs(parent.getAgeF() - frozenAge) < 1e-5f, frozenAge, parent.getAgeF());
        })

        .step("1A-2: autoRandomSeed=false and randomSeed produce deterministic particle streams", ctx -> {
            var a = deterministicEmitter(424242L);
            var b = deterministicEmitter(424242L);
            var c = deterministicEmitter(999999L);
            a.reset();
            b.reset();
            c.reset();
            for (int i = 0; i < 5; i++) {
                a.tick();
                b.tick();
                c.tick();
            }
            var pa = tiles(a);
            var pb = tiles(b);
            var pc = tiles(c);
            ctx.check("same seed emits same count", pa.size() == pb.size() && pa.size() >= 4, ">=4", pa.size());
            boolean identical = true;
            for (int i = 0; i < Math.min(pa.size(), pb.size()); i++) {
                if (pa.get(i).getSimPos(1).distance(pb.get(i).getSimPos(1)) > 1e-5f
                        || Math.abs(pa.get(i).getLifetime() - pb.get(i).getLifetime()) > 1e-5f) {
                    identical = false;
                    break;
                }
            }
            ctx.check("identical seeds yield identical positions and lifetimes", identical, true, identical);
            boolean different = !pa.isEmpty() && !pc.isEmpty()
                    && (pa.getFirst().getSimPos(1).distance(pc.getFirst().getSimPos(1)) > 1e-4f
                    || Math.abs(pa.getFirst().getLifetime() - pc.getFirst().getLifetime()) > 1e-4f);
            ctx.check("different seeds diverge", different, true, different);
        })

        .step("1A-3: EmissionSetting ToggleGroup preserves config when disabled and defaults legacy NBT to enabled", ctx -> {
            var reg = Platform.getFrozenRegistry();
            var emitter = new ParticleEmitter();
            ctx.check("new EmissionSetting defaults enabled", emitter.config.emission.isEnable(), true, emitter.config.emission.isEnable());
            emitter.config.emission.setEmissionRate(NumberFunction.constant(3f));
            var burst = new EmissionSetting.Burst();
            burst.time = 0.5f;
            burst.interval = 0.25f;
            burst.setCount(NumberFunction.constant(4));
            emitter.config.emission.getBursts().add(burst);
            emitter.config.emission.setEnable(false);

            // Disabled emits nothing
            emitter.reset();
            emitter.tick();
            ctx.check("disabled EmissionSetting emits 0 particles", emitter.getParticleAmount() == 0, 0, emitter.getParticleAmount());

            // Serialization when disabled preserves rates and bursts (skipDisableSerialize == false)
            var saved = ValueIONbt.toTag(emitter.config.emission, reg);
            var restored = new EmissionSetting();
            ValueIONbt.fromTag(restored, reg, saved);
            ctx.check("disabled state roundtrips", !restored.isEnable(), false, restored.isEnable());
            ctx.check("disabled emissionRate preserved",
                    Math.abs(restored.getEmissionRate().get(0f, () -> 0f).floatValue() - 3f) < 1e-5f,
                    3f, restored.getEmissionRate().get(0f, () -> 0f).floatValue());
            ctx.check("disabled bursts preserved with float time",
                    restored.getBursts().size() == 1 && Math.abs(restored.getBursts().getFirst().time - 0.5f) < 1e-5f,
                    0.5f, restored.getBursts().isEmpty() ? -1f : restored.getBursts().getFirst().time);

            // Legacy NBT lacking "_enable" defaults to enabled = true
            var legacyTag = saved.copy();
            legacyTag.remove("_enable");
            var legacyRestored = new EmissionSetting();
            legacyRestored.setEnable(false);
            ValueIONbt.fromTag(legacyRestored, reg, legacyTag);
            ctx.check("legacy EmissionSetting NBT without _enable loads enabled", legacyRestored.isEnable(), true, legacyRestored.isEnable());

            // Runtime timeline override disables emission without mutating config
            emitter.config.emission.setEnable(true);
            emitter.reset();
            emitter.runtime().emission.enable.set(false);
            emitter.tick();
            ctx.check("runtime emission.enable override stops emission", emitter.getParticleAmount() == 0, 0, emitter.getParticleAmount());
            ctx.check("config emission.isEnable untouched", emitter.config.emission.isEnable(), true, emitter.config.emission.isEnable());
        })

        .step("1A-4 & 1A-5: float startLifetime, sub-tick path interpolation, float Burst, and DistanceMode", ctx -> {
            // Fractional startLifetime = 2.5f ticks
            var lifeEmitter = new ParticleEmitter();
            lifeEmitter.config.setStartLifetime(NumberFunction.constant(2.5f));
            lifeEmitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
            var b0 = new EmissionSetting.Burst();
            b0.time = 0f;
            b0.setCount(NumberFunction.constant(1));
            lifeEmitter.config.emission.getBursts().add(b0);
            lifeEmitter.reset();
            lifeEmitter.tick(); // age = 1.0, t = 0.4
            var lp = tiles(lifeEmitter).getFirst();
            ctx.check("float lifetime stored exactly (2.5)", Math.abs(lp.getLifetime() - 2.5f) < 1e-5f, 2.5f, lp.getLifetime());
            ctx.check("t after 1 tick is 0.4", Math.abs(lp.getT() - 0.4f) < 1e-5f, 0.4f, lp.getT());
            lifeEmitter.tick(); // age = 2.0, still alive
            ctx.check("alive at age 2.0 < 2.5", !lp.isRemoved(), false, lp.isRemoved());
            lifeEmitter.tick(); // age = 3.0 >= 2.5 (still alive on the tick crossing 2.5, dies on next check or when age >= 2.5)
            lifeEmitter.tick(); // dead
            ctx.check("dies after crossing 2.5f lifetime", lp.isRemoved(), true, lp.isRemoved());

            // Moving emitter in World space with Density mode: path interpolation distributes particles along [0, 4]
            var moveEmitter = new ParticleEmitter();
            moveEmitter.config.setSimulationSpace(ParticleConfig.Space.World);
            moveEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            moveEmitter.config.setStartLifetime(NumberFunction.constant(20f));
            moveEmitter.config.shape.setShape(new Dot());
            moveEmitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
            moveEmitter.config.emission.setDistanceMode(EmissionSetting.DistanceMode.Density);
            moveEmitter.config.emission.setDistanceRate(NumberFunction.constant(2f)); // 2 particles/block -> 8 over 4 blocks
            moveEmitter.reset();
            moveEmitter.transform().position(new Vector3f(0f, 0f, 0f));
            moveEmitter.tick(); // establish previousPosition = (0,0,0)
            moveEmitter.transform().position(new Vector3f(4f, 0f, 0f));
            moveEmitter.tick(); // move 4 blocks -> 8 particles at x = 0.5, 1.0, ..., 4.0
            var moved = tiles(moveEmitter);
            moved.sort(Comparator.comparing(p -> p.getSimPos(1).x));
            ctx.check("Density distanceRate=2 over 4 blocks emits 8 particles", moved.size() == 8, 8, moved.size());
            if (moved.size() == 8) {
                ctx.check("first interpolated particle at x=0.5", Math.abs(moved.getFirst().getSimPos(1).x - 0.5f) < 1e-4f, 0.5f, moved.getFirst().getSimPos(1).x);
                ctx.check("middle interpolated particle at x=2.0", Math.abs(moved.get(3).getSimPos(1).x - 2.0f) < 1e-4f, 2.0f, moved.get(3).getSimPos(1).x);
                ctx.check("last interpolated particle at x=4.0", Math.abs(moved.getLast().getSimPos(1).x - 4.0f) < 1e-4f, 4.0f, moved.getLast().getSimPos(1).x);
            }

            // Spacing mode (legacy): distanceRate=0.5 over 1.0 block emits 2 particles
            var spacingEmitter = new ParticleEmitter();
            spacingEmitter.config.setSimulationSpace(ParticleConfig.Space.World);
            spacingEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            spacingEmitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
            spacingEmitter.config.emission.setDistanceMode(EmissionSetting.DistanceMode.Spacing);
            spacingEmitter.config.emission.setDistanceRate(NumberFunction.constant(0.5f));
            spacingEmitter.reset();
            spacingEmitter.transform().position(new Vector3f(0f, 0f, 0f));
            spacingEmitter.tick();
            spacingEmitter.transform().position(new Vector3f(1f, 0f, 0f));
            spacingEmitter.tick();
            ctx.check("Spacing distanceRate=0.5 over 1 block emits 2 particles",
                    tiles(spacingEmitter).size() == 2, 2, tiles(spacingEmitter).size());

            // Moving while distanceRate == 0 must not burst stale accumulated distance when later enabled
            var zeroDistEmitter = new ParticleEmitter();
            zeroDistEmitter.config.setSimulationSpace(ParticleConfig.Space.World);
            zeroDistEmitter.config.setStartSpeed(NumberFunction.constant(0f));
            zeroDistEmitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
            zeroDistEmitter.config.emission.setDistanceMode(EmissionSetting.DistanceMode.Density);
            zeroDistEmitter.config.emission.setDistanceRate(NumberFunction.constant(0f));
            zeroDistEmitter.reset();
            zeroDistEmitter.transform().position(new Vector3f(0f, 0f, 0f));
            zeroDistEmitter.tick();
            zeroDistEmitter.transform().position(new Vector3f(20f, 0f, 0f));
            zeroDistEmitter.tick();
            zeroDistEmitter.config.emission.setDistanceRate(NumberFunction.constant(1f));
            zeroDistEmitter.transform().position(new Vector3f(21f, 0f, 0f));
            zeroDistEmitter.tick();
            ctx.check("distanceRate=0 resets accumulated distance (no stale burst on enable)",
                    tiles(zeroDistEmitter).size() == 1, 1, tiles(zeroDistEmitter).size());

            // Float Burst with sub-tick interval & per-trigger count resampling
            var burstEmitter = new ParticleEmitter();
            burstEmitter.config.setStartLifetime(NumberFunction.constant(20f));
            burstEmitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
            var fb = new EmissionSetting.Burst();
            fb.time = 0.5f;
            fb.interval = 0.25f;
            fb.cycles = 2;
            fb.setCount(NumberFunction.constant(1));
            burstEmitter.config.emission.getBursts().add(fb);
            burstEmitter.reset();
            burstEmitter.tick(); // [0, 1) crosses 0.5 (remainingDt=0.5) and 0.75 (remainingDt=0.25)
            var bp = tiles(burstEmitter);
            bp.sort(Comparator.comparing(TileParticle::getAge));
            ctx.check("float burst fires twice inside 1 tick", bp.size() == 2, 2, bp.size());
            if (bp.size() == 2) {
                ctx.check("second burst has sub-tick age 0.25", Math.abs(bp.get(0).getAge() - 0.25f) < 1e-4f, 0.25f, bp.get(0).getAge());
                ctx.check("first burst has sub-tick age 0.50", Math.abs(bp.get(1).getAge() - 0.50f) < 1e-4f, 0.50f, bp.get(1).getAge());
            }

            // Legacy IntTag Burst.time / interval deserialization
            var legacyBurstTag = new CompoundTag();
            legacyBurstTag.put("time", IntTag.valueOf(3));
            legacyBurstTag.put("interval", IntTag.valueOf(2));
            legacyBurstTag.put("cycles", IntTag.valueOf(4));
            legacyBurstTag.putFloat("probability", 1f);
            var loadedBurst = new EmissionSetting.Burst();
            ValueIONbt.fromTag(loadedBurst, Platform.getFrozenRegistry(), legacyBurstTag);
            ctx.check("legacy IntTag Burst.time loads as float 3.0", Math.abs(loadedBurst.time - 3f) < 1e-5f, 3f, loadedBurst.time);
            ctx.check("legacy IntTag Burst.interval loads as float 2.0", Math.abs(loadedBurst.interval - 2f) < 1e-5f, 2f, loadedBurst.interval);

            // Per-trigger Burst count resampling across multiple cycles in one step
            var resampleEmitter = new ParticleEmitter();
            resampleEmitter.config.setAutoRandomSeed(false);
            resampleEmitter.config.setRandomSeed(777L);
            resampleEmitter.config.emission.setEmissionRate(NumberFunction.constant(0f));
            var rb = new EmissionSetting.Burst();
            rb.time = 0f;
            rb.interval = 0.2f;
            rb.cycles = 5;
            rb.setCount(new RandomConstant(1f, 50f));
            resampleEmitter.config.emission.getBursts().add(rb);
            resampleEmitter.reset();
            int totalResampled = resampleEmitter.runtime().emission.getEmissionCount(resampleEmitter, resampleEmitter.getRandomSource(), 1f);
            // If count wasn't resampled per trigger, totalResampled would ALWAYS be a multiple of 5;
            // also check across several seeds to verify non-identical per-cycle counts
            boolean nonMultipleSeen = (totalResampled % 5) != 0;
            for (long seed = 1; seed <= 10 && !nonMultipleSeen; seed++) {
                resampleEmitter.config.setRandomSeed(seed);
                resampleEmitter.reset();
                int c = resampleEmitter.runtime().emission.getEmissionCount(resampleEmitter, resampleEmitter.getRandomSource(), 1f);
                if (c % 5 != 0) nonMultipleSeen = true;
            }
            ctx.check("Burst count resamples independently per trigger cycle", nonMultipleSeen, true, nonMultipleSeen);
        })

        .step("1A-6: RingBufferMode PauseUntilReplaced and LoopUntilReplaced with windDown", ctx -> {
            // PauseUntilReplaced
            var pauseRing = new ParticleEmitter();
            pauseRing.config.setMaxParticles(3);
            pauseRing.config.setStartLifetime(NumberFunction.constant(4f));
            pauseRing.config.setRingBufferMode(ParticleConfig.RingBufferMode.PauseUntilReplaced);
            pauseRing.config.emission.setEmissionRate(NumberFunction.constant(0f));
            pauseRing.reset();
            pauseRing.emit(3);
            for (int i = 0; i < 10; i++) pauseRing.tick();
            var livePause = tiles(pauseRing);
            ctx.check("PauseUntilReplaced keeps all 3 alive past lifetime", livePause.size() == 3, 3, livePause.size());
            ctx.check("PauseUntilReplaced pins T at 1.0", Math.abs(livePause.getFirst().getT() - 1f) < 1e-5f, 1f, livePause.getFirst().getT());
            var oldestBefore = livePause.getFirst();
            pauseRing.emit(1);
            pauseRing.tick();
            ctx.check("emitting 4th evicts oldest particle", oldestBefore.isRemoved(), true, oldestBefore.isRemoved());
            ctx.check("living count stays capped at maxParticles=3", tiles(pauseRing).size() == 3, 3, tiles(pauseRing).size());

            // LoopUntilReplaced with [0.2, 0.8] intro-loop-outro
            var loopRing = new ParticleEmitter();
            loopRing.config.setMaxParticles(2);
            loopRing.config.setStartLifetime(NumberFunction.constant(10f));
            loopRing.config.setRingBufferMode(ParticleConfig.RingBufferMode.LoopUntilReplaced);
            loopRing.config.setRingBufferLoopRange(Range.of(0.2f, 0.8f));
            loopRing.config.emission.setEmissionRate(NumberFunction.constant(0f));
            loopRing.reset();
            loopRing.emit(2);
            for (int i = 0; i < 20; i++) loopRing.tick();
            var liveLoop = tiles(loopRing);
            ctx.check("LoopUntilReplaced keeps both alive after 20 ticks", liveLoop.size() == 2, 2, liveLoop.size());
            float loopedT = liveLoop.getFirst().getT();
            ctx.check("LoopUntilReplaced stays within [0.2, 0.8)", loopedT >= 0.19f && loopedT < 0.81f, "[0.2, 0.8)", loopedT);
            // Emit 3rd particle: oldest exits loop and finishes outro to T=1 then dies
            var displaced = liveLoop.getFirst();
            loopRing.emit(1);
            loopRing.tick();
            ctx.check("oldest marked ring-displaced instead of instant kill", displaced.isRingDisplaced() && !displaced.isRemoved(), true, displaced.isRingDisplaced());
            for (int i = 0; i < 12; i++) loopRing.tick();
            ctx.check("displaced particle finishes outro and dies", displaced.isRemoved(), true, displaced.isRemoved());
            ctx.check("remaining 2 ring particles still loop", tiles(loopRing).size() == 2, 2, tiles(loopRing).size());

            // windDown lets remaining ring particles finish
            loopRing.windDown();
            for (int i = 0; i < 15; i++) loopRing.tick();
            ctx.check("windDown drains ring-buffer particles cleanly", tiles(loopRing).isEmpty(), 0, tiles(loopRing).size());

            // stop(false) on PauseUntilReplaced winds down ring particles and fires StopAction.Callback
            var stopRingHits = new AtomicInteger();
            var stopRing = new ParticleEmitter();
            stopRing.config.setMaxParticles(2);
            stopRing.config.setStartLifetime(NumberFunction.constant(3f));
            stopRing.config.setRingBufferMode(ParticleConfig.RingBufferMode.PauseUntilReplaced);
            stopRing.config.setStopAction(ParticleConfig.StopAction.Callback);
            stopRing.setOnStopped(stopRingHits::incrementAndGet);
            stopRing.config.emission.setEmissionRate(NumberFunction.constant(0f));
            stopRing.reset();
            stopRing.emit(2);
            for (int i = 0; i < 6; i++) stopRing.tick();
            stopRing.stop(false);
            for (int i = 0; i < 4; i++) stopRing.tick();
            ctx.check("stop(false) drains PauseUntilReplaced ring particles", tiles(stopRing).isEmpty(), 0, tiles(stopRing).size());
            ctx.check("stop(false) fires StopAction.Callback after ring drain", stopRingHits.get() == 1, 1, stopRingHits.get());
        })

        .step("1A-7: DelayMode (Emitter vs Particle) and autoPrewarm", ctx -> {
            // Emitter delay mode with fractional 3.5 ticks
            var emDelay = new ParticleEmitter();
            emDelay.config.setDelayMode(ParticleConfig.DelayMode.Emitter);
            emDelay.config.setStartDelay(NumberFunction.constant(3.5f));
            emDelay.config.setStartLifetime(NumberFunction.constant(20f));
            emDelay.config.emission.setEmissionRate(NumberFunction.constant(2f));
            emDelay.reset();
            emDelay.tick(); // remaining 2.5
            emDelay.tick(); // remaining 1.5
            emDelay.tick(); // remaining 0.5
            ctx.check("Emitter delay blocks emission for first 3 ticks", emDelay.getParticleAmount() == 0, 0, emDelay.getParticleAmount());
            ctx.check("Emitter age stays 0 during delay", Math.abs(emDelay.getAgeF()) < 1e-5f, 0f, emDelay.getAgeF());
            emDelay.tick(); // consumes 0.5 delay, 0.5 active dt -> emits 2 * 0.5 = 1 particle with delay=0
            ctx.check("Emitter emits after fractional delay elapses", tiles(emDelay).size() == 1, 1, tiles(emDelay).size());
            ctx.check("Emitter-delayed particle has particle delay=0",
                    !tiles(emDelay).isEmpty() && tiles(emDelay).getFirst().getDelay() == 0f,
                    0f, tiles(emDelay).isEmpty() ? -1f : tiles(emDelay).getFirst().getDelay());
            ctx.check("getStartDelay reflects Emitter startDelay", emDelay.getStartDelay() == 4, 4, emDelay.getStartDelay());

            // Legacy Particle delay mode
            var pDelay = new ParticleEmitter();
            pDelay.config.setDelayMode(ParticleConfig.DelayMode.Particle);
            pDelay.config.setStartDelay(NumberFunction.constant(3f));
            pDelay.config.setStartLifetime(NumberFunction.constant(20f));
            pDelay.config.emission.setEmissionRate(NumberFunction.constant(0f));
            var pb = new EmissionSetting.Burst();
            pb.time = 0f;
            pb.setCount(NumberFunction.constant(1));
            pDelay.config.emission.getBursts().add(pb);
            pDelay.reset();
            pDelay.tick();
            ctx.check("Particle delay spawns immediately with particle delay remaining",
                    tiles(pDelay).size() == 1 && tiles(pDelay).getFirst().getDelay() > 1.5f,
                    "> 1.5", tiles(pDelay).isEmpty() ? -1f : tiles(pDelay).getFirst().getDelay());
            ctx.check("getStartDelay is 0 in Particle mode", pDelay.getStartDelay() == 0, 0, pDelay.getStartDelay());

            // autoPrewarm on looping emitter starts in full steady state on tick 0
            var prewarmEmitter = new ParticleEmitter();
            prewarmEmitter.config.setLooping(true);
            prewarmEmitter.config.setDuration(20);
            prewarmEmitter.config.setAutoPrewarm(true);
            prewarmEmitter.config.setPrewarm(0);
            prewarmEmitter.config.setStartLifetime(NumberFunction.constant(40f));
            prewarmEmitter.config.emission.setEmissionRate(NumberFunction.constant(1f));
            prewarmEmitter.reset();
            prewarmEmitter.tick();
            var prewarmed = tiles(prewarmEmitter);
            float maxAge = prewarmed.stream().map(TileParticle::getAge).max(Float::compare).orElse(0f);
            ctx.check("autoPrewarm starts with steady-state particle count (>= 38)", prewarmed.size() >= 38, ">= 38", prewarmed.size());
            ctx.check("autoPrewarm ages span full lifetime horizon (>= 35)", maxAge >= 35f, ">= 35", maxAge);
        })

        .step("1A-8: playOnAwake, stopAction, play/pause/stop/simulate, and EmitParams", ctx -> {
            // playOnAwake = false stays dormant until play(), and alone does not hold the engine
            var dormant = new ParticleEmitter();
            dormant.config.setPlayOnAwake(false);
            dormant.config.emission.setEmissionRate(NumberFunction.constant(2f));
            dormant.reset();
            for (int i = 0; i < 4; i++) dormant.tick();
            ctx.check("playOnAwake=false emits 0 particles while dormant", dormant.getParticleAmount() == 0, 0, dormant.getParticleAmount());
            ctx.check("dormant emitter is not retained on its own", !dormant.isAlive(), false, dormant.isAlive());
            ctx.check("dormant emitter is not playing", !dormant.isPlaying(), false, dormant.isPlaying());
            dormant.play();
            dormant.tick();
            ctx.check("play() starts authored emission", dormant.getParticleAmount() == 2, 2, dormant.getParticleAmount());

            // pause() freezes simulation; play() resumes
            dormant.pause();
            ctx.check("isPlaybackPaused true", dormant.isPlaybackPaused(), true, dormant.isPlaybackPaused());
            float ageAtPause = dormant.getAgeF();
            dormant.tick();
            dormant.tick();
            ctx.check("pause() freezes emitter age", Math.abs(dormant.getAgeF() - ageAtPause) < 1e-5f, ageAtPause, dormant.getAgeF());
            dormant.play();
            dormant.tick();
            ctx.check("play() resumes from pause", dormant.getAgeF() > ageAtPause + 0.5f, "> " + ageAtPause, dormant.getAgeF());

            // simulate(ticks, restart)
            var simEmitter = new ParticleEmitter();
            simEmitter.config.setStartLifetime(NumberFunction.constant(20f));
            simEmitter.config.emission.setEmissionRate(NumberFunction.constant(1f));
            simEmitter.simulate(5f, true);
            ctx.check("simulate(5, true) advances age to 5", Math.abs(simEmitter.getAgeF() - 5f) < 1e-4f, 5f, simEmitter.getAgeF());
            ctx.check("simulate(5, true) leaves emitter paused", simEmitter.isPlaybackPaused(), true, simEmitter.isPlaybackPaused());
            ctx.check("simulate(5, true) emitted 5 particles", simEmitter.getParticleAmount() == 5, 5, simEmitter.getParticleAmount());

            // EmitParams full override
            var explicit = new ParticleEmitter();
            explicit.config.setPlayOnAwake(false);
            explicit.config.setSimulationSpace(ParticleConfig.Space.World);
            explicit.config.setStartSize(new NumberFunction3(0.1, 0.1, 0.1));
            explicit.config.setStartColor(NumberFunction.color(0xFFFFFFFF));
            explicit.reset();
            explicit.emit(EmitParams.create()
                    .position(3f, 4f, 5f)
                    .velocity(0.5f, 0f, 0f)
                    .startSize3D(2f, 3f, 4f)
                    .rotation3D(0f, 0f, 90f)
                    .startColor(0xFF112233)
                    .startLifetime(15.5f));
            explicit.tick(); // moves 0.5 along +X to x=3.5
            var ep = tiles(explicit).getFirst();
            ctx.check("EmitParams position+velocity applied", Math.abs(ep.getSimPos(1).x - 3.5f) < 1e-4f, 3.5f, ep.getSimPos(1).x);
            ctx.check("EmitParams size3D applied", Math.abs(ep.getRealSize(1).y - 3f) < 1e-4f, 3f, ep.getRealSize(1).y);
            ctx.check("EmitParams lifetime applied", Math.abs(ep.getLifetime() - 15.5f) < 1e-4f, 15.5f, ep.getLifetime());
            ctx.check("EmitParams rotation applied (90 deg = PI/2)", Math.abs(ep.getRealRotation(1).z - (float) (Math.PI / 2)) < 1e-3f,
                    (float) (Math.PI / 2), ep.getRealRotation(1).z);

            // StopAction: Callback, Disable, Destroy
            var cbHits = new AtomicInteger();
            var cbEmitter = new ParticleEmitter();
            cbEmitter.config.setStopAction(ParticleConfig.StopAction.Callback);
            cbEmitter.setOnStopped(cbHits::incrementAndGet);
            cbEmitter.config.setStartLifetime(NumberFunction.constant(2f));
            cbEmitter.config.emission.setEmissionRate(NumberFunction.constant(1f));
            cbEmitter.reset();
            cbEmitter.tick();
            cbEmitter.stop(false);
            ctx.check("Callback does not fire while particles still draining", cbHits.get() == 0, 0, cbHits.get());
            for (int i = 0; i < 6; i++) cbEmitter.tick();
            ctx.check("Callback fires exactly once after drain completes", cbHits.get() == 1, 1, cbHits.get());

            var disableEmitter = new ParticleEmitter();
            disableEmitter.config.setStopAction(ParticleConfig.StopAction.Disable);
            disableEmitter.config.emission.setEmissionRate(NumberFunction.constant(1f));
            disableEmitter.reset();
            disableEmitter.tick();
            disableEmitter.stop(true);
            ctx.check("StopAction.Disable deactivates emitter", !disableEmitter.isSelfActive(), false, disableEmitter.isSelfActive());

            var destroyEmitter = new ParticleEmitter();
            destroyEmitter.config.setStopAction(ParticleConfig.StopAction.Destroy);
            var childObj = new EmptyFXObject();
            childObj.transform().parent(destroyEmitter.transform());
            var grandChildObj = new EmptyFXObject();
            grandChildObj.transform().parent(childObj.transform());
            destroyEmitter.reset();
            destroyEmitter.stop(true);
            ctx.check("StopAction.Destroy removes emitter, child, and grandchild",
                    !destroyEmitter.isAlive() && !childObj.isAlive() && !grandChildObj.isAlive(),
                    true, !destroyEmitter.isAlive() && !childObj.isAlive() && !grandChildObj.isAlive());

            // Throwing stop callback does not crash tick, and reset() clears queued waitToAdded particles
            var safeCbEmitter = new ParticleEmitter();
            safeCbEmitter.config.setStopAction(ParticleConfig.StopAction.Callback);
            safeCbEmitter.setOnStopped(() -> { throw new IllegalStateException("expected test failure"); });
            safeCbEmitter.reset();
            safeCbEmitter.emit(3);
            ctx.check("emit() queues into waitToAdded before tick", safeCbEmitter.getParticleAmount() == 3, 3, safeCbEmitter.getParticleAmount());
            safeCbEmitter.reset();
            ctx.check("reset() clears queued waitToAdded particles", safeCbEmitter.getParticleAmount() == 0, 0, safeCbEmitter.getParticleAmount());
            boolean survivedThrow = true;
            try {
                safeCbEmitter.stop(true);
            } catch (RuntimeException e) {
                survivedThrow = false;
            }
            ctx.check("throwing StopAction.Callback is caught safely", survivedThrow, true, survivedThrow);

            // Toggling RendererSetting hash-keyed fields (e.g. customMask / orderInLayer) mid-flight must not strand live particles
            var maskEmitter = new ParticleEmitter();
            maskEmitter.config.setStartLifetime(NumberFunction.constant(4f));
            maskEmitter.config.emission.setEmissionRate(NumberFunction.constant(2f));
            maskEmitter.reset();
            maskEmitter.tick();
            var initialParticles = new ArrayList<>(tiles(maskEmitter));
            var agesBefore = initialParticles.stream().map(TileParticle::getAge).toList();
            ctx.check("initial particles spawned before toggling customMask", initialParticles.size() == 2, 2, initialParticles.size());
            maskEmitter.config.renderer.getCustomMask().setEnable(true);
            maskEmitter.config.renderer.setOrderInLayer(3);
            maskEmitter.tick();
            ctx.check("particles map has no duplicate stranded key after toggling customMask",
                    maskEmitter.getParticles().size() == 1, 1, maskEmitter.getParticles().size());
            boolean allAged = true;
            for (int i = 0; i < initialParticles.size(); i++) {
                if (initialParticles.get(i).getAge() - agesBefore.get(i) < 0.99f) allAged = false;
            }
            ctx.check("original particles continue aging after toggling customMask",
                    allAged, true, initialParticles.getFirst().getAge() - agesBefore.getFirst());
            maskEmitter.stop(false);
            for (int i = 0; i < 6; i++) maskEmitter.tick();
            ctx.check("original and new particles all expire cleanly after customMask toggle",
                    maskEmitter.getParticleAmount() == 0, 0, maskEmitter.getParticleAmount());
        })

        // ---- Real FXEditor UI inspection & screenshots (EN + ZH) ----
        .openModularUI("photon editor", ctx -> new ModularUI(UI.of(
                        EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                .shouldCloseOnEsc(false)
                .shouldCloseOnKeyInventory(false))
        .awaitScreen(ModularUIScreen.class)
        .awaitModularUI()
        .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
        .step("open an empty project and inspect default ParticleEmitter", ctx -> {
            editor(ctx).loadProject(FXProject.TYPE.newEmptyProject(), null);
            var emitter = new ParticleEmitter();
            emitter.setName("phase1a_demo");
            ctx.put("uiEmitter", emitter);
            editor(ctx).inspectorView.inspect(emitter);
        })
        .frames(6)
        .step("default UI hides conditional rows (randomSeed hidden, autoPrewarm & prewarm visible)", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN default: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            ctx.check("EN default: Auto Prewarm visible when looping",
                    shown(fieldRow(ctx, "autoPrewarm")), true, shown(fieldRow(ctx, "autoPrewarm")));
            ctx.check("EN default: Prewarm visible when autoPrewarm=false",
                    shown(fieldRow(ctx, "prewarm")), true, shown(fieldRow(ctx, "prewarm")));
            ctx.check("EN default: Random Seed hidden when autoRandomSeed=true",
                    !shown(fieldRow(ctx, "randomSeed")), false, shown(fieldRow(ctx, "randomSeed")));
        })
        .screenshot("en_default_main")

        .step("enable autoPrewarm, LoopUntilReplaced, fixed Random Seed, and add float Burst", ctx -> {
            ParticleEmitter emitter = ctx.get("uiEmitter");
            emitter.config.setAutoPrewarm(true);
            emitter.config.setAutoRandomSeed(false);
            emitter.config.setRandomSeed(123456L);
            emitter.config.setRingBufferMode(ParticleConfig.RingBufferMode.LoopUntilReplaced);
            emitter.config.setRingBufferLoopRange(Range.of(0.2f, 0.8f));
            emitter.config.setSimulationSpeed(1.5f);
            var burst = new EmissionSetting.Burst();
            burst.time = 0.5f;
            burst.interval = 0.25f;
            burst.cycles = 3;
            burst.setCount(NumberFunction.constant(12));
            emitter.config.emission.getBursts().add(burst);
            editor(ctx).inspectorView.inspect(emitter);
        })
        .frames(6)
        .step("conditional UI rows respond properly and Reseed button updates randomSeed", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("EN expanded: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            ctx.check("EN expanded: Prewarm hidden when autoPrewarm=true",
                    !shown(fieldRow(ctx, "prewarm")), false, shown(fieldRow(ctx, "prewarm")));
            ctx.check("EN expanded: Random Seed visible when autoRandomSeed=false",
                    shown(fieldRow(ctx, "randomSeed")), true, shown(fieldRow(ctx, "randomSeed")));
            ctx.check("EN expanded: Loop Range visible when LoopUntilReplaced",
                    label(ctx, "Loop Range") != null, "shown", "missing");
            // Click Reseed button programmatically via UI click
            var seedRow = (NumberConfigurator) fieldRow(ctx, "randomSeed");
            ctx.require("seedRow exists", seedRow != null);
            var reseedBtn = seedRow.inlineContainer.selfAndAllChildren()
                    .filter(e -> e instanceof Button).findFirst().orElse(null);
            ctx.require("Reseed button exists", reseedBtn != null);
            ctx.put("reseedBtn", reseedBtn);
        })
        .step("scroll to Simulation Space to show Ring Buffer, Random Seed + Reseed, and Emission header", ctx -> {
            var simSpaceRow = fieldRow(ctx, "simulationSpace");
            ctx.require("simulationSpace row exists", simSpaceRow != null);
            scrollToTop(simSpaceRow);
        })
        .frames(4)
        .screenshot("en_expanded_options");

        clickOn(s, "Reseed button", ctx -> ctx.get("reseedBtn"));
        s.frames(3)
        .step("Reseed button updated ParticleConfig.randomSeed", ctx -> {
            ParticleEmitter emitter = ctx.get("uiEmitter");
            ctx.check("randomSeed changed from 123456 after Reseed click",
                    emitter.config.getRandomSeed() != 123456L, "!= 123456", emitter.config.getRandomSeed());
        })
        .step("expand Emission module and Bursts list, then scroll to Emission", ctx -> {
            var emissionLabel = label(ctx, "Emission");
            ctx.require("Emission group visible", emissionLabel != null);
            var group = Objects.requireNonNull(groupOf(emissionLabel));
            group.setCollapse(false);
            var burstsLabel = label(ctx, "Bursts");
            if (burstsLabel != null && groupOf(burstsLabel) != null) {
                groupOf(burstsLabel).setCollapse(false);
            }
            scrollToTop(group);
        })
        .frames(5)
        .screenshot("en_emission_module")

        // Switch to Chinese and verify Chinese layout + screenshots
        .step("switch to zh_cn for Chinese UI review", ctx -> switchLanguage(ctx, "zh_cn"))
        .waitUntil("zh_cn resources loaded", ctx -> ctx.mc().gui.overlay() == null)
        .frames(4)
        .step("re-inspect ParticleEmitter in Chinese and scroll to top", ctx -> {
            ParticleEmitter emitter = ctx.get("uiEmitter");
            editor(ctx).inspectorView.inspect(emitter);
        })
        .frames(6)
        .step("scroll Chinese inspector to Duration and verify no checkbox clipped", ctx -> {
            var hidden = hiddenCheckboxes(ctx);
            ctx.check("ZH expanded: no checkbox clipped", hidden.isEmpty(), "none", hidden.toString());
            var durRow = fieldRow(ctx, "duration");
            if (durRow != null) scrollToTop(durRow);
        })
        .frames(4)
        .screenshot("zh_expanded_main")
        .step("scroll Chinese inspector to Simulation Space to show Ring Buffer + Random Seed", ctx -> {
            ctx.input().moveTo(10, 10);
            var simSpaceRow = fieldRow(ctx, "simulationSpace");
            if (simSpaceRow != null) scrollToTop(simSpaceRow);
        })
        .frames(4)
        .screenshot("zh_expanded_options")
        .step("expand Chinese Emission module and Bursts, then scroll to Emission", ctx -> {
            var emissionLabel = label(ctx, Component.translatable("ParticleConfig.emission").getString());
            ctx.require("ZH Emission group visible", emissionLabel != null);
            var group = Objects.requireNonNull(groupOf(emissionLabel));
            group.setCollapse(false);
            var burstsLabel = label(ctx, Component.translatable("EmissionSetting.bursts").getString());
            if (burstsLabel != null && groupOf(burstsLabel) != null) {
                groupOf(burstsLabel).setCollapse(false);
            }
            scrollToTop(group);
        })
        .frames(5)
        .screenshot("zh_emission_module")

        .teardown("close editor", ctx -> ctx.mc().gui.setScreen(null))
        .teardown("restore en_us language", ctx -> switchLanguage(ctx, "en_us"));
    }

    private static ParticleEmitter deterministicEmitter(long seed) {
        var emitter = new ParticleEmitter();
        emitter.config.setAutoRandomSeed(false);
        emitter.config.setRandomSeed(seed);
        emitter.config.setStartLifetime(new RandomConstant(10f, 50f));
        emitter.config.setStartSpeed(new RandomConstant(0.2f, 2.0f));
        emitter.config.shape.setShape(new Circle());
        emitter.config.emission.setEmissionRate(NumberFunction.constant(2f));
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
