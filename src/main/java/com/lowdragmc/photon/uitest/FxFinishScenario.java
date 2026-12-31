package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.FXCompositeMode;
import com.lowdragmc.photon.client.postfx.PhotonPostFX;
import com.lowdragmc.photon.client.postfx.graph.TargetFormat;
import com.lowdragmc.photon.client.postfx.runtime.FormatTarget;
import com.lowdragmc.photon.client.postfx.runtime.PostFXTargetPool;
import com.lowdragmc.photon.client.postprocessing.PhotonPostProcessing;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/** How effects are shown: their colours, those brighter than white, their glow, and that all of it is the same wherever they are. */
@LDLRegisterClient(name = "fx_finish", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class FxFinishScenario implements UIScenario {
    private static final int SIZE = 64;
    private static final float STEP = 1 / 255f;
    private static final float HEAT = 2;
    private static final float[] ORANGE = {4, 2, 0, 1};
    /** Changes nothing. */
    private static final Consumer<RenderFrameEvent.Pre> IDLE =
            event -> PhotonPostFX.submit(PhotonPostFX.parsePath("tint"), Map.of("TintColor", 0xFFFFFFFF), 1);

    private interface Picture {
        float[] at(int x, int y);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("the settings as they come", ctx -> {
                    LightTestConfig.selectShaderPack(null);
                    var config = PhotonConfig.INSTANCE;
                    LightTestConfig.set(config.enableBloom, true);
                    LightTestConfig.set(config.bloomMipLevel, 5);
                    LightTestConfig.set(config.bloomThreshold, 1.001);
                    LightTestConfig.set(config.bloomIntensity, 0.7);
                    LightTestConfig.set(config.whiteHeat, (double) HEAT);
                    LightTestConfig.set(config.fxCompositeMode, FXCompositeMode.LATE);
                    VfxTest.glError();
                })
                .step("up to white nothing changes", FxFinishScenario::unchanged)
                .step("brighter than white", FxFinishScenario::fitted)
                .step("over what is behind", FxFinishScenario::over)
                .step("pixels that are no light", FxFinishScenario::strange)
                .step("the glow", FxFinishScenario::glow)
                .step("it reaches as far on every screen", FxFinishScenario::reach)
                .step("a part of a screen", FxFinishScenario::part)
                .step("small and odd sizes", FxFinishScenario::small)
                .step("nothing piles up", FxFinishScenario::leaks);

        s.step("without glow, for the colours alone", ctx -> LightTestConfig.set(PhotonConfig.INSTANCE.enableBloom, false))
                .step("an orange light in the world", ctx -> VfxTest.play(ctx, place(ctx), VfxTest.emitter(light())))
                .ticks(12).screenshot("late")
                .step("with a post effect that does nothing", ctx -> NeoForge.EVENT_BUS.addListener(IDLE))
                .frames(3).screenshot("late_effect")
                .step("drawn in place", ctx -> {
                    NeoForge.EVENT_BUS.unregister(IDLE);
                    LightTestConfig.set(PhotonConfig.INSTANCE.fxCompositeMode, FXCompositeMode.VANILLA);
                })
                .frames(3).screenshot("inline")
                .step("with that post effect", ctx -> NeoForge.EVENT_BUS.addListener(IDLE))
                .frames(3).screenshot("inline_effect")
                .step("is the same colour each time", ctx -> {
                    NeoForge.EVENT_BUS.unregister(IDLE);
                    LightTestConfig.set(PhotonConfig.INSTANCE.fxCompositeMode, FXCompositeMode.LATE);
                    for (var name : new String[]{"late", "late_effect", "inline", "inline_effect"}) shows(ctx, name);
                });
        var packs = IrisPackSceneScenario.packs(s);
        if (!packs.isEmpty()) {
            var pack = packs.getFirst();
            s.step("over a shader pack's frame", ctx -> {
                        LightTestConfig.set(PhotonConfig.INSTANCE.fxInShaderPack, false);
                        LightTestConfig.selectShaderPack(pack);
                    })
                    .timeoutMs(60_000).waitUntil("the pack is there", ctx -> IrisCompat.isUsingShaderPack())
                    .ticks(60).screenshot("pack")
                    .step("with a post effect that does nothing over that", ctx -> NeoForge.EVENT_BUS.addListener(IDLE))
                    .frames(3).screenshot("pack_effect")
                    .step("is that colour too", ctx -> {
                        NeoForge.EVENT_BUS.unregister(IDLE);
                        shows(ctx, "pack");
                        shows(ctx, "pack_effect");
                        LightTestConfig.selectShaderPack(null);
                    });
        }
        s.step("done with the world", ctx -> VfxTest.stop());
        WikiEditor.open(s);
        s.step("the same light in the editor", ctx -> {
                    var project = new FXProject();
                    project.getFx().getFxData().objects().add(VfxTest.emitter(light()));
                    var editor = ctx.query().type(FXEditor.class).list().getFirst().as(FXEditor.class);
                    editor.loadProject(project, null);
                    editor.sceneView.fxObjectInfoView.setDisplay(false);
                    editor.sceneView.sceneEditor.scene.getRenderer().setCameraLookAt(new Vector3f(0.5f, 2, 0.5f), 6, Math.PI / 2, 0);
                })
                .ticks(20).screenshot("editor")
                .step("is that colour as well", ctx -> {
                    var image = image(ctx, "editor");
                    int seen = image.count(image.middle(1), color -> isShown(color, ORANGE));
                    ctx.check("it is there", seen > 5000, "> 5000 px", seen);
                })
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0));
        WikiEditor.close(s);
        s.teardown("clean up", ctx -> {
            NeoForge.EVENT_BUS.unregister(IDLE);
            VfxTest.clean();
            LightTestConfig.restore();
        });
    }

    private static void unchanged(TestContext ctx) {
        Picture colors = (x, y) -> new float[]{x * STEP * 4, y * STEP * 4, (x ^ y) * STEP * 4, 1};
        float worst = 0;
        var shown = show(colors, SIZE, SIZE, true);
        for (int i = 0; i < SIZE * SIZE; i++) {
            var color = colors.at(i % SIZE, i / SIZE);
            for (int c = 0; c < 3; c++) worst = Math.max(worst, Math.abs(shown[i * 4 + c] - color[c]));
        }
        ctx.check("to the last bit", worst < STEP / 4, 0, worst);
    }

    private static void fitted(TestContext ctx) {
        float[][] lights = {ORANGE, {1.01f, 0.5f, 0.2f, 1}, {0, 0, 2, 1}, {60, 30, 6, 1}, {8, 8, 8, 1}};
        for (float heat : new float[]{HEAT, 0, 10}) {
            LightTestConfig.set(PhotonConfig.INSTANCE.whiteHeat, (double) heat);
            for (var light : lights) near(ctx, "%s at a heat of %s".formatted(text(light), heat), pixel(show((x, y) -> light, 8, 8, false), 8, 3, 3), fitted(light, heat));
        }
        LightTestConfig.set(PhotonConfig.INSTANCE.whiteHeat, (double) HEAT);
    }

    private static void over(TestContext ctx) {
        float[] sky = {0.6f, 0.8f, 1, 1};
        near(ctx, "smoke covers", layOver(new float[]{0.1f, 0.1f, 0.1f, 0.5f}, sky), 0.4f, 0.5f, 0.6f);
        near(ctx, "light fills up what is left until white", layOver(new float[]{0.5f, 0.25f, 0, 0}, sky), 0.8f, 0.85f, 1);
        near(ctx, "what covers all shows as it is", layOver(new float[]{4, 2, 0, 1}, sky), fitted(ORANGE, HEAT));
        near(ctx, "nothing leaves it", layOver(new float[]{0, 0, 0, 0}, sky), 0.6f, 0.8f, 1);
        near(ctx, "light can be taken away", layOver(new float[]{-0.3f, -0.3f, 0, 0}, sky), 0.3f, 0.5f, 1);
    }

    private static void strange(TestContext ctx) {
        float none = Float.NaN, most = Float.POSITIVE_INFINITY;
        Picture strange = (x, y) -> x == 16 && y == 16 ? new float[]{none, 1, none, 1} : x == 48 && y == 48 ? new float[]{most, most, most, 1} : new float[]{0, 0, 0, 0};
        var shown = layOver(strange, new float[]{0.5f, 0.5f, 0.5f, 1}, true);
        near(ctx, "no number is nothing", pixel(shown, SIZE, 16, 16), 0.5f, 0.5f, 0.5f);
        near(ctx, "endless is white", pixel(shown, SIZE, 48, 48), 1, 1, 1);
        float least = 1;
        for (float value : shown) least = Math.min(least, value);
        ctx.check("nothing round them went dark", least >= 0.5f - STEP, ">= 0.5", least);
    }

    private static void glow(TestContext ctx) {
        Picture blue = (x, y) -> x >= 28 && x < 36 && y >= 28 && y < 36 ? new float[]{0, 0, 2, 1} : new float[]{0, 0, 0, 0};
        float[] night = {0, 0, 0, 1};
        // it is little on a picture this small
        LightTestConfig.set(PhotonConfig.INSTANCE.bloomIntensity, 3.0);
        var beside = pixel(layOver(blue, night, true), SIZE, 24, 32);
        ctx.check("blue glows", beside[2] > 0.03f, "> 0.03", beside[2]);
        ctx.check("in blue", beside[0] <= STEP && beside[1] <= STEP, 0, text(beside));
        ctx.check("not without bloom", pixel(layOver(blue, night, false), SIZE, 24, 32)[2] == 0);
        LightTestConfig.set(PhotonConfig.INSTANCE.bloomIntensity, 0.0);
        ctx.check("not at an intensity of 0", pixel(layOver(blue, night, true), SIZE, 24, 32)[2] == 0);
        LightTestConfig.set(PhotonConfig.INSTANCE.bloomIntensity, 3.0);
        LightTestConfig.set(PhotonConfig.INSTANCE.bloomThreshold, 3.0);
        ctx.check("not below the threshold", pixel(layOver(blue, night, true), SIZE, 24, 32)[2] == 0);
        LightTestConfig.set(PhotonConfig.INSTANCE.bloomThreshold, 0.0);
        Picture dim = (x, y) -> x >= 28 && x < 36 ? new float[]{0.5f, 0.5f, 0.5f, 1} : new float[]{0, 0, 0, 0};
        float all = pixel(layOver(dim, night, true), SIZE, 25, 32)[0];
        ctx.check("everything does at a threshold of 0", all > 0.02f && all < 0.5f, "0.02 to 0.5", all);
        LightTestConfig.set(PhotonConfig.INSTANCE.bloomThreshold, 1.001);
        float spark = besideSpark(20), sun = besideSpark(2000);
        ctx.check("one spark lights up no more for being brighter", spark > 0 && sun < spark * 1.6f, "< 1.6 times " + spark, sun);
        LightTestConfig.set(PhotonConfig.INSTANCE.bloomIntensity, 0.7);
    }

    private static float besideSpark(float strength) {
        return pixel(layOver((x, y) -> x >= 32 && x < 34 && y >= 32 && y < 34 ? new float[]{strength, strength, strength, 1} : new float[]{0, 0, 0, 0},
                new float[]{0, 0, 0, 1}, true), SIZE, 26, 32)[0];
    }

    private static void reach(TestContext ctx) {
        var glows = new float[3];
        for (int i = 0; i < 3; i++) {
            int height = 540 << i;
            Picture ball = (x, y) -> Math.hypot(x - height / 2f, y - height / 2f) < height * 0.03 ? new float[]{6, 6, 6, 1} : new float[]{0, 0, 0, 1};
            glows[i] = pixel(show(ball, height, height, true), height, height / 2 + height / 16, height / 2)[0];
        }
        ctx.check("with half and with twice the pixels", glows[1] > 0.05f && Math.abs(glows[0] / glows[1] - 1) < 0.25f && Math.abs(glows[2] / glows[1] - 1) < 0.25f,
                "about " + glows[1], glows[0] + ", " + glows[2]);
    }

    private static void part(TestContext ctx) {
        var light = target(SIZE, SIZE, false, (x, y) -> new float[]{0.5f, 3, 0, 1});
        var frame = target(SIZE, SIZE, true, (x, y) -> new float[]{0.2f, 0.4f, 0.6f, 0.2f});
        RenderSystem.viewport(16, 8, 20, 30);
        PhotonPostProcessing.layOver(light, frame, true);
        ctx.check("the viewport stays", GlStateManager.Viewport.x() == 16 && GlStateManager.Viewport.y() == 8
                && GlStateManager.Viewport.width() == 20 && GlStateManager.Viewport.height() == 30);
        ctx.check("the frame is bound", GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) == frame.frameBufferId);
        var shown = read(frame);
        int wrong = 0;
        float alpha = 0;
        for (int i = 0; i < SIZE * SIZE; i++) {
            int x = i % SIZE, y = i / SIZE;
            boolean inside = x >= 16 && x < 36 && y >= 8 && y < 38;
            if (inside != Math.abs(shown[i * 4 + 2] - 0.6f) > STEP) wrong++;
            alpha = Math.max(alpha, Math.abs(shown[i * 4 + 3] - 0.2f));
        }
        ctx.check("nothing changed around it", wrong == 0, 0, wrong);
        ctx.check("nor the frame's alpha", alpha < STEP, 0, alpha);
        end(light, frame);
    }

    private static void small(TestContext ctx) {
        LightTestConfig.set(PhotonConfig.INSTANCE.bloomMipLevel, 10);
        for (int[] size : new int[][]{{1, 1}, {3, 1}, {17, 5}, {1, 40}}) {
            float finite = 0;
            for (float value : show((x, y) -> new float[]{3, 2, 1, 1}, size[0], size[1], true)) finite += value;
            ctx.check(size[0] + " by " + size[1], finite > size[0] * size[1] && Float.isFinite(finite));
        }
        LightTestConfig.set(PhotonConfig.INSTANCE.bloomMipLevel, 5);
        ctx.check("no OpenGL error", VfxTest.glError() == 0);
    }

    private static void leaks(TestContext ctx) {
        var light = target(SIZE, SIZE, false, (x, y) -> ORANGE);
        var frame = target(SIZE, SIZE, true, (x, y) -> new float[]{0, 0, 0, 1});
        RenderSystem.viewport(0, 0, SIZE, SIZE);
        int before = 0;
        for (int i = 0; i < 50; i++) {
            // the first makes the ones that are kept
            if (i == 1) before = nextTexture();
            PhotonPostProcessing.layOver(light, frame, true);
            PhotonPostProcessing.show(light, frame, true);
            PostFXTargetPool.release(PhotonPostProcessing.finish(light, true));
        }
        int more = nextTexture() - before;
        ctx.check("no more textures", more == 0, 0, more);
        end(light, frame);
    }

    private static int nextTexture() {
        int texture = GL11.glGenTextures();
        GL11.glDeleteTextures(texture);
        return texture;
    }

    private static float[] fitted(float[] light, float heat) {
        float most = Math.max(light[0], Math.max(light[1], light[2]));
        double k = Math.max(heat * (most - 1), 1e-3);
        var shown = new float[3];
        for (int c = 0; c < 3; c++) shown[c] = most <= 1 ? light[c] : (float) ((1 - Math.exp(-k * light[c] / most)) / (1 - Math.exp(-k)));
        return shown;
    }

    private static float[] show(Picture picture, int width, int height, boolean bloom) {
        var light = target(width, height, false, picture);
        var frame = target(width, height, true, (x, y) -> new float[]{0, 0, 0, 1});
        RenderSystem.viewport(0, 0, width, height);
        PhotonPostProcessing.show(light, frame, bloom);
        var shown = read(frame);
        end(light, frame);
        return shown;
    }

    private static float[] layOver(float[] light, float[] behind) {
        return pixel(layOver((x, y) -> light, behind, false), SIZE, 20, 20);
    }

    private static float[] layOver(Picture picture, float[] behind, boolean bloom) {
        var light = target(SIZE, SIZE, false, picture);
        var frame = target(SIZE, SIZE, true, (x, y) -> behind);
        RenderSystem.viewport(0, 0, SIZE, SIZE);
        PhotonPostProcessing.layOver(light, frame, bloom);
        var shown = read(frame);
        end(light, frame);
        return shown;
    }

    private static HDRTarget target(int width, int height, boolean screen, Picture picture) {
        var target = screen ? new FormatTarget(width, height, GL11.GL_NEAREST, TargetFormat.RGBA8) : new HDRTarget(width, height, GL11.GL_LINEAR, false);
        var pixels = new float[width * height * 4];
        for (int i = 0; i < width * height; i++) System.arraycopy(picture.at(i % width, i / width), 0, pixels, i * 4, 4);
        RenderSystem.bindTexture(target.getColorTextureId());
        for (int name : new int[]{GL12.GL_UNPACK_ROW_LENGTH, GL12.GL_UNPACK_SKIP_ROWS, GL12.GL_UNPACK_SKIP_PIXELS}) GlStateManager._pixelStore(name, 0);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, width, height, GL11.GL_RGBA, GL11.GL_FLOAT, pixels);
        return target;
    }

    private static float[] read(RenderTarget target) {
        var pixels = new float[target.width * target.height * 4];
        RenderSystem.bindTexture(target.getColorTextureId());
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_FLOAT, pixels);
        return pixels;
    }

    private static void end(RenderTarget... targets) {
        for (var target : targets) target.destroyBuffers();
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
    }

    private static float[] pixel(float[] picture, int width, int x, int y) {
        int at = (y * width + x) * 4;
        return new float[]{picture[at], picture[at + 1], picture[at + 2]};
    }

    private static void near(TestContext ctx, String what, float[] is, float... wanted) {
        boolean near = true;
        for (int c = 0; c < 3; c++) near &= Math.abs(is[c] - wanted[c]) < STEP * 1.1f;
        ctx.check(what, near, text(wanted), text(is));
    }

    private static String text(float[] color) {
        return "%.3f %.3f %.3f".formatted(color[0], color[1], color[2]);
    }

    private static ScreenshotCompare image(TestContext ctx, String name) {
        var image = ScreenshotCompare.load(ctx, name);
        ctx.require("the picture " + name + " is there", image != null);
        return image;
    }

    private static void shows(TestContext ctx, String name) {
        int color = image(ctx, name).at(0, 0);
        ctx.check(name, isShown(color, ORANGE), text(fitted(ORANGE, HEAT)), Integer.toHexString(color));
    }

    private static boolean isShown(int color, float[] light) {
        var wanted = fitted(light, HEAT);
        for (int c = 0; c < 3; c++) if (Math.abs((color >> 16 - 8 * c & 255) - wanted[c] * 255) > 2) return false;
        return true;
    }

    private static IResourcePath light() {
        return VfxTest.graph("light", (VFXGraph graph) -> {
            var system = graph.system().capacity(1);
            system.spawn(SpawnBurstBlock.class).input("count", 1f);
            system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
            system.start(SetAttributeBlock.Size.class).input("value", 3f);
            system.start(SetAttributeBlock.Color.class).input("value", new HDRColor(ORANGE[0] / 4, ORANGE[1] / 4, 0, 1, 4));
            system.output(QuadOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ALPHA);
        });
    }

    private static BlockPos place(TestContext ctx) {
        var player = ctx.requirePlayer();
        return BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(4)));
    }
}
