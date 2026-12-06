package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;

/** Writes the portal and parallax examples of {@link PortalShowcaseScenario} without rendering them. */
@LDLRegisterClient(name = "portal_examples", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class PortalExamplesScenario implements UIScenario {
    @Override
    public void define(ScenarioBuilder s) {
        s.step("save the examples", PortalShowcaseScenario::saveExamples);
    }
}
