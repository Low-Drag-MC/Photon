package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigSelector;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.TransformRef;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3Config;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import lombok.Getter;
import lombok.Setter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import javax.annotation.Nullable;
import java.util.ArrayList;

/** Speed clamp (scalar or per-axis in Local/World/Custom space, authored in blocks/s) and aerodynamic drag. */
@OnlyIn(Dist.CLIENT)
@Setter
@Getter
public class LimitVelocitySetting extends ToggleGroup {

    private static final double DAMPEN_STEPS_PER_SECOND = 30.0;
    private static final double CIRCLE_AREA_FACTOR = Math.PI / 4.0;
    private static final float TICKS_PER_SECOND = 20.0f;

    @Configurable(name = "LimitVelocitySetting.separateAxes", tips = "photon.emitter.config.limitVelocity.separateAxes")
    protected boolean separateAxes = false;

    @Configurable(name = "LimitVelocitySetting.limit", tips = "photon.emitter.config.limitVelocity.limit")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class},
            min = 0, defaultValue = 1f,
            curveConfig = @CurveConfig(bound = {0, 10}, xAxis = "lifetime", yAxis = "speed"))
    protected NumberFunction limit = NumberFunction.constant(1f);

    @Configurable(name = "LimitVelocitySetting.limitAxes", tips = "photon.emitter.config.limitVelocity.limitAxes")
    @NumberFunction3Config(allowSeperated = false, isSeperatedDefault = true, common = @NumberFunctionConfig(
            types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class},
            min = 0, defaultValue = 1f,
            curveConfig = @CurveConfig(bound = {0, 10}, xAxis = "lifetime", yAxis = "speed")))
    protected NumberFunction3 limitAxes = new NumberFunction3(1f, 1f, 1f);

    @Configurable(name = "LimitVelocitySetting.space", tips = "photon.emitter.config.limitVelocity.space")
    @ConfigSelector(subConfiguratorBuilder = "buildSpaceConfigurator")
    protected ValueSpace space = ValueSpace.Local;

    @Persisted
    public final TransformRef customSpace = new TransformRef();

    @Configurable(name = "LimitVelocitySetting.dampen", tips = "photon.emitter.config.limitVelocity.dampen")
    @ConfigNumber(range = {0, 1}, wheel = 0.05)
    protected float dampen = 1f;

    @Configurable(name = "LimitVelocitySetting.drag", tips = "photon.emitter.config.limitVelocity.drag")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class},
            min = 0, defaultValue = 0f,
            curveConfig = @CurveConfig(bound = {0, 10}, xAxis = "lifetime", yAxis = "drag"))
    protected NumberFunction drag = NumberFunction.constant(0f);

    @Configurable(name = "LimitVelocitySetting.multiplyDragBySize", tips = "photon.emitter.config.limitVelocity.multiplyDragBySize")
    protected boolean multiplyDragBySize = true;

    @Configurable(name = "LimitVelocitySetting.multiplyDragByVelocity", tips = "photon.emitter.config.limitVelocity.multiplyDragByVelocity")
    protected boolean multiplyDragByVelocity = true;

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        int startIndex = father.getConfigurators().size();
        super.buildConfigurator(father);

        Configurator scalarRow = null;
        var axisRows = new ArrayList<Configurator>(2);
        var configurators = father.getConfigurators();
        for (int i = startIndex; i < configurators.size(); i++) {
            var row = configurators.get(i);
            var field = row.getSourceField();
            if (field == null) continue;
            switch (field.getName()) {
                case "limit" -> scalarRow = row;
                case "limitAxes", "space" -> axisRows.add(row);
            }
        }

        var finalScalar = scalarRow;
        Runnable syncVisibility = () -> {
            if (finalScalar != null) {
                finalScalar.setDisplay(!separateAxes);
            }
            for (var row : axisRows) {
                row.setDisplay(separateAxes);
            }
        };
        syncVisibility.run();
        boolean[] lastState = {separateAxes};
        father.addEventListener(UIEvents.TICK, e -> {
            if (lastState[0] != separateAxes) {
                lastState[0] = separateAxes;
                syncVisibility.run();
            }
        });
    }

    private void buildSpaceConfigurator(ValueSpace value, ConfiguratorGroup group) {
        if (value == ValueSpace.Custom) {
            group.addConfigurator(CustomSpace.configurator("ParticleConfig.customSpace", customSpace,
                    "photon.emitter.config.valueCustomSpace.tips"));
        }
    }

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    /**
     * Pure step math in blocks/second and seconds; mutates {@code storedVelocitySec} in place.
     * {@code toLimitSpace} is the pure rotation from simulation space to limit space (or null if identical).
     */
    public static Vector3f applyLimit(Vector3f storedVelocitySec, Vector3fc animatedVelocitySec,
                                      boolean separateAxes, float scalarLimit,
                                      float limitX, float limitY, float limitZ,
                                      float dampen, float drag,
                                      boolean dragByVelocity, boolean dragBySize,
                                      float sizeX, float sizeY, float sizeZ,
                                      float deltaSeconds, @Nullable Quaternionfc toLimitSpace) {
        if (!(deltaSeconds > 0f) || !Float.isFinite(deltaSeconds)
                || !storedVelocitySec.isFinite() || !animatedVelocitySec.isFinite()) {
            return storedVelocitySec;
        }
        double damping = Float.isFinite(dampen) ? Math.clamp(dampen, 0f, 1f) : 0.0;
        double dragPerSec = Float.isFinite(drag) ? Math.max(drag, 0f) : 0.0;
        if (damping == 0.0 && dragPerSec == 0.0) {
            return storedVelocitySec;
        }

        float initialX = storedVelocitySec.x;
        float initialY = storedVelocitySec.y;
        float initialZ = storedVelocitySec.z;
        float animX = animatedVelocitySec.x();
        float animY = animatedVelocitySec.y();
        float animZ = animatedVelocitySec.z();

        boolean rotate = separateAxes && toLimitSpace != null;
        storedVelocitySec.add(animX, animY, animZ);
        if (rotate) {
            toLimitSpace.transform(storedVelocitySec);
        }

        float beforeX = storedVelocitySec.x;
        float beforeY = storedVelocitySec.y;
        float beforeZ = storedVelocitySec.z;

        if (damping != 0.0) {
            double retained = Math.pow(1.0 - damping, deltaSeconds * DAMPEN_STEPS_PER_SECOND);
            if (separateAxes) {
                storedVelocitySec.set(
                        limitAxis(storedVelocitySec.x, limitX, retained),
                        limitAxis(storedVelocitySec.y, limitY, retained),
                        limitAxis(storedVelocitySec.z, limitZ, retained));
            } else {
                double speed = speed(storedVelocitySec);
                double limited = limitMagnitude(speed, scalarLimit, retained);
                if (limited < speed && speed > 0.0) {
                    storedVelocitySec.mul((float) (limited / speed));
                }
            }
        }

        if (dragPerSec != 0.0) {
            double speed = speed(storedVelocitySec);
            if (speed > 0.0) {
                double dragStep = dragPerSec * deltaSeconds;
                if (dragByVelocity) {
                    dragStep *= speed * speed;
                }
                if (dragBySize) {
                    dragStep *= crossSection(sizeX, sizeY, sizeZ);
                }
                storedVelocitySec.mul((float) (Math.max(0.0, speed - dragStep) / speed));
            }
        }

        if (storedVelocitySec.x == beforeX && storedVelocitySec.y == beforeY && storedVelocitySec.z == beforeZ) {
            return storedVelocitySec.set(initialX, initialY, initialZ);
        }

        if (rotate) {
            toLimitSpace.transformInverse(storedVelocitySec);
        }
        storedVelocitySec.sub(animX, animY, animZ);
        return storedVelocitySec;
    }

    private static double speed(Vector3fc v) {
        double x = v.x(), y = v.y(), z = v.z();
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static float limitAxis(float component, float limit, double retained) {
        return (float) Math.copySign(limitMagnitude(Math.abs(component), limit, retained), component);
    }

    private static double limitMagnitude(double speed, float limit, double retained) {
        double cap = Float.isFinite(limit) ? Math.max(0.0, limit) : 0.0;
        if (!(speed > cap)) {
            return speed;
        }
        return cap + (speed - cap) * retained;
    }

    private static double crossSection(float x, float y, float z) {
        double diameter = Math.max(0.0, Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z))));
        return Double.isFinite(diameter) ? CIRCLE_AREA_FACTOR * diameter * diameter : 0.0;
    }

    public static class Runtime {
        private final LimitVelocitySetting config;
        public final RuntimeValue<Boolean> enable;
        public final RuntimeValue<Boolean> separateAxes;
        public final RuntimeValue<NumberFunction> limit;
        public final RuntimeValue<NumberFunction3> limitAxes;
        public final RuntimeValue<ValueSpace> space;
        public final RuntimeValue<Float> dampen;
        public final RuntimeValue<NumberFunction> drag;
        public final RuntimeValue<Boolean> multiplyDragBySize;
        public final RuntimeValue<Boolean> multiplyDragByVelocity;

        public Runtime(LimitVelocitySetting config) {
            this.config = config;
            this.enable = new RuntimeValue<>(config::isEnable);
            this.separateAxes = new RuntimeValue<>(config::isSeparateAxes);
            this.limit = new RuntimeValue<>(config::getLimit);
            this.limitAxes = new RuntimeValue<>(config::getLimitAxes);
            this.space = new RuntimeValue<>(config::getSpace);
            this.dampen = new RuntimeValue<>(config::getDampen);
            this.drag = new RuntimeValue<>(config::getDrag);
            this.multiplyDragBySize = new RuntimeValue<>(config::isMultiplyDragBySize);
            this.multiplyDragByVelocity = new RuntimeValue<>(config::isMultiplyDragByVelocity);
        }

        public boolean isEnable() {
            return enable.get();
        }

        public boolean isSeparateAxes() {
            return separateAxes.get();
        }

        public ValueSpace getSpace() {
            var s = space.get();
            return s == null ? ValueSpace.Local : s;
        }

        public boolean isMultiplyDragBySize() {
            return multiplyDragBySize.get();
        }

        public void apply(TileParticle particle, float dt) {
            float deltaSeconds = dt / TICKS_PER_SECOND;
            if (!(deltaSeconds > 0f)) return;

            float d = dampen.get();
            float t = particle.getT();
            float dragVal = drag.get().get(t, () -> particle.getMemRandom("lvl_drag")).floatValue();
            if (d <= 0f && dragVal <= 0f) return;

            boolean sep = isSeparateAxes();
            float scalarLimit = 0f;
            float limX = 0f, limY = 0f, limZ = 0f;
            if (sep) {
                var axes = limitAxes.get().get(t, () -> particle.getMemRandom("lvl_axes"));
                limX = axes.x;
                limY = axes.y;
                limZ = axes.z;
            } else {
                scalarLimit = limit.get().get(t, () -> particle.getMemRandom("lvl_limit")).floatValue();
            }

            var storedSec = particle.getStoredVelocity().mul(TICKS_PER_SECOND);
            Vector3f animatedSec;
            if (particle.getRuntime().velocityOverLifetime.isEnable()) {
                animatedSec = particle.getRuntime().velocityOverLifetime.getVelocityAddition(particle, dt).mul(TICKS_PER_SECOND);
            } else {
                animatedSec = new Vector3f();
            }

            Quaternionf toLimitSpace = sep ? resolveSimToLimitRotation(particle) : null;
            var size = particle.getRealSize(1f);

            applyLimit(storedSec, animatedSec, sep, scalarLimit, limX, limY, limZ,
                    d, dragVal, multiplyDragByVelocity.get(), multiplyDragBySize.get(),
                    size.x, size.y, size.z, deltaSeconds, toLimitSpace);

            particle.setInternalVelocity(storedSec.mul(1f / TICKS_PER_SECOND));
        }

        @Nullable
        private Quaternionf resolveSimToLimitRotation(TileParticle particle) {
            var targetSpace = getSpace();
            var simSpace = particle.getConfig().getSimulationSpace();
            if (targetSpace == ValueSpace.Local) {
                if (simSpace == ParticleConfig.Space.Local) {
                    return null;
                }
                var frame = particle.getSpawnFrame();
                return frame == null ? null : frame.emitterToSimRotation().conjugate();
            }
            if (targetSpace == ValueSpace.World) {
                if (simSpace == ParticleConfig.Space.World) {
                    return null;
                }
                return particle.getSpaceRotation();
            }
            // Custom space: world -> custom = customRot^-1; sim -> custom = customRot^-1 * simToWorldRot
            var customTransform = config.customSpace.getTransform(particle.getEmitter().getScene());
            if (customTransform == null) {
                return simSpace == ParticleConfig.Space.World ? null : particle.getSpaceRotation();
            }
            var simToCustom = customTransform.rotation().conjugate(new Quaternionf());
            if (simSpace != ParticleConfig.Space.World) {
                simToCustom.mul(particle.getSpaceRotation());
            }
            return simToCustom;
        }

        public void clear() {
            enable.clear();
            separateAxes.clear();
            limit.clear();
            limitAxes.clear();
            space.clear();
            dampen.clear();
            drag.clear();
            multiplyDragBySize.clear();
            multiplyDragByVelocity.clear();
        }
    }
}
