package com.lowdragmc.photon.client.vfx.data;

import com.lowdragmc.photon.client.gpu.CommandList;
import java.util.function.Function;

/**
 * Something outside a particle system that its kernels read: the blocks around, the scene's depth, a mesh, a volume.
 * A block or an operator asks for it with {@code VFXScope.use}; two that are {@link #equals equal} are bound once.
 *
 * <p>An implementation is the pair of a GLSL interface and the code that supplies it. It holds what it was asked for,
 * never GPU objects: those belong to whatever {@link #bind} gets them from.</p>
 */
public interface VFXData {

    /** The first binding of each kind it may use; as many follow as it asked for. */
    record Slots(int storage, int uniform, int texture) {
    }

    /** Whether the GPU is given the same for either, once the graph they are of was compiled. */
    default boolean isLike(VFXData other) {
        return equals(other);
    }

    default int storages() {
        return 0;
    }

    default int uniforms() {
        return 0;
    }

    default int textures() {
        return 0;
    }

    /**
     * Whether all it gives is there, or never will be: an effect does not begin before. Asked for as long as one waits,
     * which has to be what it is begun with.
     *
     * @param values what the variables of the graph are set to, null for one that is not
     */
    default boolean isReady(Function<String, Object> values) {
        return true;
    }

    /** How many rounds of its own work come before every dispatch that uses it. */
    default int preparations() {
        return 0;
    }

    /** Records one of them. The same round of everything that is about to run goes side by side. */
    default void prepare(int round, VFXDataContext context, CommandList commands) {
    }

    /** Buffers, samplers and functions, declared once in every kernel that uses it. Its names start {@code pd_}. */
    String declare(Slots slots);

    void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots);
}
