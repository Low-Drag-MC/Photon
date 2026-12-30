package com.lowdragmc.photon.client.gameobject.emitter.data.material;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.lowdragmc.lowdraglib2.client.shader.LDProgramDefineManager;
import com.lowdragmc.lowdraglib2.client.shader.LDShaderHolder;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.io.IOException;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.apache.commons.io.IOUtils;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A custom shader's compiled programs, one per define set, shared by every material that draws with it. The programs
 * hold no material's values: each material writes its own right before its draw. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
final class CustomShaderProgram {
    private static final Map<ResourceLocation, CustomShaderProgram> LOADED = new HashMap<>();
    private static final Set<String> GAME_UNIFORMS = Set.of("ModelViewMat", "ProjMat", "TextureMat", "ScreenSize", "ColorModulator",
            "Light0_Direction", "Light1_Direction", "GlintAlpha", "FogStart", "FogEnd", "FogColor", "FogShape", "LineWidth", "GameTime", "ChunkOffset");
    private static final Pattern IMPORT = Pattern.compile("(?m)^\\s*#moj_import\\s*[<\"]([^>\"]+)[>\"]");

    @Getter
    private final ResourceLocation location;
    @Nullable
    private final LDShaderHolder holder;
    /** Each once: a variant that does not compile is the base program again, and closing that twice corrupts the heap. */
    private final Set<ShaderInstance> instances = new HashSet<>();
    /** Why the shader did not compile; blank when it did. */
    @Getter
    private final String error;
    /** The uniforms a material can set, with the shader's defaults. */
    @Getter
    private final List<CustomShaderValues.Declared> uniforms = new ArrayList<>();
    @Getter
    private final List<String> textures = new ArrayList<>();
    /** What a sampler shows as long as nothing else is chosen: {@code "texture"} next to its name in the shader's json. */
    @Getter
    private final Map<String, ResourceLocation> defaultTextures = new HashMap<>();
    @Getter
    private boolean lit;
    @Getter
    private boolean readingSceneColor;
    @Getter
    private boolean readingCustomData;
    @Getter
    private boolean readingMeshAttributes;
    @Getter
    private boolean closed;

    private CustomShaderProgram(ResourceLocation location) {
        this.location = location;
        LDShaderHolder holder = null;
        var error = "";
        try {
            holder = compile();
            describe(holder);
        } catch (Throwable e) {
            Photon.LOGGER.error("Failed to compile shader {}", location, e);
            if (holder != null) holder.close();
            holder = null;
            // Throwable#getMessage() is null for plenty of exceptions, and a blank error reads as none
            var message = e.getMessage();
            error = message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
        }
        this.holder = holder;
        this.error = error;
        if (holder != null) instances.add(holder.baseInstance);
    }

    static CustomShaderProgram of(ResourceLocation location) {
        RenderSystem.assertOnRenderThread();
        var program = LOADED.get(location);
        if (program == null) {
            program = new CustomShaderProgram(location);
            LOADED.put(location, program);
        }
        return program;
    }

    /** Forgets a shader, so its next use compiles it from its files again. */
    static void release(ResourceLocation location) {
        var program = LOADED.remove(location);
        if (program != null) program.close();
    }

    static void releaseAll() {
        if (!RenderSystem.isOnRenderThread()) {
            RenderSystem.recordRenderCall(CustomShaderProgram::releaseAll);
            return;
        }
        LOADED.values().forEach(CustomShaderProgram::close);
        LOADED.clear();
    }

    private void close() {
        closed = true;
        instances.forEach(ShaderInstance::close);
        instances.clear();
    }

    /** The program for a define set, or null when the shader did not compile. */
    @Nullable
    ShaderInstance variant(Set<String> defines) {
        if (holder == null) return null;
        if (defines.isEmpty()) return holder.getShaderInstance();
        releaseLeakedDefines(defines);
        var shader = holder.getShaderInstance(defines);
        instances.add(shader);
        releaseLeakedDefines(defines);
        return shader;
    }

    private LDShaderHolder compile() throws Throwable {
        LDShaderHolder holder;
        releaseLeakedDefines(Set.of());
        try {
            holder = LDShaderHolder.create(location, DefaultVertexFormat.BLOCK);
        } finally {
            releaseLeakedDefines(Set.of());
        }
        if (holder == null) throw new IllegalStateException("Failed to find shader " + location);
        return holder;
    }

    private void describe(LDShaderHolder holder) {
        var file = file();
        var code = code(file);
        var shader = holder.baseInstance;
        // the base program lacks what only other variants use, as whatever hangs on custom data does
        var samplers = new LinkedHashSet<>(shader.getShaderInstanceAccessor().getSamplerNames());
        for (var sampler : listed(file, "samplers")) if (mentions(code, sampler)) samplers.add(name(sampler));
        for (var name : samplers) {
            if (name.equals(LitParticles.SAMPLERS.getFirst())) lit = true;
            if (name.equals("SamplerSceneColor")) readingSceneColor = true;
            if (!holder.isBuiltinSampler(name) && !LitParticles.declares(name)) textures.add(name);
        }
        shader.getShaderInstanceAccessor().getUniformMap().forEach((name, uniform) -> {
            if (!holder.isBuiltinUniform(uniform, shader) && !LitParticles.declares(name)) {
                uniforms.add(new CustomShaderValues.Declared(name, read(uniform)));
            }
        });
        for (var uniform : listed(file, "uniforms")) {
            var name = name(uniform);
            if (shader.getUniform(name) == null && mentions(code, uniform)
                    && !name.startsWith("U_") && !GAME_UNIFORMS.contains(name) && !LitParticles.declares(name)) {
                uniforms.add(new CustomShaderValues.Declared(name, defaults(uniform)));
            }
        }
        readingCustomData = code.contains("photon_custom_data(");
        readingMeshAttributes = code.contains("photon_mesh_");
        for (var sampler : listed(file, "samplers")) {
            var texture = ResourceLocation.tryParse(GsonHelper.getAsString(sampler, "texture", ""));
            if (texture != null && !texture.getPath().isEmpty()) defaultTextures.put(name(sampler), texture);
        }
        attachEngineUniforms(holder);
    }

    private static List<JsonObject> listed(JsonObject file, String what) {
        return GsonHelper.getAsJsonArray(file, what, new JsonArray()).asList().stream().map(JsonElement::getAsJsonObject).toList();
    }

    private static String name(JsonObject listed) {
        return GsonHelper.getAsString(listed, "name");
    }

    private static boolean mentions(String code, JsonObject listed) {
        return Pattern.compile("\\b" + Pattern.quote(name(listed)) + "\\b").matcher(code).find();
    }

    private static Object defaults(JsonObject uniform) {
        var values = GsonHelper.getAsJsonArray(uniform, "values", new JsonArray());
        var floats = new float[GsonHelper.getAsInt(uniform, "count")];
        // a single value stands for all of them
        for (int i = 0; i < floats.length && !values.isEmpty(); i++) floats[i] = values.get(values.size() == 1 ? 0 : i).getAsFloat();
        if (!GsonHelper.getAsString(uniform, "type").equals("int")) return floats;
        var ints = new int[floats.length];
        for (int i = 0; i < ints.length; i++) ints[i] = (int) floats[i];
        return ints;
    }

    /** Both stages with their includes, but for {@code particle.glsl}, which defines everything there is to be used. */
    private static String code(JsonObject file) {
        var code = new StringBuilder();
        var seen = new HashSet<ResourceLocation>();
        seen.add(Photon.id("shaders/include/particle.glsl"));
        for (var stage : List.of("vertex", "fragment")) {
            var shader = ResourceLocation.tryParse(GsonHelper.getAsString(file, stage, ""));
            if (shader != null) gather(shader.withPath(path -> "shaders/core/" + path + (stage.equals("vertex") ? ".vsh" : ".fsh")), seen, code);
        }
        return code.toString();
    }

    private static void gather(ResourceLocation file, Set<ResourceLocation> seen, StringBuilder code) {
        if (!seen.add(file)) return;
        String text;
        try (var reader = Minecraft.getInstance().getResourceManager().openAsReader(file)) {
            text = IOUtils.toString(reader);
        } catch (IOException e) {
            return;
        }
        code.append(text).append('\n');
        for (var include = IMPORT.matcher(text); include.find(); ) {
            var id = ResourceLocation.tryParse(include.group(1));
            if (id != null) gather(id.withPrefix("shaders/include/"), seen, code);
        }
    }

    private JsonObject file() {
        try {
            try (var reader = Minecraft.getInstance().getResourceManager().openAsReader(location.withPath(path -> "shaders/core/" + path + ".json"))) {
                return GsonHelper.parse(reader);
            }
        } catch (IOException | RuntimeException e) {
            return new JsonObject();
        }
    }

    private static Object read(Uniform uniform) {
        if (uniform.getType() <= Uniform.UT_INT4) {
            var ints = new int[uniform.getCount()];
            uniform.getIntBuffer().duplicate().rewind().get(ints);
            return ints;
        }
        var floats = new float[uniform.getCount()];
        uniform.getFloatBuffer().duplicate().rewind().get(floats);
        return floats;
    }

    private static void attachEngineUniforms(LDShaderHolder holder) {
        holder.addDynamicUniform("U_CameraPosition", uniform -> {
            var pipeline = RenderPassPipeline.getCurrent();
            var camera = pipeline == null ? null : pipeline.getCamera();
            var pos = camera == null ? Vec3.ZERO : camera.getPosition();
            uniform.set((float) pos.x, (float) pos.y, (float) pos.z);
        });
        holder.addDynamicUniform("U_InverseProjectionMatrix",
                uniform -> uniform.set(RenderSystem.getProjectionMatrix().invert(new Matrix4f())));
        holder.addDynamicUniform("U_InverseViewMatrix",
                uniform -> uniform.set(RenderSystem.getModelViewMatrix().invert(new Matrix4f())));
        holder.addDynamicUniform("U_ViewPort", uniform -> uniform.set(new Vector4f(
                GlStateManager.Viewport.x(), GlStateManager.Viewport.y(),
                GlStateManager.Viewport.width(), GlStateManager.Viewport.height())));
    }

    /**
     * ⚠️ {@code LDShaderInstance.create} only clears the global program defines when the compile succeeds, and
     * {@code LDShaderHolder} swallows the failure (a variant falls back to the base program). Left set, the
     * defines are compiled into whatever shader is built next, e.g. a CPU-path program built as an instanced one.
     * Checked on both sides of a build: a leak from elsewhere must not get into ours either.
     */
    private void releaseLeakedDefines(Set<String> defines) {
        if (!LDProgramDefineManager.hasProgramDefines()) return;
        Photon.LOGGER.warn("A failed shader compile left the defines {} set, cleared them (around {}{})",
                LDProgramDefineManager.getProgramDefines(), location, defines.isEmpty() ? "" : " " + defines);
        LDProgramDefineManager.clearProgramDefines();
    }
}
