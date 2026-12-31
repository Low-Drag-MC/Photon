package com.lowdragmc.photon.uitest;

import com.lowdragmc.photon.client.vfx.graph.VFXGraph;
import com.lowdragmc.photon.gui.editor.resource.VFXGraphResource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.PinkPetalsBlock;

/** The graph that {@link VfxBuildRecording} makes, kept for the recordings after it, and where it is shown in the world. */
final class VfxGalaxy {
    private VfxGalaxy() {
    }

    private static Path file(String name) {
        return Path.of(System.getProperty("photon.film.graphs", "film-graphs")).resolve(name + "-" + Minecraft.getInstance().getLanguageManager().getSelected() + ".nbt");
    }

    static void keep(String name, VFXGraph graph) {
        try {
            Files.createDirectories(file(name).getParent());
            NbtIo.writeCompressed(VFXGraphResource.INSTANCE.serializeGraphResource(graph), file(name));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static VFXGraph load(String name) {
        try {
            return VFXGraphResource.INSTANCE.deserializeGraphResource(NbtIo.readCompressed(file(name), NbtAccounter.unlimitedHeap()), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void pool(ServerLevel level) {
        var o = VfxTargetsScenario.ORIGIN.get();
        var random = new Random(11);
        for (int x = -34; x <= 34; x++) for (int z = -34; z <= 34; z++) {
            double far = Math.hypot(x, z) + Math.sin(Math.atan2(z, x) * 3 + 1) * 0.7;
            if (far > 34) continue;
            boolean pier = Math.abs(x) <= 1 && z >= 6 && z <= 14;
            var under = far < 10 ? Blocks.DEEPSLATE_TILES : Blocks.DIRT;
            VfxTargetsScenario.set(level, o.offset(x, -4, z), Blocks.STONE.defaultBlockState());
            for (int y = -3; y <= -2; y++) VfxTargetsScenario.set(level, o.offset(x, y, z), (far < 10 && y > -3 ? Blocks.WATER : under).defaultBlockState());
            var top = far < 10 ? Blocks.WATER : far < 11.4 ? (random.nextInt(3) == 0 ? Blocks.MOSSY_COBBLESTONE : Blocks.MOSS_BLOCK) : Blocks.GRASS_BLOCK;
            VfxTargetsScenario.set(level, o.offset(x, -1, z), top.defaultBlockState());
            if (pier) VfxTargetsScenario.set(level, o.offset(x, 0, z), Blocks.DARK_OAK_SLAB.defaultBlockState());
            else if (far > 12 && random.nextInt(3) == 0) VfxTargetsScenario.set(level, o.offset(x, 0, z), (random.nextInt(9) == 0 ? Blocks.ALLIUM : random.nextInt(7) == 0 ? Blocks.AZURE_BLUET : Blocks.SHORT_GRASS).defaultBlockState());
            else if (far > 11.4 && far < 22 && random.nextInt(4) == 0) VfxTargetsScenario.set(level, o.offset(x, 0, z), Blocks.PINK_PETALS.defaultBlockState().setValue(PinkPetalsBlock.AMOUNT, 1 + random.nextInt(4)));
            else if (far < 9.5 && far > 7.4 && random.nextInt(7) == 0) VfxTargetsScenario.set(level, o.offset(x, 0, z), Blocks.LILY_PAD.defaultBlockState());
        }
        for (int i = 0; i < 26; i++) {
            double angle = Math.toRadians(172 + i * 7.6 + random.nextInt(6)), far = 15 + random.nextInt(4) + i % 3 * 5;
            cherry(level, (int) (Math.cos(angle) * far), (int) (Math.sin(angle) * far), 4 + random.nextInt(4), random);
        }
        for (int[] at : new int[][]{{-2, 13}, {2, 13}, {-2, 7}, {2, 7}}) {
            VfxTargetsScenario.set(level, o.offset(at[0], 0, at[1]), Blocks.DARK_OAK_FENCE.defaultBlockState());
            VfxTargetsScenario.set(level, o.offset(at[0], 1, at[1]), Blocks.SOUL_LANTERN.defaultBlockState());
        }
        level.setDayTime(18_000);
    }

    private static void cherry(ServerLevel level, int x, int z, int high, Random random) {
        var foot = VfxTargetsScenario.ORIGIN.get().offset(x, 0, z);
        int wide = 3;
        for (int dx = -wide; dx <= wide; dx++) for (int dz = -wide; dz <= wide; dz++) for (int y = high - 1; y <= high + 2; y++) {
            double away = Math.hypot(dx, dz) + Math.abs(y - high) * 0.75;
            if (away > wide + 0.2 - random.nextFloat() * 0.7) continue;
            VfxTargetsScenario.set(level, foot.offset(dx, y, dz), Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        }
        for (int y = 0; y < high + 1; y++) VfxTargetsScenario.set(level, foot.above(y), Blocks.CHERRY_LOG.defaultBlockState());
    }
}
