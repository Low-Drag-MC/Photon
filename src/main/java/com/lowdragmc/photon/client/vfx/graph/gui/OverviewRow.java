package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TreeList;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.gui.util.DrawerHelper;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.GraphLogger;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphElement;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.GraphInspector;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.dependency.ModelUpdateVisitor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.AbstractNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.BlockNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.ContextNodeModel;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.lowdragmc.lowdraglib2.utils.TextUtilities;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.vfx.graph.VFXArrangement;
import com.lowdragmc.photon.client.vfx.graph.group.VFXGroups;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;

/** A line of a card: the title of a section, a module or a computation. Its settings are below it while it is unfolded. */
abstract class OverviewRow<T extends AbstractNodeModel> extends GraphElement<T> {
    record Dragged(BlockNodeModel module) {
    }

    private static final float NAME_SIZE = 8, VALUE_SIZE = 7;

    protected final VFXGraphView view;
    private final UIElement line = new UIElement() {
        @Override
        public void drawBackgroundAdditional(GUIContext context) {
            super.drawBackgroundAdditional(context);
            drawMarks(context);
        }
    };
    private boolean pressed;
    private Label name;
    private Label value;
    @Nullable
    private ConfiguratorGroup settings;
    private List<Object> shape = List.of();
    /** As in {@link VFXParameters}. */
    @Nullable
    private TextField typing;
    private int mark;

    protected OverviewRow(VFXGraphView view, T model) {
        super(model);
        this.view = view;
        // the card would take a press for itself, and these do not move the way it does
        addEventListener(UIEvents.MOUSE_DOWN, event -> {
            pressed = event.button == 0 && event.bubbleListeners.size() == 1;
            view.pick(this, event);
        });
        addEventListener(UIEvents.DOUBLE_CLICK, event -> {
            if (event.button != 0 || event.bubbleListeners.size() != 1) return;
            if (getModel() instanceof BlockNodeModel module && VFXGroups.of(module) != null) view.enter(module);
            else view.open(getModel());
            event.stopPropagation();
        });
        addEventListener(UIEvents.MOUSE_UP, event -> pressed = false);
        addEventListener(UIEvents.MOUSE_LEAVE, event -> {
            if (pressed && isMouseDown(0) && getModel() instanceof BlockNodeModel module && !view.isReadOnly()) {
                startDrag(new Dragged(module), new TextTexture(ValueText.title(module).getString()));
            }
            pressed = false;
        }, true);
        addEventListener(UIEvents.DRAG_ENTER, this::mark, true);
        addEventListener(UIEvents.DRAG_UPDATE, this::mark);
        addEventListener(UIEvents.DRAG_LEAVE, event -> overlay(IGuiTexture.EMPTY), true);
        addEventListener(UIEvents.DRAG_END, event -> overlay(IGuiTexture.EMPTY));
        addEventListener(UIEvents.DRAG_PERFORM, event -> {
            overlay(IGuiTexture.EMPTY);
            if (!(event.dragHandler.getDraggingObject() instanceof Dragged(var module)) || section() == null) return;
            view.drop(module, section(), index(event), event.isCtrlDown());
        });
    }

    /** Where a module dropped here goes. */
    protected abstract ContextNodeModel section();

    protected abstract int index(UIEvent event);

    private void mark(UIEvent event) {
        if (!(event.dragHandler.getDraggingObject() instanceof Dragged(var module)) || section() == null) return;
        overlay(TreeList.createDraggingOverlay(isUpper(event) ? TreeList.DropMode.BEFORE : TreeList.DropMode.AFTER, view.takes(section(), module)));
    }

    protected boolean isUpper(UIEvent event) {
        return isMouseOver(line.getPositionX(), line.getPositionY(), line.getSizeWidth(), line.getSizeHeight() / 2, event.x, event.y);
    }

    private void overlay(IGuiTexture texture) {
        Style.importantPipeline(line.getStyle(), style -> style.overlayTexture(texture));
    }

    @Override
    public boolean wantsDefaultMouseWiring() {
        return false;
    }

    /** A box drawn over the canvas is for what stands on it. */
    @Override
    public boolean canBeRegionSelected(Vector4f region) {
        return false;
    }

    @Override
    protected void onSelectionInspect(GraphInspector inspector) {
        view.parameters.show(getModel());
    }

    // ---- the line ----------------------------------------------------------------------------

    protected abstract Component title();

    protected abstract void dress(UIElement line);

    /** What is at the right end of the line. */
    protected abstract void addTools(UIElement line);

    protected ValueText.Summary summary() {
        return getModel() instanceof NodeModel node ? ValueText.of(node) : ValueText.Summary.NONE;
    }

    protected boolean isInUse() {
        return EditorParts.isOn(getModel());
    }

    protected boolean canUnfold() {
        return getModel() instanceof NodeModel node && SettingRows.any(node);
    }

    @Override
    protected final void buildUI() {
        line.clearAllChildren();
        Style.defaultPipeline(line.getLayout(), layout -> layout.flexDirection(FlexDirection.ROW).alignItems(AlignItems.CENTER).gapAll(3));
        dress(line);
        name = EditorParts.shrinking(EditorParts.TEXT, NAME_SIZE, "__vfx-editor_name__");
        value = EditorParts.shrinking(ValueText.VALUE, VALUE_SIZE, "__vfx-editor_value__");
        if (canUnfold()) {
            boolean open = view.isUnfolded(getModel());
            line.addChild(EditorParts.button(open ? PhotonIcons.VFX_UNFOLDED : PhotonIcons.VFX_FOLDED, 7, "photon.vfx.editor.unfold", event -> unfold(!view.isUnfolded(getModel()))));
            value.addEventListener(UIEvents.CLICK, event -> {
                if (event.button != 0) return;
                unfold(!view.isUnfolded(getModel()));
                if (settings != null) settings.selfAndAllChildren().filter(TextField.class::isInstance).findFirst().ifPresent(field -> {
                    field.focus();
                    ((TextField) field).selectAll();
                });
            });
        } else {
            var gap = new UIElement();
            Style.defaultPipeline(gap.getLayout(), layout -> layout.width(7).flexShrink(0));
            line.addChild(gap);
        }
        line.addChildren(name, EditorParts.space(), value);
        addTools(line);
        addChild(line);
        settings = null;
        if (canUnfold() && view.isUnfolded(getModel())) showSettings();
        if (!view.isAssembling()) refresh();
    }

    @Override
    public void updateUIFromModel(ModelUpdateVisitor visitor) {
        if (!view.isAssembling()) refresh();
    }

    void refresh() {
        var title = title();
        if (!title.equals(name.getText())) name.setText(title);
        var set = canUnfold() ? summary() : ValueText.Summary.NONE;
        var text = shortened(set.text());
        if (!text.equals(value.getText())) value.setText(text);
        Style.defaultPipeline(value.getTextStyle(), style -> style.textColor(set.color()));
        EditorParts.setStyle(value, "__vfx-editor_computed__", set.computed());
        EditorParts.setStyle(line, "__vfx-editor_off__", !isInUse());
        mark = view.parents.markOf(getModel());
        Style.defaultPipeline(line.getStyle(), style -> style.opacity(isInUse() ? 1 : 0.4f).tooltips(tips()));
        typing = settings == null || shape.equals(shape()) ? null : EditorParts.typedIn(settings);
        if (settings != null && typing == null && !shape.equals(shape())) fill();
    }

    private Component[] tips() {
        var problems = view.problemsOf(getModel()).stream().map(entry -> entry.message().copy()
                .withColor(entry.level() == GraphLogger.Level.ERROR ? EditorParts.ERROR : EditorParts.WARNING));
        return Stream.concat(problems, Stream.of(view.parents.explain(getModel()))).toArray(Component[]::new);
    }

    @Override
    public void screenTick() {
        super.screenTick();
        if (typing == null || !view.hasEntered() && settings != null && EditorParts.typedIn(settings) == typing) return;
        typing = null;
        if (settings != null) fill();
    }

    /** With an ellipsis for what there is no room for. */
    private Component shortened(Component text) {
        float room = VFXArrangement.CARD_WIDTH - AROUND - width(name, name.getText(), NAME_SIZE);
        if (width(value, text, VALUE_SIZE) <= room) return text;
        var plain = text.getString();
        int end = plain.length();
        while (end > 0 && width(value, Component.literal(plain.substring(0, end) + "…"), VALUE_SIZE) > room) end--;
        return end == 0 ? Component.empty() : Component.literal(plain.substring(0, end) + "…");
    }

    /** What the buttons, the gaps and the paddings take of a line. */
    private static final float AROUND = 48;

    static float width(Label label, Component text) {
        return width(label, text, label.getTextStyle().fontSize());
    }

    /** @param size what a label that has just been made is not told by its style yet */
    private static float width(Label label, Component text, float size) {
        var font = label.getFont();
        return font.width(TextUtilities.withFont(text, label.getTextStyle().font())) * size / font.lineHeight;
    }

    // ---- the settings ------------------------------------------------------------------------

    void unfold(boolean open) {
        view.setUnfolded(getModel(), open);
        buildUITree();
        if (getFirstAncestorOfType(CardElement.class) instanceof CardElement card) card.refresh();
    }

    private void showSettings() {
        settings = new ConfiguratorGroup("", false).hideTitle();
        settings.addClass("__vfx-editor_body__");
        addChild(settings);
        fill();
    }

    private void fill() {
        shape = shape();
        settings.removeAllConfigurators();
        view.cardSettings.add(settings, (NodeModel) getModel());
    }

    private List<Object> shape() {
        var shape = new ArrayList<>();
        view.cardSettings.shape(getModel(), shape);
        return shape;
    }

    boolean isOpen() {
        return settings != null;
    }

    /** How much higher it is than its line. */
    float unfolded() {
        return settings == null ? 0 : settings.getSizeHeight();
    }

    private void drawMarks(GUIContext context) {
        float x = line.getPositionX(), y = line.getPositionY(), width = line.getSizeWidth(), height = line.getSizeHeight();
        int fill = isSelected() ? 0xAA2F6FB8 : line.isSelfOrChildHover() ? 0x18FFFFFF : 0;
        if (fill != 0) DrawerHelper.drawSolidRect(context.graphics, x, y, width, height, fill);
        var level = view.problemOf(getModel());
        int bar = level == null ? mark : level == GraphLogger.Level.ERROR ? EditorParts.ERROR : EditorParts.WARNING;
        if (bar != 0) DrawerHelper.drawSolidRect(context.graphics, x, y, 1.5f, height, bar);
    }
}
