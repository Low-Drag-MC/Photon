package com.lowdragmc.photon.client.gameobject.emitter.data.material;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.client.shader.LDShaderHolder;
import com.lowdragmc.lowdraglib2.configurator.accessors.Vector2fAccessor;
import com.lowdragmc.lowdraglib2.configurator.accessors.Vector2iAccessor;
import com.lowdragmc.lowdraglib2.configurator.accessors.Vector3fAccessor;
import com.lowdragmc.lowdraglib2.configurator.accessors.Vector3iAccessor;
import com.lowdragmc.lowdraglib2.configurator.accessors.Vector4fAccessor;
import com.lowdragmc.lowdraglib2.configurator.accessors.Vector4iAccessor;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.ui.ColorConfigurator;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.HDRColorConfigurator;
import com.lowdragmc.lowdraglib2.configurator.ui.NumberConfigurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ValueConfigurator;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.style.StyleOrigin;
import com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.utils.ColorUtils;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.vfyjxf.taffy.style.AlignItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector2f;
import org.joml.Vector2i;
import org.joml.Vector3f;
import org.joml.Vector3i;
import org.joml.Vector4f;
import org.joml.Vector4i;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One material's values for what its custom shader declares. Until the shader is compiled only the saved form is known,
 * and is kept as it is; saved in the format of {@link LDShaderHolder}, which owned these before.
 */
@OnlyIn(Dist.CLIENT)
final class CustomShaderValues {
    /** A uniform and its default: an {@code int[]} or a {@code float[]}. */
    record Declared(String name, Object value) {
    }

    /** Accessors read a field's annotations; any without some will do. */
    private static final Field PLAIN_FIELD = ConfiguratorGroup.class.getDeclaredFields()[0];

    private CompoundTag saved = new CompoundTag();
    private boolean declared;
    private final Map<String, Object> uniforms = new LinkedHashMap<>();
    /** The authored colour and intensity, which the four premultiplied floats of the uniform cannot give back. */
    private final Map<String, HDRColor> hdrColors = new HashMap<>();
    private List<String> textureNames = List.of();
    private Map<String, ResourceLocation> defaultTextures = Map.of();
    private final Map<String, Object> textures = new HashMap<>();

    /** Takes up what a freshly compiled shader declares, keeping the values it still has. */
    void declare(List<Declared> uniforms, List<String> textureNames, Map<String, ResourceLocation> defaultTextures) {
        var values = save();
        var unsaved = new HashMap<>(textures);
        this.uniforms.clear();
        for (var uniform : uniforms) {
            this.uniforms.put(uniform.name(), uniform.value() instanceof int[] ints
                    ? ints.clone() : ((float[]) uniform.value()).clone());
        }
        this.textureNames = textureNames;
        this.defaultTextures = defaultTextures;
        declared = true;
        read(values);
        // a render target dropped in is not part of the save
        unsaved.forEach(textures::putIfAbsent);
    }

    /** Back to the defaults of a shader not compiled yet. */
    void reset() {
        load(new CompoundTag());
    }

    void load(CompoundTag tag) {
        saved = tag.copy();
        declared = false;
        uniforms.clear();
        hdrColors.clear();
        textureNames = List.of();
        textures.clear();
    }

    boolean isDeclared() {
        return declared;
    }

    CompoundTag save() {
        if (!declared) return saved.copy();
        var tag = new CompoundTag();
        var uniformsTag = new CompoundTag();
        uniforms.forEach((name, value) -> {
            if (value instanceof int[] ints) {
                uniformsTag.put(name, new IntArrayTag(ints.clone()));
            } else {
                var list = new ListTag();
                for (var v : (float[]) value) list.add(FloatTag.valueOf(v));
                uniformsTag.put(name, list);
            }
        });
        tag.put("uniforms", uniformsTag);

        var hdrTag = new CompoundTag();
        hdrColors.forEach((name, color) -> HDRColor.CODEC.encodeStart(NbtOps.INSTANCE, color).result()
                .ifPresent(encoded -> hdrTag.put(name, encoded)));
        tag.put("hdrUniforms", hdrTag);
        tag.putInt("hdrVersion", LDShaderHolder.HDR_UNIFORM_VERSION);

        var samplersTag = new CompoundTag();
        textures.forEach((name, texture) -> {
            if (!(texture instanceof ResourceLocation location)) return;
            var texTag = new CompoundTag();
            texTag.putString("type", "texture");
            texTag.putString("resource", location.toString());
            samplersTag.put(name, texTag);
        });
        tag.put("samplers", samplersTag);
        return tag;
    }

    private void read(CompoundTag tag) {
        hdrColors.clear();
        textures.clear();
        var uniformsTag = tag.getCompound("uniforms");
        for (var name : uniformsTag.getAllKeys()) {
            var data = uniformsTag.get(name);
            if (uniforms.get(name) instanceof int[] ints && data instanceof IntArrayTag array && array.size() <= ints.length) {
                System.arraycopy(array.getAsIntArray(), 0, ints, 0, array.size());
            } else if (uniforms.get(name) instanceof float[] floats && data instanceof ListTag list && list.size() >= floats.length) {
                for (int i = 0; i < floats.length; i++) floats[i] = list.getFloat(i);
            }
        }

        if (tag.contains("hdrUniforms", Tag.TAG_COMPOUND)) {
            var hdrTag = tag.getCompound("hdrUniforms");
            for (var name : hdrTag.getAllKeys()) {
                HDRColor.CODEC.parse(NbtOps.INSTANCE, hdrTag.get(name)).result().ifPresent(color -> setHDR(name, color));
            }
        } else {
            // before HDR colours were saved, the four floats were (r, g, b, intensity)
            for (var name : uniformsTag.getAllKeys()) {
                if (isHDR(name) && uniforms.get(name) instanceof float[] f && f.length == 4) {
                    setHDR(name, new HDRColor(f[0], f[1], f[2], 1f, f[3]));
                }
            }
        }

        var samplersTag = tag.getCompound("samplers");
        for (var name : samplersTag.getAllKeys()) {
            var texTag = samplersTag.getCompound(name);
            var location = texTag.getString("type").equals("texture")
                    ? ResourceLocation.tryParse(texTag.getString("resource")) : null;
            if (location != null) textures.put(name, location);
        }
    }

    void stage(ShaderInstance shader) {
        uniforms.forEach((name, value) -> {
            var uniform = shader.getUniform(name);
            if (uniform == null) return;
            var integer = uniform.getType() <= Uniform.UT_INT4;
            if (value instanceof float[] floats) {
                if (!integer && uniform.getCount() == floats.length) uniform.set(floats);
            } else if (integer && value instanceof int[] ints && uniform.getCount() == ints.length) {
                switch (ints.length) {
                    case 1 -> uniform.set(ints[0]);
                    case 2 -> uniform.set(ints[0], ints[1]);
                    case 3 -> uniform.set(ints[0], ints[1], ints[2]);
                    case 4 -> uniform.set(ints[0], ints[1], ints[2], ints[3]);
                    default -> { }
                }
            }
        });
    }

    @Nullable
    private Object chosen(String name) {
        var texture = textures.get(name);
        return texture != null ? texture : defaultTextures.get(name);
    }

    @Nullable
    Object texture(String name) {
        return switch (chosen(name)) {
            case ResourceLocation location -> Minecraft.getInstance().getTextureManager().getTexture(location);
            case RenderTarget target -> target;
            case null, default -> null;
        };
    }

    boolean usesTexture(ResourceLocation location) {
        if (textures.containsValue(location)) return true;
        for (var each : defaultTextures.entrySet()) {
            if (each.getValue().equals(location) && !textures.containsKey(each.getKey())) return true;
        }
        return false;
    }

    List<ResourceLocation> textureLocations() {
        var all = new HashMap<String, Object>(defaultTextures);
        all.putAll(textures);
        return all.values().stream().filter(ResourceLocation.class::isInstance).map(ResourceLocation.class::cast).toList();
    }

    float[] floats(String name, int count) {
        return uniforms.get(name) instanceof float[] floats && floats.length == count ? floats : new float[count];
    }

    int[] ints(String name, int count) {
        return uniforms.get(name) instanceof int[] ints && ints.length == count ? ints : new int[count];
    }

    void setFloats(String name, float... values) {
        if (uniforms.get(name) instanceof float[] floats && floats.length == values.length) {
            System.arraycopy(values, 0, floats, 0, values.length);
        }
    }

    void setInts(String name, int... values) {
        if (uniforms.get(name) instanceof int[] ints && ints.length == values.length) {
            System.arraycopy(values, 0, ints, 0, values.length);
        }
    }

    /** Whether a vec4 of this name is an HDR colour: a compiled shader carries nothing else to tell by. */
    static boolean isHDR(String name) {
        var lower = name.toLowerCase(Locale.ROOT);
        return lower.contains("hdr") || lower.contains("emission");
    }

    HDRColor hdr(String name) {
        return hdrColors.computeIfAbsent(name, key -> {
            var f = floats(key, 4);
            return HDRColor.fromPremultiplied(f[0], f[1], f[2], f[3]);
        });
    }

    void setHDR(String name, HDRColor color) {
        if (!(uniforms.get(name) instanceof float[] floats) || floats.length != 4) return;
        hdrColors.put(name, color.copy());
        var value = color.toVector4fOpaque();
        setFloats(name, value.x, value.y, value.z, value.w);
    }

    void buildConfigurator(ConfiguratorGroup father) {
        textureNames.forEach(name -> father.addConfigurator(textureRow(name)));
        uniforms.forEach((name, value) -> {
            var row = value instanceof int[] ints ? intRow(name, ints.length) : floatRow(name, ((float[]) value).length);
            if (row != null) father.addConfigurator(row);
        });
    }

    @Nullable
    private Configurator intRow(String name, int count) {
        return switch (count) {
            case 1 -> new NumberConfigurator(name, () -> ints(name, 1)[0], v -> setInts(name, v.intValue()),
                    ints(name, 1)[0], true).setType(ConfigNumber.Type.INTEGER);
            case 2 -> new Vector2iAccessor().create(name, () -> new Vector2i(ints(name, 2)),
                    v -> setInts(name, v.x, v.y), true, PLAIN_FIELD, this);
            case 3 -> new Vector3iAccessor().create(name, () -> new Vector3i(ints(name, 3)),
                    v -> setInts(name, v.x, v.y, v.z), true, PLAIN_FIELD, this);
            case 4 -> new Vector4iAccessor().create(name, () -> new Vector4i(ints(name, 4)),
                    v -> setInts(name, v.x, v.y, v.z, v.w), true, PLAIN_FIELD, this);
            default -> null;
        };
    }

    @Nullable
    private Configurator floatRow(String name, int count) {
        var lower = name.toLowerCase(Locale.ROOT);
        return switch (count) {
            case 1 -> new NumberConfigurator(name, () -> floats(name, 1)[0], v -> setFloats(name, v.floatValue()),
                    floats(name, 1)[0], true).setType(ConfigNumber.Type.FLOAT);
            case 2 -> new Vector2fAccessor().create(name, () -> new Vector2f(floats(name, 2)),
                    v -> setFloats(name, v.x, v.y), true, PLAIN_FIELD, this);
            case 3 -> lower.contains("color") || lower.contains("rgb")
                    ? new ColorConfigurator(name, () -> color(name, 3),
                            v -> setFloats(name, ColorUtils.red(v), ColorUtils.green(v), ColorUtils.blue(v)),
                            color(name, 3), true)
                    : new Vector3fAccessor().create(name, () -> new Vector3f(floats(name, 3)),
                            v -> setFloats(name, v.x, v.y, v.z), true, PLAIN_FIELD, this);
            case 4 -> {
                if (isHDR(name)) {
                    yield new HDRColorConfigurator(name, () -> hdr(name), color -> setHDR(name, color),
                            hdr(name).copy(), true, false);
                }
                yield lower.contains("color") || lower.contains("rgba")
                        ? new ColorConfigurator(name, () -> color(name, 4),
                                v -> setFloats(name, ColorUtils.red(v), ColorUtils.green(v), ColorUtils.blue(v), ColorUtils.alpha(v)),
                                color(name, 4), true)
                        : new Vector4fAccessor().create(name, () -> new Vector4f(floats(name, 4)),
                                v -> setFloats(name, v.x, v.y, v.z, v.w), true, PLAIN_FIELD, this);
            }
            default -> null;
        };
    }

    private int color(String name, int count) {
        var f = floats(name, count);
        return ColorUtils.color(count == 4 ? f[3] : 1, f[0], f[1], f[2]);
    }

    private Configurator textureRow(String name) {
        var row = new ValueConfigurator<>(name, () -> textures.getOrDefault(name, IGuiTexture.EMPTY),
                texture -> textures.put(name, texture), IGuiTexture.EMPTY, true);
        row.setCanDropPredicate(dropped -> dropped instanceof ResourceLocation || dropped instanceof RenderTarget);
        row.addChildren(
                new UIElement().layout(layout -> {
                            layout.setPipelineState(StyleOrigin.DEFAULT);
                            layout.setAspectRatio(1.0f);
                            layout.widthPercent(80);
                            layout.alignSelf(AlignItems.CENTER);
                            layout.paddingAll(3);
                            layout.setPipelineState(StyleOrigin.INLINE);
                        }).style(style -> Style.defaultPipeline(style, s -> s.backgroundTexture(Sprites.BORDER1_RT1)))
                        .addClass("preview_bg")
                        .addChild(new UIElement().layout(layout -> {
                            layout.widthPercent(100);
                            layout.heightPercent(100);
                        }).style(style -> style.backgroundTexture(texturePreview(name)))),
                new Button().setText("ldlib.gui.editor.tips.select_image").setOnClick(e ->
                        Dialog.showFileDialog("ldlib.gui.editor.tips.select_image", LDLib2.getAssetsDir(), true, Dialog.suffixFilter(".png"), file -> {
                            var location = file != null && file.isFile() ? IGuiTexture.getTextureFromFile(file) : null;
                            if (location == null) return;
                            textures.put(name, location);
                            row.notifyChanges();
                        }).show(e.currentElement.getModularUI())).layout(layout -> layout.alignSelf(AlignItems.CENTER)));
        return row;
    }

    private IGuiTexture texturePreview(String name) {
        return (graphics, mouseX, mouseY, x, y, width, height, partialTicks) -> {
            RenderSystem.enableBlend();
            var pose = graphics.pose().last().pose();
            var buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, textureId(name));
            buffer.addVertex(pose, x, y + height, 0).setUv(0, 1).setColor(-1);
            buffer.addVertex(pose, x + width, y + height, 0).setUv(1, 1).setColor(-1);
            buffer.addVertex(pose, x + width, y, 0).setUv(1, 0).setColor(-1);
            buffer.addVertex(pose, x, y, 0).setUv(0, 0).setColor(-1);
            BufferUploader.drawWithShader(buffer.buildOrThrow());
        };
    }

    private int textureId(String name) {
        return switch (chosen(name)) {
            case ResourceLocation location -> Minecraft.getInstance().getTextureManager().getTexture(location).getId();
            case RenderTarget target -> target.getColorTextureId();
            case null, default -> -1;
        };
    }
}
