package com.lowdragmc.photon.client.gameobject.emitter.data;

import com.lowdragmc.lowdraglib2.configurator.annotation.ConfigNumber;
import com.lowdragmc.lowdraglib2.configurator.annotation.Configurable;
import com.lowdragmc.lowdraglib2.configurator.ui.ArrayConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.Configurator;
import com.lowdragmc.lowdraglib2.configurator.ui.ConfiguratorGroup;
import com.lowdragmc.lowdraglib2.configurator.ui.NumberConfigurator;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.math.Range;
import com.lowdragmc.photon.client.gameobject.RuntimeValue;
import com.lowdragmc.photon.client.gameobject.emitter.data.model.MultiMeshModelSource;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.Constant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunctionConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.CurveConfig;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.RandomCurve;
import com.lowdragmc.photon.client.gameobject.particle.IParticle;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.FlexWrap;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector2i;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * @author KilaBash
 * @date 2023/5/31
 * @implNote UVAnimation
 */
public class UVAnimationSetting extends ToggleGroup {
    public enum Mode {
        Grid,
        Sprites,
    }

    public enum Animation {
        WholeSheet,
        SingleRow,
    }

    public enum RowMode {
        Random,
        Custom,
        MeshIndex,
    }

    public enum TimeMode {
        Lifetime,
        Speed,
        FPS,
    }

    public static final class SpriteRect {
        public float u0;
        public float v0;
        public float u1;
        public float v1;

        public SpriteRect() {
            this(0f, 0f, 1f, 1f);
        }

        public SpriteRect(float u0, float v0, float u1, float v1) {
            this.u0 = u0;
            this.v0 = v0;
            this.u1 = u1;
            this.v1 = v1;
        }

        public SpriteRect copy() {
            return new SpriteRect(u0, v0, u1, v1);
        }

        public CompoundTag toNBT() {
            var tag = new CompoundTag();
            tag.putFloat("u0", u0);
            tag.putFloat("v0", v0);
            tag.putFloat("u1", u1);
            tag.putFloat("v1", v1);
            return tag;
        }

        public static SpriteRect fromNBT(CompoundTag tag) {
            return new SpriteRect(
                    tag.getFloatOr("u0", 0f),
                    tag.getFloatOr("v0", 0f),
                    tag.getFloatOr("u1", 1f),
                    tag.getFloatOr("v1", 1f)
            );
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SpriteRect that)) return false;
            return Float.compare(u0, that.u0) == 0 && Float.compare(v0, that.v0) == 0
                    && Float.compare(u1, that.u1) == 0 && Float.compare(v1, that.v1) == 0;
        }

        @Override
        public int hashCode() {
            return Objects.hash(u0, v0, u1, v1);
        }
    }

    public record UVFrame(float u0, float v0, float u1, float v1,
                          float nextU0, float nextV0, float nextU1, float nextV1,
                          float blend) {
        public static final UVFrame IDENTITY = new UVFrame(0f, 0f, 1f, 1f, 0f, 0f, 1f, 1f, 0f);
    }

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.mode", tips = "photon.emitter.config.uvAnimation.mode")
    protected Mode mode = Mode.Grid;

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.tiles", tips = "photon.emitter.config.uvAnimation.tiles")
    @ConfigNumber(range = {1, Integer.MAX_VALUE}, type = ConfigNumber.Type.INTEGER)
    protected Vector2i tiles = new Vector2i(1, 1);

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.animation", tips = "photon.emitter.config.uvAnimation.animation")
    protected Animation animation = Animation.WholeSheet;

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.rowMode", tips = "photon.emitter.config.uvAnimation.rowMode")
    protected RowMode rowMode = RowMode.Random;

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.rowIndex", tips = "photon.emitter.config.uvAnimation.rowIndex")
    @ConfigNumber(range = {0, Integer.MAX_VALUE}, type = ConfigNumber.Type.INTEGER)
    protected int rowIndex = 0;

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.timeMode", tips = "photon.emitter.config.uvAnimation.timeMode")
    protected TimeMode timeMode = TimeMode.Lifetime;

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.frameOverTime", tips = "photon.emitter.config.uvAnimation.frameOverTime")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class, Curve.class, RandomCurve.class}, min = 0, curveConfig = @CurveConfig(bound = {0, 4}, xAxis = "lifetime", yAxis = "frame over time"))
    protected NumberFunction frameOverTime = NumberFunction.constant(0);

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.startFrame", tips = "photon.emitter.config.uvAnimation.startFrame")
    @NumberFunctionConfig(types = {Constant.class, RandomConstant.class}, min = 0)
    protected NumberFunction startFrame = NumberFunction.constant(0);

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.cycle", tips = "photon.emitter.config.uvAnimation.cycle")
    @ConfigNumber(range = {0, Integer.MAX_VALUE}, wheel = 1)
    protected float cycle = 1;

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.fps", tips = "photon.emitter.config.uvAnimation.fps")
    @ConfigNumber(range = {0, 1000}, wheel = 1)
    protected float fps = 20f;

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.speedRange", tips = "photon.emitter.config.uvAnimation.speedRange")
    @ConfigNumber(range = {0, 1000})
    protected Range speedRange = Range.of(0f, 1f);

    /** Stamped on every pre-V9 save: the sheet drove a billboard's UV0 and never touched a model. */
    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.legacyChannels", tips = "photon.emitter.config.uvAnimation.legacyChannels")
    protected boolean legacyChannels = false;

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.applyToUV0", tips = "photon.emitter.config.uvAnimation.applyToUV0")
    protected boolean applyToUV0 = true;

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.applyToUV1", tips = "photon.emitter.config.uvAnimation.applyToUV1")
    protected boolean applyToUV1 = true;

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.applyToUV2", tips = "photon.emitter.config.uvAnimation.applyToUV2")
    protected boolean applyToUV2 = true;

    @Setter
    @Getter
    @Configurable(name = "UVAnimationSetting.applyToUV3", tips = "photon.emitter.config.uvAnimation.applyToUV3")
    protected boolean applyToUV3 = true;

    @Getter
    protected final List<SpriteRect> sprites = new ArrayList<>();

    /** Bits 0..3 = UV0..UV3 the sheet frame remaps. A billboard has only UV0, so only bit 0 can be set for it. */
    public static int channelMask(boolean legacy, boolean uv0, boolean uv1, boolean uv2, boolean uv3, boolean model) {
        if (legacy) return model ? 0 : 1;
        if (!model) return uv0 ? 1 : 0;
        return (uv0 ? 1 : 0) | (uv1 ? 2 : 0) | (uv2 ? 4 : 0) | (uv3 ? 8 : 0);
    }

    public int uvChannelMask(boolean model) {
        return channelMask(legacyChannels, applyToUV0, applyToUV1, applyToUV2, applyToUV3, model);
    }

    /** Kept across a disabled save: a pre-V9 stamp on a switched-off module has to survive until a
     *  timeline track or an instance override switches the module back on. */
    @Override
    public boolean skipDisableSerialize() {
        return false;
    }

    public Vector4f getUVs(IParticle particle, float partialTicks) {
        var out = SCRATCH.get();
        evaluateFrameInto(particle, partialTicks, out);
        return new Vector4f(out[0], out[1], out[2], out[3]);
    }

    private static final ThreadLocal<float[]> SCRATCH = ThreadLocal.withInitial(() -> new float[9]);

    public UVFrame evaluateFrame(IParticle particle, float partialTicks) {
        return evaluate(mode, tiles, animation, rowMode, rowIndex, timeMode,
                frameOverTime, startFrame, cycle, fps, speedRange, sprites, particle, partialTicks);
    }

    public void evaluateFrameInto(IParticle particle, float partialTicks, float[] out9) {
        evaluateInto(mode, tiles, animation, rowMode, rowIndex, timeMode,
                frameOverTime, startFrame, cycle, fps, speedRange, sprites, particle, partialTicks, out9);
    }

    private static UVFrame evaluate(Mode mode, Vector2i tiles, Animation animation, RowMode rowMode, int rowIndex,
                                    TimeMode timeMode, NumberFunction frameOverTime, NumberFunction startFrame,
                                    float cycle, float fps, Range speedRange, List<SpriteRect> sprites,
                                    IParticle particle, float partialTicks) {
        float[] out = new float[9];
        evaluateInto(mode, tiles, animation, rowMode, rowIndex, timeMode,
                frameOverTime, startFrame, cycle, fps, speedRange, sprites, particle, partialTicks, out);
        return new UVFrame(out[0], out[1], out[2], out[3], out[4], out[5], out[6], out[7], out[8]);
    }

    private static void evaluateInto(Mode mode, Vector2i tiles, Animation animation, RowMode rowMode, int rowIndex,
                                     TimeMode timeMode, NumberFunction frameOverTime, NumberFunction startFrame,
                                     float cycle, float fps, Range speedRange, List<SpriteRect> sprites,
                                     IParticle particle, float partialTicks, float[] out9) {
        Mode resolvedMode = mode == null ? Mode.Grid : mode;
        TimeMode resolvedTimeMode = timeMode == null ? TimeMode.Lifetime : timeMode;
        float t = particle.getT(partialTicks);
        float start = startFrame.getFloat(t, () -> particle.getMemRandom("startFrame"));
        // Lifetime keeps the pre-V9 (int) truncation (it only differs below zero); the new modes floor
        boolean truncate = resolvedTimeMode == TimeMode.Lifetime;

        if (resolvedMode == Mode.Sprites) {
            int count = sprites.size();
            if (count <= 0) {
                writeIdentity(out9);
                return;
            }
            float currentFrame = computeFrame(resolvedTimeMode, start, cycle, fps, speedRange,
                    frameOverTime, count, particle, t, partialTicks);
            int baseIdx = truncate ? (int) currentFrame : (int) Math.floor(currentFrame);
            float blend = Math.clamp(currentFrame - baseIdx, 0f, 1f);
            int f0, f1;
            if (resolvedTimeMode == TimeMode.Speed) {
                f0 = Math.clamp(baseIdx, 0, count - 1);
                f1 = Math.min(f0 + 1, count - 1);
                if (f0 == f1) blend = 0f;
            } else {
                f0 = Math.floorMod(baseIdx, count);
                f1 = Math.floorMod(baseIdx + 1, count);
            }
            SpriteRect r0 = sprites.get(f0);
            SpriteRect r1 = sprites.get(f1);
            out9[0] = r0.u0;
            out9[1] = r0.v0;
            out9[2] = r0.u1;
            out9[3] = r0.v1;
            out9[4] = r1.u0;
            out9[5] = r1.v0;
            out9[6] = r1.u1;
            out9[7] = r1.v1;
            out9[8] = blend;
            return;
        }

        int tx = Math.max(1, tiles == null ? 1 : tiles.x());
        int ty = Math.max(1, tiles == null ? 1 : tiles.y());
        float cellU = 1f / tx;
        float cellV = 1f / ty;
        Animation resolvedAnim = animation == null ? Animation.WholeSheet : animation;
        int frameCount = resolvedAnim == Animation.WholeSheet ? tx * ty : tx;
        float currentFrame = computeFrame(resolvedTimeMode, start, cycle, fps, speedRange,
                frameOverTime, frameCount, particle, t, partialTicks);
        int baseIdx = truncate ? (int) currentFrame : (int) Math.floor(currentFrame);
        float blend = Math.clamp(currentFrame - baseIdx, 0f, 1f);

        if (resolvedAnim == Animation.WholeSheet) {
            int f0, f1;
            if (resolvedTimeMode == TimeMode.Speed) {
                f0 = Math.clamp(baseIdx, 0, frameCount - 1);
                f1 = Math.min(f0 + 1, frameCount - 1);
                if (f0 == f1) blend = 0f;
            } else {
                f0 = Math.floorMod(baseIdx, frameCount);
                f1 = Math.floorMod(baseIdx + 1, frameCount);
            }
            float u0 = (f0 % tx) * cellU;
            float v0 = (f0 / tx) * cellV;
            float nu0 = (f1 % tx) * cellU;
            float nv0 = (f1 / tx) * cellV;
            out9[0] = u0;
            out9[1] = v0;
            out9[2] = u0 + cellU;
            out9[3] = v0 + cellV;
            out9[4] = nu0;
            out9[5] = nv0;
            out9[6] = nu0 + cellU;
            out9[7] = nv0 + cellV;
            out9[8] = blend;
        } else {
            RowMode resolvedRowMode = rowMode == null ? RowMode.Random : rowMode;
            int row = switch (resolvedRowMode) {
                case Random -> Math.min(ty - 1, Math.max(0, (int) (particle.getMemRandom("randomRow") * ty)));
                case Custom -> Math.floorMod(rowIndex, ty);
                case MeshIndex -> particle instanceof TileParticle tile
                        ? Math.floorMod(MultiMeshModelSource.resolvedMeshIndex(
                                tile.getRuntime().renderer.getModelSource(), tile), ty)
                        : 0;
            };
            int c0, c1;
            if (resolvedTimeMode == TimeMode.Speed) {
                c0 = Math.clamp(baseIdx, 0, tx - 1);
                c1 = Math.min(c0 + 1, tx - 1);
                if (c0 == c1) blend = 0f;
            } else {
                c0 = Math.floorMod(baseIdx, tx);
                c1 = Math.floorMod(baseIdx + 1, tx);
            }
            float v0 = row * cellV;
            float u0 = c0 * cellU;
            float nu0 = c1 * cellU;
            out9[0] = u0;
            out9[1] = v0;
            out9[2] = u0 + cellU;
            out9[3] = v0 + cellV;
            out9[4] = nu0;
            out9[5] = v0;
            out9[6] = nu0 + cellU;
            out9[7] = v0 + cellV;
            out9[8] = blend;
        }
    }

    private static float computeFrame(TimeMode timeMode, float startFrame, float cycle, float fps, Range speedRange,
                                      NumberFunction frameOverTime, int frameCount,
                                      IParticle particle, float t, float partialTicks) {
        return switch (timeMode) {
            case Lifetime -> startFrame
                    + cycle * frameOverTime.getFloat(t, () -> particle.getMemRandom("frameOverTime"));
            case Speed -> {
                float speedBps = particle instanceof TileParticle tp ? tp.getRealVelocity().length() * 20f : 0f;
                float a = speedRange == null ? 0f : speedRange.getA().floatValue();
                float b = speedRange == null ? 1f : speedRange.getB().floatValue();
                float norm = b > a ? Math.clamp((speedBps - a) / (b - a), 0f, 1f) : (speedBps >= a ? 1f : 0f);
                yield startFrame + norm * Math.max(0, frameCount - 1);
            }
            case FPS -> {
                float ageSec = particle instanceof TileParticle tp
                        ? (tp.getAge() + partialTicks) / 20f
                        : t;
                yield startFrame + ageSec * Math.max(0f, fps);
            }
        };
    }

    private static void writeIdentity(float[] out9) {
        out9[0] = 0f;
        out9[1] = 0f;
        out9[2] = 1f;
        out9[3] = 1f;
        out9[4] = 0f;
        out9[5] = 0f;
        out9[6] = 1f;
        out9[7] = 1f;
        out9[8] = 0f;
    }

    @Override
    public Tag serializeAdditionalNBT(HolderLookup.@NotNull Provider provider) {
        if (sprites.isEmpty()) return super.serializeAdditionalNBT(provider);
        var tag = new CompoundTag();
        var list = new ListTag();
        for (var rect : sprites) {
            list.add(rect.toNBT());
        }
        tag.put("sprites", list);
        return tag;
    }

    /** Sprites are only written when there are any, so a read restoring none must not keep the current ones. */
    @Override
    public void beforeDeserialize() {
        sprites.clear();
    }

    @Override
    public void deserializeAdditionalNBT(Tag tag, HolderLookup.@NotNull Provider provider) {
        sprites.clear();
        if (!(tag instanceof CompoundTag compound)) return;
        var list = compound.getListOrEmpty("sprites");
        for (int i = 0; i < list.size(); i++) {
            sprites.add(SpriteRect.fromNBT(list.getCompoundOrEmpty(i)));
        }
    }

    @Override
    public void buildConfigurator(ConfiguratorGroup father) {
        super.buildConfigurator(father);

        var spritesGroup = new ArrayConfiguratorGroup<>("UVAnimationSetting.sprites", true,
                () -> sprites, this::buildSpriteConfigurator, true);
        spritesGroup.setTips("photon.emitter.config.uvAnimation.sprites");
        spritesGroup.setAddDefault(SpriteRect::new);
        spritesGroup.setOnUpdate(list -> {
            sprites.clear();
            sprites.addAll(list);
        });
        father.addConfigurator(spritesGroup);

        Configurator tilesCfg = findConfigurator(father, "tiles");
        Configurator animCfg = findConfigurator(father, "animation");
        Configurator rowModeCfg = findConfigurator(father, "rowMode");
        Configurator rowIndexCfg = findConfigurator(father, "rowIndex");
        Configurator frameOverTimeCfg = findConfigurator(father, "frameOverTime");
        Configurator cycleCfg = findConfigurator(father, "cycle");
        Configurator fpsCfg = findConfigurator(father, "fps");
        Configurator speedRangeCfg = findConfigurator(father, "speedRange");
        var channelCfgs = new ArrayList<Configurator>(4);
        for (var name : List.of("applyToUV0", "applyToUV1", "applyToUV2", "applyToUV3")) {
            var cfg = findConfigurator(father, name);
            if (cfg != null) channelCfgs.add(cfg);
        }

        Runnable syncVisibility = () -> {
            boolean grid = mode == Mode.Grid;
            boolean singleRow = grid && animation == Animation.SingleRow;
            if (tilesCfg != null) tilesCfg.setDisplay(grid);
            if (animCfg != null) animCfg.setDisplay(grid);
            if (rowModeCfg != null) rowModeCfg.setDisplay(singleRow);
            if (rowIndexCfg != null) rowIndexCfg.setDisplay(singleRow && rowMode == RowMode.Custom);
            spritesGroup.setDisplay(!grid);
            if (frameOverTimeCfg != null) frameOverTimeCfg.setDisplay(timeMode == TimeMode.Lifetime);
            if (cycleCfg != null) cycleCfg.setDisplay(timeMode == TimeMode.Lifetime);
            if (fpsCfg != null) fpsCfg.setDisplay(timeMode == TimeMode.FPS);
            if (speedRangeCfg != null) speedRangeCfg.setDisplay(timeMode == TimeMode.Speed);
            for (var cfg : channelCfgs) cfg.setDisplay(!legacyChannels);
        };
        syncVisibility.run();

        final Mode[] lastMode = {mode};
        final Animation[] lastAnim = {animation};
        final RowMode[] lastRowMode = {rowMode};
        final TimeMode[] lastTimeMode = {timeMode};
        final boolean[] lastLegacy = {legacyChannels};
        father.addEventListener(UIEvents.TICK, e -> {
            if (lastMode[0] != mode || lastAnim[0] != animation || lastRowMode[0] != rowMode
                    || lastTimeMode[0] != timeMode || lastLegacy[0] != legacyChannels) {
                lastLegacy[0] = legacyChannels;
                lastMode[0] = mode;
                lastAnim[0] = animation;
                lastRowMode[0] = rowMode;
                lastTimeMode[0] = timeMode;
                syncVisibility.run();
            }
        });
    }

    private Configurator buildSpriteConfigurator(Supplier<SpriteRect> getter, Consumer<SpriteRect> setter) {
        var rect = getter.get();
        var cfg = new Configurator("UVAnimationSetting.sprite");
        var u0 = makeRectField("u0", () -> rect.u0, v -> { rect.u0 = v; setter.accept(rect); }, 0f);
        var v0 = makeRectField("v0", () -> rect.v0, v -> { rect.v0 = v; setter.accept(rect); }, 0f);
        var u1 = makeRectField("u1", () -> rect.u1, v -> { rect.u1 = v; setter.accept(rect); }, 1f);
        var v1 = makeRectField("v1", () -> rect.v1, v -> { rect.v1 = v; setter.accept(rect); }, 1f);
        cfg.inlineContainer.addChildren(u0, v0, u1, v1).layout(layout -> {
            layout.gapAll(2);
            layout.flexDirection(FlexDirection.ROW);
            layout.wrap(FlexWrap.WRAP);
        });
        return cfg;
    }

    private static NumberConfigurator makeRectField(String name, Supplier<Float> getter, Consumer<Float> setter, float def) {
        var field = new NumberConfigurator(name, getter::get, v -> setter.accept(v.floatValue()), def, true);
        field.setRange(0f, 1f).setWheel(0.05f).setType(ConfigNumber.Type.FLOAT);
        field.layout(layout -> layout.flex(1).minWidth(28).height(14));
        return field;
    }

    private static Configurator findConfigurator(ConfiguratorGroup group, String fieldName) {
        for (var cfg : group.getConfigurators()) {
            var field = cfg.getSourceField();
            if (field != null && fieldName.equals(field.getName())) {
                return cfg;
            }
        }
        return null;
    }

    public Runtime createRuntime() {
        return new Runtime(this);
    }

    /** Per-emitter runtime layer for ParticleEmitter. The config keeps its own {@link #getUVs} for the
     *  Beam/Trail emitters (which have no runtime layer). */
    public static class Runtime {
        private final UVAnimationSetting config;
        public final RuntimeValue<Boolean> enable;
        public final RuntimeValue<Mode> mode;
        public final RuntimeValue<Vector2i> tiles;
        public final RuntimeValue<Animation> animation;
        public final RuntimeValue<RowMode> rowMode;
        public final RuntimeValue<Integer> rowIndex;
        public final RuntimeValue<TimeMode> timeMode;
        public final RuntimeValue<NumberFunction> frameOverTime;
        public final RuntimeValue<NumberFunction> startFrame;
        public final RuntimeValue<Float> cycle;
        public final RuntimeValue<Float> fps;
        public final RuntimeValue<Range> speedRange;
        public final RuntimeValue<Boolean> legacyChannels;
        public final RuntimeValue<Boolean> applyToUV0;
        public final RuntimeValue<Boolean> applyToUV1;
        public final RuntimeValue<Boolean> applyToUV2;
        public final RuntimeValue<Boolean> applyToUV3;

        public Runtime(UVAnimationSetting config) {
            this.config = config;
            this.enable = new RuntimeValue<>(config::isEnable);
            this.mode = new RuntimeValue<>(config::getMode);
            this.tiles = new RuntimeValue<>(config::getTiles);
            this.animation = new RuntimeValue<>(config::getAnimation);
            this.rowMode = new RuntimeValue<>(config::getRowMode);
            this.rowIndex = new RuntimeValue<>(config::getRowIndex);
            this.timeMode = new RuntimeValue<>(config::getTimeMode);
            this.frameOverTime = new RuntimeValue<>(config::getFrameOverTime);
            this.startFrame = new RuntimeValue<>(config::getStartFrame);
            this.cycle = new RuntimeValue<>(config::getCycle);
            this.fps = new RuntimeValue<>(config::getFps);
            this.speedRange = new RuntimeValue<>(config::getSpeedRange);
            this.legacyChannels = new RuntimeValue<>(config::isLegacyChannels);
            this.applyToUV0 = new RuntimeValue<>(config::isApplyToUV0);
            this.applyToUV1 = new RuntimeValue<>(config::isApplyToUV1);
            this.applyToUV2 = new RuntimeValue<>(config::isApplyToUV2);
            this.applyToUV3 = new RuntimeValue<>(config::isApplyToUV3);
        }

        public boolean isEnable() {
            return enable.get();
        }

        /** The UV channels the sheet drives, 0 when the module is off; see {@link UVAnimationSetting#channelMask}. */
        public int uvChannelMask(boolean model) {
            if (!isEnable()) return 0;
            return channelMask(legacyChannels.get(), applyToUV0.get(), applyToUV1.get(), applyToUV2.get(),
                    applyToUV3.get(), model);
        }

        public Vector4f getUVs(IParticle particle, float partialTicks) {
            return getUVs(particle, partialTicks, new Vector4f());
        }

        public Vector4f getUVs(IParticle particle, float partialTicks, Vector4f dest) {
            var out = SCRATCH.get();
            evaluateFrameInto(particle, partialTicks, out);
            return dest.set(out[0], out[1], out[2], out[3]);
        }

        public UVFrame evaluateFrame(IParticle particle, float partialTicks) {
            return evaluate(mode.get(), tiles.get(), animation.get(), rowMode.get(), rowIndex.get(),
                    timeMode.get(), frameOverTime.get(), startFrame.get(), cycle.get(),
                    fps.get(), speedRange.get(), config.sprites, particle, partialTicks);
        }

        public void evaluateFrameInto(IParticle particle, float partialTicks, float[] out9) {
            evaluateInto(mode.get(), tiles.get(), animation.get(), rowMode.get(), rowIndex.get(),
                    timeMode.get(), frameOverTime.get(), startFrame.get(), cycle.get(),
                    fps.get(), speedRange.get(), config.sprites, particle, partialTicks, out9);
        }

        public void clear() {
            enable.clear();
            mode.clear();
            tiles.clear();
            animation.clear();
            rowMode.clear();
            rowIndex.clear();
            timeMode.clear();
            frameOverTime.clear();
            startFrame.clear();
            cycle.clear();
            fps.clear();
            speedRange.clear();
            legacyChannels.clear();
            applyToUV0.clear();
            applyToUV1.clear();
            applyToUV2.clear();
            applyToUV3.clear();
        }
    }
}
