package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Menu;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.ModelState;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.photon.client.vfx.graph.context.EventContext;
import com.lowdragmc.photon.client.vfx.graph.context.InitializeContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.graph.context.OutputEventContext;
import com.lowdragmc.photon.client.vfx.graph.context.SimulationStageContext;
import com.lowdragmc.photon.client.vfx.graph.context.SpawnContext;
import com.lowdragmc.photon.client.vfx.graph.context.VFXContext;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import org.joml.Vector2f;

/** What the cards, their rows and the parameters beside them are made of. */
final class EditorParts {
    static final int TEXT = 0xFFE6E8EC;
    static final int FAINT = 0xFF7D838D;
    static final int COMPUTED = 0xFF9B6DD7;

    private EditorParts() {
    }

    /** The colour a kind of section is known by. */
    static int color(Object model) {
        return switch (VFXContext.of(model)) {
            case SpawnContext ignored -> 0xFFF0883E;
            case EventContext ignored -> 0xFFF0883E;
            case OutputEventContext ignored -> 0xFFF0883E;
            case InitializeContext ignored -> 0xFF56B870;
            case SimulationStageContext ignored -> 0xFF4AB5C4;
            case OutputContext ignored -> 0xFFD9566A;
            case null -> COMPUTED;
            default -> 0xFF4A90D9;
        };
    }

    static boolean isOn(AbstractNodeModel node) {
        return node.getState() != ModelState.DISABLED;
    }

    static UIElement row(float height) {
        var row = new UIElement();
        Style.defaultPipeline(row.getLayout(), layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER)
                .height(height).gapAll(3));
        return row;
    }

    /** One line that is as wide as its text. */
    static Label text(Component text, int color) {
        var label = new Label();
        label.setText(text);
        Style.defaultPipeline(label.getTextStyle(), style -> style.textColor(color).textShadow(false).adaptiveWidth(true)
                .textAlignVertical(Vertical.CENTER).textWrap(TextWrap.HIDE));
        Style.defaultPipeline(label.getLayout(), layout -> layout.heightPercent(100).flexShrink(0));
        return label;
    }

    /** One line that takes the room there is. */
    static Label filling(Component text, int color, Horizontal align) {
        var label = new Label();
        label.setText(text);
        Style.defaultPipeline(label.getTextStyle(), style -> style.textColor(color).textShadow(false).textAlignHorizontal(align)
                .textAlignVertical(Vertical.CENTER).textWrap(TextWrap.HOVER_ROLL));
        Style.defaultPipeline(label.getLayout(), layout -> layout.heightPercent(100).flex(1).minWidth(0));
        Style.defaultPipeline(label.getStyle(), style -> style.overflowVisible(false));
        return label;
    }

    /** Only its icon, which a theme with buttons of its own would cover. */
    static UIElement button(IGuiTexture icon, float size, String tooltip, Consumer<UIEvent> click) {
        var button = new UIElement();
        Style.defaultPipeline(button.getLayout(), layout -> layout.width(size).height(size).flexShrink(0));
        Style.defaultPipeline(button.getStyle(), style -> style.backgroundTexture(icon).tooltips(tooltip));
        button.addEventListener(UIEvents.MOUSE_ENTER, event -> Style.importantPipeline(button.getStyle(), style -> style.overlayTexture(HOVER)), true);
        button.addEventListener(UIEvents.MOUSE_LEAVE, event -> Style.importantPipeline(button.getStyle(), style -> style.overlayTexture(IGuiTexture.EMPTY)), true);
        button.addEventListener(UIEvents.MOUSE_DOWN, UIEvent::stopPropagation);
        button.addEventListener(UIEvents.CLICK, event -> {
            if (event.button == 0) click.accept(event);
        });
        return button;
    }

    private static final IGuiTexture HOVER = new ColorRectTexture(0x33FFFFFF);

    /** Switches a section or module on and off. */
    static UIElement eye(VFXGraphView view, AbstractNodeModel node) {
        boolean on = isOn(node);
        var eye = button((on ? Icons.EYE : Icons.EYE_OFF).copy().setColor(on ? 0xFFB9BEC7 : 0xFF5C6068), 9,
                on ? "photon.vfx.editor.switch_off" : "photon.vfx.editor.switch_on", event -> view.setOn(node, !on));
        eye.addClass("__vfx-editor_eye__");
        return eye;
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

    /** What a kind of context is called. */
    static Component nameOf(Class<? extends VFXContext> type) {
        try {
            return type.getDeclaredConstructor().newInstance().getDisplayName();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
