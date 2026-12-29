package com.lowdragmc.photon.client.vfx.data.mesh;

import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.compiler.PieceGlsl;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;

/**
 * How many pieces it is from each piece that still holds to one that stands. What has lost its way there counts higher
 * and higher from step to step, until that is more than any way can be. Goes with the {@link PieceData} of the mesh.
 */
public record SupportData(PieceData pieces) implements VFXData {
    private static final int HEADER = 16;

    private static final class Held implements AutoCloseable {
        private GpuBuffer buffer;
        private int pieces;
        private int counted;
        private int life = -1;
        private int step = -1;

        @Override
        public void close() {
            if (buffer != null) buffer.close();
            buffer = null;
        }
    }

    private String name() {
        return pieces.name();
    }

    /** Whether a piece still hangs on one that stands. Asked once a step by each that holds; when new, it takes the others to be there. */
    public String holds(String piece, String ends, String newborn) {
        return "pd_" + name() + "Holds(" + piece + ", " + ends + ", " + newborn + ")";
    }

    @Override
    public int storages() {
        return 1;
    }

    @Override
    public int preparations() {
        return 1;
    }

    @Override
    public String declare(Slots slots) {
        return """
                layout(std430, binding = @binding) buffer PD_@nameSupport {
                    uint pd_@nameStep;
                    uint pd_@nameSupportUnused[3];
                    // of all pieces what they were, then what they are: the step, and how far it is in the lower half
                    uint pd_@nameWays[];
                };
                bool pd_@nameHolds(int piece, uint ends, bool newborn) {
                    int way = 0;
                    if ((pd_@nameAt(piece, @ends) & ends) == 0u) {
                        way = 0xFFFF;
                        uint first = pd_@nameAt(piece, @bond), last = first + pd_@nameAt(piece, @bond + 1);
                        for (uint i = first; i < last; i++) {
                            uint other = pd_@nameWays[pd_@name[i]];
                            if (newborn) way = 1;
                            else if ((other >> 16u) == (pd_@nameStep - 1u & 0xFFFFu)) way = min(way, int(other & 0xFFFFu) + 1);
                        }
                    }
                    if (way > pd_@nameFarthest) return false;
                    pd_@nameWays[pd_@nameCount + piece] = (pd_@nameStep & 0xFFFFu) << 16u | uint(way);
                    return true;
                }
                """.replace("@binding", "" + slots.storage()).replace("@name", name()).replace("@ends", "" + PieceGlsl.ENDS)
                .replace("@bond", "" + PieceGlsl.FIRST_BOND);
    }

    private Held held(VFXDataContext context) {
        return context.system().extra(this, Held::new);
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        var held = held(context);
        int count = Math.max(pieces.pieces(context).pieces().size(), 1);
        if (held.buffer == null || held.pieces != count) {
            if (held.buffer != null) commands.closeAfter(held.buffer);
            held.buffer = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx support", HEADER + count * 8L);
            commands.fill(held.buffer.all(), 0);
            held.pieces = count;
        }
        // a stage has the same again for each of its iterations
        if (held.step == context.step() && held.life == context.life()) return;
        held.step = context.step();
        held.life = context.life();
        commands.copy(held.buffer.slice(HEADER + count * 4L, count * 4L), held.buffer.slice(HEADER, count * 4L));
        var header = ByteBuffer.allocateDirect(HEADER).order(ByteOrder.nativeOrder());
        header.putInt(0, ++held.counted);
        commands.upload(held.buffer.slice(0, HEADER), header);
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        kernel.storage(slots.storage(), Objects.requireNonNull(held(context).buffer).all(), GpuAccess.READ_WRITE);
    }
}
