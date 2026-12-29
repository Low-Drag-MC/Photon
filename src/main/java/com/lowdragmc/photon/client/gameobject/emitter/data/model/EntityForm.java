package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.google.common.collect.MapMaker;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.core.mixins.accessor.RenderTypeAccessors;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What an entity is drawn with, in the pose of the latest frame that asked for it. Render thread only. */
public final class EntityForm {
    private record Figure(EntityType<?> type, boolean layers, @Nullable ResourceLocation skin) {
    }

    /** Without what is drawn over the body, and with it. By identity: a preview has entities of the same numbers as the world. */
    private static final Map<Entity, EntityForm[]> FORMS = new MapMaker().weakKeys().makeMap();
    private static final Map<Figure, EntityForm> FIGURES = new HashMap<>();
    private static final Set<EntityType<?>> FAILED = new HashSet<>();

    private PhotonMesh mesh = PhotonMesh.EMPTY;
    private List<List<TextureLayer>> textures = List.of();
    private float[] geometry = {};
    private final Vector3d place = new Vector3d();
    private int pose;
    private int tick = Integer.MIN_VALUE;
    private float partial;

    private EntityForm() {
    }

    /** @param layers whether with what is drawn over its body: armor, what it holds, fur */
    public static EntityForm of(Entity entity, boolean layers) {
        var form = FORMS.computeIfAbsent(entity, any -> new EntityForm[]{new EntityForm(), new EntityForm()})[layers ? 1 : 0];
        var minecraft = Minecraft.getInstance();
        boolean frozen = minecraft.level != null && minecraft.level.tickRateManager().isEntityFrozen(entity);
        float partial = minecraft.getTimer().getGameTimeDeltaPartialTick(!frozen);
        if (form.tick == entity.tickCount && form.partial == partial || entity.isRemoved() && form.tick != Integer.MIN_VALUE) return form;
        form.tick = entity.tickCount;
        form.partial = partial;
        form.take(entity, layers, partial);
        return form;
    }

    /** One of its kind that stands still. A player looks like the one at the screen. Null without a level to be in. */
    @Nullable
    public static EntityForm figure(EntityType<?> type, boolean layers) {
        var player = type == EntityType.PLAYER ? Minecraft.getInstance().player : null;
        // it takes a while to be there
        var figure = new Figure(type, layers, player == null ? null : player.getSkin().texture());
        var known = FIGURES.get(figure);
        if (known != null) return known;
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        var form = new EntityForm();
        var entity = create(type, level);
        if (entity != null) form.take(entity, layers, 1);
        FIGURES.put(figure, form);
        return form;
    }

    static EntityForm empty() {
        return new EntityForm();
    }

    @Nullable
    static Entity create(EntityType<?> type, ClientLevel level) {
        try {
            var player = Minecraft.getInstance().player;
            return straight(type != EntityType.PLAYER || player == null ? type.create(level) : new RemotePlayer(level, player.getGameProfile()) {
                @Override
                public boolean isModelPartShown(PlayerModelPart part) {
                    return player.isModelPartShown(part);
                }
            });
        } catch (Exception e) {
            failed(type, e);
            return null;
        }
    }

    /** New ones look some way or other. */
    @Nullable
    private static Entity straight(@Nullable Entity entity) {
        if (entity == null) return null;
        entity.setYRot(entity.yRotO = 0);
        entity.setXRot(entity.xRotO = 0);
        if (entity instanceof LivingEntity living) {
            living.yHeadRot = living.yHeadRotO = 0;
            living.yBodyRot = living.yBodyRotO = 0;
        }
        return entity;
    }

    private static void failed(EntityType<?> type, Exception e) {
        if (FAILED.add(type)) Photon.LOGGER.error("The model of {} cannot be taken", EntityType.getKey(type), e);
    }

    /** The map would keep their meshes until somebody asks for another one. */
    public static void levelUnloaded(Level level) {
        FORMS.keySet().removeIf(entity -> entity.level() == level);
    }

    /** Textures and models may be others now. */
    public static void clear() {
        FORMS.clear();
        FIGURES.clear();
        FAILED.clear();
        EntityWalk.clear();
        TextureHoles.clear();
    }

    /**
     * As it was when it last changed in more than its pose. A submesh for each texture, that of the body first. What is
     * drawn on the very same faces, like the clothes of a villager, is in one with those.
     */
    public PhotonMesh mesh() {
        return mesh;
    }

    /** Those of each submesh, the lowest first. */
    public List<List<TextureLayer>> textures() {
        return textures;
    }

    ModelTexture.Textured textured() {
        return ModelTexture.of(mesh, textures);
    }

    /** {@link PhotonMesh#geometry()} in the latest pose, from {@link #place()}. */
    public float[] geometry() {
        return geometry;
    }

    /** In the world. */
    public Vector3d place() {
        return place;
    }

    /** When that was, in ticks of the entity's life. */
    public double time() {
        return (double) tick + partial;
    }

    /** Another number for another pose or place. */
    public int pose() {
        return pose;
    }

    void take(Entity entity, boolean layers, float partial) {
        boolean invisible = entity.isInvisible();
        try {
            var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
            var taken = new Taken(layers ? null : renderer.getTextureLocation(entity));
            // it still has a form, and may be invisible because of the very effect
            if (invisible) entity.setInvisible(false);
            var offset = renderer.getRenderOffset(entity, partial);
            renderer.render(entity, Mth.lerp(partial, entity.yRotO, entity.getYRot()), partial, new PoseStack(), taken, LightTexture.FULL_BRIGHT);
            place.set(Mth.lerp(partial, entity.xOld, entity.getX()) + offset.x, Mth.lerp(partial, entity.yOld, entity.getY()) + offset.y,
                    Mth.lerp(partial, entity.zOld, entity.getZ()) + offset.z);
            take(layered(taken.parts.values().stream().filter(Part::hasFaces).toList()));
        } catch (Exception e) {
            failed(entity.getType(), e);
        } finally {
            if (invisible) entity.setInvisible(true);
        }
    }

    private record Look(List<TextureLayer> layers, int corners) {
    }

    /** Faces that lie on others get to be another layer of those: they would flicker, and be picked twice. */
    private static List<Part> layered(List<Part> parts) {
        if (parts.size() < 2) return parts;
        var faces = new LinkedHashMap<Face, Face>();
        boolean any = false;
        for (var part : parts) {
            for (int i = 0; i < part.count(); i += part.corners) {
                var face = new Face(part, i);
                var below = faces.putIfAbsent(face, face);
                if (below == null) continue;
                below.cover(face);
                any = true;
            }
        }
        if (!any) return parts;
        var looks = new LinkedHashMap<Look, Part>();
        for (var face : faces.values()) {
            looks.computeIfAbsent(new Look(face.layers, face.part.corners), look -> new Part(look.layers, true, look.corners)).add(face);
        }
        return List.copyOf(looks.values());
    }

    private void take(List<Part> parts) {
        pose++;
        var points = new FloatArrayList();
        for (var part : parts) points.addAll(part.geometry);
        geometry = points.toFloatArray();
        if (isMadeOf(parts)) return;
        var builder = new PhotonMesh.Builder();
        int first = 0;
        for (var part : parts) {
            for (int i = 0; i < part.count(); i++) {
                int at = i * PhotonMesh.FLOATS_PER_GEOMETRY;
                int vertex = builder.vertex(part.geometry.getFloat(at), part.geometry.getFloat(at + 1), part.geometry.getFloat(at + 2),
                        part.uvs.getFloat(i * 2), part.uvs.getFloat(i * 2 + 1), part.geometry.getFloat(at + 3),
                        part.geometry.getFloat(at + 4), part.geometry.getFloat(at + 5), 1);
                int color = part.colors.getInt(i);
                builder.color(vertex, FastColor.ARGB32.red(color) / 255f, FastColor.ARGB32.green(color) / 255f,
                        FastColor.ARGB32.blue(color) / 255f, FastColor.ARGB32.alpha(color) / 255f);
            }
            for (int v = first; v < first + part.count(); v += part.corners) {
                if (part.corners == 4) builder.quad(v, v + 1, v + 2, v + 3);
                else builder.triangle(v, v + 1, v + 2);
            }
            first += part.count();
            builder.endSubmesh();
        }
        mesh = builder.build();
        textures = parts.stream().map(part -> part.layers).toList();
    }

    private boolean isMadeOf(List<Part> parts) {
        int vertices = parts.stream().mapToInt(Part::count).sum();
        if (mesh.vertexCount() != vertices || textures.size() != parts.size()) return false;
        var colors = mesh.vertexColors();
        int v = 0, triangles = 0;
        for (int p = 0; p < parts.size(); p++) {
            var part = parts.get(p);
            triangles += part.count() / part.corners * (part.corners - 2);
            if (!textures.get(p).equals(part.layers) || parts.size() > 1 && mesh.submeshIndexEnd(p) != triangles * 3) return false;
            for (int i = 0; i < part.count(); i++, v++) {
                int at = PhotonMesh.attributeOffset(v);
                if (mesh.attributes()[at] != part.uvs.getFloat(i * 2) || mesh.attributes()[at + 1] != part.uvs.getFloat(i * 2 + 1)) return false;
                int color = part.colors.getInt(i);
                int c = v * PhotonMesh.FLOATS_PER_COLOR;
                if (colors != null && (colors[c] != FastColor.ARGB32.red(color) / 255f || colors[c + 1] != FastColor.ARGB32.green(color) / 255f
                        || colors[c + 2] != FastColor.ARGB32.blue(color) / 255f || colors[c + 3] != FastColor.ARGB32.alpha(color) / 255f)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Takes in what would be drawn. */
    private static final class Taken implements MultiBufferSource {
        private static final Set<ResourceLocation> GLINTS = Set.of(ItemRenderer.ENCHANTED_GLINT_ENTITY, ItemRenderer.ENCHANTED_GLINT_ITEM);

        private final Map<RenderType, Part> parts = new LinkedHashMap<>();
        @Nullable
        private final ResourceLocation only;

        private Taken(@Nullable ResourceLocation only) {
            this.only = only;
        }

        @Nullable
        private static ResourceLocation texture(RenderType type) {
            if (!(type instanceof RenderTypeAccessors.Type composite)) return null;
            var texture = ((RenderTypeAccessors.State) (Object) composite.photon$state()).photon$textureState();
            // light around it rather than a surface
            if (type.toString().startsWith("RenderType[energy_swirl")) return null;
            return ((RenderTypeAccessors.Texture) texture).photon$texture().orElse(null);
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            // each of them one of its own, ignored or not: a consumer that writes to two does not take the same one twice
            return parts.computeIfAbsent(type, any -> {
                var texture = texture(type);
                boolean faces = type.mode() == VertexFormat.Mode.QUADS || type.mode() == VertexFormat.Mode.TRIANGLES;
                // names, leashes and shadows have no normals
                boolean solid = type.format().contains(VertexFormatElement.NORMAL) && type.format().contains(VertexFormatElement.UV0);
                return new Part(texture == null ? List.of() : List.of(new TextureLayer(texture, -1)), faces && solid && texture != null && !GLINTS.contains(texture) && (only == null || only.equals(texture)),
                        type.mode() == VertexFormat.Mode.TRIANGLES ? 3 : 4);
            });
        }
    }

    /** Equal to one with the same corners in the same places. */
    private static final class Face {
        private final Part part;
        private final int first;
        private final int hash;
        private List<TextureLayer> layers;

        private Face(Part part, int first) {
            this.part = part;
            this.first = first;
            this.layers = part.layers;
            int hash = part.corners;
            for (int i = first; i < first + part.corners; i++) {
                for (int axis = 0; axis < 3; axis++) hash = hash * 31 + Float.hashCode(part.geometry.getFloat(i * PhotonMesh.FLOATS_PER_GEOMETRY + axis));
                hash = (hash * 31 + Float.hashCode(part.uvs.getFloat(i * 2))) * 31 + Float.hashCode(part.uvs.getFloat(i * 2 + 1));
            }
            this.hash = hash;
        }

        /** The colour that would be that of its corners is in the layer then. */
        private TextureLayer layer() {
            return new TextureLayer(part.layers.getFirst().texture(), part.colors.getInt(first));
        }

        private boolean isCovered() {
            return layers != part.layers;
        }

        private void cover(Face face) {
            var all = isCovered() ? new ArrayList<>(layers) : new ArrayList<>(List.of(layer()));
            var next = face.layer();
            if (!all.getLast().equals(next)) all.add(next);
            layers = all;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Face face) || face.hash != hash || face.part.corners != part.corners) return false;
            for (int i = 0; i < part.corners; i++) {
                int a = first + i, b = face.first + i;
                for (int axis = 0; axis < 3; axis++) {
                    if (part.geometry.getFloat(a * PhotonMesh.FLOATS_PER_GEOMETRY + axis) != face.part.geometry.getFloat(b * PhotonMesh.FLOATS_PER_GEOMETRY + axis)) return false;
                }
                if (part.uvs.getFloat(a * 2) != face.part.uvs.getFloat(b * 2) || part.uvs.getFloat(a * 2 + 1) != face.part.uvs.getFloat(b * 2 + 1)) return false;
            }
            return true;
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

    private static final class Part implements VertexConsumer {
        private final List<TextureLayer> layers;
        private final boolean taken;
        private final int corners;
        private final FloatArrayList geometry = new FloatArrayList();
        private final FloatArrayList uvs = new FloatArrayList();
        private final IntArrayList colors = new IntArrayList();

        private Part(List<TextureLayer> layers, boolean taken, int corners) {
            this.layers = layers;
            this.taken = taken;
            this.corners = corners;
        }

        private int count() {
            return colors.size();
        }

        private void add(Face face) {
            var from = face.part;
            geometry.addElements(geometry.size(), from.geometry.elements(), face.first * PhotonMesh.FLOATS_PER_GEOMETRY, corners * PhotonMesh.FLOATS_PER_GEOMETRY);
            uvs.addElements(uvs.size(), from.uvs.elements(), face.first * 2, corners * 2);
            for (int i = 0; i < corners; i++) colors.add(face.isCovered() ? -1 : from.colors.getInt(face.first + i));
        }

        /** Drops what is left over of the last one. */
        private boolean hasFaces() {
            int whole = colors.size() / corners * corners;
            colors.size(whole);
            uvs.size(whole * 2);
            geometry.size(whole * PhotonMesh.FLOATS_PER_GEOMETRY);
            return whole > 0;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (!taken) return this;
            geometry.add(x);
            geometry.add(y);
            geometry.add(z);
            geometry.add(0);
            geometry.add(1);
            geometry.add(0);
            uvs.add(0);
            uvs.add(0);
            colors.add(-1);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            if (taken && !colors.isEmpty()) colors.set(colors.size() - 1, FastColor.ARGB32.color(alpha & 255, red & 255, green & 255, blue & 255));
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            if (taken && !uvs.isEmpty()) {
                uvs.set(uvs.size() - 2, u);
                uvs.set(uvs.size() - 1, v);
            }
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            if (taken && !geometry.isEmpty()) {
                geometry.set(geometry.size() - 3, x);
                geometry.set(geometry.size() - 2, y);
                geometry.set(geometry.size() - 1, z);
            }
            return this;
        }
    }
}
