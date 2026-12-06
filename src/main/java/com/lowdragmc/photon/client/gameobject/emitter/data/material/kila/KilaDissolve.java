package com.lowdragmc.photon.client.gameobject.emitter.data.material.kila;

import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib2.syncdata.annotation.SkipPersistedValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientMode;

import java.util.function.BiConsumer;

/** Eats the particle away along a noise, with a burning edge; progress 0 is whole and 1 is gone. */
public class KilaDissolve extends KilaModule {
    /** ⚠️ ordinals MIRRORED IN {@code kila_dissolve}. */
    public enum Direction {
        NONE, U, V, RADIAL, TEXTURE
    }

    public enum Edge {
        ADD, REPLACE
    }

    @Persisted(subPersisted = true)
    public final KilaTexture texture = new KilaTexture(KilaTextures.NOISE_CLOUD);
    @Persisted(subPersisted = true)
    public final KilaDriver progress = new KilaDriver(0.35f);
    @Persisted
    public float softness = 0.05f;
    @Persisted
    public float sharpen = 1;
    @Persisted(subPersisted = true)
    public final KilaDriver edgeWidth = new KilaDriver(0.08f);
    @Persisted
    public HDRColor edgeColor = new HDRColor(1f, 0.45f, 0.12f, 1f, 3f);
    @Persisted(subPersisted = true)
    public final KilaColorLink edgeColorLink = new KilaColorLink();
    @Persisted(subPersisted = true)
    public final KilaLink softnessLink = new KilaLink();
    @Persisted(subPersisted = true)
    public final KilaLink directionWeightLink = new KilaLink();
    @Persisted
    public Edge edge = Edge.ADD;
    @Persisted
    public boolean edgeTint;
    /** colours the edge across its width; the edge colour tints and brightens it */
    @Persisted
    public boolean edgeGradient;
    /** left = where it burns through, right = where it meets what is left; its alpha fades the band into the rest */
    @Persisted(subPersisted = true)
    public final GradientColor edgeGradientColors = new GradientColor(0xFFFFF4C8, 0xFFFFA030, 0xFFB02800, 0x001A0600);
    @Persisted
    public GradientMode edgeGradientMode = GradientMode.Blend;
    @Persisted
    public Direction direction = Direction.NONE;
    @Persisted
    public float directionWeight = 0.5f;
    @Persisted
    public boolean directionInvert;
    @Persisted(subPersisted = true)
    public final KilaTexture directionTexture = new KilaTexture(KilaTextures.GRADIENT_LINEAR);
    @Persisted(subPersisted = true)
    public final KilaDriver offsetU = new KilaDriver(0);
    @Persisted(subPersisted = true)
    public final KilaDriver offsetV = new KilaDriver(0);

    private final KilaBakedGradient bakedEdge = new KilaBakedGradient(edgeGradientColors, () -> edgeGradientMode);

    @SkipPersistedValue(field = "edgeGradientMode")
    private boolean skipBlendEdgeGradientMode(GradientMode mode) {
        return mode == GradientMode.Blend;
    }

    @Override
    public void beforeDeserialize() {
        edgeGradientMode = GradientMode.Blend;
    }

    @Override
    public String id() {
        return "dissolve";
    }

    @Override
    public Category category() {
        return Category.ALPHA;
    }

    @Override
    public long structure() {
        return (direction == Direction.TEXTURE ? 1 : 0) | (edgeGradient ? 2 : 0);
    }

    @Override
    public void declare(KilaLayout.Builder layout) {
        // KilaDissolveOpts: x = uv flags, z = direction (0 none, 1 u, 2 v, 3 radial, 4 texture), w = edge (0 adds,
        // 1 replaces)
        layout.define("KILA_DISSOLVE").uvChain("KilaDissolve")
                // x = softness, y = sharpen, z = direction weight, w = 1 reverses the direction
                .vec4("KilaDissolveParams")
                // rgb = HDR edge colour, a = 1 tints the edge with the vertex colour
                .vec4("KilaDissolveEdgeColor")
                .source("DISSOLVE", "KilaDissolve", texture, true)
                .params(KilaParam.DISSOLVE_PROGRESS, KilaParam.DISSOLVE_OFFSET_U, KilaParam.DISSOLVE_OFFSET_V,
                        KilaParam.DISSOLVE_EDGE);
        if (edgeGradient) layout.define("KILA_DISSOLVE_RAMP").dynamicTexture("DISSOLVE_RAMP", bakedEdge);
        if (direction == Direction.TEXTURE) {
            layout.define("KILA_DISSOLVE_DIRTEX").vec4("KilaDissolveDirST", 1, 1, 0, 0)
                    .vec4("KilaDissolveDirChannel", 1, 0, 0, 0).texture("DISSOLVE_DIR", directionTexture);
        }
    }

    @Override
    public void apply(KilaValues values, boolean preview, float[] scratch) {
        texture.uploadUv(values, "KilaDissolve");
        // y: the direction texture is sRGB-encoded data, decoded before use
        values.set("KilaDissolveOpts", texture.flags(), directionTexture.flags() & KilaTexture.FLAG_SRGB,
                direction.ordinal(), edge.ordinal());
        texture.uploadSource(values, "KilaDissolve", scratch);
        values.set("KilaDissolveParams", softness, sharpen, directionWeight, directionInvert ? 1f : 0f);
        var color = edgeColor.toVector4fOpaque();
        values.set("KilaDissolveEdgeColor", color.x, color.y, color.z, edgeTinted() ? 1f : 0f);
        if (direction == Direction.TEXTURE) {
            var dir = directionTexture;
            values.set("KilaDissolveDirST", dir.tiling.x, dir.tiling.y, dir.offset.x, dir.offset.y);
            dir.uploadChannel(values, "KilaDissolveDirChannel", scratch);
        }
    }

    @Override
    public void textures(java.util.function.Consumer<KilaTexture> out) {
        out.accept(texture);
        out.accept(directionTexture);
    }

    @Override
    public void drivers(BiConsumer<KilaParam, KilaDriver> out) {
        out.accept(KilaParam.DISSOLVE_PROGRESS, progress);
        out.accept(KilaParam.DISSOLVE_OFFSET_U, offsetU);
        out.accept(KilaParam.DISSOLVE_OFFSET_V, offsetV);
        out.accept(KilaParam.DISSOLVE_EDGE, edgeWidth);
    }

    @Override
    public void links(BiConsumer<KilaLink.Slot, KilaLink> out) {
        out.accept(KilaLink.Slot.DISSOLVE_SOFTNESS, softnessLink);
        if (direction != Direction.NONE) out.accept(KilaLink.Slot.DISSOLVE_DIRECTION, directionWeightLink);
    }

    /** an edge colour that follows the particle colour already carries it */
    public boolean edgeTinted() {
        return edgeTint && edgeColorLink.source != KilaColorLink.Source.VERTEX_COLOR;
    }

    @Override
    public void colorLinks(BiConsumer<KilaColorLink.Slot, KilaColorLink> out) {
        out.accept(KilaColorLink.Slot.DISSOLVE_EDGE, edgeColorLink);
    }

    @Override
    public void buildModuleConfigurator(ConfiguratorGroup group) {
        KilaUI.driver(group, "kila.dissolve.progress", progress, 0, 1);
        KilaUI.texture(group, "kila.dissolve.texture", texture, KilaUI.TextureKind.SCALAR, true, true);
        KilaUI.linked(group, "kila.dissolve.softness", () -> softness, v -> softness = v, 0.05f, 0, 1, softnessLink);
        KilaUI.number(group, "kila.dissolve.sharpen", () -> sharpen, v -> sharpen = v, 1, 0.05f, 16);
        KilaUI.driver(group, "kila.dissolve.edge_width", edgeWidth, 0, 1);
        KilaUI.linkedColor(group, "kila.dissolve.edge_color", () -> edgeColor, v -> edgeColor = v, false, edgeColorLink);
        KilaUI.choice(group, "kila.dissolve.edge", Edge.values(), () -> edge, v -> edge = v);
        KilaUI.bool(group, "kila.dissolve.edge_tint", () -> edgeTint, v -> edgeTint = v);
        KilaUI.bool(group, "kila.dissolve.edge_gradient", () -> edgeGradient, v -> edgeGradient = v);
        KilaUI.showWhen(group, KilaUI.gradient(group, "kila.dissolve.edge_gradient_colors", edgeGradientColors::copy,
                v -> KilaBakedGradient.copy(v, edgeGradientColors),
                new GradientMode.Binding(() -> edgeGradientMode, v -> edgeGradientMode = GradientMode.orBlend(v))), () -> edgeGradient);
        var dir = KilaUI.subGroup(group, "kila.dissolve.direction", true);
        KilaUI.choice(dir, "kila.dissolve.direction.mode", Direction.values(), () -> direction, v -> direction = v);
        KilaUI.linked(dir, "kila.dissolve.direction.weight", () -> directionWeight, v -> directionWeight = v, 0.5f, 0, 1,
                directionWeightLink);
        KilaUI.bool(dir, "kila.dissolve.direction.invert", () -> directionInvert, v -> directionInvert = v);
        var textured = new ConfiguratorGroup().hideTitle().setCollapse(false);
        KilaUI.texture(textured, "kila.dissolve.direction.texture", directionTexture, KilaUI.TextureKind.SCALAR, false);
        KilaUI.vec2(textured, "kila.texture.tiling", () -> directionTexture.tiling, v -> directionTexture.tiling = v);
        KilaUI.vec2(textured, "kila.texture.offset", () -> directionTexture.offset, v -> directionTexture.offset = v);
        dir.addConfigurator(textured);
        KilaUI.showWhen(dir, textured, () -> direction == Direction.TEXTURE);
        KilaUI.driver(group, "kila.dissolve.offset_u", offsetU, -16, 16);
        KilaUI.driver(group, "kila.dissolve.offset_v", offsetV, -16, 16);
    }
}
