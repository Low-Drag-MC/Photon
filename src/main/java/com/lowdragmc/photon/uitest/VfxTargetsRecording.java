package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIRecording;

/** {@link VfxTargetsScenario} as videos, one for each of its scenes. */
@LDLRegisterClient(name = "vfx_targets", group = "photon", registry = UIRecording.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxTargetsRecording implements UIRecording {
    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(900_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxTargetsScenario.script(s, true);
    }
}
