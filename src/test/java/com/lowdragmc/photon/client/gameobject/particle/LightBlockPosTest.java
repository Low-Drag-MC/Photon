package com.lowdragmc.photon.client.gameobject.particle;

import com.lowdragmc.lowdraglib2.registry.LDLRegistry;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.EmptyFXObject;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

class LightBlockPosTest {
    @BeforeAll
    static void initObjectRegistry() {
        if (PhotonRegistries.FX_OBJECTS == null) {
            PhotonRegistries.FX_OBJECTS = new LDLRegistry.String<>(ResourceLocation.fromNamespaceAndPath("photon", "fx_object"));
        }
    }

    private static BlockPos lit(double x, double y, double z, boolean ownOrigin) {
        var root = new EmptyFXObject();
        root.setWorldPosition(x, y, z);
        root.chooseFxOrigin();
        assertEquals(ownOrigin, !root.isFxOriginZero());
        return TileParticle.lightBlockPos(root, root.fxPosition());
    }

    @Test
    void lightComesFromTheBlockHoldingThePosition() {
        assertEquals(new BlockPos(3, 64, 0), lit(3.7, 64.2, 0.5, false));
        assertEquals(new BlockPos(-4, -61, -1), lit(-3.7, -60.5, -0.5, false));
        assertEquals(new BlockPos(-4, -60, -1), lit(-4, -60, -1, false));
        assertEquals(new BlockPos(3, -61, -1), lit(3.7, -60.5, -0.5, false));
    }

    @Test
    void anEffectWithItsOwnOriginIsLitTheSame() {
        assertEquals(new BlockPos(1_000_000, 64, 13_000_000), lit(1_000_000.25, 64.2, 13_000_000.5, true));
        assertEquals(new BlockPos(-1_000_001, -21, -13_000_001), lit(-1_000_000.25, -20.5, -13_000_000.5, true));
        assertEquals(new BlockPos(-1_000_000, -20, -13_000_000), lit(-1_000_000, -20, -13_000_000, true));
        // past the origin on both sides: a negative world position from a positive FX one and the reverse
        assertEquals(new BlockPos(-8001, 64, 8000), lit(-8000.5, 64, 8000.5, true));
        assertEquals(new BlockPos(-8501, 64, 8500), lit(-8500.5, 64, 8500.5, true));
    }

    @Test
    void anObjectThatIsNotAnFxObjectIsLitAtItsWorldPosition() {
        var object = (IFXObject) Proxy.newProxyInstance(IFXObject.class.getClassLoader(), new Class<?>[]{IFXObject.class},
                (proxy, method, args) -> {
                    throw new UnsupportedOperationException(method.getName());
                });
        assertEquals(new BlockPos(3, 64, 0), TileParticle.lightBlockPos(object, new Vector3f(3.7f, 64.2f, 0.5f)));
        assertEquals(new BlockPos(-4, -61, -1), TileParticle.lightBlockPos(object, new Vector3f(-3.7f, -60.5f, -0.5f)));
        assertEquals(new BlockPos(-4, -60, -1), TileParticle.lightBlockPos(object, new Vector3f(-4, -60, -1)));
    }
}
