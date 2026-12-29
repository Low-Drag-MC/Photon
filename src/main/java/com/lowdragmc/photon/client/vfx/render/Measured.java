package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;

/** An output whose particles tell how far it reaches. */
public interface Measured {
    VFXInstance instance();

    CompiledVFX.Output output();

    VFXOutputSetting.Runtime renderer();

    VFXProgram.SystemProgram system();

    VFXInstance.SystemState state();
}
