package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityForm;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource.Whose;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshSurfaceData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.Sampling;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshInfoNode;
import com.lowdragmc.photon.client.vfx.graph.operator.MeshPointNode;
import com.lowdragmc.photon.client.vfx.runtime.VFXHost;
import com.lowdragmc.photon.uitest.VfxSim.Particle;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Intersectiond;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;

import static com.lowdragmc.photon.uitest.VfxSim.max;

/** Particles on creatures, against what those are drawn with and their textures. */
@LDLRegisterClient(name = "vfx_entity_models", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxEntityModelsScenario implements UIScenario {
    private static final Vector3d ORIGIN = new Vector3d(1000.5, 80, -2000.25);
    private static final Matrix4f TURNED = new Matrix4f().translate(3, 1, -2).rotateY(0.7f).rotateX(0.3f).scale(2, 2, 2);

    @Override
    public void define(ScenarioBuilder s) {
        s.step("on a zombie", VfxEntityModelsScenario::onZombie)
                .step("its colours", VfxEntityModelsScenario::colours)
                .step("texel by texel", VfxEntityModelsScenario::texels)
                .step("clothes on the very same faces", VfxEntityModelsScenario::clothes)
                .step("how much there is", VfxEntityModelsScenario::counts)
                .step("following it", VfxEntityModelsScenario::following)
                .step("what it wears", VfxEntityModelsScenario::wears)
                .step("whose", VfxEntityModelsScenario::whose)
                .step("nobody", VfxEntityModelsScenario::nobody)
                .step("many kinds", VfxEntityModelsScenario::kinds)
                .step("blocks and items have colours as well", VfxEntityModelsScenario::blocks)
                .step("instead of it", VfxEntityModelsScenario::hides)
                .ticks(6)
                .step("until the effect is over", ctx -> {
                    var pig = ctx.<Entity>get("hidden");
                    ctx.check("it is drawn again", ctx.mc().getEntityRenderDispatcher().shouldRender(pig, everything(), pig.getX(), pig.getY(), pig.getZ()));
                })
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
        settings(s);
    }

    private static void near(TestContext ctx, String what, double expected, double got, double within) {
        ctx.check(what, Math.abs(expected - got) <= within, expected, got);
    }

    private static <E extends Entity> E create(TestContext ctx, EntityType<E> type, double x, double y, double z, float turned) {
        var entity = type.create(ctx.level());
        if (entity == null) throw new IllegalStateException("No " + type);
        entity.moveTo(ORIGIN.x + x, ORIGIN.y + y, ORIGIN.z + z, turned, 0);
        if (entity instanceof LivingEntity living) {
            living.yBodyRot = living.yBodyRotO = turned;
            living.yHeadRot = living.yHeadRotO = turned;
        }
        return entity;
    }

    static VFXHost host(Level level, @Nullable Entity owner) {
        return new VFXHost() {
            @Override
            public Level level() {
                return level;
            }

            @Override
            public Entity owner() {
                return owner;
            }
        };
    }

    /** Places in {@code position}, uvs and colours in custom data, the normal in {@code scale}. */
    private static VfxSim sim(TestContext ctx, IModelSource source, @Nullable Entity owner, VFXSpace space, boolean everyStep) {
        var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(4096).burst(2000).start(SetAttributeBlock.Lifetime.class, 1000f);
            system.space(space.id());
            if (everyStep) {
                var block = system.each(PositionMeshBlock.class);
                system.graph.expose("shape", VFXTypes.MESH, new MeshValue(source), block, "mesh");
                return;
            }
            var node = system.graph.addNode(MeshPointNode.class, -300, 0);
            system.graph.expose("shape", VFXTypes.MESH, new MeshValue(source), node, "mesh");
            system.store(node, "position", "position");
            system.store(node, "uv", "customData0");
            system.store(node, "color", "customData1");
            system.store(node, "normal", "scale");
            system.store(node, "found", "customData2");
        }).in(host(ctx.level(), owner), ORIGIN);
        // the very source: a value of the graph is what is saved of it
        sim.instance.set("shape", source);
        return sim;
    }

    private static Vector3f place(Particle p) {
        return new Vector3f(p.get("position", 0), p.get("position", 1), p.get("position", 2));
    }

    /** How far the farthest of them is from what the entity is drawn with; places count from {@link #ORIGIN}. */
    private static double off(List<Particle> particles, EntityForm form, Matrix4f toWorld) {
        var from = new Vector3f().set(form.place().sub(ORIGIN, new Vector3d()));
        var faces = faces(form);
        return max(particles, p -> {
            var at = toWorld.transformPosition(place(p)).sub(from);
            double nearest = Double.MAX_VALUE;
            for (var face : faces) nearest = Math.min(nearest, distance(at, face));
            return nearest;
        });
    }

    private static Vector3f[][] faces(EntityForm form) {
        var mesh = form.mesh();
        var faces = new Vector3f[mesh.triangleCount()][3];
        for (int i = 0; i < mesh.indices().length; i++) {
            int at = PhotonMesh.geometryOffset(mesh.indices()[i]);
            faces[i / 3][i % 3] = new Vector3f(form.geometry()[at], form.geometry()[at + 1], form.geometry()[at + 2]);
        }
        return faces;
    }

    private static double distance(Vector3f p, Vector3f[] face) {
        var nearest = new Vector3d();
        Intersectiond.findClosestPointOnTriangle(new Vector3d(face[0]), new Vector3d(face[1]), new Vector3d(face[2]), new Vector3d(p), nearest);
        return nearest.distance(p.x, p.y, p.z);
    }

    private static void onZombie(TestContext ctx) {
        var zombie = create(ctx, EntityType.ZOMBIE, 2, 1, -3, 40);
        var source = new EntityModelSource(zombie);
        try (var sim = sim(ctx, source, null, VFXSpace.LOCAL, false)) {
            var particles = sim.run(0.05).particles();
            var form = EntityForm.of(zombie, true);
            ctx.check("one body", form.textures().size() == 1, 1, form.textures());
            near(ctx, "all on it", 0, off(particles, form, new Matrix4f()), 1e-4);
            var head = particles.stream().filter(p -> p.get("position", 1) > 1 + 1.5).count();
            ctx.check("and all over it, on the head " + head, head > 200 && head < 1000);
            near(ctx, "its height", 1 + 2, max(particles, p -> p.get("position", 1)), 0.08);
            near(ctx, "normals", 1, particles.stream().mapToDouble(p -> new Vector3f(p.get("scale", 0), p.get("scale", 1), p.get("scale", 2)).length()).average().orElse(0), 1e-3);
        }
        for (var space : VFXSpace.values()) {
            try (var sim = sim(ctx, source, null, space, true).at(TURNED, ORIGIN)) {
                near(ctx, "from an effect that is turned, " + space, 0,
                        off(sim.run(0.1).particles(), EntityForm.of(zombie, true), space == VFXSpace.LOCAL ? TURNED : new Matrix4f()), 1e-3);
            }
        }
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(4096).burst(500).start(SetAttributeBlock.Lifetime.class, 1000f);
            var block = graph.addBlock(system.initialize, PositionMeshBlock.class);
            VFXGraph.setOption(block, PositionMeshBlock.SPACE, VFXSpace.WORLD.id());
            VFXGraph.setInput(block, "mesh", new MeshValue(new EntityModelSource(Whose.Owner, 16, EntityType.PIG)));
        }).in(host(ctx.level(), zombie), ORIGIN).at(TURNED, ORIGIN)) {
            near(ctx, "in the coordinates of the world", 0, off(sim.run(0.1).particles(), EntityForm.of(zombie, true), TURNED), 1e-3);
        }
        zombie.setInvisible(true);
        try (var sim = sim(ctx, new EntityModelSource(zombie).setLayers(false), null, VFXSpace.LOCAL, false)) {
            ctx.check("one nobody sees", sim.run(0.05).particles().stream().allMatch(p -> p.get("customData2") == 1)
                    && zombie.isInvisible());
        }
    }

    private static void colours(TestContext ctx) {
        var zombie = create(ctx, EntityType.ZOMBIE, 0, 0, 0, 0);
        try (var sim = sim(ctx, new EntityModelSource(zombie), null, VFXSpace.LOCAL, false);
             var skin = image("minecraft:textures/entity/zombie/zombie.png")) {
            var particles = sim.run(0.05).particles();
            near(ctx, "as on its texture", 0, max(particles, p -> off(p, skin)), 0.005);
            // most of what is around the head and the body is
            ctx.check("none where it is see-through", particles.stream().filter(p -> p.get("customData1", 3) < 0.1).count() < 3);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void clothes(TestContext ctx) {
        var villager = create(ctx, EntityType.VILLAGER, 0, 0, 0, 0);
        // the hat of this one is not drawn with the clothes of where it is from
        villager.setVillagerData(new VillagerData(VillagerType.DESERT, VillagerProfession.FARMER, 3));
        var form = EntityForm.of(villager, true);
        texelSizes(ctx, villager);
        ctx.check("less on the hat than on the rest", form.textures().stream().map(List::size).sorted().toList().equals(List.of(3, 4)), List.of(3, 4), form.textures());
        int vertices = EntityForm.of(villager, false).mesh().vertexCount();
        ctx.check("no face twice", form.mesh().vertexCount() == vertices, vertices, form.mesh().vertexCount());
        villager.tickCount++;
        ctx.check("the same mesh in another pose", form.mesh() == EntityForm.of(villager, true).mesh());
        var images = new HashMap<ResourceLocation, NativeImage>();
        try (var sim = sim(ctx, new EntityModelSource(villager), null, VFXSpace.LOCAL, false)) {
            for (var layers : form.textures()) for (var layer : layers) images.put(layer.texture(), image(layer.texture().toString()));
            var particles = sim.run(0.05).particles();
            near(ctx, "one colour over the other", 0, max(particles, p -> form.textures().stream().mapToDouble(layers -> {
                var color = new Vector4f();
                for (var layer : layers) {
                    var image = images.get(layer.texture());
                    float u = p.get("customData0", 0) * image.getWidth(), v = p.get("customData0", 1) * image.getHeight();
                    if (Math.abs(u - Math.rint(u)) < 1e-3 || Math.abs(v - Math.rint(v)) < 1e-3) return 0;
                    int texel = image.getPixelRGBA((int) u, (int) v);
                    float alpha = (texel >>> 24) / 255f;
                    color.lerp(new Vector4f((texel & 255) / 255f, (texel >> 8 & 255) / 255f, (texel >> 16 & 255) / 255f, 1), alpha);
                }
                return Math.max(Math.abs(color.x - p.get("customData1", 0)), Math.max(Math.abs(color.y - p.get("customData1", 1)), Math.abs(color.z - p.get("customData1", 2))));
            }).min().orElse(1)), 0.01);
            ctx.check("of all of them", particles.stream().map(p -> Math.round(p.get("customData1", 0) * 255) << 16 | Math.round(p.get("customData1", 1) * 255) << 8
                    | Math.round(p.get("customData1", 2) * 255)).distinct().count() > 40);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            images.values().forEach(NativeImage::close);
        }
    }

    /** The robe is wider than its texture and not as much higher. */
    private static void texelSizes(TestContext ctx, Entity villager) {
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(4096).burst(2000).start(SetAttributeBlock.Lifetime.class, 1000f);
            var block = graph.addBlock(system.initialize, PositionMeshBlock.class);
            system.graph.expose("shape", VFXTypes.MESH, MeshValue.defaultValue(), block, "mesh");
            VFXGraph.setOption(block, PositionMeshBlock.LIE, true);
            VFXGraph.setOption(block, PositionMeshBlock.SPACE, VFXSpace.LOCAL.id());
        }).in(host(ctx.level(), null), ORIGIN)) {
            sim.instance.set("shape", new EntityModelSource(villager));
            var sizes = sim.run(0.05).particles().stream().map(p -> "%.2f %.2f".formatted(p.get("size") * 16, p.get("size") * p.get("scale", 1) * 16)).collect(Collectors.toSet());
            // of the head, and of the front and the side of the robe
            ctx.check("texels wider than high and the other way round", sizes.containsAll(List.of("0.94 0.94", "1.05 0.98", "1.09 0.98")), List.of("0.94 0.94", "1.05 0.98", "1.09 0.98"), sizes);
        }
    }

    private static void texels(TestContext ctx) {
        var zombie = create(ctx, EntityType.ZOMBIE, 0, 0, 0, 0);
        var source = new EntityModelSource(zombie);
        try (var sim = new VfxSim(graph -> {
            var system = new VfxGraphs(graph).capacity(8192).start(SetAttributeBlock.Lifetime.class, 1000f);
            var info = graph.addNode(MeshInfoNode.class, -300, 200);
            system.graph.expose("shape", VFXTypes.MESH, MeshValue.defaultValue(), info, "mesh");
            graph.connect(info, "texels", graph.addBlock(system.spawn, SpawnBurstBlock.class), "count");
            var block = graph.addBlock(system.initialize, PositionMeshBlock.class);
            graph.read("shape", block, "mesh");
            VFXGraph.setOption(block, PositionMeshBlock.PLACE, MeshSurfaceData.TEXEL);
            VFXGraph.setOption(block, Sampling.OPTION, Sampling.SEQUENCE);
            VFXGraph.setOption(block, PositionMeshBlock.COLOR, true);
            VFXGraph.setOption(block, PositionMeshBlock.LIE, true);
            VFXGraph.setOption(block, PositionMeshBlock.SPACE, VFXSpace.LOCAL.id());
            var node = system.graph.addNode(MeshPointNode.class, -300, 0);
            VFXGraph.setOption(node, MeshPointNode.PLACE, MeshSurfaceData.TEXEL);
            graph.read("shape", node, "mesh");
            system.store(node, "uv", "customData0");
            system.store(node, "color", "customData1");
            system.store(node, "position", "customData2");
            system.store(node, "normal", "customData3");
        }).in(host(ctx.level(), null), ORIGIN); var skin = image("minecraft:textures/entity/zombie/zombie.png")) {
            sim.instance.set("shape", source);
            var particles = sim.run(0.05).particles();
            var form = EntityForm.of(zombie, true);
            int wanted = 0;
            double area = 0;
            for (int quad = 0; quad < form.mesh().vertexCount(); quad += 4) {
                int x0 = 99, y0 = 99, x1 = 0, y1 = 0;
                for (int v = quad; v < quad + 4; v++) {
                    int at = PhotonMesh.attributeOffset(v);
                    int x = Math.round(form.mesh().attributes()[at] * skin.getWidth()), y = Math.round(form.mesh().attributes()[at + 1] * skin.getHeight());
                    x0 = Math.min(x0, x);
                    x1 = Math.max(x1, x);
                    y0 = Math.min(y0, y);
                    y1 = Math.max(y1, y);
                }
                for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) if ((skin.getPixelRGBA(x, y) >>> 24) > 25) wanted++;
            }
            ctx.check("one for each that is seen", particles.size() == wanted, wanted, particles.size());
            near(ctx, "in the middle of it", 0, max(particles, p -> Math.abs(p.get("customData0", 0) * 64 % 1 - 0.5) + Math.abs(p.get("customData0", 1) * 64 % 1 - 0.5)), 1e-3);
            near(ctx, "of its colour", 0, max(particles, p -> off(p, skin)), 0.005);
            near(ctx, "which the particle takes", 0, max(particles, p -> Math.abs(p.get("customData1", 0) - p.get("color", 0))), 1e-6);
            near(ctx, "on the body", 0, off(particles, form, new Matrix4f()), 1e-4);
            near(ctx, "where the node says", 0, max(particles, p -> Math.abs(p.get("customData2", 1) - p.get("position", 1))), 1e-6);
            near(ctx, "as large as one", 1 / 16.0, particles.stream().mapToDouble(p -> p.get("size")).average().orElse(0), 0.003);
            near(ctx, "lying on it", 1, particles.stream().mapToDouble(p -> new Vector3f(0, 0, 1).rotate(new Quaternionf(p.get("orientation", 0),
                    p.get("orientation", 1), p.get("orientation", 2), p.get("orientation", 3))).dot(p.get("customData3", 0), p.get("customData3", 1), p.get("customData3", 2))).min().orElse(0), 1e-3);
            var places = particles.stream().map(p -> "%.3f %.3f %.3f".formatted(p.get("position", 0), p.get("position", 1), p.get("position", 2))).distinct().count();
            ctx.check("each at a place of its own", places > wanted * 0.97, wanted, places);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void counts(TestContext ctx) {
        for (var source : List.of(new ObjModelSource(ResourceLocation.parse("photon:models/cube.obj")), new JsonModelSource(ResourceLocation.parse("minecraft:block/stone")))) {
            try (var sim = new VfxSim(graph -> {
                var system = new VfxGraphs(graph).burst(1).start(SetAttributeBlock.Lifetime.class, 1000f);
                var info = graph.addNode(MeshInfoNode.class, -300, 0);
                VFXGraph.setInput(info, "mesh", new MeshValue(source));
                system.store(info, "texels", "customData0");
                system.store(info, "faces", "customData1");
                system.store(info, "area", "customData2");
            })) {
                var particle = sim.run(0.05).particles().getFirst();
                near(ctx, source.name() + ": texels", source.hasAtlasUV() ? 6 * 16 * 16 : 0, particle.get("customData0"), 0);
                near(ctx, "faces", 12, particle.get("customData1"), 0);
                near(ctx, "area", 6, particle.get("customData2"), 1e-3);
            }
        }
    }

    private static Frustum everything() {
        return new Frustum(new Matrix4f(), new Matrix4f()) {
            @Override
            public boolean isVisible(AABB box) {
                return true;
            }
        };
    }

    private static void hides(TestContext ctx) {
        var pig = create(ctx, EntityType.PIG, 0, 0, 0, 0);
        // Sodium does not draw what is in a section nobody sees
        pig.setPos(ctx.requirePlayer().position());
        ctx.put("hidden", pig);
        var dispatcher = ctx.mc().getEntityRenderDispatcher();
        ctx.check("it is drawn", dispatcher.shouldRender(pig, everything(), pig.getX(), pig.getY(), pig.getZ()));
        try (var sim = sim(ctx, new EntityModelSource(pig).setHides(true), null, VFXSpace.LOCAL, false)) {
            ctx.check("the particles have its form", sim.run(0.05).particles().stream().allMatch(p -> p.get("customData2") == 1));
            ctx.check("and it is not drawn", !dispatcher.shouldRender(pig, everything(), pig.getX(), pig.getY(), pig.getZ()));
        }
        var other = create(ctx, EntityType.PIG, 0, 0, 0, 0);
        other.setPos(pig.position());
        var place = new Vector3d(0, 0, 0);
        var source = new EntityModelSource(other).setHides(true).setHidesFor(0.5f);
        source.find(ctx.level(), null, place, 0.5);
        ctx.check("its time to be hidden is over", dispatcher.shouldRender(other, everything(), other.getX(), other.getY(), other.getZ()));
        ((EntityModelSource) source.copy()).find(ctx.level(), null, place, 0.4);
        ctx.check("before that it is hidden", !dispatcher.shouldRender(other, everything(), other.getX(), other.getY(), other.getZ()));
    }

    private static NativeImage image(String location) throws IOException {
        try (var in = Minecraft.getInstance().getResourceManager().open(ResourceLocation.parse(location))) {
            return NativeImage.read(in);
        }
    }

    private static double off(Particle p, NativeImage image) {
        float u = p.get("customData0", 0) * image.getWidth(), v = p.get("customData0", 1) * image.getHeight();
        // too close to the next texel to say which
        if (Math.abs(u - Math.rint(u)) < 1e-3 || Math.abs(v - Math.rint(v)) < 1e-3) return 0;
        int texel = image.getPixelRGBA((int) u, (int) v);
        double off = 0;
        for (int c = 0; c < 4; c++) off = Math.max(off, Math.abs((texel >> c * 8 & 255) / 255.0 - p.get("customData1", c)));
        return off;
    }

    private static void following(TestContext ctx) {
        var zombie = create(ctx, EntityType.ZOMBIE, 0, 0, 0, 0);
        try (var sim = sim(ctx, new EntityModelSource(zombie), null, VFXSpace.WORLD, true)) {
            sim.run(0.1);
            for (int i = 1; i < 4; i++) {
                zombie.moveTo(ORIGIN.x + i, ORIGIN.y, ORIGIN.z - i, 50 * i, 0);
                zombie.yBodyRot = zombie.yBodyRotO = 50 * i;
                zombie.tickCount++;
                near(ctx, "wherever it goes " + i, 0, off(sim.run(0.05).particles(), EntityForm.of(zombie, true), new Matrix4f()), 1e-4);
            }
            near(ctx, "which is there", 3, sim.particles().stream().mapToDouble(p -> p.get("position", 0)).average().orElse(0), 0.2);
            zombie.setRemoved(Entity.RemovalReason.DISCARDED);
            zombie.setPos(0, 0, 0);
            zombie.tickCount++;
            near(ctx, "once it is gone, where it was", 3, sim.run(0.05).particles().stream().mapToDouble(p -> p.get("position", 0)).average().orElse(0), 0.2);
        }
    }

    private static void wears(TestContext ctx) {
        var zombie = create(ctx, EntityType.ZOMBIE, 0, 0, 0, 0);
        try (var sim = sim(ctx, new EntityModelSource(zombie), null, VFXSpace.LOCAL, true);
             var bare = sim(ctx, new EntityModelSource(zombie).setLayers(false), null, VFXSpace.LOCAL, true)) {
            sim.run(0.05);
            int before = EntityForm.of(zombie, true).mesh().vertexCount();
            zombie.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            var enchanted = new ItemStack(Items.LEATHER_HELMET);
            enchanted.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            zombie.setItemSlot(EquipmentSlot.HEAD, enchanted);
            zombie.tickCount++;
            near(ctx, "put on while the effect runs", 0, off(sim.run(0.05).particles(), EntityForm.of(zombie, true), new Matrix4f()), 1e-4);
            var form = EntityForm.of(zombie, true);
            ctx.check("each with its texture", form.textures().size() >= 4 && form.mesh().vertexCount() > before
                    && form.mesh().submeshCount() == form.textures().size(), "body, armor, sword", form.textures());
            ctx.check("no shine", form.textures().stream().flatMap(List::stream).noneMatch(layer -> layer.texture().getPath().contains("glint")), "none", form.textures());
            ctx.check("the body is the first", form.textures().getFirst().getFirst().texture().getPath().contains("zombie"), "zombie", form.textures());
            var body = EntityForm.of(zombie, false);
            ctx.check("the body alone", body.textures().size() == 1 && body.mesh().vertexCount() == before, before, body.mesh().vertexCount());
            near(ctx, "and particles on that", 0, off(bare.run(0.05).particles(), body, new Matrix4f()), 1e-4);
            zombie.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            zombie.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            zombie.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            zombie.tickCount++;
            near(ctx, "taken off again", 0, off(sim.run(0.05).particles(), EntityForm.of(zombie, false), new Matrix4f()), 1e-4);
        }
    }

    /** Only those that matter are shown. */
    private static void settings(ScenarioBuilder s) {
        var source = new EntityModelSource(Whose.Owner, 16, EntityType.PLAYER);
        var group = new ConfiguratorGroup("");
        s.openModularUI("the settings", ctx -> {
                    source.buildConfigurator(group);
                    return new ModularUI(UI.of(group));
                })
                .awaitModularUI()
                .step("of the owner, who stays", ctx -> hidden(ctx, group, "range", "hidesAfter", "hidesFor"))
                .step("not any more", ctx -> {
                    source.setHides(true);
                    group.getConfigurators().getFirst().notifyChanges();
                }).frames(2)
                .step("two more", ctx -> hidden(ctx, group, "range"))
                .teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    private static void hidden(TestContext ctx, ConfiguratorGroup group, String... expected) {
        var hidden = group.getConfigurators().stream().filter(row -> !row.isDisplayed()).map(row -> row.getSourceField().getName()).toList();
        ctx.check("not shown", hidden.equals(List.of(expected)), List.of(expected), hidden);
    }

    private static void whose(TestContext ctx) {
        var level = (ClientLevel) ctx.level();
        var pig = create(ctx, EntityType.PIG, 2, 0, 0, 0);
        var arrow = create(ctx, EntityType.ARROW, 1, 0, 0, 0);
        var cow = create(ctx, EntityType.COW, 5, 0, 0, 0);
        var there = List.of(pig, arrow, cow);
        there.forEach(level::addEntity);
        try {
            record Case(String what, Whose whose, float range, @Nullable Entity owner, @Nullable Entity wanted) {
            }
            for (var each : List.of(new Case("the owner", Whose.Owner, 16, cow, cow), new Case("the nearest creature", Whose.Living, 16, null, pig),
                    new Case("but not oneself", Whose.Living, 16, pig, cow), new Case("the nearest of all", Whose.All, 16, null, arrow),
                    new Case("not too far", Whose.Living, 1, null, null), new Case("no player around", Whose.Players, 16, null, null))) {
                var source = new EntityModelSource(each.whose, each.range, EntityType.PIG).setStandIn(false);
                var form = source.find(level, each.owner, ORIGIN, 0);
                ctx.check(each.what, form == (each.wanted == null ? null : EntityForm.of(each.wanted, true)));
                try (var sim = sim(ctx, source, each.owner, VFXSpace.LOCAL, false)) {
                    var particles = sim.run(0.05).particles();
                    ctx.check(each.what + ": found", particles.stream().allMatch(p -> (p.get("customData2") == 1) == (each.wanted != null)));
                    if (form != null) near(ctx, each.what + ": on it", 0, off(particles, form, new Matrix4f()), 1e-4);
                }
            }
        } finally {
            there.forEach(entity -> level.removeEntity(entity.getId(), Entity.RemovalReason.DISCARDED));
        }
    }

    private static void nobody(TestContext ctx) {
        for (boolean standIn : new boolean[]{true, false}) {
            var source = new EntityModelSource(Whose.Owner, 16, EntityType.CREEPER).setStandIn(standIn);
            try (var sim = new VfxSim(graph -> {
                var system = new VfxGraphs(graph).capacity(4096).burst(500).start(SetAttributeBlock.Lifetime.class, 1000f);
                VFXGraph.setInput(graph.addBlock(system.initialize, PositionMeshBlock.class), "mesh", new MeshValue(source));
            }).in(host(ctx.level(), null), ORIGIN).at(TURNED, ORIGIN)) {
                var particles = sim.run(0.05).particles();
                if (standIn) {
                    var figure = source.figure();
                    near(ctx, "one that stands for it where the effect is", 0, figure == null ? 9 : off(particles, figure,
                            new Matrix4f().translation(new Vector3f().set(new Vector3d(figure.place()).sub(ORIGIN)))), 1e-4);
                    ctx.check("all of it", particles.size() == 500, 500, particles.size());
                } else {
                    ctx.check("no particles without anyone", particles.isEmpty(), 0, particles.size());
                }
            }
        }
        var saved = MeshValue.CODEC.encodeStart(NbtOps.INSTANCE, new MeshValue(
                new EntityModelSource(Whose.Players, 7, EntityType.CREEPER).setLayers(false).setStandIn(false))).getOrThrow();
        ctx.check("saved and read again", new EntityModelSource(Whose.Players, 7, EntityType.CREEPER).setLayers(false).setStandIn(false)
                .equals(MeshValue.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow().source()));
    }

    private static void kinds(TestContext ctx) {
        for (var type : List.of(EntityType.PLAYER, EntityType.SHEEP, EntityType.ENDER_DRAGON, EntityType.HORSE, EntityType.SLIME, EntityType.GHAST,
                EntityType.WITHER, EntityType.BOAT, EntityType.MINECART, EntityType.ALLAY, EntityType.WARDEN, EntityType.ARMOR_STAND)) {
            var form = EntityForm.figure(type, true);
            ctx.check(EntityType.getKey(type).getPath() + " has a form", form != null && !form.mesh().isEmpty(), "faces",
                    form == null ? "none" : form.mesh().triangleCount() + " of " + form.textures());
            var source = new EntityModelSource(Whose.Nobody, 0, type);
            try (var sim = sim(ctx, source, null, VFXSpace.LOCAL, false)) {
                var particles = sim.run(0.05).particles();
                long seen = particles.stream().filter(p -> p.get("customData1", 3) > 0.1).count();
                ctx.check("and colours " + seen, particles.size() == 2000 && seen > 1950, "all of 2000", seen);
            }
        }
        for (var type : List.of(EntityType.LIGHTNING_BOLT, EntityType.MARKER, EntityType.AREA_EFFECT_CLOUD)) {
            var form = EntityForm.figure(type, true);
            ctx.check(EntityType.getKey(type).getPath() + " has none", form != null && form.mesh().isEmpty());
        }
    }

    private static void blocks(TestContext ctx) {
        try (var sim = sim(ctx, new JsonModelSource(ResourceLocation.parse("minecraft:block/oak_leaves")), null, VFXSpace.LOCAL, false)) {
            var particles = sim.run(0.05).particles();
            ctx.check("leaves have holes", particles.stream().allMatch(p -> p.get("customData1", 3) > 0.1));
            var colours = particles.stream().map(p -> List.of(p.get("customData1", 0), p.get("customData1", 1), p.get("customData1", 2))).distinct().count();
            ctx.check("and are of many colours", colours > 3 && colours < 60, "a few", colours);
        }
    }
}
