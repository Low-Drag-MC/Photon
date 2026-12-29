package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.utils.virtuallevel.TrackedDummyWorld;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Someone in the preview, for effects that look for entities or belong to one. */
final class PreviewCreatures {
    enum Who {
        NOBODY, AROUND,
        /** And one more that the effect belongs to. */
        OWNER
    }

    static final List<EntityType<? extends Mob>> OWNERS = List.of(EntityType.VILLAGER, EntityType.ZOMBIE, EntityType.SKELETON, EntityType.PIGLIN,
            EntityType.IRON_GOLEM, EntityType.SPIDER, EntityType.HORSE);

    private final TrackedDummyWorld level;
    private final List<Mob> all = new ArrayList<>();
    private Who who = Who.NOBODY;
    @Getter
    private EntityType<? extends Mob> kind = OWNERS.getFirst();
    @Getter
    @Setter
    private boolean walking;
    @Nullable
    private Mob owner;

    PreviewCreatures(TrackedDummyWorld level) {
        this.level = level;
    }

    Who who() {
        return who;
    }

    @Nullable
    Mob owner() {
        return owner;
    }

    void invite(Who who, EntityType<? extends Mob> kind) {
        this.who = who;
        this.kind = kind;
        for (var mob : all) level.removeEntity(mob.getId(), Entity.RemovalReason.DISCARDED);
        all.clear();
        owner = null;
        if (who == Who.NOBODY) return;
        add(EntityType.ZOMBIE);
        add(EntityType.SHEEP);
        add(EntityType.HORSE);
        if (who == Who.OWNER) owner = add(kind);
        move(0);
    }

    @Nullable
    private Mob add(EntityType<? extends Mob> type) {
        var mob = type.create(level);
        if (mob == null) return null;
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setSilent(true);
        mob.moveTo(0.5, 1, 0.5, -45, 0);
        mob.setYHeadRot(-45);
        mob.setYBodyRot(-45);
        level.addEntity(mob);
        all.add(mob);
        return mob;
    }

    /** Where those around the effect are after so many seconds: one walks right through it, the others around it. */
    void move(float seconds) {
        if (all.size() < 3) return;
        if (!walking) {
            stand(all.get(0), 2.8f, 2.2f, 135);
            stand(all.get(1), -1.9f, 2.4f, -140);
            stand(all.get(2), 2.1f, -1.9f, 40);
            return;
        }
        float way = seconds * 1.6f % 14;
        walk(all.get(0), way < 7 ? way - 3 : 11 - way, 0.8f, way < 7 ? -90 : 90);
        circle(all.get(1), 2.6f, seconds * 0.5f, 1);
        circle(all.get(2), 4.4f, 2 + seconds * 0.4f, -1);
    }

    private static void circle(Mob mob, float radius, float angle, int way) {
        walk(mob, 0.5f + radius * Mth.cos(way * angle), 0.5f + radius * Mth.sin(way * angle), way * angle * Mth.RAD_TO_DEG + (way > 0 ? 0 : 180));
    }

    private static void walk(Mob mob, float x, float z, float turn) {
        stand(mob, x, z, turn);
        mob.walkAnimation.setSpeed(0.7f);
    }

    private static void stand(Mob mob, float x, float z, float turn) {
        mob.moveTo(x, 1, z, turn, 0);
        mob.setYHeadRot(turn);
        mob.setYBodyRot(turn);
        mob.yHeadRotO = mob.yBodyRotO = turn;
        mob.setOldPosAndRot();
    }

    /** The one who has the effect goes where it goes. */
    void follow(Vector3f at, boolean walks) {
        if (owner == null) return;
        owner.setPos(at.x, at.y - 0.5, at.z);
        owner.setOldPosAndRot();
        if (walks) owner.walkAnimation.setSpeed(0.7f);
    }
}
