package com.lowdragmc.photon.client.gameobject.emitter.vfx;

import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import dev.vfyjxf.taffy.style.AlignItems;
import java.util.Map;
import java.util.WeakHashMap;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

/** The box an effect has to be seen in: set by hand, recorded once while it plays, or always kept around its particles. */
public class VFXCull extends RendererSetting.Cull {
    /** Ticks a recording goes on for after it last got larger. */
    private static final float SETTLED = 20;
    private static final double PADDING = 0.05;

    @Getter
    @Setter
    @Configurable(name = "VFXConfig.cull.automatic", tips = "photon.vfx.config.cull.automatic")
    protected boolean automatic = false;
    @Nullable
    private Recording recording;

    private static final class Recording {
        private final AABB before;
        /** In ticks, by the object that plays: one can be replaced while this goes on. */
        private final Map<Object, Float> played = new WeakHashMap<>();
        @Nullable
        private AABB box;
        private float since;

        private Recording(AABB before) {
            this.before = before;
        }
    }

    /** Has everything that plays with this config add to the box until it was gone through once. */
    public void record() {
        recording = new Recording(cullBox);
    }

    public boolean isRecording() {
        return recording != null;
    }

    /** Ticks it has been recording for. */
    public float recorded() {
        return recording == null ? 0 : recording.played.values().stream().max(Float::compare).orElse(0f);
    }

    /** @param box from the middle of the object, along the world's axes */
    void include(AABB box, Vector3fc scale) {
        if (recording == null) return;
        double x = divisor(scale.x()), y = divisor(scale.y()), z = divisor(scale.z());
        var own = new AABB(box.minX / x, box.minY / y, box.minZ / z, box.maxX / x, box.maxY / y, box.maxZ / z);
        var grown = recording.box == null ? own : recording.box.minmax(own);
        if (recording.box == null || grown.getSize() > recording.box.getSize() * 1.02) recording.since = 0;
        recording.box = grown;
        cullBox = grown;
    }

    private static double divisor(float scale) {
        return Math.abs(scale) < 1e-4 ? 1 : scale;
    }

    /**
     * @param ticks  that passed for {@code by}
     * @param length how long it plays
     */
    void played(Object by, float ticks, float length) {
        if (recording == null) return;
        recording.since += ticks;
        if (recording.played.merge(by, ticks, Float::sum) >= length && recording.since >= SETTLED) finish();
    }

    /** What {@code by} played has come to its end. */
    void over(Object by) {
        if (recording != null && recording.played.containsKey(by)) finish();
    }

    /** Leaves the box as it is by now, with some room to spare. */
    public void finish() {
        if (recording == null) return;
        var box = recording.box;
        recording = null;
        if (box == null) return;
        box = box.inflate(box.getXsize() * PADDING, box.getYsize() * PADDING, box.getZsize() * PADDING);
        cullBox = new AABB(down(box.minX), down(box.minY), down(box.minZ), -down(-box.maxX), -down(-box.maxY), -down(-box.maxZ));
    }

    private static double down(double value) {
        return Math.floor(value * 10) / 10;
    }

    public void cancel() {
        if (recording == null) return;
        cullBox = recording.before;
        recording = null;
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        super.buildConfigurator(father);
        var row = new Configurator("VFXConfig.cull.record");
        row.setTips("photon.vfx.config.cull.record");
        var button = new Button();
        button.setOnClick(event -> {
            if (isRecording()) {
                finish();
            } else {
                record();
            }
        });
        button.layout(layout -> layout.alignSelf(AlignItems.CENTER));
        row.addInlineChild(button);
        var recorded = new boolean[1];
        Runnable show = () -> {
            button.setText(isRecording() ? Component.translatable("photon.vfx.config.cull.record.stop", "%.1f".formatted(recorded() / 20))
                    : Component.translatable("photon.vfx.config.cull.record.start"));
            if (recorded[0] && !isRecording()) row.notifyChanges();
            recorded[0] = isRecording();
        };
        show.run();
        row.addEventListener(UIEvents.TICK, event -> show.run());
        row.addEventListener(UIEvents.REMOVED, event -> cancel());
        father.addConfigurator(row);
    }
}
