package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.lowdragmc.photon.client.fx.instance.InstanceTags;
import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.DataFixerBuilder;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;
import net.minecraft.core.UUIDUtil;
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
        transform.store("id", UUIDUtil.CODEC, id);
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
        return fixedProject.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("config");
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
        var fixedData = configOf(fixed).getCompoundOrEmpty("shape").getCompoundOrEmpty("shape").getCompoundOrEmpty("data");
        assertTrue(fixedData.contains("useNormals"));
        assertFalse(fixedData.getBooleanOr("useNormals", false));
        assertTrue(fixedData.contains("useMeshColors"));
        assertFalse(fixedData.getBooleanOr("useMeshColors", false));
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
        var fixedData = configOf(fixed).getCompoundOrEmpty("shape").getCompoundOrEmpty("shape").getCompoundOrEmpty("data");
        assertTrue(fixedData.getBooleanOr("useNormals", false));
        assertTrue(fixedData.getBooleanOr("useMeshColors", false));

        var coneInner = new CompoundTag();
        coneInner.putString("type", "cone");
        coneInner.put("data", new CompoundTag());
        var coneShape = new CompoundTag();
        coneShape.put("shape", coneInner);
        var coneConfig = new CompoundTag();
        coneConfig.put("shape", coneShape);
        var fixedCone = apply(projectWithConfig(coneConfig, UUID.randomUUID()), 7);
        var coneData = configOf(fixedCone).getCompoundOrEmpty("shape").getCompoundOrEmpty("shape").getCompoundOrEmpty("data");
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
        var payload = configOf(fixed).getCompoundOrEmpty("subEmitters").getCompoundOrEmpty("emitters")
                .getListOrEmpty("payload");
        assertEquals(3, payload.size());

        var b = payload.getCompoundOrEmpty(0);
        assertTrue(b.contains("followParent"));
        assertFalse(b.getBooleanOr("followParent", false));
        assertEquals("Emitter", b.getStringOr("inheritMode", ""));
        assertEquals(0.75f, b.getCompoundOrEmpty("emitProbability").getCompoundOrEmpty("data").getFloatOr("number", 0f), 1e-6f);

        var d = payload.getCompoundOrEmpty(1);
        assertTrue(d.contains("followParent"));
        assertFalse(d.getBooleanOr("followParent", false));
        assertFalse(d.contains("inheritMode"));
        assertEquals("constant", d.getCompoundOrEmpty("emitProbability").getStringOr("type", ""));
        assertEquals(0f, d.getCompoundOrEmpty("emitProbability").getCompoundOrEmpty("data").getFloatOr("number", 0f), 1e-6f);

        var e = payload.getCompoundOrEmpty(2);
        assertTrue(e.getBooleanOr("followParent", false));
        assertEquals("Particle", e.getStringOr("inheritMode", ""));
        assertEquals(1f, e.getCompoundOrEmpty("emitProbability").getCompoundOrEmpty("data").getFloatOr("number", 0f), 1e-6f);
    }

    @Test
    void legacyEnabledAndTimelineAnimatedTrailsStampWorldSpaceTrue() {
        var id = UUID.randomUUID();
        var trailsEnabled = new CompoundTag();
        trailsEnabled.putBoolean("_enable", true);
        var cfg1 = new CompoundTag();
        cfg1.put("trails", trailsEnabled);
        var fixed1 = apply(projectWithConfig(cfg1, id), 7);
        assertTrue(configOf(fixed1).getCompoundOrEmpty("trails").getBooleanOr("worldSpace", false));

        // Explicit worldSpace=false is preserved
        var trailsExplicit = new CompoundTag();
        trailsExplicit.putBoolean("_enable", true);
        trailsExplicit.putBoolean("worldSpace", false);
        var cfg2 = new CompoundTag();
        cfg2.put("trails", trailsExplicit);
        var fixed2 = apply(projectWithConfig(cfg2, id), 7);
        assertFalse(configOf(fixed2).getCompoundOrEmpty("trails").getBooleanOr("worldSpace", false));

        // Disabled trails without timeline stays untouched
        var trailsDisabled = new CompoundTag();
        trailsDisabled.putBoolean("_enable", false);
        var cfg3 = new CompoundTag();
        cfg3.put("trails", trailsDisabled);
        var fixed3 = apply(projectWithConfig(cfg3, id), 7);
        assertFalse(configOf(fixed3).getCompoundOrEmpty("trails").contains("worldSpace"));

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
        animData.store("target", UUIDUtil.CODEC, id);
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
        project4.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").put("timeline", timeline);

        var fixed4 = apply(project4, 7);
        assertTrue(configOf(fixed4).getCompoundOrEmpty("trails").getBooleanOr("worldSpace", false));

        // every legacy trail recorded per-vertex lifetimes, switched on or not
        for (var fixed : new CompoundTag[]{fixed1, fixed2, fixed3, fixed4}) {
            assertEquals("PerVertex", configOf(fixed).getCompoundOrEmpty("trails").getStringOr("lifetimeMode", ""));
        }
    }

    @Test
    void legacyTrailEmittersKeepPerVertexLifetimesAndNothingElseIsStamped() {
        var trailConfig = new CompoundTag();
        trailConfig.putFloat("time", 20);
        var trailProject = projectWithConfig(trailConfig, UUID.randomUUID());
        objectOf(trailProject).putString("type", "trail_emitter");
        assertEquals("PerVertex", configOf(apply(trailProject, 7)).getStringOr("lifetimeMode", ""));

        var explicit = new CompoundTag();
        explicit.putString("lifetimeMode", "Window");
        var explicitProject = projectWithConfig(explicit, UUID.randomUUID());
        objectOf(explicitProject).putString("type", "trail_emitter");
        assertEquals("Window", configOf(apply(explicitProject, 7)).getStringOr("lifetimeMode", ""));

        // a particle emitter's own lifetimeMode is the particle lifetime, not the trail's
        var particleConfig = new CompoundTag();
        particleConfig.putString("lifetimeMode", "Once");
        var particleProject = projectWithConfig(particleConfig, UUID.randomUUID());
        objectOf(particleProject).putString("type", "particle_emitter");
        var fixedParticle = configOf(apply(particleProject, 7));
        assertEquals("Once", fixedParticle.getStringOr("lifetimeMode", ""));
        assertFalse(fixedParticle.contains("trails"));

        var beamProject = projectWithConfig(new CompoundTag(), UUID.randomUUID());
        objectOf(beamProject).putString("type", "beam_emitter");
        assertTrue(configOf(apply(beamProject, 7)).isEmpty());

        var fixedTwice = apply(apply(trailProject, 7).copy(), 7);
        assertEquals(apply(trailProject, 7), fixedTwice);
    }

    private static CompoundTag objectOf(CompoundTag project) {
        return project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").getListOrEmpty("fxObjects").getCompoundOrEmpty(0);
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
        subEntry.putBoolean("inheritColor", true);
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
        var fixedMods = fixed.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("overrides")
                .getListOrEmpty("modified");

        assertEquals(5, fixedMods.size());
        var fixedMeshData = fixedMods.getCompoundOrEmpty(1).getCompoundOrEmpty("value").getCompoundOrEmpty("data");
        assertFalse(fixedMeshData.getBooleanOr("useNormals", false));
        assertFalse(fixedMeshData.getBooleanOr("useMeshColors", false));

        var fixedSub = fixedMods.getCompoundOrEmpty(2).getCompoundOrEmpty("value")
                .getCompoundOrEmpty("emitters").getListOrEmpty("payload").getCompoundOrEmpty(0);
        assertFalse(fixedSub.getBooleanOr("followParent", false));
        assertEquals("Emitter", fixedSub.getStringOr("inheritMode", ""));

        var appendedWorldSpace = fixedMods.getCompoundOrEmpty(3);
        assertEquals("t1", appendedWorldSpace.getStringOr("target", ""));
        assertEquals("worldSpace", appendedWorldSpace.getListOrEmpty("path").getStringOr(2, ""));
        assertTrue(appendedWorldSpace.getBooleanOr("value", false));
        var appendedMode = fixedMods.getCompoundOrEmpty(4);
        assertEquals("t1", appendedMode.getStringOr("target", ""));
        assertEquals("lifetimeMode", appendedMode.getListOrEmpty("path").getStringOr(2, ""));
        assertEquals("PerVertex", appendedMode.getStringOr("value", ""));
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
        assertEquals("AbsoluteAngle", fixedCfg.getCompoundOrEmpty("rotationOverLifetime").getStringOr("mode", ""));
        assertEquals(V6ToV7Phase1Fix.LEGACY_GRAVITY_TO_UNITY,
                fixedCfg.getCompoundOrEmpty("gravityModifier").getCompoundOrEmpty("data").getFloatOr("number", 0f), 1e-4f);
        assertFalse(fixedCfg.getCompoundOrEmpty("shape").getCompoundOrEmpty("shape").getCompoundOrEmpty("data").getBooleanOr("useNormals", false));
        assertTrue(fixedCfg.getCompoundOrEmpty("trails").getBooleanOr("worldSpace", false));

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
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").put("overrides", overrides);

        // Timeline animates trails.enable on an emitter whose config lacks a "trails" compound
        var prop = new CompoundTag();
        prop.putString("type", "config");
        prop.putString("path", "trails.enable");
        var props = new ListTag();
        props.add(prop);
        var animData = new CompoundTag();
        animData.store("target", UUIDUtil.CODEC, id);
        animData.put("properties", props);
        var animTrack = new CompoundTag();
        animTrack.putString("type", "animation");
        animTrack.put("data", animData);
        var tracks = new ListTag();
        tracks.add(animTrack);
        var timeline = new CompoundTag();
        timeline.put("tracks", tracks);
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").put("timeline", timeline);

        var fixed = apply(project, 7);
        assertTrue(configOf(fixed).getCompoundOrEmpty("trails").getBooleanOr("worldSpace", false));
        var fixedMods = fixed.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("overrides")
                .getListOrEmpty("modified");
        assertEquals(3, fixedMods.size());
        assertFalse(fixedMods.getCompoundOrEmpty(1).getBooleanOr("value", false));
        assertEquals("PerVertex", fixedMods.getCompoundOrEmpty(2).getStringOr("value", ""));
        assertEquals("PerVertex", configOf(fixed).getCompoundOrEmpty("trails").getStringOr("lifetimeMode", ""));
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
        var fixedEntry = configOf(fixed).getCompoundOrEmpty("subEmitters")
                .getListOrEmpty("emitters").getCompoundOrEmpty(0);
        assertFalse(fixedEntry.getBooleanOr("followParent", false));
        assertEquals("Emitter", fixedEntry.getStringOr("inheritMode", ""));
        assertEquals(0f, fixedEntry.getCompoundOrEmpty("emitProbability").getCompoundOrEmpty("data").getFloatOr("number", 0f), 1e-6f);
    }

    @Test
    void legacyInheritLifetimeIsClearedBecauseItNeverApplied() {
        var lifetimeOnly = new CompoundTag();
        lifetimeOnly.putString("event", "Death");
        lifetimeOnly.putBoolean("inheritLifetime", true);
        var withColor = new CompoundTag();
        withColor.putString("event", "Death");
        withColor.putBoolean("inheritLifetime", true);
        withColor.putBoolean("inheritColor", true);
        var config = new CompoundTag();
        config.put("subEmitters", subEmittersTag(lifetimeOnly, withColor));

        var payload = configOf(apply(projectWithConfig(config, UUID.randomUUID()), 7))
                .getCompoundOrEmpty("subEmitters").getCompoundOrEmpty("emitters").getListOrEmpty("payload");
        assertFalse(payload.getCompoundOrEmpty(0).getBooleanOr("inheritLifetime", false));
        assertFalse(payload.getCompoundOrEmpty(0).contains("inheritMode"), "lifetime alone never inherited anything");
        assertFalse(payload.getCompoundOrEmpty(1).getBooleanOr("inheritLifetime", false));
        assertEquals("Emitter", payload.getCompoundOrEmpty(1).getStringOr("inheritMode", ""));
    }

    @Test
    void legacyInheritDurationKeepsSkippingParticleEmitters() {
        var duration = new CompoundTag();
        duration.putString("event", "Death");
        duration.putBoolean("inheritDuration", true);
        var plain = new CompoundTag();
        plain.putString("event", "Death");
        var config = new CompoundTag();
        config.put("subEmitters", subEmittersTag(duration, plain));

        var project = projectWithConfig(config, UUID.randomUUID());
        var payload = configOf(apply(project, 7))
                .getCompoundOrEmpty("subEmitters").getCompoundOrEmpty("emitters").getListOrEmpty("payload");
        assertTrue(payload.getCompoundOrEmpty(0).getBooleanOr("inheritDuration", false));
        assertTrue(payload.getCompoundOrEmpty(0).getBooleanOr("legacyDuration", false));
        assertFalse(payload.getCompoundOrEmpty(1).contains("legacyDuration"));

        var flip = new CompoundTag();
        var target = UUID.randomUUID().toString();
        flip.putString("target", target);
        flip.put("path", pathTag("config", "subEmitters", "emitters", "payload", "0", "inheritDuration"));
        flip.putBoolean("value", true);
        var modified = new ListTag();
        modified.add(flip);
        var overrides = new CompoundTag();
        overrides.put("modified", modified);
        var instance = projectWithConfig(new CompoundTag(), UUID.randomUUID());
        instance.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").put("overrides", overrides);
        var fixedMod = apply(instance, 7).getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("overrides").getListOrEmpty("modified");
        assertEquals(2, fixedMod.size());
        var stamp = fixedMod.getCompoundOrEmpty(1);
        assertEquals("config/subEmitters/emitters/payload/0/legacyDuration",
                String.join("/", stamp.getListOrEmpty("path").stream().map(tag -> tag.asString().orElse("")).toList()));
        assertTrue(stamp.getBooleanOr("value", false));
        assertEquals(target, stamp.getStringOr("target", ""));
    }

    @Test
    void instanceAddedSubEmitterEntriesAndInheritFlipsKeepLegacySemantics() {
        var target = UUID.randomUUID().toString();
        var modified = new ListTag();

        var added = new CompoundTag();
        added.putString("event", "Birth");
        added.putBoolean("inheritSize", true);
        var addEntry = new CompoundTag();
        addEntry.putString("target", target);
        addEntry.put("path", pathTag("config", "subEmitters", "emitters", "payload", "2"));
        addEntry.put("value", added);
        modified.add(addEntry);

        var flip = new CompoundTag();
        flip.putString("target", target);
        flip.put("path", pathTag("config", "subEmitters", "emitters", "payload", "0", "inheritRotation"));
        flip.putBoolean("value", true);
        modified.add(flip);

        var lifetime = new CompoundTag();
        lifetime.putString("target", target);
        lifetime.put("path", pathTag("config", "subEmitters", "emitters", "payload", "1", "inheritLifetime"));
        lifetime.putBoolean("value", true);
        modified.add(lifetime);

        var overrides = new CompoundTag();
        overrides.put("modified", modified);
        var project = projectWithConfig(new CompoundTag(), UUID.randomUUID());
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").put("overrides", overrides);

        var fixedMod = apply(project, 7).getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("overrides").getListOrEmpty("modified");
        assertEquals(4, fixedMod.size());
        var addedValue = fixedMod.getCompoundOrEmpty(0).getCompoundOrEmpty("value");
        assertEquals("Emitter", addedValue.getStringOr("inheritMode", ""));
        assertFalse(addedValue.getBooleanOr("followParent", false));
        assertFalse(fixedMod.getCompoundOrEmpty(2).getBooleanOr("value", false), "inheritLifetime flip cleared");
        var mode = fixedMod.getCompoundOrEmpty(3);
        assertEquals("config/subEmitters/emitters/payload/0/inheritMode",
                String.join("/", mode.getListOrEmpty("path").stream().map(tag -> tag.asString().orElse("")).toList()));
        assertEquals("Emitter", mode.getStringOr("value", ""));
    }

    @Test
    void timelineAnimatedTrailsOfAnObjectPlacedByTheOnlyInstanceBecomeAnOverride() {
        var instanceId = UUID.randomUUID();
        var source = UUID.randomUUID();
        var placed = new UUID(instanceId.getMostSignificantBits() ^ source.getMostSignificantBits(),
                instanceId.getLeastSignificantBits() ^ source.getLeastSignificantBits());
        var project = projectWithConfig(new CompoundTag(), UUID.randomUUID());
        var fxData = project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData");
        var transform = new CompoundTag();
        transform.store("id", UUIDUtil.CODEC, instanceId);
        var instanceData = new CompoundTag();
        instanceData.put("transform", transform);
        var instance = new CompoundTag();
        instance.putString("type", "fx_instance");
        instance.put("data", instanceData);
        fxData.getListOrEmpty("fxObjects").add(instance);

        var prop = new CompoundTag();
        prop.putString("type", "config");
        prop.putString("path", "trails.enable");
        var props = new ListTag();
        props.add(prop);
        var trackData = new CompoundTag();
        trackData.store("target", UUIDUtil.CODEC, placed);
        trackData.put("properties", props);
        var track = new CompoundTag();
        track.put("data", trackData);
        var tracks = new ListTag();
        tracks.add(track);
        var timeline = new CompoundTag();
        timeline.put("tracks", tracks);
        fxData.put("timeline", timeline);

        var fixedMod = apply(project, 7).getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(1)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("overrides").getListOrEmpty("modified");
        assertEquals(1, fixedMod.size());
        assertEquals(source.toString(), fixedMod.getCompoundOrEmpty(0).getStringOr("target", ""));
        assertEquals("config/trails/worldSpace",
                String.join("/", fixedMod.getCompoundOrEmpty(0).getListOrEmpty("path").stream().map(tag -> tag.asString().orElse("")).toList()));
        assertTrue(fixedMod.getCompoundOrEmpty(0).getBooleanOr("value", false));

        // with a second instance the owner is unknown here; the baker, which knows, gets the stamp
        var second = instance.copy();
        second.getCompoundOrEmpty("data").getCompoundOrEmpty("transform").store("id", UUIDUtil.CODEC, UUID.randomUUID());
        fxData.getListOrEmpty("fxObjects").add(second);
        var fixedData = apply(project, 7).getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData");
        assertFalse(fixedData.getListOrEmpty("fxObjects").getCompoundOrEmpty(1).getCompoundOrEmpty("data").contains("overrides"));
        var pending = fixedData.getListOrEmpty(InstanceTags.PENDING_STAMPS);
        assertEquals(1, pending.size());
        assertEquals(placed.toString(), pending.getCompoundOrEmpty(0).getStringOr("target", ""));
        assertEquals("config/trails/worldSpace",
                String.join("/", pending.getCompoundOrEmpty(0).getListOrEmpty("path").stream().map(tag -> tag.asString().orElse("")).toList()));
        assertTrue(pending.getCompoundOrEmpty(0).getBooleanOr("value", false));
    }
}
