package com.lowdragmc.photon.client.fx.fxpack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.ResourceLocationException;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.model.geometry.UnbakedGeometryHelper;

/** The files a json model is made of. */
@OnlyIn(Dist.CLIENT)
final class ModelFiles {
    private final Function<ResourceLocation, String> text;
    private final Set<ResourceLocation> files = new LinkedHashSet<>();

    private ModelFiles(Function<ResourceLocation, String> text) {
        this.text = text;
    }

    static ResourceLocation json(ResourceLocation model) {
        return model.withPath(path -> "models/" + path + ".json");
    }

    /**
     * Its json, the models it is derived from or put together of, the OBJ files a loader reads for it, and the
     * textures of them all.
     *
     * @param text what a file says, null for one that is not at hand
     * @throws RuntimeException for a json that cannot be read
     */
    static Set<ResourceLocation> of(ResourceLocation model, Function<ResourceLocation, String> text) {
        var gathered = new ModelFiles(text);
        gathered.model(model.toString());
        return gathered.files;
    }

    private void model(String name) {
        var model = ResourceLocation.tryParse(name);
        if (model == null || model.getPath().isEmpty() || model.getPath().startsWith("builtin/") || !files.add(json(model))) return;
        var said = text.apply(json(model));
        if (said != null) read(JsonParser.parseString(said).getAsJsonObject());
    }

    /** Models are put inside of each other by loaders, and by the overrides of an item. */
    private void read(JsonObject json) {
        for (var entry : json.entrySet()) {
            var value = entry.getValue();
            switch (entry.getKey()) {
                case "elements", "display" -> { }
                case "textures" -> value.getAsJsonObject().asMap().values().stream()
                        .filter(GsonHelper::isStringValue).forEach(texture -> texture(texture.getAsString()));
                case "parent", "model" -> {
                    if (!GsonHelper.isStringValue(value)) inside(value);
                    else if (value.getAsString().endsWith(".obj")) obj(value.getAsString(), GsonHelper.getAsString(json, "mtl_override", null));
                    else model(value.getAsString());
                }
                default -> inside(value);
            }
        }
    }

    private void inside(JsonElement value) {
        if (value instanceof JsonObject json) read(json);
        else if (value.isJsonArray()) value.getAsJsonArray().forEach(this::inside);
    }

    private void obj(String name, String otherMaterials) {
        var obj = ResourceLocation.tryParse(name);
        if (obj == null || !files.add(obj)) return;
        if (otherMaterials != null) materials(obj, otherMaterials);
        else lines(obj, "mtllib", library -> materials(obj, library));
    }

    private void materials(ResourceLocation obj, String name) {
        var folder = obj.getPath().substring(0, obj.getPath().lastIndexOf('/') + 1);
        var library = name.contains(":") ? ResourceLocation.tryParse(name) : ResourceLocation.tryBuild(obj.getNamespace(), folder + name);
        if (library != null && files.add(library)) lines(library, "map_Kd", this::texture);
    }

    private void lines(ResourceLocation file, String keyword, Consumer<String> then) {
        var said = text.apply(file);
        if (said == null) return;
        said.lines().map(line -> line.strip().split("\\s+")).filter(line -> line.length > 1 && line[0].equals(keyword))
                .forEach(line -> then.accept(line[line.length - 1]));
    }

    private void texture(String name) {
        if (name.startsWith("#")) return;
        try {
            files.add(UnbakedGeometryHelper.resolveDirtyMaterial(name, null).texture().withPath(path -> "textures/" + path + ".png"));
        } catch (ResourceLocationException ignored) {
            // the path of a disk it was made on
        }
    }
}
