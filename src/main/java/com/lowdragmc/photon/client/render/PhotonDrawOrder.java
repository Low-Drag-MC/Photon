package com.lowdragmc.photon.client.render;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Where a draw sits among the others of its stage, set when its emitter is extracted: its renderer's sorting layer,
 * order in layer and distance settings, the sorting groups above it, and how far it and each of those groups are from
 * the eye. {@link #sort} is 1.21's bucket order ({@code RenderPassPipeline.compareBuckets}) over a stage's draws.
 * <p>
 * The order is a tree walk: two draws compare by their two ancestors (sorting groups, or the draws themselves) just
 * below the deepest group they share. Siblings order by sorting layer, then order in layer, then unsorted before
 * sorted, the sorted ones (distance-sorted draws and every sorting group) farthest first, and last by submission.
 * A draw's submission is the earliest of its bucket: the draws of one material from emitters that share their
 * settings and groups (1.21's pass) — so those stay together, and a distance-sorted emitter's draws are a bucket of
 * their own. A group's submission is the earliest of any draw inside it.
 * <p>
 * Every key is a property of one sibling alone, never of the pair, which keeps the order transitive. Unsorted draws
 * never look at a distance, so one emitter opting into distance sorting cannot reorder anything else.
 *
 * @param distance       the eye distance of the emitter (depth along the view under an orthographic projection),
 *                       its sorting fudge added; read only when {@code sortByDistance}
 * @param groups         the active sorting groups above the emitter, outermost first
 * @param groupDistances the eye distance of each of {@code groups}, in the same order
 * @param owner          the emitter, which a distance-sorted draw's bucket is
 */
public record PhotonDrawOrder(int sortingLayer, int orderInLayer, boolean sortByDistance, float distance,
                              List<? extends Group> groups, float[] groupDistances, @Nullable Object owner) {

    /** A sorting group as the order sees it ({@code SortingGroupObject}). */
    public interface Group {
        int getSortingLayer();

        int getOrderInLayer();
    }

    /** The editor overlays: after every draw of their stage. */
    public static final PhotonDrawOrder OVERLAY = new PhotonDrawOrder(Integer.MAX_VALUE, Integer.MAX_VALUE, false, 0,
            List.of(), new float[0], null);

    private static final double FLOAT_RANGE = 65536;

    /**
     * What the eye and positions of {@link #of} are taken relative to: the world origin while floats hold the eye well
     * enough, so draws sort there as they always did, and the eye itself beyond.
     */
    public static Vec3 measuringOrigin(Vec3 eye) {
        return Math.abs(eye.x) < FLOAT_RANGE && Math.abs(eye.z) < FLOAT_RANGE ? Vec3.ZERO : eye;
    }

    /**
     * @param eye                the eye the distances are measured from, relative to {@link #measuringOrigin}
     * @param orthographicForward the view direction when the projection is orthographic (distance means depth
     *                           there), else null
     * @param position           the emitter's position, relative to the same origin
     * @param groupPositions     the position of each of {@code groups}, relative to the same origin
     */
    public static PhotonDrawOrder of(int sortingLayer, int orderInLayer, boolean sortByDistance, float fudge,
                                     Vector3fc eye, @Nullable Vector3fc orthographicForward, Vector3fc position,
                                     List<? extends Group> groups, List<? extends Vector3fc> groupPositions,
                                     Object owner) {
        var groupDistances = new float[groups.size()];
        for (int i = 0; i < groupDistances.length; i++) {
            groupDistances[i] = distance(eye, orthographicForward, groupPositions.get(i));
        }
        float distance = sortByDistance
                ? distance(eye, orthographicForward, position) + (Float.isFinite(fudge) ? fudge : 0f) : 0f;
        return new PhotonDrawOrder(sortingLayer, orderInLayer, sortByDistance, distance, groups, groupDistances, owner);
    }

    static float distance(Vector3fc eye, @Nullable Vector3fc orthographicForward, Vector3fc position) {
        float distance = orthographicForward != null
                ? (position.x() - eye.x()) * orthographicForward.x()
                        + (position.y() - eye.y()) * orthographicForward.y()
                        + (position.z() - eye.z()) * orthographicForward.z()
                : position.distance(eye);
        return Float.isFinite(distance) ? distance : 0f;
    }

    /** What makes two draws one bucket: the same batch (the draw's material), groups and, when sorted, emitter. */
    private record BucketKey(Object batch, List<? extends Group> groups, @Nullable Object owner) {
        @Override
        public boolean equals(Object o) {
            // groups are compared by identity: two groups with the same settings are still two subtrees
            if (!(o instanceof BucketKey other) || !batch.equals(other.batch) || owner != other.owner
                    || groups.size() != other.groups.size()) {
                return false;
            }
            for (int i = 0; i < groups.size(); i++) {
                if (groups.get(i) != other.groups.get(i)) return false;
            }
            return true;
        }

        @Override
        public int hashCode() {
            int hash = batch.hashCode() * 31 + System.identityHashCode(owner);
            for (var group : groups) hash = hash * 31 + System.identityHashCode(group);
            return hash;
        }
    }

    /**
     * Sort a stage's draws, in place. The list's order is the submission order; draws that tie keep it.
     *
     * @param order the draw's place
     * @param batch what the draw shares with the other emitters' draws of the same material (its render type, or its
     *              instanced programs)
     */
    public static <T> void sort(List<T> draws, Function<? super T, PhotonDrawOrder> order,
                                Function<? super T, Object> batch) {
        int count = draws.size();
        if (count <= 1) return;
        var orders = new PhotonDrawOrder[count];
        var bucketRank = new int[count];
        var buckets = new HashMap<BucketKey, Integer>();
        var groupRank = new IdentityHashMap<Group, Integer>();
        for (int i = 0; i < count; i++) {
            var draw = draws.get(i);
            var place = order.apply(draw);
            orders[i] = place;
            var key = new BucketKey(Objects.requireNonNull(batch.apply(draw)), place.groups,
                    place.sortByDistance ? place.owner : null);
            bucketRank[i] = buckets.computeIfAbsent(key, k -> buckets.size());
            for (var group : place.groups) groupRank.putIfAbsent(group, bucketRank[i]);
        }
        var indices = new ArrayList<Integer>(count);
        for (int i = 0; i < count; i++) indices.add(i);
        // stable: a tie keeps the submission order
        indices.sort((a, b) -> compare(orders[a], bucketRank[a], orders[b], bucketRank[b], groupRank));
        var sorted = new ArrayList<T>(count);
        for (int index : indices) sorted.add(draws.get(index));
        for (int i = 0; i < count; i++) draws.set(i, sorted.get(i));
    }

    /**
     * Ranks are bucket indices in first-submission order, so a group's rank (its first bucket's) and a bucket's
     * compare as 1.21's submission orders did.
     */
    static int compare(PhotonDrawOrder a, int rankA, PhotonDrawOrder b, int rankB, Map<Group, Integer> groupRank) {
        if (a == b && rankA == rankB) return 0;
        var ga = a.groups;
        var gb = b.groups;
        int shared = Math.min(ga.size(), gb.size());
        int depth = 0;
        while (depth < shared && ga.get(depth) == gb.get(depth)) {
            depth++;
        }
        Group groupA = depth < ga.size() ? ga.get(depth) : null;
        Group groupB = depth < gb.size() ? gb.get(depth) : null;

        int cmp = Integer.compare(groupA != null ? groupA.getSortingLayer() : a.sortingLayer,
                groupB != null ? groupB.getSortingLayer() : b.sortingLayer);
        if (cmp != 0) return cmp;
        cmp = Integer.compare(groupA != null ? groupA.getOrderInLayer() : a.orderInLayer,
                groupB != null ? groupB.getOrderInLayer() : b.orderInLayer);
        if (cmp != 0) return cmp;

        boolean sortedA = groupA != null || a.sortByDistance;
        boolean sortedB = groupB != null || b.sortByDistance;
        if (sortedA != sortedB) return sortedA ? 1 : -1;
        if (sortedA) {
            float distanceA = groupA != null ? a.groupDistances[depth] : a.distance;
            float distanceB = groupB != null ? b.groupDistances[depth] : b.distance;
            cmp = Float.compare(distanceB, distanceA);
            if (cmp != 0) return cmp;
        }
        return Integer.compare(groupA != null ? groupRank.getOrDefault(groupA, Integer.MAX_VALUE) : rankA,
                groupB != null ? groupRank.getOrDefault(groupB, Integer.MAX_VALUE) : rankB);
    }
}
