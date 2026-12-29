package com.lowdragmc.photon.gui.editor.resource;

import com.lowdragmc.lowdraglib2.configurator.EditAction;
import com.lowdragmc.lowdraglib2.editor.resource.BuiltinResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.IResourceProvider;
import com.lowdragmc.lowdraglib2.editor.resource.Resource;
import com.lowdragmc.lowdraglib2.editor.ui.resource.ResourceProviderContainer;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites;
import com.lowdragmc.photon.client.gameobject.emitter.data.fixer.LegacyCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.*;
import com.mojang.serialization.Dynamic;
import dev.vfyjxf.taffy.style.TaffyDimension;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.util.INBTSerializable;
import oshi.util.tuples.Pair;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public class CurveResource extends Resource<CurveResource.Curves> {
    public static final CurveResource INSTANCE = new CurveResource();

    @Override
    public void buildBuiltin(BuiltinResourceProvider<CurveResource.Curves> provider) {
        provider.addResource("middle", new Curves(new ECBCurves()));
        provider.addResource("linear up", new Curves(new ECBCurves(0, 0, 1f / 3f, 1f / 3f, 2f / 3f, 2f / 3f, 1, 1)));
        provider.addResource("linear down", new Curves(new ECBCurves(0, 1, 1f / 3f, 2f / 3f, 2f / 3f, 1f / 3f, 1, 0)));
        provider.addResource("smooth up", new Curves(new ECBCurves(0, 0, 1f / 3f, 0, 2f / 3f, 1f, 1, 1)));
        provider.addResource("smooth down", new Curves(new ECBCurves(0, 1, 1f / 3f, 1, 2f / 3f, 0f, 1, 0)));
        provider.addResource("concave", new Curves(new ECBCurves(0, 1, 1f / 6f, 1, 1f / 3f, 0f, 0.5F, 0, 0.5F, 0, 2f / 3f, 0, 5f / 6f, 1f, 1, 1)));
        provider.addResource("convex", new Curves(new ECBCurves(0, 0, 1f / 6f, 0, 1f / 3f, 1, 0.5F, 1, 0.5F, 1, 2f / 3f, 1, 5f / 6f, 0, 1, 0)));

        provider.addResource("random full", new Curves(new ECBCurves(0, 1, 1f / 3f, 1, 2f / 3f, 1, 1, 1), new ECBCurves(0, 0, 1f / 3f, 0, 2f / 3f, 0, 1, 0)));
        provider.addResource("random up", new Curves(new ECBCurves(0, 1, 1f / 3f, 1, 2f / 3f, 1, 1, 1), new ECBCurves(0, 0, 1f / 3f, 0, 2f / 3f, 1f, 1, 1)));
        provider.addResource("random down", new Curves(new ECBCurves(0, 1, 1f / 3f, 1, 2f / 3f, 1, 1, 1), new ECBCurves(0, 1, 1f / 3f, 1, 2f / 3f, 0f, 1, 0)));
    }

    @Override
    public IGuiTexture getIcon() {
        return Icons.CURVE;
    }

    @Override
    public String getName() {
        return "curve";
    }

    @Nullable
    @Override
    public Tag serializeResource(CurveResource.Curves value, HolderLookup.Provider provider) {
        return LegacyCurves.stampResource(value.serializeNBT(provider));
    }

    @Override
    public CurveResource.Curves deserializeResource(Tag nbt, HolderLookup.Provider provider) {
        if (!(nbt instanceof CompoundTag tag)) {
            return new Curves();
        }
        var curves = tag.contains("b") ? new Curves(new ECBCurves(), new ECBCurves()) : new Curves();
        curves.deserializeNBT(provider, upgrade(tag));
        return curves;
    }

    private static CompoundTag upgrade(CompoundTag tag) {
        if (tag.getInt(LegacyCurves.FORMAT_KEY) >= LegacyCurves.FORMAT) return tag;
        var copy = tag.copy();
        for (var key : new String[]{"a", "b"}) {
            if (copy.get(key) instanceof ListTag list) {
                copy.put(key, LegacyCurves.normalizeSegmentList(new Dynamic<>(NbtOps.INSTANCE, list)).cast(NbtOps.INSTANCE));
            }
        }
        return copy;
    }

    @Override
    public ResourceProviderContainer<Curves> createResourceProviderContainer(IResourceProvider<Curves> provider) {
        var container = super.createResourceProviderContainer(provider);
        container.setUiSupplier(path -> new UIElement().layout(layout -> {
            layout.widthPercent(100);
            layout.heightPercent(100);
        }).style(style -> style.backgroundTexture(provider.getResource(path).preview())));
        container.setOnEdit((c, path) -> {
            var curves = provider.getResource(path);
            if (curves == null) return;
            var dialog = new Dialog().width(TaffyDimension.length(360)).setTitle("editor.edit_curve");
            if (curves.curves1 == null) {
                var curveGraph = new CurveGraph();
                curveGraph.style(style -> style.zIndex(1).backgroundTexture(Sprites.BORDER));
                curveGraph.layout(layout -> {
                    layout.widthPercent(100);
                    layout.height(190);
                    layout.paddingAll(4);
                });
                curveGraph.setValue(curves.curves0.copy(), false);
                dialog.addContent(curveGraph.withTools())
                        .addButton(new Button().setOnClick(e -> {
                            var previousCurves = provider.getResource(path);
                            var newCurves = new Curves(curveGraph.getValue());
                            container.getEditor().historyView.pushHistory(Component.translatable("editor.edit_curve"), EditAction.of(() -> {
                                provider.addResource(path, newCurves);
                                container.reloadSpecificResource(path);
                            }, () -> {
                                provider.addResource(path, previousCurves);
                                container.reloadSpecificResource(path);
                            }));
                            dialog.close();
                        }).setText("ldlib.gui.tips.confirm"));
            } else {
                var curveGraph = new RandomCurveGraph();
                curveGraph.style(style -> style.zIndex(1).backgroundTexture(Sprites.BORDER));
                curveGraph.layout(layout -> {
                    layout.widthPercent(100);
                    layout.height(190);
                    layout.paddingAll(4);
                });
                curveGraph.setValue(new Pair<>(curves.curves0.copy(), curves.curves1.copy()), false);
                dialog.addContent(curveGraph.withTools())
                        .addButton(new Button().setOnClick(e -> {
                            var previousCurves = provider.getResource(path);
                            var newCurves = new Curves(curveGraph.getValue().getA(), curveGraph.getValue().getB());
                            container.getEditor().historyView.pushHistory(Component.translatable("editor.edit_curve"), EditAction.of(() -> {
                                provider.addResource(path, newCurves);
                                container.reloadSpecificResource(path);
                            }, () -> {
                                provider.addResource(path, previousCurves);
                                container.reloadSpecificResource(path);
                            }));
                            dialog.close();
                        }).setText("ldlib.gui.tips.confirm"));
            }
            dialog.addButton(new Button().setOnClick(e -> dialog.close()).setText("ldlib.gui.tips.cancel"))
                    .show(container.getEditor());
        });

        if (provider.supportAdd()) {
            container.setOnCreateMenu((c, m) -> m.branch(Icons.ADD_FILE, "ldlib.gui.editor.menu.add_resource", menu -> {
                menu.leaf("curve", () -> {
                    c.addNewResource(new Curves());
                });
                menu.leaf("random curve", () -> {
                    c.addNewResource(new Curves(new ECBCurves(), new ECBCurves(0, 0.2f, 1f / 3f, 0.2f, 2f / 3f, 0.2f, 1, 0.2f)));
                });
            }));
        }
        return container;
    }

    public static class Curves implements INBTSerializable<CompoundTag> {
        @Nonnull
        public final ECBCurves curves0;
        @Nullable
        public final ECBCurves curves1;

        public Curves(@Nonnull ECBCurves curves0, @Nullable ECBCurves curves1) {
            this.curves0 = curves0;
            this.curves1 = curves1;
        }

        public Curves(@Nonnull ECBCurves curves0) {
            this(curves0, null);
        }

        public Curves() {
            this(new ECBCurves(), null);
        }

        public boolean isRandomCurve() {
            return curves1 != null;
        }

        public CompoundTag serializeNBT(@Nonnull HolderLookup.Provider provider) {
            var tag = new CompoundTag();
            tag.put("a", curves0.serializeNBT(provider));
            if (curves1 != null) {
                tag.put("b", curves1.serializeNBT(provider));
            }
            return tag;
        }

        @Override
        public void deserializeNBT(@Nonnull HolderLookup.Provider provider, CompoundTag nbt) {
            if (nbt.get("a") instanceof ListTag list) {
                curves0.deserializeNBT(provider, list);
            }
            if (curves1 != null) {
                if (nbt.get("b") instanceof ListTag list) {
                    curves1.deserializeNBT(provider, list);
                }
            }
        }

        public IGuiTexture preview() {
            return isRandomCurve() ? new RandomCurveTexture(curves0, curves1) : new CurveTexture(curves0);
        }
    }
}
