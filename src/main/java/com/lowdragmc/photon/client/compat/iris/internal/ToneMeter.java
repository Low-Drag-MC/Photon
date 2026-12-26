package com.lowdragmc.photon.client.compat.iris.internal;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.client.compat.iris.PackScene;
import com.lowdragmc.photon.client.compat.iris.cut.CleanLook;
import com.lowdragmc.photon.client.compat.iris.cut.DistanceFade;
import com.lowdragmc.photon.client.compat.iris.cut.ExposureGuard;
import com.lowdragmc.photon.client.compat.iris.cut.LightAround;
import com.lowdragmc.photon.client.compat.iris.cut.Outcome;
import com.lowdragmc.photon.client.compat.iris.cut.PixelReadback;
import com.lowdragmc.photon.client.compat.iris.cut.Readmission;
import com.lowdragmc.photon.client.compat.iris.cut.ToneCurve;
import com.lowdragmc.photon.client.compat.iris.cut.TonePatches;
import com.lowdragmc.photon.client.compat.iris.cut.ToneScale;
import com.lowdragmc.photon.client.compat.iris.cut.ToneTable;
import com.lowdragmc.photon.client.compat.iris.cut.Veil;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Keeps a {@link ToneTable} of what the pack makes of scene colours, a piece of it every frame, so that it follows
 * the pack's exposure. It is measured where the pack adds the least light of its own, and only over the range the
 * pack tells apart: both are watched with rows of greys, read back a few frames later. So is whether the pack shows
 * anything where it was drawn: while it bends the picture, as many do under water, nothing can be measured.
 */
final class ToneMeter implements AutoCloseable {

    private enum Kind {
        /** What black shows as, to be taken off the {@link #COLOURS} that come after it. */
        BLACKS,
        /** One batch of the table. */
        COLOURS,
        /** The row of greys. */
        SURVEY
    }

    /** One square, in the {@code number}th place of its kind among the values handed from step to step. */
    private record Job(Kind kind, int place, int number) {
    }

    private static final int TILE = TonePatches.COLUMNS;
    /** The pack's exposure moves by the clock, so with few frames there is more to do in each. */
    private static final int FRAMES_BETWEEN_SURVEYS = 3, MILLIS_BETWEEN_SURVEYS = 45;
    private static final int LEAST_BATCHES = 2, MILLIS_PER_BATCH = 8;
    private static final float WEIGHT = 0.5f;
    /** By how much another place has to be better to move there. */
    private static final float LESS_DISTURBED = 4f / 255f;
    /**
     * The same while there is so much light of ours that the pack is not followed closely, and from how much on to look
     * for one then. Some of it may never be gone.
     */
    private static final float FAR_LESS_DISTURBED = 24f / 255f, FAR_TOO_DISTURBED = 60f / 255f;
    /** With less of it left there is not enough measured for the place to matter. */
    private static final float LEAST_ATTENTION = 0.25f;
    private static final int MILLIS_BETWEEN_MOVES = 500;
    /** It goes with the weather and the time of the day. */
    private static final int MILLIS_BETWEEN_FADES = 100;
    /** In stops. */
    private static final float MUCH_BRIGHTER = 0.5f;
    /** Of the greys, see {@link ToneCurve#response}. */
    private static final float LEAST_ORDER = 0.7f;
    /** To begin with, and after it was less than that, or our layers would come and go where a pack is close to it. */
    private static final float ENOUGH_ORDER = 0.8f;
    /** The screen is black, and says nothing about their order. */
    private static final float DARK = 0.1f;

    private final ExposureGuard guard;
    private final PixelReadback readback = new PixelReadback();
    private final ToneCurve[] curves = new ToneCurve[PackStep.PLACES];
    private final List<Job> jobs = new ArrayList<>();
    private @Nullable ToneTable table;
    private final ToneScale scale = new ToneScale();
    /** What one step shows, for the next one. */
    private @Nullable HDRTarget blackValues;
    private @Nullable HDRTarget tableValues;
    private @Nullable HDRTarget surveyValues;
    /** What the last step shows, and with it the screen. */
    private @Nullable HDRTarget survey;
    private @Nullable HDRTarget blacks;
    private @Nullable HDRTarget around;
    /** Of the frame whose survey is read back next. */
    private @Nullable LightAround lightAround;
    private final Veil[] veils = Stream.generate(Veil::new).limit(PackStep.PLACES).toArray(Veil[]::new);
    private final Outcome outcome = new Outcome();
    /** In this frame, and only once. */
    private boolean keepsOutcome;
    /** What the layers of this frame were drawn with. */
    private int boundPlace;
    private float boundStops;
    private int place = PackStep.MIDDLE;
    private long movedAt;
    private int nextPlace;
    private int nextBatch;
    private long lastPlan;
    private long lastSurvey;
    private int framesSinceSurvey;
    private boolean surveyOther;
    private boolean surveyAll = true;
    private boolean remeasure;
    /** All of the table was drawn since it was forgotten; whether the pack showed it in its place is not known yet. */
    private boolean whole;
    private boolean ready;
    private final Readmission readmission = new Readmission();
    private final CleanLook cleanLook = new CleanLook();
    private float order;
    private boolean isChanged;
    private final DistanceFade fade = new DistanceFade();
    private boolean goesByDepth;
    private boolean measuresFade;
    private long lastFade;

    ToneMeter(ExposureGuard guard) {
        this.guard = guard;
    }

    /**
     * In every frame, before anything is drawn into the picture.
     *
     * @param depth the texture of it that the pack's tone curve pass goes by, or 0
     * @param fills whether the level fills that texture
     */
    void at(int depth, boolean fills, Matrix4fc projection) {
        goesByDepth = depth != 0;
        fade.at(fills ? depth : 0, projection);
    }

    /**
     * In every frame until it is true, before the first {@link #plan}: whether it is known what the {@link #fade()} is.
     *
     * @param step the first one
     */
    boolean settleFade(PackStep step) {
        if (!goesByDepth || fade.isSettled()) return true;
        readback.poll();
        if (readback.idle()) measureFade(step);
        return false;
    }

    DistanceFade fade() {
        return fade;
    }

    boolean ready() {
        return ready && !cleanLook.isAsked() && !guard.isWaiting();
    }

    /** What was measured long ago says nothing about now. */
    void restart() {
        readback.close();
        Arrays.fill(curves, null);
        for (var veil : veils) veil.forget();
        readmission.forget();
        fade.forget();
        forget();
        surveyAll = true;
    }

    private void forget() {
        ready = whole = false;
        cleanLook.forget();
        remeasure = table != null;
        guard.forget();
    }

    /**
     * Once per frame, before the {@link #measure}s: what there is to do in it.
     *
     * @param isChanged whether anything of ours is in the picture
     */
    void plan(boolean isChanged) {
        this.isChanged = isChanged;
        keepsOutcome = false;
        readback.poll();
        long now = Util.getMillis();
        guard.update(now);
        jobs.clear();
        // while the screen is black or the picture bent there is no curve, and nothing to learn
        if (table != null && curves[place] != null && (remeasure || guard.attention() > 0)) {
            jobs.add(new Job(Kind.BLACKS, place, 0));
            int batches = remeasure ? ToneTable.BATCHES
                    : Math.clamp((now - lastPlan) / MILLIS_PER_BATCH, LEAST_BATCHES, ToneTable.BATCHES);
            for (int i = 0; i < batches; i++) {
                jobs.add(new Job(Kind.COLOURS, place, nextBatch));
                nextBatch = (nextBatch + 1) % ToneTable.BATCHES;
            }
        }
        lastPlan = now;
        if (goesByDepth && curves[place] != null && now - lastFade >= MILLIS_BETWEEN_FADES) {
            lastFade = now;
            measuresFade = true;
        }
        if (!isChanged) surveyAll |= cleanLook.take(view(), veils[place].stops());
        if (surveyAll) {
            for (int i = 0; i < PackStep.PLACES; i++) jobs.add(new Job(Kind.SURVEY, i, i));
            surveyAll = false;
        } else if (guard.needsLooks() && order >= LEAST_ORDER) {
            jobs.add(new Job(Kind.SURVEY, place, 0));
        } else if (++framesSinceSurvey >= FRAMES_BETWEEN_SURVEYS || now - lastSurvey >= MILLIS_BETWEEN_SURVEYS) {
            framesSinceSurvey = 0;
            lastSurvey = now;
            surveyOther = !surveyOther;
            if (!surveyOther) {
                jobs.add(new Job(Kind.SURVEY, place, 0));
            } else if (looksElsewhere()) {
                jobs.add(new Job(Kind.SURVEY, nextPlace, 0));
                nextPlace = (nextPlace + 1) % PackStep.PLACES;
            }
        }
    }

    /**
     * One of the steps from the scene to the screen, for everything planned.
     *
     * @param first the squares get the colours to be measured, not what the step before made of them
     * @param last  what comes out is the screen's
     */
    void measure(PackStep step, boolean first, boolean last) {
        if (first && measuresFade) {
            measuresFade = false;
            measureFade(step);
        }
        if (jobs.isEmpty()) return;
        var surveyed = jobs.stream().filter(job -> job.kind == Kind.SURVEY).map(Job::place).toList();
        if (last && !surveyed.isEmpty()) survey = target(survey, TILE, TILE * surveyed.size());
        if (first && !surveyed.isEmpty()) {
            around = target(around, LightAround.WIDTH, LightAround.HEIGHT);
            LightAround.draw(step.picture(), around);
            // ahead of the survey, and so there before it
            readback.request(around, pixels -> lightAround = LightAround.of(pixels));
            keepsOutcome = isChanged && ready() && place == boundPlace;
            if (keepsOutcome) outcome.keep(step.picture());
        }
        // the patches would show as what lies behind them does
        boolean near = first && goesByDepth && fade.mayMatter();
        for (var job : jobs) {
            int framebuffer = step.input(job.place);
            int x = PackStep.x(job.place), y = PackStep.y(job.place);
            int number = job.number * TonePatches.COUNT;
            if (!first) {
                TonePatches.drawValues(framebuffer, x, y, values(job.kind), number);
            } else {
                switch (job.kind) {
                    case BLACKS -> TonePatches.drawBlacks(framebuffer, x, y, table.range());
                    case COLOURS -> TonePatches.drawLevels(framebuffer, x, y, number, table.range());
                    case SURVEY -> TonePatches.drawGreys(framebuffer, x, y);
                }
            }
            if (near) step.drawNear();
            else step.draw();
            if (!last) {
                step.gather(values(job.kind), number);
            } else {
                switch (job.kind) {
                    case BLACKS -> step.gather(blacks = blacks == null ? TonePatches.createSquare() : blacks, 0);
                    case COLOURS -> table.measure(step.output(), x, y, job.number, remeasure ? 1 : WEIGHT * guard.attention(), blacks, scale);
                    case SURVEY -> step.gather(survey, number);
                }
            }
        }
        step.end();
        if (!last) return;
        if (jobs.getFirst().kind == Kind.BLACKS) {
            table.update(remeasure);
            whole |= remeasure;
            remeasure = false;
        }
        long now = Util.getMillis();
        var light = guard.light();
        boolean changed = isChanged;
        if (!surveyed.isEmpty()) readback.request(survey, pixels -> surveyed(pixels, surveyed, changed, light, now));
        jobs.clear();
    }

    /** By the first step alone: what it makes of a colour by how far away it is, the steps after it cannot tell apart. */
    private void measureFade(PackStep step) {
        DistanceFade.drawGreys(step.input(place), PackStep.x(place), PackStep.y(place));
        step.drawDistances();
        step.gather(fade.report(), 0);
        step.end();
        readback.request(fade.report(), fade::look);
    }

    /** After the {@link #measure}s, with what came of these layers on the screen. */
    void shown(List<PackScene.Layer> layers, int screen) {
        if (!keepsOutcome) return;
        keepsOutcome = false;
        int then = place, count = layers.size();
        float given = boundStops;
        // after the light around in the same frame
        readback.request(outcome.compare(layers, screen, table, given, fade), pixels -> {
            if (!ready || !Outcome.areThere(pixels, count)) return;
            // while the pack is not followed the table is of another exposure
            float weight = WEIGHT * guard.attention();
            float brighter = weight == 0 ? Float.NaN : Outcome.stops(pixels, count, lightAround);
            float before = veils[then].stops();
            long now = Util.getMillis();
            veils[then].cameOut(brighter, given, weight, now);
            if (then != place) return;
            // its bloom changes what the greys show as, and that is not the pack's exposure on the move
            if (Math.abs(veils[then].stops() - before) > MUCH_BRIGHTER) guard.startOver();
            // so bright that the pack is not followed, or all of it as bright as can be shown, with no soft edge
            if (veils[then].needsALookWithout(now)) cleanLook.ask(view(), now);
        });
    }

    private static CleanLook.View view() {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        return new CleanLook.View(camera.getPosition(), new Vector3f(camera.getLookVector()));
    }

    private HDRTarget values(Kind kind) {
        return switch (kind) {
            case BLACKS -> blackValues = blackValues == null ? TonePatches.createSquare() : blackValues;
            case COLOURS -> tableValues = tableValues == null ? ToneTable.createValues() : tableValues;
            case SURVEY -> surveyValues = target(surveyValues, TILE, TILE * PackStep.PLACES);
        };
    }

    /**
     * @param changed whether anything of ours was in the picture then
     * @param light   of that, and {@code at} when that was
     */
    private void surveyed(float[] pixels, List<Integer> places, boolean changed, ExposureGuard.Light light, long at) {
        boolean wasUnseen = curves[place] == null;
        for (int i = 0; i < places.size(); i++) {
            curves[places.get(i)] = curve(pixels, i * TonePatches.COUNT, places.get(i), changed);
        }
        // light of ours is as much brighter or darker from now on
        if (!changed && cleanLook.hasFound(veils[place].stops())) guard.startOver();
        int inUse = places.indexOf(place);
        if (inUse >= 0) {
            int first = inUse * TonePatches.COUNT;
            order = ToneCurve.response(pixels, first);
            boolean mayGoIn = !ready && readmission.mayGoIn(curves[place] != null && order >= ENOUGH_ORDER, Util.getMillis());
            if (curves[place] != null) {
                guard.look(ToneCurve.greys(pixels, first), light, at);
                if (mayGoIn && whole && guard.isKnown() && (!goesByDepth || fade.isSettled())) {
                    ready = true;
                    readmission.wentIn(Util.getMillis());
                }
            } else {
                // the other places have only not been looked at since; some packs bend a part of the picture at a time
                boolean all = places.size() == PackStep.PLACES;
                if (!all) Arrays.fill(curves, null);
                if (!all && ready) {
                    surveyAll = true;
                    return;
                }
                if (Arrays.stream(curves).allMatch(Objects::isNull)) {
                    guard.lookedInVain(Util.getMillis());
                    if (TonePatches.brightness(pixels, first) > DARK) {
                        if (ready && changed) {
                            readmission.hadToGo(Util.getMillis());
                            for (var veil : veils) veil.hadToGo();
                        }
                        forget();
                    }
                }
            }
        }
        if (curves[place] == null || looksElsewhere()) moveToTheBest(pixels, places);
        var curve = curves[place];
        if (curve == null || guard.attention() < 1) return;
        if (table == null) {
            table = new ToneTable();
        } else if (curve.fits(table.range())) {
            remeasure |= wasUnseen;
            return;
        }
        var range = curve.range();
        table.setRange(range.x, range.y);
        remeasure = true;
    }

    /** Null if nothing can be measured in that place. */
    private @Nullable ToneCurve curve(float[] pixels, int first, int place, boolean changed) {
        var curve = ToneCurve.response(pixels, first) < LEAST_ORDER ? null : ToneCurve.of(pixels, first);
        if (curve == null) return null;
        var screen = PackStep.screen();
        float middle = TonePatches.SIZE / 2f;
        float x = (PackStep.x(place) + middle) / screen.width, y = (PackStep.y(place) + middle) / screen.height;
        // as slowly as the table
        veils[place].look(curve, lightAround, x, y, WEIGHT * guard.attention(), changed, Util.getMillis());
        if (veils[place].isThick()) return null;
        scale.look(pixels, first, curve.disturbance(), Util.getMillis());
        return curve;
    }

    private float disturbance(int place) {
        // what is known is no reason to go where it has to be guessed, and to be back once it is known there
        float guessed = veils[place].isKnown(Util.getMillis()) ? 0 : veils[place].stops();
        return curves[place].disturbance() + guessed * LESS_DISTURBED;
    }

    private boolean looksElsewhere() {
        return guard.attention() == 1 || guard.attention() >= LEAST_ATTENTION && curves[place] != null
                && curves[place].disturbance() > FAR_TOO_DISTURBED;
    }

    private void moveToTheBest(float[] pixels, List<Integer> places) {
        long now = Util.getMillis();
        // what is found out in one place only is there some frames later
        if (curves[place] != null && now - movedAt < MILLIS_BETWEEN_MOVES) return;
        float better = guard.attention() == 1 || curves[place] == null ? LESS_DISTURBED : FAR_LESS_DISTURBED;
        int best = place;
        for (int i = 0; i < PackStep.PLACES; i++) {
            // how it was there some looks ago may be long gone
            if (curves[i] == null || curves[place] != null && !places.contains(i)) continue;
            if (curves[best] == null || disturbance(i) < disturbance(best) - better) best = i;
        }
        if (best == place) return;
        // where the picture is bent by now there is nothing to compare, and through a thick one nothing was told
        boolean isSeen = curves[place] != null;
        if (!veils[place].isThick()) veils[best].comeFrom(veils[place], isSeen ? curves[best].middle() - curves[place].middle() : 0);
        // all of the table along with it
        remeasure |= isSeen && isChanged;
        place = best;
        movedAt = now;
        guard.startOver();
        if (places.contains(place)) order = ToneCurve.response(pixels, places.indexOf(place) * TonePatches.COUNT);
    }

    /** See {@link ToneTable#bind}. Only when {@link #ready()}. */
    void bind(ShaderInstance shader) {
        if (table == null) return;
        boundPlace = place;
        boundStops = veils[place].stops();
        table.bind(shader, boundStops);
    }

    static HDRTarget target(@Nullable HDRTarget old, int width, int height) {
        if (old != null && old.width == width && old.height == height) return old;
        if (old != null) old.destroyBuffers();
        return new HDRTarget(width, height, GL11.GL_NEAREST, false);
    }

    @Override
    public String toString() {
        if (table == null) return "no table yet";
        var curve = curves[place];
        var seen = curve == null ? "unseen" : "haze %.0f, unevenness %.0f, %s".formatted(curve.haze() * 255,
                curve.unevenness() * 255, veils[place]);
        return "at %d (%s, greys %.0f%% in order, %s), stops %.1f to %.1f, %s%s".formatted(place, seen, order * 100,
                scale, table.range().x(), table.range().y(), guard, goesByDepth ? ", " + fade : "");
    }

    @Override
    public void close() {
        readback.close();
        for (var target : new HDRTarget[]{blackValues, tableValues, surveyValues, survey, blacks, around}) {
            if (target != null) target.destroyBuffers();
        }
        if (table != null) table.close();
        scale.close();
        fade.close();
        outcome.close();
        keepsOutcome = false;
        blackValues = tableValues = surveyValues = survey = blacks = around = null;
        table = null;
        ready = false;
    }
}
