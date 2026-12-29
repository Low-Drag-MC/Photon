package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.inherit.EmitterLink;
import com.lowdragmc.photon.client.vfx.grid.GridShape;
import java.util.List;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

@NodeAttribute(name = "vfx_initialize", group = "vfx_context", graphTypes = VFXGraph.class, priority = 90)
public class InitializeContext extends VFXContext {
    /** What other systems of the graph call this one; see {@code OtherParticleNode}. */
    public static final String NAME = "name";
    public static final String CAPACITY = "capacity";
    public static final String SPACE = "space";
    /** Whether its particles come one by one, a whole strip at a time, or are the cells of a {@link GridShape}. */
    public static final String ARRANGED = "arranged";
    public static final String LOOSE = "Loose";
    public static final String STRIPS = "Strips";
    public static final String GRID = "Grid";
    public static final String MOST_STRIPS = "strips";
    public static final String PER_STRIP = "perStrip";
    public static final String CELLS_X = "cellsX";
    public static final String CELLS_Y = "cellsY";
    public static final String CELLS_Z = "cellsZ";
    public static final String GRID_SIZE = "gridSize";
    public static final String CELLS_MOVE = "cellsMove";
    public static final String LASTS = "lasts";
    /** Where the emitter itself is, as the object sees it: what its modules call local counts from there. */
    public static final String PLACE = "place", TURN = "rotation";
    /** The emitter of the library this one follows, see {@code Inheritance}. */
    public static final String PARENT = "parent";
    /** What the 65535 work groups of one dispatch reach, rounded. */
    public static final int MAX_CAPACITY = 4_000_000;

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        context.addOption(NAME, TypeHandles.STRING).withDefaultValue("").build();
        choices.add(context, ARRANGED, List.of(LOOSE, STRIPS, GRID));
        if (isGrid()) {
            context.addOption(CELLS_X, TypeHandles.INT).withDefaultValue(64).build();
            context.addOption(CELLS_Y, TypeHandles.INT).withDefaultValue(1).build();
            context.addOption(CELLS_Z, TypeHandles.INT).withDefaultValue(64).build();
            context.addOption(GRID_SIZE, RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f(4, 1, 4)).build();
            context.addOption(CELLS_MOVE, TypeHandles.BOOL).withDefaultValue(false).build();
            context.addOption(LASTS, TypeHandles.FLOAT).withDefaultValue(0f).build();
        } else if (isStrips()) {
            context.addOption(MOST_STRIPS, TypeHandles.INT).withDefaultValue(16).build();
            context.addOption(PER_STRIP, TypeHandles.INT).withDefaultValue(32).build();
        } else {
            context.addOption(CAPACITY, TypeHandles.INT).withDefaultValue(1024).build();
        }
        choices.add(context, SPACE, VFXSpace.IDS, VFXSpace::label);
        context.addOption(PARENT, VFXTypes.LINK).withDefaultValue(EmitterLink.NONE).withoutConfigurator().build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        flowIn(context);
        flowOut(context);
        if (isGrid()) return;
        context.addInputPort(PLACE, RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f());
        context.addInputPort(TURN, RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f());
    }

    @Override
    public VFXStage stage() {
        return VFXStage.INITIALIZE;
    }

    @Override
    public boolean acceptsFlow(PortModel source) {
        return comesFrom(source, SpawnContext.class) || comesFrom(source, EventContext.class)
                || TriggerBlock.is(source.getNodeModel());
    }

    public String name() {
        return option(NAME, String.class, "").strip();
    }

    public EmitterLink link() {
        return option(PARENT, EmitterLink.class, EmitterLink.NONE);
    }

    public boolean isGrid() {
        return GRID.equals(option(ARRANGED, String.class, LOOSE));
    }

    private boolean isStrips() {
        return STRIPS.equals(option(ARRANGED, String.class, LOOSE));
    }

    /** How many particles a birth brings, the points of one strip. 0 when they come one by one. */
    public int perStrip() {
        return isStrips() ? Mth.clamp(option(PER_STRIP, Integer.class, 32), 1, MAX_CAPACITY) : 0;
    }

    /** Null when its particles come and go. */
    @Nullable
    public GridShape grid() {
        if (!isGrid()) return null;
        int x = Mth.clamp(option(CELLS_X, Integer.class, 64), 1, GridShape.MOST);
        int y = Mth.clamp(option(CELLS_Y, Integer.class, 1), 1, Math.min(GridShape.MOST, MAX_CAPACITY / x));
        int z = Mth.clamp(option(CELLS_Z, Integer.class, 64), 1, Math.min(GridShape.MOST, MAX_CAPACITY / (x * y)));
        var size = option(GRID_SIZE, Vector3f.class, new Vector3f(4, 1, 4));
        return new GridShape(x, y, z, new Vector3f(Math.max(size.x, 1e-3f), Math.max(size.y, 1e-3f), Math.max(size.z, 1e-3f)),
                option(CELLS_MOVE, Boolean.class, false), Math.max(option(LASTS, Float.class, 0f), 0));
    }

    public int capacity() {
        var grid = grid();
        if (grid != null) return grid.cells();
        if (isStrips()) return Mth.clamp(option(MOST_STRIPS, Integer.class, 16), 1, MAX_CAPACITY / perStrip()) * perStrip();
        return Mth.clamp(option(CAPACITY, Integer.class, 1024), 1, MAX_CAPACITY);
    }

    public VFXSpace space() {
        return VFXSpace.of(option(SPACE, String.class, ""));
    }
}
