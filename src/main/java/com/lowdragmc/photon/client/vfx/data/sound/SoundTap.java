package com.lowdragmc.photon.client.vfx.data.sound;

import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.vfx.data.sound.SoundAnalysis.Result;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.core.mixins.accessor.SoundEngineAccessor;
import com.mojang.blaze3d.audio.Channel;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

/**
 * What the game plays, as it is heard where the camera is, whatever the player's volume settings are. OpenAL does not
 * say what it puts out, so this mixes the same sounds once more from where they are at. Nothing is done while nobody asks.
 */
public final class SoundTap {
    private static final int KEPT_BYTES = 32 << 20;
    private static final int FORGET_AFTER = 120;
    private static final float QUIET = 1e-3f;

    private record Playing(SoundInstance sound, Channel channel) {
    }

    private static final class Heard {
        private volatile Result now = Result.SILENCE;
        private volatile int wanted;
        private long at = System.nanoTime();
    }

    /** By what kind of sounds, empty for all of them. */
    private static final Map<Optional<SoundSource>, Heard> HEARD = new ConcurrentHashMap<>();
    private static volatile @Nullable SoundEngine engine;
    private static int askedFrame = -1;
    private static volatile long busySince;

    // only on the thread sounds are played on
    private static final List<Playing> PLAYING = new ArrayList<>();
    private static final Map<ResourceLocation, CompletableFuture<Optional<Pcm>>> DECODED = new LinkedHashMap<>(16, 0.75f, true);

    private SoundTap() {
    }

    /** On the thread sounds are played on. */
    public static void onPlay(SoundEngine from, SoundInstance sound, Channel channel) {
        engine = from;
        PLAYING.removeIf(playing -> playing.channel.stopped());
        PLAYING.add(new Playing(sound, channel));
    }

    /** The sounds may have become others. */
    public static void onReload() {
        run(() -> {
            PLAYING.clear();
            DECODED.clear();
        });
    }

    /** As it was a moment ago, and asks for what is new. On the render thread. */
    public static Result hear(@Nullable SoundSource kind) {
        var heard = HEARD.computeIfAbsent(Optional.ofNullable(kind), k -> new Heard());
        heard.wanted = VFXScheduler.frames();
        if (askedFrame != heard.wanted) {
            askedFrame = heard.wanted;
            ask(heard.wanted);
        }
        return heard.now;
    }

    private static void ask(int frame) {
        long now = System.nanoTime();
        // the sound engine drops what it has to do when it starts anew
        if (busySince != 0 && now - busySince < 1_000_000_000L) return;
        busySince = now;
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (!run(() -> {
            try {
                listen(eye, frame);
            } catch (RuntimeException e) {
                Photon.LOGGER.error("Could not listen to the sounds", e);
            } finally {
                busySince = 0;
            }
        })) busySince = 0;
    }

    private static boolean run(Runnable job) {
        var playing = engine;
        if (playing == null) return false;
        ((SoundEngineAccessor) playing).getChannelAccess().executeOnChannels(channels -> job.run());
        return true;
    }

    private static void listen(Vec3 eye, int frame) {
        PLAYING.removeIf(playing -> playing.channel.stopped());
        HEARD.values().removeIf(heard -> frame - heard.wanted > FORGET_AFTER);
        var mixes = new LinkedHashMap<Optional<SoundSource>, float[]>();
        for (var kind : HEARD.keySet()) mixes.put(kind, new float[SoundAnalysis.WINDOW]);
        for (var playing : PLAYING) {
            var all = mixes.get(Optional.<SoundSource>empty());
            var some = mixes.get(Optional.of(playing.sound.getSource()));
            if (all == null && some == null || !playing.channel.playing()) continue;
            float gain = gain(playing.sound, eye);
            if (gain < QUIET) continue;
            var samples = samples(playing);
            if (samples == null) continue;
            for (int i = 0; i < samples.length; i++) {
                if (all != null) all[i] += samples[i] * gain;
                if (some != null) some[i] += samples[i] * gain;
            }
        }
        long now = System.nanoTime();
        mixes.forEach((kind, mix) -> {
            var heard = HEARD.get(kind);
            if (heard == null) return;
            heard.now = SoundAnalysis.of(mix, heard.now, Math.min(1, (now - heard.at) / 1e9f));
            heard.at = now;
        });
    }

    private static float gain(SoundInstance sound, Vec3 eye) {
        float volume = sound.getVolume();
        float gain = Mth.clamp(volume, 0, 1);
        if (sound.getAttenuation() != SoundInstance.Attenuation.LINEAR) return gain;
        var at = new Vec3(sound.getX(), sound.getY(), sound.getZ());
        double distance = sound.isRelative() ? at.length() : at.distanceTo(eye);
        return gain * (float) Mth.clamp(1 - distance / (Math.max(volume, 1) * sound.getSound().getAttenuationDistance()), 0, 1);
    }

    /** The last it has played, at the rate the analysis wants it. Null while it is not known yet. */
    @Nullable
    private static float[] samples(Playing playing) {
        var channel = (HeardChannel) playing.channel;
        var streamed = channel.photon$streamed();
        var whole = streamed == null ? decoded(playing.sound.getSound().getPath()) : null;
        float rate = streamed != null ? streamed.rate() : whole != null ? whole.rate() : 0;
        float step = rate * AL10.alGetSourcef(channel.photon$source(), AL10.AL_PITCH) / SoundAnalysis.RATE;
        if (!(step > 0 && step < 16)) return null;
        int offset = AL10.alGetSourcei(channel.photon$source(), AL11.AL_SAMPLE_OFFSET);
        var raw = new float[(int) ((SoundAnalysis.WINDOW - 1) * step) + 3];
        int first = offset - raw.length + 1;
        if (streamed != null) {
            streamed.read(first, raw);
        } else {
            boolean loops = AL10.alGetSourcei(channel.photon$source(), AL10.AL_LOOPING) != 0;
            int length = whole.length();
            for (int i = 0; i < raw.length; i++) {
                int at = loops && length > 0 ? Math.floorMod(first + i, length) : first + i;
                raw[i] = at >= 0 && at < length ? whole.at(at) : 0;
            }
        }
        var samples = new float[SoundAnalysis.WINDOW];
        for (int i = 0; i < samples.length; i++) {
            float at = raw.length - 1 - (samples.length - 1 - i) * step;
            int below = Math.min((int) at, raw.length - 2);
            samples[i] = Mth.lerp(at - below, raw[below], raw[below + 1]);
        }
        return samples;
    }

    /** The game gives it to OpenAL and keeps nothing. */
    @Nullable
    private static Pcm decoded(ResourceLocation path) {
        var decoded = DECODED.get(path);
        if (decoded == null) {
            long bytes = 0;
            for (var each : DECODED.values()) bytes += each.getNow(Optional.empty()).map(pcm -> pcm.data().capacity()).orElse(0);
            for (Iterator<CompletableFuture<Optional<Pcm>>> oldest = DECODED.values().iterator(); bytes > KEPT_BYTES && oldest.hasNext(); ) {
                bytes -= oldest.next().getNow(Optional.empty()).map(pcm -> pcm.data().capacity()).orElse(0);
                oldest.remove();
            }
            decoded = CompletableFuture.supplyAsync(() -> {
                try (var stream = new JOrbisAudioStream(Minecraft.getInstance().getResourceManager().open(path))) {
                    return Optional.of(Pcm.of(stream.readAll(), stream.getFormat()));
                } catch (Exception e) {
                    Photon.LOGGER.warn("Could not read the sound {}: {}", path, e.toString());
                    return Optional.empty();
                }
            }, Util.nonCriticalIoPool());
            DECODED.put(path, decoded);
        }
        return decoded.getNow(Optional.empty()).orElse(null);
    }
}
