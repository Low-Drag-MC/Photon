package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.lowdragmc.lowdraglib2.math.curve.ExplicitCubicBezierCurve2;
import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.DataFixerBuilder;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;

/**
 * V5 → V6 behavioral preservation migrations in {@link V5ToV6BehaviorFix}, exercised through a
 * standalone DFU fixer (matching {@link ModelLocationToModelSourceFixTest} so client-only classes
 * are never loaded).
 */
class V5ToV6BehaviorFixTest {
    private static final BiFunction<Integer, Schema, Schema> SAME = Schema::new;

    private static DataFixer fixer() {
        var builder = new DataFixerBuilder(6);
        builder.addSchema(1, PhotonSchemas.V1::new);
        builder.addSchema(2, SAME);
        builder.addSchema(3, SAME);
        builder.addSchema(4, SAME);
        builder.addSchema(5, SAME);
        var schema6 = builder.addSchema(6, SAME);
        builder.addFixer(new V5ToV6BehaviorFix(schema6));
        return builder.build().fixer();
    }

    private static CompoundTag apply(CompoundTag data) {
        var fixed = fixer().update(PhotonReferences.FX_PROJECT, new Dynamic<>(NbtOps.INSTANCE, data), 5, 6);
        return (CompoundTag) fixed.getValue();
    }

    private static CompoundTag projectWithConfig(CompoundTag config) {
        var objData = new CompoundTag();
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

    private static ListTag seg(float p0x, float p0y, float c0x, float c0y, float c1x, float c1y, float p1x, float p1y) {
        var list = new ListTag();
        list.add(FloatTag.valueOf(p0x));
        list.add(FloatTag.valueOf(p0y));
        list.add(FloatTag.valueOf(c0x));
        list.add(FloatTag.valueOf(c0y));
        list.add(FloatTag.valueOf(c1x));
        list.add(FloatTag.valueOf(c1y));
        list.add(FloatTag.valueOf(p1x));
        list.add(FloatTag.valueOf(p1y));
        return list;
    }

    private static CompoundTag curveFn(float min, float max, float lower, float upper, ListTag... segments) {
        var curves = new ListTag();
        for (var s : segments) curves.add(s);
        var data = new CompoundTag();
        data.putFloat("min", min);
        data.putFloat("max", max);
        data.putFloat("lower", lower);
        data.putFloat("upper", upper);
        data.put("curves", curves);
        var tag = new CompoundTag();
        tag.putString("type", "curve");
        tag.put("data", data);
        return tag;
    }

    private static CompoundTag randomCurveFn(float lower, float upper, ListTag seg0, ListTag seg1) {
        var curves0 = new ListTag();
        curves0.add(seg0);
        var curves1 = new ListTag();
        curves1.add(seg1);
        var data = new CompoundTag();
        data.putFloat("min", -100f);
        data.putFloat("max", 100f);
        data.putFloat("lower", lower);
        data.putFloat("upper", upper);
        data.put("curves0", curves0);
        data.put("curves1", curves1);
        var tag = new CompoundTag();
        tag.putString("type", "random_curve");
        tag.put("data", data);
        return tag;
    }

    // ---- B1: ForceOverLifetime legacy Velocity mode ----

    @Test
    void enabledForceOverLifetimeGetsLegacyVelocityMode() {
        var fol = new CompoundTag();
        fol.putBoolean("_enable", true);
        var config = new CompoundTag();
        config.put("forceOverLifetime", fol);

        var fixed = apply(projectWithConfig(config));
        assertEquals("Velocity", configOf(fixed).getCompoundOrEmpty("forceOverLifetime").getStringOr("mode", ""));
    }

    @Test
    void disabledForceOverLifetimeKeepsDefaultAccelerationMode() {
        var fol = new CompoundTag();
        fol.putBoolean("_enable", false);
        var config = new CompoundTag();
        config.put("forceOverLifetime", fol);

        var fixed = apply(projectWithConfig(config));
        assertFalse(configOf(fixed).getCompoundOrEmpty("forceOverLifetime").contains("mode"));
    }

    @Test
    void explicitForceOverLifetimeModeIsPreserved() {
        var fol = new CompoundTag();
        fol.putBoolean("_enable", true);
        fol.putString("mode", "Acceleration");
        var config = new CompoundTag();
        config.put("forceOverLifetime", fol);

        var fixed = apply(projectWithConfig(config));
        assertEquals("Acceleration", configOf(fixed).getCompoundOrEmpty("forceOverLifetime").getStringOr("mode", ""));
    }

    @Test
    void recursesIntoTrailsConfigForForceOverLifetime() {
        var trailFol = new CompoundTag();
        trailFol.putBoolean("_enable", true);
        var trailConfig = new CompoundTag();
        trailConfig.put("forceOverLifetime", trailFol);
        var trails = new CompoundTag();
        trails.put("config", trailConfig);
        var config = new CompoundTag();
        config.put("trails", trails);

        var fixed = apply(projectWithConfig(config));
        assertEquals("Velocity", configOf(fixed).getCompoundOrEmpty("trails").getCompoundOrEmpty("config")
                .getCompoundOrEmpty("forceOverLifetime").getStringOr("mode", ""));
    }

    // ---- B2: VelocityOverLifetime.radial 0.2x scaling ----

    @Test
    void scalesEnabledVelocityOverLifetimeRadialForAllNumberFunctionTypes() {
        // Constant (integer tag should become float 0.2f, not truncate to 0)
        var intConstData = new CompoundTag();
        intConstData.putInt("number", 1);
        var intConst = new CompoundTag();
        intConst.putString("type", "constant");
        intConst.put("data", intConstData);
        var vol1 = new CompoundTag();
        vol1.putBoolean("_enable", true);
        vol1.put("radial", intConst);
        var cfg1 = new CompoundTag();
        cfg1.put("velocityOverLifetime", vol1);
        assertEquals(0.2f, configOf(apply(projectWithConfig(cfg1)))
                .getCompoundOrEmpty("velocityOverLifetime").getCompoundOrEmpty("radial").getCompoundOrEmpty("data").getFloatOr("number", 0f), 1e-6f);

        // RandomConstant
        var vol2 = new CompoundTag();
        vol2.putBoolean("_enable", true);
        vol2.put("radial", randomConstantFn(-5f, 10f));
        var cfg2 = new CompoundTag();
        cfg2.put("velocityOverLifetime", vol2);
        var fixedRc = configOf(apply(projectWithConfig(cfg2)))
                .getCompoundOrEmpty("velocityOverLifetime").getCompoundOrEmpty("radial").getCompoundOrEmpty("data");
        assertEquals(-1f, fixedRc.getFloatOr("a", 0f), 1e-6f);
        assertEquals(2f, fixedRc.getFloatOr("b", 0f), 1e-6f);

        // Curve with asymmetric [min, max] = [1, 10] and [lower, upper] = [2, 10] -> [0.4, 2.0], min lowered to 0.4
        var vol3 = new CompoundTag();
        vol3.putBoolean("_enable", true);
        vol3.put("radial", curveFn(1f, 10f, 2f, 10f, seg(0, 0, 0.1f, 0.5f, 0.9f, 0.5f, 1, 1)));
        var cfg3 = new CompoundTag();
        cfg3.put("velocityOverLifetime", vol3);
        var fixedCurve = configOf(apply(projectWithConfig(cfg3)))
                .getCompoundOrEmpty("velocityOverLifetime").getCompoundOrEmpty("radial").getCompoundOrEmpty("data");
        assertEquals(0.4f, fixedCurve.getFloatOr("lower", 0f), 1e-6f);
        assertEquals(2.0f, fixedCurve.getFloatOr("upper", 0f), 1e-6f);
        assertEquals(0.4f, fixedCurve.getFloatOr("min", 0f), 1e-6f);
        assertEquals(10f, fixedCurve.getFloatOr("max", 0f), 1e-6f);

        // Disabled module must NOT be scaled
        var volDisabled = new CompoundTag();
        volDisabled.putBoolean("_enable", false);
        volDisabled.put("radial", constantFn(5f));
        var cfgDisabled = new CompoundTag();
        cfgDisabled.put("velocityOverLifetime", volDisabled);
        assertEquals(5f, configOf(apply(projectWithConfig(cfgDisabled)))
                .getCompoundOrEmpty("velocityOverLifetime").getCompoundOrEmpty("radial").getCompoundOrEmpty("data").getFloatOr("number", 0f), 1e-6f);
    }

    @Test
    void migratesTimelineRadialPropertyAndNormalizesTimelineChannels() {
        var radialProp = new CompoundTag();
        radialProp.putString("type", "config");
        radialProp.putString("path", "velocityOverLifetime.radial");
        var base = new ListTag();
        base.add(FloatTag.valueOf(5f));
        radialProp.put("base", base);
        radialProp.putFloat("rangeMin", -10f);
        radialProp.putFloat("rangeMax", 10f);
        var ch0 = new ListTag();
        ch0.add(seg(0, 5, 1, 10, 9, 0, 10, 5));
        var channels = new ListTag();
        channels.add(ch0);
        radialProp.put("channels", channels);

        var clip = new CompoundTag();
        clip.putDouble("start", 0);
        clip.putDouble("duration", 10);
        clip.put("curve", constantFn(10f));
        var clipList = new ListTag();
        clipList.add(clip);
        var curveClips = new ListTag();
        curveClips.add(clipList);
        radialProp.put("curveClips", curveClips);

        var exprClip = new CompoundTag();
        exprClip.putDouble("start", 10);
        exprClip.putDouble("duration", 5);
        exprClip.putString("expr", "sin(t) * 5");
        var exprList = new ListTag();
        exprList.add(exprClip);
        var exprClips = new ListTag();
        exprClips.add(exprList);
        radialProp.put("exprClips", exprClips);

        var animData = new CompoundTag();
        var props = new ListTag();
        props.add(radialProp);
        animData.put("properties", props);
        var animTrack = new CompoundTag();
        animTrack.putString("type", "animation");
        animTrack.put("data", animData);

        var groupData = new CompoundTag();
        var children = new ListTag();
        children.add(animTrack);
        groupData.put("children", children);
        var groupTrack = new CompoundTag();
        groupTrack.putString("type", "group");
        groupTrack.put("data", groupData);

        var tracks = new ListTag();
        tracks.add(groupTrack);
        var timeline = new CompoundTag();
        timeline.put("tracks", tracks);

        var project = projectWithConfig(new CompoundTag());
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").put("timeline", timeline);

        var fixed = apply(project);
        var fixedProp = fixed.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").getCompoundOrEmpty("timeline")
                .getListOrEmpty("tracks").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getListOrEmpty("children").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getListOrEmpty("properties").getCompoundOrEmpty(0);

        assertEquals(1f, fixedProp.getListOrEmpty("base").getFloatOr(0, 0f), 1e-6f);
        assertEquals(-2f, fixedProp.getFloatOr("rangeMin", 0f), 1e-6f);
        assertEquals(2f, fixedProp.getFloatOr("rangeMax", 0f), 1e-6f);

        var fixedSeg = fixedProp.getListOrEmpty("channels").getListOrEmpty(0).getListOrEmpty(0);
        assertEquals(0f, fixedSeg.getFloatOr(0, 0f), 1e-6f);
        assertEquals(1f, fixedSeg.getFloatOr(1, 0f), 1e-6f);       // p0.y * 0.2
        assertEquals(10f / 3f, fixedSeg.getFloatOr(2, 0f), 1e-5f); // c0.x normalized to 1/3
        assertEquals(2f, fixedSeg.getFloatOr(3, 0f), 1e-6f);       // c0.y * 0.2
        assertEquals(20f / 3f, fixedSeg.getFloatOr(4, 0f), 1e-5f); // c1.x normalized to 2/3
        assertEquals(0f, fixedSeg.getFloatOr(5, 0f), 1e-6f);       // c1.y * 0.2
        assertEquals(10f, fixedSeg.getFloatOr(6, 0f), 1e-6f);
        assertEquals(1f, fixedSeg.getFloatOr(7, 0f), 1e-6f);       // p1.y * 0.2

        var fixedClip = fixedProp.getListOrEmpty("curveClips").getListOrEmpty(0).getCompoundOrEmpty(0);
        assertEquals(2f, fixedClip.getCompoundOrEmpty("curve").getCompoundOrEmpty("data").getFloatOr("number", 0f), 1e-6f);

        var fixedExpr = fixedProp.getListOrEmpty("exprClips").getListOrEmpty(0).getCompoundOrEmpty(0);
        assertEquals("(sin(t) * 5) * 0.2", fixedExpr.getStringOr("expr", ""));
    }

    // ---- C2: Bezier handle-X Bernstein 1/3-2/3 exact preservation ----

    @Test
    void bezierHandleNormalizationReproducesOldV5CurveBitForBitUnderNew2DEvaluation() {
        // Extreme asymmetric handle X coordinates (0.05 and 0.95) that previously had no effect on X in V5
        float p0y = 0.1f, c0y = 0.9f, c1y = 0.05f, p1y = 0.85f;
        var config = new CompoundTag();
        config.put("startSpeed", curveFn(0, 10, 0, 10, seg(0f, p0y, 0.05f, c0y, 0.95f, c1y, 1f, p1y)));
        config.put("startSize", randomCurveFn(0, 2,
                seg(0f, 0f, 0.1f, 0.3f, 0.9f, 0.7f, 1f, 1f),
                seg(0f, 1f, 0.02f, 0.8f, 0.98f, 0.2f, 1f, 0f)));
        // Also verify IntArrayTag (like uvAnimation.tiles) is NOT corrupted into a ListTag
        var uv = new CompoundTag();
        uv.put("tiles", new IntArrayTag(new int[]{4, 4}));
        config.put("uvAnimation", uv);

        var fixed = apply(projectWithConfig(config));
        var fixedConfig = configOf(fixed);
        var fixedSegTag = fixedConfig.getCompoundOrEmpty("startSpeed").getCompoundOrEmpty("data")
                .getListOrEmpty("curves").getListOrEmpty(0);
        var curve = segmentCurve(fixedSegTag);

        assertEquals(1f / 3f, curve.c0.x(), 1e-6f);
        assertEquals(2f / 3f, curve.c1.x(), 1e-6f);

        // Compare new LDLib2 2D parametric evaluation against old V5 Y-only Bernstein polynomial
        for (int i = 0; i <= 20; i++) {
            float t = i / 20f;
            float u = 1f - t;
            float oldV5Y = u * u * u * p0y + 3 * u * u * t * c0y + 3 * u * t * t * c1y + t * t * t * p1y;
            float newV6Y = curve.getPoint(t).y;
            assertEquals(oldV5Y, newV6Y, 1e-5f, "mismatch at t=" + t);
        }

        // Verify random_curve both curves0 and curves1 were normalized
        var rcData = fixedConfig.getCompoundOrEmpty("startSize").getCompoundOrEmpty("data");
        assertEquals(1f / 3f, rcData.getListOrEmpty("curves0").getListOrEmpty(0).getFloatOr(2, 0f), 1e-6f);
        assertEquals(2f / 3f, rcData.getListOrEmpty("curves1").getListOrEmpty(0).getFloatOr(4, 0f), 1e-6f);

        // Verify IntArrayTag survived intact
        assertInstanceOf(IntArrayTag.class, fixedConfig.getCompoundOrEmpty("uvAnimation").get("tiles"));
        assertArrayEquals(new int[]{4, 4}, fixedConfig.getCompoundOrEmpty("uvAnimation").getIntArray("tiles").orElse(new int[0]));
    }

    @Test
    void legacyStepSegmentsPreserveExactStepBehaviorAndZeroWidthSegmentsStayUntouched() {
        var config = new CompoundTag();
        config.put("curve", curveFn(0, 1, 0, 1,
                // Old step with c0 == p0 (c0.y == p0.y -> old held p1.y = 1.0)
                seg(0f, 0f, 0f, 0f, 0.8f, 0.5f, 1f, 1f),
                // Old step with c1 == p1 (c1.y == p1.y -> old held p0.y = 0.2)
                seg(1f, 0.2f, 1.2f, 0.5f, 2f, 0.9f, 2f, 0.9f),
                // Zero-width single keyframe
                seg(5f, 3f, 5f, 3f, 5f, 3f, 5f, 3f)));

        var fixed = apply(projectWithConfig(config));
        var curves = configOf(fixed).getCompoundOrEmpty("curve").getCompoundOrEmpty("data").getListOrEmpty("curves");

        var stepRight = segmentCurve(curves.getListOrEmpty(0));
        assertTrue(stepRight.isStep());
        assertEquals(1f, stepRight.getPoint(0.5f).y, 1e-6f);

        var stepLeft = segmentCurve(curves.getListOrEmpty(1));
        assertTrue(stepLeft.isStep());
        assertEquals(0.2f, stepLeft.getPoint(0.5f).y, 1e-6f);

        var zeroWidth = curves.getListOrEmpty(2);
        assertEquals(5f, zeroWidth.getFloatOr(0, 0f));
        assertEquals(3f, zeroWidth.getFloatOr(1, 0f));
        assertEquals(5f, zeroWidth.getFloatOr(2, 0f));
        assertEquals(3f, zeroWidth.getFloatOr(3, 0f));
    }

    @Test
    void migratesFXInstanceOverridesForForceAndRadial() {
        var modified = new ListTag();

        // Instance enables forceOverLifetime via _enable override -> should add sibling mode = "Velocity"
        var enableForce = new CompoundTag();
        enableForce.putString("target", "00000000-0000-0000-0000-000000000001");
        enableForce.put("path", pathTag("config", "forceOverLifetime", "_enable"));
        enableForce.putBoolean("value", true);
        modified.add(enableForce);

        // Instance overrides velocityOverLifetime.radial constant number directly
        var radialLeaf = new CompoundTag();
        radialLeaf.putString("target", "00000000-0000-0000-0000-000000000001");
        radialLeaf.put("path", pathTag("config", "velocityOverLifetime", "radial", "data", "number"));
        radialLeaf.putFloat("value", 5f);
        modified.add(radialLeaf);

        var overrides = new CompoundTag();
        overrides.put("modified", modified);
        var project = projectWithConfig(new CompoundTag());
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").put("overrides", overrides);

        var fixed = apply(project);
        var fixedMod = fixed.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("overrides").getListOrEmpty("modified");

        assertEquals(3, fixedMod.size());
        assertEquals(1f, fixedMod.getCompoundOrEmpty(1).getFloatOr("value", 0f), 1e-6f);
        assertEquals("Velocity", fixedMod.getCompoundOrEmpty(2).getStringOr("value", ""));
        var addedPath = fixedMod.getCompoundOrEmpty(2).getListOrEmpty("path");
        assertEquals("config", addedPath.getStringOr(0, ""));
        assertEquals("forceOverLifetime", addedPath.getStringOr(1, ""));
        assertEquals("mode", addedPath.getStringOr(2, ""));
    }

    @Test
    void instanceOverridesCarryingWholeCurveSegmentsAreNormalized() {
        var target = "00000000-0000-0000-0000-000000000001";
        var modified = new ListTag();

        var wholeList = new CompoundTag();
        wholeList.putString("target", target);
        wholeList.put("path", pathTag("config", "startSpeed", "data", "curves"));
        var segments = new ListTag();
        segments.add(seg(0f, 0f, 0.05f, 1f, 0.95f, 0f, 1f, 1f));
        wholeList.put("value", segments);
        modified.add(wholeList);

        var appendedSegment = new CompoundTag();
        appendedSegment.putString("target", target);
        appendedSegment.put("path", pathTag("config", "startSize", "data", "curves0", "1"));
        appendedSegment.put("value", seg(1f, 0f, 1.1f, 1f, 1.9f, 0f, 2f, 1f));
        modified.add(appendedSegment);

        var wholeData = new CompoundTag();
        wholeData.putString("target", target);
        wholeData.put("path", pathTag("config", "startLifetime", "data"));
        wholeData.put("value", curveFn(0, 1, 0, 1, seg(0f, 0f, 0.2f, 1f, 0.3f, 0f, 1f, 1f)).getCompoundOrEmpty("data"));
        modified.add(wholeData);

        var overrides = new CompoundTag();
        overrides.put("modified", modified);
        var project = projectWithConfig(new CompoundTag());
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").put("overrides", overrides);

        var fixedMod = apply(project).getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("overrides").getListOrEmpty("modified");
        var first = fixedMod.getCompoundOrEmpty(0).getListOrEmpty("value").getListOrEmpty(0);
        assertEquals(1f / 3f, first.getFloatOr(2, 0f), 1e-6f);
        assertEquals(2f / 3f, first.getFloatOr(4, 0f), 1e-6f);
        var second = fixedMod.getCompoundOrEmpty(1).getListOrEmpty("value");
        assertEquals(1f + 1f / 3f, second.getFloatOr(2, 0f), 1e-6f);
        assertEquals(1f + 2f / 3f, second.getFloatOr(4, 0f), 1e-6f);
        var third = fixedMod.getCompoundOrEmpty(2).getCompoundOrEmpty("value").getListOrEmpty("curves").getListOrEmpty(0);
        assertEquals(1f / 3f, third.getFloatOr(2, 0f), 1e-6f);
    }

    @Test
    void instanceOverridesOfSingleSegmentValuesMarkTheirCurveOnce() {
        var target = "00000000-0000-0000-0000-000000000001";
        var modified = new ListTag();
        for (var leaf : List.of("4", "6")) {
            var drag = new CompoundTag();
            drag.putString("target", target);
            drag.put("path", pathTag("config", "startSpeed", "data", "curves", "0", leaf));
            drag.putFloat("value", 0.9f);
            modified.add(drag);
        }
        var other = new CompoundTag();
        other.putString("target", target);
        other.put("path", pathTag("config", "startSize", "data", "curves1", "2", "1"));
        other.putFloat("value", 0.5f);
        modified.add(other);
        var overrides = new CompoundTag();
        overrides.put("modified", modified);
        var project = projectWithConfig(new CompoundTag());
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").put("overrides", overrides);

        var fixedMod = apply(project).getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(0)
                .getCompoundOrEmpty("data").getCompoundOrEmpty("overrides").getListOrEmpty("modified");
        assertEquals(5, fixedMod.size(), "the values stay; one mark per curve");
        assertEquals(0.9f, fixedMod.getCompoundOrEmpty(0).getFloatOr("value", 0f), "a single value is left for the baker");
        var marks = new ArrayList<String>();
        for (int i = 3; i < 5; i++) {
            var mark = fixedMod.getCompoundOrEmpty(i);
            assertTrue(mark.getBooleanOr("value", false));
            assertEquals(target, mark.getStringOr("target", ""));
            marks.add(String.join("/", mark.getListOrEmpty("path").stream().map(tag -> tag.asString().orElse("")).toList()));
        }
        assertEquals(List.of("config/startSpeed/data/" + LegacyCurves.PATCHED_KEY,
                "config/startSize/data/" + LegacyCurves.PATCHED_KEY), marks);
    }

    @Test
    void disabledForceModuleAnimatedByTheTimelineStillGetsVelocityMode() {
        var id = java.util.UUID.randomUUID();
        var force = new CompoundTag();
        force.putBoolean("_enable", false);
        var config = new CompoundTag();
        config.put("forceOverLifetime", force);
        var project = projectWithConfig(config);
        var objData = project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").getListOrEmpty("fxObjects")
                .getCompoundOrEmpty(0).getCompoundOrEmpty("data");
        var transform = new CompoundTag();
        transform.store("id", UUIDUtil.CODEC, id);
        objData.put("transform", transform);

        var prop = new CompoundTag();
        prop.putString("type", "config");
        prop.putString("path", "forceOverLifetime.force");
        var props = new ListTag();
        props.add(prop);
        var trackData = new CompoundTag();
        trackData.store("target", UUIDUtil.CODEC, id);
        trackData.put("properties", props);
        var track = new CompoundTag();
        track.put("data", trackData);
        var tracks = new ListTag();
        tracks.add(track);
        var timeline = new CompoundTag();
        timeline.put("tracks", tracks);
        project.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData").put("timeline", timeline);

        assertEquals("Velocity", configOf(apply(project)).getCompoundOrEmpty("forceOverLifetime").getStringOr("mode", ""));

        var still = new CompoundTag();
        still.put("forceOverLifetime", force.copy());
        assertFalse(configOf(apply(projectWithConfig(still))).getCompoundOrEmpty("forceOverLifetime").contains("mode"));
    }

    private static ListTag pathTag(String... segments) {
        var list = new ListTag();
        for (var s : segments) list.add(StringTag.valueOf(s));
        return list;
    }

    /** A saved segment as a curve: ECBCurves' 8-float [p0, c0, c1, p1] layout (26.1's curve reads a ValueInput). */
    private static ExplicitCubicBezierCurve2 segmentCurve(ListTag seg) {
        return new ExplicitCubicBezierCurve2(
                new Vector2f(seg.getFloatOr(0, 0f), seg.getFloatOr(1, 0f)),
                new Vector2f(seg.getFloatOr(2, 0f), seg.getFloatOr(3, 0f)),
                new Vector2f(seg.getFloatOr(4, 0f), seg.getFloatOr(5, 0f)),
                new Vector2f(seg.getFloatOr(6, 0f), seg.getFloatOr(7, 0f)));
    }
}
