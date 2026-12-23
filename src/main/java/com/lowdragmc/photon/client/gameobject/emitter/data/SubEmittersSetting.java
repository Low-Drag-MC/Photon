package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigList;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.SearchComponentConfigurator;
import com.lowdragmc.lowdraglib2.configurator.ui.TransformRefConfigurator;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.TransformRef;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.utils.UIElementProvider;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib2.syncdata.annotation.ReadOnlyManaged;
import com.lowdragmc.photon.client.collision.BlockFilter;
import com.lowdragmc.photon.client.collision.CollisionEvent;
import com.lowdragmc.photon.client.collision.Contact;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.IEffectExecutor;
import com.lowdragmc.photon.client.gameobject.FXObject;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.gui.editor.view.FXHierarchyView;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * @author KilaBash
 * @date 2023/7/17
 * @implNote SubEmittersSetting
 */
@Setter
@Getter
public class SubEmittersSetting extends ToggleGroup {

    public static final int MAX_SUB_EMITTER_DEPTH = 16;

    @Configurable(name = "SubEmittersSetting.emitters")
    @ConfigList(configuratorMethod = "buildEmitterConfigurator", addDefaultMethod = "addDefaultEmitter")
    @ReadOnlyManaged(serializeMethod = "emittersSerialize", deserializeMethod = "emittersDeserialize")
    protected List<Emitter> emitters = new ArrayList<>();

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    public static class Runtime {
        private final SubEmittersSetting config;
        public final RuntimeValue<Boolean> enable;
        public final RuntimeValue<List<Emitter>> emitters;

        public Runtime(SubEmittersSetting config) {
            this.config = config;
            this.enable = new RuntimeValue<>(config::isEnable);
            this.emitters = new RuntimeValue<>(config::getEmitters);
        }

        public boolean isEnable() {
            return enable.get();
        }

        public void triggerEvent(TileParticle father, Event event) {
            triggerEvent(father, event, null);
        }

        public void triggerEvent(TileParticle father, Event event, @Nullable CollisionEvent contact) {
            triggerEvent(father, event, contact, null);
        }

        /**
         * {@link #triggerEvent(TileParticle, Event, CollisionEvent)} with where the contact was in world space,
         * in double precision: the event's own float position is off by up to a few blocks far from the origin.
         */
        public void triggerEvent(TileParticle father, Event event, @Nullable CollisionEvent contact,
                                 @Nullable Vector3d contactWorld) {
            for (Emitter candidate : emitters.get()) {
                if (candidate.event == event && candidate.accepts(contact)) {
                    candidate.spawnEmitter(father, contact, contactWorld);
                }
            }
        }

        public void triggerTickEvent(TileParticle father, float dt) {
            var newTick = Mth.floor(father.getAge());
            if (newTick <= Mth.floor(father.getAge() - dt)) {
                return;
            }
            for (Emitter candidate : emitters.get()) {
                if (candidate.event == Event.Tick && newTick % Math.max(1, candidate.tickInterval) == 0) {
                    candidate.spawnEmitter(father);
                }
            }
        }

        public void triggerManual(ParticleEmitter owner, int index, @Nullable TileParticle particle,
                                  @Nullable SubEmitterSnapshot snapshot) {
            triggerManual(owner, index, particle, snapshot, null);
        }

        /** {@link #triggerManual(ParticleEmitter, int, TileParticle, SubEmitterSnapshot)} placed at {@code fxPosition} (FX space of {@code owner}) when given. */
        public void triggerManual(ParticleEmitter owner, int index, @Nullable TileParticle particle,
                                  @Nullable SubEmitterSnapshot snapshot, @Nullable Vector3f fxPosition) {
            var list = emitters.get();
            if (index < 0 || index >= list.size()) return;
            var entry = list.get(index);
            if (particle != null) {
                entry.spawnManualForParticle(particle);
            } else if (snapshot != null) {
                entry.spawnFromSnapshot(owner, snapshot,
                        fxPosition == null ? null : owner.fxToWorld(fxPosition, new Vector3d()));
            }
        }

        public void clear() {
            enable.clear();
            emitters.clear();
        }
    }

    private Configurator buildEmitterConfigurator(Supplier<Emitter> getter, Consumer<Emitter> setter) {
        var instance = getter.get();
        if (instance != null && instance.createDirectConfigurator() instanceof ConfiguratorGroup group) {
            group.setCollapse(false);
            group.lineContainer.setDisplay(false);
            return group;
        }
        return new Configurator();
    }

    private Emitter addDefaultEmitter() {
        var emitter = new Emitter();
        emitter.spawnAtContact = true;
        return emitter;
    }

    private IntTag emittersSerialize(List<Emitter> bursts) {
        return IntTag.valueOf(bursts.size());
    }

    private List<Emitter> emittersDeserialize(IntTag tag) {
        var groups = new ArrayList<Emitter>();
        for (int i = 0; i < tag.intValue(); i++) {
            groups.add(new Emitter());
        }
        return groups;
    }

    public enum TargetType {
        Resource,
        Hierarchy
    }

    /** Particle applies inherited color/size/rotation/remaining-lifetime per spawned particle (Unity); Emitter mutates the sub-emitter itself (legacy V1-V7). */
    public enum InheritMode {
        Particle,
        Emitter
    }

    public enum Event {
        Birth,
        Death,
        Collision,
        FirstCollision,
        Tick,
        TriggerEnter,
        TriggerExit,
        Manual;

        /** Whether a contact can be behind it, which is what {@link Surface} filters. */
        public boolean fromContact() {
            return this == Death || this == Collision || this == FirstCollision || isTrigger();
        }

        public boolean isTrigger() {
            return this == TriggerEnter || this == TriggerExit;
        }
    }

    public enum Surface {
        Any,
        Blocks,
        Fluids,
        Entities,
        Colliders
    }

    @Setter
    @Getter
    public static class Emitter implements IConfigurable, IPersistedSerializable {
        @Configurable(name = "Emitter.targetType", tips = "photon.emitter.config.sub_emitters.emitter.target_type")
        protected TargetType targetType = TargetType.Resource;
        @Nullable
        @Persisted
        protected Identifier fxLocation = null;
        @Persisted
        protected TransformRef hierarchyTarget = new TransformRef();
        @Configurable(name = "Emitter.event", tips = "photon.emitter.config.sub_emitters.emitter.event")
        protected Event event = Event.Birth;
        @Configurable(name = "Emitter.emitProbability", tips = "photon.emitter.config.sub_emitters.emitter.emit_probability")
        @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, min = 0, max = 1, defaultValue = 1, curveConfig = @CurveConfig(bound = {0, 1}, xAxis = "lifetime", yAxis = "probability"))
        protected NumberFunction emitProbability = NumberFunction.constant(1);
        @Configurable(name = "Emitter.tickInterval", tips = "photon.emitter.config.sub_emitters.emitter.tick_interval")
        @ConfigNumber(range = {1, Integer.MAX_VALUE})
        protected int tickInterval = 1;
        @Configurable(name = "Emitter.followParent", tips = "photon.emitter.config.sub_emitters.emitter.follow_parent")
        protected boolean followParent = true;
        @Configurable(name = "Emitter.alignToVelocity", tips = "photon.emitter.config.sub_emitters.emitter.align_to_velocity")
        protected boolean alignToVelocity = false;
        @Configurable(name = "Emitter.shareMaxParticles", tips = "photon.emitter.config.sub_emitters.emitter.share_max_particles")
        protected boolean shareMaxParticles = true;
        @Configurable(name = "Emitter.inheritMode", tips = "photon.emitter.config.sub_emitters.emitter.inherit_mode")
        protected InheritMode inheritMode = InheritMode.Particle;
        @Configurable(name = "Emitter.inheritColor", tips = "photon.emitter.config.sub_emitters.emitter.inherit_color")
        protected boolean inheritColor = false;
        @Configurable(name = "Emitter.inheritSize", tips = "photon.emitter.config.sub_emitters.emitter.inherit_size")
        protected boolean inheritSize = false;
        @Configurable(name = "Emitter.inheritRotation", tips = "photon.emitter.config.sub_emitters.emitter.inherit_rotation")
        protected boolean inheritRotation = false;
        @Configurable(name = "Emitter.inheritLifetime", tips = "photon.emitter.config.sub_emitters.emitter.inherit_lifetime")
        protected boolean inheritLifetime = false;
        @Configurable(name = "Emitter.inheritDuration", tips = "photon.emitter.config.sub_emitters.emitter.inherit_duration")
        protected boolean inheritDuration = false;
        /** Saved before V8, when inheritDuration reached every emitter but particle emitters. */
        @Persisted
        protected boolean legacyDuration = false;
        @Configurable(name = "Emitter.spawnAtContact", tips = "photon.emitter.config.sub_emitters.emitter.spawn_at_contact")
        protected boolean spawnAtContact = false;
        @Configurable(name = "Emitter.alignToNormal", tips = "photon.emitter.config.sub_emitters.emitter.align_to_normal")
        protected boolean alignToNormal = false;
        @Configurable(name = "Emitter.surface", tips = "photon.emitter.config.sub_emitters.emitter.surface")
        protected Surface surface = Surface.Any;
        @Configurable(name = "Emitter.surfaceBlocks", tips = "photon.emitter.config.sub_emitters.emitter.surface_blocks")
        @ConfigList(configuratorMethod = "buildBlockEntry", addDefaultMethod = "addEmptyEntry")
        @ReadOnlyManaged(serializeMethod = "stringsSerialize", deserializeMethod = "stringsDeserialize")
        protected List<String> surfaceBlocks = new ArrayList<>();
        @Nullable
        private volatile SurfaceFilter surfaceFilter;

        private record SurfaceFilter(List<String> entries, int tags, @Nullable BlockFilter filter) {
        }

        public TargetType getTargetType() {
            return targetType == null ? TargetType.Resource : targetType;
        }

        public InheritMode getInheritMode() {
            return inheritMode == null ? InheritMode.Particle : inheritMode;
        }

        public boolean hasTarget() {
            return getTargetType() == TargetType.Hierarchy
                    ? hierarchyTarget != null && hierarchyTarget.getTransformId() != null
                    : fxLocation != null;
        }

        public boolean accepts(@Nullable CollisionEvent contact) {
            var surface = getSurface();
            if (surface == Surface.Any || event == null || !event.fromContact()) return true;
            // the Triggers module reports volumes, not contacts: there is no surface to filter
            if (contact == null) return event.isTrigger();
            byte kind = switch (surface) {
                case Blocks -> Contact.BLOCK;
                case Fluids -> Contact.FLUID;
                case Entities -> Contact.ENTITY;
                default -> Contact.COLLIDER;
            };
            if (contact.kind() != kind) return false;
            if (surface != Surface.Blocks && surface != Surface.Fluids) return true;
            var filter = blockFilter();
            return filter == null || (contact.target() instanceof BlockState state && filter.test(state));
        }

        public Surface getSurface() {
            return surface == null ? Surface.Any : surface;
        }

        @Nullable
        private BlockFilter blockFilter() {
            var cached = surfaceFilter;
            int tags = BlockFilter.tagGeneration();
            if (cached == null || cached.tags != tags || !cached.entries.equals(surfaceBlocks)) {
                var entries = List.copyOf(surfaceBlocks.stream().map(entry -> entry == null ? "" : entry).toList());
                cached = new SurfaceFilter(entries, tags, BlockFilter.of(entries, List.of()));
                surfaceFilter = cached;
            }
            return cached.filter;
        }

        private String addEmptyEntry() {
            return "";
        }

        private Configurator buildBlockEntry(Supplier<String> getter, Consumer<String> setter) {
            return IdLists.blockEntry(getter, setter);
        }

        private ListTag stringsSerialize(List<String> values) {
            return IdLists.serialize(values);
        }

        private List<String> stringsDeserialize(ListTag tag) {
            return IdLists.deserialize(tag);
        }

        public void spawnEmitter(TileParticle father) {
            spawnEmitter(father, null);
        }

        public void spawnEmitter(TileParticle father, @Nullable CollisionEvent contact) {
            spawnEmitter(father, contact, null);
        }

        /** {@link #spawnEmitter(TileParticle, CollisionEvent)} with the contact's world position in double precision. */
        public void spawnEmitter(TileParticle father, @Nullable CollisionEvent contact, @Nullable Vector3d contactWorld) {
            if (!hasTarget()) return;
            // Probability roll stays on the particle's update thread.
            boolean spawns = father.getRandomSource().nextFloat() < emitProbability.getFloat(father.getT(0),
                    () -> father.getMemRandom("sub_emitter_probability"));
            if (father.getEmitter() instanceof ParticleEmitter particleEmitter) {
                if (particleEmitter.getSubEmitterSpawnDepth() >= MAX_SUB_EMITTER_DEPTH) return;
                boolean dedupes = contact != null && particleEmitter.dedupes(contact);
                if (!spawns && !dedupes) return;
                particleEmitter.scheduleSubEmitterSpawn(father.nextSpawnOrder(), event == Event.Birth ? father : null, () -> {
                    if (dedupes && !particleEmitter.passesDedupe(father, contact)) return;
                    if (spawns) doSpawn(father, contact, contactWorld);
                });
            } else if (spawns) {
                doSpawn(father, contact, contactWorld);
            }
        }

        void spawnManualForParticle(TileParticle father) {
            if (!hasTarget()) return;
            if (father.getEmitter() instanceof ParticleEmitter pe && pe.getSubEmitterSpawnDepth() >= MAX_SUB_EMITTER_DEPTH) {
                return;
            }
            boolean spawns = father.getRandomSource().nextFloat() < emitProbability.getFloat(father.getT(0),
                    () -> father.getMemRandom("sub_emitter_probability"));
            if (spawns) {
                doSpawn(father, null, null);
            }
        }

        void spawnFromSnapshot(ParticleEmitter owner, SubEmitterSnapshot snapshot, @Nullable Vector3d worldPosition) {
            if (!hasTarget() || owner.getSubEmitterSpawnDepth() >= MAX_SUB_EMITTER_DEPTH) return;
            boolean spawns = owner.getRandomSource().nextFloat() < emitProbability.get(snapshot.t(),
                    () -> owner.getRandomSource().nextFloat()).floatValue();
            if (!spawns) return;
            var executor = owner.getEffectExecutor();
            if (executor == null) return;
            var runtime = createSubRuntime(owner);
            if (runtime == null) return;
            applyAndEmit(runtime, owner, executor, snapshot, worldPosition, null, null, null);
        }

        private void doSpawn(TileParticle father, @Nullable CollisionEvent contact, @Nullable Vector3d contactWorld) {
            var owner = father.getEmitter();
            var executor = owner.getEffectExecutor();
            if (executor == null) return;
            var runtime = createSubRuntime(owner);
            if (runtime == null) return;
            var snapshot = SubEmitterSnapshot.from(father);
            boolean attachFollow = event == Event.Birth && followParent && father.isAlive();
            applyAndEmit(runtime, owner, executor, snapshot, father.getWorldPosition(1f, new Vector3d()), contact,
                    contactWorld, attachFollow ? father : null);
        }

        @Nullable
        private FXRuntime createSubRuntime(IParticleEmitter owner) {
            var hostRuntime = owner.getScene() instanceof FXRuntime scene ? scene : null;
            if (getTargetType() == TargetType.Hierarchy) {
                var targetId = hierarchyTarget == null ? null : hierarchyTarget.getTransformId();
                if (targetId == null || hostRuntime == null) return null;
                return hostRuntime.instantiateSubtree(targetId, shareMaxParticles, owner.self());
            }
            if (fxLocation == null) return null;
            if (hostRuntime != null && !hostRuntime.admitsResourceSpawn(fxLocation, owner.self())) return null;
            var fx = FXHelper.getFX(fxLocation);
            if (fx == null) return null;
            var runtime = fx.createRuntime();
            if (hostRuntime != null) hostRuntime.adoptAsResourceSpawn(runtime, fxLocation);
            return runtime;
        }

        /** {@code worldPosition} and {@code contactWorld}, when given, place it exactly where the floats in {@code snapshot} and {@code contact} only come close far from the origin. */
        private void applyAndEmit(FXRuntime runtime, IParticleEmitter owner, IEffectExecutor executor,
                                  SubEmitterSnapshot snapshot, @Nullable Vector3d worldPosition,
                                  @Nullable CollisionEvent contact, @Nullable Vector3d contactWorld,
                                  @Nullable TileParticle followTarget) {
            int nextDepth = owner instanceof ParticleEmitter pe ? pe.getSubEmitterSpawnDepth() + 1 : 1;
            if (contact != null && spawnAtContact) {
                if (contactWorld != null) {
                    runtime.root.setWorldPosition(contactWorld.x, contactWorld.y, contactWorld.z);
                } else {
                    runtime.root.updatePos(contact.position());
                }
            } else if (worldPosition != null) {
                runtime.root.setWorldPosition(worldPosition.x, worldPosition.y, worldPosition.z);
            } else {
                runtime.root.updatePos(snapshot.worldPosition());
            }
            if (contact != null && alignToNormal) {
                var normal = contact.normal();
                if (normal.lengthSquared() > 0.5f) {
                    runtime.root.updateRotation(new Quaternionf().rotationTo(0, 1, 0, normal.x, normal.y, normal.z));
                }
            } else if (alignToVelocity) {
                var rot = velocityRotation(snapshot.worldVelocity());
                if (rot != null) {
                    runtime.root.updateRotation(rot);
                }
            }

            boolean particleMode = getInheritMode() == InheritMode.Particle;
            boolean hasParticleInherit = particleMode && (inheritColor || inheritSize || inheritRotation || inheritLifetime);
            var inheritance = hasParticleInherit ? SubEmitterInheritance.from(snapshot, this) : null;
            for (var value : runtime.objects.values()) {
                if (value instanceof ParticleEmitter pe) {
                    pe.setSubEmitterSpawnDepth(nextDepth);
                    if (inheritance != null) {
                        pe.setSubEmitterInheritance(inheritance);
                    }
                }
            }

            runtime.emit(executor);
            if (owner instanceof ParticleEmitter pe) {
                pe.trackSpawnedRuntime(runtime);
            }

            for (var value : runtime.objects.values()) {
                if (value instanceof IParticleEmitter particleEmitter) {
                    if (inheritDuration) {
                        float fatherLife = snapshot.totalLifetime();
                        int life = fatherLife > 0f ? Math.max(1, Math.round(fatherLife)) : 0;
                        if (particleEmitter instanceof ParticleEmitter pe && !legacyDuration) {
                            if (life > 0) pe.runtime().duration.set(life);
                        } else {
                            particleEmitter.self().setLifetime(life);
                        }
                    }
                    if (!particleMode) {
                        if (inheritLifetime) {
                            particleEmitter.setAge((int) snapshot.age());
                        }
                        if (inheritColor) {
                            particleEmitter.setRGBAColor(snapshot.color());
                        }
                        if (inheritSize) {
                            particleEmitter.transform().scale(snapshot.size());
                        }
                        if (inheritRotation) {
                            var xyz = snapshot.rotation();
                            particleEmitter.transform().rotation(new Quaternionf().rotationXYZ(xyz.x, xyz.y, xyz.z));
                        }
                    }
                }
            }

            if (followTarget != null && runtime.root instanceof FXObject fxRoot) {
                var existingTick = fxRoot.getOnUpdateTick();
                TileParticle[] parentRef = {followTarget};
                fxRoot.setOnUpdateTick(() -> {
                    if (existingTick != null) existingTick.run();
                    var parent = parentRef[0];
                    if (parent == null) return;
                    if (runtime.isDestroyed()) {
                        parentRef[0] = null;
                        return;
                    }
                    if (!parent.isAlive()) {
                        parentRef[0] = null;
                        runtime.destroy(false);
                        return;
                    }
                    var position = parent.getWorldPosition(1f, new Vector3d());
                    fxRoot.setWorldPosition(position.x, position.y, position.z);
                    if (alignToVelocity) {
                        var rot = velocityRotation(parent.getRealVelocity());
                        if (rot != null) fxRoot.updateRotation(rot);
                    }
                    if (hasParticleInherit) {
                        var liveInherit = SubEmitterInheritance.from(SubEmitterSnapshot.from(parent), this);
                        for (var value : runtime.objects.values()) {
                            if (value instanceof ParticleEmitter pe) {
                                pe.setSubEmitterInheritance(liveInherit);
                            }
                        }
                    }
                });
            }
        }

        @Nullable
        private static Quaternionf velocityRotation(Vector3f vel) {
            if (!vel.isFinite() || vel.lengthSquared() <= 1e-10f) return null;
            var dir = new Vector3f(vel).normalize();
            return new Quaternionf().rotationTo(0f, 1f, 0f, dir.x, dir.y, dir.z);
        }

        @Override
        public void buildConfigurator(ConfiguratorGroup father) {
            var candidates = new ArrayList<String>();
            candidates.add("");
            FXHelper.listAllFX().forEach(fx -> candidates.add(fx.toString()));

            var fxRow = new SearchComponentConfigurator<>("fx",
                    () -> fxLocation == null ? "" : fxLocation.toString(),
                    v -> fxLocation = (v == null || v.isEmpty()) ? null : Identifier.parse(v),
                    "", true,
                    (word, handler) -> {
                        if (Thread.currentThread().isInterrupted()) return;
                        var search = word.toLowerCase(Locale.ROOT);
                        for (var candidate : candidates) {
                            if (Thread.currentThread().isInterrupted()) return;
                            if (candidate.toLowerCase(Locale.ROOT).contains(search)) {
                                handler.accept(candidate);
                            }
                        }
                    },
                    s -> s,
                    UIElementProvider.text(s -> Component.literal(s == null || s.isEmpty() ? "---" : s)))
                    .setTips("photon.emitter.config.sub_emitters.emitter.name");

            var hierarchyRow = new TransformRefConfigurator("Emitter.hierarchyTarget",
                    () -> hierarchyTarget == null ? new TransformRef() : hierarchyTarget,
                    v -> hierarchyTarget = v == null ? new TransformRef() : v,
                    new TransformRef(), true) {
                @Override
                protected boolean canDropObject(@Nonnull Object object) {
                    return object instanceof FXHierarchyView.DraggingNode || super.canDropObject(object);
                }

                @Override
                protected void onDropObject(@Nonnull Object object) {
                    if (object instanceof FXHierarchyView.DraggingNode(var draggedNode)) {
                        onValueUpdatePassively(new TransformRef(draggedNode.key.transform()));
                        updateValue();
                    } else {
                        super.onDropObject(object);
                    }
                }
            }.setTips("photon.emitter.config.sub_emitters.emitter.hierarchy_target");

            int startIndex = father.getConfigurators().size();
            IConfigurable.super.buildConfigurator(father);

            int targetInsertIndex = Math.min(startIndex + 1, father.getConfigurators().size());
            var configurators = father.getConfigurators();
            for (int i = startIndex; i < configurators.size(); i++) {
                var field = configurators.get(i).getSourceField();
                if (field != null && "targetType".equals(field.getName())) {
                    targetInsertIndex = i + 1;
                    break;
                }
            }
            father.addConfiguratorAt(fxRow, targetInsertIndex);
            father.addConfiguratorAt(hierarchyRow, targetInsertIndex + 1);

            Configurator tickRow = null;
            Configurator followRow = null;
            Configurator shareCapRow = null;
            var contactRows = new ArrayList<Configurator>(4);
            for (int i = startIndex; i < configurators.size(); i++) {
                var row = configurators.get(i);
                var field = row.getSourceField();
                if (field == null) continue;
                switch (field.getName()) {
                    case "tickInterval" -> tickRow = row;
                    case "followParent" -> followRow = row;
                    case "shareMaxParticles" -> shareCapRow = row;
                    case "spawnAtContact", "alignToNormal", "surface", "surfaceBlocks" -> contactRows.add(row);
                }
            }

            var finalTick = tickRow;
            var finalFollow = followRow;
            var finalShare = shareCapRow;
            Runnable sync = () -> {
                boolean isHier = getTargetType() == TargetType.Hierarchy;
                fxRow.setDisplay(!isHier);
                hierarchyRow.setDisplay(isHier);
                if (finalShare != null) finalShare.setDisplay(isHier);
                if (finalTick != null) finalTick.setDisplay(event == Event.Tick);
                if (finalFollow != null) finalFollow.setDisplay(event == Event.Birth);
                boolean contact = event != null && event.fromContact();
                for (var r : contactRows) r.setDisplay(contact);
            };
            sync.run();
            TargetType[] lastType = {getTargetType()};
            Event[] lastEvent = {event};
            father.addEventListener(UIEvents.TICK, e -> {
                var curType = getTargetType();
                if (lastType[0] != curType || lastEvent[0] != event) {
                    lastType[0] = curType;
                    lastEvent[0] = event;
                    sync.run();
                }
            });
        }
    }
}
