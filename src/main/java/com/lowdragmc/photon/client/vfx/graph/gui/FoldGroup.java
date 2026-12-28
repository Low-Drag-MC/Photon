package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Rows that are made when they are first shown, and stay folded or not while what is around them is made anew. */
final class FoldGroup extends ConfiguratorGroup {
    private final Map<Object, Boolean> folded;
    private final Object key;
    @Nullable
    private Consumer<ConfiguratorGroup> rows;

    /** @param key what it is remembered by: others can have the same title */
    FoldGroup(Component title, Object key, boolean open, Map<Object, Boolean> folded, Consumer<ConfiguratorGroup> rows) {
        super("", true);
        setLabel(title);
        this.folded = folded;
        this.key = key;
        this.rows = rows;
        // or else the inspector would fold it like the last one of this title
        setCanCollapse(false);
        setCollapse(folded.getOrDefault(key, !open));
    }

    @Override
    protected void onLineContainerClick(UIEvent event) {
        if (event.button != 0 || event.bubbleListeners.size() > 1) return;
        setCollapse(!isCollapse());
        folded.put(key, isCollapse());
    }

    @Override
    public ConfiguratorGroup setCollapse(boolean collapse) {
        if (!collapse && rows != null) {
            var make = rows;
            rows = null;
            make.accept(this);
        }
        return super.setCollapse(collapse);
    }
}
