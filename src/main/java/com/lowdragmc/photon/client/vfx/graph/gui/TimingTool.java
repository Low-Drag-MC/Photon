package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.texture.SDFRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollerMode;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.IGraphTool;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.photon.client.vfx.graph.Choices;
import com.lowdragmc.photon.client.vfx.graph.EmitterTiming;
import com.lowdragmc.photon.client.vfx.graph.EmitterTiming.Value;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.gui.EditorParts.Kind;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

/** When the emitters bring particles and how long those live: bars along the time of the preview, whose ends can be dragged. */
public class TimingTool extends UIElement implements IGraphTool {
    private static final float NAMES = 84, ROW = 11, HEAD = 10;
    /** What a number of seconds under the ruler needs. */
    private static final float APART = 32;
    private static final float[] STEPS = {0.05f, 0.1f, 0.25f, 0.5f, 1, 2, 5, 10, 20, 30, 60, 120, 300, 600};
    private static final int MOST_LOOPS = 32;
    private static final float LONGEST = 3600;

    private final VFXGraphView view;
    private final Label said = EditorParts.filling(Component.empty(), EditorParts.FAINT, Horizontal.LEFT);
    private final UIElement ruler = new UIElement();
    private final UIElement numbers = new UIElement();
    private final UIElement now = line();
    private final ScrollerView scroller = new ScrollerView();
    private final List<Row> rows = new ArrayList<>();
    private List<Object> shape = List.of();
    /** Seconds from the left end to the right one. */
    private float length = 1;
    private float ruled = -1;
    private boolean dragging;

    TimingTool(VFXGraphView view) {
        this.view = view;
        addClass("__vfx-timing__");
        Style.defaultPipeline(getLayout(), layout -> layout.widthPercent(100).heightPercent(100).flexDirection(FlexDirection.COLUMN).gapAll(1).paddingAll(2));
        Style.defaultPipeline(getStyle(), style -> style.background(new SDFRectTexture().setRadius(2).setColor(0xE6141519)));
        said.addClass("__vfx-timing_said__");
        Style.defaultPipeline(said.getTextStyle(), style -> style.fontSize(7));
        ruler.addClass("__vfx-timing_ruler__");
        Style.defaultPipeline(ruler.getLayout(), layout -> layout.heightPercent(100));
        Style.defaultPipeline(ruler.getStyle(), style -> style.backgroundTexture(new ColorRectTexture(0x30808080)).tooltips("photon.vfx.timing.ruler"));
        numbers.setAllowHitTest(false);
        Style.defaultPipeline(numbers.getLayout(), layout -> layout.widthPercent(100).heightPercent(100));
        ruler.addChildren(numbers, now);
        ruler.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button != 0) return;
            ruler.startDrag(null, null);
            seek(event);
        });
        ruler.addEventListener(UIEvents.DRAG_SOURCE_UPDATE, this::seek);
        var top = EditorParts.row(HEAD);
        Style.defaultPipeline(top.getLayout(), layout -> layout.flexShrink(0).gapAll(0));
        top.addChildren(names(said), ruler);
        scroller.scrollerStyle(style -> style.mode(ScrollerMode.VERTICAL));
        Style.defaultPipeline(scroller.getLayout(), layout -> layout.flex(1).widthPercent(100));
        scroller.viewPort.layout(layout -> layout.paddingAll(0)).style(style -> style.backgroundTexture(IGuiTexture.EMPTY));
        addChildren(top, scroller);
    }

    @Override
    public Component getTitle() {
        return Component.translatable("photon.vfx.timing");
    }

    private static UIElement names(Label label) {
        var column = new UIElement();
        Style.defaultPipeline(column.getLayout(), layout -> layout.width(NAMES).heightPercent(100).flexShrink(0).flexDirection(FlexDirection.ROW).paddingHorizontal(2));
        return column.addChild(label);
    }

    private static UIElement line() {
        var line = new UIElement().addClass("__vfx-timing_now__").setAllowHitTest(false);
        Style.defaultPipeline(line.getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE).top(0).width(1).heightPercent(100));
        Style.defaultPipeline(line.getStyle(), style -> style.backgroundTexture(new ColorRectTexture(0xFFE8E8E8)).zIndex(5));
        return line;
    }

    private static String write(float seconds) {
        return String.format(Locale.ROOT, "%.2f s", seconds);
    }

    private static MutableComponent called(String port) {
        return Component.empty().append(Choices.field(port));
    }

    // ---- what there is -----------------------------------------------------------------------

    @Override
    public void screenTick() {
        super.screenTick();
        if (isDisplayed() && view.vfx() != null) look();
    }

    private void look() {
        var shape = new ArrayList<>();
        var timings = new ArrayList<EmitterTiming>();
        var emitters = new ArrayList<Emitter>();
        for (var emitter : view.outline().emitters()) {
            for (var timing : EmitterTiming.of(emitter)) {
                timings.add(timing);
                emitters.add(emitter);
                var cause = timing.spawn() == null ? cause(emitter) : null;
                shape.add(List.of(emitter.initialize().getUid(), timing.spawn() == null ? "" : timing.spawn().getUid(), timing.bursts().size(), cause == null ? "" : cause));
            }
        }
        if (!shape.equals(this.shape)) {
            this.shape = shape;
            dragging = false;
            rows.clear();
            scroller.clearAllScrollViewChildren();
            for (int i = 0; i < emitters.size(); i++) {
                var row = new Row(emitters.get(i), timings.get(i));
                rows.add(row);
                scroller.addScrollViewChild(row);
            }
        }
        if (!dragging) {
            length = 1;
            for (var timing : timings) length = Math.max(length, Math.min(timing.shown() * 1.1f, LONGEST));
        }
        for (int i = 0; i < rows.size(); i++) rows.get(i).show(emitters.get(i), timings.get(i));
        rule();
        place(now, view.getPreviewTool().seconds());
        if (!dragging) said.setText(Component.empty());
    }

    private void place(UIElement line, float seconds) {
        boolean seen = seconds <= length;
        line.setVisible(seen);
        if (seen) Style.defaultPipeline(line.getLayout(), layout -> layout.leftPercent(seconds / length * 100));
    }

    private void rule() {
        float width = rows.isEmpty() ? 0 : rows.getFirst().lane.getSizeWidth();
        if (width <= 0) return;
        if (Math.abs(ruler.getSizeWidth() - width) > 0.5f) Style.defaultPipeline(ruler.getLayout(), layout -> layout.width(width));
        if (ruled == length + width * 1e4f) return;
        ruled = length + width * 1e4f;
        float step = STEPS[STEPS.length - 1];
        for (int i = STEPS.length - 1; i >= 0 && STEPS[i] / length * width >= APART; i--) step = STEPS[i];
        numbers.clearAllChildren();
        for (int i = 0; i * step < length; i++) {
            float at = i * step;
            var number = EditorParts.text(Component.literal(at == Math.rint(at) ? String.valueOf((int) at) : String.valueOf(Math.round(at * 100) / 100f)), EditorParts.FAINT);
            number.addClass("__vfx-timing_number__").setAllowHitTest(false);
            Style.defaultPipeline(number.getTextStyle(), style -> style.fontSize(6));
            Style.defaultPipeline(number.getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE).leftPercent(at / length * 100).paddingLeft(2));
            var tick = new UIElement().setAllowHitTest(false);
            Style.defaultPipeline(tick.getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE).leftPercent(at / length * 100).width(0.5f).heightPercent(100));
            Style.defaultPipeline(tick.getStyle(), style -> style.backgroundTexture(new ColorRectTexture(0x80808080)));
            numbers.addChildren(tick, number);
        }
    }

    private void seek(UIEvent event) {
        float x = ruler.worldToLocal(new Vector2f(event.x, event.y)).x - ruler.getPositionX();
        view.getPreviewTool().seek(Math.clamp(x / Math.max(ruler.getSizeWidth(), 1), 0, 1) * length);
        event.stopPropagation();
    }

    /** Where on the screen a part of a row is: {@code start}, {@code end}, {@code life}, {@code again} or {@code burst}. */
    @Nullable
    public Vector2f placeOf(UUID initialize, String part) {
        for (var row : rows) {
            if (!row.emitter.initialize().getUid().equals(initialize)) continue;
            var element = switch (part) {
                case "start" -> row.bar;
                case "end" -> row.end;
                case "life" -> row.lifeEnd;
                case "again" -> row.again.isEmpty() ? null : row.again.getFirst();
                default -> row.bursts.isEmpty() ? null : row.bursts.getFirst();
            };
            if (element == null || !element.isDisplayed()) return null;
            return element.localToWorld(new Vector2f(element.getPositionX() + element.getSizeWidth() / 2, element.getPositionY() + element.getSizeHeight() / 2));
        }
        return null;
    }

    /** Of a moment on the ruler. */
    public Vector2f placeOf(float seconds) {
        return ruler.localToWorld(new Vector2f(ruler.getPositionX() + seconds / length * ruler.getSizeWidth(), ruler.getPositionY() + ruler.getSizeHeight() / 2));
    }

    public float getLength() {
        return length;
    }

    /** What gives rise to the particles of one without a spawner. */
    @Nullable
    private Component cause(Emitter emitter) {
        if (emitter.isGrid()) return Component.translatable("photon.vfx.timing.always");
        for (var source : emitter.sources()) {
            if (VFXContext.of(source) instanceof EventContext event) return Component.translatable("photon.vfx.timing.on", event.name());
        }
        var in = emitter.initialize().getInputsById().get(VFXContext.FLOW_IN);
        if (in == null) return null;
        for (var port : in.getConnectedPorts()) {
            var by = port.getNodeModel() instanceof BlockNodeModel block ? view.emitterOf(block) : null;
            if (by != null) return Component.translatable("photon.vfx.timing.by", view.nameOf(by));
        }
        return null;
    }

    // ---- one emitter -------------------------------------------------------------------------

    private final class Row extends UIElement {
        private Emitter emitter;
        private final Label name;
        private final UIElement lane = new UIElement();
        private final UIElement life = part("life", 0x90C8D4E4, null, null);
        private final UIElement bar = part("bar", Kind.SPAWN.color, SpawnContext.DELAY_BEFORE, EmitterTiming::delay);
        private final UIElement end = part("end", 0xFFFFD2A8, SpawnContext.DURATION, EmitterTiming::duration);
        private final UIElement lifeEnd = part("life-end", 0xFFFFFFFF, "lifetime", EmitterTiming::life);
        private final List<UIElement> again = new ArrayList<>();
        private final List<UIElement> bursts = new ArrayList<>();
        private final UIElement now = line();
        private EmitterTiming timing;

        private Row(Emitter emitter, EmitterTiming timing) {
            this.emitter = emitter;
            this.timing = timing;
            addClass("__vfx-timing_row__");
            Style.defaultPipeline(getLayout(), layout -> layout.widthPercent(100).height(ROW).flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER));
            name = EditorParts.filling(view.nameOf(emitter), EditorParts.TEXT, Horizontal.LEFT);
            name.addClass("__vfx-timing_name__");
            Style.defaultPipeline(name.getTextStyle(), style -> style.fontSize(8));
            name.addEventListener(UIEvents.CLICK, event -> view.reveal(this.emitter.initialize()));
            lane.addClass("__vfx-timing_lane__");
            Style.defaultPipeline(lane.getLayout(), layout -> layout.flex(1).heightPercent(100));
            Style.defaultPipeline(lane.getStyle(), style -> style.backgroundTexture(new ColorRectTexture(0x18808080)).overflowVisible(false));
            for (int i = 0; i < timing.bursts().size(); i++) {
                int index = i;
                var burst = part("burst", 0xFFFFF0B0, "time", now -> now.bursts().get(index));
                Style.defaultPipeline(burst.getStyle(), style -> style.zIndex(3));
                bursts.add(burst);
            }
            // of what goes on for ever it is that of the first ones
            Style.defaultPipeline(life.getLayout(), layout -> layout.topPercent(66).heightPercent(22));
            Style.defaultPipeline(life.getStyle(), style -> style.zIndex(2));
            Style.defaultPipeline(lifeEnd.getLayout(), layout -> layout.topPercent(55).heightPercent(44));
            Style.defaultPipeline(lifeEnd.getStyle(), style -> style.zIndex(3));
            lane.addChildren(bar, end, life, lifeEnd);
            bursts.forEach(lane::addChild);
            lane.addChild(now);
            var cause = cause(emitter);
            if (timing.spawn() == null && cause != null) {
                var text = EditorParts.text(cause, EditorParts.FAINT);
                text.addClass("__vfx-timing_cause__").setAllowHitTest(false);
                Style.defaultPipeline(text.getTextStyle(), style -> style.fontSize(7));
                Style.defaultPipeline(text.getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(3));
                lane.addChild(text);
            }
            lane.addEventListener(UIEvents.CLICK, event -> {
                if (event.button == 1) menu(event);
            });
            addChildren(names(name), lane);
        }

        private void menu(UIEvent event) {
            if (view.isReadOnly() || timing.spawn() == null || !(VFXContext.of(timing.spawn()) instanceof SpawnContext spawner)) return;
            var spawn = timing.spawn();
            var menu = TreeBuilder.Menu.start();
            for (var choice : spawner.optionChoices(SpawnContext.RUNS)) {
                menu.leaf(choice.equals(timing.runs()) ? Icons.CHECK : IGuiTexture.EMPTY,
                        spawner.optionChoiceLabel(SpawnContext.RUNS, choice), () -> view.edit(() -> VFXGraph.setOption(spawn, SpawnContext.RUNS, choice)));
            }
            EditorParts.open(this, menu, event.x, event.y);
            event.stopPropagation();
        }

        // ---- its parts -----------------------------------------------------------------------

        /** @param value what dragging it changes; null when there is nothing to drag */
        private UIElement part(String type, int color, @Nullable String port, @Nullable Function<EmitterTiming, Value> value) {
            var part = new UIElement().addClass("__vfx-timing_" + type + "__");
            Style.defaultPipeline(part.getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE).topPercent(12).heightPercent(76));
            Style.defaultPipeline(part.getStyle(), style -> style.background(new SDFRectTexture().setRadius(1.5f).setColor(color)));
            if (port == null) {
                part.setAllowHitTest(false);
                return part;
            }
            var hold = new float[2];
            part.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button != 0) return;
                event.stopPropagation();
                var held = value.apply(timing);
                if (held.constant() == null || view.isReadOnly()) return;
                hold[0] = held.number();
                hold[1] = at(event);
                dragging = true;
                part.startDrag(null, null);
            });
            part.addEventListener(UIEvents.DRAG_SOURCE_UPDATE, event -> {
                event.stopPropagation();
                var held = value.apply(timing).constant();
                if (held == null) return;
                float step = event.isCtrlDown() ? 0.1f : 0.01f;
                float seconds = Math.max(0, Math.round((hold[0] + at(event) - hold[1]) / step) * step);
                seconds = Math.round(seconds * 100) / 100f;
                said.setText(called(port).append(" " + write(seconds)));
                if (((Number) held.getValue()).floatValue() == seconds) return;
                VFXGraph.setNumber(held, seconds);
                view.valuesChanged();
            });
            part.addEventListener(UIEvents.DRAG_END, event -> dragging = false);
            part.addEventListener(UIEvents.MOUSE_ENTER, event -> {
                var here = value.apply(timing);
                Style.defaultPipeline(part.getStyle(), style -> style.tooltips(called(port).append(" ")
                        .append(here.isComputed() ? Component.translatable("photon.vfx.timing.computed") : Component.literal(write(here.number())))));
            }, true);
            return part;
        }

        private float at(UIEvent event) {
            return (lane.worldToLocal(new Vector2f(event.x, event.y)).x - lane.getPositionX()) / Math.max(lane.getSizeWidth(), 1) * length;
        }

        private void show(Emitter emitter, EmitterTiming timing) {
            this.emitter = emitter;
            this.timing = timing;
            var title = view.nameOf(emitter);
            if (!title.equals(name.getText())) name.setText(title);
            EditorParts.setStyle(this, "__vfx-timing_selected__", view.isSelected(emitter.initialize()));
            Style.defaultPipeline(getStyle(), style -> style.backgroundTexture(view.isSelected(emitter.initialize()) ? new ColorRectTexture(0x404A90D9) : IGuiTexture.EMPTY));
            place(now, view.getPreviewTool().seconds());

            float start = timing.delay().or(0), cycle = timing.cycle(), lives = timing.lives();
            float runs = timing.isEndless() ? length : timing.duration().or(1);
            boolean on = timing.spawn() != null && (timing.steadily() || !timing.isEndless());
            float last = 0;
            for (var burst : timing.bursts()) last = Math.max(last, burst.or(0));
            float born = !timing.steadily() ? Math.min(last, runs) : timing.isEndless() ? 0 : runs;
            boolean any = timing.spawn() == null || timing.steadily() || !timing.bursts().isEmpty();
            stretch(bar, start, start + runs, on);
            stretch(life, start + born, start + born + lives, any && !emitter.isGrid());
            grip(end, start + runs, on && !timing.isEndless());
            grip(lifeEnd, start + born + lives, any && !emitter.isGrid());
            for (int i = 0; i < bursts.size(); i++) grip(bursts.get(i), start + timing.bursts().get(i).or(0), true);

            int shown = timing.spawn() == null || timing.isEndless() || cycle <= 0 ? 0 : (int) Math.min(Math.min(timing.times() - 1, MOST_LOOPS), length / cycle);
            while (again.size() < shown) {
                var one = part("again", Kind.SPAWN.color & 0xFFFFFF | 0x60000000, SpawnContext.DELAY_AFTER, EmitterTiming::gap);
                again.add(one);
                lane.addChildAt(one, 1);
            }
            for (int i = 0; i < again.size(); i++) {
                float from = start + (i + 1) * cycle;
                stretch(again.get(i), from, from + runs, i < shown);
            }
        }

        private void stretch(UIElement part, float from, float to, boolean shown) {
            part.setDisplay(shown);
            if (!shown) return;
            float until = Math.min(to, length * 1.01f);
            Style.defaultPipeline(part.getLayout(), layout -> layout.leftPercent(from / length * 100).widthPercent(Math.max(until - from, length / 200) / length * 100));
        }

        private void grip(UIElement part, float at, boolean shown) {
            part.setDisplay(shown && at <= length);
            if (shown) Style.defaultPipeline(part.getLayout(), layout -> layout.leftPercent(at / length * 100).width(3).marginLeft(-1.5f));
        }
    }
}
