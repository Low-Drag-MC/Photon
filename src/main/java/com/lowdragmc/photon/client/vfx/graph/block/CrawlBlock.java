package com.lowdragmc.photon.client.vfx.graph.block;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.NodeAttribute;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.node.UseWithContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IOptionDefinitionContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.definition.IPortDefinitionContext;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute.Meaning;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastWorldNode;

/** Walks on what is there: over the floor, up a wall in its way, round the edge at the top and down again. Off it, it falls. */
@UseWithContext(UpdateContext.class)
@NodeAttribute(name = "vfx_crawl", group = "vfx_block/vfx_collision", graphTypes = VFXGraph.class, priority = 15)
public class CrawlBlock extends VFXBlock {
    /** How many corners one can get round in a step. */
    private static final int CORNERS = 3;

    private boolean on(String kind) {
        return option(kind, Boolean.class, kind.equals(RaycastWorldNode.BLOCKS));
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        for (var kind : RaycastWorldNode.kinds()) flag(context, kind, kind.equals(RaycastWorldNode.BLOCKS));
        if (on(RaycastWorldNode.ENTITIES)) EntityOptions.define(context, this::choice);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        number(context, "radius", 0.05f);
        number(context, "climbs", 4f);
        number(context, "grip", 0.2f);
        number(context, "falls", 20f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        var dt = vfx.deltaTime();
        var way = vfx.simulationToWorld(vfx.read(VFXAttributes.VELOCITY), Meaning.DIRECTION);
        var upward = vfx.simulationToWorld(vfx.read(VFXAttributes.DIRECTION), Meaning.DIRECTION);
        var radius = ctx.input("radius");
        var grip = ctx.input("grip");
        var highest = ctx.input("climbs");
        var falls = ctx.input("falls");
        ctx.line("{");
        ctx.line("float wide = max(" + radius + ", 0.0) * " + vfx.worldLength() + ", hold = max(" + grip + ", 0.02) * " + vfx.worldLength() + ";");
        ctx.line("vec3 at = " + vfx.simulationToWorld(vfx.readStart(VFXAttributes.POSITION), Meaning.POSITION) + ", go = " + way + ", up = " + upward + ";");
        ctx.line("up = dot(up, up) > 1e-8 ? normalize(up) : vec3(0.0, 1.0, 0.0);");
        // one cast for all that is asked: a driver takes ten seconds over a kernel with as many as there are questions
        ctx.line("const int FOOT = 0, AHEAD = 1, OVER = 2, UNDER = 3, BACK = 4, FALL = 5, DONE = 6;");
        ctx.line("PD_Hit hit;");
        ctx.line("bool on = false;");
        ctx.line("int asks = FOOT, corner = 0;");
        ctx.line("float speed = 0.0, left = 0.0;");
        ctx.line("vec3 way = vec3(0.0), wall = up, from = at, to = at - up * hold;");
        ctx.line("for (int casts = 0; asks != DONE && casts < " + (CORNERS * 2 + 3) + "; casts++) {");
        RaycastWorldNode.first(ctx, vfx, "hit", this::on, getNodeModel(), new ShaderExpr("from", GlslType.VEC3), new ShaderExpr("to", GlslType.VEC3), new ShaderExpr("wide", GlslType.FLOAT), null);
        ctx.line("bool met = hit.time <= 1.0, turns = false;");
        ctx.line("if (asks == FOOT) {");
        ctx.line("on = met;");
        ctx.line("if (met) {");
        ctx.line("at += hit.normal * hit.depth - up * hold * hit.time + hit.velocity * " + dt + ";");
        ctx.line("up = hit.normal;");
        ctx.line("go -= up * dot(go, up);");
        ctx.line("speed = length(go);");
        ctx.line("left = speed * " + dt + ";");
        ctx.line("way = go / max(speed, 1e-6);");
        ctx.line("asks = left > 1e-6 ? AHEAD : DONE;");
        ctx.line("} else {");
        ctx.line("up = vec3(0.0, 1.0, 0.0);");
        ctx.line("go.y -= " + falls + " * " + dt + ";");
        ctx.line("asks = FALL;");
        ctx.line("}");
        ctx.line("} else if (asks == AHEAD) {");
        ctx.line("if (met) {");
        ctx.line("at += way * left * hit.time + hit.normal * hit.depth;");
        ctx.line("left *= 1.0 - hit.time;");
        ctx.line("wall = hit.normal;");
        ctx.line("if (up.y > 0.7) asks = OVER;");
        ctx.line("else turns = true;");
        ctx.line("} else {");
        ctx.line("at += way * left;");
        ctx.line("asks = UNDER;");
        ctx.line("}");
        ctx.line("} else if (asks == OVER) {");
        // along a wall it does not climb, and back from one it ran straight into
        ctx.line("if (met) {");
        ctx.line("way = pv_direction(way - wall * dot(way, wall) * 1.3);");
        ctx.line("asks = ++corner < " + CORNERS + " && left > 1e-6 ? AHEAD : DONE;");
        ctx.line("} else turns = true;");
        ctx.line("} else if (asks == UNDER) {");
        ctx.line("if (met) {");
        ctx.line("at += hit.normal * hit.depth - up * hold * hit.time;");
        ctx.line("up = hit.normal;");
        ctx.line("}");
        ctx.line("asks = met ? DONE : BACK;");
        ctx.line("} else if (asks == BACK) {");
        // nothing under it any more: down the side it came over
        ctx.line("on = met && dot(hit.normal, way) > 0.3;");
        ctx.line("if (on) {");
        ctx.line("at = mix(from, to, hit.time);");
        ctx.line("float past = dot(way, hit.normal);");
        ctx.line("way = pv_direction(way - hit.normal * past - up * past);");
        ctx.line("up = hit.normal;");
        ctx.line("}");
        ctx.line("asks = DONE;");
        ctx.line("} else {");
        ctx.line("on = met;");
        ctx.line("at += go * " + dt + " * min(hit.time, 1.0);");
        ctx.line("if (met) {");
        ctx.line("at += hit.normal * hit.depth;");
        ctx.line("up = hit.normal;");
        ctx.line("go -= up * dot(go, up);");
        ctx.line("}");
        ctx.line("asks = DONE;");
        ctx.line("}");
        ctx.line("if (turns) {");
        ctx.line("float into = dot(way, wall);");
        ctx.line("way = pv_direction(way - wall * into - up * into);");
        ctx.line("up = wall;");
        ctx.line("asks = ++corner < " + CORNERS + " && left > 1e-6 ? AHEAD : DONE;");
        ctx.line("}");
        ctx.line("if (asks == AHEAD) { from = at; to = at + way * left; }");
        ctx.line("else if (asks == OVER) { from = at + vec3(0.0, " + highest + " * " + vfx.worldLength() + ", 0.0); to = from - wall * (wide + 0.05); }");
        ctx.line("else if (asks == UNDER) { from = at; to = at - up * hold; }");
        ctx.line("else if (asks == BACK) { from = at - up * hold * 0.6; to = from - way * (left + 0.02); }");
        ctx.line("else if (asks == FALL) { from = at; to = at + go * " + dt + "; }");
        ctx.line("}");
        ctx.line("if (speed > 0.0) go = way * speed;");
        ctx.line(vfx.write(VFXAttributes.VELOCITY) + " = " + vfx.worldToSimulation(new ShaderExpr("go", GlslType.VEC3), Meaning.DIRECTION) + ";");
        ctx.line(vfx.write(VFXAttributes.POSITION) + " = " + vfx.worldToSimulation(new ShaderExpr("at", GlslType.VEC3), Meaning.POSITION)
                + (vfx.moves() ? " - " + vfx.read(VFXAttributes.VELOCITY) + " * " + dt : "") + ";");
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = pv_direction(" + vfx.worldToSimulation(new ShaderExpr("up", GlslType.VEC3), Meaning.DIRECTION) + ");");
        ctx.line("if (on) {");
        Contact.touch(ctx, vfx, "0.0", () -> { });
        ctx.line("}");
        ctx.line("}");
    }
}
