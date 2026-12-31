package com.lowdragmc.photon.uitest;

import com.lowdragmc.kilagraph.rendertype.nodes.logic.ExpressionNode;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.vfx.data.sound.SoundAnalysis;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.GetAttributeNode;
import com.lowdragmc.photon.client.vfx.graph.operator.SoundNode;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.phys.Vec3;

/** Particles that ask what is playing: tones of a known pitch and volume, too quiet for whoever sits at this computer. */
@LDLRegisterClient(name = "vfx_sound", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSoundScenario implements UIScenario {
    private static final int COUNT = SoundAnalysis.BANDS;
    private static final int TONE = 34;
    private static final List<SoundInstance> SOUNDS = new ArrayList<>();

    /** A sine that goes on until it is stopped. */
    private static final class Tone extends AbstractSoundInstance {
        private final double pitch, amplitude;
        private final int channels, rate;

        private Tone(double pitch, double amplitude, int channels, int rate) {
            super(Photon.id("uitest_tone"), SoundSource.RECORDS, SoundInstance.createUnseededRandom());
            this.pitch = pitch;
            this.amplitude = amplitude;
            this.channels = channels;
            this.rate = rate;
            attenuation = Attenuation.NONE;
        }

        private Tone at(Vec3 place) {
            x = place.x;
            y = place.y;
            z = place.z;
            attenuation = Attenuation.LINEAR;
            return this;
        }

        @Override
        public WeighedSoundEvents resolve(SoundManager manager) {
            sound = new Sound(location, ConstantFloat.of(1), ConstantFloat.of(1), 1, Sound.Type.FILE, true, false, 16);
            return new WeighedSoundEvents(location, null);
        }

        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) {
            return CompletableFuture.completedFuture(new AudioStream() {
                private long played;

                @Override
                public AudioFormat getFormat() {
                    return new AudioFormat(rate, 16, channels, true, false);
                }

                @Override
                public ByteBuffer read(int size) {
                    var data = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
                    for (int i = 0; i < size / 2 / channels; i++, played++) {
                        short sample = (short) (32767 * amplitude * Math.sin(2 * Math.PI * pitch * played / rate));
                        for (int c = 0; c < channels; c++) data.putShort(sample);
                    }
                    return data.flip();
                }

                @Override
                public void close() {
                }
            });
        }
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("nearly mute", ctx -> {
            VfxTest.glError();
            for (var source : List.of(SoundSource.MASTER, SoundSource.RECORDS)) LightTestConfig.set(ctx.mc().options.getSoundSourceOptionInstance(source), 0.05);
            // the game would play some of its own
            LightTestConfig.set(ctx.mc().options.getSoundSourceOptionInstance(SoundSource.MUSIC), 0.0);
            ctx.mc().getSoundManager().stop();
            VfxTest.play(ctx, ahead(ctx), VfxTest.emitter(VfxTest.graph("hears", graph -> hears(graph, "Jukebox and Note Blocks"))));
            VfxTest.play(ctx, ahead(ctx), VfxTest.emitter(VfxTest.graph("hears_all", graph -> hears(graph, SoundNode.ALL))));
            VfxTest.play(ctx, ahead(ctx), VfxTest.emitter(VfxTest.graph("hears_music", graph -> hears(graph, "Music"))));
        }).timeoutMs(20_000).waitUntil("they are there", ctx -> VfxTest.playing().instance() != null && VfxTest.playing().instance().alive() == COUNT).frames(10);
        double pitch = SoundAnalysis.pitchOf(TONE);
        double half = 1 - 20 * Math.log10(2) / 60, even = 3 * Math.log(pitch / 1000) / Math.log(2) / 60;
        heard(s, "a tone", ctx -> new Tone(pitch, 0.5, 1, 48_000), TONE, half, even);
        heard(s, "in stereo, at another rate", ctx -> new Tone(pitch, 0.5, 2, 22_050), TONE, half, even);
        heard(s, "half as loud", ctx -> new Tone(pitch, 0.25, 1, 44_100), TONE, 2 * half - 1, even);
        // 16 blocks is where it ends
        heard(s, "from eight blocks away", ctx -> new Tone(pitch, 0.5, 1, 48_000).at(ctx.mc().gameRenderer.getMainCamera().getPosition().add(8, 0, 0)), TONE, 2 * half - 1, even);
        heard(s, "deep", ctx -> new Tone(SoundAnalysis.pitchOf(18), 0.5, 1, 48_000), 18, half, 3 * Math.log(SoundAnalysis.pitchOf(18) / 1000) / Math.log(2) / 60);
        s.step("listening costs next to nothing", ctx -> {
            var samples = new float[SoundAnalysis.WINDOW];
            for (int i = 0; i < samples.length; i++) samples[i] = (float) Math.sin(i * 0.1);
            var result = SoundAnalysis.Result.SILENCE;
            for (int i = 0; i < 2000; i++) result = SoundAnalysis.of(samples, result, 0.01f);
            long start = System.nanoTime();
            for (int i = 0; i < 500; i++) result = SoundAnalysis.of(samples, result, 0.01f);
            double each = (System.nanoTime() - start) / 500e6;
            ctx.log("%.3f ms a frame".formatted(each));
            ctx.check("time", each < 0.5, "< 0.5 ms", each);
        });
        s.step("a note of the game's", ctx -> {
                    var note = SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_FLUTE.value(), 1, 1);
                    SOUNDS.add(note);
                    ctx.mc().getSoundManager().play(note);
                })
                .timeoutMs(5_000).waitUntil("it is heard", ctx -> loudest(1) >= 0 && values(1, 0)[loudest(1)] > 0.6)
                .step("two octaves above F sharp", ctx -> {
                    // the flute sounds an octave above the harp
                    double wanted = 739.99;
                    int band = loudest(1);
                    ctx.log("the note is loudest at %.0f Hz".formatted(SoundAnalysis.pitchOf(band)));
                    ctx.check("its pitch", Math.abs(Math.log(SoundAnalysis.pitchOf(band) / wanted) / Math.log(2)) < 0.12, wanted, SoundAnalysis.pitchOf(band));
                    ctx.check("others do not hear it", loudness(0) == 0, 0, loudness(0));
                    ctx.check("no error in OpenGL", VfxTest.glError() == 0);
                })
                .teardown("quiet", ctx -> {
                    SOUNDS.forEach(ctx.mc().getSoundManager()::stop);
                    SOUNDS.clear();
                    VfxTest.clean();
                    LightTestConfig.restore();
                });
    }

    private interface Source {
        SoundInstance of(TestContext ctx);
    }

    private static void heard(ScenarioBuilder s, String name, Source source, int band, double level, double even) {
        s.step("play " + name, ctx -> {
                    var tone = source.of(ctx);
                    SOUNDS.add(tone);
                    ctx.mc().getSoundManager().play(tone);
                })
                .timeoutMs(5_000).waitUntil(name + " is heard", ctx -> loudness(0) > 0.3)
                .ticks(6)
                .step(name, ctx -> {
                    var levels = values(0, 0);
                    int best = loudest(0);
                    ctx.log("%s: loudest is band %d at %.3f, all of it %.3f".formatted(name, best, levels[best], loudness(0)));
                    ctx.check("its pitch: " + name, Math.abs(best - band) <= (band < 20 ? 3 : 1), band, best);
                    // between two of the frequencies it measures up to 1.4 dB are lost
                    ctx.check("its level: " + name, levels[best] > level + even - 0.035 && levels[best] < level + even + 0.015, level + even, levels[best]);
                    ctx.check("loudness: " + name, Math.abs(loudness(0) - level) < 0.015, level, loudness(0));
                    ctx.check("nothing far from it: " + name, levels[(band + 32) % COUNT] < 0.4, "< 0.4", levels[(band + 32) % COUNT]);
                    ctx.check("those who hear all hear it: " + name, Math.abs(loudness(1) - level) < 0.015, level, loudness(1));
                    ctx.check("those who hear music do not: " + name, loudness(2) == 0, 0, loudness(2));
                    var wave = values(0, 1);
                    double most = 0;
                    for (double value : wave) most = Math.max(most, value);
                    double amplitude = Math.pow(10, (level - 1) * 3);
                    ctx.check("the wave: " + name, Math.abs(most - amplitude) < amplitude * 0.06, amplitude, most);
                    ctx.check("begins at zero: " + name, Math.abs(wave[0]) < amplitude * 0.2, "about 0", wave[0]);
                    ctx.mc().getSoundManager().stop(SOUNDS.removeLast());
                })
                .ticks(20).step("silent after " + name, ctx -> ctx.check("nothing left of " + name, loudness(0) == 0, 0, loudness(0)));
    }

    /** Of the emitter played as number {@code which}: what each particle got for its place in the spectrum. */
    private static double[] values(int which, int component) {
        return VfxTest.all().get(which).instance() == null ? new double[COUNT] : VfxSim.particles(VfxTest.all().get(which).instance(), 0).stream()
                .sorted((a, b) -> Double.compare(a.get("customData1", 3), b.get("customData1", 3))).mapToDouble(particle -> particle.get("customData1", component)).toArray();
    }

    private static double loudness(int which) {
        return values(which, 2)[0];
    }

    private static int loudest(int which) {
        var levels = values(which, 0);
        int best = 0;
        for (int i = 0; i < levels.length; i++) if (levels[i] > levels[best]) best = i;
        return best;
    }

    private static BlockPos ahead(TestContext ctx) {
        var look = ctx.requirePlayer().getLookAngle();
        return BlockPos.containing(ctx.requirePlayer().getEyePosition().add(new Vec3(look.x, 0, look.z).normalize().scale(4)));
    }

    private static void hears(VFXGraph graph, String kind) {
        var system = graph.system().capacity(COUNT);
        system.spawn(SpawnBurstBlock.class).input("count", (float) COUNT);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        system.start(SetAttributeBlock.Size.class).input("value", 0.05f);
        var id = graph.node(GetAttributeNode.class).option(AttributeOption.ATTRIBUTE, "particleId").option(GetAttributeNode.FROM, GetAttributeNode.PARTICLE);
        var part = graph.node(ExpressionNode.class).option(ExpressionNode.OPTION, VFXSystemBuilder.spec("id:INT", "part:FLOAT", "part = float(id) / %d.0;".formatted(COUNT - 1)));
        var sound = graph.node(SoundNode.class).option(SoundNode.KIND, kind);
        var all = graph.node(ExpressionNode.class).option(ExpressionNode.OPTION, VFXSystemBuilder.spec("level:FLOAT wave:FLOAT loudness:FLOAT part:FLOAT", "all:VEC4", "all = vec4(level, wave, loudness, part);"));
        graph.connect(id.model(), GetAttributeNode.VALUE, part.model(), "id");
        graph.connect(part.model(), "part", sound.model(), "pitch");
        graph.connect(part.model(), "part", sound.model(), "moment");
        graph.connect(sound.model(), "pitchLevel", all.model(), "level");
        graph.connect(sound.model(), "wave", all.model(), "wave");
        graph.connect(sound.model(), "loudness", all.model(), "loudness");
        graph.connect(part.model(), "part", all.model(), "part");
        var set = system.update(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "customData1");
        graph.connect(all.model(), "all", set.model(), "value");
        system.output(QuadOutputContext.class);
    }
}
