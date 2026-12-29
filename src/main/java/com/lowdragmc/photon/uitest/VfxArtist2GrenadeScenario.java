package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import java.util.Map;

/** A can that lands and fills a room with smoke, with a light of its own in it. Made with the mouse and the keyboard alone. */
@LDLRegisterClient(name = "vfx_artist2_grenade", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxArtist2GrenadeScenario implements UIScenario {
    private static final String MAKE = """
            # the smoke of a template, set to the size of a room
            emitter simulated smoke
            await card "Simulated Smoke"
            click row "Simulated Smoke/Smoke Output"
            set field "Smoke per Second" 6
            set field "Heat per Second" 1
            set field "Carries Along" 0
            set field "Radius" 0.5
            open "Box"
            set field "Box Size"[0] 9
            set field "Box Size"[1] 4
            set field "Box Size"[2] 9
            set field "Box Center"[1] 2
            set field "Resolution" 96
            click box "Closed Box"
            shot gr_box
            fold "Box"
            open "Gas"
            set field "Dissipation" 0.12
            set field "Buoyancy" 1.5
            set field "Weight of the Smoke" 0.5
            set field "Expansion" 3
            fold "Gas"
            open "Light and Glow"
            set field "Opacity" 1.4
            shot gr_smoke
            # the can, which gets this smoke as a second output
            click row "Simulated Smoke/Smoke Output"
            key ctrl+c
            emitter debris
            await card "Debris"
            click row "Debris/Mesh Output"
            key ctrl+v
            await row "Debris/Smoke Output"
            shot gr_pasted
            click row "Debris/Initialize"
            set field "Place"[0] -3
            set field "Place"[1] 1.6
            set field "Name" can
            set value "can/Spawn Burst" 1
            click row "can/Speed"
            set field "Min" 4
            set field "Max" 4
            set field "Vector"[0] 1
            set field "Vector"[1] 0.5
            set field "Spread" 0
            click row "can/Set Lifetime"
            set field "From" 20
            set field "To" 20
            click row "can/Set Size"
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
            shot gr_mesh
            click "select mesh"
            wait 6
            shot gr_meshes
            click entry "cylinder"
            click "Confirm"
            wait 5
            shot gr_cylinder
            menu more "can" -> Light Output
            await row "can/Light Output"
            set field "Intensity" 22
            set field "Range" 9
            add "can/Light Output" set color
            color "Color" 170 60 255
            shot gr_can
            look "Simulated Smoke"
            key delete
            wait 3
            # gas that shoots out of it
            look "can"
            add "can/Update" trigger
            pick "When" "Over Time"
            set field "Rate" 30
            menu "Nothing Yet…" -> New Emitter…
            choose empty
            await card "Emitter 2"
            shot gr_jet0
            set field "Name" jet
            pick "Space" "World"
            shot gr_jet1
            add "jet/Initialize" speed
            set field "Min" 3
            set field "Max" 6
            set field "Spread" 75
            add "jet/Initialize" set lifetime
            set value "jet/Set Lifetime" 0.5
            click row "jet/Quad Output"
            key delete
            menu more "jet" -> Feed Smoke
            wait 5
            shot gr_feed
            set field "Smoke per Second" 10
            set field "Heat per Second" 1
            set field "Radius" 0.6
            shot gr_all
            """;

    private static final String LOOK = """
            click canvas
            key ctrl+s
            # somebody walks through it, in a room without a light
            menu tip "Playback and Surroundings" -> Creatures > Around It
            menu tip "Playback and Surroundings" -> Room with a Door
            menu tip "Playback and Surroundings" -> Night
            fold "Graph Inspector"
            enlarge "VFX Preview"
            scroll scene 5
            click tip "Restart"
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
        VfxArtist2.make(s, "vfx_artist2_grenade", MAKE);
        VfxArtist2.came(s, "the grenade", Map.of("can", 1, "jet", 10));
        s.step("as it was set", ctx -> {
            VfxArtist2.holds(ctx, "can/Set Lifetime", "a", 20f);
            VfxArtist2.holds(ctx, "can/Set Size", "b", 0.3f);
            VfxArtist2.holds(ctx, "can/Smoke Output", "smokeRate", 6f);
            VfxArtist2.holds(ctx, "can/Light Output", "intensity", 22f);
            VfxArtist2.holds(ctx, "jet/Feed Smoke", "smokeRate", 10f);
            VfxArtist2.holds(ctx, "jet/Set Lifetime", "value", 0.5f);
        });
        VfxArtist2.play(s, "smoke in a dark room", LOOK);
        VfxArtist2.close(s);
    }
}
