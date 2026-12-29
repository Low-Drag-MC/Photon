package com.lowdragmc.photon.client.vfx.data.mesh;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.PhotonMesh;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.TextureLayer;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.FixedKernels;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuTexture;
import com.mojang.blaze3d.platform.GlStateManager;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Vector2d;
import org.lwjgl.opengl.GL11;

/** The colours of a surface: those parts of its textures that it shows, each a tile of texels in its buffer. */
final class SurfaceTexels {
    /** Of a tile: where its texels are, how many each way, where on the texture it begins and how many there are in all of it. */
    static final int TILE_WORDS = 6;
    /** Of what is larger only so many texels are taken each way. */
    private static final int LARGEST = 128;
    private static final int MOST_TILES = 64;
    /** One that is listed is its face and, in seven bits each, where in the tile it is. */
    private static final int MOST_FACES = 1 << 18;
    private static final int MOST_LISTED = 1 << 20;
    private static final Std140Layout SETTINGS = new Std140Layout().add("fromX", GlslType.INT).add("fromY", GlslType.INT)
            .add("wide", GlslType.INT).add("high", GlslType.INT).add("width", GlslType.INT).add("height", GlslType.INT)
            .add("acrossX", GlslType.INT).add("acrossY", GlslType.INT).add("to", GlslType.INT).add("covers", GlslType.INT).add("tint", GlslType.VEC4);

    private record Texture(int id, int width, int height) {
    }

    private static final class Tile {
        private final List<TextureLayer> layers;
        /** The lowest: a texel is one of that. */
        private final Texture texture;
        private int fromX, fromY, toX, toY;

        private Tile(List<TextureLayer> layers, Texture texture, int fromX, int fromY, int toX, int toY) {
            this.layers = layers;
            this.texture = texture;
            this.fromX = fromX;
            this.fromY = fromY;
            this.toX = toX;
            this.toY = toY;
        }

        private boolean takesIn(Tile other) {
            if (!layers.equals(other.layers)) return false;
            int x0 = Math.min(fromX, other.fromX), y0 = Math.min(fromY, other.fromY);
            int x1 = Math.max(toX, other.toX), y1 = Math.max(toY, other.toY);
            boolean grows = x0 < fromX || y0 < fromY || x1 > toX || y1 > toY;
            if (grows && (x1 - x0 > LARGEST || y1 - y0 > LARGEST)) return false;
            fromX = x0;
            fromY = y0;
            toX = x1;
            toY = y1;
            return true;
        }

        private int width() {
            return Math.min(toX - fromX, LARGEST);
        }

        private int height() {
            return Math.min(toY - fromY, LARGEST);
        }
    }

    private final Map<ResourceLocation, Texture> textures = new HashMap<>();
    private final List<Tile> tiles = new ArrayList<>();
    private final int across;

    /** @param across how many texels each way are listed as one */
    SurfaceTexels(int across) {
        this.across = across;
    }

    /** The number of the tile this face shows a part of, from 1; 0 for none. */
    int show(List<TextureLayer> layers, PhotonMesh mesh, int... corners) {
        var texture = texture(layers.getFirst());
        if (texture.width <= 0 || texture.height <= 0) return 0;
        float u0 = Float.MAX_VALUE, v0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
        for (int corner : corners) {
            int at = PhotonMesh.attributeOffset(corner);
            float u = mesh.attributes()[at], v = mesh.attributes()[at + 1];
            u0 = Math.min(u0, u);
            u1 = Math.max(u1, u);
            v0 = Math.min(v0, v);
            v1 = Math.max(v1, v);
        }
        int x = Mth.floor(u0 * texture.width + 1e-3f), y = Mth.floor(v0 * texture.height + 1e-3f);
        var face = new Tile(layers, texture, x, y, Math.max(x + 1, Mth.ceil(u1 * texture.width - 1e-3f)),
                Math.max(y + 1, Mth.ceil(v1 * texture.height - 1e-3f)));
        for (int i = 0; i < tiles.size(); i++) {
            if (tiles.get(i).takesIn(face)) return i + 1;
        }
        if (tiles.size() == MOST_TILES) return 0;
        tiles.add(face);
        return tiles.size();
    }

    private Texture texture(TextureLayer layer) {
        return textures.computeIfAbsent(layer.texture(), SurfaceTexels::texture);
    }

    private static Texture texture(ResourceLocation location) {
        int id = Minecraft.getInstance().getTextureManager().getTexture(location).getId();
        int bound = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._bindTexture(id);
        var texture = new Texture(id, GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH),
                GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT));
        GlStateManager._bindTexture(bound);
        return texture;
    }

    /**
     * Adds the texels of the tile that the face shows, once {@link #show} went through all of them.
     *
     * @param sizes how many each way are one, in eight bits each, when it is more than one
     */
    void list(IntArrayList list, IntArrayList sizes, int tile, int face, PhotonMesh mesh, int... corners) {
        if (tile == 0 || face >= MOST_FACES) return;
        var shown = tiles.get(tile - 1);
        var at = new Vector2d[3];
        for (int i = 0; i < 3; i++) {
            int a = PhotonMesh.attributeOffset(corners[i]);
            at[i] = new Vector2d((mesh.attributes()[a] * (double) shown.texture.width - shown.fromX) * shown.width() / (shown.toX - shown.fromX),
                    (mesh.attributes()[a + 1] * (double) shown.texture.height - shown.fromY) * shown.height() / (shown.toY - shown.fromY));
        }
        double area = side(at[0], at[1], at[2].x, at[2].y);
        if (Math.abs(area) < 1e-9) return;
        if (area < 0) at = new Vector2d[]{at[0], at[2], at[1]};
        int x0 = Math.max(0, Mth.floor(Math.min(at[0].x, Math.min(at[1].x, at[2].x)))), y0 = Math.max(0, Mth.floor(Math.min(at[0].y, Math.min(at[1].y, at[2].y))));
        int x1 = Math.min(shown.width(), Mth.ceil(Math.max(at[0].x, Math.max(at[1].x, at[2].x)))), y1 = Math.min(shown.height(), Mth.ceil(Math.max(at[0].y, Math.max(at[1].y, at[2].y))));
        for (int y = y0; y < y1; y += across) for (int x = x0; x < x1; x += across) {
            int wide = Math.min(across, x1 - x), high = Math.min(across, y1 - y);
            if (!within(at, x + wide * 0.5, y + high * 0.5) || list.size() >= MOST_LISTED) continue;
            list.add(face << 14 | y << 7 | x);
            if (across > 1) sizes.add(high << 8 | wide);
        }
    }

    private static double side(Vector2d a, Vector2d b, double x, double y) {
        return (b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x);
    }

    /** One on the line between two faces is in one of them. */
    private static boolean within(Vector2d[] corners, double x, double y) {
        for (int i = 0; i < 3; i++) {
            var a = corners[i];
            var b = corners[(i + 1) % 3];
            double side = side(a, b, x, y);
            if (Math.abs(side) < 1e-4 ? !(b.y > a.y + 1e-6 || Math.abs(b.y - a.y) <= 1e-6 && b.x > a.x) : side < 0) return false;
        }
        return true;
    }

    int tiles() {
        return tiles.size();
    }

    int texels() {
        return tiles.stream().mapToInt(tile -> tile.width() * tile.height()).sum();
    }

    /** @param from where in the array of the buffer the texels begin */
    void describe(int[] words, int at, int from) {
        for (var tile : tiles) {
            words[at] = from;
            words[at + 1] = tile.width() | tile.height() << 16;
            words[at + 2] = Float.floatToRawIntBits((float) tile.fromX / tile.texture.width);
            words[at + 3] = Float.floatToRawIntBits((float) tile.fromY / tile.texture.height);
            words[at + 4] = Float.floatToRawIntBits((float) tile.texture.width * tile.width() / (tile.toX - tile.fromX));
            words[at + 5] = Float.floatToRawIntBits((float) tile.texture.height * tile.height() / (tile.toY - tile.fromY));
            from += tile.width() * tile.height();
            at += TILE_WORDS;
        }
    }

    /** @param from where in the buffer the texels begin, in words */
    void copy(CommandList commands, GpuBuffer surface, int from) {
        for (var tile : tiles) {
            for (int layer = 0; layer < tile.layers.size(); layer++) copy(commands, surface, tile, layer, from);
            from += tile.width() * tile.height();
        }
    }

    private void copy(CommandList commands, GpuBuffer surface, Tile tile, int layer, int to) {
        int tint = tile.layers.get(layer).tint();
        var settings = commands.uniforms(SETTINGS.size(), (buffer, base) -> {
            SETTINGS.putInts(buffer, base, "fromX", tile.fromX);
            SETTINGS.putInts(buffer, base, "fromY", tile.fromY);
            SETTINGS.putInts(buffer, base, "wide", tile.toX - tile.fromX);
            SETTINGS.putInts(buffer, base, "high", tile.toY - tile.fromY);
            SETTINGS.putInts(buffer, base, "width", tile.width());
            SETTINGS.putInts(buffer, base, "height", tile.height());
            SETTINGS.putInts(buffer, base, "acrossX", tile.texture.width);
            SETTINGS.putInts(buffer, base, "acrossY", tile.texture.height);
            SETTINGS.putInts(buffer, base, "to", to);
            SETTINGS.putInts(buffer, base, "covers", layer);
            SETTINGS.put(buffer, base, "tint", FastColor.ARGB32.red(tint) / 255f, FastColor.ARGB32.green(tint) / 255f,
                    FastColor.ARGB32.blue(tint) / 255f, FastColor.ARGB32.alpha(tint) / 255f);
        });
        commands.kernel(FixedKernels.get("vfx_texels", "VFX_TEXELS", "SOURCE_SLOT " + GpuDevice.FIRST_TEXTURE_SLOT))
                .storage(0, surface.all(), GpuAccess.READ_WRITE).uniform(0, settings)
                .texture(GpuDevice.FIRST_TEXTURE_SLOT, new GpuTexture(texture(tile.layers.get(layer)).id, false, true))
                .dispatch(Mth.positiveCeilDiv(tile.width(), 8), Mth.positiveCeilDiv(tile.height(), 8), 1);
    }
}
