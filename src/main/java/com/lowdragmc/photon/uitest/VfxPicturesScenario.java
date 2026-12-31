package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.vfx.graph.EmitterTemplates;
import com.lowdragmc.photon.client.vfx.graph.PreviewSettings;
import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.client.vfx.graph.VFXGraphModel;
import com.lowdragmc.photon.client.vfx.graph.VFXPresets;
import com.lowdragmc.photon.client.vfx.graph.gui.VFXPreviewTool;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * Makes the pictures of what comes with Photon, for {@code textures/vfx_graph}. It checks nothing; -Dphoton.vfx.pictures
 * names some, separated by commas, each with {@code :4.5} for the moment at 4.5 seconds. A name given again is another
 * picture, to choose a moment.
 */
@LDLRegisterClient(name = "vfx_pictures", group = "photon_tools", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class VfxPicturesScenario implements UIScenario {
    private static final int AT_ONCE = 6, SECONDS = 9;
    private static final Map<String, ListTag> TEMPLATES = Map.of(
            "breaking", PreviewSettings.camera(0.5f, 1.1f, 0.5f, 2.6f, 45, 16),
            "falling", PreviewSettings.camera(0.5f, 2.5f, 0.5f, 4, 45, 5),
            "fluid", PreviewSettings.camera(0.5f, 3, 0.5f, 6, 45, 10),
            "swirl", PreviewSettings.camera(0.5f, 1.5f, 0.5f, 5, 45, 22),
            "ring", PreviewSettings.camera(0.5f, 1.3f, 0.5f, 4, 45, 24),
            "surface", PreviewSettings.camera(0.5f, 1.5f, 0.5f, 3.4f, 45, 24),
            "water", PreviewSettings.camera(0.5f, 1.4f, 0.5f, 4, 45, 24),
            "beam", PreviewSettings.camera(0.5f, 1.5f, 3.5f, 7, 25, 16),
            "sand", PreviewSettings.camera(0.5f, 1.8f, 0.5f, 5, 45, 18),
            "trail", PreviewSettings.camera(0.5f, 1.5f, 0.5f, 3.6f, 45, 30));

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor").requiresWorld(true).scenarioTimeoutMs(900_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        var moments = new HashMap<String, Float>();
        var graphs = new LinkedHashMap<String, Supplier<VFXGraph>>(VFXPresets.all());
        EmitterTemplates.all().forEach((id, build) -> graphs.put("template/" + id, () -> {
            var graph = new VFXGraph(false);
            build.accept(graph.system());
            var view = new CompoundTag();
            view.put(PreviewSettings.CAMERA, TEMPLATES.getOrDefault(id, PreviewSettings.camera(0.5f, 1.8f, 0.5f, 3.2f, 45, 14)));
            if (id.equals("trail")) view.putString(PreviewSettings.MOTION, "CIRCLE");
            ((VFXGraphModel) graph.graphModel).setPreview(view);
            return graph;
        }));
        var chosen = System.getProperty("photon.vfx.pictures");
        if (chosen != null) {
            var all = new LinkedHashMap<>(graphs);
            graphs.clear();
            for (var one : chosen.split(",")) {
                var name = one.split(":")[0];
                var key = graphs.containsKey(name) ? one.replace(':', '_') : name;
                graphs.put(key, all.get(name));
                moments.put(key, one.contains(":") ? Float.parseFloat(one.split(":")[1]) : 0);
            }
        }
        s.step("something to dance to, nearly mute", ctx -> {
            for (var source : List.of(SoundSource.MASTER, SoundSource.MUSIC)) LightTestConfig.set(ctx.mc().options.getSoundSourceOptionInstance(source), 0.1);
            ctx.mc().getSoundManager().stop();
            ctx.mc().getSoundManager().play(SimpleSoundInstance.forMusic(SoundEvents.MUSIC_DISC_PIGSTEP.value()));
        });
        var names = new ArrayList<>(graphs.keySet());
        for (int i = 0; i < names.size(); i += AT_ONCE) {
            var some = names.subList(i, Math.min(names.size(), i + AT_ONCE));
            s.openModularUI(String.join(", ", some), ctx -> {
                        var all = new UIElement().layout(layout -> layout.widthPercent(100).heightPercent(100).flexDirection(FlexDirection.ROW).wrap(FlexWrap.WRAP))
                                .style(style -> style.backgroundTexture(new ColorRectTexture(0xFF26282C)));
                        var tools = new LinkedHashMap<String, VFXPreviewTool>();
                        for (var name : some) {
                            var tool = new VFXPreviewTool();
                            tool.layout(layout -> layout.widthPercent(33.3f).heightPercent(50));
                            var graph = graphs.get(name).get();
                            tool.load(((VFXGraphModel) graph.graphModel).getPreview(), null);
                            tool.show(VFXPrograms.build(graph), new VFXConfig());
                            tools.put(name, tool);
                            all.addChild(tool);
                        }
                        ctx.put("tools", tools);
                        return new ModularUI(UI.of(all));
                    })
                    .awaitScreen(ModularUIScreen.class).awaitModularUI()
                    .timeoutMs(60_000).waitUntil("a while", ctx -> tools(ctx).values().stream().allMatch(tool -> tool.instance() != null))
                    .timeoutMs(30_000).ticks(SECONDS * 20)
                    .step("to the moments", ctx -> tools(ctx).forEach((name, tool) -> {
                        if (moments.getOrDefault(name, 0f) == 0) return;
                        tool.setPaused(true);
                        tool.seek(moments.get(name));
                    }))
                    .ticks(20)
                    .step("take those", ctx -> tools(ctx).forEach((name, tool) -> {
                        if (moments.getOrDefault(name, 0f) > 0) tool.getPicture().keep(true);
                    }))
                    .ticks(5)
                    .screenshot("page " + i / AT_ONCE)
                    .step("write them", ctx -> {
                        for (var entry : tools(ctx).entrySet()) {
                            var png = entry.getValue().getPicture().getPng();
                            ctx.check("a picture of " + entry.getKey(), png != null);
                            if (png != null) write(ctx, entry.getKey(), png);
                        }
                    });
        }
        s.teardown("close it", ctx -> {
            ctx.mc().setScreen(null);
            ctx.mc().getSoundManager().stop();
        });
    }

    private static Map<String, VFXPreviewTool> tools(TestContext ctx) {
        return ctx.get("tools");
    }

    private static void write(TestContext ctx, String name, byte[] png) {
        try {
            var file = ctx.outDir().resolve("pictures/" + name + ".png");
            Files.createDirectories(file.getParent());
            Files.write(file, png);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
