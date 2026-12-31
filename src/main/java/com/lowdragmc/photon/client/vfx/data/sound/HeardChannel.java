package com.lowdragmc.photon.client.vfx.data.sound;

import org.jetbrains.annotations.Nullable;

/** What {@code com.mojang.blaze3d.audio.Channel} is, with a way to look at what it plays. On the thread sounds are played on. */
public interface HeardChannel {
    int photon$source();

    /** What it was given of a stream and has not played yet, before that what it played last; null for one that has all of its sound at once. */
    @Nullable
    StreamedPcm photon$streamed();
}
