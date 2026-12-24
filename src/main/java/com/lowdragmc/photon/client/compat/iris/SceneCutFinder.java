package com.lowdragmc.photon.client.compat.iris;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Finds the place in a pack's composite chain where the scene is finished as light and no post effect has
 * touched it. Follows the picture backwards from the screen and stops at the last pass that still builds it
 * out of world data (g-buffers, deferred output, shadow maps): packs name, order and store their post passes
 * in every way there is, but "stops looking at the world" is the same event in all of them.
 *
 * <p>The answer is always before temporal anti-aliasing. Behind it the picture is, in many packs, also the
 * history of the next frame, where anything added comes back every frame; which packs do that cannot be told
 * reliably from here.
 *
 * <p>Whatever is missing or ambiguous gives no answer. An answer still has to be checked against the screen:
 * where in its buffer a pack keeps the picture does not show in any of this.
 */
public final class SceneCutFinder {

    private static final Pattern TONE_CURVE = Pattern.compile("(?i:tone_?map|uchimura|hable|uncharted|reinhard|lottes"
            + "|hejl|filmic|academyfit|agx)|(?<![A-Za-z])ACES|Aces(?![a-z])");
    private static final Pattern INVERSE_CURVE = Pattern.compile("(?i)(^|_|[a-z])(inv|inverse|un|de)_?(tone_?map"
            + "|reinhard|lottes)|(reinhard|tone_?map\\w*)_?inv");

    /**
     * @param cut     the cut, or null when the pack is not understood
     * @param reason  why there is none, or empty
     * @param display how the scene becomes screen colours; null when not even that was found
     * @param trace   the picture's way back from the screen, for logs
     */
    public record Result(@Nullable Cut cut, String reason, @Nullable Display display, List<String> trace) {
    }

    /**
     * @param pass     draw before this pass
     * @param colortex into the half of this buffer the pass reads
     * @param writer   the pass that put the finished scene there
     * @param temporal the pass that mixes in the last frame, if one was recognised
     */
    public record Cut(String pass, int colortex, String writer, @Nullable String temporal) {
    }

    /**
     * Which of its inputs is the scene and which are bloom or masks does not show from here.
     *
     * @param pass  the pass with the tone curve
     * @param after the passes the picture still goes through before it is on the screen: sharpening, grading, and
     *              the final pass unless that is the one with the tone curve
     */
    public record Display(String pass, List<Step> after) {
    }

    /** @param colortex the buffer the pass takes the picture from */
    public record Step(String pass, int colortex) {
    }

    private enum Kind {
        /** Drawn by gbuffers programs, or by the passes before the composite chain. */
        WORLD,
        /** Not cleared and not drawn yet this frame; settled once the whole chain is known. */
        KEPT,
        LAST_FRAME,
        EMPTY,
        /** Written by a composite pass. */
        MADE
    }

    /** What one half of a buffer holds between two writes. */
    private static final class Content {
        final int buffer;
        final @Nullable Node writer;
        final List<Content> from;
        Kind kind;

        Content(int buffer, Kind kind, @Nullable Node writer, Collection<Content> from) {
            this.buffer = buffer;
            this.kind = kind;
            this.writer = writer;
            this.from = List.copyOf(from);
        }

        @Override
        public String toString() {
            return buffer + "@" + (writer == null ? kind.name().toLowerCase() : writer.pass.name());
        }
    }

    private static final class Node {
        final PackChain.Pass pass;
        final int index;
        final Map<Integer, Content> in = new TreeMap<>();
        final Map<Integer, Content> out = new TreeMap<>();
        final boolean curve;
        final boolean inverseCurve;

        Node(PackChain.Pass pass, int index) {
            this.pass = pass;
            this.index = index;
            boolean curve = false;
            boolean inverse = false;
            for (var program : pass.programs()) {
                for (String function : program.functions()) {
                    if (INVERSE_CURVE.matcher(function).find()) inverse = true;
                    else if (TONE_CURVE.matcher(function).find()) curve = true;
                }
            }
            this.curve = curve;
            this.inverseCurve = inverse;
        }
    }

    /** The programs of a pass that matter for one of its outputs: unrelated computes often share a slot. */
    private record Part(Node node, Map<Integer, Content> in, Map<Integer, Content> out, boolean shadowMaps) {
        static Part whole(Node node) {
            return new Part(node, node.in, node.out, node.pass.shadowMaps());
        }

        static Part writing(Node node, int buffer) {
            var writers = node.pass.programs().stream()
                    .filter(p -> p.stores().contains(buffer) || !p.compute() && node.pass.draws().contains(buffer))
                    .toList();
            if (writers.isEmpty() || writers.size() == node.pass.programs().size()) return whole(node);
            Map<Integer, Content> in = new TreeMap<>(node.in);
            in.keySet().removeIf(k -> writers.stream().noneMatch(p -> p.reads().contains(k)));
            Map<Integer, Content> out = new TreeMap<>(node.out);
            out.keySet().removeIf(k -> writers.stream()
                    .noneMatch(p -> p.stores().contains(k) || !p.compute() && node.pass.draws().contains(k)));
            return new Part(node, in, out, writers.stream().anyMatch(PackChain.Program::shadowMaps));
        }

        int index() {
            return node.index;
        }
    }

    /** One stop on the way back: a pass, and the content it takes the picture from. */
    private record Stop(Part part, @Nullable Content scene, boolean ambiguous) {
    }

    private record Half(int buffer, boolean alt) {
    }

    private final PackChain chain;
    private final List<Node> nodes = new ArrayList<>();
    private final Map<Half, Content> halves = new HashMap<>();
    private final Set<Integer> readFirstFromAlt;
    private final Set<Integer> readLastFromAlt;

    private SceneCutFinder(PackChain chain) {
        this.chain = chain;
        this.readFirstFromAlt = chain.passes().getFirst().readsFromAlt();
        this.readLastFromAlt = chain.passes().getLast().readsFromAlt();
    }

    public static Result find(PackChain chain) {
        if (chain.passes().isEmpty()) return new Result(null, "no passes", null, List.of());
        var finder = new SceneCutFinder(chain);
        finder.follow();
        return finder.decide();
    }

    private Content held(int buffer, boolean alt) {
        return halves.computeIfAbsent(new Half(buffer, alt), half -> {
            boolean kept = chain.kept().contains(buffer);
            boolean world = chain.drawn().contains(buffer) && (!kept || alt == readFirstFromAlt.contains(buffer))
                    || chain.lit().contains(buffer) && !kept;
            return new Content(buffer, world ? Kind.WORLD : kept ? Kind.KEPT : Kind.EMPTY, null, List.of());
        });
    }

    /** What every pass finds in the buffers it reads, and what it leaves behind. */
    private void follow() {
        for (var pass : chain.passes()) {
            var node = new Node(pass, nodes.size());
            nodes.add(node);
            for (int k : pass.reads()) node.in.put(k, held(k, pass.readsFromAlt().contains(k)));
            for (int k : pass.stores()) {
                var half = new Half(k, pass.readsFromAlt().contains(k));
                var before = held(half.buffer(), half.alt());
                List<Content> from = new ArrayList<>();
                for (var program : pass.programs()) {
                    if (!program.stores().contains(k)) continue;
                    for (int read : program.reads()) from.add(node.in.get(read));
                }
                // a compute that updates a g-buffer in place leaves a g-buffer
                boolean stillWorld = before.kind == Kind.WORLD && chain.drawn().contains(k);
                var after = new Content(k, stillWorld ? Kind.WORLD : Kind.MADE, node, from);
                halves.put(half, after);
                node.out.put(k, after);
            }
            List<Content> from = new ArrayList<>(node.in.values());
            from.addAll(node.out.values());
            for (int k : pass.draws()) {
                var after = new Content(k, Kind.MADE, node, from);
                halves.put(new Half(k, !pass.readsFromAlt().contains(k)), after);
                node.out.put(k, after);
            }
        }
        for (var node : nodes) {
            for (var content : node.in.values()) {
                if (content.kind != Kind.KEPT) continue;
                var last = lastOf(content.buffer);
                content.kind = last != null && last.writer != null ? Kind.LAST_FRAME
                        : chain.lit().contains(content.buffer) ? Kind.WORLD : Kind.EMPTY;
            }
        }
    }

    /** What a buffer holds when the chain is through, which is what the next frame starts with. */
    private @Nullable Content lastOf(int buffer) {
        return halves.get(new Half(buffer, readLastFromAlt.contains(buffer)));
    }

    private Result decide() {
        List<String> trace = new ArrayList<>();
        Node tonemap = null;
        for (var node : nodes) {
            if (node.curve && !node.inverseCurve) tonemap = node;
        }
        if (tonemap == null) return new Result(null, "no pass has a tone curve", null, trace);

        var way = wayBack(tonemap);
        for (var stop : way) trace.add(describe(stop));
        int shown = -1;
        for (int i = 0; i < way.size(); i++) {
            if (way.get(i).part.node == tonemap) shown = i;
        }
        if (shown < 0) return none("the tone curve of " + tonemap.pass.name() + " is not on the picture's way", null, trace);
        // a stop is only added behind one that has a scene
        var display = new Display(tonemap.pass.name(), way.subList(0, shown).reversed().stream()
                .map(stop -> new Step(stop.part.node.pass.name(), Objects.requireNonNull(stop.scene).buffer)).toList());

        Node temporal = null;
        int built = -1;
        for (int i = 0; i < way.size() && built < 0; i++) {
            var part = way.get(i).part;
            if (part.index() > tonemap.index) continue;
            if (mixesLastFrame(part)) {
                if (temporal == null) temporal = part.node;
                continue;
            }
            // a pass with a tone curve in front of the tonemap is a wrapper around the anti-aliasing
            if (part.node == tonemap || part.node.curve || part.node.inverseCurve) continue;
            if (builds(way, i, tonemap, temporal)) built = i;
        }
        if (built < 0) return none("no pass between the world's buffers and the post effects", display, trace);
        String builder = way.get(built).part.node.pass.name();

        // built > shown, so there is a stop before, and it took the scene from what this one wrote
        var scene = Objects.requireNonNull(way.get(built - 1).scene);
        Node next = nodes.stream().filter(n -> n.in.containsValue(scene)).findFirst().orElseThrow();
        if (way.get(built - 1).ambiguous) {
            return none(builder + " hands over several colour buffers", display, trace);
        }
        if (!chain.format(scene.buffer).hdr()) {
            return none("colortex" + scene.buffer + " is no HDR buffer", display, trace);
        }
        if (next.index > tonemap.index) return none("the scene is only read after the tone curve", display, trace);
        if (chain.kept().contains(scene.buffer) && lastOf(scene.buffer) == scene) {
            return none("colortex" + scene.buffer + " is kept for the next frame", display, trace);
        }
        var rival = rivalOf(scene, tonemap);
        if (rival != null) {
            return none(tonemap.pass.name() + " also reads " + rival + ", which does not come from " + scene, display, trace);
        }
        return new Result(new Cut(next.pass.name(), scene.buffer, builder,
                temporal == null ? null : temporal.pass.name()), "", display, trace);
    }

    private static Result none(String reason, @Nullable Display display, List<String> trace) {
        return new Result(null, reason, display, trace);
    }

    /**
     * From the screen back, always to the most recently written picture a pass reads. Bloom does not lead astray:
     * it is made from the scene, so its branch ends there too.
     */
    private List<Stop> wayBack(Node tonemap) {
        List<Stop> way = new ArrayList<>();
        var part = Part.whole(nodes.getLast());
        while (true) {
            boolean finished = part.index() > tonemap.index;
            List<Content> made = part.in.values().stream()
                    .filter(c -> c.kind == Kind.MADE && c.writer != null && picture(c, finished))
                    .sorted(Comparator.comparingInt((Content c) -> -c.writer.index)).toList();
            Content scene;
            boolean ambiguous = false;
            if (!made.isEmpty()) {
                var newest = made.getFirst().writer;
                List<Content> same = made.stream().filter(c -> c.writer == newest).toList();
                // of several buffers written together, the one that is carried on is the picture
                same = narrow(same, c -> Objects.requireNonNull(c.writer).in.containsKey(c.buffer));
                var reader = part;
                same = narrow(same, c -> reader.out.containsKey(c.buffer));
                scene = same.getFirst();
                ambiguous = same.size() > 1;
            } else {
                List<Content> world = part.in.values().stream()
                        .filter(c -> c.kind == Kind.WORLD && picture(c, finished)).toList();
                var reader = part;
                if (world.size() > 1) {
                    var rewritten = world.stream().filter(c -> reader.out.containsKey(c.buffer)).toList();
                    world = rewritten.size() == 1 ? rewritten : world.stream().filter(c -> c.buffer == 0).toList();
                }
                scene = world.size() == 1 ? world.getFirst() : null;
            }
            way.add(new Stop(part, scene, ambiguous));
            if (scene == null || scene.writer == null || scene.kind != Kind.MADE) return way;
            part = Part.writing(scene.writer, scene.buffer);
        }
    }

    private static List<Content> narrow(List<Content> candidates, Predicate<Content> better) {
        if (candidates.size() < 2) return candidates;
        var kept = candidates.stream().filter(better).toList();
        return kept.isEmpty() ? candidates : kept;
    }

    private boolean picture(Content content, boolean finished) {
        var format = chain.format(content.buffer);
        return finished ? format.colour() : format.hdr();
    }

    private boolean mixesLastFrame(Part part) {
        return part.in.values().stream().anyMatch(c -> c.kind == Kind.LAST_FRAME && part.out.containsKey(c.buffer)
                && chain.format(c.buffer).hdr());
    }

    /** Whether the pass at {@code i} still makes the picture out of the world, as opposed to looking up a mask in it. */
    private boolean builds(List<Stop> way, int i, Node tonemap, @Nullable Node temporal) {
        var stop = way.get(i);
        boolean takesSceneFromWorld = stop.scene != null && stop.scene.kind == Kind.WORLD;
        if (takesSceneFromWorld) return true;
        if (!readsWorldBesides(stop.part, stop.scene) && !stop.part.shadowMaps) return false;
        if (temporal != null) return true;
        // no anti-aliasing met yet: if there is one further back and everything since comes out of it, this is a post pass
        Node further = null;
        for (int j = i + 1; j < way.size() && further == null; j++) {
            if (mixesLastFrame(way.get(j).part)) further = way.get(j).part.node;
        }
        if (further == null) return true;
        for (int j = 0; j <= i; j++) {
            var part = way.get(j).part;
            if (part.index() >= tonemap.index) continue;
            if (part.shadowMaps || carriesWorld(part) || !comesOutOf(further, part.in.values())) return true;
        }
        return false;
    }

    private static boolean readsWorldBesides(Part part, @Nullable Content scene) {
        return part.in.values().stream().anyMatch(c -> c.kind == Kind.WORLD && c != scene
                && !(scene != null && scene.kind == Kind.WORLD && c.buffer == scene.buffer));
    }

    private static boolean carriesWorld(Part part) {
        return part.in.values().stream().anyMatch(c -> c.kind == Kind.WORLD && part.out.containsKey(c.buffer));
    }

    /** Whether every HDR buffer made by the chain among {@code contents} was made by {@code node} or from what it made. */
    private boolean comesOutOf(Node node, Collection<Content> contents) {
        var pending = new ArrayDeque<>(contents);
        Set<Content> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        while (!pending.isEmpty()) {
            var content = pending.poll();
            if (!seen.add(content) || content.kind != Kind.MADE || content.writer == null
                    || !chain.format(content.buffer).hdr() || content.writer == node) continue;
            if (content.writer.index < node.index) return false;
            pending.addAll(content.from);
        }
        return true;
    }

    /**
     * Something else the tone curve pass could be showing: a buffer of the same kind that was not made from the
     * scene. Then the scene found may be bloom or a flare, and the other one the picture.
     */
    private @Nullable Content rivalOf(Content scene, Node tonemap) {
        for (var content : tonemap.in.values()) {
            if (content == scene || content.kind != Kind.MADE || content.writer == scene.writer
                    || chain.format(content.buffer) != chain.format(scene.buffer)) continue;
            if (!madeFrom(content, scene)) return content;
        }
        return null;
    }

    private static boolean madeFrom(Content content, Content origin) {
        var pending = new ArrayDeque<Content>();
        pending.add(content);
        Set<Content> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        while (!pending.isEmpty()) {
            var next = pending.poll();
            if (next == origin) return true;
            if (seen.add(next)) pending.addAll(next.from);
        }
        return false;
    }

    private String describe(Stop stop) {
        var text = new StringBuilder(stop.part.node.pass.name()).append(" <- ").append(stop.scene);
        if (stop.ambiguous) text.append(" (one of several)");
        if (mixesLastFrame(stop.part)) text.append(", mixes in the last frame");
        if (readsWorldBesides(stop.part, stop.scene)) text.append(", reads the world");
        if (stop.part.shadowMaps) text.append(", reads shadow maps");
        if (stop.part.node.curve) text.append(stop.part.node.inverseCurve ? ", tone curve and back" : ", tone curve");
        return text.toString();
    }
}
