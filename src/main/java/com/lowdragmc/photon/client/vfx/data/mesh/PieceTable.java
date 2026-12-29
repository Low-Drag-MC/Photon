package com.lowdragmc.photon.client.vfx.data.mesh;

import static com.lowdragmc.photon.client.vfx.compiler.PieceGlsl.*;

import com.google.common.collect.MapMaker;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MeshPieces;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.Objects;
import org.joml.Vector3f;

/** The pieces of meshes for kernels, each mesh once. What is where says {@code PieceGlsl}. */
public final class PieceTable {
    private static final Map<MeshPieces, GpuBuffer> BUFFERS = new MapMaker().weakKeys().makeMap();
    /** Around holes that open later it is farther from piece to piece. */
    private static final int DETOUR = 6;

    private PieceTable() {
    }

    public static GpuBuffer of(MeshPieces pieces, CommandList commands) {
        var known = BUFFERS.get(pieces);
        if (known != null) return known;
        var words = describe(pieces);
        var buffer = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx pieces", words.capacity());
        commands.upload(buffer.all(), words);
        BUFFERS.put(pieces, buffer);
        AutoCloseCleaner.registerRenderThread(pieces, buffer);
        return buffer;
    }

    private static ByteBuffer describe(MeshPieces mesh) {
        var pieces = mesh.pieces();
        int bonds = pieces.stream().mapToInt(piece -> piece.bonds().length).sum();
        var data = ByteBuffer.allocateDirect((HEADER + pieces.size() * WORDS + Math.max(bonds, 1)) * 4).order(ByteOrder.nativeOrder());
        var middle = new Vector3f();
        float volume = 0;
        for (var piece : pieces) {
            volume += piece.volume();
            middle.fma(piece.volume(), piece.middle());
        }
        if (volume > 0) middle.div(volume);
        data.putInt(pieces.size()).putInt(mesh.farthest() + DETOUR).putLong(0).putFloat(middle.x).putFloat(middle.y).putFloat(middle.z).putInt(0);
        int bond = pieces.size() * WORDS;
        for (var piece : pieces) {
            put(data, piece.middle()).putInt(piece.firstIndex());
            data.putFloat(piece.turn().x).putFloat(piece.turn().y).putFloat(piece.turn().z).putFloat(piece.turn().w);
            put(data, piece.box()).putInt(piece.indexCount());
            data.putFloat(volume > 0 ? piece.volume() * pieces.size() / volume : 1).putInt(bond).putInt(piece.bonds().length).putInt((piece.bottom() ? 1 : 0) | (piece.top() ? 2 : 0));
            bond += piece.bonds().length;
        }
        for (var piece : pieces) for (int other : piece.bonds()) data.putInt(other);
        while (data.hasRemaining()) data.putInt(0);
        return data.flip();
    }

    private static ByteBuffer put(ByteBuffer data, Vector3f value) {
        return data.putFloat(value.x).putFloat(value.y).putFloat(value.z);
    }
}
