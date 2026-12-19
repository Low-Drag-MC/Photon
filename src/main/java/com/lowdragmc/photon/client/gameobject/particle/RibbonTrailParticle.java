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
    private List<TileParticle> members = List.of();
    private boolean attachToTransform;

    public RibbonTrailParticle(TrailEmitter renderOwner, ParticleEmitter ownerEmitter) {
        super(renderOwner, ownerEmitter.config.trails.config);
        this.ownerEmitter = ownerEmitter;
        setDelay(0f);
    }

    /** {@code members} is oldest first and stays owned by the manager; it is read until the next prepare. */
    public void setMembers(List<TileParticle> members, boolean attachToTransform) {
        this.members = members;
        this.attachToTransform = attachToTransform;
    }

    public void clearMembers() {
        this.members = List.of();
        this.tails.clear();
        this.rawTails.clear();
    }

    public List<TileParticle> getMembers() {
        return members;
    }

    @Override
    public boolean isFrameProjected() {
        return true;
    }

    @Override
    public TailArray getFxRenderTails() {
        return tails;
    }

    @Override
    public void prepareForRender(float partialTicks) {
        tails.clear();
        rawTails.clear();
        int memberCount = members.size();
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
            var pos = isAnchor ? ownerEmitter.fxPosition() : particle.getFxPos(partialTicks);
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
                // same per-particle random as Particles mode, so switching modes keeps each particle's color
                int c = colorOverLifetime.get(particle.getT(partialTicks), () -> particle.getMemRandom("trails-color")).intValue();
                color.mul(ColorUtils.red(c), ColorUtils.green(c), ColorUtils.blue(c), ColorUtils.alpha(c));
            }
            int trailCol = colorOverTrail.get(t, colorSample).intValue();
            color.mul(ColorUtils.red(trailCol), ColorUtils.green(trailCol), ColorUtils.blue(trailCol), ColorUtils.alpha(trailCol));

            tails.add(new Tail(pos, VISIBLE_LIFETIME_TICKS, color, width));
        }
    }

    private TileParticle member(int index) {
        return members.get(index);
    }

    @Override
    protected void update(float dt) {
    }

    @Deprecated
    @Override
    public Vector3f getHeadPosition(float partialTicks) {
        return tails.isEmpty() ? super.getHeadPosition(partialTicks) : ownerEmitter.fxToWorldFloat(tails.getPosition(tails.size() - 1));
    }

    @Override
    public Vector3f getHeadFxPosition(float partialTicks) {
        return tails.isEmpty() ? super.getHeadFxPosition(partialTicks) : tails.getPosition(tails.size() - 1);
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
        if (runtime.lights.isEnable() || members.isEmpty()) {
            return super.getRealLight(partialTicks);
        }
        return members.getLast().getRealLight(partialTicks);
    }
}
