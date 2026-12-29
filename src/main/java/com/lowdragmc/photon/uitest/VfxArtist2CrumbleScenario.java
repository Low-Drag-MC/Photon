package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import java.util.Map;

/** A zombie that falls apart from its head down, with dust where the pieces land and motes that rise from its hands. Made with the mouse and the keyboard alone. */
@LDLRegisterClient(name = "vfx_artist2_crumble", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxArtist2CrumbleScenario implements UIScenario {
    private static final String MAKE = """
            # what breaks is a variable of the template: the model and the skin of a creature
            emitter breaking
            await card "Breaking Apart"
            open "Blackboard"
            click variable "Mesh"
            pick "Model Source"[1] "Entity Model"
            click box "Stand-In"
            wait 3
            key ctrl+a
            type zombie
            wait 12
            key enter
            wait 6
            click box "Hide the Entity"
            set field "Hidden For" 6
            set field "Pieces" 90
            fold "Blackboard"
            # it stands until the edge has come down to a piece
            look "Breaking Apart"
            add "Breaking Apart/Update" hold together
            menu ring "Loosen" -> More than a Number > Effect Time
            wait 3
            menu ring "b" -> Other Nodes…
            await search
            type sweep
            await item "Order"
            # the outputs of a node are under its triangle, and the first of them is not the one that is wanted
            click arrow "Order"
            dclick item "When"
            wait 8
            open "b"
            click box "Backwards"
            set field "Center"[1] 1
            set field "Begins" 0.6
            set field "Lasts" 1.3
            shot edge
            # held pieces go on turning in their place
            click row "Breaking Apart/Set Angular Velocity"
            key delete
            click row "Breaking Apart/Speed"
            set field "Min" 0.2
            set field "Max" 1
            # the pieces fade instead of getting smaller, which takes a material that lets through
            click row "Breaking Apart/Attribute over Life · Size"
            pick "Attribute" "Alpha"
            curve "Curve" 0.7:0
            click "Make It See-Through"
            # dust where a piece lands
            add "Breaking Apart/Update" trigger
            pick "When" "On Collision"
            menu "Nothing Yet…" -> New Emitter…
            choose smoke puffs
            await card "Smoke Puffs"
            set field "Name" dust
            click row "dust/Position (Shape)"
            key delete
            set value "dust/Set Size" 0.2 0.45
            set value "dust/Set Lifetime" 0.6 1.4
            add "dust/Initialize" set alpha
            set field "Alpha" 0.2
            shot dust
            # motes that rise from the hands
            emitter glitter
            await card "Surface Glitter"
            set field "Name" motes
            pick "Space" "World"
            pick "Runs" "Once"
            set field "Duration" 1.8
            shot motes0
            click row "motes/Position (Mesh)"
            key delete
            set value "motes/Spawn Rate" 70
            set value "motes/Set Size" 0.03 0.08
            click row "motes/Speed"
            pick "Mode" "Vector"
            set field "Min" 0.4
            set field "Max" 1.1
            set field "Spread" 20
            add "motes/Initialize" set color
            color "Color" 255 255 255 4
            shot motes1
            add "motes/Initialize" set position
            menu ring "Position" -> Other Nodes…
            await search
            type entity by
            wait 12
            shot entity_by
            click arrow "Entity by Number"
            dclick item "End"
            open "Position"
            pick "Parts" "Hands"
            set field "Range" 2
            click box "Include Owner"
            menu ring "Index" -> Random per Particle
            shot hands
            """;

    private static final String LOOK = """
            click canvas
            key ctrl+s
            fold "Graph Inspector"
            enlarge "VFX Preview"
            scroll scene 5
            click tip "Restart"
            wait 12
            shot crumble_1
            wait 8
            shot crumble_2
            wait 8
            shot crumble_3
            wait 14
            shot crumble_4
            wait 30
            shot crumble_5
            wait 40
            shot crumble_6
            # somebody who has the effect: it is a villager then, with a skin of its own
            menu tip "Playback and Surroundings" -> Creatures > Around It, and One Has It
            click tip "Restart"
            wait 12
            shot owner_1
            wait 12
            shot owner_2
            wait 12
            shot owner_3
            """;

    @Override
    public void configure(ScenarioOptions options) {
        VfxArtist2.configure(options);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxArtist2.make(s, "vfx_artist2_crumble", MAKE);
        VfxArtist2.came(s, "the zombie", Map.of("Breaking Apart", 80, "dust", 100, "motes", 50));
        s.step("as it was set", ctx -> {
            VfxArtist2.holds(ctx, "Breaking Apart/Speed", "max", 1f);
            VfxArtist2.holds(ctx, "dust/Set Size", "b", 0.45f);
            VfxArtist2.holds(ctx, "dust/Set Alpha", "value", 0.2f);
            VfxArtist2.holds(ctx, "motes/Spawn Rate", "rate", 70f);
        });
        VfxArtist2.play(s, "it falls apart", LOOK);
        VfxArtist2.close(s);
    }
}
