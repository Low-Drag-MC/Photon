package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import java.util.Map;

/** A slash that hits: an arc, a flash, sparks with trails, chips and dust, then the object that plays it in another colour. Made with the mouse and the keyboard alone. */
@LDLRegisterClient(name = "vfx_artist2_slash", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxArtist2SlashScenario implements UIScenario {
    private static final String MAKE = """
            # the arc: a beam round a circle whose ends run after each other
            emitter beam
            await card "Beam"
            set field "Points per Strip" 48
            set field "Name" slash
            set value "slash/Set Lifetime" 0.35
            click row "slash/Path"
            pick "Way" "Around a Shape"
            shot way
            set field "Radius" 1.8
            set field "Arc" 200
            set field "Center"[1] 1.1
            menu ring "End" -> Curve over Life
            curve "curve" 0.45:1
            menu ring "Start" -> Curve over Life
            curve "curve" 0.35:0
            shot ends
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
            menu ring "Color" -> Exposed Variable > Make a New One
            await variable "Color"
            shot variable_made
            click variable "Color"
            set field "Variable Name" Slash Color
            shot variable
            fold "Blackboard"
            # sparks out of the hit at the front of the arc, each with a trail of its own
            emitter sparks
            await card "Sparks"
            shot sparks
            click row "Sparks/Spawn Rate"
            key delete
            add "Sparks/Spawn" spawn burst
            set value "Sparks/Spawn Burst" 70
            click row "Sparks/Initialize"
            set field "Place"[1] 1.1
            set field "Place"[2] 1.8
            set field "Capacity" 256
            set field "Delay Before" 0.1
            add "Sparks/Update" trigger
            shot trigger
            pick "When" "Over Time"
            set field "Rate" 60
            menu "Nothing Yet…" -> New Emitter…
            choose trail
            await card "Trail"
            shot trail
            set value "Trail/Set Lifetime" 0.22
            set value "Trail/Set Size" 0.05
            click row "Trail/Set Color"
            menu ring "Color" -> Exposed Variable > Slash Color
            shot trails
            # the flash, the chips and the dust, a tenth of a second after the arc begins
            emitter glow
            await card "Glow"
            click row "Glow/Spawn Periodic Burst"
            key delete
            add "Glow/Spawn" spawn burst
            set value "Glow/Spawn Burst" 1
            set value "Glow/Set Lifetime" 0.18
            set value "Glow/Set Size" 2.6
            click row "Glow/Set Color"
            menu ring "Color" -> Exposed Variable > Slash Color
            click row "Glow/Attribute over Life · Color"
            pick "Attribute" "Alpha"
            click row "Glow/Initialize"
            set field "Place"[1] 1.1
            set field "Place"[2] 1.8
            set field "Delay Before" 0.1
            set field "Name" flash
            menu more "flash" -> Light Output
            shot flash
            emitter debris
            await card "Debris"
            set value "Debris/Spawn Burst" 9
            click row "Debris/Attribute over Life · Size"
            curve "Curve" 0.85:0
            click row "Debris/Set Angular Velocity"
            key delete
            add "Debris/Update" spin
            click row "Debris/Initialize"
            set field "Place"[1] 1
            set field "Place"[2] 1.8
            set field "Delay Before" 0.1
            set field "Name" chips
            shot chips
            emitter smoke puffs
            await card "Smoke Puffs"
            click row "Smoke Puffs/Spawn Rate"
            key delete
            add "Smoke Puffs/Spawn" spawn burst
            set value "Smoke Puffs/Spawn Burst" 9
            click row "Smoke Puffs/Set Lifetime"
            set field "From" 0.6
            set field "To" 1.3
            click row "Smoke Puffs/Set Size"
            set field "From" 0.5
            set field "To" 0.9
            click row "Smoke Puffs/Initialize"
            set field "Place"[1] 0.2
            set field "Place"[2] 1.8
            set field "Delay Before" 0.1
            set field "Name" dust
            shot all
            """;

    private static final String LOOK = """
            # a closer look, and slower
            menu tip "Playback and Surroundings" -> Speed > × 0.1
            click canvas
            fold "Graph Inspector"
            enlarge "VFX Preview"
            shot large
            scroll scene 9
            click tip "Restart"
            wait 12
            shot slash_1
            wait 10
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
            # the object that plays it chooses a colour of its own
            menu tip "Playback and Surroundings" -> Speed > × 1
            click tab "Scene"
            unless "FX Hierarchy" dclick tab "Scene"
            await "FX Hierarchy"
            click item "vfx_emitter"
            await group "Slash Color"
            shot object
            open "Slash Color"
            color "Slash Color" 255 60 40
            shot colored
            scroll scene 5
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
            shot undone
            key ctrl+y
            key ctrl+y
            key ctrl+y
            wait 4
            shot redone
            """;

    @Override
    public void configure(ScenarioOptions options) {
        VfxArtist2.configure(options);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxArtist2.make(s, "vfx_artist2_slash", MAKE);
        VfxArtist2.came(s, "the slash", Map.of("slash", 40, "Sparks", 60, "Trail", 200, "flash", 1, "chips", 9, "dust", 9));
        s.step("as it was set", ctx -> {
            VfxArtist2.holds(ctx, "slash/Set Lifetime", "value", 0.35f);
            VfxArtist2.holds(ctx, "Sparks/Spawn Burst", "count", 70f);
            VfxArtist2.holds(ctx, "Trail/Set Size", "value", 0.05f);
            VfxArtist2.holds(ctx, "flash/Set Size", "value", 2.6f);
            VfxArtist2.holds(ctx, "dust/Set Size", "a", 0.5f);
            VfxArtist2.holds(ctx, "dust/Set Size", "b", 0.9f);
        });
        VfxArtist2.play(s, "slash", LOOK);
        VfxArtist2.play(s, "in red", OTHER);
        s.step("only the object is red", ctx -> {
            var project = (FXProject) ctx.query().type(FXEditor.class).one().as(FXEditor.class).getCurrentProject();
            var emitter = project.getFx().getFxData().objects().stream().filter(VFXEmitter.class::isInstance).map(VFXEmitter.class::cast).findFirst().orElseThrow();
            VfxArtist2.same(ctx, "its colour", new HDRColor(1, 60 / 255f, 40 / 255f, 1, 1), emitter.getConfig().getVariables().get("Slash Color"));
        });
        VfxArtist2.close(s);
    }
}
