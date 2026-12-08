package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.NotNull;

/**
 * Per-particle data a number follows: it adds {@code scale * source} to the number it is attached to. A source the
 * draw cannot read (no instancing, no such stream) reads 0, which leaves the number as it is.
 */
public class KilaLink implements IPersistedSerializable {
    /** ⚠️ codes MIRRORED IN {@code photon:kila.vsh} {@code kila_source}. */
    public enum Source {
        CONSTANT(0),
        VERTEX_R(1),
        VERTEX_G(2),
        VERTEX_B(3),
        VERTEX_A(4),
        LIFE(5),
        RANDOM(6),
        POINT_LIFE(7),
        POINT_T(8),
        CUSTOM(16);

        public final int code;

        Source(int code) {
            this.code = code;
        }

        public String langKey() {
            return "kila.source." + name().toLowerCase();
        }

        /** Whether the value comes from per-particle data that only some draws carry. */
        public boolean isParticleData() {
            return code >= LIFE.code;
        }
    }

    /**
     * A plain number of a module that can follow particle data; linked, it takes a {@code kilaLink<group>}
     * component of its own. ⚠️ names MIRRORED IN {@code photon:kila.fsh} ({@code KILA_LINK_<name>}).
     */
    public enum Slot {
        ADDITIVE, ALPHA_CLIP, ALPHA_SHARPEN,
        MASK1_STRENGTH, MASK1_POWER, MASK2_STRENGTH, MASK2_POWER,
        DISSOLVE_SOFTNESS, DISSOLVE_DIRECTION,
        FRESNEL_POWER, FRESNEL_SCALE, RAMP_INTENSITY,
        BUMP_STRENGTH, SHADING_WRAP, SHADING_AMBIENT, MATCAP_STRENGTH,
        SOFT_DISTANCE, CONTACT_POWER, VOLUME_DENSITY,
        HUE, SATURATION, CONTRAST, BRIGHTNESS,
        RIPPLE_AMPLITUDE;

        /** ⚠️ MIRRORED IN {@code photon:kila.vsh} / {@code kila.fsh} ({@code kilaLink0..5}). */
        public static final int GROUPS = 6;
    }

    @Persisted
    public Source source = Source.CONSTANT;
    @Persisted
    public float scale = 1;
    @Persisted
    public int stream;
    @Persisted
    public int channel;

    public KilaLink bind(Source source, float scale) {
        this.source = source;
        this.scale = scale;
        return this;
    }

    public KilaLink bindCustom(int stream, int channel, float scale) {
        this.source = Source.CUSTOM;
        this.stream = stream;
        this.channel = channel;
        this.scale = scale;
        return this;
    }

    public boolean isDriven() {
        return source != Source.CONSTANT;
    }

    /** The code {@code kila_source} switches on. */
    public int code() {
        if (source != Source.CUSTOM) return source.code;
        return Source.CUSTOM.code + Math.clamp(stream, 0, 3) * 4 + Math.clamp(channel, 0, 3);
    }

    /** {@code PhotonGpuChannels} bits this reads. */
    public long channelMask() {
        var id = switch (source) {
            case LIFE -> "addition_gpu_data.t";
            case RANDOM -> "addition_gpu_data.random";
            case POINT_LIFE -> "addition_gpu_data.point_life";
            case POINT_T -> "addition_gpu_data.point_t";
            default -> null;
        };
        if (id == null) return 0L;
        var channel = PhotonGpuChannels.byId(id);
        return channel == null ? 0L : channel.bit();
    }

    public boolean readsCustomData() {
        return source == Source.CUSTOM;
    }

    public void copyFrom(KilaLink other) {
        source = other.source;
        scale = other.scale;
        stream = other.stream;
        channel = other.channel;
    }

    /** whether an unbound one still saves in full; a plain link saves as an empty tag until it is bound */
    protected boolean savesUnbound() {
        return false;
    }

    @Override
    public void serialize(@NotNull ValueOutput output) {
        if (isDriven() || savesUnbound()) IPersistedSerializable.super.serialize(output);
    }

    @Override
    public void deserialize(@NotNull ValueInput input) {
        if (!savesUnbound()) {
            // an unbound plain link saved nothing: what the tag leaves out is the unbound state
            source = Source.CONSTANT;
            scale = 1;
            stream = 0;
            channel = 0;
        }
        IPersistedSerializable.super.deserialize(input);
    }
}
