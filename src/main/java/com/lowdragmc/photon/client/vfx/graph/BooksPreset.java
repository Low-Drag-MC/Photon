package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.nodes.artistic.gradient.SampleGradientNode;
import com.lowdragmc.kilagraph.rendertype.nodes.input.basic.Vec4Node;
import com.lowdragmc.kilagraph.rendertype.nodes.math.trigonometry.CosNode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.vfx.graph.block.ApproachBlock;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.CollideBlocksBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Composition;
import com.lowdragmc.photon.client.vfx.graph.block.EntityOptions;
import com.lowdragmc.photon.client.vfx.graph.block.LimitSpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.block.PositionRowsBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.ShowBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TurbulenceBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.EffectTimeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.NearestEntityNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RotationNode;
import org.joml.Vector3f;

/** The books of a shelf, which burst out when somebody comes, whirl around them, and go back to their places when they leave. */
final class BooksPreset extends WiredPreset {
    private static final int ACROSS = 34, HIGH = 3, EACH = 3;
    private static final float WIDE = 4.7f, BOARD = 0.19f;
    private static final String HOME = "home", OUT = "out", CALM = "calm", ALOFT = "aloft", OPEN = "open";
    private static final Vector3f FRONT = new Vector3f(0, 0, 1);

    private BooksPreset(VFXGraph graph) {
        super(graph);
    }

    static void build(VFXGraph graph) {
        var preset = new BooksPreset(graph);
        preset.books();
        preset.pages();
        graph.arrange();
    }

    private Out cosine(Object x) {
        return out(give(graph.node(CosNode.class), "a", x), "out");
    }

    private Out swings(Out time, float slow, float fast) {
        return sine(add(times(time, random(slow, fast)), random(0f, 6.28f)));
    }

    /** What books and pages have in common: each has a place, leaves it when somebody comes near and finds back to it. */
    private Out lives(VFXSystemBuilder system, int all, float lag, float inner, float outer, float highest) {
        system.capacity(all);
        system.spawn(SpawnBurstBlock.class).input("count", (float) all);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        system.start(PositionRowsBlock.class).input("rows", new Vector3f(ACROSS, HIGH, all / ACROSS / HIGH)).input("extent", new Vector3f(WIDE, HIGH, 0))
                .input("center", new Vector3f(0, HIGH / 2f - 0.5f + BOARD, 0)).input("jitter", 0f);
        give(system.start(SetAttributeBlock.Position.class).option(Composition.OPTION, Composition.ADD).called("Stands on the board"), "value",
                vec3(0f, times(get("size"), 0.5f), random(-0.05f, 0.05f)));
        give(own(system.start(SetAttributeBlock.Any.class), HOME, "Vec3").called("Its place"), "value", get("position"));

        var time = graph.node(EffectTimeNode.class);
        var home = get(HOME, "Vec3");
        var out = compare(get(OUT, "Float"), "greater", 0.5f);
        var somebody = graph.node(NearestEntityNode.class).option(EntityOptions.WHO, EntityOptions.LIVING).option(EntityOptions.OWNER, true).option(EntityOptions.RANGE, 24f);
        give(somebody, "position", home);
        var near = both(out(somebody, "found"), compare(out(somebody, "distance"), "less", times(parameter("wakesFrom", 6.5f), random(0.55f, 1f))));
        give(own(system.update(SetAttributeBlock.Any.class), CALM, "Float").called("How long nobody has been near"), "value",
                when(near, 0f, add(get(CALM, "Float"), out(time, "delta"))));
        var rested = compare(get(CALM, "Float"), "greater", add(parameter("calmsAfter", 0.6f), random(0f, 2.2f)));
        give(own(system.update(SetAttributeBlock.Any.class), OUT, "Float").called("Whether it is out"), "value", when(near, 1f, when(rested, 0f, get(OUT, "Float"))));
        give(own(system.update(SetAttributeBlock.Any.class), ALOFT, "Float").called("For how long it has been out"), "value",
                when(out, add(get(ALOFT, "Float"), out(time, "delta")), 0f));

        // first straight out of the shelf, then each on a round of its own about whoever is there
        var bursts = vec3(random(-3f, 3f), random(0f, 4f), random(4.5f, 10f));
        var angle = add(times(out(time, "time"), times(parameter("whirl", 1.2f), random(0.6f, 1.25f))), random(0f, 6.28f));
        var wide = times(random(inner, outer), add(1f, times(swings(out(time, "time"), 0.4f, 1.1f), 0.18f)));
        var height = add(random(-0.5f, highest), times(swings(out(time, "time"), 0.5f, 1.4f), 0.35f));
        var round = add(out(somebody, "center"), vec3(times(sine(angle), wide), height, times(cosine(angle), wide)));
        var follows = times(minus(round, get("position")), 2.6f);
        // back it goes to before its place, and in from there
        var way = minus(home, get("position"));
        var astray = length(times(way, new Vector3f(1, 1, 0)));
        var returns = times(add(way, times(vec3(0f, 0f, 1f), least(times(astray, 1.4f), 1.1f))), 5f);
        var first = compare(get(ALOFT, "Float"), "less", random(0.12f, 0.3f));
        give(give(system.update(ApproachBlock.class).option(AttributeOption.ATTRIBUTE, "velocity").called("Out, around and back"), "to", when(out, when(first, bursts, follows), returns)),
                "speed", when(out, when(first, 14f, lag), 7f));
        give(system.update(TurbulenceBlock.class).input("frequency", 0.5f).input("evolution", 0.5f), "strength", times(get(OUT, "Float"), 7f));
        system.update(LimitSpeedBlock.class).input("limit", 11f).input("damping", 0.999f);
        system.update(CollideBlocksBlock.class).option("radiusFrom", "Input").input("particleRadius", 0.05f).input("bounce", 0.4f).input("friction", 0.05f);

        // it tumbles as it goes, and is straight again before it slides in
        var tumbles = give(give(graph.node(RotationNode.class).option(RotationNode.FROM, RotationNode.LOOK), "forward",
                        vec3(swings(out(time, "time"), 0.8f, 2.2f), times(swings(out(time, "time"), 0.7f, 1.9f), 0.8f), swings(out(time, "time"), 0.9f, 2.4f))),
                "up", vec3(times(swings(out(time, "time"), 0.8f, 2f), 0.8f), 1f, times(swings(out(time, "time"), 0.8f, 2f), 0.8f)));
        var stands = give(give(graph.node(RotationNode.class).option(RotationNode.FROM, RotationNode.LOOK), "forward", FRONT), "up", vec3(random(-0.07f, 0.07f), 1f, 0f));
        var turns = system.update(ApproachBlock.class).option(AttributeOption.ATTRIBUTE, "orientation").called("Tumbles, and stands up straight again");
        give(give(turns, "to", when(out, out(tumbles, "rotation"), out(stands, "rotation"))), "speed", when(out, 4f, 7f));
        return distance(get("position"), home);
    }

    private void books() {
        final int all = ACROSS * HIGH;
        var books = graph.system().named("books");
        books.start(SetAttributeBlock.Size.class).onTheWay(0.52f, 0.74f);
        books.start(SetAttributeBlock.Scale.class).between(new Vector3f(0.8f, 1, 0.85f), new Vector3f(1.15f, 1, 1));
        var astray = lives(books, all, 2.6f, 1.5f, 3.6f, 2.4f);
        var out = compare(get(OUT, "Float"), "greater", 0.5f);
        // it flaps its covers like wings
        var flaps = add(0.42f, times(swings(out(graph.node(EffectTimeNode.class), "time"), 5f, 11f), 0.3f));
        give(own(books.update(ApproachBlock.class), OPEN, "Float").called("How far it is open").input("speed", 9f), "to",
                when(both(out, compare(astray, "greater", 0.6f)), flaps, 0f));
        var covers = books.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).look(look -> look.setModel(FishPreset.swimmers("book_cover")));
        covers.material(paper("book_cover"), BlendMode.Preset.OPAQUE);
        var dyes = give(graph.node(SampleGradientNode.class), "gradient", new Parameter("covers", RenderTypeGraphTypes.GRADIENT,
                gradient(0xFFB03A2E, 0xFF8E2F3C, 0xFF6A3FA0, 0xFF2F5FA8, 0xFF2E7D55, 0xFF8A6A2F, 0xFF9C5A2C)));
        give(dyes, "time", random(0f, 1f));
        give(covers.block(SetAttributeBlock.Color.class), "value", times(out(dyes, "color"), 1.35f));
        var lasts = whileItLasts(books, 1.2f);
        multiply(covers.block(SetAttributeBlock.Size.class), lasts);
        opened(covers);
        var insides = books.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).look(look -> look.setModel(FishPreset.swimmers("book_pages")))
                .material(paper("book_pages"), BlendMode.Preset.OPAQUE);
        multiply(insides.block(SetAttributeBlock.Size.class), lasts);
        opened(insides);
    }

    private void opened(VFXSystemBuilder.Context output) {
        give(output.block(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "customData0").called("How far it is open"), "value",
                out(give(graph.node(Vec4Node.class), "x", get(OPEN, "Float")), "out"));
    }

    private void pages() {
        final int all = ACROSS * HIGH * EACH;
        var pages = graph.system().named("pages");
        pages.start(SetAttributeBlock.Size.class).onTheWay(0.34f, 0.5f);
        var astray = lives(pages, all, 1.8f, 1.7f, 4.6f, 3.2f);
        var sheets = pages.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).look(look -> look.setModel(FishPreset.swimmers("page")));
        sheets.material(paper("page"), BlendMode.Preset.OPAQUE);
        multiply(sheets.block(SetAttributeBlock.Size.class), whileItLasts(pages, 1.2f));
        give(sheets.block(ShowBlock.class).called("Not while it is in its book"), "condition", compare(astray, "greater", 0.35f));
        give(sheets.block(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "customData0").called("Flutters the faster it flies"), "value",
                out(give(graph.node(Vec4Node.class), "x", add(times(get("travelled"), 0.3f), add(random(0f, 1f), times(get("age"), 0.5f)))), "out"));
    }

    private static KilaMaterial paper(String texture) {
        var paper = SwarmPresets.lit(0.55f);
        paper.main.texture.texture = MaterialLibrary.texture(texture);
        paper.main.texture.nearest = true;
        paper.alphaClip = 0.5f;
        return paper;
    }
}
