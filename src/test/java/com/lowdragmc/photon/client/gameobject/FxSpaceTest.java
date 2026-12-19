package com.lowdragmc.photon.client.gameobject;

import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.IScene;
import com.lowdragmc.lowdraglib2.editor.ui.sceneeditor.sceneobject.ISceneObject;
import com.lowdragmc.lowdraglib2.math.Transform;
import com.lowdragmc.lowdraglib2.registry.LDLRegistry;
import com.lowdragmc.photon.PhotonRegistries;
import com.lowdragmc.photon.client.gameobject.particle.TileParticle;
import net.example.fxmod.ForeignFxObjects;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.annotation.Nullable;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

class FxSpaceTest {
    private static final double FAR_X = 1_000_000.3, FAR_Y = 70.25, FAR_Z = -13_000_000.55;

    @BeforeAll
    static void initObjectRegistry() {
        if (PhotonRegistries.FX_OBJECTS == null) {
            PhotonRegistries.FX_OBJECTS = new LDLRegistry.String<>(ResourceLocation.fromNamespaceAndPath("photon", "fx_object"));
        }
    }

    private static EmptyFXObject root(double x, double y, double z) {
        var root = new EmptyFXObject();
        root.setWorldPosition(x, y, z);
        root.chooseFxOrigin();
        return root;
    }

    private static EmptyFXObject child(FXObject parent, Vector3f local) {
        var child = new EmptyFXObject();
        child.transform().parent(parent.transform(), false);
        child.transform().localPosition(local);
        return child;
    }

    private static void assertNear(Vector3d expected, Vector3d actual, double tolerance) {
        assertTrue(expected.distance(actual) <= tolerance, () -> expected + " vs " + actual);
    }

    @Test
    void originsSnapToTheGridOutsideTheZeroRegion() {
        assertEquals(0, FXObject.originFor(0));
        assertEquals(0, FXObject.originFor(4095.99));
        assertEquals(0, FXObject.originFor(-4095.99));
        assertEquals(4096, FXObject.originFor(4096));
        assertEquals(-4096, FXObject.originFor(-6143));
        assertEquals(999_424, FXObject.originFor(FAR_X));
        assertEquals(-13_000_704, FXObject.originFor(FAR_Z));
        assertEquals(0, FXObject.originFor(Double.NaN));
        assertEquals(0, FXObject.originFor(Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new EmptyFXObject().setFxOrigin(Double.NaN, 0, 0));
    }

    @Test
    void nearTheWorldOriginFxSpaceIsTheTransformsOwn() {
        var root = root(100.3, 64, -200.7);
        root.updateRotation(new Quaternionf().rotationXYZ(0.3f, 1.1f, -0.4f));
        var child = child(root, new Vector3f(1, 2, 3));
        assertTrue(child.isFxOriginZero());
        assertSame(child.transform().localToWorldMatrix(), child.fxLocalToWorld());
        assertSame(child.transform().worldToLocalMatrix(), child.fxWorldToLocal());
        assertEquals(child.transform().position(), child.fxPosition());
        var point = new Vector3f(5, 6, 7);
        assertSame(point, child.fxToWorldFloat(point));
        assertEquals(new Vector3f(5, 6, 7), point);
        assertEquals(new Vector3f((float) 100.3, 64, (float) -200.7), root.worldToFx(100.3, 64, -200.7, new Vector3f()));
    }

    @Test
    void aFarRootKeepsItsDoublePosition() {
        var root = root(FAR_X, FAR_Y, FAR_Z);
        assertEquals(new Vector3d(999_424, 0, -13_000_704), root.getFxOrigin(new Vector3d()));
        assertEquals(new Vector3d(FAR_X, FAR_Y, FAR_Z), root.getWorldPosition(new Vector3d()));
        assertEquals(new Vector3f((float) (FAR_X - 999_424), (float) FAR_Y, (float) (FAR_Z + 13_000_704)), root.fxPosition());
        // the older float view still reads the float world position
        assertEquals(new Vector3f((float) FAR_X, (float) FAR_Y, (float) FAR_Z), root.transform().position());
    }

    @Test
    void aFarChildIsExact() {
        var root = root(FAR_X, FAR_Y, FAR_Z);
        var turn = new Quaternionf().rotationXYZ(0.3f, 1.1f, -0.4f);
        root.updateRotation(turn);
        var local = new Vector3f(1.25f, -2.5f, 3.75f);
        var child = child(root, local);
        var expected = new Quaterniond(turn).transform(new Vector3d(local)).add(FAR_X, FAR_Y, FAR_Z);
        assertNear(expected, child.getWorldPosition(new Vector3d()), 1e-3);
        assertNear(expected, child.fxToWorld(child.fxPosition(), new Vector3d()), 1e-3);
        // what float world coordinates make of it
        assertTrue(new Vector3d(child.transform().position()).distance(expected) > 0.05);
    }

    @Test
    void aWorldPositionRoundTripsThroughAFarChild() {
        var root = root(FAR_X, FAR_Y, FAR_Z);
        root.updateRotation(new Quaternionf().rotationY(0.7f));
        root.updateScale(new Vector3f(2, 2, 2));
        var child = child(root, new Vector3f());
        var target = new Vector3d(FAR_X + 12.345, FAR_Y - 3.5, FAR_Z + 0.125);
        child.setWorldPosition(target.x, target.y, target.z);
        assertNear(target, child.getWorldPosition(new Vector3d()), 1e-3);
        var identity = new Matrix4f(child.fxLocalToWorld()).mul(child.fxWorldToLocal());
        assertTrue(identity.equals(new Matrix4f(), 1e-4f), identity::toString);
    }

    @Test
    void aFloatWrittenAfterwardsIsTakenAsItIs() {
        var root = root(FAR_X, FAR_Y, FAR_Z);
        root.updatePos(new Vector3f(1_000_100, 80, -13_000_000));
        assertEquals(new Vector3d(1_000_100, 80, -13_000_000), root.getWorldPosition(new Vector3d()));
        assertEquals(new Vector3f(676, 80, 704), root.fxPosition());
    }

    @Test
    void cachedMatricesFollowMovesOriginsAndParents() {
        var root = root(FAR_X, FAR_Y, FAR_Z);
        var child = child(root, new Vector3f(1, 0, 0));
        var before = new Matrix4f(child.fxLocalToWorld());

        root.setWorldPosition(FAR_X + 10, FAR_Y, FAR_Z);
        assertEquals(before.m30() + 10, child.fxLocalToWorld().m30(), 1e-3f);

        child.setFxOrigin(999_424 + 4096, 0, -13_000_704);
        assertEquals(999_424 + 4096, root.fxOriginX());
        assertNear(new Vector3d(FAR_X + 11, FAR_Y, FAR_Z), child.getWorldPosition(new Vector3d()), 1e-3);

        var other = root(-FAR_X, FAR_Y, -FAR_Z);
        child.transform().parent(other.transform(), false);
        assertSame(other, child.fxTop());
        assertEquals(-999_424, child.fxOriginX());
        assertNear(new Vector3d(-FAR_X + 1, FAR_Y, -FAR_Z), child.getWorldPosition(new Vector3d()), 1e-3);
    }

    @Test
    void aTopObjectUnderAForeignTransformUsesItsWorldMatrix() {
        var foreign = new Foreign();
        foreign.transform().position(new Vector3f(8192, 0, 0));
        var object = new EmptyFXObject();
        object.transform().parent(foreign.transform(), false);
        object.transform().localPosition(new Vector3f(3, 4, 5));
        assertSame(object, object.fxTop());
        object.chooseFxOrigin();
        assertEquals(8192, object.fxOriginX());
        assertEquals(new Vector3f(3, 4, 5), object.fxPosition());
        assertEquals(3, object.fxLocalToWorld().m30(), 0);
        assertEquals(new Vector3d(8195, 4, 5), object.getWorldPosition(new Vector3d()));
    }

    @Test
    void matricesFollowMovesWithoutTheChangeCallback() {
        for (var at : new double[][]{{12.5, -7.25}, {FAR_X, FAR_Z}}) {
            var root = new EmptyFXObject() {
                @Override
                public void onTransformChanged() {
                }
            };
            root.setWorldPosition(at[0], FAR_Y, at[1]);
            root.chooseFxOrigin();
            var child = new EmptyFXObject() {
                @Override
                public void onTransformChanged() {
                }
            };
            child.transform().parent(root.transform(), false);
            child.transform().localPosition(new Vector3f(1, 0, 0));
            var before = new Matrix4f(child.fxLocalToWorld());
            var inverseBefore = new Matrix4f(child.fxWorldToLocal());

            root.setWorldPosition(at[0] + 10, FAR_Y, at[1]);
            assertEquals(before.m30() + 10, child.fxLocalToWorld().m30(), 1e-3f);
            assertEquals(inverseBefore.m30() - 10, child.fxWorldToLocal().m30(), 1e-3f);
            child.transform().localPosition(new Vector3f(3, 0, 0));
            assertEquals(before.m30() + 12, child.fxLocalToWorld().m30(), 1e-3f);
            assertEquals(before.m30() + 12, child.fxPosition().x, 1e-3f);
        }
    }

    @Test
    void worldCoordinatesKeepTheirSignAtAZeroOrigin() {
        assertEquals(Double.doubleToRawLongBits(-0d), Double.doubleToRawLongBits(FXObject.toWorld(0, -0f)));
        assertEquals(Double.doubleToRawLongBits(-0d), Double.doubleToRawLongBits(FXObject.toWorld(-0d, -0f)));
        assertEquals(4097.5, FXObject.toWorld(4096, 1.5f));
        assertEquals(-4096, FXObject.toWorld(-4096, -0f));
    }

    @Test
    void anObjectThatIsNotAnFxObjectSimulatesInWorldSpace() {
        var foreign = new Foreign();
        foreign.transform().position(new Vector3f((float) FAR_X, 64, (float) FAR_Z));
        foreign.transform().rotation(new Quaternionf().rotateY(0.7f));
        var object = (IFXObject) Proxy.newProxyInstance(IFXObject.class.getClassLoader(), new Class<?>[]{IFXObject.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("transform")) return foreign.transform();
                    if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
                    throw new UnsupportedOperationException(method.getName());
                });
        assertTrue(object.isFxOriginZero());
        assertEquals(new Vector3d(), object.getFxOrigin(new Vector3d(1, 2, 3)));
        assertEquals(0, object.fxOriginX());
        assertEquals(0, object.fxOriginY());
        assertEquals(0, object.fxOriginZ());
        assertEquals(foreign.transform().position(), object.fxPosition());
        assertEquals(foreign.transform().localToWorldMatrix(), object.fxLocalToWorld());
        assertEquals(foreign.transform().worldToLocalMatrix(), object.fxWorldToLocal());
        var fx = new Vector3f(1.25f, 64, -0f);
        assertSame(fx, object.fxToWorldFloat(fx));
        var world = object.fxToWorld(fx, new Vector3d());
        assertEquals(new Vector3d(1.25, 64, -0d), world);
        assertEquals(new Vector3f((float) FAR_X, 64, (float) FAR_Z), object.worldToFx(FAR_X, 64, FAR_Z, new Vector3f()));
    }

    @Test
    void anEffectHoldingObjectsFromElsewhereKeepsTheWorldOrigin() throws ReflectiveOperationException {
        assertTrue(FXObject.followsFxOrigin(EmptyFXObject.class));
        assertTrue(FXObject.followsFxOrigin(TileParticle.class));
        assertFalse(FXObject.followsFxOrigin(ForeignFxObjects.Unaware.class));
        assertTrue(FXObject.followsFxOrigin(ForeignFxObjects.Aware.class));
        assertFalse(FXObject.followsFxOrigin(ForeignFxObjects.OldParticle.class));
        assertTrue(FXObject.followsFxOrigin(ForeignFxObjects.NewParticle.class));

        var unaware = new EmptyFXObject();
        unaware.setWorldPosition(FAR_X, FAR_Y, FAR_Z);
        new ForeignFxObjects.Unaware().transform().parent(unaware.transform(), false);
        assertFalse(unaware.followsFxOrigin());
        unaware.chooseFxOrigin();
        assertTrue(unaware.isFxOriginZero());

        var aware = new EmptyFXObject();
        aware.setWorldPosition(FAR_X, FAR_Y, FAR_Z);
        var keeper = new ForeignFxObjects.Aware();
        keeper.transform().parent(aware.transform(), false);
        assertTrue(aware.followsFxOrigin());
        aware.chooseFxOrigin();
        assertEquals(999_424, aware.fxOriginX());

        // one taken in later takes the effect back to the world origin, moving what it keeps along
        var follow = FXObject.class.getDeclaredMethod("followFxOrigin");
        follow.setAccessible(true);
        var lastTick = FXObject.class.getDeclaredField("lastTick");
        lastTick.setAccessible(true);
        var late = new ForeignFxObjects.Unaware();
        late.transform().parent(aware.transform(), false);
        follow.invoke(late);
        assertTrue(aware.isFxOriginZero());
        assertEquals(999_424, keeper.shiftedX);
        // there it stays while the object is in the effect, and for the rest of that tick
        aware.setWorldPosition(FAR_X + 5000, FAR_Y, FAR_Z);
        follow.invoke(keeper);
        assertTrue(aware.isFxOriginZero());
        late.transform().parent(null, false);
        follow.invoke(keeper);
        assertTrue(aware.isFxOriginZero());
        lastTick.setLong(aware, 1);
        follow.invoke(keeper);
        assertEquals(1_003_520, aware.fxOriginX());
        assertEquals(999_424 - 1_003_520, keeper.shiftedX);

        // an emitter taking in an old particle holds the world origin for good
        keeper.holdWorldOriginFromNowOn();
        assertFalse(aware.followsFxOrigin());
        follow.invoke(keeper);
        assertTrue(aware.isFxOriginZero());
        assertEquals(999_424, keeper.shiftedX);
        lastTick.setLong(aware, 2);
        follow.invoke(keeper);
        assertTrue(aware.isFxOriginZero());
    }

    @Test
    void aSpaceFromElsewhereIsSeenFromTheViewersOrigin() {
        var viewer = root(FAR_X, FAR_Y, FAR_Z);
        var other = root(FAR_X + 9000, FAR_Y, FAR_Z);
        assertNotEquals(viewer.fxOriginX(), other.fxOriginX());
        var target = child(other, new Vector3f(1, 2, 3));
        target.transform().localRotation(new Quaternionf().rotationY(0.6f));
        var foreign = new Foreign();
        foreign.transform().position(new Vector3f((float) (FAR_X + 20), 64, (float) FAR_Z));
        foreign.transform().rotation(new Quaternionf().rotationY(-0.4f));
        var origin = viewer.getFxOrigin(new Vector3d());
        var local = new Vector3f(0.5f, 0.25f, -0.75f);

        var targetWorld = target.fxToWorld(target.fxLocalToWorld().transformPosition(new Vector3f(local)), new Vector3d());
        var foreignWorld = new Vector3d(foreign.transform().localToWorldMatrix().transformPosition(new Vector3f(local)));
        // a float world matrix 13 million blocks out rounds to whole blocks
        for (var at : new Object[][]{{target.transform(), targetWorld, 2e-3}, {foreign.transform(), foreignWorld, 2.0}}) {
            var transform = (Transform) at[0];
            var expected = new Vector3d((Vector3d) at[1]).sub(origin);
            double tolerance = (double) at[2];
            var fx = FXObject.fxLocalToWorld(transform, viewer).transformPosition(new Vector3f(local));
            assertNear(expected, new Vector3d(fx), tolerance);
            var back = FXObject.fxWorldToLocal(transform, viewer).transformPosition(new Vector3f(fx));
            assertNear(new Vector3d(local), new Vector3d(back), tolerance);
        }

        // looked up again, two spaces in turn, they are the same matrices until one moves
        var seen = FXObject.fxLocalToWorld(target.transform(), viewer);
        assertSame(FXObject.fxLocalToWorld(foreign.transform(), viewer), FXObject.fxLocalToWorld(foreign.transform(), viewer));
        assertSame(seen, FXObject.fxLocalToWorld(target.transform(), viewer));
        target.transform().localPosition(new Vector3f(5, 2, 3));
        var moved = FXObject.fxLocalToWorld(target.transform(), viewer);
        assertNotSame(seen, moved);
        var movedWorld = target.fxToWorld(target.fxLocalToWorld().transformPosition(new Vector3f(local)), new Vector3d());
        assertNear(movedWorld.sub(origin), new Vector3d(moved.transformPosition(new Vector3f(local))), 2e-3);

        // within the effect it is the object's own matrix
        var sibling = child(viewer, new Vector3f(4, 0, 0));
        assertSame(sibling.fxLocalToWorld(), FXObject.fxLocalToWorld(sibling.transform(), viewer));
        assertSame(sibling.fxWorldToLocal(), FXObject.fxWorldToLocal(sibling.transform(), viewer));
    }

    private static final class Foreign implements ISceneObject {
        private final Transform transform = new Transform(this);
        @Nullable
        private IScene scene;

        @Override
        public Transform transform() {
            return transform;
        }

        @Override
        @Nullable
        public IScene getScene() {
            return scene;
        }

        @Override
        public void setSceneInternal(@Nullable IScene scene) {
            this.scene = scene;
        }
    }
}
