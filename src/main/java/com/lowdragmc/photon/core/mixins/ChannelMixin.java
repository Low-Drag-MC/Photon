package com.lowdragmc.photon.core.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.lowdragmc.photon.client.vfx.data.sound.HeardChannel;
import com.lowdragmc.photon.client.vfx.data.sound.Pcm;
import com.lowdragmc.photon.client.vfx.data.sound.StreamedPcm;
import com.mojang.blaze3d.audio.Channel;
import java.nio.ByteBuffer;
import net.minecraft.client.sounds.AudioStream;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps the pieces of a stream for as long as they are played. */
@Mixin(Channel.class)
public abstract class ChannelMixin implements HeardChannel {
    @Shadow
    @Final
    private int source;
    @Shadow
    @Nullable
    private AudioStream stream;
    @Unique
    @Nullable
    private StreamedPcm photon$streamed;

    @ModifyExpressionValue(method = "pumpBuffers", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/AudioStream;read(I)Ljava/nio/ByteBuffer;"), require = 0)
    private ByteBuffer photon$keep(ByteBuffer data) {
        if (data != null && stream != null) {
            if (photon$streamed == null) photon$streamed = new StreamedPcm();
            photon$streamed.add(Pcm.of(data, stream.getFormat()));
        }
        return data;
    }

    @Inject(method = "removeProcessedBuffers", at = @At("RETURN"), require = 0)
    private void photon$forget(CallbackInfoReturnable<Integer> cir) {
        if (photon$streamed != null) photon$streamed.remove(cir.getReturnValue());
    }

    @Override
    public int photon$source() {
        return source;
    }

    @Override
    @Nullable
    public StreamedPcm photon$streamed() {
        return photon$streamed;
    }
}
