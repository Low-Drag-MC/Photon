package com.lowdragmc.photon.gui.editor.bake;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.editor.resource.ResourceFileImport;
import com.lowdragmc.photon.client.vfx.cache.CacheFile;
import com.lowdragmc.photon.client.vfx.cache.CacheRecorder;
import net.minecraft.resources.ResourceLocation;

/** What to record, as it is set in {@link CacheDialog}. */
final class CacheOptions implements IConfigurable {
    @Configurable(name = "photon.vfx.cache.name", tips = "photon.vfx.cache.name.tips")
    String name = "cache";
    @Configurable(name = "photon.vfx.cache.loops", tips = "photon.vfx.cache.loops.tips")
    boolean loops = false;
    @Configurable(name = "photon.vfx.cache.start", tips = "photon.vfx.cache.start.tips")
    @ConfigNumber(range = {0, 12000}, wheel = 1)
    float start = 0;
    @Configurable(name = "photon.vfx.cache.length", tips = "photon.vfx.cache.length.tips")
    @ConfigNumber(range = {1, 12000}, wheel = 1)
    float length = 100;
    @Configurable(name = "photon.vfx.cache.rate", tips = "photon.vfx.cache.rate.tips")
    @ConfigNumber(range = {1, 120}, wheel = 5)
    float rate = 30;

    CacheRecorder.Settings settings() {
        return new CacheRecorder.Settings(start, length, rate, loops);
    }

    ResourceLocation location() {
        return ResourceLocation.fromNamespaceAndPath(ResourceFileImport.IMPORT_NAMESPACE,
                "vfx_cache/" + ResourceFileImport.sanitizeName(name) + CacheFile.SUFFIX);
    }
}
