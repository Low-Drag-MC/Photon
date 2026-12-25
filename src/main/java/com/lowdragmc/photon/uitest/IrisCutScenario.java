package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.compat.iris.CompositeCutContext;
import com.lowdragmc.photon.client.compat.iris.CompositeCutListener;
import com.lowdragmc.photon.client.compat.iris.CompositeCuts;
import com.lowdragmc.photon.client.compat.iris.IrisCompat;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The cut points under real packs: what is painted at one reaches the screen, also after the pack was
 * rebuilt with no FX playing (Photon's other users of the framebuffer notice the new pipeline, a cut has
 * to on its own), and a listener that changes all the state it may leaves none of it to the pack.
 * Packs missing from {@code shaderpacks/} are skipped.
 */
@LDLRegisterClient(name = "iris_cut_points", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class IrisCutScenario implements UIScenario {
    private static final int LOAD_WAIT_FRAMES = 600;
    private static final int MIN_MARKED_PIXELS = 5_000;

    /** @param pass a cut whose {@code colortex} the pack turns into the picture, from sweeping its passes */
    private record Pack(String tag, String file, String pass, int colortex) {
    }

    private static final List<Pack> PACKS = List.of(
            new Pack("bsl", "BSL_v10.1.3.zip", "composite1", 0),
            new Pack("solas", "Solas Shader V3.6.zip", "composite13", 0),
            new Pack("photon_pack", "photon_v1.3b.zip", "composite4", 0));

    @Override
    public void configure(ScenarioOptions options) {
        options.scenarioTimeoutMs(600_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("hide the gui", ctx -> {
            ctx.put("hideGui", ctx.mc().options.hideGui);
            ctx.mc().options.hideGui = true;
            var player = ctx.requirePlayer();
            player.setXRot(20);
            player.xRotO = 20;
        });
        for (var pack : PACKS) {
            if (LightTestConfig.hasShaderPack(pack.file())) define(s, pack);
        }
        s.teardown("nothing listens or paints", ctx -> {
                    for (var key : List.of("paint", "watch")) {
                        CompositeCutListener listener = ctx.get(key);
                        if (listener != null) CompositeCuts.unregister(listener);
                    }
                })
                .teardown("restore", ctx -> {
                    Boolean hideGui = ctx.get("hideGui");
                    ctx.mc().options.hideGui = hideGui != null && hideGui;
                    ctx.requirePlayer().setXRot(0);
                    LightTestConfig.restore();
                });
    }

    private static void define(ScenarioBuilder s, Pack pack) {
        String tag = pack.tag();
        int[] waited = {0};
        s.step("load " + tag, ctx -> {
                    waited[0] = 0;
                    LightTestConfig.selectShaderPack(pack.file());
                })
                .step("wait for " + tag, ctx -> {
                    if (!IrisCompat.isUsingShaderPack() && ++waited[0] < LOAD_WAIT_FRAMES) ctx.repeat(tag);
                })
                .timeoutMs(30_000)
                .frames(120);
        marked(s, pack, "loaded");
        s.step("the R key (" + tag + ")", ctx -> LightTestConfig.selectShaderPack(pack.file()))
                .frames(120);
        marked(s, pack, "reloaded");
        s.step("shaders off (" + tag + ")", ctx -> LightTestConfig.selectShaderPack(null))
                .frames(10)
                .step("shaders back on (" + tag + ")", ctx -> LightTestConfig.selectShaderPack(pack.file()))
                .frames(120);
        marked(s, pack, "toggled");

        s.step("watch the state at every cut (" + tag + ")", ctx -> {
                    var watch = new StateWatch();
                    ctx.put("watch", watch);
                    CompositeCuts.register(watch);
                })
                .frames(5)
                .step("and now with a listener that changes it (" + tag + ")", ctx -> {
                    StateWatch watch = ctx.get("watch");
                    watch.clean.putAll(watch.seen);
                    watch.seen.clear();
                    watch.meddle = true;
                })
                .frames(5)
                .check("the pack finds its state as if nothing had run (" + tag + ")", ctx -> {
                    StateWatch watch = ctx.get("watch");
                    CompositeCuts.unregister(watch);
                    ctx.log(watch.calls + " cuts, " + watch.seen);
                    watch.clean.forEach((pass, state) -> {
                        if (!state.equals(watch.seen.get(pass))) {
                            ctx.log(pass + ": " + state + " became " + watch.seen.get(pass));
                        }
                    });
                    return watch.calls > 0 && watch.failure == null && watch.clean.keySet()
                            .containsAll(List.of(pack.pass(), CompositeCuts.FINAL, CompositeCuts.FINAL_DRAW))
                            && watch.clean.equals(watch.seen);
                });
    }

    /** Paints for a while and compares the picture with the one before. */
    private static void marked(ScenarioBuilder s, Pack pack, String stage) {
        String name = pack.tag() + "_" + stage;
        s.screenshot("iriscut_empty_" + name)
                .step("paint at " + pack.pass() + " (" + name + ")", ctx -> {
                    var paint = new Paint(pack);
                    ctx.put("paint", paint);
                    CompositeCuts.register(paint);
                })
                .frames(30)
                .screenshot("iriscut_painted_" + name)
                .step("stop painting (" + name + ")", ctx -> CompositeCuts.unregister(ctx.<Paint>get("paint")))
                .check("what is painted at a cut reaches the screen (" + name + ")", ctx -> {
                    int pixels = changed(ctx, name);
                    ctx.log(name + ": " + ctx.<Paint>get("paint").draws + " draws, " + pixels + " pixels changed");
                    return pixels > MIN_MARKED_PIXELS;
                });
    }

    private static int changed(TestContext ctx, String name) {
        var painted = ScreenshotCompare.load(ctx, "iriscut_painted_" + name);
        var empty = ScreenshotCompare.load(ctx, "iriscut_empty_" + name);
        ctx.require("the captures exist (" + name + ")", painted != null && empty != null);
        var window = ctx.mc().getWindow();
        return painted.diff(empty, 60, new ScreenshotCompare.Region(window.getWidth() / 4, window.getHeight() / 4,
                window.getWidth() * 3 / 4, window.getHeight() * 3 / 4)).count();
    }

    /** A magenta square straight into the half the pass is about to read, but for the alpha: packs keep data there. */
    private static final class Paint implements CompositeCutListener {
        private final Pack pack;
        int draws;

        private Paint(Pack pack) {
            this.pack = pack;
        }

        @Override
        public boolean wants(String passName) {
            return passName.equals(pack.pass());
        }

        @Override
        public void beforePass(String passName, CompositeCutContext context) {
            var texture = context.colortex(pack.colortex());
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, context.framebuffer(texture.texture()));
            RenderSystem.colorMask(true, true, true, false);
            RenderSystem.enableScissor(texture.width() * 3 / 10, texture.height() * 3 / 10, texture.width() * 4 / 10,
                    texture.height() * 4 / 10);
            RenderSystem.clearColor(4, 0, 4, 1);
            RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, false);
            RenderSystem.clearColor(0, 0, 0, 0);
            draws++;
        }
    }

    /** Notes the GL state each cut finds; once meddling, leaves every state a listener may change different. */
    private static final class StateWatch implements CompositeCutListener {
        final Map<String, String> clean = new LinkedHashMap<>();
        final Map<String, String> seen = new LinkedHashMap<>();
        boolean meddle;
        int calls;
        Throwable failure;
        // a wanted cut asks again once Photon has taken the pass's program off
        private boolean asked;

        @Override
        public boolean wants(String passName) {
            if (!asked) seen.put(passName, state());
            asked = meddle;
            return meddle;
        }

        @Override
        public void beforePass(String passName, CompositeCutContext context) {
            asked = false;
            calls++;
            try {
                RenderSystem.colorMask(false, false, false, false);
                RenderSystem.depthMask(true);
                RenderSystem.enableDepthTest();
                RenderSystem.enableBlend();
                RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE);
                RenderSystem.blendEquation(GL14.GL_MAX);
                RenderSystem.enableCull();
                GL11.glCullFace(GL11.GL_FRONT);
                RenderSystem.enablePolygonOffset();
                RenderSystem.enableScissor(0, 0, 1, 1);
                RenderSystem.viewport(0, 0, 1, 1);
                GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
                RenderSystem.setShader(GameRenderer::getPositionShader);
                var builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
                builder.addVertex(-1, -1, 0);
                builder.addVertex(1, -1, 0);
                builder.addVertex(1, 1, 0);
                builder.addVertex(-1, 1, 0);
                BufferUploader.drawWithShader(builder.buildOrThrow());
                RenderSystem.activeTexture(GL13.GL_TEXTURE7);
            } catch (Throwable t) {
                failure = t;
                throw t;
            }
        }

        private static String state() {
            try (var stack = MemoryStack.stackPush()) {
                var colorMask = stack.malloc(4);
                GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorMask);
                var viewport = stack.mallocInt(4);
                GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
                return "program " + GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM)
                        + " vao " + GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING)
                        + " fbo " + GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)
                        + "/" + GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)
                        + " unit " + (GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE) - GL13.GL_TEXTURE0)
                        + " viewport " + viewport.get(0) + "," + viewport.get(1) + "," + viewport.get(2) + ","
                        + viewport.get(3)
                        + " mask " + colorMask.get(0) + colorMask.get(1) + colorMask.get(2) + colorMask.get(3)
                        + " depth " + GL11.glIsEnabled(GL11.GL_DEPTH_TEST) + "/"
                        + GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK)
                        + " blend " + GL11.glIsEnabled(GL11.GL_BLEND) + "/" + GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB)
                        + "/" + GL11.glGetInteger(GL14.GL_BLEND_DST_RGB) + "/"
                        + GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB)
                        + " cull " + GL11.glIsEnabled(GL11.GL_CULL_FACE) + "/" + GL11.glGetInteger(GL11.GL_CULL_FACE_MODE)
                        + " scissor " + GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
                        + " offset " + GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
            }
        }
    }
}
