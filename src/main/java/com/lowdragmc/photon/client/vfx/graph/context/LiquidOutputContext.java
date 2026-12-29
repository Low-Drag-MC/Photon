package com.lowdragmc.photon.client.vfx.graph.context;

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
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.DropGlsl;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.SharedInputs;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.LiquidBlock;
import com.lowdragmc.photon.client.vfx.liquid.LiquidGrid;
import com.lowdragmc.photon.client.vfx.liquid.LiquidLook;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Shows particles as one surface: that of the liquid, or of the sand, that they are the drops and grains of. How large
 * a drop is follows from a {@link LiquidBlock} of the same system, unless something sets the size of its particles.
 */
@NodeAttribute(name = "vfx_output_liquid", group = "vfx_context", graphTypes = VFXGraph.class, priority = 65)
public class LiquidOutputContext extends OutputContext {
    public static final String KIND = "surfaceKind";
    public static final String CLEAR = "Clear";
    public static final String GRAINS = "Grains";
    public static final String SMOOTHING = "smoothing";
    public static final String FLATNESS = "flatness";
    public static final String HALF = "halfResolution";
    public static final String TINT = "liquidTint";
    public static final String ABSORPTION = "absorption";
    public static final String MURK = "murkiness";
    public static final String REFRACTION = "refraction";
    public static final String MIRRORING = "mirroring";
    public static final String MIRRORS = "mirrorsScene";
    public static final String SHINE = "shine";
    public static final String ROUGHNESS = "roughness";
    public static final String FOAM_TINT = "foamTint";
    public static final String FOAM_EDGE = "foamEdge";
    public static final String FROTH = "froth";
    public static final String GRAIN_SIZE = "grainSize";
    public static final String RELIEF = "grainRelief";
    public static final String SPARKLE = "sparkle";

    /** How much of its ball a drop has for itself when it is not known how close they are. */
    private static final float LOOSE = 0.35f;

    private final Map<String, String> sections = new HashMap<>();
    private final List<String> shared = new ArrayList<>();

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        nameAndLight(context);
        choices.add(context, KIND, List.of(CLEAR, GRAINS));
        sections.clear();
        context.addOption(in("surface", FLATNESS), TypeHandles.FLOAT).withDefaultValue(0.8f).build();
        flag(context, "surface", HALF, false);
        flag(context, "shading", MIRRORS, true);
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
        return List.of("surface", "shading", "foam", "grains");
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
        context.addInputPort("dropSize", TypeHandles.FLOAT).withDefaultValue(1f);
        context.addInputPort("foamAmount", TypeHandles.FLOAT).withDefaultValue(1f);
        context.addInputPort("glow", TypeHandles.FLOAT).withDefaultValue(0f);
        shared.clear();
        number(context, "surface", SMOOTHING, 1);
        shared(context, "shading", TINT, TypeHandles.HDR_COLOR, new HDRColor(0.45f, 0.78f, 0.88f, 1, 1));
        number(context, "shading", ABSORPTION, 1);
        number(context, "shading", MURK, 0.25f);
        number(context, "shading", REFRACTION, 1);
        number(context, "shading", MIRRORING, 1);
        number(context, "shading", SHINE, 1);
        number(context, "shading", ROUGHNESS, 0.12f);
        shared(context, "foam", FOAM_TINT, TypeHandles.HDR_COLOR, new HDRColor(0.95f, 0.98f, 1, 1, 1));
        number(context, "foam", FOAM_EDGE, 0.3f);
        number(context, "foam", FROTH, 1);
        number(context, "grains", GRAIN_SIZE, 0.015f);
        number(context, "grains", RELIEF, 0.5f);
        number(context, "grains", SPARKLE, 0.15f);
    }

    private float flatness() {
        return Mth.clamp(option(FLATNESS, Float.class, 0.8f), 0, 1);
    }

    public LiquidLook.Source settings(SharedInputs inputs) {
        return new LiquidLook.Source(GRAINS.equals(option(KIND, String.class, CLEAR)), flatness(), option(HALF, Boolean.class, false), option(MIRRORS, Boolean.class, true), inputs);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var liquid = vfx.liquid();
        boolean sized = liquid == null || vfx.isWritten(VFXAttributes.SIZE);
        var base = sized ? "(0.5 * " + vfx.read(VFXAttributes.SIZE) + " * " + largest(vfx.read(VFXAttributes.SCALE).code()) + ")"
                : "" + LiquidGrid.spacing(vfx.space(), liquid) * DropGlsl.REACH;
        // a ball holds more than the cube its drop has for itself
        float share = sized ? LOOSE : (float) (3 / (4 * Math.PI * Math.pow(DropGlsl.REACH, 3)));
        var spread = liquid == null ? null : "pd_" + vfx.liquid("").name() + "Spread(" + vfx.simulationToWorld(vfx.read(VFXAttributes.POSITION), Meaning.POSITION) + ")";
        DropGlsl.emit(ctx, new DropGlsl.Drop(new ShaderExpr("(" + base + " * " + ctx.input("dropSize") + " * pv_left)", GlslType.FLOAT), share,
                vfx.read(VFXAttributes.COLOR), vfx.simulationToWorld(vfx.read(VFXAttributes.VELOCITY), Meaning.DIRECTION),
                new ShaderExpr("(" + vfx.read(VFXAttributes.FOAM) + " * " + ctx.input("foamAmount") + ")", GlslType.FLOAT), ctx.input("glow"),
                liquid == null ? null : vfx.read(VFXAttributes.DENSITY), spread, flatness()));
    }

    private static String largest(String vector) {
        return "max(" + vector + ".x, max(" + vector + ".y, " + vector + ".z))";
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
        return CompiledVFX.Shape.LIQUID;
    }
}
