package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import org.joml.Vector2f;

import java.util.function.BiConsumer;

/** Bends the mesh uv before any slot reads it: twirl, radial shear, wave and ripple. */
public class KilaUvEffects extends KilaModule {
    public enum WaveAxis {
        /** the wave runs along u and bends v */
        U,
        V
    }

    /** radians of turn per uv unit from the centre */
    @Persisted(subPersisted = true)
    public final KilaDriver twirl = new KilaDriver(3);
    @Persisted
    public Vector2f twirlCenter = new Vector2f(0.5f, 0.5f);
    /** Unity's Radial Shear */
    @Persisted
    public Vector2f shear = new Vector2f(0, 0);
    @Persisted(subPersisted = true)
    public final KilaDriver waveAmplitude = new KilaDriver(0);
    /** waves per uv unit */
    @Persisted
    public float waveFrequency = 2;
    /** waves per second */
    @Persisted
    public float waveSpeed = 1;
    @Persisted
    public WaveAxis waveAxis = WaveAxis.U;
    /** rings running out from the centre; 0 = none */
    @Persisted
    public float rippleAmplitude;
    @Persisted(subPersisted = true)
    public final KilaLink rippleAmplitudeLink = new KilaLink();
    /** rings per uv unit */
    @Persisted
    public float rippleFrequency = 6;
    /** rings per second */
    @Persisted
    public float rippleSpeed = 1;

    @Override
    public String id() {
        return "uv_effects";
    }

    @Override
    public Category category() {
        return Category.TEXTURE;
    }

    @Override
    public void declare(KilaLayout.Builder layout) {
        layout.define("KILA_UV_EFFECTS")
                // xy = centre of the twirl and the shear
                .vec4("KilaTwirl", 0.5f, 0.5f, 0, 0)
                // xy = radial shear strength per axis
                .vec4("KilaShear")
                // x = wave frequency, y = wave speed (both radians), z = 1 bends v along u, else u along v
                .vec4("KilaWave")
                // x = ripple amplitude, y = rings per uv unit, z = rings per second (both radians)
                .vec4("KilaRipple")
                .params(KilaParam.TWIRL_STRENGTH, KilaParam.WAVE_AMPLITUDE);
    }

    @Override
    public void apply(KilaValues values, boolean preview, float[] scratch) {
        values.set("KilaTwirl", twirlCenter.x, twirlCenter.y, 0f, 0f);
        values.set("KilaShear", shear.x, shear.y, 0f, 0f);
        float tau = (float) (Math.PI * 2);
        values.set("KilaWave", waveFrequency * tau, waveSpeed * tau, waveAxis == WaveAxis.U ? 1f : 0f, 0f);
        values.set("KilaRipple", rippleAmplitude, rippleFrequency * tau, rippleSpeed * tau, 0f);
    }

    @Override
    public void drivers(BiConsumer<KilaParam, KilaDriver> out) {
        out.accept(KilaParam.TWIRL_STRENGTH, twirl);
        out.accept(KilaParam.WAVE_AMPLITUDE, waveAmplitude);
    }

    @Override
    public void links(BiConsumer<KilaLink.Slot, KilaLink> out) {
        out.accept(KilaLink.Slot.RIPPLE_AMPLITUDE, rippleAmplitudeLink);
    }

    @Override
    public void buildModuleConfigurator(ConfiguratorGroup group) {
        var swirl = KilaUI.subGroup(group, "kila.uv_effects.twirl_group", false);
        KilaUI.driver(swirl, "kila.uv_effects.twirl", twirl, -64, 64);
        KilaUI.vec2(swirl, "kila.uv_effects.twirl_center", () -> twirlCenter, v -> twirlCenter = v);
        KilaUI.vec2(swirl, "kila.uv_effects.shear", () -> shear, v -> shear = v);
        var wave = KilaUI.subGroup(group, "kila.uv_effects.wave", false);
        KilaUI.driver(wave, "kila.uv_effects.wave_amplitude", waveAmplitude, -1, 1);
        KilaUI.number(wave, "kila.uv_effects.wave_frequency", () -> waveFrequency, v -> waveFrequency = v, 2, 0, 64);
        KilaUI.number(wave, "kila.uv_effects.wave_speed", () -> waveSpeed, v -> waveSpeed = v, 1, -64, 64);
        KilaUI.choice(wave, "kila.uv_effects.wave_axis", WaveAxis.values(), () -> waveAxis, v -> waveAxis = v);
        var ripple = KilaUI.subGroup(group, "kila.uv_effects.ripple", true);
        KilaUI.linked(ripple, "kila.uv_effects.ripple_amplitude", () -> rippleAmplitude, v -> rippleAmplitude = v, 0, -1, 1,
                rippleAmplitudeLink);
        KilaUI.number(ripple, "kila.uv_effects.ripple_frequency", () -> rippleFrequency, v -> rippleFrequency = v, 6, 0, 64);
        KilaUI.number(ripple, "kila.uv_effects.ripple_speed", () -> rippleSpeed, v -> rippleSpeed = v, 1, -64, 64);
    }
}
