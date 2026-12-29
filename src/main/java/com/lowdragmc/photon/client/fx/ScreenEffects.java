package com.lowdragmc.photon.client.fx;

import com.lowdragmc.photon.PhotonConfig;
import com.lowdragmc.photon.client.fx.timeline.PostProcessClip;
import com.lowdragmc.photon.client.postfx.runtime.PostEffectStack;
import com.lowdragmc.photon.client.postfx.runtime.PostFXCamera;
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
import org.joml.Vector3d;
import org.joml.Vector3f;

/** What happens to the picture for a moment because something happened in the world: the camera shakes, a post effect flares up. Render thread only. */
public final class ScreenEffects {
    /** However many blows there are, the camera never turns further than this, in degrees. */
    private static final float MOST = 14;
    private static final PerlinNoise NOISE = PerlinNoise.create(RandomSource.create(20261229), 0, 1);

    private static final List<Moment> MOMENTS = new ArrayList<>();
    private static double last = Double.NaN;
    /** Where all of them are. */
    private static WeakReference<Level> level = new WeakReference<>(null);

    private ScreenEffects() {
    }

    /**
     * @param pace     how fast its time goes, 1 for that of the world
     * @param distance beyond which nothing is left of it; 0 for the same everywhere
     */
    private abstract static class Moment {
        private final Vector3d at;
        private final float distance;
        private final float seconds;
        private final DoubleSupplier pace;
        float age;

        private Moment(Vector3d at, float distance, float seconds, DoubleSupplier pace) {
            this.at = new Vector3d(at);
            this.distance = distance;
            this.seconds = Math.max(seconds, 1e-3f);
            this.pace = pace;
        }

        /** Of its strength, what is left where the camera is. */
        final float near() {
            if (distance <= 0) return 1;
            var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            float left = Mth.clamp(1 - (float) at.distance(camera.x, camera.y, camera.z) / distance, 0, 1);
            return left * left * (3 - 2 * left);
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

        private Shake(Vector3d at, float distance, float seconds, DoubleSupplier pace, float degrees, float perSecond) {
            super(at, distance, seconds, pace);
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

        private Flare(float distance, float seconds, DoubleSupplier pace, PostProcessClip clip, PostEffectStack stack, Where where, List<Entity> entities, boolean hidesHand) {
            super(where.at(), distance, seconds, pace);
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
    public static void shake(Vector3d at, float distance, float seconds, float degrees, float perSecond, DoubleSupplier pace) {
        if (degrees > 0 && seconds > 0) MOMENTS.add(new Shake(at, distance, seconds, pace, degrees, perSecond));
    }

    /**
     * Plays {@code clip} once within {@code seconds}, whatever its own length.
     *
     * @param entities  those its mask is about, see {@link com.lowdragmc.photon.client.fx.MaskedEntities}
     * @param hidesHand whether the hand of the first person is not drawn meanwhile: it would be on top of the effect
     */
    public static void flare(Where where, float distance, float seconds, PostProcessClip clip, PostEffectStack stack, List<Entity> entities, boolean hidesHand, DoubleSupplier pace) {
        if (clip.effectPath() != null && seconds > 0) MOMENTS.add(new Flare(distance, seconds, pace, clip, stack, where, entities, hidesHand));
    }

    /** Before anything is drawn. */
    public static void onFrame() {
        var client = Minecraft.getInstance();
        if (client.level == null || client.level != level.get()) {
            MOMENTS.clear();
            last = Double.NaN;
            level = new WeakReference<>(client.level);
        }
        if (client.level == null) return;
        double now = client.level.getGameTime() + client.getTimer().getGameTimeDeltaPartialTick(false);
        float passed = Double.isNaN(last) ? 0 : (float) Mth.clamp((now - last) / 20, 0, 0.25);
        last = now;
        if (MOMENTS.isEmpty()) return;
        MOMENTS.removeIf(moment -> (moment.age += passed * (float) moment.pace.getAsDouble()) >= moment.seconds);
        MOMENTS.forEach(Moment::show);
    }

    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        if (MOMENTS.isEmpty()) return;
        float pitch = 0, yaw = 0, roll = 0;
        for (var moment : MOMENTS) {
            if (!(moment instanceof Shake shake)) continue;
            pitch += shake.along(0);
            yaw += shake.along(1);
            roll += shake.along(2);
        }
        float share = PhotonConfig.INSTANCE.cameraShake.get().floatValue();
        event.setPitch(event.getPitch() + share * Mth.clamp(pitch, -MOST, MOST));
        event.setYaw(event.getYaw() + share * Mth.clamp(yaw, -MOST, MOST));
        event.setRoll(event.getRoll() + share * Mth.clamp(roll, -MOST, MOST) * 0.7f);
    }

    public static void onHand(RenderHandEvent event) {
        for (var moment : MOMENTS) {
            if (moment instanceof Flare flare && flare.hidesHand && flare.stack == PostEffectStack.GLOBAL && PhotonConfig.INSTANCE.enableCustomEffects.get()) event.setCanceled(true);
        }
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
