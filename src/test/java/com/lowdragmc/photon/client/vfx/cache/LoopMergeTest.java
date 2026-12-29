package com.lowdragmc.photon.client.vfx.cache;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Column;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Track;
import com.lowdragmc.photon.client.vfx.cache.TrackWriter.Rows;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoopMergeTest {
    private static final RowLayout LAYOUT = new RowLayout(List.of(
            new Column(SimulationCache.SINCE_BIRTH, GlslType.FLOAT, true),
            new Column("particleId", GlslType.INT, true)));
    private static final int ID = 1;

    /** @param death the first frame it is no longer in */
    private record Life(int id, int birth, int death) {
    }

    private record Row(int slot, int link, int age, int id) {
    }

    private static TrackWriter record(List<Life> lives, int frames) {
        var writer = new TrackWriter(LAYOUT);
        for (int frame = 0; frame < frames; frame++) {
            int now = frame;
            // the list of the living is in no order
            var living = lives.stream().filter(life -> life.birth <= now && now < life.death)
                    .sorted((a, b) -> Integer.compare(a.id * 31 % 17, b.id * 31 % 17)).toList();
            var rows = new Rows(living.stream().mapToLong(Life::id).toArray(), new int[living.size()], new int[living.size() * 2]);
            for (int i = 0; i < living.size(); i++) {
                rows.values()[i * 2] = Float.floatToRawIntBits(frame - living.get(i).birth);
                rows.values()[i * 2 + 1] = living.get(i).id;
            }
            writer.add(rows);
        }
        return writer;
    }

    private static List<List<Row>> rows(Track track) {
        var frames = new ArrayList<List<Row>>();
        for (var frame : track.frames()) {
            var rows = new ArrayList<Row>();
            for (int i = 0; i < frame.rows(); i++) {
                int at = frame.start() + i * LAYOUT.rowWords();
                rows.add(new Row(track.words()[at], track.words()[at + 1], (int) Float.intBitsToFloat(track.words()[at + 2]), track.words()[at + 3]));
            }
            frames.add(rows);
        }
        return frames;
    }

    /** One every {@code every} frames from the first on, each {@code life} frames long. */
    private static List<Life> steady(int every, int life, int until) {
        var lives = new ArrayList<Life>();
        for (int birth = 0; birth < until; birth += every) lives.add(new Life(100 + lives.size(), birth, birth + life));
        return lives;
    }

    /** Every particle goes on one frame older at its slot, or was to end. */
    private static void checkSeamless(List<List<Row>> frames, int life, boolean sameId) {
        for (int f = 0; f < frames.size(); f++) {
            var after = frames.get((f + 1) % frames.size());
            var slots = new HashSet<Integer>();
            var followed = new HashSet<Integer>();
            for (var row : frames.get(f)) {
                assertTrue(slots.add(row.slot), "one slot twice in " + f);
                if (row.link < 0) {
                    assertEquals(life - 1, row.age, "ends early in " + f);
                    continue;
                }
                assertTrue(followed.add(row.link), "two become one in " + f);
                var next = after.get(row.link);
                assertEquals(row.age + 1, next.age, "in " + f);
                boolean wraps = f + 1 == frames.size();
                if (!wraps) assertEquals(row.slot, next.slot, "in " + f);
                if (sameId || !wraps) assertEquals(row.id, next.id, "in " + f);
            }
            for (int i = 0; i < after.size(); i++) {
                if (!followed.contains(i)) assertEquals(0, after.get(i).age, "out of nowhere after " + f);
            }
        }
    }

    @Test
    void aSteadyStreamIsAsFullEverywhere() {
        for (int life : new int[]{1, 3, 10, 12, 35}) {
            int length = 12;
            var recorded = record(steady(2, life, length + life + 5), length + life + 1);
            var merge = new LoopMerge(recorded, length);
            var frames = rows(merge.merge(ID, false, 1000).finish(new UUID(0, 0)));
            assertEquals(length, frames.size());
            checkSeamless(frames, life, true);
            for (int f = 0; f < length; f++) {
                int now = f;
                // births at 2, 4 .. 12 and every 12 frames after
                long expected = steady(2, life, 1200).stream().filter(each -> each.birth <= now + 600 && now + 600 < each.death).count();
                assertEquals(expected, frames.get(f).size(), life + " long, in " + f);
            }
        }
    }

    @Test
    void whatWasThereBeforeIsNot() {
        var recorded = record(List.of(new Life(1, 0, 5), new Life(2, 3, 9), new Life(3, 15, 18)), 25);
        var merge = new LoopMerge(recorded, 10);
        assertEquals(0, merge.jumping());
        var frames = rows(merge.merge(ID, false, 10).finish(new UUID(0, 0)));
        for (int f = 0; f < 10; f++) {
            assertEquals(f >= 3 && f < 9 ? 1 : 0, frames.get(f).size(), "in " + f);
            assertTrue(frames.get(f).stream().allMatch(row -> row.id == 2 && row.slot == 0));
        }
    }

    @Test
    void whatNeverDiesGoesThroughOnce() {
        var recorded = record(List.of(new Life(1, 0, 1000), new Life(2, 4, 1000), new Life(3, 14, 1000)), 25);
        var merge = new LoopMerge(recorded, 10);
        assertEquals(2, merge.jumping());
        var frames = rows(merge.merge(ID, false, 10).finish(new UUID(0, 0)));
        for (int f = 0; f < 10; f++) assertEquals(f < 4 ? 1 : 2, frames.get(f).size(), "in " + f);
        assertTrue(frames.getLast().stream().allMatch(row -> row.link == RowLayout.NONE));
    }

    @Test
    void theOldestHasTheLowestId() {
        int length = 10, life = 27;
        var recorded = record(steady(3, life, 80), length + life + 1);
        var frames = rows(new LoopMerge(recorded, length).merge(ID, true, 1000).finish(new UUID(0, 0)));
        checkSeamless(frames, life, false);
        for (var frame : frames) {
            for (var a : frame) {
                for (var b : frame) if (a.age > b.age) assertTrue(a.id < b.id);
            }
        }
        // going round again they all count down by the same
        var steps = new HashSet<Integer>();
        for (var row : frames.getLast()) {
            if (row.link >= 0) steps.add(row.id - frames.getFirst().get(row.link).id);
        }
        assertEquals(1, steps.size());
    }

    @Test
    void itMakesDoWithTheSlotsThereAre() {
        int length = 12, life = 30;
        var recorded = record(steady(1, life, 100), length + life + 1);
        var frames = rows(new LoopMerge(recorded, length).merge(ID, false, 7).finish(new UUID(0, 0)));
        for (int f = 0; f < length; f++) {
            assertTrue(frames.get(f).size() <= 7);
            var slots = new HashSet<Integer>();
            for (var row : frames.get(f)) assertTrue(row.slot >= 0 && row.slot < 7 && slots.add(row.slot));
            if (f == 0) continue;
            int now = f;
            for (int i = 0; i < frames.get(f).size(); i++) {
                int row = i;
                assertTrue(frames.get(f).get(row).age == 0 || frames.get(f - 1).stream().anyMatch(each -> each.link == row), "turns up late in " + now);
            }
        }
    }
}
