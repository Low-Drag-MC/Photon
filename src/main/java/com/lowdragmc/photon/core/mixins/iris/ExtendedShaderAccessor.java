package com.lowdragmc.photon.core.mixins.iris;

import net.irisshaders.iris.gl.blending.BlendModeOverride;
import net.irisshaders.iris.pipeline.programs.ExtendedShader;
import net.irisshaders.iris.shaderpack.properties.ProgramDirectives;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What a pack declared for a world program: the colortexes it writes and how it blends into them. */
@Mixin(ExtendedShader.class)
public interface ExtendedShaderAccessor {
    /** Colortex numbers, in the order of the program's draw buffers. */
    @Accessor("drawBuffers")
    int[] photon$drawBuffers();

    /** The per-buffer {@code blend.<program>.colortexN} directives; null for a program Iris made up. */
    @Accessor("directives")
    @Nullable ProgramDirectives photon$directives();

    /**
     * The {@code blend.<program>} directive. {@link BlendModeOverride#OFF} means the program <b>overwrites</b> its draw
     * buffers — which is how a pack says "this target holds encoded gbuffer data, not colour you may blend into".
     */
    @Accessor("blendOverride")
    @Nullable BlendModeOverride photon$blendOverride();
}
