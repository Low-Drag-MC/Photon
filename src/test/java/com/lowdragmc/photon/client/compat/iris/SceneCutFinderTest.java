package com.lowdragmc.photon.client.compat.iris;

import com.lowdragmc.photon.client.compat.iris.PackChain.Format;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.lowdragmc.photon.client.compat.iris.GlslReach.Storage.UNTOUCHED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Chains the way packs build them, reduced to what the finder looks at. Buffer 0 holds the scene, 3 is a g-buffer. */
class SceneCutFinderTest {

    /** Keeps the flips the way Iris does: a pass draws into the half it does not read, and the next one reads that. */
    private static final class Chain {
        final Map<Integer, Format> formats = new HashMap<>(Map.of(0, Format.FLOAT, 1, Format.FLOAT, 2, Format.FLOAT, 3, Format.LDR,
                4, Format.FLOAT));
        final Set<Integer> drawn = new HashSet<>(Set.of(0, 3));
        final Set<Integer> lit = new HashSet<>();
        final Set<Integer> kept = new HashSet<>();
        final List<PackChain.Pass> passes = new ArrayList<>();
        final Set<Integer> flipped = new HashSet<>();

        Chain pass(String name, Set<Integer> reads, Set<Integer> draws, String... functions) {
            passes.add(new PackChain.Pass(name, Set.copyOf(flipped), draws, true,
                    List.of(new PackChain.Program(false, reads, Set.of(), false, UNTOUCHED, Set.of(functions)))));
            for (int k : draws) {
                if (!flipped.remove(k)) flipped.add(k);
            }
            return this;
        }

        Chain compute(String name, Set<Integer> reads, Set<Integer> stores, String... functions) {
            passes.add(new PackChain.Pass(name, Set.copyOf(flipped), Set.of(), true,
                    List.of(new PackChain.Program(true, reads, stores, false, UNTOUCHED, Set.of(functions)))));
            return this;
        }

        Chain shadowed(String name, Set<Integer> reads, Set<Integer> draws) {
            pass(name, reads, draws);
            var pass = passes.removeLast();
            passes.add(new PackChain.Pass(name, pass.readsFromAlt(), draws, true,
                    List.of(new PackChain.Program(false, reads, Set.of(), true, UNTOUCHED, Set.of()))));
            return this;
        }

        Chain finish(Set<Integer> reads, String... functions) {
            return pass("final", reads, Set.of(), functions);
        }

        SceneCutFinder.Result find() {
            return SceneCutFinder.find(new PackChain(passes, formats, drawn, lit, kept));
        }
    }

    private static void assertCut(String pass, int colortex, String writer, String temporal, SceneCutFinder.Result result) {
        assertNotNull(result.cut(), () -> result.reason() + " " + result.trace());
        assertEquals(new SceneCutFinder.Cut(pass, colortex, writer, temporal), result.cut(), () -> result.trace().toString());
    }

    private static void assertDisplay(SceneCutFinder.Result result, String pass, SceneCutFinder.Step... after) {
        assertEquals(new SceneCutFinder.Display(pass, List.of(after)), result.display());
    }

    private static void assertNone(String reason, SceneCutFinder.Result result) {
        assertNull(result.cut(), () -> result.trace().toString());
        assertEquals(reason, result.reason());
    }

    @Test
    void cutsBehindTheLastPassThatReadsTheGBuffer() {
        var result = new Chain()
                .pass("composite", Set.of(0, 3), Set.of(0))
                .pass("composite1", Set.of(0), Set.of(1))
                .pass("composite2", Set.of(0, 1), Set.of(2), "main", "tonemap")
                .finish(Set.of(2)).find();
        assertCut("composite1", 0, "composite", null, result);
        assertDisplay(result, "composite2", new SceneCutFinder.Step("final", 2));
    }

    @Test
    void aPassReadingShadowMapsStillBuilds() {
        var result = new Chain()
                .pass("composite", Set.of(0, 3), Set.of(0))
                .shadowed("composite1", Set.of(0), Set.of(0))
                .pass("composite2", Set.of(0), Set.of(0), "BSLTonemap")
                .finish(Set.of(0)).find();
        assertCut("composite2", 0, "composite1", null, result);
    }

    @Test
    void neverBehindTemporalAntiAliasing() {
        var chain = new Chain();
        chain.kept.add(2);
        var result = chain
                .pass("composite", Set.of(0, 3), Set.of(0))
                .pass("composite1", Set.of(0, 2, 3), Set.of(0, 2))
                .pass("composite2", Set.of(0), Set.of(0), "Uchimura")
                .finish(Set.of(0)).find();
        assertCut("composite1", 0, "composite", "composite1", result);
    }

    @Test
    void theFinalPassMayHoldTheToneCurve() {
        var result = new Chain()
                .pass("composite", Set.of(0, 3), Set.of(0))
                .finish(Set.of(0), "ACESFilm").find();
        assertCut("final", 0, "composite", null, result);
        assertDisplay(result, "final");
    }

    @Test
    void whatComesAfterTheToneCurveIsPartOfTheDisplay() {
        // sharpening behind the tone curve, in another buffer, and a second output nobody shows
        var result = new Chain()
                .pass("composite", Set.of(0, 3), Set.of(0))
                .pass("composite1", Set.of(0), Set.of(1, 4), "tonemap")
                .pass("composite2", Set.of(1), Set.of(2))
                .finish(Set.of(2)).find();
        assertCut("composite1", 0, "composite", null, result);
        assertDisplay(result, "composite1", new SceneCutFinder.Step("composite2", 1), new SceneCutFinder.Step("final", 2));
    }

    @Test
    void bloomDoesNotLeadAstray() {
        var result = new Chain()
                .pass("composite", Set.of(0, 3), Set.of(0))
                .pass("composite1", Set.of(0), Set.of(1))
                .pass("composite2", Set.of(1), Set.of(1))
                .pass("composite3", Set.of(0, 1), Set.of(0), "hejl")
                .finish(Set.of(0)).find();
        assertCut("composite1", 0, "composite", null, result);
    }

    @Test
    void aToneCurveTakenBackAgainShowsNothing() {
        var chain = new Chain();
        chain.kept.add(2);
        var result = chain
                .pass("composite", Set.of(0, 3), Set.of(0))
                .pass("composite1", Set.of(0, 2), Set.of(0, 2), "tonemap", "invTonemap")
                .pass("composite2", Set.of(0), Set.of(0))
                .finish(Set.of(0)).find();
        assertNone("no pass has a tone curve", result);
        assertNull(result.display());
    }

    @Test
    void computePassesCarryThePictureToo() {
        var result = new Chain()
                .pass("composite", Set.of(0, 3), Set.of(0))
                .compute("composite1", Set.of(0), Set.of(1))
                .pass("composite2", Set.of(1), Set.of(2), "agxTonemap")
                .finish(Set.of(2)).find();
        assertCut("composite1", 0, "composite", null, result);
    }

    @Test
    void refusesWhenTheToneCurvePassStillBuilds() {
        assertNone("no pass between the world's buffers and the post effects",
                new Chain().finish(Set.of(0, 3), "main", "tonemap").find());
    }

    @Test
    void refusesAPictureThatIsNoLight() {
        var chain = new Chain();
        chain.formats.put(0, Format.LDR);
        var result = chain
                .pass("composite", Set.of(0, 3), Set.of(0))
                .finish(Set.of(0), "tonemap").find();
        assertNull(result.cut());
    }

    @Test
    void refusesWhenTheToneCurveReadsAnotherPictureOfTheSameKind() {
        // both HDR, neither made from the other: one of them may be a flare layer
        var chain = new Chain();
        chain.drawn.add(4);
        var result = chain
                .pass("composite", Set.of(0, 3), Set.of(0))
                .pass("composite1", Set.of(4), Set.of(1))
                .pass("composite2", Set.of(0, 1), Set.of(2), "tonemap")
                .finish(Set.of(2)).find();
        assertNull(result.cut(), () -> result.trace().toString());
    }

    @Test
    void refusesChainsWithoutPasses() {
        assertNone("no passes", new Chain().find());
        assertNone("no pass has a tone curve", new Chain().finish(Set.of(0)).find());
    }

    @Test
    void formatsAreSortedByWhatTheyCanHold() {
        assertEquals(Format.FLOAT, Format.of(GL30.GL_R11F_G11F_B10F));
        assertEquals(Format.UNORM16, Format.of(GL11.GL_RGBA16));
        assertEquals(Format.LDR, Format.of(GL11.GL_RGBA8));
        assertEquals(Format.OTHER, Format.of(GL30.GL_R32F));
        assertEquals(Format.OTHER, Format.of(GL30.GL_RGBA16UI));
    }
}
