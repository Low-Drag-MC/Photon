package com.lowdragmc.photon.client.gameobject.particle.renderer;

import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;

/** What {@link ParticleInstanceRenderer} draws and what each instance carries, wherever the settings for it live. */
public interface ParticleInstanceSource {
    /** A mesh, rather than a quad. */
    boolean isModel();

    IModelSource modelSource();

    boolean isShade();

    boolean isUseBlockUV();

    int initialCapacity();

    /** Texels of the {@code PhotonData} record. */
    int dataTexels();

    /** Texels of the {@code PhotonCustomData} record, 0 without one. */
    int customTexels();

    /** Floats after the built-in instance attributes, for shaders that declare channels of their own. */
    default int attribFloats() {
        return 0;
    }

    default void layoutAttribs(int offset, int stride) {
    }

    static ParticleInstanceSource of(ParticleConfig config, ParticleRendererSetting.Runtime renderer) {
        return new ParticleInstanceSource() {
            @Override
            public boolean isModel() {
                return renderer.getRenderMode() == ParticleRendererSetting.Mode.Model;
            }

            @Override
            public IModelSource modelSource() {
                return renderer.getModelSource();
            }

            @Override
            public boolean isShade() {
                return renderer.isShade();
            }

            @Override
            public boolean isUseBlockUV() {
                return renderer.isUseBlockUV();
            }

            @Override
            public int initialCapacity() {
                return config.getMaxParticles();
            }

            @Override
            public int dataTexels() {
                return config.additionalGPUDataSetting.dataTexels();
            }

            @Override
            public int customTexels() {
                return config.additionalGPUDataSetting.hasCustomRecord()
                        ? config.additionalGPUDataSetting.customDataTexels() : 0;
            }

            @Override
            public int attribFloats() {
                return config.additionalGPUDataSetting.attribFloats();
            }

            @Override
            public void layoutAttribs(int offset, int stride) {
                config.additionalGPUDataSetting.layoutAttribs(offset, stride);
            }
        };
    }
}
