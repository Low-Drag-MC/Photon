package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.uitest.input.Keys;
import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.lowdragmc.photon.client.fx.BlockEffectExecutor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.timeline.GradientClip;
import com.lowdragmc.photon.client.fx.timeline.property.ColorAnimatedProperty;
import com.lowdragmc.photon.client.fx.timeline.property.ColorPropertyType;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.CustomData;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.export.KilaGraphExport;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.ColorBytes;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientColorConfigurator;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientColorSelector;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientRandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRColorFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRConstantColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRGradientRandomColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.HDRRandomGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomGradientColorConfigurator;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.configurator.NumberFunctionConfigurator;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Dot;
import com.lowdragmc.photon.client.gameobject.emitter.particle.EmitParams;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TileParticleRenderer;
import com.lowdragmc.photon.gui.editor.resource.GradientResource;
import com.lowdragmc.photon.utils.ValueIONbt;
import com.lowdragmc.photon.client.render.PhotonCameraUtils;
import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.tuple.Pair;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import static com.lowdragmc.photon.uitest.Phase3RenderPipelineScenario.*;

/**
 * Gradient modes (Blend / Fixed / Perceptual Blend), the random colour picked from a gradient, and HDR
 * particle colour: on live emitters, through an old save, the timeline, custom data, Kila bakes and
 * exports, saved presets, the CPU and instanced draws, and the mode row of the gradient popup.
 */
@LDLRegisterClient(name = "phase4_gradient_color", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class Phase4GradientColorScenario implements UIScenario {
    private static final float BYTE = 1 / 255f;

    private final List<BlockEffectExecutor> executors = new ArrayList<>();
    private NumberFunction editedGradient = new Gradient();
    private NumberFunction editedRandom = new RandomGradient();
    private GradientResource.Gradients editedPreset = new GradientResource.Gradients();
    private UIElement presetBox;
    // change events reaching the gradient, random gradient and preset editors, as the inspector counts them
    private final int[] changes = new int[3];

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "render", "editor").requiresWorld(true).scenarioTimeoutMs(300_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("aim at the sky", ctx -> aimSkyward(ctx, 0f))
                .frames(2)
                .step("start colour per mode on live emitters, LDR and HDR", this::checkModesOnEmitters)
                .step("random colour from a gradient: one stable pick per particle, on the gradient", this::checkRandomColor)
                .step("a V5 save with gradients loads with the same colours and re-saves without modes", this::checkOldSave)
                .step("timeline gradient clips sample, save and load their mode", this::checkTimeline)
                .step("custom data upgrades LDR gradients to HDR keeping the modes", this::checkCustomData)
                .step("Kila bakes and graph exports follow the mode", this::checkKila)
                .step("saved gradient presets keep the second gradient and the modes", this::checkResources)
                .step("CPU vertices clamp HDR colours instead of wrapping", this::checkCpuClamp)

                .step("spawn HDR start colours on the GPU and CPU paths", this::spawnHdr)
                .ticks(3)
                .step("pause the game", ctx -> ctx.mc().gui.setScreen(new FreezeScreen()))
                .ticks(2)
                .step("place the frozen particles", this::placeHdr)
                .frames(4)
                .screenshot("p4_hdr")
                .step("the instanced draw keeps colours above 1, the CPU draw clamps them", this::verifyHdr)
                .step("unpause and stop", ctx -> {
                    ctx.mc().gui.setScreen(null);
                    stopAll();
                    restoreHideGui(ctx);
                });

        s.openModularUI("gradient editors", ctx -> new ModularUI(UI.of(editorRoot())))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .frames(3);
        clickOn(s, "the gradient preview", ctx -> centreOf(gradientConfigurator(ctx).colorPreview.getChildren().getFirst()));
        s.frames(2).step("the popup opened with a mode row", ctx -> {
            var configurator = gradientConfigurator(ctx);
            ctx.check("popup shown", configurator.gradientSelector.getParent() != null);
            ctx.check("mode row present", configurator.gradientSelector.getModeConfigurator() != null);
        });
        clickOn(s, "the mode selector", ctx -> centreOf(gradientConfigurator(ctx).gradientSelector.getModeConfigurator().selector));
        s.frames(2).step("the dropdown opened over the popup", ctx -> {
            var configurator = gradientConfigurator(ctx);
            ctx.check("dropdown open", configurator.gradientSelector.getModeConfigurator().selector.isOpen());
            ctx.check("popup kept open", configurator.gradientSelector.getParent() != null);
        });
        s.step("count changes from here", ctx -> Arrays.fill(changes, 0));
        clickOn(s, "Fixed in the dropdown", ctx -> centreOf(dropdownItem(gradientConfigurator(ctx).gradientSelector.getModeConfigurator().selector, 1)));
        s.frames(3).screenshot("p4_gradient_popup").step("Fixed is picked and the popup keeps the focus", ctx -> {
            var configurator = gradientConfigurator(ctx);
            ctx.check("model mode", ((Gradient) editedGradient).getMode() == GradientMode.Fixed, GradientMode.Fixed, ((Gradient) editedGradient).getMode());
            ctx.check("the pick reaches the inspector once", changes[0] == 1, 1, changes[0]);
            ctx.check("dropdown closed", !configurator.gradientSelector.getModeConfigurator().selector.isOpen());
            ctx.check("popup kept open", configurator.gradientSelector.getParent() != null);
            ctx.check("popup focused", configurator.gradientSelector.isFocused());
            ctx.check("selector shows the model", configurator.gradientSelector.getModeConfigurator().selector.getValue() == GradientMode.Fixed,
                    GradientMode.Fixed, configurator.gradientSelector.getModeConfigurator().selector.getValue());
        });
        clickOn(s, "an empty spot", ctx -> emptySpot(ctx));
        s.frames(2).step("a click outside closes the popup", ctx ->
                ctx.check("popup closed", gradientConfigurator(ctx).gradientSelector.getParent() == null));

        clickOn(s, "the random gradient preview", ctx -> centreOf(randomConfigurator(ctx).colorPreview.getChildren().getFirst()));
        s.frames(2);
        clickOn(s, "the second gradient's mode selector", ctx -> centreOf(randomConfigurator(ctx).gradientSelector1.getModeConfigurator().selector));
        s.frames(2);
        s.step("count changes from here", ctx -> Arrays.fill(changes, 0));
        clickOn(s, "Perceptual Blend in the dropdown", ctx -> centreOf(dropdownItem(randomConfigurator(ctx).gradientSelector1.getModeConfigurator().selector, 2)));
        s.frames(2).step("only the second gradient changed mode", ctx -> {
            var random = (RandomGradient) editedRandom;
            ctx.check("mode1", random.getMode1() == GradientMode.PerceptualBlend, GradientMode.PerceptualBlend, random.getMode1());
            ctx.check("mode0", random.getMode0() == GradientMode.Blend, GradientMode.Blend, random.getMode0());
            ctx.check("popup kept open", randomConfigurator(ctx).gradientSelector.getParent() != null);
            ctx.check("the pick reaches the inspector once", changes[1] == 1 && changes[0] == 0, "0 / 1", changes[0] + " / " + changes[1]);
        });
        clickOn(s, "the second gradient's mode selector again", ctx -> centreOf(randomConfigurator(ctx).gradientSelector1.getModeConfigurator().selector));
        s.frames(2).step("count changes from here", ctx -> Arrays.fill(changes, 0));
        clickOn(s, "an empty spot with the dropdown open", ctx -> emptySpot(ctx));
        s.frames(2).step("the outside click closes the dropdown and the popup", ctx -> {
            var configurator = randomConfigurator(ctx);
            ctx.check("dropdown closed", !configurator.gradientSelector1.getModeConfigurator().selector.isOpen());
            ctx.check("popup closed", configurator.gradientSelector.getParent() == null);
            ctx.check("mode unchanged", ((RandomGradient) editedRandom).getMode1() == GradientMode.PerceptualBlend);
            ctx.check("dismissing changes nothing", changes[1] == 0, 0, changes[1]);
        });

        clickOn(s, "the preset's mode selector", ctx -> centreOf(presetSelector().getModeConfigurator().selector));
        s.frames(2).step("the preset's dropdown opened", ctx -> {
            ctx.require("dropdown open", presetSelector().getModeConfigurator().selector.isOpen());
            Arrays.fill(changes, 0);
        });
        clickOn(s, "Fixed in the preset's dropdown", ctx -> centreOf(dropdownItem(presetSelector().getModeConfigurator().selector, 1)));
        s.frames(2).step("the preset takes Fixed as one change", ctx -> {
            ctx.check("preset mode", editedPreset.mode0 == GradientMode.Fixed, GradientMode.Fixed, editedPreset.mode0);
            ctx.check("one change, so one undo entry", changes[2] == 1, 1, changes[2]);
        });
        s.step("close the editors", ctx -> ctx.mc().gui.setScreen(null));

        s.teardown("close the screens and stop", ctx -> {
            ctx.mc().gui.setScreen(null);
            stopAll();
            restoreHideGui(ctx);
            FXHelper.clearCache();
        });
    }

    private void restoreHideGui(TestContext ctx) {
        HiddenGui.restore(ctx.mc());
    }

    // ---- fixtures ----------------------------------------------------------------------------------

    private static GradientColor redGreenBlue(float scale) {
        var gc = new GradientColor();
        gc.getRgbP().clear();
        gc.getRgbP().add(new Vector4f(0, scale, 0, 0));
        gc.getRgbP().add(new Vector4f(0.5f, 0, scale, 0));
        gc.getRgbP().add(new Vector4f(1, 0, 0, scale));
        gc.getAP().clear();
        gc.getAP().add(new Vector2f(0, 1));
        gc.getAP().add(new Vector2f(1, 0.5f));
        return gc;
    }

    private static Vector4f expected(NumberFunction function, float t, float lerp) {
        var out = new Vector4f();
        HDRColorFunction.sample(function, t, () -> lerp, out);
        return out;
    }

    private static float distance(Vector4f a, Vector4f b) {
        return Math.max(Math.max(Math.abs(a.x - b.x), Math.abs(a.y - b.y)), Math.max(Math.abs(a.z - b.z), Math.abs(a.w - b.w)));
    }

    // ---- live emitters ----------------------------------------------------------------------------

    private void checkModesOnEmitters(TestContext ctx) {
        for (var hdr : new boolean[]{false, true}) {
            var gc = redGreenBlue(hdr ? 2.5f : 1f);
            var colors = new HashMap<GradientMode, List<Vector4f>>();
            for (var mode : GradientMode.VALUES) {
                NumberFunction function = hdr ? new HDRGradient(gc.copy(), mode) : new Gradient(gc.copy(), mode);
                var emitter = live(ctx, "mode_" + mode + (hdr ? "_hdr" : ""), c -> {
                    c.setDuration(16);
                    c.setStartColor(function);
                });
                int mismatches = 0;
                String first = "";
                var got = new ArrayList<Vector4f>();
                for (int i = 0; i < 16; i++) {
                    float t = emitter.getT();
                    var particle = emitOne(emitter, null);
                    var actual = particle.getRealColor(1f);
                    got.add(actual);
                    var want = expected(function, t, 0);
                    if (distance(actual, want) > 1e-5f) {
                        if (mismatches++ == 0) first = "t=" + t + " want " + want + " got " + actual;
                    }
                }
                ctx.check((hdr ? "HDR " : "") + mode + ": every particle starts at the mode's sample", mismatches == 0, 0, mismatches + " " + first);
                colors.put(mode, got);
            }
            var fixed = colors.get(GradientMode.Fixed);
            long nonKey = fixed.stream().filter(c -> {
                int keys = 0;
                for (float v : new float[]{c.x, c.y, c.z}) if (v != 0) keys++;
                return keys != 1;
            }).count();
            ctx.check((hdr ? "HDR " : "") + "Fixed: only key colours", nonKey == 0, 0, nonKey);
            float maxGap = 0;
            for (int i = 0; i < 16; i++) {
                maxGap = Math.max(maxGap, distance(colors.get(GradientMode.Blend).get(i), colors.get(GradientMode.PerceptualBlend).get(i)));
            }
            ctx.check((hdr ? "HDR " : "") + "Perceptual Blend leaves the linear path", maxGap > 8 * BYTE, "> 8/255", maxGap);
            if (hdr) {
                float brightest = 0;
                for (var c : colors.get(GradientMode.Blend)) brightest = Math.max(brightest, Math.max(c.x, Math.max(c.y, c.z)));
                ctx.check("HDR start colours keep values above 1 on the particle", brightest > 2f, "> 2", brightest);
            }
        }

        var hdrRandom = new HDRRandomGradient(redGreenBlue(3f), GradientMode.Fixed, redGreenBlue(3f), GradientMode.Fixed);
        var emitter = live(ctx, "hdr_random_gradient", c -> {
            c.setDuration(16);
            c.setStartColor(hdrRandom);
        });
        float brightest = 0;
        for (int i = 0; i < 8; i++) {
            var color = emitOne(emitter, null).getRealColor(1f);
            brightest = Math.max(brightest, Math.max(color.x, Math.max(color.y, color.z)));
        }
        ctx.check("HDR random gradient start colour keeps its range", Math.abs(brightest - 3f) < 1e-4f, 3f, brightest);
    }

    private void checkRandomColor(TestContext ctx) {
        var gc = new GradientColor(0xFFFF0000, 0xFF0000FF);
        var function = new GradientRandomColor(gc.copy(), GradientMode.Blend);
        var emitter = live(ctx, "random_color", c -> c.setStartColor(function));
        var picked = new ArrayList<Vector4f>();
        var particles = new ArrayList<TileParticle>();
        for (int i = 0; i < 48; i++) {
            var particle = emitOne(emitter, null);
            particles.add(particle);
            picked.add(particle.getRealColor(1f));
        }
        int off = 0;
        var distinct = new HashSet<Integer>();
        for (var c : picked) {
            float best = Float.MAX_VALUE;
            for (int i = 0; i <= 1024; i++) {
                best = Math.min(best, distance(c, expected(new Gradient(gc), i / 1024f, 0)));
            }
            if (best > 1.5f * BYTE) off++;
            distinct.add(Math.round(c.x * 255));
        }
        ctx.check("every pick lies on the gradient", off == 0, 0, off);
        ctx.check("the picks spread over the gradient", distinct.size() >= 20, ">= 20 distinct", distinct.size());

        var fixed = new GradientRandomColor(redGreenBlue(1f), GradientMode.Fixed);
        var keyed = live(ctx, "random_color_fixed", c -> c.setStartColor(fixed));
        var keys = new HashSet<String>();
        for (int i = 0; i < 32; i++) {
            var color = emitOne(keyed, null).getRealColor(1f);
            keys.add(Math.round(color.x) + "," + Math.round(color.y) + "," + Math.round(color.z));
            ctx.require("a Fixed pick is a key colour", Math.abs(color.x + color.y + color.z - 1f) < 1e-6f);
        }
        // Fixed takes the first key at or after t, so the key at 0 only shows for t == 0 exactly
        ctx.check("Fixed picks are the keys after the first", keys.equals(Set.of("0,1,0", "0,0,1")), "[0,1,0, 0,0,1]", keys);

        var overLifetime = live(ctx, "random_color_col", c -> {
            c.colorOverLifetime.setEnable(true);
            c.colorOverLifetime.setColor(new HDRGradientRandomColor(redGreenBlue(2f), GradientMode.Blend));
        });
        var tiles = new ArrayList<TileParticle>();
        for (int i = 0; i < 8; i++) tiles.add(emitOne(overLifetime, null));
        overLifetime.tick();
        var before = tiles.stream().map(p -> p.getRealColor(1f)).toList();
        for (int i = 0; i < 4; i++) overLifetime.tick();
        int changed = 0;
        var spread = new HashSet<Integer>();
        for (int i = 0; i < tiles.size(); i++) {
            var now = tiles.get(i).getRealColor(1f);
            if (distance(now, before.get(i)) > 1e-6f) changed++;
            spread.add(Math.round(now.x * 100) * 1000 + Math.round(now.y * 100));
        }
        ctx.check("colour over lifetime: a particle keeps its pick while it ages", changed == 0, 0, changed);
        ctx.check("colour over lifetime: particles pick differently", spread.size() >= 4, ">= 4", spread.size());
    }

    // ---- saves, timeline, custom data, Kila, presets -------------------------------------------------

    // colour functions as a save from before the modes holds them, written out by hand
    private static final String OLD_START = "{type:\"gradient\",data:{gradientColor:{a:[0.0f,1.0f,0.6f,0.35f,1.0f,0.8f],"
            + "rgb:[0.0f,1.0f,0.2f,0.0f,0.45f,0.1f,0.9f,0.3f,1.0f,0.0f,0.3f,1.0f]}}}";
    private static final String OLD_OVER_LIFETIME = "{type:\"random_gradient\",data:{"
            + "gradientColor0:{a:[0.0f,1.0f,1.0f,0.5f],rgb:[0.0f,1.0f,1.0f,1.0f,1.0f,1.0f,0.5f,0.25f]},"
            + "gradientColor1:{a:[0.0f,1.0f,1.0f,1.0f],rgb:[0.0f,0.125f,0.25f,1.0f,1.0f,1.0f,1.0f,1.0f]}}}";
    private static final String OLD_BY_SPEED = "{type:\"random_gradient\",data:{"
            + "gradientColor0:{a:[0.0f,1.0f,1.0f,1.0f],rgb:[0.0f,0.2f,1.0f,0.2f,1.0f,1.0f,0.2f,0.2f]},"
            + "gradientColor1:{a:[0.0f,0.5f,1.0f,1.0f],rgb:[0.0f,1.0f,1.0f,1.0f,0.6f,0.4f,0.4f,1.0f,1.0f,0.0f,0.0f,0.0f]}}}";

    private void checkOldSave(TestContext ctx) {
        var provider = Platform.getFrozenRegistry();
        var start = snbt(OLD_START);
        var overLifetime = snbt(OLD_OVER_LIFETIME);
        var bySpeed = snbt(OLD_BY_SPEED);
        var startStops = stops(start, "gradientColor");
        var col0 = stops(overLifetime, "gradientColor0");
        var col1 = stops(overLifetime, "gradientColor1");
        var cbs0 = stops(bySpeed, "gradientColor0");
        var cbs1 = stops(bySpeed, "gradientColor1");
        for (int version : new int[]{5, 9}) {
            var label = "V" + version + ": ";
            var fx = new FX();
            fx.getFxData().objects().add(configured(new ParticleEmitter(), "legacy", c -> {
                c.setDuration(24);
                c.setStartLifetime(NumberFunction.constant(24));
                c.colorOverLifetime.setEnable(true);
                c.colorBySpeed.setEnable(true);
            }));
            var tag = fx.serializeNBT(provider);
            var config = configTag(tag);
            ctx.require(label + "the save has an emitter config", config != null);
            config.put("startColor", start.copy());
            config.getCompoundOrEmpty("colorOverLifetime").put("color", overLifetime.copy());
            config.getCompoundOrEmpty("colorBySpeed").put("color", bySpeed.copy());
            tag.putInt("version", version);
            var fixed = FXHelper.applyVersionFixes(tag);
            ctx.check(label + "the version fixes leave the colours alone", sameColors(configTag(fixed), start, overLifetime, bySpeed));

            var loaded = new FX();
            loaded.deserializeNBT(provider, fixed);
            var emitter = byName(loaded, "legacy");
            var c = emitter.config;
            ctx.check(label + "old gradients load as Blend", c.getStartColor() instanceof Gradient g && g.getMode() == GradientMode.Blend
                    && c.colorOverLifetime.getColor() instanceof RandomGradient r && r.getMode0() == GradientMode.Blend && r.getMode1() == GradientMode.Blend
                    && c.colorBySpeed.getColor() instanceof RandomGradient s && s.getMode0() == GradientMode.Blend && s.getMode1() == GradientMode.Blend);
            emitter.setLevel(ctx.mc().level);
            emitter.reset();
            var spawned = new ArrayList<TileParticle>();
            var spawnT = new ArrayList<Float>();
            for (int i = 0; i < 20; i++) {
                spawnT.add(emitter.getT());
                // a speed per particle, so colour by speed samples across its gradients
                spawned.add(emitOne(emitter, EmitParams.create().velocity(0, 0.0025f * i, 0)));
            }
            var range = c.colorBySpeed.getSpeedRange();
            float lo = range.getA().floatValue(), hi = range.getB().floatValue();
            int mismatches = 0;
            String first = "";
            var lifeTs = new HashSet<Integer>();
            var speedTs = new HashSet<Integer>();
            for (int i = 0; i < spawned.size(); i++) {
                var p = spawned.get(i);
                // the colours as the code before the modes computed them: packed gradient samples, unpacked
                var wantStart = unpack(legacyColor(startStops, spawnT.get(i)));
                float lifeT = p.getT(0);
                var wantCol = unpack(ColorUtils.blendRGBColor(legacyColor(col0, lifeT), legacyColor(col1, lifeT), p.getMemRandom("colorOverLifetime")));
                float speedT = Math.clamp((p.getRealVelocity().length() * 20 - lo) / (hi - lo), 0f, 1f);
                var wantBySpeed = unpack(ColorUtils.blendRGBColor(legacyColor(cbs0, speedT), legacyColor(cbs1, speedT), p.getMemRandom("colorBySpeed")));
                var wantDrawn = new Vector4f(wantStart).mul(wantCol).mul(wantBySpeed);
                lifeTs.add(Math.round(lifeT * 20));
                speedTs.add(Math.round(speedT * 20));
                String bad = !initialColor(p).equals(wantStart) ? "start " + initialColor(p) + " != " + wantStart
                        : !emitter.runtime().colorOverLifetime.getColor(p, 0).equals(wantCol) ? "over lifetime at " + lifeT
                        : !emitter.runtime().colorBySpeed.getColor(p).equals(wantBySpeed) ? "by speed at " + speedT
                        : distance(p.getRealColor(1f), wantDrawn) > 1e-6f ? "drawn " + p.getRealColor(1f) + " != " + wantDrawn : null;
                if (bad != null && mismatches++ == 0) first = "particle " + i + ": " + bad;
            }
            ctx.check(label + "every particle gets the colours it got before the modes", mismatches == 0, 0, mismatches + " " + first);
            ctx.check(label + "the particles sample across the gradients", lifeTs.size() >= 12 && speedTs.size() >= 6,
                    ">= 12 ages, >= 6 speeds", lifeTs.size() + " ages, " + speedTs.size() + " speeds");
            var resaved = configTag(loaded.serializeNBT(provider));
            ctx.check(label + "re-saving writes the colours back unchanged", sameColors(resaved, start, overLifetime, bySpeed),
                    start + " / " + overLifetime + " / " + bySpeed, resaved == null ? "no config" : resaved.get("startColor")
                            + " / " + resaved.getCompoundOrEmpty("colorOverLifetime").get("color")
                            + " / " + resaved.getCompoundOrEmpty("colorBySpeed").get("color"));
        }

        var modern = new FX();
        modern.getFxData().objects().add(configured(new ParticleEmitter(), "modern", c ->
                c.setStartColor(new HDRRandomGradient(startStops.copy(), GradientMode.PerceptualBlend, startStops.copy(), GradientMode.Fixed))));
        var round = new FX();
        round.deserializeNBT(Platform.getFrozenRegistry(), modern.serializeNBT(Platform.getFrozenRegistry()));
        var function = byName(round, "modern").config.getStartColor();
        ctx.check("modes survive an FX save and load", function instanceof HDRRandomGradient r
                && r.getMode0() == GradientMode.PerceptualBlend && r.getMode1() == GradientMode.Fixed, "PerceptualBlend / Fixed", function);
    }

    private static CompoundTag snbt(String text) {
        try {
            return TagParser.parseCompoundFully(text);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static GradientColor stops(CompoundTag function, String key) {
        var gradient = new GradientColor();
        ValueIONbt.fromTag(gradient, Platform.getFrozenRegistry(), function.getCompoundOrEmpty("data").getCompoundOrEmpty(key));
        return gradient;
    }

    /** {@link GradientColor#getColor}'s floats, packed with {@link ColorBytes} as Photon now packs them. */
    private static int legacyColor(GradientColor gradient, float t) {
        var rgb = gradient.getRGB(t);
        return ColorBytes.argb(gradient.getAlpha(t), rgb.x, rgb.y, rgb.z);
    }

    private static Vector4f unpack(int argb) {
        return new Vector4f(ColorUtils.red(argb), ColorUtils.green(argb), ColorUtils.blue(argb), ColorUtils.alpha(argb));
    }

    /** The emitter config of a save: the compound holding the colour modules. */
    @Nullable
    private static CompoundTag configTag(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            if (compound.contains("startColor") && compound.contains("colorOverLifetime")) return compound;
            for (var key : compound.keySet()) {
                var found = configTag(compound.get(key));
                if (found != null) return found;
            }
        } else if (tag instanceof ListTag list) {
            for (var element : list) {
                var found = configTag(element);
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * The config holds the old colour functions: the same types, the same gradients, and nothing written beside them
     * (no mode). Compared as what the stops decode to: 26.1's GradientColor writes each stop as a list of its own
     * ({@code a:[[t, a], ...]}) where the old save had them flat, and reads both.
     */
    private static boolean sameColors(@Nullable CompoundTag config, CompoundTag start, CompoundTag overLifetime, CompoundTag bySpeed) {
        return config != null && sameFunction(config.getCompoundOrEmpty("startColor"), start)
                && sameFunction(config.getCompoundOrEmpty("colorOverLifetime").getCompoundOrEmpty("color"), overLifetime)
                && sameFunction(config.getCompoundOrEmpty("colorBySpeed").getCompoundOrEmpty("color"), bySpeed);
    }

    private static boolean sameFunction(CompoundTag saved, CompoundTag old) {
        if (!saved.getStringOr("type", "").equals(old.getStringOr("type", ""))) return false;
        var keys = old.getCompoundOrEmpty("data").keySet();
        if (!saved.getCompoundOrEmpty("data").keySet().equals(keys)) return false;
        for (var key : keys) {
            if (!stops(saved, key).equals(stops(old, key))) return false;
        }
        return true;
    }

    private static Vector4f initialColor(TileParticle particle) {
        try {
            var field = TileParticle.class.getDeclaredField("initialColor");
            field.setAccessible(true);
            return (Vector4f) field.get(particle);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void checkTimeline(TestContext ctx) {
        var type = new ColorPropertyType("startColor", "ParticleConfig.startColor");
        var property = new ColorAnimatedProperty(type);
        property.addStop(0, 0xFFFFFFFF);
        property.gradientClips().add(new GradientClip(5, 10, redGreenBlue(1f), GradientMode.Fixed));
        property.gradientClips().add(new GradientClip(20, 10, redGreenBlue(1f), GradientMode.Blend));
        var function = property.sampleFunction(8);
        ctx.check("the active clip samples with its mode", function instanceof Gradient g && g.getMode() == GradientMode.Fixed,
                GradientMode.Fixed, function);
        ctx.check("Fixed clip colour", function.get(0.25f, () -> 0f).intValue() == GradientMode.Fixed.getColor(redGreenBlue(1f), 0.25f));
        var tag = type.serialize(Platform.getFrozenRegistry(), property);
        var clips = tag.getListOrEmpty("gradientClips");
        var fixedMode = clips.getCompoundOrEmpty(0).getStringOr("mode", "");
        ctx.check("Fixed clip saves its mode", "Fixed".equals(fixedMode), "Fixed", fixedMode);
        ctx.check("Blend clip saves no mode", !clips.getCompoundOrEmpty(1).contains("mode"));
        var read = (ColorAnimatedProperty) type.deserialize(Platform.getFrozenRegistry(), tag);
        ctx.check("modes load back", read.gradientClips().get(0).mode() == GradientMode.Fixed
                && read.gradientClips().get(1).mode() == GradientMode.Blend);
        ctx.check("a pre-mode clip loads as Blend", type.deserialize(Platform.getFrozenRegistry(), stripModes(tag)) instanceof ColorAnimatedProperty old
                && old.gradientClips().stream().allMatch(c -> c.mode() == GradientMode.Blend));
    }

    private static CompoundTag stripModes(CompoundTag tag) {
        var copy = tag.copy();
        var clips = copy.getListOrEmpty("gradientClips");
        for (int i = 0; i < clips.size(); i++) clips.getCompoundOrEmpty(i).remove("mode");
        return copy;
    }

    private void checkCustomData(TestContext ctx) {
        var gc = redGreenBlue(1f);
        Map<NumberFunction, Function<NumberFunction, Boolean>> cases = Map.of(
                new Gradient(gc.copy(), GradientMode.Fixed), f -> f instanceof HDRGradient g && g.getMode() == GradientMode.Fixed,
                new RandomGradient(gc.copy(), GradientMode.PerceptualBlend, gc.copy(), GradientMode.Fixed),
                f -> f instanceof HDRRandomGradient r && r.getMode0() == GradientMode.PerceptualBlend && r.getMode1() == GradientMode.Fixed,
                new GradientRandomColor(gc.copy(), GradientMode.Fixed), f -> f instanceof HDRGradientRandomColor r && r.getMode() == GradientMode.Fixed);
        for (var entry : cases.entrySet()) {
            var tag = new CompoundTag();
            tag.putString("type", CustomData.Type.COLOR.name());
            tag.putInt("channelCount", 1);
            var channels = new ListTag();
            channels.add(entry.getKey().serializeWrapper());
            tag.put("channels", channels);
            var upgraded = CustomData.fromNBT(tag).getChannels().getFirst();
            ctx.check("custom data " + entry.getKey().getClass().getSimpleName() + " upgrades with its modes",
                    entry.getValue().apply(upgraded), "HDR with the same modes", upgraded);
        }
    }

    private void checkKila(TestContext ctx) {
        var material = new KilaMaterial();
        material.ramp.setEnable(true);
        GradientMode.copyStops(redGreenBlue(1f), material.ramp.gradient);
        for (var mode : GradientMode.VALUES) {
            material.ramp.gradientMode = mode;
            var pixels = bakedRamp(material);
            int mismatches = 0;
            for (int x : new int[]{0, 40, 64, 100, 127, 160, 200, 255}) {
                int want = mode.getColor(material.ramp.gradient, x / 255f);
                int got = pixels.getPixel(x, 0); // ARGB on 26.1
                if (got != want) mismatches++;
            }
            ctx.check("Kila ramp bakes " + mode, mismatches == 0, 0, mismatches);
        }
        material.ramp.gradientMode = GradientMode.Fixed;
        var copy = (KilaMaterial) material.copy();
        ctx.check("a Kila copy keeps the ramp mode", copy.ramp.gradientMode == GradientMode.Fixed, GradientMode.Fixed, copy.ramp.gradientMode);
        var blendSave = new KilaMaterial();
        blendSave.ramp.setEnable(true);
        ctx.check("a Blend ramp saves no mode", !ValueIONbt.toTag(blendSave, Platform.getFrozenRegistry()).toString().contains("gradientMode"));

        var exported = KilaGraphExport.export(material);
        var ramp = exported.graph().graphModel.getGraphVariableModels().stream()
                .filter(v -> v.getName().equals("Ramp")).findFirst();
        ctx.require("the export has a Ramp gradient", ramp.isPresent());
        var value = ramp.get().getInitializationModel().getValue();
        ctx.check("Fixed exports as a FIXED graph gradient", value instanceof RenderTypeGraphTypes.GradientValue g
                && g.mode() == RenderTypeGraphTypes.BlendMode.FIXED, "FIXED", value);
        ctx.check("Fixed exports whole", !exported.skipped().contains("kila.export.skipped.perceptual_gradient"));
        material.ramp.gradientMode = GradientMode.PerceptualBlend;
        var perceptual = KilaGraphExport.export(material);
        ctx.check("Perceptual Blend is reported as exported as Blend",
                perceptual.skipped().contains("kila.export.skipped.perceptual_gradient"), true, perceptual.skipped());

        // a preset is taken by loading it into the live material, where a Blend ramp has no key to load
        var preset = new KilaMaterial();
        preset.ramp.setEnable(true);
        preset.dissolve.setEnable(true);
        preset.depth.setEnable(true);
        var edited = new KilaMaterial();
        edited.copyFrom(preset);
        edited.ramp.gradientMode = GradientMode.Fixed;
        edited.dissolve.edgeGradientMode = GradientMode.PerceptualBlend;
        edited.depth.contactGradientMode = GradientMode.Fixed;
        edited.copyFrom(preset);
        ctx.check("taking a Blend preset resets the live modes to Blend", edited.ramp.gradientMode == GradientMode.Blend
                        && edited.dissolve.edgeGradientMode == GradientMode.Blend && edited.depth.contactGradientMode == GradientMode.Blend,
                "Blend / Blend / Blend", edited.ramp.gradientMode + " / " + edited.dissolve.edgeGradientMode + " / " + edited.depth.contactGradientMode);
        preset.ramp.gradientMode = GradientMode.PerceptualBlend;
        edited.copyFrom(preset);
        ctx.check("taking a preset takes its mode", edited.ramp.gradientMode == GradientMode.PerceptualBlend, GradientMode.PerceptualBlend, edited.ramp.gradientMode);
        edited.ramp.setEnable(false);
        edited.ramp.gradientMode = GradientMode.Fixed;
        var off = ValueIONbt.toTag(edited, Platform.getFrozenRegistry());
        ValueIONbt.fromTag(edited, Platform.getFrozenRegistry(), off);
        ctx.check("a switched-off ramp keeps its mode through an undo", edited.ramp.gradientMode == GradientMode.Fixed, GradientMode.Fixed, edited.ramp.gradientMode);
    }

    private static com.mojang.blaze3d.platform.NativeImage bakedRamp(KilaMaterial material) {
        try {
            var bakedField = material.ramp.getClass().getDeclaredField("baked");
            bakedField.setAccessible(true);
            var baked = bakedField.get(material.ramp);
            var bake = baked.getClass().getDeclaredMethod("textureView");
            bake.setAccessible(true);
            bake.invoke(baked);
            var textureField = baked.getClass().getDeclaredField("baked");
            textureField.setAccessible(true);
            return ((net.minecraft.client.renderer.texture.DynamicTexture) textureField.get(baked)).getPixels();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void checkResources(TestContext ctx) {
        var provider = Platform.getFrozenRegistry();
        var random = new GradientResource.Gradients(redGreenBlue(1f), new GradientColor(0xFF000000, 0xFFFFFFFF))
                .setModes(GradientMode.Fixed, GradientMode.PerceptualBlend);
        var read = GradientResource.INSTANCE.deserializeResource(GradientResource.INSTANCE.serializeResource(random, provider), provider);
        ctx.check("a saved random gradient loads as a random gradient", read.isRandomGradient());
        ctx.check("its second gradient comes back", read.gradient1 != null && read.gradient1.equals(random.gradient1));
        ctx.check("both modes come back", read.mode0 == GradientMode.Fixed && read.mode1 == GradientMode.PerceptualBlend,
                "Fixed / PerceptualBlend", read.mode0 + " / " + read.mode1);
        var single = GradientResource.INSTANCE.deserializeResource(GradientResource.INSTANCE.serializeResource(
                new GradientResource.Gradients(redGreenBlue(1f)), provider), provider);
        ctx.check("a single gradient stays single and Blend", !single.isRandomGradient() && single.mode0 == GradientMode.Blend);
        var pair = Pair.of(redGreenBlue(1f), new GradientColor(0xFF000000, 0xFFFFFFFF));
        var configurator = new RandomGradientColorConfigurator("drop", () -> pair, p -> {}, pair, false) {
            boolean takes(Object object) {
                return canDropObject(object);
            }
        };
        ctx.check("a random gradient takes a saved random one", configurator.takes(read));
        ctx.check("a random gradient refuses a single one, which it could not apply", !configurator.takes(single));
    }

    private void checkCpuClamp(TestContext ctx) {
        var emitter = live(ctx, "cpu_clamp", c -> {
            c.renderer.setUseGPUInstance(false);
            c.setStartColor(new HDRConstantColor(HDRColor.white().withIntensity(4f)));
        });
        var particle = emitOne(emitter, EmitParams.create().startColorHDR(1.5f, 2.6f, -0.3f, 1.2f));
        var color = particle.getRealColor(1f);
        ctx.check("the HDR emit override reaches the particle unclamped",
                distance(color, new Vector4f(1.5f, 2.6f, -0.3f, 1.2f)) < 1e-6f, "(1.5, 2.6, -0.3, 1.2)", color);
        var capture = new ColorCapture();
        tpr(emitter).renderQueue(capture, List.of(particle), ctx.mc().gameRenderer.mainCamera(), 0f);
        ctx.require("the CPU path wrote the quad", !capture.colors.isEmpty());
        var wrong = capture.colors.stream().filter(c -> c[0] != 255 || c[1] != 255 || c[2] != 0 || c[3] != 255)
                .map(java.util.Arrays::toString).findFirst();
        ctx.check("every vertex is clamped to (255, 255, 0, 255)", wrong.isEmpty(), "[255, 255, 0, 255]", wrong.orElse("ok"));
    }

    // ---- HDR on the GPU vs the CPU ----------------------------------------------------------------

    private void spawnHdr(TestContext ctx) {
        stopAll();
        HiddenGui.hide(ctx.mc());
        aimSkyward(ctx, 0f);
        var fx = new FX();
        fx.getFxData().objects().add(hdrEmitter("hdr_gpu", 3f, true));
        fx.getFxData().objects().add(hdrEmitter("hdr_cpu", 3f, false));
        fx.getFxData().objects().add(hdrEmitter("ldr_gpu", 1f, true));
        start(ctx, fx);
    }

    private static ParticleEmitter hdrEmitter(String name, float intensity, boolean gpu) {
        var e = configured(new ParticleEmitter(), name, c -> {
            c.setStartSize(new NumberFunction3(1.2f, 1.2f, 1.2f));
            c.setStartColor(new HDRConstantColor(HDRColor.white().withIntensity(intensity)));
            c.renderer.setUseGPUInstance(gpu);
            var material = new TextureMaterial(KilaTextures.WHITE);
            material.setHdr(HDRColor.fromARGB(0xFF333333));
            material.setHdrMode(TextureMaterial.HDRMode.MULTIPLICATIVE);
            c.renderer.getMaterials().clear();
            c.renderer.getMaterials().add(new MaterialSetting(material).setDepthMask(true).setCull(false));
        });
        var burst = new EmissionSetting.Burst();
        burst.time = 0;
        burst.setCount(NumberFunction.constant(1));
        burst.cycles = 1;
        e.config.emission.getBursts().add(burst);
        return e;
    }

    private static final float[] HDR_X = {-2.4f, 0f, 2.4f};
    private static final String[] HDR_NAMES = {"hdr_gpu", "hdr_cpu", "ldr_gpu"};

    private void placeHdr(TestContext ctx) {
        ctx.require("the game is paused", ctx.mc().isPaused());
        var basis = cameraBasis(ctx);
        for (int i = 0; i < 3; i++) {
            var emitter = runtimeEmitter(HDR_NAMES[i]);
            for (var p : particles(emitter)) {
                if (p instanceof TileParticle tile) {
                    var eye = basis.eye();
                    tile.setSimPos(new Vector3f((float) eye.x, (float) eye.y, (float) eye.z).add(toLocalOffset(basis, HDR_X[i], 0.4f, 7f)), true);
                    tile.setInternalVelocity(new Vector3f());
                }
            }
        }
    }

    private void verifyHdr(TestContext ctx) {
        var paths = new ArrayList<String>();
        for (var name : HDR_NAMES) paths.add(name + "=" + Phase3RenderFixesScenario.path(runtimeEmitter(name)));
        ctx.check("the GPU emitters drew instanced, the CPU one did not",
                paths.equals(List.of("hdr_gpu=GPU", "hdr_cpu=CPU", "ldr_gpu=GPU")), "hdr_gpu=GPU, hdr_cpu=CPU, ldr_gpu=GPU", paths);
        var img = ScreenshotCompare.load(ctx, "p4_hdr");
        ctx.require("loaded p4_hdr", img != null);
        float[] lum = new float[3];
        for (int i = 0; i < 3; i++) {
            int rgb = sample(ctx, img, HDR_X[i], 0.4f, 7f);
            lum[i] = ((rgb >> 16 & 0xFF) + (rgb >> 8 & 0xFF) + (rgb & 0xFF)) / 3f;
        }
        ctx.check("the white quads are visible", lum[2] > 20, "> 20", lum[2]);
        float gpuRatio = lum[0] / Math.max(1f, lum[2]);
        ctx.check("instanced: intensity 3 draws 3x intensity 1", Math.abs(gpuRatio - 3f) < 0.45f, "3 +- 0.45", gpuRatio + " " + java.util.Arrays.toString(lum));
        float cpuRatio = lum[1] / Math.max(1f, lum[2]);
        ctx.check("CPU: intensity 3 clamps to intensity 1", Math.abs(cpuRatio - 1f) < 0.12f, "1 +- 0.12", cpuRatio + " " + java.util.Arrays.toString(lum));
    }

    // ---- editor ------------------------------------------------------------------------------------

    private UIElement editorRoot() {
        editedGradient = new Gradient(redGreenBlue(1f));
        editedRandom = new RandomGradient(redGreenBlue(1f), new GradientColor(0xFF000000, 0xFFFFFFFF));
        editedPreset = new GradientResource.Gradients(redGreenBlue(1f));
        Arrays.fill(changes, 0);
        var config = startColorConfig();
        var root = new UIElement().layout(layout -> {
            layout.widthPercent(100);
            layout.heightPercent(100);
            layout.paddingAll(30);
            layout.gapAll(20);
        });
        var presetGroup = new ConfiguratorGroup("preset", false);
        editedPreset.buildConfigurator(presetGroup);
        presetBox = counted(2, presetGroup);
        root.addChildren(
                counted(0, new NumberFunctionConfigurator("gradient", () -> editedGradient, f -> editedGradient = f, true, config)
                        .layout(layout -> layout.width(220))),
                counted(1, new NumberFunctionConfigurator("random gradient", () -> editedRandom, f -> editedRandom = f, true, config)
                        .layout(layout -> layout.width(300))),
                presetBox.layout(layout -> layout.width(220)));
        return root;
    }

    /** Wraps an editor the way the inspector listens to one: counting the change events that bubble out of it. */
    private UIElement counted(int index, UIElement editor) {
        return new UIElement().addChild(editor).addEventListener(Configurator.CHANGE_EVENT, e -> changes[index]++);
    }

    private GradientColorSelector presetSelector() {
        var found = find(presetBox, GradientColorSelector.class);
        if (found == null) throw new IllegalStateException("no gradient selector in the preset editor");
        return found;
    }

    @Nullable
    private static <T extends UIElement> T find(UIElement root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        for (var child : root.getChildren()) {
            var found = find(child, type);
            if (found != null) return found;
        }
        return null;
    }

    private static NumberFunctionConfig startColorConfig() {
        try {
            return ParticleConfig.class.getDeclaredField("startColor").getAnnotation(NumberFunctionConfig.class);
        } catch (NoSuchFieldException e) {
            throw new IllegalStateException(e);
        }
    }

    private static GradientColorConfigurator gradientConfigurator(TestContext ctx) {
        return ctx.query().type(GradientColorConfigurator.class).one().as(GradientColorConfigurator.class);
    }

    private static RandomGradientColorConfigurator randomConfigurator(TestContext ctx) {
        return ctx.query().type(RandomGradientColorConfigurator.class).one().as(RandomGradientColorConfigurator.class);
    }

    private static UIElement dropdownItem(com.lowdragmc.lowdraglib2.gui.ui.elements.Selector<?> selector, int index) {
        return selector.listView.getChildren().get(index);
    }

    private static float[] emptySpot(TestContext ctx) {
        var screen = ctx.mc().getWindow();
        return new float[]{screen.getGuiScaledWidth() - 12f, screen.getGuiScaledHeight() - 12f};
    }

    private static float[] centreOf(UIElement element) {
        var bounds = ElementBounds.of(element);
        return new float[]{bounds.centerX(), bounds.centerY()};
    }

    /** Press and release at one spot resolved once: menus open or close on the press. */
    private static void clickOn(ScenarioBuilder s, String label, Function<TestContext, float[]> spot) {
        s.step("hover " + label, ctx -> {
            var at = ctx.put("clickAt", spot.apply(ctx));
            ctx.input().moveTo(at[0], at[1]);
        });
        s.step("press " + label, ctx -> {
            var at = ctx.<float[]>get("clickAt");
            ctx.input().mouseDown(at[0], at[1], Keys.MOUSE_LEFT);
        });
        s.step("release " + label, ctx -> {
            var at = ctx.<float[]>get("clickAt");
            ctx.input().mouseUp(at[0], at[1], Keys.MOUSE_LEFT);
        });
    }

    // ---- helpers -----------------------------------------------------------------------------------

    private static ParticleEmitter configured(ParticleEmitter e, String name, Consumer<ParticleConfig> setup) {
        e.setName(name);
        var c = e.config;
        c.setLooping(true);
        c.setDuration(2000);
        c.setStartLifetime(NumberFunction.constant(2000));
        c.setStartSpeed(NumberFunction.constant(0));
        c.setMaxParticles(64);
        c.shape.setShape(new Dot());
        c.emission.setEmissionRate(NumberFunction.constant(0));
        c.setSimulationSpace(ParticleConfig.Space.World);
        setup.accept(c);
        return e;
    }

    private static ParticleEmitter live(TestContext ctx, String name, Consumer<ParticleConfig> setup) {
        var e = configured(new ParticleEmitter(), name, setup);
        e.setLevel(ctx.mc().level);
        e.reset();
        return e;
    }

    private static TileParticle emitOne(ParticleEmitter emitter, EmitParams params) {
        var before = new HashSet<IParticle>(particles(emitter));
        emitter.emit(params, 1);
        emitter.tick();
        for (var p : particles(emitter)) {
            if (!before.contains(p) && p instanceof TileParticle tile) return tile;
        }
        throw new IllegalStateException("no particle spawned on " + emitter.getName());
    }

    private static List<IParticle> particles(ParticleEmitter emitter) {
        var out = new ArrayList<IParticle>();
        for (var queue : emitter.getParticles().values()) out.addAll(queue);
        return out;
    }

    private static ParticleEmitter byName(FX fx, String name) {
        for (var object : fx.getFxData().objects()) {
            if (object instanceof ParticleEmitter e && name.equals(e.getName())) return e;
        }
        throw new IllegalStateException("no emitter " + name);
    }

    /** The emitter's tile renderer (26.1 keeps it on the emitter; 1.21 on the config's render pass). */
    private static TileParticleRenderer tpr(ParticleEmitter emitter) {
        try {
            var method = ParticleEmitter.class.getDeclaredMethod("tileRenderer");
            method.setAccessible(true);
            return (TileParticleRenderer) method.invoke(emitter);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void start(TestContext ctx, FX fx) {
        var player = ctx.mc().player;
        ctx.require("client player exists", player != null);
        Vec3 eye = player.getEyePosition(1f);
        BlockPos bp = BlockPos.containing(eye);
        var exec = new BlockEffectExecutor(fx, player.level(), bp);
        exec.setOffset(eye.x - (bp.getX() + 0.5), eye.y - (bp.getY() + 0.5), eye.z - (bp.getZ() + 0.5));
        exec.setAllowMulti(true);
        exec.start();
        executors.add(exec);
        ctx.require("FX executor started", exec.getRuntime() != null);
    }

    private void stopAll() {
        for (var exec : executors) {
            if (exec.getRuntime() != null) exec.getRuntime().destroy(true);
        }
        executors.clear();
    }

    private ParticleEmitter runtimeEmitter(String name) {
        for (var exec : executors) {
            if (exec.getRuntime() == null) continue;
            for (IFXObject object : exec.getRuntime().objects.values()) {
                if (object instanceof ParticleEmitter e && name.equals(e.getName())) return e;
            }
        }
        throw new IllegalStateException("no running emitter " + name);
    }

    private static int sample(TestContext ctx, ScreenshotCompare img, float right, float up, float depth) {
        var projection = PhotonCameraUtils.levelProjection();
        float nx = right * projection.m00() / depth;
        float ny = up * projection.m11() / depth;
        var whole = img.whole();
        int cx = (int) ((nx * 0.5f + 0.5f) * whole.right());
        int cy = (int) ((0.5f - ny * 0.5f) * whole.bottom());
        var mean = img.mean(new ScreenshotCompare.Region(cx - 3, cy - 3, cx + 3, cy + 3));
        return ((int) mean[0] << 16) | ((int) mean[1] << 8) | (int) mean[2];
    }

    private static final class FreezeScreen extends Screen {
        FreezeScreen() {
            super(Component.empty());
        }

        @Override
        public boolean isPauseScreen() {
            return true;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        }

        @Override
        public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        }
    }

    /** The colour bytes the CPU path writes, one entry a vertex. */
    private static final class ColorCapture implements VertexConsumer {
        final List<int[]> colors = new ArrayList<>();

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            colors.add(new int[]{r, g, b, a});
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            return setColor(argb >> 16 & 0xFF, argb >> 8 & 0xFF, argb & 0xFF, argb >>> 24);
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
}
