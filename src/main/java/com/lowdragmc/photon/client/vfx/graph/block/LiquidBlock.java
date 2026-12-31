package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.box.BoxSettings;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.SharedInputs;
import com.lowdragmc.photon.client.vfx.graph.BoxTurns;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.liquid.LiquidData;
import com.lowdragmc.photon.client.vfx.liquid.LiquidGlsl;
import com.lowdragmc.photon.client.vfx.liquid.LiquidGrid;
import com.lowdragmc.photon.client.vfx.liquid.LiquidSettings.Material;
import com.lowdragmc.photon.client.vfx.liquid.LiquidSettings.Outside;
import com.lowdragmc.photon.client.vfx.liquid.LiquidSettings;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * Has the particles push each other about like the drops of a liquid. Where they go is seen to in a box around the
 * effect; what the other modules do to their velocities acts on it as forces do.
 */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_liquid", group = "vfx_block/vfx_liquids", graphTypes = VFXGraph.class, priority = 10)
public class LiquidBlock extends VFXBlock {
    public static final String MATERIAL = "liquidMaterial";
    public static final String LIQUID = "Liquid";
    public static final String SAND = "Sand";
    public static final String SNOW = "Snow";
    public static final String JELLY = "Jelly";
    public static final String BOX_SIZE = "boxSize";
    public static final String BOX_CENTER = "boxCenter";
    public static final String RESOLUTION = "resolution";
    public static final String OUTSIDE = "atTheEdge";
    public static final String BLOCKS = "liquidBlocks";
    public static final String BODIES = "liquidBodies";
    public static final String LIMBS = "liquidLimbs";
    public static final String RIGID = "liquidRigid";
    public static final String FRICTION = "liquidFriction";
    /** The same for what is not a liquid, which holds on to the ground far more. */
    public static final String GRIP = "grip";
    public static final String COHESION = "cohesion";
    public static final String MIXING = "colorMixing";
    public static final String PER_CELL = "perCell";
    public static final String TURNS = "stepsPerSecond";

    public static final String END = "End";
    public static final String STAY = "Stay Inside";
    public static final String FLY = "Fly On";
    public static final int MOST_CELLS = 256;

    @Override
    public boolean carries() {
        return true;
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, MATERIAL, List.of(LIQUID, SAND, SNOW, JELLY));
        context.addOption(RESOLUTION, TypeHandles.INT).withDefaultValue(48).build();
        choice(context, OUTSIDE, List.of(END, STAY, FLY));
        flag(context, BLOCKS, true);
        flag(context, BODIES, true);
        flag(context, LIMBS, false);
        flag(context, RIGID, false);
        choice(context, BoxTurns.OPTION, List.of(BoxTurns.WHOLLY, BoxTurns.UPRIGHT));
        if (material() == Material.LIQUID) number(context, FRICTION, 0.1f);
        else number(context, GRIP, 0.6f);
        number(context, COHESION, 0);
        number(context, MIXING, 0);
        number(context, PER_CELL, 8);
        number(context, TURNS, 240);
    }

    private static void number(IOptionDefinitionContext context, String id, float value) {
        context.addOption(id, TypeHandles.FLOAT).withDefaultValue(value).build();
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        context.addInputPort(BOX_SIZE, RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f(6, 5, 6));
        context.addInputPort(BOX_CENTER, RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f(0, 2, 0));
        switch (material()) {
            case LIQUID -> number(context, "viscosity", 0f);
            case SAND -> number(context, "restAngle", 35f);
            case SNOW -> number(context, "firmness", 0.5f);
            case JELLY -> number(context, "stiffness", 0.3f);
        }
    }

    @Override
    public List<String> shared() {
        return List.of(BOX_SIZE, BOX_CENTER);
    }

    /** The one input that tells how much of what its material is like it is. */
    private String trait() {
        return switch (material()) {
            case LIQUID -> "viscosity";
            case SAND -> "restAngle";
            case SNOW -> "firmness";
            case JELLY -> "stiffness";
        };
    }

    private Material material() {
        return switch (option(MATERIAL, String.class, LIQUID)) {
            case SAND -> Material.SAND;
            case SNOW -> Material.SNOW;
            case JELLY -> Material.JELLY;
            default -> Material.LIQUID;
        };
    }

    private float number(String id, float least, float most) {
        return Mth.clamp(option(id, Float.class, least), least, most);
    }

    /** As they are for an effect that has nothing of its own to say. */
    public LiquidSettings settings() {
        return settings(usual());
    }

    private SharedInputs usual() {
        var ports = ((NodeModel) getNodeModel()).getInputsById();
        return new SharedInputs(Map.of(BOX_SIZE, VFXCompiler.usual(ports.get(BOX_SIZE)), BOX_CENTER, VFXCompiler.usual(ports.get(BOX_CENTER))));
    }

    private LiquidSettings settings(SharedInputs inputs) {
        var usual = usual();
        var box = new BoxSettings(usual.vector(null, BOX_SIZE), usual.vector(null, BOX_CENTER), Mth.clamp(option(RESOLUTION, Integer.class, 48), 4, MOST_CELLS),
                STAY.equals(option(OUTSIDE, String.class, END)), option(BLOCKS, Boolean.class, true), option(BODIES, Boolean.class, true),
                option(LIMBS, Boolean.class, false), option(RIGID, Boolean.class, false), BoxTurns.UPRIGHT.equals(option(BoxTurns.OPTION, String.class, BoxTurns.WHOLLY)));
        var outside = switch (option(OUTSIDE, String.class, END)) {
            case STAY -> Outside.STAYS;
            case FLY -> Outside.FLIES;
            default -> Outside.ENDS;
        };
        return new LiquidSettings(material(), box.at(box.size(), box.center()), inputs, outside, number(PER_CELL, 1, 64), number(TURNS, 60, 960), number(material() == Material.LIQUID ? FRICTION : GRIP, 0, 1000),
                number(COHESION, 0, 1), number(MIXING, 0, 1000));
    }

    @Override
    public boolean mayEnd() {
        return END.equals(option(OUTSIDE, String.class, END));
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var settings = settings(vfx.shared(shared()));
        boolean placed = vfx.isBornWith(VFXAttributes.POSITION);
        vfx.use(new LiquidData(settings));
        for (var attribute : LiquidGlsl.attributes(settings.material())) {
            vfx.read(attribute);
            vfx.write(attribute);
        }
        vfx.read(VFXAttributes.PREVIOUS_POSITION);
        if (settings.mixing() > 0) {
            vfx.read(VFXAttributes.COLOR);
            vfx.write(VFXAttributes.COLOR);
        }
        var density = vfx.read(VFXAttributes.DENSITY);
        vfx.write(VFXAttributes.DENSITY);
        // None could make room for the others if they were all in one place. Without a shape of their own those born together
        // take the room they need.
        ctx.line("if (" + vfx.isNewborn() + ") " + vfx.write(VFXAttributes.POSITION) + " += (vec3(" + vfx.random(0) + ", " + vfx.random(1) + ", "
                + vfx.random(2) + ") - 0.5) * " + LiquidGrid.spacing(vfx.space(), settings)
                + (placed ? "" : " * pow(float(max(pv_initGroups.w, 1u)), 1.0 / 3.0)") + ";");
        ctx.line(vfx.write(LiquidGlsl.TRAIT) + " = " + ctx.input(trait()) + ";");
        if (settings.outside() == Outside.ENDS) {
            ctx.line("if (" + density + " < -1.0) {");
            vfx.kill();
            ctx.line("}");
        }
    }
}
