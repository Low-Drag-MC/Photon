package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.mojang.datafixers.DataFix;
import com.mojang.datafixers.TypeRewriteRule;
import com.mojang.datafixers.schemas.Schema;

import static com.mojang.datafixers.DSL.remainderFinder;

/**
 * V9 → V10: a new random curve blends from its curve A to its curve B, as Unity does. Every random curve saved
 * before keeps the band between its lower and higher curve ({@code envelope = true}), wherever it sits under the fx.
 * A single-value override inside a random curve lands on the source's curve, which carries its own stamp.
 */
public final class V9ToV10CurveEnvelopeFix extends DataFix {
    public V9ToV10CurveEnvelopeFix(Schema outputSchema) {
        super(outputSchema, true);
    }

    @Override
    protected TypeRewriteRule makeRule() {
        return fixTypeEverywhereTyped("v9_to_v10_curve_envelope_fix",
                getInputSchema().getType(PhotonReferences.FX_PROJECT),
                typed -> typed.update(remainderFinder(), dynamic -> dynamic.update("fx", LegacyCurves::stampEnvelope)));
    }
}
