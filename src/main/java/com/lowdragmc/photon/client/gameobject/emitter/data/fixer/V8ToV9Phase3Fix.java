package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.mojang.datafixers.DataFix;
import com.mojang.datafixers.TypeRewriteRule;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;

import java.util.List;

import static com.mojang.datafixers.DSL.remainderFinder;

/**
 * V8 → V9: keeps pre-V9 particle emitters drawing as they did. The stamps are unconditional because a timeline
 * track or an instance override may switch the render mode or the sheet on later:
 * <ul>
 *   <li>every renderer: {@code legacyStretch = true} (the old stretched billboard) and {@code maxParticleSize = 0}
 *       (no cap);</li>
 *   <li>every {@code uvAnimation}, even one saved as {@code {_enable: false}} alone: {@code legacyChannels = true}
 *       (the sheet drives a billboard's UV and leaves a model's alone).</li>
 * </ul>
 * Instance overrides carrying a whole renderer, sheet or config get the same stamps.
 */
public final class V8ToV9Phase3Fix extends DataFix {
    private static final String PARTICLE_EMITTER = "particle_emitter";

    public V8ToV9Phase3Fix(Schema outputSchema) {
        super(outputSchema, true);
    }

    @Override
    protected TypeRewriteRule makeRule() {
        return fixTypeEverywhereTyped("v8_to_v9_phase3_fix",
                getInputSchema().getType(PhotonReferences.FX_PROJECT),
                typed -> typed.update(remainderFinder(), this::fixStructure));
    }

    private Dynamic<?> fixStructure(Dynamic<?> dynamic) {
        return dynamic.update("fx", fx -> fx.update("fxData", this::fixFxData));
    }

    private Dynamic<?> fixFxData(Dynamic<?> fxData) {
        if (fxData.get("fxObjects").result().isEmpty()) {
            return fxData;
        }
        return fxData.update("fxObjects", fxObjects ->
                fxObjects.createList(fxObjects.asStream().map(this::fixFXObject)));
    }

    private Dynamic<?> fixFXObject(Dynamic<?> fxObject) {
        boolean particle = PARTICLE_EMITTER.equals(fxObject.get("type").asString(""));
        return fxObject.update("data", data -> {
            var result = data;
            if (particle) {
                result = result.update("config", V8ToV9Phase3Fix::fixParticleConfig);
            }
            if (result.get("overrides").result().isPresent()) {
                result = result.update("overrides", V8ToV9Phase3Fix::fixOverrides);
            }
            return result;
        });
    }

    static <T> Dynamic<T> fixParticleConfig(Dynamic<T> config) {
        var renderer = config.get("renderer").result().orElse(config.emptyMap());
        var uvAnimation = config.get("uvAnimation").result().orElse(config.emptyMap());
        return config.set("renderer", fixRenderer(renderer)).set("uvAnimation", fixUvAnimation(uvAnimation));
    }

    static <T> Dynamic<T> fixRenderer(Dynamic<T> renderer) {
        var result = renderer;
        if (result.get("legacyStretch").result().isEmpty()) {
            result = result.set("legacyStretch", result.createBoolean(true));
        }
        if (result.get("maxParticleSize").result().isEmpty()) {
            result = result.set("maxParticleSize", result.createFloat(0f));
        }
        return result;
    }

    static <T> Dynamic<T> fixUvAnimation(Dynamic<T> uvAnimation) {
        if (uvAnimation.get("legacyChannels").result().isPresent()) return uvAnimation;
        return uvAnimation.set("legacyChannels", uvAnimation.createBoolean(true));
    }

    /** Only values that replace a whole renderer, sheet or particle config carry the new fields' defaults. */
    private static <T> Dynamic<T> fixOverrides(Dynamic<T> overrides) {
        var modified = overrides.get("modified").result();
        if (modified.isEmpty()) return overrides;
        return overrides.set("modified", overrides.createList(modified.get().asStream().map(entry -> {
            if (entry.get("remove").asBoolean(false) || entry.get("value").result().isEmpty()) return entry;
            var path = entry.get("path").result().map(list -> list.asStream().map(d -> d.asString("")).toList())
                    .orElse(List.of());
            int n = path.size();
            if (n == 0) return entry;
            var last = path.get(n - 1);
            var parent = n >= 2 ? path.get(n - 2) : "";
            var value = entry.get("value").result().get();
            if ("config".equals(last) && value.get("renderer").get("renderMode").result().isPresent()) {
                return entry.set("value", fixParticleConfig(value));
            }
            if ("config".equals(parent) && "renderer".equals(last) && value.get("renderMode").result().isPresent()) {
                return entry.set("value", fixRenderer(value));
            }
            if ("config".equals(parent) && "uvAnimation".equals(last) && value.get("_enable").result().isPresent()) {
                return entry.set("value", fixUvAnimation(value));
            }
            return entry;
        })));
    }
}
