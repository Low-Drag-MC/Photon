package com.lowdragmc.photon.client.gameobject.collider;

import com.lowdragmc.lowdraglib2.client.utils.RenderBufferUtils;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import oshi.util.tuples.Pair;

import java.util.ArrayList;
import java.util.List;

/** Wireframes for colliders and collision debugging, drawn through the editor's after-world hook. */
@OnlyIn(Dist.CLIENT)
public final class CollisionGizmos {
    private static final int SEGMENTS = 24;

    private CollisionGizmos() {
    }

    /** The collider's outline in its own local space. */
    public static List<Pair<Vector3f, Vector3f>> colliderLines(ColliderConfig.Shape shape, Vector3f size, float radius) {
        var lines = new ArrayList<Pair<Vector3f, Vector3f>>();
        switch (shape) {
            case Plane -> {
                // a 2x2 patch with a grid, and the facing direction
                for (int i = -2; i <= 2; i++) {
                    float offset = i * 0.5f;
                    lines.add(new Pair<>(new Vector3f(-1, 0, offset), new Vector3f(1, 0, offset)));
                    lines.add(new Pair<>(new Vector3f(offset, 0, -1), new Vector3f(offset, 0, 1)));
                }
                lines.add(new Pair<>(new Vector3f(), new Vector3f(0, 0.75f, 0)));
                lines.add(new Pair<>(new Vector3f(0, 0.75f, 0), new Vector3f(0.12f, 0.6f, 0)));
                lines.add(new Pair<>(new Vector3f(0, 0.75f, 0), new Vector3f(-0.12f, 0.6f, 0)));
            }
            case Box -> box(lines, size.x / 2, size.y / 2, size.z / 2);
            case Sphere -> {
                circle(lines, radius, 0);
                circle(lines, radius, 1);
                circle(lines, radius, 2);
            }
            case Capsule -> lines.addAll(capsuleLines(new Vector3f(0, 1, 0), radius, radius));
        }
        return lines;
    }

    /** Capsule wireframe centered at origin along unit {@code axis}, with segment {@code halfLength} and {@code radius}. */
    public static List<Pair<Vector3f, Vector3f>> capsuleLines(Vector3f axis, float halfLength, float radius) {
        var lines = new ArrayList<Pair<Vector3f, Vector3f>>();
        if (!(radius > 0f)) return lines;
        var w = new Vector3f(axis);
        if (w.lengthSquared() < 1e-8f) w.set(0, 1, 0);
        else w.normalize();
        var ref = Math.abs(w.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        var u = new Vector3f(w).cross(ref).normalize();
        var v = new Vector3f(w).cross(u).normalize();

        if (halfLength <= 1e-5f) {
            ring(lines, new Vector3f(), u, v, radius);
            ring(lines, new Vector3f(), u, w, radius);
            ring(lines, new Vector3f(), v, w, radius);
            return lines;
        }

        var top = new Vector3f(w).mul(halfLength);
        var bot = new Vector3f(w).mul(-halfLength);
        ring(lines, top, u, v, radius);
        ring(lines, bot, u, v, radius);

        Vector3f[] dirs = {u, new Vector3f(u).negate(), v, new Vector3f(v).negate()};
        for (var d : dirs) {
            lines.add(new Pair<>(
                    new Vector3f(bot).fma(radius, d),
                    new Vector3f(top).fma(radius, d)));
        }

        arc(lines, top, u, w, radius);
        arc(lines, top, v, w, radius);
        var negW = new Vector3f(w).negate();
        arc(lines, bot, u, negW, radius);
        arc(lines, bot, v, negW, radius);
        return lines;
    }

    private static void ring(List<Pair<Vector3f, Vector3f>> lines, Vector3f center, Vector3f a, Vector3f b, float r) {
        for (int i = 0; i < SEGMENTS; i++) {
            float t0 = Mth.TWO_PI * i / SEGMENTS;
            float t1 = Mth.TWO_PI * (i + 1) / SEGMENTS;
            lines.add(new Pair<>(
                    new Vector3f(center).fma(r * Mth.cos(t0), a).fma(r * Mth.sin(t0), b),
                    new Vector3f(center).fma(r * Mth.cos(t1), a).fma(r * Mth.sin(t1), b)));
        }
    }

    private static void arc(List<Pair<Vector3f, Vector3f>> lines, Vector3f center, Vector3f horiz, Vector3f pole, float r) {
        int half = SEGMENTS / 2;
        for (int i = 0; i < half; i++) {
            float t0 = Mth.PI * i / half;
            float t1 = Mth.PI * (i + 1) / half;
            lines.add(new Pair<>(
                    new Vector3f(center).fma(r * Mth.cos(t0), horiz).fma(r * Mth.sin(t0), pole),
                    new Vector3f(center).fma(r * Mth.cos(t1), horiz).fma(r * Mth.sin(t1), pole)));
        }
    }

    public static void box(List<Pair<Vector3f, Vector3f>> lines, float x, float y, float z) {
        Vector3f[] c = {
                new Vector3f(-x, -y, -z), new Vector3f(x, -y, -z), new Vector3f(x, -y, z), new Vector3f(-x, -y, z),
                new Vector3f(-x, y, -z), new Vector3f(x, y, -z), new Vector3f(x, y, z), new Vector3f(-x, y, z)};
        int[][] edges = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        for (var edge : edges) lines.add(new Pair<>(new Vector3f(c[edge[0]]), new Vector3f(c[edge[1]])));
    }

    private static void circle(List<Pair<Vector3f, Vector3f>> lines, float radius, int axis) {
        for (int i = 0; i < SEGMENTS; i++) {
            lines.add(new Pair<>(point(radius, axis, Mth.TWO_PI * i / SEGMENTS),
                    point(radius, axis, Mth.TWO_PI * (i + 1) / SEGMENTS)));
        }
    }

    private static Vector3f point(float radius, int axis, float angle) {
        float c = radius * Mth.cos(angle), s = radius * Mth.sin(angle);
        return switch (axis) {
            case 0 -> new Vector3f(0, s, c);
            case 1 -> new Vector3f(c, 0, s);
            default -> new Vector3f(c, s, 0);
        };
    }

    public static void draw(PoseStack poseStack, List<Pair<Vector3f, Vector3f>> lines, int color, float width) {
        if (lines.isEmpty()) return;
        RenderSystem.enableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
        var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
        RenderSystem.lineWidth(width);
        RenderBufferUtils.drawEdges(poseStack, buffer, lines, color);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
    }
}
