package com.lowdragmc.photon.client.vfx.data;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuTexture;
import org.joml.Matrix4f;

/** Depth and colour of the frame so far. What kernels can do with them is in {@code vfx/scene.glsl}. */
public enum SceneData implements VFXData {
    INSTANCE;

    private static final Std140Layout BLOCK = new Std140Layout()
            .add("pd_sceneToClip", GlslType.MAT4)
            .add("pd_sceneFromClip", GlslType.MAT4)
            .add("pd_scenePart", GlslType.VEC4)
            .add("pd_sceneEye", GlslType.VEC3)
            .add("pd_sceneScale", GlslType.FLOAT)
            .add("pd_sceneForward", GlslType.VEC3)
            .add("pd_sceneThere", GlslType.INT);

    @Override
    public int uniforms() {
        return 1;
    }

    @Override
    public int textures() {
        return 2;
    }

    @Override
    public String declare(Slots slots) {
        return BLOCK.declare("PD_Scene", slots.uniform())
                + "layout(binding = " + slots.texture() + ") uniform sampler2D pd_sceneDepthTexture;\n"
                + "layout(binding = " + (slots.texture() + 1) + ") uniform sampler2D pd_sceneColorTexture;\n"
                + "#moj_import <photon:vfx/sweep.glsl>\n#moj_import <photon:vfx/scene.glsl>\n";
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        var scene = context.scene();
        var view = context.view();
        kernel.uniform(slots.uniform(), commands.uniforms(BLOCK.size(), (buffer, base) -> {
            var clip = view.clipFrom(context.origin());
            BLOCK.put(buffer, base, "pd_sceneToClip", clip.get(new float[16]));
            BLOCK.put(buffer, base, "pd_sceneFromClip", clip.invert(new Matrix4f()).get(new float[16]));
            var eye = view.from(context.origin());
            BLOCK.put(buffer, base, "pd_sceneEye", eye.x, eye.y, eye.z);
            var part = scene == null ? VFXScene.ALL : scene.part();
            BLOCK.put(buffer, base, "pd_scenePart", part.x, part.y, part.z, part.w);
            BLOCK.put(buffer, base, "pd_sceneScale", scene == null ? 1 : scene.depthScale());
            BLOCK.put(buffer, base, "pd_sceneForward", view.forward().x, view.forward().y, view.forward().z);
            BLOCK.putInts(buffer, base, "pd_sceneThere", scene == null ? 0 : 1);
        }));
        if (scene == null) return;
        kernel.texture(slots.texture(), new GpuTexture(scene.depth(), false, false))
                .texture(slots.texture() + 1, new GpuTexture(scene.color(), true, false));
    }
}
