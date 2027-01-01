package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorSelectorConfigurator;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshDataConfigurator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/** Another model, cut into {@link MeshFracture pieces}: as many parts as there are pieces. */
@OnlyIn(Dist.CLIENT)
@LDLRegisterClient(name = "broken", registry = "photon:model_source")
public final class BrokenModelSource implements IModelSource {
    /** What the new faces are textured with. */
    public enum Inside {
        /** With what is on the old one next to it. */
        Outside,
        Block,
        /** The texture of the material, once a block. */
        Whole_Texture,
        /** There is none: the pieces are sheets of its skin, for glass, shields and eggs. */
        Hollow
    }

    private IModelSource source = new JsonModelSource();
    @Configurable(name = "BrokenModelSource.pieces", tips = "photon.model_source.broken.pieces.tips")
    @ConfigNumber(range = {1, 2000}, wheel = 1)
    private int pieces = 40;
    @Configurable(name = "BrokenModelSource.seed", tips = "photon.model_source.broken.seed.tips")
    private int seed;
    @Configurable(name = "BrokenModelSource.uneven", tips = "photon.model_source.broken.uneven.tips")
    @ConfigNumber(range = {0, 1}, wheel = 0.05)
    private float uneven = 0.6f;
    @Configurable(name = "BrokenModelSource.gathered", tips = "photon.model_source.broken.gathered.tips")
    @ConfigNumber(range = {0, 1}, wheel = 0.05)
    private float gathered;
    @Configurable(name = "BrokenModelSource.focus", tips = "photon.model_source.broken.focus.tips")
    private Vector3f focus = new Vector3f();
    @Configurable(name = "BrokenModelSource.inside", tips = "photon.model_source.broken.inside.tips")
    private Inside inside = Inside.Outside;
    @Configurable(name = "BrokenModelSource.block", tips = "photon.model_source.broken.block.tips")
    private BlockState block = Blocks.STONE.defaultBlockState();
    @Configurable(name = "BrokenModelSource.repeat", tips = "photon.model_source.broken.repeat.tips")
    @ConfigNumber(range = {0.05, 16}, wheel = 0.25)
    private float repeat = 1;
    @Configurable(name = "BrokenModelSource.brightness", tips = "photon.model_source.broken.brightness.tips")
    @ConfigNumber(range = {0, 1}, wheel = 0.05)
    private float brightness = 0.75f;

    /** The mesh of one that moves by itself, as it stood when it was first asked for. */
    @Nullable
    private PhotonMesh still;

    private record Cut(MeshFracture.Settings settings, Inside inside, BlockState block) {
    }

    /** Those of one mesh that were asked for last. In the editor every step of a slider makes another. */
    private static final class Cuts extends LinkedHashMap<Cut, PhotonMesh> {
        private static final int MOST = 24;

        private Cuts() {
            super(16, 0.75f, true);
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<Cut, PhotonMesh> eldest) {
            return size() > MOST;
        }
    }

    public BrokenModelSource() {
    }

    public BrokenModelSource(IModelSource source, int pieces) {
        this.source = source;
        this.pieces = pieces;
    }

    public BrokenModelSource setSeed(int seed) {
        this.seed = seed;
        return this;
    }

    /** 0 for pieces of about the same size, 1 for what luck brings. */
    public BrokenModelSource setUneven(float uneven) {
        this.uneven = uneven;
        return this;
    }

    /** The nearer to {@code focus} the smaller they are, as where something hit it: 0 for not at all, 1 for splinters. */
    public BrokenModelSource setGathered(float gathered, Vector3f focus) {
        this.gathered = gathered;
        this.focus = new Vector3f(focus);
        return this;
    }

    public BrokenModelSource setInside(Inside inside, float brightness) {
        this.inside = inside;
        this.brightness = brightness;
        return this;
    }

    public BrokenModelSource setInside(BlockState block, float brightness) {
        this.block = block;
        return setInside(Inside.Block, brightness);
    }

    public IModelSource source() {
        return source;
    }

    /** How many are asked for; what is not in one piece to begin with can fall into more. */
    public int pieces() {
        return pieces;
    }

    private BrokenModelSource of(IModelSource other) {
        var broken = new BrokenModelSource(other, pieces).setSeed(seed).setUneven(uneven).setGathered(gathered, focus).setInside(inside, brightness);
        broken.block = block;
        broken.repeat = repeat;
        return broken;
    }

    @Override
    public PhotonMesh getMesh() {
        return cut(whole(), source.hasAtlasUV());
    }

    private PhotonMesh whole() {
        var now = source.getMesh();
        if (source.asDynamic() == null) return now;
        if (still == null || still.topology() != now.topology()) still = now.still();
        return still;
    }

    @Override
    public Supplier<PhotonMesh> loading() {
        var whole = source.loading();
        boolean atlas = source.hasAtlasUV();
        return () -> cut(whole.get(), atlas);
    }

    @Override
    public void preload(PreloadContext context) {
        source.preload(context);
        context.onRenderThread(() -> context.offThread(loading()::get));
    }

    private PhotonMesh cut(PhotonMesh whole, boolean atlas) {
        if (whole.isEmpty()) return whole;
        var cut = new Cut(new MeshFracture.Settings(pieces, seed, uneven, brightness, repeat, gathered, new Vector3f(focus), inside == Inside.Hollow), inside, block);
        var cuts = whole.keep(Cuts.class, Cuts::new);
        synchronized (cuts) {
            var known = cuts.get(cut);
            if (known == null) cuts.put(cut, known = MeshFracture.cut(whole, cut.settings, insides(whole, atlas)));
            return known;
        }
    }

    private MeshFracture.Insides insides(PhotonMesh whole, boolean atlas) {
        return switch (inside) {
            case Whole_Texture, Hollow -> (x, y, z) -> null;
            case Block -> {
                var bounds = bounds(Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getParticleIcon(block));
                yield atlas ? (x, y, z) -> bounds : whole.spriteBounds().length > 0 ? new Nearest(whole) : (x, y, z) -> null;
            }
            case Outside -> whole.spriteBounds().length > 0 ? new Nearest(whole) : (x, y, z) -> null;
        };
    }

    private static float[] bounds(TextureAtlasSprite sprite) {
        return new float[]{sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1()};
    }

    /** The sprite of the face whose middle is nearest. */
    private record Nearest(PhotonMesh mesh) implements MeshFracture.Insides {
        @Override
        public float[] sprite(double x, double y, double z) {
            var bounds = mesh.spriteBounds();
            if (bounds.length == 0) return null;
            var g = mesh.geometry();
            double least = Double.MAX_VALUE;
            int nearest = -1;
            for (int i = 0; i < mesh.indices().length; i += 3) {
                // one with holes has none
                if (!PhotonMesh.hasSprite(bounds, mesh.indices()[i])) continue;
                int a = PhotonMesh.geometryOffset(mesh.indices()[i]), b = PhotonMesh.geometryOffset(mesh.indices()[i + 1]), c = PhotonMesh.geometryOffset(mesh.indices()[i + 2]);
                double dx = (g[a] + g[b] + g[c]) / 3 - x, dy = (g[a + 1] + g[b + 1] + g[c + 1]) / 3 - y, dz = (g[a + 2] + g[b + 2] + g[c + 2]) / 3 - z;
                double away = dx * dx + dy * dy + dz * dz;
                if (away >= least) continue;
                least = away;
                nearest = mesh.indices()[i];
            }
            if (nearest < 0) return null;
            int at = PhotonMesh.spriteOffset(nearest);
            return new float[]{bounds[at], bounds[at + 1], bounds[at + 2], bounds[at + 3]};
        }
    }

    @Override
    public IModelSource taken(Moment moment) {
        var taken = source.taken(moment).still();
        return taken == source ? this : of(taken);
    }

    @Override
    public int texture() {
        return source.texture();
    }

    @Override
    public IModelSource textured() {
        var textured = source.textured();
        return textured == source ? this : of(textured);
    }

    @Override
    public void shown(Moment moment) {
        source.shown(moment);
    }

    @Override
    public boolean hasAtlasUV() {
        return source.hasAtlasUV();
    }

    @Override
    public void invalidate() {
        source.invalidate();
    }

    @Override
    public IModelSource copy() {
        return of(source.copy());
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        father.addConfigurator(new ConfiguratorSelectorConfigurator<>("photon.model_source", () -> source.name(),
                name -> source = PhotonRegistries.MODEL_SOURCES.get(name).value().get(), "json_model", true,
                PhotonRegistries.MODEL_SOURCES.keys().stream().filter(name -> !name.equals("broken") && !name.equals("multi_mesh")).toList(),
                name -> "photon.model_source." + name, (name, group) -> source.buildConfigurator(group)));
        father.addConfigurator(new MeshDataConfigurator("MultiMesh.mesh", () -> new MeshData(source), mesh -> source = mesh.getSource(), new MeshData(), true)
                .setFilter(mesh -> !(mesh.getSource() instanceof BrokenModelSource) && mesh.getSource().asMultiMesh() == null));
        IModelSource.super.buildConfigurator(father);
    }

    @Override
    public Tag serializeAdditionalNBT(HolderLookup.@NotNull Provider provider) {
        var tag = new CompoundTag();
        tag.put("source", source.serializeWrapper());
        return tag;
    }

    /** One whose mod is gone stays what it is to begin with, or the whole effect would not load. */
    @Override
    public void deserializeNBT(HolderLookup.@NotNull Provider provider, CompoundTag tag) {
        IModelSource.super.deserializeNBT(provider, BlocksModelSource.known(tag));
    }

    @Override
    public void deserializeAdditionalNBT(Tag tag, HolderLookup.@NotNull Provider provider) {
        source = tag instanceof CompoundTag compound && compound.contains("source", Tag.TAG_COMPOUND)
                ? IModelSource.deserializeWrapper(compound.getCompound("source")) : new JsonModelSource();
        // one of its own kind could go on forever
        if (source instanceof BrokenModelSource) source = new JsonModelSource();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof BrokenModelSource other && pieces == other.pieces && seed == other.seed && uneven == other.uneven && inside == other.inside
                && block == other.block && gathered == other.gathered && focus.equals(other.focus) && repeat == other.repeat && brightness == other.brightness && source.equals(other.source);
    }

    @Override
    public int hashCode() {
        return Objects.hash(source, pieces, seed, uneven, gathered, focus, inside, block, repeat, brightness);
    }
}
