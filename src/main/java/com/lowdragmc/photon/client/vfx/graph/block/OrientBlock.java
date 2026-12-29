package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.CameraData;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import java.util.List;

/** {@code angle} still turns on top. */
@UseWithContext({InitializeContext.class, UpdateContext.class, OutputContext.class})
@NodeAttribute(name = "vfx_orient", group = "vfx_block/vfx_orientation", graphTypes = VFXGraph.class, priority = 10)
public class OrientBlock extends VFXBlock {
    public static final String MODE = "mode";
    public static final String CAMERA_PLANE = "Camera Plane";
    public static final String CAMERA_POSITION = "Camera Position";
    public static final String VELOCITY = "Along Velocity";
    public static final String AXIS = "Around Axis";
    public static final String LOOK_AT = "Look At Point";
    public static final String AXES = "Forward And Up";
    public static final String DIRECTION = "Along Direction";
    public static final String RANDOM = "Random";
    public static final String GROUND = "Flat On Ground";

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, MODE, List.of(CAMERA_PLANE, CAMERA_POSITION, VELOCITY, DIRECTION, AXIS, LOOK_AT, AXES, GROUND, RANDOM));
        spaceOption(context);
    }

    private String mode() {
        return option(MODE, String.class, CAMERA_PLANE);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        switch (mode()) {
            case AXIS -> vector(context, "axis", 0, 1, 0);
            case LOOK_AT -> {
                vector(context, "target", 0, 0, 0);
                vector(context, "up", 0, 1, 0);
            }
            case AXES -> {
                vector(context, "forward", 0, 0, 1);
                vector(context, "up", 0, 1, 0);
            }
            default -> { }
        }
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var turn = switch (mode()) {
            case CAMERA_POSITION -> "pv_look(" + CameraData.position(vfx) + " - " + vfx.read(VFXAttributes.POSITION) + ", "
                    + CameraData.up(vfx) + ")";
            case VELOCITY -> alongVelocity(vfx);
            case DIRECTION -> along(vfx, VFXAttributes.DIRECTION);
            case RANDOM -> {
                vfx.include("photon:vfx/turn.glsl");
                yield "pv_anyTurn(vec3(" + vfx.random(0) + ", " + vfx.random(1) + ", " + vfx.random(2) + "))";
            }
            case AXIS -> "pv_lookAround(" + direction(ctx, vfx, "axis") + ", " + CameraData.position(vfx) + " - "
                    + vfx.read(VFXAttributes.POSITION) + ")";
            case LOOK_AT -> "pv_look(" + vfx.toSimulation(ctx.input("target"), Meaning.POSITION, space()) + " - "
                    + vfx.read(VFXAttributes.POSITION) + ", " + direction(ctx, vfx, "up") + ")";
            case GROUND -> "pv_look(" + world(vfx, "vec3(0.0, 1.0, 0.0)") + ", " + world(vfx, "vec3(0.0, 0.0, -1.0)") + ")";
            case AXES -> "pv_look(" + direction(ctx, vfx, "forward") + ", " + direction(ctx, vfx, "up") + ")";
            default -> "pv_look(-" + CameraData.forward(vfx) + ", " + CameraData.up(vfx) + ")";
        };
        ctx.line(vfx.write(VFXAttributes.ORIENTATION) + " = " + turn + ";");
    }

    private static ShaderExpr world(VFXScope vfx, String direction) {
        return vfx.toSimulation(new ShaderExpr(direction, GlslType.VEC3), Meaning.DIRECTION, VFXSpace.WORLD);
    }

    static String alongVelocity(VFXScope vfx) {
        return along(vfx, VFXAttributes.VELOCITY);
    }

    private static String along(VFXScope vfx, VFXAttribute way) {
        return "pv_lookAround(" + vfx.read(way) + ", " + CameraData.position(vfx) + " - " + vfx.read(VFXAttributes.POSITION) + ")";
    }

    private ShaderExpr direction(ShaderCompileContext ctx, VFXScope vfx, String port) {
        return vfx.toSimulation(ctx.input(port), Meaning.DIRECTION, space());
    }
}
