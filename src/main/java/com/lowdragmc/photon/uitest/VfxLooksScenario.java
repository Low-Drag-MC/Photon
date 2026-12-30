package com.lowdragmc.photon.uitest;

import com.google.gson.JsonParser;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.IMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.MaterialLibrary;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMainTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.graph.block.FlipbookBlock;
import com.lowdragmc.photon.client.vfx.graph.block.OrientBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.QuadOutputContext;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntBinaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2i;
import org.joml.Vector3f;

/** The textures and materials that come with Photon, and sheets of pictures told which one to show. */
@LDLRegisterClient(name = "vfx_looks", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxLooksScenario implements UIScenario {
    /** Read for their brightness all over, so they do not fade out. */
    /** They go on to the edges of their pictures, and are meant to. */
    private static final Set<String> FILLED = Set.of("mask_round", "mask_box", "mask_up", "noise_ends", "tendril", "ice", "pane", "puff_folds", "brush_taper", "brush_tip", "brush_spike", "brush_band", "brush_ring", "brush_fire");
    private static final ResourceLocation SHEET = Photon.id("uitest_sheet");
    private static final int[] COLORS = {0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00, 0x00FFFF, 0xFF00FF, 0xFFFFFF, 0xFF8000};

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "render").requiresWorld(true);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("every texture is what it is said to be", VfxLooksScenario::textures)
                .step("every material links wherever it can be put", VfxLooksScenario::materials)
                .step("a sheet of eight colours", ctx -> {
                    LightTestConfig.selectShaderPack(null);
                    look(ctx, 0);
                    var image = new NativeImage(64, 32, false);
                    for (int i = 0; i < 64 * 32; i++) {
                        int rgb = COLORS[i % 64 / 16 + i / 64 / 16 * 4];
                        image.setPixelRGBA(i % 64, i / 64, 0xFF000000 | (rgb & 0xFF) << 16 | rgb & 0xFF00 | rgb >> 16);
                    }
                    ctx.mc().getTextureManager().register(SHEET, new DynamicTexture(image));
                    VfxTest.watchGl();
                });

        shows(s, "module_tells_material", COLORS[5], own(false), 0, system -> index(system, 5), null);
        shows(s, "between_two_of_the_material", mix(COLORS[1], COLORS[2]), own(true), 0, system -> index(system, 1.5f), null);
        shows(s, "last_one_stays", COLORS[7], own(true), 0, VfxLooksScenario::old, output -> output.block(FlipbookBlock.class));
        shows(s, "sheet_of_the_module", COLORS[7], texture(true), 0,
                system -> {
                    old(system);
                    system.update(FlipbookBlock.class).option(FlipbookBlock.COLUMNS, 4).option(FlipbookBlock.ROWS, 2);
                }, null);
        shows(s, "sheet_of_the_output", mix(COLORS[2], COLORS[3]), texture(true), 4, system -> index(system, 2.5f), null);
        shows(s, "blended_only_if_wanted", COLORS[2], texture(false), 4, system -> index(system, 2.5f), null);
        shows(s, "material_alone", COLORS[2], playing(), 4, system -> { }, null);

        s.step("look down", ctx -> look(ctx, 90));
        play(s, "flat_on_ground", texture(false), new Vector3f(0, -1.4f, 0), 0,
                system -> system.start(OrientBlock.class).option(OrientBlock.MODE, OrientBlock.GROUND), null);
        s.step("flat on the ground, its top to the north", ctx -> {
                    var shot = ScreenshotCompare.load(ctx, "flat_on_ground");
                    double block = 1 / (2.8 * Math.tan(Math.toRadians(ctx.mc().options.fov().get() / 2.0)));
                    near(ctx, "north west", COLORS[1], shot.at(-0.25 * block, -0.5 * block));
                    near(ctx, "south east", COLORS[7], shot.at(0.75 * block, 0.5 * block));
                })
                .step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("clean up", ctx -> {
                    VfxTest.clean();
                    VfxTest.unwatchGl();
                    ctx.mc().getTextureManager().release(SHEET);
                    look(ctx, 0);
                    LightTestConfig.restore();
                });
    }

    private static void look(TestContext ctx, float pitch) {
        var player = ctx.requirePlayer();
        player.setXRot(pitch);
        player.xRotO = pitch;
        player.setYRot(180);
        player.yRotO = 180;
    }

    // ---- what there is -------------------------------------------------------------------------------------------

    private static void textures(TestContext ctx) {
        var sheets = new HashMap<String, Vector2i>();
        for (var group : MaterialLibrary.materials().values()) {
            for (var material : group.values()) {
                if (material.get() instanceof KilaMaterial kila && kila.sheet() != null) sheets.put(kila.main.texture.texture.getPath(), kila.sheet());
            }
        }
        var wrong = new ArrayList<String>();
        int count = 0;
        for (var group : MaterialLibrary.textures().entrySet()) {
            for (var name : group.getValue()) {
                count++;
                // those of a mesh are as large and as full as it needs
                if (group.getKey().equals("model")) continue;
                var problem = problem(name, sheets.getOrDefault(MaterialLibrary.texture(name).getPath(), new Vector2i(1)));
                if (problem != null) wrong.add(name + ": " + problem);
            }
        }
        ctx.check(count + " textures", wrong.isEmpty() && count > 40, "nothing wrong", wrong);
        var here = Minecraft.getInstance().getResourceManager().listResources("textures/particle/vfx", path -> path.getPath().endsWith(".png"));
        ctx.check("none is left out of the library", here.size() == count, count, here.size());
    }

    private static String problem(String name, Vector2i sheet) {
        var resource = Minecraft.getInstance().getResourceManager().getResource(MaterialLibrary.texture(name)).orElse(null);
        if (resource == null) return "missing";
        try (var stream = resource.open(); var image = NativeImage.read(stream);
             var reader = Minecraft.getInstance().getResourceManager().openAsReader(MaterialLibrary.texture(name).withSuffix(".mcmeta"))) {
            var meta = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("texture");
            int width = image.getWidth(), height = image.getHeight();
            if (Integer.bitCount(width) != 1 || Integer.bitCount(height) != 1 || Math.max(width, height) > 1024) return width + "x" + height;
            if (!meta.get("blur").getAsBoolean()) return "not smooth";
            boolean trail = name.startsWith("trail_") || name.equals("beam_core");
            if (!meta.get("clamp").getAsBoolean()) {
                double across = seam(width, height, image::getPixelRGBA), down = seam(height, width, (y, x) -> image.getPixelRGBA(x, y));
                if (across > 1 || down > 1) return "a seam of " + across + ", " + down;
                return trail && !clear(image, 0, 0, width, height, false) ? "an edge along the sides" : null;
            }
            if (FILLED.contains(name)) return null;
            int empty = 0;
            for (int i = 0; i < sheet.x * sheet.y; i++) {
                int x = i % sheet.x * (width / sheet.x), y = i / sheet.x * (height / sheet.y);
                if (!clear(image, x, y, width / sheet.x, height / sheet.y, !trail)) return "an edge around picture " + i;
                if (solid(image, x, y, width / sheet.x, height / sheet.y) == 0) empty++;
            }
            return empty > 1 ? empty + " empty pictures" : null;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean clear(NativeImage image, int x, int y, int width, int height, boolean allAround) {
        for (int i = 0; i < width; i++) if (alpha(image, x + i, y) + alpha(image, x + i, y + height - 1) > 0) return false;
        for (int i = 0; allAround && i < height; i++) if (alpha(image, x, y + i) + alpha(image, x + width - 1, y + i) > 0) return false;
        return true;
    }

    private static int solid(NativeImage image, int x, int y, int width, int height) {
        int count = 0;
        for (int i = 0; i < width * height; i++) if (alpha(image, x + i % width, y + i / width) > 0) count++;
        return count;
    }

    private static int alpha(NativeImage image, int x, int y) {
        return image.getPixelRGBA(x, y) >>> 24;
    }

    /** The step from the last column to the first, of the largest between two others. */
    private static double seam(int width, int height, IntBinaryOperator pixel) {
        double largest = 1, seam = 0;
        for (int x = 0; x < width; x++) {
            double step = 0;
            for (int y = 0; y < height; y++) {
                int a = pixel.applyAsInt(x, y), b = pixel.applyAsInt((x + 1) % width, y);
                for (int shift = 0; shift < 32; shift += 8) step += Math.abs((a >>> shift & 0xFF) - (b >>> shift & 0xFF));
            }
            if (x == width - 1) seam = step / height;
            else largest = Math.max(largest, step / height);
        }
        return seam / largest;
    }

    private static void materials(TestContext ctx) {
        var broken = new ArrayList<String>();
        int count = 0;
        for (var group : MaterialLibrary.materials().entrySet()) {
            for (var entry : group.getValue().entrySet()) {
                count++;
                var name = group.getKey() + ":" + entry.getKey();
                var material = (KilaMaterial) entry.getValue().get();
                for (var context : List.of(MaterialContext.NORMAL, MaterialContext.PARTICLE_INSTANCE, MaterialContext.TRAIL_INSTANCE,
                        MaterialContext.PARTICLE_MODEL_INSTANCE)) {
                    if (material.layout().variant(context) == null) broken.add(name + "/" + context.getVariantKey());
                }
                if (!MaterialLibrary.get(name).serializeNBT(ctx.requirePlayer().registryAccess()).toString().contains(name)) broken.add(name + " is not kept as a link");
            }
        }
        ctx.check(count + " materials", broken.isEmpty() && count > 40, "none broken", broken);
    }

    // ---- which picture is shown ----------------------------------------------------------------------------------

    private static void shows(ScenarioBuilder s, String name, int color, IMaterial material, int columns, Consumer<VFXSystemBuilder> with,
                              @Nullable Consumer<VFXSystemBuilder.Context> last) {
        play(s, name, material, new Vector3f(0, 0, -2), columns, with, last);
        s.step("the right picture (" + name + ")", ctx -> near(ctx, name, color, ScreenshotCompare.load(ctx, name).at(0, 0)));
    }

    /** One particle two blocks across, so far from the eye. */
    private static void play(ScenarioBuilder s, String name, IMaterial material, Vector3f from, int columns, Consumer<VFXSystemBuilder> with,
                              @Nullable Consumer<VFXSystemBuilder.Context> last) {
        s.step("play " + name, ctx -> {
                    var player = ctx.requirePlayer();
                    var graph = VfxTest.graph(name, g -> {
                        var system = g.system().capacity(4);
                        system.spawn(SpawnBurstBlock.class).input("count", 1f);
                        system.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
                        system.start(SetAttributeBlock.Size.class).input("value", 2f);
                        with.accept(system);
                        var output = system.output(QuadOutputContext.class).material(material, BlendMode.Preset.ALPHA)
                                .option(QuadOutputContext.COLUMNS, Math.max(columns, 1)).option(QuadOutputContext.ROWS, Math.max(columns / 2, 1));
                        if (last != null) last.accept(output);
                    });
                    var eye = player.getEyePosition();
                    VfxTest.play(ctx, player.blockPosition(), VfxTest.emitter(graph)).getRuntime().root
                            .updatePos(new Vector3f((float) eye.x, (float) eye.y, (float) eye.z).add(from));
                })
                .ticks(6)
                .frames(4)
                .screenshot(name)
                .step("stop " + name, ctx -> VfxTest.stop());
    }

    private static void index(VFXSystemBuilder system, float at) {
        system.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "texIndex").input("value", at);
    }

    /** Near the end of its life. */
    private static void old(VFXSystemBuilder system) {
        system.start(SetAttributeBlock.Any.class).option(AttributeOption.ATTRIBUTE, "age").input("value", 985f);
    }

    private static KilaMaterial own(boolean blended) {
        var material = new KilaMaterial();
        material.worldLight = false;
        material.fog = false;
        material.main.texture.texture = SHEET;
        material.main.flipbook = true;
        material.main.columns = 4;
        material.main.rows = 2;
        material.main.frameBlend = blended;
        return material;
    }

    private static KilaMaterial playing() {
        var material = own(false);
        material.main.frameSource = KilaMainTexture.FrameSource.DRIVER;
        material.main.frame.value = 2.5f / 8;
        return material;
    }

    private static TextureMaterial texture(boolean blended) {
        var material = new TextureMaterial(SHEET);
        material.setBlendFrames(blended);
        return material;
    }

    private static int mix(int a, int b) {
        return (a & 0xFEFEFE) / 2 + (b & 0xFEFEFE) / 2;
    }

    private static void near(TestContext ctx, String what, int wanted, int got) {
        int apart = 0;
        for (int shift = 0; shift < 24; shift += 8) apart = Math.max(apart, Math.abs((wanted >> shift & 0xFF) - (got >> shift & 0xFF)));
        ctx.check(what, apart < 16, "#%06X".formatted(wanted), "#%06X".formatted(got & 0xFFFFFF));
    }
}
