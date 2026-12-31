package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.box.BoxSettings;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.SmokeGlsl;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.SharedInputs;
import com.lowdragmc.photon.client.vfx.graph.BoxTurns;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.smoke.SmokeSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Has particles feed a gas that then goes its own way: smoke, or fire where it is hot. It is simulated in a box around
 * the effect, which comes along with it; in world space the gas stays behind.
 */
@NodeAttribute(name = "vfx_output_smoke", group = "vfx_context", graphTypes = VFXGraph.class, priority = 66)
public class SmokeOutputContext extends OutputContext {
    public static final String BOX_SIZE = "boxSize";
    public static final String BOX_CENTER = "boxCenter";
    public static final String RESOLUTION = "resolution";
    public static final String WALLS = "walls";
    public static final String BLOCKS = "smokeBlocks";
    public static final String BODIES = "smokeBodies";
    public static final String LIMBS = "smokeLimbs";
    public static final String RIGID = "smokeRigid";
    public static final String DISSIPATION = "dissipation";
    public static final String COOLING = "cooling";
    public static final String BUOYANCY = "buoyancy";
    public static final String WEIGHT = "smokeWeight";
    public static final String DRAG = "smokeDrag";
    public static final String WIND = "wind";
    /** Which way the wind counts, as an id of {@link VFXSpace}. */
    public static final String WIND_SPACE = "windSpace";
    public static final String EXPANSION = "expansion";
    public static final String VORTICITY = "vorticity";
    public static final String TURBULENCE = "turbulence";
    public static final String TURBULENCE_SIZE = "turbulenceSize";
    public static final String TURBULENCE_SPEED = "turbulenceSpeed";
    public static final String ROUNDS = "pressureRounds";
    public static final String THICKNESS = "smokeOpacity";
    public static final String SHADOW = "shadow";
    public static final String HOT = "hotColor";
    public static final String COOL = "coolColor";
    public static final String HOT_AT = "hotAt";
    public static final String FIRE_LIGHT = "fireLight";
    public static final String STRIDE = "stride";
    public static final String LAMPS = "lampLight";
    public static final String LAMP_SHADOWS = "lampShadows";
    public static final String SCATTERING = "scattering";
    /** Where a particle gives what it gives. */
    public static final String ALONG = "feedsAt";
    public static final String AT_PLACE = "Its Place";
    /** All it went since the last step, so that fast ones leave no gaps. */
    public static final String ON_WAY = "Its Way";
    public static final String ON_LINE = "A Line";
    /** Has the gas be as dense as asked for in all the space there is around it, up to a volume. */
    public static final String IN_SPACE = "The Space Around It";

    public static final int MOST_CELLS = 160;

    static final List<String> ALONGS = List.of(AT_PLACE, ON_WAY, ON_LINE, IN_SPACE);

    private final Map<String, String> sections = new HashMap<>();
    private final List<String> shared = new ArrayList<>();

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        nameAndLight(context, List.of(LIGHT_OBJECT, LIGHT_WORLD, LIGHT_FULL));
        choices.add(context, ALONG, ALONGS);
        sections.clear();
        context.addOption(in("box", RESOLUTION), TypeHandles.INT).withDefaultValue(64).build();
        flag(context, "box", WALLS, false);
        flag(context, "box", BLOCKS, true);
        flag(context, "box", BODIES, true);
        flag(context, "box", LIMBS, false);
        flag(context, "box", RIGID, false);
        choices.add(context, in("box", BoxTurns.OPTION), List.of(BoxTurns.UPRIGHT, BoxTurns.WHOLLY));
        choices.add(context, in("gas", WIND_SPACE), VFXSpace.IDS, VFXSpace::label);
        context.addOption(in("detail", ROUNDS), TypeHandles.INT).withDefaultValue(20).build();
        context.addOption(in("shading", STRIDE), TypeHandles.FLOAT).withDefaultValue(1f).build();
        context.addOption(in("lights", LAMP_SHADOWS), TypeHandles.INT).withDefaultValue(4).build();
    }

    private String in(String section, String id) {
        sections.put(id, section);
        return id;
    }

    private void shared(IPortDefinitionContext context, String section, String id, TypeHandle type, Object value) {
        context.addInputPort(in(section, id), type).withDefaultValue(value);
        shared.add(id);
    }

    private void number(IPortDefinitionContext context, String section, String id, float value) {
        shared(context, section, id, TypeHandles.FLOAT, value);
    }

    private void flag(IOptionDefinitionContext context, String section, String id, boolean value) {
        context.addOption(in(section, id), TypeHandles.BOOL).withDefaultValue(value).build();
    }

    @Override
    public List<String> sections() {
        return List.of("box", "gas", "detail", "shading", "lights");
    }

    @Override
    @Nullable
    public String section(String setting) {
        return sections.get(setting);
    }

    @Override
    public List<String> shared() {
        return shared;
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        super.onDefinePorts(context);
        defineSource(context, along());
        shared.clear();
        shared(context, "box", BOX_SIZE, RenderTypeGraphTypes.VEC3, new Vector3f(5, 6, 5));
        shared(context, "box", BOX_CENTER, RenderTypeGraphTypes.VEC3, new Vector3f(0, 2.5f, 0));
        number(context, "gas", DISSIPATION, 0.35f);
        number(context, "gas", COOLING, 0.9f);
        number(context, "gas", BUOYANCY, 4);
        number(context, "gas", WEIGHT, 0.2f);
        number(context, "gas", DRAG, 0.1f);
        number(context, "gas", EXPANSION, 0);
        shared(context, "gas", WIND, RenderTypeGraphTypes.VEC3, new Vector3f());
        number(context, "detail", VORTICITY, 0.5f);
        number(context, "detail", TURBULENCE, 1);
        number(context, "detail", TURBULENCE_SIZE, 1.2f);
        number(context, "detail", TURBULENCE_SPEED, 0.6f);
        number(context, "shading", THICKNESS, 5);
        number(context, "shading", SHADOW, 0.8f);
        shared(context, "shading", HOT, TypeHandles.HDR_COLOR, new HDRColor(0, 0, 0, 1, 1));
        shared(context, "shading", COOL, TypeHandles.HDR_COLOR, new HDRColor(0, 0, 0, 1, 1));
        number(context, "shading", HOT_AT, 1);
        number(context, "shading", FIRE_LIGHT, 1);
        number(context, "lights", LAMPS, 1);
        number(context, "lights", SCATTERING, 0.35f);
    }

    /** The inputs for what a particle gives, for {@link #source} to read. */
    static void defineSource(IPortDefinitionContext context, String along) {
        if (along.equals(IN_SPACE)) {
            context.addInputPort("volume", TypeHandles.FLOAT).withDefaultValue(60f);
            context.addInputPort("density", TypeHandles.FLOAT).withDefaultValue(1f);
            context.addInputPort("fillSpeed", TypeHandles.FLOAT).withDefaultValue(5f);
            context.addInputPort("fillRate", TypeHandles.FLOAT).withDefaultValue(2f);
            context.addInputPort("holesLast", TypeHandles.FLOAT).withDefaultValue(3f);
            context.addInputPort("softness", TypeHandles.FLOAT).withDefaultValue(0.6f);
            context.addInputPort("flatness", TypeHandles.FLOAT).withDefaultValue(1.4f);
            context.addInputPort("roughness", TypeHandles.FLOAT).withDefaultValue(0.5f);
            return;
        }
        if (along.equals(ON_LINE)) context.addInputPort("end", RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f(0, 1, 0));
        context.addInputPort("radius", TypeHandles.FLOAT).withDefaultValue(0.5f);
        context.addInputPort("smokeRate", TypeHandles.FLOAT).withDefaultValue(3f);
        context.addInputPort("heatRate", TypeHandles.FLOAT).withDefaultValue(3f);
        context.addInputPort("carry", TypeHandles.FLOAT).withDefaultValue(4f);
        context.addInputPort("clearRate", TypeHandles.FLOAT).withDefaultValue(0f);
    }

    private String along() {
        return option(ALONG, String.class, AT_PLACE);
    }

    @Override
    public boolean fills() {
        return along().equals(IN_SPACE);
    }

    public SmokeSettings.Source settings(SharedInputs inputs) {
        var box = new BoxSettings(new Vector3f(), new Vector3f(), Mth.clamp(option(RESOLUTION, Integer.class, 64), 16, MOST_CELLS),
                option(WALLS, Boolean.class, false), option(BLOCKS, Boolean.class, true), option(BODIES, Boolean.class, true), option(LIMBS, Boolean.class, false),
                option(RIGID, Boolean.class, false),                 BoxTurns.UPRIGHT.equals(option(BoxTurns.OPTION, String.class, BoxTurns.UPRIGHT)));
        return new SmokeSettings.Source(box, VFXSpace.of(option(WIND_SPACE, String.class, VFXSpace.LOCAL.id())), Mth.clamp(option(ROUNDS, Integer.class, 20), 4, 200), Mth.clamp(option(STRIDE, Float.class, 1f), 0.25f, 4),
                Mth.clamp(option(LAMP_SHADOWS, Integer.class, 4), 0, SmokeSettings.Lights.MOST_SHADOWS), lighting().equals(LIGHT_WORLD), inputs);
    }

    /**
     * @param toGas a position or a direction from where the particle is simulated to where the gas is
     * @param radius there, too
     */
    static SmokeGlsl.Source source(ShaderCompileContext ctx, VFXScope vfx, BiFunction<ShaderExpr, Meaning, ShaderExpr> toGas, ShaderExpr radius, String along) {
        var velocity = vfx.read(VFXAttributes.VELOCITY);
        var way = switch (along) {
            case ON_WAY -> new ShaderExpr("(-" + velocity + " * min(ps_whole, " + vfx.read(VFXAttributes.AGE) + "))", GlslType.VEC3);
            case ON_LINE -> new ShaderExpr("(" + vfx.toSimulation(ctx.input("end"), Meaning.POSITION, VFXSpace.LOCAL) + " - " + vfx.read(VFXAttributes.POSITION) + ")", GlslType.VEC3);
            default -> null;
        };
        return new SmokeGlsl.Source(toGas.apply(vfx.read(VFXAttributes.POSITION), Meaning.POSITION), toGas.apply(velocity, Meaning.DIRECTION), radius,
                vfx.read(VFXAttributes.COLOR), ctx.input("smokeRate"), ctx.input("heatRate"), ctx.input("carry"), ctx.input("clearRate"),
                way == null ? null : new SmokeGlsl.Line(toGas.apply(way, Meaning.DIRECTION), along.equals(ON_WAY)));
    }

    /** @param length what a length where the particle is simulated is multiplied by to be one where the gas is */
    static void emit(ShaderCompileContext ctx, VFXScope vfx, BiFunction<ShaderExpr, Meaning, ShaderExpr> toGas, String length, String along) {
        if (!along.equals(IN_SPACE)) {
            SmokeGlsl.emit(ctx, source(ctx, vfx, toGas, new ShaderExpr("(" + ctx.input("radius") + length + ")", GlslType.FLOAT), along));
            return;
        }
        SmokeGlsl.emit(ctx, new SmokeGlsl.Fill(toGas.apply(vfx.read(VFXAttributes.POSITION), Meaning.POSITION), vfx.read(VFXAttributes.COLOR),
                ctx.input("volume"), ctx.input("density"), ctx.input("fillSpeed"), ctx.input("fillRate"), ctx.input("holesLast"), ctx.input("softness"), ctx.input("flatness"), ctx.input("roughness")));
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        // a box in the world has axes of its own
        emit(ctx, vfx, (value, meaning) -> vfx.space() == VFXSpace.WORLD ? new ShaderExpr("(mat3(ps_fromWorld) * " + value + ")", GlslType.VEC3) : value, "", along());
    }

    @Override
    public String sort() {
        return SORT_OFF;
    }

    @Override
    public boolean culls() {
        return false;
    }

    @Override
    public CompiledVFX.Shape shape() {
        return CompiledVFX.Shape.SMOKE;
    }
}
