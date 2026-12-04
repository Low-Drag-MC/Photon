package com.lowdragmc.photon.client.gameobject.particle;

import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.lowdragmc.lowdraglib2.utils.Vector3fHelper;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.List;
import java.util.function.Supplier;

@OnlyIn(Dist.CLIENT)
public final class RibbonTrailParticle extends TrailParticle {
    private static final float VISIBLE_LIFETIME_TICKS = 20f;

    private final ParticleEmitter ownerEmitter;
    private List<TileParticle> liveOwners = List.of();
    private int firstMember;
    private int memberStride;
    private int memberCount;
    private boolean attachToTransform;

    public RibbonTrailParticle(TrailEmitter renderOwner, ParticleEmitter ownerEmitter) {
        super(renderOwner, ownerEmitter.config.trails.config);
        this.ownerEmitter = ownerEmitter;
        setDelay(0f);
    }

    public void setMembers(List<TileParticle> liveOwners, int first, int stride, int count, boolean attachToTransform) {
        this.liveOwners = liveOwners;
        this.firstMember = first;
        this.memberStride = stride;
        this.memberCount = count;
        this.attachToTransform = attachToTransform;
    }

    public void clearMembers() {
        this.liveOwners = List.of();
        this.memberCount = 0;
        this.tails.clear();
        this.rawTails.clear();
    }

    @Override
    public void prepareForRender(float partialTicks) {
        tails.clear();
        rawTails.clear();
        if (memberCount <= 0) return;

        var trailRuntime = ownerEmitter.runtime().trails;
        var colorOverLifetime = trailRuntime.colorOverLifetime.get();
        boolean inheritColor = trailRuntime.inheritParticleColor.get();
        boolean sizeAffectsWidth = trailRuntime.sizeAffectsWidth.get();
        var widthOverTrail = runtime.widthOverTrail.get();
        var colorOverTrail = runtime.colorOverTrail.get();
        float widthRand = getMemRandom("trails-widthOverTrail");
        float colorRand = getMemRandom("trails-colorOverTrail");
        Supplier<Float> widthSample = () -> widthRand;
        Supplier<Float> colorSample = () -> colorRand;

        int totalPoints = memberCount + (attachToTransform ? 1 : 0);
        if (totalPoints < 2) return;

        Vector3f prevPos = null;
        for (int index = 0; index < totalPoints; index++) {
            boolean isAnchor = index == memberCount;
            var particle = member(isAnchor ? index - 1 : index);
            var pos = isAnchor ? ownerEmitter.transform().position() : particle.getWorldPos(partialTicks);
            if (!pos.isFinite()) continue;
            if (prevPos != null && pos.x == prevPos.x && pos.y == prevPos.y && pos.z == prevPos.z) {
                if (index < totalPoints - 1) continue;
                tails.removeLast();
            }
            prevPos = pos;

            float t = index / (float) (totalPoints - 1);
            float width = widthOverTrail.get(t, widthSample).floatValue();
            if (sizeAffectsWidth) {
                width *= Vector3fHelper.max(particle.getRealSize(partialTicks));
            }

            Vector4f color = inheritColor ? particle.getRealColor(partialTicks) : ownerEmitter.getRGBAColor();
            if (colorOverLifetime != null) {
                float pRand = ownerSample(particle);
                int c = colorOverLifetime.get(particle.getT(partialTicks), () -> pRand).intValue();
                color.mul(ColorUtils.red(c), ColorUtils.green(c), ColorUtils.blue(c), ColorUtils.alpha(c));
            }
            int trailCol = colorOverTrail.get(t, colorSample).intValue();
            color.mul(ColorUtils.red(trailCol), ColorUtils.green(trailCol), ColorUtils.blue(trailCol), ColorUtils.alpha(trailCol));

            tails.add(new Tail(pos, VISIBLE_LIFETIME_TICKS, color, width));
        }
    }

    private TileParticle member(int index) {
        return liveOwners.get(firstMember + index * memberStride);
    }

    private static float ownerSample(TileParticle particle) {
        int hash = particle.getSerial() * 0x9e3779b9;
        hash ^= hash >>> 16;
        return (hash >>> 8) * 0x1.0p-24f;
    }

    @Override
    protected void update(float dt) {
    }

    @Override
    public Vector3f getHeadPosition(float partialTicks) {
        return tails.isEmpty() ? super.getHeadPosition(partialTicks) : tails.getPosition(tails.size() - 1);
    }

    @Override
    public IParticleEmitter getEmitter() {
        return ownerEmitter;
    }

    @Override
    public float getT() {
        return ownerEmitter.getT();
    }

    @Override
    public float getT(float partialTicks) {
        return ownerEmitter.getT(partialTicks);
    }

    @Override
    public int getRealLight(float partialTicks) {
        if (runtime.lights.isEnable() || memberCount <= 0) {
            return super.getRealLight(partialTicks);
        }
        int lastIdx = firstMember + (memberCount - 1) * memberStride;
        if (lastIdx < 0 || lastIdx >= liveOwners.size()) {
            return super.getRealLight(partialTicks);
        }
        return liveOwners.get(lastIdx).getRealLight(partialTicks);
    }
}
