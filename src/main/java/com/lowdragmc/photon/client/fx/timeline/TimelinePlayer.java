package com.lowdragmc.photon.client.fx.timeline;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.IEffectExecutor;
import com.lowdragmc.photon.client.fx.IFXEffectExecutor;
import com.lowdragmc.photon.client.fx.timeline.property.TransformPropertyType;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import org.joml.Vector3d;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Master-clock driver for a {@link Timeline}. Advanced once per tick from the always-on root object
 * (see {@code FXRuntime}), so it runs identically in the editor (deterministically replayed by
 * {@code SceneView.simulateTo}) and in-world.
 * <p>
 * It does not emit or remove objects — every object is emitted once by {@code FXRuntime.emit}. Each
 * tick the player resolves, per controlled object, two flags via {@link TimelineState}:
 * <ul>
 *   <li>{@code selfActive} (ticking) and {@code selfTimelineVisible} (rendering), set on the object;
 *       both are hierarchical so descendants inherit them.</li>
 *   <li>control-track clips additionally {@code reset()} the object (age 0, fresh) and reseed it at
 *       each clip start.</li>
 * </ul>
 * Objects not referenced by any track are left untouched (default active + visible).
 */
public class TimelinePlayer {
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    protected final FXRuntime runtime;
    private final Timeline timeline;
    /** Per-object previously-active control clip, used to detect restart (enter/switch) transitions. */
    private final Map<UUID, Clip> lastControlClip = new HashMap<>();
    /** Objects controlled on the previous evaluation, to revert ones that stop being controlled. */
    private final Set<UUID> lastControlled = new HashSet<>();
    /** Objects speed-controlled on the previous evaluation, to revert ones that stop (back to speed 1). */
    private final Set<UUID> lastSpeedControlled = new HashSet<>();
    /** Animated property keys per object on the previous evaluation, for {@link #animates}. */
    private final Map<UUID, Set<String>> lastAnimated = new HashMap<>();
    /** Objects that left a draining control clip and still show something: kept running until that has ended. */
    private final Set<UUID> draining = new HashSet<>();
    @Nullable
    protected IEffectExecutor effect;
    /** The master clock, in fractional ticks ({@link FXRuntime#setRate}); rebuilt by {@link #begin}. */
    private SectionClock clock = new SectionClock(List.of(), 0, null, true);
    /** Whether the clock follows sections (repeats, jumps, requests); the editor turns it off for replays. */
    private boolean followSections = true;
    @Nullable
    private SectionClock.JumpListener clockListener;
    @Nullable
    private SectionControl sectionControl;
    /** Content end of the current playback, snapshotted from {@link Timeline#getDuration()} in
     *  {@link #begin} (in-world data never changes mid-play; the editor re-begins on every replay). */
    private double duration = 0;
    /** Set by {@link #stop()} (FX destroyed): the timeline is finished regardless of the clock. */
    private boolean stopped = false;
    /** Time of the most recent {@link #evaluate}, so {@link #frame} can interpolate within the tick. */
    private double lastEvalTime = 0;
    /** When recording (editor only), the per-frame re-apply is frozen so gizmo/inspector edits to the
     *  target persist between ticks instead of being stomped by the sampled pose. */
    private boolean recording = false;
    /** Whether signal tracks fire. Default true (in-world); the editor gates it to live playback only. */
    private boolean dispatchSignals = true;
    /** Per-audio-track currently-playing sound instance and the clip that spawned it. */
    private final Map<AudioTrack, TimelineSoundInstance> audioInstances = new HashMap<>();
    private final Map<AudioTrack, AudioClip> audioClips = new HashMap<>();
    /** Whether audio tracks play. Default true (in-world); the editor gates it to live playback only. */
    private boolean audioEnabled = true;
    /** Editor preview: force non-positional audio so 3D/attenuated clips are still audible in the editor
     *  (the preview listener isn't at the clip's world position). Stays false in-world for real 3D. */
    private boolean editorPreview = false;

    public TimelinePlayer(FXRuntime runtime, Timeline timeline) {
        this.runtime = runtime;
        this.timeline = timeline;
    }

    public boolean isEmpty() {
        return timeline.isEmpty();
    }

    public FXRuntime runtime() {
        return runtime;
    }

    public double localTime() {
        return clock.time();
    }

    public SectionControl sections() {
        if (sectionControl == null) sectionControl = new SectionControl(this);
        return sectionControl;
    }

    SectionClock clock() {
        return clock;
    }

    /** Called from {@code FXRuntime.emit} after all objects are emitted; resets the clock. */
    public void begin(IEffectExecutor effect) {
        begin(effect, null);
    }

    /** {@link #begin(IEffectExecutor)} from the start of {@code startSection} (null or unknown: from 0). */
    public void begin(IEffectExecutor effect, @Nullable String startSection) {
        this.effect = effect;
        this.duration = timeline.getDuration();
        this.clock = new SectionClock(timeline.sections(), duration, timeline.releaseSection(), timeline.releaseNow());
        if (!clock.skipped().isEmpty()) {
            warnOnce("sections " + clock.skipped() + " are empty (sharing a start, or starting at or after the content end) and are left out");
        }
        clock.jumpListener(clockListener);
        clock.follow(followSections());
        clock.begin(startSection);
        this.stopped = false;
        this.lastControlClip.clear();
        this.lastControlled.clear();
        this.lastSpeedControlled.clear();
        this.lastAnimated.clear();
        this.draining.clear();
        stopAllAudio();
        // apply the starting state before any object ticks (avoids a one-tick artifact)
        evaluate(clock.time(), true);
    }

    /** Advance the master clock by one tick. */
    public void tick() {
        tick(1f);
    }

    /**
     * Advance the master clock by one tick of playback, scaled by the runtime's rate — 0 freezes
     * the timeline where it is, 2 moves it two ticks per game tick ({@link FXRuntime#setRate}).
     *
     * <p>The evaluation happens at the time <i>before</i> the step, as the unscaled version did, so
     * content exactly at {@code 0} is applied before anything ticks and content at the duration is
     * evaluated before {@link #isFinished()} turns true.
     */
    public void tick(float rate) {
        if (stopped) return;
        clock.follow(followSections());
        clock.applyPendingJump();
        // after running into an end, every evaluation is "nothing on": what was on stops, or drains
        var ending = clock.endPending();
        evaluate(clock.time(), !ending && !clock.ended());
        if (ending) clock.markEnded();
        if (stopped) return;
        clock.step(Math.max(0f, rate));
        if (clock.capped()) warnOnce("a tick crossed too many section seams and was cut short: a section is very short for the playback rate");
    }

    /**
     * Whether this playback has no future content: the timeline is empty, {@link #stop()} was called,
     * or the master clock passed the content end. Boundary: {@link #tick()} evaluates at {@code localTime}
     * <i>then</i> increments, so content exactly at the duration (e.g. a signal at t=D, fired in the
     * window {@code (last, D]}) is evaluated before this turns true.
     * <p>
     * Objects keep-alive on this (see {@code FXRuntime}): while unfinished, timeline objects must stay
     * in the particle engine for future clips to reactivate/restart them.
     */
    public boolean isFinished() {
        return isEmpty() || stopped || clock.ended() || clock.time() > duration;
    }

    public boolean loopsForever() {
        return !isFinished() && clock.loopsForever();
    }

    /** The content end (ticks) snapshotted for the current playback; see {@link Timeline#getDuration()}. */
    public double getDuration() {
        return duration;
    }

    /**
     * Finish this playback for good (FX destroyed): silences audio, makes {@link #isFinished()} true and freezes the
     * timeline where it is. Only {@link #begin} starts it again.
     */
    public void stop() {
        stopped = true;
        stopAllAudio();
    }

    public boolean isStopped() {
        return stopped;
    }

    private void warnOnce(String problem) {
        var fx = effect instanceof IFXEffectExecutor executor ? String.valueOf(executor.getFx().getFxLocation()) : "an effect";
        if (WARNED.add(fx + problem)) Photon.LOGGER.warn("Timeline of {}: {}", fx, problem);
    }

    /** The effect is being stopped: play the release chain out (false when there is none). */
    public boolean beginWindDown() {
        return !stopped && !isFinished() && clock.beginWindDown();
    }

    /** The editor follows sections only during live playback, so replays and seeks stay in time order. */
    public void setFollowSections(boolean followSections) {
        this.followSections = followSections;
        clock.follow(followSections());
    }

    protected boolean followSections() {
        return followSections;
    }

    /** Hears the clock wrap or jump; the editor uses it to keep its preview clock on timeline time. */
    public void setClockListener(@Nullable SectionClock.JumpListener clockListener) {
        this.clockListener = clockListener;
        clock.jumpListener(clockListener);
    }

    /**
     * Per-frame pass (driven from the always-on root's frame update): re-applies the animation tracks at
     * the current fractional master time ({@code lastEvalTime + partialTicks}) so transform animation is
     * smooth between ticks instead of stepping 20×/s. {@code partialTicks} is 0 while paused (the editor
     * gates it), so the pose stays put when stopped.
     */
    public void frame(float partialTicks) {
        if (stopped || clock.ended()) return;
        var time = Math.min(lastEvalTime + partialTicks, clock.frameCap());
        // post effects are per-render-frame requests (stop submitting = effect stops next frame);
        // they keep applying in record mode — recording only freezes transform animation
        applyPostProcess(time);
        if (recording()) return; // keep the user's live edits to the recording target
        applyAnimations(time);
    }

    /** Submit every active post-process clip's effect (weighted by its fade envelope) to the
     *  execution context's sink for THIS frame. */
    private void applyPostProcess(double time) {
        if (effect == null) return;
        for (var track : timeline.leafTracks(false)) {
            if (track.mute() || !(track instanceof PostProcessTrack)) continue;
            if (!(track.clipAt(time) instanceof PostProcessClip clip)) continue;
            var path = clip.effectPath();
            if (path == null) continue;
            var local = clip.localTime(time);
            float weight = clip.weightAt(local);
            if (weight <= 0) continue;
            effect.postEffectSink().submit(path, clip.sampleParams(local), weight);
            if (!clip.entities().isUsed()) continue;
            var masked = clip.entities().find(effect.getLevel(), effect.owner(), runtime.root.getWorldPosition(new Vector3d()), this::variable);
            effect.postEffectSink().mask(masked, clip.entityGroup(), clip.entities().isThroughWalls());
        }
    }

    /** Of the first emitter whose graph has one of that name. */
    @Nullable
    private Object variable(String name) {
        for (var object : runtime.reachableObjects()) {
            if (!(object instanceof VFXEmitter emitter)) continue;
            var value = emitter.getRuntime().value(name);
            if (value != null) return value;
        }
        return null;
    }

    /** Editor-only: freeze the per-frame re-apply so record mode can capture live target edits. */
    public void setRecording(boolean recording) {
        this.recording = recording;
    }

    /** Editor gate: only dispatch signals during live forward playback (not scrub/preview replays). */
    public void setSignalDispatch(boolean dispatchSignals) {
        this.dispatchSignals = dispatchSignals;
    }

    /** Editor gate: only play audio during live forward playback. Turning it off stops all sounds now. */
    public void setAudioDispatch(boolean audioEnabled) {
        if (this.audioEnabled == audioEnabled) return;
        this.audioEnabled = audioEnabled;
        if (!audioEnabled) {
            stopAllAudio();
            runtime.stopInstanceAudio();
        }
    }

    /** Editor-only: force non-positional playback so 3D clips are still audible in the preview. */
    public void setEditorPreview(boolean editorPreview) {
        this.editorPreview = editorPreview;
    }

    /** @param live false once the timeline ran into an end: everything evaluates as off and nothing starts */
    private void evaluate(double time, boolean live) {
        lastEvalTime = time;
        var jumped = clock.consumeJumped();
        var leaves = timeline.leafTracks(false);
        var controlled = controlledObjectIds(leaves);
        // revert objects that are no longer controlled (e.g. their track/clip was deleted)
        for (var id : lastControlled) {
            if (!controlled.contains(id) && runtime.objects.get(id) instanceof FXObject object) {
                release(object);
                lastControlClip.remove(id);
                draining.remove(id);
            }
        }
        lastControlled.clear();
        lastControlled.addAll(controlled);

        // a restart resets the whole subtree, so it must come before any gate set in this pass, or a child gated
        // first would be switched back on for a tick
        var gated = new ArrayList<FXObject>();
        var states = new ArrayList<TimelineState>();
        for (var id : controlled) {
            if (runtime.isSubEmitterTemplate(id)) {
                continue;
            }
            if (!(runtime.objects.get(id) instanceof FXObject object)) {
                continue;
            }
            boolean hasActivator = false;
            boolean activatorActive = false;
            boolean hasControl = false;
            Clip controlClip = null;
            for (var track : leaves) {
                if (track.mute()) {
                    continue;
                }
                if (track instanceof ActivatorTrack activator) {
                    if (id.equals(activator.targetId())) {
                        hasActivator = true;
                        if (live && activator.clipAt(time) != null) {
                            activatorActive = true;
                        }
                    }
                } else if (track instanceof ControlTrack control) {
                    for (var clip : control.clips()) {
                        if (id.equals(clip.targetId())) {
                            hasControl = true;
                            break;
                        }
                    }
                    if (live && controlClip == null) {
                        controlClip = control.clipForObjectAt(id, time);
                    }
                }
            }

            // control restart: reset + reseed when entering (or switching to) a control clip. Nothing new starts under
            // something winding down, so there a clip coming on is as if it were not there. Leaving a draining clip
            // winds the object down and keeps it running meanwhile.
            var previous = lastControlClip.get(id);
            if (controlClip != null && controlClip != previous && object.hasWindingDownAncestor()) {
                controlClip = null;
            }
            if (controlClip != previous) {
                if (controlClip != null) {
                    draining.remove(id);
                    restart(object, controlClip);
                } else if (previous != null && previous.exitMode() == Clip.ExitMode.DRAIN) {
                    windDown(object);
                    draining.add(id);
                }
                lastControlClip.put(id, controlClip);
            } else if (jumped && controlClip != null && !object.hasWindingDownAncestor()
                    && (controlClip.seamMode() == Clip.SeamMode.RESTART || !object.isPlaying())) {
                // on across a wrap or jump: restart what has finished, carry on with what still plays
                restart(object, controlClip);
            }
            if (controlClip == null && draining.contains(id) && !stillShowing(object)) {
                draining.remove(id);
            }

            gated.add(object);
            states.add(TimelineState.resolve(hasActivator, activatorActive, hasControl, controlClip != null,
                    controlClip == null && draining.contains(id)));
        }
        for (int i = 0; i < gated.size(); i++) {
            gate(gated.get(i), states.get(i).tick(), states.get(i).render());
        }

        if (live) {
            applyAnimations(time);
            applySpeed(leaves, time);
        }
        dispatchSignals(leaves, time, live);
        // a listener may have destroyed the effect: nothing after this may start anything
        if (stopped) return;
        if (!live) {
            stopAllAudio();
            return;
        }
        applyAudio(leaves, time);
        // an FX instance this evaluation activated starts its own timeline before anything under it ticks
        if (effect != null) {
            runtime.beginActiveInstances(effect);
        }
    }

    /**
     * Drive audio-track clips: start a looping {@link TimelineSoundInstance} on clip enter/switch, stop
     * it on exit, and push live volume/pitch (and a moving target's position) while a clip stays active.
     * Gated to live playback by {@link #setAudioDispatch}; a clip shorter than its sound is cut off at
     * the clip end, a longer clip loops (the sound engine handles the looping).
     */
    private void applyAudio(List<Track> leaves, double time) {
        if (!audioDispatch()) {
            stopAllAudio();
            return;
        }
        var soundManager = Minecraft.getInstance().getSoundManager();
        var seen = new HashSet<AudioTrack>();
        for (var track : leaves) {
            if (track.mute() || !(track instanceof AudioTrack audioTrack)) {
                continue;
            }
            seen.add(audioTrack);
            var clip = audioTrack.clipAt(time) instanceof AudioClip ac ? ac : null;
            var previous = audioClips.get(audioTrack);
            var instance = audioInstances.get(audioTrack);
            if (clip != previous || instance != null && instance.isStopped()) {
                if (instance != null) {
                    instance.requestStop();
                    audioInstances.remove(audioTrack);
                }
                audioClips.put(audioTrack, clip);
                if (clip != null && clip.sound() != null) {
                    var soundEvent = BuiltInRegistries.SOUND_EVENT.get(clip.sound());
                    if (soundEvent != null) {
                        var supplier = attenuatedSupplier(audioTrack, clip);
                        // volume/pitch are envelopes over the clip — sample them at clip-local time
                        var local = time - clip.start();
                        var newInstance = new TimelineSoundInstance(soundEvent, clip.category(),
                                clip.volumeAt(local), clip.pitchAt(local), supplier != null, supplier);
                        soundManager.queueTickingSound(newInstance);
                        audioInstances.put(audioTrack, newInstance);
                    }
                }
            } else if (instance != null && clip != null) {
                var local = time - clip.start();
                instance.update(clip.volumeAt(local), clip.pitchAt(local), attenuatedSupplier(audioTrack, clip));
            }
        }
        // stop instances whose track was removed / muted since last evaluation
        if (audioInstances.size() > seen.size()) {
            for (var track : new ArrayList<>(audioInstances.keySet())) {
                if (!seen.contains(track)) {
                    var instance = audioInstances.remove(track);
                    if (instance != null) instance.requestStop();
                    audioClips.remove(track);
                }
            }
        }
    }

    /**
     * A world-position source for positional (attenuated) playback, or null when the clip isn't
     * attenuated / has no bound target, or when in editor preview (forced non-positional so it stays
     * audible). A null supplier makes the sound play non-positional at the listener.
     */
    @Nullable
    private Supplier<Vector3f> attenuatedSupplier(AudioTrack track, AudioClip clip) {
        if (editorPreview() || !clip.attenuation() || track.targetId() == null) {
            return null;
        }
        var id = track.targetId();
        return () -> {
            var object = runtime.objects.get(id);
            return object == null ? null : object.transform().position();
        };
    }

    /** Stop and forget every playing audio instance (on reset / pause / dispose). */
    public void stopAllAudio() {
        for (var instance : audioInstances.values()) {
            instance.requestStop();
        }
        audioInstances.clear();
        audioClips.clear();
    }

    /**
     * Drive speed-track targets' {@code selfTimeScale} (children inherit via hierarchical
     * {@code timeScale()}). Runs before the objects' own {@code tick()} consume the scale; objects that
     * stop being speed-controlled (track removed/muted/rebound) revert to 1.
     */
    private void applySpeed(java.util.List<Track> leaves, double time) {
        var controlled = new HashSet<UUID>();
        for (var track : leaves) {
            if (track.mute() || !(track instanceof SpeedTrack speed)) continue;
            var id = speed.targetId();
            if (id != null && drivesSpeedOf(id) && runtime.objects.get(id) instanceof FXObject target) {
                speed(target, speed.sampleSpeed(time));
                controlled.add(id);
            }
        }
        for (var id : lastSpeedControlled) {
            if (!controlled.contains(id) && drivesSpeedOf(id) && runtime.objects.get(id) instanceof FXObject target) {
                speed(target, 1f);
            }
        }
        lastSpeedControlled.clear();
        lastSpeedControlled.addAll(controlled);
    }

    /**
     * Fire the signals the clock passed since the last evaluation: the rest of each pass left at a seam, then up to
     * {@code time}. The window moves on while dispatch is off too, so nothing passed then fires later.
     */
    private void dispatchSignals(List<Track> leaves, double time, boolean live) {
        for (var window : clock.takeWindows()) {
            fireSignals(leaves, window.from(), window.to(), window.inclusive());
        }
        if (!live || time <= clock.signalFrom()) return;
        var from = clock.signalFrom();
        clock.signalFrom(time);
        fireSignals(leaves, from, time, true);
    }

    /** The objects that hear the signals of this timeline. */
    protected List<IFXObject> signalReceivers() {
        return List.copyOf(runtime.objects.values());
    }

    private void fireSignals(List<Track> leaves, double from, double to, boolean inclusive) {
        if (!signalDispatch()) return;
        for (var track : leaves) {
            if (track.mute() || !(track instanceof SignalTrack signalTrack)) continue;
            var channel = signalTrack.displayName();
            for (var signal : signalTrack.signals()) {
                if (stopped) return;
                if (signal.time() > from && (inclusive ? signal.time() <= to : signal.time() < to)) {
                    for (var object : signalReceivers()) {
                        object.onTimelineSignal(channel, signal.name(), signal.data());
                    }
                    if (effect != null) effect.onTimelineSignal(channel, signal.name(), signal.data(), signal.time());
                    PhotonSignals.fire(effect, channel, signal.name(), signal.data(), signal.time());
                }
            }
        }
    }

    /**
     * Drive animation-track targets' local transforms. Runs after the active/control resolution (so a
     * control restart's reset pose is overwritten by the animation for the same tick). Animation does
     * not gate active/visible, so it is a separate pass from {@link #controlledObjectIds(List)} ()}.
     */
    private void applyAnimations(double time) {
        // only FX instances' players ask; cleared in place, as the same objects are animated frame after frame
        var tracked = runtime.hasInstances();
        if (tracked) lastAnimated.values().forEach(Set::clear);
        List<FXRuntime> copies = null;
        for (var track : timeline.leafTracks(false)) {
            // SpeedTrack is an AnimationTrack subclass but drives timeScale (see applySpeed), not transform
            if (track.mute() || !(track instanceof AnimationTrack animation) || track instanceof SpeedTrack) {
                continue;
            }
            var id = animation.targetId();
            if (id != null && runtime.objects.get(id) instanceof FXObject target) {
                boolean template = runtime.isSubEmitterTemplate(id);
                if (template && copies == null) copies = runtime.liveHierarchyCopies();
                for (var property : animation.properties()) {
                    var key = property.type().key();
                    if (drivesProperty(id, key)) {
                        property.apply(target, time);
                        if (template) applyToCopies(copies, id, property, time);
                        if (tracked) lastAnimated.computeIfAbsent(id, k -> new HashSet<>()).add(key);
                    }
                }
            }
        }
    }

    /** Copies of a sub-emitter template follow its animation, all but where each copy was placed. */
    private static void applyToCopies(List<FXRuntime> copies, UUID id, AnimatedProperty property, double time) {
        boolean placement = property.type() instanceof TransformPropertyType;
        for (var copy : copies) {
            if (copy.objects.get(id) instanceof FXObject placed
                    && !(placement && placed.transform().parent() == copy.root.transform())) {
                property.apply(placed, time);
            }
        }
    }

    /**
     * Restart {@code object} for a control clip: the whole subtree from age 0, so a clip bound to a parent
     * (e.g. an empty) also restarts its children. An FX instance in it starts its timeline again from 0 once active.
     */
    protected void restart(FXObject object, Clip clip) {
        var seed = effect != null && clip.randomSeed() ? effect.getRandomSource().nextLong() : clip.seed();
        resetSubtree(object, seed);
    }

    protected void resetSubtree(FXObject object, long seed) {
        if (runtime.isSubEmitterTemplate(object.id())) {
            return;
        }
        object.reset();
        // a control clip plays what it controls, even an emitter that does not play on awake
        if (object instanceof ParticleEmitter emitter && emitter.isPlaybackStopped()) {
            emitter.play();
        }
        if (effect != null) {
            object.setRandomSeed(seed);
        }
        for (var child : object.transform().children()) {
            if (child.sceneObject() instanceof FXObject childObject) {
                resetSubtree(childObject, seed);
            }
        }
    }

    /** Union of all objects referenced by activator track targets and control clip targets. */
    protected Set<UUID> controlledObjectIds(List<Track> leaves) {
        var ids = new HashSet<UUID>();
        for (var track : leaves) {
            if (track.mute()) {
                continue;
            }
            if (track instanceof ActivatorTrack activator) {
                if (activator.targetId() != null) {
                    ids.add(activator.targetId());
                }
            } else if (track instanceof ControlTrack control) {
                for (var clip : control.clips()) {
                    if (clip.targetId() != null) {
                        ids.add(clip.targetId());
                    }
                }
            }
        }
        return ids;
    }

    // ---- what this player writes; a nested player overrides these ----

    protected void gate(FXObject object, boolean tick, boolean render) {
        object.setSelfActive(tick);
        object.setSelfTimelineVisible(render);
    }

    /** An object this player stopped gating goes back to active and visible. */
    protected void release(FXObject object) {
        gate(object, true, true);
    }

    protected void windDown(FXObject object) {
        object.windDown();
    }

    protected boolean stillShowing(FXObject object) {
        return object.isPlaying();
    }

    protected void speed(FXObject object, float speed) {
        object.setSelfTimeScale(speed);
    }

    protected boolean drivesSpeedOf(UUID id) {
        return true;
    }

    protected boolean drivesProperty(UUID id, String key) {
        return true;
    }

    protected boolean signalDispatch() {
        return dispatchSignals;
    }

    protected boolean audioDispatch() {
        return audioEnabled;
    }

    protected boolean editorPreview() {
        return editorPreview;
    }

    protected boolean recording() {
        return recording;
    }

    // ---- what this player drove on its last evaluation, so a nested player can give way ----

    public boolean gates(UUID id) {
        return lastControlled.contains(id);
    }

    public boolean speeds(UUID id) {
        return lastSpeedControlled.contains(id);
    }

    public boolean animates(UUID id, String key) {
        var keys = lastAnimated.get(id);
        return keys != null && keys.contains(key);
    }
}
