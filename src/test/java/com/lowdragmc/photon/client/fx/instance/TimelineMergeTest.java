package com.lowdragmc.photon.client.fx.instance;

import com.lowdragmc.photon.client.fx.instance.TimelineMerge.Finding;
import com.lowdragmc.photon.client.fx.instance.TimelineMerge.Link;
import com.lowdragmc.photon.client.fx.instance.TimelineMerge.Note;
import com.lowdragmc.photon.client.fx.instance.TimelineMerge.Outside;
import com.lowdragmc.photon.client.fx.instance.TimelineMerge.Plan;
import com.lowdragmc.photon.client.fx.timeline.ActivatorTrack;
import com.lowdragmc.photon.client.fx.timeline.AnimatedProperty;
import com.lowdragmc.photon.client.fx.timeline.AnimatedPropertyType;
import com.lowdragmc.photon.client.fx.timeline.AnimationTrack;
import com.lowdragmc.photon.client.fx.timeline.Clip;
import com.lowdragmc.photon.client.fx.timeline.ControlTrack;
import com.lowdragmc.photon.client.fx.timeline.Marker;
import com.lowdragmc.photon.client.fx.timeline.SpeedTrack;
import com.lowdragmc.photon.client.fx.timeline.Timeline;
import com.lowdragmc.photon.client.fx.timeline.TimelineSection;
import com.lowdragmc.photon.client.fx.timeline.Track;
import com.lowdragmc.photon.client.fx.timeline.TrackGroup;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.gui.editor.view.timeline.TrackType;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TimelineMergeTest {
    private static final TrackType ACTIVATOR = new TrackType(ActivatorTrack.class, ActivatorTrack::new, null);
    private static final TrackType CONTROL = new TrackType(ControlTrack.class, ControlTrack::new, null);
    private static final TrackType ANIMATION = new TrackType(AnimationTrack.class, AnimationTrack::new, null);
    private static final TrackType SPEED = new TrackType(SpeedTrack.class, SpeedTrack::new, null);
    private static final TrackType GROUP = new TrackType(TrackGroup.class, TrackGroup::new, null);

    private static final UUID I = UUID.nameUUIDFromBytes("instance".getBytes());
    private static final UUID P = UUID.nameUUIDFromBytes("parent".getBytes());
    private static final UUID X = UUID.nameUUIDFromBytes("x".getBytes());
    private static final UUID Y = UUID.nameUUIDFromBytes("y".getBytes());
    private static final UUID ROOT = new UUID(0, 0);

    private record Key(String key) implements AnimatedPropertyType {
        @Override
        public int channelCount() {
            return 1;
        }

        @Override
        public String channelKey(int channel) {
            return "v";
        }

        @Override
        public float[] capture(FXObject target) {
            return new float[]{0};
        }

        @Override
        public void apply(FXObject target, float[] values) {
        }
    }

    private static Track activator(UUID target, double start, double length) {
        var track = ACTIVATOR.create().targetId(target);
        track.clips().add(new Clip(start, length, 1));
        return track;
    }

    private static ControlTrack control(UUID target, double... startsAndLengths) {
        var track = (ControlTrack) CONTROL.create();
        for (int i = 0; i < startsAndLengths.length; i += 2) {
            track.clips().add(new Clip(startsAndLengths[i], startsAndLengths[i + 1], 1).targetId(target));
        }
        return track;
    }

    private static AnimationTrack animation(UUID target, String... keys) {
        var track = (AnimationTrack) ANIMATION.create().targetId(target);
        for (var key : keys) {
            var property = new AnimatedProperty(new Key(key), new float[]{0}, AnimatedProperty.seedChannels(new float[]{0}), -1, 1);
            property.putKey(0, 10, 1);
            track.properties().add(property);
        }
        return track;
    }

    private static Timeline timeline(Track... tracks) {
        var timeline = new Timeline();
        timeline.tracks().addAll(List.of(tracks));
        return timeline;
    }

    private static Plan plan(Timeline outer, Timeline nested) {
        return plan(outer, nested, List.of(new Link(I, true), new Link(P, true)), List.of());
    }

    private static Plan plan(Timeline outer, Timeline nested, List<Link> chain, List<Outside> outside) {
        return TimelineMerge.plan(outer, nested, chain, outside, "inst", () -> (TrackGroup) GROUP.create());
    }

    private static List<Track> leaves(Plan plan) {
        var out = new ArrayList<Track>();
        collect(plan.group().children(), out);
        return out;
    }

    private static void collect(List<Track> tracks, List<Track> out) {
        for (var track : tracks) {
            if (track instanceof TrackGroup group) {
                collect(group.children(), out);
            } else {
                out.add(track);
            }
        }
    }

    private static List<Note> notes(Plan plan) {
        return plan.findings().stream().map(Finding::note).toList();
    }

    @Test
    void anInstanceNothingSwitchesStartsWithTheEffect() {
        var plan = plan(new Timeline(), timeline(activator(X, 5, 20)));
        assertEquals(0, plan.start());
        assertTrue(plan.exact(), plan.findings().toString());
        assertEquals("inst", plan.group().displayName());
        assertEquals(5, leaves(plan).getFirst().clips().getFirst().start());
    }

    @Test
    void itsTracksMoveToTheControlClipThatStartsIt() {
        var nested = timeline(activator(X, 5, 20));
        var plan = plan(timeline(control(I, 20, 60)), nested);
        assertEquals(20, plan.start());
        assertTrue(plan.exact(), plan.findings().toString());
        assertEquals(25, leaves(plan).getFirst().clips().getFirst().start());
        assertEquals(5, nested.tracks().getFirst().clips().getFirst().start(), "the instance's own timeline is left alone");
    }

    @Test
    void anObjectAboveSwitchingOnLaterMovesItToo() {
        var plan = plan(timeline(activator(P, 10, 100)), timeline(activator(X, 0, 30)));
        assertEquals(10, plan.start());
        assertTrue(plan.exact(), plan.findings().toString());
    }

    @Test
    void switchedOffBeforeItsTimelineEndsItPaused() {
        var plan = plan(timeline(activator(I, 10, 20)), timeline(activator(X, 0, 40)));
        assertEquals(10, plan.start());
        assertEquals(List.of(new Finding(Note.PAUSED, 30, "")), plan.findings());
    }

    @Test
    void aClipAsLongAsItsTimelineIsNoPause() {
        var plan = plan(timeline(control(I, 10, 40)), timeline(activator(X, 0, 40)));
        assertTrue(plan.exact(), plan.findings().toString());
    }

    @Test
    void aDrainingClipStopsItsClock() {
        var outer = timeline(control(I, 10, 10));
        outer.tracks().getFirst().clips().getFirst().exitMode(Clip.ExitMode.DRAIN);
        var plan = plan(outer, timeline(activator(X, 0, 40)));
        assertEquals(List.of(new Finding(Note.WOUND_DOWN, 20, "")), plan.findings());
    }

    @Test
    void aDrainAboveItAfterItsTimelineEndedIsFine() {
        var outer = timeline(control(P, 0, 30));
        outer.tracks().getFirst().clips().getFirst().exitMode(Clip.ExitMode.DRAIN);
        var plan = plan(outer, timeline(activator(X, 0, 20)));
        assertTrue(plan.exact(), plan.findings().toString());
    }

    @Test
    void aControlTrackOnSomethingElseLeavesItsActivatorInCharge() {
        var plan = plan(timeline(control(Y, 0, 100), activator(I, 10, 50)), timeline(activator(X, 0, 20)));
        assertEquals(10, plan.start());
        assertTrue(plan.exact(), plan.findings().toString());
    }

    @Test
    void anyOfItsControlTracksSwitchesItOn() {
        var plan = plan(timeline(control(Y, 0, 10), control(I, 0, 20), control(I, 40, 20)),
                timeline(activator(X, 0, 15)));
        assertEquals(0, plan.start());
        assertEquals(List.of(new Finding(Note.AGAIN, 40, "")), plan.findings());
    }

    @Test
    void aLongBusyOuterTimelinePlansQuickly() {
        var tracks = new ArrayList<Track>();
        for (int t = 0; t < 40; t++) {
            var starts = new double[200];
            for (int c = 0; c < 100; c++) {
                starts[2 * c] = 1_500 * c + t;
                starts[2 * c + 1] = 10;
            }
            tracks.add(control(Y, starts));
        }
        tracks.add(control(I, 0, 150_000));
        var outer = timeline(tracks.toArray(Track[]::new));
        var plan = assertTimeoutPreemptively(Duration.ofSeconds(5), () -> plan(outer, timeline(activator(X, 0, 20))));
        assertTrue(plan.exact(), plan.findings().toString());
    }

    @Test
    void aSecondStartPlaysItAgain() {
        var plan = plan(timeline(control(I, 0, 50, 100, 50)), timeline(activator(X, 0, 20)));
        assertEquals(List.of(new Finding(Note.AGAIN, 100, "")), plan.findings());
    }

    @Test
    void backToBackClipsRestartIt() {
        var plan = plan(timeline(control(I, 0, 30, 30, 30)), timeline(activator(X, 0, 50)));
        assertEquals(List.of(new Finding(Note.AGAIN, 30, "")), plan.findings());
    }

    @Test
    void aRestartOfAnObjectAboveCountsToo() {
        var plan = plan(timeline(control(P, 0, 50, 70, 50)), timeline(activator(X, 0, 20)));
        assertEquals(List.of(new Finding(Note.AGAIN, 70, "")), plan.findings());
    }

    @Test
    void whatTheOuterTimelineSwitchesItKeeps() {
        var mixed = control(X, 0, 10);
        mixed.clips().add(new Clip(10, 10, 1).targetId(Y));
        var plan = plan(timeline(activator(X, 0, 100)), timeline(activator(X, 0, 5), activator(Y, 0, 5), mixed));
        assertTrue(plan.exact(), plan.findings().toString());
        var kept = leaves(plan);
        assertEquals(2, kept.size());
        assertEquals(Y, kept.get(0).targetId());
        assertEquals(1, kept.get(1).clips().size());
        assertEquals(Y, kept.get(1).clips().getFirst().targetId());
    }

    @Test
    void aMutedOuterTrackTakesNothing() {
        var muted = activator(X, 0, 100).mute(true);
        var plan = plan(timeline(muted), timeline(activator(X, 0, 5)));
        assertEquals(1, leaves(plan).size());
    }

    @Test
    void whatTheOuterTimelineAnimatesItKeepsAndTheInstancesOwnPoseNeverPlayed() {
        var nested = timeline(animation(I, "transform.position"), animation(X, "transform.position", "transform.scale"),
                animation(Y, "transform.position"));
        var plan = plan(timeline(animation(X, "transform.position")), nested);
        var kept = leaves(plan);
        assertEquals(2, kept.size(), "the owner's animation is dropped");
        var x = (AnimationTrack) kept.get(0);
        assertEquals(X, x.targetId());
        assertEquals(List.of("transform.scale"), x.properties().stream().map(p -> p.type().key()).toList());
        assertEquals(Y, kept.get(1).targetId());
        assertEquals(10, ((AnimationTrack) kept.get(1)).properties().getFirst().keyframeTimes().getLast(), 1e-6);
    }

    @Test
    void bothSwitchingTheInstanceIsReportedAndKept() {
        var plan = plan(timeline(activator(I, 0, 100)), timeline(activator(I, 0, 50), activator(X, 0, 50)));
        assertEquals(List.of(Note.BOTH_GATE), notes(plan));
        assertEquals(2, leaves(plan).size());
    }

    @Test
    void aDisabledObjectAboveNeverLetsItPlay() {
        var plan = plan(new Timeline(), timeline(activator(X, 0, 5)), List.of(new Link(I, true), new Link(P, false)), List.of());
        assertEquals(List.of(Note.NEVER), notes(plan));
        assertEquals(0, plan.start());
        assertTrue(plan.group().mute());
    }

    @Test
    void anActivatorThatNeverComesOnNeverLetsItPlay() {
        var plan = plan(timeline(ACTIVATOR.create().targetId(I)), timeline(activator(X, 0, 5)));
        assertEquals(List.of(Note.NEVER), notes(plan));
    }

    @Test
    void aSpeedAboveItIsReported() {
        var speed = (SpeedTrack) SPEED.create().targetId(P);
        speed.speedProperty().putKey(0, 0, 0.5f);
        var plan = plan(timeline(speed), timeline(activator(X, 0, 20)));
        assertEquals(List.of(new Finding(Note.SPEED, 0, "")), plan.findings());
    }

    @Test
    void aSpeedOnTheRootIsReported() {
        var speed = (SpeedTrack) SPEED.create().targetId(ROOT);
        speed.speedProperty().putKey(0, 0, 2f);
        var plan = plan(timeline(speed), timeline(activator(X, 0, 20)),
                List.of(new Link(I, true), new Link(P, true), new Link(ROOT, true)), List.of());
        assertEquals(List.of(new Finding(Note.SPEED, 0, "")), plan.findings());
    }

    @Test
    void aSpeedOfOneIsNot() {
        var plan = plan(timeline(SPEED.create().targetId(P)), timeline(activator(X, 0, 20)));
        assertTrue(plan.exact(), plan.findings().toString());
    }

    @Test
    void sectionsOnEitherSideAreReported() {
        var nested = timeline(activator(X, 0, 20));
        nested.sections().add(new TimelineSection("intro", 0));
        nested.sections().add(new TimelineSection("loop", 10).repeat(TimelineSection.FOREVER));
        var outer = new Timeline();
        outer.sections().add(new TimelineSection("again", 0).repeat(2));
        var plan = plan(outer, nested);
        assertEquals(List.of(Finding.of(Note.JUMPS), new Finding(Note.SECTIONS, 0, "intro, loop")), plan.findings());
    }

    @Test
    void anEndBeforeTheLastSectionOrAReleaseSectionJumps() {
        var ending = new Timeline();
        ending.sections().add(new TimelineSection("intro", 0).then(TimelineSection.Then.END));
        ending.sections().add(new TimelineSection("outro", 10));
        assertEquals(List.of(Note.JUMPS), notes(plan(ending, timeline(activator(X, 0, 20)))));
        var released = new Timeline();
        released.sections().add(new TimelineSection("main", 0));
        released.sections().add(new TimelineSection("fade", 10));
        released.releaseSection("fade");
        assertEquals(List.of(Note.JUMPS), notes(plan(released, timeline(activator(X, 0, 20)))));
    }

    @Test
    void anEndOnTheLastSectionIsFine() {
        var outer = new Timeline();
        outer.sections().add(new TimelineSection("a", 0));
        outer.sections().add(new TimelineSection("b", 10).then(TimelineSection.Then.END));
        assertTrue(plan(outer, timeline(activator(X, 0, 20))).exact());
    }

    @Test
    void linearOuterSectionsAreFine() {
        var outer = new Timeline();
        outer.sections().add(new TimelineSection("a", 0));
        outer.sections().add(new TimelineSection("b", 10));
        assertTrue(plan(outer, timeline(activator(X, 0, 20))).exact());
    }

    @Test
    void anInstanceAboveSwitchingItIsReported() {
        var theirs = timeline(activator(P, 0, 30));
        var plan = plan(new Timeline(), timeline(activator(X, 0, 20)), List.of(new Link(I, true), new Link(P, true)),
                List.of(new Outside("outer_instance", theirs), new Outside("quiet", timeline(activator(Y, 0, 30)))));
        assertEquals(List.of(new Finding(Note.INSIDE, 0, "outer_instance")), plan.findings());
    }

    @Test
    void markersMoveWithItsTracks() {
        var nested = timeline(activator(X, 0, 20));
        nested.markers().add(new Marker(5, "hit"));
        nested.markers().add(new Marker(8, ""));
        var plan = plan(timeline(control(I, 20, 60)), nested);
        assertEquals(List.of("inst/hit@25.0", "inst@28.0"),
                plan.markers().stream().map(m -> m.name() + "@" + m.tick()).toList());
    }

    @Test
    void markersAloneMoveToo() {
        var nested = new Timeline();
        nested.markers().add(new Marker(5, "hit"));
        var plan = plan(timeline(control(I, 20, 60)), nested);
        assertNull(plan.group());
        assertTrue(plan.exact());
        assertEquals(List.of(25.0), plan.markers().stream().map(Marker::tick).toList());
    }

    @Test
    void whenTheOuterTimelineDrivesAllOfItNothingIsMergedOrReported() {
        var plan = plan(timeline(activator(X, 0, 100), activator(I, 10, 5)), timeline(activator(X, 0, 40)));
        assertNull(plan.group());
        assertTrue(plan.exact(), plan.findings().toString());
    }

    @Test
    void aMutedTrackOfItsComesOverMuted() {
        var plan = plan(new Timeline(), timeline(activator(Y, 0, 10).mute(true), activator(X, 0, 10)));
        var kept = leaves(plan);
        assertEquals(2, kept.size());
        assertTrue(kept.getFirst().mute());
        assertFalse(kept.get(1).mute());
    }

    @Test
    void anEmptyTimelineMergesNothing() {
        var plan = plan(timeline(control(I, 0, 5)), new Timeline());
        assertNull(plan.group());
        assertTrue(plan.exact());
    }

    @Test
    void groupsArePreservedAndEmptiedOnesDropped() {
        var kept = (TrackGroup) GROUP.create();
        kept.children().add(activator(Y, 0, 10));
        var emptied = (TrackGroup) GROUP.create();
        emptied.children().add(activator(X, 0, 10));
        var plan = plan(timeline(activator(X, 0, 100)), timeline(kept, emptied));
        assertEquals(1, plan.group().children().size());
        assertTrue(plan.group().children().getFirst() instanceof TrackGroup);
        assertFalse(plan.group().mute());
    }
}
