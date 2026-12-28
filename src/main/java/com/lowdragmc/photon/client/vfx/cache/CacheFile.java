package com.lowdragmc.photon.client.vfx.cache;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Column;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Event;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Frame;
import com.lowdragmc.photon.client.vfx.cache.SimulationCache.Track;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.joml.Vector3f;

/** Simulation caches as files. */
public final class CacheFile {
    public static final String SUFFIX = ".vfxcache";
    private static final int MAGIC = 0x50564643, VERSION = 1;
    // more than any of them has, for a file that is not one
    private static final int MOST_TRACKS = 256, MOST_COLUMNS = 256, MOST_FRAMES = 1 << 20, MOST_EVENTS = 1 << 20;

    private CacheFile() {
    }

    public static void write(SimulationCache cache, OutputStream target) throws IOException {
        try (var out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(target), 1 << 16))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeFloat(cache.rate());
            out.writeBoolean(cache.loops());
            out.writeInt(cache.frames());
            out.writeLong(cache.graph());
            out.writeInt(cache.tracks().size());
            for (var track : cache.tracks()) write(track, out);
            out.writeInt(cache.events().size());
            for (var event : cache.events()) write(event, out);
        }
    }

    private static void write(Track track, DataOutputStream out) throws IOException {
        out.writeLong(track.system().getMostSignificantBits());
        out.writeLong(track.system().getLeastSignificantBits());
        out.writeFloat(track.longest());
        var layout = track.layout();
        out.writeInt(layout.columns().size());
        for (var column : layout.columns()) {
            out.writeUTF(column.attribute());
            out.writeUTF(column.type().name());
            out.writeBoolean(column.exact());
        }
        for (var frame : track.frames()) {
            out.writeInt(frame.rows());
            for (int i = 0; i < layout.rangeWords(); i++) out.writeInt(track.words()[frame.start() + i]);
            out.write(planes(track.words(), frame.start() + layout.rangeWords(), frame.rows(), layout.rowWords()));
        }
    }

    /**
     * The same byte of every row next to each other, which packs far better. The first words grow from row to row: of
     * them it is the difference.
     */
    private static byte[] planes(int[] words, int start, int rows, int rowWords) {
        var bytes = new byte[rows * rowWords * 4];
        for (int i = 0; i < rowWords; i++) {
            int before = 0;
            for (int row = 0; row < rows; row++) {
                int word = words[start + row * rowWords + i], value = i < RowLayout.HEADER ? word - before : word;
                before = word;
                for (int b = 0; b < 4; b++) bytes[(i * 4 + b) * rows + row] = (byte) (value >>> b * 8);
            }
        }
        return bytes;
    }

    private static void unpack(byte[] bytes, int[] words, int start, int rows, int rowWords) {
        for (int i = 0; i < rowWords; i++) {
            int before = 0;
            for (int row = 0; row < rows; row++) {
                int value = 0;
                for (int b = 0; b < 4; b++) value |= (bytes[(i * 4 + b) * rows + row] & 0xFF) << b * 8;
                if (i < RowLayout.HEADER) value += before;
                before = value;
                words[start + row * rowWords + i] = value;
            }
        }
    }

    private static void write(Event event, DataOutputStream out) throws IOException {
        out.writeFloat(event.time());
        out.writeUTF(event.name());
        for (int i = 0; i < 3; i++) out.writeFloat(event.position().get(i));
        out.writeInt(event.values().size());
        for (var value : event.values().entrySet()) {
            out.writeUTF(value.getKey());
            out.writeByte(value.getValue().length);
            for (float component : value.getValue()) out.writeFloat(component);
        }
    }

    public static SimulationCache read(InputStream source) throws IOException {
        try (var in = new DataInputStream(new GZIPInputStream(source, 1 << 16))) {
            if (in.readInt() != MAGIC) throw new IOException("Not a simulation cache");
            int version = in.readInt();
            if (version != VERSION) throw new IOException("A simulation cache of version " + version);
            float rate = in.readFloat();
            if (!(rate >= 0.01f && rate <= 1000)) throw new IOException("No such frame rate: " + rate);
            boolean loops = in.readBoolean();
            int frames = count(in, MOST_FRAMES);
            long graph = in.readLong();
            var tracks = new ArrayList<Track>();
            for (int i = count(in, MOST_TRACKS); i > 0; i--) tracks.add(readTrack(in, frames));
            var events = new ArrayList<Event>();
            for (int i = count(in, MOST_EVENTS); i > 0; i--) events.add(readEvent(in));
            return new SimulationCache(rate, loops, frames, graph, List.copyOf(tracks), List.copyOf(events));
        }
    }

    private static int count(DataInputStream in, int most) throws IOException {
        int count = in.readInt();
        if (count < 0 || count > most) throw new IOException("Damaged simulation cache: " + count + " of something");
        return count;
    }

    private static float finite(DataInputStream in) throws IOException {
        float value = in.readFloat();
        if (!Float.isFinite(value)) throw new IOException("Damaged simulation cache: a time of " + value);
        return value;
    }

    private static Track readTrack(DataInputStream in, int frameCount) throws IOException {
        var system = new UUID(in.readLong(), in.readLong());
        float longest = finite(in);
        var columns = new ArrayList<Column>();
        for (int i = count(in, MOST_COLUMNS); i > 0; i--) {
            var name = in.readUTF();
            var type = in.readUTF();
            try {
                columns.add(new Column(name, GlslType.valueOf(type), in.readBoolean()));
            } catch (IllegalArgumentException e) {
                throw new IOException("An attribute of an unknown type " + type, e);
            }
        }
        if (columns.isEmpty() || !columns.getFirst().equals(new Column(SimulationCache.SINCE_BIRTH, GlslType.FLOAT, false))) {
            throw new IOException("Damaged simulation cache: it does not say how old its particles are");
        }
        var layout = new RowLayout(columns);
        var frames = new ArrayList<Frame>();
        var words = new int[1024];
        int size = 0;
        for (int i = 0; i < frameCount; i++) {
            int rows = in.readInt();
            long end = rows < 0 ? Long.MAX_VALUE : size + layout.frameWords(rows);
            if (end > SimulationCache.MOST_WORDS) throw new IOException("Damaged simulation cache: too large");
            if (end > words.length) words = Arrays.copyOf(words, (int) Math.min(SimulationCache.MOST_WORDS, Math.max(end, words.length * 2L)));
            for (int word = 0; word < layout.rangeWords(); word++) words[size + word] = in.readInt();
            var bytes = new byte[rows * layout.rowWords() * 4];
            in.readFully(bytes);
            unpack(bytes, words, size + layout.rangeWords(), rows, layout.rowWords());
            frames.add(new Frame(size, rows));
            size = (int) end;
        }
        for (int i = 0; i < frames.size(); i++) {
            var frame = frames.get(i);
            int after = frames.get((i + 1) % frames.size()).rows();
            for (int row = 0, at = frame.start() + layout.rangeWords() + 1; row < frame.rows(); row++, at += layout.rowWords()) {
                if (words[at] < RowLayout.NONE || words[at] >= after) throw new IOException("Damaged simulation cache: a particle goes nowhere");
            }
        }
        return new Track(system, layout, List.copyOf(frames), Arrays.copyOf(words, size), longest);
    }

    private static Event readEvent(DataInputStream in) throws IOException {
        float time = finite(in);
        var name = in.readUTF();
        var position = new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
        var values = new HashMap<String, float[]>();
        for (int i = count(in, MOST_COLUMNS); i > 0; i--) {
            var attribute = in.readUTF();
            var value = new float[in.readUnsignedByte()];
            for (int c = 0; c < value.length; c++) value[c] = in.readFloat();
            values.put(attribute, value);
        }
        return new Event(time, name, position, values);
    }
}
