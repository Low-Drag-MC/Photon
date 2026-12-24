package com.lowdragmc.photon.client.compat.iris.internal;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.client.compat.iris.cut.PixelReadback;
import com.lowdragmc.photon.client.compat.iris.cut.ToneCurve;
import com.lowdragmc.photon.client.compat.iris.cut.TonePatches;
import com.lowdragmc.photon.client.compat.iris.cut.ToneTable;
import net.minecraft.client.renderer.ShaderInstance;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps a {@link ToneTable} of what the pack makes of scene colours, a piece of it every frame, so that it follows
 * the pack's exposure. It is measured where the pack adds the least light of its own, and only over the range the
 * pack tells apart: both are watched with rows of greys, read back a few frames later.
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
    private static final int FRAMES_BETWEEN_SURVEYS = 3;
    private static final int BATCHES_PER_FRAME = 2;
    private static final float WEIGHT = 0.5f;
    /** By how much another place has to be better to move there. */
    private static final float LESS_DISTURBED = 4f / 255f;
    private static final float LEAST_STOPS = 8;

    private final PixelReadback readback = new PixelReadback();
    private final ToneCurve[] curves = new ToneCurve[PackStep.PLACES];
    private final List<Job> jobs = new ArrayList<>();
    private @Nullable ToneTable table;
    /** What one step shows, for the next one. */
    private @Nullable HDRTarget blackValues;
    private @Nullable HDRTarget tableValues;
    private @Nullable HDRTarget surveyValues;
    /** What the last step shows, and with it the screen. */
    private @Nullable HDRTarget survey;
    private @Nullable HDRTarget blacks;
    private int place = PackStep.MIDDLE;
    private int nextPlace;
    private int nextBatch;
    private int frame;
    private float attention = 1;
    private boolean surveyAll = true;
    private boolean remeasure;
    private boolean ready;

    boolean ready() {
        return ready;
    }

    /** What was measured long ago says nothing about now. */
    void restart() {
        ready = false;
        surveyAll = true;
        remeasure = table != null;
        attention = 1;
    }

    /**
     * How closely to follow the pack from now on, 0 to 1. A picture that sets the exposure itself must not have it
     * divided out again: each would push the other further.
     */
    void setAttention(float attention) {
        this.attention = attention;
    }

    /** Once per frame, before the {@link #measure}s: what there is to do in it. */
    void plan() {
        readback.poll();
        jobs.clear();
        frame++;
        if (table != null && (remeasure || attention > 0)) {
            jobs.add(new Job(Kind.BLACKS, place, 0));
            for (int i = 0; i < (remeasure ? ToneTable.BATCHES : BATCHES_PER_FRAME); i++) {
                jobs.add(new Job(Kind.COLOURS, place, nextBatch));
                nextBatch = (nextBatch + 1) % ToneTable.BATCHES;
            }
        }
        if (surveyAll) {
            for (int i = 0; i < PackStep.PLACES; i++) jobs.add(new Job(Kind.SURVEY, i, i));
            surveyAll = false;
        } else if (frame % FRAMES_BETWEEN_SURVEYS == 0 && attention == 1) {
            jobs.add(new Job(Kind.SURVEY, nextPlace, 0));
            nextPlace = (nextPlace + 1) % PackStep.PLACES;
        }
    }

    /**
     * One of the steps from the scene to the screen, for everything planned.
     *
     * @param first the squares get the colours to be measured, not what the step before made of them
     * @param last  what comes out is the screen's
     */
    void measure(PackStep step, boolean first, boolean last) {
        if (jobs.isEmpty()) return;
        var surveyed = jobs.stream().filter(job -> job.kind == Kind.SURVEY).map(Job::place).toList();
        if (last && !surveyed.isEmpty()) survey = target(survey, TILE, TILE * surveyed.size());
        for (var job : jobs) {
            int framebuffer = step.input(job.place);
            int x = PackStep.x(job.place), y = PackStep.y(job.place);
            int number = job.number * TonePatches.COUNT;
            if (!first) {
                TonePatches.drawValues(framebuffer, x, y, values(job.kind), number);
            } else {
                switch (job.kind) {
                    case BLACKS -> TonePatches.drawBlacks(framebuffer, x, y);
                    case COLOURS -> TonePatches.drawLevels(framebuffer, x, y, number, table.range());
                    case SURVEY -> TonePatches.drawGreys(framebuffer, x, y);
                }
            }
            step.draw();
            if (!last) {
                step.gather(values(job.kind), number);
            } else {
                switch (job.kind) {
                    case BLACKS -> step.gather(blacks = blacks == null ? TonePatches.createSquare() : blacks, 0);
                    case COLOURS -> table.measure(step.output(), x, y, job.number, remeasure ? 1 : WEIGHT * attention, blacks);
                    case SURVEY -> step.gather(survey, number);
                }
            }
        }
        step.end();
        if (!last) return;
        if (jobs.getFirst().kind == Kind.BLACKS) {
            table.update(remeasure);
            remeasure = false;
            ready = true;
        }
        if (!surveyed.isEmpty()) readback.request(survey, pixels -> surveyed(pixels, surveyed));
        jobs.clear();
    }

    private HDRTarget values(Kind kind) {
        return switch (kind) {
            case BLACKS -> blackValues = blackValues == null ? TonePatches.createSquare() : blackValues;
            case COLOURS -> tableValues = tableValues == null ? ToneTable.createValues() : tableValues;
            case SURVEY -> surveyValues = target(surveyValues, TILE, TILE * PackStep.PLACES);
        };
    }

    private void surveyed(float[] pixels, List<Integer> places) {
        for (int i = 0; i < places.size(); i++) curves[places.get(i)] = ToneCurve.of(pixels, i * TonePatches.COUNT);
        if (attention < 1) return;
        for (int i = 0; i < PackStep.PLACES; i++) {
            if (curves[i] == null) continue;
            if (curves[place] == null || curves[i].disturbance() < curves[place].disturbance() - LESS_DISTURBED) place = i;
        }
        var curve = curves[place];
        if (curve == null) return;
        if (table == null) {
            table = new ToneTable();
        } else {
            float darkest = table.range().x(), brightest = table.range().y();
            float unused = brightest - darkest - (curve.brightest() - curve.darkest());
            if (curve.darkest() >= darkest && curve.brightest() <= brightest && unused < LEAST_STOPS / 2) return;
        }
        float brightest = curve.brightest() + 1;
        table.setRange(Math.min(curve.darkest() - 1, brightest - LEAST_STOPS), brightest);
        remeasure = true;
    }

    /** See {@link ToneTable#bind}. Only when {@link #ready()}. */
    void bind(ShaderInstance shader) {
        if (table != null) table.bind(shader);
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
        var seen = curve == null ? "unseen" : "haze %.0f, unevenness %.0f".formatted(curve.haze() * 255, curve.unevenness() * 255);
        return "at %d (%s), stops %.1f to %.1f, following %.0f%%".formatted(place, seen, table.range().x(), table.range().y(), attention * 100);
    }

    @Override
    public void close() {
        readback.close();
        for (var target : new HDRTarget[]{blackValues, tableValues, surveyValues, survey, blacks}) {
            if (target != null) target.destroyBuffers();
        }
        if (table != null) table.close();
        blackValues = tableValues = surveyValues = survey = blacks = null;
        table = null;
        ready = false;
    }
}
