package com.lowdragmc.photon.client.vfx.data.mesh;

import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MeshPieces;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.vfx.compiler.PieceGlsl;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.data.VFXInput;

/** The parts of a mesh as pieces of their own, as the effect found the mesh when it began. */
public record PieceData(VFXInput mesh) implements VFXData {

    /** How many there are, an int. */
    public String count() {
        return "pd_" + name() + "Count";
    }

    /** {@code pd_<name>Middle}, {@code Turn}, {@code Box}, {@code Weight} for the number of a piece. */
    public String of(String what, String piece) {
        return "pd_" + name() + what + "(" + piece + ")";
    }

    public String name() {
        return "pieces" + Integer.toUnsignedString(mesh.hashCode(), 36);
    }

    @Override
    public int storages() {
        return 1;
    }

    @Override
    public String declare(Slots slots) {
        return """
                layout(std430, binding = @binding) readonly buffer PD_@name {
                    int pd_@nameCount;
                    int pd_@nameFarthest;
                    uvec2 pd_@nameUnused;
                    vec4 pd_@nameCenter;
                    uint pd_@name[];
                };
                uint pd_@nameAt(int piece, int word) {
                    return pd_@name[clamp(piece, 0, max(pd_@nameCount, 1) - 1) * @words + word];
                }
                vec3 pd_@nameMiddle(int piece) {
                    return uintBitsToFloat(uvec3(pd_@nameAt(piece, @middle), pd_@nameAt(piece, @middle + 1), pd_@nameAt(piece, @middle + 2)));
                }
                vec4 pd_@nameTurn(int piece) {
                    return uintBitsToFloat(uvec4(pd_@nameAt(piece, @turn), pd_@nameAt(piece, @turn + 1), pd_@nameAt(piece, @turn + 2), pd_@nameAt(piece, @turn + 3)));
                }
                vec3 pd_@nameBox(int piece) {
                    return uintBitsToFloat(uvec3(pd_@nameAt(piece, @box), pd_@nameAt(piece, @box + 1), pd_@nameAt(piece, @box + 2)));
                }
                float pd_@nameWeight(int piece) {
                    return uintBitsToFloat(pd_@nameAt(piece, @weight));
                }
                """.replace("@binding", "" + slots.storage()).replace("@name", name()).replace("@words", "" + PieceGlsl.WORDS)
                .replace("@middle", "" + PieceGlsl.MIDDLE).replace("@turn", "" + PieceGlsl.TURN).replace("@box", "" + PieceGlsl.BOX)
                .replace("@weight", "" + PieceGlsl.WEIGHT);
    }

    MeshPieces pieces(VFXDataContext context) {
        var given = mesh.of(context.instance(), Object.class, MeshValue.defaultValue());
        // code may give the source itself, one that cannot be saved
        var source = given instanceof IModelSource own ? own
                : (given instanceof MeshValue value ? value : MeshValue.defaultValue()).source();
        return MeshPieces.of(context.instance().taken(source).getMesh());
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        kernel.storage(slots.storage(), PieceTable.of(pieces(context), commands).all(), GpuAccess.READ);
    }
}
