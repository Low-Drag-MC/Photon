package com.lowdragmc.photon.client.compat.iris;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The active pipeline's composite chain as the cut hook sees it: every pass in order, then
 * {@link CompositeCuts#FINAL}, with the colortex halves each one reads.
 *
 * @param colortex       index = K; texture names are 0 for targets the pack never created
 * @param passes         the composite passes in execution order, then the final pass
 * @param firedLastFrame whether any cut hook ran during the last finished frame
 * @param seenLastFrame  pass names the hook saw during the last finished frame, in order
 */
public record CompositeCutLayout(String pack, int bufferWidth, int bufferHeight, List<Target> colortex,
                                 int depthtex0, int depthtex1, int depthtex2, List<Pass> passes,
                                 boolean firedLastFrame, List<String> seenLastFrame) {

    /**
     * @param main main texture, 0 when the target does not exist
     * @param alt  alt texture, 0 when the target does not exist
     */
    public record Target(int colortex, int main, int alt, int internalFormat, int width, int height,
                         boolean integerFormat) {
        public boolean exists() {
            return main != 0;
        }
    }

    /**
     * @param index        position in Iris' pass list, -1 for the final pass
     * @param computeOnly  a slot with only compute shaders: no framebuffer, no draw
     * @param readsFromAlt the colortex numbers the pass reads from their alt half; null when unknown
     * @param samples      the colortex numbers the pass's programs actually reference as a sampler or
     *                     image (the compiler drops unused ones); null when unknown
     */
    public record Pass(String name, int index, boolean computeOnly, @Nullable Set<Integer> readsFromAlt,
                       @Nullable Set<Integer> samples) {
    }

    public @Nullable Pass pass(String name) {
        for (var pass : passes) {
            if (pass.name().equals(name)) return pass;
        }
        return null;
    }

    /** {@code colortexK} as {@code passName} will read it, or null when the pass, the target or the half is unknown. */
    public @Nullable CompositeCutTexture resolve(String passName, int k) {
        var pass = pass(passName);
        if (pass == null || pass.readsFromAlt() == null || k < 0 || k >= colortex.size()) return null;
        var target = colortex.get(k);
        if (!target.exists()) return null;
        boolean alt = pass.readsFromAlt().contains(k);
        return new CompositeCutTexture(k, alt ? target.alt() : target.main(), alt, target.internalFormat(),
                target.width(), target.height(), target.integerFormat());
    }

    /**
     * The read set of the pass at {@code index}. A compute-only slot records none, but it cannot flip
     * anything either, so it reads what the next drawing pass reads — or, past the last one, what the
     * final pass reads.
     */
    public static <S> @Nullable S readsFromAltAt(List<? extends @Nullable S> declared, int index,
                                                 @Nullable S finalReads) {
        for (int i = index; i < declared.size(); i++) {
            S reads = declared.get(i);
            if (reads != null) return reads;
        }
        return finalReads;
    }

    public JsonObject toJson() {
        var json = new JsonObject();
        json.addProperty("pack", pack);
        json.addProperty("bufferWidth", bufferWidth);
        json.addProperty("bufferHeight", bufferHeight);
        var targets = new JsonArray();
        for (var target : colortex) {
            var entry = new JsonObject();
            entry.addProperty("colortex", target.colortex());
            entry.addProperty("main", target.main());
            entry.addProperty("alt", target.alt());
            entry.addProperty("format", IrisDiagnostics.formatFormat(target.internalFormat()));
            entry.addProperty("width", target.width());
            entry.addProperty("height", target.height());
            targets.add(entry);
        }
        json.add("colortex", targets);
        var depth = new JsonArray();
        depth.add(depthtex0);
        depth.add(depthtex1);
        depth.add(depthtex2);
        json.add("depthtex", depth);
        var passList = new JsonArray();
        for (var pass : passes) {
            var entry = new JsonObject();
            entry.addProperty("name", pass.name());
            entry.addProperty("index", pass.index());
            entry.addProperty("computeOnly", pass.computeOnly());
            entry.add("readsFromAlt", toJson(pass.readsFromAlt()));
            entry.add("samples", toJson(pass.samples()));
            passList.add(entry);
        }
        json.add("passes", passList);
        json.addProperty("firedLastFrame", firedLastFrame);
        var seen = new JsonArray();
        seenLastFrame.forEach(seen::add);
        json.add("seenLastFrame", seen);
        return json;
    }

    public List<String> toLines() {
        List<String> lines = new ArrayList<>();
        lines.add("pack \"%s\"   buffers %dx%d   depthtex0/1/2 = %d/%d/%d   last frame: %s".formatted(
                pack, bufferWidth, bufferHeight, depthtex0, depthtex1, depthtex2,
                firedLastFrame ? String.join(" ", seenLastFrame) : "hook did not fire"));
        for (var target : colortex) {
            if (!target.exists()) continue;
            lines.add("  colortex%-2d main=%-5d alt=%-5d %-16s %dx%d".formatted(target.colortex(), target.main(),
                    target.alt(), IrisDiagnostics.formatFormat(target.internalFormat()), target.width(),
                    target.height()));
        }
        for (var pass : passes) {
            lines.add("  %-14s #%-3d %s readsFromAlt=%s samples=%s".formatted(pass.name(), pass.index(),
                    pass.computeOnly() ? "compute" : "draw   ", sorted(pass.readsFromAlt()), sorted(pass.samples())));
        }
        return lines;
    }

    @Override
    public String toString() {
        return String.join("\n", toLines());
    }

    private static JsonElement toJson(@Nullable Set<Integer> set) {
        if (set == null) return JsonNull.INSTANCE;
        var array = new JsonArray();
        for (int value : new TreeSet<>(set)) array.add(value);
        return array;
    }

    private static @Nullable Set<Integer> sorted(@Nullable Set<Integer> set) {
        return set == null ? null : new TreeSet<>(set);
    }
}
