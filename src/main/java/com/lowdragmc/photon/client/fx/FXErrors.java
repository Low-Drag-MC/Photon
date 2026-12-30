package com.lowdragmc.photon.client.fx;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.PhotonConfig;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** What keeps a part of an effect from being seen, said once: in the log and, to those who make effects, in the chat. */
@OnlyIn(Dist.CLIENT)
public final class FXErrors {
    private static final Pattern STAGE = Pattern.compile("^(?:\\S+?_(?:#define \\w+_)*\\.([vf]sh): )+");
    private static final int LONGEST = 400;
    private static final Set<String> SAID = ConcurrentHashMap.newKeySet();

    private FXErrors() {
    }

    /** @param where the resource or the object it is about */
    public static void say(Object where, Component what) {
        var text = Component.literal("[Photon] ").append(Component.translatable("photon.effect_error", where instanceof IResourcePath path ? path.getPathWithType() : String.valueOf(where), what));
        if (!SAID.add(text.getString())) return;
        Photon.LOGGER.error("{}", text.getString());
        if (PhotonConfig.INSTANCE.effectErrorsInChat.get()) Minecraft.getInstance().execute(() -> tell(text));
    }

    public static void say(Object where, String what) {
        say(where, Component.literal(what));
    }

    public static List<String> said() {
        return List.copyOf(SAID);
    }

    /** What the driver said is wrapped in exceptions that only name a file. */
    public static String reason(Throwable e) {
        var reason = "";
        for (var cause = e; cause != null; cause = cause.getCause()) {
            var message = cause.getMessage();
            if (message != null && !message.isBlank()) reason = message.strip();
        }
        // the name of the program goes before what the driver says of it, more than once
        return reason.isEmpty() ? e.getClass().getSimpleName() : STAGE.matcher(reason).replaceFirst("$1: ");
    }

    /** They may be mended: the next time says it again. */
    public static void forget() {
        SAID.clear();
    }

    private static void tell(MutableComponent text) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        var all = text.getString();
        var told = all.length() <= LONGEST ? text : Component.literal(all.substring(0, LONGEST) + " …");
        player.displayClientMessage(told.withStyle(ChatFormatting.RED), false);
    }
}
