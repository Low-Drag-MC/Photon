package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.client.shader.LDShaderInstance;
import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.ShaderBuild;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.ShaderGraphMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.ShaderInstanceMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.SpriteMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaPresets;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.BrokenModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MeshPieces;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.ObjModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.compiler.VFXCompiler;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXLibrary;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;

/** What is made ready beside the game is what would be made on the spot: graphs, shaders and meshes. */
@LDLRegisterClient(name = "vfx_ahead", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxAheadScenario implements UIScenario {
    private record Begun(String name, ShaderInstanceMaterial material, MaterialContext context, ShaderBuild build) {
    }

    private static final List<Begun> BEGUN = new ArrayList<>();
    private static String fragment = "";

    /** The driver is slow while others use it. */
    @Override
    public void configure(ScenarioOptions options) {
        options.defaultTimeoutMs(30_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("nobody waits", ctx -> VFXProgram.setWaiting(false));
        graphs(s);
        missing(s);
        meshes(s);
        shaders(s);
        broken(s);
        s.teardown("clean up", ctx -> {
            VFXProgram.setWaiting(true);
            BEGUN.clear();
            VfxTest.clean();
        });
    }

    private static void graphs(ScenarioBuilder s) {
        s.step("ask for all presets at once", ctx -> {
            VFXPrograms.reload();
            for (var name : VFXPresets.all().keySet()) VFXPrograms.ask(VFXPresets.path(name));
        }).timeoutMs(120_000).waitUntil("they are read", ctx -> VFXPresets.all().keySet().stream()
                .noneMatch(name -> VFXPrograms.ask(VFXPresets.path(name)).isUnderWay())).step("they are the same", ctx -> {
            var different = new ArrayList<String>();
            for (var name : VFXPresets.all().keySet()) {
                var path = VFXPresets.path(name);
                var entry = VFXPrograms.ask(path);
                var here = VFXLibrary.apart(graphs -> VFXCompiler.compile(VFXLibrary.get(path).graph()));
                if (!entry.program().problems().isEmpty()) different.add(name + " " + entry.program().problems().getFirst());
                else if (!kernels(here).equals(kernels(entry.program().compiled()))) different.add(name);
            }
            ctx.log(VFXPresets.all().size() + " presets");
            ctx.check("as compiled on the spot", different.isEmpty(), "none that differs", different);
        });
    }

    private static List<String> kernels(CompiledVFX compiled) {
        return compiled.systems().stream().flatMap(system -> Stream.of(Stream.of(system.spawn(), system.initialize()), system.passes().stream().map(CompiledVFX.Pass::kernel),
                system.outputs().stream().map(CompiledVFX.Output::kernel)).flatMap(kernels -> kernels)).map(CompiledVFX.Kernel::glsl).toList();
    }

    private static void missing(ScenarioBuilder s) {
        s.step("ask for one that is gone", ctx -> {
            VfxTest.save("ahead", burst());
            ctx.put("path", VfxTest.path("ahead"));
            VfxTest.remove("ahead");
            VFXPrograms.ask(ctx.get("path"));
        }).waitUntil("it is known to be missing", ctx -> VFXPrograms.ask(ctx.get("path")) == null).step("and stays so", ctx -> {
            for (int i = 0; i < 3; i++) ctx.check("not read again", VFXPrograms.ask(ctx.get("path")) == null);
            VfxTest.save("ahead", burst());
            ctx.check("until it is there", VFXPrograms.ask(ctx.get("path")).isUnderWay());
        }).waitUntil("it is read", ctx -> !VFXPrograms.ask(ctx.get("path")).isUnderWay()).step("it works", ctx ->
                ctx.check("no problems", VFXPrograms.ask(ctx.get("path")).program().problems().isEmpty()));
    }

    private static VFXGraph burst() {
        var graph = new VFXGraph(false);
        new VfxGraphs(graph).capacity(1000 + ThreadLocalRandom.current().nextInt(9000)).burst(10).start(SetAttributeBlock.Lifetime.class, 3f);
        return graph;
    }

    private static void meshes(ScenarioBuilder s) {
        s.step("cut models apart", ctx -> {
            var whole = new ObjModelSource(Photon.id("models/capsule.obj"));
            var block = new JsonModelSource(ResourceLocation.withDefaultNamespace("block/stone_bricks"));
            for (var model : List.of(new BrokenModelSource(whole, 37), new BrokenModelSource(block, 23))) {
                whole.invalidate();
                block.invalidate();
                var loading = model.loading();
                var beside = CompletableFuture.supplyAsync(() -> {
                    var mesh = loading.get();
                    MeshPieces.of(mesh);
                    return mesh;
                }).join();
                ctx.check("the same mesh is used", model.getMesh() == beside);
                whole.invalidate();
                block.invalidate();
                var here = model.getMesh();
                ctx.check("cut in the same way", here != beside && same(here, beside) && MeshPieces.of(here).pieces().size() == MeshPieces.of(beside).pieces().size(),
                        here.vertexCount(), beside.vertexCount());
            }
        });
    }

    private static boolean same(PhotonMesh a, PhotonMesh b) {
        return !a.isEmpty() && Arrays.equals(a.geometry(), b.geometry()) && Arrays.equals(a.indices(), b.indices());
    }

    private static void shaders(ScenarioBuilder s) {
        s.step("begin with the shaders of materials", ctx -> {
            BEGUN.clear();
            var pixels = new TextureMaterial(ResourceLocation.withDefaultNamespace("textures/block/stone.png"));
            pixels.getPixelArt().setEnable(true);
            var materials = Map.of("texture", new TextureMaterial(ResourceLocation.withDefaultNamespace("textures/block/stone.png")), "pixel art", pixels, "sprite", new SpriteMaterial(),
                    "kila", KilaPresets.FIRE.create(), "shader graph", new ShaderGraphMaterial(BuiltinResourceProvider.TYPE.createFullPath("default_particle")));
            materials.forEach((name, material) -> {
                var context = unmet();
                BEGUN.add(new Begun(name, material, context, ShaderBuild.begin(() -> material.getShader(context))));
            });
        }).waitUntil("the driver is done", ctx -> BEGUN.stream().allMatch(begun -> begun.build == null || begun.build.isReady())).step("they are taken", ctx -> {
            for (var begun : BEGUN) {
                ctx.check(begun.name + " has begun", begun.build != null || !ShaderBuild.tellsWhenBuilt());
                if (begun.build == null) continue;
                int program = program(begun.build);
                var shader = begun.material.getShader(begun.context);
                ctx.check(begun.name + " takes its program", program != 0 && shader.getId() == program, program, shader.getId());
                ctx.check(begun.name + " is kept", ShaderBuild.begin(() -> begun.material.getShader(begun.context)) == null && begun.material.getShader(begun.context) == shader);
            }
        });
    }

    /** For variants that neither the materials nor the driver have built before. */
    private static MaterialContext unmet() {
        try {
            var constructor = MaterialContext.class.getDeclaredConstructor();
            constructor.setAccessible(true);
            return constructor.newInstance().setShaderDefine("PHOTON_UITEST_" + Integer.toHexString(ThreadLocalRandom.current().nextInt()));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static int program(ShaderBuild build) {
        try {
            var field = ShaderBuild.class.getDeclaredField("program");
            field.setAccessible(true);
            return field.getInt(build);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    // ---- mistakes in a shader ----------------------------------------------------------------

    private static final String VERTEX = "#version 150\nin vec3 Position;\nuniform mat4 ProjMat;\nvoid main() { gl_Position = ProjMat * vec4(Position, 1.0); }\n";
    private static final String GOOD = "#version 150\nout vec4 fragColor;\nvoid main() { fragColor = vec4(%s); }\n";

    private static void broken(ScenarioBuilder s) {
        s.step("begin with a shader that does not compile", ctx -> {
            fragment = "#version 150\nout vec4 fragColor;\nvoid main() { fragColor = nothing_like_that; }\n";
            var build = ShaderBuild.begin(VfxAheadScenario::create);
            ctx.check("the driver has begun", build != null);
            var problem = problem();
            ctx.check("the problem is told", problem.contains("nothing_like_that"), "nothing_like_that", problem);
            fragment = GOOD.formatted(ThreadLocalRandom.current().nextFloat());
            ctx.check("mended", problem().isEmpty(), "", problem());
        }).step("one nobody comes for", ctx -> {
            fragment = GOOD.formatted(ThreadLocalRandom.current().nextFloat());
            var build = ShaderBuild.begin(VfxAheadScenario::create);
            ShaderBuild.clear();
            ctx.check("let go of", build == null || build.isReady() && program(build) == 0);
            ctx.check("another one is built", problem().isEmpty(), "", problem());
        });
    }

    private static String problem() {
        try {
            create().close();
            return "";
        } catch (RuntimeException e) {
            return String.valueOf(e.getMessage());
        }
    }

    private static ShaderInstance create() {
        var id = Photon.id("uitest_ahead");
        var json = "{\"vertex\": \"photon:uitest_ahead\", \"fragment\": \"photon:uitest_ahead\", \"attributes\": [\"Position\"], \"samplers\": [], \"uniforms\": ["
                + "{\"name\": \"ProjMat\", \"type\": \"matrix4x4\", \"count\": 16, \"values\": [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]}]}";
        var files = Map.of("json", json, "vsh", VERTEX, "fsh", fragment);
        var pack = Minecraft.getInstance().getResourceManager().listPacks().findFirst().orElseThrow();
        ResourceProvider provider = location -> Optional.ofNullable(files.get(location.getPath().substring(location.getPath().lastIndexOf('.') + 1)))
                .map(text -> new Resource(pack, () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8))));
        try {
            return LDShaderInstance.create(provider, id, DefaultVertexFormat.POSITION, Set.of("PHOTON_UITEST"));
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(String.valueOf(e.getMessage()), e);
        }
    }
}
