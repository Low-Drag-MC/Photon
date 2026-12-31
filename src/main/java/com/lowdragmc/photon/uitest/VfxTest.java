package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.collider.ColliderConfig;
import com.lowdragmc.photon.client.gameobject.collider.ColliderObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaShading;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.MeshOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import com.mojang.blaze3d.platform.GlDebug;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.opengl.GLDebugMessageCallback;

/** What the VFX graph scenarios share: graphs built in code, put into the library for as long as a scenario runs. */
final class VfxTest {
    private static final Map<String, IResourcePath> GRAPHS = new HashMap<>();
    private static final List<BlockEffectExecutor> PLAYING = new ArrayList<>();
    private static final List<Path> FILES = new ArrayList<>();

    private VfxTest() {
    }

    static IResourcePath graph(String name, Consumer<VFXGraph> build) {
        return graph(name, build, false);
    }

    /** Puts a graph into the library under {@code name}, replacing the one a test put there before. */
    static IResourcePath graph(String name, Consumer<VFXGraph> build, boolean onDefault) {
        var graph = new VFXGraph(onDefault);
        build.accept(graph);
        return save(name, graph);
    }

    static IResourcePath save(String name, VFXGraph graph) {
        var path = BuiltinResourceProvider.TYPE.createFullPath("uitest_" + name);
        library().addResource(path, VFXGraphResource.INSTANCE.serializeGraphResource(graph));
        GRAPHS.put(name, path);
        return path;
    }

    /** Where nothing is. */
    static IResourcePath missing(String name) {
        return BuiltinResourceProvider.TYPE.createFullPath("uitest_" + name);
    }

    static void remove(String name) {
        library().removeResource(GRAPHS.remove(name));
    }

    static IResourcePath path(String name) {
        var path = GRAPHS.get(name);
        if (path == null) throw new IllegalStateException("No graph " + name);
        return path;
    }

    private static BuiltinResourceProvider<CompoundTag> library() {
        var providers = VFXGraphResource.INSTANCE.getResourceInstance().getBuiltinProviders().get(BuiltinResourceProvider.TYPE);
        return (BuiltinResourceProvider<CompoundTag>) providers.getFirst();
    }

    /** Saves an effect where effects are loaded from, for as long as a scenario runs. */
    static ResourceLocation effect(String name, IFXObject... objects) {
        var fx = new FX();
        fx.getFxData().objects().addAll(Arrays.asList(objects));
        return effect(name, fx);
    }

    static ResourceLocation effect(String name, FX fx) {
        var tag = fx.serializeNBT(Platform.getFrozenRegistry());
        tag.putInt("version", FXProject.VERSION);
        var location = Photon.id("uitest_" + name);
        var file = new File(LDLib2.getAssetsDir(), location.getNamespace() + "/fx/" + location.getPath() + FX.SUFFIX).toPath();
        try {
            Files.createDirectories(file.getParent());
            NbtIo.writeCompressed(tag, file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        FILES.add(file);
        FXHelper.invalidate(List.of(location));
        return location;
    }

    /** A graph {@code ball} that shows a ball of this radius. */
    static void ball(ScenarioBuilder s, String step, float radius) {
        s.step(step, ctx -> graph("ball", graph -> {
            var system = graph.system().capacity(1);
            system.spawn(SpawnBurstBlock.class).input("count", 1f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
            system.start(SetAttributeBlock.Size.class).input("value", radius * 2);
            var material = new KilaMaterial();
            material.main.texture.texture = KilaTextures.WHITE;
            material.shading.setEnable(true);
            material.shading.normal = KilaShading.Normal.MESH;
            system.output(MeshOutputContext.class).option(OutputContext.LIGHTING, OutputContext.LIGHT_WORLD).material(material, BlendMode.Preset.OPAQUE)
                    .look(look -> look.setModel(new MeshData(new ObjModelSource(Photon.id("models/sphere.obj")))));
        }));
    }

    /** One that is in the way of others and cannot be seen. */
    static ColliderObject solidBall(float radius) {
        var ball = new ColliderObject();
        ball.config.setShape(ColliderConfig.Shape.Sphere);
        ball.config.setRadius(radius);
        return ball;
    }

    static VFXEmitter emitter(IResourcePath graph) {
        var emitter = new VFXEmitter();
        emitter.getConfig().setGraph(graph);
        emitter.getConfig().setAutoRandomSeed(false);
        emitter.getConfig().setRandomSeed(7);
        return emitter;
    }

    static BlockEffectExecutor play(TestContext ctx, BlockPos at, IFXObject... objects) {
        var fx = new FX();
        fx.getFxData().objects().addAll(Arrays.asList(objects));
        return play(ctx, at, fx);
    }

    static BlockEffectExecutor play(TestContext ctx, BlockPos at, FX fx) {
        var executor = new BlockEffectExecutor(fx, ctx.requirePlayer().level(), at);
        executor.setAllowMulti(true);
        VfxCost.begin();
        executor.start();
        PLAYING.add(executor);
        return executor;
    }

    /** The emitter of what was played last. */
    static boolean isPlaying() {
        return !PLAYING.isEmpty();
    }

    /** What was played last goes at this rate from now on; 0 holds it still. */
    static void rate(float rate) {
        for (var executor : PLAYING) executor.getRuntime().setRate(rate);
    }

    /** All that plays may finish what it has begun. */
    static void leave() {
        for (var executor : PLAYING) executor.getRuntime().destroy(false);
    }

    static VFXEmitter playing() {
        return playing(PLAYING.getLast());
    }

    /** How many the first output of what plays draws: none before its shaders are there. */
    static int drawn(BlockEffectExecutor executor) {
        var draws = playing(executor).draws();
        var arguments = draws.isEmpty() ? null : draws.getFirst().arguments(0);
        return arguments == null ? 0 : VfxSim.read(arguments).getInt(4);
    }

    /** The emitters of all that plays, in the order they were played. */
    static List<VFXEmitter> all() {
        return PLAYING.stream().map(VfxTest::playing).toList();
    }

    static VFXEmitter playing(BlockEffectExecutor executor) {
        for (var object : executor.getRuntime().objects.values()) {
            if (object instanceof VFXEmitter emitter) return emitter;
        }
        throw new IllegalStateException("No VFX emitter is playing");
    }

    /** From here on every OpenGL error is logged with the code it came from; {@link #unwatchGl} ends it. */
    static void watchGl() {
        int[] left = {40};
        GL43C.glEnable(GL43C.GL_DEBUG_OUTPUT);
        GL43C.glEnable(GL43C.GL_DEBUG_OUTPUT_SYNCHRONOUS);
        GL43C.glDebugMessageCallback((source, type, id, severity, length, message, user) -> {
            if (type != GL43C.GL_DEBUG_TYPE_ERROR || left[0]-- <= 0) return;
            Photon.LOGGER.error("OpenGL: {}", GLDebugMessageCallback.getMessage(length, message), new Throwable());
        }, 0);
    }

    static void unwatchGl() {
        GlDebug.enableDebugCallback(Minecraft.getInstance().options.glDebugVerbosity, false);
    }

    /** The first error since the last call, or 0. */
    static int glError() {
        int first = 0;
        for (int error; (error = GL11C.glGetError()) != 0; ) {
            if (first == 0) first = error;
        }
        return first;
    }

    static void stop() {
        VfxCost.end(PLAYING.isEmpty() ? "" : graphOf(PLAYING.getLast()));
        for (var executor : PLAYING) {
            if (executor.getRuntime() != null) executor.getRuntime().destroy(true);
        }
        PLAYING.clear();
    }

    /** Empty for what is played from the CPU. */
    private static String graphOf(BlockEffectExecutor executor) {
        for (var object : executor.getRuntime().objects.values()) {
            if (object instanceof VFXEmitter emitter) return String.valueOf(emitter.getConfig().getGraph());
        }
        return "";
    }

    static void clean() {
        stop();
        FILES.forEach(file -> file.toFile().delete());
        FILES.clear();
        GRAPHS.values().forEach(library()::removeResource);
        GRAPHS.clear();
    }
}
