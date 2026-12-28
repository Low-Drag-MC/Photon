package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scene;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.IGraphTool;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.TrackedDummyWorld;
import com.lowdragmc.photon.client.FXSceneOptions;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.gui.editor.FXProjectEffectExecutor;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** Plays the graph as it is being edited, on a small platform of its own, over and over. */
public class VFXPreviewTool extends UIElement implements IGraphTool {
    private static final int RANGE = 3;
    /** Ticks between the end of an effect and its next start. */
    private static final int PAUSE = 20;

    private final TrackedDummyWorld level = new TrackedDummyWorld();
    private final PhotonParticleManager particles = new PhotonParticleManager(FXSceneOptions.DEFAULT);
    private final FXProjectEffectExecutor executor = new FXProjectEffectExecutor(level);
    private final Label count = new Label();
    private VFXConfig config = new VFXConfig();
    @Nullable
    private VFXPrograms.Entry shown;
    @Nullable
    private FXRuntime runtime;
    private int over;

    /** An emitter that plays what is shown rather than a graph of the library. */
    private final class Subject extends VFXEmitter {
        private Subject(VFXConfig config) {
            super(config);
        }

        @Override
        @Nullable
        protected VFXPrograms.Entry program() {
            return shown;
        }

        @Override
        public VFXEmitter shallowCopy() {
            return new Subject(config);
        }
    }

    public VFXPreviewTool() {
        addClass("__vfx-preview-tool__");
        Style.defaultPipeline(getLayout(), layout -> layout.widthPercent(100).heightPercent(100));
        Style.defaultPipeline(getStyle(), style -> style.backgroundTexture(IGuiTexture.EMPTY));
        level.setParticleManager(particles);
        particles.setLevel(level);
        var blocks = new ArrayList<BlockPos>();
        for (int x = -RANGE; x <= RANGE; x++) {
            for (int z = -RANGE; z <= RANGE; z++) {
                var pos = new BlockPos(x, 0, z);
                blocks.add(pos);
                level.setBlockAndUpdate(pos, ((x + z & 1) == 0 ? Blocks.GRAY_CONCRETE : Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState());
            }
        }
        var scene = new Scene();
        scene.createScene(level).setTickWorld(true).useCacheBuffer();
        scene.setRenderedCore(blocks, null, false);
        scene.setCenter(new Vector3f(0.5f, 2f, 0.5f));
        scene.setZoom(6);
        scene.setCameraYawAndPitch(45, 20);
        Style.defaultPipeline(scene.getLayout(), layout -> layout.widthPercent(100).heightPercent(100));

        var restart = new Button();
        restart.setText("photon.vfx.preview.restart");
        restart.setOnClick(event -> play());
        Style.defaultPipeline(restart.getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE).right(2).bottom(2).height(12));
        count.setText("photon.vfx.preview.nothing");
        Style.defaultPipeline(count.getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(2).top(2).height(12));
        addChildren(scene, count, restart);
    }

    @Override
    public Component getTitle() {
        return Component.translatable("photon.vfx.preview");
    }

    /** Plays {@code entry} from the start, drawn and fed as {@code config} says. */
    public void show(@Nullable VFXPrograms.Entry entry, VFXConfig config) {
        shown = entry;
        this.config = config;
        play();
    }

    private void play() {
        stop();
        if (shown == null) return;
        over = 0;
        var fx = new FX();
        fx.getFxData().objects().add(new Subject(config));
        executor.reset();
        runtime = fx.createRuntime();
        runtime.root.updatePos(new Vector3f(0.5f, 1.5f, 0.5f));
        runtime.emit(executor);
        particles.play();
    }

    private void stop() {
        if (runtime != null) runtime.destroy(true);
        runtime = null;
        count.setText("photon.vfx.preview.nothing");
        particles.clear();
    }

    @Nullable
    public VFXEmitter emitter() {
        if (runtime == null) return null;
        for (var object : runtime.objects.values()) {
            if (object instanceof VFXEmitter emitter) return emitter;
        }
        return null;
    }

    @Override
    public void screenTick() {
        super.screenTick();
        if (runtime == null) return;
        if (!runtime.isAlive() && ++over > PAUSE) play();
        var emitter = emitter();
        var instance = emitter == null ? null : emitter.instance();
        count.setText(Component.translatable("photon.vfx.preview.particles", instance == null ? 0 : instance.alive()));
    }

    @Override
    protected void onRemoved() {
        super.onRemoved();
        stop();
    }

    @Override
    protected void onAdded() {
        super.onAdded();
        if (shown != null && runtime == null) play();
    }
}
