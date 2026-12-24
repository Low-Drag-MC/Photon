package com.lowdragmc.photon;

import com.lowdragmc.photon.command.EntityEffectCommand;
import com.lowdragmc.photon.command.FxLocationArgument;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public class PhotonCommonProxy {
    private static final DeferredRegister<SerializableArgument.Type<?>> ARG_TYPES = DeferredRegister.create(Registries.COMMAND_ARGUMENT_TYPE, Photon.MOD_ID);

    static {
        ARG_TYPES.register("fx_location", () -> FxLocationArgument.TYPE);
        ARG_TYPES.register("fx_auto_rotate", () -> EntityEffectCommand.AutoRotateArgument.TYPE);
    }

    public PhotonCommonProxy(IEventBus eventBus) {
        eventBus.addListener(PhotonNetworking::registerPayloads);
        ARG_TYPES.register(eventBus);
        PhotonRegistries.init();
    }
}
