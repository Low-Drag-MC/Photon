package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.editor.ui.ViewContainer;

final class EditorViews {
    private EditorViews() {}

    /** Brings {@code view} to the front of its dock: the layout an earlier run saved may have another tab over it. */
    static void show(View view) {
        for (var parent = view.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof ViewContainer container) {
                container.selectView(view);
                return;
            }
        }
    }
}
