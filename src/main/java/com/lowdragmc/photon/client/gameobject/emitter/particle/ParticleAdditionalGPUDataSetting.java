package com.lowdragmc.photon.client.gameobject.emitter.particle;

import com.lowdragmc.lowdraglib2.syncdata.annotation.Persisted;
import com.lowdragmc.photon.client.gameobject.emitter.data.AdditionalGPUDataSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.CustomData;
import com.lowdragmc.photon.client.gameobject.emitter.data.PhotonGpuChannels;
import com.lowdragmc.photon.client.gameobject.emitter.renderpipeline.RenderPassPipeline;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import com.lowdragmc.photon.client.gameobject.particle.renderer.TileParticleRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.util.TriConsumer;
import org.jetbrains.annotations.Nullable;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tile-particle bindings for the {@link PhotonGpuChannels} registry (kinds TILE / TILE_MODEL).
 */
public class ParticleAdditionalGPUDataSetting extends AdditionalGPUDataSetting {

    /** The three uv channels read one sheet evaluation; the record writers reset this per particle. */
    private static final class UvFrameMemo {
        final float[] frame = new float[9];
        @Nullable
        TileParticle particle;
        float partialTicks;

        float[] of(TileParticle particle, float partialTicks) {
            if (this.particle != particle || this.partialTicks != partialTicks) {
                var uvAnim = particle.getRuntime().uvAnimation;
                if (uvAnim.isEnable()) {
                    uvAnim.evaluateFrameInto(particle, partialTicks, frame);
                } else {
                    frame[0] = frame[1] = frame[4] = frame[5] = frame[8] = 0f;
                    frame[2] = frame[3] = frame[6] = frame[7] = 1f;
                }
                this.particle = particle;
                this.partialTicks = partialTicks;
            }
            return frame;
        }
    }

    private static final ThreadLocal<UvFrameMemo> UV_FRAME = ThreadLocal.withInitial(UvFrameMemo::new);

    private static final Map<String, TriConsumer<TileParticle, FloatBuffer, Float>> UPLOADERS = Map.ofEntries(
            Map.entry("addition_gpu_data.random",
                    (particle, buffer, partialTick) -> buffer.put(particle.getMemRandom("instance_random"))),
            Map.entry("addition_gpu_data.t",
                    (particle, buffer, partialTick) -> buffer.put(particle.getT(partialTick))),
            Map.entry("addition_gpu_data.age",
                    (particle, buffer, partialTick) -> buffer.put(particle.getAge())),
            Map.entry("addition_gpu_data.lifetime",
                    (particle, buffer, partialTick) -> buffer.put((float) particle.getLifetime())),
            // "Position (local)" means relative to the emitter, which is NOT the simulation-space
            // position: outside Local space getSimPos() is an absolute world coordinate (hundreds of
            // blocks), which is not what a shader graph reading this channel can use.
            Map.entry("addition_gpu_data.position", (particle, buffer, partialTick) -> {
                var pos = particle.getEmitterRelativePos(partialTick);
                buffer.put(pos.x).put(pos.y).put(pos.z);
            }),
            Map.entry("addition_gpu_data.velocity", (particle, buffer, partialTick) -> {
                var velocity = particle.getRealVelocity();
                buffer.put(velocity.x).put(velocity.y).put(velocity.z);
            }),
            Map.entry("addition_gpu_data.isCollided",
                    (particle, buffer, partialTick) -> buffer.put(particle.isCollided() ? 1f : 0f)),
            Map.entry("addition_gpu_data.emitter_t",
                    (particle, buffer, partialTick) -> buffer.put(particle.getEmitter().getT(partialTick))),
            Map.entry("addition_gpu_data.emitter_age",
                    (particle, buffer, partialTick) -> buffer.put((float) particle.getEmitter().getAge())),
            Map.entry("addition_gpu_data.emitter_position", (particle, buffer, partialTick) -> {
                var position = particle.getEmitter().transform().position();
                buffer.put(position.x).put(position.y).put(position.z);
            }),
            Map.entry("addition_gpu_data.emitter_velocity", (particle, buffer, partialTick) -> {
                var velocity = particle.getEmitter().getVelocity();
                buffer.put(velocity.x).put(velocity.y).put(velocity.z);
            }),
            Map.entry("addition_gpu_data.uv_blend", (particle, buffer, partialTick) ->
                    buffer.put(UV_FRAME.get().of(particle, partialTick)[8])),
            Map.entry("addition_gpu_data.uv_frame", (particle, buffer, partialTick) -> {
                var frame = UV_FRAME.get().of(particle, partialTick);
                buffer.put(frame[0]).put(frame[1]).put(frame[2]).put(frame[3]);
            }),
            Map.entry("addition_gpu_data.uv_frame_next", (particle, buffer, partialTick) -> {
                var frame = UV_FRAME.get().of(particle, partialTick);
                buffer.put(frame[4]).put(frame[5]).put(frame[6]).put(frame[7]);
            }),
            Map.entry("addition_gpu_data.world_position", (particle, buffer, partialTick) -> {
                var position = particle.getWorldPos(partialTick);
                buffer.put(position.x).put(position.y).put(position.z);
            }),
            Map.entry("addition_gpu_data.size", (particle, buffer, partialTick) -> {
                var size = particle.getRealSize(partialTick).mul(particle.getSpaceScale());
                buffer.put(size.x).put(size.y).put(size.z);
            }),
            Map.entry("addition_gpu_data.rotation", (particle, buffer, partialTick) -> {
                var rotation = TileParticleRenderer.computeModelQuaternion(particle,
                        particle.getRealRotation(partialTick), currentCamera(), partialTick);
                buffer.put(rotation.x).put(rotation.y).put(rotation.z).put(rotation.w);
            }),
            Map.entry("addition_gpu_data.emitter_rotation", (particle, buffer, partialTick) -> {
                var rotation = particle.getEmitter().transform().rotation();
                buffer.put(rotation.x).put(rotation.y).put(rotation.z).put(rotation.w);
            }),
            // the same sum the renderers place the particle with: exact at any distance from the world origin
            Map.entry("addition_gpu_data.camera_relative_position", (particle, buffer, partialTick) -> {
                var position = particle.getFxPos(partialTick);
                var camera = currentCamera().getPosition();
                var emitter = particle.getEmitter();
                buffer.put((float) (position.x - (camera.x - emitter.fxOriginX())))
                        .put((float) (position.y - (camera.y - emitter.fxOriginY())))
                        .put((float) (position.z - (camera.z - emitter.fxOriginZ())));
            })
    );

    /** The camera a facing mode turns the particle towards: the pass's own, outside a pass the player's. */
    private static Camera currentCamera() {
        var pipeline = RenderPassPipeline.getCurrent();
        var camera = pipeline == null ? null : pipeline.getCamera();
        return camera != null ? camera : Minecraft.getInstance().gameRenderer.getMainCamera();
    }

    private final ParticleConfig config;
    @Persisted
    private final Set<String> additionalData = new HashSet<>();
    /** User custom-data streams; persisted manually by {@link AdditionalGPUDataSetting} via NBT. */
    private final List<CustomData> customData = new ArrayList<>();

    public ParticleAdditionalGPUDataSetting(ParticleConfig particleConfig) {
        super();
        this.config = particleConfig;
    }

    @Override
    public PhotonGpuChannels.Kind kind() {
        return config.renderer.getRenderMode() == ParticleRendererSetting.Mode.Model
                ? PhotonGpuChannels.Kind.TILE_MODEL
                : PhotonGpuChannels.Kind.TILE;
    }

    @Override
    protected Set<String> enabledChannelIds() {
        return additionalData;
    }

    @Override
    protected List<CustomData> customDataList() {
        return customData;
    }

    @Override
    protected boolean supportsCustomData() {
        return true;
    }

    @Override
    protected void uploadChannel(PhotonGpuChannels.Channel channel, IParticle particle, FloatBuffer target, float partialTicks) {
        var uploader = UPLOADERS.get(channel.id());
        if (uploader != null) {
            uploader.accept((TileParticle) particle, target, partialTicks);
        }
    }

    @Override
    public void uploadDataRecord(IParticle particle, FloatBuffer buffer, float partialTicks) {
        UV_FRAME.get().particle = null;
        super.uploadDataRecord(particle, buffer, partialTicks);
    }

    @Override
    public void uploadAttribs(IParticle particle, FloatBuffer buffer, float partialTicks) {
        UV_FRAME.get().particle = null;
        super.uploadAttribs(particle, buffer, partialTicks);
    }

    @Override
    protected AdditionalGPUDataSetting customDataOwner(IParticle particle) {
        return particle instanceof TileParticle tile ? tile.getConfig().additionalGPUDataSetting : this;
    }

    @Nullable
    @Override
    protected CustomData.ChannelResolver customResolver(IParticle particle, int streamIndex) {
        // route sampling through the particle's own emitter runtime, so per-instance value overrides
        // apply even when several emitters' particles are merged into one draw (values only; structure
        // stays from this shared config, so the layout/batching key is unchanged)
        if (particle instanceof TileParticle tileParticle) {
            var customData = tileParticle.getRuntime().customData;
            if (customData.hasOverride(streamIndex)) {
                return customData.resolverFor(streamIndex);
            }
        }
        return null;
    }

    @Override
    protected float customSampleT(IParticle particle, CustomData.TSource source, float partialTicks) {
        // tile has no LENGTH; SELF = the particle's lifetime t (the original behaviour)
        if (source == CustomData.TSource.EMITTER && particle instanceof TileParticle tileParticle) {
            return tileParticle.getEmitter().getT(partialTicks);
        }
        return particle.getT(partialTicks);
    }

    @Override
    protected void onChannelsChanged() {
        config.particleRenderType.clearInstance();
    }

    @Override
    protected void onConfiguratorUpdate() {
        super.onConfiguratorUpdate();
        config.particleRenderType.clearInstance();
    }

    @Override
    public void afterDeserialize() {
        super.afterDeserialize();
        config.particleRenderType.clearInstance();
    }
}
