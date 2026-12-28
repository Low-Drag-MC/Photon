package com.lowdragmc.photon.client.vfx.data;

import com.mojang.serialization.Codec;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/** A value of a graph that says where to get something from. It is what it is saved as, and never changes. */
public abstract class SourceValue<S> {
    private final CompoundTag tag;
    @Nullable
    private S source;

    protected SourceValue(CompoundTag tag) {
        this.tag = tag;
    }

    protected static <V extends SourceValue<?>> Codec<V> codec(Function<CompoundTag, V> create) {
        return CompoundTag.CODEC.xmap(create, SourceValue::tag);
    }

    protected abstract S read(CompoundTag tag);

    /** Not to be changed: make a new value of a source that says something else. */
    public final S source() {
        if (source == null) source = read(tag);
        return source;
    }

    /** One to change, for an editor. */
    public final S copy() {
        return read(tag.copy());
    }

    public final CompoundTag tag() {
        return tag;
    }

    @Override
    public final boolean equals(Object o) {
        return this == o || o != null && o.getClass() == getClass() && tag.equals(((SourceValue<?>) o).tag);
    }

    @Override
    public final int hashCode() {
        return tag.hashCode();
    }
}
