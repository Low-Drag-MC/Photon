package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.DataFixerBuilder;
import com.mojang.datafixers.schemas.Schema;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.mojang.serialization.Dynamic;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;

/**
 * V6 → V7 Phase 1 compatibility migrations in {@link V6ToV7Phase1Fix}, exercised through a
 * standalone DFU fixer without loading client-only Minecraft classes.
 */
class V6ToV7Phase1FixTest {
    private static final BiFunction<Integer, Schema, Schema> SAME = Schema::new;

    private static DataFixer fixer() {
        var builder = new DataFixerBuilder(7);
        builder.addSchema(1, PhotonSchemas.V1::new);
        builder.addSchema(2, SAME);
        builder.addSchema(3, SAME);
        builder.addSchema(4, SAME);
        builder.addSchema(5, SAME);
        var schema6 = builder.addSchema(6, SAME);
        var schema7 = builder.addSchema(7, SAME);
        builder.addFixer(new V5ToV6BehaviorFix(schema6));
        builder.addFixer(new V6ToV7Phase1Fix(schema7));
        return builder.build().fixer();
    }

    private static CompoundTag apply(CompoundTag data, int fromVersion) {
        var fixed = fixer().update(PhotonReferences.FX_PROJECT, new Dynamic<>(NbtOps.INSTANCE, data), fromVersion, 7);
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

    private static CompoundTag randomConstantFn(float a, float b) {
        var data = new CompoundTag();
        data.putFloat("a", a);
        data.putFloat("b", b);
        var tag = new CompoundTag();
        tag.putString("type", "random_constant");
        tag.put("data", data);
        return tag;
    }

    private static CompoundTag curveFn(float lower, float upper) {
        var data = new CompoundTag();
        data.putFloat("lower", lower);
        data.putFloat("upper", upper);
        data.put("curves", new ListTag());
        var tag = new CompoundTag();
        tag.putString("type", "curve");
        tag.put("data", data);
        return tag;
    }

    private static CompoundTag timelineAnimating(UUID targetId, String configPath) {
        var prop = new CompoundTag();
        prop.putString("type", "config");
        prop.putString("path", configPath);
        var props = new ListTag();
        props.add(prop);

        var trackData = new CompoundTag();
        trackData.store("target", UUIDUtil.CODEC, targetId);
        trackData.put("properties", props);
        var track = new CompoundTag();
        track.putString("type", "animation");
        track.put("data", trackData);

        var tracks = new ListTag();
        tracks.add(track);
        var timeline = new CompoundTag();
        timeline.put("tracks", tracks);
        return timeline;
    }

    private static ListTag pathTag(String... segments) {
        var list = new ListTag();
        for (var s : segments) list.add(StringTag.valueOf(s));
        return list;
    }

    // ---- 1A-5: EmissionSetting.distanceMode ----

    @Test
    void nonZeroDistanceRateMigratesToLegacySpacingMode() {
        var id = UUID.randomUUID();
        // Constant > 0
        var emission = new CompoundTag();
        emission.put("distanceRate", constantFn(0.5f));
        var config = new CompoundTag();
        config.put("emission", emission);
        var fixed = apply(projectWithConfig(config, id), 6);
        assertEquals("Spacing", configOf(fixed).getCompoundOrEmpty("emission").getStringOr("distanceMode", ""));

        // RandomConstant(0, 2)
        var em2 = new CompoundTag();
        em2.put("distanceRate", randomConstantFn(0f, 2f));
        var cfg2 = new CompoundTag();
        cfg2.put("emission", em2);
        assertEquals("Spacing", configOf(apply(projectWithConfig(cfg2, id), 6))
                .getCompoundOrEmpty("emission").getStringOr("distanceMode", ""));

        // Curve(0, 3)
        var em3 = new CompoundTag();
        em3.put("distanceRate", curveFn(0f, 3f));
        var cfg3 = new CompoundTag();
        cfg3.put("emission", em3);
        assertEquals("Spacing", configOf(apply(projectWithConfig(cfg3, id), 6))
                .getCompoundOrEmpty("emission").getStringOr("distanceMode", ""));
    }

    @Test
    void zeroDistanceRateStaysDefaultDensityModeAndExplicitModeIsPreserved() {
        var id = UUID.randomUUID();
        var emission = new CompoundTag();
        emission.put("distanceRate", constantFn(0f));
        var config = new CompoundTag();
        config.put("emission", emission);
        var fixed = apply(projectWithConfig(config, id), 6);
        assertFalse(configOf(fixed).getCompoundOrEmpty("emission").contains("distanceMode"));

        // Explicit Density preserved even with non-zero distanceRate
        var em2 = new CompoundTag();
        em2.put("distanceRate", constantFn(2f));
        em2.putString("distanceMode", "Density");
        var cfg2 = new CompoundTag();
        cfg2.put("emission", em2);
        assertEquals("Density", configOf(apply(projectWithConfig(cfg2, id), 6))
                .getCompoundOrEmpty("emission").getStringOr("distanceMode", ""));
    }

    @Test
    void timelineAnimatedDistanceRateMigratesTargetToSpacingMode() {
        var id = UUID.randomUUID();
        var emission = new CompoundTag();
        emission.put("distanceRate", constantFn(0f));
        var config = new CompoundTag();
        config.put("emission", emission);
        var project = projectWithConfig(config, id);
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").put("timeline", timelineAnimating(id, "emission.distanceRate"));

        var fixed = apply(project, 6);
        assertEquals("Spacing", configOf(fixed).getCompoundOrEmpty("emission").getStringOr("distanceMode", ""));
    }

    // ---- 1A-7: ParticleConfig.delayMode ----

    @Test
    void nonZeroStartDelayMigratesToLegacyParticleDelayMode() {
        var id = UUID.randomUUID();
        var config = new CompoundTag();
        config.put("startDelay", constantFn(10f));
        var fixed = apply(projectWithConfig(config, id), 6);
        assertEquals("Particle", configOf(fixed).getStringOr("delayMode", ""));

        // Zero startDelay stays unset (defaults to Emitter)
        var zeroCfg = new CompoundTag();
        zeroCfg.put("startDelay", constantFn(0f));
        assertFalse(configOf(apply(projectWithConfig(zeroCfg, id), 6)).contains("delayMode"));

        // Explicit Emitter preserved
        var explicitCfg = new CompoundTag();
        explicitCfg.put("startDelay", constantFn(10f));
        explicitCfg.putString("delayMode", "Emitter");
        assertEquals("Emitter", configOf(apply(projectWithConfig(explicitCfg, id), 6)).getStringOr("delayMode", ""));
    }

    @Test
    void timelineAnimatedStartDelayMigratesTargetToParticleDelayMode() {
        var id = UUID.randomUUID();
        var config = new CompoundTag();
        config.put("startDelay", constantFn(0f));
        var project = projectWithConfig(config, id);
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").put("timeline", timelineAnimating(id, "startDelay"));

        var fixed = apply(project, 6);
        assertEquals("Particle", configOf(fixed).getStringOr("delayMode", ""));
    }

    // ---- FXInstanceObject overrides & V5 -> V7 chain ----

    @Test
    void migratesFXInstanceOverridesForDistanceRateAndStartDelay() {
        var id = UUID.randomUUID();
        var modified = new ListTag();

        var distOverride = new CompoundTag();
        distOverride.putString("target", id.toString());
        distOverride.put("path", pathTag("config", "emission", "distanceRate", "data", "number"));
        distOverride.putFloat("value", 0.5f);
        modified.add(distOverride);

        var delayOverride = new CompoundTag();
        delayOverride.putString("target", id.toString());
        delayOverride.put("path", pathTag("config", "startDelay"));
        delayOverride.put("value", constantFn(5f));
        modified.add(delayOverride);

        var overrides = new CompoundTag();
        overrides.put("modified", modified);
        var project = projectWithConfig(new CompoundTag(), id);
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").put("overrides", overrides);

        var fixed = apply(project, 6);
        var fixedMod = fixed.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("overrides").getListOrEmpty("modified");

        assertEquals(4, fixedMod.size());
        assertEquals("Spacing", fixedMod.getCompoundOrEmpty(2).getStringOr("value", ""));
        assertEquals("distanceMode", fixedMod.getCompoundOrEmpty(2).getListOrEmpty("path").getStringOr(2, ""));
        assertEquals("Particle", fixedMod.getCompoundOrEmpty(3).getStringOr("value", ""));
        assertEquals("delayMode", fixedMod.getCompoundOrEmpty(3).getListOrEmpty("path").getStringOr(1, ""));
    }

    @Test
    void chainsV5ThroughV7Cleanly() {
        var id = UUID.randomUUID();
        var fol = new CompoundTag();
        fol.putBoolean("_enable", true);
        var emission = new CompoundTag();
        emission.put("distanceRate", constantFn(1.5f));
        var config = new CompoundTag();
        config.put("forceOverLifetime", fol);
        config.put("emission", emission);
        config.put("startDelay", constantFn(4f));

        var fixed = apply(projectWithConfig(config, id), 5);
        var fixedConfig = configOf(fixed);
        assertEquals("Velocity", fixedConfig.getCompoundOrEmpty("forceOverLifetime").getStringOr("mode", ""));
        assertEquals("Spacing", fixedConfig.getCompoundOrEmpty("emission").getStringOr("distanceMode", ""));
        assertEquals("Particle", fixedConfig.getStringOr("delayMode", ""));
    }

    // ---- 1B-3: RotationOverLifetime & RotationBySpeed mode ----

    @Test
    void enabledRotationModulesMigrateToAbsoluteAngleWhileDisabledStayDefault() {
        var id = UUID.randomUUID();
        var rol = new CompoundTag();
        rol.putBoolean("_enable", true);
        var rbs = new CompoundTag();
        rbs.putBoolean("_enable", true);
        var config = new CompoundTag();
        config.put("rotationOverLifetime", rol);
        config.put("rotationBySpeed", rbs);

        var fixed = configOf(apply(projectWithConfig(config, id), 6));
        assertEquals("AbsoluteAngle", fixed.getCompoundOrEmpty("rotationOverLifetime").getStringOr("mode", ""));
        assertEquals("AbsoluteAngle", fixed.getCompoundOrEmpty("rotationBySpeed").getStringOr("mode", ""));

        // Disabled rotation modules stay unset (default AngularVelocity)
        var disabledRol = new CompoundTag();
        disabledRol.putBoolean("_enable", false);
        var disabledRbs = new CompoundTag();
        disabledRbs.putBoolean("_enable", false);
        var cfg2 = new CompoundTag();
        cfg2.put("rotationOverLifetime", disabledRol);
        cfg2.put("rotationBySpeed", disabledRbs);
        var fixed2 = configOf(apply(projectWithConfig(cfg2, id), 6));
        assertFalse(fixed2.getCompoundOrEmpty("rotationOverLifetime").contains("mode"));
        assertFalse(fixed2.getCompoundOrEmpty("rotationBySpeed").contains("mode"));

        // Explicit AngularVelocity preserved
        var explicitRol = new CompoundTag();
        explicitRol.putBoolean("_enable", true);
        explicitRol.putString("mode", "AngularVelocity");
        var cfg3 = new CompoundTag();
        cfg3.put("rotationOverLifetime", explicitRol);
        assertEquals("AngularVelocity", configOf(apply(projectWithConfig(cfg3, id), 6))
                .getCompoundOrEmpty("rotationOverLifetime").getStringOr("mode", ""));
    }

    @Test
    void timelineAnimatedRotationMigratesToAbsoluteAngle() {
        var id = UUID.randomUUID();
        var rol = new CompoundTag();
        rol.putBoolean("_enable", false);
        var config = new CompoundTag();
        config.put("rotationOverLifetime", rol);
        var project = projectWithConfig(config, id);
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").put("timeline", timelineAnimating(id, "rotationOverLifetime.roll"));

        var fixed = configOf(apply(project, 6));
        assertEquals("AbsoluteAngle", fixed.getCompoundOrEmpty("rotationOverLifetime").getStringOr("mode", ""));
    }

    // ---- 1B-4: PhysicsSetting.gravity -> ParticleConfig.gravityModifier ----

    @Test
    void enabledPhysicsGravityMovesToGravityModifierScaledToUnityUnits() {
        var id = UUID.randomUUID();
        float factor = V6ToV7Phase1Fix.LEGACY_GRAVITY_TO_UNITY;

        // Constant
        var phys = new CompoundTag();
        phys.putBoolean("_enable", true);
        phys.put("gravity", constantFn(1.0f));
        var config = new CompoundTag();
        config.put("physics", phys);
        var fixed = configOf(apply(projectWithConfig(config, id), 6));
        assertFalse(fixed.getCompoundOrEmpty("physics").contains("gravity"), "physics.gravity must be removed");
        assertTrue(fixed.contains("gravityModifier"), "gravityModifier must be created when physics enabled");
        assertEquals(factor, fixed.getCompoundOrEmpty("gravityModifier").getCompoundOrEmpty("data").getFloatOr("number", 0f), 1e-5f);
        assertEquals("Legacy", fixed.getStringOr("gravityMode", ""));

        // RandomConstant
        var phys2 = new CompoundTag();
        phys2.putBoolean("_enable", true);
        phys2.put("gravity", randomConstantFn(0.5f, 2.0f));
        var cfg2 = new CompoundTag();
        cfg2.put("physics", phys2);
        var gm2 = configOf(apply(projectWithConfig(cfg2, id), 6)).getCompoundOrEmpty("gravityModifier").getCompoundOrEmpty("data");
        assertEquals(0.5f * factor, gm2.getFloatOr("a", 0f), 1e-5f);
        assertEquals(2.0f * factor, gm2.getFloatOr("b", 0f), 1e-5f);

        // Curve
        var phys3 = new CompoundTag();
        phys3.putBoolean("_enable", true);
        phys3.put("gravity", curveFn(-1.0f, 3.0f));
        var cfg3 = new CompoundTag();
        cfg3.put("physics", phys3);
        var gm3 = configOf(apply(projectWithConfig(cfg3, id), 6)).getCompoundOrEmpty("gravityModifier").getCompoundOrEmpty("data");
        assertEquals(-1.0f * factor, gm3.getFloatOr("lower", 0f), 1e-5f);
        assertEquals(3.0f * factor, gm3.getFloatOr("upper", 0f), 1e-5f);
    }

    @Test
    void disabledPhysicsDropsGravityWithoutMovingToGravityModifier() {
        var id = UUID.randomUUID();
        var phys = new CompoundTag();
        phys.putBoolean("_enable", false);
        phys.put("gravity", constantFn(2.5f));
        var config = new CompoundTag();
        config.put("physics", phys);

        var fixed = configOf(apply(projectWithConfig(config, id), 6));
        assertFalse(fixed.getCompoundOrEmpty("physics").contains("gravity"), "stale physics.gravity removed");
        assertFalse(fixed.contains("gravityModifier"), "disabled physics must NOT activate gravityModifier");
        assertFalse(fixed.contains("gravityMode"));
    }

    @Test
    void physicsEnabledByTimelineStampsLegacyGravityMode() {
        var id = UUID.randomUUID();
        var phys = new CompoundTag();
        phys.putBoolean("_enable", false);
        var config = new CompoundTag();
        config.put("physics", phys);
        var project = projectWithConfig(config, id);
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").put("timeline", timelineAnimating(id, "physics.enable"));
        assertEquals("Legacy", configOf(apply(project, 6)).getStringOr("gravityMode", ""));
    }

    @Test
    void gravityTrackOnObjectPlacedByAnInstanceIsMigratedNotDropped() {
        var local = UUID.randomUUID();
        var placed = UUID.randomUUID();
        var project = projectWithConfig(new CompoundTag(), local);
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").put("timeline", timelineAnimating(placed, "physics.gravity"));
        var props = apply(project, 6).getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").getCompoundOrEmpty("timeline")
                .getListOrEmpty("tracks").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getListOrEmpty("properties");
        assertEquals(1, props.size());
        assertEquals("gravityModifier", props.getCompoundOrEmpty(0).getStringOr("path", ""));
    }

    @Test
    void instanceOverrideEnablingPhysicsStampsLegacyGravityMode() {
        var id = UUID.randomUUID();
        var modified = new ListTag();
        var enable = new CompoundTag();
        enable.putString("target", id.toString());
        enable.put("path", pathTag("config", "physics", "_enable"));
        enable.putBoolean("value", true);
        modified.add(enable);
        var disable = new CompoundTag();
        var other = UUID.randomUUID();
        disable.putString("target", other.toString());
        disable.put("path", pathTag("config", "physics", "_enable"));
        disable.putBoolean("value", false);
        modified.add(disable);
        var overrides = new CompoundTag();
        overrides.put("modified", modified);
        var project = projectWithConfig(new CompoundTag(), UUID.randomUUID());
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").put("overrides", overrides);

        var fixedMod = apply(project, 6).getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("overrides").getListOrEmpty("modified");
        assertEquals(3, fixedMod.size());
        var stamp = fixedMod.getCompoundOrEmpty(2);
        assertEquals(id.toString(), stamp.getStringOr("target", ""));
        assertEquals("gravityMode", stamp.getListOrEmpty("path").getStringOr(1, ""));
        assertEquals("Legacy", stamp.getStringOr("value", ""));
    }

    private static ListTag segment(float... values) {
        var list = new ListTag();
        for (float value : values) list.add(FloatTag.valueOf(value));
        return list;
    }

    /** A project whose physics-enabled emitter has a gravity track with {@code segments} as its one channel. */
    private static CompoundTag gravityTrack(ListTag segments) {
        var id = UUID.randomUUID();
        var prop = new CompoundTag();
        prop.putString("type", "config");
        prop.putString("path", "physics.gravity");
        var channels = new ListTag();
        channels.add(segments);
        prop.put("channels", channels);
        var props = new ListTag();
        props.add(prop);
        var trackData = new CompoundTag();
        trackData.store("target", UUIDUtil.CODEC, id);
        trackData.put("properties", props);
        var track = new CompoundTag();
        track.putString("type", "animation");
        track.put("data", trackData);
        var tracks = new ListTag();
        tracks.add(track);
        var timeline = new CompoundTag();
        timeline.put("tracks", tracks);
        var physics = new CompoundTag();
        physics.putBoolean("_enable", true);
        var config = new CompoundTag();
        config.put("physics", physics);
        var project = projectWithConfig(config, id);
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").put("timeline", timeline);
        return project;
    }

    private static ListTag gravitySegments(CompoundTag fixedProject) {
        var prop = fixedProject.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").getCompoundOrEmpty("timeline")
                .getListOrEmpty("tracks").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getListOrEmpty("properties").getCompoundOrEmpty(0);
        assertEquals("gravityModifier", prop.getStringOr("path", ""));
        return prop.getListOrEmpty("channels").getListOrEmpty(0);
    }

    // keys picked so that, scaled by 16 / 9.81, some land on the same float as their nudged handle and some do not
    private static final float[] STEP_KEYS = {0.0225f, 0.045f, 0.0875f, 0.09f, 0.1025f, 0.175f, 0.75f, 1f, 2.5f, -0.3f};

    /** A V5 hold, made a step by the V5 fix's one-step nudge, is still a step once its gravity track is scaled. */
    @Test
    void aGravityTrackStepStaysAStepWhenScaled() {
        var segments = new ListTag();
        for (float y : STEP_KEYS) {
            // holds the right key's value: the left handle sits on the left key
            segments.add(segment(0f, y, 0f, y, 20f, y + 1f, 30f, y + 1f));
            // holds the left key's value: the right handle sits on the right key
            segments.add(segment(30f, y + 1f, 40f, y + 1f, 60f, y, 60f, y));
        }
        var fixed = gravitySegments(apply(gravityTrack(segments), 5));
        int collapsedWithoutTheFix = 0;
        for (int i = 0; i < STEP_KEYS.length; i++) {
            float y = STEP_KEYS[i];
            var left = fixed.getListOrEmpty(2 * i);
            assertTrue(left.getFloatOr(3, 0f) < left.getFloatOr(1, 0f), y + ": the left handle stays below its key");
            var right = fixed.getListOrEmpty(2 * i + 1);
            assertTrue(right.getFloatOr(5, 0f) < right.getFloatOr(7, 0f), y + ": the right handle stays below its key");
            float scaledKey = (float) (y * (double) V6ToV7Phase1Fix.LEGACY_GRAVITY_TO_UNITY);
            float nudged = LegacyCurves.beside(y, false);
            if ((float) (nudged * (double) V6ToV7Phase1Fix.LEGACY_GRAVITY_TO_UNITY) == scaledKey) collapsedWithoutTheFix++;
        }
        assertTrue(collapsedWithoutTheFix >= 3, "the keys exercise the rounding: " + collapsedWithoutTheFix);
    }

    @Test
    void aHandleAboveItsKeyStaysAboveAndOneOnItsKeyStaysOnIt() {
        var segments = new ListTag();
        for (float y : new float[]{0.0525f, 0.0775f, 0.0925f, 0.105f, 0.155f, 0.5f}) {
            segments.add(segment(0f, y, 0f, LegacyCurves.beside(y, true), 20f, y - 1f, 30f, y - 1f));
        }
        segments.add(segment(0f, 0.09f, 10f, 0.09f, 20f, 0.09f, 30f, 0.09f));
        var fixed = gravitySegments(apply(gravityTrack(segments), 6));
        for (int i = 0; i < segments.size() - 1; i++) {
            var seg = fixed.getListOrEmpty(i);
            assertTrue(seg.getFloatOr(3, 0f) > seg.getFloatOr(1, 0f), segments.getListOrEmpty(i).getFloatOr(1, 0f) + ": above its key");
        }
        var flat = fixed.getListOrEmpty(segments.size() - 1);
        assertEquals(flat.getFloatOr(1, 0f), flat.getFloatOr(3, 0f), "a handle on its key is no step and is not nudged");
        assertEquals(flat.getFloatOr(7, 0f), flat.getFloatOr(5, 0f));
    }

    @Test
    void timelinePhysicsGravityRenamesAndScalesWhenPhysicsActiveAndDropsWhenDisabled() {
        var id = UUID.randomUUID();
        float factor = V6ToV7Phase1Fix.LEGACY_GRAVITY_TO_UNITY;

        // Active physics + timeline property with base, range, bezier channel, curveClip, and exprClip
        var prop = new CompoundTag();
        prop.putString("type", "config");
        prop.putString("path", "physics.gravity");
        prop.putString("label", "PhysicsSetting.gravity");
        var base = new ListTag();
        base.add(FloatTag.valueOf(1.0f));
        prop.put("base", base);
        prop.putFloat("rangeMin", -2.0f);
        prop.putFloat("rangeMax", 4.0f);
        var seg = new ListTag();
        for (float f : new float[]{0f, 1.0f, 10f, 1.5f, 20f, 2.0f, 30f, 3.0f}) seg.add(FloatTag.valueOf(f));
        var ch0 = new ListTag();
        ch0.add(seg);
        var channels = new ListTag();
        channels.add(ch0);
        prop.put("channels", channels);

        var clip = new CompoundTag();
        clip.putDouble("start", 0);
        clip.putDouble("duration", 20);
        clip.put("curve", constantFn(2.0f));
        var clips0 = new ListTag();
        clips0.add(clip);
        var curveClips = new ListTag();
        curveClips.add(clips0);
        prop.put("curveClips", curveClips);

        var exprClip = new CompoundTag();
        exprClip.putDouble("start", 0);
        exprClip.putDouble("duration", 10);
        exprClip.putString("expr", "sin(t)");
        var expr0 = new ListTag();
        expr0.add(exprClip);
        var exprClips = new ListTag();
        exprClips.add(expr0);
        prop.put("exprClips", exprClips);

        var props = new ListTag();
        props.add(prop);
        var trackData = new CompoundTag();
        trackData.store("target", UUIDUtil.CODEC, id);
        trackData.put("properties", props);
        var track = new CompoundTag();
        track.putString("type", "animation");
        track.put("data", trackData);
        var tracks = new ListTag();
        tracks.add(track);
        var timeline = new CompoundTag();
        timeline.put("tracks", tracks);

        // Case 1: physics._enable == true -> migrated and scaled
        var physOn = new CompoundTag();
        physOn.putBoolean("_enable", true);
        var cfgOn = new CompoundTag();
        cfgOn.put("physics", physOn);
        var projOn = projectWithConfig(cfgOn, id);
        projOn.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").put("timeline", timeline.copy());
        var fixedOn = apply(projOn, 6);
        var fixedProp = fixedOn.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").getCompoundOrEmpty("timeline")
                .getListOrEmpty("tracks").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getListOrEmpty("properties").getCompoundOrEmpty(0);
        assertEquals("gravityModifier", fixedProp.getStringOr("path", ""));
        assertEquals("ParticleConfig.gravityModifier", fixedProp.getStringOr("label", ""));
        assertEquals(1.0f * factor, fixedProp.getListOrEmpty("base").getFloatOr(0, 0f), 1e-5f);
        assertEquals(-2.0f * factor, fixedProp.getFloatOr("rangeMin", 0f), 1e-5f);
        assertEquals(4.0f * factor, fixedProp.getFloatOr("rangeMax", 0f), 1e-5f);
        var fixedSeg = fixedProp.getListOrEmpty("channels").getListOrEmpty(0).getListOrEmpty(0);
        assertEquals(0f, fixedSeg.getFloatOr(0, 0f), 1e-5f);          // X untouched
        assertEquals(1.0f * factor, fixedSeg.getFloatOr(1, 0f), 1e-5f); // Y scaled
        assertEquals(30f, fixedSeg.getFloatOr(6, 0f), 1e-5f);         // X untouched
        assertEquals(3.0f * factor, fixedSeg.getFloatOr(7, 0f), 1e-5f); // Y scaled
        var fixedCurveClip = fixedProp.getListOrEmpty("curveClips").getListOrEmpty(0).getCompoundOrEmpty(0);
        assertEquals(2.0f * factor, fixedCurveClip.getCompoundOrEmpty("curve").getCompoundOrEmpty("data").getFloatOr("number", 0f), 1e-5f);
        var fixedExpr = fixedProp.getListOrEmpty("exprClips").getListOrEmpty(0).getCompoundOrEmpty(0).getStringOr("expr", "");
        assertTrue(fixedExpr.startsWith("(sin(t)) * "), fixedExpr);

        // Case 2: physics._enable == false -> dead physics.gravity track dropped
        var physOff = new CompoundTag();
        physOff.putBoolean("_enable", false);
        var cfgOff = new CompoundTag();
        cfgOff.put("physics", physOff);
        var projOff = projectWithConfig(cfgOff, id);
        projOff.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").put("timeline", timeline.copy());
        var fixedOff = apply(projOff, 6);
        var fixedOffProps = fixedOff.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").getCompoundOrEmpty("timeline")
                .getListOrEmpty("tracks").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getListOrEmpty("properties");
        assertEquals(0, fixedOffProps.size());
    }

    @Test
    void migratesFXInstanceOverridesForRotationModeAndGravityModifier() {
        var id = UUID.randomUUID();
        float factor = V6ToV7Phase1Fix.LEGACY_GRAVITY_TO_UNITY;
        var modified = new ListTag();

        var rolEnable = new CompoundTag();
        rolEnable.putString("target", id.toString());
        rolEnable.put("path", pathTag("config", "rotationOverLifetime", "_enable"));
        rolEnable.putBoolean("value", true);
        modified.add(rolEnable);

        var gravOverride = new CompoundTag();
        gravOverride.putString("target", id.toString());
        gravOverride.put("path", pathTag("config", "physics", "gravity"));
        gravOverride.put("value", constantFn(2.0f));
        modified.add(gravOverride);

        var overrides = new CompoundTag();
        overrides.put("modified", modified);
        var project = projectWithConfig(new CompoundTag(), id);
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").put("overrides", overrides);

        var fixed = apply(project, 6);
        var fixedMod = fixed.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("overrides").getListOrEmpty("modified");

        assertEquals(4, fixedMod.size());
        // Entry 1 rewritten from config/physics/gravity -> config/gravityModifier scaled by factor
        var migratedGrav = fixedMod.getCompoundOrEmpty(1);
        assertEquals("gravityModifier", migratedGrav.getListOrEmpty("path").getStringOr(1, ""));
        assertEquals(2.0f * factor, migratedGrav.getCompoundOrEmpty("value").getCompoundOrEmpty("data").getFloatOr("number", 0f), 1e-5f);
        // Entry 2 appended rotationOverLifetime/mode = AbsoluteAngle
        var appendedRolMode = fixedMod.getCompoundOrEmpty(2);
        assertEquals("mode", appendedRolMode.getListOrEmpty("path").getStringOr(2, ""));
        assertEquals("AbsoluteAngle", appendedRolMode.getStringOr("value", ""));
        var appendedGravityMode = fixedMod.getCompoundOrEmpty(3);
        assertEquals("gravityMode", appendedGravityMode.getListOrEmpty("path").getStringOr(1, ""));
        assertEquals("Legacy", appendedGravityMode.getStringOr("value", ""));
    }

    @Test
    void migratesLeafLevelRotationInstanceOverridesAndSkipsZeroGravityMigration() {
        var id = UUID.randomUUID();
        var phys = new CompoundTag();
        phys.putBoolean("_enable", true);
        phys.put("gravity", constantFn(0f));
        var config = new CompoundTag();
        config.put("physics", phys);
        var project = projectWithConfig(config, id);

        var modified = new ListTag();
        var rolLeaf = new CompoundTag();
        rolLeaf.putString("target", id.toString());
        rolLeaf.put("path", pathTag("config", "rotationOverLifetime", "roll", "data", "number"));
        rolLeaf.putFloat("value", 45f);
        modified.add(rolLeaf);

        var rbsLeaf = new CompoundTag();
        rbsLeaf.putString("target", id.toString());
        rbsLeaf.put("path", pathTag("config", "rotationBySpeed", "pitch", "data", "number"));
        rbsLeaf.putFloat("value", 90f);
        modified.add(rbsLeaf);

        var overrides = new CompoundTag();
        overrides.put("modified", modified);
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").put("overrides", overrides);

        var fixed = apply(project, 6);
        var fixedConfig = configOf(fixed);
        assertFalse(fixedConfig.getCompoundOrEmpty("physics").contains("gravity"), "zero physics.gravity still removed");
        assertFalse(fixedConfig.contains("gravityModifier"), "zero gravity skips redundant gravityModifier");

        var fixedMod = fixed.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("overrides").getListOrEmpty("modified");
        assertEquals(4, fixedMod.size());
        assertEquals("rotationOverLifetime", fixedMod.getCompoundOrEmpty(2).getListOrEmpty("path").getStringOr(1, ""));
        assertEquals("AbsoluteAngle", fixedMod.getCompoundOrEmpty(2).getStringOr("value", ""));
        assertEquals("rotationBySpeed", fixedMod.getCompoundOrEmpty(3).getListOrEmpty("path").getStringOr(1, ""));
        assertEquals("AbsoluteAngle", fixedMod.getCompoundOrEmpty(3).getStringOr("value", ""));
    }

    private static CompoundTag particleProject(CompoundTag config) {
        var project = projectWithConfig(config, UUID.randomUUID());
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .putString("type", "particle_emitter");
        return project;
    }

    private static CompoundTag switchedOff() {
        var tag = new CompoundTag();
        tag.putBoolean("_enable", false);
        return tag;
    }

    private static void assertOldNoise(CompoundTag noise) {
        assertTrue(noise.getBooleanOr("legacy", false));
        assertEquals("Noise2D", noise.getStringOr("quality", ""));
        var position = noise.getListOrEmpty("position");
        assertEquals(3, position.size());
        for (int i = 0; i < 3; i++) {
            assertEquals("constant", position.getCompoundOrEmpty(i).getStringOr("type", ""));
            assertEquals(0.1f, position.getCompoundOrEmpty(i).getCompoundOrEmpty("data").getFloatOr("number", 0f), 1e-6f);
        }
        assertEquals(1f, noise.getFloatOr("frequency", 0f));
        var remapCurve = noise.getCompoundOrEmpty("remap").getCompoundOrEmpty("remapCurve");
        assertEquals("curve", remapCurve.getStringOr("type", ""));
        var data = remapCurve.getCompoundOrEmpty("data");
        var curves = new ECBCurves();
        curves.deserializeNBT(RegistryAccess.EMPTY, data.getListOrEmpty("curves"));
        for (float x : new float[]{0f, 0.3f, 1f}) {
            float value = data.getFloatOr("lower", 0f) + (data.getFloatOr("upper", 0f) - data.getFloatOr("lower", 0f)) * curves.getCurveY(x);
            assertEquals(1f, value, 1e-6f, "the old remap default is flat at 1");
        }
    }

    @Test
    void everyParticleNoiseKeepsTheOldNoiseAndItsOldDefaultsEvenSwitchedOff() {
        var config = new CompoundTag();
        config.put("noise", switchedOff());
        var noise = configOf(apply(particleProject(config), 6)).getCompoundOrEmpty("noise");
        assertFalse(noise.getBooleanOr("_enable", false));
        assertOldNoise(noise);

        var missing = configOf(apply(particleProject(new CompoundTag()), 5)).getCompoundOrEmpty("noise");
        assertOldNoise(missing);
        assertFalse(missing.contains("_enable"), "the module's own default stays in charge");
    }

    @Test
    void savedNoiseValuesSurviveTheStampAndOtherObjectsGetNone() {
        var noise = new CompoundTag();
        noise.putBoolean("_enable", true);
        noise.putString("quality", "Noise3D");
        var position = new ListTag();
        for (int i = 0; i < 3; i++) position.add(constantFn(2f));
        noise.put("position", position);
        var config = new CompoundTag();
        config.put("noise", noise);
        var fixed = configOf(apply(particleProject(config), 6)).getCompoundOrEmpty("noise");
        assertTrue(fixed.getBooleanOr("legacy", false));
        assertEquals("Noise3D", fixed.getStringOr("quality", ""));
        assertEquals(2f, fixed.getListOrEmpty("position").getCompoundOrEmpty(0).getCompoundOrEmpty("data").getFloatOr("number", 0f));

        var explicit = new CompoundTag();
        explicit.putBoolean("legacy", false);
        var explicitConfig = new CompoundTag();
        explicitConfig.put("noise", explicit);
        assertFalse(configOf(apply(particleProject(explicitConfig), 6)).getCompoundOrEmpty("noise").getBooleanOr("legacy", false));

        var untyped = new CompoundTag();
        untyped.put("noise", noise.copy());
        assertFalse(configOf(apply(projectWithConfig(untyped, UUID.randomUUID()), 6)).getCompoundOrEmpty("noise").contains("legacy"));
    }

    @Test
    void instanceOverridesCarryingAWholeNoiseOrConfigAreStamped() {
        var id = UUID.randomUUID().toString();
        var modified = new ListTag();
        var wholeNoise = new CompoundTag();
        wholeNoise.putString("target", id);
        wholeNoise.put("path", pathTag("config", "noise"));
        wholeNoise.put("value", switchedOff());
        modified.add(wholeNoise);
        var wholeConfig = new CompoundTag();
        wholeConfig.putString("target", id);
        wholeConfig.put("path", pathTag("config"));
        var configValue = new CompoundTag();
        configValue.put("noise", switchedOff());
        wholeConfig.put("value", configValue);
        modified.add(wholeConfig);
        var leaf = new CompoundTag();
        leaf.putString("target", id);
        leaf.put("path", pathTag("config", "noise", "_enable"));
        leaf.putBoolean("value", true);
        modified.add(leaf);
        var overrides = new CompoundTag();
        overrides.put("modified", modified);
        var project = projectWithConfig(new CompoundTag(), UUID.randomUUID());
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").put("overrides", overrides);

        var fixed = apply(project, 6).getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").getListOrEmpty("fxObjects")
                .getCompoundOrEmpty(0).getCompoundOrEmpty("data").getCompoundOrEmpty("overrides").getListOrEmpty("modified");
        assertEquals(3, fixed.size());
        assertOldNoise(fixed.getCompoundOrEmpty(0).getCompoundOrEmpty("value"));
        assertOldNoise(fixed.getCompoundOrEmpty(1).getCompoundOrEmpty("value").getCompoundOrEmpty("noise"));
        assertTrue(fixed.getCompoundOrEmpty(2).getBooleanOr("value", false), "a single value is left to the source's stamp");
    }
}
