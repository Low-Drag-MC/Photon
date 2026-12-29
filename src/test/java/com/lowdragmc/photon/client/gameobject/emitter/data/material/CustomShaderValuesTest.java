package com.lowdragmc.photon.client.gameobject.emitter.data.material;

import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderValues.Declared;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CustomShaderValuesTest {
    private static final List<Declared> UNIFORMS = List.of(
            new Declared("Tint", new float[]{1, 2, 3, 4}),
            new Declared("Mode", new int[]{7}),
            new Declared("HDRGlow", new float[]{0, 0, 0, 1}));

    private static CustomShaderValues declared(CompoundTag saved) {
        var values = new CustomShaderValues();
        values.load(saved);
        values.declare(UNIFORMS, List.of("Tex"), Map.of());
        return values;
    }

    private static CompoundTag saved(String name, float... floats) {
        var list = new ListTag();
        for (var f : floats) list.add(FloatTag.valueOf(f));
        var uniforms = new CompoundTag();
        uniforms.put(name, list);
        var tag = new CompoundTag();
        tag.put("uniforms", uniforms);
        return tag;
    }

    @Test
    void whatWasSavedIsKeptUntilTheShaderIsKnown() {
        var tag = saved("Whatever", 1, 2);
        var values = new CustomShaderValues();
        values.load(tag);
        assertEquals(tag, values.save());
    }

    @Test
    void savedValuesGoOverTheDefaults() {
        var values = declared(saved("Tint", 5, 6, 7, 8));
        assertArrayEquals(new float[]{5, 6, 7, 8}, values.floats("Tint", 4));
        assertArrayEquals(new int[]{7}, values.ints("Mode", 1));
    }

    @Test
    void materialsOfOneShaderDoNotShareValues() {
        var a = declared(new CompoundTag());
        var b = declared(new CompoundTag());
        a.setFloats("Tint", 9, 9, 9, 9);
        a.setInts("Mode", 1);
        assertArrayEquals(new float[]{1, 2, 3, 4}, b.floats("Tint", 4));
        assertArrayEquals(new int[]{7}, b.ints("Mode", 1));
        assertArrayEquals(new float[]{1, 2, 3, 4}, (float[]) UNIFORMS.getFirst().value());
    }

    @Test
    void savingAndLoadingGivesTheSame() {
        var values = declared(new CompoundTag());
        values.setFloats("Tint", 5, 6, 7, 8);
        values.setInts("Mode", 3);
        var tag = values.save();
        var samplers = new CompoundTag();
        var texture = new CompoundTag();
        texture.putString("type", "texture");
        texture.putString("resource", "photon:textures/a.png");
        samplers.put("Tex", texture);
        tag.put("samplers", samplers);
        assertEquals(tag, declared(tag).save());
        assertEquals("photon:textures/a.png", declared(tag).textureLocations().getFirst().toString());
    }

    @Test
    void anHdrColorFromBeforeTheyWereSavedKeepsItsIntensity() {
        var values = declared(saved("HDRGlow", 0.5f, 0.25f, 1, 3));
        assertArrayEquals(new float[]{1.5f, 0.75f, 3, 1}, values.floats("HDRGlow", 4));
        assertEquals(3, values.hdr("HDRGlow").getIntensity());
        assertArrayEquals(new float[]{1.5f, 0.75f, 3, 1}, declared(values.save()).floats("HDRGlow", 4));
    }

    @Test
    void aCurrentSaveWithoutHdrColorsIsNotMigrated() {
        var tag = saved("HDRGlow", 0.5f, 0.25f, 1, 3);
        tag.put("hdrUniforms", new CompoundTag());
        assertArrayEquals(new float[]{0.5f, 0.25f, 1, 3}, declared(tag).floats("HDRGlow", 4));
    }

    @Test
    void valuesOfAnotherShapeAreIgnored() {
        assertArrayEquals(new float[]{1, 2, 3, 4}, declared(saved("Tint", 5, 6)).floats("Tint", 4));
        assertArrayEquals(new int[]{7}, declared(saved("Mode", 5)).ints("Mode", 1));
        var tag = new CompoundTag();
        var uniforms = new CompoundTag();
        uniforms.put("Tint", new IntArrayTag(new int[]{1, 1, 1, 1}));
        uniforms.put("Mode", new IntArrayTag(new int[]{1, 1}));
        tag.put("uniforms", uniforms);
        var values = declared(tag);
        assertArrayEquals(new float[]{1, 2, 3, 4}, values.floats("Tint", 4));
        assertArrayEquals(new int[]{7}, values.ints("Mode", 1));
        values.setFloats("Mode", 1);
        values.setHDR("Mode", values.hdr("HDRGlow"));
        assertArrayEquals(new int[]{7}, values.ints("Mode", 1));
        assertArrayEquals(new float[3], values.floats("Tint", 3));
    }

    @Test
    void anEditedShaderKeepsTheValuesItStillDeclares() {
        var values = declared(new CompoundTag());
        values.setFloats("Tint", 5, 6, 7, 8);
        values.declare(List.of(new Declared("Tint", new float[4]), new Declared("Added", new float[]{2})), List.of(), Map.of());
        assertArrayEquals(new float[]{5, 6, 7, 8}, values.floats("Tint", 4));
        assertArrayEquals(new float[]{2}, values.floats("Added", 1));
        assertFalse(values.save().getCompound("uniforms").contains("Mode"));
    }

    @Test
    void resettingForgetsEverything() {
        var values = declared(saved("Tint", 5, 6, 7, 8));
        values.reset();
        assertTrue(values.save().isEmpty());
        values.declare(UNIFORMS, List.of("Tex"), Map.of());
        assertArrayEquals(new float[]{1, 2, 3, 4}, values.floats("Tint", 4));
    }
}
