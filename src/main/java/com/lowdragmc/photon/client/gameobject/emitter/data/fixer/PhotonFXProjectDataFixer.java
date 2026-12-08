package com.lowdragmc.photon.client.gameobject.emitter.data.fixer;

import com.lowdragmc.photon.gui.editor.FXProject;
import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.DataFixerBuilder;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;

import java.util.function.BiFunction;

public final class PhotonFXProjectDataFixer {
    private static final BiFunction<Integer, Schema, Schema> SAME = Schema::new;
    public static final PhotonFXProjectDataFixer INSTANCE = new PhotonFXProjectDataFixer();
    private final DataFixer dataFixer;
    
    public PhotonFXProjectDataFixer() {
        DataFixerBuilder builder = new DataFixerBuilder(FXProject.VERSION);

        var schema1 = builder.addSchema(1, PhotonSchemas.V1::new);
        var schema2 = builder.addSchema(2, SAME);
        var schema3 = builder.addSchema(3, SAME);
        // V4 introduces the optional Timeline (additive, no field migration needed)
        var schema4 = builder.addSchema(4, SAME);
        var schema5 = builder.addSchema(5, SAME);
        var schema6 = builder.addSchema(6, SAME);
        var schema7 = builder.addSchema(7, SAME);
        var schema8 = builder.addSchema(8, SAME);
        var schema9 = builder.addSchema(9, SAME);
        var schema10 = builder.addSchema(10, SAME);

        builder.addFixer(new MaterialToRendererMaterialsFix(schema2));
        builder.addFixer(new UVAnimationTilesFix(schema3));
        builder.addFixer(new ModelLocationToModelSourceFix(schema5));
        builder.addFixer(new V5ToV6BehaviorFix(schema6));
        builder.addFixer(new V6ToV7Phase1Fix(schema7));
        builder.addFixer(new V7ToV8Phase2Fix(schema8));
        builder.addFixer(new V8ToV9Phase3Fix(schema9));
        builder.addFixer(new V9ToV10CurveEnvelopeFix(schema10));
        this.dataFixer = builder.build().fixer();
    }
    
    public CompoundTag applyFixes(int version, int targetVersion, CompoundTag oldData) {
        // convert to dynamic
        var dynamic = new Dynamic<>(NbtOps.INSTANCE, oldData);
        
        // apply fixer
        Dynamic<?> fixed = dataFixer.update(
                PhotonReferences.FX_PROJECT,
                dynamic,
                version,
                targetVersion
        );
        return (CompoundTag) fixed.getValue();
    }
}
