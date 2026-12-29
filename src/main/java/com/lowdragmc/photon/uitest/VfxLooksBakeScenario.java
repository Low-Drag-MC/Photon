package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.bake.FlipbookBaker.Sheet;
import com.lowdragmc.photon.client.bake.FlipbookBaker.View;
import com.lowdragmc.photon.client.bake.FlipbookBaker;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.vfx.graph.block.PositionShapeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnRateBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpeedBlock;
import com.lowdragmc.photon.client.vfx.graph.context.SmokeOutputContext;
import com.lowdragmc.photon.client.vfx.shape.ShapePorts;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import org.joml.Vector3f;

/** Films the smoke simulation for {@code scripts/gen_vfx_textures.py}, which makes the sheets of the library of them. */
@LDLRegisterClient(name = "vfx_looks_bake", group = "photon_tools", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxLooksBakeScenario implements UIScenario {
    private static final int SIZE = 256;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("bake").requiresWorld(true).scenarioTimeoutMs(280_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("a lick of flame", ctx -> film(ctx, "flame", flame(), new View(new Vector3f(0, 1.62f, 0), 180, 0, 3.6f), 8, 41, 16))
                .step("a fire that goes on", ctx -> film(ctx, "fire", fire(), new View(new Vector3f(0, 1.45f, 0), 180, 0, 3.2f), 10, 40, 50))
                .step("an explosion", ctx -> film(ctx, "explosion", explosion(), new View(new Vector3f(0, 0.5f, 0), 180, 0, 7f), 8, 3, 36))
                .step("a puff of smoke", ctx -> film(ctx, "smoke", puff(), new View(new Vector3f(0.1f, 0.4f, 0), 180, 0, 4.8f), 8, 2.5f, 58))
                .teardown("clean up", ctx -> VfxTest.clean());
    }

    private static void film(TestContext ctx, String name, FX fx, View view, int rows, float start, float length) {
        try (var baker = new FlipbookBaker(fx, 7, null, view, new Sheet(8, rows, SIZE, start, length))) {
            while (!baker.isDone()) baker.advance();
            ctx.check(name + " shows something", baker.content() != null);
            var folder = Files.createDirectories(ctx.outDir().resolve("vfx-looks"));
            baker.getImage().writeToFile(folder.resolve(name + ".png"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static FX effect(IResourcePath graph) {
        var fx = new FX();
        fx.getFxData().objects().add(VfxTest.emitter(graph));
        return fx;
    }

    private static FX flame() {
        return effect(VfxTest.graph("flame", graph -> {
            var gas = graph.system().capacity(256).world();
            // a flame that burns already and is cut off: one that is lit has a head like a mushroom
            for (int i = 0; i < 42; i++) gas.spawn(SpawnBurstBlock.class).input("count", 8f).input("time", 0.05f * i);
            gas.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.3f);
            gas.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.3f, 1.2f, -0.3f), new Vector3f(0.3f, 2.6f, 0.3f));
            gas.start(SetAttributeBlock.Lifetime.class).onTheWay(0.08f, 0.26f);
            gas.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.05f, 0.04f, 0.04f, 1, 1));
            gas.output(SmokeOutputContext.class).input("radius", 0.2f).input("smokeRate", 0.4f).input("heatRate", 11f).input("carry", 9f)
                    .option(SmokeOutputContext.BOX_SIZE, new Vector3f(4, 4.6f, 4)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(0, 1.9f, 0))
                    .option(SmokeOutputContext.RESOLUTION, 160).option(SmokeOutputContext.COOLING, 2.7f).option(SmokeOutputContext.DISSIPATION, 2f)
                    .option(SmokeOutputContext.BUOYANCY, 7f).option(SmokeOutputContext.VORTICITY, 1.2f)
                    .option(SmokeOutputContext.TURBULENCE, 2.4f).option(SmokeOutputContext.TURBULENCE_SIZE, 0.5f)
                    .option(SmokeOutputContext.HOT, new HDRColor(1, 0.62f, 0.2f, 1, 5)).option(SmokeOutputContext.COOL, new HDRColor(1, 0.17f, 0.02f, 1, 3))
                    .option(SmokeOutputContext.HOT_AT, 1.3f).option(SmokeOutputContext.WIND, new Vector3f(0, 1.4f, 0)).option(SmokeOutputContext.DRAG, 1f);
        }));
    }

    private static FX fire() {
        return effect(VfxTest.graph("fire", graph -> {
            var gas = graph.system().capacity(256).world();
            gas.spawn(SpawnRateBlock.class).input("rate", 150f);
            gas.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "circle").input("radius", 0.34f);
            gas.start(SetAttributeBlock.Velocity.class).between(new Vector3f(-0.3f, 0.8f, -0.3f), new Vector3f(0.3f, 2.2f, 0.3f));
            gas.start(SetAttributeBlock.Lifetime.class).onTheWay(0.1f, 0.3f);
            gas.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.05f, 0.04f, 0.04f, 1, 1));
            gas.output(SmokeOutputContext.class).input("radius", 0.22f).input("smokeRate", 0.4f).input("heatRate", 6f)
                    .option(SmokeOutputContext.BOX_SIZE, new Vector3f(4.4f, 5, 4.4f)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(0, 2, 0))
                    .option(SmokeOutputContext.RESOLUTION, 160).option(SmokeOutputContext.COOLING, 2.1f).option(SmokeOutputContext.DISSIPATION, 2f)
                    .option(SmokeOutputContext.BUOYANCY, 7f).option(SmokeOutputContext.VORTICITY, 1.1f)
                    .option(SmokeOutputContext.TURBULENCE, 1.4f).option(SmokeOutputContext.TURBULENCE_SIZE, 0.6f)
                    .option(SmokeOutputContext.HOT, new HDRColor(1, 0.62f, 0.2f, 1, 5)).option(SmokeOutputContext.COOL, new HDRColor(1, 0.17f, 0.02f, 1, 3))
                    .option(SmokeOutputContext.HOT_AT, 1.3f).option(SmokeOutputContext.WIND, new Vector3f(0, 1.2f, 0)).option(SmokeOutputContext.DRAG, 1f);
        }));
    }

    private static FX explosion() {
        return effect(VfxTest.graph("explosion", graph -> {
            var gas = graph.system().capacity(512).world();
            gas.spawn(SpawnBurstBlock.class).input("count", 140f);
            gas.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.2f);
            gas.start(SpeedBlock.class).input("min", 1.5f).input("max", 9.5f);
            gas.start(SetAttributeBlock.Lifetime.class).onTheWay(0.08f, 0.24f);
            gas.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.2f, 0.18f, 0.17f, 1, 1));
            gas.output(SmokeOutputContext.class).input("radius", 0.29f).input("smokeRate", 11f).input("heatRate", 34f).input("carry", 9f)
                    .option(SmokeOutputContext.BOX_SIZE, new Vector3f(7.6f, 7.6f, 7.6f)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(0, 0.6f, 0))
                    .option(SmokeOutputContext.RESOLUTION, 160).option(SmokeOutputContext.COOLING, 3.3f).option(SmokeOutputContext.DISSIPATION, 1.5f)
                    .option(SmokeOutputContext.BUOYANCY, 1.6f).option(SmokeOutputContext.WEIGHT, 0f).option(SmokeOutputContext.EXPANSION, 1f)
                    .option(SmokeOutputContext.VORTICITY, 1.2f).option(SmokeOutputContext.TURBULENCE, 2.6f).option(SmokeOutputContext.TURBULENCE_SIZE, 0.7f)
                    .option(SmokeOutputContext.THICKNESS, 5f).option(SmokeOutputContext.FIRE_LIGHT, 2f)
                    .option(SmokeOutputContext.HOT, new HDRColor(1, 0.62f, 0.22f, 1, 2.6f)).option(SmokeOutputContext.COOL, new HDRColor(1, 0.15f, 0.02f, 1, 3))
                    .option(SmokeOutputContext.HOT_AT, 1.8f);
        }));
    }

    private static FX puff() {
        return effect(VfxTest.graph("puff", graph -> {
            var gas = graph.system().capacity(256).world();
            gas.spawn(SpawnBurstBlock.class).input("count", 60f);
            gas.start(PositionShapeBlock.class).option(ShapePorts.OPTION, "sphere").input("radius", 0.3f);
            gas.start(SpeedBlock.class).input("min", 0.5f).input("max", 3.5f);
            gas.start(SetAttributeBlock.Lifetime.class).onTheWay(0.1f, 0.3f);
            gas.start(SetAttributeBlock.Color.class).input("value", new HDRColor(0.9f, 0.9f, 0.9f, 1, 1));
            gas.output(SmokeOutputContext.class).input("radius", 0.3f).input("smokeRate", 12f).input("heatRate", 1f).input("carry", 7f)
                    .option(SmokeOutputContext.BOX_SIZE, new Vector3f(5, 5, 5)).option(SmokeOutputContext.BOX_CENTER, new Vector3f(0, 0.5f, 0))
                    .option(SmokeOutputContext.RESOLUTION, 160).option(SmokeOutputContext.COOLING, 1f).option(SmokeOutputContext.DISSIPATION, 1.2f)
                    .option(SmokeOutputContext.BUOYANCY, 1.6f).option(SmokeOutputContext.WEIGHT, 0f)
                    .option(SmokeOutputContext.VORTICITY, 1f).option(SmokeOutputContext.TURBULENCE, 1.5f).option(SmokeOutputContext.TURBULENCE_SIZE, 0.6f)
                    .option(SmokeOutputContext.THICKNESS, 6f);
        }));
    }
}
