package com.lowdragmc.photon.client.gameobject.emitter.data.shape;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.utils.Vector3fHelper;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import oshi.util.tuples.Pair;

import java.util.ArrayList;
import java.util.List;

@LDLRegisterClient(name = "hemisphere", registry = "photon:shape")
public class Hemisphere implements IShape {

    @Getter @Setter
    @Configurable(name = "radius")
    @ConfigNumber(range = {0, 1000})
    private float radius = 0.5f;

    @Getter @Setter
    @Configurable(name = "radiusThickness")
    @ConfigNumber(range = {0, 1})
    private float radiusThickness = 1f;

    @Getter @Setter
    @Configurable(name = "arc")
    @ConfigNumber(range = {0, 360}, wheel = 10)
    private float arc = 360f;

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
        var outer = radius;
        var inner = (1 - radiusThickness) * radius;
        var origin = inner * inner * inner;
        var bound = outer * outer * outer;
        var r = outer == inner ? outer : Math.cbrt(origin + random.nextDouble() * (bound - origin));

        double cosTheta = random.nextDouble();
        double sinTheta = Math.sqrt(Math.max(0.0, 1.0 - cosTheta * cosTheta));
        double phi = arc * Mth.TWO_PI * shapeArc.sampleArcFraction(particle, emitter, random, arc) / 360.0;
        if (context != null) {
            context.setUv((float) (phi / Mth.TWO_PI), (float) (1.0 - cosTheta), false);
        }

        var pos = new Vector3f(
                (float) (r * sinTheta * Math.cos(phi)),
                (float) (r * cosTheta),
                (float) (r * sinTheta * Math.sin(phi))
        ).mul(scale);

        particle.setSimPos(Vector3fHelper.rotateYXY(new Vector3f(pos), rotation).add(position).add(particle.getSimPosWithoutNoise()), true);
        particle.setInternalVelocity(pos.lengthSquared() > 1e-12f
                ? Vector3fHelper.rotateYXY(new Vector3f(pos).normalize().mul(0.05f), rotation)
                : new Vector3f());
    }

    @Override
    public List<Pair<Vector3f, Vector3f>> getGuideLines(IParticleEmitter emitter, Vector3f position, Vector3f rotation, Vector3f scale) {
        var lines = new ArrayList<Pair<Vector3f, Vector3f>>();
        var outer = radius;
        var inner = (1 - radiusThickness) * radius;
        var arcRad = arc * Mth.TWO_PI / 360f;
        int segments = Math.max(8, (int) (arc / 15));
        int meridians = Math.max(4, segments / 2);
        int parallels = Math.max(3, segments / 4);

        addShell(lines, outer, arcRad, segments, meridians, parallels, position, rotation, scale);
        if (radiusThickness < 1.0f && inner > 1e-4f) {
            addShell(lines, inner, arcRad, segments, meridians, parallels, position, rotation, scale);
        }
        return lines;
    }

    private static void addShell(List<Pair<Vector3f, Vector3f>> lines, float r, float arcRad,
                                 int segments, int meridians, int parallels,
                                 Vector3f position, Vector3f rotation, Vector3f scale) {
        for (int i = 0; i <= parallels; i++) {
            float theta = (float) (Math.PI * 0.5 * i / parallels);
            float y = (float) (r * Math.cos(theta));
            float cr = (float) (r * Math.sin(theta));
            if (cr < 1e-4f) continue;
            for (int j = 0; j < segments; j++) {
                float phi1 = j * arcRad / segments;
                float phi2 = (j + 1) * arcRad / segments;
                var p1 = Vector3fHelper.rotateYXY(new Vector3f((float) (cr * Math.cos(phi1)), y, (float) (cr * Math.sin(phi1))).mul(scale), rotation).add(position);
                var p2 = Vector3fHelper.rotateYXY(new Vector3f((float) (cr * Math.cos(phi2)), y, (float) (cr * Math.sin(phi2))).mul(scale), rotation).add(position);
                lines.add(new Pair<>(p1, p2));
            }
        }
        for (int i = 0; i <= meridians; i++) {
            if (i == meridians && arcRad >= Mth.TWO_PI - 1e-4f) break;
            float phi = i * arcRad / meridians;
            for (int j = 0; j < parallels; j++) {
                float t1 = (float) (Math.PI * 0.5 * j / parallels);
                float t2 = (float) (Math.PI * 0.5 * (j + 1) / parallels);
                var p1 = Vector3fHelper.rotateYXY(new Vector3f((float) (r * Math.sin(t1) * Math.cos(phi)), (float) (r * Math.cos(t1)), (float) (r * Math.sin(t1) * Math.sin(phi))).mul(scale), rotation).add(position);
                var p2 = Vector3fHelper.rotateYXY(new Vector3f((float) (r * Math.sin(t2) * Math.cos(phi)), (float) (r * Math.cos(t2)), (float) (r * Math.sin(t2) * Math.sin(phi))).mul(scale), rotation).add(position);
                lines.add(new Pair<>(p1, p2));
            }
        }
    }
}
