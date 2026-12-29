package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.shape.Placement;

/**
 * Which spot of a mesh is a particle's, for the blocks that put it there: a {@code PD_Surface place} in the kernel.
 *
 * @param position in the block's space, as is {@code normal}
 */
record MeshSpot(MeshSurfaceData mesh, Placement placement, ShaderExpr position, ShaderExpr normal) {

    static void options(VFXBlock block, IOptionDefinitionContext context) {
        block.choice(context, PositionMeshBlock.PLACE, MeshSurfaceData.PLACES);
        Sampling.option(block, context);
        if (!isTexel(block)) return;
        context.addOption(MeshSurfaceData.ACROSS, TypeHandles.INT).withDefaultValue(1).build();
        block.flag(context, PositionMeshBlock.ANYWHERE, false);
    }

    static void ports(VFXBlock block, IPortDefinitionContext context) {
        context.addInputPort("mesh", VFXTypes.MESH).withDefaultValue(MeshValue.defaultValue());
        context.addInputPort("part", TypeHandles.INT).withDefaultValue(-1);
        VFXBlock.number(context, "lift", 0f);
        Placement.ports(context);
        Sampling.ports(block, context, isTexel(block));
    }

    private static String place(VFXBlock block) {
        return block.option(PositionMeshBlock.PLACE, String.class, MeshSurfaceData.SURFACE);
    }

    private static boolean isTexel(VFXBlock block) {
        return MeshSurfaceData.TEXEL.equals(place(block));
    }

    /** Declares {@code place}: within braces of its own. */
    static MeshSpot pick(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx) {
        var mesh = new MeshSurfaceData(vfx.object("mesh"), block.space(),
                isTexel(block) ? block.option(MeshSurfaceData.ACROSS, Integer.class, 1) : 1);
        vfx.use(mesh);
        var placement = Placement.read(ctx);
        var part = ctx.temp(GlslType.INT, ctx.input("part").code());
        var texels = isTexel(block) ? ctx.temp(GlslType.INT, mesh.count(MeshSurfaceData.TEXEL, part.code())) : null;
        var numbers = Sampling.numbers(block, ctx, vfx, texels == null ? null : texels.code());
        ctx.line("PD_Surface place = " + mesh.pick(place(block), numbers.code(), part.code()) + ";");
        if (texels != null && block.option(PositionMeshBlock.ANYWHERE, Boolean.class, false)) {
            var where = ctx.temp(GlslType.VEC2, Sampling.SEQUENCE.equals(block.option(Sampling.OPTION, String.class, Sampling.RANDOM))
                    ? "fract(vec2(0.7548777, 0.5698403) * float(uint(" + vfx.number() + ") / uint(max(" + texels + ", 1))) + 0.5) - 0.5"
                    : "vec2(" + vfx.random(4) + ", " + vfx.random(5) + ") - 0.5");
            ctx.line("place.position += cross(place.up, place.normal) * (" + where + ".x * place.texel.x) + place.up * (" + where + ".y * place.texel.y);");
        }
        var normal = ctx.temp(GlslType.VEC3, placement.outsideNormal("place.normal"));
        return new MeshSpot(mesh, placement, ctx.temp(GlslType.VEC3, placement.outside("place.position") + " + " + normal + " * " + ctx.input("lift")), normal);
    }

    /** Where it is for the simulation, or with another meaning which way. */
    ShaderExpr simulated(VFXBlock block, VFXScope vfx, Meaning meaning) {
        if (block.space() == VFXSpace.LOCAL || meaning != Meaning.POSITION) return vfx.toSimulation(position, meaning, block.space());
        return vfx.worldToSimulation(new ShaderExpr("(" + position + " + (" + mesh.from() + " - pv_worldOrigin))", GlslType.VEC3), meaning);
    }

    void place(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx, String composition) {
        if (Composition.MULTIPLY.equals(composition)) Composition.write(ctx, vfx, VFXAttributes.POSITION, composition, position, block.space());
        else Composition.write(ctx, vfx, VFXAttributes.POSITION, composition, "(" + simulated(block, vfx, Composition.meaning(Meaning.POSITION, composition)) + ")");
    }

    void face(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx) {
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = pv_direction(" + vfx.toSimulation(normal, Meaning.DIRECTION, block.space()) + ");");
    }

    /** Turned as the surface is there and, where that has a texture, as large as one of its texels. */
    void lie(VFXBlock block, ShaderCompileContext ctx, VFXScope vfx) {
        ctx.line(vfx.write(VFXAttributes.ORIENTATION) + " = pv_look(" + vfx.toSimulation(normal, Meaning.DIRECTION, block.space()) + ", "
                + vfx.toSimulation(new ShaderExpr(placement.outsideDirection("place.up"), GlslType.VEC3), Meaning.DIRECTION, block.space()) + ");");
        ctx.line("if (place.texel.x > 0.0) {");
        ctx.line(vfx.write(VFXAttributes.SIZE) + " = place.texel.x * " + placement.size() + ".y;");
        ctx.line(vfx.write(VFXAttributes.SCALE) + " = vec3(1.0, place.texel.y / place.texel.x, 1.0);");
        ctx.line("}");
    }
}
