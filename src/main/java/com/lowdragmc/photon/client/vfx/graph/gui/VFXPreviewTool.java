package com.lowdragmc.photon.client.vfx.graph.gui;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.Style;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scene;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.nodegraphtookit.gui.IGraphTool;
import com.lowdragmc.lowdraglib2.utils.virtuallevel.TrackedDummyWorld;
import com.lowdragmc.photon.client.FXSceneOptions;
import com.lowdragmc.photon.client.PhotonParticleManager;
import com.lowdragmc.photon.client.collision.CollisionWorld;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.ScreenEffects;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXConfig;
import com.lowdragmc.photon.client.gameobject.emitter.vfx.VFXEmitter;
import com.lowdragmc.photon.client.light.DynamicLightManager;
import com.lowdragmc.photon.client.vfx.compiler.CompiledVFX;
import com.lowdragmc.photon.client.vfx.graph.PreviewSettings;
import com.lowdragmc.photon.client.vfx.graph.gui.handle.HandleStage;
import com.lowdragmc.photon.client.vfx.graph.gui.handle.Handles;
import com.lowdragmc.photon.client.vfx.runtime.HiddenEntities;
import com.lowdragmc.photon.client.vfx.runtime.VFXInstance;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.lowdragmc.photon.gui.editor.FXProjectEffectExecutor;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.apache.commons.lang3.EnumUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Plays the graph as it is being edited, on a small platform of its own, over and over. */
public class VFXPreviewTool extends UIElement implements IGraphTool {
    private static final int RANGE = 8, ROOM = 5;
    /** Ticks someone waits without wondering why. */
    private static final int NOTICED = 4;
    /** Ticks between the end of an effect and its next start. */
    private static final int PAUSE = 20;
    /** Ticks a frame goes through at most on the way to another moment: the picture is to come along. */
    private static final int REPLAYED = 100;
    /** What fell off the floor falls for ever: nobody wants to look after it. */
    private static final AABB STAGE = new AABB(-RANGE - 4, 0, -RANGE - 4, RANGE + 5, 16, RANGE + 5);
    private static final Vector3f CENTER = new Vector3f(0.5f, 1.5f, 0.5f);

    /** What the effect does meanwhile, for what comes of being moved. */
    enum Motion {
        STILL, CIRCLE, TO_AND_FRO, TURNING;

        /** Where it is after so many seconds. */
        private Vector3f apply(IFXObject object, float seconds) {
            var at = new Vector3f(CENTER);
            float angle = seconds * Mth.TWO_PI / 3;
            if (this == CIRCLE) at.add(1.5f * Mth.sin(angle), 0, 1.5f * Mth.cos(angle));
            if (this == TO_AND_FRO) at.add(2 * Mth.sin(angle), 0, 0);
            object.updatePos(at);
            object.updateRotation(new Quaternionf().rotationY(this == TURNING || this == CIRCLE ? angle : 0));
            return at;
        }
    }

    private final TrackedDummyWorld level = new TrackedDummyWorld();
    private final PhotonParticleManager particles = new PhotonParticleManager(FXSceneOptions.DEFAULT) {
        @Override
        public void tickInternal() {
            age += rate;
            if (runtime != null) motion.apply(runtime.root, age / 20);
            super.tickInternal();
        }
    };
    private final PreviewCreatures creatures = new PreviewCreatures(level);
    private final FXProjectEffectExecutor executor = new FXProjectEffectExecutor(level) {
        @Override
        @Nullable
        public Entity owner() {
            return creatures.owner();
        }
    };
    private final List<BlockPos> blocks = new ArrayList<>(), walls = new ArrayList<>();
    @Getter
    private final PreviewPicture picture = new PreviewPicture();
    @Getter
    private final HandleStage stage = new HandleStage(this::object, picture::drawn);
    private final Scene scene = stage.scene;
    @Getter
    private final PreviewCamera camera = new PreviewCamera(scene);
    private final Label count = new Label();
    @Getter
    private final PreviewBar bar = new PreviewBar(this);
    private VFXConfig config = new VFXConfig();
    @Getter
    @Nullable
    private VFXPrograms.Entry shown;
    /** Ticks what is shown is not the latest any more. */
    private int behind;
    @Nullable
    private FXRuntime runtime;
    /** Ticks since it began, and how many of them one tick of the game is. */
    private float age, rate = 1;
    private int over;
    /** The second it ended at the last time; zero while it is not known to end. */
    @Getter
    private float end;
    /** The second it is on its way to; not a number while it plays or stands. */
    private float sought = Float.NaN;

    @Getter
    private boolean paused;
    @Getter
    private float speed = 1;
    /** Seconds after which it starts over; zero for when it ends. */
    @Getter
    private float repeat;
    @Getter
    private Motion motion = Motion.STILL;
    @Getter
    private boolean floor = true;
    @Getter
    private boolean bright;
    /** Almost no light but that of the effect. */
    @Getter
    private boolean night;
    /** Walls and a ceiling one sees through, with a door. */
    @Getter
    private boolean room;
    /** Whether what is selected in the graph can be dragged here. */
    @Getter
    @Setter
    private boolean handling = true;
    /** Whether a change of the graph has it start over while it plays. */
    @Getter
    @Setter
    private boolean startingOver = true;
    /** Whether it is measured what each emitter costs. */
    @Getter
    @Setter
    private boolean measuring = true;

    /** An emitter that plays what is shown rather than a graph of the library. */
    private final class Subject extends VFXEmitter {
        private Subject(VFXConfig config) {
            super(config);
        }

        @Override
        @Nullable
        protected VFXPrograms.Entry program() {
            return shown;
        }

        @Override
        protected boolean isOfScene() {
            return false;
        }

        @Override
        public VFXEmitter shallowCopy() {
            return new Subject(config);
        }

        @Override
        public void updateFrame(float partialTicks) {
            if (runtime != null) {
                float seconds = Math.max(0, age - (1 - partialTicks) * rate) / 20;
                creatures.move(seconds);
                creatures.follow(motion.apply(runtime.root, seconds), motion == Motion.CIRCLE || motion == Motion.TO_AND_FRO);
            }
            super.updateFrame(partialTicks);
        }
    }

    public VFXPreviewTool() {
        addClass("__vfx-preview-tool__");
        Style.defaultPipeline(getLayout(), layout -> layout.widthPercent(100).heightPercent(100));
        Style.defaultPipeline(getStyle(), style -> style.backgroundTexture(IGuiTexture.EMPTY));
        level.setParticleManager(particles);
        particles.setLevel(level);
        for (int x = -RANGE; x <= RANGE; x++) {
            for (int z = -RANGE; z <= RANGE; z++) blocks.add(new BlockPos(x, 0, z));
        }
        for (var pos : BlockPos.betweenClosed(-ROOM, 1, -ROOM, ROOM, ROOM, ROOM)) {
            boolean wall = Math.max(Math.abs(pos.getX()), Math.abs(pos.getZ())) == ROOM || pos.getY() == ROOM;
            boolean door = pos.getZ() == ROOM && Math.abs(pos.getX()) <= 1 && pos.getY() <= 3;
            if (wall && !door) walls.add(pos.immutable());
        }
        scene.createScene(level).setTickWorld(true).useCacheBuffer();
        scene.setRenderSelect(false);
        scene.setBeforeWorldRender(shown -> ScreenEffects.turnScene(level));
        if (scene.getRenderer() != null) scene.getRenderer().setSceneEntityRenderHook(HiddenEntities.IN_SCENES);
        build();
        Style.defaultPipeline(stage.getLayout(), layout -> layout.widthPercent(100).flex(1).minHeight(0));
        count.setText("photon.vfx.preview.nothing");
        Style.defaultPipeline(count.getLayout(), layout -> layout.positionType(TaffyPosition.ABSOLUTE).left(2).top(2).height(12));
        setPaused(false);
        addChildren(stage, bar, count);
    }

    private void build() {
        for (var pos : blocks) {
            level.setBlockAndUpdate(pos, (!floor ? Blocks.AIR : (pos.getX() + pos.getZ() & 1) == 0 ? Blocks.GRAY_CONCRETE : Blocks.CYAN_TERRACOTTA).defaultBlockState());
        }
        for (var pos : walls) {
            int edges = (Math.abs(pos.getX()) == ROOM ? 1 : 0) + (Math.abs(pos.getZ()) == ROOM ? 1 : 0) + (pos.getY() == ROOM ? 1 : 0);
            level.setBlockAndUpdate(pos, (!room ? Blocks.AIR : edges > 1 ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.BARRIER).defaultBlockState());
        }
        level.setBrightness(night ? 6 : 15);
        scene.setRenderedCore(Stream.concat(blocks.stream(), walls.stream()).toList(), null, false);
        DynamicLightManager.blocksReplaced(level);
        CollisionWorld.blocksReplaced(level);
    }

    private Matrix4f object() {
        return runtime == null ? new Matrix4f().translation(CENTER) : new Matrix4f(runtime.root.transform().localToWorldMatrix());
    }

    void showHandles(Handles handles) {
        stage.show(handling ? handles : Handles.NONE);
    }

    @Override
    public Component getTitle() {
        return Component.translatable("photon.vfx.preview");
    }

    // ---- what plays --------------------------------------------------------------------------

    public void show(@Nullable VFXPrograms.Entry entry, VFXConfig config) {
        if (shown == null || entry == null || shown.graph() != entry.graph()) camera.renew();
        shown = entry;
        this.config = config;
        playAnew(!paused && startingOver ? 0 : seconds());
    }

    /** Goes on with the values of {@code compiled} when nothing else is new about it. */
    boolean tune(CompiledVFX compiled) {
        if (shown == null || !shown.program().tune(compiled)) return false;
        if (paused && Float.isNaN(sought) && age > 0 && age <= REPLAYED) playAnew(seconds());
        return true;
    }

    /** What new values make of the beginning, unless it begins all the time. */
    void showTuned() {
        var instance = instance();
        if (paused && age > REPLAYED) playAnew(seconds());
        if (!paused && startingOver && (instance == null || !instance.isEndless())) playAnew(0);
    }

    /** Whether there is something newer than what plays, on its way. */
    void setBuilding(boolean building) {
        behind = building ? behind + 1 : 0;
    }

    public void play() {
        playAnew(0);
    }

    /** From the start, and at once on to {@code seconds} after it. */
    private void playAnew(float seconds) {
        picture.startsOver();
        stop();
        if (shown == null) return;
        over = 0;
        var fx = new FX();
        fx.getFxData().objects().add(new Subject(config));
        executor.reset();
        runtime = fx.createRuntime();
        motion.apply(runtime.root, 0);
        runtime.setRate(rate);
        runtime.emit(executor);
        if (seconds > 0) seek(seconds);
    }

    private void stop() {
        if (runtime != null) runtime.destroy(true);
        runtime = null;
        age = 0;
        setSought(Float.NaN);
        if (shown == null) count.setText("photon.vfx.preview.nothing");
        particles.clear();
    }

    @Nullable
    public VFXEmitter emitter() {
        if (runtime == null) return null;
        for (var object : runtime.objects.values()) {
            if (object instanceof VFXEmitter emitter) return emitter;
        }
        return null;
    }

    @Nullable
    public VFXInstance instance() {
        var emitter = emitter();
        return emitter == null ? null : emitter.instance();
    }

    // ---- time --------------------------------------------------------------------------------

    /** How far into the effect it is. */
    public float seconds() {
        return Float.isNaN(sought) ? age / 20 : sought;
    }

    /**
     * Shows it as it is {@code seconds} after its start, to the tick. What comes before is gone through again when that
     * is over already.
     */
    public void seek(float seconds) {
        seconds = Math.round(seconds * 20) / 20f;
        if (runtime == null || seconds * 20 < age) playAnew(0);
        if (runtime != null) setSought(seconds);
    }

    private void setSought(float seconds) {
        sought = seconds;
        settle();
    }

    /** It waits where it is while someone holds on to the time. */
    private void settle() {
        if (paused || !Float.isNaN(sought) || bar.getSlider().isDragging()) particles.pause();
        else particles.play();
    }

    private void approach() {
        if (Float.isNaN(sought)) return;
        PhotonParticleManager.setFastSimulation(true);
        try {
            for (int i = 0; i < REPLAYED && runtime != null && sought * 20 - age > 1e-3; i++) {
                rate = Math.min(1, sought * 20 - age);
                runtime.setRate(rate);
                particles.tickInternal();
            }
        } finally {
            PhotonParticleManager.setFastSimulation(false);
            setRate(speed);
        }
        if (sought * 20 - age <= 1e-3) setSought(Float.NaN);
    }

    private void setRate(float rate) {
        this.rate = rate;
        if (runtime != null) runtime.setRate(rate);
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
        settle();
        bar.refresh();
    }

    /** One tick on, and then it stands still again. */
    public void step() {
        setPaused(true);
        setRate(1);
        particles.tickInternal();
        setRate(speed);
    }

    public void setSpeed(float speed) {
        this.speed = speed;
        setRate(speed);
    }

    public void setRepeat(float seconds) {
        repeat = seconds;
    }

    // ---- around it ---------------------------------------------------------------------------

    public void setMotion(Motion motion) {
        this.motion = motion;
        playAnew(paused ? seconds() : 0);
    }

    public void setFloor(boolean floor) {
        this.floor = floor;
        build();
    }

    public void setNight(boolean night) {
        this.night = night;
        build();
    }

    public void setRoom(boolean room) {
        this.room = room;
        build();
    }

    public void setBright(boolean bright) {
        this.bright = bright;
        Style.importantPipeline(scene.getStyle(), style -> style.backgroundTexture(bright ? new ColorRectTexture(0xFFB8C4D4) : IGuiTexture.EMPTY));
    }

    // ---- kept with the graph -----------------------------------------------------------------

    /** Only what someone chose. */
    public CompoundTag save() {
        var tag = new CompoundTag();
        camera.save(tag);
        if (motion != Motion.STILL) tag.putString(PreviewSettings.MOTION, motion.name());
        if (creatures.who() != PreviewCreatures.Who.NOBODY) tag.putString(PreviewSettings.CREATURES, creatures.who().name());
        if (creatures.isWalking()) tag.putBoolean(PreviewSettings.WALKING, true);
        if (creatures.getKind() != PreviewCreatures.OWNERS.getFirst()) tag.putString(PreviewSettings.OWNER, EntityType.getKey(creatures.getKind()).toString());
        if (!floor) tag.putBoolean(PreviewSettings.FLOOR, false);
        if (night) tag.putBoolean(PreviewSettings.NIGHT, true);
        if (room) tag.putBoolean(PreviewSettings.ROOM, true);
        if (bright) tag.putBoolean(PreviewSettings.BRIGHT, true);
        if (repeat > 0) tag.putFloat(PreviewSettings.REPEAT, repeat);
        if (picture.isKept()) tag.putBoolean(PreviewSettings.PICTURE, true);
        return tag;
    }

    public void load(CompoundTag tag, @Nullable byte[] png) {
        camera.load(tag);
        picture.load(png, tag.getBoolean(PreviewSettings.PICTURE));
        motion = EnumUtils.getEnum(Motion.class, tag.getString(PreviewSettings.MOTION), Motion.STILL);
        var owner = tag.getString(PreviewSettings.OWNER);
        creatures.setWalking(tag.getBoolean(PreviewSettings.WALKING));
        creatures.invite(EnumUtils.getEnum(PreviewCreatures.Who.class, tag.getString(PreviewSettings.CREATURES), PreviewCreatures.Who.NOBODY),
                PreviewCreatures.OWNERS.stream().filter(kind -> EntityType.getKey(kind).toString().equals(owner)).findFirst().orElse(PreviewCreatures.OWNERS.getFirst()));
        repeat = tag.getFloat(PreviewSettings.REPEAT);
        boolean floor = !tag.contains(PreviewSettings.FLOOR) || tag.getBoolean(PreviewSettings.FLOOR);
        boolean night = tag.getBoolean(PreviewSettings.NIGHT), room = tag.getBoolean(PreviewSettings.ROOM);
        if (floor != this.floor || night != this.night || room != this.room) {
            this.floor = floor;
            this.night = night;
            this.room = room;
            build();
        }
        setBright(tag.getBoolean(PreviewSettings.BRIGHT));
    }

    PreviewCreatures.Who getCreatures() {
        return creatures.who();
    }

    void setCreatures(PreviewCreatures.Who who) {
        creatures.invite(who, creatures.getKind());
        playAnew(paused ? seconds() : 0);
    }

    EntityType<? extends Mob> getOwnerKind() {
        return creatures.getKind();
    }

    void setOwnerKind(EntityType<? extends Mob> kind) {
        creatures.invite(PreviewCreatures.Who.OWNER, kind);
        playAnew(paused ? seconds() : 0);
    }

    boolean isWalking() {
        return creatures.isWalking();
    }

    void setWalking(boolean walking) {
        creatures.setWalking(walking);
        if (creatures.who() == PreviewCreatures.Who.NOBODY) setCreatures(PreviewCreatures.Who.AROUND);
    }

    public void useAnotherSeed() {
        executor.setSeed(ThreadLocalRandom.current().nextLong());
        playAnew(paused ? seconds() : 0);
    }

    /** What the graph waits for, which nobody else sends here. */
    List<String> events() {
        return shown == null ? List.of() : shown.program().compiled().inputEvents().stream().map(CompiledVFX.InputEvent::name).distinct().toList();
    }

    public void send(String event) {
        var emitter = emitter();
        if (emitter != null) emitter.send(event, 1);
    }

    @Override
    public void drawContents(@NotNull GUIContext context) {
        approach();
        super.drawContents(context);
    }

    @Override
    public void screenTick() {
        super.screenTick();
        settle();
        if (behind > NOTICED && runtime == null) count.setText("photon.vfx.preview.building");
        if (runtime == null) return;
        if (runtime.isAlive() ? age / 20 > end : over == 0) end = runtime.isAlive() ? 0 : age / 20;
        boolean ended = repeat > 0 ? age / 20 >= repeat : !runtime.isAlive() && ++over > PAUSE;
        if (ended && particles.isPlaying()) play();
        var instance = instance();
        if (instance == null) return;
        var box = camera.isAutomatic() && particles.isPlaying() ? emitter().measure() : null;
        if (box != null) camera.follow(floor ? box.intersect(STAGE) : box);
        instance.setMeasured(measuring);
        picture.tick(instance.alive());
        var text = Component.translatable("photon.vfx.preview.particles", instance.alive());
        double millis = instance.systems().stream().mapToDouble(system -> Math.max(cost(system), 0)).sum();
        if (millis > 0) text.append(" · ").append(milliseconds(millis));
        count.setText(behind > NOTICED ? text.append(" · ").append(Component.translatable("photon.vfx.preview.building")) : text);
    }

    /** What plays of the emitter with the Initialize {@code id}, null while there is nothing. */
    @Nullable
    VFXInstance.SystemState system(UUID id) {
        var instance = instance();
        if (instance == null) return null;
        return instance.systems().stream().filter(system -> system.program().system().id().equals(id)).findFirst().orElse(null);
    }

    /** Milliseconds a frame, below zero as long as nothing is known. */
    static double cost(VFXInstance.SystemState system) {
        var meter = system.meter();
        if (meter == null || meter.simulation() < 0 && meter.drawing() < 0) return -1;
        return Math.max(meter.simulation(), 0) + Math.max(meter.drawing(), 0);
    }

    static Component milliseconds(double millis) {
        return Component.literal(String.format(Locale.ROOT, millis < 10 ? "%.2f ms" : "%.1f ms", millis));
    }

    @Override
    protected void onRemoved() {
        super.onRemoved();
        stop();
    }

    @Override
    protected void onAdded() {
        super.onAdded();
        if (shown != null && runtime == null) play();
    }
}
