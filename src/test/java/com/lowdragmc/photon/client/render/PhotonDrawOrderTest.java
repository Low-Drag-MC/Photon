package com.lowdragmc.photon.client.render;

import org.junit.jupiter.api.Test;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link PhotonDrawOrder} is 1.21's bucket order ({@code RenderPassPipeline.compareBuckets}, v2.2.12) over a stage's
 * draws: these are that order's rules, one emitter per draw unless a test says otherwise.
 */
class PhotonDrawOrderTest {
    private static final Vector3f EYE = new Vector3f();

    record Group(int getSortingLayer, int getOrderInLayer, Vector3f position) implements PhotonDrawOrder.Group {
        Group(Vector3f position) {
            this(0, 0, position);
        }
    }

    record Draw(String name, PhotonDrawOrder order, Object batch) {
    }

    /** An emitter: its renderer's sort settings, where it is and the groups above it (outermost first). */
    static final class Emitter {
        int sortingLayer, orderInLayer;
        boolean sortByDistance;
        float fudge;
        Vector3f position = new Vector3f(0, 0, 1);
        List<Group> groups = List.of();

        Emitter layer(int sortingLayer, int orderInLayer) {
            this.sortingLayer = sortingLayer;
            this.orderInLayer = orderInLayer;
            return this;
        }

        Emitter sorted(float distance) {
            this.sortByDistance = true;
            this.position = new Vector3f(0, 0, distance);
            return this;
        }

        Emitter fudge(float fudge) {
            this.fudge = fudge;
            return this;
        }

        Emitter in(Group... groups) {
            this.groups = List.of(groups);
            return this;
        }

        Draw draw(String name, Object batch) {
            return draw(name, batch, null);
        }

        Draw draw(String name, Object batch, Vector3fc orthographicForward) {
            var positions = new ArrayList<Vector3fc>();
            for (var group : groups) positions.add(group.position());
            return new Draw(name, PhotonDrawOrder.of(sortingLayer, orderInLayer, sortByDistance, fudge, EYE,
                    orthographicForward, position, groups, positions, this), batch);
        }
    }

    private static List<String> sorted(Draw... submitted) {
        var draws = new ArrayList<>(Arrays.asList(submitted));
        PhotonDrawOrder.sort(draws, Draw::order, Draw::batch);
        return draws.stream().map(Draw::name).toList();
    }

    /** 1.21's n^3 check of {@code compareBuckets} (Phase3RenderPipelineScenario), over its set of buckets. */
    @Test
    void theOrderIsAStrictWeakOrder() {
        var low = new Group(0, 0, new Vector3f(0, 0, 5));
        var high = new Group(1, -50, new Vector3f(0, 0, 2));
        var subA = new Group(0, 1, new Vector3f(0, 0, 8));
        var subB = new Group(0, 2, new Vector3f(0, 0, 8));
        var emitters = List.of(
                new Emitter().layer(0, 100).in(low),
                new Emitter().layer(0, -100).in(low),
                new Emitter().layer(0, -999).in(high),
                new Emitter().in(low, subA),
                new Emitter().in(low, subB),
                new Emitter().sorted(6).fudge(5),
                new Emitter().sorted(12).fudge(-5),
                new Emitter().sorted(Float.NaN).fudge(Float.NaN));
        for (var forward : Arrays.asList(null, new Vector3f(0, 0, 1))) {
            var orders = new ArrayList<PhotonDrawOrder>();
            var groupRank = new IdentityHashMap<PhotonDrawOrder.Group, Integer>();
            for (int i = 0; i < emitters.size(); i++) {
                var order = emitters.get(i).draw("e" + i, "batch", forward).order();
                orders.add(order);
                for (var group : order.groups()) groupRank.putIfAbsent(group, i);
            }
            int n = orders.size();
            for (int i = 0; i < n; i++) {
                assertEquals(0, PhotonDrawOrder.compare(orders.get(i), i, orders.get(i), i, groupRank));
                for (int j = 0; j < n; j++) {
                    int ij = Integer.signum(PhotonDrawOrder.compare(orders.get(i), i, orders.get(j), j, groupRank));
                    int ji = Integer.signum(PhotonDrawOrder.compare(orders.get(j), j, orders.get(i), i, groupRank));
                    assertEquals(-ji, ij, "antisymmetric " + i + "," + j);
                    for (int k = 0; k < n; k++) {
                        int jk = Integer.signum(PhotonDrawOrder.compare(orders.get(j), j, orders.get(k), k, groupRank));
                        int ik = Integer.signum(PhotonDrawOrder.compare(orders.get(i), i, orders.get(k), k, groupRank));
                        if (ij < 0 && jk < 0) assertEquals(-1, ik, "transitive " + i + "<" + j + "<" + k);
                    }
                }
            }
        }
    }

    @Test
    void sortingLayerThenOrderInLayer() {
        assertEquals(List.of("a", "b", "c", "d"), sorted(
                new Emitter().layer(1, -5).draw("c", "x"),
                new Emitter().layer(0, 3).draw("b", "y"),
                new Emitter().layer(2, -9).draw("d", "z"),
                new Emitter().layer(0, 1).draw("a", "w")));
    }

    @Test
    void unsortedDrawsKeepTheirSubmissionWhateverTheDistance() {
        var near = new Emitter();
        near.position = new Vector3f(0, 0, 1);
        var far = new Emitter();
        far.position = new Vector3f(0, 0, 50);
        assertEquals(List.of("near", "far"), sorted(near.draw("near", "x"), far.draw("far", "y")));
    }

    @Test
    void unsortedBeforeSortedThenFarthestFirst() {
        assertEquals(List.of("plain", "far", "mid", "near"), sorted(
                new Emitter().sorted(2).draw("near", "x"),
                new Emitter().sorted(30).draw("far", "x"),
                new Emitter().draw("plain", "y"),
                new Emitter().sorted(10).draw("mid", "x")));
    }

    @Test
    void theFudgeMovesASortedDrawBack() {
        assertEquals(List.of("fudged", "plain"), sorted(
                new Emitter().sorted(10).draw("plain", "x"),
                new Emitter().sorted(5).fudge(6).draw("fudged", "x")));
    }

    @Test
    void oneMaterialOfEmittersSharingTheirSettingsDrawsTogether() {
        // 1.21 drew a pass's bucket material by material over every emitter in it
        var a = new Emitter();
        var b = new Emitter();
        var c = new Emitter();
        assertEquals(List.of("a.m0", "c.m0", "a.m1", "c.m1", "b.q"), sorted(
                a.draw("a.m0", "m0"), a.draw("a.m1", "m1"),
                b.draw("b.q", "q"),
                c.draw("c.m0", "m0"), c.draw("c.m1", "m1")));
    }

    @Test
    void aDistanceSortedEmitterIsABucketOfItsOwn() {
        var near = new Emitter().sorted(3);
        var far = new Emitter().sorted(9);
        assertEquals(List.of("far.m0", "far.m1", "near.m0", "near.m1"), sorted(
                near.draw("near.m0", "m0"), near.draw("near.m1", "m1"),
                far.draw("far.m0", "m0"), far.draw("far.m1", "m1")));
    }

    @Test
    void aGroupSortsAsOneSortedSiblingAndKeepsItsChildrenTogether() {
        var group = new Group(new Vector3f(0, 0, 5));
        // children sort among themselves by their own keys: the unsorted one first, as anywhere
        assertEquals(List.of("outside", "far", "inner.plain", "inner.sorted"), sorted(
                new Emitter().sorted(1).in(group).draw("inner.sorted", "x"),
                new Emitter().draw("outside", "y"),
                new Emitter().in(group).draw("inner.plain", "z"),
                // farther than the group, wherever its children are
                new Emitter().sorted(10).draw("far", "w")));
    }

    @Test
    void aGroupTakesItsOwnLayerNotItsChildren() {
        var late = new Group(1, 0, new Vector3f(0, 0, 50));
        assertEquals(List.of("before", "inner"), sorted(
                new Emitter().layer(9, 0).in(late).draw("inner", "x"),
                new Emitter().layer(0, 0).draw("before", "y")));
    }

    @Test
    void groupsWithTheSameSettingsAreStillTwoSubtrees() {
        var first = new Group(new Vector3f(0, 0, 4));
        var second = new Group(new Vector3f(0, 0, 4));
        // same distance: by first submission, each group's children together
        assertEquals(List.of("first.a", "first.b", "second.a"), sorted(
                new Emitter().in(first).draw("first.a", "x"),
                new Emitter().in(second).draw("second.a", "x"),
                new Emitter().in(first).draw("first.b", "x")));
    }

    @Test
    void nestedGroupsCompareJustBelowTheDeepestOneShared() {
        var outer = new Group(new Vector3f(0, 0, 5));
        var innerFar = new Group(new Vector3f(0, 0, 8));
        var innerNear = new Group(new Vector3f(0, 0, 2));
        assertEquals(List.of("far", "near", "after"), sorted(
                new Emitter().in(outer, innerNear).draw("near", "x"),
                new Emitter().layer(1, 0).draw("after", "y"),
                new Emitter().in(outer, innerFar).draw("far", "x")));
    }

    @Test
    void anOrthographicViewSortsByDepth() {
        var forward = new Vector3f(0, 0, 1);
        var aside = new Emitter().sorted(0);
        aside.position = new Vector3f(40, 0, 2); // far away, but shallow
        var deep = new Emitter().sorted(6);
        assertEquals(List.of("deep", "aside"), sorted(aside.draw("aside", "x", forward), deep.draw("deep", "x", forward)));
        assertEquals(List.of("aside", "deep"), sorted(aside.draw("aside", "x"), deep.draw("deep", "x")),
                "perspective: by distance");
    }

    @Test
    void theOverlayDrawsLast() {
        assertEquals(List.of("a", "b", "overlay"), sorted(
                new Draw("overlay", PhotonDrawOrder.OVERLAY, "wire"),
                new Emitter().layer(100, 100).draw("b", "y"),
                new Emitter().draw("a", "x")));
    }
}
