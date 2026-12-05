package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.lowdragmc.lowdraglib2.registry.AutoRegistry;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveWrap;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.DataFixerBuilder;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;

class V9ToV10CurveEnvelopeFixTest {
    private static final BiFunction<Integer, Schema, Schema> SAME = Schema::new;

    @BeforeAll
    static void initNumberFunctionRegistry() {
        if (PhotonRegistries.NUMBER_FUNCTIONS == null) {
            PhotonRegistries.NUMBER_FUNCTIONS = AutoRegistry.LDLibRegisterClient.create(
                    ResourceLocation.fromNamespaceAndPath("photon", "number_function"),
                    NumberFunction.class, AutoRegistry::noArgsCreator);
        }
    }

    private static DataFixer fixer() {
        var builder = new DataFixerBuilder(10);
        builder.addSchema(1, PhotonSchemas.V1::new);
        for (int v = 2; v <= 9; v++) builder.addSchema(v, SAME);
        var schema10 = builder.addSchema(10, SAME);
        builder.addFixer(new V9ToV10CurveEnvelopeFix(schema10));
        return builder.build().fixer();
    }

    private static CompoundTag apply(CompoundTag data, int fromVersion) {
        var fixed = fixer().update(PhotonReferences.FX_PROJECT, new Dynamic<>(NbtOps.INSTANCE, data), fromVersion, 10);
        return (CompoundTag) fixed.getValue();
    }

    private static CompoundTag project(CompoundTag fxData) {
        var fx = new CompoundTag();
        fx.put("fxData", fxData);
        var data = new CompoundTag();
        data.put("fx", fx);
        return data;
    }

    private static CompoundTag fxData(CompoundTag... objects) {
        var list = new ListTag();
        for (var o : objects) list.add(o);
        var fxData = new CompoundTag();
        fxData.put("fxObjects", list);
        return fxData;
    }

    private static CompoundTag object(String type, CompoundTag data) {
        var o = new CompoundTag();
        o.putString("type", type);
        o.put("data", data);
        return o;
    }

    private static CompoundTag emitter(CompoundTag config) {
        var data = new CompoundTag();
        data.put("config", config);
        return object("particle_emitter", data);
    }

    private static ListTag segments(float y0, float y1) {
        var seg = new ListTag();
        for (float v : new float[]{0, y0, 1f / 3f, y0, 2f / 3f, y1, 1, y1}) seg.add(FloatTag.valueOf(v));
        var list = new ListTag();
        list.add(seg);
        return list;
    }

    private static CompoundTag randomCurveData() {
        var data = new CompoundTag();
        data.putFloat("min", 0);
        data.putFloat("max", 1);
        data.putFloat("lower", 0);
        data.putFloat("upper", 1);
        data.put("curves0", segments(0, 1));
        data.put("curves1", segments(1, 0));
        data.putString("xAxis", "lifetime");
        data.putString("yAxis", "size");
        data.putBoolean("lockControlPoint", true);
        return data;
    }

    private static CompoundTag randomCurveFn() {
        var fn = new CompoundTag();
        fn.putString("type", "random_curve");
        fn.put("data", randomCurveData());
        return fn;
    }

    private static CompoundTag curveFn() {
        var data = new CompoundTag();
        data.putFloat("min", 0);
        data.putFloat("max", 1);
        data.putFloat("lower", 0);
        data.putFloat("upper", 1);
        data.put("curves", segments(0, 1));
        var fn = new CompoundTag();
        fn.putString("type", "curve");
        fn.put("data", data);
        return fn;
    }

    private static CompoundTag randomConstantFn() {
        var data = new CompoundTag();
        data.putFloat("a", 1);
        data.putFloat("b", 2);
        var fn = new CompoundTag();
        fn.putString("type", "random_constant");
        fn.put("data", data);
        return fn;
    }

    private static CompoundTag function3(CompoundTag x, CompoundTag y, CompoundTag z) {
        var tag = new CompoundTag();
        tag.put("x", x);
        tag.put("y", y);
        tag.put("z", z);
        return tag;
    }

    private static CompoundTag modification(String target, Tag value, String... path) {
        var list = new ListTag();
        for (var s : path) list.add(StringTag.valueOf(s));
        var entry = new CompoundTag();
        entry.putString("target", target);
        entry.put("path", list);
        entry.put("value", value);
        return entry;
    }

    private static CompoundTag objects(CompoundTag fixed, int index) {
        return fixed.getCompound("fx").getCompound("fxData").getList("fxObjects", Tag.TAG_COMPOUND).getCompound(index);
    }

    private static CompoundTag config(CompoundTag fixed, int index) {
        return objects(fixed, index).getCompound("data").getCompound("config");
    }

    private static void assertEnvelope(CompoundTag randomCurveData, String where) {
        assertTrue(randomCurveData.contains("envelope", Tag.TAG_BYTE), where + " carries no envelope stamp");
        assertTrue(randomCurveData.getBoolean("envelope"), where + " should keep the old band");
    }

    @Test
    void stampsRandomCurvesAtEveryDepth() {
        var config = new CompoundTag();
        config.put("startSize", randomCurveFn());
        var velocity = new CompoundTag();
        velocity.putBoolean("_enable", true);
        velocity.put("linear", function3(randomCurveFn(), curveFn(), randomConstantFn()));
        config.put("velocityOverLifetime", velocity);
        var renderer = new CompoundTag();
        var customData = new ListTag();
        var channel = new CompoundTag();
        channel.put("x", randomCurveFn());
        customData.add(channel);
        renderer.put("customData", customData);
        config.put("renderer", renderer);

        var fixed = apply(project(fxData(emitter(config))), 9);
        var c = config(fixed, 0);
        assertEnvelope(c.getCompound("startSize").getCompound("data"), "config.startSize");
        assertEnvelope(c.getCompound("velocityOverLifetime").getCompound("linear").getCompound("x").getCompound("data"),
                "velocityOverLifetime.linear.x");
        assertEnvelope(c.getCompound("renderer").getList("customData", Tag.TAG_COMPOUND).getCompound(0)
                .getCompound("x").getCompound("data"), "renderer.customData[0].x");
    }

    @Test
    void leavesEverythingElseAsItWas() {
        var config = new CompoundTag();
        config.put("startSize", curveFn());
        config.put("startSpeed", randomConstantFn());
        var gradient = new CompoundTag();
        gradient.put("curves0", segments(0, 1));
        gradient.put("curves1", segments(1, 0));
        // no lower/upper/min/max: not a curve's data
        config.put("notACurve", gradient);
        var before = project(fxData(emitter(config)));
        var fixed = apply(before.copy(), 9);
        assertEquals(before, fixed);
        assertFalse(config(fixed, 0).getCompound("startSize").getCompound("data").contains("envelope"));
    }

    @Test
    void leavesAnExistingStampAlone() {
        var data = randomCurveData();
        data.putBoolean("envelope", false);
        var fn = new CompoundTag();
        fn.putString("type", "random_curve");
        fn.put("data", data);
        var config = new CompoundTag();
        config.put("startSize", fn);
        var fixed = apply(project(fxData(emitter(config))), 9);
        assertFalse(config(fixed, 0).getCompound("startSize").getCompound("data").getBoolean("envelope"));
    }

    @Test
    void stampsAModuleSwitchedOffThatKeepsItsValues() {
        // rotation over lifetime saves its values while off (skipDisableSerialize = false)
        var rotation = new CompoundTag();
        rotation.putBoolean("_enable", false);
        rotation.put("roll", randomCurveFn());
        // a module that saves nothing while off holds no curve to stamp
        var trails = new CompoundTag();
        trails.putBoolean("_enable", false);
        var config = new CompoundTag();
        config.put("rotationOverLifetime", rotation);
        config.put("trails", trails);
        var fixed = apply(project(fxData(emitter(config))), 9);
        var c = config(fixed, 0);
        assertEnvelope(c.getCompound("rotationOverLifetime").getCompound("roll").getCompound("data"),
                "disabled rotationOverLifetime.roll");
        assertEquals(trails, c.getCompound("trails"));
    }

    @Test
    void stampsWholeValueInstanceOverridesOnly() {
        var target = "00000000-0000-0000-0000-000000000001";
        var module = new CompoundTag();
        module.putBoolean("_enable", true);
        module.put("size", function3(randomCurveFn(), randomCurveFn(), randomCurveFn()));
        var modified = new ListTag();
        modified.add(modification(target, randomCurveFn(), "config", "startSize"));
        modified.add(modification(target, randomCurveData(), "config", "startRotation", "data"));
        modified.add(modification(target, module, "config", "sizeOverLifetime"));
        modified.add(modification(target, FloatTag.valueOf(0.5f), "config", "startLifetime", "data", "lower"));
        modified.add(modification(target, segments(0.2f, 0.8f), "config", "startLifetime", "data", "curves0"));
        modified.add(modification(target, ByteTag.valueOf(true), "config", "startLifetime", "data", LegacyCurves.PATCHED_KEY));
        var overrides = new CompoundTag();
        overrides.put("modified", modified);
        var instanceData = new CompoundTag();
        instanceData.putString("fx", "photon:source");
        instanceData.put("overrides", overrides);

        var fixed = apply(project(fxData(object("fx_instance", instanceData))), 9);
        var entries = objects(fixed, 0).getCompound("data").getCompound("overrides").getList("modified", Tag.TAG_COMPOUND);
        assertEquals(6, entries.size());
        assertEnvelope(entries.getCompound(0).getCompound("value").getCompound("data"), "override of a whole function");
        assertEnvelope(entries.getCompound(1).getCompound("value"), "override of a whole curve data");
        var size = entries.getCompound(2).getCompound("value").getCompound("size");
        for (var axis : new String[]{"x", "y", "z"}) {
            assertEnvelope(size.getCompound(axis).getCompound("data"), "override of a whole module, " + axis);
        }
        // single values inside a random curve take the source's stamp
        assertEquals(modified.getCompound(3), entries.getCompound(3));
        assertEquals(modified.getCompound(4), entries.getCompound(4));
        assertEquals(modified.getCompound(5), entries.getCompound(5));
    }

    @Test
    void stampsRandomCurvesInTheTimeline() {
        var key = new CompoundTag();
        key.put("value", randomCurveFn());
        var keys = new ListTag();
        keys.add(key);
        var clip = new CompoundTag();
        clip.put("keys", keys);
        var clips = new ListTag();
        clips.add(clip);
        var track = new CompoundTag();
        track.put("clips", clips);
        var tracks = new ListTag();
        tracks.add(track);
        var timeline = new CompoundTag();
        timeline.put("tracks", tracks);
        var data = fxData();
        data.put("timeline", timeline);

        var fixed = apply(project(data), 9);
        var value = fixed.getCompound("fx").getCompound("fxData").getCompound("timeline").getList("tracks", Tag.TAG_COMPOUND)
                .getCompound(0).getList("clips", Tag.TAG_COMPOUND).getCompound(0).getList("keys", Tag.TAG_COMPOUND)
                .getCompound(0).getCompound("value");
        assertEnvelope(value.getCompound("data"), "timeline key");
    }

    @Test
    void stampsCurveClipsHeldInNestedLists() {
        // a config property's curve clips: one list of clips per channel
        var clip = new CompoundTag();
        clip.putDouble("start", 0);
        clip.putDouble("duration", 20);
        clip.put("curve", randomCurveFn());
        var clips = new ListTag();
        clips.add(clip);
        var channels = new ListTag();
        channels.add(clips);
        var property = new CompoundTag();
        property.put("curveClips", channels);
        var properties = new ListTag();
        properties.add(property);
        var track = new CompoundTag();
        track.put("properties", properties);
        var tracks = new ListTag();
        tracks.add(track);
        var timeline = new CompoundTag();
        timeline.put("tracks", tracks);
        var data = fxData();
        data.put("timeline", timeline);

        var fixed = apply(project(data), 9);
        var curve = fixed.getCompound("fx").getCompound("fxData").getCompound("timeline").getList("tracks", Tag.TAG_COMPOUND)
                .getCompound(0).getList("properties", Tag.TAG_COMPOUND).getCompound(0).getList("curveClips", Tag.TAG_LIST)
                .getList(0).getCompound(0).getCompound("curve");
        assertEnvelope(curve.getCompound("data"), "a curve clip");
    }

    @Test
    void stampsFromEveryOlderVersionAndOnlyOnce() {
        var config = new CompoundTag();
        config.put("startSize", randomCurveFn());
        for (int version : new int[]{1, 5, 9}) {
            var once = apply(project(fxData(emitter(config.copy()))), version);
            assertEnvelope(config(once, 0).getCompound("startSize").getCompound("data"), "from V" + version);
            assertEquals(once, apply(once.copy(), 9), "a second pass from V" + version);
        }
    }

    @Test
    void addsTheStampAndNothingElse() {
        var config = new CompoundTag();
        config.put("startSize", randomCurveFn());
        config.put("startSpeed", curveFn());
        var rotation = new CompoundTag();
        rotation.putBoolean("_enable", false);
        rotation.put("roll", randomCurveFn());
        config.put("rotationOverLifetime", rotation);
        config.putIntArray("seedWords", new int[]{1, 2, 3});
        var pending = new ListTag();
        pending.add(modification("00000000-0000-0000-0000-000000000002", StringTag.valueOf("Legacy"), "config", "gravityMode"));
        var data = fxData(emitter(config));
        data.put("legacyPlacedStamps", pending);
        var before = project(data);

        var fixed = apply(before.copy(), 9);
        assertNotEquals(before, fixed);
        assertEquals(before, withoutEnvelope(fixed.copy()));
        assertEquals(pending, fixed.getCompound("fx").getCompound("fxData").getList("legacyPlacedStamps", Tag.TAG_COMPOUND));
    }

    /** A random curve exactly as V9 saved it, through the fix and into the real class: every sample as before. */
    @Test
    void aV9RandomCurveSamplesAsItDid() {
        var config = new CompoundTag();
        config.put("startSize", randomCurveFn());
        var fixed = apply(project(fxData(emitter(config))), 9);
        var data = config(fixed, 0).getCompound("startSize").getCompound("data");
        var curves0 = new ECBCurves();
        curves0.deserializeNBT(RegistryAccess.EMPTY, data.getList("curves0", Tag.TAG_LIST));
        var curves1 = new ECBCurves();
        curves1.deserializeNBT(RegistryAccess.EMPTY, data.getList("curves1", Tag.TAG_LIST));
        var curve = new RandomCurve(data.getFloat("min"), data.getFloat("max"), data.getFloat("lower"), data.getFloat("upper"),
                data.getString("xAxis"), data.getString("yAxis"), curves0, curves1);
        curve.setEnvelope(data.getBoolean(LegacyCurves.ENVELOPE_KEY));
        assertTrue(curve.isEnvelope());
        assertEquals(CurveWrap.Clamp, curve.getPreWrap());
        assertEquals(CurveWrap.Clamp, curve.getPostWrap());
        for (float t = -0.25f; t <= 1.25f; t += 0.01f) {
            var a = curve.getCurves0().getCurveY(t);
            var b = curve.getCurves1().getCurveY(t);
            for (float r : new float[]{0f, 0.2f, 0.5f, 0.8f, 1f}) {
                // RandomCurve.get before V10 (843911e)
                var randomY = a == b ? a : (Math.min(a, b) + r * Math.abs(a - b));
                float before = curve.getLower() + (curve.getUpper() - curve.getLower()) * randomY;
                assertEquals(0, Float.compare(before, curve.get(t, () -> r)), "t = " + t + ", r = " + r);
            }
        }
    }

    private static CompoundTag withoutEnvelope(CompoundTag tag) {
        tag.remove("envelope");
        for (var key : tag.getAllKeys()) {
            var child = tag.get(key);
            if (child instanceof CompoundTag compound) {
                withoutEnvelope(compound);
            } else if (child instanceof ListTag list) {
                for (var element : list) {
                    if (element instanceof CompoundTag compound) withoutEnvelope(compound);
                }
            }
        }
        return tag;
    }

    @Test
    void aV10SaveIsNotTouched() {
        var config = new CompoundTag();
        config.put("startSize", randomCurveFn());
        var before = project(fxData(emitter(config)));
        assertEquals(before, apply(before.copy(), 10));
    }
}
