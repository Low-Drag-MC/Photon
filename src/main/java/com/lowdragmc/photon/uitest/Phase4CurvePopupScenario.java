package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.SelectorConfigurator;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.DialogSizeStore;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.SplitView;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.uitest.input.Keys;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CurveTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientColorConfigurator;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomGradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.RandomGradientColorConfigurator;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfigurator;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveWrap;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurveConfigurator;
import com.lowdragmc.photon.client.gameobject.emitter.particle.EmitParams;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.InspectorLayout;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static com.lowdragmc.photon.uitest.KilaUiTestKit.*;

/**
 * Curve wrap modes and random-curve crossing on real saves and particles, the floating curve and gradient editors
 * driven by mouse (move, resize, close, reopen where they were left), and the inspector squeezed narrow.
 */
@LDLRegisterClient(name = "phase4_curve_popup", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class Phase4CurvePopupScenario implements UIScenario {
    private static final float EPS = 1e-3f;
    private static final float NARROW = 150;
    /** Too narrow for rows six groups deep (a material slot's blend) to hold label, value and tip side by side. */
    private static final float VERY_NARROW = 110;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(300_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        data(s);
        s.openModularUI("photon editor", ctx -> new ModularUI(UI.of(
                        EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false)
                        .shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("open an empty project", ctx -> editor(ctx).loadProject(FXProject.TYPE.newEmptyProject(), null))
                .frames(5)
                .step("inspect an emitter with curves and gradients", ctx -> {
                    var emitter = new ParticleEmitter();
                    emitter.config.setStartSpeed(new Curve(-2, 2, -2, 2, "duration", "speed", line(0.25f, 0, 0.75f, 1)));
                    emitter.config.setStartLifetime(new RandomCurve(0, 200, 0, 200, "duration", "life time",
                            line(0, 0, 1, 1), line(0, 1, 1, 0)));
                    emitter.config.setStartColor(new RandomGradient());
                    emitter.config.colorOverLifetime.setEnable(true);
                    ctx.put("emitter", emitter);
                    editor(ctx).inspectorView.inspect(emitter);
                })
                .frames(8)
                .step("open every group", KilaUiTestKit::openEveryGroup)
                .frames(5);
        // sizes outlive the session: start from the same ones every run, so a grown popup never meets the screen's edge
        s.step("start every popup from a known size", ctx -> {
            for (var key : POPUP_KEYS) {
                var size = DialogSizeStore.get(key);
                if (size != null) ctx.put("size before:" + key, size);
            }
            DialogSizeStore.put("photon.curve_popup", 300, 150);
            DialogSizeStore.put("photon.random_curve_popup", 300, 150);
            DialogSizeStore.put("photon.gradient_popup", 120, 40);
            DialogSizeStore.put("photon.random_gradient_popup", 260, 40);
        });
        s.teardown("give back the popup sizes the run found", ctx -> {
            for (var key : POPUP_KEYS) {
                var size = ctx.<org.joml.Vector2f>get("size before:" + key);
                if (size != null) DialogSizeStore.put(key, size.x, size.y);
            }
        });
        curvePopup(s);
        otherPopups(s);
        narrowInspector(s);
    }

    private static final String[] POPUP_KEYS = {
            "photon.curve_popup", "photon.random_curve_popup", "photon.gradient_popup", "photon.random_gradient_popup"};

    // ---- saves, particles, the GPU texture

    private static void data(ScenarioBuilder s) {
        s.step("an old save keeps its random curves' band, on particles and in a module switched off", ctx -> {
            var old = crossingEmitter();
            var tag = save(old);
            stripEnvelope(tag);
            tag.putInt("version", 9);
            var fixed = FXHelper.applyVersionFixes(tag);
            ctx.check("the save is brought to the current version", fixed.getInt("version") == FXProject.VERSION,
                    FXProject.VERSION, fixed.getInt("version"));
            var loaded = load(fixed);
            var size = (RandomCurve) loaded.config.sizeOverLifetime.getSize().x;
            ctx.check("the size curve keeps the band", size.isEnvelope(), true, size.isEnvelope());
            var roll = (RandomCurve) loaded.config.rotationOverLifetime.getRoll();
            ctx.check("the switched-off module's curve keeps the band", roll.isEnvelope(), true, roll.isEnvelope());
            var mismatches = particleModeMismatches(loaded, true);
            ctx.check("every particle keeps its place in the band past the crossing", mismatches.isEmpty(), "none", mismatches);

            var resaved = save(loaded);
            var again = load(FXHelper.applyVersionFixes(resaved));
            ctx.check("saving it again keeps the band", ((RandomCurve) again.config.sizeOverLifetime.getSize().x).isEnvelope(),
                    true, false);
        });
        s.step("a new random curve blends from one curve to the other", ctx -> {
            var fresh = crossingEmitter();
            var size = (RandomCurve) fresh.config.sizeOverLifetime.getSize().x;
            ctx.check("a new random curve blends", !size.isEnvelope(), false, size.isEnvelope());
            var loaded = load(FXHelper.applyVersionFixes(save(fresh)));
            var loadedSize = (RandomCurve) loaded.config.sizeOverLifetime.getSize().x;
            ctx.check("and still does after a save", !loadedSize.isEnvelope(), false, loadedSize.isEnvelope());
            var mismatches = particleModeMismatches(loaded, false);
            ctx.check("every particle follows its own curve through the crossing", mismatches.isEmpty(), "none", mismatches);
            var asEnvelope = particleModeMismatches(loaded, true);
            ctx.check("which is not the band", !asEnvelope.isEmpty(), "some differ", "all match the band");
        });
        s.step("wrap modes sample past the last key on the CPU and survive a save", ctx -> {
            var emitter = new ParticleEmitter();
            var speed = new Curve(0, 10, 0, 10, "duration", "speed", line(0.25f, 0, 0.75f, 1));
            speed.setPreWrap(CurveWrap.PingPong);
            speed.setPostWrap(CurveWrap.Loop);
            emitter.config.setStartSpeed(speed);
            var loaded = (Curve) load(FXHelper.applyVersionFixes(save(emitter))).config.getStartSpeed();
            ctx.check("the wrap modes load back", loaded.getPreWrap() == CurveWrap.PingPong && loaded.getPostWrap() == CurveWrap.Loop,
                    "PingPong/Loop", loaded.getPreWrap() + "/" + loaded.getPostWrap());
            // 0.9 loops to 0.4 and 0.1 ping-pongs to 0.4: 3 either way; clamped they would be 10 and 0
            ctx.check("loop after the last key", near(loaded.get(0.9f, () -> 0f), 3f), 3f, loaded.get(0.9f, () -> 0f));
            ctx.check("ping-pong before the first key", near(loaded.get(0.1f, () -> 0f), 3f), 3f, loaded.get(0.1f, () -> 0f));
            ctx.check("loop well past the end", near(loaded.get(2.1f, () -> 0f), 7f), 7f, loaded.get(2.1f, () -> 0f));
        });
        s.step("a shader's curve texture holds the wrapped curve", ctx -> {
            try (var texture = new CurveTexture(64, 2)) {
                var looped = new Curve(0, 1, 0, 1, "x", "y", line(0.25f, 0, 0.75f, 1));
                looped.setPostWrap(CurveWrap.Loop);
                var clamped = new Curve(0, 1, 0, 1, "x", "y", line(0.25f, 0, 0.75f, 1));
                texture.addCurve(looped);
                texture.addCurve(clamped);
                var gpu = readBack(texture.getCurveTexture().getId(), 64, 2);
                var mismatches = new ArrayList<String>();
                for (int row = 0; row < 2; row++) {
                    var curve = row == 0 ? looped : clamped;
                    for (int x = 0; x < 64; x++) {
                        int expected = Math.clamp((int) (curve.sampleY(x / 63f) * 255), 0, 255);
                        int actual = gpu[(row * 64 + x) * 4] & 0xFF;
                        if (Math.abs(expected - actual) > 1) mismatches.add(row + ":" + x + " " + expected + "!=" + actual);
                    }
                }
                ctx.check("the texture on the GPU matches the curve", mismatches.isEmpty(), "none", mismatches);
                int loopedEnd = gpu[63 * 4] & 0xFF;
                int clampedEnd = gpu[(64 + 63) * 4] & 0xFF;
                ctx.check("past the last key the looped row starts over", Math.abs(loopedEnd - 127) <= 1, 127, loopedEnd);
                ctx.check("the clamped row holds the last key", clampedEnd == 255, 255, clampedEnd);
            }
        });
    }

    /** Two random curves that cross halfway: A rises 0 -> 1, B falls 1 -> 0. */
    private static ParticleEmitter crossingEmitter() {
        var emitter = new ParticleEmitter();
        emitter.config.setDuration(100);
        emitter.config.setLooping(false);
        emitter.config.setStartLifetime(NumberFunction.constant(40));
        emitter.config.setStartSize(new NumberFunction3(1, 1, 1));
        emitter.config.emission.setEmissionRate(NumberFunction.constant(0));
        emitter.config.sizeOverLifetime.setEnable(true);
        emitter.config.sizeOverLifetime.setSize(new NumberFunction3(crossing(), crossing(), crossing()));
        emitter.config.rotationOverLifetime.setEnable(false);
        emitter.config.rotationOverLifetime.setRoll(crossing());
        return emitter;
    }

    private static RandomCurve crossing() {
        return new RandomCurve(0, 1, 0, 1, "lifetime", "size", line(0, 0, 1, 1), line(0, 1, 1, 0));
    }

    private static ECBCurves line(float x0, float y0, float x1, float y1) {
        float dx = x1 - x0, dy = y1 - y0;
        return new ECBCurves(x0, y0, x0 + dx / 3f, y0 + dy / 3f, x0 + dx * 2f / 3f, y0 + dy * 2f / 3f, x1, y1);
    }

    /**
     * Each particle's size at a quarter and three quarters of its life, from its own random draw: in the band it is
     * the same at both (its place between the lower and higher curve), blending A to B the two add up to 1.
     */
    private static List<String> particleModeMismatches(ParticleEmitter emitter, boolean envelope) {
        emitter.reset();
        for (int i = 0; i < 8; i++) emitter.emit(EmitParams.create().position(0f, 0f, 0f).velocity(0f, 0f, 0f));
        emitter.tick();
        var runtimeSize = emitter.runtime().sizeOverLifetime.size.get();
        var out = new ArrayList<String>();
        List<TileParticle> tiles = UnityParticlesFixesScenario.tiles(emitter);
        if (tiles.size() < 8) out.add("only " + tiles.size() + " particles");
        for (var tile : tiles) {
            float early = runtimeSize.get(0.25f, () -> tile.getMemRandom("sol0")).x;
            float late = runtimeSize.get(0.75f, () -> tile.getMemRandom("sol0")).x;
            boolean ok = envelope ? Math.abs(early - late) < EPS : Math.abs(early + late - 1f) < EPS;
            if (!ok) out.add("%.4f/%.4f".formatted(early, late));
        }
        return out;
    }

    private static CompoundTag save(ParticleEmitter emitter) {
        var fx = new FX();
        fx.getFxData().objects().add(emitter);
        return fx.serializeNBT(Platform.getFrozenRegistry());
    }

    private static ParticleEmitter load(CompoundTag tag) {
        var fx = new FX();
        fx.deserializeNBT(Platform.getFrozenRegistry(), tag);
        return (ParticleEmitter) fx.getFxData().objects().getFirst();
    }

    /** What a save made before random curves could cross looked like: no envelope key anywhere. */
    private static void stripEnvelope(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            compound.remove("envelope");
            for (var key : compound.getAllKeys()) stripEnvelope(compound.get(key));
        } else if (tag instanceof ListTag list) {
            for (var element : list) stripEnvelope(element);
        }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < EPS;
    }

    private static byte[] readBack(int textureId, int width, int height) {
        RenderSystem.assertOnRenderThread();
        var buffer = MemoryUtil.memAlloc(width * height * 4);
        try {
            RenderSystem.bindTexture(textureId);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
            var out = new byte[width * height * 4];
            buffer.get(out);
            return out;
        } finally {
            MemoryUtil.memFree(buffer);
        }
    }

    // ---- the curve popup, by mouse

    private static void curvePopup(ScenarioBuilder s) {
        clickOn(s, "the start speed curve", ctx -> curveConfigurator(ctx).curvePreview);
        s.frames(3).step("the curve editor opens with a header", ctx -> {
            var frame = curveConfigurator(ctx).frame;
            ctx.require("the popup is open", frame.popup.getParent() != null);
            ctx.check("it has a header with its title", shown(frame.header) && frame.popup.getChildren().getFirst() == frame.header,
                    "header first", frame.popup.getChildren().getFirst());
            ctx.put("opened", rect(frame.popup));
        });

        drag(s, "the header", ctx -> {
            var header = ElementBounds.of(curveConfigurator(ctx).frame.header);
            return new float[]{header.x() + 30, header.centerY(), -180, -20};
        });
        s.step("dragging the header moves the popup", ctx -> {
            var before = ctx.<float[]>get("opened");
            var after = rect(curveConfigurator(ctx).frame.popup);
            ctx.check("moved by the drag", near(after[0] - before[0], -180) && near(after[1] - before[1], -20),
                    "-180,-20", (after[0] - before[0]) + "," + (after[1] - before[1]));
            ctx.check("the size stays", near(after[2], before[2]) && near(after[3], before[3]),
                    before[2] + "x" + before[3], after[2] + "x" + after[3]);
            ctx.put("moved", after);
        });

        drag(s, "the bottom-right corner", ctx -> {
            var popup = ElementBounds.of(curveConfigurator(ctx).frame.popup);
            return new float[]{popup.right() - 1, popup.bottom() - 1, 40, 30};
        });
        s.step("dragging the corner resizes it", ctx -> {
            var before = ctx.<float[]>get("moved");
            var after = rect(curveConfigurator(ctx).frame.popup);
            ctx.check("the top-left stays", near(after[0], before[0]) && near(after[1], before[1]),
                    before[0] + "," + before[1], after[0] + "," + after[1]);
            ctx.check("grown by the drag", near(after[2] - before[2], 40) && near(after[3] - before[3], 30),
                    "40x30", (after[2] - before[2]) + "x" + (after[3] - before[3]));
            ctx.put("resized", after);
        });

        drag(s, "the left edge", ctx -> {
            var popup = ElementBounds.of(curveConfigurator(ctx).frame.popup);
            return new float[]{popup.x() + 1, popup.centerY(), 20, 0};
        });
        s.step("dragging the left edge moves that edge only", ctx -> {
            var before = ctx.<float[]>get("resized");
            var after = rect(curveConfigurator(ctx).frame.popup);
            ctx.check("the left edge follows", near(after[0] - before[0], 20), 20, after[0] - before[0]);
            ctx.check("the right edge stays", near(after[0] + after[2], before[0] + before[2]),
                    before[0] + before[2], after[0] + after[2]);
            ctx.check("the height stays", near(after[3], before[3]), before[3], after[3]);
            ctx.put("left", after);
        });

        drag(s, "the corner far inwards", ctx -> {
            var popup = ElementBounds.of(curveConfigurator(ctx).frame.popup);
            return new float[]{popup.right() - 1, popup.bottom() - 1, -1000, -1000};
        });
        s.step("it stops at its least size", ctx -> {
            var after = rect(curveConfigurator(ctx).frame.popup);
            ctx.check("no smaller than 200x110", near(after[2], 200) && near(after[3], 110), "200x110",
                    after[2] + "x" + after[3]);
        });
        drag(s, "the corner back out", ctx -> {
            var popup = ElementBounds.of(curveConfigurator(ctx).frame.popup);
            var left = ctx.<float[]>get("left");
            return new float[]{popup.right() - 1, popup.bottom() - 1, left[2] - popup.width(), left[3] - popup.height()};
        });
        s.frames(3).screenshot("curve_popup_resized").step("the graph and the wrap row fill the new size", ctx -> {
            var configurator = curveConfigurator(ctx);
            var popup = rect(configurator.frame.popup);
            var graph = rect(configurator.curveGraph);
            ctx.check("the graph grew with the popup", graph[2] > popup[2] - 80 && graph[3] > popup[3] - 70,
                    "about the popup's size", graph[2] + "x" + graph[3]);
            ctx.put("left", popup);
        });

        clickOn(s, "the post wrap selector", ctx -> wrapSelector(ctx, 1).selector);
        s.waitUntil("the wrap dropdown is open", ctx -> selectorEntry(ctx, "Loop") != null).frames(2);
        clickOn(s, "Loop", ctx -> selectorEntry(ctx, "Loop"));
        s.frames(3).step("choosing a wrap mode keeps the popup open and sets the curve", ctx -> {
            var configurator = curveConfigurator(ctx);
            var curve = (Curve) ctx.<ParticleEmitter>get("emitter").config.getStartSpeed();
            ctx.check("the curve loops after its last key", curve.getPostWrap() == CurveWrap.Loop, CurveWrap.Loop,
                    curve.getPostWrap());
            ctx.check("the popup is still open", configurator.frame.popup.getParent() != null, "open", "closed");
        });
        s.screenshot("curve_popup_loop");

        clickOn(s, "the empty top bar, outside the popup", ctx -> editor(ctx).topPlaceholder);
        s.frames(3).step("a click outside closes it", ctx -> ctx.check("closed",
                curveConfigurator(ctx).frame.popup.getParent() == null, "closed", "open"));
        clickOn(s, "the start speed curve again", ctx -> curveConfigurator(ctx).curvePreview);
        s.frames(3).step("it reopens where and as large as it was left", ctx -> {
            var configurator = curveConfigurator(ctx);
            ctx.require("open again", configurator.frame.popup.getParent() != null);
            var left = ctx.<float[]>get("left");
            var now = rect(configurator.frame.popup);
            ctx.check("same place", near(now[0], left[0]) && near(now[1], left[1]), left[0] + "," + left[1],
                    now[0] + "," + now[1]);
            ctx.check("same size", near(now[2], left[2]) && near(now[3], left[3]), left[2] + "x" + left[3],
                    now[2] + "x" + now[3]);
            var stored = DialogSizeStore.get("photon.curve_popup");
            ctx.check("the size is stored for later sessions", stored != null && near(stored.x, left[2]) && near(stored.y, left[3]),
                    left[2] + "x" + left[3], stored);
        });
        clickOn(s, "the empty top bar to close it", ctx -> editor(ctx).topPlaceholder);
    }

    private static void otherPopups(ScenarioBuilder s) {
        clickOn(s, "the start lifetime random curve", ctx -> randomCurveConfigurator(ctx).curvePreview);
        s.frames(3).step("the random curve editor has the same frame and the crossing switch", ctx -> {
            var configurator = randomCurveConfigurator(ctx);
            ctx.require("open", configurator.frame.popup.getParent() != null);
            ctx.check("a header", shown(configurator.frame.header), "shown", "hidden");
            var envelope = label(ctx, "Envelope");
            ctx.check("the envelope switch is offered, off for a new curve", envelope != null
                    && !((RandomCurve) ctx.<ParticleEmitter>get("emitter").config.getStartLifetime()).isEnvelope(),
                    "shown, off", envelope);
            ctx.put("random", rect(configurator.frame.popup));
        });
        s.screenshot("random_curve_popup");
        drag(s, "the random curve's bottom-right corner", ctx -> {
            var popup = ElementBounds.of(randomCurveConfigurator(ctx).frame.popup);
            return new float[]{popup.right() - 1, popup.bottom() - 1, 30, 20};
        });
        s.step("it resizes on its own", ctx -> {
            var before = ctx.<float[]>get("random");
            var after = rect(randomCurveConfigurator(ctx).frame.popup);
            ctx.check("grown", near(after[2] - before[2], 30) && near(after[3] - before[3], 20), "30x20",
                    (after[2] - before[2]) + "x" + (after[3] - before[3]));
            var curve = DialogSizeStore.get("photon.curve_popup");
            var random = DialogSizeStore.get("photon.random_curve_popup");
            ctx.check("remembered as its own size", random != null && near(random.x, after[2]) && near(random.y, after[3]),
                    after[2] + "x" + after[3], random);
            ctx.check("the curve editor's size is kept apart", curve != null && random != null
                    && !(near(curve.x, random.x) && near(curve.y, random.y)), "two sizes", curve + " / " + random);
        });
        clickOn(s, "the empty top bar to close the random curve", ctx -> editor(ctx).topPlaceholder);

        clickOn(s, "the color over lifetime gradient", ctx -> gradientConfigurator(ctx).colorPreview);
        s.frames(3).step("the gradient editor opens framed", ctx -> {
            var configurator = gradientConfigurator(ctx);
            ctx.require("open", configurator.frame.popup.getParent() != null);
            ctx.check("a header", shown(configurator.frame.header), "shown", "hidden");
            ctx.put("gradient", rect(configurator.frame.popup));
        });
        drag(s, "the gradient's header", ctx -> {
            var header = ElementBounds.of(gradientConfigurator(ctx).frame.header);
            return new float[]{header.x() + 20, header.centerY(), -120, -30};
        });
        s.step("dragging the gradient's header moves it", ctx -> {
            var before = ctx.<float[]>get("gradient");
            var after = rect(gradientConfigurator(ctx).frame.popup);
            ctx.check("moved", near(after[0] - before[0], -120) && near(after[1] - before[1], -30), "-120,-30",
                    (after[0] - before[0]) + "," + (after[1] - before[1]));
            ctx.put("gradient", after);
        });
        drag(s, "the gradient's right edge", ctx -> {
            var popup = ElementBounds.of(gradientConfigurator(ctx).frame.popup);
            return new float[]{popup.right() - 1, popup.centerY(), 60, 0};
        });
        // the picker is only drawn for a selected stop
        clickOn(s, "the gradient's first colour stop",
                ctx -> gradientConfigurator(ctx).gradientSelector.rgbIndicatorContainer.getChildren().getFirst());
        s.frames(3).screenshot("gradient_popup").step("the gradient editor widens and its content follows", ctx -> {
            var configurator = gradientConfigurator(ctx);
            var before = ctx.<float[]>get("gradient");
            var after = rect(configurator.frame.popup);
            ctx.check("the left edge stays", near(after[0], before[0]), before[0], after[0]);
            ctx.check("wider", near(after[2] - before[2], 60), 60, after[2] - before[2]);
            var picker = rect(configurator.gradientSelector.colorSelector.pickerContainer);
            ctx.check("the colour picker spans the new width", picker[2] > after[2] - 20, after[2] - 8, picker[2]);
            ctx.check("a clicked stop opens the picker inside the frame", configurator.frame.popup.getParent() != null
                    && configurator.gradientSelector.colorSelector.colorPreview.isVisible(), "open, picker shown",
                    configurator.frame.popup.getParent() != null ? "picker hidden" : "closed");
            var mui = configurator.frame.popup.getModularUI();
            ctx.check("still on screen", mui != null && after[1] >= -0.5f && after[1] + after[3] <= mui.getScreenHeight() + 0.5f,
                    "inside", after[1] + ".." + (after[1] + after[3]));
            ctx.put("gradient", after);
        });
        clickOn(s, "the empty top bar to close the gradient", ctx -> editor(ctx).topPlaceholder);
        clickOn(s, "the gradient again", ctx -> gradientConfigurator(ctx).colorPreview);
        s.frames(3).step("the gradient editor reopens where it was left", ctx -> {
            var configurator = gradientConfigurator(ctx);
            var left = ctx.<float[]>get("gradient");
            var now = rect(configurator.frame.popup);
            ctx.check("same place and width", near(now[0], left[0]) && near(now[1], left[1]) && near(now[2], left[2]),
                    left[0] + "," + left[1] + " " + left[2], now[0] + "," + now[1] + " " + now[2]);
        });
        clickOn(s, "the empty top bar to close the gradient again", ctx -> editor(ctx).topPlaceholder);

        clickOn(s, "the start color random gradient", ctx -> randomGradientConfigurator(ctx).colorPreview);
        clickOn(s, "the first gradient's first colour stop",
                ctx -> randomGradientConfigurator(ctx).gradientSelector0.rgbIndicatorContainer.getChildren().getFirst());
        s.frames(3).screenshot("random_gradient_popup").step("the random gradient editor has its header on its own line", ctx -> {
            var configurator = randomGradientConfigurator(ctx);
            ctx.require("open", configurator.frame.popup.getParent() != null);
            var header = rect(configurator.frame.header);
            var first = rect(configurator.gradientSelector0);
            ctx.check("the two gradients sit under the header", first[1] >= header[1] + header[3] - 0.5f,
                    "below " + (header[1] + header[3]), first[1]);
        });
        clickOn(s, "the empty top bar to close the random gradient", ctx -> editor(ctx).topPlaceholder);
        s.frames(2).step("every popup is closed", ctx -> ctx.check("none open",
                ctx.query().type(UIElement.class).list().stream().noneMatch(ref -> isOpenPopup(ref.element())),
                "none", "one is open"));
    }

    private static boolean isOpenPopup(UIElement element) {
        return element.getParent() != null && element.getChildren().stream().anyMatch(c -> c.hasClass("__photon-popup_header__"));
    }

    // ---- the inspector, narrow

    private static void narrowInspector(ScenarioBuilder s) {
        s.step("inspect an emitter with many modules on", ctx -> {
            var emitter = new ParticleEmitter();
            emitter.config.setStartLifetime(crossing());
            emitter.config.colorOverLifetime.setEnable(true);
            emitter.config.sizeOverLifetime.setEnable(true);
            emitter.config.rotationOverLifetime.setEnable(true);
            emitter.config.velocityOverLifetime.setEnable(true);
            emitter.config.noise.setEnable(true);
            emitter.config.trails.setEnable(true);
            ctx.put("wide_emitter", emitter);
            editor(ctx).inspectorView.inspect(emitter);
        }).frames(8).step("open every group", KilaUiTestKit::openEveryGroup).frames(8);
        s.step("the inspector carries the responsive layout", ctx -> ctx.check("styled",
                editor(ctx).inspectorView.hasClass(InspectorLayout.CLASS), true, false));
        s.screenshot("inspector_wide");
        s.step("at its usual width every row holds its value", ctx -> {
            ctx.log("the inspector's usual width: " + (viewport(editor(ctx))[1] - viewport(editor(ctx))[0]));
            var spilled = spilled(editor(ctx));
            ctx.check("nothing spills out of its row", spilled.isEmpty(), "none", spilled.size() > 12 ? spilled.subList(0, 12) : spilled);
        });
        s.step("squeeze the inspector", ctx -> {
            ctx.put("split", setInspectorWidth(editor(ctx), NARROW));
        }).frames(10);
        s.step("the inspector is narrow", ctx -> {
            float width = viewport(editor(ctx))[1] - viewport(editor(ctx))[0];
            ctx.check("about " + NARROW + " wide", width < NARROW + 10, NARROW, width);
        });
        s.step("scroll to the top", ctx -> scroller(editor(ctx)).verticalScroller.setNormalizedValue(0)).frames(3);
        s.screenshot("inspector_narrow_top");
        s.step("scroll to the middle", ctx -> scroller(editor(ctx)).verticalScroller.setNormalizedValue(0.5f)).frames(3);
        s.screenshot("inspector_narrow_middle");
        s.step("nothing in the inspector reaches past its edge", ctx -> {
            var clipped = clipped(editor(ctx));
            ctx.check("every row fits", clipped.isEmpty(), "none", clipped.size() > 12 ? clipped.subList(0, 12) : clipped);
        });
        s.step("labels give way to their values", ctx -> {
            var squeezed = new ArrayList<String>();
            int cut = 0;
            for (var row : rows(editor(ctx))) {
                if (row instanceof ConfiguratorGroup || !shown(row.label) || !shown(row.inlineContainer)
                        || row.getParent() == null || !row.getParent().hasClass("__configurator-group_container__")) continue;
                if (row.inlineContainer.getSizeWidth() < InspectorLayout.VALUE_MIN_WIDTH - 0.5f) {
                    squeezed.add(row.getLabel().getString() + " " + row.inlineContainer.getSizeWidth());
                }
                if (row.label.getSizeWidth() + 0.5f < row.label.getFont().width(row.getLabel())) cut++;
            }
            ctx.check("every value keeps " + InspectorLayout.VALUE_MIN_WIDTH, squeezed.isEmpty(), "none", squeezed);
            ctx.check("some labels are cut for it", cut > 0, "> 0", cut);
            var spilled = spilled(editor(ctx));
            ctx.check("nothing spills out of its row", spilled.isEmpty(), "none", spilled.size() > 12 ? spilled.subList(0, 12) : spilled);
        });
        s.step("a title too long for its row is clipped and scrolls on hover", ctx -> {
            var loose = looseTitles(editor(ctx));
            ctx.check("every cut title", loose.isEmpty(), "none", loose);
        });
        s.step("squeeze it further", ctx -> {
            var split = ctx.<float[]>get("split");
            restoreSplit(editor(ctx), split);
            setInspectorWidth(editor(ctx), VERY_NARROW);
        }).frames(10);
        s.step("scroll to the top again", ctx -> scroller(editor(ctx)).verticalScroller.setNormalizedValue(0)).frames(3);
        s.screenshot("inspector_very_narrow");
        s.step("very narrow, values still stay in their rows and cut titles still scroll", ctx -> {
            float width = viewport(editor(ctx))[1] - viewport(editor(ctx))[0];
            ctx.check("about " + VERY_NARROW + " wide", width < VERY_NARROW + 10, VERY_NARROW, width);
            var spilled = spilled(editor(ctx));
            ctx.check("nothing spills out of its row", spilled.isEmpty(), "none", spilled.size() > 12 ? spilled.subList(0, 12) : spilled);
            var loose = looseTitles(editor(ctx));
            ctx.check("every cut title", loose.isEmpty(), "none", loose);
        });
        s.step("give the inspector its width back", ctx -> {
            var split = ctx.<float[]>get("split");
            restoreSplit(editor(ctx), split);
        }).frames(5);
    }

    // ---- helpers

    private static CurveConfigurator curveConfigurator(TestContext ctx) {
        return only(ctx, CurveConfigurator.class);
    }

    private static RandomCurveConfigurator randomCurveConfigurator(TestContext ctx) {
        return only(ctx, RandomCurveConfigurator.class);
    }

    private static GradientColorConfigurator gradientConfigurator(TestContext ctx) {
        return only(ctx, GradientColorConfigurator.class);
    }

    private static RandomGradientColorConfigurator randomGradientConfigurator(TestContext ctx) {
        return only(ctx, RandomGradientColorConfigurator.class);
    }

    private static <T extends UIElement> T only(TestContext ctx, Class<T> type) {
        return ctx.query().type(type).list().stream().map(ref -> ref.as(type)).filter(KilaUiTestKit::shown)
                .findFirst().orElseThrow(() -> new IllegalStateException("no " + type.getSimpleName()));
    }

    @SuppressWarnings("unchecked")
    private static SelectorConfigurator<CurveWrap> wrapSelector(TestContext ctx, int index) {
        return (SelectorConfigurator<CurveWrap>) curveConfigurator(ctx).frame.popup.selfAndAllChildren()
                .filter(e -> e instanceof SelectorConfigurator<?>).skip(index).findFirst().orElseThrow();
    }

    /** {x, y, width, height} as laid out. */
    private static float[] rect(UIElement element) {
        return new float[]{element.getPositionX(), element.getPositionY(), element.getSizeWidth(), element.getSizeHeight()};
    }

    /** Press at {@code {x, y}}, pull a little, then by {@code {dx, dy}}, and let go: what a hand does. */
    private static void drag(ScenarioBuilder s, String what, Function<TestContext, float[]> from) {
        s.step("press on " + what, ctx -> {
            var at = ctx.put("dragFrom", from.apply(ctx));
            ctx.input().moveTo(at[0], at[1]);
            ctx.input().mouseDown(at[0], at[1], Keys.MOUSE_LEFT);
        });
        s.step("pull " + what, ctx -> {
            var at = ctx.<float[]>get("dragFrom");
            ctx.input().dragTo(at[0] + Math.signum(at[2]) * 3, at[1] + Math.signum(at[3]) * 3, Keys.MOUSE_LEFT);
        });
        s.step("drag " + what, ctx -> {
            var at = ctx.<float[]>get("dragFrom");
            ctx.input().dragTo(at[0] + at[2], at[1] + at[3], Keys.MOUSE_LEFT);
        });
        s.step("let go of " + what, ctx -> {
            var at = ctx.<float[]>get("dragFrom");
            ctx.input().mouseUp(at[0] + at[2], at[1] + at[3], Keys.MOUSE_LEFT);
        });
        s.frames(3);
    }

    private static ScrollerView scroller(FXEditor editor) {
        return editor.inspectorView.selfAndAllChildren().filter(e -> e instanceof ScrollerView)
                .map(e -> (ScrollerView) e).findFirst().orElseThrow();
    }

    /** {left, right} of what the inspector shows. */
    private static float[] viewport(FXEditor editor) {
        var port = scroller(editor).viewPort;
        return new float[]{port.getPositionX(), port.getPositionX() + port.getSizeWidth()};
    }

    private static List<Configurator> rows(FXEditor editor) {
        return scroller(editor).viewContainer.selfAndAllChildren().filter(e -> e instanceof Configurator)
                .map(e -> (Configurator) e).filter(KilaUiTestKit::shown).toList();
    }

    /** Every shown element of the inspector that sticks out past either side of it, with the row it is in. */
    private static List<String> clipped(FXEditor editor) {
        var bounds = viewport(editor);
        var out = new ArrayList<String>();
        scroller(editor).viewContainer.selfAndAllChildren().forEach(e -> {
            if (e.getSizeWidth() < 0.5f || !shown(e)) return;
            float left = e.getPositionX(), right = left + e.getSizeWidth();
            if (right > bounds[1] + 0.5f || left < bounds[0] - 0.5f) {
                var row = e.getFirstAncestorOfType(Configurator.class);
                out.add("%s in '%s' [%.1f..%.1f]%s".formatted(e.getClass().getSimpleName(),
                        row == null ? "?" : row.getLabel().getString(), left, right, row == null ? "" : widths(row)));
            }
        });
        return out;
    }

    /** Titles cut by their row that would spill over its value or fail to scroll on hover. */
    private static List<String> looseTitles(FXEditor editor) {
        var out = new ArrayList<String>();
        for (var row : rows(editor)) {
            var label = row.label;
            if (!shown(label) || label.getContentWidth() + 0.5f >= label.getFont().width(row.getLabel())) continue;
            if (label.getTextStyle().textWrap() != TextWrap.HOVER_ROLL || label.getStyle().overflowVisible()) {
                out.add(row.getLabel().getString());
            }
        }
        return out;
    }

    /** The row's width and its line's parts, to tell what keeps a row from fitting. */
    private static String widths(Configurator row) {
        var sb = new StringBuilder(" row %.1f@%.1f:".formatted(row.getSizeWidth(), row.getPositionX()));
        for (var part : row.lineContainer.getChildren()) {
            if (shown(part)) sb.append(" %s %.1f".formatted(part.getClass().getSimpleName(), part.getSizeWidth()));
        }
        int depth = 0;
        for (var e = row.getParent(); e != null; e = e.getParent()) if (e instanceof ConfiguratorGroup) depth++;
        return sb.append(" depth ").append(depth).toString();
    }

    /** Parts of a value lying above or below the row it is in, as a row too short for a value that wraps leaves them. */
    private static List<String> spilled(FXEditor editor) {
        var out = new ArrayList<String>();
        for (var row : rows(editor)) {
            if (row instanceof ConfiguratorGroup) continue;
            float top = row.getPositionY() - 1, bottom = row.getPositionY() + row.getSizeHeight() + 1;
            row.inlineContainer.selfAndAllChildren().filter(KilaUiTestKit::shown).forEach(e -> {
                if (e.getSizeHeight() < 0.5f) return;
                if (e.getPositionY() < top || e.getPositionY() + e.getSizeHeight() > bottom) {
                    out.add("%s in '%s' [%.1f..%.1f] row [%.1f..%.1f]".formatted(e.getClass().getSimpleName(),
                            row.getLabel().getString(), e.getPositionY(), e.getPositionY() + e.getSizeHeight(), top + 1, bottom - 1));
                }
            });
        }
        return out;
    }

    /** Sets the split holding the inspector so it is {@code width} wide; returns {percentage, which split} to restore. */
    @Nullable
    private static float[] setInspectorWidth(FXEditor editor, float width) {
        var inspector = editor.inspectorView;
        int depth = 0;
        for (var e = inspector.getParent(); e != null; e = e.getParent(), depth++) {
            if (e instanceof SplitView.Horizontal split && split.isAncestorOf(inspector)) {
                float before = split.getPercentage();
                float total = split.getSizeWidth();
                float share = 100f * width / total;
                split.setPercentage(split.second.isAncestorOf(inspector) ? 100 - share : share);
                return new float[]{before, depth};
            }
        }
        return null;
    }

    private static void restoreSplit(FXEditor editor, @Nullable float[] saved) {
        if (saved == null) return;
        int depth = 0;
        for (var e = editor.inspectorView.getParent(); e != null; e = e.getParent(), depth++) {
            if (depth == (int) saved[1] && e instanceof SplitView.Horizontal split) {
                split.setPercentage(saved[0]);
                return;
            }
        }
    }
}
