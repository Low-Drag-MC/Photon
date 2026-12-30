package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import java.util.Map;

/** Built-in graphs changed by somebody who has not made them: other colours, twice the pieces, half the time and an emitter less. */
@LDLRegisterClient(name = "vfx_artist2_presets", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxArtist2PresetsScenario implements UIScenario {
    private static final String SMOKE = """
            menu "File" -> New > FX Project
            await item "root"
            wait 6
            click tab "Resources"
            click tip "VFX Graph"
            await search
            click "Fire, Smoke"
            click search
            key ctrl+a
            type grenade
            await entry "Smoke Grenade"
            dclick entry "Smoke Grenade"
            # what is built in cannot be changed
            await "Edit a Copy"
            shot builtin
            click "Edit a Copy"
            await "Save"
            wait 6
            dclick tab "Smoke Grenade"
            wait 6
            shot copy
            open "Blackboard"
            click variable "smokeColor"
            color "Default Value" 235 90 40
            click variable "lasts"
            set field "Default Value" 9
            fold "Blackboard"
            look "muzzle"
            click eye "muzzle"
            shot smoke_changed
            click tip "Restart"
            wait 100
            shot smoke
            key ctrl+s
            """;

    private static final String STATUE = """
            dclick tab "Smoke Grenade"
            await search
            click "Magic"
            click search
            key ctrl+a
            type statue
            await entry "Breaking Statue"
            dclick entry "Breaking Statue"
            await "Edit a Copy"
            wait 4
            click "Edit a Copy"
            await "Save"
            wait 6
            dclick tab "Breaking Statue"
            wait 6
            open "Blackboard"
            click variable "rubbleLasts"
            set field "Default Value" 30
            click variable "Mesh"
            set field "Pieces" 1600
            # the editor says what is missing and does it
            click "statue · Warning: The mesh falls into 1600 pieces, but there is only room for 1024: raise its Capacity"
            wait 4
            shot fix
            click "Set Capacity to 1600"
            await "Count the Pieces"
            click "Count the Pieces"
            wait 10
            shot counted
            fold "Blackboard"
            click tip "Restart"
            wait 90
            shot statue
            key ctrl+s
            """;

    private static final String SAND = """
            dclick tab "Breaking Statue"
            await search
            click "Nature"
            click search
            key ctrl+a
            type sandstorm
            await entry "Sandstorm"
            dclick entry "Sandstorm"
            await "Edit a Copy"
            wait 4
            click "Edit a Copy"
            await "Save"
            wait 6
            dclick tab "Sandstorm"
            wait 6
            open "Blackboard"
            click variable "columns"
            set field "Default Value" 6
            click variable "sandColor"
            color "Default Value" 90 150 200
            fold "Blackboard"
            look "embers"
            click eye "embers"
            click tip "Restart"
            wait 100
            shot sand
            key ctrl+s
            """;

    @Override
    public void configure(ScenarioOptions options) {
        VfxArtist2.configure(options);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxArtist2.editor(s);
        VfxArtist2.play(s, "smoke grenade", SMOKE);
        VfxArtist2.lives(s, Map.of("canister", 1));
        s.step("orange, shorter and without a flash", ctx -> {
            VfxArtist2.variable(ctx, "smokeColor", new HDRColor(235 / 255f, 90 / 255f, 40 / 255f, 1, 1));
            VfxArtist2.variable(ctx, "lasts", 9f);
            VfxArtist2.off(ctx, "muzzle");
        });
        VfxArtist2.play(s, "breaking statue", STATUE);
        VfxArtist2.lives(s, Map.of("statue", 1500));
        s.step("rubble that stays", ctx -> VfxArtist2.variable(ctx, "rubbleLasts", 30f));
        VfxArtist2.play(s, "sandstorm", SAND);
        VfxArtist2.lives(s, Map.of("columns of wind", 100));
        s.step("blue and without embers", ctx -> {
            VfxArtist2.variable(ctx, "sandColor", new HDRColor(90 / 255f, 150 / 255f, 200 / 255f, 1, 1));
            VfxArtist2.variable(ctx, "columns", 6f);
            VfxArtist2.off(ctx, "embers");
        });
        VfxArtist2.close(s);
    }
}
