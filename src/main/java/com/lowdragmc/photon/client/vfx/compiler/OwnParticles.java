package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.FixedKernels;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.attribute.AttributeLayout;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.grid.CellCopy;
import java.util.Objects;
import org.joml.Vector3f;

/**
 * The particles of the very system that reads them. While they are updated it is from a copy made before the pass: each
 * sees all others as they were when it began, whichever has had its turn.
 */
public final class OwnParticles extends OtherParticles {
    private static final Std140Layout SETTINGS = new Std140Layout().add("shift", GlslType.VEC3).add("capacity", GlslType.INT)
            .add("positions", GlslType.VEC4).add("stride", GlslType.INT);

    private final VFXStage stage;

    OwnParticles(VFXScope scope, int system, InitializeContext of) {
        super(scope, system, of);
        stage = scope.stage();
    }

    /** A grid has nothing but living cells: what is copied is only what is read. */
    private boolean isGrid() {
        return grid() != null;
    }

    private boolean isCopied() {
        return stage == VFXStage.UPDATE;
    }

    /** The kernels with the lists at hand, while the next one is being written. */
    private boolean isWithin() {
        return stage == VFXStage.UPDATE || stage == VFXStage.INITIALIZE;
    }

    @Override
    boolean isShifted() {
        return stage == VFXStage.SPAWN || stage == VFXStage.INITIALIZE;
    }

    /** {@code slot}, an int, or -1 when nothing lives there. */
    public ShaderExpr living(ShaderExpr slot) {
        return isCopied() && !isGrid() ? new ShaderExpr(name() + "_living(" + slot + ")", GlslType.INT) : slot;
    }

    @Override
    public int storages() {
        return isCopied() ? 1 : isWithin() ? 0 : super.storages();
    }

    @Override
    public int preparations() {
        return isCopied() ? 1 : 0;
    }

    @Override
    String attributes() {
        return isWithin() && !isCopied() ? "pv_attributes" : super.attributes();
    }

    @Override
    String address() {
        return (isCopied() && !isGrid() ? "PV_CAPACITY + " : "") + super.address();
    }

    @Override
    AttributeLayout words() {
        return isGrid() && isCopied() ? new AttributeLayout(asked.stream().filter(layout::has).toList()) : layout;
    }

    @Override
    String corner() {
        return stage == VFXStage.SPAWN ? "(pv_corner() + pv_shift)" : "pv_corner()";
    }

    @Override
    String buffers() {
        if (!isWithin()) return super.buffers();
        return (isCopied() ? "layout(std430, binding = @0) readonly buffer @name_Attributes { uint @name_attributes[]; };\n" : "") + """
                uint @name_number() {
                    return %s;
                }
                uint @name_entry(uint n) {
                    return pv_lists[PV_CAPACITY * (1u + (pv_list ^ 1u)) + n];
                }
                """.formatted(isCopied() ? "pv_updateGroups.w" : "pv_updateGroups.w - pv_initGroups.w") + (isCopied() && !isGrid() ? """
                int @name_living(int slot) {
                    return slot >= 0 && @name_attributes[slot] == pv_steps ? slot : -1;
                }
                """ : "");
    }

    @Override
    String found(String slot) {
        return isCopied() && !isGrid() ? name() + "_living(" + slot + ")" : slot;
    }

    private static final class Copy implements AutoCloseable {
        private final GpuBuffer buffer;
        private int life = -1;

        private Copy(int capacity, int stride) {
            buffer = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx particles before", capacity * 4L * (1 + stride));
        }

        @Override
        public void close() {
            buffer.close();
        }
    }

    private Copy copy(VFXDataContext context) {
        return context.system().extra(OwnParticles.class, () -> new Copy(capacity(), layout.stride()));
    }

    private static CellCopy cells(VFXDataContext context) {
        return context.system().extra(CellCopy.class, CellCopy::new);
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        if (isGrid()) {
            cells(context).record(commands, context.system(), words(), space == VFXSpace.WORLD ? context.shift() : new Vector3f(), null);
            return;
        }
        var copy = copy(context);
        if (copy.life != context.life()) commands.fill(copy.buffer.slice(0, capacity() * 4L), 0);
        copy.life = context.life();
        var positions = layout.attributes().stream().filter(attribute -> attribute.meaning() == Meaning.POSITION).mapToInt(layout::offset).toArray();
        if (positions.length > 4) throw new IllegalStateException("More positions than the copy can move along");
        var settings = commands.uniforms(SETTINGS.size(), (buffer, base) -> {
            var shift = context.shift();
            if (space == VFXSpace.WORLD) SETTINGS.put(buffer, base, "shift", shift.x, shift.y, shift.z);
            SETTINGS.putInts(buffer, base, "capacity", capacity());
            int[] at = {-1, -1, -1, -1};
            System.arraycopy(positions, 0, at, 0, positions.length);
            SETTINGS.putInts(buffer, base, "positions", at);
            SETTINGS.putInts(buffer, base, "stride", layout.stride());
        });
        var system = context.system();
        commands.kernel(FixedKernels.get("vfx_snapshot", "STEPS " + (KernelInterface.STEPS - KernelInterface.LIST - 4) / 4))
                .storage(0, copy.buffer.all(), GpuAccess.WRITE).storage(1, system.attributes().all(), GpuAccess.READ)
                .storage(2, system.lists().all(), GpuAccess.READ).storage(3, system.state().all(), GpuAccess.READ).uniform(0, settings)
                .dispatchIndirect(system.groups());
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        if (isCopied() && isGrid()) kernel.storage(slots.storage(), cells(context).buffer().all(), GpuAccess.READ);
        else if (isCopied()) kernel.storage(slots.storage(), copy(context).buffer.all(), GpuAccess.READ);
        else if (!isWithin()) super.bind(context, commands, kernel, slots);
    }
}
