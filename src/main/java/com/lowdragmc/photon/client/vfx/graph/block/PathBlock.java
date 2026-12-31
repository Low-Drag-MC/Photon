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
import com.lowdragmc.photon.client.vfx.data.ListData;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.graph.StripPlace;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import com.lowdragmc.photon.client.vfx.shape.VFXShape;
import com.lowdragmc.photon.client.vfx.shape.VFXShapes;
import java.util.Comparator;
import java.util.List;

/** Lays a strip along a way, or puts single particles somewhere on it. Leaves where the way goes in {@code direction}. */
@UseWithContext({InitializeContext.class, UpdateContext.class})
@NodeAttribute(name = "vfx_path", group = "vfx_block/vfx_position", graphTypes = VFXGraph.class, priority = 7)
public class PathBlock extends VFXBlock {
    public static final String WAY = "way";
    public static final String TWO_POINTS = "Between Two Points";
    public static final String LIST = "Through a List";
    public static final String SHAPE = "Around a Shape";
    public static final String BOW = "bow";
    public static final String STRAIGHT = "Straight";
    public static final String ARC = "Arc";
    public static final String CONTROL = "Control Point";
    public static final String TANGENTS = "Tangents";
    public static final String ROUNDED = "rounded";
    public static final String CLOSED = "closed";
    public static final String BY = "by";
    public static final String ALONG_STRIP = "Along Strip";
    public static final String RANDOM = "Random";
    public static final String CUSTOM = "Custom";
    /** What the points of a strip do that covers only part of the way. */
    public static final String POINTS = "points";
    public static final String SPREAD = "Spread Out";
    public static final String STAY = "Keep Their Places";
    /** Those that have a way around them. */
    private static final List<String> SHAPES = VFXShapes.ids().stream().filter(id -> !id.equals(VFXShapes.LINE.id()) && !id.equals(VFXShapes.VOLUME.id()))
            .sorted(Comparator.comparing(id -> !id.equals(VFXShapes.CIRCLE.id()))).toList();

    private String way() {
        return option(WAY, String.class, TWO_POINTS);
    }

    private String bow() {
        return option(BOW, String.class, STRAIGHT);
    }

    private String by() {
        return option(BY, String.class, ALONG_STRIP);
    }

    private VFXShape shape() {
        return VFXShapes.byId(option(ShapePorts.OPTION, String.class, SHAPES.getFirst()));
    }

    @Override
    public void onDefineOptions(IOptionDefinitionContext context) {
        choice(context, WAY, List.of(TWO_POINTS, LIST, SHAPE));
        switch (way()) {
            case LIST -> {
                flag(context, ROUNDED, true);
                flag(context, CLOSED, false);
            }
            case SHAPE -> ShapePorts.option(context, SHAPES);
            default -> choice(context, BOW, List.of(STRAIGHT, ARC, CONTROL, TANGENTS));
        }
        choice(context, BY, List.of(ALONG_STRIP, RANDOM, CUSTOM));
        if (by().equals(ALONG_STRIP)) choice(context, POINTS, List.of(SPREAD, STAY));
        spaceOption(context);
    }

    @Override
    public void onDefinePorts(IPortDefinitionContext context) {
        switch (way()) {
            case LIST -> context.addInputPort("list", VFXTypes.LIST).withDefaultValue(ListValue.EMPTY);
            case SHAPE -> {
                ShapePorts.ports(context, shape());
                number(context, "turns", 1f);
                number(context, "level", 0.5f);
                number(context, "climb", 0f);
                number(context, "narrows", 0f);
            }
            default -> {
                vector(context, "from", 0, 0, 0);
                vector(context, "to", 0, 3, 0);
                switch (bow()) {
                    case ARC -> {
                        number(context, "height", 1f);
                        vector(context, "up", 0, 1, 0);
                    }
                    case CONTROL -> vector(context, "control", 1, 1.5f, 0);
                    case TANGENTS -> {
                        vector(context, "leaving", 3, 0, 0);
                        vector(context, "arriving", 3, 0, 0);
                    }
                    default -> { }
                }
            }
        }
        if (by().equals(CUSTOM)) number(context, "share", 0.5f);
        number(context, "start", 0f);
        number(context, "end", 1f);
    }

    @Override
    public void emit(ShaderCompileContext ctx, VFXScope vfx) {
        vfx.include("photon:vfx/strips.glsl");
        var start = ctx.temp(GlslType.FLOAT, ctx.input("start").code());
        var end = ctx.temp(GlslType.FLOAT, ctx.input("end").code());
        var share = ctx.temp(GlslType.FLOAT, share(ctx, vfx, start, end));
        boolean endless = way().equals(SHAPE) || way().equals(LIST) && option(CLOSED, Boolean.class, false);
        if (!endless) ctx.line(share + " = clamp(" + share + ", 0.0, 1.0);");
        var way = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        var place = switch (way()) {
            case LIST -> through(ctx, vfx, share, way);
            case SHAPE -> around(ctx, vfx, share, way);
            default -> between(ctx, share, way);
        };
        ctx.line(vfx.write(VFXAttributes.POSITION) + " = " + vfx.toSimulation(place, Meaning.POSITION, space()) + ";");
        vfx.place();
        ctx.line(vfx.write(VFXAttributes.DIRECTION) + " = pv_direction(" + vfx.toSimulation(way, Meaning.DIRECTION, space()) + ");");
        ctx.line(vfx.write(VFXAttributes.STRIP_SHARE) + " = " + share + ";");
        ctx.line(vfx.write(VFXAttributes.STRIP_COORDINATE) + " = " + share + ";");
        ctx.line(vfx.write(VFXAttributes.STRIP_GROWN) + " = clamp(max(" + start + ", " + end + "), 0.0, 1.0);");
    }

    private String share(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr start, ShaderExpr end) {
        var along = switch (by()) {
            case RANDOM -> vfx.random(0);
            case CUSTOM -> ctx.input("share");
            default -> StripPlace.of(ctx, vfx).along();
        };
        return by().equals(ALONG_STRIP) && option(POINTS, String.class, SPREAD).equals(STAY)
                ? "clamp(" + along + ", min(" + start + ", " + end + "), max(" + start + ", " + end + "))"
                : "mix(" + start + ", " + end + ", " + along + ")";
    }

    private ShaderExpr between(ShaderCompileContext ctx, ShaderExpr share, ShaderExpr way) {
        var a = ctx.temp(GlslType.VEC3, ctx.input("from").code());
        var b = ctx.temp(GlslType.VEC3, ctx.input("to").code());
        var rest = ", " + share + ", " + way + ")";
        return ctx.temp(GlslType.VEC3, switch (bow()) {
            case ARC -> "pv_arc(" + a + ", " + b + ", pv_direction(" + ctx.input("up") + ") * " + ctx.input("height") + rest;
            case CONTROL -> {
                var c = ctx.temp(GlslType.VEC3, ctx.input("control").code());
                yield "pv_bezier(" + a + ", mix(" + a + ", " + c + ", 2.0 / 3.0), mix(" + b + ", " + c + ", 2.0 / 3.0), " + b + rest;
            }
            case TANGENTS -> "pv_bezier(" + a + ", " + a + " + " + ctx.input("leaving") + " / 3.0, " + b + " - " + ctx.input("arriving") + " / 3.0, " + b + rest;
            default -> "pv_straight(" + a + ", " + b + rest;
        });
    }

    /** As evenly as the straight lines between them are long. */
    private ShaderExpr through(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr share, ShaderExpr way) {
        var list = new ListData(vfx.object("list"));
        vfx.use(list);
        var items = "pd_" + list.name();
        boolean closed = option(CLOSED, Boolean.class, false), rounded = option(ROUNDED, Boolean.class, true);
        var place = ctx.temp(GlslType.VEC3, "vec3(0.0)");
        ctx.line("if (" + items + "Count > 0) {");
        ctx.line("int count = " + items + "Count, pieces = count - " + (closed ? 0 : 1) + ", piece = 0;");
        ctx.line("float whole = 0.0, part = 0.0;");
        ctx.line("for (int i = 0; i < pieces; i++) whole += distance(" + items + "[i].xyz, " + items + "[(i + 1) % count].xyz);");
        ctx.line("float left = whole * " + (closed ? "pv_turn(" + share + ")" : share.code()) + ";");
        ctx.line("for (; piece < pieces; piece++) {");
        ctx.line("float size = distance(" + items + "[piece].xyz, " + items + "[(piece + 1) % count].xyz);");
        ctx.line("if (left <= size || piece == pieces - 1) {");
        ctx.line("part = size > 0.0 ? clamp(left / size, 0.0, 1.0) : 0.0;");
        ctx.line("break;");
        ctx.line("}");
        ctx.line("left -= size;");
        ctx.line("}");
        ctx.line("vec3 at[4];");
        ctx.line("for (int i = 0; i < 4; i++) at[i] = " + items + "[" + (closed ? "(piece + i - 1 + count) % count" : "clamp(piece + i - 1, 0, count - 1)") + "].xyz;");
        ctx.line(place + " = " + (rounded ? "pv_through(at[0], at[1], at[2], at[3], part, " : "pv_straight(at[1], at[2], part, ") + way + ");");
        ctx.line("}");
        return place;
    }

    private ShaderExpr around(ShaderCompileContext ctx, VFXScope vfx, ShaderExpr share, ShaderExpr way) {
        var shape = ShapePorts.read(ctx, vfx, shape(), space());
        var place = at(ctx, shape, share.code());
        // on a way that ends, both sides of the end are on it
        var before = at(ctx, shape, share + " - 1e-3");
        var after = at(ctx, shape, share + " + 1e-3");
        ctx.line(way + " = " + shape.outside(after + " - " + before) + ";");
        return new ShaderExpr("(" + shape.outside(place.code()) + " + " + shape.center() + ")", GlslType.VEC3);
    }

    /** In the shape's own frame. */
    private ShaderExpr at(ShaderCompileContext ctx, ShapePorts.Placed shape, String share) {
        var on = ctx.temp(GlslType.FLOAT, "clamp(" + share + ", 0.0, 1.0)");
        var turn = "pv_turn((" + share + ") * " + ctx.input("turns") + ")";
        var level = "clamp(" + ctx.input("level") + " + " + ctx.input("climb") + " * " + on + ", 0.0, 1.0)";
        var id = shape().id();
        ShaderExpr place;
        if (id.equals(VFXShapes.BOX.id()) || id.equals(VFXShapes.PLANE.id())) {
            boolean box = id.equals(VFXShapes.BOX.id());
            var size = ctx.temp(GlslType.VEC3, box ? ctx.input("size").code() : "vec3(" + ctx.input("size") + ", 0.0).xzy");
            var rim = ctx.temp(GlslType.VEC2, "pv_rim(" + size + ".xz, " + turn + ")");
            place = ctx.temp(GlslType.VEC3, "vec3(" + rim + ".x, " + level + " - 0.5, " + rim + ".y) * " + size);
        } else {
            var away = ctx.temp(GlslType.VEC3, "vec3(0.0)");
            place = ctx.temp(GlslType.VEC3, shape.shape().point() + "(vec3(" + turn + ", " + level + ", 1.0), 0.0" + shape.shape().arguments() + ", " + away + ")");
        }
        ctx.line(place + ".xz *= max(1.0 - " + ctx.input("narrows") + " * " + on + ", 0.0);");
        return place;
    }
}
