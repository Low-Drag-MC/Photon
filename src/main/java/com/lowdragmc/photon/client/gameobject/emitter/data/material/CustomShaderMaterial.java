package com.lowdragmc.photon.client.gameobject.emitter.data.material;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.configurator.ConfiguratorParser;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.StringConfigurator;
import com.lowdragmc.lowdraglib2.gui.texture.DynamicTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.TextTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.core.mixins.accessor.ShaderInstanceAccessor;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.vfyjxf.taffy.style.AlignItems;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;
import java.io.File;
import java.util.function.ToIntFunction;

@OnlyIn(Dist.CLIENT)
@ParametersAreNonnullByDefault
@LDLRegisterClient(name = "custom_shader", registry = "photon:material")
public class CustomShaderMaterial extends ShaderInstanceMaterial {
    public final static int MAX_SAMPLER = 128;
    public final static int MAX_SAMPLING = 128;

    @Getter
    @Persisted
    private ResourceLocation shaderLocation = Photon.id("circle");
    @Configurable(name = "SamplerCurve", subConfigurable = true)
    public final CurveTexture curveTexture = new CurveTexture(MAX_SAMPLING, MAX_SAMPLER);
    @Configurable(name = "SamplerGradient", subConfigurable = true)
    public final GradientTexture gradientTexture = new GradientTexture(MAX_SAMPLING, MAX_SAMPLER);
    private final CustomShaderValues values = new CustomShaderValues();
    @Nullable
    private CustomShaderProgram program;

    public CustomShaderMaterial() {
    }

    public CustomShaderMaterial(ResourceLocation shaderLocation) {
        this.shaderLocation = shaderLocation;
    }

    /** Switches to another shader, with its default values. */
    public void setShader(ResourceLocation shaderLocation) {
        this.shaderLocation = shaderLocation;
        values.reset();
    }

    /** Compiles the shader from its files again, for every material that draws with it. Values are kept. */
    public void recompile() {
        CustomShaderProgram.release(shaderLocation);
    }

    /** Has every custom shader compiled from its files again on its next use. */
    public static void releasePrograms() {
        CustomShaderProgram.releaseAll();
    }

    private CustomShaderProgram program() {
        // the location is a saved field, so reading a save into this material changes it too
        var fresh = program == null || program.isClosed() || !program.getLocation().equals(shaderLocation);
        if (fresh) program = CustomShaderProgram.of(shaderLocation);
        if ((fresh || !values.isDeclared()) && program.getError().isEmpty()) {
            values.declare(program.getUniforms(), program.getTextures(), program.getDefaultTextures());
        }
        return program;
    }

    /**
     * Compiles the shader first: FX instances compare saved objects, so one not drawn yet has to save the same. On another
     * thread, which cannot compile, a value never touched is left out, to become the default again.
     */
    @Override
    public Tag serializeAdditionalNBT(HolderLookup.@NotNull Provider provider) {
        if (RenderSystem.isOnRenderThread()) program();
        var tag = new CompoundTag();
        var shaderData = values.save();
        if (!shaderData.isEmpty()) tag.put("shaderData", shaderData);
        return tag;
    }

    @Override
    public void deserializeAdditionalNBT(Tag tag, HolderLookup.@NotNull Provider provider) {
        if (tag instanceof CompoundTag data) values.load(data.getCompound("shaderData"));
    }

    public boolean isCompiledError() {
        return !getCompiledErrorMessage().isEmpty();
    }

    /** Why the shader does not compile, or blank. Compiles it if nothing has yet: render thread only. */
    public String getCompiledErrorMessage() {
        return program().getError();
    }

    /**
     * The shader's json lists {@code PhotonLightData}, as one including {@code photon:lit_particle.glsl} has to: the
     * dynamic lights are bound to it, out of the inspector and the save.
     */
    public boolean isLitByDynamicLights() {
        return program().isLit();
    }

    @Override
    public boolean readsSceneColor(boolean distortionStacks) {
        return program().isReadingSceneColor();
    }

    @Override
    public boolean usesCustomData() {
        return program().isReadingCustomData();
    }

    @Override
    public boolean usesMeshAttributes() {
        return program().isReadingMeshAttributes();
    }

    @Override
    public boolean usesTexture(ResourceLocation location) {
        return program().getError().isEmpty() && values.usesTexture(location);
    }

    /** The program and its variant are a job each: together they can take longer than a frame has. */
    @Override
    public void preload(MaterialContext context, PreloadContext preload) {
        preload.onRenderThread(this::program);
        preload.onRenderThread(() -> {
            var shader = program().variant(context.getShaderDefines());
            if (shader == null) return;
            values.textureLocations().forEach(preload::texture);
            var samplers = ((ShaderInstanceAccessor) shader).getSamplerNames();
            if (samplers.contains("SamplerCurve")) curveTexture.getCurveTexture();
            if (samplers.contains("SamplerGradient")) gradientTexture.getGradientTexture();
        });
    }

    @Override
    public ShaderInstance getShader(MaterialContext context) {
        var program = program();
        var shader = program.variant(context.getShaderDefines());
        if (shader == null) return PhotonShaders.getHDRParticleShader();
        values.stage(shader);
        stageSamplers(shader);
        if (program.isLit()) LitParticles.bind(shader, context, 1f);
        return shader;
    }

    private void stageSamplers(ShaderInstance shader) {
        var names = ((ShaderInstanceAccessor) shader).getSamplerNames();
        // a sampler never given a texture shows the first one's
        var first = names.isEmpty() ? null : sampler(names.getFirst());
        if (first == null) first = 0;
        for (var name : names) {
            if (isBoundByTheDraw(name)) continue;
            var texture = sampler(name);
            // never null, which would leave the program reading what another material bound
            shader.setSampler(name, texture != null ? texture : first);
        }
    }

    private static boolean isBoundByTheDraw(String name) {
        return isVanillaSampler(name) || LitParticles.declares(name);
    }

    private static boolean isVanillaSampler(String name) {
        return name.startsWith("Sampler") && name.length() > 7 && Character.isDigit(name.charAt(7));
    }

    @Nullable
    private Object sampler(String name) {
        return switch (name) {
            case "SamplerCurve" -> curveTexture.getCurveTexture();
            case "SamplerGradient" -> gradientTexture.getGradientTexture();
            case "SamplerSceneColor" -> sceneSampler(RenderPassPipeline.SceneSamplers::colorTexture);
            case "SamplerSceneDepth" -> sceneSampler(RenderPassPipeline.SceneSamplers::depthTexture);
            case "SamplerBlockAtlas" -> Minecraft.getInstance().getTextureManager().getTexture(InventoryMenu.BLOCK_ATLAS);
            default -> isVanillaSampler(name) ? RenderSystem.getShaderTexture(name.charAt(7) - '0') : values.texture(name);
        };
    }

    private static int sceneSampler(ToIntFunction<RenderPassPipeline.SceneSamplers> texture) {
        var pipeline = RenderPassPipeline.getCurrent();
        return pipeline == null ? -1 : texture.applyAsInt(pipeline.getSceneSamplers());
    }

    @Override
    public IGuiTexture preview() {
        return DynamicTexture.of(() -> isCompiledError() ?
                new TextTexture(getCompiledErrorMessage(), 0xffff0000) :
                preview);
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        createPreview(father);

        var configurator = new Configurator();
        var shaderConfigurator = new ConfiguratorGroup("photon.shader.settings");
        shaderConfigurator.setCollapse(false);
        shaderConfigurator.setCanCollapse(false);

        var shaderLocationField = new StringConfigurator("photon.shader",
                () -> shaderLocation.toString(),
                s -> {
                    setShader(ResourceLocation.parse(s));
                    recompile();
                    reloadShaderConfigurator(shaderConfigurator);
                    configurator.notifyChanges();
                },
                shaderLocation.toString(),
                true).setResourceLocation(true);

        var reloadButton = new Configurator().addInlineChild(new Button()
                .setOnClick(event -> {
                    recompile();
                    reloadShaderConfigurator(shaderConfigurator);
                }).setText("photon.reload_shader").layout(layout -> layout.alignSelf(AlignItems.CENTER)));

        configurator.inlineContainer.addChild( // button to select shader
                new Button().setText("photon.select_shader").setOnClick(e -> {
                    var mui = e.currentElement.getModularUI();
                    if (mui == null) return;
                    Dialog.showFileDialog("photon.select_shader", LDLib2.getAssetsDir(), true, Dialog.suffixFilter(".json"), r -> {
                        if (r != null && r.isFile()) {
                            var location = getShaderFromFile(r);
                            if (location == null) return;
                            setShader(location);
                            recompile();
                            reloadShaderConfigurator(shaderConfigurator);
                            configurator.notifyChanges();
                        }
                    }).show(mui.ui.rootElement);
                }).layout(layout -> layout.alignSelf(AlignItems.CENTER)));

        reloadShaderConfigurator(shaderConfigurator);

        father.addConfigurators(
                configurator,
                shaderLocationField,
                reloadButton,
                shaderConfigurator
        );
        ConfiguratorParser.createConfigurators(father, this);
    }

    private void reloadShaderConfigurator(ConfiguratorGroup shaderConfigurator) {
        shaderConfigurator.removeAllConfigurators();
        if (!isCompiledError()) values.buildConfigurator(shaderConfigurator);
    }

    @Nullable
    public static ResourceLocation getShaderFromFile(File filePath) {
        String fullPath = filePath.getPath().replace('\\', '/');

        // find the "assets/" directory in the path
        var assetsIndex = fullPath.indexOf("assets/");
        if (assetsIndex == -1) {
            return null;
        }

        var relativePath = fullPath.substring(assetsIndex + "assets/".length());

        // find mod_id
        var slashIndex = relativePath.indexOf('/');
        if (slashIndex == -1) {
            return null;
        }

        var modId = relativePath.substring(0, slashIndex);
        var subPath = relativePath.substring(slashIndex + 1);

        // find shader location
        var shaderIndex = subPath.indexOf("shaders/core/");
        if (shaderIndex == -1) {
            return null;
        }

        var shaderPath = subPath.substring(shaderIndex + "shaders/core/".length());
        if (!shaderPath.endsWith(".json")) {
            return null;
        }

        var location = modId + ":" + shaderPath.substring(0, shaderPath.length() - 5); // remove ".json" suffix

        if (LDLib2.isValidResourceLocation(location)) {
            return ResourceLocation.parse(location);
        }
        return null;
    }
}
