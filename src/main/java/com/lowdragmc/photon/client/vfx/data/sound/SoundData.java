package com.lowdragmc.photon.client.vfx.data.sound;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.photon.client.gpu.CommandList;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import com.lowdragmc.photon.client.vfx.data.VFXData;
import com.lowdragmc.photon.client.vfx.data.VFXDataContext;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

/**
 * What is to be heard.
 *
 * @param kind the only sounds that count; null for all
 */
public record SoundData(@Nullable SoundSource kind) implements VFXData {
    private static final int BYTES = (SoundAnalysis.BANDS + SoundAnalysis.WAVE + 4) * 4;

    private String name() {
        return "pd_sound" + (kind == null ? "" : kind.ordinal());
    }

    /** @param at from the lowest pitch at 0 to the highest at 1 */
    public ShaderExpr level(VFXScope vfx, ShaderExpr at) {
        return read(vfx, "Level(" + at + ")");
    }

    /** @param at from the oldest at 0 to what is heard now at 1 */
    public ShaderExpr wave(VFXScope vfx, ShaderExpr at) {
        return read(vfx, "Wave(" + at + ")");
    }

    public ShaderExpr loudness(VFXScope vfx) {
        return read(vfx, "Loudness");
    }

    private ShaderExpr read(VFXScope vfx, String what) {
        vfx.use(this);
        return new ShaderExpr(name() + what, GlslType.FLOAT);
    }

    @Override
    public int uniforms() {
        return 1;
    }

    @Override
    public String declare(Slots slots) {
        var name = name();
        return "layout(std140, binding = " + slots.uniform() + ") uniform " + name.replace("pd_s", "PD_S") + " { vec4 " + name + "Bands[" + SoundAnalysis.BANDS / 4 + "]; vec4 "
                + name + "Waves[" + SoundAnalysis.WAVE / 4 + "]; float " + name + "Loudness; };\n"
                + between(name + "Level", name + "Bands", SoundAnalysis.BANDS) + between(name + "Wave", name + "Waves", SoundAnalysis.WAVE);
    }

    private static String between(String function, String values, int count) {
        return "float " + function + "(float at) {\n    float place = clamp(at, 0.0, 1.0) * " + (count - 1) + ".0;\n    int a = int(place), b = min(a + 1, " + (count - 1)
                + ");\n    return mix(" + values + "[a >> 2][a & 3], " + values + "[b >> 2][b & 3], place - float(a));\n}\n";
    }

    @Override
    public void bind(VFXDataContext context, CommandList commands, CommandList.DispatchBuilder kernel, Slots slots) {
        var heard = SoundTap.hear(kind);
        kernel.uniform(slots.uniform(), commands.uniforms(BYTES, (buffer, base) -> {
            int at = base;
            for (float band : heard.bands()) {
                buffer.putFloat(at, band);
                at += 4;
            }
            for (float value : heard.wave()) {
                buffer.putFloat(at, value);
                at += 4;
            }
            buffer.putFloat(at, heard.loudness());
        }));
    }
}
