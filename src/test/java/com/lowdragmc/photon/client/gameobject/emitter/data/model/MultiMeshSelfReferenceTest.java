package com.lowdragmc.photon.client.gameobject.emitter.data.model;

import com.lowdragmc.lowdraglib2.registry.AutoRegistry;
import com.lowdragmc.photon.PhotonRegistries;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A library multi-mesh whose entries are references back to itself. Each reference forwards to the
 * multi-mesh, which walks every entry again, so a query visiting every entry (invalidate) cost
 * entries^depth calls before the reference depth guard cut it.
 */
class MultiMeshSelfReferenceTest {

    @BeforeAll
    static void initModelSourceRegistry() {
        if (PhotonRegistries.MODEL_SOURCES == null) {
            PhotonRegistries.MODEL_SOURCES = AutoRegistry.LDLibRegisterClient.create(
                    ResourceLocation.fromNamespaceAndPath("photon", "model_source"),
                    IModelSource.class, AutoRegistry::noArgsCreator);
        }
    }

    /** What {@link ResourceMeshSource} does when its library entry is {@code target}: forward under a depth guard. */
    private static final class LibraryReference implements IModelSource {
        private static int depth;
        private final MultiMeshModelSource target;
        private int calls;

        private LibraryReference(MultiMeshModelSource target) {
            this.target = target;
        }

        private <T> T forward(Supplier<T> op, @Nullable T fallback) {
            calls++;
            if (depth >= 8) return fallback;
            depth++;
            try {
                return op.get();
            } finally {
                depth--;
            }
        }

        @Override
        public PhotonMesh getMesh() {
            return forward(target::getMesh, PhotonMesh.EMPTY);
        }

        @Override
        public void invalidate() {
            forward(() -> {
                target.invalidate();
                return null;
            }, null);
        }

        @Override
        public boolean hasAtlasUV() {
            return Boolean.TRUE.equals(forward(target::hasAtlasUV, false));
        }

        @Override
        public MultiMeshModelSource asMultiMesh() {
            return target;
        }

        @Override
        public IModelSource copy() {
            return this;
        }
    }

    private static final class Inline implements IModelSource {
        private final PhotonMesh mesh = new PhotonMesh.Builder()
                .triangle(corner(0, 0), corner(1, 0), corner(0, 1))
                .build();
        private int invalidated;

        @Override
        public PhotonMesh getMesh() {
            return mesh;
        }

        @Override
        public void invalidate() {
            invalidated++;
        }

        @Override
        public IModelSource copy() {
            return this;
        }

        private static float[] corner(float x, float y) {
            return new float[]{x, y, 0f, x, y, 0f, 0f, 1f};
        }
    }

    @Test
    void entriesReferencingTheirOwnMultiMeshAreNotWalked() {
        var multi = new MultiMeshModelSource();
        var references = new ArrayList<LibraryReference>();
        for (int i = 0; i < 3; i++) {
            var reference = new LibraryReference(multi);
            references.add(reference);
            multi.addSource(reference, 1f);
        }
        var inline = new Inline();
        multi.addSource(inline, 1f);

        assertSame(inline.getMesh(), multi.getMesh(), "the one real entry is the multi-mesh's mesh");
        assertFalse(multi.hasAtlasUV());
        multi.invalidate();
        assertEquals(1, inline.invalidated, "the real entry is still invalidated");
        for (int i = 0; i < 3; i++) {
            assertTrue(multi.meshAt(i).getMesh().isEmpty(), "a self-reference draws nothing");
        }
        assertSame(inline.getMesh(), multi.meshAt(3).getMesh());

        int calls = references.stream().mapToInt(r -> r.calls).sum();
        assertEquals(0, calls, "no query walked back into the multi-mesh");
    }
}
