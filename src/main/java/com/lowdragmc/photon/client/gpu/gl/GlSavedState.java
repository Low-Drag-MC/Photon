package com.lowdragmc.photon.client.gpu.gl;

import static org.lwjgl.opengl.GL30C.*;
import static org.lwjgl.opengl.GL31C.*;
import static org.lwjgl.opengl.GL32C.glGetInteger64i;
import static org.lwjgl.opengl.GL42C.*;
import static org.lwjgl.opengl.GL43C.*;

import com.lowdragmc.photon.client.gpu.CommandList;
import java.util.BitSet;

/**
 * What a list is about to change, to put back afterwards. A shader pack keeps its own storage buffers and images bound
 * from one draw to the next, and other mods their uniform blocks, so every indexed binding the list touches is saved.
 * The texture units it uses are above everyone else's and are not.
 */
final class GlSavedState {
    private record Indexed(int target, int index, int buffer, long offset, long size) {
        void restore() {
            if (buffer == 0 || size == 0) {
                glBindBufferBase(target, index, buffer);
            } else {
                glBindBufferRange(target, index, buffer, offset, size);
            }
        }
    }

    private record Image(int unit, int texture, int level, boolean layered, int layer, int access, int format) {
        void restore() {
            glBindImageTexture(unit, glIsTexture(texture) ? texture : 0, level, layered, layer, access, format);
        }
    }

    private final int program = glGetInteger(GL_CURRENT_PROGRAM);
    private final int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
    private final int storageBuffer = glGetInteger(GL_SHADER_STORAGE_BUFFER_BINDING);
    private final int uniformBuffer = glGetInteger(GL_UNIFORM_BUFFER_BINDING);
    private final int indirectBuffer = glGetInteger(GL_DISPATCH_INDIRECT_BUFFER_BINDING);
    private final Indexed[] indexed;
    private final Image[] images;

    GlSavedState(CommandList list) {
        var storages = new BitSet();
        var uniforms = new BitSet();
        var units = new BitSet();
        for (var command : list.commands()) {
            if (!(command instanceof CommandList.Dispatch dispatch)) continue;
            for (var storage : dispatch.storages()) storages.set(storage.binding());
            for (var uniform : dispatch.uniforms()) uniforms.set(uniform.binding());
            for (var image : dispatch.images()) units.set(image.unit());
        }
        indexed = new Indexed[storages.cardinality() + uniforms.cardinality()];
        int at = 0;
        for (int i = storages.nextSetBit(0); i >= 0; i = storages.nextSetBit(i + 1)) {
            indexed[at++] = new Indexed(GL_SHADER_STORAGE_BUFFER, i, glGetIntegeri(GL_SHADER_STORAGE_BUFFER_BINDING, i),
                    glGetInteger64i(GL_SHADER_STORAGE_BUFFER_START, i), glGetInteger64i(GL_SHADER_STORAGE_BUFFER_SIZE, i));
        }
        for (int i = uniforms.nextSetBit(0); i >= 0; i = uniforms.nextSetBit(i + 1)) {
            indexed[at++] = new Indexed(GL_UNIFORM_BUFFER, i, glGetIntegeri(GL_UNIFORM_BUFFER_BINDING, i),
                    glGetInteger64i(GL_UNIFORM_BUFFER_START, i), glGetInteger64i(GL_UNIFORM_BUFFER_SIZE, i));
        }
        images = units.stream().mapToObj(i -> new Image(i, glGetIntegeri(GL_IMAGE_BINDING_NAME, i), glGetIntegeri(GL_IMAGE_BINDING_LEVEL, i),
                glGetIntegeri(GL_IMAGE_BINDING_LAYERED, i) != 0, glGetIntegeri(GL_IMAGE_BINDING_LAYER, i),
                glGetIntegeri(GL_IMAGE_BINDING_ACCESS, i), glGetIntegeri(GL_IMAGE_BINDING_FORMAT, i))).toArray(Image[]::new);
    }

    void restore() {
        for (var binding : indexed) binding.restore();
        for (var image : images) image.restore();
        // the indexed binds move the plain bindings along
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, storageBuffer);
        glBindBuffer(GL_UNIFORM_BUFFER, uniformBuffer);
        glBindBuffer(GL_DISPATCH_INDIRECT_BUFFER, indirectBuffer);
        glActiveTexture(activeTexture);
        glUseProgram(program);
    }
}
