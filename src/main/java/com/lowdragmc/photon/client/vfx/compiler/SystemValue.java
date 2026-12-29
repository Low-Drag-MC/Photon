package com.lowdragmc.photon.client.vfx.compiler;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;

public enum SystemValue {
    /** Seconds since the effect began, at the end of the step. */
    TIME("pv_time", GlslType.FLOAT),
    /** The length of the whole step; a particle just born goes through less of it. */
    STEP_TIME("pv_stepTime", GlslType.FLOAT),
    STEP_INDEX("pv_stepIndex", GlslType.INT),
    /** Seconds since the effect was told to stop, 0 before that. */
    STOPPED("pv_stopped", GlslType.FLOAT),
    SEED("pv_systemSeed", GlslType.INT),
    /** The share of its births the effect gets: 1 up close, less from afar. */
    DETAIL("pv_detail", GlslType.FLOAT),
    /** The playing object's, in blocks a second along the world's axes. */
    OBJECT_VELOCITY("pv_objectVelocity", GlslType.VEC3);

    private final ShaderExpr expression;

    SystemValue(String code, GlslType type) {
        expression = new ShaderExpr(code, type);
    }

    ShaderExpr expression() {
        return expression;
    }
}
