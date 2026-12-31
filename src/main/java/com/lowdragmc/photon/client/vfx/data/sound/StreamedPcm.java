package com.lowdragmc.photon.client.vfx.data.sound;

import java.util.ArrayDeque;
import java.util.Deque;
import org.jetbrains.annotations.Nullable;

/** The pieces of a stream a channel has at the moment. */
public final class StreamedPcm {
    private final Deque<Pcm> waiting = new ArrayDeque<>();
    @Nullable
    private Pcm played;

    public void add(Pcm piece) {
        waiting.add(piece);
    }

    /** That many are through. */
    public void remove(int count) {
        for (int i = 0; i < count && !waiting.isEmpty(); i++) played = waiting.poll();
    }

    public float rate() {
        return waiting.isEmpty() ? 0 : waiting.peek().rate();
    }

    /** @param first counted from the first piece that is not through; what is not there is silent */
    public void read(int first, float[] into) {
        int done = 0;
        if (first < 0 && played != null) {
            int at = played.length() + first;
            for (; done < into.length && at < played.length(); done++, at++) into[done] = at < 0 ? 0 : played.at(at);
        }
        int start = 0;
        for (var piece : waiting) {
            for (; done < into.length && first + done < start + piece.length(); done++) into[done] = first + done < start ? 0 : piece.at(first + done - start);
            start += piece.length();
        }
        while (done < into.length) into[done++] = 0;
    }
}
