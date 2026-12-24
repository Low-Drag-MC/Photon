package com.lowdragmc.photon.client.compat.iris;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The part of a preprocessed GLSL stage that {@code main} can call into. Packs include whole libraries in
 * every program, so what merely appears in the source says nothing about what a pass does.
 *
 * @param functions names of the functions defined in the source and reachable from main, main included
 * @param text      their bodies, one after another
 */
public record GlslReach(Set<String> functions, String text) {
    public static final GlslReach NOTHING = new GlslReach(Set.of(), "");

    private static final Pattern COMMENT = Pattern.compile("/\\*.*?\\*/|//[^\\n]*", Pattern.DOTALL);
    private static final Pattern CALL = Pattern.compile("\\b([A-Za-z_]\\w*)\\s*\\(");
    private static final Pattern STORED = Pattern.compile("\\bimage(?:Store|Atomic\\w+)\\s*\\(\\s*colorimg(\\d+)\\b");
    private static final Pattern IMAGE = Pattern.compile("\\bcolorimg(\\d+)\\b");
    private static final Pattern BUFFER = Pattern.compile("\\bbuffer\\b");
    private static final Pattern READ_ONLY = Pattern.compile("\\breadonly\\b");
    private static final Pattern NAME = Pattern.compile("\\s*(\\w+)");
    private static final Pattern MEMBER = Pattern.compile("(\\w+)\\s*(?:\\[[^\\]]*\\]\\s*)*[;,]");

    public static GlslReach of(String source) {
        String text = COMMENT.matcher(source).replaceAll(" ");
        Map<String, List<String>> bodies = functions(text);
        Set<String> seen = new LinkedHashSet<>();
        var reached = new StringBuilder();
        var pending = new ArrayDeque<String>();
        pending.add("main");
        while (!pending.isEmpty()) {
            String name = pending.poll();
            var overloads = bodies.get(name);
            if (overloads == null || !seen.add(name)) continue;
            for (String body : overloads) {
                reached.append(body).append('\n');
                Matcher call = CALL.matcher(body);
                while (call.find()) {
                    if (bodies.containsKey(call.group(1))) pending.add(call.group(1));
                }
            }
        }
        return new GlslReach(seen, reached.toString());
    }

    /** N of every {@code colorimgN} written by name. */
    public Set<Integer> storedImages() {
        return numbers(STORED, text);
    }

    /** N of every {@code colorimgN} used other than as the target of a store. */
    public Set<Integer> loadedImages() {
        return numbers(IMAGE, STORED.matcher(text).replaceAll(" "));
    }

    /** What a stage does to the shader storage buffers, the most far-reaching last. */
    public enum Storage {
        UNTOUCHED,
        /** It sets values without looking at the ones it sets: running it again right before it runs changes nothing. */
        OVERWRITTEN,
        /** New values are made from old ones, as in a histogram or an exposure that adapts. */
        CARRIED_ON;

        public Storage and(Storage other) {
            return other.compareTo(this) > 0 ? other : this;
        }
    }

    /** @param source the whole of what this was made from, where the blocks are declared */
    public Storage storage(String source) {
        var storage = Storage.UNTOUCHED;
        if (!source.contains("buffer")) return storage;
        String code = COMMENT.matcher(source).replaceAll(" ");
        Matcher word = BUFFER.matcher(code);
        while (word.find() && storage != Storage.CARRIED_ON) {
            int open = word.end();
            while (open < code.length() && !separates(code.charAt(open))) open++;
            int close = open < code.length() && code.charAt(open) == '{' ? code.indexOf('}', open) : -1;
            if (close < 0) continue;
            int start = word.start();
            while (start > 0 && !separates(code.charAt(start - 1))) start--;
            if (READ_ONLY.matcher(code.substring(start, open)).find()) continue;
            Matcher name = NAME.matcher(code).region(close + 1, code.length());
            if (name.lookingAt()) {
                storage = storage.and(storageOf(name.group(1)));
                continue;
            }
            Matcher member = MEMBER.matcher(code.substring(open + 1, close));
            while (member.find()) storage = storage.and(storageOf(member.group(1)));
        }
        return storage;
    }

    private static boolean separates(char c) {
        return c == ';' || c == '{' || c == '}';
    }

    private Storage storageOf(String variable) {
        String path = "\\b" + variable + "(?:\\s*\\.\\s*\\w+|\\s*\\[[^\\]]*\\])*\\s*";
        if (Pattern.compile("\\batomic\\w+\\s*\\(\\s*" + variable + "\\b|(?:\\+\\+|--)\\s*" + path + "|" + path
                + "(?:(?:[-+*/%&|^]|<<|>>)=|\\+\\+|--)").matcher(text).find()) return Storage.CARRIED_ON;
        Matcher set = Pattern.compile(path + "=(?!=)").matcher(text);
        if (!set.find()) return Storage.UNTOUCHED;
        return Pattern.compile("\\b" + variable + "\\b").matcher(set.replaceAll(" ")).find() ? Storage.CARRIED_ON
                : Storage.OVERWRITTEN;
    }

    private static Set<Integer> numbers(Pattern pattern, String text) {
        Set<Integer> found = new TreeSet<>();
        Matcher m = pattern.matcher(text);
        while (m.find()) found.add(Integer.parseInt(m.group(1)));
        return found;
    }

    private static Map<String, List<String>> functions(String text) {
        Map<String, List<String>> found = new HashMap<>();
        int depth = 0;
        int open = 0;
        String name = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') {
                if (depth++ == 0) {
                    open = i + 1;
                    name = functionBefore(text, i);
                }
            } else if (c == '}' && depth > 0 && --depth == 0 && name != null) {
                found.computeIfAbsent(name, k -> new ArrayList<>(1)).add(text.substring(open, i));
            }
        }
        return found;
    }

    /** The name of the function whose body opens at {@code brace}; null for a struct or an interface block. */
    private static String functionBefore(String text, int brace) {
        int at = skipSpacesBack(text, brace - 1);
        if (at < 0 || text.charAt(at) != ')') return null;
        int depth = 0;
        for (; at >= 0; at--) {
            char c = text.charAt(at);
            if (c == ')') depth++;
            else if (c == '(' && --depth == 0) break;
        }
        int end = skipSpacesBack(text, at - 1);
        int start = end;
        while (start >= 0 && Character.isJavaIdentifierPart(text.charAt(start))) start--;
        return end > start ? text.substring(start + 1, end + 1) : null;
    }

    private static int skipSpacesBack(String text, int at) {
        while (at >= 0 && Character.isWhitespace(text.charAt(at))) at--;
        return at;
    }
}
