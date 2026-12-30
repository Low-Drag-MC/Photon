package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.uitest.live.LiveReloadEvent;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.PhotonClientProxy;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = Photon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.GAME)
public final class LiveReload {
    private static final String KERNELS = "assets/photon/shaders/compute/";

    private LiveReload() {
    }

    @SubscribeEvent
    public static void onLiveReload(LiveReloadEvent event) {
        PhotonClientProxy.forgetLoaded();
        event.changedResources().stream().filter(path -> path.startsWith(KERNELS)).forEach(event::handle);
    }
}
