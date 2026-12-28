package com.lowdragmc.photon.client.vfx.data.world;

import com.lowdragmc.kilagraph.rendertype.compiler.GlslType;
import com.lowdragmc.kilagraph.rendertype.compiler.ShaderExpr;
import com.lowdragmc.photon.client.vfx.compiler.VFXScope;
import java.util.Arrays;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import org.jetbrains.annotations.Nullable;

public final class LightData extends SectionData {
    public static final LightData INSTANCE = new LightData();
    /** Ticks between two looks at whether the light has changed. */
    private static final int INTERVAL = 5;

    private LightData() {
    }

    /** Block and sky light, 0..15 each, at a position in world axes; {@code otherwise} where it is not known (yet). */
    public static ShaderExpr at(VFXScope vfx, ShaderExpr world, String otherwise) {
        vfx.use(INSTANCE);
        return new ShaderExpr("pd_lightAt(" + world + ", " + otherwise + ")", GlslType.VEC2);
    }

    @Override
    protected String name() {
        return "light";
    }

    @Override
    protected SectionField field() {
        return Field.INSTANCE;
    }

    @Override
    protected String functions(Slots slots) {
        return """
                vec2 pd_lightAt(vec3 world, vec2 otherwise) {
                    ivec3 c = ivec3(floor(world + pd_lightOffset));
                    uint word = pd_lightWord(c, uint((c.y & 15) << 6 | (c.z & 15) << 2 | (c.x & 15) >> 2));
                    bool known = pd_lightKnown;
                    pd_lightRequest();
                    uint two = word >> uint((c.x & 3) * 8);
                    return known ? vec2(two & 15u, two >> 4 & 15u) : otherwise;
                }
                """;
    }

    private enum Field implements SectionField {
        INSTANCE;

        private record Stamp(long block, long sky) {
        }

        @Override
        public int words() {
            return 1024;
        }

        @Override
        public long version(Level level) {
            return level instanceof ClientLevel ? level.getGameTime() / INTERVAL : 0;
        }

        @Override
        public Object stamp(Level level, int x, int y, int z) {
            var section = SectionPos.of(x, y, z);
            return new Stamp(stamp(level, LightLayer.BLOCK, section), stamp(level, LightLayer.SKY, section));
        }

        private static long stamp(Level level, LightLayer layer, SectionPos section) {
            var data = data(level, layer, section);
            // where nothing is kept it comes from farther up, for each column apart
            if (data == null) {
                long sum = 1;
                var pos = new BlockPos.MutableBlockPos();
                for (int i = 0; i < 16; i++) {
                    sum = sum * 31 + level.getBrightness(layer, pos.set(section.minBlockX() + (i & 3) * 4 + 2,
                            section.minBlockY() + 8, section.minBlockZ() + (i >> 2) * 4 + 2));
                }
                return sum;
            }
            return data.isDefinitelyHomogenous() ? (1L << 41) + data.get(0, 0, 0) : Arrays.hashCode(data.getData()) & 0xFFFFFFFFL;
        }

        @Nullable
        private static DataLayer data(Level level, LightLayer layer, SectionPos section) {
            return level instanceof ClientLevel ? level.getLightEngine().getLayerListener(layer).getDataLayerData(section) : null;
        }

        @Override
        public void fill(Level level, int x, int y, int z, int[] target) {
            Arrays.fill(target, 0);
            var section = SectionPos.of(x, y, z);
            add(level, LightLayer.BLOCK, section, 0, target);
            add(level, LightLayer.SKY, section, 4, target);
        }

        private static void add(Level level, LightLayer layer, SectionPos section, int shift, int[] target) {
            var data = data(level, layer, section);
            var pos = new BlockPos.MutableBlockPos();
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    int column = data != null ? 0 : level.getBrightness(layer,
                            pos.set(section.minBlockX() + x, section.minBlockY() + 8, section.minBlockZ() + z));
                    for (int y = 0; y < 16; y++) {
                        int light = data != null ? data.get(x, y, z) : column;
                        target[y << 6 | z << 2 | x >> 2] |= light << (x & 3) * 8 + shift;
                    }
                }
            }
        }
    }
}
