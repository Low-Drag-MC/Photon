package com.lowdragmc.photon.client.vfx.data.world;

import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import java.util.Objects;

/**
 * Lets kernels look up a {@link SectionField} by where they are. With {@link #name()} {@code blocks} they get
 * {@code uint pd_blocksWord(ivec3 cell, uint word)}, {@code pd_blocksOffset} to add to a position before its cell is
 * taken, {@code pd_blocksKnown}, whether the last look found anything, and {@code pd_blocksRequest()}, to call after
 * looking: it asks for what was not there.
 */
public abstract class SectionData implements VFXData {

    protected abstract String name();

    protected abstract SectionField field();

    /** More that kernels need for making sense of the words. */
    protected String functions(Slots slots) {
        return "";
    }

    private SectionWindow window(VFXDataContext context) {
        return context.system().extra(field(), () -> new SectionWindow(field(), Objects.requireNonNull(GpuDevice.get())));
    }

    @Override
    public int storages() {
        return 2;
    }

    @Override
    public int uniforms() {
        return 1;
    }

    @Override
    public int preparations() {
        return 1;
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        window(context).update(context.level(), context.place(), commands);
    }

    @Override
    public String declare(Slots slots) {
        return """
                layout(std430, binding = @window) buffer PD_@nameWindow { uint pd_@nameWanted[@wanted]; uvec2 pd_@nameGrid[@count]; };
                layout(std430, binding = @pool) readonly buffer PD_@namePool { uint pd_@namePool[]; };
                layout(std140, binding = @uniform) uniform PD_@name { vec3 pd_@nameOffset; };
                const float pd_@nameWide = @side.0 * 16.0;
                int pd_@nameMissing = -1;
                bool pd_@nameKnown = false;
                uint pd_@nameWord(ivec3 cell, uint word) {
                    pd_@nameKnown = false;
                    if (any(lessThan(cell, ivec3(0))) || any(greaterThanEqual(cell, ivec3(@side * 16)))) return 0u;
                    ivec3 s = cell >> 4;
                    int at = (s.y * @side + s.z) * @side + s.x;
                    uvec2 section = pd_@nameGrid[at];
                    if (section.x == 0xFFFFFFFFu) {
                        pd_@nameMissing = at;
                        return 0u;
                    }
                    pd_@nameKnown = true;
                    return section.x == 0u ? section.y : pd_@namePool[(section.x - 1u) * @wordsu + word];
                }
                void pd_@nameRequest() {
                    if (pd_@nameMissing >= 0) atomicOr(pd_@nameWanted[pd_@nameMissing >> 5], 1u << uint(pd_@nameMissing & 31));
                }
                """.replace("@window", "" + slots.storage()).replace("@pool", "" + (slots.storage() + 1))
                .replace("@uniform", "" + slots.uniform()).replace("@wanted", "" + SectionWindow.WANTED_WORDS)
                .replace("@count", "" + SectionWindow.COUNT).replace("@side", "" + SectionWindow.SIDE)
                .replace("@words", "" + field().words()).replace("@name", name()) + functions(slots);
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        var window = window(context);
        var offset = window.offset(context.origin());
        kernel.storage(slots.storage(), window.window(), GpuAccess.READ_WRITE)
                .storage(slots.storage() + 1, window.pool(), GpuAccess.READ)
                .uniform(slots.uniform(), commands.uniforms(16, (buffer, base) ->
                        buffer.putFloat(base, offset.x).putFloat(base + 4, offset.y).putFloat(base + 8, offset.z)));
    }
}
