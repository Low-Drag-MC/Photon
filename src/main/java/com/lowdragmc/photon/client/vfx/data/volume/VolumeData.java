package com.lowdragmc.photon.client.vfx.data.volume;

import com.google.common.collect.MapMaker;
import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.Std140Layout;
import com.lowdragmc.photon.client.AutoCloseCleaner;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.gpu.GpuVolume;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import com.lowdragmc.photon.client.vfx.data.VFXInput;
import com.lowdragmc.photon.client.vfx.graph.VFXSpace;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * A volume in its own box. {@code pd_<name>At} is what is at a place of it, {@code pd_<name>Distance},
 * {@code pd_<name>Slope} and {@code pd_<name>Point} take it for the distance to a surface.
 *
 * @param space where it is when it is around an entity; any other is where it is put
 */
public record VolumeData(VFXInput volume, VFXSpace space, boolean repeats) implements VFXData {
    // by identity; a volume never changes
    private static final Map<Volume, GpuVolume> TEXTURES = new MapMaker().weakKeys().makeMap();

    public VolumeData(VFXInput volume, VFXSpace space) {
        this(volume, space, false);
    }

    public String name() {
        return (repeats ? "tiled" : "volume") + Integer.toUnsignedString(volume.hashCode(), 36) + (space == VFXSpace.WORLD ? "w" : "");
    }

    @Override
    public int uniforms() {
        return 1;
    }

    @Override
    public boolean isReady(Function<String, Object> values) {
        var source = VolumeValue.of(volume, values);
        return source.moving() == null ? !source.isUnderWay() : MovingVolume.isReady();
    }

    @Override
    public int preparations() {
        return 1;
    }

    @Override
    public void prepare(int round, VFXDataContext context, CommandList commands) {
        var moving = VolumeValue.of(volume, context.instance()).moving();
        if (moving != null) context.system().extra(this, MovingVolume::new).update(moving, context, space, commands);
    }

    @Override
    public int textures() {
        return 1;
    }

    private Std140Layout block() {
        return new Std140Layout().add("pd_" + name() + "Min", GlslType.VEC3).add("pd_" + name() + "There", GlslType.INT)
                .add("pd_" + name() + "Max", GlslType.VEC3).add("pd_" + name() + "Lowest", GlslType.FLOAT)
                .add("pd_" + name() + "Step", GlslType.VEC3);
    }

    @Override
    public String declare(Slots slots) {
        return block().declare("PD_" + name(), slots.uniform()) + """
                #moj_import <photon:vfx/common.glsl>
                layout(binding = @binding) uniform sampler3D pd_@nameTexture;
                // beyond the box it is what it is at the edge, or starts over
                vec4 pd_@nameAt(vec3 p) {
                    if (pd_@nameThere == 0) return vec4(0.0);
                    return textureLod(pd_@nameTexture, (p - pd_@nameMin) / (pd_@nameMax - pd_@nameMin), 0.0);
                }
                bool pd_@nameHas(vec3 p) {
                    return pd_@nameThere != 0 && all(greaterThanEqual(p, pd_@nameMin)) && all(lessThanEqual(p, pd_@nameMax));
                }
                float pd_@nameRaw(vec3 q) {
                    return pd_@nameAt(q).x;
                }
                // where it is known on both sides
                vec3 pd_@nameWithin(vec3 q) {
                    return clamp(q, pd_@nameMin + pd_@nameStep * 0.5, pd_@nameMax - pd_@nameStep * 0.5);
                }
                vec3 pd_@nameGradient(vec3 q) {
                    // as far apart as the places it is known at: in between a texture is only so exact
                    vec3 hi = pd_@nameWithin(q + pd_@nameStep * 0.5);
                    vec3 lo = pd_@nameWithin(q - pd_@nameStep * 0.5);
                    return vec3(pd_@nameRaw(vec3(hi.x, q.yz)) - pd_@nameRaw(vec3(lo.x, q.yz)),
                            pd_@nameRaw(vec3(q.x, hi.y, q.z)) - pd_@nameRaw(vec3(q.x, lo.y, q.z)),
                            pd_@nameRaw(vec3(q.xy, hi.z)) - pd_@nameRaw(vec3(q.xy, lo.z))) / max(hi - lo, vec3(1e-9));
                }
                // from the closest place of the surface as seen from the edge of the box
                vec3 pd_@nameFrom(vec3 q, vec3 inside, vec3 size) {
                    return (q - inside + pv_direction(pd_@nameGradient(inside)) * pd_@nameRaw(inside)) * size;
                }
                float pd_@nameDistance(vec3 p, vec3 size) {
                    if (pd_@nameThere == 0) return 1e9;
                    vec3 q = p / size;
                    vec3 inside = pd_@nameWithin(q);
                    vec3 narrow = abs(size);
                    return q == inside ? pd_@nameRaw(q) * min(narrow.x, min(narrow.y, narrow.z)) : length(pd_@nameFrom(q, inside, size));
                }
                vec3 pd_@nameSlope(vec3 p, vec3 size) {
                    vec3 q = p / size;
                    vec3 inside = pd_@nameWithin(q);
                    return pv_direction(q == inside ? pd_@nameGradient(q) / size : pd_@nameFrom(q, inside, size));
                }
                vec3 pd_@namePoint(vec3 numbers, float thickness, vec3 size, out vec3 away) {
                    away = vec3(0.0, 1.0, 0.0);
                    if (pd_@nameThere == 0) return vec3(0.0);
                    vec3 narrow = abs(size);
                    float deepest = pd_@nameLowest * min(narrow.x, min(narrow.y, narrow.z)) * thickness;
                    uvec3 bits = floatBitsToUint(numbers);
                    vec3 p = vec3(0.0);
                    // places anywhere in the box until one is in the part asked for
                    for (int i = 0; i < 12; i++) {
                        p = mix(pd_@nameMin, pd_@nameMax, numbers) * size;
                        float d = pd_@nameDistance(p, size);
                        if (thickness > 0.0 && d <= 0.0 && d >= deepest) break;
                        bits = pv_hash3(bits + uvec3(i));
                        numbers = vec3(pv_unit(bits.x), pv_unit(bits.y), pv_unit(bits.z));
                    }
                    // and the way to it from the last one if none was
                    for (int i = 0; i < 8; i++) {
                        float d = pd_@nameDistance(p, size);
                        float over = d - clamp(d, min(deepest, 0.0), 0.0);
                        if (abs(over) < 1e-5) break;
                        p -= pd_@nameSlope(p, size) * over;
                    }
                    away = pd_@nameSlope(p, size);
                    return p;
                }
                """.replace("@binding", "" + slots.texture()).replace("@name", name());
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        var source = VolumeValue.of(volume, context.instance());
        if (source.moving() != null) {
            bind(context.system().extra(this, MovingVolume::new), commands, kernel, slots);
            return;
        }
        var shown = source.get();
        var block = block();
        kernel.uniform(slots.uniform(), commands.uniforms(block.size(), (buffer, base) -> {
            if (shown == null) return;
            block.put(buffer, base, "pd_" + name() + "Min", shown.min.x, shown.min.y, shown.min.z);
            block.put(buffer, base, "pd_" + name() + "Max", shown.max.x, shown.max.y, shown.max.z);
            block.put(buffer, base, "pd_" + name() + "Lowest", shown.lowest);
            block.put(buffer, base, "pd_" + name() + "Step", (shown.max.x - shown.min.x) / shown.width,
                    (shown.max.y - shown.min.y) / shown.height, (shown.max.z - shown.min.z) / shown.depth);
            block.putInts(buffer, base, "pd_" + name() + "There", 1);
        }));
        if (shown != null) kernel.texture(slots.texture(), TEXTURES.computeIfAbsent(shown, VolumeData::upload).sampled(true, repeats));
    }

    private void bind(MovingVolume moving, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        var block = block();
        var texture = moving.texture();
        kernel.uniform(slots.uniform(), commands.uniforms(block.size(), (buffer, base) -> {
            if (texture == null) return;
            block.put(buffer, base, "pd_" + name() + "Min", moving.min.x, moving.min.y, moving.min.z);
            block.put(buffer, base, "pd_" + name() + "Max", moving.max.x, moving.max.y, moving.max.z);
            block.put(buffer, base, "pd_" + name() + "Lowest", moving.lowest);
            block.put(buffer, base, "pd_" + name() + "Step", moving.cell, moving.cell, moving.cell);
            block.putInts(buffer, base, "pd_" + name() + "There", 1);
        }));
        if (texture != null) kernel.volume(slots.texture(), texture, true);
    }

    private static GpuVolume upload(Volume volume) {
        // three floats a texel is nothing hardware likes
        int channels = volume.channels == 3 ? 4 : volume.channels;
        int texels = volume.width * volume.height * volume.depth;
        var values = ByteBuffer.allocateDirect(texels * channels * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        for (int i = 0; i < texels; i++) {
            for (int c = 0; c < channels; c++) values.put(c < volume.channels ? volume.values[i * volume.channels + c] : 0);
        }
        var texture = Objects.requireNonNull(GpuDevice.get())
                .createVolume("vfx volume", volume.width, volume.height, volume.depth, channels, values.flip());
        AutoCloseCleaner.registerRenderThread(volume, texture);
        return texture;
    }
}
