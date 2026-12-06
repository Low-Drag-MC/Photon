package com.lowdragmc.photon.client.fx.instance;

import com.lowdragmc.photon.client.fx.timeline.ActivatorTrack;
import com.lowdragmc.photon.client.fx.timeline.AnimatedProperty;
import com.lowdragmc.photon.client.fx.timeline.AnimationTrack;
import com.lowdragmc.photon.client.fx.timeline.Clip;
import com.lowdragmc.photon.client.fx.timeline.ControlTrack;
import com.lowdragmc.photon.client.fx.timeline.Marker;
import com.lowdragmc.photon.client.fx.timeline.SpeedTrack;
import com.lowdragmc.photon.client.fx.timeline.Timeline;
import com.lowdragmc.photon.client.fx.timeline.TimelineSection;
import com.lowdragmc.photon.client.fx.timeline.Track;
import com.lowdragmc.photon.client.fx.timeline.TrackGroup;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Merging an FX instance's own timeline into the one outside it, as unpacking the instance does. The instance's clock
 * starts the first tick it is active, so its tracks move to that tick of the outer clock; what the outer timeline drives
 * itself it won before, so the instance's tracks for it are left out. Whatever made the instance's clock run
 * differently from the outer one cannot be kept, and is reported.
 */
public final class TimelineMerge {
    private static final int MAX_TICKS = 200_000;

    public record Link(UUID id, boolean enabled) {
    }

    public record Outside(String name, Timeline timeline) {
    }

    /** Each is explained by {@code photon.fx_instance.unpack.<name>}. */
    public enum Note {
        NEVER, PAUSED, WOUND_DOWN, AGAIN, SPEED, JUMPS, SECTIONS, BOTH_GATE, INSIDE
    }

    public record Finding(Note note, double tick, String detail) {
        static Finding of(Note note) {
            return new Finding(note, 0, "");
        }
    }

    /** @param group null when nothing of the instance's tracks is left to merge */
    public record Plan(double start, @Nullable TrackGroup group, List<Marker> markers, List<Finding> findings) {
        public boolean exact() {
            return findings.isEmpty();
        }
    }

    private TimelineMerge() {
    }

    /**
     * @param chain   the instance first, then each object above it, the effect's root last
     * @param outside the instances above it that keep their own timelines
     */
    public static Plan plan(Timeline outer, Timeline nested, List<Link> chain, List<Outside> outside, String name,
                            Supplier<TrackGroup> groups) {
        var leaves = live(outer);
        var duration = nested.getDuration();
        var clock = new Clock(leaves, chain, outer.getDuration(), duration);
        var start = clock.firstActive();
        var at = Math.max(0, start);
        var markers = new ArrayList<Marker>();
        for (var marker : nested.markers()) markers.add(marker(marker, at, name));

        var owner = chain.getFirst().id();
        var drives = Drives.of(leaves);
        var group = groups.get();
        group.displayName(name);
        for (var track : nested.tracks()) {
            var kept = keep(track.copy(), owner, drives);
            if (kept != null) group.children().add(kept);
        }
        // nothing of it is left to play differently
        if (group.children().isEmpty()) return new Plan(at, null, markers, List.of());
        group.insertTime(0, at);
        if (start < 0) group.mute(true);

        var findings = new ArrayList<Finding>();
        if (start < 0) {
            findings.add(Finding.of(Note.NEVER));
        } else {
            clock.check(start, duration, findings);
            speed(leaves, chain, start, duration, findings);
        }
        if (jumps(outer)) findings.add(Finding.of(Note.JUMPS));
        if (!nested.sections().isEmpty() || nested.releaseSection() != null) {
            var names = nested.sections().stream().map(TimelineSection::name).toList();
            findings.add(new Finding(Note.SECTIONS, 0, String.join(", ", names)));
        }
        if (drives.gates.contains(owner) && Drives.of(live(nested)).gates.contains(owner)) {
            findings.add(Finding.of(Note.BOTH_GATE));
        }
        var ids = chain.stream().map(Link::id).toList();
        for (var each : outside) {
            var theirs = Drives.of(live(each.timeline()));
            if (ids.stream().anyMatch(id -> theirs.gates.contains(id) || theirs.speeds.contains(id))) {
                findings.add(new Finding(Note.INSIDE, 0, each.name()));
            }
        }
        return new Plan(at, group, markers, findings);
    }

    private static Marker marker(Marker marker, double at, String name) {
        return new Marker(marker.tick() + at, marker.name().isEmpty() ? name : name + "/" + marker.name());
    }

    private static List<Track> live(Timeline timeline) {
        var out = new ArrayList<Track>();
        for (var track : timeline.leafTracks(false)) {
            if (!track.mute()) out.add(track);
        }
        return out;
    }

    /** Anything that takes the outer clock off a straight run; only the last section may end it. */
    private static boolean jumps(Timeline timeline) {
        if (timeline.releaseSection() != null) return true;
        var last = timeline.sections().stream().mapToDouble(TimelineSection::start).max().orElse(0);
        for (var section : timeline.sections()) {
            if (section.repeat() != 1 || section.then() == TimelineSection.Then.GOTO
                    || section.then() == TimelineSection.Then.END && section.start() < last) {
                return true;
            }
        }
        return false;
    }

    /** {@code track} without what the outer timeline drives itself, or null when nothing is left. */
    @Nullable
    private static Track keep(Track track, UUID owner, Drives outer) {
        if (track instanceof TrackGroup group) {
            var had = !group.children().isEmpty();
            var kept = new ArrayList<Track>();
            for (var child : group.children()) {
                var each = keep(child, owner, outer);
                if (each != null) kept.add(each);
            }
            group.children().clear();
            group.children().addAll(kept);
            return had && kept.isEmpty() ? null : group;
        }
        if (track.mute()) return track;
        var target = track.targetId();
        var own = owner.equals(target);
        if (track instanceof SpeedTrack) {
            return target != null && !own && outer.speeds.contains(target) ? null : track;
        }
        if (track instanceof AnimationTrack animation) {
            if (target == null) return track;
            // the instance's own transform was the outer timelines' to drive, so these never played
            if (own) return null;
            var had = !animation.properties().isEmpty();
            animation.properties().removeIf(property -> outer.animates(target, key(property)));
            return had && animation.properties().isEmpty() ? null : track;
        }
        if (track instanceof ActivatorTrack) {
            return target != null && !own && outer.gates.contains(target) ? null : track;
        }
        if (track instanceof ControlTrack) {
            var had = !track.clips().isEmpty();
            track.clips().removeIf(clip -> clip.targetId() != null && !owner.equals(clip.targetId())
                    && outer.gates.contains(clip.targetId()));
            return had && track.clips().isEmpty() ? null : track;
        }
        return track;
    }

    private static String key(AnimatedProperty property) {
        return property.type().key();
    }

    private static void speed(List<Track> leaves, List<Link> chain, int start, double duration, List<Finding> findings) {
        var ids = new HashSet<UUID>();
        chain.forEach(link -> ids.add(link.id()));
        for (var track : leaves) {
            if (!(track instanceof SpeedTrack speed) || !ids.contains(speed.targetId())) continue;
            for (int tick = start; tick <= start + duration; tick++) {
                if (Math.abs(speed.sampleSpeed(tick) - 1) > 1e-3) {
                    findings.add(new Finding(Note.SPEED, tick, ""));
                    return;
                }
            }
        }
    }

    private record Drives(Set<UUID> gates, Set<UUID> speeds, Map<UUID, Set<String>> animated) {
        static Drives of(List<Track> leaves) {
            var gates = new HashSet<UUID>();
            var speeds = new HashSet<UUID>();
            var animated = new HashMap<UUID, Set<String>>();
            for (var track : leaves) {
                if (track instanceof ActivatorTrack && track.targetId() != null) {
                    gates.add(track.targetId());
                } else if (track instanceof ControlTrack) {
                    for (var clip : track.clips()) {
                        if (clip.targetId() != null) gates.add(clip.targetId());
                    }
                } else if (track instanceof SpeedTrack) {
                    if (track.targetId() != null) speeds.add(track.targetId());
                } else if (track instanceof AnimationTrack animation && animation.targetId() != null) {
                    for (var property : animation.properties()) {
                        animated.computeIfAbsent(animation.targetId(), id -> new HashSet<>()).add(key(property));
                    }
                }
            }
            return new Drives(gates, speeds, animated);
        }

        boolean animates(UUID id, String key) {
            var keys = animated.get(id);
            return keys != null && keys.contains(key);
        }
    }

    /** Tick by tick on the outer clock, how the outer player gates the instance and each object above it. */
    private static final class Clock {
        private final boolean[] active;
        private final boolean[] restart;
        private final boolean[] woundDown;

        Clock(List<Track> leaves, List<Link> chain, double outerDuration, double duration) {
            // past the outer content nothing changes, so a little beyond it the state holds for good
            var ticks = (int) Math.min(MAX_TICKS, Math.ceil(outerDuration) + Math.ceil(duration) + 2);
            active = new boolean[ticks + 1];
            restart = new boolean[ticks + 1];
            woundDown = new boolean[ticks + 1];
            var enabled = chain.stream().allMatch(Link::enabled);
            var states = new ArrayList<State>();
            for (var link : chain) states.add(new State(link.id(), leaves));
            for (int tick = 0; tick <= ticks; tick++) {
                var on = enabled;
                for (var state : states) {
                    on &= state.evaluate(tick);
                    restart[tick] |= state.restarted;
                    woundDown[tick] |= state.woundDown;
                }
                active[tick] = on;
            }
        }

        int firstActive() {
            for (int tick = 0; tick < active.length; tick++) {
                if (active[tick]) return tick;
            }
            return -1;
        }

        void check(int start, double duration, List<Finding> findings) {
            for (int tick = start; tick < start + duration && tick < active.length; tick++) {
                if (woundDown[tick]) {
                    findings.add(new Finding(Note.WOUND_DOWN, tick, ""));
                    break;
                }
                if (tick > start && !active[tick]) {
                    findings.add(new Finding(Note.PAUSED, tick, ""));
                    break;
                }
            }
            for (int tick = start + 1; tick < restart.length; tick++) {
                if (!restart[tick]) continue;
                for (int on = tick; on < active.length; on++) {
                    if (active[on]) {
                        findings.add(new Finding(Note.AGAIN, on, ""));
                        return;
                    }
                }
                return;
            }
        }
    }

    /** One object as the outer player resolves it; draining counts as on for good, what still shows being unknown here. */
    private static final class State {
        private final UUID id;
        /** The tracks that decide it, found once: a clock asks every tick. */
        private final List<Track> activators = new ArrayList<>();
        private final List<ControlTrack> controls = new ArrayList<>();
        @Nullable
        private Clip last;
        private boolean draining;
        private boolean restarted;
        private boolean woundDown;

        State(UUID id, List<Track> leaves) {
            this.id = id;
            for (var track : leaves) {
                if (track instanceof ActivatorTrack && id.equals(track.targetId())) {
                    activators.add(track);
                } else if (track instanceof ControlTrack control
                        && control.clips().stream().anyMatch(clip -> id.equals(clip.targetId()))) {
                    controls.add(control);
                }
            }
        }

        boolean evaluate(int tick) {
            boolean activatorActive = false;
            for (var track : activators) {
                activatorActive |= track.clipAt(tick) != null;
            }
            Clip control = null;
            for (var track : controls) {
                control = track.clipForObjectAt(id, tick);
                if (control != null) break;
            }
            restarted = false;
            woundDown = false;
            if (control != last) {
                if (control != null) {
                    restarted = true;
                    draining = false;
                } else if (last != null && last.exitMode() == Clip.ExitMode.DRAIN) {
                    draining = true;
                    woundDown = true;
                }
                last = control;
            }
            return !controls.isEmpty() ? control != null || draining : activators.isEmpty() || activatorActive;
        }
    }
}
