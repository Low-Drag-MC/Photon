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

    /**
     * How {@link #force} affects particles:
     * <ul>
     *   <li>{@link #Acceleration}: physics/Unity semantics — integrates into particle velocity per step
     *       ({@code dv = force * dt_sec}, i.e., units/s²).</li>
     *   <li>{@link #Velocity}: legacy Photon V1–V5 semantics — adds directly to world velocity each tick
     *       without accumulating.</li>
     * </ul>
     */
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
        private final ForceOverLifetimeSetting config;
        public final RuntimeValue<Boolean> enable;
        public final RuntimeValue<Mode> mode;
        public final RuntimeValue<NumberFunction3> force;

        public Runtime(ForceOverLifetimeSetting config) {
            this.config = config;
            this.enable = new RuntimeValue<>(config::isEnable);
            this.mode = new RuntimeValue<>(config::getMode);
            this.force = new RuntimeValue<>(() -> config.force);
        }

        public boolean isEnable() {
            return enable.get();
        }

        public Mode getMode() {
            var m = mode.get();
            return m == null ? Mode.Acceleration : m;
        }

        public ValueSpace getSimulationSpace() {
            return config.simulationSpace;
        }

        public TransformRef getCustomSpace() {
            return config.customSpace;
        }

        public Vector3f getForce(IParticle particle) {
            return force.get().get(particle.getT(), () -> particle.getMemRandom(this)).mul(0.05f);
        }

        public void clear() {
            enable.clear();
            mode.clear();
            force.clear();
        }
    }
}
