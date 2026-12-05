package com.lowdragmc.photon.client.gameobject.emitter.data.number.color;

import com.lowdragmc.lowdraglib2.client.shader.LDLibRenderTypes;
import com.lowdragmc.lowdraglib2.configurator.ui.ValueConfigurator;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites;
import com.lowdragmc.lowdraglib2.gui.util.DrawerHelper;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.configurator.PopupFrame;
import com.lowdragmc.photon.gui.editor.resource.GradientResource;
import com.lowdragmc.photon.gui.editor.resource.ResourceDialogs;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import org.apache.commons.lang3.tuple.Pair;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.annotation.Nonnull;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class RandomGradientColorConfigurator extends ValueConfigurator<Pair<GradientColor, GradientColor>> {
    public final UIElement gradientSelector;
    public final GradientColorSelector gradientSelector0, gradientSelector1;
    public final UIElement colorPreview;
    public final PopupFrame frame;
    /** Whether the edited gradients' rgb stops hold premultiplied HDR values. */
    protected final boolean hdr;
    @Nullable
    protected final GradientMode.Binding mode0, mode1;
    // keep the floating editor open while a resource load/save dialog is on top
    protected boolean keepOpen = false;

    public RandomGradientColorConfigurator(String name, Supplier<Pair<GradientColor, GradientColor>> supplier, Consumer<Pair<GradientColor, GradientColor>> onUpdate, @Nonnull Pair<GradientColor, GradientColor> defaultValue, boolean forceUpdate) {
        this(name, supplier, onUpdate, defaultValue, forceUpdate, false);
    }

    public RandomGradientColorConfigurator(String name, Supplier<Pair<GradientColor, GradientColor>> supplier, Consumer<Pair<GradientColor, GradientColor>> onUpdate, @Nonnull Pair<GradientColor, GradientColor> defaultValue, boolean forceUpdate, boolean hdr) {
        this(name, supplier, onUpdate, defaultValue, forceUpdate, hdr, null, null);
    }

    /** As {@link GradientColorConfigurator}, with the {@link GradientMode} of each of the two gradients. */
    public RandomGradientColorConfigurator(String name, Supplier<Pair<GradientColor, GradientColor>> supplier, Consumer<Pair<GradientColor, GradientColor>> onUpdate, @Nonnull Pair<GradientColor, GradientColor> defaultValue, boolean forceUpdate, boolean hdr,
                                           @Nullable GradientMode.Binding mode0, @Nullable GradientMode.Binding mode1) {
        super(name, supplier, onUpdate, defaultValue, forceUpdate);
        this.hdr = hdr;
        this.mode0 = mode0;
        this.mode1 = mode1;

        if (value == null) {
            value = defaultValue;
        }

        inlineContainer.addChildren(colorPreview = new UIElement().layout(layout -> {
                    layout.height(14);
                    layout.paddingAll(3);
                }).style(style -> style.backgroundTexture(Sprites.RECT_RD_SOLID))
                .moveInlineAsDefault()
                .addClass("configurator_preview_bg")
                .addChildren(new UIElement()
                        .layout(layout -> layout.heightPercent(100))
                        .style(style -> style.backgroundTexture(this::drawColorPreview))
                        .addEventListener(UIEvents.MOUSE_DOWN, this::onClick)));

        this.gradientSelector0 = createGradientSelector(gradient -> updateValueActively(Pair.of(gradient, value.getRight() ) ), value.getLeft()).bindMode(mode0);
        this.gradientSelector1 = createGradientSelector(gradient -> updateValueActively(Pair.of(value.getLeft(), gradient) ), value.getRight()).bindMode(mode1);

        this.gradientSelector = new UIElement().layout(layout -> {
            layout.positionType(TaffyPosition.ABSOLUTE);
            layout.flexDirection(FlexDirection.ROW);
            layout.paddingAll(4);
            layout.gapAll(2);
            layout.maxWidth(300);
        }).style(style -> style.zIndex(1).backgroundTexture(Sprites.BORDER))
                .addChildren(gradientSelector0, gradientSelector1, createResourceButtons());
        this.gradientSelector.moveInlineAsDefault().addClass("panel_bg");

        this.gradientSelector.setFocusable(true);
        this.gradientSelector0.keepPopupAcrossModeDropdown(gradientSelector, this::hide);
        this.gradientSelector1.keepPopupAcrossModeDropdown(gradientSelector, this::hide);
        this.gradientSelector.addEventListener(UIEvents.LAYOUT_CHANGED, e -> gradientSelector.adaptPositionToScreen());
        this.frame = new PopupFrame(gradientSelector, "photon.random_gradient_popup", "photon.popup.random_gradient", 160, 40, true);
        this.frame.closeOnBlur(() -> keepOpen, this::hide);
    }

    protected UIElement createResourceButtons() {
        return new UIElement().layout(layout -> {
            layout.heightPercent(100);
            layout.width(14);
            layout.marginLeft(2);
            layout.flexDirection(FlexDirection.COLUMN);
            layout.gapAll(2);
        }).addChildren(
                ResourceDialogs.iconButton(Icons.IMPORT, "photon.resource.load_from_resource", this::onLoadFromResource)
                        .layout(layout -> layout.widthPercent(100)),
                ResourceDialogs.iconButton(Icons.SAVE, "photon.resource.save_to_resource", this::onSaveToResource)
                        .layout(layout -> layout.widthPercent(100)));
    }

    protected void onLoadFromResource(UIEvent event) {
        keepOpen = true;
        holdOpen(ResourceDialogs.showLoadDialog(GradientResource.INSTANCE, getModularUI(), event.x, event.y, this::applyResource));
    }

    protected void onSaveToResource(UIEvent event) {
        keepOpen = true;
        holdOpen(ResourceDialogs.showSaveDialog(GradientResource.INSTANCE, getModularUI(), event.x, event.y,
                () -> new GradientResource.Gradients(gradientSelector0.getValue().copy(), gradientSelector1.getValue().copy()).setHDR(hdr)
                        .setModes(gradientSelector0.getMode(), gradientSelector1.getMode())));
    }

    protected void applyResource(GradientResource.Gradients gradients) {
        if (gradients.gradient1 == null || value == null || !accepts(gradients)) return;
        if (mode0 != null && mode0.get() != gradients.mode0) mode0.setter().accept(gradients.mode0);
        if (mode1 != null && mode1.get() != gradients.mode1) mode1.setter().accept(gradients.mode1);
        onValueUpdatePassively(Pair.of(gradients.gradient0.copy(), gradients.gradient1.copy()));
        updateValue();
    }

    private void holdOpen(@Nullable Dialog sub) {
        if (sub == null) {
            keepOpen = false;
            return;
        }
        sub.setOnClose(() -> {
            keepOpen = false;
            this.gradientSelector.focus();
        });
    }

    private GradientColorSelector createGradientSelector(Consumer<GradientColor> onGradientChanged, GradientColor initialValue) {
        var gradientSelector = new GradientColorSelector(hdr);
        gradientSelector.layout(layout -> {
            layout.flex(1);
        });
        gradientSelector.setOnColorGradientChangeListener(onGradientChanged);
        gradientSelector.setValue(initialValue, false);
        return gradientSelector;
    }

    @Override
    protected void onValueUpdatePassively(Pair<GradientColor, GradientColor> newValue) {
        if (newValue == null) newValue = defaultValue;
        if (newValue.equals(value)) return;
        super.onValueUpdatePassively(newValue);
        this.gradientSelector0.setValue(newValue.getLeft(), false);
        this.gradientSelector1.setValue(newValue.getRight(), false);
    }

    @Override
    protected void onDropObject(@NotNull Object object) {
        if (object instanceof GradientResource.Gradients gradients) {
            applyResource(gradients);
        } else {
            super.onDropObject(object);
        }
    }

    @Override
    protected boolean canDropObject(@Nonnull Object object) {
        if (object instanceof GradientResource.Gradients gradients) return accepts(gradients);
        return super.canDropObject(object);
    }

    /**
     * An LDR gradient is a valid HDR one (every stop is just intensity 1), so the LDR presets stay
     * usable here. The other direction is not: the stops would be silently clamped.
     */
    protected boolean accepts(GradientResource.Gradients gradients) {
        return hdr || !gradients.hdr;
    }

    public void show() {
        var parent = this.gradientSelector.getParent();
        if (parent != null) {
            return;
        }
        var mui = getModularUI();
        if (mui != null) {
            frame.open(mui.ui.rootElement, colorPreview, Math.clamp(colorPreview.getSizeWidth(), 250, 300), 0);
            this.gradientSelector.focus();
        }
    }

    public void hide() {
        var parent = this.gradientSelector.getParent();
        if (parent != null) {
            this.gradientSelector.blur();
            parent.removeChild(this.gradientSelector);
        }
    }

    protected void onClick(UIEvent event) {
        if (this.gradientSelector.getParent() != null) {
            hide();
        } else {
            show();
        }
    }

    protected void drawColorPreview(GuiGraphics graphics, float mouseX, float mouseY, float x, float y, float width, float height, float partialTicks) {
        var gradientColor = value == null ? defaultValue : value;
        var left = gradientColor.getLeft();
        var right = gradientColor.getRight();
        var leftMode = gradientSelector0.getMode();
        var rightMode = gradientSelector1.getMode();
        // render color bar
        var mat = graphics.pose().last().pose();
        var buffer = graphics.bufferSource().getBuffer(LDLibRenderTypes.guiOverlay());
        RenderSystem.disableDepthTest();

        GradientColorTexture.drawGradient(mat, buffer, x, y, width, height / 2, left, leftMode);
        GradientColorTexture.drawGradient(mat, buffer, x, y - 1, width, 1, left, leftMode);
        GradientColorTexture.drawGradient(mat, buffer, x, y + height / 2, width, height / 2, right, rightMode);
        GradientColorTexture.drawGradient(mat, buffer, x, y + height, width, 1, right, rightMode);

        DrawerHelper.drawSolidRect(graphics, x - 1, y, 1, height / 2, leftMode.getColor(left, 0));
        DrawerHelper.drawSolidRect(graphics, x + width, y, 1, height / 2, leftMode.getColor(left, 1));
        DrawerHelper.drawSolidRect(graphics, x - 1, y + height / 2, 1, height / 2, rightMode.getColor(right, 0));
        DrawerHelper.drawSolidRect(graphics, x + width, y + height / 2, 1, height / 2, rightMode.getColor(right, 1));
    }

}
