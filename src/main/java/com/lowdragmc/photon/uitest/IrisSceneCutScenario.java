package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;

import java.util.Map;
import java.util.TreeMap;

/**
 * Where the finder cuts the packs that are in {@code shaderpacks/}, with their options as they are. The answers
 * were checked one by one with a marker painted at the cut. Packs that are missing are skipped.
 */
@LDLRegisterClient(name = "iris_scene_cut", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class IrisSceneCutScenario implements UIScenario {
    private static final int LOAD_WAIT_FRAMES = 1200;
    private static final String NOT_UNDERSTOOD = "none";

    private static final Map<String, String> EXPECTED = new TreeMap<>(Map.ofEntries(
            Map.entry("BSL_v10.0.zip", "composite1/0"),
            Map.entry("BSL_v10.1.3.zip", "composite1/0"),
            Map.entry("Bliss_v2.1.2_(Chocapic13_Shaders_edit).zip", "composite5/3"),
            Map.entry("ComplementaryReimagined_r5.5.1.zip", "composite3/0"),
            Map.entry("Derivative Main d24.4.14.zip", "composite3/4"),
            Map.entry("KappaPT_v18.13_2026-5-13_13.21.zip", "composite4/0"),
            Map.entry("Kappa_v5.4_T2.zip", "composite4/0"),
            Map.entry("NostalgiaVX_v11.15_2026-5-13_13.35.zip", "composite5/0"),
            Map.entry("Nostalgia_v5.2_T2.zip", "composite4/0"),
            Map.entry("Potato_v1.0b.zip", "composite3/0"),
            Map.entry("RRe36-shader_v10.1.zip", "composite2/0"),
            Map.entry("Revoxelation Primitive Demo V.zip", "composite7/0"),
            Map.entry("Robobo1221s shaders V 6.0 Extreme.zip", "final/0"),
            // keeps the picture in a quarter of that buffer: the check against the screen has to refuse it
            Map.entry("SEUS PTGI HRR Test 2.1 GFME v1.9.zip", "composite5/1"),
            Map.entry("Solas Shader V3.6.zip", "composite13/0"),
            Map.entry("Sundial Dev Build 2026-07-04.zip", "composite8/5"),
            Map.entry("iterationRP Alpha 0.8.25.zip", "composite65/6"),
            Map.entry("iterationRP Alpha 0.8.26 hotfix.zip", "composite65/6"),
            Map.entry("iterationT 3.2.0.zip", "composite7/1"),
            Map.entry("miniature-shader-2.18.11.zip", NOT_UNDERSTOOD),
            Map.entry("photon_v1.3b.zip", "composite4/0"),
            Map.entry("rethinking-voxels_r0.1-beta9.zip", "composite3/0")));

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(1_800_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        EXPECTED.forEach((pack, expected) -> {
            if (LightTestConfig.hasShaderPack(pack)) define(s, pack, expected);
        });
        s.teardown("restore", ctx -> LightTestConfig.restore());
    }

    private static void define(ScenarioBuilder s, String pack, String expected) {
        int[] waited = {0};
        s.step("load " + pack, ctx -> LightTestConfig.selectShaderPack(pack))
                .step("wait for " + pack, ctx -> {
                    if (!IrisCompat.isUsingShaderPack() && ++waited[0] < LOAD_WAIT_FRAMES) ctx.repeat(pack);
                })
                .timeoutMs(120_000)
                .frames(5)
                .check("the cut of " + pack, ctx -> {
                    long start = System.nanoTime();
                    var result = IrisCompat.sceneCut();
                    long micros = (System.nanoTime() - start) / 1000;
                    if (result == null) {
                        ctx.log(pack + ": the chain could not be read");
                        return false;
                    }
                    String found = result.cut() == null ? NOT_UNDERSTOOD
                            : result.cut().pass() + "/" + result.cut().colortex();
                    ctx.log("%s: %s, expected %s; %s; display %s; %d us %s".formatted(pack, found, expected,
                            result.cut() == null ? result.reason() : result.cut(), result.display(), micros,
                            result.trace()));
                    return found.equals(expected);
                });
    }
}
