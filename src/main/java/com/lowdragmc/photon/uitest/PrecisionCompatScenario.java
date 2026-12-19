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
 * baseline of everything drawn under {@code runs/client/photon_precision/baseline}, every later run must match it
 * bit for bit at sites A..C (within 4096 blocks of the origin, where an effect's origin is zero). Site D is past that:
 * its effects simulate around an origin of their own, so their floats round differently (more finely) than before,
 * and how far that moves them is reported only. Baselines are kept per tick order ({@link PrecisionHarness#launchOrder});
 * a launch whose order has none plays in the first order that has.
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
        s.step("tick order", ctx -> {
            var launch = PrecisionHarness.launchOrder();
            var baselines = Minecraft.getInstance().gameDirectory.toPath().resolve("photon_precision").resolve("baseline");
            PrecisionHarness.forcedOrder = null;
            if (Files.isDirectory(baselines) && !Files.isDirectory(baselines.resolve(launch))) {
                try (var orders = Files.list(baselines)) {
                    orders.filter(Files::isDirectory).map(path -> path.getFileName().toString()).sorted().findFirst()
                            .ifPresent(order -> PrecisionHarness.forcedOrder = order);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }
            ctx.log("launch order " + launch + ", playing " + PrecisionHarness.tickOrder());
        });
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
        s.step("restore the tick order", ctx -> PrecisionHarness.forcedOrder = null);
    }

    private static void runSite(TestContext ctx, PrecisionHarness.Site site, boolean precise) {
        var root = Minecraft.getInstance().gameDirectory.toPath().resolve("photon_precision");
        var order = PrecisionHarness.tickOrder();
        // once the baselines are taken from the code before a change, nothing may add to them
        boolean frozen = Files.exists(root.resolve("baseline").resolve("FROZEN"));
        var cases = PrecisionHarness.corpus();
        boolean reportOnly = site.name().equals("D");
        double tolerance = 0;
        int written = 0, same = 0, orderSensitive = 0;
        long start = System.nanoTime();
        for (var c : cases) {
            var file = safe(c.name()) + ".bin";
            var first = PrecisionHarness.play(c, site, precise);
            var second = PrecisionHarness.play(c, site, precise);
            var repeat = PrecisionHarness.compare(first.frames(), second.frames(), 0);
            ctx.check(site.name() + " " + c.name() + " plays the same twice in a run", repeat == null, "identical", repeat);
            var bytes = PrecisionHarness.encode(first.frames());
            var baseline = root.resolve("baseline").resolve(order).resolve(site.name()).resolve(file);
            if (Files.isRegularFile(baseline)) {
                var diff = PrecisionHarness.compareStored(read(baseline), first.frames(), tolerance);
                if (diff == null) {
                    same++;
                } else {
                    write(root.resolve("current").resolve(order).resolve(site.name() + (precise ? "-precise" : ""))
                            .resolve(file), bytes);
                }
                if (reportOnly) {
                    if (diff != null) ctx.log(site.name() + " " + c.name() + " against the " + order + " baseline: " + diff);
                    continue;
                }
                ctx.check(site.name() + (precise ? " (double placement) " : " ") + c.name() + " matches the "
                        + order + " baseline bit for bit",
                        diff == null, "match", diff);
                continue;
            }
            if (precise || frozen) {
                ctx.check(site.name() + " " + c.name() + " has a " + order + " baseline", false, "baseline", "none");
                continue;
            }
            write(baseline, bytes);
            written++;
            // the other launch orders' baselines: an effect whose objects don't depend on tick order matches them
            var others = root.resolve("baseline");
            try (var dirs = Files.list(others)) {
                for (var dir : dirs.filter(Files::isDirectory).toList()) {
                    var other = dir.resolve(site.name()).resolve(file);
                    if (dir.getFileName().toString().equals(order) || !Files.isRegularFile(other)) continue;
                    var diff = PrecisionHarness.compareStored(read(other), first.frames(), tolerance);
                    if (diff != null) {
                        orderSensitive++;
                        ctx.log(site.name() + " " + c.name() + " plays differently under tick order "
                                + dir.getFileName() + ": " + diff);
                    }
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        if (PrecisionHarness.CENSUS.length() > 0) {
            write(root.resolve("census-" + site.name() + ".txt"), PrecisionHarness.CENSUS.toString().getBytes());
            PrecisionHarness.CENSUS.setLength(0);
        }
        ctx.log(String.format("site %s, tick order %s: %d cases, %d baselines written (%d differ from another order),"
                        + " %d matched, %.1fs", site.name(), order, cases.size(), written, orderSensitive, same,
                (System.nanoTime() - start) / 1e9));
    }

    private static List<PrecisionHarness.Stored> read(Path file) {
        try {
            return PrecisionHarness.decode(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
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
