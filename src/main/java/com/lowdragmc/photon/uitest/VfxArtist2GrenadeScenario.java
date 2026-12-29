package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;

/** A can that lands and fills a room with smoke, with a light of its own in it. Made with the mouse and the keyboard alone. */
@LDLRegisterClient(name = "vfx_artist2_grenade", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxArtist2GrenadeScenario implements UIScenario {
    private static final String MAKE = """
            # the smoke of a template, set to the size of a room
            click "+ Emitter"
            await "Double Click to Add"
            wait 6
            click @200,71
            type simulated smoke
            wait 10
            key enter
            wait 8
            look "fluid"
            click row "fluid/Smoke Output"
            wait 3
            click "Look"
            wait 2
            click "Box"
            wait 2
            set field "Box Size"[0] 9
            set field "Box Size"[1] 4
            set field "Box Size"[2] 9
            set field "Box Center"[1] 2
            set field "Resolution" 96
            click "Closed Box" +37,0
            shot gr_box
            click "Box"
            wait 2
            click "Gas"
            wait 2
            set field "Dissipation" 0.12
            set field "Buoyancy" 1.5
            set field "Weight of the Smoke" 0.5
            set field "Expansion" 3
            click "Gas"
            wait 2
            click "Light and Glow"
            wait 2
            set field "Opacity" 1.4
            click "Light and Glow"
            wait 2
            set field "Smoke per Second" 6
            set field "Heat per Second" 1
            set field "Carries Along" 0
            set field "Radius" 0.5
            shot gr_smoke
            # the can, which gets this smoke as a second output
            click "+ Emitter"
            await "Double Click to Add"
            wait 6
            click @200,71
            type debris
            wait 10
            key enter
            wait 8
            look "fluid"
            click row "fluid/Smoke Output"
            key ctrl+c
            look "debris"
            click row "debris/Mesh Output"
            key ctrl+v
            wait 5
            click row "debris/Initialize"
            wait 3
            set @848,83 can
            set field "Place"[0] -3
            set field "Place"[1] 1.6
            click row "can/Spawn Burst"
            wait 3
            set field "Count" 1
            click row "can/Speed"
            wait 3
            set field "Min" 4
            set field "Max" 4
            set field "Vector"[0] 1
            set field "Vector"[1] 0.5
            set field "Spread" 0
            click row "can/Set Lifetime"
            wait 3
            set field "From" 20
            set field "To" 20
            click row "can/Set Size"
            wait 3
            set field "From" 0.3
            set field "To" 0.3
            click row "can/Attribute over Life · Size"
            key delete
            click row "can/Set Angular Velocity"
            key delete
            add "can/Initialize" set color
            color "Color" 60 72 60
            add "can/Update" spin
            pick "Comes to Lie" "On a Side"
            add "can/Smoke Output" set color
            color "Color" 190 190 200
            click row "can/Mesh Output"
            wait 4
            click "select mesh"
            wait 6
            click @751,410
            click "Confirm"
            wait 5
            click more "can"
            wait 3
            click "Light Output"
            wait 5
            set field "Intensity" 22
            set field "Range" 9
            add "can/Light Output" set color
            color "Color" 170 60 255
            shot gr_can
            look "fluid"
            click row "fluid/Initialize"
            key delete
            wait 3
            # gas that shoots out of it
            look "can"
            add "can/Update" trigger
            pick "When" "Over Time"
            set field "Rate" 30
            click "Nothing Yet…"
            wait 4
            click "New Emitter…"
            wait 8
            type empty
            wait 10
            key enter
            wait 8
            set @848,83 jet
            pick "Space" "World"
            look "jet"
            add "jet/Initialize" inherit from
            add "jet/Initialize" speed
            set field "Min" 3
            set field "Max" 6
            set field "Spread" 75
            add "jet/Initialize" set lifetime
            set field "Lifetime" 0.5
            click row "jet/Quad Output"
            key delete
            click more "jet"
            wait 3
            click "Feed Smoke"
            wait 5
            set field "Smoke per Second" 10
            set field "Heat per Second" 1
            set field "Radius" 0.6
            click @150,500
            key ctrl+s
            wait 4
            shot gr_all
            """;

    private static final String LOOK = """
            click @706,445
            wait 5
            hover "Creatures"
            wait 5
            click "Around It"
            wait 3
            click @706,445
            wait 5
            click "Keep the Effect in View"
            wait 3
            scroll @520,250 6
            click @357,445
            wait 30
            shot grenade_1
            wait 40
            shot grenade_2
            wait 60
            shot grenade_3
            wait 90
            shot grenade_4
            wait 100
            shot grenade_5
            wait 100
            shot grenade_6
            """;

    @Override
    public void configure(ScenarioOptions options) {
        VfxArtist2.configure(options);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxArtist2.make(s, "vfx_artist2_grenade", MAKE, 2, LOOK);
    }
}
