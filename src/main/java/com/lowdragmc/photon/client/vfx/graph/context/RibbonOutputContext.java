package com.lowdragmc.photon.client.vfx.graph.context;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.particle.renderer.RibbonSection;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import java.util.List;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Bands facing the camera, each through all particles with the same {@code stripIndex}: trails, when a trigger leaves
 * particles behind that inherit it from the one they follow, and ropes or beams, when the particles are laid out.
 */
@NodeAttribute(name = "vfx_output_ribbon", group = "vfx_context", graphTypes = VFXGraph.class, priority = 68)
public class RibbonOutputContext extends OutputContext {
    public static final String CONNECT = "connect";
    public static final String BY_BIRTH = "In Birth Order";
    public static final String BY_POSITION = "By Strip Position";
    private static final List<String> CONNECTS = List.of(BY_BIRTH, BY_POSITION);

    public static final String TEXTURE = "texture";
    public static final String STRETCH = "Stretch";
    public static final String PER_SEGMENT = "Per Segment";
    public static final String OVER_LIFE = "Over Life";
    public static final String BY_COORDINATE = "By Strip Coordinate";
    private static final List<String> TEXTURES = List.of(STRETCH, PER_SEGMENT, OVER_LIFE, BY_COORDINATE);

    public static final String SECTION = "section";
    public static final String PLANE = "Plane";
    public static final String CROSSED = "Crossed Planes";
    public static final String TUBE = "Tube";
    public static final String PLANES = "planes";
    public static final String SIDES = "sides";
    public static final int MAX_SIDES = 64;

    public static final String FACING = "facing";
    public static final String CAMERA = "Camera";
    public static final String AXIS = "Axis";
    public static final String PARTICLE = "Particle";
    /** As the first point says, and from there on as little turned as the way allows. */
    public static final String LEAST_TWIST = "Least Twist";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        nameAndLight(context);
        shadowOption(context);
        choices.add(context, CONNECT, CONNECTS);
        choices.add(context, TEXTURE, TEXTURES);
        choices.add(context, SECTION, List.of(PLANE, CROSSED, TUBE));
        switch (option(SECTION, String.class, PLANE)) {
            case CROSSED -> context.addOption(PLANES, TypeHandles.INT).withDefaultValue(2).build();
            case TUBE -> context.addOption(SIDES, TypeHandles.INT).withDefaultValue(8).build();
            default -> { }
        }
        choices.add(context, FACING, List.of(CAMERA, AXIS, PARTICLE, LEAST_TWIST));
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        super.onDefinePorts(context);
        if (facing().equals(AXIS) || carried()) context.addInputPort("axis", RenderTypeGraphTypes.VEC3).withDefaultValue(new Vector3f(0, 1, 0));
        if (section() != null) context.addInputPort("twist", TypeHandles.FLOAT).withDefaultValue(0f);
    }

    /** Null for a band that faces the camera. */
    @Nullable
    public RibbonSection section() {
        return switch (option(SECTION, String.class, PLANE)) {
            case CROSSED -> new RibbonSection(false, Mth.clamp(option(PLANES, Integer.class, 2), 2, MAX_SIDES));
            case TUBE -> new RibbonSection(true, Mth.clamp(option(SIDES, Integer.class, 8), 3, MAX_SIDES));
            default -> facing().equals(CAMERA) ? null : new RibbonSection(false, 1);
        };
    }

    /** Whether each point takes the way it lies from the one before it. */
    public boolean carried() {
        return facing().equals(LEAST_TWIST);
    }

    private String facing() {
        return option(FACING, String.class, CAMERA);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        if (section() == null) return;
        var facing = switch (facing()) {
            case AXIS, LEAST_TWIST -> ctx.input("axis").code();
            case PARTICLE -> "pv_rotate(pv_unitTurn(" + vfx.read(VFXAttributes.ORIENTATION) + "), vec3(0.0, 0.0, 1.0))";
            default -> null;
        };
        if (facing != null) {
            var turned = vfx.simulationToWorld(new ShaderExpr(facing, GlslType.VEC3), VFXAttribute.Meaning.DIRECTION);
            ctx.line("pv_facing = " + turned + ";");
        }
        ctx.line("pv_twist = radians(" + ctx.input("twist") + ");");
    }

    public String connect() {
        return option(CONNECT, String.class, BY_BIRTH);
    }

    public String texture() {
        return option(TEXTURE, String.class, STRETCH);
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
    protected OutputLook firstLook() {
        return OutputLook.defaultValue().with(MaterialLibrary.get("trail:soft"), BlendMode.Preset.ALPHA);
    }

    @Override
    public CompiledVFX.Shape shape() {
        return CompiledVFX.Shape.RIBBON;
    }
}
