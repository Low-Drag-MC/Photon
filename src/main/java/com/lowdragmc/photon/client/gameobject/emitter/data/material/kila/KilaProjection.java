package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.shadergraph.PhotonShaderCompiler;

/**
 * Paints the particle onto the scene behind it, inside a box its quad sets, or in the box modes the particle's own
 * pose. The quad must cover the decal on screen (a billboard twice the decal's size does), and the material draws it
 * without a depth test.
 */
public class KilaProjection extends KilaModule {
    /** ⚠️ ordinals MIRRORED IN {@code kila.fsh} (KilaProjectionShape.x). */
    public enum Orientation {
        /** flat on the ground under the particle's centre, whichever way the quad faces */
        GROUND,
        /** the quad's own plane: for a quad laid on a surface and seen from the front */
        QUAD,
        /** a box at the particle's centre turned with the emitter, reaching the depth along the emitter's up */
        EMITTER,
        /** a box at the particle's centre turned with the particle, sized by its 3D size */
        PARTICLE;

        /** Whether the box comes from the particle's pose rather than from the quad's corners. */
        public boolean posed() {
            return this == EMITTER || this == PARTICLE;
        }
    }

    private static final String[] POSE_CHANNELS = {"addition_gpu_data.world_position", "addition_gpu_data.size"};

    @Persisted
    public Orientation orientation = Orientation.GROUND;
    /** the decal's width as a share of the quad's; posed, the box's half extent per unit of particle size */
    @Persisted
    public float size = 0.5f;
    /** blocks up and down from the particle's centre */
    @Persisted
    public float depth = 1.5f;
    /** 0..1 of the depth where it starts fading out */
    @Persisted
    public float fade = 0.6f;
    /** only surfaces square to the box's up */
    @Persisted
    public boolean facingOnly = true;

    @Override
    public String id() {
        return "projection";
    }

    @Override
    public Category category() {
        return Category.TEXTURE;
    }

    @Override
    public long structure() {
        return orientation.posed() ? orientation.ordinal() : 0;
    }

    @Override
    public void declare(KilaLayout.Builder layout) {
        layout.define("KILA_PROJECTION").define("KILA_REL_POS")
                // x = box half-height in blocks, y = where in that it starts fading, z = 1 keeps only faces square to
                // up, w = 1 while the scene depth is bound
                .vec4("KilaProjection", 1.5f, 0.6f, 1, 0)
                // x = orientation (⚠️ ordinals MIRRORED IN kila.fsh: 0 ground, 1 the quad's own plane), y = the decal's
                // width as a share of the quad's
                .vec4("KilaProjectionShape", 0, 0.5f, 0, 0)
                .sampler(PhotonShaderCompiler.SCENE_DEPTH);
        if (orientation.posed()) {
            // the box is posed around the particle's world position, brought back to camera space with KilaCameraPos
            layout.define("KILA_PROJECTION_BOX");
            if (orientation == Orientation.PARTICLE) layout.define("KILA_PROJECTION_PARTICLE");
        }
    }

    /** The particle data a box mode reads its pose from: the draw must carry the particle's data record. */
    public long channelMask() {
        if (!orientation.posed()) return 0L;
        long mask = 0L;
        for (var id : POSE_CHANNELS) mask |= bit(id);
        return mask | bit(orientation == Orientation.PARTICLE ? "addition_gpu_data.rotation" : "addition_gpu_data.emitter_rotation");
    }

    private static long bit(String id) {
        var channel = PhotonGpuChannels.byId(id);
        return channel == null ? 0L : channel.bit();
    }

    @Override
    public void apply(KilaValues values, boolean preview, float[] scratch) {
        boolean bound = KilaDepth.sceneBound(preview);
        values.set("KilaProjection", Math.max(depth, 0.01f), fade, facingOnly ? 1f : 0f, bound ? 1f : 0f);
        values.set("KilaProjectionShape", (float) orientation.ordinal(), size, 0f, 0f);
    }

    @Override
    public void buildModuleConfigurator(ConfiguratorGroup group) {
        KilaUI.choice(group, "kila.projection.orientation", Orientation.values(), () -> orientation, v -> orientation = v);
        KilaUI.number(group, "kila.projection.size", () -> size, v -> size = v, 0.5f, 0.01f, 1);
        KilaUI.showWhen(group, KilaUI.number(group, "kila.projection.depth", () -> depth, v -> depth = v, 1.5f, 0.01f, 64),
                () -> orientation != Orientation.PARTICLE);
        KilaUI.number(group, "kila.projection.fade", () -> fade, v -> fade = v, 0.6f, 0, 1);
        KilaUI.bool(group, "kila.projection.facing_only", () -> facingOnly, v -> facingOnly = v);
    }
}
