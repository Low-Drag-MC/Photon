package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL20;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Materials of one custom shader share its programs, and each still draws with its own values. */
@LDLRegisterClient(name = "custom_shader_sharing", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class CustomShaderSharingScenario implements UIScenario {
    private static final int CELL = 16;
    private static final String NAME = "uitest_shared_shader";
    private static final ResourceLocation SHADER = Photon.id(NAME);
    private static final int RED = 0xffff0000, GREEN = 0xff00ff00, BLUE = 0xff0000ff, WHITE = 0xffffffff, BLACK = 0xff000000;

    private static final String JSON = """
            {
              "vertex": "photon:particle", "fragment": "photon:%s",
              "samplers": [ { "name": "Sampler2" }, { "name": "Tex" } ],
              "uniforms": [
                { "name": "ModelViewMat", "type": "matrix4x4", "count": 16, "values": [ 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1 ] },
                { "name": "ProjMat", "type": "matrix4x4", "count": 16, "values": [ 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1 ] },
                { "name": "Tint", "type": "float", "count": 4, "values": [ 0.0, 0.0, 1.0, 1.0 ] },
                { "name": "Textured", "type": "int", "count": 1, "values": [ 0 ] }
              ]
            }""".formatted(NAME);
    private static final String FRAGMENT = """
            #version 150
            uniform sampler2D Tex;
            uniform vec4 Tint;
            uniform int Textured;
            in vec4 vertexColor;
            out vec4 fragColor;
            #ifdef TRAIL_INSTANCE
            not glsl
            #endif
            void main() {
                vec3 color = Textured == 1 ? texture(Tex, vec2(0.5)).rgb : Tint.rgb;
                fragColor = vec4(%s, vertexColor.a); // keeps the light map, the first sampler, in use
            }""";

    private static final String INSTANCED = """
            uniform vec2 Width;
            float widened() {
                return photon_custom_data(1).x * Width.y * photon_mesh_color().g;
            }
            """;
    private static final String VERTEX = """
            #version 330 core
            #moj_import <photon:particle.glsl>
            #moj_import <photon:%s.glsl>
            uniform mat4 ModelViewMat;
            uniform mat4 ProjMat;
            out vec4 vertexColor;
            void main() {
                ParticleData data = getParticleData();
                gl_Position = ProjMat * ModelViewMat * vec4(data.Position * (1.0 + widened()), 1.0);
                vertexColor = data.Color;
            }
            """.formatted(NAME);

    @Override
    public void define(ScenarioBuilder s) {
        s.step("write a shader", ctx -> {
                    write(ctx, "shaders/core/" + NAME + ".json", JSON);
                    writeFragment(ctx, "color");
                    writeTexture(ctx, "white", WHITE);
                    writeTexture(ctx, "red", RED);
                })
                .step("materials compile it once and draw with their own values", ctx -> {
                    var before = PhotonShaders.shaderInstancesCreated();
                    var red = material(1, 0, 0);
                    var green = material(0, 1, 0);
                    var untouched = new CustomShaderMaterial(SHADER);
                    ctx.put("red", red);
                    ctx.put("green", green);
                    checkColors(ctx, "each material has its own colour, whichever drew before it",
                            List.of(red, green, red, untouched, green), List.of(RED, GREEN, RED, BLUE, GREEN));
                    for (var material : List.of(red, green, untouched)) material.getShader(MaterialContext.PARTICLE_INSTANCE);
                    ctx.check("one program and its instanced variant were compiled",
                            PhotonShaders.shaderInstancesCreated() - before == 2, 2, PhotonShaders.shaderInstancesCreated() - before);
                    var shader = red.getShader(MaterialContext.PREVIEW);
                    FXHelper.invalidate(List.of(Photon.id("uitest_no_such_effect")));
                    ctx.check("forgetting one effect keeps the shaders of the others",
                            red.getShader(MaterialContext.PREVIEW) == shader, true, false);
                })
                .step("textures are not shared either", ctx -> {
                    var white = textured(Photon.id("textures/uitest_shared/white.png"));
                    var red = textured(Photon.id("textures/uitest_shared/red.png"));
                    checkColors(ctx, "each has its own texture", List.of(white, red, white), List.of(WHITE, RED, WHITE));
                    var none = textured(null);
                    var drawn = draw(ctx, List.of(white, none, red, none));
                    // an instanced draw leaves its textures bound
                    red.getShader(MaterialContext.PREVIEW).apply();
                    drawn.addAll(draw(ctx, List.of(none)));
                    ctx.check("a material without one shows the first sampler's, the light map",
                            Set.copyOf(List.of(drawn.get(1), drawn.get(3), drawn.get(4))).size() == 1
                                    && !List.of(WHITE, RED, BLACK).contains(drawn.get(1)), "the same colour, thrice", hex(drawn));
                })
                .step("a material saves the same before and after it draws", ctx -> {
                    CustomShaderMaterial drawn = material(1, 0, 0), untouched = material(1, 0, 0);
                    drawn.getShader(MaterialContext.PREVIEW);
                    var saved = untouched.serializeAdditionalNBT(Platform.getFrozenRegistry());
                    ctx.check("with every uniform", saved.equals(drawn.serializeAdditionalNBT(Platform.getFrozenRegistry()))
                            && ((CompoundTag) saved).getCompound("shaderData").getCompound("uniforms").contains("Textured"),
                            "equal and complete", saved);
                })
                .step("the inspector edits one material, also after its shader was compiled again", ctx -> {
                    var material = material(1, 0, 0);
                    var inspector = new ConfiguratorGroup();
                    material.buildConfigurator(inspector);
                    var tint = inspector.selfAndAllChildren().filter(Configurator.class::isInstance).map(Configurator.class::cast)
                            .filter(row -> row.getLabel().getString().equals("Tint")).findFirst().orElseThrow()
                            .selfAndAllChildren().filter(TextField.class::isInstance).map(TextField.class::cast).toList();
                    tint.get(2).setText("1");
                    checkColors(ctx, "blue was added to this one", List.of(material, ctx.get("red")), List.of(0xffff00ff, RED));
                    material.recompile();
                    checkColors(ctx, "it draws the same", List.of(material), List.of(0xffff00ff));
                    tint.get(1).setText("1");
                    checkColors(ctx, "and the open inspector still edits it", List.of(material), List.of(WHITE));
                })
                .step("recompiling one refreshes every material and keeps the values", ctx -> {
                    writeFragment(ctx, "vec3(1.0) - color");
                    var before = PhotonShaders.shaderInstancesCreated();
                    ctx.<CustomShaderMaterial>get("red").recompile();
                    checkColors(ctx, "both draw the edited shader", reds(ctx), List.of(0xff00ffff, 0xffff00ff));
                    ctx.check("which was compiled once", PhotonShaders.shaderInstancesCreated() - before == 1,
                            1, PhotonShaders.shaderInstancesCreated() - before);
                })
                .step("a broken shader loses no values", ctx -> {
                    writeFragment(ctx, "not glsl");
                    CustomShaderMaterial red = ctx.get("red"), green = ctx.get("green");
                    red.recompile();
                    ctx.check("every material of it reports the error", red.isCompiledError() && green.isCompiledError(),
                            "both", red.getCompiledErrorMessage());
                    ctx.check("with the line it is about", red.getCompiledErrorMessage().startsWith("fsh: 0("), "fsh: 0(line)", red.getCompiledErrorMessage());
                    ctx.check("and still draws something", red.getShader(MaterialContext.PREVIEW) != null, true, false);
                    var tint = ((CompoundTag) red.serializeAdditionalNBT(Platform.getFrozenRegistry()))
                            .getCompound("shaderData").getCompound("uniforms").getList("Tint", 5);
                    ctx.check("saving it keeps the tint", tint.size() == 4 && tint.getFloat(0) == 1, "1, 0, 0, 1", tint);
                    var loaded = new CustomShaderMaterial(SHADER);
                    loaded.deserializeAdditionalNBT(red.serializeAdditionalNBT(Platform.getFrozenRegistry()), Platform.getFrozenRegistry());
                    ctx.check("a material loaded meanwhile fails too", loaded.isCompiledError(), true, false);
                    writeFragment(ctx, "color");
                    red.recompile();
                    checkColors(ctx, "all draw again once it is fixed", List.of(red, green, loaded), List.of(RED, GREEN, RED));
                })
                .step("a variant that does not compile draws with the base program", ctx -> {
                    CustomShaderMaterial red = ctx.get("red");
                    ctx.check("it is the base program", red.getShader(MaterialContext.TRAIL_INSTANCE) == red.getShader(MaterialContext.PREVIEW), true, false);
                    red.recompile();
                    checkColors(ctx, "which is closed and compiled again", reds(ctx), List.of(RED, GREEN));
                })
                .step("forgetting the loaded effects closes the programs", ctx -> {
                    CustomShaderMaterial red = ctx.get("red");
                    var old = red.getShader(MaterialContext.PREVIEW).getId();
                    var variant = red.getShader(MaterialContext.PARTICLE_INSTANCE).getId();
                    ctx.require("the programs are alive", GL20.glIsProgram(old) && GL20.glIsProgram(variant));
                    FXHelper.clearCache();
                    ctx.check("both programs were deleted", !GL20.glIsProgram(old) && !GL20.glIsProgram(variant), "deleted",
                            GL20.glIsProgram(old) + ", " + GL20.glIsProgram(variant));
                    checkColors(ctx, "and materials alive draw on", reds(ctx), List.of(RED, GREEN));
                })
                .step("a copy has everything", ctx -> {
                    CustomShaderMaterial red = ctx.get("red");
                    red.curveTexture.addCurve(new Curve());
                    var copy = (CustomShaderMaterial) red.copy();
                    ctx.check("the copy saves the same", copy.serializeNBT(Platform.getFrozenRegistry())
                            .equals(red.serializeNBT(Platform.getFrozenRegistry())), "equal", copy.serializeNBT(Platform.getFrozenRegistry()));
                    checkColors(ctx, "and draws the same", List.of(red, copy), List.of(RED, RED));
                    copy.setShader(Photon.id("circle"));
                    checkColors(ctx, "switching the copy's shader leaves the original", List.of(red), List.of(RED));
                    ctx.check("the copy draws with the other shader",
                            copy.getShader(MaterialContext.PREVIEW) != red.getShader(MaterialContext.PREVIEW), true, false);
                    copy.deserializeNBT(Platform.getFrozenRegistry(), red.serializeNBT(Platform.getFrozenRegistry()));
                    checkColors(ctx, "reading the original's save into it switches back", List.of(copy), List.of(RED));
                })
                .step("loading an effect compiles nothing", ctx -> {
                    writeEffect(ctx, material(1, 0, 0), material(0, 1, 0));
                    FXHelper.clearCache();
                    var before = PhotonShaders.shaderInstancesCreated();
                    ctx.require("the effect loads", FXHelper.getFX(Photon.id(NAME)) != null);
                    ctx.check("its materials are not compiled yet", PhotonShaders.shaderInstancesCreated() == before, 0,
                            PhotonShaders.shaderInstancesCreated() - before);
                    FXHelper.preloadNow(Photon.id(NAME));
                    var compiled = PhotonShaders.shaderInstancesCreated() - before;
                    ctx.check("preloading compiles the program and its variant, once for both", compiled == 2, 2, compiled);
                })
                .step("what only an instanced draw reads can be set too", ctx -> {
                    write(ctx, "shaders/include/" + NAME + ".glsl", INSTANCED);
                    write(ctx, "shaders/core/" + NAME + "_instanced.vsh", VERTEX);
                    write(ctx, "shaders/core/" + NAME + "_instanced.json", JSON.replace("photon:particle", "photon:" + NAME + "_instanced")
                            .replace("\"uniforms\": [", "\"uniforms\": [ { \"name\": \"Width\", \"type\": \"float\", \"count\": 2, \"values\": [ 3 ] }, "
                                    + "{ \"name\": \"Unused\", \"type\": \"int\", \"count\": 1, \"values\": [ 1 ] },"));
                    var material = new CustomShaderMaterial(Photon.id(NAME + "_instanced"));
                    ctx.check("it compiles", !material.isCompiledError(), "", material.getCompiledErrorMessage());
                    var uniforms = ((CompoundTag) material.serializeAdditionalNBT(Platform.getFrozenRegistry())).getCompound("shaderData").getCompound("uniforms");
                    ctx.check("the uniform is on offer with its default, one no code knows is not",
                            uniforms.getList("Width", 5).size() == 2 && uniforms.getList("Width", 5).getFloat(1) == 3 && !uniforms.contains("Unused"), "3, 3", uniforms);
                    var width = material.getShader(MaterialContext.PARTICLE_MODEL_INSTANCE).getUniform("Width");
                    ctx.check("and reaches the draw", width != null && width.getFloatBuffer().get(0) == 3, 3, width == null ? null : width.getFloatBuffer().get(0));
                    ctx.check("custom data and vertex colours read in an include are uploaded",
                            material.usesCustomData() && material.usesMeshAttributes(), true, material.usesCustomData() + ", " + material.usesMeshAttributes());
                    var plain = new CustomShaderMaterial(SHADER);
                    ctx.check("but not for a shader that has no use for them", !plain.usesCustomData() && !plain.usesMeshAttributes(), false,
                            plain.usesCustomData() + ", " + plain.usesMeshAttributes());
                })
                .teardown("delete the fixtures", ctx -> {
                    for (var path : List.of("shaders/include/" + NAME + ".glsl", "shaders/core/" + NAME + "_instanced.vsh", "shaders/core/" + NAME + "_instanced.json",
                            "shaders/core/" + NAME + ".json", "shaders/core/" + NAME + ".fsh",
                            "textures/uitest_shared/white.png", "textures/uitest_shared/red.png", "textures/uitest_shared",
                            "fx/" + NAME + FX.SUFFIX)) {
                        file(path).delete();
                    }
                    CustomShaderMaterial.releasePrograms();
                });
    }

    private static List<CustomShaderMaterial> reds(TestContext ctx) {
        return List.of(ctx.get("red"), ctx.get("green"));
    }

    private static CustomShaderMaterial material(float... rgb) {
        var tint = new ListTag();
        for (var v : new float[]{rgb[0], rgb[1], rgb[2], 1}) tint.add(FloatTag.valueOf(v));
        var uniforms = new CompoundTag();
        uniforms.put("Tint", tint);
        return load(uniforms, new CompoundTag());
    }

    private static CustomShaderMaterial textured(ResourceLocation texture) {
        var uniforms = new CompoundTag();
        uniforms.putIntArray("Textured", new int[]{1});
        var samplers = new CompoundTag();
        if (texture != null) {
            var sampler = new CompoundTag();
            sampler.putString("type", "texture");
            sampler.putString("resource", texture.toString());
            samplers.put("Tex", sampler);
        }
        return load(uniforms, samplers);
    }

    private static CustomShaderMaterial load(CompoundTag uniforms, CompoundTag samplers) {
        var data = new CompoundTag();
        data.put("uniforms", uniforms);
        data.put("samplers", samplers);
        var tag = new CompoundTag();
        tag.put("shaderData", data);
        var material = new CustomShaderMaterial(SHADER);
        material.deserializeAdditionalNBT(tag, Platform.getFrozenRegistry());
        return material;
    }

    private static void checkColors(TestContext ctx, String what, List<CustomShaderMaterial> materials, List<Integer> colors) {
        var drawn = draw(ctx, materials);
        ctx.check(what, drawn.equals(colors), hex(colors), hex(drawn));
    }

    private static List<String> hex(List<Integer> colors) {
        return colors.stream().map(Integer::toHexString).toList();
    }

    /** Draws the materials in this order, side by side, and reads the middle of each. */
    private static List<Integer> draw(TestContext ctx, List<CustomShaderMaterial> materials) {
        int width = CELL * materials.size();
        var target = new TextureTarget(width, CELL, false, false);
        var colors = new ArrayList<Integer>();
        try (var image = new NativeImage(width, CELL, false)) {
            target.clear(false);
            target.bindWrite(true);
            RenderSystem.backupProjectionMatrix();
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, width, CELL, 0, -1000, 1000), VertexSorting.ORTHOGRAPHIC_Z);
            var modelView = RenderSystem.getModelViewStack();
            modelView.pushMatrix();
            modelView.identity();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
            var graphics = new GuiGraphics(ctx.mc(), ctx.mc().renderBuffers().bufferSource());
            for (int i = 0; i < materials.size(); i++) {
                materials.get(i).preview.draw(graphics, 0, 0, i * CELL, 0, CELL, CELL, 0);
            }
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            target.bindRead();
            image.downloadTexture(0, false);
            for (int i = 0; i < materials.size(); i++) {
                int abgr = image.getPixelRGBA(i * CELL + CELL / 2, CELL / 2);
                colors.add(abgr & 0xff00ff00 | (abgr & 0xff) << 16 | abgr >> 16 & 0xff);
            }
        } finally {
            target.destroyBuffers();
            ctx.mc().getMainRenderTarget().bindWrite(true);
        }
        return colors;
    }

    private static void writeEffect(TestContext ctx, CustomShaderMaterial... materials) {
        var fx = new FX();
        for (var material : materials) {
            var emitter = new ParticleEmitter();
            emitter.config.renderer.setUseGPUInstance(true);
            emitter.config.renderer.getMaterials().clear();
            emitter.config.renderer.getMaterials().add(new MaterialSetting(material));
            fx.getFxData().objects().add(emitter);
        }
        var tag = fx.serializeNBT(Platform.getFrozenRegistry());
        tag.putInt("version", FXProject.VERSION);
        try {
            var file = file("fx/" + NAME + FX.SUFFIX);
            Files.createDirectories(file.getParentFile().toPath());
            NbtIo.writeCompressed(tag, file.toPath());
        } catch (IOException e) {
            ctx.require("the effect was written: " + e, false);
        }
    }

    private static void writeTexture(TestContext ctx, String name, int color) {
        var path = "textures/uitest_shared/" + name + ".png";
        try (var image = new NativeImage(4, 4, false)) {
            image.fillRect(0, 0, 4, 4, color & 0xff00ff00 | (color & 0xff) << 16 | color >> 16 & 0xff);
            Files.createDirectories(file(path).getParentFile().toPath());
            image.writeToFile(file(path).toPath());
        } catch (IOException e) {
            ctx.require("the texture was written: " + e, false);
        }
    }

    private static void writeFragment(TestContext ctx, String color) {
        write(ctx, "shaders/core/" + NAME + ".fsh", FRAGMENT.formatted(color));
    }

    private static void write(TestContext ctx, String path, String content) {
        try {
            Files.createDirectories(file(path).getParentFile().toPath());
            Files.writeString(file(path).toPath(), content);
        } catch (IOException e) {
            ctx.require("the fixture was written: " + e, false);
        }
    }

    private static File file(String path) {
        return new File(LDLib2.getAssetsDir(), Photon.MOD_ID + "/" + path);
    }
}
