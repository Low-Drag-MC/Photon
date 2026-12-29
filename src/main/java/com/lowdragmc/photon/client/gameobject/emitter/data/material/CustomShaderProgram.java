package com.lowdragmc.photon.client.gameobject.emitter.data.material;

import com.google.gson.JsonArray;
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
import net.minecraft.server.packs.resources.ResourceManager;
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
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A custom shader's compiled programs, one per define set, shared by every material that draws with it. The programs
 * hold no material's values: each material writes its own right before its draw. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
final class CustomShaderProgram {
    private static final Map<ResourceLocation, CustomShaderProgram> LOADED = new HashMap<>();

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
        var shader = holder.baseInstance;
        for (var name : shader.getShaderInstanceAccessor().getSamplerNames()) {
            if (name.equals(LitParticles.SAMPLERS.getFirst())) lit = true;
            if (name.equals("SamplerSceneColor")) readingSceneColor = true;
            if (!holder.isBuiltinSampler(name) && !LitParticles.declares(name)) textures.add(name);
        }
        shader.getShaderInstanceAccessor().getUniformMap().forEach((name, uniform) -> {
            if (!holder.isBuiltinUniform(uniform, shader) && !LitParticles.declares(name)) {
                uniforms.add(new CustomShaderValues.Declared(name, read(uniform)));
            }
        });
        var file = file();
        readingCustomData = vertexShaderHas(file, "photon_custom_data(");
        for (var sampler : GsonHelper.getAsJsonArray(file, "samplers", new JsonArray())) {
            var texture = ResourceLocation.tryParse(GsonHelper.getAsString(sampler.getAsJsonObject(), "texture", ""));
            if (texture != null && !texture.getPath().isEmpty()) defaultTextures.put(GsonHelper.getAsString(sampler.getAsJsonObject(), "name"), texture);
        }
        attachEngineUniforms(holder);
    }

    /** By its text: a variant that has no use for it leaves the sampler out of its program. */
    private boolean vertexShaderHas(JsonObject file, String text) {
        try {
            var resources = Minecraft.getInstance().getResourceManager();
            return read(resources, ResourceLocation.parse(GsonHelper.getAsString(file, "vertex")), ".vsh").contains(text);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private JsonObject file() {
        try {
            return GsonHelper.parse(read(Minecraft.getInstance().getResourceManager(), location, ".json"));
        } catch (IOException | RuntimeException e) {
            return new JsonObject();
        }
    }

    private static String read(ResourceManager resources, ResourceLocation shader, String suffix) throws IOException {
        try (var reader = resources.openAsReader(shader.withPath(path -> "shaders/core/" + path + suffix))) {
            return IOUtils.toString(reader);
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
