package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.texture.SDFRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Menu;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.PortModel;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline.Emitter;
import com.lowdragmc.photon.client.vfx.graph.VFXOutline;
import com.lowdragmc.photon.client.vfx.graph.block.VFXBlock;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import com.lowdragmc.photon.client.vfx.graph.group.GroupContext;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

final class EditorParts {
    static final int TEXT = 0xFFE6E8EC;
    static final int FAINT = 0xFF7D838D;
    static final int COMPUTED = 0xFF9B6DD7;
    static final int WARNING = 0xFFE8A33D;
    static final int ERROR = 0xFFFF5050;
    static final float BUTTON = 9;

    private EditorParts() {
    }

    /** What a section is for. A theme can give each a look of its own. */
    enum Kind {
        SPAWN(0xFFF0883E), EVENT(0xFFF0883E), INITIALIZE(0xFF56B870), UPDATE(0xFF4A90D9), STAGE(0xFF4AB5C4), OUTPUT(0xFFD9566A), GROUP(0xFFC9B458),
        COMPUTATION(COMPUTED);

        final int color;

        Kind(int color) {
            this.color = color;
        }

        static Kind of(Object section) {
            return switch (VFXContext.of(section)) {
                case SpawnContext ignored -> SPAWN;
                case EventContext ignored -> EVENT;
                case OutputEventContext ignored -> EVENT;
                case InitializeContext ignored -> INITIALIZE;
                case SimulationStageContext ignored -> STAGE;
                case OutputContext ignored -> OUTPUT;
                case GroupContext ignored -> GROUP;
                case null -> COMPUTATION;
                default -> UPDATE;
            };
        }

        String style() {
            return "__vfx-editor_" + name().toLowerCase(Locale.ROOT) + "__";
        }
    }

    static boolean isOn(AbstractNodeModel node) {
        return node.getState() != ModelState.DISABLED;
    }

    /** Whether nothing asks for what it says: a grid has all of its cells from the start. */
    static boolean isIdle(ContextNodeModel section) {
        return VFXContext.of(section) instanceof SpawnContext && VFXOutline.next(section).stream()
                .noneMatch(next -> VFXContext.of(next) instanceof InitializeContext initialize && !initialize.isGrid());
    }

    /** Whether anything comes of what it says. That of an emitter that is switched off does nothing either. */
    static boolean isAtWork(ContextNodeModel section) {
        if (!isOn(section) || isIdle(section)) return false;
        var starts = VFXOutline.startsOf(section);
        return starts.isEmpty() || starts.stream().anyMatch(EditorParts::isOn);
    }

    static UIElement row(float height) {
        var row = new UIElement();
        Style.defaultPipeline(row.getLayout(), layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
                .height(height).gapAll(3));
        return row;
    }

    static Label text(Component text, int color) {
        var label = new Label();
        label.setText(text);
        Style.defaultPipeline(label.getTextStyle(), style -> style.textColor(color).textShadow(false).adaptiveWidth(true)
                .textAlignVertical(Vertical.CENTER).textWrap(TextWrap.HIDE));
        Style.defaultPipeline(label.getLayout(), layout -> layout.heightPercent(100).flexShrink(0));
        return label;
    }

    static Label filling(Component text, int color, Horizontal align) {
        var label = new Label();
        label.setText(text);
        Style.defaultPipeline(label.getTextStyle(), style -> style.textColor(color).textShadow(false).textAlignHorizontal(align)
                .textAlignVertical(Vertical.CENTER).textWrap(TextWrap.HOVER_ROLL));
        Style.defaultPipeline(label.getLayout(), layout -> layout.heightPercent(100).flex(1).minWidth(0));
        Style.defaultPipeline(label.getStyle(), style -> style.overflowVisible(false));
        return label;
    }

    /** As wide as its text, while there is room for it. */
    static Label shrinking(int color, float size, String type) {
        var label = text(Component.empty(), color);
        label.addClass(type);
        Style.defaultPipeline(label.getTextStyle(), style -> style.fontSize(size).textWrap(TextWrap.HOVER_ROLL));
        Style.defaultPipeline(label.getLayout(), layout -> layout.flexShrink(1).minWidth(0));
        Style.defaultPipeline(label.getStyle(), style -> style.overflowVisible(false));
        return label;
    }

    static UIElement space() {
        var space = new UIElement();
        Style.defaultPipeline(space.getLayout(), layout -> layout.flex(1));
        return space;
    }

    /** That of a stock button, with the class of the icons a theme gives the colour of its buttons' texts. */
    static UIElement glyph(IGuiTexture icon, float size) {
        var glyph = new UIElement().addClasses("__vfx-editor_icon__", "__white_icon__").setAllowHitTest(false);
        Style.defaultPipeline(glyph.getLayout(), layout -> layout.width(size).height(size));
        Style.defaultPipeline(glyph.getStyle(), style -> style.backgroundTexture(icon));
        return glyph;
    }

    static UIElement button(IGuiTexture icon, float size, String tooltip, Consumer<UIEvent> click) {
        var button = new UIElement().addClass("__vfx-editor_button__");
        Style.defaultPipeline(button.getLayout(), layout -> layout.width(size).height(size).flexShrink(0));
        Style.defaultPipeline(button.getStyle(), style -> style.tooltips(tooltip));
        var glyph = new UIElement().addClass("__vfx-editor_icon__").setAllowHitTest(false);
        Style.defaultPipeline(glyph.getLayout(), layout -> layout.widthPercent(100).heightPercent(100));
        Style.defaultPipeline(glyph.getStyle(), style -> style.backgroundTexture(icon));
        button.addChild(glyph);
        button.addEventListener(UIEvents.MOUSE_ENTER, event -> Style.defaultPipeline(button.getStyle(), style -> style.backgroundTexture(HOVER)), true);
        button.addEventListener(UIEvents.MOUSE_LEAVE, event -> Style.defaultPipeline(button.getStyle(), style -> style.backgroundTexture(IGuiTexture.EMPTY)), true);
        button.addEventListener(UIEvents.MOUSE_DOWN, UIEvent::stopPropagation);
        button.addEventListener(UIEvents.CLICK, event -> {
            if (event.button == 0) click.accept(event);
        });
        return button;
    }

    private static final IGuiTexture HOVER = new SDFRectTexture().setRadius(2).setColor(0x33FFFFFF);

    static final String EYE = "__vfx-editor_eye__";

    static UIElement eye(VFXGraphView view, AbstractNodeModel node) {
        boolean on = isOn(node);
        var eye = button(on ? Icons.EYE : Icons.EYE_OFF, BUTTON, on ? "photon.vfx.editor.switch_off" : "photon.vfx.editor.switch_on", event -> view.setOn(node, !on));
        eye.addClass(EYE);
        var condition = node instanceof NodeModel model ? VFXBlock.dependsOn(model) : null;
        if (condition != null) {
            Style.defaultPipeline(eye.getStyle(), style -> style.tooltips(Component.translatable(on ? "photon.vfx.editor.switch_off" : "photon.vfx.editor.switch_on"), Component.translatable("photon.vfx.editor.when.tips")));
            eye.addEventListener(UIEvents.CLICK, event -> {
                if (event.button != 1) return;
                var menu = TreeBuilder.Menu.start();
                addWhen(menu, view, (NodeModel) node, event.x, event.y);
                open(view, menu, event.x, event.y);
            });
            refreshEye(eye, node);
        }
        return eye;
    }

    static void refreshEye(UIElement eye, AbstractNodeModel node) {
        var condition = node instanceof NodeModel model && isOn(node) ? VFXBlock.dependsOn(model) : null;
        boolean depends = condition != null && !VFXBlock.isUnset(condition);
        Style.defaultPipeline(eye.getChildren().getFirst().getStyle(), style -> style.color(depends ? ValueText.COMPUTED : -1));
        if (!depends) return;
        var source = VFXOutline.sourceOf(condition);
        Style.defaultPipeline(eye.getStyle(), style -> style.tooltips(Component.empty().append(condition.getDisplayName()).append(": ")
                .append(source == null ? ValueText.value(condition) : ValueText.source(source))));
    }

    /** When {@code module} is to do something: always, never, or only when. */
    static void addWhen(TreeBuilder.Menu menu, VFXGraphView view, NodeModel module, float x, float y) {
        var condition = VFXBlock.dependsOn(module);
        boolean on = isOn(module), depends = !VFXBlock.isUnset(condition);
        menu.leaf(on && !depends ? Icons.CHECK : IGuiTexture.EMPTY, "photon.vfx.editor.always", () -> view.always(module));
        menu.leaf(on ? IGuiTexture.EMPTY : Icons.CHECK, "photon.vfx.editor.never", () -> view.setOn(module, false));
        menu.branch(on && depends ? Icons.CHECK : IGuiTexture.EMPTY, condition.getDisplayName(), branch -> new ValueSources(view, condition).addTo(branch, x, y));
    }

    static UIElement card(UIElement card) {
        card.addClass("__vfx-editor_card__");
        Style.importantPipeline(card.getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE));
        Style.defaultPipeline(card.getLayout(), layout -> layout.width(VFXArrangement.CARD_WIDTH).paddingBottom(3));
        Style.defaultPipeline(card.getStyle(), style -> style.background(new SDFRectTexture().setRadius(3).setStroke(0.75f)
                .setColor(0xF01F2126).setBorderColor(0xFF4A4E57)));
        return card;
    }

    /** The field in {@code rows} that someone is typing into. */
    @Nullable
    static TextField typedIn(UIElement rows) {
        var ui = rows.getModularUI();
        return ui != null && ui.getFocusedElement() instanceof TextField field && rows.isAncestorOf(field) ? field : null;
    }

    /** Makes {@code line} the head of a section. */
    static void head(UIElement line, Kind kind) {
        line.addClasses("__vfx-editor_section__", kind.style());
        Style.defaultPipeline(line.getLayout(), layout -> layout.height(VFXArrangement.CARD_SECTION).paddingHorizontal(3));
        Style.defaultPipeline(line.getStyle(), style -> style.backgroundTexture(new ColorRectTexture(kind.color & 0xFFFFFF | 0x38000000)));
        line.addChild(stripe(kind));
    }

    static UIElement stripe(Kind kind) {
        var stripe = new UIElement().addClass("__vfx-editor_stripe__");
        Style.defaultPipeline(stripe.getLayout(), layout -> layout.width(2).height(8).flexShrink(0));
        Style.defaultPipeline(stripe.getStyle(), style -> style.backgroundTexture(new ColorRectTexture(kind.color)));
        return stripe;
    }

    /** Over rows of a card that are no modules. */
    static UIElement heading(String text, Kind kind) {
        var line = row(VFXArrangement.CARD_SECTION);
        head(line, kind);
        var title = filling(Component.translatable(text), TEXT, Horizontal.LEFT);
        title.addClass("__vfx-editor_name__");
        return line.addChild(title);
    }

    static void setStyle(UIElement element, String type, boolean on) {
        if (on) element.addClass(type);
        else element.removeClass(type);
    }

    static void open(UIElement around, TreeBuilder.Menu menu, float x, float y) {
        var ui = around.getModularUI();
        if (ui == null || menu.isEmpty()) return;
        var root = ui.ui.rootElement;
        var at = root.worldToLocalLayoutOffset(new Vector2f(x, y));
        var opened = new Menu<>(menu.build(), TreeBuilder.Menu::uiProvider)
                .setHoverTextureProvider(TreeBuilder.Menu::hoverTextureProvider)
                .setOnNodeClicked(TreeBuilder.Menu::handle);
        Style.importantPipeline(opened.getLayout(), layout -> layout.left(at.x).top(at.y));
        root.addChild(opened);
    }

    static Component nameOf(Emitter emitter, int index) {
        return emitter.name().isEmpty() ? Component.translatable("photon.vfx.editor.emitter", index + 1) : Component.literal(emitter.name());
    }

    static Component nameOf(Class<? extends VFXContext> type) {
        try {
            return type.getDeclaredConstructor().newInstance().getDisplayName();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Nodes that are not only for effects write the names of their ports in small letters. */
    static Component labelOf(PortModel port) {
        var name = port.getDisplayName();
        if (!(name.getContents() instanceof TranslatableContents contents) || !contents.getKey().startsWith("kg.")) return name;
        var text = name.getString();
        return Component.literal(text.equals("uv") ? "UV" : StringUtils.capitalize(text));
    }
}
