package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.DataFixerBuilder;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;

class V7ToV8Phase2FixTest {
    private static final BiFunction<Integer, Schema, Schema> SAME = Schema::new;

    private static DataFixer fixer() {
        var builder = new DataFixerBuilder(8);
        builder.addSchema(1, PhotonSchemas.V1::new);
        builder.addSchema(2, SAME);
        builder.addSchema(3, SAME);
        builder.addSchema(4, SAME);
        builder.addSchema(5, SAME);
        var schema6 = builder.addSchema(6, SAME);
        var schema7 = builder.addSchema(7, SAME);
        var schema8 = builder.addSchema(8, SAME);
        builder.addFixer(new V5ToV6BehaviorFix(schema6));
        builder.addFixer(new V6ToV7Phase1Fix(schema7));
        builder.addFixer(new V7ToV8Phase2Fix(schema8));
        return builder.build().fixer();
    }

    private static CompoundTag apply(CompoundTag data, int fromVersion) {
        var fixed = fixer().update(PhotonReferences.FX_PROJECT, new Dynamic<>(NbtOps.INSTANCE, data), fromVersion, 8);
        return (CompoundTag) fixed.getValue();
    }

    private static CompoundTag projectWithConfig(CompoundTag config, UUID id) {
        var transform = new CompoundTag();
        transform.putUUID("id", id);
        var objData = new CompoundTag();
        objData.put("transform", transform);
        objData.put("config", config);
        var fxObject = new CompoundTag();
        fxObject.put("data", objData);
        var fxObjects = new ListTag();
        fxObjects.add(fxObject);
        var fxData = new CompoundTag();
        fxData.put("fxObjects", fxObjects);
        var fx = new CompoundTag();
        fx.put("fxData", fxData);
        var data = new CompoundTag();
        data.put("fx", fx);
        return data;
    }

    private static CompoundTag configOf(CompoundTag fixedProject) {
        return fixedProject.getCompound("fx").getCompound("fxData")
                .getList("fxObjects", Tag.TAG_COMPOUND).getCompound(0)
                .getCompound("data").getCompound("config");
    }

    private static CompoundTag constantFn(float value) {
        var data = new CompoundTag();
        data.putFloat("number", value);
        var tag = new CompoundTag();
        tag.putString("type", "constant");
        tag.put("data", data);
        return tag;
    }

    private static ListTag pathTag(String... segments) {
        var list = new ListTag();
        for (var s : segments) list.add(StringTag.valueOf(s));
        return list;
    }

    private static CompoundTag subEmittersTag(CompoundTag... entries) {
        var payload = new ListTag();
        for (var e : entries) payload.add(e);
        var emittersWrapper = new CompoundTag();
        emittersWrapper.putInt("uid", entries.length);
        emittersWrapper.put("payload", payload);
        var sub = new CompoundTag();
        sub.putBoolean("_enable", true);
        sub.put("emitters", emittersWrapper);
        return sub;
    }

    @Test
    void legacyMeshShapeGetsNormalsAndVertexColorsDisabled() {
        var meshData = new CompoundTag();
        meshData.putString("type", "Triangle");
        var inner = new CompoundTag();
        inner.putString("type", "mesh");
        inner.put("data", meshData);
        var shape = new CompoundTag();
        shape.put("shape", inner);
        var config = new CompoundTag();
        config.put("shape", shape);

        var fixed = apply(projectWithConfig(config, UUID.randomUUID()), 7);
        var fixedData = configOf(fixed).getCompound("shape").getCompound("shape").getCompound("data");
        assertTrue(fixedData.contains("useNormals"));
        assertFalse(fixedData.getBoolean("useNormals"));
        assertTrue(fixedData.contains("useMeshColors"));
        assertFalse(fixedData.getBoolean("useMeshColors"));
    }

    @Test
    void meshShapePreservesExplicitFlagsAndSkipsNonMeshShapes() {
        var meshData = new CompoundTag();
        meshData.putBoolean("useNormals", true);
        meshData.putBoolean("useMeshColors", true);
        var inner = new CompoundTag();
        inner.putString("type", "mesh");
        inner.put("data", meshData);
        var shape = new CompoundTag();
        shape.put("shape", inner);
        var config = new CompoundTag();
        config.put("shape", shape);

        var fixed = apply(projectWithConfig(config, UUID.randomUUID()), 7);
        var fixedData = configOf(fixed).getCompound("shape").getCompound("shape").getCompound("data");
        assertTrue(fixedData.getBoolean("useNormals"));
        assertTrue(fixedData.getBoolean("useMeshColors"));

        var coneInner = new CompoundTag();
        coneInner.putString("type", "cone");
        coneInner.put("data", new CompoundTag());
        var coneShape = new CompoundTag();
        coneShape.put("shape", coneInner);
        var coneConfig = new CompoundTag();
        coneConfig.put("shape", coneShape);
        var fixedCone = apply(projectWithConfig(coneConfig, UUID.randomUUID()), 7);
        var coneData = configOf(fixedCone).getCompound("shape").getCompound("shape").getCompound("data");
        assertFalse(coneData.contains("useNormals"));
        assertFalse(coneData.contains("useMeshColors"));
    }

    @Test
    void legacySubEmittersRestoreFollowParentInheritModeAndMissingProbability() {
        var legacyBirth = new CompoundTag();
        legacyBirth.putString("event", "Birth");
        legacyBirth.putBoolean("inheritColor", true);
        legacyBirth.put("emitProbability", constantFn(0.75f));

        var legacyNoInheritSparse = new CompoundTag();
        legacyNoInheritSparse.putString("event", "Death");

        var explicitV8 = new CompoundTag();
        explicitV8.putString("event", "Birth");
        explicitV8.putBoolean("followParent", true);
        explicitV8.putBoolean("inheritSize", true);
        explicitV8.putString("inheritMode", "Particle");
        explicitV8.put("emitProbability", constantFn(1f));

        var config = new CompoundTag();
        config.put("subEmitters", subEmittersTag(legacyBirth, legacyNoInheritSparse, explicitV8));

        var fixed = apply(projectWithConfig(config, UUID.randomUUID()), 7);
        var payload = configOf(fixed).getCompound("subEmitters").getCompound("emitters")
                .getList("payload", Tag.TAG_COMPOUND);
        assertEquals(3, payload.size());

        var b = payload.getCompound(0);
        assertTrue(b.contains("followParent"));
        assertFalse(b.getBoolean("followParent"));
        assertEquals("Emitter", b.getString("inheritMode"));
        assertEquals(0.75f, b.getCompound("emitProbability").getCompound("data").getFloat("number"), 1e-6f);

        var d = payload.getCompound(1);
        assertTrue(d.contains("followParent"));
        assertFalse(d.getBoolean("followParent"));
        assertFalse(d.contains("inheritMode"));
        assertEquals("constant", d.getCompound("emitProbability").getString("type"));
        assertEquals(0f, d.getCompound("emitProbability").getCompound("data").getFloat("number"), 1e-6f);

        var e = payload.getCompound(2);
        assertTrue(e.getBoolean("followParent"));
        assertEquals("Particle", e.getString("inheritMode"));
        assertEquals(1f, e.getCompound("emitProbability").getCompound("data").getFloat("number"), 1e-6f);
    }

    @Test
    void legacyEnabledAndTimelineAnimatedTrailsStampWorldSpaceTrue() {
        var id = UUID.randomUUID();
        var trailsEnabled = new CompoundTag();
        trailsEnabled.putBoolean("_enable", true);
        var cfg1 = new CompoundTag();
        cfg1.put("trails", trailsEnabled);
        var fixed1 = apply(projectWithConfig(cfg1, id), 7);
        assertTrue(configOf(fixed1).getCompound("trails").getBoolean("worldSpace"));

        // Explicit worldSpace=false is preserved
        var trailsExplicit = new CompoundTag();
        trailsExplicit.putBoolean("_enable", true);
        trailsExplicit.putBoolean("worldSpace", false);
        var cfg2 = new CompoundTag();
        cfg2.put("trails", trailsExplicit);
        var fixed2 = apply(projectWithConfig(cfg2, id), 7);
        assertFalse(configOf(fixed2).getCompound("trails").getBoolean("worldSpace"));

        // Disabled trails without timeline stays untouched
        var trailsDisabled = new CompoundTag();
        trailsDisabled.putBoolean("_enable", false);
        var cfg3 = new CompoundTag();
        cfg3.put("trails", trailsDisabled);
        var fixed3 = apply(projectWithConfig(cfg3, id), 7);
        assertFalse(configOf(fixed3).getCompound("trails").contains("worldSpace"));

        // Disabled trails animated on Timeline inside a TrackGroup stamps worldSpace=true
        var trailsAnim = new CompoundTag();
        trailsAnim.putBoolean("_enable", false);
        var cfg4 = new CompoundTag();
        cfg4.put("trails", trailsAnim);
        var project4 = projectWithConfig(cfg4, id);

        var prop = new CompoundTag();
        prop.putString("type", "config");
        prop.putString("path", "trails.enable");
        var props = new ListTag();
        props.add(prop);
        var animData = new CompoundTag();
        animData.putUUID("target", id);
        animData.put("properties", props);
        var animTrack = new CompoundTag();
        animTrack.putString("type", "animation");
        animTrack.put("data", animData);
        var children = new ListTag();
        children.add(animTrack);
        var groupData = new CompoundTag();
        groupData.put("children", children);
        var groupTrack = new CompoundTag();
        groupTrack.putString("type", "group");
        groupTrack.put("data", groupData);
        var tracks = new ListTag();
        tracks.add(groupTrack);
        var timeline = new CompoundTag();
        timeline.put("tracks", tracks);
        project4.getCompound("fx").getCompound("fxData").put("timeline", timeline);

        var fixed4 = apply(project4, 7);
        assertTrue(configOf(fixed4).getCompound("trails").getBoolean("worldSpace"));
    }

    @Test
    void fxInstanceOverridesMigrateMeshSubEmittersAndTrails() {
        var modList = new ListTag();

        // 1. Field-level trails._enable = true -> appends trails.worldSpace = true
        var enableTrail = new CompoundTag();
        enableTrail.putString("target", "t1");
        enableTrail.put("path", pathTag("config", "trails", "_enable"));
        enableTrail.putBoolean("value", true);
        modList.add(enableTrail);

        // 2. Whole shape.shape = mesh override -> stamps useNormals=false, useMeshColors=false
        var meshOverride = new CompoundTag();
        meshOverride.putString("target", "t2");
        meshOverride.put("path", pathTag("config", "shape", "shape"));
        var meshVal = new CompoundTag();
        meshVal.putString("type", "mesh");
        meshVal.put("data", new CompoundTag());
        meshOverride.put("value", meshVal);
        modList.add(meshOverride);

        // 3. Whole subEmitters override -> stamps followParent=false, inheritMode=Emitter
        var subEntry = new CompoundTag();
        subEntry.putString("event", "Birth");
        subEntry.putBoolean("inheritLifetime", true);
        subEntry.put("emitProbability", constantFn(1f));
        var subOverride = new CompoundTag();
        subOverride.putString("target", "t3");
        subOverride.put("path", pathTag("config", "subEmitters"));
        subOverride.put("value", subEmittersTag(subEntry));
        modList.add(subOverride);

        var overrides = new CompoundTag();
        overrides.put("modified", modList);
        var objData = new CompoundTag();
        objData.put("overrides", overrides);
        var fxObject = new CompoundTag();
        fxObject.put("data", objData);
        var fxObjects = new ListTag();
        fxObjects.add(fxObject);
        var fxData = new CompoundTag();
        fxData.put("fxObjects", fxObjects);
        var fx = new CompoundTag();
        fx.put("fxData", fxData);
        var project = new CompoundTag();
        project.put("fx", fx);

        var fixed = apply(project, 7);
        var fixedMods = fixed.getCompound("fx").getCompound("fxData")
                .getList("fxObjects", Tag.TAG_COMPOUND).getCompound(0)
                .getCompound("data").getCompound("overrides")
                .getList("modified", Tag.TAG_COMPOUND);

        assertEquals(4, fixedMods.size());
        var fixedMeshData = fixedMods.getCompound(1).getCompound("value").getCompound("data");
        assertFalse(fixedMeshData.getBoolean("useNormals"));
        assertFalse(fixedMeshData.getBoolean("useMeshColors"));

        var fixedSub = fixedMods.getCompound(2).getCompound("value")
                .getCompound("emitters").getList("payload", Tag.TAG_COMPOUND).getCompound(0);
        assertFalse(fixedSub.getBoolean("followParent"));
        assertEquals("Emitter", fixedSub.getString("inheritMode"));

        var appendedWorldSpace = fixedMods.getCompound(3);
        assertEquals("t1", appendedWorldSpace.getString("target"));
        assertEquals("worldSpace", appendedWorldSpace.getList("path", Tag.TAG_STRING).getString(2));
        assertTrue(appendedWorldSpace.getBoolean("value"));
    }

    @Test
    void v5ToV8FullChainPreservesAllLegacySemantics() {
        var id = UUID.randomUUID();
        var config = new CompoundTag();
        var trails = new CompoundTag();
        trails.putBoolean("_enable", true);
        config.put("trails", trails);
        var phys = new CompoundTag();
        phys.putBoolean("_enable", true);
        phys.put("gravity", constantFn(1f));
        config.put("physics", phys);
        var rol = new CompoundTag();
        rol.putBoolean("_enable", true);
        config.put("rotationOverLifetime", rol);
        var mesh = new CompoundTag();
        mesh.putString("type", "mesh");
        mesh.put("data", new CompoundTag());
        var shape = new CompoundTag();
        shape.put("shape", mesh);
        config.put("shape", shape);

        var fixed = apply(projectWithConfig(config, id), 5);
        var fixedCfg = configOf(fixed);
        assertEquals("AbsoluteAngle", fixedCfg.getCompound("rotationOverLifetime").getString("mode"));
        assertEquals(V6ToV7Phase1Fix.LEGACY_GRAVITY_TO_UNITY,
                fixedCfg.getCompound("gravityModifier").getCompound("data").getFloat("number"), 1e-4f);
        assertFalse(fixedCfg.getCompound("shape").getCompound("shape").getCompound("data").getBoolean("useNormals"));
        assertTrue(fixedCfg.getCompound("trails").getBoolean("worldSpace"));

        // Idempotent when re-applied to already-migrated NBT
        var fixedTwice = apply(fixed.copy(), 7);
        assertEquals(fixed, fixedTwice);
    }

    @Test
    void overridesPreserveExplicitWorldSpaceFalseAndMissingTrailsAnimatedCreatesTag() {
        // Explicit trails.worldSpace=false override alongside trails._enable=true must not append a duplicate
        var modList = new ListTag();
        var enableTrail = new CompoundTag();
        enableTrail.putString("target", "t1");
        enableTrail.put("path", pathTag("config", "trails", "_enable"));
        enableTrail.putBoolean("value", true);
        modList.add(enableTrail);

        var explicitFalse = new CompoundTag();
        explicitFalse.putString("target", "t1");
        explicitFalse.put("path", pathTag("config", "trails", "worldSpace"));
        explicitFalse.putBoolean("value", false);
        modList.add(explicitFalse);

        var overrides = new CompoundTag();
        overrides.put("modified", modList);
        var id = UUID.randomUUID();
        var project = projectWithConfig(new CompoundTag(), id);
        project.getCompound("fx").getCompound("fxData")
                .getList("fxObjects", Tag.TAG_COMPOUND).getCompound(0)
                .getCompound("data").put("overrides", overrides);

        // Timeline animates trails.enable on an emitter whose config lacks a "trails" compound
        var prop = new CompoundTag();
        prop.putString("type", "config");
        prop.putString("path", "trails.enable");
        var props = new ListTag();
        props.add(prop);
        var animData = new CompoundTag();
        animData.putUUID("target", id);
        animData.put("properties", props);
        var animTrack = new CompoundTag();
        animTrack.putString("type", "animation");
        animTrack.put("data", animData);
        var tracks = new ListTag();
        tracks.add(animTrack);
        var timeline = new CompoundTag();
        timeline.put("tracks", tracks);
        project.getCompound("fx").getCompound("fxData").put("timeline", timeline);

        var fixed = apply(project, 7);
        assertTrue(configOf(fixed).getCompound("trails").getBoolean("worldSpace"));
        var fixedMods = fixed.getCompound("fx").getCompound("fxData")
                .getList("fxObjects", Tag.TAG_COMPOUND).getCompound(0)
                .getCompound("data").getCompound("overrides")
                .getList("modified", Tag.TAG_COMPOUND);
        assertEquals(2, fixedMods.size());
        assertFalse(fixedMods.getCompound(1).getBoolean("value"));
    }

    @Test
    void plainListSubEmittersFallbackMigratesEntries() {
        var entry = new CompoundTag();
        entry.putString("event", "Birth");
        entry.putBoolean("inheritColor", true);
        var plainList = new ListTag();
        plainList.add(entry);
        var sub = new CompoundTag();
        sub.putBoolean("_enable", true);
        sub.put("emitters", plainList);
        var cfg = new CompoundTag();
        cfg.put("subEmitters", sub);

        var fixed = apply(projectWithConfig(cfg, UUID.randomUUID()), 7);
        var fixedEntry = configOf(fixed).getCompound("subEmitters")
                .getList("emitters", Tag.TAG_COMPOUND).getCompound(0);
        assertFalse(fixedEntry.getBoolean("followParent"));
        assertEquals("Emitter", fixedEntry.getString("inheritMode"));
        assertEquals(0f, fixedEntry.getCompound("emitProbability").getCompound("data").getFloat("number"), 1e-6f);
    }
}
