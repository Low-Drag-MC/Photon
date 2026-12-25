package com.lowdragmc.photon.client.compat.iris.internal;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.client.compat.iris.cut.TonePatches;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;

/**
 * One of the pack's passes with something else in a square of one of its inputs. The squares are drawn right into
 * the pack's buffers, so that nothing about the pass has to be rebuilt, and {@link #end()} puts the pixels back.
 */
final class PackStep implements AutoCloseable {
    /** The squares lie in 3 x 3 places, away from the corners, which packs often darken. */
    private static final int PLACES_PER_AXIS = 3;
    static final int PLACES = PLACES_PER_AXIS * PLACES_PER_AXIS;
    static final int MIDDLE = PLACES / 2;
    private static final float BORDER = 0.2f;

    private final PackReplay replay;
    private final TextureCopy inBackup = new TextureCopy();
    private final TextureCopy outBackup = new TextureCopy();
    private int in;
    private int out;
    private int place = -1;

    PackStep(PackReplay replay) {
        this.replay = replay;
    }

    /** Whether the screen has room for the squares. */
    static boolean fits() {
        var screen = screen();
        return Math.min(screen.width, screen.height) * (1 - 2 * BORDER) >= TonePatches.SIZE;
    }

    static RenderTarget screen() {
        return Minecraft.getInstance().getMainRenderTarget();
    }

    static int x(int place) {
        return corner(screen().width, place % PLACES_PER_AXIS);
    }

    static int y(int place) {
        return corner(screen().height, place / PLACES_PER_AXIS);
    }

    private static int corner(int size, int step) {
        float room = size * (1 - 2 * BORDER) - TonePatches.SIZE;
        return (int) (size * BORDER + room * step / (PLACES_PER_AXIS - 1));
    }

    /** The textures are as large as the screen. */
    void begin(int in, int out) {
        this.in = in;
        this.out = out;
        replay.begin(screen().width, screen().height);
    }

    /** The framebuffer whose square at {@code place} is to be filled before {@link #draw()}. */
    int input(int place) {
        if (place != this.place) {
            putBack();
            this.place = place;
            inBackup.take(in, x(place), y(place), TonePatches.SIZE, TonePatches.SIZE);
            // the final pass has yet to draw the screen, and will cover all of it
            if (out != screen().getColorTextureId()) {
                outBackup.take(out, x(place), y(place), TonePatches.SIZE, TonePatches.SIZE);
            }
        }
        return IrisCompositeFbo.get(in);
    }

    void draw() {
        replay.draw(out, x(place), y(place));
    }

    /** See {@link TonePatches#gather}. */
    void gather(HDRTarget into, int first) {
        TonePatches.gather(out, x(place), y(place), into, first);
    }

    /** The texture the squares are drawn into. */
    int picture() {
        return in;
    }

    int output() {
        return out;
    }

    void end() {
        putBack();
        place = -1;
        replay.end();
    }

    private void putBack() {
        inBackup.putBack();
        outBackup.putBack();
    }

    void freeCopies() {
        inBackup.close();
        outBackup.close();
        replay.forgetImages();
    }

    @Override
    public void close() {
        inBackup.close();
        outBackup.close();
        replay.close();
    }
}
