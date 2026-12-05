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
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.annotation.Nonnull;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class GradientColorConfigurator extends ValueConfigurator<GradientColor> {
    public final GradientColorSelector gradientSelector;
    public final UIElement colorPreview;
    public final PopupFrame frame;
    /** Whether the edited gradient's rgb stops hold premultiplied HDR values. */
    protected final boolean hdr;
    @Nullable
    protected final GradientMode.Binding mode;
    // keep the floating editor open while a resource load/save dialog is on top
    protected boolean keepOpen = false;

    public GradientColorConfigurator(String name, Supplier<GradientColor> supplier, Consumer<GradientColor> onUpdate, @Nonnull GradientColor defaultValue, boolean forceUpdate) {
        this(name, supplier, onUpdate, defaultValue, forceUpdate, false);
    }

    public GradientColorConfigurator(String name, Supplier<GradientColor> supplier, Consumer<GradientColor> onUpdate, @Nonnull GradientColor defaultValue, boolean forceUpdate, boolean hdr) {
        this(name, supplier, onUpdate, defaultValue, forceUpdate, hdr, null);
    }

    /**
     * @param mode the edited gradient's {@link GradientMode}; when given the popup gets a mode row, and
     *             the preview and saved presets follow the mode
     */
    public GradientColorConfigurator(String name, Supplier<GradientColor> supplier, Consumer<GradientColor> onUpdate, @Nonnull GradientColor defaultValue, boolean forceUpdate, boolean hdr, @Nullable GradientMode.Binding mode) {
        super(name, supplier, onUpdate, defaultValue, forceUpdate);
        this.hdr = hdr;
        this.mode = mode;

        if (value == null) {
            value = defaultValue;
        }

        this.gradientSelector = new GradientColorSelector(hdr).bindMode(mode);
        this.gradientSelector.style(style -> style.zIndex(1).backgroundTexture(Sprites.BORDER));
        this.gradientSelector.layout(layout -> {
            layout.positionType(TaffyPosition.ABSOLUTE);
            layout.widthPercent(100);
            layout.maxWidth(150);
            layout.minWidth(100);
            layout.paddingAll(4);
        });
        this.gradientSelector.moveInlineAsDefault().addClass("panel_bg");
        this.gradientSelector.setOnColorGradientChangeListener(this::updateValueActively);
        this.gradientSelector.setFocusable(true);
        this.gradientSelector.keepPopupAcrossModeDropdown(gradientSelector, this::hide);
        this.gradientSelector.addEventListener(UIEvents.LAYOUT_CHANGED, e -> gradientSelector.adaptPositionToScreen());
        this.gradientSelector.addChild(createResourceButtons());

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

        this.gradientSelector.setValue(value, false);
        this.frame = new PopupFrame(gradientSelector, "photon.gradient_popup", "photon.popup.gradient", 100, 40, true);
        this.frame.closeOnBlur(() -> keepOpen, this::hide);
    }

    protected UIElement createResourceButtons() {
        return new UIElement().layout(layout -> {
            layout.widthPercent(100);
            layout.flexDirection(FlexDirection.ROW);
            layout.justifyContent(AlignContent.FLEX_END);
            layout.gapAll(2);
            layout.marginTop(2);
        }).addChildren(
                ResourceDialogs.iconButton(Icons.IMPORT, "photon.resource.load_from_resource", this::onLoadFromResource)
                        .layout(layout -> {
                            layout.width(14);
                            layout.height(14);
                        }),
                ResourceDialogs.iconButton(Icons.SAVE, "photon.resource.save_to_resource", this::onSaveToResource)
                        .layout(layout -> {
                            layout.width(14);
                            layout.height(14);
                        }));
    }

    protected void onLoadFromResource(UIEvent event) {
        keepOpen = true;
        holdOpen(ResourceDialogs.showLoadDialog(GradientResource.INSTANCE, getModularUI(), event.x, event.y, this::applyResource));
    }

    protected void onSaveToResource(UIEvent event) {
        keepOpen = true;
        holdOpen(ResourceDialogs.showSaveDialog(GradientResource.INSTANCE, getModularUI(), event.x, event.y,
                () -> new GradientResource.Gradients(gradientSelector.getValue().copy()).setHDR(hdr).setModes(getMode(), GradientMode.Blend)));
    }

    public GradientMode getMode() {
        return mode == null ? GradientMode.Blend : mode.get();
    }

    protected void applyResource(GradientResource.Gradients gradients) {
        if (value == null || !accepts(gradients)) return;
        if (mode != null && mode.get() != gradients.mode0) {
            mode.setter().accept(gradients.mode0);
        }
        onValueUpdatePassively(gradients.gradient0.copy());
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

    @Override
    protected void onValueUpdatePassively(GradientColor newValue) {
        if (newValue == null) newValue = defaultValue;
        if (newValue.equals(value)) return;
        super.onValueUpdatePassively(newValue);
        this.gradientSelector.setValue(newValue, false);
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
            frame.open(mui.ui.rootElement, colorPreview, Math.clamp(colorPreview.getSizeWidth(), 100, 150), 0);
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
        var mode = getMode();
        // render color bar
        var mat = graphics.pose().last().pose();
        var buffer = graphics.bufferSource().getBuffer(LDLibRenderTypes.guiOverlay());
        RenderSystem.disableDepthTest();

        GradientColorTexture.drawGradient(mat, buffer, x, y, width, height, gradientColor, mode);
        GradientColorTexture.drawGradient(mat, buffer, x, y - 1, width, 1, gradientColor, mode);
        GradientColorTexture.drawGradient(mat, buffer, x, y + height, width, 1, gradientColor, mode);

        DrawerHelper.drawSolidRect(graphics, x - 1, y, 1, height, mode.getColor(gradientColor, 0));
        DrawerHelper.drawSolidRect(graphics, x + width, y, 1, height, mode.getColor(gradientColor, 1));
    }

}
