package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.style.StylesheetManager;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.InheritBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXPreviewTool;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import static com.lowdragmc.photon.uitest.VfxEditing.*;

/** The preview can be taken to any moment, and what it plays in be chosen. */
@LDLRegisterClient(name = "vfx_editor_preview", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEditorPreviewScenario implements UIScenario {
    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxEditing.open(s, "fountain", VFXGraph::new, StylesheetManager.ORE_MERGED);
        s.ticks(20)
                .screenshot("playing")
                .step("it plays", ctx -> ctx.check("for a while", preview(ctx).seconds() > 0.5f, "> 0.5", preview(ctx).seconds()))
                .click("pause", ctx -> preview(ctx).getBar().getPauseButton(), 0)
                .ticks(5);
        sought(s, 3);
        s.ticks(5)
                .screenshot("at 3 s")
                .step("how many there are", ctx -> {
                    ctx.put("alive", alive(ctx));
                    ctx.put("then", preview(ctx).seconds());
                })
                .step("there are some", ctx -> ctx.check("many", alive(ctx) > 30, "> 30", alive(ctx)));
        sought(s, 0.5f);
        s.ticks(5)
                .screenshot("at 0.5 s")
                .step("fewer so early", ctx -> ctx.check("fewer", alive(ctx) < ctx.<Integer>get("alive") / 2 && alive(ctx) > 0, "< half", alive(ctx)));
        s.step("back to the first", ctx -> preview(ctx).seek(ctx.get("then")))
                .ticks(8)
                .step("many again", ctx -> {
                    near(ctx, "about as many as while it played", ctx.<Integer>get("alive"), alive(ctx), Math.max(2, ctx.<Integer>get("alive") / 10));
                    ctx.put("alive", alive(ctx));
                    preview(ctx).seek(1);
                })
                .ticks(8)
                .step("and once more", ctx -> preview(ctx).seek(ctx.get("then")))
                .ticks(8)
                .step("exactly as many", ctx -> equal(ctx, "alive", ctx.get("alive"), alive(ctx)))
                .step("change it", ctx -> view(ctx).edit(() -> VFXGraph.setInput(emitters(ctx).getFirst().sources().getFirst().getBlocks().getFirst(), "rate", 160f)))
                .waitUntil("twice as many at the same time", ctx -> preview(ctx).instance() != null && alive(ctx) > ctx.<Integer>get("alive") * 1.6f)
                .step("still there", ctx -> near(ctx, "seconds", ctx.get("then"), preview(ctx).seconds(), 0.01f))
                .click("one tick", ctx -> preview(ctx).getBar().getStepButton(), 0)
                .ticks(5)
                .step("a tick later", ctx -> near(ctx, "seconds", ctx.<Float>get("then") + 0.05f, preview(ctx).seconds(), 0.01f))
                .click("go on", ctx -> preview(ctx).getBar().getPauseButton(), 0)
                .ticks(20)
                .step("it goes on from there", ctx -> near(ctx, "seconds", ctx.<Float>get("then") + 1.05f, preview(ctx).seconds(), 0.3f));

        options(s, "photon.vfx.preview.speed", "× 0.25");
        s.step("the time now", ctx -> ctx.put("seconds", preview(ctx).seconds()))
                .ticks(40)
                .step("a quarter as fast", ctx -> near(ctx, "seconds", 0.5f, preview(ctx).seconds() - ctx.<Float>get("seconds"), 0.1f));
        options(s, "photon.vfx.preview.speed", "× 1");
        options(s, "photon.vfx.preview.repeat", text("photon.vfx.preview.repeat.every").formatted("1"));
        for (int i = 0; i < 6; i++) s.ticks(7).step("never over a second " + i, ctx -> ctx.check("early", preview(ctx).seconds() <= 1.05f, "<= 1.05", preview(ctx).seconds()));
        s.step("nor is the line longer", ctx -> equal(ctx, "seconds", 1f, preview(ctx).getBar().getSlider().getMaxValue()));
        options(s, "photon.vfx.preview.repeat", text("photon.vfx.preview.repeat.end"));

        options(s, "photon.vfx.preview.motion", text("photon.vfx.preview.motion.circle"));
        s.ticks(30)
                .screenshot("in a circle")
                .step("not in the middle", ctx -> {
                    var at = preview(ctx).emitter().transform().position();
                    near(ctx, "from the middle", 1.5f, new Vector3f(at).sub(0.5f, 1.5f, 0.5f).length(), 0.01f);
                });
        options(s, "photon.vfx.preview.motion", text("photon.vfx.preview.motion.still"));
        options(s, "photon.vfx.preview.floor");
        options(s, "photon.vfx.preview.bright");
        s.ticks(20).screenshot("bright without a floor");
        s.step("a number changes while it plays", ctx -> {
            ctx.put("seconds", preview(ctx).seconds());
            view(ctx).edit(() -> VFXGraph.setInput(emitters(ctx).getFirst().sources().getFirst().getBlocks().getFirst(), "rate", 80f));
        }).ticks(20).step("it goes on with it", ctx -> {
            float seconds = ctx.<Float>get("seconds");
            ctx.check("later", preview(ctx).seconds() > seconds + 0.5f, "> " + seconds, preview(ctx).seconds());
        });
        s.step("a module less", ctx -> view(ctx).edit(() -> emitters(ctx).getFirst().sources().getFirst().getBlocks().getFirst().setState(ModelState.DISABLED)))
                .ticks(12)
                .step("it has started over", ctx -> ctx.check("early", preview(ctx).seconds() < 0.6f, "< 0.6", preview(ctx).seconds()));
        s.teardown("close it", ctx -> ctx.mc().setScreen(null));

        VfxEditing.open(s, "event", () -> {
            var graph = new VFXGraph();
            var event = graph.addContext(EventContext.class, 0, 0);
            VFXGraph.setOption(event, EventContext.NAME, "Bang");
            var initialize = VFXOutline.of(graph).emitters().getFirst().initialize();
            graph.graphModel.deleteWires(List.copyOf(initialize.getInputsById().get(VFXContext.FLOW_IN).getConnectedWires()));
            graph.connect(event, VFXContext.FLOW_OUT, initialize, VFXContext.FLOW_IN);
            graph.arrange();
            return graph;
        }, StylesheetManager.ORE_MERGED);
        s.ticks(10).step("it waits", ctx -> equal(ctx, "alive", 0, alive(ctx)));
        options(s, text("photon.vfx.preview.send").formatted("Bang"));
        s.ticks(8)
                .screenshot("sent")
                .step("it was heard", ctx -> ctx.check("some", alive(ctx) > 0, "> 0", alive(ctx)));
        s.step("what can be sent along", ctx -> {
                    view(ctx).setUnfolded(event(ctx), true);
                    view(ctx).rebuildGraphUI();
                    select(ctx, List.of(event(ctx)));
                })
                .frames(10)
                .step("nothing so far", ctx -> ctx.check("none", texts(card(ctx), text("photon.vfx.editor.parameters.none")).size() == 1))
                .step("a number of its own", ctx -> view(ctx).edit(() -> {
                    var initialize = emitters(ctx).getFirst().initialize();
                    graph(ctx).addBlock(initialize, InheritBlock.class);
                    var power = graph(ctx).addBlock(initialize, InheritBlock.class);
                    VFXGraph.setOption(power, AttributeOption.ATTRIBUTE, AttributeOption.CUSTOM);
                    VFXGraph.setOption(power, AttributeOption.NAME, "\u5a01\u529b");
                }))
                .waitUntil("is there once it is built", ctx -> !texts(card(ctx), "\u5a01\u529b").isEmpty())
                .frames(5)
                .screenshot("what can be sent along")
                .step("with what it is", ctx -> {
                    ctx.check("the place", texts(card(ctx), "position").size() == 1);
                    ctx.check("what a graph calls that", texts(card(ctx), text("vfx.attribute.position") + " · " + text("vfx.choice.vec3")).size() == 1);
                    ctx.check("its own", texts(card(ctx), text("vfx.choice.float")).size() == 1);
                    ctx.check("in the inspector too", ctx.query().type(TextElement.class).visible().where(label -> ((TextElement) label).getText().getString().equals("\u5a01\u529b")).list().size() >= 2);
                });
        s.teardown("close that", ctx -> ctx.mc().setScreen(null));

        VfxEditing.open(s, "chain_lightning", StylesheetManager.ORE_MERGED);
        options(s, "photon.vfx.preview.creatures", text("photon.vfx.preview.creatures.around"));
        s.waitUntil("it has begun", ctx -> preview(ctx).instance() != null && preview(ctx).seconds() > 0.6f)
                .screenshot("creatures around it")
                .step("three of them", ctx -> equal(ctx, "creatures", 3, creatures(ctx).size()));
        options(s, "photon.vfx.preview.creatures", text("photon.vfx.preview.creatures.owner"));
        options(s, "photon.vfx.preview.motion", text("photon.vfx.preview.motion.circle"));
        s.waitUntil("again", ctx -> preview(ctx).instance() != null && preview(ctx).seconds() > 0.8f)
                .screenshot("one has it")
                .step("the owner goes along", ctx -> {
                    var owner = preview(ctx).instance().host().owner();
                    ctx.check("someone", owner != null);
                    if (owner == null) return;
                    near(ctx, "from the middle", 1.5f, (float) owner.position().distanceTo(new Vec3(0.5, 1, 0.5)), 0.02f);
                    equal(ctx, "creatures", 4, creatures(ctx).size());
                });
        options(s, "photon.vfx.preview.creatures", text("photon.vfx.preview.creatures.nobody"));
        s.ticks(3).step("they are gone", ctx -> {
            equal(ctx, "creatures", 0, creatures(ctx).size());
            ctx.check("nobody has it", preview(ctx).instance().host().owner() == null);
        });
        surroundings(s);
        s.teardown("close the last", ctx -> ctx.mc().setScreen(null));
    }

    /** Who is there, what stands around, and that a graph is opened again with all of it. */
    private static void surroundings(ScenarioBuilder s) {
        options(s, "photon.vfx.preview.motion", "photon.vfx.preview.motion.still");
        options(s, "photon.vfx.preview.creatures", "photon.vfx.preview.owner", EntityType.IRON_GOLEM.getDescriptionId());
        s.waitUntil("it has begun once more", ctx -> preview(ctx).instance() != null && preview(ctx).seconds() > 0.3f)
                .step("a golem has it", ctx -> ctx.check("a golem", preview(ctx).instance().host().owner() instanceof IronGolem));
        options(s, "photon.vfx.preview.creatures", "photon.vfx.preview.walking");
        s.step("where they are", ctx -> ctx.put("places", places(ctx)))
                .ticks(15)
                .step("three have gone on, and the owner stands", ctx -> {
                    var before = ctx.<Map<Integer, Vec3>>get("places");
                    equal(ctx, "moved", 3L, places(ctx).entrySet().stream().filter(now -> now.getValue().distanceTo(before.get(now.getKey())) > 0.2).count());
                });
        options(s, "photon.vfx.preview.room");
        options(s, "photon.vfx.preview.night");
        s.ticks(20)
                .screenshot("a room at night")
                .step("walls, a door and hardly any light", ctx -> {
                    var level = preview(ctx).instance().host().level();
                    ctx.check("a wall", !level.getBlockState(new BlockPos(5, 2, 0)).isAir());
                    ctx.check("a door", level.getBlockState(new BlockPos(0, 2, 5)).isAir());
                    ctx.check("dark", level.getMaxLocalRawBrightness(new BlockPos(0, 2, 0)) < 8, "< 8", level.getMaxLocalRawBrightness(new BlockPos(0, 2, 0)));
                    var kept = preview(ctx).save();
                    preview(ctx).load(new CompoundTag(), null);
                    ctx.check("as at first", !preview(ctx).isRoom() && !preview(ctx).isNight() && level.getBlockState(new BlockPos(5, 2, 0)).isAir());
                    preview(ctx).load(kept, null);
                    equal(ctx, "kept", kept, preview(ctx).save());
                });
    }

    private static void sought(ScenarioBuilder s, float seconds) {
        s.drag("to " + seconds + " s", ctx -> preview(ctx).getBar().getSlider().handle, ctx -> {
                    var line = ElementBounds.of(preview(ctx).getBar().getSlider().trackContainer);
                    return new float[]{line.x() + line.width() * seconds / preview(ctx).getBar().getSlider().getMaxValue(), line.centerY()};
                })
                .waitUntil("it is at " + seconds, ctx -> !preview(ctx).getBar().getSlider().isDragging())
                .ticks(5)
                .step("it shows " + seconds, ctx -> near(ctx, "seconds", seconds, preview(ctx).seconds(), 0.2f));
    }

    private static void options(ScenarioBuilder s, String... path) {
        s.click("options", ctx -> preview(ctx).getBar().getOptionsButton(), 0).frames(5);
        for (int i = 0; i < path.length; i++) path[i] = text(path[i]);
        menu(s, path);
    }

    private static AbstractNodeModel event(TestContext ctx) {
        return graph(ctx).graphModel.getNodeModels().stream().filter(node -> VFXContext.of(node) instanceof EventContext).findFirst().orElseThrow();
    }

    private static UIElement card(TestContext ctx) {
        return view(ctx).getModelElement(event(ctx));
    }

    private static void near(TestContext ctx, String what, float expected, float actual, float tolerance) {
        ctx.check(what, Math.abs(expected - actual) <= tolerance, expected, actual);
    }

    private static List<Mob> creatures(TestContext ctx) {
        return preview(ctx).instance().host().level().getEntitiesOfClass(Mob.class, new AABB(BlockPos.ZERO).inflate(8));
    }

    private static Map<Integer, Vec3> places(TestContext ctx) {
        return creatures(ctx).stream().collect(Collectors.toMap(Mob::getId, Mob::position));
    }

    private static int alive(TestContext ctx) {
        return preview(ctx).instance().alive();
    }

    private static VFXPreviewTool preview(TestContext ctx) {
        return view(ctx).getPreviewTool();
    }
}
