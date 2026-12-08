package com.lowdragmc.photon.client.gameobject;

import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.client.PhotonIcons;
import com.lowdragmc.photon.client.render.PhotonDrawOrder;
import lombok.Getter;
import lombok.Setter;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@ParametersAreNonnullByDefault
@Getter
@Setter
public class SortingGroupObject extends FXObject implements PhotonDrawOrder.Group {

    @LDLRegisterClient(name = "sorting_group", registry = "photon:fx_object", priority = -85)
    public static final FXObjectType TYPE = new FXObjectType() {
        @Override
        public IFXObject create() {
            return new SortingGroupObject();
        }

        @Override
        public IGuiTexture icon() {
            return PhotonIcons.DRAW_SHADED;
        }
    };

    @Configurable(name = "SortingGroup.sortingLayer", tips = "photon.fx_object.sorting_group.sortingLayer")
    private int sortingLayer = 0;

    @Configurable(name = "SortingGroup.orderInLayer", tips = "photon.fx_object.sorting_group.orderInLayer")
    private int orderInLayer = 0;

    public SortingGroupObject() {
    }

    @Override
    public FXObjectType getFXObjectType() {
        return TYPE;
    }

    @Override
    public IFXObject shallowCopy() {
        var copy = new SortingGroupObject();
        copy.sortingLayer = this.sortingLayer;
        copy.orderInLayer = this.orderInLayer;
        return copy;
    }

    /** Outermost-to-innermost active SortingGroup ancestors of {@code object}, or empty list if none. */
    public static List<SortingGroupObject> ancestorsOf(@Nullable IFXObject object) {
        if (object == null) return List.of();
        List<SortingGroupObject> found = null;
        for (var p = object.transform().parent(); p != null; p = p.parent()) {
            if (p.sceneObject() instanceof SortingGroupObject group && group.isActive()) {
                if (found == null) found = new ArrayList<>(2);
                found.add(group);
            }
        }
        if (found == null) return List.of();
        if (found.size() > 1) Collections.reverse(found);
        return found;
    }
}
