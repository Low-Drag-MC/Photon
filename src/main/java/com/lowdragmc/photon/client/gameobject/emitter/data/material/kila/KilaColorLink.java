package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.NotNull;

/**
 * Per-particle colour a colour follows: the particle's own colour, or a custom-data stream read as rgba (an HDR
 * stream comes premultiplied by its intensity). A stream the draw cannot read is black.
 */
public class KilaColorLink implements IPersistedSerializable {
    public enum Source {
        NONE, VERTEX_COLOR, CUSTOM;

        public String langKey() {
            return "kila.color_link.source." + name().toLowerCase();
        }
    }

    /** ⚠️ {@code ordinal() + 1} MIRRORED IN {@code photon:kila.fsh} ({@code kila_link_color}, 0 is off). */
    public enum Mode {
        MULTIPLY, REPLACE
    }

    /** ⚠️ names and (group, component) MIRRORED IN {@code photon:kila.fsh} ({@code KILA_CLINK_<name>}, {@code KilaColorLink<group>}). */
    public enum Slot {
        TINT(0, 0),
        BACK(0, 1),
        EMISSION(0, 2),
        DISSOLVE_EDGE(0, 3),
        FRESNEL(1, 0),
        CONTACT(1, 1),
        KEY_LIGHT(1, 2);

        public static final int GROUPS = 2;

        public final int group;
        public final int component;

        Slot(int group, int component) {
            this.group = group;
            this.component = component;
        }
    }

    @Persisted
    public Source source = Source.NONE;
    @Persisted
    public Mode mode = Mode.MULTIPLY;
    @Persisted
    public int stream;

    public KilaColorLink bind(Source source, Mode mode) {
        this.source = source;
        this.mode = mode;
        return this;
    }

    public KilaColorLink bindCustom(int stream, Mode mode) {
        this.stream = stream;
        return bind(Source.CUSTOM, mode);
    }

    public boolean isLinked() {
        return source != Source.NONE;
    }

    public boolean readsCustomData() {
        return source == Source.CUSTOM;
    }

    public int stream() {
        return Math.clamp(stream, 0, 3);
    }

    public String expression() {
        return source == Source.CUSTOM ? "kilaCustom" + stream() : "vertexColor";
    }

    /** What the program variant depends on: where the colour comes from, not how it is applied. */
    public int structure() {
        return switch (source) {
            case NONE -> 0;
            case VERTEX_COLOR -> 1;
            case CUSTOM -> 2 + stream();
        };
    }

    public void copyFrom(KilaColorLink other) {
        source = other.source;
        mode = other.mode;
        stream = other.stream;
    }

    /** an unlinked one saves as an empty tag */
    @Override
    public void serialize(@NotNull ValueOutput output) {
        if (isLinked()) IPersistedSerializable.super.serialize(output);
    }

    @Override
    public void deserialize(@NotNull ValueInput input) {
        // an unlinked one saved nothing: what the tag leaves out is the unlinked state
        source = Source.NONE;
        mode = Mode.MULTIPLY;
        stream = 0;
        IPersistedSerializable.super.deserialize(input);
    }
}
