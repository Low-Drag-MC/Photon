package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigList;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.syncdata.annotation.ReadOnlyManaged;
import com.lowdragmc.lowdraglib2.utils.PersistedParser;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import it.unimi.dsi.fastutil.floats.FloatList;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Pure-data emission config; the emission-count behaviour lives on the co-located {@link Runtime}
 * (its {@code enable}/{@code emissionRate}/{@code distanceRate} are timeline-overridable slots).
 *
 * @author KilaBash
 * @date 2023/6/1
 */
@OnlyIn(Dist.CLIENT)
@Setter
@Getter
public class EmissionSetting extends ToggleGroup {

    public enum Mode {
        Exacting,
        Random
    }

    public enum DistanceMode {
        /** Unity-aligned: particles emitted per block/meter travelled. */
        Density,
        /** Legacy Photon behavior: distance in blocks between consecutive emissions. */
        Spacing
    }

    @Configurable(name = "EmissionSetting.emissionRate", tips = "photon.emitter.config.emission.emissionRate")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, min = 0, defaultValue = 0.5f, curveConfig = @CurveConfig(bound = {0, 5}, xAxis = "duration", yAxis = "emission rate"))
    protected NumberFunction emissionRate = NumberFunction.constant(0.5f);

    @Configurable(name = "EmissionSetting.distanceRate", tips = "photon.emitter.config.emission.distanceRate")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, min = 0, defaultValue = 0.5f, curveConfig = @CurveConfig(bound = {0, 5}, xAxis = "duration", yAxis = "emission rate"))
    protected NumberFunction distanceRate = NumberFunction.constant(0);

    @Configurable(name = "EmissionSetting.distanceMode", tips = "photon.emitter.config.emission.distanceMode")
    protected DistanceMode distanceMode = DistanceMode.Density;

    @Configurable(name = "EmissionSetting.emissionMode", tips = "photon.emitter.config.emission.emissionMode")
    protected Mode emissionMode = Mode.Exacting;

    @Configurable(name = "EmissionSetting.bursts", tips = "photon.emitter.config.emission.bursts")
    @ConfigList(configuratorMethod = "buildBurstConfigurator", addDefaultMethod = "addDefaultBurst")
    @ReadOnlyManaged(serializeMethod = "burstsSerialize", deserializeMethod = "burstsDeserialize")
    protected List<Burst> bursts = new ArrayList<>();

    public EmissionSetting() {
        this.enable = true;
    }

    @Override
    public boolean skipDisableSerialize() {
        // Keep rates and bursts persisted even when temporarily toggled off in the inspector.
        return false;
    }

    @Override
    public void deserializeNBT(HolderLookup.@NotNull Provider provider, @NotNull CompoundTag tag) {
        // Legacy saves predating EmissionSetting extends ToggleGroup lack "_enable" and must stay enabled.
        setEnable(!tag.contains("_enable") || tag.getBoolean("_enable"));
        PersistedParser.deserializeNBT(tag, this, provider);
    }

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    /** Per-emitter runtime: timeline-overridable enable/rate slots + dt-aware sub-tick emission scheduling. */
    public static class Runtime {
        private static final float MIN_BURST_INTERVAL = 1e-4f;

        private final EmissionSetting config;
        public final RuntimeValue<Boolean> enable;
        public final RuntimeValue<NumberFunction> emissionRate;
        public final RuntimeValue<NumberFunction> distanceRate;
        public final RuntimeValue<DistanceMode> distanceMode;

        public Runtime(EmissionSetting config) {
            this.config = config;
            this.enable = new RuntimeValue<>(config::isEnable);
            this.emissionRate = new RuntimeValue<>(() -> config.emissionRate);
            this.distanceRate = new RuntimeValue<>(() -> config.distanceRate);
            this.distanceMode = new RuntimeValue<>(config::getDistanceMode);
        }

        public boolean isEnable() {
            return enable.get();
        }

        public DistanceMode getDistanceMode() {
            var mode = distanceMode.get();
            return mode == null ? DistanceMode.Density : mode;
        }

        public int getEmissionCount(ParticleEmitter particleEmitter, RandomSource randomSource) {
            return getEmissionCount(particleEmitter, randomSource, 1f);
        }

        /**
         * Emission for a simulation slice of length {@code dt} ticks starting at the emitter's current age.
         * Time-rate emission accumulates fractionally (so a scaled {@code dt} still emits whole particles);
         * bursts fire when a trigger age is crossed within the slice {@code [age, age+dt)}.
         */
        public int getEmissionCount(ParticleEmitter particleEmitter, RandomSource randomSource, float dt) {
            return collectBirthFractions(particleEmitter, randomSource, dt, 0f, null);
        }

        /**
         * Schedule all authored emissions (time-rate, distance-rate, bursts) for a slice of length {@code dt}
         * ticks during which the emitter moved {@code stepDistance} blocks. When {@code outFractions} is
         * non-null, appends one normalized birth fraction {@code [0, 1]} within the slice per emitted particle.
         */
        public int collectBirthFractions(ParticleEmitter particleEmitter, RandomSource randomSource,
                                         float dt, float stepDistance, @Nullable FloatList outFractions) {
            if (!isEnable() || dt <= 0f) {
                return 0;
            }
            var ageStart = particleEmitter.getAgeF();
            var ageEnd = ageStart + dt;
            var t = particleEmitter.getT();
            var timeValue = Math.max(0f, emissionRate.get().get(randomSource, t).floatValue());
            var distanceValue = Math.max(0f, distanceRate.get().get(randomSource, t).floatValue());

            int total = 0;
            float oldTimeAcc = particleEmitter.getEmissionRateAccum();
            float timeGain = timeValue * dt;
            float acc = oldTimeAcc + timeGain;
            int timeCount;
            if (config.emissionMode == Mode.Random) {
                int whole = (int) acc;
                float frac = acc - whole;
                acc -= whole;
                if (randomSource.nextFloat() < frac) {
                    whole += 1;
                    acc -= 1;
                }
                particleEmitter.setEmissionRateAccum(acc);
                timeCount = whole;
            } else {
                timeCount = (int) acc;
                particleEmitter.setEmissionRateAccum(acc - timeCount);
            }
            if (timeCount > 0) {
                total += timeCount;
                if (outFractions != null) {
                    for (int i = 0; i < timeCount; i++) {
                        float frac = timeGain > 1e-6f ? Math.clamp(((i + 1) - oldTimeAcc) / timeGain, 0f, 1f) : 1f;
                        outFractions.add(frac);
                    }
                }
            }

            total += collectDistanceEmissions(particleEmitter, distanceValue, stepDistance, outFractions);
            total += collectBurstEmissions(particleEmitter, randomSource, t, ageStart, ageEnd, dt, outFractions);
            return total;
        }

        private int collectDistanceEmissions(ParticleEmitter particleEmitter, float distanceValue,
                                             float stepDistance, @Nullable FloatList outFractions) {
            if (distanceValue <= 0f) {
                particleEmitter.setAccumulatedDistance(0f);
                particleEmitter.setDistanceEmissionRemainder(0f);
                return 0;
            }
            if (getDistanceMode() == DistanceMode.Spacing) {
                float acc = particleEmitter.getAccumulatedDistance();
                int emitCount = (int) (acc / distanceValue);
                if (emitCount <= 0) {
                    return 0;
                }
                float oldAcc = acc - stepDistance;
                particleEmitter.setAccumulatedDistance(acc - emitCount * distanceValue);
                if (outFractions != null) {
                    for (int i = 0; i < emitCount; i++) {
                        float frac = stepDistance > 1e-6f
                                ? Math.clamp(((i + 1) * distanceValue - oldAcc) / stepDistance, 0f, 1f)
                                : 1f;
                        outFractions.add(frac);
                    }
                }
                return emitCount;
            }
            float dist = particleEmitter.getAccumulatedDistance();
            float oldRem = particleEmitter.getDistanceEmissionRemainder();
            float gain = dist * distanceValue;
            float totalCredit = oldRem + gain;
            int emitCount = (int) totalCredit;
            particleEmitter.setDistanceEmissionRemainder(totalCredit - emitCount);
            particleEmitter.setAccumulatedDistance(0f);
            if (emitCount > 0 && outFractions != null) {
                for (int i = 0; i < emitCount; i++) {
                    float frac = gain > 1e-6f ? Math.clamp(((i + 1) - oldRem) / gain, 0f, 1f) : 1f;
                    outFractions.add(frac);
                }
            }
            return emitCount;
        }

        private int collectBurstEmissions(ParticleEmitter particleEmitter, RandomSource randomSource, float fallbackT,
                                          float ageStart, float ageEnd, float dt, @Nullable FloatList outFractions) {
            if (config.bursts.isEmpty()) {
                return 0;
            }
            int number = 0;
            int duration = particleEmitter.getLifetime();
            boolean looping = particleEmitter.isLooping() && duration > 0;
            for (var burst : config.bursts) {
                if (looping) {
                    // looping emitters: ageF grows unbounded while the effect repeats every `duration`
                    // ticks, so evaluate bursts against the age wrapped into [0, duration) — bursts
                    // re-fire each loop, cycles caps triggers within one loop iteration.
                    float clampedDt = Math.min(ageEnd - ageStart, duration);
                    float loopedStart = ageStart % duration;
                    float loopedEnd = loopedStart + clampedDt;
                    number += burstTriggers(burst, randomSource, duration, fallbackT,
                            loopedStart, Math.min(loopedEnd, duration), 0f, dt, outFractions);
                    if (loopedEnd > duration) {
                        // slice crosses the loop boundary: second sub-window from 0
                        float firstWindowLen = duration - loopedStart;
                        number += burstTriggers(burst, randomSource, duration, fallbackT,
                                0f, loopedEnd - duration, firstWindowLen, dt, outFractions);
                    }
                } else {
                    number += burstTriggers(burst, randomSource, duration, fallbackT,
                            ageStart, ageEnd, 0f, dt, outFractions);
                }
            }
            return number;
        }

        /**
         * Fire each burst trigger age ({@code time + k*interval}, {@code k} limited by cycles when > 0)
         * that lands in {@code [start, end)}, resampling probability and count independently per trigger.
         */
        private int burstTriggers(Burst burst, RandomSource randomSource, int duration, float fallbackT,
                                  float start, float end, float sliceOffset, float totalDt,
                                  @Nullable FloatList outFractions) {
            if (end <= start) {
                return 0;
            }
            int number = 0;
            if (burst.cycles == 1) {
                float triggerAge = burst.time;
                if (triggerAge >= start && triggerAge < end) {
                    number += emitSingleBurstTrigger(burst, randomSource, duration, fallbackT,
                            triggerAge, sliceOffset + (triggerAge - start), totalDt, outFractions);
                }
                return number;
            }
            float interval = Math.max(MIN_BURST_INTERVAL, burst.interval);
            int firstK = (int) Math.ceil((start - burst.time) / interval);
            if (firstK < 0) firstK = 0;
            for (int k = firstK; ; k++) {
                if (burst.cycles > 0 && k >= burst.cycles) break;
                float triggerAge = burst.time + k * interval;
                if (triggerAge < start) continue;
                if (triggerAge >= end) break;
                number += emitSingleBurstTrigger(burst, randomSource, duration, fallbackT,
                        triggerAge, sliceOffset + (triggerAge - start), totalDt, outFractions);
            }
            return number;
        }

        private int emitSingleBurstTrigger(Burst burst, RandomSource randomSource, int duration, float fallbackT,
                                           float triggerAge, float offsetInSlice, float totalDt,
                                           @Nullable FloatList outFractions) {
            if (randomSource.nextFloat() >= burst.probability) {
                return 0;
            }
            float triggerT = duration > 0 ? Math.clamp(triggerAge / duration, 0f, 1f) : fallbackT;
            int count = Math.max(0, burst.count.get(randomSource, triggerT).intValue());
            if (count > 0 && outFractions != null) {
                float frac = totalDt > 1e-6f ? Math.clamp(offsetInSlice / totalDt, 0f, 1f) : 1f;
                for (int i = 0; i < count; i++) {
                    outFractions.add(frac);
                }
            }
            return count;
        }

        public void clear() {
            enable.clear();
            emissionRate.clear();
            distanceRate.clear();
            distanceMode.clear();
        }
    }

    private Configurator buildBurstConfigurator(Supplier<Burst> getter, Consumer<Burst> setter) {
        var instance = getter.get();
        if (instance != null && instance.createDirectConfigurator() instanceof ConfiguratorGroup group) {
            group.setCollapse(false);
            group.lineContainer.setDisplay(false);
            return group;
        }
        return new Configurator();
    }

    private Burst addDefaultBurst() {
        return new Burst();
    }

    private IntTag burstsSerialize(List<Burst> bursts) {
        return IntTag.valueOf(bursts.size());
    }

    private List<Burst> burstsDeserialize(IntTag tag) {
        var groups = new ArrayList<Burst>();
        for (int i = 0; i < tag.getAsInt(); i++) {
            groups.add(addDefaultBurst());
        }
        return groups;
    }

    public static class Burst implements IConfigurable, IPersistedSerializable {
        @Configurable(name = "Burst.time", tips = "photon.emitter.config.emission.bursts.time")
        @ConfigNumber(range = {0, Float.MAX_VALUE}, wheel = 0.5)
        public float time = 0;
        @Setter
        @Getter
        @Configurable(name = "Burst.count", tips = "photon.emitter.config.emission.bursts.count")
        @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, min = 0, defaultValue = 50, curveConfig = @CurveConfig(bound = {0, 50}, xAxis = "duration", yAxis = "emit count"))
        protected NumberFunction count = NumberFunction.constant(50);
        @Configurable(name = "Burst.cycles", tips = "photon.emitter.config.emission.bursts.cycles")
        @ConfigNumber(range = {0, Integer.MAX_VALUE})
        public int cycles = 1;
        @Configurable(name = "Burst.interval", tips = "photon.emitter.config.emission.bursts.interval")
        @ConfigNumber(range = {0.01, Float.MAX_VALUE}, wheel = 0.5)
        public float interval = 1;
        @Configurable(name = "Burst.probability", tips = "photon.emitter.config.emission.bursts.probability")
        @ConfigNumber(range = {0, 1}, wheel = 0.05)
        public float probability = 1;
    }
}
