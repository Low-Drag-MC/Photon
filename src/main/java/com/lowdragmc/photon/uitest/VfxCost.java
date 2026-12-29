package com.lowdragmc.photon.uitest;

import com.lowdragmc.photon.Photon;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.opengl.GL33C;

/**
 * With {@code -Dphoton.vfx.cost=true}: what the GPU needs for a frame while an effect plays, next to what it needed just
 * before. With {@code =parts} also what each emitter needs for its steps and to be drawn, which slows all of it down a little.
 */
final class VfxCost {
    private static final boolean PARTS = System.getProperty("photon.vfx.cost", "").equals("parts");
    private static final boolean ON = PARTS || Boolean.getBoolean("photon.vfx.cost");
    private static final int BEFORE = 40, SETTLE = 20;

    private record Frame(int begin, int end, boolean playing) {
    }

    private static final Deque<Frame> WAITING = new ArrayDeque<>();
    private static final List<Double> IDLE = new ArrayList<>(), BUSY = new ArrayList<>();
    /** Of each emitter: what its steps took, and what it took to draw it. */
    private static final Map<String, List<double[]>> EACH = new LinkedHashMap<>();
    private static boolean listening, playing;
    private static int begin;

    private VfxCost() {
    }

    static void listen() {
        if (!ON || listening) return;
        listening = true;
        LightTestConfig.set(Minecraft.getInstance().options.framerateLimit(), 260);
        LightTestConfig.set(Minecraft.getInstance().options.enableVsync(), false);
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, event -> begin = stamp());
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, event -> {
            if (begin == 0) return;
            WAITING.add(new Frame(begin, stamp(), playing));
            while (WAITING.size() > 8) take();
            if (PARTS && playing) look();
        });
    }

    static void begin() {
        if (!ON) return;
        while (!WAITING.isEmpty()) take();
        playing = true;
    }

    static void end(String what) {
        if (!ON || !playing) return;
        while (!WAITING.isEmpty()) take();
        playing = false;
        var idle = IDLE.subList(Math.max(0, IDLE.size() - BEFORE), IDLE.size());
        var busy = BUSY.subList(Math.min(SETTLE, BUSY.size()), BUSY.size());
        double before = middle(idle), during = busy.stream().mapToDouble(d -> d).average().orElse(0);
        Photon.LOGGER.info("VFX COST {}: {} ms a frame over {} frames, {} without, median {}", what, "%.3f".formatted(during), busy.size(), "%.3f".formatted(before), "%.3f".formatted(middle(busy)));
        var tenths = new ArrayList<String>();
        for (int i = 0; i < 10; i++) tenths.add("%.2f".formatted(middle(busy.subList(busy.size() * i / 10, busy.size() * (i + 1) / 10))));
        Photon.LOGGER.info("VFX COST {}: from tenth to tenth {}", what, tenths);
        EACH.forEach((name, times) -> Photon.LOGGER.info("VFX COST   {}: steps median {} most {}, drawing median {} most {}", name, "%.3f".formatted(middle(times, 0)),
                "%.3f".formatted(most(times, 0)), "%.3f".formatted(middle(times, 1)), "%.3f".formatted(most(times, 1))));
        EACH.clear();
        IDLE.clear();
        BUSY.clear();
    }

    private static void look() {
        var emitter = VfxTest.playing();
        var instance = emitter == null ? null : emitter.instance();
        if (instance == null) return;
        instance.setMeasured(true);
        int count = 0;
        for (var system : instance.systems()) {
            var name = "emitter " + count++;
            if (system.meter() != null) EACH.computeIfAbsent(name, key -> new ArrayList<>())
                    .add(new double[]{Math.max(system.meter().simulation(), 0), Math.max(system.meter().drawing(), 0)});
        }
    }

    private static double middle(List<double[]> times, int part) {
        return middle(times.stream().map(time -> time[part]).toList());
    }

    private static double most(List<double[]> times, int part) {
        return times.stream().mapToDouble(time -> time[part]).max().orElse(0);
    }

    private static double middle(List<Double> times) {
        return times.isEmpty() ? 0 : times.stream().sorted().skip(times.size() / 2).findFirst().orElse(0d);
    }

    private static int stamp() {
        int query = GL33C.glGenQueries();
        GL33C.glQueryCounter(query, GL33C.GL_TIMESTAMP);
        return query;
    }

    private static void take() {
        var frame = WAITING.remove();
        double took = (GL33C.glGetQueryObjectui64(frame.end, GL33C.GL_QUERY_RESULT) - GL33C.glGetQueryObjectui64(frame.begin, GL33C.GL_QUERY_RESULT)) / 1e6;
        (frame.playing ? BUSY : IDLE).add(took);
        GL33C.glDeleteQueries(frame.begin);
        GL33C.glDeleteQueries(frame.end);
    }
}
