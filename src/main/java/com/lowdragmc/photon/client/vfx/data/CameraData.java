package com.lowdragmc.photon.client.vfx.data;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;

/** Its values are in world axes, positions from the effect's origin on. */
public enum CameraData implements VFXData {
    INSTANCE;

    private static final Std140Layout BLOCK = new Std140Layout()
            .add("pd_cameraClip", GlslType.MAT4)
            .add("pd_cameraPosition", GlslType.VEC3)
            .add("pd_cameraFov", GlslType.FLOAT)
            .add("pd_cameraForward", GlslType.VEC3)
            .add("pd_cameraAspect", GlslType.FLOAT)
            .add("pd_cameraUp", GlslType.VEC3)
            // what one pixel spans a block away
            .add("pd_cameraPixel", GlslType.FLOAT)
            .add("pd_cameraRight", GlslType.VEC3);

    // ---- for nodes: simulation space ---------------------------------------------------------

    public static ShaderExpr position(VFXScope vfx) {
        vfx.use(INSTANCE);
        return vfx.worldToSimulation(new ShaderExpr("pd_cameraPosition", GlslType.VEC3), Meaning.POSITION);
    }

    public static ShaderExpr forward(VFXScope vfx) {
        return direction(vfx, "pd_cameraForward");
    }

    public static ShaderExpr up(VFXScope vfx) {
        return direction(vfx, "pd_cameraUp");
    }

    public static ShaderExpr right(VFXScope vfx) {
        return direction(vfx, "pd_cameraRight");
    }

    private static ShaderExpr direction(VFXScope vfx, String name) {
        vfx.use(INSTANCE);
        return vfx.worldToSimulation(new ShaderExpr(name, GlslType.VEC3), Meaning.DIRECTION);
    }

    /** From the simulation into the camera's own frame: x to the right, y up, z into the picture, in blocks. */
    public static ShaderExpr toView(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr value, Meaning meaning) {
        vfx.use(INSTANCE);
        var there = ctx.temp(GlslType.VEC3, vfx.simulationToWorld(value, meaning) + (meaning == Meaning.POSITION ? " - pd_cameraPosition" : ""));
        return new ShaderExpr("(" + there + " * mat3(pd_cameraRight, pd_cameraUp, pd_cameraForward))", GlslType.VEC3);
    }

    public static ShaderExpr fromView(VFXScope vfx, ShaderExpr value, Meaning meaning) {
        vfx.use(INSTANCE);
        return vfx.worldToSimulation(new ShaderExpr("(mat3(pd_cameraRight, pd_cameraUp, pd_cameraForward) * " + value
                + (meaning == Meaning.POSITION ? " + pd_cameraPosition" : "") + ")", GlslType.VEC3), meaning);
    }

    /** Blocks a point is in front of the camera, along its view. */
    public static ShaderExpr depth(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr position) {
        return ctx.temp(GlslType.FLOAT, depth(vfx, vfx.simulationToWorld(position, Meaning.POSITION)).code());
    }

    /** The same of a point in world axes from the effect's origin on. */
    public static ShaderExpr depth(VFXScope vfx, ShaderExpr world) {
        vfx.use(INSTANCE);
        return new ShaderExpr("dot(" + world + " - pd_cameraPosition, pd_cameraForward)", GlslType.FLOAT);
    }

    /** At a depth of one block. */
    public static String blocksPerPixel(VFXScope vfx) {
        vfx.use(INSTANCE);
        return "pd_cameraPixel";
    }

    // ---- for kernels -------------------------------------------------------------------------

    @Override
    public int uniforms() {
        return 1;
    }

    @Override
    public String declare(Slots slots) {
        return BLOCK.declare("PD_Camera", slots.uniform());
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        var view = context.view();
        kernel.uniform(slots.uniform(), commands.uniforms(BLOCK.size(), (buffer, base) -> {
            BLOCK.put(buffer, base, "pd_cameraClip", view.clipFrom(context.origin()).get(new float[16]));
            var position = view.from(context.origin());
            BLOCK.put(buffer, base, "pd_cameraPosition", position.x, position.y, position.z);
            BLOCK.put(buffer, base, "pd_cameraFov", view.fov());
            BLOCK.put(buffer, base, "pd_cameraForward", view.forward().x, view.forward().y, view.forward().z);
            BLOCK.put(buffer, base, "pd_cameraAspect", view.aspect());
            BLOCK.put(buffer, base, "pd_cameraUp", view.up().x, view.up().y, view.up().z);
            BLOCK.put(buffer, base, "pd_cameraPixel", view.blocksPerPixel());
            BLOCK.put(buffer, base, "pd_cameraRight", view.right().x, view.right().y, view.right().z);
        }));
    }
}
