package com.lowdragmc.photon.client.gameobject.emitter.data.number.curve;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.configurator.ui.SelectorConfigurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ValueConfigurator;
import com.lowdragmc.lowdraglib2.gui.texture.DynamicTexture;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.CurveCanvas;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.PopupFrame;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.style.StyleOrigin;
import com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites;
import com.lowdragmc.photon.gui.editor.resource.CurveResource;
import com.lowdragmc.photon.gui.editor.resource.ResourceDialogs;
import org.jetbrains.annotations.Nullable;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import dev.vfyjxf.taffy.style.TaffyPosition;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nonnull;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class CurveConfigurator extends ValueConfigurator<Curve> {
    public final UIElement boundContainer = new UIElement();
    public final TextField upperBound = new TextField();
    public final TextField lowerBound = new TextField();
    public final UIElement dialog = new UIElement();
    public final CurveGraph curveGraph = new CurveGraph();
    public final UIElement curvePreview = new UIElement();
    public final PopupFrame frame;
    // keep the floating editor open while a resource load/save dialog is on top
    protected boolean keepOpen = false;

    public CurveConfigurator(String name, Supplier<Curve> supplier, Consumer<Curve> onUpdate, @Nonnull Curve defaultValue, boolean forceUpdate) {
        super(name, supplier, onUpdate, defaultValue, forceUpdate);
        if (value == null) {
            value = defaultValue;
        }

        upperBound.setNumbersOnlyFloat(value.getMin(), value.getMax());
        upperBound.setText(value.getUpper() + "");
        upperBound.setTextResponder(text -> {
            value.setUpper(Mth.clamp(Float.parseFloat(text), value.getMin(), value.getMax()));
            updateValue();
        });
        upperBound.layout(layout -> {
            layout.widthPercent(100);
            layout.positionType(TaffyPosition.ABSOLUTE);
            layout.top( 0);
        });
        lowerBound.setNumbersOnlyFloat(value.getMin(), value.getMax());
        lowerBound.setText(value.getLower() + "");
        lowerBound.setTextResponder(text -> {
            value.setLower(Mth.clamp(Float.parseFloat(text), value.getMin(), value.getMax()));
            updateValue();
        });
        lowerBound.layout(layout -> {
            layout.widthPercent(100);
            layout.positionType(TaffyPosition.ABSOLUTE);
            layout.bottom( 0);
        });

        this.curveGraph.setOnCurveChangeListener(curves -> updateValue());
        this.curveGraph.setRange(new CurveCanvas.Range() {
            @Override
            public float lower() {
                return value.getLower();
            }

            @Override
            public float upper() {
                return value.getUpper();
            }

            @Override
            public float min() {
                return value.getMin();
            }

            @Override
            public float max() {
                return value.getMax();
            }

            @Override
            public boolean set(float lower, float upper) {
                if (!boundContainer.isDisplayed()) return false;
                value.setLower(lower);
                value.setUpper(upper);
                refreshBounds();
                return true;
            }
        });

        inlineContainer.addChildren(curvePreview.layout(layout -> {
            layout.height(14);
            layout.paddingAll(3);
        }).style(style -> style.backgroundTexture(Sprites.RECT_RD_SOLID))
                .moveInlineAsDefault()
                .addClass("configurator_preview_bg")
                .addChildren(new UIElement()
                        .layout(layout -> layout.heightPercent(100))
                        .style(style -> style.backgroundTexture(DynamicTexture.of(() -> new CurveTexture(value::sampleY))))
                        .addEventListener(UIEvents.MOUSE_DOWN, this::onClick)));

        this.curveGraph.setValue(value.getCurves(), false);
        this.curveGraph.setPreWrap(() -> value.getPreWrap());
        this.curveGraph.setPostWrap(() -> value.getPostWrap());

        this.dialog.style(style -> {
            style.zIndex(1);
            style.setPipelineState(StyleOrigin.DEFAULT);
            style.backgroundTexture(Sprites.BORDER);
            style.setPipelineState(StyleOrigin.INLINE);
        }).addClass("panel_bg");
        this.dialog.layout(layout -> {
            layout.positionType(TaffyPosition.ABSOLUTE);
            layout.paddingAll(4);
            layout.gapAll(3);
        }).addChildren(curveGraph.tools, new UIElement().layout(layout -> {
            layout.flexDirection(FlexDirection.ROW);
            layout.widthPercent(100);
            layout.flex(1);
        }).addChildren(boundContainer.layout(layout -> {
            layout.heightPercent(100);
            layout.width(40);
            layout.marginRight(2);
        }).addChildren(upperBound, lowerBound), curveGraph.layout(layout -> {
            layout.heightPercent(100);
            layout.flex(1);
        }), createResourceButtons()), createWrapRow());
        this.dialog.setFocusable(true);
        this.dialog.moveInlineAsDefault().addClass("panel_bg");
        this.frame = new PopupFrame(dialog, "photon.curve_popup", "photon.popup.curve", 250, 150, false);
        this.frame.closeOnBlur(() -> keepOpen, this::hide);
    }

    /** The before-first-key and after-last-key wrap modes, under the graph. */
    protected UIElement createWrapRow() {
        return createWrapRow(() -> value.getPreWrap(), wrap -> {
            value.setPreWrap(wrap);
            updateValue();
        }, () -> value.getPostWrap(), wrap -> {
            value.setPostWrap(wrap);
            updateValue();
        });
    }

    static UIElement createWrapRow(Supplier<CurveWrap> pre, Consumer<CurveWrap> setPre,
                                   Supplier<CurveWrap> post, Consumer<CurveWrap> setPost) {
        return new UIElement().layout(layout -> {
            layout.flexDirection(FlexDirection.ROW);
            layout.wrap(FlexWrap.WRAP);
            layout.widthPercent(100);
            layout.gapAll(4);
            layout.setFlexShrink(0);
        }).addClass("__photon-curve_wrap-row__").addChildren(
                wrapSelector("photon.curve.pre_wrap", pre, setPre),
                wrapSelector("photon.curve.post_wrap", post, setPost));
    }

    private static SelectorConfigurator<CurveWrap> wrapSelector(String label, Supplier<CurveWrap> getter, Consumer<CurveWrap> setter) {
        var selector = new SelectorConfigurator<>(label, getter, setter, CurveWrap.Clamp, true,
                List.of(CurveWrap.values()), wrap -> "photon.curve.wrap." + wrap.name().toLowerCase(Locale.ROOT));
        selector.setTips(label + ".tips");
        selector.layout(layout -> {
            layout.flex(1);
            layout.minWidth(90);
        });
        selector.setPastable(type -> false, pasted -> {});
        return selector;
    }

    @Override
    protected void onDropObject(@NotNull Object object) {
        if (object instanceof CurveResource.Curves curves) {
            if (value == null) return;
            value.getCurves().deserializeNBT(Platform.getFrozenRegistry(), curves.curves0.serializeNBT(Platform.getFrozenRegistry()));
            this.curveGraph.setValue(value.getCurves(), false);
            updateValue();
        } else {
            super.onDropObject(object);
        }
    }

    @Override
    protected boolean canDropObject(@Nonnull Object object) {
        return object instanceof CurveResource.Curves || super.canDropObject(object);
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
        holdOpen(ResourceDialogs.showLoadDialog(CurveResource.INSTANCE, getModularUI(), event.x, event.y, curves -> {
            if (value == null) return;
            value.getCurves().deserializeNBT(Platform.getFrozenRegistry(), curves.curves0.serializeNBT(Platform.getFrozenRegistry()));
            this.curveGraph.setValue(value.getCurves(), false);
            updateValue();
        }));
    }

    protected void onSaveToResource(UIEvent event) {
        keepOpen = true;
        holdOpen(ResourceDialogs.showSaveDialog(CurveResource.INSTANCE, getModularUI(), event.x, event.y,
                () -> new CurveResource.Curves(curveGraph.getValue().copy())));
    }

    private void holdOpen(@Nullable Dialog sub) {
        if (sub == null) {
            keepOpen = false;
            return;
        }
        sub.setOnClose(() -> {
            keepOpen = false;
            this.dialog.focus();
        });
    }

    public CurveConfigurator disableBoundField() {
        boundContainer.setDisplay(false);
        return this;
    }

    @Override
    protected void onValueUpdatePassively(Curve newValue) {
        if (newValue == null) newValue = defaultValue;
        if (newValue == value || newValue.equals(value)) return;
        super.onValueUpdatePassively(newValue);
        this.curveGraph.setValue(newValue.getCurves(), false);
        refreshBounds();
    }

    private void refreshBounds() {
        upperBound.setText(value.getUpper() + "", false);
        lowerBound.setText(value.getLower() + "", false);
    }

    public void show() {
        var parent = this.dialog.getParent();
        if (parent != null) {
            return;
        }
        var mui = getModularUI();
        if (mui != null) {
            frame.open(mui.ui.rootElement, curvePreview, Math.max(curvePreview.getSizeWidth(), 360), 210);
            this.dialog.focus();
        }
    }

    public void hide() {
        var parent = this.dialog.getParent();
        if (parent != null) {
            parent.removeChild(this.dialog);
        }
    }

    protected void onClick(UIEvent event) {
        if (this.dialog.getParent() != null) {
            hide();
        } else {
            show();
        }
    }

}
