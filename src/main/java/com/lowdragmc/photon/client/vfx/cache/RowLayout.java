package com.lowdragmc.photon.client.vfx.cache;

import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Column;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Where the words of a track are. A frame begins with two floats for each component that is not exact, its least value
 * and what one step is worth. Then come the rows: the slot of a particle, the row it has in the next frame or
 * {@link #NONE}, the steps two to a word, and what is exact.
 */
public final class RowLayout {
    public static final int HEADER = 2;
    public static final int NONE = -1;

    private final List<Column> columns;
    private final int[] offsets;
    private final int halves;
    private final int exacts;

    public RowLayout(List<Column> columns) {
        this.columns = List.copyOf(columns);
        offsets = new int[columns.size()];
        int halves = 0, exacts = 0;
        for (int i = 0; i < offsets.length; i++) {
            var column = columns.get(i);
            offsets[i] = column.exact() ? exacts : halves;
            if (column.exact()) exacts += column.components();
            else halves += column.components();
        }
        this.halves = halves;
        this.exacts = exacts;
    }

    public List<Column> columns() {
        return columns;
    }

    @Nullable
    public Column column(String attribute) {
        return columns.stream().filter(column -> column.attribute().equals(attribute)).findFirst().orElse(null);
    }

    /** Among the exact components or among the others, whichever it is one of. */
    public int offset(Column column) {
        return offsets[columns.indexOf(column)];
    }

    /** Components that are not exact. */
    public int halves() {
        return halves;
    }

    public int exacts() {
        return exacts;
    }

    public int components() {
        return halves + exacts;
    }

    public int rangeWords() {
        return halves * 2;
    }

    public int halfWords() {
        return (halves + 1) / 2;
    }

    public int rowWords() {
        return HEADER + halfWords() + exacts;
    }

    public long frameWords(int rows) {
        return rangeWords() + (long) rows * rowWords();
    }
}
