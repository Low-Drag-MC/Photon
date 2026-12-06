package com.lowdragmc.photon.uitest;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Menu;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ElementBounds;
import com.lowdragmc.lowdraglib2.uitest.ElementRef;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.lowdraglib2.uitest.input.Keys;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXHelper;
import com.lowdragmc.photon.client.fx.FXInstances;
import com.lowdragmc.photon.client.fx.instance.InstanceIds;
import com.lowdragmc.photon.client.fx.instance.InstanceTags;
import com.lowdragmc.photon.client.fx.timeline.AnimationTrack;
import com.lowdragmc.photon.client.fx.timeline.Clip;
import com.lowdragmc.photon.client.fx.timeline.Marker;
import com.lowdragmc.photon.client.fx.timeline.Timeline;
import com.lowdragmc.photon.client.fx.timeline.Track;
import com.lowdragmc.photon.client.fx.timeline.TrackGroup;
import com.lowdragmc.photon.client.fx.timeline.property.PositionPropertyType;
import com.lowdragmc.photon.client.gameobject.EmptyFXObject;
import com.lowdragmc.photon.client.gameobject.FXInstanceObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXInstanceEditing;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.view.timeline.PhotonTrackTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Unpacking FX instances in the editor: the instance becomes an empty with its id over what it placed, its timeline
 * joins the effect's as a group moved to where its clock started, and the effect plays tick for tick as it did. An
 * instance whose clock ran differently asks first; the instances a source placed stay instances, or with Unpack
 * Completely go too; undo and redo put either back.
 */
@LDLRegisterClient(name = "fx_instance_unpack", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class FxInstanceUnpackScenario implements UIScenario {
    private static final String ROOT = "uitest_instance_unpack";
    private static final int LEFT = 0;
    private static String dir = ROOT;

    @Override
    public void define(ScenarioBuilder s) {
        s.step("write the fixtures", FxInstanceUnpackScenario::writeFixtures)
                .openModularUI("photon editor", ctx -> new ModularUI(UI.of(
                                EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false)
                        .shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("open a project", FxInstanceUnpackScenario::openPlain)
                .frames(10);

        s.group("an instance a control clip starts unpacks exactly", g -> {
            g.step("place seq, started by a control clip at 20", ctx -> {
                var instance = place(ctx, "seq");
                timeline(ctx).tracks().add(control(instance.id(), 20, 60));
                editor(ctx).timelineView.rebuild();
                remember(ctx, instance, 100);
            });
            g.frames(2);
            clickRow(g, "seq");
            rightClickOn(g, "the seq row", ctx -> centreOf(rowLabel(ctx, "seq")));
            g.frames(2);
            clickMenu(g, "FX Instance");
            g.frames(2);
            g.step("its menu offers both", ctx -> {
                for (var entry : List.of("Unpack", "Unpack Completely")) {
                    ctx.check("'" + entry + "' is offered", menuEntry(ctx, entry) != null, entry, "missing");
                }
                ctx.screenshot("unpack_menu");
            });
            clickMenu(g, "Unpack");
            g.frames(4);
            g.step("no question was asked", ctx -> ctx.check("no dialog", ctx.query().type(Dialog.class).list().isEmpty(),
                    "none", "a dialog"));
            g.step("it is an empty with its id, over what it placed", ctx -> checkUnpacked(ctx, "seq"));
            g.step("the timeline holds its tracks, moved to 20", ctx -> {
                var group = group(ctx, "seq");
                ctx.require("a group named seq", group != null);
                var instance = ctx.<FXInstanceObject>get("seq");
                var leaves = leaves(group);
                ctx.check("its three tracks", leaves.size() == 3, 3, leaves.size());
                var activator = leaves.stream().filter(t -> placed(instance, "s_a").equals(t.targetId())).findFirst();
                ctx.check("s_a's activator from 25", activator.isPresent() && activator.get().clips().getFirst().start() == 25,
                        25, activator.map(t -> t.clips().getFirst().start()).orElse(null));
                var control = leaves.stream().filter(t -> !t.clips().isEmpty()
                        && placed(instance, "s_b").equals(t.clips().getFirst().targetId())).findFirst();
                ctx.check("s_b's control clip from 30", control.isPresent() && control.get().clips().getFirst().start() == 30,
                        30, control.map(t -> t.clips().getFirst().start()).orElse(null));
                var animation = leaves.stream().filter(t -> t instanceof AnimationTrack).map(t -> (AnimationTrack) t).findFirst();
                var keys = animation.map(t -> t.properties().getFirst().keyframeTimes()).orElse(List.of());
                ctx.check("s_c's keys at 20 and 50", keys.equals(List.of(20.0, 50.0)), List.of(20.0, 50.0), keys);
                var marker = timeline(ctx).markers().stream().filter(m -> m.name().equals("seq/hit")).map(Marker::tick).toList();
                ctx.check("its marker at 25", marker.equals(List.of(25.0)), List.of(25.0), marker);
                ctx.screenshot("unpacked_timeline");
            });
            g.step("it plays the same, tick by tick", ctx -> samePlayback(ctx, "seq"));
            g.step("it saves as plain objects", ctx -> checkSaved(ctx, 0));
            g.step("undo", ctx -> editor(ctx).historyView.undo());
            g.step("the instance is back as it was", ctx -> checkPacked(ctx, "seq"));
            g.step("and plays the same", ctx -> samePlayback(ctx, "seq"));
            g.step("redo", ctx -> editor(ctx).historyView.redo());
            g.step("unpacked again", ctx -> {
                checkUnpacked(ctx, "seq");
                samePlayback(ctx, "seq");
            });
        });

        s.group("an instance its timeline paused in asks first", g -> {
            g.step("place seq, switched on from 10 to 30 only", ctx -> {
                openPlain(ctx);
                var instance = place(ctx, "seq");
                var activator = PhotonTrackTypes.ACTIVATOR.create().targetId(instance.id());
                activator.clips().add(new Clip(10, 20, 1));
                timeline(ctx).tracks().add(activator);
                remember(ctx, instance, 60);
            });
            g.step("unpack it", ctx -> editor(ctx).instances.unpack(ctx.get("seq"), false));
            g.frames(2);
            g.step("a dialog says where it paused", ctx -> {
                var text = dialogText(ctx);
                ctx.check("it names tick 30", text != null && text.contains("tick 30"), "… tick 30 …", text);
                ctx.screenshot("unpack_dialog");
            });
            g.click("reject", ctx -> ctx.query().withClass("__reject-button__").one().as(UIElement.class), LEFT);
            g.frames(2);
            g.step("rejected, nothing changed", ctx -> checkPacked(ctx, "seq"));
            g.step("unpack it again", ctx -> editor(ctx).instances.unpack(ctx.get("seq"), false));
            g.frames(2);
            g.click("confirm", ctx -> ctx.query().withClass("__confirm-button__").one().as(UIElement.class), LEFT);
            g.frames(2);
            g.step("confirmed, it is unpacked", ctx -> checkUnpacked(ctx, "seq"));
        });

        s.group("unpacking keeps the instances its source placed", g -> {
            g.step("place holder, whose source places seq as K", ctx -> {
                openPlain(ctx);
                remember(ctx, place(ctx, "holder"), 80);
            });
            g.step("unpack it", ctx -> editor(ctx).instances.unpack(ctx.get("holder"), false));
            g.frames(2);
            g.step("no question was asked", ctx -> ctx.check("no dialog", ctx.query().type(Dialog.class).list().isEmpty(),
                    "none", "a dialog"));
            g.step("holder is unpacked, K is an instance of this effect", ctx -> {
                checkUnpacked(ctx, "holder");
                var k = k(ctx);
                ctx.require("K is still an instance", k != null);
                var instances = editor(ctx).instances;
                ctx.check("K is an outermost instance", instances.role(k) == FXInstanceEditing.Role.INSTANCE,
                        FXInstanceEditing.Role.INSTANCE, instances.role(k));
                ctx.check("K overrides nothing", instances.recordOf(k).isPristine(), "pristine", instances.recordOf(k));
                ctx.check("one group, holder's", groups(ctx).equals(List.of("holder")), List.of("holder"), groups(ctx));
            });
            g.step("it plays the same, tick by tick", ctx -> samePlayback(ctx, "holder"));
            g.step("it saves K as a record", ctx -> checkSaved(ctx, 1));
            g.step("undo", ctx -> editor(ctx).historyView.undo());
            g.step("holder is back, K placed by it again", ctx -> {
                checkPacked(ctx, "holder");
                var k = k(ctx);
                ctx.check("K is placed by holder", k != null && editor(ctx).instances.role(k) == FXInstanceEditing.Role.PLACED,
                        FXInstanceEditing.Role.PLACED, k == null ? null : editor(ctx).instances.role(k));
                ctx.check("K has no placement of its own", k != null && k.getPlacement() == null, "none",
                        k == null ? null : k.getPlacement());
            });
        });

        s.group("Unpack Completely leaves no instance", g -> {
            g.step("place holder", ctx -> {
                openPlain(ctx);
                remember(ctx, place(ctx, "holder"), 80);
            });
            g.step("unpack it completely", ctx -> editor(ctx).instances.unpack(ctx.get("holder"), true));
            g.frames(2);
            g.step("no question was asked", ctx -> ctx.check("no dialog", ctx.query().type(Dialog.class).list().isEmpty(),
                    "none", "a dialog"));
            g.step("no instance is left, both timelines merged", ctx -> {
                checkUnpacked(ctx, "holder");
                var left = editor(ctx).runtime.objects.values().stream().filter(o -> o instanceof FXInstanceObject).count();
                ctx.check("no instance", left == 0, 0, left);
                ctx.check("K is an empty", editor(ctx).runtime.objects.get(kId(ctx)) instanceof EmptyFXObject, "an empty",
                        editor(ctx).runtime.objects.get(kId(ctx)));
                ctx.check("two groups", groups(ctx).equals(List.of("holder", "K")), List.of("holder", "K"), groups(ctx));
                var k = group(ctx, "K");
                var holder = ctx.<FXInstanceObject>get("holder");
                var sa = InstanceIds.xor(kId(ctx), id("s_a"));
                var start = k == null ? null : leaves(k).stream().filter(t -> sa.equals(t.targetId()))
                        .map(t -> t.clips().getFirst().start()).findFirst().orElse(null);
                ctx.check("K's activator moved to its control clip at 5: 10", Objects.equals(start, 10.0), 10.0, start);
                ctx.check("holder's own tracks are there", group(ctx, "holder") != null && leaves(group(ctx, "holder")).size() == 2,
                        2, holder.getName());
            });
            g.step("it plays the same, tick by tick", ctx -> samePlayback(ctx, "holder"));
            g.step("it saves as plain objects", ctx -> checkSaved(ctx, 0));
            g.step("undo", ctx -> editor(ctx).historyView.undo());
            g.step("holder and K are back", ctx -> {
                checkPacked(ctx, "holder");
                var k = k(ctx);
                ctx.check("K is placed by holder", k != null && editor(ctx).instances.role(k) == FXInstanceEditing.Role.PLACED,
                        FXInstanceEditing.Role.PLACED, k == null ? null : editor(ctx).instances.role(k));
                ctx.check("no group left", groups(ctx).isEmpty(), List.of(), groups(ctx));
            });
            g.step("and play the same", ctx -> samePlayback(ctx, "holder"));
        });

        s.group("an instance its source added inside another of its instances is kept an instance", g -> {
            g.step("place nest under Plain: K2 of seq, and D of seq added inside K2", ctx -> {
                openPlain(ctx);
                var plain = editor(ctx).runtime.objects.get(id("Plain"));
                var nest = editor(ctx).instances.create(fx("nest"), plain.transform());
                ctx.require("nest was placed", nest != null);
                remember(ctx, nest, 60);
            });
            g.step("unpack it", ctx -> editor(ctx).instances.unpack(ctx.get("nest"), false));
            g.frames(2);
            g.step("no question was asked", ctx -> ctx.check("no dialog", ctx.query().type(Dialog.class).list().isEmpty(),
                    "none", "a dialog"));
            g.step("K2 and D are both instances of this effect", ctx -> {
                checkUnpacked(ctx, "nest");
                for (var name : List.of("K2", "D")) {
                    var placed = inNest(ctx, name);
                    ctx.check(name + " is an outermost instance", placed != null
                                    && editor(ctx).instances.role(placed) == FXInstanceEditing.Role.INSTANCE,
                            FXInstanceEditing.Role.INSTANCE, placed == null ? null : editor(ctx).instances.role(placed));
                }
                checkEveryInstanceOwned(ctx);
            });
            g.step("it plays the same, tick by tick", ctx -> samePlayback(ctx, "nest"));
            g.step("it saves both as records and reads back whole", ctx -> checkSaved(ctx, 2, false));
            g.step("undo", ctx -> editor(ctx).historyView.undo());
            g.step("nest is back, placing K2 and D again", ctx -> {
                checkPacked(ctx, "nest");
                for (var name : List.of("K2", "D")) {
                    var placed = inNest(ctx, name);
                    ctx.check(name + " is placed by nest, with no placement of its own", placed != null
                                    && editor(ctx).instances.role(placed) == FXInstanceEditing.Role.PLACED
                                    && placed.getPlacement() == null, "placed",
                            placed == null ? null : editor(ctx).instances.role(placed) + " " + placed.getPlacement());
                }
            });
            g.step("unpack it completely", ctx -> editor(ctx).instances.unpack(ctx.get("nest"), true));
            g.frames(2);
            g.step("no instance is left, K2's and D's timelines merged", ctx -> {
                checkUnpacked(ctx, "nest");
                var left = editor(ctx).runtime.objects.values().stream().filter(o -> o instanceof FXInstanceObject).count();
                ctx.check("no instance", left == 0, 0, left);
                ctx.check("a group each", groups(ctx).equals(List.of("K2", "D")), List.of("K2", "D"), groups(ctx));
            });
            g.step("it plays the same, tick by tick", ctx -> samePlayback(ctx, "nest"));
            g.step("it saves as plain objects", ctx -> checkSaved(ctx, 0, true));
            g.step("undo", ctx -> editor(ctx).historyView.undo());
            g.step("nest is back", ctx -> {
                checkPacked(ctx, "nest");
                ctx.check("no group left", groups(ctx).isEmpty(), List.of(), groups(ctx));
            });
            g.step("redo", ctx -> editor(ctx).historyView.redo());
            g.step("unpacked completely again, the same", ctx -> {
                checkUnpacked(ctx, "nest");
                ctx.check("a group each", groups(ctx).equals(List.of("K2", "D")), List.of("K2", "D"), groups(ctx));
                samePlayback(ctx, "nest");
            });
        });

        s.group("a parent's restart leaves a child its activator holds off, off", g -> {
            g.step("a parent a control clip restarts at 10, over a child on only until 5", ctx -> {
                // ids whose hashes put the child first in the player's set: the order that switched it back on
                var parent = named(new EmptyFXObject(), "parent", new UUID(0x100, 0x102));
                var child = named(new EmptyFXObject(), "child", new UUID(0x100, 0x101));
                child.transform()._setInternalParentID(parent.id());
                var on = PhotonTrackTypes.ACTIVATOR.create().targetId(child.id());
                on.clips().add(new Clip(0, 5, 1));
                openWith(ctx, List.of(parent, child), List.of(control(parent.id(), 10, 20), on));
            });
            g.step("the child stays off from 5 on, through the restart", ctx -> {
                var lines = playback(ctx, List.of(new UUID(0x100, 0x101)), 30);
                var on = lines.stream().skip(6).filter(line -> line.contains(" A")).toList();
                ctx.check("never active again", on.isEmpty(), List.of(), on);
            });
        });
    }

    // ---- what is checked -----------------------------------------------------------------------------

    /** The instance, what hangs under it and how the effect plays with it, to compare with after. */
    private static void remember(TestContext ctx, FXInstanceObject instance, int ticks) {
        var name = instance.getName();
        ctx.put(name, instance);
        ctx.put(name + ".children", childIds(instance));
        ctx.put(name + ".parent", instance.transform().parent());
        var ids = new ArrayList<UUID>();
        instance.executeAll(scene -> {
            if (scene != instance && scene instanceof IFXObject object) ids.add(object.id());
        });
        ctx.put(name + ".ids", ids);
        ctx.put(name + ".ticks", ticks);
        ctx.put(name + ".playback", playback(ctx, ids, ticks));
        ctx.put(name + ".objects", editor(ctx).runtime.fxData.objects().size());
    }

    private static void checkUnpacked(TestContext ctx, String name) {
        FXInstanceObject instance = ctx.get(name);
        var editor = editor(ctx);
        var now = editor.runtime.objects.get(instance.id());
        ctx.require(name + "'s id is still in the effect", now != null);
        ctx.check(name + " is an empty now", now instanceof EmptyFXObject, "an empty", now.getClass().getSimpleName());
        ctx.check("named " + name, name.equals(now.getName()), name, now.getName());
        ctx.check("where it was", now.transform().parent() == ctx.get(name + ".parent"), "the same parent", now.transform().parent());
        ctx.check("over what it placed, in order", childIds(now).equals(ctx.get(name + ".children")),
                ctx.get(name + ".children"), childIds(now));
        ctx.check("the effect holds it, not the instance", editor.runtime.fxData.objects().contains(now)
                && !editor.runtime.fxData.objects().contains(instance), "the empty", "the instance");
        ctx.check("as many objects as before", editor.runtime.fxData.objects().size() == ctx.<Integer>get(name + ".objects"),
                ctx.get(name + ".objects"), editor.runtime.fxData.objects().size());
        ctx.check("every transform lists the children it has", misaligned(now).isEmpty(), List.of(), misaligned(now));
        ctx.check("not an instance any more", !editor.instances.instances().contains(instance), "gone", "still listed");
    }

    /** Every instance is one this effect saves a record of, or one such an instance places. */
    private static void checkEveryInstanceOwned(TestContext ctx) {
        var instances = editor(ctx).instances;
        var stray = editor(ctx).runtime.objects.values().stream().filter(o -> o instanceof FXInstanceObject)
                .filter(o -> !Set.of(FXInstanceEditing.Role.INSTANCE, FXInstanceEditing.Role.PLACED).contains(instances.role(o)))
                .map(o -> o.getName() + ":" + instances.role(o)).toList();
        ctx.check("every instance has a record or is placed by one", stray.isEmpty(), List.of(), stray);
    }

    private static void checkPacked(TestContext ctx, String name) {
        FXInstanceObject instance = ctx.get(name);
        var editor = editor(ctx);
        ctx.check(name + " is the instance again", editor.runtime.objects.get(instance.id()) == instance, "the instance",
                editor.runtime.objects.get(instance.id()));
        ctx.check("an instance of this effect", editor.instances.role(instance) == FXInstanceEditing.Role.INSTANCE,
                FXInstanceEditing.Role.INSTANCE, editor.instances.role(instance));
        ctx.check("where it was", instance.transform().parent() == ctx.get(name + ".parent"), "the same parent",
                instance.transform().parent());
        ctx.check("over what it placed, in order", childIds(instance).equals(ctx.get(name + ".children")),
                ctx.get(name + ".children"), childIds(instance));
        ctx.check("no merged group", group(ctx, name) == null, "none", "a group");
        ctx.check("every transform lists the children it has", misaligned(instance).isEmpty(), List.of(), misaligned(instance));
    }

    private static void samePlayback(TestContext ctx, String name) {
        List<String> before = ctx.get(name + ".playback");
        var now = playback(ctx, ctx.get(name + ".ids"), ctx.get(name + ".ticks"));
        var expected = new ArrayList<String>();
        var actual = new ArrayList<String>();
        for (int i = 0; i < before.size() && expected.size() < 6; i++) {
            if (!before.get(i).equals(now.get(i))) {
                expected.add(before.get(i));
                actual.add(now.get(i));
            }
        }
        ctx.check(before.size() + " ticks the same", expected.isEmpty(), expected, actual);
    }

    private static void checkSaved(TestContext ctx, int instances) {
        checkSaved(ctx, instances, true);
    }

    /** Saved, the effect writes {@code instances} records and everything else as objects; read back, it is whole. */
    private static void checkSaved(TestContext ctx, int instances, boolean pristine) {
        var editor = editor(ctx);
        var saved = editor.runtime.fxData.serializeNBT(Platform.getFrozenRegistry());
        var objects = saved.getList(InstanceTags.OBJECTS, Tag.TAG_COMPOUND);
        var records = new ArrayList<CompoundTag>();
        for (int i = 0; i < objects.size(); i++) {
            if (InstanceTags.isInstance(objects.getCompound(i))) records.add(objects.getCompound(i));
        }
        ctx.check(instances + " instance records", records.size() == instances, instances, records.size());
        for (var record : records) {
            if (!pristine) break;
            ctx.check("a record with nothing overridden", !InstanceTags.data(record).contains(InstanceTags.OVERRIDES),
                    "no overrides", InstanceTags.data(record).getAllKeys());
        }
        var baked = FXInstances.bake(List.of(), saved.copy());
        ctx.check("placed again without a problem", baked.problems().isEmpty(), List.of(), baked.problems());
        var bakedIds = new ArrayList<UUID>();
        var bakedObjects = baked.fxData().getList(InstanceTags.OBJECTS, Tag.TAG_COMPOUND);
        for (int i = 0; i < bakedObjects.size(); i++) bakedIds.add(InstanceTags.id(bakedObjects.getCompound(i)));
        var liveIds = editor.runtime.fxData.objects().stream().map(IFXObject::id).toList();
        ctx.check("placed again, exactly the objects it has", bakedIds.size() == liveIds.size()
                && Set.copyOf(bakedIds).equals(Set.copyOf(liveIds)), liveIds.size() + " objects", bakedIds.size() + " objects");
        var again = new FX();
        again.setFxLocation(fx("read_back"));
        var root = new CompoundTag();
        root.put("fxData", saved);
        again.deserializeNBT(Platform.getFrozenRegistry(), root);
        ctx.check("read back, the same objects", again.getFxData().objects().size() == editor.runtime.fxData.objects().size(),
                editor.runtime.fxData.objects().size(), again.getFxData().objects().size());
    }

    /** Per tick, whether each object ticks and shows, and where it is drawn (a hidden one keeps any pose). */
    private static List<String> playback(TestContext ctx, List<UUID> ids, int ticks) {
        var editor = editor(ctx);
        var out = new ArrayList<String>();
        editor.sceneView.simulateTo(0);
        for (int tick = 0; tick <= ticks; tick++) {
            if (tick > 0) editor.sceneView.simulateTo(tick);
            var line = new StringBuilder().append(tick);
            for (var id : ids) {
                var object = editor.runtime.objects.get(id);
                if (object == null) {
                    line.append(" -");
                    continue;
                }
                line.append(' ').append(object.isActive() ? 'A' : 'a').append(object.isVisible() ? 'V' : 'v');
                if (object.isVisible()) line.append(String.format(Locale.ROOT, "%.3f", object.transform().localPosition().y));
            }
            out.add(line.toString());
        }
        return out;
    }

    // ---- lookups -------------------------------------------------------------------------------------

    private static FXInstanceObject place(TestContext ctx, String source) {
        var editor = editor(ctx);
        var instance = editor.instances.create(fx(source), editor.runtime.root.transform());
        ctx.require(source + " was placed", instance != null);
        return instance;
    }

    private static UUID kId(TestContext ctx) {
        return InstanceIds.xor(ctx.<FXInstanceObject>get("holder").id(), id("K"));
    }

    @Nullable
    private static FXInstanceObject k(TestContext ctx) {
        return editor(ctx).runtime.objects.get(kId(ctx)) instanceof FXInstanceObject k ? k : null;
    }

    private static UUID placed(FXInstanceObject instance, String name) {
        return InstanceIds.xor(instance.id(), id(name));
    }

    private static Timeline timeline(TestContext ctx) {
        return editor(ctx).runtime.fxData.timeline();
    }

    @Nullable
    private static TrackGroup group(TestContext ctx, String name) {
        return timeline(ctx).tracks().stream().filter(t -> t instanceof TrackGroup && name.equals(t.displayName()))
                .map(t -> (TrackGroup) t).findFirst().orElse(null);
    }

    private static List<String> groups(TestContext ctx) {
        return timeline(ctx).tracks().stream().filter(t -> t instanceof TrackGroup).map(Track::displayName).toList();
    }

    private static List<Track> leaves(TrackGroup group) {
        var out = new ArrayList<Track>();
        for (var track : group.children()) {
            if (track instanceof TrackGroup inner) {
                out.addAll(leaves(inner));
            } else {
                out.add(track);
            }
        }
        return out;
    }

    private static List<UUID> childIds(IFXObject object) {
        return object.transform().children().stream().map(child -> child.id()).toList();
    }

    private static List<String> misaligned(IFXObject root) {
        var out = new ArrayList<String>();
        root.executeAll(scene -> {
            var transform = scene.transform();
            var ids = transform.children().stream().map(child -> child.id()).toList();
            if (!ids.equals(transform._getInternalChildID())) out.add(((IFXObject) scene).getName());
        });
        return out;
    }

    @Nullable
    private static String dialogText(TestContext ctx) {
        var dialogs = ctx.query().type(Dialog.class).list();
        if (dialogs.isEmpty()) return null;
        var dialog = dialogs.getLast().element();
        return ctx.query().type(TextElement.class).list().stream().filter(ref -> isInside(ref.element(), dialog))
                .map(ElementRef::text).collect(Collectors.joining("\n"));
    }

    private static FXEditor editor(TestContext ctx) {
        return ctx.query().type(FXEditor.class).one().as(FXEditor.class);
    }

    private static void openPlain(TestContext ctx) {
        openWith(ctx, List.of(named(new EmptyFXObject(), "Plain")), List.of());
        var editor = editor(ctx);
        editor.hierarchyView.treeList.expandNode(Objects.requireNonNull(editor.hierarchyView.getRootNode()));
    }

    private static void openWith(TestContext ctx, List<? extends IFXObject> objects, List<Track> tracks) {
        var editor = editor(ctx);
        editor.closeCurrentProject(false, null);
        var project = new FXProject();
        project.getFx().getFxData().objects().addAll(objects);
        project.getFx().getFxData().timeline().tracks().addAll(tracks);
        editor.loadProject(project, null);
    }

    @Nullable
    private static FXInstanceObject inNest(TestContext ctx, String name) {
        var id = InstanceIds.xor(ctx.<FXInstanceObject>get("nest").id(), id(name));
        return editor(ctx).runtime.objects.get(id) instanceof FXInstanceObject placed ? placed : null;
    }

    // ---- gestures ------------------------------------------------------------------------------------

    private static void clickRow(ScenarioBuilder s, String name) {
        var id = "row-" + name.toLowerCase(Locale.ROOT);
        s.step("find the " + name + " row", ctx -> Objects.requireNonNull(rowLabel(ctx, name)).setId(id));
        s.click("#" + id);
        s.frames(1);
    }

    private static void rightClickOn(ScenarioBuilder s, String label, Function<TestContext, float[]> spot) {
        clickOn(s, label + " with the right button", Keys.MOUSE_RIGHT, spot);
    }

    private static void clickMenu(ScenarioBuilder s, String text) {
        clickOn(s, "'" + text + "' in the menu", Keys.MOUSE_LEFT, ctx -> {
            var entry = menuEntry(ctx, text);
            ctx.require("a menu entry '" + text + "'", entry != null);
            return centreOf(entry);
        });
    }

    private static void clickOn(ScenarioBuilder s, String label, int button, Function<TestContext, float[]> spot) {
        s.step("hover " + label, ctx -> {
            var at = ctx.put("clickAt", spot.apply(ctx));
            ctx.input().moveTo(at[0], at[1]);
        });
        s.step("press " + label, ctx -> {
            var at = ctx.<float[]>get("clickAt");
            ctx.input().mouseDown(at[0], at[1], button);
        });
        s.step("release " + label, ctx -> {
            var at = ctx.<float[]>get("clickAt");
            ctx.input().mouseUp(at[0], at[1], button);
        });
    }

    private static float[] centreOf(UIElement element) {
        var bounds = ElementBounds.of(element);
        return new float[]{bounds.centerX(), bounds.centerY()};
    }

    @Nullable
    private static UIElement rowLabel(TestContext ctx, String name) {
        var view = editor(ctx).hierarchyView;
        var found = ctx.query().type(TextElement.class).withText(name).where(element -> isInside(element, view)).list();
        return found.isEmpty() ? null : found.getFirst().element();
    }

    @Nullable
    private static UIElement menuEntry(TestContext ctx, String text) {
        return ctx.query().type(TextElement.class).visible().list().stream()
                .filter(ref -> text.equals(ref.text()))
                .map(ElementRef::element)
                .filter(element -> element.getFirstAncestorOfType(Menu.class) != null)
                .findFirst().orElse(null);
    }

    private static boolean isInside(UIElement element, UIElement ancestor) {
        for (var e = element; e != null; e = e.getParent()) {
            if (e == ancestor) return true;
        }
        return false;
    }

    // ---- fixtures ------------------------------------------------------------------------------------

    private static UUID id(String name) {
        return UUID.nameUUIDFromBytes(("fx_instance_unpack/" + name).getBytes());
    }

    private static ResourceLocation fx(String name) {
        return Photon.id(dir + "/" + name);
    }

    private static <T extends IFXObject> T named(T object, String name) {
        return named(object, name, id(name));
    }

    private static <T extends IFXObject> T named(T object, String name, UUID id) {
        object.setName(name);
        object.transform()._setInternalID(id);
        return object;
    }

    private static ParticleEmitter emitter(String name) {
        var emitter = named(new ParticleEmitter(), name);
        emitter.config.setDuration(40);
        emitter.config.setStartLifetime(NumberFunction.constant(20));
        emitter.config.setMaxParticles(8);
        return emitter;
    }

    private static Track control(UUID target, double start, double length) {
        var track = PhotonTrackTypes.CONTROL.create();
        track.clips().add(new Clip(start, length, 1).targetId(target));
        return track;
    }

    /**
     * seq: s_a (on 5..25), s_b (a control clip 10..30), s_c (rising 0..30) over s_d, and a marker at 5.
     * holder: h_e (on 0..20) and K, an instance of seq a control clip starts at 5.
     * nest: K2, an instance of seq, and D, another one added inside K2.
     */
    private static void writeFixtures(TestContext ctx) {
        dir = ROOT + "/" + Long.toString(System.nanoTime() & 0xffffffL, 36);
        FXHelper.clearCache();
        try {
            var sa = emitter("s_a");
            var sb = emitter("s_b");
            var sc = named(new EmptyFXObject(), "s_c");
            var sd = emitter("s_d");
            sd.transform()._setInternalParentID(sc.id());
            var activator = PhotonTrackTypes.ACTIVATOR.create().targetId(sa.id());
            activator.clips().add(new Clip(5, 20, 1));
            var rise = (AnimationTrack) PhotonTrackTypes.ANIMATION.create().targetId(sc.id());
            var position = PositionPropertyType.INSTANCE.create(sc);
            position.putKey(1, 0, 0);
            position.putKey(1, 30, 2);
            rise.properties().add(position);
            write("seq", List.of(sa, sb, sc, sd), List.of(activator, control(sb.id(), 10, 20), rise),
                    List.of(new Marker(5, "hit")));

            var he = emitter("h_e");
            var k = named(new FXInstanceObject(fx("seq")), "K");
            var on = PhotonTrackTypes.ACTIVATOR.create().targetId(he.id());
            on.clips().add(new Clip(0, 20, 1));
            write("holder", List.of(he, k), List.of(on, control(k.id(), 5, 40)), List.of());

            var k2 = named(new FXInstanceObject(fx("seq")), "K2");
            var d = named(new FXInstanceObject(fx("seq")), "D");
            d.transform()._setInternalParentID(k2.id());
            write("nest", List.of(k2, d), List.of(), List.of());
        } catch (IOException e) {
            ctx.require("the fixtures were written: " + e, false);
        }
    }

    private static void write(String name, List<? extends IFXObject> objects, List<Track> tracks, List<Marker> markers)
            throws IOException {
        var fx = new FX();
        fx.getFxData().objects().addAll(objects);
        fx.getFxData().timeline().tracks().addAll(tracks);
        fx.getFxData().timeline().markers().addAll(markers);
        var tag = fx.serializeNBT(Platform.getFrozenRegistry());
        tag.putInt("version", FXProject.VERSION);
        var file = new File(new File(LDLib2.getAssetsDir(), Photon.MOD_ID + "/fx/" + dir), name + FX.SUFFIX);
        Files.createDirectories(file.getParentFile().toPath());
        NbtIo.writeCompressed(tag, file.toPath());
    }
}
