package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.lowdragmc.photon.client.gameobject.emitter.data.model.skin.VertexAnimationBake;
import com.lowdragmc.photon.core.mixins.accessor.WalkAnimationStateAccessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import org.jetbrains.annotations.Nullable;

/** One kind of entity as it moves its limbs, from a pose back to the same one. */
final class EntityWalk {
    /** What the game counts for one step with both legs of most kinds. */
    private static final float STRIDE = Mth.TWO_PI / 0.6662f;
    /** Among which to look for the ticks, or the way, after which a movement begins anew. */
    private static final float LONGEST = 130, SHORTEST = 2, STEP = 0.5f, FINE = 0.02f;
    /** How far off the pose may be then, as a share of how much it moves: to be the same one, and at most. */
    private static final float SAME = 0.02f, TOLERANCE = 0.08f;
    private static final int MOST = 256;

    private interface Movement {
        void pose(float at);
    }

    /** @param ticks how long what does not depend on walking takes, 0 to find that out */
    record Key(EntityType<?> type, boolean layers, boolean flies, int frames, float ticks) {
    }

    private static final Map<Key, EntityWalk> KNOWN = new HashMap<>();

    static final EntityWalk NONE = new EntityWalk(PhotonMesh.EMPTY, List.of(), null, 1, 1, 0);

    final PhotonMesh mesh;
    final List<List<TextureLayer>> textures;
    /** As a {@link VertexAnimation} has it; null when the kind has no form or no two poses of the same faces. */
    final float @Nullable [] table;
    /** Poses until everything is as it was, and what it does until then: steps with both legs, and ticks of what moves by itself. */
    final int frames, steps;
    final float ticks;

    private EntityWalk(PhotonMesh mesh, List<List<TextureLayer>> textures, float @Nullable [] table, int frames, int steps, float ticks) {
        this.mesh = mesh;
        this.textures = textures;
        this.table = table;
        this.frames = frames;
        this.steps = steps;
        this.ticks = ticks;
    }

    static void clear() {
        KNOWN.clear();
    }

    static EntityWalk of(Key key) {
        var known = KNOWN.get(key);
        if (known != null) return known;
        var level = Minecraft.getInstance().level;
        if (level == null) return NONE;
        var entity = EntityForm.create(key.type, level);
        var walk = entity == null ? NONE : take(key, entity);
        KNOWN.put(key, walk);
        return walk;
    }

    private static EntityWalk take(Key key, Entity entity) {
        entity.setOnGround(!key.flies);
        // wings and the like only beat while something moves
        if (key.flies) entity.setDeltaMovement(0, 0.1, 0);
        var form = EntityForm.empty();
        float ticks = key.ticks > 0 ? key.ticks : period(form, at -> pose(form, entity, key.layers, 0, 0, at));
        float walked = period(form, at -> pose(form, entity, key.layers, at, 1, 0));
        float way = walked > 0 ? walked : STRIDE;
        int steps = Math.max(1, Math.round(way / STRIDE));
        pose(form, entity, key.layers, 0, 1, 0);
        var mesh = form.mesh();
        var textures = form.textures();
        if (mesh.vertexCount() == 0) return NONE;
        for (int frames = key.frames * steps; ; frames *= 2) {
            var poses = new ArrayList<float[]>();
            for (int i = 0; i <= frames; i++) {
                float share = i == frames ? 0 : i / (float) frames;
                pose(form, entity, key.layers, share * way, 1, share * ticks);
                // other faces, that no table can say anything about
                if (form.geometry().length != mesh.geometry().length) return new EntityWalk(mesh, textures, null, frames, steps, ticks);
                poses.add(form.geometry());
            }
            boolean fits = (frames * 2L + 1) * mesh.vertexCount() <= VertexAnimationBake.MAX_TEXELS;
            if (frames * 2 <= MOST && fits && isTooFast(poses)) continue;
            return new EntityWalk(mesh, textures, (long) poses.size() * mesh.vertexCount() > VertexAnimationBake.MAX_TEXELS ? null : table(poses), frames, steps, ticks);
        }
    }

    /** Whether something, like a wing, gets most of its way from one pose to the next. */
    private static boolean isTooFast(List<float[]> poses) {
        double most = 0, all = 0;
        for (int i = 1; i < poses.size(); i++) {
            most = Math.max(most, distance(poses.get(i), poses.get(i - 1)));
            all = Math.max(all, distance(poses.get(i), poses.getFirst()));
        }
        return most > all * 0.45;
    }

    private static float[] table(List<float[]> poses) {
        int vertices = poses.getFirst().length / PhotonMesh.FLOATS_PER_GEOMETRY;
        var table = new float[poses.size() * vertices * VertexAnimationBake.FLOATS_PER_TEXEL];
        int to = 0;
        for (var pose : poses) {
            for (int from = 0; from < pose.length; from += PhotonMesh.FLOATS_PER_GEOMETRY) {
                table[to++] = pose[from];
                table[to++] = pose[from + 1];
                table[to++] = pose[from + 2];
                table[to++] = VertexAnimationBake.packNormal(pose[from + 3], pose[from + 4], pose[from + 5]);
            }
        }
        return table;
    }

    private static void pose(EntityForm form, Entity entity, boolean layers, float walked, float speed, float ticks) {
        entity.tickCount = (int) ticks;
        float partial = ticks - entity.tickCount;
        if (entity instanceof LivingEntity living) {
            var walk = (WalkAnimationStateAccessor) (Object) living.walkAnimation;
            living.walkAnimation.setSpeed(speed);
            walk.photon$setSpeedOld(speed);
            walk.photon$setPosition(walked + speed * (1 - partial));
        }
        if (entity instanceof EndCrystal crystal) crystal.time = entity.tickCount;
        form.take(entity, layers, partial);
    }

    /** After how much of the movement the form is in the pose it had. 0 when it never is, or does not move. */
    private static float period(EntityForm form, Movement movement) {
        var poses = new ArrayList<float[]>();
        for (float at = 0; at <= LONGEST + 1; at += STEP) {
            movement.pose(at);
            poses.add(form.geometry());
        }
        var first = poses.getFirst();
        double most = poses.stream().mapToDouble(pose -> distance(pose, first)).max().orElse(0);
        if (!(most > 1e-3)) return 0;
        float closest = 0;
        double nearest = most * TOLERANCE;
        for (int i = (int) (SHORTEST / STEP); i + 1 < poses.size(); i++) {
            double off = distance(poses.get(i), first);
            if (off > distance(poses.get(i - 1), first) || off > distance(poses.get(i + 1), first)) continue;
            float best = i * STEP;
            double least = off;
            for (float at = (i - 1) * STEP; at <= (i + 1) * STEP; at += FINE) {
                movement.pose(at);
                double distance = distance(form.geometry(), first);
                if (distance < least) {
                    least = distance;
                    best = at;
                }
            }
            if (least >= nearest) continue;
            // on its way through the same pose it may be on the way back
            movement.pose(best + STEP / 2);
            var after = form.geometry();
            movement.pose(STEP / 2);
            if (distance(after, form.geometry()) > Math.max(least * 2, most * SAME)) continue;
            if (least < most * SAME) return best;
            nearest = least;
            closest = best;
        }
        return closest;
    }

    private static double distance(float[] a, float[] b) {
        if (a.length != b.length) return Double.POSITIVE_INFINITY;
        double most = 0;
        for (int i = 0; i < a.length; i += PhotonMesh.FLOATS_PER_GEOMETRY) {
            double x = a[i] - b[i], y = a[i + 1] - b[i + 1], z = a[i + 2] - b[i + 2];
            most = Math.max(most, x * x + y * y + z * z);
        }
        return Math.sqrt(most);
    }
}
