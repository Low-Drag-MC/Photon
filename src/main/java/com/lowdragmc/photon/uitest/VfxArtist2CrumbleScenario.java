package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;

/** A zombie that falls apart from its head down, with dust where the pieces land and motes that rise from its hands. Made with the mouse and the keyboard alone. */
@LDLRegisterClient(name = "vfx_artist2_crumble", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxArtist2CrumbleScenario implements UIScenario {
    private static final String MAKE = """
            # what breaks is a variable of the template: the model and the skin of a creature
            click "+ Emitter"
            await "Double Click to Add"
            wait 6
            click @200,71
            type breaking
            wait 10
            key enter
            wait 8
            unless "Mesh" click @12,65
            wait 4
            click "Mesh"
            wait 4
            pick "Model Source"[-1] "Entity Model"
            wait 6
            click @860,248
            wait 3
            key ctrl+a
            type zombie
            wait 12
            # the exact name is the last of the hits
            click @827,283
            wait 5
            click @831,203
            wait 2
            set field "Hidden For" 6
            set field "Pieces" 90
            click @12,65
            wait 2
            # it stands until the edge has come down to a piece
            look "breaking"
            add "breaking/Update" hold together
            click ring "Mesh"[0]
            wait 3
            hover "Exposed Variable"
            wait 4
            click "mesh"
            wait 3
            click ring "Loosen"
            wait 3
            click "More than a Number"
            wait 4
            click "Effect Time"
            wait 4
            click ring "b"
            wait 3
            click "Other Nodes…"
            wait 12
            type sweep
            wait 12
            # the outputs of a node are under a triangle, the first of them is not the one that is wanted
            click @820,264
            wait 5
            dclick "When"
            wait 8
            click @746,226
            wait 5
            click @806,262
            wait 3
            set field "Center"[1] 1
            set field "Begins" 0.6
            set field "Lasts" 1.3
            # held pieces go on turning in their place
            click row "breaking/Set Angular Velocity"
            key delete
            click row "breaking/Speed"
            wait 3
            set field "Min" 0.2
            set field "Max" 1
            # the pieces fade instead of getting smaller, which takes a material that lets through
            click row "breaking/Attribute over Life · Size"
            wait 3
            pick "Attribute" "Alpha"
            curve "Curve" 0.7:0
            click row "breaking/Mesh Output"
            wait 3
            unless "Materials" click "Look"
            wait 3
            scroll @840,400 -6
            wait 2
            pick "Blend" "Alpha"
            wait 2
            # dust where a piece lands
            add "breaking/Update" trigger
            pick "When" "On Collision"
            click "Nothing Yet…"
            wait 4
            click "New Emitter…"
            wait 10
            type smoke puffs
            wait 10
            key enter
            wait 8
            set @848,83 dust
            look "dust"
            click row "dust/Position (Shape)"
            key delete
            add "dust/Initialize" inherit from
            click row "dust/Set Size"
            wait 3
            set field "From" 0.25
            set field "To" 0.55
            click row "dust/Set Lifetime"
            wait 3
            set field "From" 0.6
            set field "To" 1.4
            add "dust/Initialize" set alpha
            set field "Alpha" 0.35
            # motes that rise from the hands
            click "+ Emitter"
            await "Double Click to Add"
            wait 6
            click @200,71
            type glitter
            wait 10
            key enter
            wait 8
            set @848,83 motes
            pick "Space" "World"
            pick "Runs" "Once"
            set field "Duration" 1.8
            look "motes"
            click row "motes/Position (Mesh)"
            key delete
            click row "motes/Spawn Rate"
            wait 3
            set field "Rate" 70
            click row "motes/Set Size"
            wait 3
            set field "From" 0.03
            set field "To" 0.08
            click row "motes/Speed"
            wait 3
            pick "Mode" "Vector"
            set field "Min" 0.4
            set field "Max" 1.1
            set field "Spread" 20
            add "motes/Initialize" set color
            color "Color" 255 255 255 4
            add "motes/Initialize" set position
            click ring "Position"
            wait 3
            click "Other Nodes…"
            wait 12
            type entity by
            wait 12
            click @820,197
            wait 5
            dclick "End"
            wait 8
            click @818,210
            wait 2
            pick "Parts" "Hands"
            set field "Range" 2
            click ring "Index"
            wait 4
            click "Random per Particle"
            wait 4
            shot hands
            """;

    private static final String LOOK = """
            click @150,500
            key ctrl+s
            wait 4
            scroll @520,250 5
            click @357,445
            wait 6
            shot crumble_1
            wait 14
            shot crumble_2
            wait 8
            shot crumble_3
            wait 12
            shot crumble_4
            wait 30
            shot crumble_5
            wait 40
            shot crumble_6
            # somebody who has the effect: it is a villager then, with a skin of its own
            click @706,445
            wait 5
            hover "Creatures"
            wait 5
            click "Around It, and One Has It"
            wait 3
            click @357,445
            wait 26
            shot owner
            """;

    @Override
    public void configure(ScenarioOptions options) {
        VfxArtist2.configure(options);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxArtist2.make(s, "vfx_artist2_crumble", MAKE, 3, LOOK);
    }
}
