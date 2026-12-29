package com.lowdragmc.photon.client.gameobject.emitter.data.number.color;

import com.lowdragmc.lowdraglib2.configurator.ui.SelectorConfigurator;
import com.lowdragmc.lowdraglib2.gui.ui.elements.GradientEditor;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import lombok.Getter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;

import java.util.function.Consumer;

/** LDLib2's {@link GradientEditor} with the {@link GradientMode} of the edited gradient. */
public class GradientColorSelector extends GradientEditor {
    /** Present once {@link #bindMode} bound the edited gradient's {@link GradientMode}. */
    @Nullable
    @Getter
    protected SelectorConfigurator<GradientMode> modeConfigurator;
    @Nullable
    protected GradientMode.Binding modeBinding;

    public GradientColorSelector() {
        this(false);
    }

    /** @param hdr whether the rgb stops hold <b>premultiplied</b> values that may exceed 1 */
    public GradientColorSelector(boolean hdr) {
        super(hdr);
    }

    public GradientMode getMode() {
        return modeBinding == null ? GradientMode.Blend : modeBinding.get();
    }

    /** Adds the mode row on top of the editor, reading and writing the mode through {@code binding}. */
    public GradientColorSelector bindMode(@Nullable GradientMode.Binding binding) {
        if (binding == null || modeBinding != null) return this;
        modeBinding = binding;
        modeConfigurator = new SelectorConfigurator<>("photon.gradient.mode", binding::get, binding.setter(),
                GradientMode.Blend, true, GradientMode.VALUES, mode -> Component.translatable(mode.langKey()).getString());
        modeConfigurator.setTips("photon.gradient.mode.tips");
        addChildAt(modeConfigurator, 0);
        return this;
    }

    @Override
    protected Vector4f sample(float at) {
        return getMode().sample(value, at, new Vector4f());
    }

    @Override
    protected void drawBar(GuiGraphics graphics, float x, float y, float width, float height) {
        drawChecker(graphics, x, y, width, height);
        new GradientColorTexture(value, getMode()).draw(graphics, 0, 0, x, y, width, height, 0);
        graphics.flush();
    }

    @Override
    public GradientColorSelector setOnColorGradientChangeListener(Consumer<GradientColor> listener) {
        super.setOnColorGradientChangeListener(listener);
        return this;
    }

    @Override
    public GradientColorSelector setValue(@Nullable GradientColor value, boolean notify) {
        super.setValue(value, notify);
        return this;
    }
}
