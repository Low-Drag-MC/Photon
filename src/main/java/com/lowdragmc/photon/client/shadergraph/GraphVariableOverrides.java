package com.lowdragmc.photon.client.shadergraph;

import com.lowdragmc.kilagraph.rendertype.RenderTypeGraphTypes;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.gui.ui.data.Tooltips;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.IFieldValueConfigurable;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.graph.Graph;
import com.lowdragmc.lowdraglib2.nodegraphtookit.api.type.TypeHandle;
import com.lowdragmc.photon.client.vfx.data.ListValue;
import com.lowdragmc.photon.client.vfx.data.mesh.MeshValue;
import com.lowdragmc.photon.client.vfx.data.points.PointsValue;
import com.lowdragmc.photon.client.vfx.data.volume.VolumeValue;
import com.lowdragmc.photon.gui.editor.OverriddenRow;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Values for a graph's exposed variables, by name. A variable without one keeps following the graph's default. */
public final class GraphVariableOverrides {
    private final Map<String, Object> values = new LinkedHashMap<>();
    @Nullable
    private CompoundTag saved;
    /** Of {@link #saved}, 0 while unknown. Render passes ask for it every frame. */
    private int hash;

    public boolean isEmpty() {
        return values.isEmpty();
    }

    public boolean has(String name) {
        return values.containsKey(name);
    }

    @Nullable
    public Object get(String name) {
        return values.get(name);
    }

    public void put(String name, Object value) {
        values.put(name, value);
        saved = null;
    }

    public boolean remove(String name) {
        saved = null;
        return values.remove(name) != null;
    }

    public void clear() {
        values.clear();
        saved = null;
    }

    public void forEach(BiConsumer<String, Object> action) {
        values.forEach(action);
    }

    /** Drops values whose variable has another type by now: they would break the new type's editor. */
    public void reconcile(Graph graph) {
        if (values.isEmpty()) return;
        var expected = new HashMap<String, Class<?>>();
        for (var declaration : graph.graphModel.getGraphVariableModels()) {
            if (declaration == null) continue;
            var def = declaration.tryGetDefaultValue(declaration.getDataType()).result().orElse(null);
            if (def != null) expected.put(declaration.getName(), def.getClass());
        }
        if (values.entrySet().removeIf(entry -> {
            var type = expected.get(entry.getKey());
            return type != null && !type.isInstance(entry.getValue());
        })) {
            saved = null;
        }
    }

    /** The same tag until something changes. Values like gradients have no equals of their own, their tags do. */
    public CompoundTag save() {
        if (saved == null) {
            var tag = new CompoundTag();
            values.forEach((name, value) -> {
                var encoded = encode(value);
                if (encoded != null) tag.put(name, encoded);
            });
            saved = tag;
            hash = 0;
        }
        return saved;
    }

    public void load(CompoundTag tag) {
        clear();
        for (var name : tag.getAllKeys()) {
            var value = decode(tag.get(name));
            if (value != null) values.put(name, value);
        }
    }

    @Override
    public boolean equals(Object o) {
        return this == o || o instanceof GraphVariableOverrides other && save().equals(other.save());
    }

    @Override
    public int hashCode() {
        var tag = save();
        if (hash == 0) hash = tag.hashCode();
        return hash;
    }

    /** Says its own type, so it can be read without the graph. */
    @Nullable
    private static Tag encode(Object value) {
        return switch (value) {
            case Float f -> FloatTag.valueOf(f);
            case Integer i -> IntTag.valueOf(i);
            case Boolean b -> ByteTag.valueOf(b);
            case Vector2f v -> floatList(v.x, v.y);
            case Vector3f v -> floatList(v.x, v.y, v.z);
            case Vector4f v -> floatList(v.x, v.y, v.z, v.w);
            case RenderTypeGraphTypes.Sampler2DValue sampler ->
                    typed("sampler", RenderTypeGraphTypes.SAMPLER2D_CODEC.encodeStart(NbtOps.INSTANCE, sampler)
                            .result().orElse(null));
            case RenderTypeGraphTypes.GradientValue gradient ->
                    typed("gradient", RenderTypeGraphTypes.GRADIENT_CODEC.encodeStart(NbtOps.INSTANCE, gradient)
                            .result().orElse(null));
            case RenderTypeGraphTypes.CurveValue curve ->
                    typed("curve", RenderTypeGraphTypes.CURVE_CODEC.encodeStart(NbtOps.INSTANCE, curve)
                            .result().orElse(null));
            // a plain list of its floats would be read back as nothing
            case HDRColor hdr ->
                    typed("hdr_color", HDRColor.CODEC.encodeStart(NbtOps.INSTANCE, hdr).result().orElse(null));
            case MeshValue mesh -> typed("mesh", mesh.tag());
            case VolumeValue volume -> typed("volume", volume.tag());
            case PointsValue points -> typed("points", points.tag());
            case ListValue list -> typed("list", ListValue.CODEC.encodeStart(NbtOps.INSTANCE, list).result().orElse(null));
            default -> null;
        };
    }

    @Nullable
    private static Object decode(@Nullable Tag tag) {
        return switch (tag) {
            case FloatTag f -> f.getAsFloat();
            case IntTag i -> i.getAsInt();
            case ByteTag b -> b.getAsByte() != 0;
            case ListTag list -> switch (list.size()) {
                case 2 -> new Vector2f(list.getFloat(0), list.getFloat(1));
                case 3 -> new Vector3f(list.getFloat(0), list.getFloat(1), list.getFloat(2));
                case 4 -> new Vector4f(list.getFloat(0), list.getFloat(1), list.getFloat(2), list.getFloat(3));
                default -> null;
            };
            case CompoundTag compound -> switch (compound.getString("type")) {
                case "sampler" -> RenderTypeGraphTypes.SAMPLER2D_CODEC.parse(NbtOps.INSTANCE, compound.get("data"))
                        .result().orElse(null);
                case "gradient" -> RenderTypeGraphTypes.GRADIENT_CODEC.parse(NbtOps.INSTANCE, compound.get("data"))
                        .result().orElse(null);
                case "curve" -> RenderTypeGraphTypes.CURVE_CODEC.parse(NbtOps.INSTANCE, compound.get("data"))
                        .result().orElse(null);
                case "mesh" -> MeshValue.CODEC.parse(NbtOps.INSTANCE, compound.get("data")).result().orElse(null);
                case "volume" -> VolumeValue.CODEC.parse(NbtOps.INSTANCE, compound.get("data")).result().orElse(null);
                case "points" -> PointsValue.CODEC.parse(NbtOps.INSTANCE, compound.get("data")).result().orElse(null);
                case "list" -> ListValue.CODEC.parse(NbtOps.INSTANCE, compound.get("data")).result().orElse(null);
                case "hdr_color" -> HDRColor.CODEC.parse(NbtOps.INSTANCE, compound.get("data"))
                        .result().orElse(null);
                default -> null;
            };
            case null, default -> null;
        };
    }

    private static ListTag floatList(float... components) {
        var list = new ListTag();
        for (var component : components) list.add(FloatTag.valueOf(component));
        return list;
    }

    @Nullable
    private static Tag typed(String type, @Nullable Tag data) {
        if (data == null) return null;
        var tag = new CompoundTag();
        tag.putString("type", type);
        tag.put("data", data);
        return tag;
    }

    /**
     * @param used    whether the compiled graph has a use for the variable; the others are left out
     * @param changed gets every value the user gives, and null once they take it back
     */
    public void buildConfigurators(ConfiguratorGroup group, Graph graph, Predicate<String> used,
                                   BiConsumer<String, Object> changed) {
        group.removeAllConfigurators();
        for (var declaration : graph.graphModel.getGraphVariableModels()) {
            if (declaration == null || !used.test(declaration.getName())) continue;
            var name = declaration.getName();
            var row = new Row(name, declaration.getDataTypeHandle(),
                    declaration.tryGetDefaultValue(declaration.getDataType()).result().orElse(null), changed);
            var sub = new ConfiguratorGroup(name);
            sub.setCollapse(false);
            row.buildConfigurator(sub);
            OverriddenRow.attach(sub, () -> has(name), () -> {
                remove(name);
                changed.accept(name, null);
                buildConfigurators(group, graph, used, changed);
                group.notifyChanges();
            });
            group.addConfigurators(sub);
        }
    }

    /** Copies what an editor would change in place, so it never edits the graph's own default. */
    @Nullable
    private static Object copyOf(@Nullable Object value) {
        return switch (value) {
            case RenderTypeGraphTypes.GradientValue gradient -> gradient.copy();
            case RenderTypeGraphTypes.CurveValue curve -> curve.copy();
            case Vector2f v -> new Vector2f(v);
            case Vector3f v -> new Vector3f(v);
            case Vector4f v -> new Vector4f(v);
            case null, default -> value;
        };
    }

    private final class Row implements IFieldValueConfigurable {
        private final String name;
        private final TypeHandle type;
        @Nullable
        private final Object defaultValue;
        private final BiConsumer<String, Object> changed;

        private Row(String name, TypeHandle type, @Nullable Object defaultValue, BiConsumer<String, Object> changed) {
            this.name = name;
            this.type = type;
            this.defaultValue = defaultValue;
            this.changed = changed;
        }

        @Override
        public void setValue(Object value) {
            if (value == null) return;
            put(name, value);
            changed.accept(name, value);
        }

        @SuppressWarnings("unchecked")
        @Override
        public <T> T getValue() {
            var value = get(name);
            // the variable may have changed its type since the last reconcile
            boolean fits = value != null && (defaultValue == null || defaultValue.getClass().isInstance(value));
            return (T) (fits ? value : copyOf(defaultValue));
        }

        @SuppressWarnings("unchecked")
        @Override
        public <T> T getDefaultValue() {
            return (T) copyOf(defaultValue);
        }

        @Override
        public Tooltips getTooltips() {
            return Tooltips.of(new String[0]);
        }

        @Override
        public void buildConfigurator(ConfiguratorGroup father) {
            var resolved = type.resolveConfigurable();
            var configurable = resolved == null ? null : resolved.createConfigurable(this, type);
            if (configurable == null) return;
            var staging = new ConfiguratorGroup();
            configurable.buildConfigurator(staging);
            staging.getConfigurators().forEach(father::addConfigurator);
        }
    }
}
