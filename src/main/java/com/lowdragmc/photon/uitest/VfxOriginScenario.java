package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.vfx.data.points.PointsValue;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Places in the world count from somewhere near the effect. Where that is must not be seen: every preset is played
 * twice at the same place, with places counted from there and from somewhere else.
 */
@LDLRegisterClient(name = "vfx_origin", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxOriginScenario implements UIScenario {
    private static final Vector3f AWAY = new Vector3f(6, 3, -7);
    private static final double SECONDS = 4;
    /** What scan_morph shows. */
    private static final List<PointsValue> CLOUDS = List.of(new PointsValue(Photon.id("points/azaleas.ply")), new PointsValue(Photon.id("points/old_tree.ply")));

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(600_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        var chosen = System.getProperty("photon.vfx.presets");
        s.step("ask for the point clouds", ctx -> CLOUDS.forEach(cloud -> cloud.source().get()))
                .waitUntil("they are read", ctx -> CLOUDS.stream().allMatch(cloud -> cloud.source().get().cloud().count() > 0));
        for (var name : chosen == null ? VFXPresets.all().keySet() : List.of(chosen.split(","))) {
            s.step(name, ctx -> compare(ctx, name)).frames(1);
        }
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static void compare(TestContext ctx, String name) {
        var graph = VFXPresets.all().get(name).get();
        var names = VFXOutline.of(graph).emitters().stream().map(VFXOutline.Emitter::name).toList();
        try (var sim = new VfxSim(graph)) {
            var there = play(sim, 1, new Vector3f(), 0);
            var otherwise = new ArrayList<>(List.of(play(sim, 2, new Vector3f(), 0)));
            var here = play(sim, 1, AWAY, 0);
            var turned = play(sim, 1, AWAY, (float) Math.PI / 2);
            for (int i = 0; i < there.size(); i++) {
                int emitter = i;
                var what = name + ", " + (names.get(i).isEmpty() ? "particles" : names.get(i));
                double apart = apart(there.get(i), here.get(i)), around = apart(there.get(i), turned.get(i)), usual = usual(there, otherwise, i);
                // where a few are says little about where others may be
                for (int seed = 3; seed < 9 && Math.max(apart, around) >= 0.1 + 2 * usual; seed++) {
                    if (otherwise.size() < seed - 1) otherwise.add(play(sim, seed, new Vector3f(), 0));
                    usual = usual(there, otherwise, i);
                }
                int many = there.get(i)[0].length, now = here.get(i)[0].length, other = otherwise.getFirst().get(i)[0].length;
                ctx.log(String.format(Locale.ROOT, "%s: %d, %d and %d, %.3f and %.3f turned instead of %.3f, %d times", what, many, other, now, apart, around, usual, otherwise.size()));
                if (around >= 0.1 + 2 * usual) ctx.log(what + " in the middle at " + middle(there.get(i)) + ", turned " + middle(turned.get(i)) + ", otherwise " + otherwise.stream().map(play -> middle(play.get(emitter))).toList());
                ctx.check(what + ": as many", Math.abs(now - many) <= 3 + 0.05 * many + 2 * Math.abs(other - many), many, now);
                ctx.check(what + ": in the same places", apart < 0.1 + 2 * usual, "< " + (0.1 + 2 * usual), apart);
                ctx.check(what + ": turned with the object", around < 0.1 + 2 * usual, "< " + (0.1 + 2 * usual), around);
            }
        }
    }

    private static String middle(double[][] places) {
        return Arrays.stream(places).map(axis -> String.format(Locale.ROOT, "%.2f", Arrays.stream(axis).average().orElse(Double.NaN))).toList().toString();
    }

    /** How far they are from where they are in another play, at most. */
    private static double usual(List<double[][]> there, List<List<double[][]>> otherwise, int emitter) {
        return otherwise.stream().mapToDouble(play -> apart(there.get(emitter), play.get(emitter))).max().orElse(0);
    }

    /** Of each emitter where its particles are, seen from the object: all x, all y and all z, in order. */
    private static List<double[][]> play(VfxSim sim, int seed, Vector3f counted, float turned) {
        sim.again(seed).at(new Matrix4f().translation(counted).rotateY(turned), new Vector3d(AWAY).sub(counted)).run(SECONDS);
        var emitters = new ArrayList<double[][]>();
        for (int i = 0; i < sim.instance.systems().size(); i++) {
            boolean world = sim.program.systems().get(i).system().space() == VFXSpace.WORLD;
            // one that is always in the middle has no position to keep
            var particles = sim.particles(i).stream().filter(particle -> particle.values().containsKey("position")).map(particle -> new Vector3f(particle.get("position", 0), particle.get("position", 1), particle.get("position", 2)))
                    .map(place -> world ? place.sub(counted).rotateY(-turned) : place).toList();
            var places = new double[3][];
            for (int axis = 0; axis < 3; axis++) {
                int c = axis;
                places[axis] = particles.stream().mapToDouble(place -> place.get(c)).sorted().toArray();
            }
            emitters.add(places);
        }
        return emitters;
    }

    /** How far on average the particles of one are to be moved to be like those of the other. */
    private static double apart(double[][] one, double[][] other) {
        if (one[0].length == 0 || other[0].length == 0) return 0;
        double sum = 0;
        for (int axis = 0; axis < 3; axis++) {
            double way = 0;
            for (int i = 0; i < 100; i++) {
                way += Math.abs(one[axis][(int) ((i + 0.5) / 100 * one[axis].length)] - other[axis][(int) ((i + 0.5) / 100 * other[axis].length)]);
            }
            sum += way / 100;
        }
        return sum;
    }
}
