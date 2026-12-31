package com.lowdragmc.photon.client.vfx.shape;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderCompileContext;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeData;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import com.lowdragmc.photon.client.vfx.graph.VFXTypes;
import java.util.List;
import org.joml.Vector3f;

/** Whatever a volume of distances is the outline of: any mesh, for one. */
final class VolumeShape implements VFXShape {
    private static final String VOLUME = "volume";
    private static final String SIZE = "size";

    @Override
    public String id() {
        return "volume";
    }

    @Override
    public boolean encloses() {
        return true;
    }

    @Override
    public List<Parameter> parameters() {
        return List.of(new Parameter(VOLUME, VFXTypes.VOLUME, VolumeValue.defaultValue()),
                new Parameter(SIZE, RenderTypeGraphTypes.VEC3, new Vector3f(1)));
    }

    @Override
    public void outline(ShapeLines lines) {
        lines.box(lines.vector(SIZE));
    }

    @Override
    public Functions functions(ShaderCompileContext ctx, VFXScope vfx, VFXSpace space) {
        var data = new VolumeData(vfx.object(VOLUME), space);
        vfx.use(data);
        var size = ctx.temp(GlslType.VEC3, "pv_nonzero(" + ctx.input(SIZE) + ")");
        var name = "pd_" + data.name();
        return new Functions(name + "Distance", name + "Point", name + "Slope", ", " + size);
    }
}
