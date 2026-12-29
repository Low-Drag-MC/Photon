package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.editor.resource.FilePath;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.OwnTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.ShaderGraphMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.export.KilaGraphExport;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.AnimatedEntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BlocksModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BrokenModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityForm;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.EntityModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MeshFracture;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.TextureLayer;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import java.util.function.Function;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.shadergraph.runtime.ShaderGraphRuntime;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.graph.block.PositionPieceBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.gui.editor.resource.ShaderGraphResource;
import com.mojang.blaze3d.platform.GlStateManager;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;

import static org.lwjgl.opengl.GL33C.*;

/** What is on a model by itself, for materials that show that: put into one texture, and drawn. */
@LDLRegisterClient(name = "vfx_model_texture", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxModelTextureScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    private static final IModelSource ZOMBIE = new EntityModelSource(EntityModelSource.Whose.Nobody, 0, EntityType.ZOMBIE);
    private static final ResourceLocation SKIN = ResourceLocation.parse("textures/entity/zombie/zombie.png");

    private static final Set<File> FILES = new HashSet<>();

    private record Pixels(int width, int height, ByteBuffer data) {
        private static Pixels of(int id) {
            int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
            GlStateManager._bindTexture(id);
            int width = glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH), height = glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT);
            var data = BufferUtils.createByteBuffer(width * height * 4);
            glPixelStorei(GL_PACK_ALIGNMENT, 4);
            glPixelStorei(GL_PACK_ROW_LENGTH, 0);
            glPixelStorei(GL_PACK_SKIP_PIXELS, 0);
            glPixelStorei(GL_PACK_SKIP_ROWS, 0);
            glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
            GlStateManager._bindTexture(bound);
            return new Pixels(width, height, data);
        }

        private Vector4f at(double u, double v) {
            int at = (Math.clamp((int) Math.floor(v * height), 0, height - 1) * width + Math.clamp((int) Math.floor(u * width), 0, width - 1)) * 4;
            return new Vector4f(data.get(at) & 255, data.get(at + 1) & 255, data.get(at + 2) & 255, data.get(at + 3) & 255).div(255);
        }
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("no error so far", ctx -> VfxTest.glError())
                .step("one is taken as it is", VfxModelTextureScenario::plain)
                .step("wool", ctx -> together(ctx, "a sheep", sheep(ctx), 2))
                .step("clothes", ctx -> together(ctx, "a villager", villager(ctx), 3))
                .step("armor and what it holds", ctx -> together(ctx, "a zombie", dressed(EntityType.ZOMBIE.create(level(ctx))), 4))
                .step("pieces of it", VfxModelTextureScenario::pieces)
                .step("which materials show it", VfxModelTextureScenario::materials)
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .server("build the site", sc -> {
                    var level = sc.level();
                    var origin = LightSite.claim(sc.player()).above(40);
                    ORIGIN.set(origin);
                    for (var pos : BlockPos.betweenClosed(origin.offset(-6, 0, -6), origin.offset(6, 6, 4))) {
                        boolean wall = pos.getY() == origin.getY() || pos.getZ() == origin.getZ() + 4;
                        level.setBlock(pos, (wall ? Blocks.BLACK_CONCRETE : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    sc.player().getAbilities().flying = true;
                    sc.player().onUpdateAbilities();
                    sc.player().teleportTo(level, origin.getX() + 0.5, origin.getY() + 1, origin.getZ() - 2.5, 0, 12);
                })
                .serverTicks(20)
                .timeoutMs(20_000).waitUntil("the client has it", ctx -> ctx.level() != null && ctx.level().getBlockState(ORIGIN.get().offset(6, 6, 4)).is(Blocks.BLACK_CONCRETE));
        var ways = new LinkedHashMap<String, Function<ResourceLocation, IFXObject>>();
        ways.put("texture", texture -> broken(ZOMBIE, new TextureMaterial(texture)));
        ways.put("kila", texture -> broken(ZOMBIE, kila(texture)));
        ways.put("graph", texture -> broken(ZOMBIE, graph(texture)));
        ways.put("emitter", texture -> emitter(ZOMBIE, texture, true));
        ways.put("emitter_cpu", texture -> emitter(ZOMBIE, texture, false));
        ways.forEach((name, way) -> {
            show(s, name + "_given", ctx -> way.apply(SKIN));
            show(s, name + "_own", ctx -> way.apply(OwnTexture.LOCATION));
            s.step(name + ": the same", ctx -> same(ctx, name));
        });
        show(s, "sheep", ctx -> emitter(new AnimatedEntityModelSource(EntityType.SHEEP).setLayers(true), OwnTexture.LOCATION, true));
        s.step("has wool and a face", ctx -> colours(ctx, "sheep", 3));
        show(s, "stone", ctx -> broken(new BlocksModelSource(Blocks.GOLD_BLOCK.defaultBlockState()), new TextureMaterial(OwnTexture.LOCATION)));
        s.step("a block has its own as well", ctx -> {
            var seen = ScreenshotCompare.load(ctx, "model_texture_stone");
            ctx.check("gold", count(seen, (r, g, b) -> r > 180 && g > 130 && b < 120) > 500);
        });
        s.server("somebody comes", sc -> {
                    var stand = Objects.requireNonNull(EntityType.ARMOR_STAND.create(sc.level()));
                    dressed(stand).setShowArms(true);
                    stand.moveTo(ORIGIN.get().getX() + 0.5, ORIGIN.get().getY() + 1, ORIGIN.get().getZ() + 1.5, 180, 0);
                    sc.level().addFreshEntity(stand);
                    sc.put("stand", stand);
                }).serverTicks(10)
                .timeoutMs(20_000).waitUntil("the client sees it", ctx -> !level(ctx).getEntitiesOfClass(ArmorStand.class, new AABB(ORIGIN.get()).inflate(4)).isEmpty())
                .ticks(10).screenshot("model_texture_alive");
        show(s, "dressed", ctx -> broken(new EntityModelSource(EntityModelSource.Whose.Living, 8, EntityType.PIG).setHides(true), new TextureMaterial(OwnTexture.LOCATION)));
        s.step("wears what it wears", ctx -> colours(ctx, "dressed", 4))
                .step("no OpenGL error at the end", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    VfxTest.clean();
                    FILES.forEach(File::delete);
                    FILES.clear();
                })
                .server("clean up", sc -> {
                    sc.<ArmorStand>get("stand").discard();
                    for (var pos : BlockPos.betweenClosed(ORIGIN.get().offset(-6, 0, -6), ORIGIN.get().offset(6, 6, 4))) {
                        sc.level().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    LightSite.release(sc.player());
                });
    }

    private static void show(ScenarioBuilder s, String name, Function<TestContext, IFXObject> effect) {
        s.step("show " + name, ctx -> {
            VfxTest.stop();
            VfxTest.play(ctx, ORIGIN.get().offset(0, 1, 1), effect.apply(ctx));
        }).ticks(8).screenshot("model_texture_" + name);
    }

    private static Level level(TestContext ctx) {
        return Objects.requireNonNull(ctx.level());
    }

    private static Sheep sheep(TestContext ctx) {
        var sheep = Objects.requireNonNull(EntityType.SHEEP.create(level(ctx)));
        sheep.setColor(DyeColor.LIME);
        return sheep;
    }

    private static Villager villager(TestContext ctx) {
        var villager = Objects.requireNonNull(EntityType.VILLAGER.create(level(ctx)));
        villager.setVillagerData(new VillagerData(VillagerType.PLAINS, VillagerProfession.LIBRARIAN, 3));
        return villager;
    }

    private static <E extends LivingEntity> E dressed(@Nullable E entity) {
        Objects.requireNonNull(entity);
        var chest = new ItemStack(Items.LEATHER_CHESTPLATE);
        chest.set(DataComponents.DYED_COLOR, new DyedItemColor(0xff2020, false));
        entity.setItemSlot(EquipmentSlot.CHEST, chest);
        entity.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
        entity.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_BLOCK));
        return entity;
    }

    private static IModelSource taken(TestContext ctx, Entity entity) {
        return new EntityModelSource(entity).taken(new IModelSource.Moment(level(ctx), null, new Vector3d(), new Matrix4f(), 0));
    }

    private static int texture(ResourceLocation location) {
        return Minecraft.getInstance().getTextureManager().getTexture(location).getId();
    }

    private static void plain(TestContext ctx) {
        var figure = Objects.requireNonNull(EntityForm.figure(EntityType.ZOMBIE, true));
        var textured = ZOMBIE.textured();
        ctx.check("the skin itself", textured.texture() == texture(SKIN), texture(SKIN), textured.texture());
        ctx.check("with the same UVs", Arrays.equals(textured.getMesh().attributes(), figure.mesh().attributes()));
        ctx.check("not asked for", ZOMBIE.texture() == 0, 0, ZOMBIE.texture());
        ctx.check("once", ZOMBIE.textured().getMesh() == textured.getMesh());
        var stone = new BlocksModelSource(Blocks.STONE.defaultBlockState());
        ctx.check("blocks have that of all blocks", stone.textured() == stone && stone.texture() == texture(InventoryMenu.BLOCK_ATLAS));
    }

    /** In the middle of each texel of each face it is what the layers there make. */
    private static void together(TestContext ctx, String what, Entity entity, int least) {
        var taken = taken(ctx, entity);
        var form = EntityForm.of(entity, true);
        var layers = new HashSet<TextureLayer>();
        form.textures().forEach(layers::addAll);
        ctx.check(what + " has several", layers.size() >= least, least + " or more", layers);
        var textured = taken.textured();
        ctx.check(what + " is the same shape", Arrays.equals(textured.getMesh().geometry(), taken.getMesh().geometry()));
        ctx.check(what + " stays the same", taken.textured() == textured && textured.textured() == textured);
        var own = Pixels.of(textured.texture());
        ctx.log(what + " takes " + own.width + " x " + own.height);
        var sources = new HashMap<ResourceLocation, Pixels>();
        for (var layer : layers) sources.computeIfAbsent(layer.texture(), location -> Pixels.of(texture(location)));
        var before = taken.getMesh();
        var after = textured.getMesh();
        double worst = 0;
        int seen = 0;
        for (int part = 0; part < before.submeshCount(); part++) {
            var stack = form.textures().get(part);
            var lowest = sources.get(stack.getFirst().texture());
            for (int i = before.submeshIndexStart(part); i < before.submeshIndexEnd(part); i += 3) {
                int a = before.indices()[i], b = before.indices()[i + 1], c = before.indices()[i + 2];
                for (double along = 0.07; along < 1; along += 0.13) for (double across = 0.05; across + along < 1; across += 0.11) {
                    double u = mix(before, a, b, c, along, across, 0), v = mix(before, a, b, c, along, across, 1);
                    if (onEdge(u * lowest.width) || onEdge(v * lowest.height)) continue;
                    double texelU = (Math.floor(u * lowest.width) + 0.5) / lowest.width, texelV = (Math.floor(v * lowest.height) + 0.5) / lowest.height;
                    var expected = new Vector4f();
                    for (int layer = 0; layer < stack.size(); layer++) {
                        int tint = stack.get(layer).tint();
                        var color = sources.get(stack.get(layer).texture()).at(texelU, texelV).mul(FastColor.ARGB32.red(tint) / 255f, FastColor.ARGB32.green(tint) / 255f,
                                FastColor.ARGB32.blue(tint) / 255f, FastColor.ARGB32.alpha(tint) / 255f);
                        var corners = before.vertexColors();
                        if (stack.size() == 1 && corners != null) color.mul(corners[a * 4], corners[a * 4 + 1], corners[a * 4 + 2], corners[a * 4 + 3]);
                        if (layer == 0) expected.set(color);
                        else expected.set(expected.x + (color.x - expected.x) * color.w, expected.y + (color.y - expected.y) * color.w,
                                expected.z + (color.z - expected.z) * color.w, color.w + expected.w * (1 - color.w));
                    }
                    var got = own.at(mix(after, a, b, c, along, across, 0), mix(after, a, b, c, along, across, 1));
                    if (expected.w < 0.004) expected.set(0);
                    worst = Math.max(worst, expected.sub(got).absolute().get(expected.maxComponent()));
                    seen++;
                }
            }
        }
        ctx.check(what + " has the right colours", worst < 0.012, "under 0.012 at " + seen + " places", worst);
    }

    private static boolean onEdge(double texel) {
        return Math.abs(texel - Math.rint(texel)) < 1e-2;
    }

    private static double mix(PhotonMesh mesh, int a, int b, int c, double along, double across, int axis) {
        var uvs = mesh.attributes();
        double from = uvs[PhotonMesh.attributeOffset(a) + axis];
        return from + (uvs[PhotonMesh.attributeOffset(b) + axis] - from) * along + (uvs[PhotonMesh.attributeOffset(c) + axis] - from) * across;
    }

    /** What is inside of it shows a part of its skin that is there, not what lies between those. */
    private static void pieces(TestContext ctx) {
        var broken = new BrokenModelSource(new EntityModelSource(dressed(EntityType.ZOMBIE.create(level(ctx)))), 40)
                .taken(new IModelSource.Moment(level(ctx), null, new Vector3d(), new Matrix4f(), 0));
        var textured = broken.textured();
        var mesh = textured.getMesh();
        ctx.check("cut the same way", Arrays.equals(mesh.geometry(), broken.getMesh().geometry()));
        ctx.check("cut once", broken.textured().getMesh() == mesh);
        var own = Pixels.of(textured.texture());
        var inside = Objects.requireNonNull(mesh.extraUv(MeshFracture.INSIDE_UV));
        int all = 0, holes = 0;
        for (int i = 0; i < mesh.indices().length; i += 3) {
            int a = mesh.indices()[i], b = mesh.indices()[i + 1], c = mesh.indices()[i + 2];
            if (inside[a * 2] < 0.5f) continue;
            all++;
            if (own.at(mix(mesh, a, b, c, 0.33, 0.33, 0), mix(mesh, a, b, c, 0.33, 0.33, 1)).w < 0.5f) holes++;
        }
        ctx.check("is closed", all > 100 && holes < all * 0.1, "few of " + all, holes);
    }

    private static void materials(TestContext ctx) {
        for (var material : List.of(new TextureMaterial(OwnTexture.LOCATION), kila(OwnTexture.LOCATION), graph(OwnTexture.LOCATION))) {
            ctx.check(material.name() + " does", material.usesTexture(OwnTexture.LOCATION) && !material.usesTexture(SKIN));
        }
        for (var material : List.of(new TextureMaterial(SKIN), kila(SKIN), graph(SKIN))) {
            ctx.check(material.name() + " with another does not", !material.usesTexture(OwnTexture.LOCATION) && material.usesTexture(SKIN));
        }
        var picture = Minecraft.getInstance().getTextureManager().getTexture(OwnTexture.LOCATION);
        int id = picture.getId();
        OwnTexture.show(texture(SKIN));
        ctx.check("is that of the model", texture(OwnTexture.LOCATION) == texture(SKIN), texture(SKIN), texture(OwnTexture.LOCATION));
        OwnTexture.show(0);
        ctx.check("a picture without one", texture(OwnTexture.LOCATION) != texture(SKIN) && Pixels.of(texture(OwnTexture.LOCATION)).width == 16, 16, Pixels.of(texture(OwnTexture.LOCATION)).width + " " + id);
    }

    private static KilaMaterial kila(ResourceLocation texture) {
        var material = new KilaMaterial();
        material.worldLight = false;
        material.fog = false;
        material.depthWrite = true;
        material.main.texture.texture = texture;
        return material;
    }

    private static IMaterial graph(ResourceLocation texture) {
        var exported = KilaGraphExport.export(kila(texture));
        var file = new File(LDLib2.getAssetsDir(), "ldlib2/resources/global/uitest_model_texture_" + texture.getPath().hashCode() + ShaderGraphResource.INSTANCE.getFileExtension());
        var tag = new CompoundTag();
        tag.put("data", ShaderGraphResource.INSTANCE.serializeGraph(exported.graph()));
        tag.putString("type", ShaderGraphResource.INSTANCE.getName());
        try {
            Files.createDirectories(file.toPath().getParent());
            NbtIo.write(tag, file.toPath());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        FILES.add(file);
        ShaderGraphRuntime.invalidate(new FilePath(file));
        var material = new ShaderGraphMaterial(new FilePath(file));
        material.setRenderState(exported.renderState());
        return material;
    }

    private static IFXObject broken(IModelSource model, IMaterial material) {
        return VfxTest.emitter(VfxTest.graph("model_texture", graph -> {
            var system = graph.system().capacity(200);
            system.spawn(SpawnBurstBlock.class).input("count", 200f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            var broken = new BrokenModelSource(model, 30).setInside(BrokenModelSource.Inside.Outside, 1);
            system.start(PositionPieceBlock.class).input("mesh", new MeshValue(broken));
            system.output(MeshOutputContext.class).option(MeshOutputContext.MESH_BY, MeshOutputContext.PIECE).material(material, BlendMode.Preset.OPAQUE)
                    .look(look -> look.setModel(new MeshData(broken)));
        }));
    }

    private static IFXObject emitter(IModelSource model, ResourceLocation texture, boolean instanced) {
        var emitter = new ParticleEmitter();
        var config = emitter.config;
        config.setDuration(2000);
        config.setStartLifetime(NumberFunction.constant(2000));
        config.setStartSpeed(NumberFunction.constant(0));
        config.setStartSize(new NumberFunction3(1, 1, 1));
        config.setMaxParticles(1);
        config.shape.setScale(new NumberFunction3(0, 0, 0));
        config.emission.setEmissionRate(NumberFunction.constant(0));
        var burst = new EmissionSetting.Burst();
        burst.setCount(NumberFunction.constant(1));
        burst.cycles = 1;
        config.emission.getBursts().add(burst);
        config.renderer.setRenderMode(ParticleRendererSetting.Mode.Model);
        config.renderer.setModel(new MeshData(model));
        config.renderer.setUseGPUInstance(instanced);
        config.renderer.getMaterials().clear();
        config.renderer.getMaterials().add(new MaterialSetting(new TextureMaterial(texture)).setDepthMask(true).setCull(false));
        return emitter;
    }

    private interface Test {
        boolean test(int red, int green, int blue);
    }

    private static int count(ScreenshotCompare image, Test test) {
        return image.count(image.middle(0.7), color -> test.test(color >> 16 & 255, color >> 8 & 255, color & 255));
    }

    private static void same(TestContext ctx, String name) {
        var given = ScreenshotCompare.load(ctx, "model_texture_" + name + "_given");
        var own = ScreenshotCompare.load(ctx, "model_texture_" + name + "_own");
        int shown = count(given, (r, g, b) -> g > 60 && g > r && r + g + b > 120);
        ctx.check(name + " shows it", shown > 1000, "over 1000", shown);
        int other = given.diff(own, 12, given.middle(0.7)).count();
        ctx.check(name + " looks the same", other < shown / 100, "under " + shown / 100, other);
    }

    /** Of something dressed or a sheep: skin, wool or armor, and whatever else there is. */
    private static void colours(TestContext ctx, String name, int least) {
        var seen = ScreenshotCompare.load(ctx, "model_texture_" + name);
        var found = new LinkedHashMap<String, Integer>();
        found.put("white", count(seen, (r, g, b) -> r > 190 && g > 190 && b > 190));
        found.put("pink", count(seen, (r, g, b) -> r > 140 && r > g + 20 && g > 80 && b > 70 && r < 240));
        found.put("green", count(seen, (r, g, b) -> g > r + 15 && g > b + 15 && g > 60));
        found.put("red", count(seen, (r, g, b) -> r > 90 && g < r / 3 && b < r / 3));
        found.put("gold", count(seen, (r, g, b) -> r > 150 && g > 110 && b < g * 0.6));
        found.put("light blue", count(seen, (r, g, b) -> b > 150 && g > 150 && r < g - 40));
        ctx.log(name + ": " + found);
        var wanted = name.equals("sheep") ? List.of("white", "pink") : List.of("red", "gold", "light blue");
        for (var color : wanted) ctx.check(name + " is " + color, found.get(color) > 60, "over 60", found.get(color));
    }
}
