package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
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
import com.lowdragmc.lowdraglib2.gui.ui.elements.Selector;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.IGraphTool;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttribute;
import com.lowdragmc.photon.client.vfx.attribute.VFXAttributes;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.AttributeOption;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXProbe;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import dev.vfyjxf.taffy.style.FlexDirection;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

/** What the particles of a playing effect carry: a row for each, a column for every number. */
public class ParticleTable extends UIElement implements IGraphTool {
    private static final String TEXT = "__vfx-table_text__";
    private static final int ROWS = 256;
    private static final float ROW = 9;
    private static final float PADDING = 3;
    private static final int LINE = 0x40808080;
    private static final int BROKEN = 0xFFFF5555;

    /** @param component below zero for the slot */
    private record Column(@Nullable VFXAttribute attribute, int component, float left, float width) {
        boolean isSame(@Nullable Column other) {
            return other != null && component == other.component && (attribute == null ? other.attribute == null
                    : other.attribute != null && attribute.name().equals(other.attribute.name()));
        }
    }

    private static final class Line {
        final VFXProbe.Row row;
        final Component[] texts;

        private Line(VFXProbe.Row row, int columns) {
            this.row = row;
            texts = new Component[columns];
        }
    }

    private final Supplier<VFXInstance> playing;
    private final Function<UUID, Component> names;
    private final Selector<UUID> systems = new Selector<>();
    private final Label count = EditorParts.filling(Component.empty(), EditorParts.TEXT, Horizontal.LEFT);
    private final Header header = new Header();
    private final ScrollerView scroller = new ScrollerView();
    private final Rows rows = new Rows();
    @Nullable
    private VFXProbe probe;
    /** The one whose systems can be chosen from. */
    @Nullable
    private VFXProgram program;
    @Nullable
    private UUID chosen;
    /** What was asked for last, which may not be in what plays. */
    @Nullable
    private UUID wanted;
    @Nullable
    private VFXProbe.Sample sample;
    private List<Column> columns = List.of();
    private List<Line> lines = List.of();
    @Nullable
    private Column sorted;
    private boolean descending;

    /**
     * @param playing null while nothing plays, which leaves what was seen last
     * @param names   of an emitter, by its Initialize
     */
    public ParticleTable(Supplier<VFXInstance> playing, Function<UUID, Component> names) {
        this.playing = playing;
        this.names = names;
        addClass("__vfx-table__");
        Style.defaultPipeline(getLayout(), layout -> layout.widthPercent(100).heightPercent(100).flexDirection(FlexDirection.COLUMN).gapAll(1).paddingAll(2));
        Style.defaultPipeline(getStyle(), style -> style.background(new SDFRectTexture().setRadius(2).setColor(0xE6141519)));

        systems.addClass("__vfx-table_systems__");
        systems.setCandidateUIProvider(id -> EditorParts.filling(id == null ? Component.literal("---") : names.apply(id), EditorParts.TEXT, Horizontal.LEFT)
                .layout(layout -> layout.height(10)));
        systems.setOnValueChanged(this::choose);
        Style.defaultPipeline(systems.getLayout(), layout -> layout.width(110).height(12));
        count.addClass(TEXT);
        Style.defaultPipeline(count.getStyle(), style -> style.tooltips("photon.vfx.table.count.tips"));
        var copy = EditorParts.button(Icons.COPY, EditorParts.BUTTON, "photon.vfx.table.copy", event -> Minecraft.getInstance().keyboardHandler.setClipboard(text()));
        var top = EditorParts.row(12);
        top.addChildren(systems, count, copy);

        scroller.scrollerStyle(style -> style.mode(ScrollerMode.BOTH));
        Style.defaultPipeline(scroller.getLayout(), layout -> layout.flex(1).widthPercent(100));
        scroller.viewPort.layout(layout -> layout.paddingAll(0)).style(style -> style.backgroundTexture(IGuiTexture.EMPTY));
        scroller.addScrollViewChild(rows);
        addChildren(top, header, scroller);
    }

    /** A table for a graph of the library, which names the emitters. */
    public static ParticleTable of(Supplier<VFXInstance> playing, Supplier<VFXGraph> graph) {
        return new ParticleTable(playing, id -> {
            var emitters = graph.get() == null ? List.<VFXOutline.Emitter>of() : VFXOutline.of(graph.get()).emitters();
            for (var emitter : emitters) {
                if (emitter.initialize().getUid().equals(id)) return EditorParts.nameOf(emitter, emitters.indexOf(emitter));
            }
            return Component.empty();
        });
    }

    @Override
    public Component getTitle() {
        return Component.translatable("photon.vfx.table");
    }

    @Nullable
    public VFXProbe.Sample sample() {
        return sample;
    }

    // ---- what is looked at -------------------------------------------------------------------

    /** @param system the emitter to show, by its Initialize; one that does not play yet is shown once it does */
    void choose(@Nullable UUID system) {
        if (system == null) return;
        wanted = system;
        if (system.equals(chosen) || program != null && program.systems().stream().noneMatch(one -> one.system().id().equals(system))) return;
        chosen = system;
        systems.setSelected(system, false);
        sample = null;
        lines = List.of();
        look();
    }

    @Override
    public void screenTick() {
        super.screenTick();
        if (isDisplayed()) look();
    }

    private void look() {
        var instance = playing.get();
        if (instance == null) return;
        if (instance.program() != program) {
            program = instance.program();
            var all = program.systems().stream().map(system -> system.system().id()).toList();
            if (all.contains(wanted)) chosen = wanted;
            else if (!all.contains(chosen)) chosen = all.isEmpty() ? null : all.getFirst();
            systems.setCandidates(all);
            systems.setSelected(chosen, false);
        }
        if (chosen == null) return;
        if (probe == null || probe.instance() != instance || !probe.system().system().id().equals(chosen)) {
            closeProbe();
            for (int i = 0; i < program.systems().size(); i++) {
                if (program.systems().get(i).system().id().equals(chosen)) probe = new VFXProbe(instance, i, ROWS, this::show);
            }
        }
        if (probe != null) probe.request();
    }

    private void show(VFXProbe.Sample sample) {
        boolean another = this.sample == null || this.sample.system() != sample.system();
        this.sample = sample;
        if (another) arrange(sample);
        var lines = new ArrayList<Line>();
        for (var row : sample.rows()) lines.add(new Line(row, columns.size()));
        this.lines = lines;
        sort();
        var system = sample.system().system();
        double kilobytes = system.capacity() * (system.layout().stride() + 3) * 4.0 / 1024;
        var text = Component.translatable("photon.vfx.table.count", sample.alive(), system.capacity(),
                kilobytes < 1000 ? "%.0f KB".formatted(kilobytes) : "%.1f MB".formatted(kilobytes / 1024));
        if (sample.rows().size() < sample.alive()) text.append(" · ").append(Component.translatable("photon.vfx.table.part", sample.rows().size()));
        count.setText(text);
        Style.importantPipeline(rows.getLayout(), layout -> layout.width(width()).height(Math.max(1, lines.size()) * ROW));
    }

    private void closeProbe() {
        if (probe != null) probe.close();
        probe = null;
    }

    @Override
    protected void onRemoved() {
        super.onRemoved();
        closeProbe();
    }

    // ---- columns -----------------------------------------------------------------------------

    private void arrange(VFXProbe.Sample sample) {
        var columns = new ArrayList<Column>();
        columns.add(new Column(null, -1, 0, 28));
        float left = 28;
        float size = header.scale();
        var attributes = new ArrayList<>(sample.layout().attributes());
        attributes.removeIf(VFXAttributes::isInternal);
        var known = List.copyOf(VFXAttributes.all());
        attributes.sort(Comparator.comparingInt(attribute -> known.contains(attribute) ? known.indexOf(attribute) : known.size()));
        for (var attribute : attributes) {
            float width = attribute.type() == GlslType.INT || attribute.type() == GlslType.BOOL ? 28 : 36;
            float missing = LDLibFonts.font().width(AttributeOption.nameOf(attribute)) * size + PADDING * 2 - width * attribute.words();
            for (int i = 0; i < attribute.words(); i++) {
                float own = i == 0 && missing > 0 ? width + missing : width;
                columns.add(new Column(attribute, i, left, own));
                left += own;
            }
        }
        this.columns = columns;
        if (sorted != null) sorted = columns.stream().filter(sorted::isSame).findFirst().orElse(null);
    }

    private float width() {
        return columns.isEmpty() ? 1 : columns.getLast().left + columns.getLast().width;
    }

    private static String partOf(Column column) {
        var attribute = column.attribute;
        if (attribute == null) return "#";
        if (attribute.words() == 1) return "";
        return String.valueOf((attribute == VFXAttributes.COLOR ? "rgba" : "xyzw").charAt(column.component));
    }

    private float number(Line line, Column column) {
        return column.attribute == null || sample == null ? line.row.slot() : line.row.number(sample.layout(), column.attribute, column.component);
    }

    private String write(Line line, Column column) {
        float number = number(line, column);
        if (column.attribute == null || column.attribute.type() == GlslType.INT) return String.valueOf((long) number);
        if (column.attribute.type() == GlslType.BOOL) return String.valueOf(number != 0);
        if (!Float.isFinite(number)) return String.valueOf(number);
        float size = Math.abs(number);
        return size != 0 && (size < 0.0005f || size >= 1e5f) ? String.format(Locale.ROOT, "%.1e", number) : String.format(Locale.ROOT, "%.3f", number);
    }

    /** On the screen, null when it is not in sight. */
    @Nullable
    public float[] headerOf(String attribute) {
        for (var column : columns) {
            if (column.attribute == null || !column.attribute.name().equals(attribute) || !header.isSeen(column)) continue;
            var at = header.localToWorld(new Vector2f(header.left() + column.left + column.width / 2, header.getPositionY() + ROW));
            return new float[]{at.x, at.y};
        }
        return null;
    }

    // ---- order -------------------------------------------------------------------------------

    private void sort(Column column) {
        if (!column.isSame(sorted)) {
            sorted = column;
            descending = false;
        } else if (!descending) {
            descending = true;
        } else {
            sorted = null;
        }
        sort();
    }

    private void sort() {
        var by = sorted;
        var order = Comparator.<Line>comparingInt(line -> line.row.slot());
        if (by != null) {
            Comparator<Line> own = (a, b) -> Float.compare(number(a, by), number(b, by));
            order = (descending ? own.reversed() : own).thenComparing(order);
        }
        var all = new ArrayList<>(lines);
        all.sort(order);
        lines = all;
    }

    /** What is shown, for a spreadsheet. */
    public String text() {
        var text = new StringBuilder(columns.stream().map(column -> column.attribute == null ? "#"
                : column.attribute.words() == 1 ? column.attribute.name() : column.attribute.name() + "." + partOf(column)).collect(Collectors.joining("\t")));
        for (var line : lines) text.append('\n').append(columns.stream().map(column -> write(line, column)).collect(Collectors.joining("\t")));
        return text.toString();
    }

    // ---- drawing -----------------------------------------------------------------------------

    /** Text that is no element of its own: there are thousands of these numbers. */
    private abstract class Cells extends TextElement {
        private Cells() {
            addClass(TEXT);
            Style.defaultPipeline(getTextStyle(), style -> style.textColor(EditorParts.TEXT).fontSize(7).textShadow(false));
        }

        @Override
        public void recompute() {
            // its text is empty and says nothing about its size
        }

        float scale() {
            return getTextStyle().fontSize() / getFont().lineHeight;
        }

        /** Where the first column begins. */
        float left() {
            return rows.getPositionX();
        }

        boolean isSeen(Column column) {
            float from = left() + column.left - scroller.viewPort.getContentX();
            return from + column.width > 0 && from < scroller.viewPort.getContentWidth();
        }

        void write(GUIContext context, Component text, float x, float y, int color) {
            context.pose.pushPose();
            context.pose.translate(x, y + (ROW - getTextStyle().fontSize()) / 2, 0);
            context.pose.scale(scale(), scale(), 1);
            LDLibFonts.drawText(context.graphics, getFont(), text, 0, 0, color, getTextStyle().textShadow());
            context.pose.popPose();
        }

        void fill(GUIContext context, int color, float x, float y, float width, float height) {
            context.drawTexture(new ColorRectTexture(color), x, y, width, height);
        }

        @Nullable
        Column columnAt(UIEvent event) {
            float x = worldToLocal(new Vector2f(event.x, event.y)).x - left();
            return columns.stream().filter(column -> x >= column.left && x < column.left + column.width).findFirst().orElse(null);
        }
    }

    private final class Header extends Cells {
        private Header() {
            addClass("__vfx-table_header__");
            Style.defaultPipeline(getLayout(), layout -> layout.widthPercent(100).height(ROW * 2));
            Style.defaultPipeline(getStyle(), style -> style.overflowVisible(false).backgroundTexture(new ColorRectTexture(0x30808080)));
            addEventListener(UIEvents.CLICK, event -> {
                var column = event.button == 0 ? columnAt(event) : null;
                if (column != null) sort(column);
            });
        }

        @Override
        public void drawBackgroundAdditional(GUIContext context) {
            context.graphics.drawManaged(() -> {
                int color = getTextStyle().textColor();
                for (var column : columns) {
                    float x = left() + column.left;
                    if (column.component == 0) {
                        write(context, AttributeOption.nameOf(column.attribute), x + PADDING, getPositionY(), color);
                        fill(context, LINE, x, getPositionY(), 0.5f, getSizeHeight());
                    }
                    var part = Component.literal((!column.isSame(sorted) ? "" : descending ? "▼ " : "▲ ") + partOf(column));
                    write(context, part, x + column.width - PADDING - getFont().width(part) * scale(), getPositionY() + ROW, color);
                }
            });
        }
    }

    private final class Rows extends Cells {
        private Rows() {
            addClass("__vfx-table_rows__");
        }

        @Override
        public void drawBackgroundAdditional(GUIContext context) {
            if (sample == null) return;
            var port = scroller.viewPort;
            int first = Math.max(0, (int) ((port.getContentY() - getPositionY()) / ROW));
            int end = Math.min(lines.size(), (int) Math.ceil((port.getContentY() + port.getContentHeight() - getPositionY()) / ROW));
            int hovered = isSelfOrChildHover() ? (int) Math.floor((context.localMouseY - getPositionY()) / ROW) : -1;
            var seen = columns.stream().filter(this::isSeen).toList();
            context.graphics.drawManaged(() -> {
                int color = getTextStyle().textColor();
                for (int i = first; i < end; i++) {
                    float y = getPositionY() + i * ROW;
                    if (i == hovered || i % 2 == 1) fill(context, i == hovered ? 0x40808080 : 0x14808080, left(), y, getSizeWidth(), ROW);
                    for (var column : seen) draw(context, lines.get(i), column, left() + column.left, y, color);
                }
                for (var column : seen) {
                    if (column.component == 0) fill(context, LINE, left() + column.left, getPositionY() + first * ROW, 0.5f, (end - first) * ROW);
                }
            });
        }

        private void draw(GUIContext context, Line line, Column column, float x, float y, int color) {
            int index = columns.indexOf(column);
            if (line.texts[index] == null) line.texts[index] = Component.literal(ParticleTable.this.write(line, column));
            var text = line.texts[index];
            if (column.attribute == VFXAttributes.COLOR && column.component == 0) {
                fill(context, FastColor.ARGB32.colorFromFloat(1, shown(line, column, 0), shown(line, column, 1), shown(line, column, 2)), x + 2, y + 2, 5, 5);
            }
            float width = getFont().width(text) * scale();
            write(context, text, x + column.width - PADDING - width, y, Float.isFinite(number(line, column)) ? color : BROKEN);
        }

        private float shown(Line line, Column column, int component) {
            float value = line.row.number(sample.layout(), column.attribute, component);
            return value >= 0 ? Math.min(value, 1) : 0;
        }
    }
}
