package com.lowdragmc.photon.client.fx.instance;

import com.lowdragmc.photon.client.gameobject.emitter.data.fixer.LegacyCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.fixer.PhotonReferences;
import com.lowdragmc.photon.client.gameobject.emitter.data.fixer.PhotonSchemas;
import com.lowdragmc.photon.client.gameobject.emitter.data.fixer.V5ToV6BehaviorFix;
import com.lowdragmc.photon.client.gameobject.emitter.data.fixer.V6ToV7Phase1Fix;
import com.lowdragmc.photon.client.gameobject.emitter.data.fixer.V7ToV8Phase2Fix;
import com.lowdragmc.photon.client.gameobject.emitter.data.fixer.V8ToV9Phase3Fix;
import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.DataFixerBuilder;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;

import static com.lowdragmc.photon.client.fx.instance.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** V5 effects with instances, upgraded by the datafixer, then placed and saved as loading and saving them does. */
class LegacyInstanceUpgradeTest {
    private static final BiFunction<Integer, Schema, Schema> SAME = Schema::new;
    private static final Identifier S = fx("s");
    private static final UUID P = id("P");
    private static final UUID Q = id("Q");
    private static final UUID M = id("M");

    private static DataFixer fixer() {
        var builder = new DataFixerBuilder(9);
        builder.addSchema(1, PhotonSchemas.V1::new);
        builder.addSchema(2, SAME);
        builder.addSchema(3, SAME);
        builder.addSchema(4, SAME);
        builder.addSchema(5, SAME);
        var schema6 = builder.addSchema(6, SAME);
        var schema7 = builder.addSchema(7, SAME);
        var schema8 = builder.addSchema(8, SAME);
        var schema9 = builder.addSchema(9, SAME);
        builder.addFixer(new V5ToV6BehaviorFix(schema6));
        builder.addFixer(new V6ToV7Phase1Fix(schema7));
        builder.addFixer(new V7ToV8Phase2Fix(schema8));
        builder.addFixer(new V8ToV9Phase3Fix(schema9));
        return builder.build().fixer();
    }

    /** The fx data of a V5 file, as loading it upgrades it. */
    private static CompoundTag upgrade(CompoundTag fxData) {
        var fx = new CompoundTag();
        fx.put("fxData", fxData);
        var project = new CompoundTag();
        project.put("fx", fx);
        var fixed = (CompoundTag) fixer().update(PhotonReferences.FX_PROJECT, new Dynamic<>(NbtOps.INSTANCE, project), 5, 9)
                .getValue();
        return fixed.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData");
    }

    /** S as V5 saved it: e's force module is on and has no mode (V5's force was a velocity); its startSpeed is a curve. */
    private static CompoundTag sourceS() {
        var e = emitter("e", null);
        var force = new CompoundTag();
        force.putBoolean("_enable", true);
        force.put("force", constant(1));
        config(e).put("forceOverLifetime", force);
        var segments = new ListTag();
        segments.add(floats(0f, 0f, 0.3f, 0.2f, 0.6f, 0.8f, 1f, 1f));
        var curve = new CompoundTag();
        curve.putFloat("min", 0f);
        curve.putFloat("max", 10f);
        curve.putFloat("lower", 0f);
        curve.putFloat("upper", 10f);
        curve.put("curves", segments);
        var speed = new CompoundTag();
        speed.putString("type", "curve");
        speed.put("data", curve);
        config(e).put("startSpeed", speed);
        return fxData(e);
    }

    private static InstanceTemplates templates() {
        return Fixtures.templates(new Sources().put(S, upgrade(sourceS())), new Problems());
    }

    /** V5's whole-module override for a module switched off: the switch alone. */
    private static CompoundTag switchedOff() {
        var off = new CompoundTag();
        off.putBoolean("_enable", false);
        var record = new InstanceRecord(List.of(set(id("e"), off, "config", "forceOverLifetime")), List.of(), List.of());
        return record.write();
    }

    /** P dragged the end of e's startSpeed segment and one of its handles, value by value. */
    private static CompoundTag dragged() {
        var record = new InstanceRecord(List.of(
                set(id("e"), FloatTag.valueOf(0.5f), "config", "startSpeed", "data", "curves", "0", "6"),
                set(id("e"), FloatTag.valueOf(0.05f), "config", "startSpeed", "data", "curves", "0", "2")),
                List.of(), List.of());
        return record.write();
    }

    /** A track switching the force module of each of {@code targets} on, as V5 saved config animation. */
    private static CompoundTag forceSwitchedOn(UUID... targets) {
        var tracks = new ListTag();
        for (var target : targets) {
            var property = new CompoundTag();
            property.putString("type", "config");
            property.putString("path", "forceOverLifetime.enable");
            var properties = new ListTag();
            properties.add(property);
            var data = new CompoundTag();
            data.put("target", new IntArrayTag(InstanceIds.toInts(target)));
            data.put("properties", properties);
            var track = new CompoundTag();
            track.putString("type", "animation");
            track.put("data", data);
            tracks.add(track);
        }
        var timeline = new CompoundTag();
        timeline.put("tracks", tracks);
        return timeline;
    }

    private static CompoundTag force(InstanceBaker.Result result, UUID instance) {
        return config(byId(result.fxData()).get(InstanceIds.xor(instance, id("e")))).getCompoundOrEmpty("forceOverLifetime");
    }

    private static List<CompoundTag> live(InstanceBaker.Result result) {
        var out = new ArrayList<CompoundTag>();
        for (var object : InstanceTags.objects(result.fxData())) out.add(object.copy());
        return out;
    }

    private static CompoundTag save(InstanceBaker.Result result, CompoundTag upgraded) {
        var timeline = upgraded.contains(InstanceTags.TIMELINE) ? upgraded.getCompoundOrEmpty(InstanceTags.TIMELINE) : null;
        return InstanceWriter.write(live(result), timeline, result.placements(), id -> Set.of());
    }

    private static InstanceRecord recordOf(CompoundTag fxData, UUID instance) {
        var object = byId(fxData).get(instance);
        var data = InstanceTags.data(object);
        return InstanceRecord.read(data.contains(InstanceTags.OVERRIDES) ? data.getCompoundOrEmpty(InstanceTags.OVERRIDES) : null);
    }

    private static void assertHeldAndNothingUnused(InstanceBaker.Result result, UUID instance) {
        var placement = result.placements().get(instance);
        assertTrue(placement.unused().isPristine(), placement.unused().toString());
        placement.applied().forEach((source, changes) -> {
            var data = InstanceTags.data(byId(result.fxData()).get(InstanceIds.xor(instance, source)));
            for (var change : changes) {
                assertTrue(NbtPatch.holds(data, change), "the object took " + change.describePath());
            }
        });
    }

    @Test
    void aStampForAModuleTheInstanceSwitchedOffIsTheSameWithOneInstanceOrSeveral() {
        var templates = templates();
        var timeline = forceSwitchedOn(InstanceIds.xor(Q, id("e")));
        var single = upgrade(fxDataWith(timeline.copy(), instance("Q", null, S, switchedOff())));
        var several = upgrade(fxDataWith(timeline.copy(), instance("P", null, S, null), instance("Q", null, S, switchedOff())));
        assertTrue(several.contains(InstanceTags.PENDING_STAMPS), "with two instances the datafix cannot tell whose e it is");

        var one = templates.bake(List.of(), single);
        var two = templates.bake(List.of(), several);
        var expected = new CompoundTag();
        expected.putBoolean("_enable", false);
        expected.putString("mode", "Velocity");
        assertEquals(expected, force(one, Q), "switched on by the timeline, it pushes as V5 did");
        assertEquals(force(one, Q), force(two, Q));
        assertEquals("Velocity", force(two, P).getStringOr("mode", ""), "P's e has the source's own stamp");
        assertTrue(force(two, P).getBooleanOr("_enable", false));
        assertHeldAndNothingUnused(one, Q);
        assertHeldAndNothingUnused(two, Q);
        assertEquals(recordOf(save(one, single), Q), recordOf(save(two, several), Q), "and Q saves the same record");
    }

    @Test
    void anUpgradedEffectSavesWhatItReadAndReadsTheSameAgain() {
        var templates = templates();
        var upgraded = upgrade(fxDataWith(forceSwitchedOn(InstanceIds.xor(Q, id("e")), InstanceIds.xor(M, id("m1"))),
                instance("P", null, S, dragged()), instance("Q", null, S, switchedOff()), instance("M", null, fx("gone"), null)));
        var marks = recordOf(upgraded, P).modified().stream()
                .filter(m -> m.change().path().getLast().equals(LegacyCurves.PATCHED_KEY)).count();
        assertEquals(1, marks, "the datafix marks the curve P changed value by value");

        var read = templates.bake(List.of(), upgraded);
        assertHeldAndNothingUnused(read, P);
        assertHeldAndNothingUnused(read, Q);
        var segment = config(byId(read.fxData()).get(InstanceIds.xor(P, id("e")))).getCompoundOrEmpty("startSpeed")
                .getCompoundOrEmpty("data").getListOrEmpty("curves").getListOrEmpty(0);
        assertEquals(0.5f, segment.getFloatOr(6, 0f));
        assertEquals(0.5f / 3f, segment.getFloatOr(2, 0f), 1e-6f, "P's segment evaluates as V5 did");
        assertEquals(0.5f * (2f / 3f), segment.getFloatOr(4, 0f), 1e-6f);
        assertEquals("Velocity", force(read, Q).getStringOr("mode", ""));
        var waiting = read.placements().get(M).pendingStamps();
        assertEquals(1, waiting.size(), waiting.toString());
        assertEquals(InstanceIds.xor(M, id("m1")), waiting.getFirst().target());

        var saved = save(read, upgraded);
        assertFalse(saved.toString().contains(LegacyCurves.PATCHED_KEY), "the mark is used up");
        var stamps = saved.getListOrEmpty(InstanceTags.PENDING_STAMPS);
        assertEquals(1, stamps.size(), "only M's stamp still waits: " + stamps);
        assertEquals(InstanceIds.xor(M, id("m1")).toString(), stamps.getCompoundOrEmpty(0).getStringOr("target", ""));

        var again = templates.bake(List.of(), saved);
        assertEquals(InstanceTags.objects(read.fxData()), InstanceTags.objects(again.fxData()), "read again, the same objects");
        assertHeldAndNothingUnused(again, P);
        assertHeldAndNothingUnused(again, Q);
        assertEquals(saved, save(again, saved), "and saved again, the same file");
    }

    @Test
    void aStampForAnObjectTheOnlyInstanceRemovedIsNotKeptAsAnOverride() {
        var removed = new InstanceRecord(List.of(), List.of(id("e")), List.of()).write();
        var upgraded = upgrade(fxDataWith(forceSwitchedOn(InstanceIds.xor(Q, id("e"))), instance("Q", null, S, removed)));
        assertEquals(List.of(), recordOf(upgraded, Q).modified());
        var read = templates().bake(List.of(), upgraded);
        assertTrue(read.placements().get(Q).unused().isPristine(), read.placements().get(Q).unused().toString());
    }
}
