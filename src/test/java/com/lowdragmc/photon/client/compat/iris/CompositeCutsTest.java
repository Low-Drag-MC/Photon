package com.lowdragmc.photon.client.compat.iris;

import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompositeCutsTest {

    private final List<CompositeCutListener> registered = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        registered.forEach(CompositeCuts::unregister);
        CompositeCuts.onFrameEnd();
        CompositeCuts.onFrameEnd();
    }

    @Test
    void cutsHaveNoWorkUntilSomethingListens() {
        assertFalse(CompositeCuts.onCut("composite"));
        CompositeCutListener listener = (pass, context) -> {
        };
        register(listener);
        assertTrue(CompositeCuts.onCut("composite"));
        CompositeCuts.unregister(listener);
        assertFalse(CompositeCuts.onCut("composite"));
    }

    @Test
    void onlyCutsAListenerWantsAreDispatchedToIt() {
        List<String> calls = new ArrayList<>();
        register(new CompositeCutListener() {
            @Override
            public void beforePass(String passName, CompositeCutContext context) {
                calls.add(passName);
            }

            @Override
            public boolean wants(String passName) {
                return passName.equals("composite5");
            }
        });
        assertFalse(CompositeCuts.onCut("composite4"));
        assertTrue(CompositeCuts.onCut("composite5"));
        CompositeCuts.dispatch(new StubContext("composite4"));
        CompositeCuts.dispatch(new StubContext("composite5"));
        assertEquals(List.of("composite5"), calls);
    }

    @Test
    void framesRecordWhichPassesRan() {
        CompositeCuts.onFrameEnd();
        CompositeCuts.onCut("composite");
        CompositeCuts.onCut("composite5");
        CompositeCuts.onCut(CompositeCuts.FINAL);
        assertFalse(CompositeCuts.firedLastFrame());
        CompositeCuts.onFrameEnd();
        assertTrue(CompositeCuts.firedLastFrame());
        assertEquals(List.of("composite", "composite5", CompositeCuts.FINAL), CompositeCuts.passesLastFrame());
        CompositeCuts.onFrameEnd();
        assertFalse(CompositeCuts.firedLastFrame());
        assertEquals(List.of(), CompositeCuts.passesLastFrame());
    }

    @Test
    void aThrowingListenerDoesNotStopTheOthers() {
        List<String> calls = new ArrayList<>();
        register((pass, context) -> calls.add("first " + pass));
        register((pass, context) -> {
            throw new IllegalStateException("boom");
        });
        register((pass, context) -> calls.add("third " + pass));
        CompositeCuts.dispatch(new StubContext("composite3"));
        CompositeCuts.dispatch(new StubContext("composite4"));
        assertArrayEquals(new String[]{"first composite3", "third composite3", "first composite4", "third composite4"},
                calls.toArray());
    }

    @Test
    void aListenerThatCannotSayWhatItWantsGetsNothing() {
        List<String> calls = new ArrayList<>();
        register(new CompositeCutListener() {
            @Override
            public void beforePass(String passName, CompositeCutContext context) {
                calls.add("broken " + passName);
            }

            @Override
            public boolean wants(String passName) {
                throw new IllegalStateException("boom");
            }
        });
        assertFalse(CompositeCuts.onCut("composite"));
        register((pass, context) -> calls.add("sound " + pass));
        assertTrue(CompositeCuts.onCut("composite"));
        CompositeCuts.dispatch(new StubContext("composite"));
        assertEquals(List.of("sound composite"), calls);
    }

    @Test
    void aListenerMayUnregisterItselfMidDispatch() {
        List<String> calls = new ArrayList<>();
        CompositeCutListener[] self = new CompositeCutListener[1];
        self[0] = (pass, context) -> {
            calls.add("once");
            CompositeCuts.unregister(self[0]);
        };
        register(self[0]);
        register((pass, context) -> calls.add("after"));
        CompositeCuts.dispatch(new StubContext("composite"));
        CompositeCuts.dispatch(new StubContext("composite"));
        assertEquals(List.of("once", "after", "after"), calls);
    }

    private void register(CompositeCutListener listener) {
        registered.add(listener);
        CompositeCuts.register(listener);
    }

    private record StubContext(String passName) implements CompositeCutContext {
        @Override
        public int passIndex() {
            return 0;
        }

        @Override
        public @Nullable CompositeCutTexture colortex(int k) {
            return null;
        }

        @Override
        public int depthTexture(int index) {
            return 0;
        }

        @Override
        public int framebuffer(int texture) {
            return 0;
        }

        @Override
        public int bufferWidth() {
            return 0;
        }

        @Override
        public int bufferHeight() {
            return 0;
        }
    }
}
