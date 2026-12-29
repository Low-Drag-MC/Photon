package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;

/** A slash that hits: an arc, a flash, sparks with trails, chips and dust, then the same graph in another colour. Made with the mouse and the keyboard alone. */
@LDLRegisterClient(name = "vfx_artist2_slash", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxArtist2SlashScenario implements UIScenario {
    private static final String MAKE = """
            # the arc: a beam round a circle whose ends run after each other
            click "+ Emitter"
            await "Double Click to Add"
            wait 6
            click @200,71
            type beam
            wait 10
            key enter
            wait 8
            look "beam"
            click row "beam/Initialize"
            wait 3
            set @848,83 slash
            set field "Points per Strip" 48
            click row "slash/Set Lifetime"
            wait 3
            set field "Lifetime" 0.35
            click row "slash/Path"
            wait 3
            click @842,112
            wait 3
            click "Around a Shape"
            wait 4
            set field "Radius" 1.8
            set field "Arc" 200
            set field "Center"[1] 1.1
            scroll @840,280 -10
            click ring "End"
            wait 3
            click "Curve over Life"
            wait 4
            scroll @840,280 -10
            curve "curve" 0.45:1
            click ring "Start"
            wait 3
            click "Curve over Life"
            wait 4
            curve "curve"[0] 0.35:0
            # thin at both ends
            add "slash/Update" attribute over
            pick "Attribute" "Size"
            pick "By" "Along Strip"
            pick "Composition" "Overwrite"
            set field "From" 0.02
            set field "To" 0.55
            curve "Curve" Bump
            shot arc
            # the colour becomes something that every object may choose for itself
            click row "slash/Set Color"
            wait 3
            click ring "Color"
            wait 3
            hover "Exposed Variable"
            wait 4
            click "Make a New One"
            wait 6
            click @12,65
            wait 4
            click @48,87
            wait 4
            set field "Variable Name" Slash Color
            click @12,65
            wait 3
            click @270,480
            wait 2
            shot variable
            # sparks out of the hit at the front of the arc, each with a trail of its own
            click "+ Emitter"
            await "Double Click to Add"
            wait 6
            click @200,71
            type sparks
            wait 10
            key enter
            wait 8
            look "sparks"
            click row "sparks/Spawn Rate"
            key delete
            add "sparks/Spawn" spawn burst
            set field "Count" 70
            click row "sparks/Initialize"
            wait 3
            set field "Place"[1] 1.1
            set field "Place"[2] 1.8
            set field "Capacity" 256
            set field "Delay Before" 0.1
            add "sparks/Update" trigger
            pick "When" "Over Time"
            set field "Rate" 60
            click "Nothing Yet…"
            wait 4
            click "New Emitter…"
            wait 6
            type trail
            wait 4
            key enter
            wait 8
            look "trail"
            add "trail/Initialize" inherit from
            add "trail/Initialize" set attribute
            pick "Attribute" "Strip Index"
            click ring "Strip Index"
            wait 3
            hover "Particle Attribute"
            wait 4
            click "Particle ID"
            wait 4
            pick "From" "Source"
            click row "trail/Set Lifetime"
            wait 3
            set field "Lifetime" 0.22
            click row "trail/Set Size"
            wait 3
            set field "Size" 0.05
            click row "trail/Set Color"
            wait 3
            click ring "Color"
            wait 3
            hover "Exposed Variable"
            wait 4
            click "Slash Color"
            wait 4
            shot trails
            # the flash, the chips and the dust, a tenth of a second after the arc begins
            click "+ Emitter"
            await "Double Click to Add"
            wait 6
            click @200,71
            type glow
            wait 10
            key enter
            wait 8
            look "glow"
            click row "glow/Spawn Periodic Burst"
            key delete
            add "glow/Spawn" spawn burst
            set field "Count" 1
            click row "glow/Set Lifetime"
            wait 3
            set field "Lifetime" 0.18
            click row "glow/Set Size"
            wait 3
            set field "Size" 2.6
            click row "glow/Set Color"
            wait 3
            click ring "Color"
            wait 3
            hover "Exposed Variable"
            wait 4
            click "Slash Color"
            wait 4
            click row "glow/Attribute over Life · Color"
            wait 3
            pick "Attribute" "Alpha"
            click row "glow/Initialize"
            wait 3
            set @848,83 flash
            set field "Place"[1] 1.1
            set field "Place"[2] 1.8
            set field "Delay Before" 0.1
            click more "flash"
            wait 3
            click "Light Output"
            wait 5
            click "+ Emitter"
            await "Double Click to Add"
            wait 6
            click @200,71
            type debris
            wait 10
            key enter
            wait 8
            look "debris"
            click row "debris/Spawn Burst"
            wait 3
            set field "Count" 9
            click row "debris/Attribute over Life · Size"
            wait 3
            curve "Curve" 0.85:0
            click row "debris/Set Angular Velocity"
            key delete
            add "debris/Update" spin
            click row "debris/Initialize"
            wait 3
            set @848,83 chips
            set field "Place"[1] 1
            set field "Place"[2] 1.8
            set field "Delay Before" 0.1
            click "+ Emitter"
            await "Double Click to Add"
            wait 6
            click @200,71
            type smoke puffs
            wait 10
            key enter
            wait 8
            look "puffs"
            click row "puffs/Spawn Rate"
            key delete
            add "puffs/Spawn" spawn burst
            set field "Count" 9
            click row "puffs/Set Lifetime"
            wait 3
            set field "From" 0.6
            set field "To" 1.3
            click row "puffs/Set Size"
            wait 3
            set field "From" 0.5
            set field "To" 0.9
            click row "puffs/Initialize"
            wait 3
            set @848,83 dust
            set field "Place"[1] 0.2
            set field "Place"[2] 1.8
            set field "Delay Before" 0.1
            shot all
            """;

    private static final String LOOK = """
            # a closer look, and slower
            click @706,445
            wait 4
            hover "Speed"[-1]
            wait 4
            click "× 0.1"
            wait 3
            click @150,500
            wait 2
            scroll @520,250 14
            wait 2
            click @357,445
            wait 24
            shot slash_1
            wait 14
            shot slash_2
            wait 14
            shot slash_3
            wait 20
            shot slash_4
            wait 60
            shot slash_5
            wait 100
            shot slash_6
            key ctrl+s
            wait 5
            """;

    private static final String OTHER = """
            # the same graph on a second object, which chooses another colour
            key ctrl+s
            wait 4
            click @706,445
            wait 5
            hover "Speed"[-1]
            wait 4
            click "× 1"
            wait 3
            click "Scene"
            wait 6
            dclick @31,26
            wait 10
            click @70,57
            wait 8
            click @861,271
            wait 6
            set "r" +71,0 255
            set "g" +71,0 60
            set "b" +71,0 40
            key esc
            wait 3
            scroll @480,300 5
            click "Restart"
            wait 2
            shot other_1
            wait 1
            shot other_2
            wait 3
            shot other_3
            wait 8
            shot other_4
            key ctrl+z
            key ctrl+z
            key ctrl+z
            wait 4
            shot object
            """;

    @Override
    public void configure(ScenarioOptions options) {
        VfxArtist2.configure(options);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxArtist2.make(s, "vfx_artist2_slash", MAKE, 6, LOOK, OTHER);
    }
}
