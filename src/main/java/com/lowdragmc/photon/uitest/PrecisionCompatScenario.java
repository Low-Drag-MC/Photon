package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Every effect plays near the world origin exactly as it did before the far-coordinate work: the first run writes a
 * baseline of everything drawn under {@code runs/photon_precision/baseline}, every later run must match it
 * bit for bit at sites A..C (within 4096 blocks of the origin, where an effect's origin is zero). Site D is past that:
 * its effects simulate around an origin of their own, so their floats round differently (more finely) than before,
 * and how far that moves them is reported only.
 */
@LDLRegisterClient(name = "precision_compat", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class PrecisionCompatScenario implements UIScenario {
    static final List<PrecisionHarness.Site> SITES = List.of(
            new PrecisionHarness.Site("A", 5.31, 64, 3.17),
            new PrecisionHarness.Site("B", -37.62, 70, -81.43),
            new PrecisionHarness.Site("C", 1987.23, 64, -1543.91),
            new PrecisionHarness.Site("D", 3000.41, 64, -5000.73));

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "precision").requiresWorld(true).scenarioTimeoutMs(3_600_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        PrecisionHarness.warmUp(s);
        for (var site : SITES) {
            s.step("site " + site.name(), ctx -> runSite(ctx, site, false));
        }
        s.step("site A, double placement", ctx -> {
            if (PrecisionHarness.SET_WORLD_POSITION == null) {
                ctx.log("no setWorldPosition yet, skipped");
                return;
            }
            runSite(ctx, SITES.get(0), true);
        });
    }

    private static void runSite(TestContext ctx, PrecisionHarness.Site site, boolean precise) {
        var root = root();
        // once the baselines are taken from the code before a change, nothing may add to them
        boolean frozen = Files.exists(root.resolve("baseline").resolve("FROZEN"));
        var cases = PrecisionHarness.corpus();
        boolean reportOnly = site.name().equals("D");
        double tolerance = 0;
        int written = 0, same = 0;
        long start = System.nanoTime();
        for (var c : cases) {
            var file = safe(c.name()) + ".bin";
            var first = PrecisionHarness.play(c, site, precise);
            var second = PrecisionHarness.play(c, site, precise);
            var repeat = PrecisionHarness.compare(first.frames(), second.frames(), 0);
            ctx.check(site.name() + " " + c.name() + " plays the same twice in a run", repeat == null, "identical", repeat);
            var bytes = PrecisionHarness.encode(first.frames());
            var baseline = root.resolve("baseline").resolve(site.name()).resolve(file);
            if (Files.isRegularFile(baseline)) {
                var diff = PrecisionHarness.compareStored(read(baseline), first.frames(), tolerance);
                if (diff == null) {
                    same++;
                } else {
                    write(root.resolve("current").resolve(site.name() + (precise ? "-precise" : ""))
                            .resolve(file), bytes);
                }
                if (reportOnly) {
                    if (diff != null) ctx.log(site.name() + " " + c.name() + " against the baseline: " + diff);
                    continue;
                }
                ctx.check(site.name() + (precise ? " (double placement) " : " ") + c.name() + " matches the baseline bit for bit",
                        diff == null, "match", diff);
                continue;
            }
            if (precise || frozen) {
                ctx.check(site.name() + " " + c.name() + " has a baseline", false, "baseline", "none");
                continue;
            }
            write(baseline, bytes);
            written++;
        }
        if (PrecisionHarness.CENSUS.length() > 0) {
            write(root.resolve("census-" + site.name() + ".txt"), PrecisionHarness.CENSUS.toString().getBytes());
            PrecisionHarness.CENSUS.setLength(0);
        }
        ctx.log(String.format("site %s: %d cases, %d baselines written, %d matched, %.1fs", site.name(), cases.size(), written,
                same, (System.nanoTime() - start) / 1e9));
    }

    private static List<PrecisionHarness.Stored> read(Path file) {
        try {
            return PrecisionHarness.decode(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** Beside the run directory, which every launch of the uitests starts empty. */
    static Path root() {
        return Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize().resolveSibling("photon_precision");
    }

    static String safe(String name) {
        return name.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    static void write(Path file, byte[] bytes) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, bytes);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
