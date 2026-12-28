package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.utils.virtuallevel.TrackedDummyWorld;
import java.util.ArrayList;
import java.util.List;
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

    private final TrackedDummyWorld level;
    private final List<Mob> all = new ArrayList<>();
    private Who who = Who.NOBODY;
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

    void invite(Who who) {
        this.who = who;
        for (var mob : all) level.removeEntity(mob.getId(), Entity.RemovalReason.DISCARDED);
        all.clear();
        owner = null;
        if (who == Who.NOBODY) return;
        add(EntityType.ZOMBIE, 2.8f, 2.2f, 135);
        add(EntityType.SHEEP, -1.9f, 2.4f, -140);
        add(EntityType.HORSE, 2.1f, -1.9f, 40);
        if (who == Who.OWNER) owner = add(EntityType.VILLAGER, 0.5f, 0.5f, -45);
    }

    @Nullable
    private Mob add(EntityType<? extends Mob> type, float x, float z, float turn) {
        var mob = type.create(level);
        if (mob == null) return null;
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setSilent(true);
        mob.moveTo(x, 1, z, turn, 0);
        mob.setYHeadRot(turn);
        mob.setYBodyRot(turn);
        level.addEntity(mob);
        all.add(mob);
        return mob;
    }

    /** The one who has the effect goes where it goes. */
    void follow(Vector3f at, boolean walks) {
        if (owner == null) return;
        owner.setPos(at.x, at.y - 0.5, at.z);
        owner.setOldPosAndRot();
        if (walks) owner.walkAnimation.setSpeed(0.7f);
    }
}
