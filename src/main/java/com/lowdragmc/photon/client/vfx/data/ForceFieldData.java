package com.lowdragmc.photon.client.vfx.data;

import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.forcefield.ForceFieldConfig;
import com.lowdragmc.photon.client.gameobject.forcefield.ForceFieldObject;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuAccess;
import com.lowdragmc.photon.client.gpu.GpuBuffer;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.vfx.runtime.VFXPose;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.joml.Matrix4f;
import org.joml.Vector3d;

/** The force fields of the effect. {@code pd_applyFields} in {@code vfx/fields.glsl} does what they do. */
public enum ForceFieldData implements VFXData {
    INSTANCE;

    private static final int MOST = 16;
    // see fields.glsl
    private static final int FLOATS = 58 * 4;
    private static final int SAMPLES = 16;
    private static final int HEADER = 16;

    private static final class Fields implements AutoCloseable {
        private final GpuBuffer buffer = Objects.requireNonNull(GpuDevice.get()).createBuffer("vfx force fields", HEADER + MOST * FLOATS * 4L);
        private float[] uploaded = new float[0];
        private boolean fresh = true;

        private void update(float[] fields, CommandList commands) {
            if (!fresh && Arrays.equals(fields, uploaded)) return;
            fresh = false;
            uploaded = fields;
            var data = ByteBuffer.allocateDirect(HEADER + fields.length * 4).order(ByteOrder.nativeOrder());
            data.putInt(0, fields.length / FLOATS);
            data.position(HEADER);
            data.asFloatBuffer().put(fields);
            commands.upload(buffer.slice(0, data.capacity()), data.rewind());
        }

        @Override
        public void close() {
            buffer.close();
        }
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
        return "layout(std430, binding = " + slots.storage() + ") readonly buffer PD_Fields { int pd_fieldCount; int pd_fieldUnused[3]; vec4 pd_field[]; };\n"
                + "#moj_import <photon:vfx/fields.glsl>\n";
    }

    private static Fields of(VFXDataContext context) {
        return context.system().extra(INSTANCE, Fields::new);
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        var fields = new ArrayList<float[]>();
        for (var object : context.host().objects()) {
            if (object instanceof ForceFieldObject field && field.isActive() && !field.isRemoved() && fields.size() < MOST) {
                fields.add(describe(field, context.origin()));
            }
        }
        var all = new float[fields.size() * FLOATS];
        for (int i = 0; i < fields.size(); i++) {
            System.arraycopy(fields.get(i), 0, all, i * FLOATS, FLOATS);
        }
        of(context).update(all, commands);
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        kernel.storage(slots.storage(), of(context).buffer.all(), GpuAccess.READ);
    }

    private static float[] describe(ForceFieldObject field, Vector3d origin) {
        var out = new float[FLOATS];
        var from = field.getFxOrigin(new Vector3d()).sub(origin);
        var toWorld = new Matrix4f().translation((float) from.x, (float) from.y, (float) from.z).mul(field.fxLocalToWorld());
        toWorld.get(out, 0);
        VFXPose.inverse(toWorld).get(out, 16);
        var runtime = field.runtime();
        out[32] = runtime.getShape().ordinal();
        out[33] = runtime.getStartRange();
        out[34] = runtime.getEndRange();
        out[35] = runtime.getGravityFocus();
        ForceFieldConfig config = field.config;
        out[36] = runtime.getRotationAttraction();
        out[37] = config.getRotationRandomnessX();
        out[38] = config.getRotationRandomnessZ();
        out[39] = (config.isMultiplyDragByParticleSize() ? 1 : 0) | (config.isMultiplyDragByParticleVelocity() ? 2 : 0);
        var functions = List.of(runtime.directionX, runtime.directionY, runtime.directionZ, runtime.gravity, runtime.rotationSpeed, runtime.drag);
        for (int i = 0; i < functions.size(); i++) {
            NumberFunction function = functions.get(i).get();
            for (int k = 0; k < SAMPLES; k++) {
                float life = k / (SAMPLES - 1f);
                int at = 40 + (i * SAMPLES + k) * 2;
                out[at] = function.getFloat(life, () -> 0f);
                out[at + 1] = function.getFloat(life, () -> 1f);
            }
        }
        return out;
    }
}
