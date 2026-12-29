package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector2f;
import org.lwjgl.BufferUtils;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.lwjgl.opengl.GL33C.*;

/** Which texels of a texture can be seen. Render thread only. */
record TextureHoles(int width, int height, BitSet seen) {
    /** Reading larger ones takes too long; they count as without holes. */
    private static final int LARGEST = 1024;
    /** What the game does not draw of a creature. */
    private static final int LEAST = 26;
    private static final TextureHoles NONE = new TextureHoles(0, 0, new BitSet());
    private static final Map<ResourceLocation, TextureHoles> KNOWN = new HashMap<>();

    /** The faces that are seen, those without holes with their bounds as those of a sprite, and what is on them. */
    record Seen(PhotonMesh mesh, List<List<TextureLayer>> textures) {
    }

    static void clear() {
        KNOWN.clear();
    }

    private static TextureHoles of(ResourceLocation location) {
        return KNOWN.computeIfAbsent(location, TextureHoles::read);
    }

    private static TextureHoles read(ResourceLocation location) {
        var size = ModelTexture.sizeOf(location);
        if (size.x <= 0 || size.y <= 0 || size.x > LARGEST || size.y > LARGEST) return NONE;
        int texture = GlStateManager._getInteger(GL_TEXTURE_BINDING_2D), buffer = GlStateManager._getInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
        for (int skip : new int[]{GL_PACK_ROW_LENGTH, GL_PACK_SKIP_ROWS, GL_PACK_SKIP_PIXELS}) GlStateManager._pixelStore(skip, 0);
        GlStateManager._pixelStore(GL_PACK_ALIGNMENT, 4);
        GlStateManager._bindTexture(Minecraft.getInstance().getTextureManager().getTexture(location).getId());
        var pixels = BufferUtils.createByteBuffer(size.x * size.y * 4);
        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        GlStateManager._bindTexture(texture);
        glBindBuffer(GL_PIXEL_PACK_BUFFER, buffer);
        var seen = new BitSet(size.x * size.y);
        for (int i = 0; i < size.x * size.y; i++) seen.set(i, (pixels.get(i * 4 + 3) & 255) >= LEAST);
        return new TextureHoles(size.x, size.y, seen);
    }

    private boolean isSeen(double u, double v) {
        return width == 0 || seen.get(Mth.floor(Mth.positiveModulo(v, 1) * height) * width + Mth.floor(Mth.positiveModulo(u, 1) * width));
    }

    /** The share of what lies within the bounds that is seen. */
    private static double share(List<TextureLayer> layers, float[] bounds) {
        var all = layers.stream().map(layer -> of(layer.texture())).toList();
        var lowest = all.getFirst();
        if (all.contains(NONE)) return 1;
        int x0 = Mth.floor(bounds[0] * lowest.width + 1e-3f), x1 = Math.max(x0 + 1, Mth.ceil(bounds[2] * lowest.width - 1e-3f));
        int y0 = Mth.floor(bounds[1] * lowest.height + 1e-3f), y1 = Math.max(y0 + 1, Mth.ceil(bounds[3] * lowest.height - 1e-3f));
        int count = 0;
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
            double u = (x + 0.5) / lowest.width, v = (y + 0.5) / lowest.height;
            if (all.stream().anyMatch(holes -> holes.isSeen(u, v))) count++;
        }
        return count / ((double) (x1 - x0) * (y1 - y0));
    }

    /** Without the parts nobody sees any of, like a hat that is not worn. What is seen of one side has all others as well. */
    static Seen seen(PhotonMesh mesh, List<List<TextureLayer>> textures) {
        int count = mesh.vertexCount();
        var parents = IntStream.range(0, count).toArray();
        var places = new HashMap<Long, Integer>();
        var geometry = mesh.geometry();
        for (int i = 0; i < count; i++) {
            int at = PhotonMesh.geometryOffset(i);
            long place = (Math.round(geometry[at] * 4096.0) * 73856093L ^ Math.round(geometry[at + 1] * 4096.0)) * 19349663L ^ Math.round(geometry[at + 2] * 4096.0);
            var other = places.putIfAbsent(place, i);
            if (other != null) join(parents, i, other);
        }
        var faces = ModelTexture.faces(mesh, textures.size());
        for (var face : faces) for (int corner : face.corners()) join(parents, corner, face.corners()[0]);
        var shown = new BitSet(count);
        for (var face : faces) {
            int part = root(parents, face.corners()[0]);
            if (!shown.get(part) && share(textures.get(face.part()), ModelTexture.bounds(mesh.attributes(), face.corners())) > 0) shown.set(part);
        }
        var builder = new PhotonMesh.Builder();
        var left = new ArrayList<List<TextureLayer>>();
        for (int part = 0; part < textures.size(); part++) {
            int now = part;
            var own = faces.stream().filter(face -> face.part() == now && shown.get(root(parents, face.corners()[0]))).toList();
            if (own.isEmpty()) continue;
            for (var face : own) {
                var corners = face.corners().length == 6 ? new int[]{face.corners()[0], face.corners()[1], face.corners()[2], face.corners()[4]} : face.corners();
                var copies = new int[corners.length];
                for (int i = 0; i < corners.length; i++) copies[i] = copy(builder, mesh, corners[i]);
                if (corners.length == 4) builder.quad(copies[0], copies[1], copies[2], copies[3]);
                else builder.triangle(copies[0], copies[1], copies[2]);
            }
            builder.endSubmesh();
            left.add(textures.get(part));
        }
        var built = builder.build();
        var sprites = new float[built.vertexCount() * PhotonMesh.FLOATS_PER_SPRITE];
        for (var face : ModelTexture.faces(built, left.size())) {
            var bounds = ModelTexture.bounds(built.attributes(), face.corners());
            if (share(left.get(face.part()), bounds) < 0.95) continue;
            for (int corner : face.corners()) System.arraycopy(bounds, 0, sprites, PhotonMesh.spriteOffset(corner), bounds.length);
        }
        return new Seen(built.withSprites(sprites), left);
    }

    private static int copy(PhotonMesh.Builder builder, PhotonMesh mesh, int vertex) {
        int g = PhotonMesh.geometryOffset(vertex), a = PhotonMesh.attributeOffset(vertex), c = vertex * PhotonMesh.FLOATS_PER_COLOR;
        var geometry = mesh.geometry();
        var uv = new Vector2f(mesh.attributes()[a], mesh.attributes()[a + 1]);
        int copy = builder.vertex(geometry[g], geometry[g + 1], geometry[g + 2], uv.x, uv.y, geometry[g + 3], geometry[g + 4], geometry[g + 5], mesh.attributes()[a + 2]);
        var colors = mesh.vertexColors();
        if (colors != null) builder.color(copy, colors[c], colors[c + 1], colors[c + 2], colors[c + 3]);
        return copy;
    }

    private static int root(int[] parents, int of) {
        while (parents[of] != of) of = parents[of] = parents[parents[of]];
        return of;
    }

    private static void join(int[] parents, int a, int b) {
        parents[root(parents, a)] = root(parents, b);
    }
}
