package com.lowdragmc.photon.gui.editor.resource;

import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TextureResourceTest {
    private static final HolderLookup.Provider PROVIDER = RegistryAccess.EMPTY;
    private static final ResourceLocation SPARK = ResourceLocation.parse("photon:textures/kila/spark.png");

    @Test
    void roundTrips() {
        var tag = TextureResource.INSTANCE.serializeResource(SPARK, PROVIDER);
        assertEquals("photon:textures/kila/spark.png", ((CompoundTag) tag).getString("location"));
        assertEquals(SPARK, TextureResource.INSTANCE.deserializeResource(tag, PROVIDER));
    }

    @Test
    void readsABareString() {
        assertEquals(SPARK, TextureResource.INSTANCE.deserializeResource(StringTag.valueOf(SPARK.toString()), PROVIDER));
    }

    @Test
    void unreadableIsTheMissingTexture() {
        var missing = MissingTextureAtlasSprite.getLocation();
        assertEquals(missing, TextureResource.INSTANCE.deserializeResource(new CompoundTag(), PROVIDER));
        assertEquals(missing, TextureResource.INSTANCE.deserializeResource(IntTag.valueOf(3), PROVIDER));
        assertEquals(missing, TextureResource.INSTANCE.deserializeResource(StringTag.valueOf(""), PROVIDER));
        var bad = new CompoundTag();
        bad.putString("location", "Not A Location");
        assertEquals(missing, TextureResource.INSTANCE.deserializeResource(bad, PROVIDER));
    }

    @Test
    void importsPngsAndItsOwnFiles(@TempDir Path dir) throws IOException {
        assertTrue(TextureResource.INSTANCE.canImportFile(touch(dir, "Fire Ball.PNG")));
        assertTrue(TextureResource.INSTANCE.canImportFile(touch(dir, "kept" + TextureResource.INSTANCE.getFileExtension())));
        assertFalse(TextureResource.INSTANCE.canImportFile(touch(dir, "photo.jpg")));
        assertFalse(TextureResource.INSTANCE.canImportFile(touch(dir, "gui" + ".texture.nbt")));
        assertFalse(TextureResource.INSTANCE.canImportFile(dir.toFile()));
    }

    @Test
    void doesNotShareFilesWithLdlibTextures() {
        assertEquals(".fx_texture.nbt", TextureResource.INSTANCE.getFileExtension());
        assertFalse(("a" + TextureResource.INSTANCE.getFileExtension()).endsWith(".texture.nbt"));
    }

    private static File touch(Path dir, String name) throws IOException {
        return Files.createFile(dir.resolve(name)).toFile();
    }
}
