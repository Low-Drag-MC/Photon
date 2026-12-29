package com.lowdragmc.photon.client.fx;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/** Whom a post effect is about: they are written into the custom mask for as long as it is there. */
@Getter
@Setter
@Accessors(chain = true)
public final class MaskedEntities implements IConfigurable {
    /** Each of them is drawn once more. */
    private static final int MOST = 32;

    public enum Who {
        /** Only what outputs and emitters write themselves. */
        Nobody,
        Owner,
        /** Every living one within the range, the owner too. */
        Near,
        /** The same without the owner. */
        Others,
        /** One that a blackboard variable of the graph holds. */
        Variable
    }

    @Configurable(name = "MaskedEntities.who", tips = "photon.masked_entities.who.tips")
    private Who who = Who.Nobody;
    @Configurable(name = "MaskedEntities.range", tips = "photon.masked_entities.range.tips")
    @ConfigNumber(range = {0, 256}, wheel = 0.5)
    private float range = 3;
    @Configurable(name = "MaskedEntities.variable", tips = "photon.masked_entities.variable.tips")
    private String variable = "";
    @Configurable(name = "MaskedEntities.throughWalls", tips = "photon.masked_entities.throughWalls.tips")
    private boolean throughWalls;

    public boolean isUsed() {
        return who != Who.Nobody;
    }

    /** @param variables what the blackboard variable of a name holds, if there is one */
    public List<Entity> find(@Nullable Level level, @Nullable Entity owner, Vector3d place, Function<String, Object> variables) {
        return switch (who) {
            case Nobody -> List.of();
            case Owner -> owner == null ? List.of() : List.of(owner);
            case Variable -> {
                var entity = entity(variables.apply(variable), level, owner, place);
                yield entity == null ? List.of() : List.of(entity);
            }
            case Near, Others -> near(level, owner, place);
        };
    }

    private List<Entity> near(@Nullable Level level, @Nullable Entity owner, Vector3d place) {
        if (level == null) return List.of();
        var middle = new Vec3(place.x, place.y, place.z);
        var around = new AABB(middle, middle).inflate(range);
        return level.getEntities(who == Who.Others ? owner : null, around, entity -> entity instanceof LivingEntity && entity.isAlive() && !entity.isSpectator()
                        && entity.getBoundingBox().distanceToSqr(middle) <= range * range).stream()
                .sorted(Comparator.comparingDouble(entity -> entity.distanceToSqr(middle))).limit(MOST).toList();
    }

    @Nullable
    private static Entity entity(@Nullable Object value, @Nullable Level level, @Nullable Entity owner, Vector3d place) {
        IModelSource source = value instanceof MeshValue mesh ? mesh.source() : value instanceof IModelSource model ? model : null;
        var model = source == null ? null : source.asEntityModel();
        return model == null ? null : model.whom(level, owner, place);
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("who", who.name());
        tag.putFloat("range", range);
        if (!variable.isEmpty()) tag.putString("variable", variable);
        if (throughWalls) tag.putBoolean("throughWalls", true);
        return tag;
    }

    public void load(CompoundTag tag) {
        who = Who.Nobody;
        for (var each : Who.values()) if (each.name().equals(tag.getString("who"))) who = each;
        range = tag.contains("range") ? tag.getFloat("range") : 3;
        variable = tag.getString("variable");
        throughWalls = tag.getBoolean("throughWalls");
    }

    public MaskedEntities copy() {
        return new MaskedEntities().setWho(who).setRange(range).setVariable(variable).setThroughWalls(throughWalls);
    }
}
