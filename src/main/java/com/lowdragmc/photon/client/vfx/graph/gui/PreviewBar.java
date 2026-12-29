package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Slider;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXPreviewTool.Motion;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import java.util.Locale;
import java.util.function.Consumer;
import lombok.Getter;
import net.minecraft.network.chat.Component;

/** Below the preview: how it plays, and where in the effect it is. */
@Getter
public final class PreviewBar extends UIElement {
    /** Seconds the line is long at first, and at most: it grows with what was played, until that is known to end. */
    private static final float SHORT = 5, LONG = 80;
    private static final float[] SPEEDS = {0.1f, 0.25f, 0.5f, 1, 2};
    private static final float[] REPEATS = {1, 2, 5, 10};

    private final VFXPreviewTool preview;
    private final Button restartButton = button(PhotonIcons.TRANSPORT_TO_START, "photon.vfx.preview.restart");
    private final Button pauseButton = button(PhotonIcons.TRANSPORT_PAUSE, "photon.vfx.preview.pause");
    private final Button stepButton = button(PhotonIcons.TRANSPORT_STEP_FORWARD, "photon.vfx.preview.step");
    private final Button optionsButton = button(Icons.SETTINGS, "photon.vfx.preview.options");
    private final Slider slider = new Slider.Horizontal();
    private final Label time = EditorParts.text(Component.empty(), EditorParts.TEXT);

    PreviewBar(VFXPreviewTool preview) {
        this.preview = preview;
        addClass("__vfx-preview-bar__");
        Style.defaultPipeline(getLayout(), layout -> layout.widthPercent(100).height(14).flexShrink(0).flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER).gapAll(1).paddingHorizontal(1));
        restartButton.setOnClick(event -> preview.play());
        pauseButton.setOnClick(event -> preview.setPaused(!preview.isPaused()));
        stepButton.setOnClick(event -> preview.step());
        optionsButton.setOnClick(this::openOptions);
        slider.setRange(0, SHORT);
        slider.setOnValueChanged(preview::seek);
        slider.addClass("__vfx-preview-bar_time__");
        Style.defaultPipeline(slider.getLayout(), layout -> layout.flex(1).minWidth(0).marginHorizontal(4));
        Style.defaultPipeline(time.getTextStyle(), style -> style.fontSize(7).adaptiveWidth(false).textAlignHorizontal(Horizontal.RIGHT));
        Style.defaultPipeline(time.getLayout(), layout -> layout.width(27));
        addChildren(restartButton, pauseButton, stepButton, slider, time, optionsButton);
    }

    private static Button button(IGuiTexture icon, String tooltip) {
        var button = new Button();
        button.noText().addChild(EditorParts.glyph(icon, 8));
        button.style(style -> style.tooltips(tooltip));
        Style.defaultPipeline(button.getLayout(), layout -> layout.width(14).height(12).flexShrink(0));
        return button;
    }

    void refresh() {
        boolean paused = preview.isPaused();
        pauseButton.select("button > .__white_icon__").toList().forEach(pauseButton::removeChild);
        pauseButton.addChild(EditorParts.glyph(paused ? PhotonIcons.TRANSPORT_PLAY : PhotonIcons.TRANSPORT_PAUSE, 8));
        pauseButton.style(style -> style.tooltips(paused ? "photon.vfx.preview.play" : "photon.vfx.preview.pause"));
    }

    @Override
    public void screenTick() {
        super.screenTick();
        float now = preview.seconds();
        float known = preview.getRepeat() > 0 ? preview.getRepeat() : preview.getEnd();
        float length = known > 0 ? Math.max(1, known) : Math.max(SHORT, slider.getMaxValue());
        while (known == 0 && length < Math.min(now, LONG)) length *= 2;
        if (!slider.isDragging()) {
            if (length != slider.getMaxValue()) slider.setValue(0f, false).setRange(0, length);
            slider.setValue(now, false);
        }
        time.setText(Component.literal(String.format(Locale.ROOT, now < 10 ? "%.2f s" : now < 100 ? "%.1f s" : "%.0f s", now)));
    }

    // ---- options -----------------------------------------------------------------------------

    private void openOptions(UIEvent event) {
        var menu = TreeBuilder.Menu.start();
        for (var name : preview.events()) {
            menu.leaf(Component.translatable("photon.vfx.preview.send", name), () -> preview.send(name));
        }
        if (!preview.events().isEmpty()) menu.crossLine();
        menu.branch("photon.vfx.preview.speed", branch -> {
            for (float speed : SPEEDS) choice(branch, Component.literal("× " + number(speed)), preview.getSpeed() == speed, () -> preview.setSpeed(speed));
        });
        menu.branch("photon.vfx.preview.repeat", branch -> {
            choice(branch, Component.translatable("photon.vfx.preview.repeat.end"), preview.getRepeat() == 0, () -> preview.setRepeat(0));
            for (float seconds : REPEATS) {
                choice(branch, Component.translatable("photon.vfx.preview.repeat.every", number(seconds)), preview.getRepeat() == seconds, () -> preview.setRepeat(seconds));
            }
        });
        menu.branch("photon.vfx.preview.motion", branch -> {
            for (var motion : Motion.values()) {
                choice(branch, Component.translatable("photon.vfx.preview.motion." + motion.name().toLowerCase(Locale.ROOT)), preview.getMotion() == motion, () -> preview.setMotion(motion));
            }
        });
        menu.branch("photon.vfx.preview.creatures", branch -> {
            for (var who : PreviewCreatures.Who.values()) {
                choice(branch, Component.translatable("photon.vfx.preview.creatures." + who.name().toLowerCase(Locale.ROOT)), preview.getCreatures() == who, () -> preview.setCreatures(who));
            }
            branch.crossLine();
            branch.branch("photon.vfx.preview.owner", kinds -> {
                for (var kind : PreviewCreatures.OWNERS) {
                    choice(kinds, kind.getDescription(), preview.getCreatures() == PreviewCreatures.Who.OWNER && preview.getOwnerKind() == kind, () -> preview.setOwnerKind(kind));
                }
            });
            toggle(branch, "photon.vfx.preview.walking", preview.isWalking(), preview::setWalking);
        });
        menu.crossLine();
        toggle(menu, "photon.vfx.preview.starting_over", preview.isStartingOver(), preview::setStartingOver);
        choice(menu, Component.translatable("photon.vfx.preview.fit"), preview.getCamera().isAutomatic(), preview.getCamera()::fit);
        toggle(menu, "photon.vfx.preview.handles", preview.isHandling(), preview::setHandling);
        toggle(menu, "photon.vfx.preview.floor", preview.isFloor(), preview::setFloor);
        toggle(menu, "photon.vfx.preview.room", preview.isRoom(), preview::setRoom);
        toggle(menu, "photon.vfx.preview.night", preview.isNight(), preview::setNight);
        toggle(menu, "photon.vfx.preview.bright", preview.isBright(), preview::setBright);
        menu.crossLine();
        toggle(menu, "photon.vfx.preview.picture", preview.getPicture().isKept(), preview.getPicture()::keep);
        menu.leaf("photon.vfx.preview.seed", preview::useAnotherSeed);
        EditorParts.open(this, menu, event.x, event.y);
    }

    private static String number(float value) {
        return value == (int) value ? Integer.toString((int) value) : Float.toString(value);
    }

    private static void choice(TreeBuilder.Menu menu, Component name, boolean chosen, Runnable choose) {
        menu.leaf(chosen ? Icons.CHECK : IGuiTexture.EMPTY, name, choose);
    }

    private static void toggle(TreeBuilder.Menu menu, String name, boolean on, Consumer<Boolean> set) {
        choice(menu, Component.translatable(name), on, () -> set.accept(!on));
    }
}
