package com.lowdragmc.photon.client.gameobject.emitter.data.material;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.client.shader.LDProgramDefineManager;
import com.lowdragmc.lowdraglib2.client.shader.LDShaderInstance;
import com.lowdragmc.lowdraglib2.configurator.ConfiguratorParser;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigHDR;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.lowdraglib2.registry.annotation.LDLRegisterClient;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.ShaderBuild;
import com.lowdragmc.photon.client.PhotonShaders;
import com.lowdragmc.photon.client.fx.PreloadContext;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.gameobject.emitter.data.ToggleGroup;
import com.lowdragmc.photon.gui.editor.resource.TextureResource;
import com.mojang.blaze3d.shaders.Program;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.vfyjxf.taffy.style.AlignItems;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import javax.annotation.ParametersAreNonnullByDefault;
import java.io.File;
import java.util.HashMap;
import java.util.Map;

@OnlyIn(Dist.CLIENT)
@ParametersAreNonnullByDefault
@LDLRegisterClient(name = "texture", registry = "photon:material")
@Setter
@Getter
public class TextureMaterial extends ShaderInstanceMaterial {
    public enum HDRMode {
        ADDITIVE(0),
        MULTIPLICATIVE(1);
        public final int mode;

        HDRMode(int mode) {
            this.mode = mode;
        }
    }

    public static class PixelArt extends ToggleGroup {
        @Configurable
        @ConfigNumber(range = {1, Integer.MAX_VALUE})
        public int bits = 8;
    }

    @Configurable(name = "TextureMaterial.texture")
    protected ResourceLocation texture = Photon.id("textures/particle/circle.png");
    @Configurable(name = "TextureMaterial.discardThreshold")
    @ConfigNumber(range = {0, 1})
    protected float discardThreshold = 0.1f;
    @Configurable(name = "TextureMaterial.hdr")
    @ConfigHDR
    protected HDRColor hdr = HDRColor.black();
    @Configurable(name = "TextureMaterial.hdrMode")
    protected HDRMode hdrMode = HDRMode.ADDITIVE;
    /** Of an animated sheet, one picture fades into the next. */
    @Configurable(name = "TextureMaterial.blendFrames", tips = "TextureMaterial.blendFrames.tips")
    protected boolean blendFrames;
    @Configurable(name = "TextureMaterial.pixelArt", subConfigurable = true)
    protected final PixelArt pixelArt = new PixelArt();
    @Configurable(name = "TextureMaterial.softParticles", subConfigurable = true)
    protected final SoftParticles softParticles = new SoftParticles();
    @Configurable(name = "TextureMaterial.litParticles", subConfigurable = true)
    protected final LitParticles litParticles = new LitParticles();
    // runtime
    private static final long FRAME_CHANNELS = PhotonGpuChannels.maskOf(PhotonGpuChannels.Kind.TILE,
            List.of("addition_gpu_data.uv_frame", "addition_gpu_data.uv_frame_next", "addition_gpu_data.uv_blend"));
    private static final Map<String, ShaderInstance> hdrParticleShaders = new HashMap<>();
    private static final Map<String, ShaderInstance> pixelHDRParticleShaders = new HashMap<>();

    public TextureMaterial() {
    }

    public TextureMaterial(ResourceLocation texture) {
        this.texture = texture;
    }

    @Override
    public IMaterial copy() {
        var mat = new TextureMaterial(texture);
        mat.discardThreshold = discardThreshold;
        mat.hdr = hdr.copy(); // deep: HDRColor is mutable, copies must not share it
        mat.hdrMode = hdrMode;
        mat.blendFrames = blendFrames;
        mat.pixelArt.setEnable(pixelArt.isEnable());
        mat.pixelArt.bits = pixelArt.bits;
        mat.softParticles.copyFrom(softParticles);
        mat.litParticles.copyFrom(litParticles);
        return mat;
    }

    @Override
    public ShaderInstance getShader(MaterialContext context) {
        // The whole define SET matters, not just the path: PHOTON_TANGENT changes the mesh attribute
        // layout, and every material on a pass shares one VAO — compiling this one without it would
        // read brightness out of the tangent slot.
        var defines = context.getShaderDefines();
        if (defines.isEmpty()) {
            return pixelArt.isEnable() ? PhotonShaders.getPixelHDRParticleShader() : PhotonShaders.getHDRParticleShader();
        } else {
            if (pixelArt.isEnable()) {
                return pixelHDRParticleShaders.computeIfAbsent(context.getVariantKey(), key -> {
                    // remove cache
                    Program.Type.FRAGMENT.getPrograms().remove(PhotonShaders.getPixelHDRParticleShader().getFragmentProgram().getName());
                    Program.Type.VERTEX.getPrograms().remove(PhotonShaders.getPixelHDRParticleShader().getVertexProgram().getName());
                    defines.forEach(LDProgramDefineManager::addProgramDefine);
                    try {
                        return LDShaderInstance.create(Photon.id("pixel_hdr_particle"), DefaultVertexFormat.BLOCK);
                    } catch (ShaderBuild.Begun e) {
                        throw e;
                    } catch (Throwable e) {
                        Photon.LOGGER.error("Failed to create pixel HDR particle shader", e);
                        throw new RuntimeException(e);
                    } finally {
                        // finally, not after the try: a throw used to leak the define into every later compile
                        defines.forEach(LDProgramDefineManager::removeProgramDefine);
                    }
                });
            } else {
                return hdrParticleShaders.computeIfAbsent(context.getVariantKey(), key -> {
                    // remove cache
                    Program.Type.FRAGMENT.getPrograms().remove(PhotonShaders.getHDRParticleShader().getFragmentProgram().getName());
                    Program.Type.VERTEX.getPrograms().remove(PhotonShaders.getHDRParticleShader().getVertexProgram().getName());
                    defines.forEach(LDProgramDefineManager::addProgramDefine);
                    try {
                        return LDShaderInstance.create(Photon.id("hdr_particle"), DefaultVertexFormat.BLOCK);
                    } catch (ShaderBuild.Begun e) {
                        throw e;
                    } catch (Throwable e) {
                        Photon.LOGGER.error("Failed to create HDR particle shader", e);
                        throw new RuntimeException(e);
                    } finally {
                        defines.forEach(LDProgramDefineManager::removeProgramDefine);
                    }
                });
            }
        }
    }

    @Override
    public long getUsedChannelMask() {
        return blendFrames && !pixelArt.isEnable() ? FRAME_CHANNELS : 0;
    }

    @Override
    public boolean usesTexture(ResourceLocation location) {
        return location.equals(texture);
    }

    @Override
    public Silhouette silhouette() {
        return new Silhouette(texture);
    }

    @Override
    public void preload(MaterialContext context, PreloadContext preload) {
        preload.texture(texture);
        preload.shader(() -> getShader(context));
    }

    @Override
    public void setupUniform(MaterialContext context) {
        RenderSystem.setShaderTexture(0, texture);
        var shader = getShader(context);
        shader.safeGetUniform("DiscardThreshold").set(discardThreshold);
        // the preview thumbnail drops the intensity so a bright emissive material doesn't blow it out
        var color = context.isRenderingPreview() ? hdr.withIntensity(1f).toVector4fOpaque() : hdr.toVector4fOpaque();
        shader.safeGetUniform("HDR").set(color.x, color.y, color.z, color.w);
        shader.safeGetUniform("HDRMode").set(hdrMode.mode);
        shader.safeGetUniform("FrameBlend").set(blendFrames && !context.isRenderingPreview() ? 1 : 0);
        if (pixelArt.isEnable()) {
            shader.safeGetUniform("Bits").set(pixelArt.bits * 1f);
        }
        softParticles.apply(shader, context);
        litParticles.apply(shader, context);
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        createPreview(father);

        var configurator = new Configurator();
        father.addConfigurators(configurator
                .addInlineChildren(
                        // button to select an image
                        new Button().setText("ldlib.gui.editor.tips.select_image").setOnClick(e -> {
                            var mui = e.currentElement.getModularUI();
                            if (mui == null) return;
                            Dialog.showFileDialog("ldlib.gui.editor.tips.select_image", LDLib2.getAssetsDir(), true, Dialog.suffixFilter(".png"), r -> {
                                if (r != null && r.isFile()) {
                                    var location = getTextureFromFile(r);
                                    if (location == null) return;
                                    texture = location;
                                    configurator.notifyChanges();
                                }
                            }).show(mui.ui.rootElement);
                        }).layout(layout -> layout.alignSelf(AlignItems.CENTER)),
                        new Button().setText("photon.texture.library").setOnClick(e -> {
                            var previous = texture;
                            TextureResource.openSelector(e.currentElement, e.x, e.y, previous, location -> {
                                texture = location;
                                configurator.notifyChanges();
                            }, () -> {
                                texture = previous;
                                configurator.notifyChanges();
                            });
                        }).layout(layout -> layout.alignSelf(AlignItems.CENTER))
                ));
        ConfiguratorParser.createConfigurators(father, this);
    }

    public @Nullable ResourceLocation getTextureFromFile(File filePath) {
        String fullPath = filePath.getPath().replace('\\', '/');
        int assetsIndex = fullPath.indexOf("assets/");
        if (assetsIndex == -1) {
            return null;
        } else {
            String relativePath = fullPath.substring(assetsIndex + "assets/".length());
            int slashIndex = relativePath.indexOf(47);
            if (slashIndex == -1) {
                return null;
            } else {
                String modId = relativePath.substring(0, slashIndex);
                String subPath = relativePath.substring(slashIndex + 1);
                String location = modId + ":" + subPath;
                return LDLib2.isValidResourceLocation(location) ? ResourceLocation.parse(location) : null;
            }
        }
    }
}
