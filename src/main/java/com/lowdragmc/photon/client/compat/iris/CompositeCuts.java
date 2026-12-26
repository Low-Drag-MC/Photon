package com.lowdragmc.photon.client.compat.iris;

/**
 * Cut points inside the shader pack's composite chain: right before each composite pass, right before the
 * final pass ({@link #FINAL}) and inside it ({@link #FINAL_DRAW}). Passes are named as Iris names them ({@code composite5});
 * a program the pack disables is simply absent.
 */
public final class CompositeCuts {

    /** The cut after the last composite pass, before Iris' final pass. */
    public static final String FINAL = "final";

    /**
     * Inside the final pass, right before it draws. Its computes and the mipmaps it samples are done by now, so
     * neither knows of anything that is drawn here. A pack without a final program has no such cut.
     */
    public static final String FINAL_DRAW = "final draw";

    private CompositeCuts() {
    }
}
