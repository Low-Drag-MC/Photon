package com.lowdragmc.photon.client.compat.iris;

import com.google.gson.JsonObject;
import com.lowdragmc.photon.Photon;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Measures the composite chain from the outside, for sweeping shader packs: paint a known colour into a
 * colortex at a chosen cut, read back what a colortex and the depth textures hold at a cut, and dump the
 * pass/buffer layout.
 *
 * <p>Rects are normalised to the texture they apply to, origin bottom-left as in {@code gl_FragCoord}.
 * A pack that renders into a lower-left share of the screen (TAAU) keeps it in that share; the caller
 * decides. Every result is also logged as one line, {@code [photon-cut] <json>}, with a {@code kind}
 * field.
 *
 * <p>All entry points are render thread only. Requests are counted down per frame in which a cut ran,
 * so one aimed at a pass the pack does not have still expires. With no shader pack in use everything
 * pending is dropped at the next frame end, and with a pack whose cuts never come after
 * {@value #MAX_FRAMES_WITHOUT_CUT} frames of the world.
 */
public final class CompositeCutProbe {

    public static final int DEFAULT_TIMEOUT_FRAMES = 30;
    static final int MAX_FRAMES_WITHOUT_CUT = 600;

    // full-screen reads go in strips so a 4K float readback does not need a 130 MB buffer
    private static final int MAX_FLOATS_PER_READ = 1 << 20;

    private static final List<ArmedMarker> MARKERS = new ArrayList<>();
    private static final List<PendingReadback> READBACKS = new ArrayList<>();
    // completed off the GL path, at frame end, so callbacks never run inside the pack's chain
    private static final List<PendingReadback> FINISHED = new ArrayList<>();
    private static long frame;
    private static int framesWithoutCut;
    private static int colourReadFramebuffer;
    private static int depthReadFramebuffer;

    private CompositeCutProbe() {
    }

    /**
     * A solid rect written straight into the half of {@code colortex} that {@code pass} reads. The value
     * lands as-is (no blending, no encoding), so the colour is in whatever space the pack keeps that
     * buffer in. Alpha is left alone unless {@code writeAlpha}: many packs keep data there.
     */
    public record Marker(String pass, int colortex, float r, float g, float b, float a, boolean writeAlpha,
                         float minX, float minY, float maxX, float maxY) {

        public static Marker rgb(String pass, int colortex, float r, float g, float b,
                                 float minX, float minY, float maxX, float maxY) {
            return new Marker(pass, colortex, r, g, b, 1f, false, minX, minY, maxX, maxY);
        }

        JsonObject toJson() {
            var json = new JsonObject();
            json.addProperty("pass", pass);
            json.addProperty("colortex", colortex);
            json.addProperty("r", r);
            json.addProperty("g", g);
            json.addProperty("b", b);
            json.addProperty("a", a);
            json.addProperty("writeAlpha", writeAlpha);
            json.addProperty("minX", minX);
            json.addProperty("minY", minY);
            json.addProperty("maxX", maxX);
            json.addProperty("maxY", maxY);
            return json;
        }
    }

    /** A marker drawn at every matching cut until its frames run out or {@link #disarm()}. */
    public static final class ArmedMarker {
        private final Marker marker;
        private int framesLeft;
        private boolean sawCut;
        private int draws;
        private @Nullable String problem;

        private ArmedMarker(Marker marker, int frames) {
            this.marker = marker;
            this.framesLeft = frames;
        }

        /** How many cuts it was drawn at so far. */
        public int draws() {
            return draws;
        }

        /** Why the last matching cut could not draw it, or null. */
        public @Nullable String problem() {
            return problem;
        }

        public void disarm() {
            if (MARKERS.remove(this)) finish("disarmed");
        }

        private void finish(String reason) {
            var json = marker.toJson();
            json.addProperty("reason", reason);
            json.addProperty("draws", draws);
            if (problem != null) json.addProperty("problem", problem);
            log("marker_done", json);
        }

        private void fail(String reason) {
            if (!reason.equals(problem)) {
                problem = reason;
                var json = marker.toJson();
                json.addProperty("problem", reason);
                log("marker_skipped", json);
            }
        }
    }

    /**
     * Averages over the requested rect at one cut, taken before anything is drawn there.
     *
     * @param found   false when the cut never came or the texture could not be read; see {@code problem}
     * @param texture the colortex half that was read, null if unresolved
     * @param depth0  average {@code depthtex0} over the same normalised rect, NaN when unavailable
     * @param frame   the probe's frame counter when it was taken
     */
    public record Readback(String pass, int colortex, boolean found, @Nullable String problem,
                           @Nullable CompositeCutTexture texture, int x, int y, int width, int height,
                           float r, float g, float b, float a,
                           float depth0, float depth1, float depth2, long frame) {

        public JsonObject toJson() {
            var json = new JsonObject();
            json.addProperty("pass", pass);
            json.addProperty("colortex", colortex);
            json.addProperty("found", found);
            if (problem != null) json.addProperty("problem", problem);
            if (texture != null) {
                json.addProperty("texture", texture.texture());
                json.addProperty("alt", texture.alt());
                json.addProperty("format", IrisDiagnostics.formatFormat(texture.internalFormat()));
                json.addProperty("textureWidth", texture.width());
                json.addProperty("textureHeight", texture.height());
            }
            json.addProperty("x", x);
            json.addProperty("y", y);
            json.addProperty("width", width);
            json.addProperty("height", height);
            addFloat(json, "r", r);
            addFloat(json, "g", g);
            addFloat(json, "b", b);
            addFloat(json, "a", a);
            addFloat(json, "depth0", depth0);
            addFloat(json, "depth1", depth1);
            addFloat(json, "depth2", depth2);
            json.addProperty("frame", frame);
            return json;
        }
    }

    private static final class PendingReadback {
        final String pass;
        final int colortex;
        final float minX, minY, maxX, maxY;
        final CompletableFuture<Readback> future = new CompletableFuture<>();
        int framesLeft;
        boolean sawCut;
        @Nullable Readback result;

        PendingReadback(String pass, int colortex, float minX, float minY, float maxX, float maxY, int frames) {
            this.pass = pass;
            this.colortex = colortex;
            this.minX = minX;
            this.minY = minY;
            this.maxX = maxX;
            this.maxY = maxY;
            this.framesLeft = frames;
        }

        Readback missed(String problem, @Nullable CompositeCutTexture texture) {
            return new Readback(pass, colortex, false, problem, texture, 0, 0, 0, 0,
                    Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, frame);
        }
    }

    /// Requests

    /** Draws {@code marker} at every matching cut for {@code frames} frames, or until disarmed when {@code frames <= 0}. */
    public static ArmedMarker arm(Marker marker, int frames) {
        var armed = new ArmedMarker(marker, frames);
        if (!isArmed()) framesWithoutCut = 0;
        MARKERS.add(armed);
        var json = marker.toJson();
        json.addProperty("frames", frames);
        log("marker_armed", json);
        return armed;
    }

    public static void disarmAll() {
        for (var armed : List.copyOf(MARKERS)) {
            armed.disarm();
        }
    }

    public static CompletableFuture<Readback> readback(String pass, int colortex,
                                                       float minX, float minY, float maxX, float maxY) {
        return readback(pass, colortex, minX, minY, maxX, maxY, DEFAULT_TIMEOUT_FRAMES);
    }

    /**
     * Reads {@code colortex} at the next {@code pass} cut, before markers or listeners draw there. The
     * future completes at the end of that frame — or with {@code found == false} once
     * {@code timeoutFrames} frames with a cut have passed without one.
     */
    public static CompletableFuture<Readback> readback(String pass, int colortex,
                                                       float minX, float minY, float maxX, float maxY,
                                                       int timeoutFrames) {
        var request = new PendingReadback(pass, colortex, minX, minY, maxX, maxY, Math.max(1, timeoutFrames));
        if (!isArmed()) framesWithoutCut = 0;
        READBACKS.add(request);
        return request.future;
    }

    /** The active layout, also logged as one line; null without an Iris shader pipeline. */
    public static @Nullable CompositeCutLayout dump() {
        var layout = CompositeCuts.layout();
        if (layout == null) {
            var json = new JsonObject();
            json.addProperty("pack", IrisCompat.packName());
            json.addProperty("problem", "no Iris shader pipeline");
            log("layout", json);
        } else {
            log("layout", layout.toJson());
        }
        return layout;
    }

    /// Hook side

    static boolean isArmed() {
        return !MARKERS.isEmpty() || !READBACKS.isEmpty();
    }

    /** Counts the cut towards every pending request's timeout; true when one of them is aimed at it. */
    static boolean onCut(String passName) {
        if (!isArmed()) return false;
        boolean wanted = false;
        for (int i = 0; i < MARKERS.size(); i++) {
            var armed = MARKERS.get(i);
            armed.sawCut = true;
            wanted |= armed.marker.pass().equals(passName);
        }
        for (int i = 0; i < READBACKS.size(); i++) {
            var request = READBACKS.get(i);
            request.sawCut = true;
            wanted |= request.pass.equals(passName);
        }
        return wanted;
    }

    static void beforeListeners(CompositeCutContext context) {
        for (int i = 0; i < READBACKS.size(); i++) {
            var request = READBACKS.get(i);
            if (!request.pass.equals(context.passName())) continue;
            request.result = read(request, context);
            log("readback", request.result.toJson());
            READBACKS.remove(i--);
            FINISHED.add(request);
        }
    }

    static void afterListeners(CompositeCutContext context) {
        for (var armed : MARKERS) {
            if (armed.marker.pass().equals(context.passName())) {
                draw(armed, context);
            }
        }
    }

    static void onFrameEnd(boolean cutRan) {
        frame++;
        if (!isArmed() && FINISHED.isEmpty()) return;
        endFrame(IrisCompat.isUsingShaderPack(), cutRan, Minecraft.getInstance().level != null);
    }

    static void endFrame(boolean packInUse, boolean cutRan, boolean inWorld) {
        if (cutRan) {
            framesWithoutCut = 0;
        } else if (inWorld) {
            framesWithoutCut++;
        }
        String noCuts = !packInUse ? "no shader pack in use"
                : framesWithoutCut >= MAX_FRAMES_WITHOUT_CUT ? "the hook did not fire" : null;
        for (int i = 0; i < MARKERS.size(); i++) {
            var armed = MARKERS.get(i);
            if (noCuts != null) {
                MARKERS.remove(i--);
                armed.finish(noCuts);
            } else if (armed.sawCut) {
                armed.sawCut = false;
                if (armed.framesLeft > 0 && --armed.framesLeft == 0) {
                    MARKERS.remove(i--);
                    armed.finish("frames elapsed");
                }
            }
        }
        for (int i = 0; i < READBACKS.size(); i++) {
            var request = READBACKS.get(i);
            String problem = noCuts;
            if (problem == null && request.sawCut) {
                request.sawCut = false;
                if (--request.framesLeft == 0) problem = "pass did not run";
            }
            if (problem != null) {
                READBACKS.remove(i--);
                request.result = request.missed(problem, null);
                log("readback", request.result.toJson());
                FINISHED.add(request);
            }
        }
        // a callback may queue the next request: complete from a copy
        var finished = List.copyOf(FINISHED);
        FINISHED.clear();
        for (var request : finished) {
            request.future.complete(request.result);
        }
    }

    /// GL

    private static void draw(ArmedMarker armed, CompositeCutContext context) {
        var marker = armed.marker;
        var texture = context.colortex(marker.colortex());
        if (texture == null) {
            armed.fail("colortex" + marker.colortex() + " is not resolved at this cut");
            return;
        }
        if (texture.integerFormat()) {
            armed.fail("colortex" + marker.colortex() + " has an integer format");
            return;
        }
        int framebuffer = context.framebuffer(texture.texture());
        if (framebuffer == 0) {
            armed.fail("no marker framebuffer for colortex" + marker.colortex());
            return;
        }
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
        if (GlStateManager.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            armed.fail("the marker framebuffer is incomplete");
            return;
        }
        int[] rect = pixelRect(marker.minX(), marker.minY(), marker.maxX(), marker.maxY(),
                texture.width(), texture.height());
        // a scissored clear writes the value exactly: no shader, no blend, no vertex state to disturb
        float[] clearColor = new float[4];
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, clearColor);
        RenderSystem.colorMask(true, true, true, marker.writeAlpha());
        RenderSystem.enableScissor(rect[0], rect[1], rect[2], rect[3]);
        GlStateManager._clearColor(marker.r(), marker.g(), marker.b(), marker.a());
        GlStateManager._clear(GL11.GL_COLOR_BUFFER_BIT, false);
        GlStateManager._clearColor(clearColor[0], clearColor[1], clearColor[2], clearColor[3]);
        RenderSystem.disableScissor();
        RenderSystem.colorMask(true, true, true, true);
        armed.problem = null;
        if (armed.draws++ == 0) {
            var json = marker.toJson();
            json.addProperty("texture", texture.texture());
            json.addProperty("alt", texture.alt());
            json.addProperty("format", IrisDiagnostics.formatFormat(texture.internalFormat()));
            json.addProperty("x", rect[0]);
            json.addProperty("y", rect[1]);
            json.addProperty("width", rect[2]);
            json.addProperty("height", rect[3]);
            json.addProperty("frame", frame);
            log("marker_drawn", json);
        }
    }

    private static Readback read(PendingReadback request, CompositeCutContext context) {
        var texture = context.colortex(request.colortex);
        if (texture == null) {
            return request.missed("colortex" + request.colortex + " is not resolved at this cut", null);
        }
        if (texture.integerFormat()) {
            return request.missed("colortex" + request.colortex + " has an integer format", texture);
        }
        int[] rect = pixelRect(request.minX, request.minY, request.maxX, request.maxY,
                texture.width(), texture.height());
        float[] rgba = readColour(texture.texture(), rect);
        if (rgba == null) {
            return request.missed("colortex" + request.colortex + " could not be attached for reading", texture);
        }
        int[] depthRect = pixelRect(request.minX, request.minY, request.maxX, request.maxY,
                context.bufferWidth(), context.bufferHeight());
        return new Readback(request.pass, request.colortex, true, null, texture,
                rect[0], rect[1], rect[2], rect[3], rgba[0], rgba[1], rgba[2], rgba[3],
                readDepth(context.depthTexture(0), depthRect), readDepth(context.depthTexture(1), depthRect),
                readDepth(context.depthTexture(2), depthRect), frame);
    }

    private static float @Nullable [] readColour(int texture, int[] rect) {
        if (colourReadFramebuffer == 0) colourReadFramebuffer = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, colourReadFramebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, texture, 0);
        try {
            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
            if (GlStateManager.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                return null;
            }
            return readAverage(rect, GL11.GL_RGBA, 4);
        } finally {
            // never keep a pack texture attached: it would outlive a pipeline reload
            GlStateManager._glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, 0, 0);
        }
    }

    private static float readDepth(int texture, int[] rect) {
        if (texture == 0) return Float.NaN;
        if (depthReadFramebuffer == 0) {
            depthReadFramebuffer = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, depthReadFramebuffer);
            GL11.glDrawBuffer(GL11.GL_NONE);
            GL11.glReadBuffer(GL11.GL_NONE);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, depthReadFramebuffer);
        // a packed depth-stencil texture attaches either way on most drivers; fall back when one refuses
        int attachment = GL30.GL_DEPTH_ATTACHMENT;
        GlStateManager._glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, attachment, GL11.GL_TEXTURE_2D, texture, 0);
        try {
            if (GlStateManager.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                GlStateManager._glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, attachment, GL11.GL_TEXTURE_2D, 0, 0);
                attachment = GL30.GL_DEPTH_STENCIL_ATTACHMENT;
                GlStateManager._glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, attachment, GL11.GL_TEXTURE_2D,
                        texture, 0);
                if (GlStateManager.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                    return Float.NaN;
                }
            }
            return readAverage(rect, GL11.GL_DEPTH_COMPONENT, 1)[0];
        } finally {
            GlStateManager._glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, attachment, GL11.GL_TEXTURE_2D, 0, 0);
        }
    }

    /** Average of each channel over {@code rect} of the bound read framebuffer, as floats. */
    private static float[] readAverage(int[] rect, int format, int channels) {
        int packBuffer = GlStateManager._getInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        int alignment = GlStateManager._getInteger(GL11.GL_PACK_ALIGNMENT);
        int rowLength = GlStateManager._getInteger(GL11.GL_PACK_ROW_LENGTH);
        int skipRows = GlStateManager._getInteger(GL11.GL_PACK_SKIP_ROWS);
        int skipPixels = GlStateManager._getInteger(GL11.GL_PACK_SKIP_PIXELS);
        if (packBuffer != 0) GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, 4);
        GlStateManager._pixelStore(GL11.GL_PACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_PACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_PACK_SKIP_PIXELS, 0);
        int width = rect[2];
        int rowsPerRead = Math.max(1, MAX_FLOATS_PER_READ / (width * channels));
        ByteBuffer pixels = MemoryUtil.memAlloc(Math.min(rowsPerRead, rect[3]) * width * channels * Float.BYTES);
        double[] sum = new double[channels];
        try {
            for (int row = 0; row < rect[3]; row += rowsPerRead) {
                int rows = Math.min(rowsPerRead, rect[3] - row);
                pixels.clear();
                GlStateManager._readPixels(rect[0], rect[1] + row, width, rows, format, GL11.GL_FLOAT, pixels);
                var floats = pixels.asFloatBuffer();
                int count = rows * width;
                for (int i = 0; i < count; i++) {
                    for (int c = 0; c < channels; c++) {
                        sum[c] += floats.get(i * channels + c);
                    }
                }
            }
        } finally {
            MemoryUtil.memFree(pixels);
            GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, alignment);
            GlStateManager._pixelStore(GL11.GL_PACK_ROW_LENGTH, rowLength);
            GlStateManager._pixelStore(GL11.GL_PACK_SKIP_ROWS, skipRows);
            GlStateManager._pixelStore(GL11.GL_PACK_SKIP_PIXELS, skipPixels);
            if (packBuffer != 0) GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, packBuffer);
        }
        float[] average = new float[channels];
        double pixelCount = (double) width * rect[3];
        for (int c = 0; c < channels; c++) {
            average[c] = (float) (sum[c] / pixelCount);
        }
        return average;
    }

    /**
     * {@code {x, y, width, height}} in pixels of a texture of the given size, at least one pixel, covering
     * every pixel the normalised rect touches.
     */
    static int[] pixelRect(float minX, float minY, float maxX, float maxY, int width, int height) {
        int x0 = clamp((int) Math.floor(Math.min(minX, maxX) * width), 0, width - 1);
        int y0 = clamp((int) Math.floor(Math.min(minY, maxY) * height), 0, height - 1);
        // the epsilon keeps an exact edge (k / size) from spilling into the next pixel
        int x1 = clamp((int) Math.ceil(Math.max(minX, maxX) * width - 1e-3), x0 + 1, width);
        int y1 = clamp((int) Math.ceil(Math.max(minY, maxY) * height - 1e-3), y0 + 1, height);
        return new int[]{x0, y0, x1 - x0, y1 - y0};
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static void addFloat(JsonObject json, String key, float value) {
        // JSON has no NaN; absent means unavailable
        if (!Float.isNaN(value)) json.addProperty(key, value);
    }

    private static void log(String kind, JsonObject payload) {
        var json = new JsonObject();
        json.addProperty("kind", kind);
        json.addProperty("pack", IrisCompat.packName());
        payload.entrySet().forEach(entry -> json.add(entry.getKey(), entry.getValue()));
        Photon.LOGGER.info("[photon-cut] {}", json);
    }
}
