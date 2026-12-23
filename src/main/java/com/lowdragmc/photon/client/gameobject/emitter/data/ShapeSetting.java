package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorSelectorConfigurator;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.lowdragmc.lowdraglib2.utils.PersistedParser;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.*;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Cone;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.IShape;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.ShapeSampleContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.ShapeTextureCache;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.ShapeTextureSetting;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.mojang.blaze3d.vertex.PoseStack;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3f;

/**
 * Pure-data spawn-shape config; value-use behaviour (setupParticle / drawGuideLines) lives on the
 * co-located {@link Runtime}.
 *
 * @author KilaBash
 * @date 2023/5/27
 */
@Getter
@Setter
public class ShapeSetting extends ToggleGroup {

    @Persisted
    private IShape shape = new Cone();

    @Configurable(name = "NoiseSetting.position", tips = "photon.emitter.config.shape.position")
    @NumberFunction3Config(allowSeperated = false, isSeperatedDefault = true, common = @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, min = -1000, max = 1000, curveConfig = @CurveConfig(bound = {-3, 3}, xAxis = "duration", yAxis = "position")))
    private NumberFunction3 position = new NumberFunction3(0, 0, 0);

    @Configurable(name = "NoiseSetting.rotation", tips = "photon.emitter.config.shape.rotation")
    @NumberFunction3Config(allowSeperated = false, isSeperatedDefault = true, common = @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, wheelDur = 10, min = -Float.MAX_VALUE, max = Float.MAX_VALUE, curveConfig = @CurveConfig(bound = {-180, 180}, xAxis = "duration", yAxis = "rotation")))
    private NumberFunction3 rotation = new NumberFunction3(0, 0, 0);

    @Configurable(name = "ShapeSetting.scale", tips = "photon.emitter.config.shape.scale")
    @NumberFunction3Config(allowSeperated = false, isSeperatedDefault = true, common = @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, min = 0, max = 1000, curveConfig = @CurveConfig(bound = {0, 3}, xAxis = "duration", yAxis = "scale")))
    private NumberFunction3 scale = new NumberFunction3(1, 1, 1);

    @Configurable(name = "ShapeSetting.alignToDirection", tips = "photon.emitter.config.shape.alignToDirection")
    private boolean alignToDirection = false;

    @Configurable(name = "ShapeSetting.randomDirectionAmount", tips = "photon.emitter.config.shape.randomDirectionAmount")
    @ConfigNumber(range = {0, 1}, wheel = 0.05)
    private float randomDirectionAmount = 0f;

    @Configurable(name = "ShapeSetting.sphericalDirectionAmount", tips = "photon.emitter.config.shape.sphericalDirectionAmount")
    @ConfigNumber(range = {0, 1}, wheel = 0.05)
    private float sphericalDirectionAmount = 0f;

    @Configurable(name = "ShapeSetting.randomPositionAmount", tips = "photon.emitter.config.shape.randomPositionAmount")
    @ConfigNumber(range = {0, 1000}, wheel = 0.05)
    private float randomPositionAmount = 0f;

    /** Not @Configurable: added by hand after the shape selector. */
    @Persisted(subPersisted = true)
    private final ShapeTextureSetting texture = new ShapeTextureSetting();

    /** Not @Configurable: added by hand after the shape selector. */
    @Persisted(subPersisted = true)
    private final GroundSnapSetting groundSnap = new GroundSnapSetting();

    public ShapeSetting() {
        this.enable = true;
    }

    @Override
    public boolean skipDisableSerialize() {
        return false;
    }

    @Override
    public void deserialize(@NotNull ValueInput input) {
        // Legacy V1-V7 saves lack "_enable" and must remain enabled (the toggle default reads them as off).
        setEnable(input.getBooleanOr("_enable", true));
        PersistedParser.deserialize(this, input);
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        super.buildConfigurator(father);
        father.addConfigurator(new ConfiguratorSelectorConfigurator<>(
                "Shape", () -> shape.name(), name -> shape = PhotonRegistries.SHAPES.get(name).value().get(),
                "Sphere", true, PhotonRegistries.SHAPES.keys().stream().toList(),
                s -> s, (shapeName, group) -> shape.buildConfigurator(group)));
        var texGroup = new ConfiguratorGroup("ShapeSetting.texture", true);
        texGroup.setTips("photon.emitter.config.shape.texture");
        texture.buildConfigurator(texGroup);
        father.addConfigurator(texGroup);
        var snap = new ConfiguratorGroup("ShapeSetting.groundSnap", true);
        snap.setTips("photon.emitter.config.shape.groundSnap");
        groundSnap.buildConfigurator(snap);
        father.addConfigurator(snap);
    }

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    public static class Runtime {
        private final ShapeSetting config;
        public final RuntimeValue<Boolean> enable;
        public final RuntimeValue<NumberFunction3> position;
        public final RuntimeValue<NumberFunction3> rotation;
        public final RuntimeValue<NumberFunction3> scale;
        public final RuntimeValue<Boolean> alignToDirection;
        public final RuntimeValue<Float> randomDirectionAmount;
        public final RuntimeValue<Float> sphericalDirectionAmount;
        public final RuntimeValue<Float> randomPositionAmount;

        public Runtime(ShapeSetting config) {
            this.config = config;
            this.enable = new RuntimeValue<>(config::isEnable);
            this.position = new RuntimeValue<>(() -> config.position);
            this.rotation = new RuntimeValue<>(() -> config.rotation);
            this.scale = new RuntimeValue<>(() -> config.scale);
            this.alignToDirection = new RuntimeValue<>(config::isAlignToDirection);
            this.randomDirectionAmount = new RuntimeValue<>(config::getRandomDirectionAmount);
            this.sphericalDirectionAmount = new RuntimeValue<>(config::getSphericalDirectionAmount);
            this.randomPositionAmount = new RuntimeValue<>(config::getRandomPositionAmount);
        }

        public boolean isEnable() {
            return enable.get();
        }

        public boolean isAlignToDirection() {
            return isEnable() && alignToDirection.get();
        }

        public void setupParticle(TileParticle particle, IParticleEmitter emitter) {
            if (!isEnable()) {
                particle.setRawSimPos(0f, 0f, 0f, true);
                // along the axis Photon's cone points, as Unity's disabled shape follows its cone's +Z
                particle.setInternalVelocity(new Vector3f(0f, 0.05f, 0f));
                return;
            }
            var t = emitter.getT();
            var shapePos = position.get().get(t, () -> emitter.getMemRandom("shape_position"));
            var shapeRot = new Vector3f(rotation.get().get(t, () -> emitter.getMemRandom("shape_rotation")).mul(Mth.TWO_PI / 360));
            var shapeScale = new Vector3f(scale.get().get(t, () -> emitter.getMemRandom("shape_scale")));

            var ctx = new ShapeSampleContext();
            ctx.uvChannel = config.texture.getUvChannel();
            config.shape.sample(particle, emitter, shapePos, shapeRot, shapeScale, ctx);
            if (particle.isRemoved()) return;

            if (ctx.hasVertexColor) {
                particle.mulShapeColorTint(ctx.colorR, ctx.colorG, ctx.colorB, ctx.colorA);
            }
            if (config.texture.isEnable() && config.texture.getTexture() != null && ctx.hasUv) {
                var image = ShapeTextureCache.get(config.texture.getTexture());
                if (image != null) {
                    var tint = config.texture.evaluate(image, ctx.u, ctx.v, ctx.wrapUv);
                    if (tint == null) {
                        particle.setRemoved(true);
                        return;
                    }
                    particle.mulShapeColorTint(
                            ColorUtils.red(tint), ColorUtils.green(tint),
                            ColorUtils.blue(tint), ColorUtils.alpha(tint));
                }
            }

            var random = particle.getRandomSource();
            float randPos = randomPositionAmount.get();
            if (randPos > 0f && Float.isFinite(randPos)) {
                float radius = (float) (Math.cbrt(random.nextDouble()) * randPos);
                var offset = randomUnitSphere(random).mul(radius);
                var cur = particle.getRawSimPosWithoutNoise(1f);
                particle.setRawSimPos(cur.x + offset.x, cur.y + offset.y, cur.z + offset.z, true);
            }

            float rawRandDir = randomDirectionAmount.get();
            float rawSphDir = sphericalDirectionAmount.get();
            float randDir = Float.isFinite(rawRandDir) ? Math.clamp(rawRandDir, 0f, 1f) : 0f;
            float sphDir = Float.isFinite(rawSphDir) ? Math.clamp(rawSphDir, 0f, 1f) : 0f;
            if (randDir > 0f || sphDir > 0f) {
                var vel = particle.getStoredVelocity();
                float speed = vel.length();
                var dir = speed > 1e-6f ? vel.div(speed) : new Vector3f();
                // a shape that gives no speed (Dot) gets unit speed in step with the amount, not all at once
                float outSpeed = speed > 1e-6f ? speed : 0.05f * Math.max(randDir, sphDir);
                if (randDir > 0f) {
                    var randUnit = randomUnitSphere(random);
                    blendDirection(dir, randUnit.x, randUnit.y, randUnit.z, randDir);
                }
                if (sphDir > 0f) {
                    var cur = particle.getRawSimPosWithoutNoise(1f);
                    blendDirection(dir, cur.x - shapePos.x, cur.y - shapePos.y, cur.z - shapePos.z, sphDir);
                }
                if (dir.lengthSquared() > 1e-12f) {
                    particle.setInternalVelocity(dir.mul(outSpeed));
                }
            }
        }

        private static Vector3f randomUnitSphere(RandomSource random) {
            double cosTheta = 2.0 * random.nextDouble() - 1.0;
            double sinTheta = Math.sqrt(Math.max(0.0, 1.0 - cosTheta * cosTheta));
            double phi = random.nextDouble() * Mth.TWO_PI;
            return new Vector3f(
                    (float) (sinTheta * Math.cos(phi)),
                    (float) cosTheta,
                    (float) (sinTheta * Math.sin(phi)));
        }

        private static void blendDirection(Vector3f dir, float tx, float ty, float tz, float amount) {
            float len = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (!(len > 1e-6f)) return;
            float ux = tx / len, uy = ty / len, uz = tz / len;
            if (dir.lengthSquared() <= 1e-12f) {
                dir.set(ux, uy, uz);
                return;
            }
            float nx = dir.x * (1f - amount) + ux * amount;
            float ny = dir.y * (1f - amount) + uy * amount;
            float nz = dir.z * (1f - amount) + uz * amount;
            float nLen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (nLen > 1e-6f) {
                dir.set(nx / nLen, ny / nLen, nz / nLen);
            }
        }

        public void snapToGround(TileParticle particle, IParticleEmitter emitter) {
            if (isEnable() && config.groundSnap.isEnable()) {
                config.groundSnap.snap(particle, emitter);
            }
        }

        /** Snaps a particle already snapped once to the ground under where it now is, keeping its velocity. */
        public void resnapToGround(TileParticle particle, IParticleEmitter emitter) {
            if (isEnable() && config.groundSnap.isEnable()) {
                config.groundSnap.snap(particle, emitter, false);
            }
        }

        public void drawGuideLines(MultiBufferSource bufferSource, float partialTicks, IParticleEmitter emitter) {
            if (!isEnable()) return;
            var poseStack = new PoseStack();
            poseStack.mulPose(emitter.transform().localToWorldMatrix());
            var t = emitter.getT(partialTicks);
            config.shape.drawGuideLines(poseStack, bufferSource, partialTicks, emitter,
                    position.get().get(t, () -> emitter.getMemRandom("shape_position")),
                    new Vector3f(rotation.get().get(t, () -> emitter.getMemRandom("shape_rotation")).mul(Mth.TWO_PI / 360)),
                    new Vector3f(scale.get().get(t, () -> emitter.getMemRandom("shape_scale"))));
        }

        public void clear() {
            enable.clear();
            position.clear();
            rotation.clear();
            scale.clear();
            alignToDirection.clear();
            randomDirectionAmount.clear();
            sphericalDirectionAmount.clear();
            randomPositionAmount.clear();
        }
    }
}
