package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;

/** Built-in graphs changed by somebody who has not made them: other colours, twice the pieces, half the time and an emitter less. */
@LDLRegisterClient(name = "vfx_artist2_presets", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxArtist2PresetsScenario implements UIScenario {
    private static final String SMOKE = """
            wait 4
            click "File"
            wait 2
            hover "New"
            wait 4
            click "FX Project"
            wait 10
            click "Resources"
            wait 4
            scroll @15,500 20
            wait 2
            scroll @15,500 -3
            wait 3
            scroll @15,500 -2
            wait 3
            scroll @15,500 -2
            wait 3
            click @15,520
            wait 5
            click @400,439
            wait 2
            key ctrl+a
            type grenade
            wait 2
            key enter
            wait 10
            # what is built in cannot be changed: a copy of it, which has to be looked for among the own graphs
            rclick @142,470
            wait 4
            click "Copy"
            wait 6
            click @442,499
            key ctrl+a
            type vfx_artist2_smoke
            wait 2
            click "Confirm"
            wait 12
            click "Global"
            wait 5
            click @400,439
            key ctrl+a
            type vfx_artist2_smoke
            wait 5
            dclick @142,470
            wait 25
            dclick "vfx_artist2_smoke"
            wait 10
            unless "thrownFrom" click @12,65
            wait 4
            click "smokeColor"
            wait 4
            click @840,120
            wait 6
            set @818,299 235
            set @818,316 90
            set @818,333 40
            key esc
            wait 3
            click "lasts"
            wait 4
            set @841,120 9
            click @12,65
            wait 2
            look "muzzle"
            click @167,81
            click @357,445
            wait 100
            shot smoke
            key ctrl+s
            wait 5
            dclick "vfx_artist2_smoke"
            wait 10
            """;

    private static final String STATUE = """
            click @400,439
            wait 2
            key ctrl+a
            type statue
            wait 2
            key enter
            wait 10
            # what is built in cannot be changed: a copy of it, which has to be looked for among the own graphs
            rclick @142,470
            wait 4
            click "Copy"
            wait 6
            click @442,499
            key ctrl+a
            type vfx_artist2_statue
            wait 2
            click "Confirm"
            wait 12
            click "Global"
            wait 5
            click @400,439
            key ctrl+a
            type vfx_artist2_statue
            wait 5
            dclick @142,470
            wait 25
            dclick "vfx_artist2_statue"
            wait 10
            unless "rubbleLasts" click @12,65
            wait 4
            click "rubbleLasts"
            wait 4
            set @841,120 30
            click "Mesh"
            wait 5
            set field "Pieces" 1600
            wait 10
            # the editor says what is missing and does it
            unless "Set Capacity to 1600" click @200,515
            wait 6
            click "Set Capacity to 1600"
            wait 12
            unless "Count the Pieces" click @200,515
            wait 6
            shot fix
            click "Count the Pieces"
            wait 12
            shot fixed
            click @12,65
            click @357,445
            wait 90
            shot statue
            key ctrl+s
            wait 5
            dclick "vfx_artist2_statue"
            wait 10
            """;

    private static final String SAND = """
            click @400,439
            wait 2
            key ctrl+a
            type sandstorm
            wait 2
            key enter
            wait 10
            # what is built in cannot be changed: a copy of it, which has to be looked for among the own graphs
            rclick @142,470
            wait 4
            click "Copy"
            wait 6
            click @442,499
            key ctrl+a
            type vfx_artist2_sand
            wait 2
            click "Confirm"
            wait 12
            click "Global"
            wait 5
            click @400,439
            key ctrl+a
            type vfx_artist2_sand
            wait 5
            dclick @142,470
            wait 25
            dclick "vfx_artist2_sand"
            wait 10
            unless "columns" click @12,65
            wait 4
            click "columns"
            wait 4
            set @841,120 6
            click "sandColor"
            wait 4
            click @840,120
            wait 6
            set @818,299 90
            set @818,316 150
            set @818,333 200
            key esc
            wait 3
            click @12,65
            wait 2
            look "embers"
            click @167,81
            click @357,445
            wait 100
            shot sand
            key ctrl+s
            wait 5
            """;

    @Override
    public void configure(ScenarioOptions options) {
        VfxArtist2.configure(options);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxArtist2.gone(s, "vfx_artist2_smoke");
        VfxArtist2.gone(s, "vfx_artist2_statue");
        VfxArtist2.gone(s, "vfx_artist2_sand");
        VfxArtist2.editor(s);
        VfxArtist2.play(s, "smoke grenade", SMOKE);
        VfxArtist2.play(s, "breaking statue", STATUE);
        VfxArtist2.play(s, "sandstorm", SAND);
        VfxArtist2.close(s);
    }
}
