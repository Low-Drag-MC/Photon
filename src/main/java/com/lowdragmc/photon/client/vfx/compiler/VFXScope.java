package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.data.SharedInputs;
import com.lowdragmc.photon.client.vfx.data.SmokeData;
import com.lowdragmc.photon.client.vfx.data.StripData;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXInput;
import com.lowdragmc.photon.client.vfx.graph.Per;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.grid.GridShape;
import com.lowdragmc.photon.client.vfx.liquid.LiquidFlow;
import com.lowdragmc.photon.client.vfx.liquid.LiquidSettings;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * What the kernel being compiled offers its blocks and operators beyond an ordinary shader graph: the particle, the
 * system it belongs to and the world around it. A node gets it with {@code ctx.host(VFXScope.class)}; it is null
 * outside a VFX graph.
 */
public interface VFXScope {

    VFXStage stage();

    /** The space this system keeps positions and directions in. */
    VFXSpace space();

    /** As it is at this point. An error on the asking node where there is no particle. */
    ShaderExpr read(VFXAttribute attribute);

    /** The variable to assign to. */
    String write(VFXAttribute attribute);

    /** What it was when this stage began, before any block changed it. */
    ShaderExpr readStart(VFXAttribute attribute);

    /**
     * The variable of {@link #readStart}. Who changes a value in an instant, as a bounce does, and not little by little
     * over the step, makes the same change here: what lies between the two stays what built up over the step.
     */
    String writeStart(VFXAttribute attribute);

    /** The value of whatever caused this birth, a trigger or an event; what a new particle has without one. */
    ShaderExpr readSource(VFXAttribute attribute);

    /** Whether anything up to this point gives it a value of its own. */
    boolean isWritten(VFXAttribute attribute);

    /** Whether a particle just born has been given one of its own by now. */
    boolean isBornWith(VFXAttribute attribute);

    enum Firing {
        /** At the end of the step, as many times as told. */
        NOW,
        /** The same, if the particle does not survive the step. */
        AT_DEATH,
        /** Spread evenly over the step, that many a second. */
        ALONG_TIME,
        /** Spread evenly along the way the particle makes in the step, that many a block. */
        ALONG_PATH
    }

    /** Sends the particle to whatever the block being compiled is wired to. Only while particles are updated. */
    void fire(Firing firing, String amount);

    /** Says that the position was worked out anew just now, from anything but where the particle was. */
    void place();

    /** Whether some block further up did that in this step: in the same stage, or else in one before it. */
    boolean isPlaced(boolean here);

    ShaderExpr isNewborn();

    /** The particle ends with this step. The blocks below still run. */
    void kill();

    /** Leaves the particle out of the output being compiled. */
    void hide();

    /** Whether the stage moves the particle on by its velocity once the blocks are through. */
    boolean moves();

    /** Seconds this particle goes through in this step: less than the whole of it for one just born. */
    ShaderExpr deltaTime();

    /**
     * 0..1, the same through the life of a particle; {@code index} tells several of one node apart. For a node with the
     * option {@link Per} it is the same for a whole strip when that says so.
     */
    ShaderExpr random(int index);

    /** What the particle is counted by, or its strip for a node that goes by those. */
    ShaderExpr number();

    /** What the random numbers of the particle's strip start from, a uint. */
    String stripKey();

    /** A uint of the asking node's own, for random numbers that start from something else than the particle. */
    String salt(int index);

    /** 0..1, another one every step. */
    ShaderExpr randomEachStep(int index);

    /** What is {@link VFXSpace#LOCAL} counts from the emitter's own place, see {@code InitializeContext.PLACE}. */
    ShaderExpr toSimulation(ShaderExpr value, VFXAttribute.Meaning meaning, VFXSpace from);

    ShaderExpr fromSimulation(ShaderExpr value, VFXAttribute.Meaning meaning, VFXSpace to);

    /** Counted from the object itself, wherever on it the emitter is. */
    ShaderExpr objectToSimulation(ShaderExpr value, VFXAttribute.Meaning meaning);

    ShaderExpr simulationToObject(ShaderExpr value, VFXAttribute.Meaning meaning);

    /**
     * Brings a value along the world's axes, a position counted from the effect's origin, into simulation space. What
     * comes from the world outside is given like this ({@link VFXData}): full coordinates have no digits left far out.
     */
    ShaderExpr worldToSimulation(ShaderExpr value, VFXAttribute.Meaning meaning);

    ShaderExpr simulationToWorld(ShaderExpr value, VFXAttribute.Meaning meaning);

    /** What a length in simulation space is multiplied by to be one in the world. */
    String worldLength();

    ShaderExpr system(SystemValue value);

    /** What a module group is given for one of its inputs where it is used. Null outside of one, and when it is given nothing. */
    @Nullable
    ShaderExpr given(String input);

    /** A mesh or a volume given to the node being compiled. {@link VFXData} makes it readable. */
    VFXInput object(String port);

    /** Inputs of the node being compiled that have one value for all particles: typed there, or a variable. */
    SharedInputs shared(List<String> ports);

    /** Has the output at hand draw this mesh, whatever its look says. */
    void draws(VFXInput mesh);

    /** Says that the particles of this system are born as the pieces of {@code mesh}. */
    void places(VFXInput mesh);

    /** The mesh the particles of this system are pieces of. Null when nothing has placed them so. */
    @Nullable
    VFXInput pieces();

    /** A particle system of the graph, by the name its Initialize has. Null when none has it. */
    @Nullable
    OtherParticles other(String system);

    /**
     * Where the particles are that set off those of this system: see {@link OtherParticles#source}. Null when nothing
     * does, or several systems do and {@code system} is none of them.
     *
     * @param system may be empty when it is only one
     */
    @Nullable
    OtherParticles source(String system);

    /** The others of this system. */
    OwnParticles own();

    /** The grid this system is, null when its particles come and go. */
    @Nullable
    GridShape grid();

    /** The cell at hand, an ivec3. Only in a grid. */
    ShaderExpr cell();

    /** A grid of this name for its particles to leave something in, without one this system. Null when there is none. */
    @Nullable
    GridTarget target(String system);

    /**
     * How many pictures the sheet of the particles has: that many columns and rows of them, or for 0 what the output or
     * its material says. Null when that is not known where it is asked.
     */
    @Nullable
    ShaderExpr sheet(int columns, int rows);

    /** Which of the iterations of its stage this is, from 0 on. */
    ShaderExpr iteration();

    int iterations();

    /** How many particles are born together as a strip, 0 when they come one by one. */
    int perStrip();

    /** Who is next to whom on the ribbons of this system. Not while particles are born. */
    StripData strips();

    /** The gas that a system feeds, by the same name; without one that of this system, or else of any. Null when there is none. */
    @Nullable
    SmokeData smoke(String system);

    /** The liquid that the particles of a system are, by the same rule. Null when there is none. */
    @Nullable
    LiquidFlow liquid(String system);

    /** What kind of liquid those of this system are; null when they are none. */
    @Nullable
    LiquidSettings liquid();

    /** Has the output being compiled feed that gas. False when there is none. */
    boolean feedSmoke(String system);

    void use(VFXData data);

    /** @param library e.g. {@code photon:vfx/noise.glsl} */
    void include(String library);

    // ---- in a spawn stage --------------------------------------------------------------------

    /**
     * Particles born evenly while the spawner is on. {@code amount} is how many a second.
     *
     * @param steady see {@link #isSteady}: with none a second it costs nothing then
     */
    void spawnRate(String amount, boolean steady);

    default void spawnRate(String amount) {
        spawnRate(amount, false);
    }

    /** Particles born evenly over the part of this step the spawner is on for. */
    void spawnAmount(String amount);

    /**
     * Particles born at once, {@code time} seconds into each loop.
     *
     * @param steady whether the time {@link #isSteady}: without particles the emitter costs nothing until then
     */
    void spawnBurst(String count, String time, boolean steady);

    default void spawnBurst(String count, String time) {
        spawnBurst(count, time, false);
    }

    /** The same again every {@code period} seconds, from {@code first} seconds into each loop on. */
    void spawnBursts(String count, String first, String period, boolean steady);

    default void spawnBursts(String count, String first, String period) {
        spawnBursts(count, first, period, false);
    }

    /** Whether an input of the module stays what it is unless someone sets a variable: nothing in it goes with the time or by chance. */
    boolean isSteady(String input);
}
