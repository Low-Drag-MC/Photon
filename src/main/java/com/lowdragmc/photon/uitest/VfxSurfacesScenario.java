package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.ServerContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaColorLink;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTextures;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.FXCompositeMode;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.client.vfx.graph.VFXSystemBuilder;
import com.lowdragmc.photon.client.vfx.graph.block.CustomBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SetAttributeBlock;
import com.lowdragmc.photon.client.vfx.graph.block.SpawnBurstBlock;
import com.lowdragmc.photon.client.vfx.graph.context.LightOutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.SurfaceOutputContext;
import com.lowdragmc.photon.client.vfx.graph.operator.CellNode;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;

@LDLRegisterClient(name = "vfx_surfaces", group = "photon", registry = UIScenario.REGISTRY, environment = RegistrationEnvironment.DEV_ONLY)
public class VfxSurfacesScenario implements UIScenario {
    private static final AtomicReference<BlockPos> ORIGIN = new AtomicReference<>();
    private static final int CELLS = 9, AHEAD = 4;
    private static final float SIDE = 3;
    private static final Matrix4f CLIP = new Matrix4f();
    private static final Vector3d EYE = new Vector3d();
    private static final Consumer<RenderLevelStageEvent> CAMERA = event -> {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        CLIP.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        var eye = event.getCamera().getPosition();
        EYE.set(eye.x, eye.y, eye.z);
    };

    /** A sheet as thick as a cell along {@code thin}, looked at from where its front is. */
    private enum Sheet {
        GROUND(1, new Vec3(0, AHEAD, 0.001)), WALL(2, new Vec3(0, 0, AHEAD)), SIDE_WALL(0, new Vec3(AHEAD, 0, 0));

        final int thin;
        final Vec3 from;

        Sheet(int thin, Vec3 from) {
            this.thin = thin;
            this.from = from;
        }

        /** The axes its cells go along: across, then up or down. */
        int across() {
            return thin == 0 ? 2 : 0;
        }

        int along() {
            return thin == 1 ? 2 : 1;
        }

        /** Where a cell is; what is not flat rises with the way across. */
        Vector3f place(int across, int along, float steep) {
            var at = new Vector3f();
            at.setComponent(across(), ((across + 0.5f) / CELLS - 0.5f) * SIDE);
            at.setComponent(along(), ((along + 0.5f) / CELLS - 0.5f) * SIDE);
            at.setComponent(thin, at.get(across()) * steep);
            return at;
        }
    }

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon").requiresWorld(true).scenarioTimeoutMs(180_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("nothing in the way", ctx -> {
            LightTestConfig.selectShaderPack(null);
            ctx.put("hideGui", ctx.mc().options.hideGui);
            ctx.mc().options.hideGui = true;
            NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, CAMERA);
        });
        for (var sheet : Sheet.values()) {
            s.server("in front of the " + sheet, sc -> {
                ORIGIN.set(LightSite.claim(sc.player()).above(60));
                sc.level().setDayTime(6000);
                look(sc.player(), sheet.from, Vec3.ZERO);
            }).serverTicks(5).ticks(10);
            show(s, sheet, "normals", 0.4f, white(), KilaMaterial.DebugView.NORMAL, (across, along) -> {
                // as the camera sees it
                float right = (sheet == Sheet.SIDE_WALL ? 0.4f : -0.4f) / (float) Math.sqrt(1.16);
                return new Vector3f(right, 0, 1 / (float) Math.sqrt(1.16)).mul(0.5f).add(0.5f, 0.5f, 0.5f);
            });
            show(s, sheet, "texture coordinates", 0, white(), KilaMaterial.DebugView.UV,
                    (across, along) -> new Vector3f(sheet == Sheet.SIDE_WALL ? 1 - (across + 0.5f) / CELLS : (across + 0.5f) / CELLS, sheet == Sheet.GROUND ? (along + 0.5f) / CELLS : 1 - (along + 0.5f) / CELLS, 0));
            var sided = white();
            sided.worldLight = false;
            sided.fog = false;
            sided.backColor = HDRColor.black();
            show(s, sheet, "its front", 0, sided, KilaMaterial.DebugView.OFF, (across, along) -> new Vector3f(1));
            var linked = white();
            linked.worldLight = false;
            linked.fog = false;
            linked.colorLink.bindCustom(1, KilaColorLink.Mode.MULTIPLY);
            show(s, sheet, "custom data", 0, linked, KilaMaterial.DebugView.OFF, (across, along) -> new Vector3f((across + 0.5f) / CELLS, (along + 0.5f) / CELLS, 0.5f));
        }
        behindSomeone(s);
        s.step("no OpenGL error", ctx -> ctx.check("none", VfxTest.glError() == 0))
                .teardown("stop", ctx -> {
                    NeoForge.EVENT_BUS.unregister(CAMERA);
                    VfxTest.clean();
                    Boolean hidden = ctx.get("hideGui");
                    ctx.mc().options.hideGui = hidden != null && hidden;
                    LightTestConfig.restore();
                })
                .server("put the player back", sc -> {
                    someone(sc).forEach(Entity::discard);
                    LightSite.release(sc.player());
                });
    }

    private static KilaMaterial white() {
        var material = new KilaMaterial();
        material.main.texture.texture = KilaTextures.WHITE;
        return material;
    }

    private interface Expected {
        Vector3f at(int across, int along);
    }

    private static void show(ScenarioBuilder s, Sheet sheet, String what, float steep, KilaMaterial material, KilaMaterial.DebugView view, Expected expected) {
        var name = sheet + ": " + what;
        s.step(name, ctx -> {
            var path = VfxTest.graph("surface", graph -> {
                var grid = graph.system().grid(sheet.thin == 0 ? 1 : CELLS, sheet.thin == 1 ? 1 : CELLS, sheet.thin == 2 ? 1 : CELLS, new Vector3f(SIDE));
                var part = graph.node(CellNode.class);
                var data = grid.start(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("part:VEC3", "customData1:VEC4",
                        "customData1 = vec4(part[%d], part[%d], 0.5, 1.0);".formatted(sheet.across(), sheet.along())));
                graph.connect(part.model(), "fraction", data.model(), "part");
                var output = grid.output(SurfaceOutputContext.class).material(material, BlendMode.Preset.ALPHA);
                output.block(CustomBlock.class).option(CustomBlock.SPEC, VFXSystemBuilder.spec("", "position:VEC3",
                        "position[%d] = position[%d] * %s;".formatted(sheet.thin, sheet.across(), steep)));
            });
            VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(path));
            // it is not saved with the graph
            var output = VFXPrograms.get(path).program().compiled().systems().getFirst().outputs().getFirst();
            if (VfxTest.playing().getConfig().output(output).getMaterials().getFirst().getMaterial() instanceof KilaMaterial kila) kila.debugView = view;
        }).frames(12).screenshot(name.replace(": ", "_").replace(' ', '_')).step("the right " + name, ctx -> {
            double most = 0;
            var worst = "";
            try (var image = Screenshot.takeScreenshot(ctx.mc().getMainRenderTarget())) {
                for (int across = 1; across < CELLS - 1; across += 2) for (int along = 1; along < CELLS - 1; along += 2) {
                    var got = pixel(image, sheet.place(across, along, steep));
                    var wanted = expected.at(across, along);
                    double off = Math.max(Math.abs(got.x - wanted.x), Math.max(Math.abs(got.y - wanted.y), Math.abs(got.z - wanted.z)));
                    if (off > most) {
                        most = off;
                        worst = "%d, %d: %s instead of %s".formatted(across, along, got, wanted);
                    }
                }
            }
            ctx.check(name, most < 0.025, "all as they should be", worst);
            VfxTest.stop();
        });
    }

    /** What is on the screen where {@code at} is, counted from the effect's middle. */
    private static Vector3f pixel(NativeImage image, Vector3f at) {
        var middle = Vec3.atCenterOf(ORIGIN.get());
        var clip = CLIP.transform(new Vector4f((float) (middle.x + at.x - EYE.x), (float) (middle.y + at.y - EYE.y), (float) (middle.z + at.z - EYE.z), 1));
        int x = Mth.clamp((int) ((clip.x / clip.w * 0.5f + 0.5f) * image.getWidth()), 0, image.getWidth() - 1);
        int y = Mth.clamp((int) ((0.5f - clip.y / clip.w * 0.5f) * image.getHeight()), 0, image.getHeight() - 1);
        int color = image.getPixelRGBA(x, y);
        return new Vector3f(color & 0xFF, color >> 8 & 0xFF, color >> 16 & 0xFF).div(255);
    }

    private static void look(ServerPlayer player, Vec3 from, Vec3 at) {
        var way = at.subtract(from);
        var stand = Vec3.atCenterOf(ORIGIN.get()).add(from);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(player.serverLevel(), stand.x, stand.y - player.getEyeHeight(), stand.z,
                (float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
    }

    // ---- behind someone ----------------------------------------------------------------------

    private static List<IronGolem> someone(ServerContext sc) {
        return sc.level().getEntitiesOfClass(IronGolem.class, new AABB(ORIGIN.get()).inflate(16));
    }

    /** Iris draws entities later than the game does: they are in front of an effect all the same, and lit. */
    private static void behindSomeone(ScenarioBuilder s) {
        s.server("someone in front of it", sc -> {
            look(sc.player(), new Vec3(0, 0, AHEAD), Vec3.ZERO);
            sc.level().setDayTime(18000);
            var golem = EntityType.IRON_GOLEM.create(sc.level());
            var at = Vec3.atCenterOf(ORIGIN.get());
            golem.moveTo(at.x, at.y - 1.6, at.z + 1, 0, 0);
            golem.setNoAi(true);
            golem.setNoGravity(true);
            golem.setPersistenceRequired();
            sc.level().addFreshEntity(golem);
        }).serverTicks(5).ticks(20);
        for (var mode : new FXCompositeMode[]{FXCompositeMode.VANILLA, FXCompositeMode.LATE}) {
            s.step("behind someone, " + mode, ctx -> {
                LightTestConfig.set(PhotonConfig.INSTANCE.fxCompositeMode, mode);
                VfxTest.play(ctx, ORIGIN.get(), VfxTest.emitter(VfxTest.graph("behind", graph -> {
                    var grid = graph.system().grid(CELLS, CELLS, 1, new Vector3f(5, 4, 1));
                    grid.start(SetAttributeBlock.Color.class).input("value", new HDRColor(1, 0, 1, 1, 1));
                    grid.output(SurfaceOutputContext.class).material(new TextureMaterial(KilaTextures.WHITE), BlendMode.Preset.ALPHA);
                })));
            }).frames(12).screenshot("behind_someone_" + mode).step("they hide it, " + mode, ctx -> {
                try (var image = Screenshot.takeScreenshot(ctx.mc().getMainRenderTarget())) {
                    var chest = pixel(image, new Vector3f(0, 0.1f, 1));
                    var beside = pixel(image, new Vector3f(2.1f, 0.6f, 0));
                    ctx.check("it is there", beside.x > 0.9 && beside.y < 0.1, "magenta", beside);
                    ctx.check("behind them", chest.x < 0.8 || chest.y > 0.2, "not magenta", chest);
                }
                VfxTest.stop();
            });
        }
        s.frames(5).step("in the dark", ctx -> {
            try (var image = Screenshot.takeScreenshot(ctx.mc().getMainRenderTarget())) {
                ctx.put("dark", pixel(image, new Vector3f(0, 0.1f, 1)));
            }
            VfxTest.play(ctx, ORIGIN.get().offset(0, 0, 3), VfxTest.emitter(VfxTest.graph("lamp", graph -> {
                var lamp = graph.system().capacity(1);
                lamp.spawn(SpawnBurstBlock.class).input("count", 1f);
                lamp.start(SetAttributeBlock.Lifetime.class).input("value", 1000f);
                lamp.output(LightOutputContext.class).input("intensity", 8f).input("range", 8f);
            })));
        }).ticks(20).screenshot("someone_lit").step("a light reaches them", ctx -> {
            try (var image = Screenshot.takeScreenshot(ctx.mc().getMainRenderTarget())) {
                var lit = pixel(image, new Vector3f(0, 0.1f, 1));
                var dark = ctx.<Vector3f>get("dark");
                ctx.check("brighter", lit.length() > dark.length() + 0.15, "> " + dark, lit);
            }
            VfxTest.stop();
        });
    }
}
