package com.lowdragmc.photon.core.mixins;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.packs.FilePackResources;
import org.spongepowered.asm.mixin.Mixin;

import java.util.zip.ZipFile;

/**
 * Serializes vanilla's lazy, unlocked zip (re)open: after {@code FXPacks.release} two threads could both reopen a
 * pack, and the losing handle stays open until a GC, keeping the file locked on Windows.
 */
@Mixin(FilePackResources.SharedZipFileAccess.class)
public abstract class SharedZipFileAccessMixin {

    @WrapMethod(method = "getOrCreateZipFile")
    private ZipFile photon$openOnce(Operation<ZipFile> original) {
        synchronized (this) {
            return original.call();
        }
    }

    @WrapMethod(method = "close")
    private void photon$closeLocked(Operation<Void> original) {
        synchronized (this) {
            original.call();
        }
    }
}
