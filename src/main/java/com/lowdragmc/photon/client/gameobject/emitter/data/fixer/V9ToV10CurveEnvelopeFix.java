package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.mojang.datafixers.DataFix;
import com.mojang.datafixers.TypeRewriteRule;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;

import static com.mojang.datafixers.DSL.remainderFinder;

/**
 * V9 → V10: a random curve now blends from its first curve to its second by the particle's random value, as Unity
 * does, so the two may cross. Every random curve saved before keeps the band between its lower and higher curve
 * ({@code envelope = true}): in objects at any depth, in a switched-off module that still saves its values, in an
 * instance override that replaces a whole value, and in the timeline. An override of a single value inside a random
 * curve is left alone; the curve it lands on comes from the source, which carries its own stamp.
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
