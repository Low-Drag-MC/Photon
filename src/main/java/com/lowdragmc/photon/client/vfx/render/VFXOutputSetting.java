package com.lowdragmc.photon.client.vfx.render;

import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.accessors.Vector3fAccessor;
import com.lowdragmc.lowdraglib2.configurator.ui.BooleanConfigurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.syncdata.IPersistedSerializable;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.RendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.OwnTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.IModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.JsonModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshDataConfigurator;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** How an object playing a VFX graph draws one of its outputs. What order the particles go in is the graph's to say. */
@Getter
@Setter
public class VFXOutputSetting extends RendererSetting implements IConfigurable, IPersistedSerializable {
    /** Rows of the base class that belong to the graph or to the object as a whole. */
    private static final Set<String> NOT_PER_OUTPUT = Set.of("vertexSortingMode", "cull");
    /** Smoke and liquids are drawn in a way of their own, without a material. */
    private static final Set<String> NOT_WITHOUT_MATERIAL = Set.of("materials", "layer", "customMask", "portal");

    @Nullable
    @Getter(lombok.AccessLevel.NONE)
    protected MeshData model;
    @Persisted
    protected boolean shade = true;
    @Persisted
    protected boolean useBlockUV = true;
    @Persisted
    protected boolean tangent = false;
    @Persisted
    protected Vector3f modelPivot = new Vector3f();

    public VFXOutputSetting() {
        materials.add(new MaterialSetting());
    }

    public MeshData getModel() {
        if (model == null) model = new MeshData(new JsonModelSource(ResourceLocation.parse("block/dirt")));
        return model;
    }

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    public static class Runtime extends RendererSetting.Runtime {
        public final RuntimeValue<MeshData> model;
        public final RuntimeValue<Boolean> shade;
        public final RuntimeValue<Boolean> useBlockUV;
        public final RuntimeValue<Boolean> tangent;
        public final RuntimeValue<Vector3f> modelPivot;
        /** What the graph has it draw, whatever its model is. */
        @Nullable
        private IModelSource given;

        private Runtime(VFXOutputSetting config) {
            super(config);
            model = new RuntimeValue<>(config::getModel);
            shade = new RuntimeValue<>(config::isShade);
            useBlockUV = new RuntimeValue<>(config::isUseBlockUV);
            tangent = new RuntimeValue<>(config::isTangent);
            modelPivot = new RuntimeValue<>(config::getModelPivot);
        }

        public MeshData getModel() {
            return model.get();
        }

        public IModelSource getModelSource() {
            return given != null ? given : getModel().getSource();
        }

        void give(@Nullable IModelSource model) {
            given = model;
        }

        /** Whether the materials show what is on the model by itself. */
        boolean showsOwnTexture() {
            return OwnTexture.isUsed(getMaterials());
        }

        public boolean isShade() {
            return shade.get();
        }

        public boolean isUseBlockUV() {
            return useBlockUV.get();
        }

        public boolean isTangent() {
            return tangent.get();
        }

        public Vector3f getModelPivot() {
            return modelPivot.get();
        }

        @Override
        public boolean hasOverride() {
            return super.hasOverride() || model.isOverridden() || shade.isOverridden() || useBlockUV.isOverridden()
                    || tangent.isOverridden() || modelPivot.isOverridden();
        }

        @Override
        public void clear() {
            super.clear();
            model.clear();
            shade.clear();
            useBlockUV.clear();
            tangent.clear();
            modelPivot.clear();
        }

        // each output keeps geometry of its own, so outputs with different meshes can share a pass
        @Override
        public boolean effectiveEquals(RendererSetting.Runtime o) {
            return o instanceof Runtime other && super.effectiveEquals(o) && isTangent() == other.isTangent();
        }

        @Override
        public int effectiveHashCode() {
            return Objects.hash(super.effectiveHashCode(), isTangent());
        }
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.@NotNull Provider provider) {
        var tag = IPersistedSerializable.super.serializeNBT(provider);
        if (model != null) tag.put("model", model.serializeNBT(provider));
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.@NotNull Provider provider, @NotNull CompoundTag tag) {
        IPersistedSerializable.super.deserializeNBT(provider, tag);
        if (tag.contains("model")) model = new MeshData(tag.getCompound("model"));
    }

    /** @param given whether the graph says which mesh it is */
    public void buildConfigurator(ConfiguratorGroup father, CompiledVFX.Shape shape, boolean given) {
        if (shape == CompiledVFX.Shape.MESH) buildMeshConfigurator(father, given);
        var staging = new ConfiguratorGroup();
        IConfigurable.super.buildConfigurator(staging);
        for (var row : List.copyOf(staging.getConfigurators())) {
            var field = row.getSourceField();
            if (field != null && field.getDeclaringClass() == RendererSetting.class
                    && (NOT_PER_OUTPUT.contains(field.getName()) || (shape == CompiledVFX.Shape.SMOKE || shape == CompiledVFX.Shape.LIQUID) && NOT_WITHOUT_MATERIAL.contains(field.getName()))) continue;
            father.addConfigurator(row);
        }
    }

    private void buildMeshConfigurator(ConfiguratorGroup father, boolean given) {
        if (!given) father.addConfigurator(new MeshDataConfigurator("ParticleRendererSetting.model", this::getModel, this::setModel, new MeshData(), true));
        father.addConfigurators(
                new BooleanConfigurator("ParticleRendererSetting.shade", this::isShade, this::setShade, true, true)
                        .setTips("photon.emitter.config.renderer.renderMode.model.shade"),
                new BooleanConfigurator("ParticleRendererSetting.useBlockUV", this::isUseBlockUV, this::setUseBlockUV, true, true)
                        .setTips("photon.emitter.config.renderer.renderMode.model.useBlockUV"),
                new BooleanConfigurator("ParticleRendererSetting.tangent", this::isTangent, this::setTangent, false, true)
                        .setTips("photon.emitter.config.renderer.renderMode.model.tangent"));
        try {
            father.addConfigurators(new Vector3fAccessor().create("ParticleRendererSetting.modelPivot", this::getModelPivot,
                            this::setModelPivot, true, VFXOutputSetting.class.getDeclaredField("modelPivot"), this)
                    .setTips("photon.emitter.config.renderer.renderMode.model.modelPivot"));
        } catch (NoSuchFieldException e) {
            throw new AssertionError(e);
        }
    }
}
