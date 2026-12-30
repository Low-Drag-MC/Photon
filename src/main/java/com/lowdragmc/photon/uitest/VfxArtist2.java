package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollerMode;
import com.lowdragmc.lowdraglib2.gui.ui.elements.CurveCanvas;
import com.lowdragmc.lowdraglib2.gui.ui.elements.GraphView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemLibraryPanel;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Menu;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scene;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Tab;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TreeList;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.editor.GraphEditorView;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphPanel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphViewPreferences;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.ModelElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.blackboard.Blackboard;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ElementQuery;
import com.lowdragmc.lowdraglib2.uitest.ElementRef;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXPreviewTool;
import com.lowdragmc.photon.gui.editor.FXEditor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.lwjgl.glfw.GLFW;

/**
 * Hands and eyes of somebody who only has a mouse, a keyboard and a screen: plays a script, a line for every gesture.
 * Things are found by what is written on them, never by where they are; what is scrolled out of sight is scrolled to first.
 * <pre>
 * click|rclick|dclick T   scroll T n   type text   key ctrl+z
 * set T text              types it over what is there; for the value on a card several numbers, with tab between them
 * menu T -> A > B         opens what T opens and goes down the menu; without T down the one that is open
 * open|fold "title"       a panel, or a group of the inspector, unless it is so already
 * enlarge "title"         pulls the free corner of a panel on the right over most of the canvas
 * look "emitter"          selects its card and has it framed
 * add "emitter/section" words      the plus of a section, a few letters, enter
 * emitter words                    the same for a new emitter, and choose words for a library that is open already
 * pick "label" "choice"            a drop-down of the inspector
 * curve "label" Bump | 0.3:0 0.6:1 a shape from the list, or keys whose time and value are typed in
 * color "label" 255 60 40 2        the numbers of the colour picker, the last is the brightness
 * if|unless T line                 only if that is or is not on the screen
 * await T   wait ticks   shot name   dump [regex] (what can be read on the screen, and where)
 * T: "text"[n] | tip "tooltip" | field|box|ring "label"[n] (of the inspector: what is typed in, the whole value, where it comes from)
 *    card|more|eye "emitter" (its name, its plus, what turns it off) | row|plus|value "emitter/module"[n] | variable "name" | entry "name" (of the resources)
 *    tab "name" (of a view of the editor) | item|arrow "name" (a line of a tree, what folds it) | search (the field of what is open) | scene | canvas (a free place on it)
 * </pre>
 */
final class VfxArtist2 {
    private static final Pattern TARGET = Pattern.compile("(?:(search|scene|canvas)\\b|(?:([a-z]+) )?\"([^\"]*)\"(?:\\[(-?\\d+)])?)");
    private static final Pattern QUOTED = Pattern.compile("\"([^\"]*)\"");
    private static final List<String> IN_INSPECTOR = List.of("field", "box", "ring", "group");
    private static final Map<String, Integer> KEYS = Map.of("enter", GLFW.GLFW_KEY_ENTER, "esc", GLFW.GLFW_KEY_ESCAPE, "tab", GLFW.GLFW_KEY_TAB, "delete", GLFW.GLFW_KEY_DELETE);

    /** A gesture takes several frames. */
    private interface Part {
        /** @return whether it is over */
        boolean run(TestContext ctx, int frame);
    }

    private final Deque<Part> parts = new ArrayDeque<>();
    private final Deque<String> lines = new ArrayDeque<>();
    final StringBuilder said = new StringBuilder();
    private int clicks, drags, keys, letters, scrolls;
    private int frame;
    private long since;
    private String line = "";

    void add(String script) {
        script.lines().map(String::strip).filter(line -> !line.isEmpty() && !line.startsWith("#")).forEach(lines::add);
    }

    /** @return whether everything has been played */
    boolean play(TestContext ctx) {
        while (parts.isEmpty()) {
            if (lines.isEmpty()) return true;
            line = lines.poll();
            try {
                begin(line);
            } catch (RuntimeException e) {
                failed(ctx, e);
            }
        }
        try {
            if (frame == 0) since = System.nanoTime();
            if (parts.peek().run(ctx, frame++)) {
                parts.poll();
                frame = 0;
            }
        } catch (RuntimeException e) {
            failed(ctx, e);
            frame = 0;
        }
        return false;
    }

    private void failed(TestContext ctx, RuntimeException e) {
        // what comes after it would only go wrong as well
        parts.clear();
        lines.clear();
        said.append("FAILED ").append(line).append(": ").append(e).append('\n');
        ctx.check(line, false, "done", String.valueOf(e));
        ctx.screenshot("failed");
    }

    private boolean waited(double seconds) {
        return System.nanoTime() - since > seconds * 1e9;
    }

    /** What {@code gesture} takes comes right after the part that is running. */
    private void next(Runnable gesture) {
        var rest = new ArrayList<>(parts);
        parts.clear();
        parts.add(rest.removeFirst());
        gesture.run();
        parts.addAll(rest);
    }

    private void once(Consumer<TestContext> action) {
        parts.add((ctx, frame) -> {
            action.accept(ctx);
            return true;
        });
    }

    /** At 60 a second: a faster client would click before the next tick has shown what the last click did. */
    private void frames(int count) {
        parts.add((ctx, frame) -> frame >= count && waited(count / 60.0));
    }

    private void begin(String line) {
        int space = line.indexOf(' ');
        var verb = space < 0 ? line : line.substring(0, space);
        var rest = space < 0 ? "" : line.substring(space + 1).strip();
        switch (verb) {
            case "click" -> click(rest, 0, 1);
            case "rclick" -> click(rest, 1, 1);
            case "dclick" -> click(rest, 0, 2);
            case "scroll" -> {
                int last = rest.lastIndexOf(' ');
                float amount = Float.parseFloat(rest.substring(last + 1));
                once(ctx -> move(ctx, at(ctx, rest.substring(0, last))));
                for (int i = 0; i < Math.abs(amount); i++) {
                    once(ctx -> ctx.input().scroll(ctx.input().cursorX(), ctx.input().cursorY(), Math.signum(amount)));
                    frames(1);
                }
                scrolls++;
            }
            case "type" -> type(rest);
            case "key" -> key(rest);
            case "set" -> {
                var target = target(rest);
                boolean onCard = target.startsWith("value");
                click(target, 0, 1);
                if (onCard) frames(6);
                else key("ctrl+a");
                var text = rest.substring(target.length()).strip();
                if (onCard) {
                    var numbers = text.split(" ");
                    type(numbers[0]);
                    for (int i = 1; i < numbers.length; i++) {
                        key("tab");
                        type(numbers[i]);
                    }
                } else {
                    type(text);
                }
                key("enter");
                // folded again, or else the card gets longer and longer
                if (onCard) click(target, 0, 1);
            }
            case "menu" -> {
                var ends = rest.split("-> ");
                if (!ends[0].isEmpty()) click(ends[0].strip(), 0, 1);
                menu(ends[1].split(" > "));
            }
            case "open", "fold" -> fold(rest, verb.equals("fold"));
            case "enlarge" -> enlarge(quoted(rest).getFirst());
            case "look" -> look(quoted(rest).getFirst());
            case "add" -> {
                var target = target(rest);
                click("plus " + target, 0, 1);
                choose(rest.substring(target.length()).strip());
            }
            case "choose" -> choose(rest);
            case "emitter" -> {
                click("\"+ Emitter\"", 0, 1);
                choose(rest);
            }
            case "pick" -> pick(target(rest), quoted(rest).get(1));
            case "curve" -> curve(rest);
            case "color" -> {
                var target = target(rest);
                var values = rest.substring(target.length()).strip().split("\\s+");
                click("box " + target, 0, 1);
                await("field \"r\"");
                for (int i = 0; i < values.length; i++) begin("set field \"" + List.of("r", "g", "b", "HDR").get(i) + "\" " + values[i]);
                key("esc");
                frames(6);
            }
            case "wait" -> parts.add((ctx, frame) -> waited(Integer.parseInt(rest) / 20.0));
            case "shot" -> {
                once(ctx -> ctx.screenshot(rest));
                frames(2);
            }
            case "dump" -> once(ctx -> dump(ctx, rest));
            case "if", "unless" -> {
                var target = target(rest);
                once(ctx -> {
                    if (isThere(ctx, target) == verb.equals("if")) next(() -> begin(rest.substring(target.length()).strip()));
                });
            }
            case "await" -> await(rest);
            default -> throw new IllegalArgumentException("what is " + verb);
        }
    }

    private static String target(String text) {
        var match = TARGET.matcher(text);
        if (!match.lookingAt()) throw new IllegalArgumentException("no target: " + text);
        return match.group();
    }

    private static List<String> quoted(String text) {
        return QUOTED.matcher(text).results().map(found -> found.group(1)).toList();
    }

    // ---- hands -------------------------------------------------------------------------------

    private void click(String target, int button, int times) {
        reach(target);
        once(ctx -> move(ctx, at(ctx, target)));
        frames(2);
        // what has just been unfolded still moves
        parts.add((ctx, frame) -> {
            var at = at(ctx, target);
            boolean still = Math.abs(at[0] - ctx.input().cursorX()) + Math.abs(at[1] - ctx.input().cursorY()) < 1;
            move(ctx, at);
            return still || waited(2);
        });
        press(button, times);
        frames(4);
    }

    /** Where the mouse is. */
    private void press(int button, int times) {
        for (int i = 0; i < times; i++) {
            once(ctx -> ctx.input().mouseDown(ctx.input().cursorX(), ctx.input().cursorY(), button));
            once(ctx -> ctx.input().mouseUp(ctx.input().cursorX(), ctx.input().cursorY(), button));
        }
        clicks += times;
    }

    private void pull(float[] from, float[] to, int button) {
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

    /** Turns the wheel over a list, or moves the canvas, until it is in sight. What is nowhere at all is left to fail later. */
    private void reach(String target) {
        if (target.equals("canvas")) return;
        parts.add((ctx, frame) -> {
            if (frame % 4 != 0) return false;
            List<UIElement> found;
            try {
                found = find(ctx, target, false);
            } catch (IllegalStateException e) {
                return true;
            }
            var one = found.isEmpty() ? null : one(found, target);
            if (one == null || isSeen(ctx, one) || waited(8)) return true;
            var middle = ElementBounds.of(one);
            var list = one.getFirstAncestorOfType(ScrollerView.class);
            if (list != null) {
                var port = ElementBounds.of(list.viewPort);
                boolean before = list.getScrollerViewStyle().mode() == ScrollerMode.HORIZONTAL ? middle.centerX() < port.centerX() : middle.centerY() < port.centerY();
                // over a number the wheel would turn that; there are none this far left
                ctx.input().scroll(port.x() + 3, port.centerY(), before ? 1 : -1);
                scrolls++;
                return false;
            }
            if (one.getFirstAncestorOfType(GraphView.class) == null) return true;
            var by = new float[]{Math.clamp(ElementBounds.of(canvas(ctx)).centerX() * 0.7f - middle.centerX(), -200, 200),
                    Math.clamp(ElementBounds.of(canvas(ctx)).centerY() - middle.centerY(), -200, 200)};
            var from = free(ctx);
            next(() -> {
                once(at -> move(at, from));
                once(at -> at.input().mouseDown(from[0], from[1], 2));
                pull(from, new float[]{from[0] + by[0], from[1] + by[1]}, 2);
                reach(target);
            });
            return true;
        });
    }

    private void menu(String... path) {
        for (var entry : path) {
            await("entry of a menu", ctx -> entry(ctx, entry.strip()) != null);
            once(ctx -> move(ctx, middle(entry(ctx, entry.strip()))));
            frames(3);
        }
        press(0, 1);
        frames(6);
    }

    private static UIElement entry(TestContext ctx, String text) {
        return texts(ctx, text).filter(element -> element.getFirstAncestorOfType(Menu.class) != null && isSeen(ctx, element)).reduce((first, second) -> second).orElse(null);
    }

    private void choose(String words) {
        await("search");
        // the keyboard is with the search already
        type(words);
        frames(8);
        key("enter");
        parts.add((ctx, frame) -> !isThere(ctx, "search") || waited(3));
        frames(12);
    }

    private void fold(String line, boolean folded) {
        var title = quoted(line).getFirst();
        var group = "group \"" + title + "\"";
        once(ctx -> {
            var panel = panel(ctx, title);
            if (panel == null) {
                next(() -> {
                    reach(group);
                    once(at -> {
                        var found = (ConfiguratorGroup) one(find(at, group, true), group);
                        if (found.isCollapse() != folded) next(() -> click(found.label));
                    });
                });
            } else if (panel.isCollapsed() != folded) {
                next(() -> click(panel.collapseToggle));
            }
        });
        frames(8);
    }

    private void enlarge(String title) {
        float[] from = new float[2], to = new float[2];
        once(ctx -> {
            see(ctx);
            ElementBounds panel = ElementBounds.of(panel(ctx, title)), room = ElementBounds.of(canvas(ctx));
            set(to, new float[]{room.x() + room.width() * 0.3f, room.y() + room.height() * 0.1f});
            move(ctx, set(from, new float[]{panel.x() + 1, panel.y() + 1}));
        });
        frames(2);
        once(ctx -> ctx.input().mouseDown(from[0], from[1], 0));
        pull(from, to, 0);
    }

    private void click(UIElement element) {
        once(ctx -> move(ctx, middle(element)));
        frames(2);
        press(0, 1);
    }

    /** Whoever cannot see a card goes away from the canvas until it is there. */
    private void look(String emitter) {
        var target = "card \"" + emitter + "\"";
        parts.add((ctx, frame) -> {
            if (isThere(ctx, target) || waited(5)) return true;
            if (frame % 4 == 0) {
                var free = free(ctx);
                ctx.input().scroll(free[0], free[1], -1);
            }
            return false;
        });
        once(ctx -> move(ctx, at(ctx, target)));
        frames(2);
        press(0, 1);
        frames(4);
        key("f");
        frames(10);
    }

    private void curve(String line) {
        var target = target(line);
        var what = line.substring(target.length()).strip();
        click("box " + target, 0, 1);
        await("tip \"Where the selected key is\"");
        if (what.matches("[A-Za-z].*")) {
            begin("menu tip \"Replace the curve\" -> " + what);
        } else {
            for (var each : what.split("\\s+")) {
                once(ctx -> {
                    var canvas = (CurveCanvas) ctx.query().type(CurveCanvas.class).visible().list().getLast().element();
                    var at = canvas.toScreen(Float.parseFloat(each.split(":")[0]), 0.5f);
                    move(ctx, new float[]{at.x, at.y});
                });
                frames(2);
                press(0, 2);
                frames(6);
                begin("set tip \"Where the selected key is\" " + each.split(":")[0]);
                begin("set tip \"The value of the selected keys\" " + each.split(":")[1]);
            }
        }
        frames(4);
        key("esc");
        frames(6);
    }

    private void pick(String row, String choice) {
        click("box " + row, 0, 1);
        frames(4);
        parts.add((ctx, frame) -> {
            var list = ctx.query().withClass("__selector_dialog__").visible().list().stream().map(ElementRef::element).reduce((first, second) -> second).orElse(null);
            if (list == null || waited(6)) throw new IllegalStateException("no choice " + choice);
            var found = texts(ctx, choice).filter(list::isAncestorOf).findFirst().orElse(null);
            if (found != null && isSeen(ctx, found)) {
                move(ctx, middle(found));
                return true;
            }
            var at = ElementBounds.of(list);
            if (frame % 4 == 0) ctx.input().scroll(at.centerX(), at.centerY(), -1);
            return false;
        });
        frames(2);
        press(0, 1);
        frames(6);
    }

    private void type(String text) {
        for (char c : text.toCharArray()) once(ctx -> ctx.input().charTyped(c, 0));
        frames(3);
        letters += text.length();
    }

    private void key(String chord) {
        var names = Arrays.asList(chord.toLowerCase(Locale.ROOT).split("\\+"));
        boolean ctrl = names.contains("ctrl"), shift = names.contains("shift");
        int modifiers = (ctrl ? GLFW.GLFW_MOD_CONTROL : 0) | (shift ? GLFW.GLFW_MOD_SHIFT : 0);
        int code = KEYS.getOrDefault(names.getLast(), (int) Character.toUpperCase(names.getLast().charAt(0)));
        var held = new ArrayList<Integer>();
        if (ctrl) held.add(GLFW.GLFW_KEY_LEFT_CONTROL);
        if (shift) held.add(GLFW.GLFW_KEY_LEFT_SHIFT);
        for (int each : held) once(ctx -> ctx.input().keyDown(each, 0));
        once(ctx -> ctx.input().keyDown(code, modifiers));
        once(ctx -> ctx.input().keyUp(code, modifiers));
        for (int each : held) once(ctx -> ctx.input().keyUp(each, 0));
        frames(4);
        keys++;
    }

    private void await(String target) {
        await(target, ctx -> isThere(ctx, target));
    }

    private void await(String what, Predicate<TestContext> there) {
        parts.add((ctx, frame) -> {
            if (there.test(ctx)) return true;
            if (waited(12)) throw new IllegalStateException("waited in vain for " + what);
            return false;
        });
    }

    private static void move(TestContext ctx, float[] at) {
        ctx.input().moveTo(at[0], at[1]);
    }

    private static float[] set(float[] array, float[] values) {
        System.arraycopy(values, 0, array, 0, 2);
        return array;
    }

    // ---- eyes --------------------------------------------------------------------------------

    private static boolean isThere(TestContext ctx, String target) {
        try {
            at(ctx, target);
            return true;
        } catch (IllegalStateException e) {
            return false;
        }
    }

    private static float[] at(TestContext ctx, String target) {
        if (target.equals("canvas")) return free(ctx);
        return middle(one(find(ctx, target, true), target));
    }

    private static float[] middle(UIElement element) {
        var at = ElementBounds.of(element);
        return new float[]{at.centerX(), at.centerY()};
    }

    /** Of several the first of the inspector, or else the last, which is the topmost of what lies over each other. */
    private static UIElement one(List<UIElement> found, String target) {
        var match = TARGET.matcher(target);
        int index = !match.matches() ? 0 : match.group(4) != null ? Integer.parseInt(match.group(4)) : IN_INSPECTOR.contains(String.valueOf(match.group(2))) ? 0 : found.size() - 1;
        if (index < 0 || index >= found.size()) throw new IllegalStateException("nothing on the screen is " + target);
        return found.get(index);
    }

    /** @param seen whether only what is in sight counts, or also what can be scrolled to */
    private static List<UIElement> find(TestContext ctx, String target, boolean seen) {
        var match = TARGET.matcher(target);
        if (!match.matches()) throw new IllegalArgumentException("what is " + target);
        var kind = match.group(1) == null ? match.group(2) == null ? "" : match.group(2) : match.group(1);
        var text = match.group(3);
        int slash = text == null ? -1 : text.indexOf('/');
        Stream<UIElement> found = switch (kind) {
            case "" -> texts(ctx, text);
            case "tip" -> all(ctx.query().where(element -> element.getStyle().tooltips().asList().stream().anyMatch(line -> line.getString().startsWith(text))));
            case "field" -> {
                var rows = rows(ctx, text).filter(row -> !seen || isSeen(ctx, row.label)).toList();
                yield rows.isEmpty() ? Stream.of() : all(ctx.query().type(TextField.class).where(rows.getFirst()::isAncestorOf));
            }
            // the value of some rows is one without a name in a group
            case "box" -> rows(ctx, text).map(row -> row instanceof ConfiguratorGroup group && !group.getConfigurators().isEmpty() ? group.getConfigurators().getFirst() : row)
                    .map(row -> row.inlineContainer.selfAndAllChildren().filter(Toggle.class::isInstance).findFirst().map(toggle -> (UIElement) ((Toggle) toggle).toggleButton).orElse(row.inlineContainer));
            case "ring" -> rows(ctx, text).map(row -> VfxEditing.inside(row.lineContainer, VfxEditing.SOURCE)).filter(Objects::nonNull);
            case "group" -> rows(ctx, text).filter(ConfiguratorGroup.class::isInstance).map(row -> row);
            case "card" -> Stream.of(VfxEditing.inside(card(ctx, text), VfxEditing.NAME));
            case "more" -> buttons(card(ctx, text)).limit(1);
            case "eye" -> Stream.of(VfxEditing.inside(card(ctx, text), VfxEditing.EYE));
            case "row" -> modules(ctx, text.substring(0, slash), text.substring(slash + 1)).map(line -> VfxEditing.inside(line, VfxEditing.NAME));
            case "plus" -> modules(ctx, text.substring(0, slash), text.substring(slash + 1)).map(line -> buttons(line).reduce((first, second) -> second).orElseThrow());
            case "value" -> modules(ctx, text.substring(0, slash), text.substring(slash + 1)).map(line -> VfxEditing.inside(line, VfxEditing.VALUE));
            case "variable" -> texts(ctx, text).filter(element -> element.getFirstAncestorOfType(Blackboard.class) != null);
            // with a number behind it if the name was taken, and a star while it is not saved
            case "tab" -> all(ctx.query().where(element -> element instanceof TextElement title && title.getText().getString().strip().startsWith(text) && element.getFirstAncestorOfType(Tab.class) != null));
            case "entry" -> texts(ctx, text).filter(element -> element.hasClass("__resource-cell_label__"));
            case "item" -> texts(ctx, text).filter(element -> element.getFirstAncestorOfType(TreeList.class) != null);
            case "arrow" -> texts(ctx, text).map(VfxArtist2::arrow).filter(Objects::nonNull);
            case "search" -> {
                var library = all(ctx.query().type(ItemLibraryPanel.class)).toList();
                yield library.isEmpty() ? all(ctx.query().withClass("__resource-toolbar_search-field__")) : Stream.of(((ItemLibraryPanel<?>) library.getLast()).searchField);
            }
            case "scene" -> {
                var preview = all(ctx.query().type(VFXPreviewTool.class)).findFirst().orElse(null);
                yield all(ctx.query().type(Scene.class).where(scene -> preview == null || preview.isAncestorOf(scene)));
            }
            default -> throw new IllegalArgumentException("what is " + kind);
        };
        return found.filter(element -> !seen || isSeen(ctx, element)).toList();
    }

    private static Stream<UIElement> all(ElementQuery query) {
        return query.visible().list().stream().map(ElementRef::element);
    }

    private static Stream<UIElement> texts(TestContext ctx, String text) {
        return ctx.query().where(element -> element instanceof TextElement || element instanceof TextField).visible().list().stream()
                .filter(found -> found.text() != null && found.text().strip().equals(text)).map(ElementRef::element);
    }

    /** The lines of the inspector, and not those a card shows of the same setting. */
    private static Stream<Configurator> rows(TestContext ctx, String label) {
        return all(ctx.query().type(Configurator.class)).map(Configurator.class::cast)
                .filter(row -> !isOnCard(row)).filter(row -> {
                    // one that is computed has its source after its name
                    var name = row.label.getText().getString().strip();
                    return name.equals(label) || name.startsWith(label + "  ");
                });
    }

    private static boolean isOnCard(UIElement element) {
        return element.getStructurePath().stream().anyMatch(each -> each.hasClass("__vfx-editor_card__"));
    }

    private static UIElement arrow(UIElement text) {
        for (var each = text; each.getParent() != null; each = each.getParent()) {
            var line = each.getParent();
            if (line.getParent() instanceof TreeList) return line.getChildren().get(line.getChildren().indexOf(each) - 1);
        }
        return null;
    }

    private static GraphPanel panel(TestContext ctx, String title) {
        return all(ctx.query().type(GraphPanel.class)).map(GraphPanel.class::cast).filter(panel -> panel.title.getText().getString().equals(title)).findFirst().orElse(null);
    }

    private static UIElement canvas(TestContext ctx) {
        return VfxEditing.view(ctx).graphView;
    }

    /** Somewhere on the canvas without a card or a panel. */
    private static float[] free(TestContext ctx) {
        see(ctx);
        var canvas = canvas(ctx);
        var room = ElementBounds.of(canvas);
        for (int i = 1; i < 400; i++) {
            // all over it, and not along lines that a panel could cover
            float x = room.x() + room.width() * (i * 0.618034f % 1), y = room.y() + room.height() * (i * 0.754878f % 1);
            boolean free = true;
            for (var by : new int[][]{{0, 0}, {-8, 0}, {8, 0}, {0, -8}, {0, 8}}) free &= isBare(ctx, x + by[0], y + by[1]);
            if (free) return new float[]{x, y};
        }
        throw new IllegalStateException("no free place on the canvas");
    }

    private static boolean isBare(TestContext ctx, float x, float y) {
        var hit = ctx.requireUI().hitTestAtScreen(x, y);
        return hit != null && hit.getStructurePath().contains(canvas(ctx)) && !isOnCard(hit);
    }

    static void see(TestContext ctx) {
        var views = all(ctx.query().type(GraphEditorView.class)).toList();
        if (views.isEmpty()) throw new IllegalStateException("no graph is open");
        ctx.put("view", views.getLast());
    }

    private static UIElement card(TestContext ctx, String emitter) {
        see(ctx);
        var found = VfxEditing.emitter(ctx, emitter);
        // without a name of its own it is called after its number
        if (found == null && emitter.matches("Emitter \\d+")) found = VfxEditing.emitters(ctx).get(Integer.parseInt(emitter.substring(8)) - 1);
        var card = found == null ? null : VfxEditing.view(ctx).getModelElement(found.initialize());
        if (card == null) throw new IllegalStateException("no emitter " + emitter + " but " + VfxEditing.emitters(ctx).stream().map(each -> each.name()).toList());
        return card;
    }

    /** The lines of a section or a module of an emitter. */
    private static Stream<UIElement> modules(TestContext ctx, String emitter, String name) {
        var card = card(ctx, emitter);
        return all(ctx.query().where(element -> (element.hasClass("__vfx-editor_section__") || element.hasClass("__vfx-editor_module__")) && card.isAncestorOf(element)))
                .filter(line -> VfxEditing.inside(line, VfxEditing.NAME) instanceof TextElement title && title.getText().getString().strip().equals(name));
    }

    private static Stream<UIElement> buttons(UIElement around) {
        return around.selfAndAllChildren().filter(element -> element.hasClass(VfxEditing.BUTTON) && !element.hasClass(VfxEditing.EYE));
    }

    /** What the card says how many particles there are. */
    private static int alive(TestContext ctx, String emitter) {
        return card(ctx, emitter).selfAndAllChildren().filter(TextElement.class::isInstance).map(text -> ((TextElement) text).getText().getString())
                .filter(text -> text.matches("\\d+ / \\d+.*")).map(text -> Integer.parseInt(text.substring(0, text.indexOf(' ')))).findFirst().orElse(0);
    }

    /** Whether the middle of it is not under something else or scrolled away. */
    private static boolean isSeen(TestContext ctx, UIElement element) {
        var at = ElementBounds.of(element);
        var window = ctx.mc().getWindow();
        if (at.isEmpty() || !at.isCenterOnScreen(window.getGuiScaledWidth(), window.getGuiScaledHeight())) return false;
        for (var each = element.getParent(); each != null; each = each.getParent()) {
            var port = each instanceof ScrollerView list ? ElementBounds.of(list.viewPort) : each instanceof GraphView ? ElementBounds.of(each) : null;
            if (port != null && (at.centerX() < port.x() || at.centerX() > port.right() || at.centerY() < port.y() + 2 || at.centerY() > port.bottom() - 2)) return false;
        }
        var hit = ctx.requireUI().hitTestAtScreen(at.centerX(), at.centerY());
        return hit != null && (hit == element || hit.getStructurePath().contains(element) || element.getStructurePath().contains(hit));
    }

    private void dump(TestContext ctx, String filter) {
        var wanted = Pattern.compile(filter.isEmpty() ? "." : filter, Pattern.CASE_INSENSITIVE);
        for (var found : ctx.query().visible().where(element -> element instanceof TextElement || element instanceof TextField).list()) {
            var text = found.text();
            if (text == null || text.isBlank() || !wanted.matcher(text).find() || !isSeen(ctx, found.element())) continue;
            var at = found.bounds();
            said.append("%4.0f,%-4.0f %s%s%n".formatted(at.centerX(), at.centerY(), found.element() instanceof TextField ? "[field] " : "", text.replace("\n", " / ")));
        }
    }

    String effort() {
        return "clicks %d drags %d keys %d letters %d scrolls %d".formatted(clicks, drags, keys, letters, scrolls);
    }

    // ---- scenarios ---------------------------------------------------------------------------

    private static final String OPEN = """
            menu "File" -> New > FX Project
            await item "root"
            wait 6
            rclick item "root"
            menu -> New > VFX Graph (GPU)
            wait 6
            unless "vfx_emitter" click arrow "root"
            click item "vfx_emitter"
            await box "VFX Graph"
            menu tip "Begins a graph of its own" -> New Graph…
            await "Name of the Graph"
            wait 3
            key ctrl+a
            type NAME
            key enter
            await "+ Emitter"
            if "FX Hierarchy" dclick tab "NAME"
            await card "Emitter 1"
            shot opened
            click card "Emitter 1"
            key delete
            """;

    /** What the command of the mod does. */
    static void editor(ScenarioBuilder s) {
        s.step("nobody was here before", ctx -> {
            GraphViewPreferences.put(VFXGraph.class, GraphViewPreferences.Entry.DEFAULTS);
            ctx.put("library", library(ctx));
        });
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

    private static Set<Path> library(TestContext ctx) {
        var folder = ctx.mc().gameDirectory.toPath().resolve("ldlib2/assets/ldlib2/resources/global");
        if (!Files.isDirectory(folder)) return Set.of();
        try (var files = Files.list(folder)) {
            return files.collect(Collectors.toSet());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Leaves the library as it was: the folder is that of whoever runs this. */
    static void close(ScenarioBuilder s) {
        s.step("everything is done", ctx -> {}).teardown("close it", ctx -> {
            ctx.mc().setScreen(null);
            GraphViewPreferences.put(VFXGraph.class, GraphViewPreferences.Entry.DEFAULTS);
        }).teardown("take the new graphs away", ctx -> {
            var before = ctx.<Set<Path>>get("library");
            if (before == null) return;
            library(ctx).stream().filter(file -> !before.contains(file) && file.toString().endsWith(".vfx_graph.nbt")).forEach(file -> file.toFile().delete());
        });
    }

    static void make(ScenarioBuilder s, String graph, String script) {
        editor(s);
        play(s, "a new graph", OPEN.replace("NAME", graph));
        play(s, graph, script);
    }

    /** Every one of {@code emitters} and no other, with so many particles at a time at least. */
    static void came(ScenarioBuilder s, String graph, Map<String, Integer> emitters) {
        s.step("what " + graph + " is made of", ctx -> {
            see(ctx);
            VfxEditing.equal(ctx, "emitters", new TreeSet<>(emitters.keySet()), VfxEditing.emitters(ctx).stream().map(VFXOutline.Emitter::name).collect(Collectors.toCollection(TreeSet::new)));
        });
        lives(s, emitters);
    }

    static void lives(ScenarioBuilder s, Map<String, Integer> emitters) {
        s.step("so far there were none", ctx -> ctx.put("most", new HashMap<String, Integer>()));
        s.timeoutMs(30_000).waitUntil("particles of " + emitters, ctx -> {
            see(ctx);
            var most = ctx.<Map<String, Integer>>get("most");
            emitters.keySet().forEach(emitter -> most.merge(emitter, alive(ctx, emitter), Math::max));
            return emitters.entrySet().stream().allMatch(each -> most.get(each.getKey()) >= each.getValue());
        });
    }

    /** What an input of a module or a section is set to. */
    static void holds(TestContext ctx, String place, String input, Object expected) {
        int slash = place.indexOf('/');
        String emitter = place.substring(0, slash), name = place.substring(slash + 1);
        var line = modules(ctx, emitter, name).findFirst().orElse(null);
        ctx.require("there is " + place, line != null);
        same(ctx, place + " " + input, expected, VfxEditing.value((NodeModel) line.getFirstAncestorOfType(ModelElement.class).getModel(), input));
    }

    /** What a variable is as long as nobody chooses another value. */
    static void variable(TestContext ctx, String name, Object expected) {
        var variable = VfxEditing.graph(ctx).graphModel.getGraphVariableModels().stream().filter(each -> each.getName().equals(name)).findFirst().orElseThrow();
        same(ctx, name, expected, variable.getInitializationModel().getValue());
    }

    static void off(TestContext ctx, String emitter) {
        ctx.check(emitter + " is off", VfxEditing.emitter(ctx, emitter).initialize().getState() == ModelState.DISABLED);
    }

    static void same(TestContext ctx, String what, Object expected, Object actual) {
        if (expected instanceof HDRColor a && actual instanceof HDRColor b) ctx.check(what, a.toRawVector4f().distance(b.toRawVector4f()) < 0.01f, a, b);
        else VfxEditing.equal(ctx, what, expected, actual);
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
