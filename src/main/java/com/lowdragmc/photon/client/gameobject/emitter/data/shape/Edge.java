package com.lowdragmc.photon.client.gameobject.emitter.data.shape;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.utils.Vector3fHelper;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import lombok.Getter;
import lombok.Setter;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import oshi.util.tuples.Pair;

import java.util.ArrayList;
import java.util.List;

@LDLRegisterClient(name = "edge", registry = "photon:shape")
public class Edge implements IShape {

    @Getter @Setter
    @Configurable(name = "radius")
    @ConfigNumber(range = {0, 1000})
    private float radius = 1.0f;

    @Getter
    @Configurable(name = "ShapeArcSetting", subConfigurable = true, tips = "photon.emitter.config.shape.arc")
    private final ShapeArcSetting shapeArc = new ShapeArcSetting();

    @Override
    public void nextPosVel(TileParticle particle, IParticleEmitter emitter, Vector3f position, Vector3f rotation, Vector3f scale) {
        sample(particle, emitter, position, rotation, scale, null);
    }

    @Override
    public void sample(TileParticle particle, IParticleEmitter emitter, Vector3f position, Vector3f rotation, Vector3f scale,
                       @Nullable ShapeSampleContext context) {
        var random = particle.getRandomSource();
        // Open segment (< 360 deg) so BurstSpread covers both endpoints [-radius, +radius].
        double fraction = shapeArc.sampleArcFraction(particle, emitter, random, 180.0f);
        if (context != null) {
            context.setUv((float) fraction, 0.5f, false);
        }
        float x = (float) (radius * (2.0 * fraction - 1.0));
        var pos = new Vector3f(x, 0f, 0f).mul(scale);
        particle.setSimPos(Vector3fHelper.rotateYXY(new Vector3f(pos), rotation).add(position).add(particle.getSimPosWithoutNoise()), true);
        particle.setInternalVelocity(Vector3fHelper.rotateYXY(new Vector3f(0f, 0.05f, 0f), rotation));
    }

    @Override
    public List<Pair<Vector3f, Vector3f>> getGuideLines(IParticleEmitter emitter, Vector3f position, Vector3f rotation, Vector3f scale) {
        var lines = new ArrayList<Pair<Vector3f, Vector3f>>(4);
        var a = Vector3fHelper.rotateYXY(new Vector3f(-radius, 0f, 0f).mul(scale), rotation).add(position);
        var b = Vector3fHelper.rotateYXY(new Vector3f(radius, 0f, 0f).mul(scale), rotation).add(position);
        lines.add(new Pair<>(a, b));
        float tickLen = Math.max(0.25f, Math.min(1.0f, radius * 0.5f));
        for (float t : new float[]{-1f, 0f, 1f}) {
            var base = Vector3fHelper.rotateYXY(new Vector3f(radius * t, 0f, 0f).mul(scale), rotation).add(position);
            var tip = Vector3fHelper.rotateYXY(new Vector3f(radius * t, tickLen, 0f).mul(scale), rotation).add(position);
            lines.add(new Pair<>(base, tip));
        }
        return lines;
    }
}
