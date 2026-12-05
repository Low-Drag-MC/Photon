package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigSelector;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.TransformRef;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import org.joml.Vector3f;
import lombok.Getter;
import lombok.Setter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Pure-data force-over-lifetime config; value-use behaviour lives on the co-located {@link Runtime}.
 *
 * @author KilaBash
 * @date 2023/5/30
 */
@OnlyIn(Dist.CLIENT)
@Setter
@Getter
public class ForceOverLifetimeSetting extends ToggleGroup {

    @Override
    public boolean skipDisableSerialize() {
        // keeps settings (and the mode an upgrade stamped) while the module is off
        return false;
    }

    /** Acceleration integrates into velocity per step (units/s²); Velocity adds directly per tick (legacy V1–V5). */
    public enum Mode {
        Acceleration,
        Velocity
    }

    @Configurable(name = "ForceOverLifetimeSetting.mode", tips = "photon.emitter.config.forceOverLifetime.mode")
    protected Mode mode = Mode.Acceleration;

    @Configurable(name = "ForceOverLifetimeSetting.force", tips = "photon.emitter.config.forceOverLifetime.force")
    @NumberFunction3Config(common = @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, curveConfig = @CurveConfig(bound = {-1, 1}, xAxis = "lifetime", yAxis = "force")))
    protected NumberFunction3 force = new NumberFunction3(0, 0, 0);

    /** The space the force vector is expressed in. @see ValueSpace */
    @Setter
    @Getter
    @Configurable(name = "ForceOverLifetimeSetting.simulationSpace", tips = "photon.emitter.config.forceOverLifetime.space")
    @ConfigSelector(subConfiguratorBuilder = "buildSpaceConfigurator")
    protected ValueSpace simulationSpace = ValueSpace.Local;
    @Persisted
    public final TransformRef customSpace = new TransformRef();

    @Configurable(name = "ForceOverLifetimeSetting.randomized", tips = "photon.emitter.config.forceOverLifetime.randomized")
    protected boolean randomized = false;

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    private void buildSpaceConfigurator(ValueSpace space, ConfiguratorGroup group) {
        if (space == ValueSpace.Custom) {
            group.addConfigurator(CustomSpace.configurator("ParticleConfig.customSpace", customSpace,
                    "photon.emitter.config.valueCustomSpace.tips"));
        }
    }

    public static class Runtime {
        private static final long X_SALT = 0x243f6a8885a308d3L;
        private static final long Y_SALT = 0x13198a2e03707344L;
        private static final long Z_SALT = 0xa4093822299f31d0L;

        private final ForceOverLifetimeSetting config;
        public final RuntimeValue<Boolean> enable;
        public final RuntimeValue<Mode> mode;
        public final RuntimeValue<NumberFunction3> force;
        public final RuntimeValue<Boolean> randomized;

        public Runtime(ForceOverLifetimeSetting config) {
            this.config = config;
            this.enable = new RuntimeValue<>(config::isEnable);
            this.mode = new RuntimeValue<>(config::getMode);
            this.force = new RuntimeValue<>(() -> config.force);
            this.randomized = new RuntimeValue<>(config::isRandomized);
        }

        public boolean isEnable() {
            return enable.get();
        }

        public Mode getMode() {
            var m = mode.get();
            return m == null ? Mode.Acceleration : m;
        }

        public boolean isRandomized() {
            return randomized.get();
        }

        public ValueSpace getSimulationSpace() {
            return config.simulationSpace;
        }

        public TransformRef getCustomSpace() {
            return config.customSpace;
        }

        public Vector3f getForce(IParticle particle) {
            var fn = force.get();
            var t = particle.getT();
            if (!isRandomized()) {
                return fn.get(t, () -> particle.getMemRandom("forceOverLifetime")).mul(0.05f);
            }
            long seed = Integer.toUnsignedLong(Float.floatToRawIntBits(particle.getMemRandom("forceOverLifetime")));
            long step = particle instanceof TileParticle tile
                    ? tile.getSimStepCount()
                    : Integer.toUnsignedLong(Float.floatToRawIntBits(t));
            long epoch = seed ^ (step * 0x9e3779b97f4a7c15L);
            return new Vector3f(
                    fn.x.get(t, () -> hashUnit(epoch, X_SALT)).floatValue(),
                    fn.y.get(t, () -> hashUnit(epoch, Y_SALT)).floatValue(),
                    fn.z.get(t, () -> hashUnit(epoch, Z_SALT)).floatValue()
            ).mul(0.05f);
        }

        private static float hashUnit(long epoch, long salt) {
            long z = epoch ^ salt;
            z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
            z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
            return ((z ^ (z >>> 31)) >>> 40) * 0x1.0p-24f;
        }

        public void clear() {
            enable.clear();
            mode.clear();
            force.clear();
            randomized.clear();
        }
    }
}
