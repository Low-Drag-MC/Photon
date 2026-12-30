package com.lowdragmc.photon.client.gameobject.emitter.vfx;

import com.lowdragmc.lowdraglib2.editor.resource.IResourcePath;
import com.lowdragmc.photon.client.fx.timeline.property.ConfigValueType;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.render.VFXOutputSetting;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/** What a timeline or code sets on one {@link VFXEmitter}, over the shared {@link VFXConfig}. */
public class VFXRuntime {
    public final RuntimeValue<Integer> duration;
    public final RuntimeValue<Boolean> looping;
    public final RuntimeValue<Integer> startDelay;
    private final VFXConfig config;
    private final Map<String, VFXVariableSlot> variables = new HashMap<>();
    private final Map<UUID, Output> outputs = new HashMap<>();
    private final Map<String, Object> values = new HashMap<>();
    private final Runnable changed;

    private record Output(VFXOutputSetting setting, VFXOutputSetting.Runtime runtime) {
    }

    /** @param changed called whenever code has set a variable */
    public VFXRuntime(VFXConfig config, Runnable changed) {
        this.config = config;
        this.changed = changed;
        duration = new RuntimeValue<>(config::getDuration);
        looping = new RuntimeValue<>(config::isLooping);
        startDelay = new RuntimeValue<>(config::getStartDelay);
    }

    public VFXVariableSlot variable(String name, ConfigValueType type) {
        return variables.computeIfAbsent(name + "|" + type, key -> new VFXVariableSlot(type, () -> authored(name, VFXPrograms::ask)));
    }

    @Nullable
    private Object authored(String name, Function<IResourcePath, VFXPrograms.Entry> library) {
        var own = config.getVariables().get(name);
        var entry = own == null ? library.apply(config.getGraph()) : null;
        return entry == null ? own : defaultOf(entry.graph(), name);
    }

    @Nullable
    private static Object defaultOf(VFXGraph graph, String name) {
        for (var declaration : graph.graphModel.getGraphVariableModels()) {
            if (declaration == null || !declaration.getName().equals(name)) continue;
            return declaration.tryGetDefaultValue(declaration.getDataType()).result().orElse(null);
        }
        return null;
    }

    /** In the graph's own type; null takes it back. */
    public void setVariable(String name, @Nullable Object value) {
        if (value == null) {
            values.remove(name);
        } else {
            values.put(name, value);
        }
        changed.run();
    }

    /** What is set now, timeline over code: a moment that is only simulated later needs what it had. */
    Map<String, Object> set() {
        var set = new HashMap<>(values);
        variables.forEach((key, slot) -> {
            var value = slot.graphValue();
            if (value != null) set.put(key.substring(0, key.lastIndexOf('|')), value);
        });
        return set.isEmpty() ? Map.of() : set;
    }

    /** What the variable of that name holds: set by a timeline or code, else by the effect or its graph. */
    @Nullable
    public Object value(String name) {
        var value = set().get(name);
        return value == null ? authored(name, VFXPrograms::get) : value;
    }

    void feed(VFXInstance instance, Map<String, Object> set) {
        instance.clearValues();
        config.getVariables().forEach(instance::set);
        set.forEach(instance::set);
    }

    public VFXOutputSetting.Runtime output(CompiledVFX.Output of) {
        var setting = config.look(of);
        var output = outputs.get(of.id());
        if (output == null || output.setting != setting) {
            output = new Output(setting, setting.createRuntime());
            outputs.put(of.id(), output);
        }
        return output.runtime;
    }

    /** Drops what timelines set. */
    public void clear() {
        duration.clear();
        looping.clear();
        startDelay.clear();
        variables.values().forEach(RuntimeValue::clear);
        outputs.values().forEach(output -> output.runtime.clear());
    }
}
