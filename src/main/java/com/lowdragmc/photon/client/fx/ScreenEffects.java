package com.lowdragmc.photon.client.fx;

import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.fx.timeline.PostProcessClip;
import com.lowdragmc.photon.client.postfx.runtime.PostEffectStack;
import com.lowdragmc.photon.client.postfx.runtime.PostFXCamera;
import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** What happens to the picture for a moment because something happened in the world: the camera shakes, a post effect flares up. Render thread only. */
public final class ScreenEffects {
    /** However many blows there are, the camera never turns further than this, in degrees. */
    private static final float MOST = 14;
    private static final PerlinNoise NOISE = PerlinNoise.create(RandomSource.create(20261229), 0, 1);

    /** Frames after which what belongs to a scene nobody looks at any more is over. */
    private static final int LEFT = 40;

    private static final List<Moment> MOMENTS = new ArrayList<>();
    private static int frames;

    private ScreenEffects() {
    }

    private abstract static class Moment {
        private final Level level;
        private final Vector3d at;
        private final float distance;
        private final float seconds;
        private final DoubleSupplier pace;
        private double last = Double.NaN;
        private int frame = frames;
        float age;

        /**
         * @param pace     how fast its time goes, 1 for that of the world
         * @param distance beyond which nothing is left of it; 0 for the same everywhere
         */
        private Moment(Level level, Vector3d at, float distance, float seconds, DoubleSupplier pace) {
            this.level = level;
            this.at = new Vector3d(at);
            this.distance = distance;
            this.seconds = Math.max(seconds, 1e-3f);
            this.pace = pace;
        }

        /** Of its strength, what is left where the camera is. */
        final float near() {
            if (distance <= 0) return 1;
            float left = Mth.clamp(1 - (float) away(level, at) / distance, 0, 1);
            return left * left * (3 - 2 * left);
        }

        /** @param now in ticks, on the clock of its world */
        final boolean goesOn(double now) {
            float passed = Double.isNaN(last) ? 0 : (float) Mth.clamp((now - last) / 20, 0, 0.25);
            last = now;
            frame = frames;
            age += passed * (float) pace.getAsDouble();
            return age < seconds;
        }

        final float share() {
            return age / seconds;
        }

        void show() {
        }
    }

    private static final class Shake extends Moment {
        private final float degrees;
        private final float perSecond;
        private final double seed = Math.random() * 512;

        private Shake(Level level, Vector3d at, float distance, float seconds, DoubleSupplier pace, float degrees, float perSecond) {
            super(level, at, distance, seconds, pace);
            this.degrees = degrees;
            this.perSecond = perSecond;
        }

        private float along(int axis) {
            float left = 1 - share();
            return degrees * near() * left * left * (float) NOISE.getValue(age * perSecond, seed + axis * 31.7, 0) * 2;
        }
    }

    /**
     * Where on the screen it is.
     *
     * @param center    the parameter of the effect that is told where {@code at} is, from 0 to 1. Blank for none
     * @param direction the one that is told which way {@code towards} points there, of length 1 at most: less when it points at the camera or away. Blank for none
     */
    public record Where(Vector3d at, Vector3f towards, String center, String direction) {
        public Where {
            at = new Vector3d(at);
            towards = new Vector3f(towards);
        }

        private void tell(Map<String, Object> params, PostEffectStack stack) {
            if (!center.isBlank()) params.put(center, PostFXCamera.find(at, stack));
            if (!direction.isBlank() && towards.lengthSquared() > 0) params.put(direction, PostFXCamera.direction(towards, stack));
        }
    }

    private static final class Flare extends Moment {
        private final PostProcessClip clip;
        private final PostEffectStack stack;
        private final Where where;
        /** Those it is about when it begins. */
        private final List<WeakReference<Entity>> entities;
        private final boolean hidesHand;

        private Flare(Level level, float distance, float seconds, DoubleSupplier pace, PostProcessClip clip, PostEffectStack stack, Where where, List<Entity> entities, boolean hidesHand) {
            super(level, where.at(), distance, seconds, pace);
            this.clip = clip.copy();
            // what is random about it is that for as long as it lasts, and something else the next time
            this.clip.seed(ThreadLocalRandom.current().nextLong());
            this.stack = stack;
            this.where = where;
            this.entities = entities.stream().map(WeakReference::new).toList();
            this.hidesHand = hidesHand;
        }

        @Override
        void show() {
            double at = share() * clip.duration();
            float weight = clip.weightAt(at) * near();
            if (weight <= 0) return;
            var params = new LinkedHashMap<>(clip.sampleParams(at));
            where.tell(params, stack);
            stack.submit(clip.effectPath(), params, weight);
            if (!clip.entities().isUsed()) return;
            stack.mask(entities.stream().map(WeakReference::get).filter(Objects::nonNull).toList(), clip.entityGroup(), clip.entities().isThroughWalls());
        }
    }

    /** Turns the camera to and fro, less and less. */
    public static void shake(Level level, Vector3d at, float distance, float seconds, float degrees, float perSecond, DoubleSupplier pace) {
        if (degrees > 0 && seconds > 0) MOMENTS.add(new Shake(level, at, distance, seconds, pace, degrees, perSecond));
    }

    /**
     * Plays {@code clip} once within {@code seconds}, whatever its own length.
     *
     * @param entities  those its mask is about, see {@link com.lowdragmc.photon.client.fx.MaskedEntities}
     * @param hidesHand whether the hand of the first person is not drawn meanwhile: it would be on top of the effect
     */
    public static void flare(Level level, Where where, float distance, float seconds, PostProcessClip clip, PostEffectStack stack, List<Entity> entities, boolean hidesHand, DoubleSupplier pace) {
        if (clip.effectPath() != null && seconds > 0) MOMENTS.add(new Flare(level, distance, seconds, pace, clip, stack, where, entities, hidesHand));
    }

    /** Before anything is drawn. */
    public static void onFrame() {
        frames++;
        if (MOMENTS.isEmpty()) return;
        var client = Minecraft.getInstance();
        MOMENTS.removeIf(moment -> moment.level != client.level && frames - moment.frame > LEFT);
        if (client.level != null) onFrame(client.level, client.level.getGameTime() + client.getTimer().getGameTimeDeltaPartialTick(false));
    }

    /** Before the effects of a scene in an editor are drawn, whose time can stand still. */
    public static void onFrame(Level level, double ticks) {
        if (MOMENTS.isEmpty()) return;
        MOMENTS.removeIf(moment -> moment.level == level && !moment.goesOn(ticks));
        for (var moment : MOMENTS) if (moment.level == level) moment.show();
    }

    /** All that goes on in {@code level} is over at once. */
    public static void stop(Level level) {
        MOMENTS.removeIf(moment -> moment.level == level);
    }

    /** How far away the camera is that shows {@code level}. */
    public static double away(Level level, Vector3d at) {
        var client = Minecraft.getInstance();
        var camera = level == client.level ? client.gameRenderer.getMainCamera().getPosition() : PostFXCamera.position(PostEffectStack.EDITOR_SCENE);
        return at.distance(camera.x, camera.y, camera.z);
    }

    /** By how much the camera is turned now, in degrees: up or down, to the sides, and over. */
    private static Vector3f turned(@Nullable Level level) {
        var turned = new Vector3f();
        for (var moment : MOMENTS) if (moment.level == level && moment instanceof Shake shake) turned.add(shake.along(0), shake.along(1), shake.along(2));
        turned.set(Mth.clamp(turned.x, -MOST, MOST), Mth.clamp(turned.y, -MOST, MOST), Mth.clamp(turned.z, -MOST, MOST) * 0.7f);
        return turned.mul(PhotonConfig.INSTANCE.cameraShake.get().floatValue());
    }

    /** Turns the camera of a scene in an editor, just before that is drawn. */
    public static void turnScene(Level level) {
        if (MOMENTS.isEmpty()) return;
        var turned = turned(level).mul(Mth.DEG_TO_RAD);
        var view = RenderSystem.getModelViewStack();
        view.set(new Matrix4f().rotateZ(turned.z).rotateX(turned.x).rotateY(turned.y).mul(view));
        RenderSystem.applyModelViewMatrix();
    }

    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        if (MOMENTS.isEmpty()) return;
        var turned = turned(Minecraft.getInstance().level);
        event.setPitch(event.getPitch() + turned.x);
        event.setYaw(event.getYaw() + turned.y);
        event.setRoll(event.getRoll() + turned.z);
    }

    public static void onHand(RenderHandEvent event) {
        if (MOMENTS.isEmpty() || !PhotonConfig.INSTANCE.enableCustomEffects.get()) return;
        var level = Minecraft.getInstance().level;
        for (var moment : MOMENTS) if (moment.level == level && moment instanceof Flare flare && flare.hidesHand) event.setCanceled(true);
    }

    /** What the camera is turned by now, in degrees. */
    public static float shaking() {
        float most = 0;
        for (var moment : MOMENTS) if (moment instanceof Shake shake) most += Math.abs(shake.along(0)) + Math.abs(shake.along(1));
        return most;
    }

    public static int going() {
        return MOMENTS.size();
    }
}
