package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.resource.FilePath;
import com.lowdragmc.lowdraglib2.editor.resource.Resource;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandles;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.SpawnFlags;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.SubgraphNodeModel;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.fxpack.FXPackExporter;
import com.lowdragmc.photon.client.fx.fxpack.FXPacks;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.UIResourceMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ResourceMeshSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.EffectReaction;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.EventReaction;
import com.lowdragmc.photon.client.vfx.cache.CacheFile;
import com.lowdragmc.photon.client.vfx.cache.CacheLibrary;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.volume.FileVolumeSource;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.VFXFunctionBuilder;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.block.PositionMeshBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.VectorFieldBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupEdits;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import com.lowdragmc.photon.client.vfx.graph.inherit.Inheritance;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import com.lowdragmc.photon.client.vfx.render.VFXOutputSetting;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.gui.editor.resource.MaterialResource;
import com.lowdragmc.photon.gui.editor.resource.MeshResource;
import com.lowdragmc.photon.gui.editor.resource.VFXFunctionGraphResource;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import lombok.SneakyThrows;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector2f;

/** An effect on the GPU, given away as an {@code .fxpack}: it plays where nothing it was made from exists. */
@LDLRegisterClient(name = "vfx_pack", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxPackScenario implements UIScenario {
    private static final String PACK = "uitest_vfx";
    private static final ResourceLocation MODEL = Photon.id("models/uitest_vfx_pack.obj");
    private static final ResourceLocation VOLUME = Photon.id("volumes/uitest_vfx_pack.vf");
    private static final ResourceLocation CACHE = Photon.id("vfx_cache/uitest_vfx_pack" + CacheFile.SUFFIX);
    private static final ResourceLocation TEXTURE = Photon.id("textures/particle/uitest_vfx_pack.png");
    private static final List<File> FILES = new ArrayList<>();

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "fxpack").requiresWorld(true).scenarioTimeoutMs(300_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("what it is made of", VfxPackScenario::make)
                .step("give it away", VfxPackScenario::export)
                .step("far from where it was made", ctx -> {
                    FILES.forEach(File::delete);
                    VfxTest.clean();
                    ctx.put("reload", ctx.mc().reloadResourcePacks());
                })
                .timeoutMs(180_000)
                .waitUntil("the game has the pack", ctx -> ctx.<CompletableFuture<Void>>get("reload").isDone() && ctx.mc().getOverlay() == null)
                .frames(4)
                .step("play it", ctx -> {
                    var fx = FXHelper.getFX(ResourceLocation.fromNamespaceAndPath(PACK, "gift"));
                    ctx.require("it loads", fx != null);
                    var player = ctx.requirePlayer();
                    VfxTest.play(ctx, BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(4))), fx);
                })
                .timeoutMs(20_000)
                .waitUntil("it plays", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().alive() > 0)
                .ticks(10)
                .waitUntil("its simulation cache is read", ctx -> !CacheLibrary.INSTANCE.isReading(CACHE))
                .step("as it was made", ctx -> {
                    var emitter = VfxTest.playing();
                    var entry = VFXPrograms.get(emitter.getConfig().getGraph());
                    var followed = Inheritance.followedBy(VFXLibrary.get(emitter.getConfig().getGraph()).graph());
                    ctx.check("its parent", followed.size() == 1 && !Inheritance.parentsIn(followed.iterator().next()).isEmpty(), "in the pack", followed);
                    ctx.check("its graph", entry != null && entry.program().problems().isEmpty(), "builds", entry == null ? null : entry.program().problems());
                    var particles = VfxSim.particles(emitter.instance(), 0);
                    ctx.check("as many", particles.size() == 40, 40, particles.size());
                    var from = emitter.transform().position();
                    double off = VfxSim.max(particles, p -> Math.abs(p.get("position", 1) - 4));
                    ctx.check("on its mesh", off < 0.01, "< 0.01", off);
                    double slowest = particles.stream().mapToDouble(p -> p.get("velocity", 0)).min().orElse(0);
                    ctx.check("in its wind", slowest > 0.2, "> 0.2", slowest + " at " + from);
                    ctx.check("half the size, by its function", particles.stream().allMatch(p -> p.get("size") == 0.5f), 0.5, particles.isEmpty() ? null : particles.getFirst().get("size"));
                    var material = emitter.draws().getFirst().renderer().getMaterials().getFirst().getMaterial();
                    ctx.check("with its material", material instanceof UIResourceMaterial reference
                            && reference.getRawMaterial() instanceof TextureMaterial textured && TEXTURE.equals(textured.getTexture()), TEXTURE, material);
                    ctx.check("and the effect its particles play", FXHelper.getFX(ctx.get("other")) != null);
                    ctx.check("and its simulation cache", CacheLibrary.INSTANCE.get(CACHE) != null);
                })
                .screenshot("from the pack")
                .teardown("take the pack away", ctx -> {
                    VfxTest.clean();
                    FILES.forEach(File::delete);
                    FILES.clear();
                    try {
                        // the game holds a mounted pack open
                        var release = FXPacks.class.getDeclaredMethod("release", File.class);
                        release.setAccessible(true);
                        release.invoke(null, pack());
                        Files.deleteIfExists(pack().toPath());
                    } catch (ReflectiveOperationException | IOException e) {
                        throw new IllegalStateException(e);
                    }
                });
    }

    @SneakyThrows(IOException.class)
    private static void make(TestContext ctx) {
        Files.deleteIfExists(pack().toPath());
        // a square, four up
        write(asset(MODEL), "v -1 4 -1\nv 1 4 -1\nv 1 4 1\nv -1 4 1\nvt 0 0\nvt 1 0\nvt 1 1\nvt 0 1\nvn 0 1 0\nf 1/1/1 2/2/1 3/3/1 4/4/1\n"
                .getBytes(StandardCharsets.UTF_8));
        var field = ByteBuffer.allocate(10 + 4 * 3 * 8).order(ByteOrder.LITTLE_ENDIAN).put("VF_V".getBytes(StandardCharsets.US_ASCII))
                .putShort((short) 2).putShort((short) 2).putShort((short) 2);
        for (int i = 0; i < 8; i++) field.putFloat(3).putFloat(0).putFloat(0);
        write(asset(VOLUME), field.array());
        write(asset(TEXTURE), ctx.mc().getResourceManager().open(Photon.id("textures/particle/circle.png")).readAllBytes());
        var cache = new ByteArrayOutputStream();
        CacheFile.write(new SimulationCache(20, false, 0, 0, List.of(), List.of()), cache);
        write(asset(CACHE), cache.toByteArray());
        var mesh = new MeshData(new ObjModelSource(MODEL));
        IMaterial material = new TextureMaterial(TEXTURE);
        ctx.put("mesh", library(MeshResource.INSTANCE, "", mesh));
        ctx.put("material", library(MaterialResource.INSTANCE, "", material));
        ctx.put("other", VfxTest.effect("vfx_pack_other", VfxTest.emitter(VfxTest.graph("vfx_pack_other", graph -> { }, true))));
    }

    @SneakyThrows(IOException.class)
    private static void export(TestContext ctx) {
        var graph = new VFXGraph(false);
        var system = new VfxGraphs(graph, QuadOutputContext.class).burst(40);
        var onMesh = graph.addBlock(system.initialize, PositionMeshBlock.class);
        VFXGraph.setInput(onMesh, "mesh", new MeshValue(new ResourceMeshSource(ctx.<FilePath>get("mesh"))));
        var function = new VFXFunctionBuilder();
        var half = function.output("half", TypeHandles.FLOAT, function.code(0, 0, "", "value:FLOAT", "value = 0.5;"), "value");
        var functionPath = library(VFXFunctionGraphResource.INSTANCE, "", VFXFunctionGraphResource.INSTANCE.serializeGraphResource(function.graph()));
        graph.graphModel.setReferenceResolver(path -> function.graph());
        var call = graph.graphModel.createNodeWithType(SubgraphNodeModel.class, "half", new Vector2f(), null, node -> node.setExternalSubgraph(functionPath), SpawnFlags.DEFAULT);
        call.defineNode();
        graph.connect(call, half, graph.addBlock(system.initialize, SetAttributeBlock.Size.class), "value");
        var groups = new VFXGraph(false);
        var wind = groups.addBlock(new GroupEdits(groups).create("wind", new Vector2f()).model(), VectorFieldBlock.class);
        VFXGraph.setInput(wind, "volume", new VolumeValue(new FileVolumeSource(VOLUME)));
        VFXGraph.setInput(wind, "size", new org.joml.Vector3f(20));
        var saved = library(VFXGraphResource.INSTANCE, "_groups", VFXGraphResource.INSTANCE.serializeGraphResource(groups));
        new GroupEdits(graph).use(VFXGroups.in(saved).getFirst(), system.update, -1);
        var look = new VFXOutputSetting();
        look.getMaterials().clear();
        look.getMaterials().add(new MaterialSetting(new UIResourceMaterial(ctx.<FilePath>get("material"))));
        VFXGraph.setOption(system.output, "look", new OutputLook(look));
        // which another one follows
        var parent = library(VFXGraphResource.INSTANCE, "_parent", VFXGraphResource.INSTANCE.serializeGraphResource(graph));
        var child = new VFXGraph(false);
        new Inheritance(child).inherit(Inheritance.parentsIn(parent).getFirst(), new Vector2f());
        var emitter = VfxTest.emitter(library(VFXGraphResource.INSTANCE, "", VFXGraphResource.INSTANCE.serializeGraphResource(child)));
        emitter.getConfig().getCache().setFile(CACHE);
        emitter.getConfig().getReactions().add(new EventReaction("anything", new EffectReaction(ctx.<ResourceLocation>get("other"))));
        var fx = new FX();
        fx.getFxData().objects().add(emitter);
        var result = FXPackExporter.exportInto(pack(), PACK, "gift", fx, Platform.getFrozenRegistry());
        ctx.check("without a warning", result.warnings().isEmpty(), List.of(), result.warnings());
        var inside = entries();
        ctx.log(inside.toString());
        for (var file : List.of(MODEL, VOLUME, TEXTURE, CACHE, FXHelper.fileLocation(ctx.get("other")))) {
            ctx.check("it holds " + file.getPath(), inside.contains("/assets/" + file.getNamespace() + "/" + file.getPath()));
        }
        // one more graph for its parent, and one for the module group of that
        Map.of("vfx_graph", 3, "vfx_function", 1, "material", 1, "mesh", 1).forEach((kind, number) -> {
            long count = inside.stream().filter(entry -> entry.startsWith("/assets/photon_fx/" + kind + "/")).count();
            ctx.check("and " + number + " " + kind, count == number, number, count);
        });
    }

    private static File pack() {
        return new File(FXPacks.getFxPacksDir(), PACK + FXPacks.SUFFIX);
    }

    private static File asset(ResourceLocation location) {
        return new File(LDLib2.getAssetsDir(), location.getNamespace() + "/" + location.getPath());
    }

    private static void write(File file, byte[] bytes) {
        try {
            Files.createDirectories(file.getParentFile().toPath());
            Files.write(file.toPath(), bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        FILES.add(file);
    }

    /** Saves {@code value} into the library of its kind, as a file. */
    private static <T> FilePath library(Resource<T> kind, String name, T value) {
        var file = new File(LDLib2.getAssetsDir(), "ldlib2/resources/global/uitest_vfx_pack" + name + kind.getFileExtension());
        var tag = new CompoundTag();
        tag.put("data", kind.serializeResource(value, Platform.getFrozenRegistry()));
        tag.putString("type", kind.getName());
        try {
            Files.createDirectories(file.getParentFile().toPath());
            NbtIo.write(tag, file.toPath());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        FILES.add(file);
        return new FilePath(file);
    }

    private static List<String> entries() {
        try (var zip = FileSystems.newFileSystem(pack().toPath()); var files = Files.walk(zip.getPath("/"))) {
            return files.filter(Files::isRegularFile).map(Object::toString).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
