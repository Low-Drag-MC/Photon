package com.lowdragmc.photon.client.bake;

import com.lowdragmc.lowdraglib2.utils.virtuallevel.TrackedDummyWorld;
import com.lowdragmc.photon.client.FXSceneOptions;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.gui.editor.FXProjectEffectExecutor;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Predicate;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** An effect playing where nobody sees it, as fast as whoever has a use for it asks. */
public final class Rehearsal extends PhotonParticleManager implements AutoCloseable {
    /** Where the editor has effects, so that one plays here as it does there. */
    public static final Vector3fc PLACE = new Vector3f(0.5f, 2, 0.5f);

    private final TrackedDummyWorld world = new TrackedDummyWorld();
    private final FXRuntime runtime;
    private boolean closed;
    /** What it is drawn at, instead of the moment of the game. */
    private float partialTick;

    /** @param around has the blocks it can bump into */
    public Rehearsal(FX fx, long seed, @Nullable Level around) {
        super(new FXSceneOptions() {
            @Override
            public boolean isBloomEnabled() {
                return false;
            }

            @Override
            public boolean isEffectsEnabled() {
                return false;
            }
        });
        VFXProgram.setWaiting(true);
        play();
        world.setParticleManager(this);
        setLevel(world);
        if (around instanceof TrackedDummyWorld from) {
            from.getFilledBlocks().longStream().mapToObj(BlockPos::of).forEach(pos -> world.setBlockAndUpdate(pos, from.getBlockState(pos)));
        }
        var executor = new FXProjectEffectExecutor(world);
        executor.setSeed(seed);
        executor.reset();
        runtime = fx.createRuntime();
        runtime.root.updatePos(new Vector3f(PLACE));
        runtime.emit(executor);
    }

    public TrackedDummyWorld world() {
        return world;
    }

    public FXRuntime runtime() {
        return runtime;
    }

    public void setPartialTick(float partialTick) {
        this.partialTick = partialTick;
    }

    public void play(int ticks) {
        try {
            for (int i = 0; i < ticks; i++) {
                // what is drawn lies between the last two
                setFastSimulation(i < ticks - 2);
                tickInternal();
            }
        } finally {
            setFastSimulation(false);
        }
    }

    @Override
    public void render(PoseStack pose, Camera camera, float partialTick, Predicate<ParticleRenderType> types) {
        super.render(pose, camera, this.partialTick, types);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        VFXProgram.setWaiting(false);
        runtime.destroy(true);
        clear();
    }
}
