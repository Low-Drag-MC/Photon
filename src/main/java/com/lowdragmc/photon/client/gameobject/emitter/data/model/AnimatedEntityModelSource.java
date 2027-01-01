package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.AnimatedGltfModelSource.PhaseSource;
import java.util.Objects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

/** Any number of one kind of entity that walk or fly, each at a point of its own in that: a swarm costs no more than its triangles. */
@OnlyIn(Dist.CLIENT)
@LDLRegisterClient(name = "animated_entity_model", registry = "photon:model_source")
public final class AnimatedEntityModelSource implements IModelSource {
    @Configurable(name = "AnimatedEntityModelSource.entity", tips = "photon.model_source.animated_entity_model.entity.tips")
    private EntityType<?> entity = EntityType.SILVERFISH;
    @Configurable(name = "EntityModelSource.layers", tips = "photon.model_source.entity_model.layers.tips")
    private boolean layers;
    @Configurable(name = "AnimatedEntityModelSource.flies", tips = "photon.model_source.animated_entity_model.flies.tips")
    private boolean flies;
    @Configurable(name = "AnimatedEntityModelSource.speed", tips = "photon.model_source.animated_entity_model.speed.tips")
    private float speed = 2;
    @Configurable(name = "AnimatedGltfModelSource.phaseSource", tips = "photon.model_source.animated_entity_model.phaseSource.tips")
    private PhaseSource phaseSource = PhaseSource.Random;
    @Configurable(name = "AnimatedGltfModelSource.frames", tips = "photon.model_source.animated_gltf_model.frames.tips")
    @ConfigNumber(range = {2, 120})
    private int frames = 16;
    @Configurable(name = "AnimatedEntityModelSource.loop", tips = "photon.model_source.animated_entity_model.loop.tips")
    @ConfigNumber(range = {0, 1200})
    private float loop;

    @Nullable
    private EntityWalk baked;
    @Nullable
    private VertexAnimation animation;

    public AnimatedEntityModelSource() {
    }

    public AnimatedEntityModelSource(EntityType<?> entity) {
        this.entity = entity;
    }

    public AnimatedEntityModelSource setFlies(boolean flies) {
        this.flies = flies;
        return this;
    }

    /** Steps with both legs in a second, or for a phase that is not random, for each unit of that. In the air 1 is as fast as in the game. */
    public AnimatedEntityModelSource setSpeed(float speed) {
        this.speed = speed;
        return this;
    }

    public AnimatedEntityModelSource setPhaseSource(PhaseSource phaseSource) {
        this.phaseSource = phaseSource;
        return this;
    }

    public AnimatedEntityModelSource setLayers(boolean layers) {
        this.layers = layers;
        return this;
    }

    private EntityWalk walk() {
        return EntityWalk.of(new EntityWalk.Key(entity, layers, flies, Math.max(2, frames), Math.max(0, loop)));
    }

    @Override
    public PhotonMesh getMesh() {
        return walk().mesh;
    }

    @Override
    @Nullable
    public VertexAnimation vertexAnimation() {
        var walk = walk();
        if (walk != baked) {
            if (animation != null) animation.dispose();
            baked = walk;
            animation = walk.table == null ? null : new VertexAnimation(walk.table, walk.mesh.vertexCount(), walk.frames);
        }
        if (animation == null) return null;
        float rate = Float.isFinite(speed) ? speed / walk.steps : 0;
        if (flies && phaseSource == PhaseSource.Random && walk.ticks > 0) rate = speed * 20 / walk.ticks;
        switch (phaseSource) {
            case Random -> animation.setPhase((float) Mth.positiveModulo(AnimatedGltfModelSource.seconds() * rate, 1.0), 1, 0, true, false);
            case Lifetime -> animation.setPhase(0, 0, rate, true, false);
            case Custom -> animation.setPhase(0, 0, rate, true, false, true);
        }
        return animation;
    }

    /** Moves as this does. */
    private record Textured(AnimatedEntityModelSource source, PhotonMesh mesh, ModelTexture own) implements IModelSource {
        @Override
        public PhotonMesh getMesh() {
            return mesh;
        }

        @Override
        @Nullable
        public VertexAnimation vertexAnimation() {
            return source.vertexAnimation();
        }

        @Override
        public int texture() {
            return own.id();
        }

        @Override
        public void invalidate() {
            source.invalidate();
        }

        @Override
        public IModelSource copy() {
            return this;
        }
    }

    @Override
    public IModelSource textured() {
        var walk = walk();
        if (walk.mesh.isEmpty()) return this;
        var textured = ModelTexture.of(walk.mesh, walk.textures);
        return new Textured(this, textured.mesh(), textured.texture());
    }

    @Override
    public void invalidate() {
        EntityForm.clear();
    }

    @Override
    public IModelSource copy() {
        var copy = new AnimatedEntityModelSource(entity);
        copy.layers = layers;
        copy.flies = flies;
        copy.speed = speed;
        copy.phaseSource = phaseSource;
        copy.frames = frames;
        copy.loop = loop;
        return copy;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AnimatedEntityModelSource other && entity == other.entity && layers == other.layers && flies == other.flies
                && speed == other.speed && phaseSource == other.phaseSource && frames == other.frames && loop == other.loop;
    }

    @Override
    public int hashCode() {
        return Objects.hash(entity, layers, flies, speed, phaseSource, frames, loop);
    }
}
