package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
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
    /** Their water and wind are in a long box, and one in the world does not turn with the object. */
    private static final Set<String> LONG = Set.of("force_field", "sandstorm");

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(600_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        var chosen = System.getProperty("photon.vfx.presets");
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
            var otherwise = play(sim, 2, new Vector3f(), 0);
            var here = play(sim, 1, AWAY, 0);
            var turned = play(sim, 1, AWAY, (float) Math.PI / 2);
            for (int i = 0; i < there.size(); i++) {
                var what = name + ", " + (names.get(i).isEmpty() ? "particles" : names.get(i));
                double apart = apart(there.get(i), here.get(i)), usual = apart(there.get(i), otherwise.get(i));
                double around = apart(there.get(i), turned.get(i));
                ctx.log(String.format(Locale.ROOT, "%s: %d, %d and %d, %.3f and %.3f turned instead of %.3f", what, there.get(i)[0].length, otherwise.get(i)[0].length, here.get(i)[0].length, apart, around, usual));
                ctx.check(what + ": as many", Math.abs(here.get(i)[0].length - there.get(i)[0].length) <= 3 + 0.05 * there.get(i)[0].length + 2 * Math.abs(otherwise.get(i)[0].length - there.get(i)[0].length),
                        there.get(i)[0].length, here.get(i)[0].length);
                ctx.check(what + ": in the same places", apart < 0.1 + 2 * usual, "< " + (0.1 + 2 * usual), apart);
                if (!LONG.contains(name)) ctx.check(what + ": turned with the object", around < 0.1 + 2 * usual, "< " + (0.1 + 2 * usual), around);
            }
        }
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
