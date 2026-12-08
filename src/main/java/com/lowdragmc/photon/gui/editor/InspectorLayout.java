package com.lowdragmc.photon.gui.editor;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.style.Stylesheet;

/**
 * How the inspector's rows behave when the panel is narrow: a label gives way to its value, which keeps at least
 * {@link #VALUE_MIN_WIDTH}, and a cut label or group title scrolls on hover. Values that lay out their own parts
 * (a vector's x/y/z) stack them as they get narrower. Only the inspector's own rows, and only layout, as a
 * stylesheet local to the inspector, so every theme keeps its looks.
 * <p>
 * Rows never wrap: a wrapping row gives a value that wraps itself (the vectors) the height of a single line.
 * <p>
 * 26.1: {@code clip: scissor} — LDLib2 26.1 has no {@code overflow}, and an unknown property is dropped.
 */
public final class InspectorLayout {
    public static final String CLASS = "__photon-inspector__";
    /** The least width a value keeps beside its label. */
    public static final float VALUE_MIN_WIDTH = 40;

    public static final Stylesheet STYLESHEET = Stylesheet.parse("""
            .__photon-inspector__ .__configurator-group_container__ > * > .__configurator_line__ > .__configurator_inline__ {
              min-width: %s;
            }
            .__photon-inspector__ .__configurator-group_container__ > * > .__configurator_line__ > .__configurator_label__ {
              flex-shrink: 1;
              clip: scissor;
              text-wrap: hover-roll;
            }
            .__photon-inspector__ .__configurator-group_container__ > .__configurator-group__ > .__configurator_line__ > .__configurator_inline__ {
              min-width: 0;
            }
            """.formatted((int) VALUE_MIN_WIDTH));

    private InspectorLayout() {
    }

    public static void install(UIElement inspector) {
        inspector.addClass(CLASS).addLocalStylesheet(STYLESHEET);
    }
}
