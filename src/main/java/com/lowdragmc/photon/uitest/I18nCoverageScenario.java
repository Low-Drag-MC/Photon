package com.lowdragmc.photon.uitest;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.lowdraglib2.configurator.IConfigurable;
import com.lowdragmc.lowdraglib2.configurator.IToggleConfigurable;
import com.lowdragmc.lowdraglib2.configurator.accessors.EnumAccessor;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigHeader;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigSelector;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorSelectorConfigurator;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Selector;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextElement;
import com.lowdragmc.lowdraglib2.gui.ui.layout.LayoutProperties;
import com.lowdragmc.lowdraglib2.gui.ui.style.PropertyRegistry;
import com.lowdragmc.lowdraglib2.gui.ui.utils.UIElementProvider;
import com.lowdragmc.lowdraglib2.registry.RegistrationEnvironment;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.uitest.ScenarioBuilder;
import com.lowdragmc.lowdraglib2.uitest.ScenarioOptions;
import com.lowdragmc.lowdraglib2.uitest.TestContext;
import com.lowdragmc.lowdraglib2.uitest.UIScenario;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.emitter.data.AdditionalGPUDataSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.CustomData;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.CustomShaderMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaModule;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.kila.KilaTexture;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.GradientMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.configurator.NumberFunctionConfigurator;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveWrap;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.MeshData;
import com.lowdragmc.photon.gui.editor.FXEditor;
import com.lowdragmc.photon.gui.editor.FXProject;
import com.lowdragmc.photon.gui.editor.view.timeline.ClipTrackEditor;
import dev.vfyjxf.taffy.style.TaffyDisplay;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static com.lowdragmc.photon.uitest.KilaUiTestKit.editor;

/**
 * Every text the Photon editor translates must be in both en_us and zh_cn: registry entries in menus and
 * selectors, enum options, {@code @Configurable} names and tips, and every label, tooltip and dropdown option of
 * the inspectors, walked live with every module switched on. Missing keys land in {@code i18n_coverage.json}.
 */
@LDLRegisterClient(name = "i18n_coverage", group = "photon", registry = UIScenario.REGISTRY,
        environment = RegistrationEnvironment.DEV_ONLY)
public class I18nCoverageScenario implements UIScenario {
    private static final String EN = "en_us";
    private static final String ZH = "zh_cn";
    private static final Pattern TWO_LETTERS = Pattern.compile("(?s).*\\p{L}\\p{L}.*");
    private static final Pattern FILE = Pattern.compile("(?i).*\\.(png|jpg|json|obj|gltf|glb|fx|fxproj|ogg|fsh|vsh|nbt)$");
    /** A translation that is only the identifier it stands for, like {@code rotate_y}. */
    private static final Pattern RAW_VALUE = Pattern.compile("[A-Za-z][A-Za-z0-9]*([_.][A-Za-z0-9]+)+");
    /** Its rows are named after the uniforms of whatever shader it draws with. */
    private static final String CUSTOM_SHADER = "material custom_shader ";
    /** What a bare element says before it is given its text; shown only while the element is hidden. */
    private static final Set<String> PLACEHOLDERS = Set.of("Label", "Button", "Toggle", "Text", "TextField");

    private final Map<String, Map<String, String>> langs = new HashMap<>();
    private final Map<String, Map<String, Set<String>>> missing = new LinkedHashMap<>();
    private final Map<Class<?>, NumberFunctionConfig> functionConfigs = new LinkedHashMap<>();
    private final Set<Object> cycled = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<String> shaderUniforms = new HashSet<>();
    private final Set<String> walkedTypes = new TreeSet<>();
    private int labels;

    @Override
    public void configure(ScenarioOptions options) {
        options.tags("photon", "editor", "i18n").requiresWorld(true).scenarioTimeoutMs(300_000);
    }

    @Override
    public void define(ScenarioBuilder s) {
        s.step("read en_us and zh_cn of every namespace", this::loadLangs)
                .step("registry entries in menus and selectors", this::checkRegistries)
                .step("enums, names and tips of every config type", this::checkConfigTypes)
                .step("option keys built from enum names", this::checkOptionKeys)
                .openModularUI("photon editor", ctx -> new ModularUI(UI.of(
                                EditorWindow.open(FXEditor.WINDOW_ID, FXEditor::new).setId("fx_editor")))
                        .shouldCloseOnEsc(false)
                        .shouldCloseOnKeyInventory(false))
                .awaitScreen(ModularUIScreen.class)
                .awaitModularUI()
                .waitUntil("the editor is laid out", ctx -> !ctx.query().type(FXEditor.class).list().isEmpty())
                .step("open an empty project", ctx -> editor(ctx).loadProject(FXProject.TYPE.newEmptyProject(), null))
                .frames(5)
                .step("the editor's own views", ctx -> {
                    // the asset browser and the window chrome are LDLib2's
                    walk("editor", editor(ctx).hierarchyView, "hierarchy");
                    walk("editor", editor(ctx).sceneView, "scene");
                    walk("editor", editor(ctx).timelineView, "timeline");
                    walkConfigurable(editor(ctx).sceneView.fxObjectAnimationView, "scene animation",
                            Collections.newSetFromMap(new IdentityHashMap<>()), 1);
                    countCheck(ctx, "editor", "editor option", "editor tooltip", "configurable name", "enum option");
                });
        for (var name : PhotonRegistries.FX_OBJECTS.keys()) {
            s.step("inspect " + name + " with every module on", ctx -> {
                var object = Objects.requireNonNull(PhotonRegistries.FX_OBJECTS.get(name)).create();
                fillForInspection(object, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
                inspectAndWalk(ctx, "inspector", object, "fx_object " + name);
                countCheck(ctx, "inspector", "inspector option", "inspector tooltip");
            }).frames(2);
        }
        s.step("inspect every material", ctx -> {
            for (var holder : PhotonRegistries.MATERIALS) {
                var material = holder.value().get();
                if (material instanceof KilaMaterial kila) kila.modules().forEach(module -> module.setEnable(true));
                if (material instanceof CustomShaderMaterial custom) {
                    var saved = (CompoundTag) custom.serializeAdditionalNBT(Platform.getFrozenRegistry());
                    shaderUniforms.addAll(saved.getCompound("shaderData").getCompound("uniforms").getAllKeys());
                }
                inspectAndWalk(ctx, "inspector", material, "material " + holder.annotation().name());
            }
            countCheck(ctx, "inspector", "inspector option", "inspector tooltip");
        }).frames(2)
                .step("inspect a mesh with every model source", ctx -> {
                    inspectAndWalk(ctx, "inspector", new MeshData(), "mesh");
                    countCheck(ctx, "inspector", "inspector option", "inspector tooltip");
                })
                .frames(2)
                .step("every number function type, as its dropdown offers it", this::checkNumberFunctions)
                .step("timeline track and clip inspectors", this::checkTimeline)
                .step("nothing is left untranslated", this::report)
                .teardown("close the editor", ctx -> ctx.mc().setScreen(null));
    }

    // ------------------------------------------------------------------ lang tables

    private void loadLangs(TestContext ctx) {
        ctx.require("the game runs in en_us", EN.equals(ctx.mc().getLanguageManager().getSelected()));
        var resources = ctx.mc().getResourceManager();
        for (var lang : List.of(EN, ZH)) {
            var keys = new HashMap<String, String>();
            for (var namespace : resources.getNamespaces()) {
                for (var resource : resources.getResourceStack(ResourceLocation.fromNamespaceAndPath(namespace, "lang/" + lang + ".json"))) {
                    try (var reader = resource.openAsReader()) {
                        for (var entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                            keys.put(entry.getKey(), entry.getValue().getAsString());
                        }
                    } catch (Exception e) {
                        ctx.log("unreadable " + namespace + ":" + lang + " " + e);
                    }
                }
            }
            langs.put(lang, keys);
        }
        ctx.check("en_us loaded", langs.get(EN).size() > 1000, "> 1000", langs.get(EN).size());
        ctx.check("zh_cn loaded", langs.get(ZH).size() > 1000, "> 1000", langs.get(ZH).size());
    }

    private boolean has(String lang, String key) {
        return langs.get(lang).containsKey(key);
    }

    /** Renders the same in every language: no word of two letters or more. */
    private static boolean languageNeutral(String key) {
        return !TWO_LETTERS.matcher(key).matches();
    }

    private void need(String category, String key, String where) {
        if (where.startsWith(CUSTOM_SHADER) && shaderUniforms.contains(key)) return;
        // a resource location in a dropdown is data, not a key
        if (key == null || key.isEmpty() || languageNeutral(key) || key.indexOf(':') >= 0) return;
        if (has(EN, key) && has(ZH, key)) {
            // translated, but to the raw name it stood for
            for (var lang : List.of(EN, ZH)) {
                var value = langs.get(lang).get(key);
                if (rawValue(value)) {
                    missing.computeIfAbsent(category + " (raw value)", c -> new TreeMap<>())
                            .computeIfAbsent(key, k -> new TreeSet<>()).add(lang + " \"" + value + "\" " + where);
                }
            }
            return;
        }
        missing.computeIfAbsent(category, c -> new TreeMap<>()).computeIfAbsent(key, k -> new TreeSet<>()).add(where);
    }

    /** What the selector shows ({@link EnumAccessor#getEnumDisplayKey}); a miss is reported under the enum key to add. */
    private void needEnum(String category, Enum<?> value, String where) {
        var shown = EnumAccessor.getEnumDisplayKey(value);
        var canonical = value.getDeclaringClass().getName() + "." + value.name();
        if (shown.equals(canonical)) {
            need(category, canonical, where);
        } else if (!languageNeutral(shown) && !(has(EN, shown) && has(ZH, shown))) {
            need(category, canonical, where + " (shows " + shown + ")");
        }
    }

    private void needComponent(String category, Component component, String where) {
        if (component == null) return;
        if (component.getContents() instanceof TranslatableContents translatable) {
            need(category, translatable.getKey(), where);
            for (var arg : translatable.getArgs()) {
                if (arg instanceof Component argument) needComponent(category, argument, where);
            }
        } else if (component.getContents() instanceof PlainTextContents plain && looksLikeKey(plain.text())) {
            missing.computeIfAbsent(category + " (raw text)", c -> new TreeMap<>())
                    .computeIfAbsent(plain.text(), k -> new TreeSet<>()).add(where);
        }
        for (var sibling : component.getSiblings()) needComponent(category, sibling, where);
    }

    private static boolean rawValue(String value) {
        return RAW_VALUE.matcher(value).matches() && !languageNeutral(value);
    }

    /** A literal that reads like a key someone forgot to translate, or a key already known to be missing. */
    private boolean looksLikeKey(String text) {
        if (text.isEmpty() || languageNeutral(text)) return false;
        for (var keys : missing.values()) {
            if (keys.containsKey(text)) return true;
        }
        if (text.chars().anyMatch(Character::isWhitespace)) return false;
        if (text.indexOf('_') < 0 && text.indexOf('.') < 0) return false;
        if (text.contains(":") || text.contains("/") || text.contains("%")) return false;
        return !FILE.matcher(text).matches();
    }

    // ------------------------------------------------------------------ registries

    private void checkRegistries(TestContext ctx) {
        // NumberFunctionConfigurator: menu.leaf(icon, holder.annotation().name(), ...)
        for (var holder : PhotonRegistries.NUMBER_FUNCTIONS) {
            need("number function menu", holder.annotation().name(), holder.clazz().getSimpleName());
        }
        // ShapeSetting: the shape names, as they are
        for (var name : PhotonRegistries.SHAPES.keys()) need("shape selector", name, "ShapeSetting");
        // MeshData / MultiMeshModelSource: "photon.model_source." + name
        for (var name : PhotonRegistries.MODEL_SOURCES.keys()) need("model source selector", "photon.model_source." + name, "MeshData");
        // MaterialResource add menu: the material names, as they are
        for (var holder : PhotonRegistries.MATERIALS) {
            var name = holder.annotation().name();
            if (name.equals("missing") || name.equals("block_atlas") || name.equals("ui_resource_material")) continue;
            need("material add menu", name, "MaterialResource");
        }
        // FXHierarchyView add menu: fx.name()
        for (var type : PhotonRegistries.FX_OBJECTS) {
            if (type.showInAddMenu()) need("fx object add menu", type.name(), "FXHierarchyView");
        }
        // FXTimelineView / TrackGroupEditor: "photon.timeline_track." + name
        for (var type : PhotonRegistries.TIMELINE_TRACKS) need("timeline track menu", "photon.timeline_track." + type.name(), "FXTimelineView");
        // AnimationTrackEditor: type.displayNameKey(), for every property an object kind offers
        for (var type : PhotonRegistries.ANIMATED_PROPERTIES) need("animated property", type.displayNameKey(), type.name());
        for (var objectType : PhotonRegistries.FX_OBJECTS) {
            for (var property : objectType.animatableProperties()) {
                need("animated property", property.displayNameKey(), objectType.name() + " " + property.key());
            }
        }
        countCheck(ctx, "number function menu", "shape selector", "model source selector", "material add menu",
                "fx object add menu", "timeline track menu", "animated property");
    }

    // ------------------------------------------------------------------ @Configurable walk

    private void checkConfigTypes(TestContext ctx) {
        var seen = Collections.<Object>newSetFromMap(new IdentityHashMap<>());
        for (var type : PhotonRegistries.FX_OBJECTS) walkConfigurable(type.create(), type.name(), seen, 0);
        for (var holder : PhotonRegistries.MATERIALS) walkConfigurable(holder.value().get(), holder.annotation().name(), seen, 0);
        for (var holder : PhotonRegistries.SHAPES) walkConfigurable(holder.value().get(), holder.annotation().name(), seen, 0);
        for (var holder : PhotonRegistries.MODEL_SOURCES) walkConfigurable(holder.value().get(), holder.annotation().name(), seen, 0);
        for (var holder : PhotonRegistries.NUMBER_FUNCTIONS) walkConfigurable(holder.value().get(), holder.annotation().name(), seen, 0);
        for (var type : PhotonRegistries.TIMELINE_TRACKS) walkConfigurable(type.create(), type.name(), seen, 0);
        ctx.log("config objects walked: " + seen.size());
        countCheck(ctx, "configurable name", "configurable tips", "enum option");
    }

    private void walkConfigurable(Object object, String where, Set<Object> seen, int depth) {
        if (object == null || depth > 12 || !seen.add(object)) return;
        if (object instanceof Collection<?> collection) {
            for (var element : collection) walkConfigurable(element, where, seen, depth + 1);
            return;
        }
        for (Class<?> clazz = object.getClass(); clazz != null && clazz != Object.class; clazz = clazz.getSuperclass()) {
            walkedTypes.add(clazz.getName());
            var type = clazz.getAnnotation(Configurable.class);
            if (type != null && type.showName()) {
                need("configurable name", type.name().isEmpty() ? clazz.getSimpleName() : type.name(), clazz.getName());
            }
            if (type != null) for (var tip : type.tips()) need("configurable tips", tip, clazz.getName());
            for (var field : clazz.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                var at = clazz.getName() + "#" + field.getName();
                var configurable = field.getAnnotation(Configurable.class);
                if (configurable == null) {
                    // built by hand into the inspector (ParticleEmitter.config, ShapeSetting.groundSnap)
                    if (IConfigurable.class.isAssignableFrom(field.getType())) {
                        var value = read(field, object);
                        if (value != null && value.getClass().getName().startsWith("com.lowdragmc.photon")) {
                            walkConfigurable(value, where, seen, depth + 1);
                        }
                    }
                    continue;
                }
                if (configurable.showName() && !configurable.subFlattenConfigurable()) {
                    need("configurable name", configurable.name().isEmpty() ? field.getName() : configurable.name(), at);
                }
                for (var tip : configurable.tips()) need("configurable tips", tip, at);
                var header = field.getAnnotation(ConfigHeader.class);
                if (header != null) need("configurable name", header.value(), at);
                if (field.getType().isEnum()) {
                    var selector = field.getAnnotation(ConfigSelector.class);
                    for (var constant : field.getType().getEnumConstants()) {
                        var value = (Enum<?>) constant;
                        if (selector != null && selector.candidate().length > 0
                                && !List.of(selector.candidate()).contains(EnumAccessor.getEnumName(value))) continue;
                        needEnum("enum option", value, at);
                    }
                    continue;
                }
                var value = read(field, object);
                if (value instanceof Collection<?> collection && collection.isEmpty()) {
                    value = newElement(field);
                }
                if (configurable.subConfigurable() || value instanceof IConfigurable || value instanceof Collection<?>) {
                    walkConfigurable(value, where, seen, depth + 1);
                }
            }
        }
    }

    private static Object read(Field field, Object owner) {
        try {
            field.setAccessible(true);
            return field.get(owner);
        } catch (Exception e) {
            return null;
        }
    }

    /** One element for an empty list field, so its item editor is there to look at. */
    private static Object newElement(Field field) {
        if (!(field.getGenericType() instanceof ParameterizedType parameterized)) return null;
        if (!(parameterized.getActualTypeArguments()[0] instanceof Class<?> element) || element.isInterface()
                || Modifier.isAbstract(element.getModifiers())) return null;
        try {
            var constructor = element.getDeclaredConstructor();
            constructor.setAccessible(true);
            return constructor.newInstance();
        } catch (Exception e) {
            return null;
        }
    }

    private void checkOptionKeys(TestContext ctx) {
        for (var mode : GradientMode.values()) need("option key", mode.langKey(), "GradientColorSelector");
        for (var wrap : CurveWrap.values()) need("option key", "photon.curve.wrap." + wrap.name().toLowerCase(Locale.ROOT), "CurveConfigurator");
        for (var type : CustomData.Type.values()) need("option key", "photon.custom_data.type." + type.name().toLowerCase(), "AdditionalGPUDataSetting");
        for (var source : CustomData.TSource.values()) need("option key", "photon.custom_data.t_source." + source.name().toLowerCase(), "AdditionalGPUDataSetting");
        for (var category : KilaModule.Category.values()) need("option key", "kila.module.category." + category.name().toLowerCase(), "KilaDialogs");
        for (var noise : KilaTexture.Noise.values()) need("option key", "kila.texture.noise." + noise.name().toLowerCase(), "KilaTextureField");
        for (var channel : PhotonGpuChannels.CHANNELS) {
            need("option key", channel.id(), "AdditionalGPUDataSetting");
            needComponent("option key", channel.tooltip(), "AdditionalGPUDataSetting " + channel.id());
        }
        countCheck(ctx, "option key");
    }

    // ------------------------------------------------------------------ live inspectors

    /** Every toggle on, and one element in every empty list, so the inspector builds all of it. */
    private static void fillForInspection(Object object, Set<Object> seen, int depth) {
        if (object == null || depth > 10 || !seen.add(object)) return;
        if (object instanceof IToggleConfigurable toggle) toggle.setEnable(true);
        if (object instanceof KilaMaterial kila) kila.modules().forEach(module -> module.setEnable(true));
        if (object instanceof AdditionalGPUDataSetting data && data.customDataStreams().isEmpty()) {
            try {
                data.customDataStreams().add(new CustomData());
            } catch (UnsupportedOperationException ignored) {
            }
        }
        if (object instanceof Collection<?> collection) {
            for (var element : collection) fillForInspection(element, seen, depth + 1);
            return;
        }
        if (!object.getClass().getName().startsWith("com.lowdragmc.photon")) return;
        for (Class<?> clazz = object.getClass(); clazz != null && clazz != Object.class; clazz = clazz.getSuperclass()) {
            for (var field : clazz.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive() || field.getType().isEnum()) continue;
                var configurable = field.getAnnotation(Configurable.class);
                if (configurable == null && depth > 0 && !IConfigurable.class.isAssignableFrom(field.getType())) continue;
                var value = read(field, object);
                if (configurable != null && value instanceof List<?> list && list.isEmpty()) {
                    var element = newElement(field);
                    if (element != null) {
                        try {
                            //noinspection unchecked
                            ((List<Object>) list).add(element);
                        } catch (UnsupportedOperationException ignored) {
                        }
                    }
                }
                if (value instanceof IConfigurable || value instanceof Collection<?>) fillForInspection(value, seen, depth + 1);
            }
        }
    }

    private void inspectAndWalk(TestContext ctx, String category, IConfigurable configurable, String where) {
        ConfiguratorGroup root;
        try {
            root = editor(ctx).inspectorView.inspect(configurable);
        } catch (Throwable e) {
            ctx.check(where + " builds its inspector", false, "no exception", e.toString());
            return;
        }
        int before = labels;
        for (var group : root.selfAndAllChildren().filter(e -> e instanceof ConfiguratorGroup).map(ConfiguratorGroup.class::cast).toList()) {
            if (group.isCanCollapse() && group.isCollapse()) group.setCollapse(false);
        }
        walk(category, root, where);
        cycleSelectors(ctx, category, root, where, 0);
        ctx.log(where + ": " + (labels - before) + " labels");
        ctx.check(where + " shows labels", labels - before > 0, "> 0", labels - before);
    }

    private void walk(String category, UIElement root, String where) {
        for (var element : root.selfAndAllChildren().toList()) {
            var at = where + " | " + describe(element);
            if (element instanceof TextElement text && !placeholder(text, root)) {
                labels++;
                needComponent(category, text.getText(), at);
            }
            var tips = element.getStyle().getValueImmediate(PropertyRegistry.TOOLTIPS);
            if (tips != null) {
                for (var tip : tips.asList()) needComponent(category + " tooltip", tip, at);
            }
            if (element instanceof Selector<?> selector) walkOptions(category, selector, at);
            if (element instanceof NumberFunctionConfigurator function) {
                var config = function.getConfig();
                var offered = new HashSet<>(List.of(config.types()));
                for (var holder : PhotonRegistries.NUMBER_FUNCTIONS) {
                    if (!offered.contains(holder.clazz())) continue;
                    functionConfigs.putIfAbsent(holder.clazz(), config);
                    need("number function menu", holder.annotation().name(), at);
                }
            }
        }
    }

    private static boolean placeholder(TextElement text, UIElement root) {
        if (!(text.getText().getContents() instanceof TranslatableContents key) || !PLACEHOLDERS.contains(key.getKey())) return false;
        for (UIElement e = text; e != null; e = e.getParent()) {
            // the computed style lags a frame behind a row that was just built
            if (e.getLayoutStyle().getValueImmediate(LayoutProperties.DISPLAY) == TaffyDisplay.NONE || !e.isVisible()) return true;
            if (e == root) break;
        }
        return false;
    }

    /** The dropdown entries, built the way the selector builds them when it opens. */
    @SuppressWarnings("unchecked")
    private void walkOptions(String category, Selector<?> selector, String where) {
        UIElementProvider<Object> provider;
        try {
            var field = Selector.class.getDeclaredField("candidateUIProvider");
            field.setAccessible(true);
            provider = (UIElementProvider<Object>) field.get(selector);
        } catch (Exception e) {
            return;
        }
        for (var candidate : List.copyOf(selector.getCandidates())) {
            try {
                walk(category + " option", provider.apply(candidate), where + " > " + candidate);
            } catch (Throwable ignored) {
            }
        }
    }

    /** Picks every entry of every selector that swaps in sub-options, and walks what each one shows. */
    @SuppressWarnings("unchecked")
    private void cycleSelectors(TestContext ctx, String category, UIElement root, String where, int depth) {
        if (depth > 3) return;
        var selectors = root.selfAndAllChildren()
                .filter(e -> e instanceof ConfiguratorSelectorConfigurator<?>)
                .map(e -> (ConfiguratorSelectorConfigurator<Object>) e)
                .toList();
        for (var selector : selectors) {
            if (!cycled.add(selector)) continue;
            var original = selector.getValue();
            var label = selector.getLabel().getString();
            for (var candidate : List.copyOf(selector.selector.getCandidates())) {
                if (Objects.equals(candidate, original)) continue;
                var at = where + " > " + label + "=" + candidate;
                try {
                    selector.selector.setSelected(candidate, true);
                    walk(category, selector.container, at);
                    cycleSelectors(ctx, category, selector.container, at, depth + 1);
                } catch (Throwable e) {
                    ctx.log("could not pick " + at + ": " + e);
                }
            }
            try {
                selector.selector.setSelected(original, true);
            } catch (Throwable ignored) {
            }
        }
    }

    private static String describe(UIElement element) {
        var row = element instanceof Configurator configurator ? configurator : element.getFirstAncestorOfType(Configurator.class);
        if (row == null) return element.getClass().getSimpleName();
        var field = row.getSourceField();
        return row.getLabel().getString() + (field == null ? "" : " #" + field.getName());
    }

    private void checkNumberFunctions(TestContext ctx) {
        for (var holder : PhotonRegistries.NUMBER_FUNCTIONS) {
            var name = holder.annotation().name();
            var config = functionConfigs.get(holder.clazz());
            if (config == null) {
                ctx.log("no field in the inspectors offers " + name);
                continue;
            }
            try {
                var function = holder.value().get();
                function.loadConfig(config);
                walk("number function", new NumberFunctionConfigurator("", () -> function, v -> {}, true, config), "number function " + name);
            } catch (Throwable e) {
                ctx.check(name + " builds its configurator", false, "no exception", e.toString());
            }
        }
        countCheck(ctx, "number function menu", "number function", "number function option", "number function tooltip");
    }

    private void checkTimeline(TestContext ctx) {
        var timeline = editor(ctx).timelineView;
        var provider = Objects.requireNonNull(ctx.mc().level).registryAccess();
        for (var type : PhotonRegistries.TIMELINE_TRACKS) {
            var where = "track " + type.name();
            try {
                var track = type.create();
                var trackEditor = type.editor();
                if (trackEditor instanceof ClipTrackEditor) {
                    var clip = new CompoundTag();
                    clip.putDouble("start", 0);
                    clip.putDouble("duration", 20);
                    clip.putFloat("speed", 1);
                    var clips = new ListTag();
                    clips.add(clip);
                    var data = new CompoundTag();
                    data.put("clips", clips);
                    track.readData(provider, data);
                }
                var group = new ConfiguratorGroup();
                trackEditor.trackConfigurator(timeline, track).buildConfigurator(group);
                walk("timeline", group, where);
                if (trackEditor instanceof ClipTrackEditor clipEditor && !track.clips().isEmpty()) {
                    var clipGroup = new ConfiguratorGroup();
                    clipEditor.clipConfigurator(timeline, track, track.clips().getFirst()).buildConfigurator(clipGroup);
                    walk("timeline", clipGroup, where + " clip");
                }
            } catch (Throwable e) {
                ctx.log(where + " could not be inspected: " + e);
            }
        }
        countCheck(ctx, "timeline", "timeline option", "timeline tooltip");
    }

    // ------------------------------------------------------------------ report

    private void countCheck(TestContext ctx, String... categories) {
        for (var category : categories) {
            for (var name : List.of(category, category + " (raw text)", category + " (raw value)")) {
                var keys = missing.getOrDefault(name, Map.of());
                if (keys.isEmpty() && !name.equals(category)) continue;
                ctx.check(name + ": every key in en_us and zh_cn", keys.isEmpty(), 0,
                        keys.size() + " " + String.join(", ", keys.keySet().stream().limit(40).toList()));
            }
        }
    }

    private void report(TestContext ctx) {
        var json = new JsonObject();
        int total = 0;
        for (var category : missing.entrySet()) {
            var keys = new JsonObject();
            for (var entry : category.getValue().entrySet()) {
                var key = new JsonObject();
                key.addProperty("en", has(EN, entry.getKey()));
                key.addProperty("zh", has(ZH, entry.getKey()));
                var where = new JsonArray();
                if (entry.getValue().size() > 8) where.add(entry.getValue().size() + " places");
                entry.getValue().stream().limit(8).forEach(where::add);
                key.add("where", where);
                keys.add(entry.getKey(), key);
                total++;
            }
            json.add(category.getKey(), keys);
        }
        var walked = new JsonArray();
        walkedTypes.forEach(walked::add);
        json.add("~walked types", walked);
        try {
            Files.createDirectories(ctx.outDir());
            Files.writeString(ctx.outDir().resolve("i18n_coverage.json"), new GsonBuilder().setPrettyPrinting().create().toJson(json));
        } catch (Exception e) {
            ctx.log("could not write i18n_coverage.json: " + e);
        }
        var categories = new ArrayList<String>();
        missing.forEach((category, keys) -> {
            if (!keys.isEmpty()) categories.add(category + "=" + keys.size());
        });
        ctx.check("no untranslated key anywhere", total == 0, 0, total + " " + categories);
    }
}
