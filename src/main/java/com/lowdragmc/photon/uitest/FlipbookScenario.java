package com.lowdragmc.photon.uitest;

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
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Arrays;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL30C;

/** Effects drawn into a flipbook: what each picture shows, how much of it covers what is behind, and when it is of. */
@LDLRegisterClient(name = "flipbook", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class FlipbookScenario implements UIScenario {
    private static final ResourceLocation WHITE = ResourceLocation.parse("neoforge:textures/white.png");
    /** From the north, so that east is on the right. */
    private static final View VIEW = new View(new Vector3f(), 180, 0, 4);

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "bake").requiresWorld(true).scenarioTimeoutMs(60_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("listen for mistakes", ctx -> VfxTest.watchGl())
                .step("OpenGL is left as it was found", FlipbookScenario::state)
                .step("colours", FlipbookScenario::colours)
                .step("moments", FlipbookScenario::moments)
                .step("between two ticks", FlipbookScenario::between)
                .step("particles of the CPU, twice", FlipbookScenario::twice)
                .step("from other sides", FlipbookScenario::sides)
                .step("cut to what there is", FlipbookScenario::cut)
                .step("smoke", FlipbookScenario::smoke)
                .step("between two pictures of it", FlipbookScenario::blended)
                .step("nothing at all", ctx -> {
                    try (var baker = bake(effect(), VIEW, new Sheet(2, 2, 16, 0, 10))) {
                        ctx.check("is empty", baker.content() == null);
                    }
                })
                .step("a tiny one", ctx -> {
                    try (var baker = bake(squares(), VIEW, new Sheet(1, 1, 8, 10, 1))) {
                        ctx.check("is not empty", baker.content() != null);
                    }
                })
                .step("no mistakes", ctx -> ctx.check("in OpenGL", VfxTest.glError() == 0, 0, VfxTest.glError()))
                .teardown("clean up", ctx -> {
                    VfxTest.unwatchGl();
                    VfxTest.clean();
                });
    }

    /** A half covering, a glowing and an opaque square, and one that moves a block to the east each second. */
    private static FX squares() {
        return effect(VfxTest.emitter(VfxTest.graph("flipbook", graph -> {
            square(graph, new Vector3f(-1, 0, 0), new HDRColor(0.2f, 0.6f, 1, 0.5f, 1), BlendMode.Preset.ALPHA);
            square(graph, new Vector3f(1, 0, 0), new HDRColor(0.4f, 0.2f, 0.1f, 1, 1), BlendMode.Preset.ADDITIVE);
            square(graph, new Vector3f(0, 1.25f, 0), new HDRColor(1, 0, 0, 1, 1), BlendMode.Preset.OPAQUE);
            var mover = square(graph, new Vector3f(-1.5f, -1.25f, 0), new HDRColor(1, 1, 1, 1, 1), BlendMode.Preset.ALPHA);
            mover.start(SetAttributeBlock.Velocity.class).input("value", new Vector3f(1, 0, 0));
        })));
    }

    private static VFXSystemBuilder square(VFXGraph graph, Vector3f at, HDRColor color, BlendMode.Preset blend) {
        var system = graph.system().capacity(4);
        system.spawn(SpawnBurstBlock.class).input("count", 1f);
        system.start(SetAttributeBlock.Lifetime.class).input("value", 1e6f);
        system.start(SetAttributeBlock.Position.class).input("value", at);
        system.start(SetAttributeBlock.Color.class).input("value", color);
        system.start(SetAttributeBlock.Size.class).input("value", 1f);
        system.output(QuadOutputContext.class).material(new TextureMaterial(WHITE), blend);
        return system;
    }

    private static FX effect(IFXObject... objects) {
        var fx = new FX();
        fx.getFxData().objects().addAll(Arrays.asList(objects));
        return fx;
    }

    private static FlipbookBaker bake(FX fx, View view, Sheet sheet) {
        var baker = new FlipbookBaker(fx, 0, null, view, sheet, true);
        while (!baker.isDone()) baker.advance();
        return baker;
    }

    private static void state(TestContext ctx) {
        for (boolean scissored : new boolean[]{false, true}) {
            if (scissored) RenderSystem.enableScissor(0, 0, 10, 10);
            var before = glState();
            try (var baker = bake(squares(), VIEW, new Sheet(2, 1, 64, 10, 40))) {
                near(ctx, "all of it is drawn", new float[]{0.2f, 0.6f, 1, 0.5f}, at(baker.getImage(), 64, 2, 0, -1, 0));
            }
            ctx.check(scissored ? "with a clipped part" : "without one", before.equals(glState()), before, glState());
            RenderSystem.disableScissor();
        }
    }

    private static List<Object> glState() {
        var viewport = new int[4];
        GL30C.glGetIntegerv(GL30C.GL_VIEWPORT, viewport);
        return List.of(GL30C.glIsEnabled(GL30C.GL_SCISSOR_TEST), Arrays.toString(viewport), GL30C.glGetInteger(GL30C.GL_FRAMEBUFFER_BINDING),
                GL30C.glGetBoolean(GL30C.GL_DEPTH_WRITEMASK), GL30C.glGetInteger(GL30C.GL_CULL_FACE_MODE), GL30C.glGetInteger(GL30C.GL_POLYGON_MODE));
    }

    private static void colours(TestContext ctx) {
        try (var baker = bake(squares(), VIEW, new Sheet(4, 2, 64, 10, 40))) {
            var image = baker.getImage();
            ctx.check("the size", image.getWidth() == 256 && image.getHeight() == 128, "256 x 128", image.getWidth() + " x " + image.getHeight());
            for (int i : new int[]{0, 3, 7}) {
                near(ctx, "half covering in " + i, new float[]{0.2f, 0.6f, 1, 0.5f}, at(image, 64, 4, i, -1, 0));
                near(ctx, "glowing in " + i, new float[]{1, 0.5f, 0.25f, 0.4f}, at(image, 64, 4, i, 1, 0));
                near(ctx, "opaque in " + i, new float[]{1, 0, 0, 1}, at(image, 64, 4, i, 0, 1.25f));
                ctx.check("nothing between them in " + i, at(image, 64, 4, i, 0, 0.25f)[3] == 0);
            }
            var beside = at(image, 64, 4, 0, -1, 0.55f);
            near(ctx, "the colour goes on beside it, unseen", new float[]{0.2f, 0.6f, 1, 0}, beside);
        }
    }

    private static void moments(TestContext ctx) {
        try (var baker = bake(squares(), VIEW, new Sheet(4, 2, 64, 10, 40))) {
            // drawn between the last two ticks, and born with the first
            float first = middle(baker.getImage(), 64, 4, 0);
            ctx.check("where it is", first > -1.2f && first < -1, "-1.5 and up to 10 ticks", first);
            for (int i = 1; i < 8; i++) {
                float expected = first + 5 * i / 20f, found = middle(baker.getImage(), 64, 4, i);
                ctx.check("where it is in " + i, Math.abs(found - expected) < 0.05f, expected, found);
                var way = baker.getMotion().at(i, found / 4 + 0.5f, 0.5f + 1.25f / 4);
                ctx.check("where it goes from there", Math.abs(way[0] - 0.0625f) < 0.006f && Math.abs(way[1]) < 0.006f, "1/16 of a picture to the right", Arrays.toString(way));
            }
            var still = baker.getMotion().at(3, 0.25f, 0.5f);
            ctx.check("what stays goes nowhere", Math.abs(still[0]) < 0.01f && Math.abs(still[1]) < 0.01f, "0, 0", Arrays.toString(still));
        }
    }

    private static void between(TestContext ctx) {
        try (var baker = bake(squares(), VIEW, new Sheet(8, 1, 128, 10, 5))) {
            float first = middle(baker.getImage(), 128, 8, 0), last = middle(baker.getImage(), 128, 8, 7);
            ctx.check("moves on evenly", Math.abs(last - first - 7 * 5f / 8 / 20) < 0.02f, 7 * 5f / 8 / 20, last - first);
            float half = middle(baker.getImage(), 128, 8, 3);
            ctx.check("within a tick as well", Math.abs(half - first - 3 * 5f / 8 / 20) < 0.02f, 3 * 5f / 8 / 20, half - first);
        }
    }

    private static void twice(TestContext ctx) {
        var fx = effect(new ParticleEmitter());
        var sheet = new Sheet(2, 2, 64, 20, 40);
        try (var one = bake(fx, new View(new Vector3f(), 180, 0, 12), sheet); var other = bake(fx, new View(new Vector3f(), 180, 0, 12), sheet)) {
            ctx.check("something is seen", one.content() != null);
            ctx.check("the same both times", Arrays.equals(one.getImage().getPixelsRGBA(), other.getImage().getPixelsRGBA()));
        }
    }

    private static void sides(TestContext ctx) {
        var sheet = new Sheet(1, 1, 64, 10, 1);
        try (var south = bake(squares(), new View(new Vector3f(), 0, 0, 4), sheet)) {
            near(ctx, "west is on the right from the south", new float[]{0.2f, 0.6f, 1, 0.5f}, at(south.getImage(), 64, 1, 0, 1, 0));
        }
        try (var above = bake(squares(), new View(new Vector3f(), 180, 90, 4), sheet)) {
            near(ctx, "east is, from above", new float[]{1, 0.5f, 0.25f, 0.4f}, at(above.getImage(), 64, 1, 0, 1, 0));
        }
    }

    private static void cut(TestContext ctx) {
        var sheet = new Sheet(2, 1, 64, 10, 2);
        View view;
        try (var baker = bake(squares(), VIEW, sheet)) {
            var part = baker.content();
            ctx.log(Arrays.toString(part));
            view = VIEW.cut(part, 0.05f);
        }
        try (var baker = bake(squares(), view, sheet)) {
            var part = baker.content();
            ctx.log(view + " " + Arrays.toString(part));
            float most = Math.max(part[1] - part[0], part[3] - part[2]);
            ctx.check("fills the picture", most > 0.9f && most < 1, "0.9 .. 1", most);
            ctx.check("in the middle", Math.abs(part[0] + part[1] - 1) < 0.05f && Math.abs(part[2] + part[3] - 1) < 0.05f, "1, 1",
                    (part[0] + part[1]) + ", " + (part[2] + part[3]));
        }
    }

    private static void smoke(TestContext ctx) {
        var fx = effect(VfxTest.emitter(VfxTest.save("smoke", VFXPresets.all().get("smoke").get())));
        try (var baker = bake(fx, new View(new Vector3f(0, 1, 0), 180, 0, 4), new Sheet(2, 1, 64, 20, 20))) {
            for (int i = 0; i < 2; i++) {
                var middle = at(baker.getImage(), 64, 2, i, 0, -0.5f);
                ctx.check("covers what is behind it in " + i, middle[3] > 0.2f, "> 0.2", Arrays.toString(middle));
                ctx.check("grey in " + i, middle[0] > 0.2f && Math.abs(middle[0] - middle[2]) < 0.1f, "as red as blue", Arrays.toString(middle));
                ctx.check("nothing beside it in " + i, at(baker.getImage(), 64, 2, i, -1.9f, -1.9f)[3] == 0);
            }
            float before = top(baker.getImage(), 0), after = top(baker.getImage(), 1);
            ctx.check("it rises", after > before + 0.2f, "0.2 blocks or more", before + " then " + after);
        }
    }

    /** Half as many pictures, blended along their vectors as a material does, against all of them. */
    private static void blended(TestContext ctx) {
        var fx = effect(VfxTest.emitter(VfxTest.save("smoke", VFXPresets.all().get("smoke").get())));
        var view = new View(new Vector3f(0, 1, 0), 180, 0, 4);
        try (var few = bake(fx, view, new Sheet(4, 2, 128, 20, 24)); var all = bake(fx, view, new Sheet(4, 4, 128, 20, 24)); var vectors = few.getMotion().image()) {
            float strength = few.getMotion().getStrength();
            double pushed = 0, faded = 0;
            for (int i = 0; i < 7; i++) {
                for (int y = 0; y < 128; y++) {
                    for (int x = 0; x < 128; x++) {
                        float truth = alpha(all.getImage(), 2 * i + 1, x, y);
                        int on = pixel(vectors, i, x, y), back = pixel(vectors, i + 1, x, y);
                        pushed += Math.abs((alpha(few.getImage(), i, x - way(on, strength), y - way(on >> 8, strength))
                                + alpha(few.getImage(), i + 1, x + way(back, strength), y + way(back >> 8, strength))) / 2 - truth);
                        faded += Math.abs((alpha(few.getImage(), i, x, y) + alpha(few.getImage(), i + 1, x, y)) / 2 - truth);
                    }
                }
            }
            ctx.log("strength " + strength + ", blended " + pushed + ", faded " + faded);
            ctx.check("closer to what is there than fading is", pushed < faded * 0.5, "< " + faded * 0.5, pushed);
        }
    }

    /** Half the way of a colour channel, in pixels. */
    private static float way(int channel, float strength) {
        return ((channel & 255) / 255f * 2 - 1) * strength * 128 / 2;
    }

    private static int pixel(NativeImage image, int i, int x, int y) {
        return image.getPixelRGBA(i % 4 * 128 + Math.clamp(x, 0, 127), i / 4 * 128 + Math.clamp(y, 0, 127));
    }

    private static float alpha(NativeImage image, int i, float x, float y) {
        int left = (int) Math.floor(x), top = (int) Math.floor(y);
        float right = x - left, below = y - top;
        return ((pixel(image, i, left, top) >>> 24) * (1 - right) + (pixel(image, i, left + 1, top) >>> 24) * right) * (1 - below)
                + ((pixel(image, i, left, top + 1) >>> 24) * (1 - right) + (pixel(image, i, left + 1, top + 1) >>> 24) * right) * below;
    }

    /** How far above the middle the smoke in picture {@code i} reaches. */
    private static float top(NativeImage image, int i) {
        for (float y = 1.95f; y > -2; y -= 0.0625f) {
            for (float x = -1.95f; x < 2; x += 0.0625f) if (at(image, 64, 2, i, x, y)[3] > 0.3f) return y;
        }
        return -2;
    }

    // ---- eyes --------------------------------------------------------------------------------

    /** The colour of a point of picture {@code i}, in blocks from its middle. */
    private static float[] at(NativeImage image, int size, int columns, int i, float x, float y) {
        int color = image.getPixelRGBA(i % columns * size + (int) ((x / 4 + 0.5f) * size), i / columns * size + (int) ((0.5f - y / 4) * size));
        return new float[]{(color & 255) / 255f, (color >> 8 & 255) / 255f, (color >> 16 & 255) / 255f, (color >>> 24) / 255f};
    }

    /** Where the square that moves is. */
    private static float middle(NativeImage image, int size, int columns, int i) {
        float sum = 0, weight = 0;
        for (int x = 0; x < size; x++) {
            float alpha = at(image, size, columns, i, (x + 0.5f) / size * 4 - 2, -1.25f)[3];
            sum += alpha * ((x + 0.5f) / size * 4 - 2);
            weight += alpha;
        }
        return sum / weight;
    }

    private static void near(TestContext ctx, String what, float[] expected, float[] found) {
        boolean same = true;
        for (int i = 0; i < 4; i++) same &= Math.abs(expected[i] - found[i]) < 0.02f;
        ctx.check(what, same, Arrays.toString(expected), Arrays.toString(found));
    }
}
