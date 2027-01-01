package com.lowdragmc.photon.client.fx.fxpack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import net.minecraft.FileUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.ClientHooks;

/** The files a hand-written core shader is made of. */
@OnlyIn(Dist.CLIENT)
final class ShaderFiles {
    private static final Pattern IMPORT = Pattern.compile("#\\s*moj_import\\s*(?:\"([^\"]*)\"|<([^>]*)>)");
    private static final Map<String, String> STAGES = Map.of("vertex", ".vsh", "fragment", ".fsh", "geometry", ".gsh");

    private ShaderFiles() {
    }

    static ResourceLocation json(ResourceLocation shader) {
        return shader.withPath(path -> "shaders/core/" + path + ".json");
    }

    /**
     * Its json, its programs with all they import, and the textures it begins with.
     *
     * @param text what a file says, null for one that is not at hand
     * @throws RuntimeException for a json that cannot be read
     */
    static Set<ResourceLocation> of(ResourceLocation shader, Function<ResourceLocation, String> text) {
        var files = new LinkedHashSet<ResourceLocation>();
        files.add(json(shader));
        var said = text.apply(json(shader));
        if (said == null) return files;
        var json = JsonParser.parseString(said).getAsJsonObject();
        STAGES.forEach((stage, suffix) -> {
            var program = ResourceLocation.tryParse(GsonHelper.getAsString(json, stage, ""));
            if (program == null || program.getPath().isEmpty()) return;
            var file = program.withPath(path -> "shaders/core/" + path + suffix);
            // what is imported imports from where the program is, too
            gather(file, FileUtil.getFullResourcePath(file.getPath()), text, files);
        });
        for (var sampler : GsonHelper.getAsJsonArray(json, "samplers", new JsonArray())) {
            if (!(sampler instanceof JsonObject listed)) continue;
            var texture = ResourceLocation.tryParse(GsonHelper.getAsString(listed, "texture", ""));
            if (texture != null && texture.getPath().endsWith(".png")) files.add(texture);
        }
        return files;
    }

    private static void gather(ResourceLocation file, String folder, Function<ResourceLocation, String> text, Set<ResourceLocation> files) {
        if (!files.add(file)) return;
        var said = text.apply(file);
        if (said == null) return;
        for (var found = IMPORT.matcher(said); found.find(); ) {
            boolean beside = found.group(1) != null;
            gather(ClientHooks.getShaderImportLocation(folder, beside, beside ? found.group(1) : found.group(2)), folder, text, files);
        }
    }
}
