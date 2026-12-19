package com.lowdragmc.photon.client.gameobject.particle;

import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.collision.CollisionQuery;
import com.lowdragmc.photon.client.collision.CollisionWorld;
import com.lowdragmc.photon.client.collision.Contact;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.beam.BeamConfig;
import com.lowdragmc.photon.client.gameobject.emitter.beam.BeamEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.beam.BeamRuntime;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;

import javax.annotation.Nonnull;
import java.util.function.Function;

/**
 * @author KilaBash
 * @date 2022/06/15
 * @implNote BeamParticle
 */
@OnlyIn(Dist.CLIENT)
public class BeamParticle implements IParticle {
    /**
     * Basic data
     */
    protected float r = 1, g = 1, b = 1, a = 1; // color
    protected float ro = 1, go = 1, bo = 1, ao = 1;
    protected int light = -1;
    @Setter @Getter
    protected float emit;
    /**
     * Life cycle
     */
    @Setter @Getter
    protected int delay;
    @Setter @Getter
    protected boolean isRemoved;

    @Getter
    protected BeamConfig config;
    /** The owning emitter's per-instance runtime layer (timeline overrides + moved value behaviour). */
    @Getter
    protected BeamRuntime runtime;
    @Getter
    protected IParticleEmitter emitter;
    @Getter
    protected final MemRandom memRandom = new MemRandom();
    @Getter
    public RandomSource randomSource;

    public BeamParticle(IParticleEmitter emitter, BeamConfig config) {
        this.emitter = emitter;
        this.config = config;
        this.runtime = emitter instanceof BeamEmitter e ? e.runtime() : new BeamRuntime(config);
        this.randomSource = RandomSource.create(emitter.getRandomSource().nextLong());
        this.setup();
    }

    public void setup() {
        this.setDelay(runtime.startDelay.get());
        update();
        // see TileParticle.setup: a delayed particle never reaches the seek's final full ticks, so
        // the frame it first becomes visible on would otherwise carry unrecomputed birth values
        if (PhotonParticleManager.isFastSimulation()) {
            this.updateColor();
            this.updateLight();
        }
        updateOrigin();
    }

    @Override
    public void updateTick(float dt) {
        if (delay > 0) {
            delay--;
            return;
        }

        update();
    }

    @Override
    public void syncOrigin() {
        updateOrigin();
    }

    protected void updateOrigin() {
        this.ro = this.r;
        this.go = this.g;
        this.bo = this.b;
        this.ao = this.a;
    }

    protected void update() {
        this.updateChanges();
    }

    protected void updateChanges() {
        // pure per-tick recomputes: skippable during a fast seek replay (final full ticks restore them)
        if (PhotonParticleManager.isFastSimulation()) {
            return;
        }
        this.updateColor();
        this.updateLight();
    }

    protected void updateColor() {
        var color = runtime.color.get().get(getT(), () -> getMemRandom("color")).intValue();
        r = ColorUtils.red(color);
        g = ColorUtils.green(color);
        b = ColorUtils.blue(color);
        a = ColorUtils.alpha(color);
    }

    protected void updateLight() {
        if (runtime.lights.isEnable()) return;
        light = getLightColor();
    }

    public int getRealLight(float partialTicks) {
        if (runtime.lights.isEnable()) {
            return runtime.lights.getLight(this, partialTicks);
        }
        return light;
    }

    public int getLightColor() {
        return emitter.getLightColor(TileParticle.lightBlockPos(emitter, getFxPos()));
    }

    /** @deprecated Photon no longer calls this; use {@link #getFxPos}. */
    @Deprecated
    public Vector3f getWorldPos() {
        return emitter.transform().position();
    }

    /** The beam's start in FX space ({@link com.lowdragmc.photon.client.gameobject.FXObject#fxPosition}). */
    public Vector3f getFxPos() {
        return emitter.fxPosition();
    }

    public Vector4f getRealColor(float partialTicks) {
        var emitterColor = emitter.getRGBAColor();
        var a = Mth.lerp(partialTicks, this.ao, this.a);
        var r = Mth.lerp(partialTicks, this.ro, this.r);
        var g = Mth.lerp(partialTicks, this.go, this.g);
        var b = Mth.lerp(partialTicks, this.bo, this.b);
        return emitterColor.mul(r, g, b, a);
    }

    public Vector4f getRealUVs(float partialTicks) {
        if (runtime.uvAnimation.isEnable()) {
            return runtime.uvAnimation.getUVs(this, partialTicks);
        } else {
            return new Vector4f(0, 0, 1, 1);
        }
    }

    public float getRealWidth(float pPartialTicks) {
        return runtime.width.get().getFloat(getT(pPartialTicks), () -> getMemRandom("width"));
    }

    public float getRealEmit(float pPartialTicks) {
        return runtime.emitRate.get().getFloat(getT(pPartialTicks), () -> getMemRandom("emit"));
    }

    /** @deprecated Photon no longer calls this, so overriding it moves nothing; use {@link #getRealEndFx}. */
    @Deprecated
    public Vector3f getRealEnd(@Nonnull Camera camera, Vector3f from) {
        return realEnd(from, 0, 0, 0);
    }

    /** {@link #getRealEnd} with {@code from} and the result in FX space, see {@link #getFxPos}. */
    public Vector3f getRealEndFx(@Nonnull Camera camera, Vector3f from) {
        return realEnd(from, emitter.fxOriginX(), emitter.fxOriginY(), emitter.fxOriginZ());
    }

    // from and the end relative to (ox, oy, oz)
    private Vector3f realEnd(Vector3f from, double ox, double oy, double oz) {
        var end = new Vector3f(from).add(emitter.transform().localToWorldMatrix().transformDirection(config.getEnd(), new Vector3f()));
        var mode = config.getRaycast();
        var level = emitter.getLevel();
        if (mode == BeamConfig.RaycastMode.NONE || level == null) return end;
        var query = CollisionQuery.get();
        var contact = new Contact();
        if (mode == BeamConfig.RaycastMode.BLOCKS || mode == BeamConfig.RaycastMode.BLOCKS_AND_ENTITIES) {
            if (query.raycast(CollisionWorld.of(level), FXObject.toWorld(ox, from.x), FXObject.toWorld(oy, from.y),
                    FXObject.toWorld(oz, from.z), FXObject.toWorld(ox, end.x), FXObject.toWorld(oy, end.y), FXObject.toWorld(oz, end.z),
                    config.getRaycastBlockMode(), config.getRaycastFluidMode(), contact) == CollisionQuery.HIT) {
                end.set(contact.px - ox, contact.py - oy, contact.pz - oz);
            }
        }
        if (mode == BeamConfig.RaycastMode.ENTITIES || mode == BeamConfig.RaycastMode.BLOCKS_AND_ENTITIES) {
            // inflated by the beam's half width (it is drawn width to either side), so a wide beam stops at the skin
            var executor = emitter.getEffectExecutor();
            var owner = executor == null ? null : executor.owner();
            if (query.raycastEntities(level, FXObject.toWorld(ox, from.x), FXObject.toWorld(oy, from.y), FXObject.toWorld(oz, from.z),
                    FXObject.toWorld(ox, end.x), FXObject.toWorld(oy, end.y), FXObject.toWorld(oz, end.z), getRealWidth(0),
                    entity -> entity != owner && !entity.isSpectator() && entity.isPickable(), contact)) {
                end.set(contact.px - ox, contact.py - oy, contact.pz - oz);
            }
        }
        return end;
    }

    @Override
    public PhotonFXRenderPass getRenderType() {
        return config.particleRenderType;
    }

    @Override
    public float getT() {
        return emitter.getT();
    }

    @Override
    public float getT(float partialTicks) {
        return emitter.getT(partialTicks);
    }

    @Override
    public float getMemRandom(Object object) {
        return getMemRandom(object, RandomSource::nextFloat);
    }

    @Override
    public float getMemRandom(Object object, Function<RandomSource, Float> randomFunc) {
        float value = memRandom.get(object);
        if (!Float.isNaN(value)) return value;
        return memRandom.computeIfAbsent(object, o -> randomFunc.apply(randomSource));
    }

}
