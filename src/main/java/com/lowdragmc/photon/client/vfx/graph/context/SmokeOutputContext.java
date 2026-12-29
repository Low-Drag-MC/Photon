package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.box.BoxSettings;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.SmokeGlsl;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.smoke.SmokeSettings;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    public static final String DISSIPATION = "dissipation";
    public static final String COOLING = "cooling";
    public static final String BUOYANCY = "buoyancy";
    public static final String WEIGHT = "smokeWeight";
    public static final String DRAG = "smokeDrag";
    public static final String WIND = "wind";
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

    public static final int MOST_CELLS = 160;

    private final Map<String, String> sections = new LinkedHashMap<>();

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        nameAndLight(context, List.of(LIGHT_OBJECT, LIGHT_FULL));
        sections.clear();
        vector(context, "box", BOX_SIZE, new Vector3f(5, 6, 5));
        vector(context, "box", BOX_CENTER, new Vector3f(0, 2.5f, 0));
        context.addOption(in("box", RESOLUTION), TypeHandles.INT).withDefaultValue(64).build();
        flag(context, "box", WALLS, false);
        flag(context, "box", BLOCKS, true);
        flag(context, "box", BODIES, true);
        number(context, "gas", DISSIPATION, 0.35f);
        number(context, "gas", COOLING, 0.9f);
        number(context, "gas", BUOYANCY, 4);
        number(context, "gas", WEIGHT, 0.2f);
        number(context, "gas", DRAG, 0.1f);
        number(context, "gas", EXPANSION, 0);
        vector(context, "gas", WIND, new Vector3f());
        number(context, "detail", VORTICITY, 0.5f);
        number(context, "detail", TURBULENCE, 1);
        number(context, "detail", TURBULENCE_SIZE, 1.2f);
        number(context, "detail", TURBULENCE_SPEED, 0.6f);
        context.addOption(in("detail", ROUNDS), TypeHandles.INT).withDefaultValue(20).build();
        number(context, "shading", THICKNESS, 5);
        number(context, "shading", SHADOW, 0.8f);
        context.addOption(in("shading", HOT), TypeHandles.HDR_COLOR).withDefaultValue(new HDRColor(0, 0, 0, 1, 1)).build();
        context.addOption(in("shading", COOL), TypeHandles.HDR_COLOR).withDefaultValue(new HDRColor(0, 0, 0, 1, 1)).build();
        number(context, "shading", HOT_AT, 1);
        number(context, "shading", FIRE_LIGHT, 1);
        number(context, "shading", STRIDE, 1);
    }

    private String in(String section, String id) {
        sections.put(id, section);
        return id;
    }

    private void number(IOptionDefinitionContext context, String section, String id, float value) {
        context.addOption(in(section, id), TypeHandles.FLOAT).withDefaultValue(value).build();
    }

    private void flag(IOptionDefinitionContext context, String section, String id, boolean value) {
        context.addOption(in(section, id), TypeHandles.BOOL).withDefaultValue(value).build();
    }

    private void vector(IOptionDefinitionContext context, String section, String id, Vector3f value) {
        context.addOption(in(section, id), RenderTypeGraphTypes.VEC3).withDefaultValue(value).build();
    }

    @Override
    @Nullable
    public String section(String option) {
        return sections.get(option);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        super.onDefinePorts(context);
        defineSource(context);
    }

    /** The inputs for what a particle gives, for {@link #source} to read. */
    static void defineSource(IPortDefinitionContext context) {
        context.addInputPort("radius", TypeHandles.FLOAT).withDefaultValue(0.5f);
        context.addInputPort("smokeRate", TypeHandles.FLOAT).withDefaultValue(3f);
        context.addInputPort("heatRate", TypeHandles.FLOAT).withDefaultValue(3f);
        context.addInputPort("carry", TypeHandles.FLOAT).withDefaultValue(4f);
    }

    private float number(String id, float least) {
        return Math.max(option(id, Float.class, 0f), least);
    }

    private Vector3f vector(String id) {
        return new Vector3f(option(id, Vector3f.class, new Vector3f()));
    }

    private Vector3f color(String id) {
        var color = option(id, HDRColor.class, new HDRColor(0, 0, 0, 1, 1)).toVector4f();
        return new Vector3f(color.x, color.y, color.z);
    }

    public SmokeSettings settings() {
        return new SmokeSettings(
                new BoxSettings(vector(BOX_SIZE).max(new Vector3f(0.1f)), vector(BOX_CENTER), Mth.clamp(option(RESOLUTION, Integer.class, 64), 16, MOST_CELLS),
                        option(WALLS, Boolean.class, false), option(BLOCKS, Boolean.class, true), option(BODIES, Boolean.class, true)),
                new SmokeSettings.Gas(number(DISSIPATION, 0), number(COOLING, 0), number(DRAG, 0), number(BUOYANCY, -1e6f), number(WEIGHT, -1e6f),
                        number(EXPANSION, 0), vector(WIND)),
                new SmokeSettings.Detail(number(VORTICITY, 0), number(TURBULENCE, 0), number(TURBULENCE_SIZE, 0.01f), number(TURBULENCE_SPEED, 0),
                        Mth.clamp(option(ROUNDS, Integer.class, 20), 4, 200)),
                new SmokeSettings.Look(number(THICKNESS, 0), Mth.clamp(number(SHADOW, 0), 0, 1), color(HOT), color(COOL), number(HOT_AT, 0.01f), number(FIRE_LIGHT, 0),
                        Mth.clamp(number(STRIDE, 0), 0.25f, 4)));
    }

    /** @param position in the space the gas is simulated in, like {@code velocity} and {@code radius} */
    static SmokeGlsl.Source source(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr position, ShaderExpr velocity, ShaderExpr radius) {
        return new SmokeGlsl.Source(position, velocity, radius, vfx.read(VFXAttributes.COLOR), ctx.input("smokeRate"), ctx.input("heatRate"),
                ctx.input("carry"));
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        SmokeGlsl.emit(ctx, source(ctx, vfx, vfx.read(VFXAttributes.POSITION), vfx.read(VFXAttributes.VELOCITY), ctx.input("radius")));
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
