package com.lowdragmc.photon.client.fx;

import com.lowdragmc.lowdraglib2.Platform;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.fx.timeline.AnimationTrack;
import com.lowdragmc.photon.client.fx.timeline.PostProcessClip;
import com.lowdragmc.photon.client.fx.timeline.PostProcessTrack;
import com.lowdragmc.photon.client.fx.timeline.Timeline;
import com.lowdragmc.photon.client.gameobject.FXInstanceObject;
import com.lowdragmc.photon.client.fx.timeline.property.ConfigPropertyType;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gpu.GpuDevice;
import com.lowdragmc.photon.client.postfx.runtime.PostEffectStack;
import com.lowdragmc.photon.client.shadergraph.ShaderGraph;
import com.lowdragmc.photon.client.vfx.runtime.VFXProgram;
import com.lowdragmc.photon.client.vfx.runtime.VFXPrograms;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import javax.annotation.Nullable;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Runs the preloads behind {@link FXHelper#preload}, {@link FXHelper#preloadNow} and
 * {@link FXHelper#keepPreloaded}. Render-thread work is queued and drained at the start of each frame within a
 * time budget.
 */
@OnlyIn(Dist.CLIENT)
public final class FXPreloader {
    private static final long FRAME_BUDGET_NANOS = 4_000_000L;
    private static final Deque<Runnable> RENDER_JOBS = new ConcurrentLinkedDeque<>();
    /** Jobs that were not ready yet, for the next frame. */
    private static final List<Runnable> WAITING = new ArrayList<>();
    private static final Set<ResourceLocation> KEPT = ConcurrentHashMap.newKeySet();
    private static volatile boolean reloaded = false;

    private FXPreloader() {
    }

    static CompletableFuture<FX> preload(ResourceLocation fxLocation) {
        var batch = new Batch();
        batch.effects.add(fxLocation);
        var result = batch.load(fxLocation);
        batch.seal();
        return batch.done.thenCompose(ignored -> batch.stale()
                ? preload(fxLocation)
                : CompletableFuture.completedFuture(result.getNow(null)));
    }

    static CompletableFuture<Void> preload(Collection<ResourceLocation> fxLocations) {
        var batch = new Batch();
        fxLocations.forEach(batch::fx);
        batch.seal();
        return batch.done.thenCompose(ignored -> batch.stale()
                ? preload(fxLocations)
                : CompletableFuture.completedFuture(null));
    }

    /** Has something made ready beside the game, as a preload does for a whole effect. */
    public static void warm(Consumer<PreloadContext> preloading) {
        var batch = new Batch();
        preloading.accept(new EffectContext(batch, Map.of()));
        batch.seal();
    }

    @Nullable
    static FX preloadNow(ResourceLocation fxLocation) {
        RenderSystem.assertOnRenderThread();
        VFXProgram.setWaiting(true);
        try {
            var sink = new SyncSink();
            sink.effects.add(fxLocation);
            return sink.load(fxLocation);
        } finally {
            VFXProgram.setWaiting(false);
        }
    }

    static void keep(Collection<ResourceLocation> fxLocations) {
        var added = new ArrayList<ResourceLocation>();
        for (var fxLocation : fxLocations) {
            if (KEPT.add(fxLocation)) added.add(fxLocation);
        }
        if (reloaded && !added.isEmpty()) {
            preload(added);
        }
    }

    /** Called by Photon's reload listener right after the effect cache is cleared: re-warms the kept effects. */
    public static void onResourcesReloaded() {
        if (!reloaded) loadClasses();
        reloaded = true;
        if (KEPT.isEmpty()) return;
        var start = System.nanoTime();
        var sink = new SyncSink();
        VFXProgram.setWaiting(true);
        try {
            for (var fxLocation : List.copyOf(KEPT)) {
                sink.fx(fxLocation);
            }
        } finally {
            VFXProgram.setWaiting(false);
        }
        Photon.LOGGER.info("Preloaded {} effects in {} ms", sink.effects.size(), (System.nanoTime() - start) / 1_000_000);
    }

    /** Loads what every effect needs while the loading screen is up: over 100 ms, which the first effect would pay. */
    private static void loadClasses() {
        try {
            IFXObject.deserializeWrapper(new ParticleEmitter().serializeWrapper());
            new ShaderGraph().createCompiler().compile();
            if (GpuDevice.get() != null) VFXPrograms.warm();
        } catch (Throwable e) {
            Photon.LOGGER.warn("Failed to load the fx classes ahead", e);
        }
    }

    /**
     * Called by {@link FXHelper#invalidate}: every kept effect is walked again, not only the forgotten ones
     * among them, since a kept effect can spawn a forgotten one as a sub-emitter. What is still warm costs
     * the walk only.
     */
    static void onInvalidated() {
        if (reloaded && !KEPT.isEmpty()) {
            preload(List.copyOf(KEPT));
        }
    }

    /** Called at the start of every frame: runs queued render-thread work within the budget, at least one job. */
    public static void onFrameStart() {
        if (RENDER_JOBS.isEmpty() && WAITING.isEmpty() || Minecraft.getInstance().getOverlay() instanceof LoadingOverlay) return;
        RENDER_JOBS.addAll(WAITING);
        WAITING.clear();
        var deadline = System.nanoTime() + FRAME_BUDGET_NANOS;
        Runnable job;
        while ((job = RENDER_JOBS.poll()) != null) {
            job.run();
            if (System.nanoTime() >= deadline) break;
        }
    }

    /** How many render-thread jobs are still queued. */
    public static int pendingJobs() {
        return RENDER_JOBS.size() + WAITING.size();
    }

    private static void walk(FX fx, Sink sink) {
        var animated = new HashMap<UUID, Set<String>>();
        var timelines = new ArrayList<Timeline>();
        timelines.add(fx.getFxData().timeline());
        // an FX instance's own timeline drives what the instance placed
        for (var object : fx.getFxData().objects()) {
            if (object instanceof FXInstanceObject instance) timelines.add(instance.getTimeline());
        }
        for (var timeline : timelines) {
            for (var track : timeline.leafTracks(false)) {
                if (!track.mute() && track instanceof PostProcessTrack) {
                    for (var clip : track.clips()) if (clip instanceof PostProcessClip post) sink.render(() -> PostEffectStack.warm(post.effectPath()));
                }
                if (track.mute() || !(track instanceof AnimationTrack animation) || animation.targetId() == null) continue;
                for (var property : animation.properties()) {
                    if (property.type() instanceof ConfigPropertyType config) {
                        animated.computeIfAbsent(animation.targetId(), id -> new HashSet<>()).add(config.storeKey());
                    }
                }
            }
        }
        var context = new EffectContext(sink, animated);
        var byId = new HashMap<UUID, IFXObject>();
        fx.getFxData().objects().forEach(object -> byId.put(object.id(), object));
        for (var object : fx.getFxData().objects()) {
            // switched off for good: no timeline can bring it back
            if (!isEnabled(object, byId)) continue;
            try {
                object.preload(context);
            } catch (Throwable e) {
                Photon.LOGGER.warn("Failed to preload {} of fx {}", object.getName(), fx.getFxLocation(), e);
            }
        }
    }

    /** Whether {@code object} and every object it hangs under are switched on (the definition's transforms are not linked). */
    private static boolean isEnabled(IFXObject object, Map<UUID, IFXObject> byId) {
        var at = object;
        for (int depth = 0; at != null && depth <= byId.size(); depth++) {
            if (!at.isEnabled()) return false;
            at = byId.get(at.transform()._getInternalParentID());
        }
        return true;
    }

    private interface Sink {
        void texture(ResourceLocation location);

        void render(Runnable job);

        void render(BooleanSupplier ready, Runnable job);

        void work(Runnable job);

        void last(Runnable job);

        void fx(ResourceLocation fxLocation);
    }

    private record EffectContext(Sink sink, Map<UUID, Set<String>> animated) implements PreloadContext {
        @Override
        public void texture(ResourceLocation location) {
            sink.texture(location);
        }

        @Override
        public void onRenderThread(Runnable job) {
            sink.render(job);
        }

        @Override
        public void whenReady(BooleanSupplier ready, Runnable job) {
            sink.render(ready, job);
        }

        @Override
        public void offThread(Runnable job) {
            sink.work(job);
        }

        @Override
        public void afterwards(Runnable job) {
            sink.last(job);
        }

        @Override
        public void fx(ResourceLocation fxLocation) {
            sink.fx(fxLocation);
        }

        @Override
        public boolean isAnimated(IFXObject object, String path) {
            var paths = animated.get(object.id());
            return paths != null && paths.contains(path);
        }
    }

    private static final class SyncSink implements Sink {
        private final Set<ResourceLocation> effects = new HashSet<>();

        @Override
        public void texture(ResourceLocation location) {
            render(() -> Minecraft.getInstance().getTextureManager().getTexture(location));
        }

        @Override
        public void render(Runnable job) {
            try {
                job.run();
            } catch (Throwable e) {
                Photon.LOGGER.warn("Failed to preload an fx resource", e);
            }
        }

        @Override
        public void render(BooleanSupplier ready, Runnable job) {
            render(job);
        }

        @Override
        public void work(Runnable job) {
            render(job);
        }

        @Override
        public void last(Runnable job) {
            render(job);
        }

        @Override
        public void fx(ResourceLocation fxLocation) {
            if (effects.add(fxLocation)) {
                load(fxLocation);
            }
        }

        @Nullable
        private FX load(ResourceLocation fxLocation) {
            var fx = FXHelper.getFX(fxLocation);
            if (fx != null) walk(fx, this);
            return fx;
        }
    }

    private static final class Batch implements Sink {
        private final int generation = FXHelper.generation();
        private final Set<ResourceLocation> effects = ConcurrentHashMap.newKeySet();
        private final Set<ResourceLocation> textures = new HashSet<>();
        // held by the caller until seal(), so the batch cannot complete while it is still being filled
        private final AtomicInteger pending = new AtomicInteger(1);
        private final CompletableFuture<Void> done = new CompletableFuture<>();

        private void seal() {
            RENDER_JOBS.add(this::release);
        }

        private boolean stale() {
            return generation != FXHelper.generation();
        }

        private void release() {
            if (pending.decrementAndGet() == 0) {
                done.complete(null);
            }
        }

        @Override
        public void render(Runnable job) {
            render(() -> true, job);
        }

        @Override
        public void render(BooleanSupplier ready, Runnable job) {
            pending.incrementAndGet();
            RENDER_JOBS.add(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (!stale() && !ready.getAsBoolean()) {
                            WAITING.add(this);
                            return;
                        }
                        if (!stale()) job.run();
                    } catch (Throwable e) {
                        Photon.LOGGER.warn("Failed to preload an fx resource", e);
                    }
                    release();
                }
            });
        }

        @Override
        public void work(Runnable job) {
            pending.incrementAndGet();
            background(() -> {
                try {
                    if (!stale()) job.run();
                } catch (Throwable e) {
                    Photon.LOGGER.warn("Failed to preload an fx resource", e);
                }
                return null;
            }).whenComplete((ignored, error) -> RENDER_JOBS.add(this::release));
        }

        @Override
        public void last(Runnable job) {
            done.thenRun(job).exceptionally(error -> {
                Photon.LOGGER.warn("Failed to preload an fx resource", error);
                return null;
            });
        }

        /** {@code task} on the background executor, or a failed future once that is shutting down: either way the
         *  batch hears back and can finish. */
        private static <T> CompletableFuture<T> background(Supplier<T> task) {
            try {
                return CompletableFuture.supplyAsync(task, Util.backgroundExecutor());
            } catch (RejectedExecutionException e) {
                return CompletableFuture.failedFuture(e);
            }
        }

        @Override
        public void fx(ResourceLocation fxLocation) {
            if (effects.add(fxLocation)) {
                load(fxLocation);
            }
        }

        private CompletableFuture<FX> load(ResourceLocation fxLocation) {
            var result = new CompletableFuture<FX>();
            pending.incrementAndGet();
            var cached = FXHelper.getCachedFX(fxLocation);
            var read = cached != null
                    ? CompletableFuture.<CompoundTag>completedFuture(null)
                    : background(() -> {
                        var tag = FXHelper.readTag(fxLocation);
                        // the sources its FX instances place too, so placing them reads no file on the render thread
                        if (tag != null) FXInstances.prefetchSources(tag);
                        return tag;
                    });
            read.whenComplete((tag, error) -> {
                if (error != null) Photon.LOGGER.warn("Failed to read fx {} to preload", fxLocation, error);
                RENDER_JOBS.add(tag == null ? () -> loaded(cached, result) : new Loading(fxLocation, tag, result));
            });
            return result;
        }

        private void loaded(@Nullable FX fx, CompletableFuture<FX> result) {
            if (stale()) fx = null;
            try {
                if (fx != null) walk(fx, this);
            } catch (Throwable e) {
                Photon.LOGGER.warn("Failed to preload fx {}", fx.getFxLocation(), e);
            } finally {
                result.complete(fx);
                release();
            }
        }

        /** Reads an effect, an object per job: one with many takes far longer than a frame has. */
        private final class Loading implements Runnable {
            private final CompoundTag tag;
            private final CompletableFuture<FX> result;
            private final FX fx = new FX();
            @Nullable
            private FXData.Reader reader;

            private Loading(ResourceLocation fxLocation, CompoundTag tag, CompletableFuture<FX> result) {
                this.tag = tag;
                this.result = result;
                fx.setFxLocation(fxLocation);
            }

            @Override
            public void run() {
                // played, and so loaded, while this was queued
                var published = FXHelper.getCachedFX(fx.getFxLocation());
                try {
                    if (published == null && !stale()) {
                        if (reader == null) reader = fx.reader(Platform.getFrozenRegistry(), tag);
                        if (reader.next()) {
                            RENDER_JOBS.addFirst(this);
                            return;
                        }
                        published = FXHelper.publish(fx);
                    }
                } catch (Throwable e) {
                    Photon.LOGGER.warn("Failed to load fx {}", fx.getFxLocation(), e);
                }
                loaded(published, result);
            }
        }

        @Override
        public void texture(ResourceLocation location) {
            var textureManager = Minecraft.getInstance().getTextureManager();
            if (textureManager.getTexture(location, null) != null || !textures.add(location)) return;
            pending.incrementAndGet();
            var resources = Minecraft.getInstance().getResourceManager();
            background(() -> new DecodedTexture(location, resources))
                    .whenComplete((texture, error) -> RENDER_JOBS.add(() -> {
                        try {
                            if (texture == null) return;
                            if (stale() || textureManager.getTexture(location, null) != null) {
                                texture.discard();
                            } else {
                                textureManager.register(location, texture);
                            }
                        } catch (Throwable e) {
                            Photon.LOGGER.warn("Failed to preload texture {}", location, e);
                        } finally {
                            release();
                        }
                    }));
        }
    }

    /** Registered only once uploaded: vanilla's PreloadedTexture sits in the map half-loaded and binds black meanwhile. */
    private static final class DecodedTexture extends SimpleTexture {
        @Nullable
        private TextureImage image;

        private DecodedTexture(ResourceLocation location, ResourceManager resources) {
            super(location);
            this.image = TextureImage.load(resources, location);
        }

        @Override
        protected TextureImage getTextureImage(ResourceManager resourceManager) {
            var decoded = image;
            image = null;
            return decoded != null ? decoded : super.getTextureImage(resourceManager);
        }

        private void discard() {
            if (image != null) {
                image.close();
                image = null;
            }
        }
    }
}
