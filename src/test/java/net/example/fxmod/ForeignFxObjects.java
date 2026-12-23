package net.example.fxmod;

import com.lowdragmc.photon.client.gameobject.EmptyFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.IParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;

/** FX objects as another mod writes them, outside Photon's packages. */
public final class ForeignFxObjects {
    private ForeignFxObjects() {
    }

    /** Written against a Photon without FX space: it knows nothing of a new origin. */
    public static class Unaware extends EmptyFXObject {
    }

    /** Moves what it keeps with a new origin. */
    public static class Aware extends EmptyFXObject {
        public float shiftedX;

        @Override
        protected void shiftFxSpace(float dx, float dy, float dz) {
            super.shiftFxSpace(dx, dy, dz);
            shiftedX += dx;
        }

        /** As an emitter does when it takes in a particle written for an older Photon. */
        public void holdWorldOriginFromNowOn() {
            holdWorldOrigin();
        }
    }

    /** A particle written against a Photon without FX space. */
    public static class OldParticle extends TileParticle {
        public OldParticle(IParticleEmitter emitter, ParticleConfig config) {
            super(emitter, config);
        }
    }

    /** A particle that keeps up with FX space. */
    public static class NewParticle extends TileParticle {
        public NewParticle(IParticleEmitter emitter, ParticleConfig config) {
            super(emitter, config);
        }

        @Override
        public void shiftFxSpace(float dx, float dy, float dz) {
            super.shiftFxSpace(dx, dy, dz);
        }
    }
}
