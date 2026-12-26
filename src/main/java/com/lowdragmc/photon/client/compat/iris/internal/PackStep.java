package com.lowdragmc.photon.client.compat.iris.internal;

import com.lowdragmc.lowdraglib2.client.shader.HDRTarget;
import com.lowdragmc.photon.client.compat.iris.cut.DistanceFade;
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
    private final DepthStandIn depth;
    private final TextureCopy inBackup = new TextureCopy();
    private final TextureCopy outBackup = new TextureCopy();
    private int in;
    private int out;
    private int place = -1;

    PackStep(PackReplay replay, DepthStandIn depth) {
        this.replay = replay;
        this.depth = depth;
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

    /** The framebuffer whose square at {@code place} is to be filled before it is drawn. */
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

    /** As far away as the scene is there. */
    void draw() {
        replay.draw(out, x(place), y(place), 0);
    }

    /**
     * As if it was near, whatever the scene is like there. All around it is as well: a pass that blurs or bends the
     * picture by its depth makes something else of that.
     */
    void drawNear() {
        replay.draw(out, x(place), y(place), replay.depth() < 0 ? 0 : depth.near());
    }

    /** The patches of {@link DistanceFade}. */
    void drawDistances() {
        int x = x(place), y = y(place);
        int distances = depth.distances(x, y);
        try {
            replay.draw(out, x, y, distances);
        } finally {
            depth.clearSquare(x, y);
        }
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
