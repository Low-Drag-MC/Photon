package com.lowdragmc.photon.client.vfx.graph;

import java.util.List;

/** What a position or a direction is relative to. */
public enum VFXSpace {
    /** The effect object: what is given in it moves, turns and scales along. */
    LOCAL("Local"),
    WORLD("World");

    public static final List<String> IDS = List.of(LOCAL.id(), WORLD.id());
    private final String id;

    VFXSpace(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static VFXSpace of(String id) {
        return WORLD.id.equals(id) ? WORLD : LOCAL;
    }

    public static String label(String id) {
        return "vfx.space." + of(id).name().toLowerCase(java.util.Locale.ROOT);
    }
}
