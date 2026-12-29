package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.google.common.collect.MapMaker;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.postfx.runtime.SceneBlit;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2i;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL33C.*;

/** What is drawn on a model, all of it in one texture. Render thread only. */
public final class ModelTexture {
    /** Of what is larger, like an atlas, only the parts that are seen are taken. */
    private static final int LARGEST_TILE = 256;
    private static final int LARGEST = 8192;
    private static final int GAP = 1;

    /** @param corners those of its one or two triangles */
    record Face(int part, int[] corners) {
    }

    /** @param mesh the model with its UVs in the texture, and the sprites it has moved there */
    public record Textured(PhotonMesh mesh, ModelTexture texture) {
    }

    private static final class Tile {
        private final List<TextureLayer> layers;
        /** The lowest layer has as many texels in all, and those from here to there are seen. */
        private final Vector2i size;
        private int fromX, fromY, toX, toY;
        private int x, y;

        private Tile(List<TextureLayer> layers, Vector2i size, int fromX, int fromY, int toX, int toY) {
            this.layers = layers;
            this.size = size;
            this.fromX = fromX;
            this.fromY = fromY;
            this.toX = toX;
            this.toY = toY;
        }

        private boolean takesIn(Tile other) {
            if (!layers.equals(other.layers)) return false;
            int x0 = Math.min(fromX, other.fromX), y0 = Math.min(fromY, other.fromY), x1 = Math.max(toX, other.toX), y1 = Math.max(toY, other.toY);
            boolean grows = x0 < fromX || y0 < fromY || x1 > toX || y1 > toY;
            if (grows && (x1 - x0 > LARGEST_TILE || y1 - y0 > LARGEST_TILE)) return false;
            fromX = x0;
            fromY = y0;
            toX = x1;
            toY = y1;
            return true;
        }

        private int width() {
            return toX - fromX;
        }

        private int height() {
            return toY - fromY;
        }
    }

    private static final class Handle implements AutoCloseable {
        private int id;

        @Override
        public void close() {
            if (id != 0) GlStateManager._deleteTexture(id);
            id = 0;
        }
    }

    // by identity
    private static final Map<PhotonMesh, Textured> KNOWN = new MapMaker().weakKeys().makeMap();

    /** The texture is this one as it is. */
    @Nullable
    private final ResourceLocation only;
    private final List<Tile> tiles;
    private final int width, height;
    private final Handle handle = new Handle();

    private ModelTexture(@Nullable ResourceLocation only, List<Tile> tiles, int width, int height) {
        this.only = only;
        this.tiles = tiles;
        this.width = width;
        this.height = height;
        AutoCloseCleaner.registerRenderThread(this, handle);
    }

    /** @param layers what is on each submesh, the lowest first; no two of its faces share a corner */
    static Textured of(PhotonMesh mesh, List<List<TextureLayer>> layers) {
        return KNOWN.computeIfAbsent(mesh.topology(), topology -> texture(topology, layers));
    }

    private static Textured texture(PhotonMesh mesh, List<List<TextureLayer>> layers) {
        var sizes = new HashMap<ResourceLocation, Vector2i>();
        var tiles = new ArrayList<Tile>();
        var faces = new ArrayList<Face>();
        var shownIn = new ArrayList<Tile>();
        for (var face : faces(mesh, layers.size())) {
            var stack = colored(layers.get(face.part), mesh.vertexColors(), face.corners[0]);
            var size = sizes.computeIfAbsent(stack.getFirst().texture(), ModelTexture::sizeOf);
            if (size.x <= 0 || size.y <= 0) continue;
            var bounds = bounds(mesh.attributes(), face.corners);
            int x = Mth.floor(bounds[0] * size.x + 1e-3f), y = Mth.floor(bounds[1] * size.y + 1e-3f);
            var shown = new Tile(stack, size, x, y, Math.max(x + 1, Mth.ceil(bounds[2] * size.x - 1e-3f)), Math.max(y + 1, Mth.ceil(bounds[3] * size.y - 1e-3f)));
            if (shown.width() > LARGEST || shown.height() > LARGEST) continue;
            var tile = tiles.stream().filter(other -> other.takesIn(shown)).findFirst().orElse(null);
            if (tile == null) tiles.add(tile = shown);
            shownIn.add(tile);
            faces.add(face);
        }
        var first = tiles.isEmpty() ? null : tiles.getFirst().layers;
        boolean plain = first != null && first.size() == 1 && first.getFirst().tint() == -1 && tiles.stream().allMatch(tile -> tile.layers.equals(first));
        var place = plain ? null : arrange(tiles);
        var texture = plain ? new ModelTexture(first.getFirst().texture(), List.of(), 0, 0)
                : new ModelTexture(null, place == null ? List.of() : List.copyOf(tiles), place == null ? 0 : place.x, place == null ? 0 : place.y);
        var attributes = mesh.attributes().clone();
        var sprites = mesh.spriteBounds().clone();
        for (int i = 0; i < faces.size(); i++) {
            var tile = shownIn.get(i);
            var corners = faces.get(i).corners;
            if (!plain && place != null) {
                for (int corner : corners) {
                    int at = PhotonMesh.attributeOffset(corner);
                    attributes[at] = (mesh.attributes()[at] * tile.size.x - tile.fromX + tile.x) / place.x;
                    attributes[at + 1] = (mesh.attributes()[at + 1] * tile.size.y - tile.fromY + tile.y) / place.y;
                }
            }
            if (sprites.length == 0 || !PhotonMesh.hasSprite(sprites, corners[0])) continue;
            var bounds = bounds(attributes, corners);
            for (int corner : corners) System.arraycopy(bounds, 0, sprites, PhotonMesh.spriteOffset(corner), bounds.length);
        }
        return new Textured(mesh.withTexture(attributes, sprites), texture);
    }

    /** What lies over nothing else has its colour at its corners. */
    private static List<TextureLayer> colored(List<TextureLayer> layers, float @Nullable [] colors, int corner) {
        if (layers.size() > 1 || colors == null) return layers;
        int at = corner * PhotonMesh.FLOATS_PER_COLOR;
        int color = FastColor.ARGB32.colorFromFloat(colors[at + 3], colors[at], colors[at + 1], colors[at + 2]);
        return List.of(new TextureLayer(layers.getFirst().texture(), FastColor.ARGB32.multiply(layers.getFirst().tint(), color)));
    }

    static List<Face> faces(PhotonMesh mesh, int parts) {
        var faces = new ArrayList<Face>();
        for (int part = 0; part < parts; part++) {
            int to = parts == 1 ? mesh.triangleCount() : mesh.submeshIndexEnd(part) / 3;
            for (int triangle = parts == 1 ? 0 : mesh.submeshIndexStart(part) / 3; triangle < to; ) {
                int count = mesh.quadPaired(triangle) && triangle + 1 < to ? 2 : 1;
                faces.add(new Face(part, Arrays.copyOfRange(mesh.indices(), triangle * 3, (triangle + count) * 3)));
                triangle += count;
            }
        }
        return faces;
    }

    static float[] bounds(float[] attributes, int[] corners) {
        var bounds = new float[]{Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int corner : corners) {
            int at = PhotonMesh.attributeOffset(corner);
            for (int axis = 0; axis < 2; axis++) {
                bounds[axis] = Math.min(bounds[axis], attributes[at + axis]);
                bounds[axis + 2] = Math.max(bounds[axis + 2], attributes[at + axis]);
            }
        }
        return bounds;
    }

    /** In rows, the highest first. Null when there is nothing, or no room for it. */
    @Nullable
    private static Vector2i arrange(List<Tile> tiles) {
        if (tiles.isEmpty()) return null;
        long area = tiles.stream().mapToLong(tile -> (long) (tile.width() + GAP) * (tile.height() + GAP)).sum();
        int width = Math.max(tiles.stream().mapToInt(Tile::width).max().orElse(1), Mth.ceil(Math.sqrt(area)));
        int x = 0, y = 0, row = 0;
        for (var tile : tiles.stream().sorted(Comparator.comparingInt(Tile::height).reversed()).toList()) {
            if (x > 0 && x + tile.width() > width) {
                x = 0;
                y += row + GAP;
                row = 0;
            }
            tile.x = x;
            tile.y = y;
            x += tile.width() + GAP;
            row = Math.max(row, tile.height());
        }
        return width > LARGEST || y + row > LARGEST ? null : new Vector2i(width, y + row);
    }

    public static Vector2i sizeOf(ResourceLocation location) {
        int id = Minecraft.getInstance().getTextureManager().getTexture(location).getId();
        int bound = GlStateManager._getInteger(GL_TEXTURE_BINDING_2D);
        GlStateManager._bindTexture(id);
        var size = new Vector2i(GlStateManager._getTexLevelParameter(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH), GlStateManager._getTexLevelParameter(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT));
        GlStateManager._bindTexture(bound);
        return size;
    }

    /** 0 when there is none. Draws it when it is asked for the first time, so not between a shader and its draw. */
    public int id() {
        if (only != null) return Minecraft.getInstance().getTextureManager().getTexture(only).getId();
        if (handle.id == 0 && !tiles.isEmpty()) draw();
        return handle.id;
    }

    private void draw() {
        var shader = PhotonShaders.getModelLayerShader();
        if (shader == null) return;
        int bound = GlStateManager.getBoundFramebuffer();
        int x = GlStateManager.Viewport.x(), y = GlStateManager.Viewport.y(), wide = GlStateManager.Viewport.width(), high = GlStateManager.Viewport.height();
        handle.id = GlStateManager._genTexture();
        GlStateManager._bindTexture(handle.id);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        int frame = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL_FRAMEBUFFER, frame);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, handle.id, 0);
        RenderSystem.colorMask(true, true, true, true);
        glClearBufferfv(GL_COLOR, 0, new float[4]);
        for (var tile : tiles) {
            RenderSystem.viewport(tile.x, tile.y, tile.width(), tile.height());
            for (int layer = 0; layer < tile.layers.size(); layer++) {
                var shown = tile.layers.get(layer);
                shader.setSampler("Layer", Minecraft.getInstance().getTextureManager().getTexture(shown.texture()));
                shader.safeGetUniform("Corner").set((float) (tile.fromX - tile.x), (float) (tile.fromY - tile.y));
                shader.safeGetUniform("Texels").set((float) tile.size.x, (float) tile.size.y);
                shader.safeGetUniform("Tint").set(FastColor.ARGB32.red(shown.tint()) / 255f, FastColor.ARGB32.green(shown.tint()) / 255f,
                        FastColor.ARGB32.blue(shown.tint()) / 255f, FastColor.ARGB32.alpha(shown.tint()) / 255f);
                shader.apply();
                GlStateManager._disableDepthTest();
                GlStateManager._disableCull();
                GlStateManager._colorMask(true, true, true, true);
                if (layer == 0) GlStateManager._disableBlend();
                else {
                    GlStateManager._enableBlend();
                    GlStateManager._blendEquation(GL_FUNC_ADD);
                    GlStateManager._blendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
                }
                SceneBlit.drawFullscreenQuad();
                shader.clear();
            }
        }
        GlStateManager._enableBlend();
        RenderSystem.defaultBlendFunc();
        GlStateManager._enableDepthTest();
        GlStateManager._enableCull();
        GlStateManager._glBindFramebuffer(GL_FRAMEBUFFER, bound);
        GlStateManager._glDeleteFramebuffers(frame);
        RenderSystem.viewport(x, y, wide, high);
    }
}
