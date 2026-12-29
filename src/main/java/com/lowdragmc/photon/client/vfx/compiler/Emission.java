package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.ComputeGraphCompiler;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope.Firing;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXInput;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2i;

/** The emitted statements of a stage and what they turned out to need. The code around them comes later. */
final class Emission {
    /** @param leftOver the share of an event kept for the next step, null for one that is not spread out */
    record Trigger(String name, Firing firing, List<VFXStructure.Step<?>> targets, VFXAttribute leftOver) {
        String amount() {
            return "pv_fire" + name;
        }
    }

    /** @param late whether whoever waits at the queue has had its turn in this step already */
    record Call(Trigger trigger, int queue, CompiledVFX.Queue layout, boolean late) {
    }

    final VFXStage stage;
    final ComputeGraphCompiler.Kernel kernel;
    final Set<VFXAttribute> read = new LinkedHashSet<>();
    final Set<VFXAttribute> written = new LinkedHashSet<>();
    final Set<VFXAttribute> readAtStart = new LinkedHashSet<>();
    final Set<VFXAttribute> readFromSource = new LinkedHashSet<>();
    final Set<VFXData> data = new LinkedHashSet<>();
    final Map<Integer, OtherParticles> others = new LinkedHashMap<>();
    /** By system. */
    final Map<Integer, GridTarget> targets = new LinkedHashMap<>();
    /** Whether it gives the position without asking where the particle was. */
    boolean places;
    /** Whether an output leaves some of the particles out. */
    boolean hides;
    /** Whether it asks which of its iterations it is. */
    boolean counts;
    final List<Trigger> triggers = new ArrayList<>();
    /** The system whose gas it feeds from outside, or -1. */
    int feeds = -1;
    /** What it draws instead of the model of its look. */
    @Nullable
    VFXInput mesh;
    /** Columns and rows of the sheet of pictures one of its modules plays. */
    @Nullable
    Vector2i sheet;
    /** Filled in once the queues are known. */
    final List<Call> calls = new ArrayList<>();

    Emission(VFXStage stage, ComputeGraphCompiler.Kernel kernel) {
        this.stage = stage;
        this.kernel = kernel;
    }

    /** What an event has of a particle at a moment within the step, rather than at the end of it. */
    static final List<VFXAttribute> FOLLOWED = List.of(VFXAttributes.POSITION, VFXAttributes.AGE, VFXAttributes.TRAVELLED);

    static String atStart(VFXAttribute attribute) {
        return "pv_start_" + attribute.name();
    }
}
