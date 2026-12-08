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

import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;

class V8ToV9Phase3FixTest {
    private static final BiFunction<Integer, Schema, Schema> SAME = Schema::new;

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

    private static CompoundTag apply(CompoundTag data, int fromVersion) {
        var fixed = fixer().update(PhotonReferences.FX_PROJECT, new Dynamic<>(NbtOps.INSTANCE, data), fromVersion, 9);
        return (CompoundTag) fixed.getValue();
    }

    private static CompoundTag project(CompoundTag... fxObjects) {
        var list = new ListTag();
        for (var o : fxObjects) list.add(o);
        var fxData = new CompoundTag();
        fxData.put("fxObjects", list);
        var fx = new CompoundTag();
        fx.put("fxData", fxData);
        var data = new CompoundTag();
        data.put("fx", fx);
        return data;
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

    private static CompoundTag objectAt(CompoundTag fixedProject, int index) {
        return fixedProject.getCompoundOrEmpty("fx").getCompoundOrEmpty("fxData")
                .getListOrEmpty("fxObjects").getCompoundOrEmpty(index).getCompoundOrEmpty("data");
    }

    private static CompoundTag renderer(String mode) {
        var renderer = new CompoundTag();
        renderer.putString("renderMode", mode);
        return renderer;
    }

    private static CompoundTag disabled() {
        var tag = new CompoundTag();
        tag.putBoolean("_enable", false);
        return tag;
    }

    private static CompoundTag modification(String target, CompoundTag value, String... path) {
        var list = new ListTag();
        for (var s : path) list.add(StringTag.valueOf(s));
        var entry = new CompoundTag();
        entry.putString("target", target);
        entry.put("path", list);
        entry.put("value", value);
        return entry;
    }

    private static CompoundTag instance(CompoundTag... modified) {
        var list = new ListTag();
        for (var m : modified) list.add(m);
        var overrides = new CompoundTag();
        overrides.put("modified", list);
        var data = new CompoundTag();
        data.putString("fx", "photon:test");
        data.put("overrides", overrides);
        return object("fx_instance", data);
    }

    private static CompoundTag modifiedAt(CompoundTag fixedProject, int object, int entry) {
        return objectAt(fixedProject, object).getCompoundOrEmpty("overrides")
                .getListOrEmpty("modified").getCompoundOrEmpty(entry);
    }

    @Test
    void everyParticleRendererKeepsTheLegacyStretchAndNoSizeCap() {
        var config = new CompoundTag();
        config.put("renderer", renderer("Billboard"));
        var fixed = configOf(apply(project(emitter(config)), 8));

        var renderer = fixed.getCompoundOrEmpty("renderer");
        assertTrue(renderer.getBooleanOr("legacyStretch", false));
        assertTrue(renderer.getFloat("maxParticleSize").isPresent());
        assertEquals(0f, renderer.getFloatOr("maxParticleSize", 0f));
        assertEquals("Billboard", renderer.getStringOr("renderMode", ""));
    }

    @Test
    void explicitValuesSurvive() {
        var renderer = renderer("Stretched");
        renderer.putBoolean("legacyStretch", false);
        renderer.putFloat("maxParticleSize", 0.25f);
        var uv = new CompoundTag();
        uv.putBoolean("_enable", true);
        uv.putBoolean("legacyChannels", false);
        var config = new CompoundTag();
        config.put("renderer", renderer);
        config.put("uvAnimation", uv);

        var fixed = configOf(apply(project(emitter(config)), 8));
        assertFalse(fixed.getCompoundOrEmpty("renderer").getBooleanOr("legacyStretch", false));
        assertEquals(0.25f, fixed.getCompoundOrEmpty("renderer").getFloatOr("maxParticleSize", 0f));
        assertFalse(fixed.getCompoundOrEmpty("uvAnimation").getBooleanOr("legacyChannels", false));
    }

    @Test
    void aDisabledSheetSavedAsEnableAloneIsStamped() {
        var config = new CompoundTag();
        config.put("renderer", renderer("Model"));
        config.put("uvAnimation", disabled());

        var uv = configOf(apply(project(emitter(config)), 8)).getCompoundOrEmpty("uvAnimation");
        assertFalse(uv.getBooleanOr("_enable", false));
        assertTrue(uv.getBooleanOr("legacyChannels", false));
    }

    @Test
    void missingModulesAreCreatedWithTheStamps() {
        var fixed = configOf(apply(project(emitter(new CompoundTag())), 8));
        assertTrue(fixed.getCompoundOrEmpty("renderer").getBooleanOr("legacyStretch", false));
        assertTrue(fixed.getCompoundOrEmpty("renderer").contains("maxParticleSize"));
        assertTrue(fixed.getCompoundOrEmpty("uvAnimation").getBooleanOr("legacyChannels", false));
        assertFalse(fixed.getCompoundOrEmpty("uvAnimation").contains("_enable"), "the module's own default stays in charge");
    }

    @Test
    void otherObjectTypesAreUntouched() {
        var config = new CompoundTag();
        config.put("renderer", renderer("Billboard"));
        var data = new CompoundTag();
        data.put("config", config);
        var before = data.copy();

        var fixed = apply(project(object("trail_emitter", data)), 8);
        assertEquals(before, objectAt(fixed, 0));
    }

    @Test
    void reachedFromOlderVersionsToo() {
        var config = new CompoundTag();
        config.put("renderer", renderer("Stretched"));
        var fixed = configOf(apply(project(emitter(config)), 7));
        assertTrue(fixed.getCompoundOrEmpty("renderer").getBooleanOr("legacyStretch", false));
        assertTrue(fixed.getCompoundOrEmpty("uvAnimation").getBooleanOr("legacyChannels", false));
    }

    @Test
    void aV9SaveIsLeftAlone() {
        var config = new CompoundTag();
        config.put("renderer", renderer("Stretched"));
        var project = project(emitter(config));
        var before = project.copy();
        assertEquals(before, apply(project, 9));
    }

    @Test
    void overridesCarryingAWholeModuleAreStamped() {
        var wholeConfig = new CompoundTag();
        wholeConfig.put("renderer", renderer("Stretched"));
        wholeConfig.put("uvAnimation", disabled());
        var wholeRenderer = renderer("Stretched");
        var wholeSheet = disabled();

        var fixed = apply(project(instance(
                modification("a", wholeConfig, "config"),
                modification("b", wholeRenderer, "config", "renderer"),
                modification("c", wholeSheet, "config", "uvAnimation"))), 8);

        var config = modifiedAt(fixed, 0, 0).getCompoundOrEmpty("value");
        assertTrue(config.getCompoundOrEmpty("renderer").getBooleanOr("legacyStretch", false));
        assertEquals(0f, config.getCompoundOrEmpty("renderer").getFloatOr("maxParticleSize", 0f));
        assertTrue(config.getCompoundOrEmpty("uvAnimation").getBooleanOr("legacyChannels", false));

        var renderer = modifiedAt(fixed, 0, 1).getCompoundOrEmpty("value");
        assertTrue(renderer.getBooleanOr("legacyStretch", false));
        assertTrue(renderer.getFloat("maxParticleSize").isPresent());

        var sheet = modifiedAt(fixed, 0, 2).getCompoundOrEmpty("value");
        assertTrue(sheet.getBooleanOr("legacyChannels", false));
        assertFalse(sheet.getBooleanOr("_enable", false));
    }

    @Test
    void leafOverridesAndRemovalsAreUntouched() {
        var leaf = new CompoundTag();
        leaf.putString("renderMode", "Stretched");
        var mode = modification("a", leaf, "config", "renderer", "renderMode");
        var enable = modification("a", new CompoundTag(), "config", "uvAnimation", "_enable");
        var removal = new CompoundTag();
        removal.putString("target", "a");
        var path = new ListTag();
        path.add(StringTag.valueOf("config"));
        path.add(StringTag.valueOf("renderer"));
        removal.put("path", path);
        removal.putBoolean("remove", true);
        var project = project(instance(mode, enable, removal));
        var before = objectAt(project, 0).copy();

        var fixed = apply(project, 8);
        assertEquals(before, objectAt(fixed, 0));
    }

    private static CompoundTag configOf(CompoundTag fixedProject) {
        return objectAt(fixedProject, 0).getCompoundOrEmpty("config");
    }
}
