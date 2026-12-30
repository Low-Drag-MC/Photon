package com.lowdragmc.photon.client.gpu;

import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ResourceLocationException;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.apache.commons.io.IOUtils;
import org.jetbrains.annotations.Nullable;

public final class ShaderSource {
    private static final Map<ResourceLocation, String> INCLUDES = new ConcurrentHashMap<>();

    private ShaderSource() {
    }

    /** For a resource reload. */
    public static void reload() {
        INCLUDES.clear();
    }

    /** {@code assets/<namespace>/shaders/compute/<path>.glsl} with {@code defines} right after its version. */
    public static String kernel(ResourceLocation id, String... defines) throws ComputeCompileException {
        var sb = new StringBuilder();
        for (var define : defines) {
            sb.append("#define ").append(define).append('\n');
        }
        return kernelWith(id, sb.toString());
    }

    /** The same with whole lines of code there. */
    public static String kernelWith(ResourceLocation id, String head) throws ComputeCompileException {
        String source;
        try {
            source = read(id.withPath("shaders/compute/" + id.getPath() + ".glsl"));
        } catch (IOException e) {
            throw new ComputeCompileException(id.getPath(), String.valueOf(e), "");
        }
        int line = source.indexOf('\n') + 1;
        return resolve(id.getPath(), source.substring(0, line) + head + source.substring(line));
    }

    /**
     * Puts {@code #moj_import <namespace:path>} lines' files, from {@code shaders/include}, in their place. The lines
     * are counted through, so what the driver says of one is about that line of the result.
     *
     * @param label what the kernel is called when one of them is not there
     */
    public static String resolve(String label, String source) throws ComputeCompileException {
        if (!source.contains("#moj_import")) return source;
        var imported = new HashSet<String>();
        var missing = new ArrayList<String>(0);
        var whole = String.join("", new GlslPreprocessor() {
            @Override
            @Nullable
            public String applyImport(boolean useFullPath, String directory) {
                if (!imported.add(directory)) return null;
                try {
                    var file = ResourceLocation.parse(directory).withPrefix("shaders/include/");
                    var known = INCLUDES.get(file);
                    if (known == null) INCLUDES.put(file, known = read(file));
                    return known;
                } catch (IOException | ResourceLocationException e) {
                    missing.add(directory);
                    return null;
                }
            }
        }.process(source));
        if (!missing.isEmpty()) {
            var name = missing.getFirst();
            int line = 1 + (int) source.substring(0, Math.max(source.indexOf(name), 0)).chars().filter(c -> c == '\n').count();
            throw new ComputeCompileException(label, new ComputeCompileException.Complaint(line, "there is no " + name), source);
        }
        return whole.replaceAll("(?m)^#line .*$", "");
    }

    private static String read(ResourceLocation file) throws IOException {
        try (var stream = Minecraft.getInstance().getResourceManager().open(file)) {
            return IOUtils.toString(stream, StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }
}
