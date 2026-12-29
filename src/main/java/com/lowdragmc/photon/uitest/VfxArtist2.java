package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ElementRef;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXGraphView;
import com.lowdragmc.photon.gui.editor.FXEditor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.lwjgl.glfw.GLFW;

/**
 * Hands for somebody who only has a mouse, a keyboard and a screen: plays a script, a line for every gesture.
 * <pre>
 * click|rclick|mclick|dclick T   hover T   drag|mdrag|rdrag T -> T   scroll T n
 * type text   key ctrl+z   set T text (click, select all, type, enter)
 * cclick|sclick T (with ctrl or shift)
 * look "emitter" (drags the canvas until its card is on the left)
 * add "emitter/section" text (the plus of a section, a few letters, down, enter)
 * pick "label" "choice" (a drop-down of the inspector)
 * curve "label" Bump, or curve "label" 0.3:0 0.6:1 (a shape from the list of the curve editor, or keys with their time and value typed in)
 * color "label" 255 60 40 2 (numbers typed into the colour picker, the last is the brightness)
 * if|unless T line (only if that is or is not on the screen)   fold (closes the blackboard, the editor remembers whether it was open)
 * await T   wait ticks   shot name   dump [x,y,w,h] [regex] (what can be read on the screen, and where)
 * T: @x,y | "text"[n] | field "label"[n] | box "label"[n] | card "emitter" | more "emitter" (its plus) | row|plus|nodes|eye|value "emitter/module"[n] |
 * ring "label" (what a value comes from), any of them +dx,dy
 * </pre>
 */
final class VfxArtist2 {
    private static final Pattern TARGET = Pattern.compile("(@|field|ring|box|class|card|more|row|plus|nodes|eye|value)?\\s*(?:\"([^\"]*)\"|(-?[\\d.]+),(-?[\\d.]+))(?:\\[(-?\\d+)])?(?:\\s*\\+(-?[\\d.]+),(-?[\\d.]+))?");
    private static final Map<String, Integer> KEYS = Map.ofEntries(Map.entry("enter", GLFW.GLFW_KEY_ENTER), Map.entry("esc", GLFW.GLFW_KEY_ESCAPE), Map.entry("tab", GLFW.GLFW_KEY_TAB),
            Map.entry("delete", GLFW.GLFW_KEY_DELETE), Map.entry("backspace", GLFW.GLFW_KEY_BACKSPACE), Map.entry("space", GLFW.GLFW_KEY_SPACE), Map.entry("up", GLFW.GLFW_KEY_UP),
            Map.entry("down", GLFW.GLFW_KEY_DOWN), Map.entry("left", GLFW.GLFW_KEY_LEFT), Map.entry("right", GLFW.GLFW_KEY_RIGHT), Map.entry("home", GLFW.GLFW_KEY_HOME),
            Map.entry("end", GLFW.GLFW_KEY_END), Map.entry("f1", GLFW.GLFW_KEY_F1), Map.entry("f2", GLFW.GLFW_KEY_F2));

    /** A gesture takes several frames. */
    private interface Part {
        /** @return whether it is over */
        boolean run(TestContext ctx, int frame);
    }

    private final Deque<Part> parts = new ArrayDeque<>();
    private final Deque<String> lines = new ArrayDeque<>();
    final StringBuilder said = new StringBuilder();
    int clicks, drags, keys, letters, scrolls;
    private int frame;

    void add(String script) {
        script.lines().map(String::strip).filter(line -> !line.isEmpty() && !line.startsWith("#")).forEach(lines::add);
    }

    /** @return whether everything has been played */
    boolean play(TestContext ctx) {
        while (parts.isEmpty()) {
            if (lines.isEmpty()) return true;
            var line = lines.poll();
            try {
                begin(line);
            } catch (RuntimeException e) {
                failed(ctx, line, e);
            }
        }
        try {
            if (parts.peek().run(ctx, frame++)) {
                parts.poll();
                frame = 0;
            }
        } catch (RuntimeException e) {
            failed(ctx, "", e);
            parts.clear();
            frame = 0;
        }
        return false;
    }

    private void failed(TestContext ctx, String line, RuntimeException e) {
        said.append("FAILED ").append(line).append(": ").append(e).append('\n');
        ctx.check(line, false, "done", String.valueOf(e));
    }

    private void once(java.util.function.Consumer<TestContext> action) {
        parts.add((ctx, frame) -> {
            action.accept(ctx);
            return true;
        });
    }

    private void frames(int count) {
        parts.add((ctx, frame) -> frame >= count);
    }

    private void begin(String line) {
        int space = line.indexOf(' ');
        var verb = space < 0 ? line : line.substring(0, space);
        var rest = space < 0 ? "" : line.substring(space + 1).strip();
        switch (verb) {
            case "click" -> click(rest, 0, 1);
            case "rclick" -> click(rest, 1, 1);
            case "mclick" -> click(rest, 2, 1);
            case "dclick" -> click(rest, 0, 2);
            case "cclick" -> click(rest, 0, 1, GLFW.GLFW_KEY_LEFT_CONTROL);
            case "sclick" -> click(rest, 0, 1, GLFW.GLFW_KEY_LEFT_SHIFT);
            case "look" -> look(rest);
            case "add" -> {
                int end = rest.lastIndexOf('"') + 1;
                click("plus " + rest.substring(0, end), 0, 1);
                frames(6);
                type(rest.substring(end).strip());
                frames(8);
                key("enter");
                frames(12);
            }
            case "pick" -> pick(rest);
            case "curve" -> curve(rest);
            case "color" -> {
                int end = rest.indexOf('"', rest.indexOf('"') + 1) + 1;
                var values = rest.substring(end).strip().split("\\s+");
                click("box " + rest.substring(0, end), 0, 1);
                frames(12);
                var names = new String[]{"r", "g", "b", "HDR"};
                for (int i = 0; i < values.length; i++) {
                    click("\"" + names[i] + "\" +71,0", 0, 1);
                    key("ctrl+a");
                    type(values[i]);
                    key("enter");
                }
                key("esc");
                frames(6);
            }
            case "hover" -> {
                once(ctx -> move(ctx, at(ctx, rest)));
                frames(6);
            }
            case "drag" -> drag(rest, 0);
            case "rdrag" -> drag(rest, 1);
            case "mdrag" -> drag(rest, 2);
            case "scroll" -> {
                int last = rest.lastIndexOf(' ');
                float amount = Float.parseFloat(rest.substring(last + 1));
                once(ctx -> move(ctx, at(ctx, rest.substring(0, last))));
                for (int i = 0; i < Math.ceil(Math.abs(amount)); i++) {
                    once(ctx -> ctx.input().scroll(ctx.input().cursorX(), ctx.input().cursorY(), Math.signum(amount)));
                    frames(1);
                }
                scrolls++;
            }
            case "type" -> type(rest);
            case "key" -> key(rest);
            case "set" -> {
                var target = TARGET.matcher(rest);
                if (!target.lookingAt()) throw new IllegalArgumentException("no target: " + rest);
                click(target.group(), 0, 1);
                key("ctrl+a");
                type(rest.substring(target.end()).strip());
                key("enter");
            }
            case "wait" -> {
                int ticks = Integer.parseInt(rest);
                long[] until = {0};
                parts.add((ctx, frame) -> {
                    if (frame == 0) until[0] = System.nanoTime() + ticks * 50_000_000L;
                    return System.nanoTime() >= until[0];
                });
            }
            case "shot" -> {
                once(ctx -> ctx.screenshot(rest));
                frames(2);
            }
            case "dump" -> once(ctx -> dump(ctx, rest));
            case "if", "unless" -> {
                var target = TARGET.matcher(rest);
                if (!target.lookingAt()) throw new IllegalArgumentException("no target: " + rest);
                var then = rest.substring(target.end()).strip();
                once(ctx -> {
                    boolean there = true;
                    try {
                        at(ctx, target.group().strip());
                    } catch (IllegalStateException e) {
                        there = false;
                    }
                    if (there == verb.equals("if")) begin(then);
                });
            }
            case "fold" -> once(ctx -> {
                // the panel round its title is either a line high or shows the variables
                boolean open = find(ctx, null, "Blackboard").getFirst().getStructurePath().stream().map(ElementBounds::of).anyMatch(at -> at.height() > 60 && at.height() < 300);
                if (open) click("@12,65", 0, 1);
            });
            case "await" -> parts.add((ctx, frame) -> {
                try {
                    at(ctx, rest);
                    return true;
                } catch (IllegalStateException e) {
                    if (frame > 600) throw e;
                    return false;
                }
            });
            case "count" -> once(ctx -> count(ctx));
            case "say" -> once(ctx -> said.append(rest).append('\n'));
            default -> throw new IllegalArgumentException("what is " + verb);
        }
    }

    private void click(String target, int button, int times, int... held) {
        float[] at = new float[2];
        once(ctx -> {
            var found = at(ctx, target);
            at[0] = found[0];
            at[1] = found[1];
            move(ctx, at);
        });
        frames(2);
        for (int key : held) once(ctx -> ctx.input().keyDown(key, 0));
        for (int i = 0; i < times; i++) {
            once(ctx -> ctx.input().mouseDown(at[0], at[1], button));
            once(ctx -> ctx.input().mouseUp(at[0], at[1], button));
        }
        for (int key : held) once(ctx -> ctx.input().keyUp(key, 0));
        frames(4);
        clicks += times;
    }

    /** Drags the canvas with the middle button until the card of an emitter is where there is room for it. */
    private void look(String emitter) {
        var target = TARGET.matcher(emitter);
        if (!target.matches()) throw new IllegalArgumentException("who is " + emitter);
        var name = target.group(2);
        float[] from = new float[2], by = new float[2];
        once(ctx -> {
            see(ctx);
            var card = ElementBounds.of(card(ctx, name));
            by[0] = 12 - card.x() + (target.group(6) == null ? 0 : Float.parseFloat(target.group(6)));
            by[1] = 74 - card.y() + (target.group(7) == null ? 0 : Float.parseFloat(target.group(7)));
            var free = free(ctx);
            from[0] = free[0];
            from[1] = free[1];
            move(ctx, from);
        });
        frames(1);
        once(ctx -> ctx.input().mouseDown(from[0], from[1], 2));
        parts.add((ctx, frame) -> {
            float t = Math.min(1, (frame + 1) / 8f);
            ctx.input().dragTo(from[0] + by[0] * t, from[1] + by[1] * t, 2);
            return t == 1;
        });
        once(ctx -> ctx.input().mouseUp(from[0] + by[0], from[1] + by[1], 2));
        frames(4);
        drags++;
    }

    /** Somewhere on the canvas without a card or a panel. */
    private static float[] free(TestContext ctx) {
        var cards = VfxEditing.emitters(ctx).stream().map(each -> VfxEditing.view(ctx).getModelElement(each.initialize())).filter(java.util.Objects::nonNull).map(ElementBounds::of).toList();
        for (float y = 515; y > 90; y -= 25) {
            for (float x = 20; x < 700; x += 20) {
                float px = x, py = y;
                if (cards.stream().anyMatch(at -> px > at.x() - 4 && px < at.right() + 4 && py > at.y() - 4 && py < at.bottom() + 4)) continue;
                var hit = ctx.requireUI().hitTestAtScreen(px, py);
                if (hit != null && hit.getStructurePath().stream().noneMatch(on -> on.getClass().getSimpleName().contains("Floating") || on.getClass().getSimpleName().contains("Tool"))) return new float[]{px, py};
            }
        }
        throw new IllegalStateException("no free place on the canvas");
    }

    /** {@code "label" Preset} or {@code "label" 0.3:0 0.6:1}: opens a curve and takes a shape from the list, or adds keys and types where they are. */
    private void curve(String line) {
        var target = TARGET.matcher(line);
        if (!target.lookingAt()) throw new IllegalArgumentException("no curve: " + line);
        var what = line.substring(target.end()).strip();
        click("box " + target.group(), 0, 1);
        frames(12);
        float[] time = new float[2];
        once(ctx -> {
            var values = find(ctx, null, "Value").stream().map(ElementBounds::of).toList();
            var found = find(ctx, null, "Time").stream().map(ElementBounds::of).filter(at -> values.stream().anyMatch(other -> Math.abs(other.centerY() - at.centerY()) < 2
                    && other.centerX() > at.centerX() && other.centerX() < at.centerX() + 90)).toList();
            if (found.isEmpty()) throw new IllegalStateException("no curve is open");
            time[0] = found.getLast().centerX();
            time[1] = found.getLast().centerY();
        });
        if (what.matches("[A-Za-z].*")) {
            once(ctx -> move(ctx, new float[]{time[0] - 133, time[1]}));
            press();
            frames(6);
            click("\"" + what + "\"", 0, 1);
        } else {
            for (var each : what.split("\\s+")) {
                float t = Float.parseFloat(each.split(":")[0]);
                once(ctx -> move(ctx, new float[]{time[0] - 91.5f + 276.5f * t, time[1] + 80}));
                press();
                press();
                frames(6);
                for (int i = 0; i < 2; i++) {
                    int at = i;
                    once(ctx -> move(ctx, new float[]{time[0] + (at == 0 ? 33 : 108), time[1]}));
                    press();
                    key("ctrl+a");
                    type(each.split(":")[i]);
                    key("enter");
                }
            }
        }
        frames(4);
        key("esc");
        frames(6);
    }

    private void press() {
        once(ctx -> ctx.input().mouseDown(ctx.input().cursorX(), ctx.input().cursorY(), 0));
        once(ctx -> ctx.input().mouseUp(ctx.input().cursorX(), ctx.input().cursorY(), 0));
        frames(1);
        clicks++;
    }

    private void pick(String line) {
        var labels = Pattern.compile("\"([^\"]*)\"").matcher(line).results().map(found -> found.group(1)).toList();
        click("box \"" + labels.get(0) + "\"", 0, 1);
        frames(4);
        float[] at = new float[2];
        parts.add((ctx, frame) -> {
            var found = find(ctx, null, labels.get(1)).stream().filter(element -> element.getFirstAncestorOfType(Configurator.class) == null
                    || !(element.getParent() instanceof Configurator)).toList();
            // the first is what is chosen now or something else on the screen of that name; the list is over everything
            var in = found.isEmpty() ? null : ElementBounds.of(found.getLast());
            float cursor = ctx.input().cursorY();
            if (in != null && Math.abs(in.centerX() - ctx.input().cursorX()) < 70 && in.centerY() > cursor + 4) {
                at[0] = in.centerX();
                at[1] = in.centerY();
                return true;
            }
            if (frame > 240) throw new IllegalStateException("no choice " + labels.get(1));
            if (frame % 6 == 0) ctx.input().scroll(ctx.input().cursorX(), cursor + 16, -1);
            if (frame % 6 == 1) ctx.input().placeCursor(ctx.input().cursorX(), cursor);
            return false;
        });
        once(ctx -> move(ctx, at));
        frames(2);
        once(ctx -> ctx.input().mouseDown(at[0], at[1], 0));
        once(ctx -> ctx.input().mouseUp(at[0], at[1], 0));
        frames(6);
        clicks++;
    }

    private void drag(String line, int button) {
        var ends = line.split("->");
        float[] from = new float[2], to = new float[2];
        once(ctx -> {
            var found = at(ctx, ends[0].strip());
            from[0] = found[0];
            from[1] = found[1];
            move(ctx, from);
        });
        frames(2);
        once(ctx -> ctx.input().mouseDown(from[0], from[1], button));
        frames(1);
        once(ctx -> {
            var found = at(ctx, ends[1].strip());
            to[0] = found[0];
            to[1] = found[1];
        });
        parts.add((ctx, frame) -> {
            float t = Math.min(1, (frame + 1) / 10f);
            ctx.input().dragTo(from[0] + (to[0] - from[0]) * t, from[1] + (to[1] - from[1]) * t, button);
            return t == 1;
        });
        frames(2);
        once(ctx -> ctx.input().mouseUp(to[0], to[1], button));
        frames(4);
        drags++;
    }

    private void type(String text) {
        for (char c : text.toCharArray()) once(ctx -> ctx.input().charTyped(c, 0));
        frames(3);
        letters += text.length();
    }

    private void key(String chord) {
        int modifiers = 0;
        var held = new ArrayList<Integer>();
        int code = 0;
        for (var name : chord.toLowerCase(Locale.ROOT).split("\\+")) {
            switch (name) {
                case "ctrl" -> {
                    modifiers |= GLFW.GLFW_MOD_CONTROL;
                    held.add(GLFW.GLFW_KEY_LEFT_CONTROL);
                }
                case "shift" -> {
                    modifiers |= GLFW.GLFW_MOD_SHIFT;
                    held.add(GLFW.GLFW_KEY_LEFT_SHIFT);
                }
                case "alt" -> {
                    modifiers |= GLFW.GLFW_MOD_ALT;
                    held.add(GLFW.GLFW_KEY_LEFT_ALT);
                }
                default -> code = KEYS.containsKey(name) ? KEYS.get(name) : Character.toUpperCase(name.charAt(0));
            }
        }
        int key = code, with = modifiers;
        for (int each : held) once(ctx -> ctx.input().keyDown(each, 0));
        if (key != 0) {
            once(ctx -> ctx.input().keyDown(key, with));
            once(ctx -> ctx.input().keyUp(key, with));
        }
        for (int each : held) once(ctx -> ctx.input().keyUp(each, 0));
        frames(4);
        keys++;
    }

    private static void move(TestContext ctx, float[] at) {
        ctx.input().moveTo(at[0], at[1]);
    }

    // ---- eyes --------------------------------------------------------------------------------

    private float[] at(TestContext ctx, String target) {
        var match = TARGET.matcher(target);
        if (!match.matches()) throw new IllegalArgumentException("what is " + target);
        float x = match.group(6) == null ? 0 : Float.parseFloat(match.group(6)), y = match.group(7) == null ? 0 : Float.parseFloat(match.group(7));
        if (match.group(2) == null) return new float[]{Float.parseFloat(match.group(3)) + x, Float.parseFloat(match.group(4)) + y};
        var found = find(ctx, match.group(1), match.group(2));
        int index = match.group(5) == null ? found.size() - 1 : Integer.parseInt(match.group(5));
        if (index < 0) index += found.size();
        if (index < 0 || index >= found.size()) throw new IllegalStateException("nothing on the screen is " + target);
        var bounds = ElementBounds.of(found.get(index));
        if ("ring".equals(match.group(1))) return new float[]{bounds.right() - 6 + x, ElementBounds.of(((Configurator) found.get(index)).label).centerY() + y};
        return new float[]{bounds.centerX() + x, bounds.centerY() + y};
    }

    private static void see(TestContext ctx) {
        ctx.put("view", ctx.query().type(GraphEditorView.class).visible().list().getLast().element());
    }

    private static UIElement card(TestContext ctx, String emitter) {
        var found = VfxEditing.emitter(ctx, emitter);
        // without a name of its own it is called after its number
        if (found == null && emitter.matches("Emitter \\d+")) {
            int number = Integer.parseInt(emitter.substring(8)) - 1;
            if (number < VfxEditing.emitters(ctx).size()) found = VfxEditing.emitters(ctx).get(number);
        }
        if (found == null) throw new IllegalStateException("no emitter " + emitter + " but " + VfxEditing.emitters(ctx).stream().map(each -> each.name()).toList());
        return VfxEditing.view(ctx).getModelElement(found.initialize());
    }

    /** The line of a section or a module of an emitter. */
    private static List<UIElement> rows(TestContext ctx, String emitter, String name) {
        var card = ElementBounds.of(card(ctx, emitter));
        return ctx.query().where(element -> element.hasClass("__vfx-editor_section__") || element.hasClass("__vfx-editor_module__")).visible().list().stream().map(ElementRef::element)
                .filter(line -> {
                    var at = ElementBounds.of(line);
                    var title = VfxEditing.inside(line, VfxEditing.NAME);
                    return at.centerX() > card.x() && at.centerX() < card.right() && at.centerY() > card.y() && at.centerY() < card.bottom()
                            && title instanceof TextElement text && text.getText().getString().strip().equals(name);
                }).toList();
    }

    private static List<UIElement> find(TestContext ctx, String kind, String text) {
        if ("card".equals(kind)) {
            see(ctx);
            return List.of(VfxEditing.inside(card(ctx, text), VfxEditing.NAME));
        }
        if ("more".equals(kind)) {
            // the plus of the whole emitter, beside its name
            see(ctx);
            float line = ElementBounds.of(VfxEditing.inside(card(ctx, text), VfxEditing.NAME)).centerY();
            var buttons = new ArrayList<UIElement>();
            buttons(card(ctx, text), buttons);
            return buttons.stream().filter(button -> !button.hasClass(VfxEditing.EYE) && Math.abs(ElementBounds.of(button).centerY() - line) < 6).toList();
        }
        if (kind != null && List.of("row", "plus", "nodes", "eye", "value").contains(kind)) {
            see(ctx);
            int slash = text.indexOf('/');
            return rows(ctx, text.substring(0, slash), text.substring(slash + 1)).stream().map(line -> switch (kind) {
                case "row" -> VfxEditing.inside(line, VfxEditing.NAME);
                case "nodes" -> VfxEditing.inside(line, VfxEditing.NODES);
                case "eye" -> VfxEditing.inside(line, VfxEditing.EYE);
                case "value" -> VfxEditing.inside(line, VfxEditing.VALUE);
                default -> {
                    var buttons = new ArrayList<UIElement>();
                    buttons(line, buttons);
                    yield buttons.stream().filter(button -> !button.hasClass(VfxEditing.EYE)).toList().getLast();
                }
            }).toList();
        }
        if ("box".equals(kind)) {
            return ctx.query().type(Configurator.class).visible().list().stream().map(ElementRef::element)
                    .filter(row -> ((Configurator) row).label.getText().getString().strip().equals(text)).map(row -> (UIElement) ((Configurator) row).inlineContainer)
                    .filter(row -> seen(ctx, row)).toList();
        }
        if ("ring".equals(kind)) {
            // what a value comes from: the circle at the end of its line
            return ctx.query().type(Configurator.class).visible().list().stream().map(ElementRef::element)
                    .filter(row -> ((Configurator) row).label.getText().getString().strip().equals(text) && seen(ctx, ((Configurator) row).label)).toList();
        }
        if ("field".equals(kind)) {
            var rows = ctx.query().type(Configurator.class).visible().list().stream().map(ElementRef::element)
                    .filter(row -> ((Configurator) row).label.getText().getString().strip().equals(text) && seen(ctx, row)).toList();
            if (rows.isEmpty()) return List.of();
            var row = rows.getLast();
            return ctx.query().type(TextField.class).visible().where(row::isAncestorOf).list().stream().map(ElementRef::element).toList();
        }
        if ("class".equals(kind)) return ctx.query().withClass(text).visible().list().stream().map(ElementRef::element).filter(element -> seen(ctx, element)).toList();
        return ctx.query().visible().where(element -> element instanceof TextElement || element instanceof TextField).list().stream()
                .filter(found -> found.text() != null && found.text().strip().equals(text)).map(ElementRef::element).filter(element -> seen(ctx, element)).toList();
    }

    private static void buttons(UIElement around, List<UIElement> found) {
        if (around.hasClass(VfxEditing.BUTTON)) found.add(around);
        around.getChildren().forEach(child -> buttons(child, found));
    }

    /** Whether the middle of it is not under something else or scrolled away. */
    private static boolean seen(TestContext ctx, UIElement element) {
        var at = ElementBounds.of(element);
        var window = ctx.mc().getWindow();
        if (at.isEmpty() || !at.isCenterOnScreen(window.getGuiScaledWidth(), window.getGuiScaledHeight())) return false;
        var hit = ctx.requireUI().hitTestAtScreen(at.centerX(), at.centerY());
        return hit != null && (hit == element || hit.getStructurePath().contains(element) || element.getStructurePath().contains(hit));
    }

    private void dump(TestContext ctx, String filter) {
        var area = Pattern.compile("^(\\d+),(\\d+),(\\d+),(\\d+)\\s*").matcher(filter);
        float[] in = {0, 0, 10000, 10000};
        if (area.find()) {
            for (int i = 0; i < 4; i++) in[i] = Float.parseFloat(area.group(i + 1));
            filter = filter.substring(area.end());
        }
        var wanted = Pattern.compile(filter.isEmpty() ? "." : filter, Pattern.CASE_INSENSITIVE);
        for (var found : ctx.query().visible().where(element -> element instanceof TextElement || element instanceof TextField).list()) {
            var text = found.text();
            if (text == null || text.isBlank() || !wanted.matcher(text).find() || !seen(ctx, found.element())) continue;
            var at = found.bounds();
            if (at.centerX() < in[0] || at.centerY() < in[1] || at.centerX() > in[0] + in[2] || at.centerY() > in[1] + in[3]) continue;
            said.append("%4.0f,%-4.0f %s%s%n".formatted(at.centerX(), at.centerY(), found.element() instanceof TextField ? "[field] " : "", text.replace("\n", " / ")));
        }
    }

    private void count(TestContext ctx) {
        for (var found : ctx.query().type(VFXGraphView.class).visible().list()) {
            var instance = ((VFXGraphView) found.element()).getPreviewTool().instance();
            said.append(instance == null ? "nothing plays" : "alive %d at %.2f s".formatted(instance.alive(), ((VFXGraphView) found.element()).getPreviewTool().seconds())).append('\n');
        }
    }

    String effort() {
        return "clicks %d drags %d keys %d letters %d scrolls %d".formatted(clicks, drags, keys, letters, scrolls);
    }

    // ---- scenarios ---------------------------------------------------------------------------

    private static final String OPEN = """
            wait 4
            click "File"
            wait 2
            hover "New"
            wait 4
            click "FX Project"
            wait 10
            rclick @120,300
            wait 3
            hover "New"
            wait 4
            click "VFX Graph (GPU)"
            wait 8
            click @20,46
            wait 3
            click @70,57
            wait 6
            # the plus beside the graph of the object
            click @920,197
            wait 3
            click "New Graph…"
            wait 6
            key ctrl+a
            type NAME
            key enter
            await "+ Emitter"
            wait 20
            dclick @302,27
            wait 12
            if "FX Hierarchy" dclick @302,27
            wait 12
            fold
            wait 4
            click card "Emitter 1"
            key delete
            wait 4
            """;

    /** What the command of the mod does. */
    static void editor(ScenarioBuilder s) {
        s.openModularUI("photon editor", ctx -> new ModularUI(UI.of(EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false).shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .ticks(10);
    }

    static void configure(ScenarioOptions options) {
        options.tags("photon", "artist").requiresWorld(true).scenarioTimeoutMs(900_000).defaultTimeoutMs(600_000);
    }

    static void gone(ScenarioBuilder s, String graph) {
        s.step("no graph called " + graph, ctx -> {
            try {
                Files.deleteIfExists(ctx.mc().gameDirectory.toPath().resolve("ldlib2/assets/ldlib2/resources/global/" + graph + ".vfx_graph.nbt"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    static void close(ScenarioBuilder s) {
        s.step("everything is done", ctx -> {}).teardown("close it", ctx -> ctx.mc().setScreen(null));
    }

    /** Makes a graph of that name, checks how many emitters it has got and does the rest with it. Coordinates are those of a window of 960 by 540. */
    static void make(ScenarioBuilder s, String graph, String script, int emitters, String... then) {
        gone(s, graph);
        editor(s);
        play(s, "a new graph", OPEN.replace("NAME", graph));
        play(s, graph, script);
        s.step("it is there", ctx -> {
            see(ctx);
            ctx.check("emitters", VfxEditing.emitters(ctx).size() == emitters, emitters, VfxEditing.emitters(ctx).size());
        });
        for (int i = 0; i < then.length; i++) play(s, graph + " " + (i + 2), then[i]);
        close(s);
    }

    static void play(ScenarioBuilder s, String name, String script) {
        s.step(name, ctx -> {
            if (ctx.firstAttempt()) {
                var artist = new VfxArtist2();
                artist.add(script);
                ctx.put("artist", artist);
            }
            var artist = ctx.<VfxArtist2>get("artist");
            if (!artist.play(ctx)) ctx.repeat("the artist");
            else ctx.log(name + ": " + artist.effort() + "\n" + artist.said);
        });
    }
}
