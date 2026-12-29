package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.gameobject.emitter.Emitter;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.PhotonFXRenderPass;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.graph.context.OutputContext;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXMeter;
import com.lowdragmc.photon.client.vfx.smoke.SmokeGrid;
import java.util.function.Function;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

/** One smoke output of one playing effect. The {@link SmokeGrid} it shows belongs to the instance. */
public final class VFXOutputSmoke implements IParticle {
    private final VFXInstance instance;
    private final int systemIndex;
    private final CompiledVFX.Output output;
    private final VFXOutputSetting.Runtime renderer;
    private final SmokePass pass;
    private final Emitter owner;
    @Nullable
    private ObjectFrame frame;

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

    /** Null while there is nothing to show. */
    @Nullable
    VFXMeter meter() {
        return instance.systems().isEmpty() ? null : instance.systems().get(systemIndex).meter();
    }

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
