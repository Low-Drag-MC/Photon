package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.render.MaterialPreviewRenderer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Material preview targets dropped while the GUI may still draw them (a live slot resized or gone stale, a tile
 * evicted) are released a frame later rather than under the draw, and none outlive the idle release. Issue #72: a
 * live slot resized in fullscreen crashed the game with "Texture view Sampler0 has been closed!".
 */
@LDLRegisterClient(name = "material_preview_release", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class MaterialPreviewReleaseScenario implements UIScenario {
    private static final Identifier TEXTURE = Photon.id("textures/particle/circle.png");
    private static final float SMALL = 40;
    private static final float LARGE = 90;
    private static final int MAX_ENTRIES = 64;
    private static final int TILES = MAX_ENTRIES + 8;

    private final IMaterial resized = new TextureMaterial(TEXTURE);
    private final AtomicBoolean broken = new AtomicBoolean();
    private final IMaterial failing = new TextureMaterial(TEXTURE) {
        @Override
        public RenderType getPreviewRenderType(MaterialSetting setting, PrimitiveTopology mode) {
            return broken.get() ? null : super.getPreviewRenderType(setting, mode);
        }
    };
    private final List<IMaterial> tiles = new ArrayList<>();
    /** Every target the scenario saw: all of them must be closed once the previews are idle. */
    private final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    private UIElement resizedSlot;
    @Nullable
    private Object previous;
    private List<Object> cachedBefore = List.of();

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor", "material").requiresWorld(true)
                .defaultTimeoutMs(15_000).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.openModularUI("a live slot", ctx -> {
                    resizedSlot = slot(MaterialPreviewRenderer.livePreviewOf(resized), SMALL);
                    return ui(resizedSlot);
                })
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the live target exists", ctx -> track(live().get(resized)) != null)
                .repeat(3, r -> r
                        .step("grow the slot", ctx -> resize(LARGE))
                        .frames(3)
                        .step("rebuilt larger, the old target released", ctx -> checkRebuilt(ctx, true))
                        .step("shrink the slot", ctx -> resize(SMALL))
                        .frames(3)
                        .step("rebuilt smaller, the old target released", ctx -> checkRebuilt(ctx, false)))

                .openModularUI("a live slot whose material stops rendering",
                        ctx -> ui(slot(MaterialPreviewRenderer.livePreviewOf(failing), SMALL)))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the live target exists", ctx -> (previous = track(live().get(failing))) != null)
                .step("break the material", ctx -> broken.set(true))
                .waitUntil("its stale target is dropped while still drawn", ctx -> !live().containsKey(failing))
                .frames(2)
                .step("the dropped target was released", ctx ->
                        ctx.check("the dropped target is closed", isClosed(ctx, previous)))
                .step("fix the material", ctx -> broken.set(false))
                .waitUntil("it renders again after the backoff", ctx -> track(live().get(failing)) != null)

                .openModularUI("more tiles than the cache holds", ctx -> {
                    for (int i = 0; i < TILES; i++) tiles.add(new TextureMaterial(TEXTURE));
                    return ui(tiles.stream()
                            .map(material -> slot(MaterialPreviewRenderer.previewOf(material), 12))
                            .toArray(UIElement[]::new));
                })
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the cache is full", ctx -> cache().size() == MAX_ENTRIES)
                .step("remember the cached targets", ctx -> {
                    cachedBefore = new ArrayList<>(cache().values());
                    cachedBefore.forEach(this::track);
                })
                .frames(10)
                .step("evicted targets were released", ctx -> {
                    var cached = cache();
                    ctx.check("the cache stays at its cap", cached.size() <= MAX_ENTRIES, MAX_ENTRIES, cached.size());
                    var current = Collections.newSetFromMap(new IdentityHashMap<>());
                    current.addAll(cached.values());
                    var evicted = cachedBefore.stream().filter(entry -> !current.contains(entry)).toList();
                    ctx.check("tiles were evicted while on screen", !evicted.isEmpty());
                    ctx.check("every evicted target is closed or queued for the next frame", evicted.stream()
                            .allMatch(entry -> isClosed(ctx, entry) || releaseQueue().contains(entry)));
                    cached.values().forEach(this::track);
                })

                .closeScreen()
                .waitUntil("everything is released once idle", ctx ->
                        cache().isEmpty() && live().isEmpty() && releaseQueue().isEmpty())
                .step("no target outlived its use", ctx -> {
                    var open = seen.stream().filter(entry -> !isClosed(ctx, entry)).count();
                    ctx.check("every target seen is closed", open == 0, 0, open);
                })

                .teardown("close the screen", ctx -> ctx.mc().gui.setScreen(null))
                .teardown("restore the material", ctx -> broken.set(false));
    }

    private void resize(float size) {
        previous = live().get(resized);
        resizedSlot.layout(layout -> {
            layout.width(size);
            layout.height(size);
        });
    }

    private void checkRebuilt(TestContext ctx, boolean larger) {
        var current = track(live().get(resized));
        ctx.require("the live target exists", current != null && previous != null);
        int before = ctx.getField(previous, "size");
        int after = ctx.getField(current, "size");
        ctx.check("the live target was rebuilt at the new size", larger ? after > before : after < before,
                (larger ? "> " : "< ") + before, after);
        ctx.check("the replaced target is closed", isClosed(ctx, previous));
    }

    @Nullable
    private Object track(@Nullable Object entry) {
        if (entry != null) seen.add(entry);
        return entry;
    }

    private static boolean isClosed(TestContext ctx, Object entry) {
        return ctx.<GpuTexture>getField(entry, "color").isClosed();
    }

    private static Map<IMaterial, Object> live() {
        return StaticFields.get(MaterialPreviewRenderer.class, "LIVE");
    }

    private static Map<IMaterial, Object> cache() {
        return StaticFields.get(MaterialPreviewRenderer.class, "CACHE");
    }

    private static List<Object> releaseQueue() {
        return StaticFields.get(MaterialPreviewRenderer.class, "RELEASE_NEXT_FRAME");
    }

    private static UIElement slot(IGuiTexture preview, float size) {
        return new UIElement().layout(layout -> {
            layout.width(size);
            layout.height(size);
        }).style(style -> style.backgroundTexture(preview));
    }

    private static ModularUI ui(UIElement... children) {
        var root = new UIElement().layout(layout -> {
            layout.widthPercent(100);
            layout.heightPercent(100);
            layout.flexDirection(FlexDirection.ROW);
            layout.wrap(FlexWrap.WRAP);
        });
        root.addChildren(children);
        return new ModularUI(UI.of(root));
    }
}
