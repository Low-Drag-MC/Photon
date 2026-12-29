package com.lowdragmc.photon.client.vfx.graph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandleHelpers;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.reaction.Reactions;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.points.PointsValue;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.group.GroupRef;
import com.lowdragmc.photon.client.vfx.graph.inherit.EmitterLink;
import com.lowdragmc.photon.client.vfx.graph.gui.SourceValueConfigurators;
import com.lowdragmc.photon.client.vfx.render.OutputLook;
import java.util.List;
import java.util.stream.Stream;

/** The kinds of values only a VFX graph has. A kernel has no copy of them, only ways to ask ({@link VFXData}). */
public final class VFXTypes {
    public static final TypeHandle MESH = TypeHandleHelpers.customType(MeshValue.class, "PHOTON_MESH", "Mesh");
    public static final TypeHandle VOLUME = TypeHandleHelpers.customType(VolumeValue.class, "PHOTON_VOLUME", "Volume");
    public static final TypeHandle POINTS = TypeHandleHelpers.customType(PointsValue.class, "PHOTON_POINTS", "Point Cloud");

    public static final TypeHandle LIST = TypeHandleHelpers.customType(ListValue.class, "PHOTON_LIST", "List");

    /** Only an option of outputs: neither wired nor a variable. */
    public static final TypeHandle LOOK = TypeHandleHelpers.customType(OutputLook.class, "PHOTON_OUTPUT_LOOK", "Look");

    /** Only an option of Output Events. */
    public static final TypeHandle REACTIONS = TypeHandleHelpers.customType(Reactions.class, "PHOTON_REACTIONS", "Reactions");

    /** Only an option of the blocks that use one. */
    public static final TypeHandle GROUP = TypeHandleHelpers.customType(GroupRef.class, "PHOTON_MODULE_GROUP", "Module Group");

    /** Only an option of what an emitter starts with. */
    public static final TypeHandle LINK = TypeHandleHelpers.customType(EmitterLink.class, "PHOTON_EMITTER_LINK", "Parent Emitter");

    static {
        TypeHandleHelpers.setCustomDefaultValue(MESH, MeshValue::defaultValue);
        TypeHandleHelpers.setCustomColor(MESH, 0xFF7FC97F);
        TypeHandleHelpers.setCustomConfigurable(MESH, (value, type) -> SourceValueConfigurators.mesh(value));
        TypeHandleHelpers.setCustomDefaultValue(VOLUME, VolumeValue::defaultValue);
        TypeHandleHelpers.setCustomColor(VOLUME, 0xFF8DA0CB);
        TypeHandleHelpers.setCustomConfigurable(VOLUME, (value, type) -> SourceValueConfigurators.volume(value));
        TypeHandleHelpers.setCustomDefaultValue(POINTS, PointsValue::defaultValue);
        TypeHandleHelpers.setCustomColor(POINTS, 0xFFF1A5C4);
        TypeHandleHelpers.setCustomConfigurable(POINTS, (value, type) -> SourceValueConfigurators.points(value));
        TypeHandleHelpers.setCustomDefaultValue(LIST, () -> ListValue.EMPTY);
        TypeHandleHelpers.setCustomColor(LIST, 0xFFE0A458);
        TypeHandleHelpers.setCustomConfigurable(LIST, (value, type) -> SourceValueConfigurators.list(value));
        TypeHandleHelpers.setCustomDefaultValue(LOOK, OutputLook::defaultValue);
        TypeHandleHelpers.setCustomDefaultValue(REACTIONS, () -> Reactions.NONE);
        TypeHandleHelpers.setCustomDefaultValue(GROUP, () -> GroupRef.NONE);
        TypeHandleHelpers.setCustomDefaultValue(LINK, () -> EmitterLink.NONE);
    }

    public static final List<TypeHandle> VARIABLES = Stream.concat(RenderTypeGraphTypes.VARIABLE_SUPPORT_TYPES.stream(),
            Stream.of(MESH, VOLUME, POINTS, LIST)).toList();
    public static final List<TypeHandle> ALL = Stream.concat(RenderTypeGraphTypes.SUPPORT_TYPES.stream(),
            Stream.of(MESH, VOLUME, POINTS, LIST)).toList();

    private VFXTypes() {
    }
}
