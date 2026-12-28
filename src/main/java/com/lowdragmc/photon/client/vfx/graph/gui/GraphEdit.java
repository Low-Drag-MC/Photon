package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.command.UndoableGraphCommand;
import net.minecraft.network.chat.Component;

final class GraphEdit extends UndoableGraphCommand {
    private final Component name;
    private final Runnable change;

    GraphEdit(String name, Runnable change) {
        this.name = Component.translatable(name);
        this.change = change;
    }

    @Override
    public void execute() {
        change.run();
    }

    @Override
    public Component getCommandName() {
        return name;
    }
}
