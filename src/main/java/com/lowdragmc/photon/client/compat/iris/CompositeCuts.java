package com.lowdragmc.photon.client.compat.iris;

import com.lowdragmc.photon.Photon;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Cut points inside the shader pack's composite chain: right before each composite pass, right before the
 * final pass ({@link #FINAL}) and inside it ({@link #FINAL_DRAW}). Passes are named as Iris names them ({@code composite5});
 * a program the pack disables is simply absent.
 *
 * <p>The hook always records which passes ran (a few field writes per pass), but does no GL work at a
 * cut unless a {@link CompositeCutListener} wants it or {@link CompositeCutProbe} has a request there.
 * Listeners may be registered from any thread; the rest is for the render thread.
 */
public final class CompositeCuts {

    /** The cut after the last composite pass, before Iris' final pass. */
    public static final String FINAL = "final";

    /**
     * Inside the final pass, right before it draws. Its computes and the mipmaps it samples are done by now, so
     * neither knows of anything that is drawn here. A pack without a final program has no such cut.
     */
    public static final String FINAL_DRAW = "final draw";

    // copied on write: a listener may come or go while the current ones are being called
    private static volatile CompositeCutListener[] listeners = new CompositeCutListener[0];
    private static final Set<CompositeCutListener> FAILED =
            Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private static boolean probeFailureLogged;

    private static ArrayList<String> seenThisFrame = new ArrayList<>();
    private static ArrayList<String> seenLastFrame = new ArrayList<>();
    private static boolean firedThisFrame;
    private static boolean firedLastFrame;

    private CompositeCuts() {
    }

    /** Listeners run in registration order; registering twice runs twice. */
    public static synchronized void register(CompositeCutListener listener) {
        var grown = Arrays.copyOf(listeners, listeners.length + 1);
        grown[listeners.length] = listener;
        listeners = grown;
    }

    public static synchronized void unregister(CompositeCutListener listener) {
        for (int i = 0; i < listeners.length; i++) {
            if (listeners[i] == listener) {
                var shrunk = new CompositeCutListener[listeners.length - 1];
                System.arraycopy(listeners, 0, shrunk, 0, i);
                System.arraycopy(listeners, i + 1, shrunk, i, listeners.length - i - 1);
                listeners = shrunk;
                FAILED.remove(listener);
                return;
            }
        }
    }

    /**
     * Whether a cut ran during the last finished frame: false under a pack means the hook did not apply
     * or the pipeline is not Iris' own.
     */
    public static boolean firedLastFrame() {
        return firedLastFrame;
    }

    public static List<String> passesLastFrame() {
        return List.copyOf(seenLastFrame);
    }

    /** The active pipeline's passes and buffers, or null without an Iris shader pipeline. Render thread. */
    public static @Nullable CompositeCutLayout layout() {
        return IrisCompat.compositeCutLayout();
    }

    /** Called by the Iris hook at every cut. Returns whether {@link #dispatch} has anything to do. */
    @ApiStatus.Internal
    public static boolean onCut(String passName) {
        firedThisFrame = true;
        seenThisFrame.add(passName);
        boolean wanted = CompositeCutProbe.onCut(passName);
        for (var listener : listeners) {
            wanted |= wants(listener, passName);
        }
        return wanted;
    }

    private static boolean wants(CompositeCutListener listener, String passName) {
        try {
            return listener.wants(passName);
        } catch (Throwable t) {
            listenerFailed(listener, passName, t);
            return false;
        }
    }

    /** Called by the Iris hook, inside its GL save/restore. Nothing thrown here may reach the pack's chain. */
    @ApiStatus.Internal
    public static void dispatch(CompositeCutContext context) {
        var passName = context.passName();
        try {
            CompositeCutProbe.beforeListeners(context);
        } catch (Throwable t) {
            probeFailed(passName, t);
        }
        for (var listener : listeners) {
            if (!wants(listener, passName)) continue;
            try {
                listener.beforePass(passName, context);
            } catch (Throwable t) {
                listenerFailed(listener, passName, t);
            }
        }
        try {
            CompositeCutProbe.afterListeners(context);
        } catch (Throwable t) {
            probeFailed(passName, t);
        }
    }

    private static void listenerFailed(CompositeCutListener listener, String passName, Throwable t) {
        if (FAILED.add(listener)) {
            Photon.LOGGER.error("Composite cut listener {} failed at {}; further failures are not logged",
                    listener, passName, t);
        }
    }

    private static void probeFailed(String passName, Throwable t) {
        if (!probeFailureLogged) {
            probeFailureLogged = true;
            Photon.LOGGER.error("Composite cut probe failed at {}; further failures are not logged", passName, t);
        }
    }

    @ApiStatus.Internal
    public static void onFrameEnd() {
        CompositeCutProbe.onFrameEnd(firedThisFrame);
        var recycled = seenLastFrame;
        seenLastFrame = seenThisFrame;
        seenThisFrame = recycled;
        seenThisFrame.clear();
        firedLastFrame = firedThisFrame;
        firedThisFrame = false;
    }
}
