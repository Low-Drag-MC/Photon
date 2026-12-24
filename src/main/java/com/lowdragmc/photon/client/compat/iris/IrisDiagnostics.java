package com.lowdragmc.photon.client.compat.iris;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Human-readable dump of the resolved shader-pack layout.
 *
 * <p>This is the tool for the pack-compatibility matrix: because resolution no longer has to happen
 * inside the particle draw, a whole pack can be characterised with no FX on screen at all.
 */
public final class IrisDiagnostics {

    private IrisDiagnostics() {
    }

    public static List<String> report(@Nullable IrisFrameTarget target) {
        List<String> lines = new ArrayList<>();
        if (!IrisCompat.isModInstalled()) {
            lines.add("Iris is not installed — Photon is on its plain render path.");
            return lines;
        }
        lines.add("iris %s   pack \"%s\"   inUse=%s   shadowPass=%s"
                .formatted(orUnknown(IrisCompat.irisVersion()), orUnknown(IrisCompat.packName()),
                        IrisCompat.isUsingShaderPack(), IrisCompat.isShadowPass()));
        if (target == null) {
            lines.add("no frame target resolved — Photon renders on the plain path");
            var reason = IrisCompat.lastFailure();
            if (reason != null) lines.add("reason         " + reason);
            appendDegradations(lines);
            return lines;
        }

        lines.add("source         %s".formatted(IrisCompat.hasInRenderTarget()
                ? "the last world particle pass" : "a live probe (no particle pass has run yet)"));
        lines.add("program        %s -> \"%s\"   phase=%s"
                .formatted(target.shaderKey(), target.programName(), target.phase()));
        lines.add("draw buffers");
        var buffers = target.drawBuffers();
        for (int i = 0; i < buffers.size(); i++) {
            var buffer = buffers.get(i);
            lines.add("  %d  colortex%-2d %-5s %s%s".formatted(i, buffer.colortex(), buffer.alt() ? "alt" : "main",
                    buffer.format(), buffer.colortex() == target.sceneColortex() ? "   (scene colour)" : ""));
        }
        lines.add("primary        %s   %dx%d   %s".formatted(colortex(target.primaryColortex()), target.width(),
                target.height(), target.format()));
        lines.add("classification floatFormat=%s  accumulates=%s  drawBuffers=%d  (all three must hold "
                .formatted(target.format() != null && IrisFrameTarget.isFloat(target.format()), target.accumulates(),
                        buffers.size())
                + "to composite in place)");
        lines.add("scene colour   %s   primaryIsSceneColor=%s"
                .formatted(colortex(target.sceneColortex()), target.primaryIsSceneColor() ? "YES" : "NO"));
        lines.add("composite      %s   %s".formatted(target.compositeMode(), switch (target.compositeMode()) {
            case PREMULTIPLIED_ACCUM, SCENE_REPLACE ->
                    "ONE / ONE_MINUS_SRC_ALPHA into the pack target, alphaWrite="
                            + !target.primaryIsSceneColor();
            case AFTER_PACK -> "held back, blended onto the finished frame after the pack's passes";
            case DISABLED -> "FX are not drawn under this pack";
            case AUTO -> "(unreachable — AUTO is a configured value, never a resolved one)";
        }));
        lines.add("buffers        renderTargets %dx%d".formatted(target.bufferWidth(), target.bufferHeight()));
        appendDegradations(lines);
        return lines;
    }

    /** Two lines for the persistent overlay. */
    public static List<String> compact(@Nullable IrisFrameTarget target) {
        if (target == null) {
            return List.of("Photon/Iris: plain path (pack \"%s\")".formatted(orUnknown(IrisCompat.packName())));
        }
        return List.of(
                "Photon/Iris: %s -> %s".formatted(IrisCompat.packName(),
                        colortex(target.primaryColortex())),
                "  %s  scene=%s  %dx%d  degraded=%d".formatted(target.compositeMode(),
                        target.primaryIsSceneColor() ? "yes" : "no",
                        target.width(), target.height(), IrisCompat.degradations().size()));
    }

    private static void appendDegradations(List<String> lines) {
        var degradations = IrisCompat.degradations();
        if (degradations.isEmpty()) return;
        lines.add("degradations");
        degradations.forEach((code, message) -> lines.add("  [%s] %s".formatted(code, message)));
    }

    private static String colortex(int index) {
        return index < 0 ? "none" : "colortex" + index;
    }

    private static String orUnknown(String value) {
        return value == null || value.isEmpty() ? "?" : value;
    }
}
