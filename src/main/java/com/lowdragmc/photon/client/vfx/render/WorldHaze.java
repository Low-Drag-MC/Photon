package com.lowdragmc.photon.client.vfx.render;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** What effects do to the fog of the world the player looks at: it is the game's own fog, only closer and of another colour. */
public final class WorldHaze {
    /** Sky is this far away for the fog, in blocks, once nothing of it is to be seen: its lowest part is not much farther. */
    private static final float SKY = 11;
    /** Seconds for the light on it to follow when the camera goes from light to dark. */
    private static final float FOLLOWS_IN = 0.35f;
    private static final Map<Source, Level> SOURCES = new LinkedHashMap<>();

    private static final Vector3f COLOR = new Vector3f();
    private static float thick, begins, sight;
    private static float lit = -1;
    private static long litAt;

    /** Somebody with haze in a level. */
    public interface Source {
        void submitHaze(Consumer<Haze> sink);
    }

    /**
     * @param radius   blocks from its middle to where it ends
     * @param edge     blocks from there inwards until it is all there
     * @param begins   blocks from the eye up to which nothing is hidden; below 0 for even the nearest to have some of it
     * @param sight    blocks from the eye beyond which all is
     * @param strength up to 1
     * @param lit      from 0 to 1, how much the light of the world counts for its colour
     */
    public record Haze(Vector3d position, float radius, float edge, float begins, float sight, Vector3f color, float strength, float lit) {
        float at(Vec3 eye) {
            double distance = position.distance(eye.x, eye.y, eye.z);
            return strength * (float) Mth.smoothstep(Mth.clamp((radius - distance) / Math.max(edge, 1e-3), 0, 1));
        }
    }

    private WorldHaze() {
    }

    public static void add(Source source, Level level) {
        SOURCES.put(source, level);
    }

    public static void remove(Source source) {
        SOURCES.remove(source);
    }

    public static void levelUnloaded(Level level) {
        SOURCES.values().removeIf(where -> where == level);
    }

    /** From 0 to 1, how much of the sky and the farthest land is lost in it. */
    public static float thickness() {
        return thick;
    }

    /** The first thing of a frame that has to do with fog. */
    public static void onColor(ViewportEvent.ComputeFogColor event) {
        var camera = event.getCamera();
        look(camera);
        if (thick <= 0) return;
        event.setRed(Mth.lerp(thick, event.getRed(), COLOR.x));
        event.setGreen(Mth.lerp(thick, event.getGreen(), COLOR.y));
        event.setBlue(Mth.lerp(thick, event.getBlue(), COLOR.z));
    }

    public static void onDistance(ViewportEvent.RenderFog event) {
        if (thick <= 0 || event.getType() != FogType.NONE) return;
        boolean sky = event.getMode() == FogRenderer.FogMode.FOG_SKY;
        float near = event.getNearPlaneDistance(), far = event.getFarPlaneDistance();
        // it is thickness that adds up, not distance; and what hides more anyway stays
        float end = Math.min(far, 1 / Mth.lerp(thick, 1 / Math.max(far, 1), 1 / (sky ? Math.min(sight, SKY) : sight)));
        event.setFarPlaneDistance(end);
        event.setNearPlaneDistance(end * Mth.lerp(thick, Math.max(near, 0) / Math.max(far, 1), sky ? 0 : Math.min(begins / sight, 1)));
        event.setCanceled(true);
    }

    private static void look(Camera camera) {
        thick = 0;
        if (SOURCES.isEmpty() || camera.getFluidInCamera() != FogType.NONE) return;
        var level = camera.getEntity().level();
        var eye = camera.getPosition();
        List<Haze> around = new ArrayList<>();
        SOURCES.forEach((source, where) -> {
            if (where == level) source.submitHaze(around::add);
        });
        float clear = 1, sum = 0, ofLight = 0;
        COLOR.zero();
        begins = sight = 0;
        for (var haze : around) {
            float share = haze.at(eye);
            if (!(share > 0)) continue;
            clear *= 1 - share;
            sum += share;
            COLOR.fma(share, haze.color);
            begins += share * haze.begins;
            sight += share / Math.max(haze.sight, 0.5f);
            ofLight += share * haze.lit;
        }
        if (sum <= 0) return;
        thick = 1 - clear;
        begins /= sum;
        sight = sum / sight;
        COLOR.mul(Mth.lerp(ofLight / sum, 1, light(level, eye)) / sum);
    }

    /** As bright as the game draws a block there. */
    private static float light(Level level, Vec3 eye) {
        var at = BlockPos.containing(eye);
        float sky = LightTexture.getBrightness(level.dimensionType(), level.getBrightness(LightLayer.SKY, at));
        float ofBlocks = LightTexture.getBrightness(level.dimensionType(), level.getBrightness(LightLayer.BLOCK, at));
        float day = Mth.clamp(Mth.cos(level.getSunAngle(1)) * 2 + 0.5f, 0, 1) * (1 - level.getRainLevel(1) * 0.3f);
        float now = Math.max(Math.max(sky * Mth.lerp(day, 0.12f, 1), ofBlocks * 0.8f), 0.04f);
        long time = System.nanoTime();
        float gone = (time - litAt) / 1e9f;
        litAt = time;
        // it was not looked at for a while
        lit = lit < 0 || gone > 1 ? now : Mth.lerp(1 - (float) Math.exp(-gone / FOLLOWS_IN), lit, now);
        return lit;
    }
}
