package com.lowdragmc.photon.client.vfx.data.points;

import com.google.common.collect.MapMaker;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.data.VFXInput;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** The points of a {@link PointsValue}, in {@code pd_<name>[pd_<name>Count]}: where one is, as the bits of three floats, and its colour in four bytes. */
public record PointsData(VFXInput points) implements VFXData {
    private static final int HEADER = 16;
    // by identity: what was read again is another one
    private static final Map<PointCloud, GpuBuffer> BUFFERS = new MapMaker().weakKeys().makeMap();

    private static GpuBuffer buffer(PointCloud cloud, CommandList commands) {
        var known = BUFFERS.get(cloud);
        if (known != null) return known;
        var data = ByteBuffer.allocateDirect(HEADER + Math.max(1, cloud.count()) * 16).order(ByteOrder.nativeOrder());
        data.putInt(cloud.count()).position(HEADER);
        for (int i = 0; i < cloud.count(); i++) {
            for (int axis = 0; axis < 3; axis++) data.putFloat(cloud.places()[i * 3 + axis]);
            data.putInt(cloud.colors()[i]);
        }
        var buffer = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx points", data.capacity());
        commands.upload(buffer.all(), data.clear());
        BUFFERS.put(cloud, buffer);
        AutoCloseCleaner.registerRenderThread(cloud, buffer);
        return buffer;
    }

    private PointCloud cloud(VFXDataContext context) {
        return points.of(context.instance(), PointsValue.class, PointsValue.defaultValue()).source().get().cloud();
    }

    @Override
    public boolean isReady(Function<String, Object> values) {
        return points.of(values, PointsValue.class, PointsValue.defaultValue()).source().get() != PointClouds.LOADING;
    }

    public String name() {
        return "points" + Integer.toUnsignedString(points.hashCode(), 36);
    }

    @Override
    public int storages() {
        return 1;
    }

    @Override
    public int preparations() {
        return 1;
    }

    @Override
    public String declare(Slots slots) {
        return "layout(std430, binding = @binding) readonly buffer PD_@name { int pd_@nameCount; int pd_@nameUnused[3]; uvec4 pd_@name[]; };\n"
                .replace("@binding", "" + slots.storage()).replace("@name", name());
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        buffer(cloud(context), commands);
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        kernel.storage(slots.storage(), buffer(cloud(context), commands).all(), GpuAccess.READ);
    }
}
