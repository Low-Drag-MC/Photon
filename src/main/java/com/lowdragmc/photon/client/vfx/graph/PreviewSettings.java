package com.lowdragmc.photon.client.vfx.graph;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;

/** What is saved with a graph about how the editor plays it, and what that is for the graphs that come with Photon. */
public final class PreviewSettings {
    public static final String CAMERA = "camera", MOTION = "motion", CREATURES = "creatures", FLOOR = "floor", BRIGHT = "bright", REPEAT = "repeat", PICTURE = "picture",
            WALKING = "walking", OWNER = "owner", NIGHT = "night", ROOM = "room";

    private static final Map<String, PreviewSettings> BUILT_IN = new HashMap<>();

    static {
        of("fountain").from(2.2f, 3.6f, 45, 10);
        of("sparks").from(1.8f, 3.8f, 45, 12);
        of("fire").from(2.2f, 4, 45, 10);
        of("burning_gas").from(2.2f, 4.5f, 45, 10);
        of("explosion").from(2.4f, 7, 45, 12);
        of("fireworks").from(12, 20, 45, -6);
        of("vortex").from(1.5f, 10, 45, 36);
        of("rain").from(1.2f, 4, 45, 20);
        of("snow").from(2.4f, 3.5f, 45, 0);
        of("ribbons").from(3.2f, 7, 45, 14);
        of("flock").from(6.5f, 13, 45, 0).with(BRIGHT);
        of("mesh_dust").from(1.5f, 4.5f, 45, 14);
        of("guardian").from(3, 11, 45, 12);
        of("missile_swarm").from(4.5f, 14, 45, 12);
        of("lidar").from(2, 10, 45, 18);
        of("stone_patterns").from(1, 7, 45, 50);
        of("hologram_map").from(1.6f, 3.2f, 45, 34);
        of("chain_lightning").from(2, 6, 45, 14).with(CREATURES, "AROUND");
        of("gommage").from(2.2f, 4, 45, 8);
        of("ink_dissolve").from(2.2f, 4, 45, 8);
        of("afterimage").from(1.8f, 5.5f, 90, 10).with(CREATURES, "OWNER").with(MOTION, "TO_AND_FRO");
        of("hammer_strike").from(3.7f, 17, 45, 24);
        of("teleport_in").from(2.6f, 5, 45, 8);
        of("teleport_out").from(2.6f, 5, 45, 8);
        of("colliding_balls").from(4.5f, 15, 45, 14);
        of("sand").from(0.8f, 5, 45, 26);
        of("force_field").from(1.6f, 9, 45, 26);
        of("floodgate").from(1.6f, 10, 45, 22);
        of("wind_field").from(1, 12, 45, 26);
        of("pond").from(0.8f, 5, 45, 24);
        of("sea_shore").from(0.5f, 14, 45, 32);
        of("fish_school").from(5, 17, 45, 0).with(BRIGHT);
        of("silverfish_horde").from(1, 17, 45, 38);
        of("haunted_shelf").from(2.6f, 7, 45, 8);
        of("swimming_cells").from(4, 17, 45, 4);
        of("strand_curtain").from(1.7f, 4.2f, 60, 6);
        of("scan_morph").from(1.8f, 9, 45, 12);
        of("fire_ribbons").from(1.6f, 6, 45, 16);
        of("breaking_statue").from(1.8f, 5.5f, 45, 14);
        of("frost_prison").from(1.8f, 9, 45, 16);
        of("black_hole").from(4, 20, 45, 20);
        of("incinerator_beam").from(5, 1.6f, 11, 20, 14);
        of("polygon_swap").from(2.2f, 4, 45, 8);
        of("holy_swords").from(2, 19, 45, 32);
        of("breaking_shield").from(2, 17, 35, 22);
        of("water_storm").from(4.5f, 22, 45, 28);
        of("water_slash").from(1.7f, 6.5f, 10, 20);
        of("great_sword").from(2.4f, 8.5f, 62, 12);
        of("spark_portal").from(2.2f, 7, 78, 6);
        of("spirit_serpent").from(3.4f, 15, 20, 12);
        of("ward_orb").from(2.4f, 10, 25, 18);
        of("impact_frames").from(2.1f, 3.6f, 20, 6);
        of("boiling_dome").from(2.5f, 12, 30, 12);
        of("dark_whirlwind").from(3, 13, 30, 14);
        of("living_lightning").from(1.8f, 5, 45, 14);
        of("meteor_impact").from(3.5f, 22, 0, 8);
        of("cartoon_blasts").from(1.8f, 14, 45, 24);
        of("smoke_portal").from(2.6f, 10, 80, 6);
        of("tactical_smoke").from(2, 14, 0, 10);
        of("reactive_smoke").from(1.6f, 6.5f, 20, 8);
        of("laser_smoke").from(1, 9, 25, 18);
        of("sandstorm").from(4, 30, 30, 12);
        of("music_ring").from(1.6f, 4.6f, 30, 20);
    }

    private final CompoundTag tag = new CompoundTag();

    private PreviewSettings() {
    }

    private static PreviewSettings of(String graph) {
        var settings = new PreviewSettings();
        BUILT_IN.put(graph, settings);
        return settings;
    }

    static CompoundTag builtIn(String graph) {
        var settings = BUILT_IN.get(graph);
        return settings == null ? new CompoundTag() : settings.tag.copy();
    }

    /** Looks at the middle at {@code height}, where the effect is at 1.5, from {@code far} away. */
    private PreviewSettings from(float height, float far, float yaw, float pitch) {
        tag.put(CAMERA, camera(0.5f, height, 0.5f, far, yaw, pitch));
        return this;
    }

    /** Looks at what is {@code ahead} of the effect, along X. */
    private PreviewSettings from(float ahead, float height, float far, float yaw, float pitch) {
        tag.put(CAMERA, camera(0.5f + ahead, height, 0.5f, far, yaw, pitch));
        return this;
    }

    private PreviewSettings with(String setting) {
        tag.putBoolean(setting, true);
        return this;
    }

    private PreviewSettings with(String setting, String choice) {
        tag.putString(setting, choice);
        return this;
    }

    public static ListTag camera(float... centerDistanceAndAngles) {
        var numbers = new ListTag();
        for (float number : centerDistanceAndAngles) numbers.add(FloatTag.valueOf(number));
        return numbers;
    }
}
