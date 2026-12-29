package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXMeter;
import com.lowdragmc.photon.client.vfx.runtime.VFXScheduler;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import java.util.function.Function;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

/** One smoke output of one playing effect. The {@link SmokeGrid} it shows belongs to the instance. */
public final class VFXOutputSmoke implements IParticle, VFXScheduler.FrameWork {
    private final VFXInstance instance;
    private final int systemIndex;
    private final CompiledVFX.Output output;
    private final VFXOutputSetting.Runtime renderer;
    private final SmokePass pass;
    private final Emitter owner;
    @Nullable
    private ObjectFrame frame;
    /** What its lamps were found out for in this frame. */
    @Nullable
    private SmokeGrid lit;

    public VFXOutputSmoke(VFXInstance instance, int systemIndex, CompiledVFX.Output output, VFXOutputSetting.Runtime renderer, Emitter owner) {
        this.instance = instance;
        this.systemIndex = systemIndex;
        this.output = output;
        this.renderer = renderer;
        this.pass = new SmokePass(renderer);
        this.owner = owner;
    }

    public CompiledVFX.Output output() {
        return output;
    }

    public VFXOutputSetting.Runtime renderer() {
        return renderer;
    }

    public void preload() {
        SmokeGrid.preload(instance.program().systems().get(systemIndex), output);
    }

    public void frame(ObjectFrame frame) {
        this.frame = frame;
    }

    @Nullable
    ObjectFrame frame() {
        return frame;
    }

    @Nullable
    VFXMeter meter() {
        var owner = owner();
        return owner == null ? null : owner.meter();
    }

    /** Asks for its light in the frame about to be drawn. */
    void request() {
        lit = null;
        VFXScheduler.afterSteps(this);
    }

    /** Whether dynamic lights are on it. */
    boolean isLit(SmokeGrid grid) {
        return lit == grid;
    }

    @Override
    public VFXInstance instance() {
        return instance;
    }

    @Override
    @Nullable
    public VFXInstance.SystemState owner() {
        return instance.systems().isEmpty() ? null : instance.systems().get(systemIndex);
    }

    @Override
    public void record(CommandList commands, VFXScheduler.Recorder recorder) {
        var grid = grid();
        if (grid != null && frame != null && grid.light(commands, frame.pose(), recorder.camera())) lit = grid;
    }

    @Override
    public void failed() {
        lit = null;
    }

    /** Null while there is nothing to show. */
    @Nullable
    public SmokeGrid grid() {
        if (instance.systems().isEmpty()) return null;
        var grid = instance.systems().get(systemIndex).smoke(output);
        return grid != null && grid.isVisible() ? grid : null;
    }

    boolean isFullBright() {
        return output.lighting().equals(OutputContext.LIGHT_FULL);
    }

    @Override
    public PhotonFXRenderPass getRenderType() {
        return pass;
    }

    @Override
    public RandomSource getRandomSource() {
        return owner.getRandomSource();
    }

    @Override
    public boolean isRemoved() {
        return false;
    }

    @Override
    public float getT() {
        return owner.getT();
    }

    @Override
    public float getT(float partialTicks) {
        return owner.getT(partialTicks);
    }

    @Override
    public float getMemRandom(Object object) {
        return owner.getMemRandom(object);
    }

    @Override
    public float getMemRandom(Object object, Function<RandomSource, Float> randomFunc) {
        return owner.getMemRandom(object, randomFunc);
    }

    @Override
    public void updateTick(float dt) {
    }
}
