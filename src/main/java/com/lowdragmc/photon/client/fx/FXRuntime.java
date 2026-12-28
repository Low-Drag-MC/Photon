package com.lowdragmc.photon.client.fx;

import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.IScene;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.ISceneObject;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.DummyWorld;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.timeline.AnimationTrack;
import com.lowdragmc.photon.client.fx.timeline.SectionControl;
import com.lowdragmc.photon.client.fx.timeline.Timeline;
import com.lowdragmc.photon.client.fx.timeline.TimelinePlayer;
import com.lowdragmc.photon.client.fx.timeline.property.ConfigPropertyType;
import com.lowdragmc.photon.client.gameobject.EmptyFXObject;
import com.lowdragmc.photon.client.gameobject.FXInstanceObject;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.SubEmittersSetting;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.lang.ref.WeakReference;
import com.google.common.collect.Iterables;

import java.util.*;

/**
 * A live, playable instance of an {@link FX} definition.
 * <p>
 * Created via {@link FX#createRuntime()}, it owns the object tree (rooted at an always-present
 * {@link EmptyFXObject} with id {@link #ROOT_UUID}) and the {@link TimelinePlayer}. Playback starts
 * with {@link #emit(IEffectExecutor)}, which hands every object to the owning particle engine; the
 * engine then drives ticking/rendering, while the root object drives the timeline clock.
 */
@Getter
public class FXRuntime implements IScene {
    public final static UUID ROOT_UUID = new UUID(0, 0);
    /** The templates already warned about; forgotten with the loaded effects ({@link FXHelper#clearCache}). */
    private static final Set<UUID> WARNED_UNREACHABLE = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public final FXData fxData;
    public final Map<UUID, IFXObject> objects = new LinkedHashMap<>();
    public final IFXObject root;
    public final TimelinePlayer timelinePlayer;
    @Getter(AccessLevel.NONE)
    private final List<FXInstanceObject> instances = new ArrayList<>();
    @Getter(AccessLevel.NONE)
    private boolean beginningInstances;
    /** Whether {@link #emit} ran (a runtime is never finished/valid before its first emit). */
    private boolean emitted = false;
    /** Whether {@link #destroy} ran (re-{@link #emit}ting revives the runtime, e.g. editor replay). */
    private boolean destroyed = false;
    /** The particle engine this runtime was emitted into (vanilla or an editor manager); see {@link #isValid()}. */
    @Nullable
    private ParticleTickHost host;
    /** The host's wipe generation at emit time; a later generation means our particles were discarded. */
    private int generationAtEmit;
    /** Playback rate for this whole runtime; see {@link #setRate}. */
    private float rate = 1f;
    private boolean releasing;
    @Getter(AccessLevel.NONE)
    private Set<UUID> subEmitterTemplateRoots = Set.of();
    @Getter(AccessLevel.NONE)
    private Set<UUID> subEmitterTemplates = Set.of();
    @Getter(AccessLevel.NONE)
    @Nullable
    private WeakReference<FXRuntime> templateHostRuntime;
    /** Template roots and effects whose copies led to this runtime; spawning one of them again would never end. */
    @Getter(AccessLevel.NONE)
    private Set<Object> spawnChain = Set.of();
    /** The effect file this runtime was created from, if any. */
    @Setter
    @Nullable
    private ResourceLocation source;
    @Getter(AccessLevel.NONE)
    private final Set<Object> warnedRecursion = new HashSet<>();
    @Getter(AccessLevel.NONE)
    private final List<WeakReference<FXRuntime>> hierarchyCopies = new ArrayList<>();
    @Getter(AccessLevel.NONE)
    private int pruneCopiesAt = 16;
    /** Template objects whose animated values this copy takes once emitted: emitting resets them. */
    @Getter(AccessLevel.NONE)
    private List<Map.Entry<FXObject, FXObject>> templateValues = List.of();
    /** Sub-emitter templates that nothing playing ever starts. */
    private Set<UUID> idleSubEmitterTemplates = Set.of();

    static void forgetWarnings() {
        WARNED_UNREACHABLE.clear();
    }

    public FXRuntime(FXData fxData) {
        this.fxData = fxData;
        // created before any object is added, so addSceneObjectInternal is the ONE place that wires
        // per-object keep-alive — for construction and editor additions alike
        this.timelinePlayer = new TimelinePlayer(this, fxData.timeline());
        this.root = new EmptyFXObject();
        this.root.transform()._setInternalID(ROOT_UUID);
        addSceneObject(root);
        root.setName("root");
        initRuntime();
        // the always-on root drives the timeline once per tick (editor + in-world)
        if (root instanceof FXObject fxRoot) {
            fxRoot.setOnUpdateTick(() -> {
                // ⚠️ Re-applied every tick, not only in setRate: FXObject.reset() puts selfTimeScale
                // back to 1, and a control clip restarting a subtree resets the root with it. Runs
                // before the timeline's own speed tracks (evaluate -> applySpeed), so a track that
                // targets the root deliberately wins for that tick — see setRate.
                root.setSelfTimeScale(rate);
                if (!timelinePlayer.isEmpty()) {
                    timelinePlayer.tick(rate);
                }
                if (releasing && timelinePlayer.isFinished()) {
                    windDownAll();
                }
            });
            // and the per-frame animation pass; a frame is a share of a tick at `rate`, so rate 0 holds the pose
            fxRoot.setOnUpdateFrame(partialTicks -> {
                if (!timelinePlayer.isEmpty()) {
                    timelinePlayer.frame(partialTicks * rate);
                }
            });
        }
    }

    private void initRuntime() {
        for (var fxObject : fxData.objects()) {
            addSceneObjectInternal(fxObject);
        }
        for (var fxObject : fxData.objects()) {
            fxObject.setScene(this);
        }
        for (var fxObject : fxData.objects()) {
            if (fxObject.transform().parent() == null) {
                fxObject.transform().parent(root.transform(), false);
            }
            fxObject.transform().rebuildChildOrder();
        }
    }

    @Nullable
    @Override
    public ISceneObject getSceneObject(UUID uuid) {
        // unknown ids return null (a stale parent ref is re-parented to root by initRuntime, and
        // Transform.awake tolerates null); silently substituting the root here masked lookup bugs
        var object = objects.get(uuid);
        if (object != null) return object;
        // a sub-emitter copy still refers to the rest of the effect it was copied from
        var host = templateHostRuntime == null ? null : templateHostRuntime.get();
        return host == null || host == this ? null : host.getSceneObject(uuid);
    }

    @Override
    public Collection<ISceneObject> getAllSceneObjects() {
        return objects.values().stream().map(ISceneObject.class::cast).toList();
    }

    @Override
    public void addSceneObjectInternal(ISceneObject sceneObject) {
        if (sceneObject instanceof IFXObject fxObject) {
            var previous = objects.put(fxObject.id(), fxObject);
            if (fxObject instanceof FXInstanceObject instance && !instances.contains(instance)) {
                instances.add(instance);
            }
            if (previous != null) {
                if (previous != fxObject) {
                    Photon.LOGGER.warn("Duplicate fx runtime object id %s is replaced".formatted(fxObject.id()));
                    if (previous instanceof FXInstanceObject replaced) {
                        instances.remove(replaced);
                        replaced.stopAudio();
                    }
                }
            }
            // while the timeline has future content, every object must stay in the particle engine:
            // the root to drive the clock, the rest so clips can reactivate/restart them (an empty
            // timeline is always finished, so the supplier is inert for legacy FX)
            if (fxObject instanceof FXObject object) {
                // ... and an FX instance's timeline keeps what the instance placed, the same way
                object.setKeepAlive(() -> !timelinePlayer.isFinished() || hasInstances() && FXInstanceObject.keepsAlive(object));
            }
        } else {
            throw new IllegalArgumentException("%s is not an instance of IFXObject".formatted(sceneObject));
        }
    }

    @Override
    public void removeSceneObjectInternal(ISceneObject sceneObject) {
        if (sceneObject instanceof IFXObject fxObject) {
            objects.remove(fxObject.id());
            if (fxObject instanceof FXInstanceObject instance) {
                instances.remove(instance);
                instance.stopAudio();
            }
        } else {
            throw new IllegalArgumentException("%s is not an instance of IFXObject".formatted(sceneObject));
        }
    }

    /**
     * <b>How fast this whole playback runs</b> — 1 is normal, 0.5 half speed, 0 frozen. Both halves
     * of "the FX's time" are scaled together:
     *
     * <ul>
     *   <li>the objects' simulation, through the root's {@code selfTimeScale}, which every
     *       descendant inherits ({@link IFXObject#timeScale()}) and which
     *       {@code FXObject.tick} spends as its per-tick {@code dt};</li>
     *   <li>the <b>timeline's master clock</b> ({@link TimelinePlayer#tick(float)}), so activator,
     *       control, animation, signal and audio clips keep their places relative to the particles.
     *       Without this half a slowed FX ran its particles slowly and its timeline at full speed.</li>
     * </ul>
     *
     * <p><b>Cost</b>: above 1 the simulation sub-steps ({@code ceil(rate)} steps of {@code dt <= 1},
     * capped at {@code FXObject.MAX_SUBSTEPS}), which is the cost of the extra simulated time and
     * nothing more; at or below 1 it is one step per tick, exactly as before. A rate of 1 changes
     * no behaviour at all.
     *
     * <p>⚠️ Not persisted and not the timeline's: an FX whose own <b>speed track</b> targets the
     * root overwrites this for the ticks that track covers ({@code TimelinePlayer.applySpeed} runs
     * after the re-apply), which is the author's explicit intent winning over the caller's.
     *
     * <p>⚠️ Above 1 the timeline advances in steps larger than a tick, so a clip shorter than one
     * step can be stepped over; signals are not (they fire in the window {@code (last, now]}).
     */
    public void setRate(float rate) {
        this.rate = Math.max(0f, rate);
        root.setSelfTimeScale(this.rate);
    }

    /** Start playback: emit every object into the executor's particle engine and reset the timeline. */
    public void emit(IEffectExecutor effect) {
        emit(effect, 0);
    }

    /**
     * Start playback with a start delay (in ticks). Every object is emitted once up front; the
     * timeline only gates active/visibility and restarts objects via the {@link TimelinePlayer}.
     */
    public void emit(IEffectExecutor effect, int delay) {
        emit(effect, delay, null);
    }

    /** {@link #emit(IEffectExecutor, int)} from the start of {@code startSection} (null: from 0). */
    public void emit(IEffectExecutor effect, int delay, @Nullable String startSection) {
        emitted = true;
        destroyed = false;
        releasing = false;
        // track the owning engine for isValid(): same resolution as IFXObject.emit's engine pick
        this.host = effect.getLevel() instanceof DummyWorld dummyWorld
                && dummyWorld.getParticleManager() instanceof ParticleTickHost tickHost
                ? tickHost : VanillaParticleHost.INSTANCE;
        this.generationAtEmit = host.generation();
        if (root instanceof FXObject fxRoot) {
            fxRoot.setTickHost(host);
            fxRoot.setLastHostTick(host.tickCount());
            // a sub-emitter copy plays in the FX space of the effect it was copied from
            var templateHost = templateHostRuntime == null ? null : templateHostRuntime.get();
            if (templateHost != null && templateHost != this && templateHost.root instanceof FXObject hostRoot) {
                fxRoot.setFxOrigin(hostRoot.fxOriginX(), hostRoot.fxOriginY(), hostRoot.fxOriginZ());
            } else {
                fxRoot.chooseFxOrigin();
            }
        }
        collectSubEmitterTemplates();
        for (var fxObject : objects.values()) {
            if (subEmitterTemplates.contains(fxObject.id())) {
                fxObject.remove(true);
                if (fxObject instanceof FXObject obj) {
                    obj.setSelfActive(false);
                }
                continue;
            }
            fxObject.emit(effect);
            // set after emit: emit() resets the object, which zeroes its delay
            fxObject.setDelay(delay);
        }
        for (var pair : templateValues) {
            copyAnimatedValues(pair.getKey(), pair.getValue());
        }
        templateValues = List.of();
        timelinePlayer.begin(effect, startSection);
    }

    /**
     * The world position this playback simulates around, picked from where the root is when it is emitted: zero
     * near the world origin, else a nearby multiple of {@link FXObject#ORIGIN_GRID}. Positions in World simulation
     * space are stored relative to it.
     */
    public Vector3d getOrigin() {
        return root instanceof FXObject fxRoot ? fxRoot.getFxOrigin(new Vector3d()) : new Vector3d();
    }

    public boolean isSubEmitterTemplate(UUID id) {
        return subEmitterTemplates.contains(id);
    }

    private void collectSubEmitterTemplates() {
        Set<UUID> roots = null;
        Set<UUID> templates = null;
        Map<UUID, List<UUID>> targetsOf = null;
        for (var obj : objects.values()) {
            if (!(obj instanceof ParticleEmitter emitter)) continue;
            if (!emitter.config.subEmitters.isEnable() && !animatesSubEmittersEnable(emitter.id())) continue;
            for (var entry : emitter.config.subEmitters.getEmitters()) {
                if (entry.getTargetType() != SubEmittersSetting.TargetType.Hierarchy) continue;
                var targetId = entry.getHierarchyTarget().getTransformId();
                if (targetId == null || ROOT_UUID.equals(targetId)) continue;
                var target = objects.get(targetId);
                if (target == null || isSelfOrAncestor(target, emitter)) continue;
                if (roots == null) {
                    roots = new HashSet<>();
                    templates = new HashSet<>();
                    targetsOf = new HashMap<>();
                }
                roots.add(target.id());
                markSubtree(target, templates);
                targetsOf.computeIfAbsent(emitter.id(), k -> new ArrayList<>()).add(target.id());
            }
        }
        this.subEmitterTemplateRoots = roots == null ? Set.of() : roots;
        this.subEmitterTemplates = templates == null ? Set.of() : templates;
        this.idleSubEmitterTemplates = roots == null ? Set.of() : idleTemplates(roots, templates, targetsOf);
    }

    /** Templates only other templates start, none of which ever plays (A and B targeting each other). */
    private Set<UUID> idleTemplates(Set<UUID> roots, Set<UUID> templates, Map<UUID, List<UUID>> targetsOf) {
        var reached = new HashSet<UUID>();
        var queue = new ArrayDeque<UUID>();
        targetsOf.forEach((requester, targets) -> {
            if (!templates.contains(requester)) {
                for (var target : targets) if (reached.add(target)) queue.add(target);
            }
        });
        while (!queue.isEmpty()) {
            var subtree = new HashSet<UUID>();
            markSubtree(objects.get(queue.poll()), subtree);
            targetsOf.forEach((requester, targets) -> {
                if (subtree.contains(requester)) {
                    for (var target : targets) if (reached.add(target)) queue.add(target);
                }
            });
        }
        if (reached.size() == roots.size()) return Set.of();
        var idle = new HashSet<UUID>();
        for (var root : roots) {
            if (reached.contains(root)) continue;
            idle.add(root);
            if (WARNED_UNREACHABLE.add(root)) {
                Photon.LOGGER.warn("Sub-emitter template {} is only started by templates that never play themselves, so it never plays",
                        objects.get(root).getName());
            }
        }
        return Set.copyOf(idle);
    }

    private boolean animatesSubEmittersEnable(UUID emitterId) {
        var timelines = new ArrayList<Timeline>();
        timelines.add(fxData.timeline());
        for (var object : objects.values()) {
            if (object instanceof FXInstanceObject instance) timelines.add(instance.getTimeline());
        }
        for (var timeline : timelines) {
            for (var track : timeline.leafTracks(false)) {
                if (track instanceof AnimationTrack anim && emitterId.equals(anim.targetId())) {
                    for (var prop : anim.properties()) {
                        if (prop.type() instanceof ConfigPropertyType config && "subEmitters.enable".equals(config.storeKey())) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean isSelfOrAncestor(IFXObject candidate, IFXObject node) {
        for (var t = node.transform(); t != null; t = t.parent()) {
            if (t == candidate.transform()) return true;
        }
        return false;
    }

    private static void markSubtree(IFXObject rootObj, Set<UUID> out) {
        if (!out.add(rootObj.id())) return;
        for (var child : rootObj.transform().children()) {
            if (child.sceneObject() instanceof IFXObject fxChild) {
                markSubtree(fxChild, out);
            }
        }
    }

    /**
     * A copy of the hierarchy sub-emitter template {@code templateRootId} for {@code requester} (an emitter of this
     * runtime) to play. Null when there is no such template, or when playing it would copy the requester again.
     */
    @Nullable
    public FXRuntime instantiateSubtree(UUID templateRootId, boolean shareMaxParticles, @Nullable IFXObject requester) {
        if (spawnChain.contains(templateRootId)) {
            warnRecursion(templateRootId, requester);
            return null;
        }
        var host = templateHostRuntime == null ? null : templateHostRuntime.get();
        if (host != null && host != this) {
            return host.instantiate(templateRootId, shareMaxParticles, requester, spawnChain);
        }
        return instantiate(templateRootId, shareMaxParticles, requester, spawnChain);
    }

    @Nullable
    private FXRuntime instantiate(UUID templateRootId, boolean shareMaxParticles, @Nullable IFXObject requester,
                                  Set<Object> chain) {
        var templateRoot = objects.get(templateRootId);
        if (templateRoot == null) return null;
        // copies keep their ids, so the requester's id finds what it was copied from
        var requesterSource = requester == null ? null : objects.get(requester.id());
        if (requesterSource != null && isSelfOrAncestor(templateRoot, requesterSource)) {
            warnRecursion(templateRootId, requester);
            return null;
        }

        var sources = new ArrayList<IFXObject>();
        collectSubtree(templateRoot, sources, new HashSet<>(), true);
        var copies = new ArrayList<IFXObject>(sources.size());
        var byId = new HashMap<UUID, IFXObject>(sources.size());
        for (var src : sources) {
            var copy = src.copy(false);
            if (shareMaxParticles && copy instanceof ParticleEmitter copyEmitter && src instanceof ParticleEmitter srcEmitter) {
                copyEmitter.setSubEmitterTemplate(srcEmitter);
            }
            copies.add(copy);
            byId.put(copy.id(), copy);
        }
        for (int i = 0; i < sources.size(); i++) {
            var copy = copies.get(i);
            if (i == 0) {
                // placed where the template sits in the effect, then moved to each spawn point
                copy.transform()._setInternalParentID(null);
                copy.transform().localPosition(new Vector3f());
                copy.transform().localRotation(new Quaternionf(templateRoot.transform().rotation()));
                copy.transform().localScale(new Vector3f(templateRoot.transform().scale()));
            } else {
                var srcParent = sources.get(i).transform().parent();
                var parentCopy = srcParent == null ? null : byId.get(srcParent.id());
                if (parentCopy != null) {
                    copy.transform().parent(parentCopy.transform(), false);
                }
            }
        }

        var templateValues = new ArrayList<Map.Entry<FXObject, FXObject>>(sources.size());
        for (int i = 0; i < sources.size(); i++) {
            if (sources.get(i) instanceof FXObject from && copies.get(i) instanceof FXObject to) {
                templateValues.add(Map.entry(from, to));
            }
        }

        var subRuntime = new FXRuntime(new FXData(copies));
        subRuntime.templateHostRuntime = new WeakReference<>(this);
        subRuntime.spawnChain = extend(source == null ? chain : extend(chain, source), templateRootId);
        subRuntime.templateValues = templateValues;
        if (hierarchyCopies.size() >= pruneCopiesAt) {
            liveHierarchyCopies();
            pruneCopiesAt = Math.max(16, hierarchyCopies.size() * 2);
        }
        hierarchyCopies.add(new WeakReference<>(subRuntime));
        return subRuntime;
    }

    /** A copy starts with the values the timeline has given its template so far. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void copyAnimatedValues(FXObject from, FXObject to) {
        for (var binding : from.getFXObjectType().runtimeBindings()) {
            var value = binding.slot(from);
            if (value.isOverridden()) {
                ((RuntimeValue) binding.slot(to)).set(value.get());
            }
        }
    }

    /** The objects of this runtime and, for a sub-emitter copy, of the effect it was copied from. */
    public Iterable<IFXObject> reachableObjects() {
        var host = templateHostRuntime == null ? null : templateHostRuntime.get();
        return host == null || host == this ? objects.values() : Iterables.concat(objects.values(), host.objects.values());
    }

    /** The hierarchy sub-emitter copies of this effect still playing, which its timeline animates with their templates. */
    public List<FXRuntime> liveHierarchyCopies() {
        var live = new ArrayList<FXRuntime>(hierarchyCopies.size());
        hierarchyCopies.removeIf(ref -> {
            var copy = ref.get();
            if (copy == null || copy.emitted && !copy.isTracked()) return true;
            live.add(copy);
            return false;
        });
        return live;
    }

    /** {@code location} spawned for {@code requester} from this runtime: refused when it already led here. */
    public boolean admitsResourceSpawn(ResourceLocation location, @Nullable IFXObject requester) {
        if (location.equals(source) || spawnChain.contains(location)) {
            warnRecursion(location, requester);
            return false;
        }
        return true;
    }

    /** Called on a runtime created from an effect file to play as a sub-emitter of this one. */
    public void adoptAsResourceSpawn(FXRuntime spawned, ResourceLocation location) {
        var chain = source == null ? spawnChain : extend(spawnChain, source);
        spawned.spawnChain = extend(chain, location);
    }

    private static Set<Object> extend(Set<Object> chain, Object next) {
        var extended = new HashSet<>(chain);
        extended.add(next);
        return Set.copyOf(extended);
    }

    private void warnRecursion(Object target, @Nullable IFXObject requester) {
        var host = templateHostRuntime == null ? null : templateHostRuntime.get();
        var owner = host != null && host != this ? host : this;
        if (owner.warnedRecursion.add(target)) {
            Photon.LOGGER.warn("Sub-emitter of {} targets {}, which would spawn itself again; it is skipped",
                    requester == null ? "?" : requester.getName(), target);
        }
    }

    private void collectSubtree(IFXObject node, List<IFXObject> out, Set<UUID> seen, boolean isRoot) {
        // a nested template only plays when its own sub-emitter spawns it
        if (!isRoot && subEmitterTemplateRoots.contains(node.id())) return;
        if (!seen.add(node.id())) return;
        out.add(node);
        for (var child : node.transform().children()) {
            if (child.sceneObject() instanceof IFXObject fxChild) {
                collectSubtree(fxChild, out, seen, false);
            }
        }
    }

    public SectionControl sections() {
        return timelinePlayer.sections();
    }

    /**
     * Start the timeline of every FX instance that is active and has not started since its last reset, until
     * none is left: starting one can activate another inside it. Re-entrant calls return at once.
     */
    public void beginActiveInstances(IEffectExecutor effect) {
        if (instances.isEmpty() || beginningInstances) {
            return;
        }
        beginningInstances = true;
        try {
            boolean started;
            do {
                started = false;
                for (int i = 0; i < instances.size(); i++) {
                    if (instances.get(i).beginIfActive(effect)) {
                        started = true;
                    }
                }
            } while (started);
        } finally {
            beginningInstances = false;
        }
    }

    public boolean hasInstances() {
        return !instances.isEmpty();
    }

    /** Whether an FX instance's timeline is still playing, which outlasts this runtime's own. */
    public boolean hasRunningInstanceTimeline() {
        for (var instance : instances) {
            if (instance.isTimelinePlaying()) return true;
        }
        return false;
    }

    /** Silence what the FX instances' timelines play, which only their own evaluations would stop. */
    public void stopInstanceAudio() {
        instances.forEach(FXInstanceObject::stopAudio);
    }

    /** @deprecated typo; use {@link #emit(IEffectExecutor)}. */
    @Deprecated
    public void emmit(IEffectExecutor effect) {
        emit(effect);
    }

    /** @deprecated typo; use {@link #emit(IEffectExecutor, int)}. */
    @Deprecated
    public void emmit(IEffectExecutor effect, int delay) {
        emit(effect, delay);
    }

    /**
     * The FX has nothing left to do: the timeline has no future content AND no object is still
     * playing. A looping emitter never finishes on its own (destroy it via its executor). A destroyed
     * runtime finishes once its remnants drain (immediately when destroyed with {@code force}).
     */
    public boolean isFinished() {
        return timelinePlayer.isFinished()
                && objects.values().stream().noneMatch(IFXObject::isPlaying);
    }

    /** Inverse of {@link #isFinished()} — "the FX is still running". Prefer isFinished() in new code. */
    public boolean isAlive() {
        return !isFinished();
    }

    /**
     * Whether this runtime's particles are still tracked by their particle engine. This is the safe
     * check for callers who CACHE a runtime: the vanilla {@code ParticleEngine} silently discards all
     * particles on level change, {@code /photon_client clear_particles}, or when another mod reaches
     * in — a cached runtime has no other way to notice.
     * <p>
     * False before {@link #emit}, after {@link #destroy}, once the FX {@link #isFinished() finished}
     * and drained, and after the engine discarded its particles. O(1) and cheap to call every tick:
     * the two known wipe paths invalidate immediately (wipe generation); anything else that stops the
     * engine from ticking the root is caught at most one engine tick late (heartbeat). A paused game
     * does not invalidate (the heartbeat clock only advances when particles actually tick).
     */
    public boolean isValid() {
        return !destroyed && isTracked();
    }

    /** {@link #isValid()} minus "not destroyed": stays true while a destroyed effect's remnants play out. */
    public boolean isTracked() {
        if (!emitted) {
            return false;
        }
        if (host == null || !(root instanceof FXObject fxRoot)) {
            return true; // untrackable host: degrade to the state flags above
        }
        if (generationAtEmit != host.generation()) {
            return false;
        }
        // <=1: this may be queried mid-engine-tick, before the root has ticked this round
        return host.tickCount() - fxRoot.getLastHostTick() <= 1;
    }

    /** Whether it plays until something stops it: an emitter loops, or its timeline goes round and round. */
    public boolean loopsForever() {
        if (timelinePlayer.loopsForever()) return true;
        for (var object : objects.values()) {
            if (object instanceof IParticleEmitter emitter && emitter.isLooping()
                    || object instanceof FXInstanceObject instance && instance.nestedPlayer() != null && instance.nestedPlayer().loopsForever()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Stop this runtime for good; it is no longer {@link #isValid() valid} from here on. {@code force} drops everything
     * at once. Otherwise the timeline's release section plays out first, if it has one, then everything winds down:
     * nothing new starts and remnants drain. A later {@link #emit} revives the runtime (editor replay).
     */
    public void destroy(boolean force) {
        if (force) {
            destroyed = true;
            releasing = false;
            timelinePlayer.stop();
            for (var fxObject : objects.values()) {
                fxObject.remove(true);
            }
            return;
        }
        // a dead entity's executor calls this every tick
        if (destroyed) return;
        destroyed = true;
        if (timelinePlayer.beginWindDown()) {
            releasing = true;
            return;
        }
        windDownAll();
    }

    private void windDownAll() {
        releasing = false;
        timelinePlayer.stop();
        if (root instanceof FXObject fxRoot) {
            fxRoot.windDown();
        } else {
            for (var fxObject : objects.values()) {
                fxObject.remove(false);
            }
        }
    }

    /** Whether a non-forced {@link #destroy} is still playing the release section. */
    public boolean isReleasing() {
        return releasing;
    }

    @Nullable
    public IFXObject findObject(String name) {
        for (var fxObject : objects.values()) {
            if (fxObject.getName().equals(name)) {
                return fxObject;
            }
        }
        return null;
    }

    public List<IFXObject> findObjects(String name) {
        var list = new ArrayList<IFXObject>();
        for (var fxObject : objects.values()) {
            if (fxObject.getName().equals(name)) {
                list.add(fxObject);
            }
        }
        return list;
    }
}
