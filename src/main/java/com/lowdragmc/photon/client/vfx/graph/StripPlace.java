package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.compiler.VFXStage;
import com.lowdragmc.photon.client.vfx.data.StripData.Link;
import net.minecraft.network.chat.Component;

/**
 * Where on its strip a particle is. For one born as a point of a strip that is where it was put, whoever is left of the
 * others; for the rest it is where they are among those alive, and not known while they are born.
 *
 * @param along 0 at the first point, 1 at the last
 */
public record StripPlace(ShaderExpr strip, ShaderExpr place, ShaderExpr count, ShaderExpr along) {
    public static StripPlace of(ShaderCompileContext ctx, VFXScope vfx) {
        ShaderExpr place, count;
        if (vfx.perStrip() > 0) {
            place = ctx.temp(GlslType.INT, "int(uint(" + vfx.read(VFXAttributes.PARTICLE_ID) + ") % " + vfx.perStrip() + "u)");
            count = new ShaderExpr(String.valueOf(vfx.perStrip()), GlslType.INT);
        } else if (vfx.stage() == VFXStage.SPAWN || vfx.stage() == VFXStage.INITIALIZE) {
            ctx.error(Component.translatable("vfx.error.no_strip"));
            var none = ctx.unavailable(GlslType.INT);
            return new StripPlace(none, none, none, ctx.unavailable(GlslType.FLOAT));
        } else {
            var strips = vfx.strips();
            var self = new ShaderExpr("int(pv_slot)", GlslType.INT);
            place = ctx.temp(GlslType.INT, "max(" + strips.link(self, Link.PLACE) + ", 0)");
            count = ctx.temp(GlslType.INT, "max(" + strips.link(self, Link.COUNT) + ", 1)");
        }
        var along = new ShaderExpr("(float(" + place + ") / float(max(" + count + " - 1, 1)))", GlslType.FLOAT);
        return new StripPlace(vfx.read(VFXAttributes.STRIP_INDEX), place, count, along);
    }
}
