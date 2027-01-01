package com.lowdragmc.photon.client.gpu.gl;

import com.lowdragmc.lowdraglib2.client.window.OsWindowHints;
import com.lowdragmc.photon.Photon;
import com.lowdragmc.photon.client.ShaderBuild;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;

import static org.lwjgl.opengl.GL11C.glGetInteger;
import static org.lwjgl.opengl.GL41C.GL_NUM_PROGRAM_BINARY_FORMATS;

/**
 * Kernels being built beside the game. Drivers compile on threads of their own, but still hold up whoever hands a kernel
 * over, for a second with one they have never seen. So another thread does that, in a context that shares nothing with the
 * game's: with one that does, everything the game draws would wait for the compiler, too. What comes out of it goes over
 * as a binary, which takes the render thread a few milliseconds.
 */
final class GlBuilds {
    /** In nanoseconds a frame, once more than one is left. */
    private static final long SHARE = 6_000_000;
    /** In milliseconds, for what is being compiled when the game ends. */
    private static final long PATIENCE = 5_000;

    /** Null where there is no such context, or where programs cannot be had as binaries. */
    @Nullable
    private final Thread builder;
    private final LinkedBlockingQueue<GlComputePipeline> queue = new LinkedBlockingQueue<>();
    /** For the render thread to begin with. */
    private final ArrayDeque<GlComputePipeline> waiting = new ArrayDeque<>();
    /** Begun with, on whatever thread. */
    private final List<GlComputePipeline> compiling = new ArrayList<>();

    GlBuilds() {
        var caps = GL.getCapabilities();
        // while the driver is busy this would wait for it
        ShaderBuild.tellsWhenBuilt();
        long window = (caps.OpenGL41 || caps.GL_ARB_get_program_binary) && glGetInteger(GL_NUM_PROGRAM_BINARY_FORMATS) > 0 ? window() : 0;
        if (window == 0) {
            builder = null;
            return;
        }
        builder = new Thread(() -> work(window), "Photon kernels");
        builder.setDaemon(true);
        builder.setPriority(Thread.NORM_PRIORITY - 1);
        builder.start();
        NeoForge.EVENT_BUS.addListener(GameShuttingDownEvent.class, event -> stop());
    }

    /** One nobody ever sees, for its context. 0 when there is none to be had. */
    private static long window() {
        if (GLFW.glfwGetPlatform() == GLFW.GLFW_PLATFORM_NULL) return 0;
        // the game's own takes a refusal for a crash
        var before = GLFW.glfwSetErrorCallback(GLFWErrorCallback.create((error, description) ->
                Photon.LOGGER.warn("No context to build kernels in: {}", GLFWErrorCallback.getDescription(description))));
        try {
            OsWindowHints.applyChildWindowHints(false);
            return GLFW.glfwCreateWindow(1, 1, "Photon", 0, 0);
        } finally {
            var own = GLFW.glfwSetErrorCallback(before);
            if (own != null) own.free();
            GLFW.glfwDefaultWindowHints();
        }
    }

    void add(GlComputePipeline pipeline) {
        if (builder != null && builder.isAlive()) {
            queue.add(pipeline);
            compiling.add(pipeline);
        } else {
            waiting.add(pipeline);
        }
    }

    void poll() {
        long until = System.nanoTime() + SHARE;
        if (builder != null && !builder.isAlive() && !queue.isEmpty()) {
            compiling.removeAll(queue);
            queue.drainTo(waiting);
        }
        while (!waiting.isEmpty() && System.nanoTime() < until) {
            var next = waiting.remove();
            next.begin();
            compiling.add(next);
        }
        for (var each = compiling.iterator(); each.hasNext() && System.nanoTime() < until; ) {
            if (each.next().take()) each.remove();
        }
    }

    private void work(long window) {
        var underWay = new ArrayList<GlComputePipeline.Apart>();
        try {
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();
            boolean tells = ShaderBuild.tellsWhenBuilt(GL.getCapabilities());
            while (true) {
                var next = underWay.isEmpty() ? queue.take() : queue.poll(1, TimeUnit.MILLISECONDS);
                if (next != null && next.claim()) underWay.add(next.apart());
                if (queue.isEmpty()) underWay.removeIf(each -> each.advance(tells));
            }
        } catch (InterruptedException e) {
            // the game ends
        } catch (RuntimeException e) {
            Photon.LOGGER.error("Kernels are built on the render thread from now on", e);
        } finally {
            underWay.forEach(GlComputePipeline.Apart::abandon);
            GLFW.glfwMakeContextCurrent(0);
            GL.setCapabilities(null);
        }
    }

    /** No thread may have a context any more when the game closes its windows. */
    private void stop() {
        if (builder == null) return;
        builder.interrupt();
        try {
            builder.join(PATIENCE);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
