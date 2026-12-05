package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaProjection.Orientation;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.HashMap;
import java.util.Map;

/**
 * KilaMaterial's projection under an orthographic camera, in the editor's scene: the decal's uv, shown by the UV debug
 * view, read back at points on the platform and compared with the box, for the ground and both box orientations.
 */
@LDLRegisterClient(name = "kila_projection_ortho", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class KilaProjectionOrthoScenario implements UIScenario {
    /** the ortho box's half width, in blocks */
    private static final float ZOOM = 3;
    private static final float YAW = 30;
    private static final float PITCH = 55;
    /** ⚠️ MIRRORED FROM FXEditor: where the editor's effect root stands, over the platform whose top is at 1 */
    private static final Vector3f ROOT = new Vector3f(0.5f, 2, 0.5f);
    private static final float PLATFORM_TOP = 1;

    private record Round(String tag, Orientation orientation, ParticleConfig.Space space, boolean instanced) {
    }

    private static final Round[] ROUNDS = {
            new Round("ortho_ground_cpu", Orientation.GROUND, ParticleConfig.Space.World, false),
            new Round("ortho_emitter_cpu", Orientation.EMITTER, ParticleConfig.Space.Local, false),
            new Round("ortho_emitter_gpu", Orientation.EMITTER, ParticleConfig.Space.World, true),
            new Round("ortho_particle_gpu", Orientation.PARTICLE, ParticleConfig.Space.Local, true),
            new Round("ortho_particle_cpu", Orientation.PARTICLE, ParticleConfig.Space.World, false)};

    /** What a capture was taken of, and where on the window the scene drew. */
    private record Shot(KilaProjectionPoseScenario.Box box, float groundY, Matrix4f viewProjection, int left, int top,
                        int width, int height) {
    }

    private static final Map<String, Shot> SHOTS = new HashMap<>();

    @Override
    public void define(ScenarioBuilder s) {
        s.openModularUI("photon editor", ctx -> {
                    SHOTS.clear();
                    var window = EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new);
                    return new ModularUI(UI.of(window.setId("fx_editor")))
                            .shouldCloseOnEsc(false)
                            .shouldCloseOnKeyInventory(false);
                })
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .frames(10);
        for (var round : ROUNDS) {
            s.step("load " + round.tag(), ctx -> load(ctx, round))
                    .frames(20)
                    .step("hold " + round.tag(), ctx -> {
                        var view = KilaUiTestKit.editor(ctx).sceneView;
                        view.particleManager.pause();
                        view.simulateTo(10);
                    })
                    .frames(10)
                    .step("record " + round.tag(), ctx -> record(ctx, round))
                    .screenshot(round.tag());
        }
        s.step("the pictures", KilaProjectionOrthoScenario::comparePictures)
                .teardown("perspective again, and close the project", ctx -> {
                    var editors = ctx.query().type(FXEditor.class).list();
                    if (editors.isEmpty()) return;
                    var editor = editors.getFirst().as(FXEditor.class);
                    editor.sceneView.sceneEditor.scene.useOrtho(false);
                    editor.closeCurrentProject(false, null);
                });
    }

    private static float groundY(FXEditor editor) {
        var level = editor.sceneView.level;
        for (int y = 12; y > -12; y--) {
            if (!level.getBlockState(new BlockPos(0, y, 0)).isAir()) return y + 1;
        }
        return 0;
    }

    private static void load(TestContext ctx, Round round) {
        var editor = KilaUiTestKit.editor(ctx);
        var project = new FXProject();
        var emitter = KilaProjectionPoseScenario.emitter(KilaProjectionPoseScenario.debugUv(round.orientation()),
                round.space(), round.instanced());
        emitter.transform().localPosition(new Vector3f(0.5f, PLATFORM_TOP + KilaProjectionPoseScenario.HEIGHT, 0.5f).sub(ROOT));
        project.getFx().getFxData().objects().add(emitter);
        // with a project open, loading asks whether to open a new window instead
        editor.closeCurrentProject(false, null);
        editor.loadProject(project, null);
        EditorViews.show(editor.sceneView);
        var scene = editor.sceneView.sceneEditor.scene;
        scene.useOrtho(true);
        scene.setZoom(ZOOM);
        scene.setCenter(new Vector3f(0.5f, PLATFORM_TOP + KilaProjectionPoseScenario.HEIGHT, 0.5f));
        scene.setCameraYawAndPitch(YAW, PITCH);
    }

    private static void record(TestContext ctx, Round round) {
        var editor = KilaUiTestKit.editor(ctx);
        ctx.require("the editor runs the effect", editor.runtime != null);
        var particle = KilaProjectionPoseScenario.particle(editor.runtime.objects.values());
        ctx.require("the particle of " + round.tag() + " is alive", particle != null);
        var centre = particle.getWorldPos(0);
        float ground = groundY(editor);
        ctx.check("the particle of " + round.tag() + " floats over the platform",
                Math.abs(centre.y - ground - KilaProjectionPoseScenario.HEIGHT) < 0.2f,
                "~" + KilaProjectionPoseScenario.HEIGHT + " above " + ground, centre.toString());

        var scene = editor.sceneView.sceneEditor.scene;
        var window = ctx.mc().getWindow();
        double toX = (double) window.getWidth() / window.getGuiScaledWidth();
        double toY = (double) window.getHeight() / window.getGuiScaledHeight();
        // as ImmediateWorldSceneRenderer turns the scene's box into its viewport
        int width = (int) (scene.getContentWidth() * toX);
        int height = (int) (scene.getPaddingHeight() * toY);
        int left = (int) (scene.getContentX() * toX);
        int top = (int) (scene.getContentY() * toY);
        float aspect = (float) width / height;
        var lookAt = new Vector3f(0.5f, PLATFORM_TOP + KilaProjectionPoseScenario.HEIGHT, 0.5f);
        double yaw = Math.toRadians(YAW);
        var eye = new Vector3f((float) Math.cos(yaw), (float) Math.tan(Math.toRadians(PITCH)), (float) Math.sin(yaw))
                .normalize(scene.camZoom()).add(lookAt);
        var viewProjection = new Matrix4f().setOrtho(-ZOOM, ZOOM, -ZOOM / aspect, ZOOM / aspect, -ZOOM, ZOOM)
                .lookAt(eye, lookAt, new Vector3f(0, 1, 0));
        var box = KilaProjectionPoseScenario.expected(round.orientation(), round.space(), centre);
        SHOTS.put(round.tag(), new Shot(box, ground, viewProjection, left, top, width, height));
    }

    @Nullable
    private static int[] pixel(Shot shot, Vector3f p) {
        var clip = shot.viewProjection().transform(new Vector4f(p, 1f));
        int x = shot.left() + Math.round((clip.x / clip.w * 0.5f + 0.5f) * shot.width());
        int y = shot.top() + Math.round((0.5f - clip.y / clip.w * 0.5f) * shot.height());
        if (x < shot.left() + 4 || y < shot.top() + 4 || x > shot.left() + shot.width() - 4 || y > shot.top() + shot.height() - 4) {
            return null;
        }
        return new int[]{x, y};
    }

    private static void comparePictures(TestContext ctx) {
        for (var round : ROUNDS) {
            var shot = SHOTS.get(round.tag());
            ctx.require("the " + round.tag() + " round was recorded", shot != null && shot.box() != null);
            var capture = ScreenshotCompare.load(ctx, round.tag());
            ctx.require("the " + round.tag() + " capture exists", capture != null);
            KilaProjectionPoseScenario.checkUv(ctx, round.tag(), capture, shot.box(), shot.groundY(), p -> pixel(shot, p));
        }
    }
}
