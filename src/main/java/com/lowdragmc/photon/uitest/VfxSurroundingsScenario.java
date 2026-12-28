package com.lowdragmc.photon.uitest;

import static com.lowdragmc.photon.uitest.VfxSim.*;
import static com.lowdragmc.photon.uitest.VfxSimulationScenario.near;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.collider.ColliderConfig;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.gameobject.forcefield.ForceFieldConfig;
import com.lowdragmc.photon.client.gameobject.forcefield.ForceFieldObject;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.block.*;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.context.UpdateContext;
import com.lowdragmc.photon.client.vfx.graph.operator.*;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.RaycastBodiesNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXHost;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** What particles know of the other objects of their effect, of entities and of the picture they are drawn into. */
@LDLRegisterClient(name = "vfx_surroundings", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSurroundingsScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    private static final float RADIUS = 0.1f;

    @Override
    public void define(ScenarioBuilder s) {
        s.server("build the site", sc -> {
                    var level = sc.level();
                    var origin = LightSite.claim(sc.player()).above(40);
                    ORIGIN.set(origin);
                    for (var pos : BlockPos.betweenClosed(origin.offset(-2, -2, -2), origin.offset(17, 9, 17))) {
                        boolean stone = pos.getY() <= origin.getY() || pos.getZ() >= origin.getZ() + 14 && pos.getX() % 3 != 0;
                        level.setBlock(pos, (stone ? Blocks.STONE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    var stand = EntityType.ARMOR_STAND.create(level);
                    if (stand != null) {
                        stand.moveTo(origin.getX() + 3.5, origin.getY() + 1, origin.getZ() + 3.5, 0, 0);
                        stand.setNoGravity(true);
                        level.addFreshEntity(stand);
                    }
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(level, origin.getX() + 8.5, origin.getY() + 6, origin.getZ() - 6.5, 0, 25);
                })
                .serverTicks(40)
                .ticks(10)
                .waitUntil("the client has it", ctx -> ctx.level() != null
                        && ctx.level().getBlockState(ORIGIN.get().offset(17, 0, 17)).is(Blocks.STONE) && stand(ctx) != null)
                .step("force fields do what they do on the CPU", VfxSurroundingsScenario::forceFields)
                .step("colliders keep particles out", VfxSurroundingsScenario::colliders)
                .step("a rising one takes them along", VfxSurroundingsScenario::rising)
                .step("entities", VfxSurroundingsScenario::entities)
                .step("rays at them", VfxSurroundingsScenario::rays)
                .step("on what is seen", VfxSurroundingsScenario::playScene)
                .frames(10)
                .step("they are on the blocks there", VfxSurroundingsScenario::onScene)
                .step("rain on what is seen", VfxSurroundingsScenario::playRain)
                .ticks(60)
                .screenshot("rain")
                .step("it stays on top", VfxSurroundingsScenario::rained)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> VfxTest.clean())
                .server("put the player back", sc -> {
                    var origin = ORIGIN.get();
                    sc.level().getEntitiesOfClass(ArmorStand.class, new AABB(origin).inflate(24)).forEach(ArmorStand::discard);
                    for (var pos : BlockPos.betweenClosed(origin.offset(-2, -2, -2), origin.offset(17, 9, 17))) {
                        sc.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    LightSite.release(sc.player());
                });
    }

    private static ArmorStand stand(TestContext ctx) {
        var found = ctx.level().getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(24));
        return found.isEmpty() ? null : found.getFirst();
    }

    /** On top of the middle of the floor. */
    private static Vector3d origin() {
        var origin = ORIGIN.get();
        return new Vector3d(origin.getX() + 8, origin.getY() + 1, origin.getZ() + 8);
    }

    private static VfxGraphs system(VFXGraph graph, float count) {
        return new VfxGraphs(graph).burst(count).capacity(8192).start(SetAttributeBlock.Lifetime.class, 20f);
    }

    private static VFXHost host(Level level, CollisionFeaturesScenario.Rig rig) {
        return new VFXHost() {
            @Override
            public Level level() {
                return level;
            }

            @Override
            public Iterable<? extends IFXObject> objects() {
                return rig.runtime.reachableObjects();
            }
        };
    }

    private static FXObject root(CollisionFeaturesScenario.Rig rig) {
        return (FXObject) rig.runtime.root;
    }

    // ---- force fields ------------------------------------------------------------------------

    private static ForceFieldObject field(ForceFieldConfig.Shape shape, float start, float end, Consumer<ForceFieldConfig> with) {
        var field = new ForceFieldObject();
        field.config.setShape(shape);
        field.config.setStartRange(start);
        field.config.setEndRange(end);
        with.accept(field.config);
        return field;
    }

    private static void forceFields(TestContext ctx) {
        var pull = field(ForceFieldConfig.Shape.Sphere, 1, 5, config -> {
            config.setGravity(NumberFunction.constant(3));
            config.setGravityFocus(0.2f);
            config.setRotationSpeed(NumberFunction.constant(2));
            config.setRotationAttraction(0.5f);
        });
        pull.transform().position(new Vector3f(1, 1, 0));
        var wind = field(ForceFieldConfig.Shape.Box, 0, 2, config -> {
            config.setDirectionX(NumberFunction.constant(1.5));
            // growing over the life
            config.setDirectionY(new Curve(0, 10, 0, 4, "", "", new ECBCurves(0, 0, 1 / 3f, 1 / 3f, 2 / 3f, 2 / 3f, 1, 1)));
            config.setDrag(NumberFunction.constant(1));
        });
        wind.transform().rotation(new Quaternionf().rotationYXZ(0.7f, 0.3f, 0));
        wind.transform().scale(new Vector3f(2, 1, 2));
        var dome = field(ForceFieldConfig.Shape.Hemisphere, 0, 3, config -> {
            config.setGravity(NumberFunction.constant(-2));
            config.setDrag(NumberFunction.constant(2));
            config.setMultiplyDragByParticleSize(false);
        });
        var rig = new CollisionFeaturesScenario.Rig(ctx.level(), new Vector3f((float) origin().x, (float) origin().y, (float) origin().z), pull, wind, dome, new ParticleEmitter());
        rig.tick(1);
        var fields = rig.runtime.objects.values().stream().filter(ForceFieldObject.class::isInstance).map(ForceFieldObject.class::cast).toList();
        for (var space : List.of(VFXSpace.WORLD, VFXSpace.LOCAL)) {
            try (var sim = new VfxSim(graph -> {
                var system = system(graph, 2000).space(space.id()).start(SetAttributeBlock.Size.class, 0.7f)
                        .startBetween(SetAttributeBlock.Position.class, new Vector3f(-4), new Vector3f(4))
                        .startBetween(SetAttributeBlock.Velocity.class, new Vector3f(-3), new Vector3f(3));
                VFXGraph.setInput(system.each(ForceFieldsBlock.class), "multiplier", 0.8f);
            }).in(host(ctx.level(), rig), root(rig).getFxOrigin(new Vector3d())).at(root(rig).fxLocalToWorld(), root(rig).getFxOrigin(new Vector3d()))) {
                sim.run(1);
                var before = sim.particles().stream().collect(Collectors.toMap(p -> (int) p.get("particleId"), p -> p));
                double worst = 0, moved = 0;
                for (var p : sim.run(0.05).particles()) {
                    var was = before.get((int) p.get("particleId"));
                    var velocity = vector(was, "velocity").div(20);
                    var particle = particle(was.get("age") / 20f);
                    var position = vector(was, "position");
                    if (space == VFXSpace.LOCAL) position.mulPosition(root(rig).fxLocalToWorld());
                    for (var field : fields) {
                        field.applyFx(field, position, velocity, 0.7f, 1, particle, 0.8f);
                    }
                    var now = vector(p, "velocity");
                    worst = Math.max(worst, velocity.mul(20).distance(now));
                    moved = Math.max(moved, vector(was, "velocity").distance(now));
                }
                ctx.check(space + ": they change something", moved > 1, "> 1", moved);
                near(ctx, space + ": as on the CPU", 0, worst, 2e-3);
            }
        }
        rig.remove();
    }

    private static Vector3f vector(Particle p, String attribute) {
        return new Vector3f(p.get(attribute, 0), p.get(attribute, 1), p.get(attribute, 2));
    }

    /** One that is only asked how old it is. */
    private static IParticle particle(float t) {
        return (IParticle) Proxy.newProxyInstance(IParticle.class.getClassLoader(), new Class<?>[]{IParticle.class}, (self, method, args) ->
                switch (method.getName()) {
                    case "getT" -> t;
                    case "getMemRandom" -> 0.5f;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    // ---- colliders ---------------------------------------------------------------------------

    private static ColliderObject collider(ColliderConfig.Shape shape, Vector3f position, Consumer<ColliderConfig> with) {
        var collider = new ColliderObject();
        collider.config.setShape(shape);
        with.accept(collider.config);
        collider.transform().position(position);
        return collider;
    }

    private static void colliders(TestContext ctx) {
        var ground = collider(ColliderConfig.Shape.Plane, new Vector3f(), config -> { });
        var box = collider(ColliderConfig.Shape.Box, new Vector3f(-3, 1, 0), config -> config.setSize(new Vector3f(2, 1, 3)));
        box.transform().rotation(new Quaternionf().rotationYXZ(0.5f, 0.2f, 0.4f));
        var ball = collider(ColliderConfig.Shape.Sphere, new Vector3f(0, 1, 0), config -> config.setRadius(1));
        var capsule = collider(ColliderConfig.Shape.Capsule, new Vector3f(3, 1.5f, 0), config -> {
            config.setRadius(0.7f);
            config.setHeight(3);
            config.setDirection(ColliderConfig.Axis.X);
        });
        var trigger = collider(ColliderConfig.Shape.Box, new Vector3f(0, 4, 0), config -> {
            config.setSize(new Vector3f(20, 1, 20));
            config.setTrigger(true);
        });
        var rig = new CollisionFeaturesScenario.Rig(ctx.level(), new Vector3f((float) origin().x, (float) origin().y, (float) origin().z),
                ground, box, ball, capsule, trigger, new ParticleEmitter());
        rig.tick(1);
        var turn = new Quaternionf().rotationYXZ(0.5f, 0.2f, 0.4f).conjugate();
        ToDoubleFunction<Particle> toGround = p -> p.get("position", 1);
        ToDoubleFunction<Particle> toBox = p -> {
            var local = turn.transform(vector(p, "position").sub(-3, 1, 0)).absolute().sub(1, 0.5f, 1.5f);
            return new Vector3f(local).max(new Vector3f()).length() + Math.min(0, Math.max(local.x, Math.max(local.y, local.z)));
        };
        ToDoubleFunction<Particle> toBall = p -> vector(p, "position").sub(0, 1, 0).length() - 1;
        ToDoubleFunction<Particle> toCapsule = p -> {
            var local = vector(p, "position").sub(3, 1.5f, 0);
            local.x -= Math.clamp(local.x, -0.8f, 0.8f);
            return local.length() - 0.7;
        };
        for (float speed : new float[]{0, 150}) {
            try (var sim = new VfxSim(graph -> {
                var system = system(graph, 3000).start(SetAttributeBlock.Size.class, RADIUS * 2).start(SetAttributeBlock.Velocity.class, new Vector3f(0, -speed, 0))
                        .startBetween(SetAttributeBlock.Position.class, new Vector3f(-5, 5, -2), new Vector3f(5, 8, 2));
                VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
                var block = system.each(CollideBodiesBlock.Colliders.class);
                VFXGraph.setInput(block, "bounce", 0.3f);
                VFXGraph.setInput(block, "friction", 0f);
            }).in(host(ctx.level(), rig), root(rig).getFxOrigin(new Vector3d())).at(root(rig).fxLocalToWorld(), root(rig).getFxOrigin(new Vector3d()))) {
                double[] closest = {9, 9, 9, 9};
                for (int i = 0; i < 60; i++) {
                    var particles = sim.run(0.05).particles();
                    int k = 0;
                    for (var to : List.of(toGround, toBox, toBall, toCapsule)) {
                        closest[k] = Math.min(closest[k], min(particles, to));
                        k++;
                    }
                }
                int k = 0;
                for (var name : List.of("the plane", "the box", "the ball", "the capsule")) {
                    // a corner of a box is one to a ball that is taken for a cube
                    double least = closest[k++];
                    // the fast ones are only seen some way before and after they touch
                    double near = speed == 0 ? 0.05 : 0.2;
                    ctx.check(name + " at " + speed + ": none inside, all kinds touched", least > RADIUS - 0.005 && least < RADIUS + near, RADIUS, least);
                }
            }
        }
        rig.remove();
    }

    private static void rising(TestContext ctx) {
        var lift = collider(ColliderConfig.Shape.Box, new Vector3f(0, 0, 0), config -> config.setSize(new Vector3f(20, 1, 20)));
        var rig = new CollisionFeaturesScenario.Rig(ctx.level(), new Vector3f((float) origin().x, (float) origin().y, (float) origin().z), lift, new ParticleEmitter());
        rig.tick(1);
        var moving = rig.runtime.objects.values().stream().filter(ColliderObject.class::isInstance).findFirst().orElseThrow();
        try (var sim = new VfxSim(graph -> {
            var system = system(graph, 100).start(SetAttributeBlock.Size.class, RADIUS * 2)
                    .startBetween(SetAttributeBlock.Position.class, new Vector3f(-3, 1, -3), new Vector3f(3, 2, 3));
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
            VFXGraph.setInput(system.each(CollideBodiesBlock.Colliders.class), "bounce", 0f);
        }).in(host(ctx.level(), rig), root(rig).getFxOrigin(new Vector3d())).at(root(rig).fxLocalToWorld(), root(rig).getFxOrigin(new Vector3d()))) {
            near(ctx, "they lie on it", 0.6, mean(sim.run(2).particles(), p -> p.get("position", 1)), 5e-3);
            for (int i = 1; i <= 20; i++) {
                moving.transform().localPosition(new Vector3f(0, i * 0.1f, 0));
                rig.tick(1);
                sim.run(0.05);
            }
            near(ctx, "and come up with it", 2.6, mean(sim.particles(), p -> p.get("position", 1)), 5e-3);
            near(ctx, "as fast as it is", 2, mean(sim.particles(), p -> p.get("velocity", 1)), 0.02);
        }
        rig.remove();
    }

    // ---- entities ----------------------------------------------------------------------------

    private static void entities(TestContext ctx) {
        var stand = stand(ctx);
        var box = stand.getBoundingBox();
        try (var sim = new VfxSim(graph -> {
            var system = system(graph, 200).start(SetAttributeBlock.Size.class, RADIUS * 2)
                    .startBetween(SetAttributeBlock.Position.class, new Vector3f(-4.7f, 2.5f, -4.7f), new Vector3f(-4.3f, 4, -4.3f));
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
            var block = system.each(CollideBodiesBlock.Entities.class);
            VFXGraph.setInput(block, "bounce", 0f);
            VFXGraph.setOption(block, EntityOptions.WHO, EntityOptions.LIVING);
            var nearest = graph.addNode(NearestEntityNode.class, -300, 0);
            VFXGraph.setOption(nearest, EntityOptions.WHO, EntityOptions.LIVING);
            VFXGraph.setOption(nearest, "space", VFXSpace.WORLD.id());
            store(system, nearest, "center", "scale");
        }).in(ctx.level(), origin())) {
            var particles = sim.run(2).particles();
            near(ctx, "they lie on the armor stand", box.maxY - origin().y + RADIUS, mean(particles, p -> p.get("position", 1)), 5e-3);
            var center = box.getCenter();
            near(ctx, "and know where it is", 0, max(particles, p -> new Vec3(p.get("scale", 0), p.get("scale", 1), p.get("scale", 2)).distanceTo(center)), 0.02);
        }
    }

    private static void rays(TestContext ctx) {
        var stand = stand(ctx);
        var box = stand.getBoundingBox();
        try (var sim = new VfxSim(graph -> {
            var system = system(graph, 2000).startBetween(SetAttributeBlock.Position.class, new Vector3f(-6, 0, -6), new Vector3f(-3, 4, -3));
            var speed = graph.addBlock(system.initialize, SpeedBlock.class);
            VFXGraph.setOption(speed, SpeedBlock.MODE, SpeedBlock.RANDOM);
            VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
            var direction = graph.addNode(GetAttributeNode.class, -600, 0);
            VFXGraph.setOption(direction, AttributeOption.ATTRIBUTE, "velocity");
            var ray = graph.addNode(RaycastBodiesNode.Entities.class, -300, 0);
            VFXGraph.setOption(ray, EntityOptions.WHO, EntityOptions.LIVING);
            VFXGraph.setInput(ray, "distance", 5f);
            graph.connect(direction, GetAttributeNode.VALUE, ray, "direction");
            store(system, ray, "point", "scale");
            store(system, ray, "normal", "angle");
            store(system, ray, "away", "size");
        }).in(ctx.level(), origin())) {
            int hits = 0, wrong = 0;
            for (var p : sim.run(0.1).particles()) {
                var from = new Vec3(p.get("position", 0), p.get("position", 1), p.get("position", 2)).add(origin().x, origin().y, origin().z);
                if (box.inflate(0.01).contains(from)) continue;
                var way = new Vec3(p.get("velocity", 0), p.get("velocity", 1), p.get("velocity", 2)).normalize();
                var hit = box.clip(from, from.add(way.scale(5)));
                double expected = hit.map(at -> at.distanceTo(from)).orElse(5.0);
                if (hit.isPresent()) hits++;
                var normal = new Vec3(p.get("angle", 0), p.get("angle", 1), p.get("angle", 2));
                if (Math.abs(p.get("size") - expected) > 0.01 || hit.isPresent() && normal.dot(way) >= 0) wrong++;
            }
            ctx.log(hits + " rays hit the armor stand, " + wrong + " are wrong");
            ctx.check("some hit it", hits > 40, "> 40", hits);
            ctx.check("where it is", wrong <= hits / 50, "none", wrong);
        }

        var ball = collider(ColliderConfig.Shape.Sphere, new Vector3f(0, 2, 0), config -> config.setRadius(1));
        var rig = new CollisionFeaturesScenario.Rig(ctx.level(), new Vector3f((float) origin().x, (float) origin().y, (float) origin().z), ball, new ParticleEmitter());
        rig.tick(1);
        try (var sim = new VfxSim(graph -> {
            var system = system(graph, 1).start(SetAttributeBlock.Position.class, new Vector3f(0, 6, 0));
            VFXGraph.setOption(system.update, UpdateContext.MOVE, false);
            var ray = graph.addNode(RaycastBodiesNode.Colliders.class, -300, 0);
            store(system, ray, "away", "size");
        }).in(host(ctx.level(), rig), root(rig).getFxOrigin(new Vector3d())).at(root(rig).fxLocalToWorld(), root(rig).getFxOrigin(new Vector3d()))) {
            near(ctx, "down to the collider", 3, sim.run(0.1).particles().getFirst().get("size"), 1e-3);
        }
        rig.remove();
    }

    private static void store(VfxGraphs system, NodeModel from, String port, String attribute) {
        var block = system.each(SetAttributeBlock.Any.class);
        VFXGraph.setOption(block, AttributeOption.ATTRIBUTE, attribute);
        system.graph.connect(from, port, block, "value");
    }

    // ---- the picture -------------------------------------------------------------------------

    private static VFXEmitter play(TestContext ctx, String name, Consumer<VFXGraph> build) {
        VfxTest.stop();
        return VfxTest.playing(VfxTest.play(ctx, ORIGIN.get().offset(8, 1, 8), VfxTest.emitter(VfxTest.graph(name, build))));
    }

    private static void playScene(TestContext ctx) {
        ctx.put("eye", Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        ctx.put("emitter", play(ctx, "scene", graph -> {
            var system = system(graph, 4000).space(VFXSpace.WORLD.id()).start(SetAttributeBlock.Size.class, 0.02f);
            graph.addBlock(system.initialize, PositionSceneBlock.class);
            var get = graph.addNode(GetAttributeNode.class, -300, 0);
            VFXGraph.setOption(get, AttributeOption.ATTRIBUTE, "direction");
            store(system, get, GetAttributeNode.VALUE, "angle");
        }));
    }

    private static void onScene(TestContext ctx) {
        var instance = ctx.<VFXEmitter>get("emitter").instance();
        ctx.require("it runs", instance != null && !instance.systems().isEmpty());
        var particles = particles(instance, 0);
        var origin = instance.latestPose().origin();
        Vec3 eye = ctx.get("eye");
        int off = 0, turned = 0, compared = 0;
        var example = "";
        for (var p : particles) {
            var at = new Vec3(origin.x + p.get("position", 0), origin.y + p.get("position", 1), origin.z + p.get("position", 2));
            var way = at.subtract(eye);
            var hit = ctx.level().clip(new ClipContext(eye, eye.add(way.scale(1.2)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS) continue;
            compared++;
            // seen flat a pixel is long
            double error = Math.abs(hit.getLocation().subtract(at).dot(new Vec3(hit.getDirection().step())));
            if (error > 0.02) {
                off++;
                example = at + ", block at " + hit.getLocation();
            } else if (hit.getDirection().step().dot(vector(p, "angle")) < 0.95f) {
                turned++;
            }
        }
        ctx.log(particles.size() + " on the picture, " + compared + " on blocks, " + off + " off, " + turned + " turned; " + example);
        ctx.check("many", compared > 1000, "> 1000", compared);
        // the armor stand is there too, and edges have no side
        ctx.check("where the blocks are", off < compared * 0.03, "none", off + ", " + example);
        ctx.check("facing as they do", turned < compared * 0.05, "none", turned);
    }

    private static void playRain(TestContext ctx) {
        ctx.put("emitter", play(ctx, "rain", graph -> {
            var system = system(graph, 3000).space(VFXSpace.WORLD.id()).start(SetAttributeBlock.Size.class, RADIUS * 2)
                    .start(SetAttributeBlock.Color.class, new HDRColor(new org.joml.Vector4f(0.2f, 0.6f, 1, 1), 1))
                    .startBetween(SetAttributeBlock.Position.class, new Vector3f(-3, 1, -5), new Vector3f(3, 4, 4));
            VFXGraph.setInput(system.each(GravityBlock.class), "force", new Vector3f(0, -10, 0));
            var block = system.each(CollideSceneBlock.class);
            VFXGraph.setInput(block, "bounce", 0.2f);
            VFXGraph.setInput(block, "friction", 0.3f);
        }));
    }

    private static void rained(TestContext ctx) {
        var instance = ctx.<VFXEmitter>get("emitter").instance();
        var particles = particles(instance, 0);
        ctx.check("all are there", particles.size() == 3000, 3000, particles.size());
        double ground = origin().y - instance.latestPose().origin().y + RADIUS;
        // where the picture has an edge, one may slip past it
        long low = particles.stream().filter(p -> p.get("position", 1) < ground - 0.03).count();
        long high = particles.stream().filter(p -> p.get("position", 1) > ground + 0.06).count();
        ctx.log("lying on the ground: " + (3000 - low - high) + ", below it " + low + ", above it " + high);
        ctx.check("on the ground", low < 10 && high < 10, "nearly all", low + " below, " + high + " above");
    }
}
