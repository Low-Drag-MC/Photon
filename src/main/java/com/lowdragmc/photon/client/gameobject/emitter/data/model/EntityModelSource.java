package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.client.vfx.runtime.HiddenEntities;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import java.lang.ref.WeakReference;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * What an entity looks like. VFX graphs follow the entity itself, pose, textures and all ({@link #find}); whatever
 * only knows meshes gets the {@link #figure}, standing still.
 */
@OnlyIn(Dist.CLIENT)
@LDLRegisterClient(name = "entity_model", registry = "photon:model_source")
public final class EntityModelSource implements IModelSource {
    public enum Whose {
        Owner, Living, Players, All, Nobody
    }

    @Configurable(name = "EntityModelSource.whose", tips = "photon.model_source.entity_model.whose.tips")
    private Whose whose = Whose.Owner;
    @Configurable(name = "EntityModelSource.range", tips = "photon.model_source.entity_model.range.tips")
    @ConfigNumber(range = {0, 256}, wheel = 1)
    private float range = 16;
    @Configurable(name = "EntityModelSource.layers", tips = "photon.model_source.entity_model.layers.tips")
    private boolean layers = true;
    @Configurable(name = "EntityModelSource.hides", tips = "photon.model_source.entity_model.hides.tips")
    private boolean hides;
    @Configurable(name = "EntityModelSource.hidesAfter", tips = "photon.model_source.entity_model.hidesAfter.tips")
    @ConfigNumber(range = {0, 3600}, wheel = 0.1)
    private float hidesAfter;
    @Configurable(name = "EntityModelSource.hidesFor", tips = "photon.model_source.entity_model.hidesFor.tips")
    @ConfigNumber(range = {0, 3600}, wheel = 0.1)
    private float hidesFor;
    @Configurable(name = "EntityModelSource.standIn", tips = "photon.model_source.entity_model.standIn.tips")
    private boolean standIn = true;
    @Configurable(name = "EntityModelSource.figure", tips = "photon.model_source.entity_model.figure.tips")
    private EntityType<?> figure = EntityType.PLAYER;
    @Nullable
    private final WeakReference<Entity> given;

    public EntityModelSource() {
        given = null;
    }

    /** That one, whoever has the effect. Cannot be saved. */
    public EntityModelSource(Entity entity) {
        given = new WeakReference<>(entity);
        standIn = false;
    }

    public EntityModelSource(Whose whose, float range, EntityType<?> figure) {
        this();
        this.whose = whose;
        this.range = range;
        this.figure = figure;
    }

    public EntityModelSource setLayers(boolean layers) {
        this.layers = layers;
        return this;
    }

    public EntityModelSource setHides(boolean hides) {
        this.hides = hides;
        return this;
    }

    /** Leaves it to be seen for the first seconds. */
    public EntityModelSource setHidesAfter(float seconds) {
        this.hidesAfter = seconds;
        return this;
    }

    /** Hides it only that many seconds. 0 for as long as the effect plays. */
    public EntityModelSource setHidesFor(float seconds) {
        this.hidesFor = seconds;
        return this;
    }

    public EntityModelSource setStandIn(boolean standIn) {
        this.standIn = standIn;
        return this;
    }

    public Whose whose() {
        return whose;
    }

    /** In the pose it has then, in the space of the object. */
    @Override
    public IModelSource taken(Moment moment) {
        var entity = whom(moment.level(), moment.owner(), moment.place());
        var form = entity == null ? figure() : EntityForm.of(entity, layers);
        if (form == null || form.mesh().isEmpty()) return new TakenMeshSource(PhotonMesh.EMPTY, false);
        var place = entity == null ? new Matrix4f() : moment.toLocal(form.place());
        var turn = place.normal(new Matrix3f());
        var geometry = form.geometry().clone();
        var point = new Vector3f();
        for (int i = 0; i < geometry.length; i += PhotonMesh.FLOATS_PER_GEOMETRY) {
            place.transformPosition(point.set(geometry[i], geometry[i + 1], geometry[i + 2]));
            for (int axis = 0; axis < 3; axis++) geometry[i + axis] = point.get(axis);
            turn.transform(point.set(geometry[i + 3], geometry[i + 4], geometry[i + 5])).normalize();
            for (int axis = 0; axis < 3; axis++) geometry[i + 3 + axis] = point.get(axis);
        }
        var whom = new WeakReference<>(entity);
        var seen = TextureHoles.seen(form.mesh().withGeometry(geometry, null, 0), form.textures());
        return TakenMeshSource.of(seen.mesh(), seen.textures(), now -> hide(whom.get(), now.seconds(), null));
    }

    /** The same for whoever stands for no effect. */
    @Nullable
    public EntityForm find(@Nullable Level level, @Nullable Entity owner, Vector3d place, double seconds) {
        return find(level, owner, place, seconds, null);
    }

    /** The entity as it is now, for an effect of {@code owner} at {@code place} that plays for {@code seconds}. Null when there is none. */
    @Nullable
    public EntityForm find(@Nullable Level level, @Nullable Entity owner, Vector3d place, double seconds, @Nullable VFXInstance effect) {
        var entity = whom(level, owner, place);
        if (entity == null) return null;
        hide(entity, seconds, effect);
        return EntityForm.of(entity, layers);
    }

    /** Keeps whom it shows out of sight, for an effect that has no use for the model itself just now. */
    public void hide(Moment moment, VFXInstance effect) {
        if (hides) hide(whom(moment.level(), moment.owner(), moment.place()), moment.seconds(), effect);
    }

    private void hide(@Nullable Entity entity, double seconds, @Nullable VFXInstance by) {
        if (entity != null && hides && seconds >= hidesAfter && (hidesFor <= 0 || seconds < hidesAfter + hidesFor)) HiddenEntities.hide(entity, by);
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        int before = father.getConfigurators().size();
        IModelSource.super.buildConfigurator(father);
        var rows = List.copyOf(father.getConfigurators().subList(before, father.getConfigurators().size()));
        Runnable show = () -> rows.forEach(row -> row.setDisplay(row.getSourceField() == null || applies(row.getSourceField().getName())));
        show.run();
        rows.forEach(row -> row.addEventListener(Configurator.CHANGE_EVENT, event -> show.run()));
    }

    private boolean applies(String field) {
        return switch (field) {
            case "range" -> whose != Whose.Owner && whose != Whose.Nobody;
            case "hidesAfter", "hidesFor" -> hides;
            default -> true;
        };
    }

    /** The entity it is now, for an effect of {@code owner} at {@code place}. */
    @Nullable
    public Entity whom(@Nullable Level level, @Nullable Entity owner, Vector3d place) {
        return given != null ? given.get() : switch (whose) {
            case Owner -> owner;
            case Nobody -> null;
            default -> nearest(level, owner, place);
        };
    }

    @Nullable
    private Entity nearest(@Nullable Level level, @Nullable Entity owner, Vector3d place) {
        if (level == null) return null;
        var around = new AABB(place.x, place.y, place.z, place.x, place.y, place.z).inflate(range);
        return level.getEntities(owner, around, entity -> entity.isAlive() && !entity.isSpectator() && switch (whose) {
            case Living -> entity instanceof LivingEntity;
            case Players -> entity instanceof Player;
            default -> true;
        }).stream().min(Comparator.comparingDouble(entity -> entity.distanceToSqr(place.x, place.y, place.z))).orElse(null);
    }

    /** What stands where the effect is while there is no entity. Null when nothing is to. */
    @Nullable
    public EntityForm figure() {
        return standIn ? EntityForm.figure(figure, layers) : null;
    }

    @Override
    public PhotonMesh getMesh() {
        var form = EntityForm.figure(figure, layers);
        return form == null ? PhotonMesh.EMPTY : form.mesh();
    }

    @Override
    public IModelSource textured() {
        var form = EntityForm.figure(figure, layers);
        return form == null || form.mesh().isEmpty() ? this : new TakenMeshSource(form.textured());
    }

    @Override
    public EntityModelSource asEntityModel() {
        return this;
    }

    @Override
    public void invalidate() {
        EntityForm.clear();
    }

    @Override
    public IModelSource copy() {
        var copy = given == null || given.get() == null ? new EntityModelSource() : new EntityModelSource(given.get());
        copy.whose = whose;
        copy.range = range;
        copy.layers = layers;
        copy.hides = hides;
        copy.hidesAfter = hidesAfter;
        copy.hidesFor = hidesFor;
        copy.standIn = standIn;
        copy.figure = figure;
        return copy;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof EntityModelSource other && whose == other.whose && range == other.range && layers == other.layers
                && hides == other.hides && hidesAfter == other.hidesAfter && hidesFor == other.hidesFor && standIn == other.standIn && figure == other.figure && entity() == other.entity();
    }

    @Nullable
    private Entity entity() {
        return given == null ? null : given.get();
    }

    @Override
    public int hashCode() {
        return Objects.hash(whose, range, layers, hides, hidesAfter, hidesFor, standIn, figure);
    }
}
