package com.lowdragmc.photon.client.gameobject.emitter.data.material;

import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * A texture that a material picks like any other to show whatever is on the model it is drawn with: the skin of an
 * entity, the sprites of a block. A picture that stands for it where there is no such model. Render thread only.
 */
public final class OwnTexture extends SimpleTexture {
    public static final ResourceLocation LOCATION = MaterialLibrary.texture("own");

    private static int shown;

    private OwnTexture() {
        super(LOCATION);
    }

    @Override
    public int getId() {
        return shown != 0 ? shown : super.getId();
    }

    /** Until the next call this is the texture with that GL name; 0 for the picture. */
    public static void show(int id) {
        shown = 0;
        if (id == 0) return;
        var textures = Minecraft.getInstance().getTextureManager();
        if (!(textures.getTexture(LOCATION, null) instanceof OwnTexture)) textures.register(LOCATION, new OwnTexture());
        shown = id;
    }

    public static boolean isUsed(List<MaterialSetting> materials) {
        for (var setting : materials) {
            if (setting.getMaterial().usesTexture(LOCATION)) return true;
        }
        return false;
    }
}
