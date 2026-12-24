package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.texture.GuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.postfx.runtime.CompiledEffect;
import com.lowdragmc.photon.client.postfx.runtime.PostFXPreview;
import net.minecraft.client.renderer.texture.TextureResources;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.sdl.SDLVideo;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A window resize while the render graph preview is open republishes the preview at the new size without closing
 * the old one under the draw that already holds it (the PostFX side of issue #72).
 */
@LDLRegisterClient(name = "postfx_preview_resize", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class PostFxPreviewResizeScenario implements UIScenario {
    private static final CompiledEffect PASSTHROUGH = new CompiledEffect(null, 0, false,
            List.of(), List.of(), List.of(), 0);
    private static final int SMALL_WIDTH = 1280;
    private static final int SMALL_HEIGHT = 720;

    private final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    @Nullable
    private Object previous;
    private int originalWidth;
    private int originalHeight;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "postfx").requiresWorld(true).defaultTimeoutMs(10_000).scenarioTimeoutMs(120_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.openModularUI("a render graph preview", ctx -> {
                    var preview = new UIElement().layout(layout -> {
                        layout.widthPercent(50);
                        layout.heightPercent(50);
                    }).style(style -> style.backgroundTexture(GuiTexture.of((context, x, y, width, height) -> {
                        PostFXPreview.requestPreview(PASSTHROUGH, Map.of());
                        var texture = PostFXPreview.previewTexture();
                        if (texture != null) context.drawTexture(texture, x, y, width, height);
                    })));
                    return new ModularUI(UI.of(new UIElement().layout(layout -> {
                        layout.widthPercent(100);
                        layout.heightPercent(100);
                    }).addChild(preview)));
                })
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the preview is published", ctx -> track(result()) != null)
                .step("remember the window", ctx -> {
                    originalWidth = ctx.mc().getWindow().getScreenWidth();
                    originalHeight = ctx.mc().getWindow().getScreenHeight();
                    ctx.require("the window is not already at the smaller size",
                            originalWidth != SMALL_WIDTH || originalHeight != SMALL_HEIGHT);
                })

                .step("shrink the window", ctx -> resizeWindow(ctx, SMALL_WIDTH, SMALL_HEIGHT))
                .waitUntil("the window shrank", ctx -> windowIs(ctx, SMALL_WIDTH, SMALL_HEIGHT))
                .step("the game follows the window", PostFxPreviewResizeScenario::followWindow)
                .frames(5)
                .step("republished, the old preview released", this::checkRepublished)

                .step("restore the window", ctx -> resizeWindow(ctx, originalWidth, originalHeight))
                .waitUntil("the window is back", ctx -> windowIs(ctx, originalWidth, originalHeight))
                .step("the game follows the window", PostFxPreviewResizeScenario::followWindow)
                .frames(5)
                .step("republished, the old preview released", this::checkRepublished)

                .closeScreen()
                .waitUntil("released once nothing previews", ctx -> result() == null && retired() == null)
                .step("no preview outlived its use", ctx -> {
                    var open = seen.stream().filter(result -> !isClosed(ctx, result)).count();
                    ctx.check("every preview seen is closed", open == 0, 0, open);
                })

                .teardown("close the screen", ctx -> ctx.mc().gui.setScreen(null))
                .teardown("restore the window", ctx -> {
                    if (originalWidth > 0 && !windowIs(ctx, originalWidth, originalHeight)) {
                        SDLVideo.SDL_SetWindowSize(ctx.mc().getWindow().handle(), originalWidth, originalHeight);
                        followWindow(ctx);
                    }
                });
    }

    private void resizeWindow(TestContext ctx, int width, int height) {
        previous = result();
        SDLVideo.SDL_SetWindowSize(ctx.mc().getWindow().handle(), width, height);
    }

    private void checkRepublished(TestContext ctx) {
        var current = track(result());
        ctx.require("a preview is published", current != null && previous != null);
        int before = ctx.getField(previous, "width");
        int after = ctx.getField(current, "width");
        ctx.check("republished at the new size", before != after, "!= " + before, after);
        ctx.check("the replaced preview is closed", isClosed(ctx, previous));
    }

    /** What the harness does after its own resize: 26.1 only resizes the game's targets when asked. */
    private static void followWindow(TestContext ctx) {
        var window = ctx.mc().getWindow();
        ctx.mc().resizeGui();
        ctx.mc().gameRenderer.resize(window.getWidth(), window.getHeight());
    }

    private static boolean windowIs(TestContext ctx, int width, int height) {
        var window = ctx.mc().getWindow();
        return window.getScreenWidth() == width && window.getScreenHeight() == height;
    }

    @Nullable
    private Object track(@Nullable Object result) {
        if (result != null) seen.add(result);
        return result;
    }

    private static boolean isClosed(TestContext ctx, Object result) {
        return ctx.<TextureResources>getField(result, "texture").textureView().isClosed();
    }

    @Nullable
    private static Object result() {
        return StaticFields.get(PostFXPreview.class, "result");
    }

    @Nullable
    private static Object retired() {
        return StaticFields.get(PostFXPreview.class, "retired");
    }
}
