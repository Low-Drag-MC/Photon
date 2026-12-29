package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The editor for an artist who is told what to do next while it is open: plays {@code in-N.txt} of a folder as they appear. */
@LDLRegisterClient(name = "vfx_artist2_live", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxArtist2LiveScenario implements UIScenario {
    static final String FOLDER = "photon.vfx.artist2";

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "artist").requiresWorld(true).scenarioTimeoutMs(10_800_000).defaultTimeoutMs(10_800_000)
                .skipUnless(System.getProperty(FOLDER) != null, "nobody is there to tell it what to do");
    }

    @Override
    public void define(ScenarioBuilder s) {
        VfxArtist2.editor(s);
        s.step("live", ctx -> {
            if (!live(ctx, Path.of(System.getProperty(FOLDER)))) ctx.repeat("what to do");
        }).teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    /** @return whether it is over */
    private static boolean live(TestContext ctx, Path folder) {
        int number = ctx.get("number", 1);
        var artist = ctx.<VfxArtist2>get("artist");
        try {
            if (artist == null) {
                var next = folder.resolve("in-" + number + ".txt");
                if (!Files.exists(next)) return false;
                var script = Files.readString(next);
                if (script.strip().equals("quit")) return true;
                artist = ctx.put("artist", new VfxArtist2());
                artist.add(script);
            }
            if (!artist.play(ctx)) return false;
            Files.writeString(folder.resolve("tmp-" + number), artist.said + artist.effort() + "\n");
            Files.move(folder.resolve("tmp-" + number), folder.resolve("out-" + number + ".txt"));
            ctx.put("number", number + 1);
            ctx.state().remove("artist");
            return false;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
