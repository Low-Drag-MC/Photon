package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.MaskedEntities;
import com.lowdragmc.photon.client.fx.ScreenEffects;
import com.lowdragmc.photon.client.fx.timeline.PostProcessClip;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BlocksModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MeshFracture;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.IVFXReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.PostEffectReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.ShakeReaction;
import com.lowdragmc.photon.client.postfx.PhotonPostFX;
import com.lowdragmc.photon.client.postfx.runtime.PostEffectStack;
import com.lowdragmc.photon.client.postfx.runtime.PostFXCamera;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.TriggerBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.runtime.HiddenEntities;
import com.lowdragmc.photon.client.vfx.runtime.VFXEvent;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector3i;

/** What effects of spells and blows need beyond particles: whom a post effect is about, a camera that shakes, reactions of the graph's own, and how endless particles leave. */
@LDLRegisterClient(name = "vfx_magic", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxMagicScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    private static final List<VFXEvent> HEARD = new ArrayList<>();

    /** Done before every frame. */
    @Nullable
    private static Runnable always;
    private static boolean handHidden;
    private static float shaken;
    private static boolean flashes;
    private static long until;
    private static CloudStatus cloudsBefore = CloudStatus.OFF;

    private static final Consumer<RenderFrameEvent.Pre> FRAMES = event -> {
        shaken = Math.max(shaken, ScreenEffects.shaking());
        if (always != null && Minecraft.getInstance().level != null) always.run();
    };
    private static final Consumer<RenderHandEvent> HANDS = event -> handHidden = event.isCanceled();

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no error so far", ctx -> VfxTest.glError())
                .step("keeps what a reaction is told", VfxMagicScenario::saved)
                .step("a graph keeps its reactions", VfxMagicScenario::savedInGraph)
                .step("breaks near a place, and only its skin", VfxMagicScenario::broken)
                .step("endless ones leave", VfxMagicScenario::leaves)
                .server("build the site", sc -> {
                    var level = sc.level();
                    var origin = LightSite.claim(sc.player()).above(40);
                    ORIGIN.set(origin);
                    level.setDayTime(6000);
                    for (var pos : BlockPos.betweenClosed(origin.offset(-8, 0, -8), origin.offset(8, 6, 8))) {
                        level.setBlock(pos, (pos.getY() == origin.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    for (int x = 1; x <= 3; x++) for (int y = 1; y <= 3; y++) level.setBlock(origin.offset(x, y, -2), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    level.setBlock(origin.offset(-6, 1, 5), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
                    for (var x : new double[]{-1.5, 2.5}) {
                        var stand = new ArmorStand(EntityType.ARMOR_STAND, level);
                        stand.moveTo(origin.getX() + x, origin.getY() + 1, origin.getZ() + 0.5, 180, 0);
                        stand.setNoGravity(true);
                        level.addFreshEntity(stand);
                    }
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    look(sc.player(), 0);
                })
                .serverTicks(20)
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null && ctx.level().getBlockState(ORIGIN.get().offset(-6, 1, 5)).is(Blocks.OAK_PLANKS) && stands().size() == 2)
                .step("watch the frames", ctx -> {
                    NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, FRAMES);
                    NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderHandEvent.class, HANDS);
                    var options = ctx.mc().options;
                    options.hideGui = true;
                    flashes = options.hideLightningFlash().get();
                    options.hideLightningFlash().set(false);
                    cloudsBefore = options.cloudStatus().get();
                    options.cloudStatus().set(CloudStatus.OFF);
                })
                .step("chooses whom", VfxMagicScenario::whom)
                .step("takes blocks from elsewhere", VfxMagicScenario::away);
        shows(s, "nobody", () -> { }, ctx -> ctx.check("no mask, no effect", count(ctx, VfxMagicScenario::isBlack) < 0.2, "under 0.2", count(ctx, VfxMagicScenario::isBlack)));
        shows(s, "an empty mask", () -> mask(false), ctx -> near(ctx, "all black", 1, count(ctx, VfxMagicScenario::isBlack), 1e-6));
        shows(s, "the one in sight", () -> mask(false, left()), VfxMagicScenario::one);
        shows(s, "the one behind a wall", () -> mask(false, right()), ctx -> near(ctx, "nothing of it", 1, count(ctx, VfxMagicScenario::isBlack), 1e-6));
        shows(s, "the one behind a wall that does not matter", () -> mask(true, right()), ctx -> ctx.check("all of it", colours(ctx).size() == 1 && count(ctx, c -> !isBlack(c)) > 0.002, "over 0.002", count(ctx, c -> !isBlack(c))));
        shows(s, "both, in groups of their own", () -> {
            PostEffectStack.GLOBAL.mask(List.of(left()), "one", true);
            PostEffectStack.GLOBAL.mask(List.of(right()), "other", true);
        }, ctx -> ctx.check("two colours", colours(ctx).size() == 2, 2, colours(ctx).size()));
        shows(s, "oneself, from the inside", () -> mask(false, oneself()), ctx -> near(ctx, "nothing of it", 1, count(ctx, VfxMagicScenario::isBlack), 1e-6));
        s.step("a particle that is in the mask too", ctx -> play(ctx, "masked", graph -> {
                    var system = graph.system().capacity(1);
                    system.spawn(SpawnBurstBlock.class).input("count", 1f);
                    system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
                    system.start(SetAttributeBlock.Size.class).input("value", 1f);
                    system.output(QuadOutputContext.class).material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ALPHA).look(look -> {
                        look.getCustomMask().setEnable(true);
                        look.getCustomMask().setMaskGroup("fx");
                    });
                })).timeoutMs(20_000).waitUntil("it is drawn", ctx -> VfxTest.drawn(last()) == 1);
        shows(s, "the one behind a wall, beside a particle", () -> mask(true, right()), VfxMagicScenario::besides);
        shows(s, "the one in sight, beside a particle", () -> mask(false, left()), VfxMagicScenario::besides);
        shows(s, "the one behind a wall for good, beside a particle", () -> mask(false, right()), ctx -> ctx.check("only the particle", colours(ctx).size() == 1, 1, colours(ctx).size()));
        s.step("without it", ctx -> VfxTest.stop());
        s.step("from behind", ctx -> ctx.mc().options.setCameraType(CameraType.THIRD_PERSON_BACK));
        shows(s, "oneself, from behind", () -> mask(false, oneself()), ctx -> ctx.check("there", count(ctx, c -> !isBlack(c)) > 0.005, "over 0.005", count(ctx, c -> !isBlack(c))));
        s.step("own eyes again", ctx -> ctx.mc().options.setCameraType(CameraType.FIRST_PERSON));

        s.server("look at the sky", sc -> look(sc.player(), -55)).serverTicks(5).step("with clouds", ctx -> ctx.mc().options.cloudStatus().set(CloudStatus.FANCY));
        pictures(s, "white", Map.of("Picture", 2f), ctx -> near(ctx, "nothing over it", 1, count(ctx, VfxMagicScenario::isWhite), 1e-6));
        pictures(s, "black", Map.of("Picture", 3f), ctx -> near(ctx, "nothing over it", 1, count(ctx, VfxMagicScenario::isBlack), 1e-6));
        pictures(s, "the white one of all", Map.of("Progress", 2.5f / 16), ctx -> near(ctx, "white", 1, count(ctx, VfxMagicScenario::isWhite), 1e-6));
        s.step("no flashes, please", ctx -> ctx.mc().options.hideLightningFlash().set(true));
        pictures(s, "for whoever wants no flashes", Map.of("Progress", 2.5f / 16), ctx -> ctx.check("lines instead", count(ctx, VfxMagicScenario::isWhite) < 0.5, "under 0.5", count(ctx, VfxMagicScenario::isWhite)));
        s.step("as before", ctx -> {
            ctx.mc().options.hideLightningFlash().set(false);
            ctx.mc().options.cloudStatus().set(CloudStatus.OFF);
        }).server("look ahead", sc -> look(sc.player(), 0)).serverTicks(5);

        blow(s, "near", 20, true);
        blow(s, "too far", 3, false);
        s.step("a blow of an effect that is taken away while it stands still", ctx -> {
                    HEARD.clear();
                    play(ctx, "blow", graph -> quads(graph, 1, 1).tells(TriggerBlock.BIRTH, "OnBlow", new PostEffectReaction("sepia").setSeconds(1), new ShakeReaction().setSeconds(1)));
                    VfxTest.playing().listen("OnBlow", HEARD::add);
                }).timeoutMs(20_000).waitUntil("is heard", ctx -> !HEARD.isEmpty()).ticks(2)
                .step("hold it still", ctx -> VfxTest.rate(0)).ticks(30)
                .step("both wait", ctx -> {
                    ctx.check("going on", ScreenEffects.going() == 2, 2, ScreenEffects.going());
                    VfxTest.stop();
                }).ticks(25)
                .step("and end without it", ctx -> ctx.check("nothing goes on", ScreenEffects.going() == 0, 0, ScreenEffects.going()));
        s.step("a single one", ctx -> play(ctx, "single", graph -> quads(graph, 1, 1)))
                .timeoutMs(20_000).waitUntil("is drawn", ctx -> VfxTest.drawn(last()) == 1).step("done", ctx -> VfxTest.stop())
                .step("three", ctx -> play(ctx, "three", graph -> quads(graph, 8, 3)))
                .timeoutMs(20_000).waitUntil("are drawn", ctx -> VfxTest.drawn(last()) == 3).step("done", ctx -> VfxTest.stop());
        s.step("an effect that stands still", ctx -> play(ctx, "still", graph -> quads(graph, 1, 1)))
                .timeoutMs(20_000).waitUntil("plays", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().clock() > 0.2)
                .step("hides someone", ctx -> {
                    VfxTest.rate(0);
                    var model = new EntityModelSource(left()).setHides(true).setHidesAfter(2);
                    model.find(ctx.level(), null, middle(), 1, VfxTest.playing().instance());
                    ctx.check("not yet", !HiddenEntities.isHidden(left()), true, !HiddenEntities.isHidden(left()));
                }).ticks(5).step("from a moment on", ctx -> new EntityModelSource(left()).setHides(true).setHidesAfter(2).find(ctx.level(), null, middle(), 2.5, VfxTest.playing().instance()))
                .ticks(10).step("still hidden", ctx -> {
                    ctx.check("as long as it stands still", HiddenEntities.isHidden(left()), true, HiddenEntities.isHidden(left()));
                    VfxTest.rate(1);
                }).ticks(10).step("and then not", ctx -> ctx.check("to be seen again", !HiddenEntities.isHidden(left()), true, !HiddenEntities.isHidden(left())))
                .step("stop", ctx -> VfxTest.stop())
                .step("one that shows someone now and then", ctx -> {
                    play(ctx, "now_and_then", graph -> {
                        var system = graph.system().capacity(64);
                        system.spawner().option(SpawnContext.RUNS, SpawnContext.AGAIN).input(SpawnContext.DURATION, 3f);
                        system.spawn(SpawnBurstBlock.class).input("count", 64f);
                        system.start(SetAttributeBlock.Lifetime.class).input("value", 0.2f);
                        graph.expose("shape", VFXTypes.MESH, MeshValue.defaultValue(), system.start(PositionMeshBlock.class).model(), "mesh");
                        system.output(QuadOutputContext.class);
                    });
                    VfxTest.playing().getRuntime().setVariable("shape", new EntityModelSource(left()).setHides(true));
                })
                .timeoutMs(20_000).waitUntil("rests", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().systems().getFirst().isResting())
                .ticks(10).step("stays in its place", ctx -> {
                    ctx.check("still at rest", VfxTest.playing().instance().systems().getFirst().isResting());
                    ctx.check("hidden", HiddenEntities.isHidden(left()));
                    VfxTest.stop();
                }).ticks(5).step("until it is over", ctx -> ctx.check("to be seen again", !HiddenEntities.isHidden(left())))
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
        packs().forEach(pack -> under(s, pack));
        s.teardown("stop", ctx -> {
                    always = null;
                    LightTestConfig.restore();
                    NeoForge.EVENT_BUS.unregister(FRAMES);
                    NeoForge.EVENT_BUS.unregister(HANDS);
                    var options = ctx.mc().options;
                    options.hideGui = false;
                    options.setCameraType(CameraType.FIRST_PERSON);
                    options.hideLightningFlash().set(flashes);
                    options.cloudStatus().set(cloudsBefore);
                    HEARD.clear();
                    VfxTest.clean();
                })
                .server("take the site away", sc -> {
                    var origin = ORIGIN.get();
                    sc.level().getEntitiesOfClass(ArmorStand.class, new AABB(origin).inflate(12)).forEach(Entity::discard);
                    for (var pos : BlockPos.betweenClosed(origin.offset(-8, 0, -8), origin.offset(8, 6, 8))) sc.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    LightSite.release(sc.player());
                });
    }

    private static void near(TestContext ctx, String what, double expected, double actual, double tolerance) {
        ctx.check(what, Math.abs(expected - actual) <= tolerance, expected + " ± " + tolerance, actual);
    }

    private static void look(ServerPlayer player, float pitch) {
        var origin = ORIGIN.get();
        player.teleportTo(player.serverLevel(), origin.getX() + 0.5, origin.getY() + 1, origin.getZ() - 6.5, 0, pitch);
    }

    private static List<ArmorStand> stands() {
        var level = Minecraft.getInstance().level;
        return level == null ? List.of() : level.getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(12)).stream().sorted((a, b) -> Double.compare(a.getX(), b.getX())).toList();
    }

    /** Smaller x: to the right on the screen, for it looks along z. */
    private static Entity left() {
        return stands().getFirst();
    }

    private static Entity right() {
        return stands().getLast();
    }

    private static Entity oneself() {
        return Objects.requireNonNull(Minecraft.getInstance().player);
    }

    private static Vector3d middle() {
        return new Vector3d(ORIGIN.get().getX() + 0.5, ORIGIN.get().getY() + 2, ORIGIN.get().getZ() + 0.5);
    }

    // ---- what is kept ------------------------------------------------------------------------

    private static PostEffectReaction told() {
        var reaction = new PostEffectReaction("impact_frames").setSeconds(1.5f).setDistance(7).setFades(false).setHidesHand(true).setDirection("Way").setCenter("Middle");
        reaction.getClip().maskCulling(true).maskGroup("whom").entities().setWho(MaskedEntities.Who.Variable).setVariable("body").setRange(5).setThroughWalls(true);
        reaction.getClip().params().put("Picture", new PostProcessClip.ParamOverride(PostProcessClip.ParamKind.FLOAT, new ArrayList<>(List.of(NumberFunction.constant(2)))));
        return reaction;
    }

    private static void same(TestContext ctx, String where, @Nullable IVFXReaction loaded) {
        if (!(loaded instanceof PostEffectReaction post)) {
            ctx.check(where + ": a post effect", false, "post_effect", String.valueOf(loaded));
            return;
        }
        var clip = post.getClip();
        var who = clip.entities();
        var is = "%s %s %s %s %s %s %s %s %s %s %s %s".formatted(post.getSeconds(), post.getDistance(), post.isFades(), post.isHidesHand(), post.getDirection(), post.getCenter(), clip.entityGroup(), who.getWho(), who.getVariable(),
                who.getRange(), who.isThroughWalls(), clip.sampleParams(0).get("Picture"));
        ctx.check(where + ": as it was", is.equals("1.5 7.0 false true Way Middle whom Variable body 5.0 true 2.0"), "1.5 7.0 false true Way Middle whom Variable body 5.0 true 2.0", is);
        ctx.check(where + ": the same effect", clip.effect().equals(told().getClip().effect()), told().getClip().effect(), clip.effect());
    }

    private static void saved(TestContext ctx) {
        same(ctx, "a reaction", IVFXReaction.load(told().save()));
        same(ctx, "a copy of its clip", new PostEffectReaction().setClip(told().getClip().copy()).setSeconds(1.5f).setDistance(7).setFades(false).setHidesHand(true).setDirection("Way").setCenter("Middle"));
        var shake = IVFXReaction.load(new ShakeReaction().setStrength(3).setSeconds(2).setFrequency(9).setDistance(11).save());
        ctx.check("a shake", shake instanceof ShakeReaction s && s.getStrength() == 3 && s.getSeconds() == 2 && s.getFrequency() == 9 && s.getDistance() == 11, "3 2 9 11", String.valueOf(shake));
    }

    private static void savedInGraph(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = quads(graph, 1, 1);
        system.tells(TriggerBlock.BIRTH, "OnBlow", told(), new ShakeReaction().setStrength(3));
        var loaded = VFXGraphResource.INSTANCE.deserializeGraphResource(VFXGraphResource.INSTANCE.serializeGraphResource(graph), null);
        var events = VFXCompiler.compile(loaded).outputEvents();
        ctx.check("one event", events.size() == 1 && events.getFirst().name().equals("OnBlow"), "OnBlow", events.toString());
        var reactions = events.getFirst().reactions().source();
        ctx.check("with two reactions", reactions.size() == 2, 2, reactions.size());
        same(ctx, "a graph", reactions.getFirst().getAction());
    }

    // ---- models and particles ----------------------------------------------------------------

    private static PhotonMesh cut(float gathered, Vector3f focus, boolean hollow) {
        var ball = new ObjModelSource(Photon.id("models/vfx/ball.obj")).getMesh();
        return MeshFracture.cut(ball, new MeshFracture.Settings(60, 5, 0.5f, 0.5f, 1, gathered, focus, hollow), (x, y, z) -> null);
    }

    /** The mean size of the pieces whose middle is within {@code reach} of the place, or farther away than that. */
    private static double size(PhotonMesh mesh, Vector3f place, float reach, boolean within) {
        double sum = 0;
        int of = 0;
        for (int part = 0; part < mesh.submeshCount(); part++) {
            var from = new Vector3f(1e9f);
            var to = new Vector3f(-1e9f);
            for (int i = mesh.submeshIndexStart(part); i < mesh.submeshIndexEnd(part); i++) {
                int at = PhotonMesh.geometryOffset(mesh.indices()[i]);
                var corner = new Vector3f(mesh.geometry()[at], mesh.geometry()[at + 1], mesh.geometry()[at + 2]);
                from.min(corner);
                to.max(corner);
            }
            if (new Vector3f(from).add(to).mul(0.5f).distance(place) < reach != within) continue;
            sum += from.distance(to);
            of++;
        }
        return of == 0 ? 0 : sum / of;
    }

    private static void broken(TestContext ctx) {
        var focus = new Vector3f(0, 0, 0.5f);
        var even = cut(0, focus, false);
        var gathered = cut(0.9f, focus, false);
        double before = size(even, focus, 0.35f, true) / size(even, focus, 0.35f, false), after = size(gathered, focus, 0.35f, true) / size(gathered, focus, 0.35f, false);
        ctx.check("smaller where they gather", after < 0.6 * before, "under " + 0.6 * before, after);
        ctx.check("as many as asked for", gathered.submeshCount() == 60, 60, gathered.submeshCount());
        var skin = cut(0, focus, true);
        double nearest = 1e9;
        for (int i = 0; i < skin.geometry().length; i += PhotonMesh.FLOATS_PER_GEOMETRY) nearest = Math.min(nearest, new Vector3f(skin.geometry()[i], skin.geometry()[i + 1], skin.geometry()[i + 2]).length());
        ctx.check("only its skin", nearest > 0.44, "over 0.44", nearest);
        double solid = 1e9;
        for (int i = 0; i < even.geometry().length; i += PhotonMesh.FLOATS_PER_GEOMETRY) solid = Math.min(solid, new Vector3f(even.geometry()[i], even.geometry()[i + 1], even.geometry()[i + 2]).length());
        ctx.check("the other goes to its middle", solid < 0.3, "under 0.3", solid);
    }

    private static VFXSystemBuilder quads(VFXGraph graph, int capacity, int count) {
        var system = graph.system().capacity(capacity);
        system.spawn(SpawnBurstBlock.class).input("count", (float) count);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        system.output(QuadOutputContext.class).material(MaterialLibrary.get("light:glow"), BlendMode.Preset.ALPHA);
        return system;
    }

    private static void leaves(TestContext ctx) {
        for (boolean shrinks : new boolean[]{true, false}) {
            try (var sim = new VfxSim(graph -> {
                var system = quads(graph, 64, 64);
                system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
                if (shrinks) system.leaves(1); else system.ends(1);
            })) {
                var kind = shrinks ? "one after the other" : "all at once";
                ctx.check(kind + ": all there", sim.run(0.5).particles().size() == 64, 64, sim.particles().size());
                int early = sim.run(0.7, false).particles().size();
                ctx.check(kind + ": some time after the end", shrinks ? early > 8 && early < 56 : early == 64, shrinks ? "between 8 and 56" : "64", early);
                int late = sim.run(0.5, false).particles().size();
                ctx.check(kind + ": gone in time", late == 0, 0, late);
            }
        }
    }

    private static void away(TestContext ctx) {
        var size = new Vector3i(1, 1, 1);
        var here = new Vector3d(ORIGIN.get().getX() + 4.5, ORIGIN.get().getY() + 1.5, ORIGIN.get().getZ() + 5.5);
        try (var sim = new VfxSim((VFXGraph graph) -> quads(graph, 1, 1)).in(ctx.level(), here)) {
            sim.run(VfxSim.STEP);
            var own = sim.instance.taken(new BlocksModelSource(size, new Vector3i())).getMesh();
            var other = sim.instance.taken(new BlocksModelSource(size, new Vector3i()).setAway(new Vector3i(-10, 0, 0))).getMesh();
            ctx.check("nothing here", own.triangleCount() == 0, 0, own.triangleCount());
            ctx.check("a block there", other.triangleCount() == 12, 12, other.triangleCount());
            double most = 0;
            for (int i = 0; i < other.geometry().length; i += PhotonMesh.FLOATS_PER_GEOMETRY) for (int axis = 0; axis < 3; axis++) most = Math.max(most, Math.abs(other.geometry()[i + axis]));
            near(ctx, "shown here", 0.5, most, 1e-3);
        }
    }

    // ---- whom --------------------------------------------------------------------------------

    private static void whom(TestContext ctx) {
        var level = ctx.level();
        var place = middle();
        var body = new EntityModelSource(right());
        record Case(MaskedEntities.Who who, float range, List<Entity> expected) {
        }
        for (var each : List.of(new Case(MaskedEntities.Who.Nobody, 9, List.of()), new Case(MaskedEntities.Who.Owner, 9, List.of(left())), new Case(MaskedEntities.Who.Near, 3, stands().stream().<Entity>map(e -> e).toList()),
                new Case(MaskedEntities.Who.Near, 1, List.of()), new Case(MaskedEntities.Who.Others, 3, List.of(right())), new Case(MaskedEntities.Who.Variable, 0, List.of(right())))) {
            var found = new MaskedEntities().setWho(each.who).setRange(each.range).setVariable("body").find(level, left(), place, name -> name.equals("body") ? body : null);
            ctx.check(each.who + " within " + each.range, found.size() == each.expected.size() && found.containsAll(each.expected), each.expected.toString(), found.toString());
        }
        var none = new MaskedEntities().setWho(MaskedEntities.Who.Variable).setVariable("other").find(level, left(), place, name -> null);
        ctx.check("a variable there is not", none.isEmpty(), "nobody", none.toString());
    }

    private static void mask(boolean throughWalls, Entity... entities) {
        PostEffectStack.GLOBAL.mask(List.of(entities), "", throughWalls);
    }

    private static void shows(ScenarioBuilder s, String what, Runnable masks, Consumer<TestContext> check) {
        s.step(what, ctx -> always = () -> {
            PostEffectStack.GLOBAL.submit(PhotonPostFX.parsePath("show_mask"), Map.of(), 1);
            masks.run();
        }).ticks(6).frames(6).step(what + ": look", check::accept).step("enough", ctx -> always = null);
    }

    private static void pictures(ScenarioBuilder s, String what, Map<String, Object> params, Consumer<TestContext> check) {
        s.step(what, ctx -> always = () -> {
            PostEffectStack.GLOBAL.submit(PhotonPostFX.parsePath("impact_frames"), params, 1);
            mask(false);
        }).ticks(6).frames(6).step(what + ": look", check::accept).step("enough", ctx -> always = null);
    }

    /** Whatever packs a developer has put into the folder; there may be none. */
    private static List<String> packs() {
        var folder = Minecraft.getInstance().gameDirectory.toPath().resolve("shaderpacks");
        if (!Files.isDirectory(folder)) return List.of();
        try (var files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".zip") && name.startsWith(System.getProperty("photon.vfx.pack", ""))).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void under(ScenarioBuilder s, String pack) {
        s.step("load " + pack, ctx -> {
                    ctx.mc().options.hideGui = true;
                    LightTestConfig.set(PhotonConfig.INSTANCE.enableCustomEffectsWithShaderPack, true);
                    LightTestConfig.selectShaderPack(pack);
                }).timeoutMs(60_000).waitUntil(pack + " is there", ctx -> IrisCompat.isUsingShaderPack())
                // some write their name across the picture first
                .step("wait a little", ctx -> until = System.currentTimeMillis() + 10_000).timeoutMs(30_000).waitUntil(pack + " has begun", ctx -> System.currentTimeMillis() > until);
        shows(s, pack + ", an empty mask", () -> mask(false), ctx -> near(ctx, "all black", 1, count(ctx, VfxMagicScenario::isBlack), 1e-6));
        shows(s, pack + ", the one in sight", () -> mask(false, left()), VfxMagicScenario::one);
        s.screenshot(pack);
        shows(s, pack + ", the one behind a wall", () -> mask(false, right()), ctx -> near(ctx, "nothing of it", 1, count(ctx, VfxMagicScenario::isBlack), 1e-6));
        pictures(s, pack + ", white", Map.of("Picture", 2f), ctx -> near(ctx, "nothing over it", 1, count(ctx, VfxMagicScenario::isWhite), 1e-6));
        s.step("no post effects under packs", ctx -> LightTestConfig.set(PhotonConfig.INSTANCE.enableCustomEffectsWithShaderPack, false));
        pictures(s, pack + ", not wanted", Map.of("Picture", 2f), ctx -> ctx.check("as ever", count(ctx, VfxMagicScenario::isWhite) < 0.5, "under 0.5", count(ctx, VfxMagicScenario::isWhite)));
        s.step(pack + ": no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
    }

    private static boolean isBlack(int abgr) {
        return (abgr & 0xFFFFFF) == 0;
    }

    private static boolean isWhite(int abgr) {
        return (abgr & 0xFFFFFF) == 0xFFFFFF;
    }

    /** White under the shade the gui has at the edges. */
    private static boolean isPale(int abgr) {
        return (abgr & 255) > 170 && (abgr & 255) == (abgr >> 8 & 255) && (abgr & 255) == (abgr >> 16 & 255);
    }

    private static double count(TestContext ctx, IntPredicate which) {
        try (var image = Screenshot.takeScreenshot(ctx.mc().getMainRenderTarget())) {
            long found = 0;
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) if (which.test(image.getPixelRGBA(x, y))) found++;
            return (double) found / image.getWidth() / image.getHeight();
        }
    }

    private static List<Integer> colours(TestContext ctx) {
        try (var image = Screenshot.takeScreenshot(ctx.mc().getMainRenderTarget())) {
            var found = new TreeSet<Integer>();
            each(image, (x, y, color) -> {
                if (!isBlack(color)) found.add(color & 0xFFFFFF);
            });
            return List.copyOf(found);
        }
    }

    private interface Pixel {
        void at(int x, int y, int color);
    }

    private static void each(NativeImage image, Pixel what) {
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) what.at(x, y, image.getPixelRGBA(x, y));
    }

    private static void one(TestContext ctx) {
        try (var image = Screenshot.takeScreenshot(ctx.mc().getMainRenderTarget())) {
            var box = new double[]{1e9, 1e9, -1e9, -1e9};
            int[] pixels = {0};
            each(image, (x, y, color) -> {
                if (isBlack(color)) return;
                pixels[0]++;
                box[0] = Math.min(box[0], x);
                box[1] = Math.min(box[1], y);
                box[2] = Math.max(box[2], x + 1);
                box[3] = Math.max(box[3], y + 1);
            });
            ctx.check("there", pixels[0] > 300, "over 300", pixels[0]);
            var at = left().position();
            var foot = PostFXCamera.find(new Vector3d(at.x, at.y, at.z), PostEffectStack.GLOBAL);
            var head = PostFXCamera.find(new Vector3d(at.x, at.y + left().getBbHeight(), at.z), PostEffectStack.GLOBAL);
            near(ctx, "where it stands", foot.x, (box[0] + box[2]) / 2 / image.getWidth(), 0.01);
            near(ctx, "from its feet", 1 - foot.y, box[3] / image.getHeight(), 0.03);
            near(ctx, "to its head", 1 - head.y, box[1] / image.getHeight(), 0.03);
        }
    }

    private static void besides(TestContext ctx) {
        var colours = colours(ctx);
        ctx.check("two colours", colours.size() == 2, 2, colours.size());
        for (int each : colours) ctx.check("a good part of it", count(ctx, c -> (c & 0xFFFFFF) == each) > 0.002, "over 0.002", count(ctx, c -> (c & 0xFFFFFF) == each));
    }

    // ---- played ------------------------------------------------------------------------------

    @Nullable
    private static BlockEffectExecutor playing;

    private static BlockEffectExecutor last() {
        return Objects.requireNonNull(playing);
    }

    private static void play(TestContext ctx, String name, Consumer<VFXGraph> build) {
        playing = VfxTest.play(ctx, BlockPos.containing(middle().x, middle().y, middle().z), VfxTest.emitter(VfxTest.graph(name, build)));
    }

    private static void blow(ScenarioBuilder s, String what, float distance, boolean felt) {
        s.step("a blow, " + what, ctx -> {
                    // without the gui there is no hand either
                    ctx.mc().options.hideGui = false;
                    HEARD.clear();
                    shaken = 0;
                    play(ctx, "blow", graph -> {
                        var system = quads(graph, 1, 1);
                        var post = new PostEffectReaction("impact_frames").setSeconds(1.2f).setDistance(distance).setFades(false).setHidesHand(true);
                        post.getClip().entities().setWho(MaskedEntities.Who.Near);
                        post.getClip().params().put("Picture", new PostProcessClip.ParamOverride(PostProcessClip.ParamKind.FLOAT, new ArrayList<>(List.of(NumberFunction.constant(2)))));
                        system.tells(TriggerBlock.BIRTH, "OnBlow", post, new ShakeReaction().setStrength(4).setSeconds(1.2f).setDistance(distance));
                    });
                    VfxTest.playing().listen("OnBlow", HEARD::add);
                }).timeoutMs(20_000).waitUntil("is heard", ctx -> !HEARD.isEmpty()).ticks(6)
                .step("while it lasts", ctx -> {
                    double white = count(ctx, VfxMagicScenario::isPale);
                    ctx.check("the picture", felt ? white > 0.9 : white < 0.5, felt ? "white" : "as ever", white);
                    ctx.check("the camera", felt == shaken > 0.05, felt ? "shaken" : "still", shaken);
                    ctx.check("the hand", handHidden == felt, felt, handHidden);
                    if (felt) shaken = 0;
                }).ticks(30).step("afterwards", ctx -> {
                    double white = count(ctx, VfxMagicScenario::isPale);
                    ctx.check("the picture is back", white < 0.5, "under 0.5", white);
                    ctx.check("nothing goes on", ScreenEffects.going() == 0 && ScreenEffects.shaking() == 0, 0, ScreenEffects.going());
                    ctx.check("nor is the hand hidden", !handHidden, false, handHidden);
                    VfxTest.stop();
                });
    }
}
