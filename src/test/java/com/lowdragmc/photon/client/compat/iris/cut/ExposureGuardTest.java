package com.lowdragmc.photon.client.compat.iris.cut;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.function.DoubleUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExposureGuardTest {
    private static final double NIGHT = -7, NOON = 1, CAVE = -9;
    /** Mean light of a layer that sets the exposure itself. */
    private static final double BRIGHT = 0.2;

    /** @param readBackAfter so many frames */
    private record Pack(double secondsToFollow, double framesPerSecond, int readBackAfter) {
    }

    private static final List<Pack> PACKS = List.of(new Pack(1, 60, 2), new Pack(0.3, 60, 3), new Pack(2, 60, 2),
            new Pack(1, 20, 2), new Pack(0.5, 144, 3));

    /** With that auto exposure, and light of ours in the picture for as long as the guard lets it. */
    private static final class Game {
        private static final double AIMS_AT = 0.18;

        private record Pending(int frame, Runnable result) {
        }

        final ExposureGuard guard = new ExposureGuard();
        private final Pack pack;
        private final Random unsteady = new Random(1);
        private final Deque<Pending> glows = new ArrayDeque<>(), looks = new ArrayDeque<>();
        /** Of the scene, in stops. */
        double scene;
        double exposure;
        /** What our light is made for: the table follows in a few frames, as closely as it is told to. */
        double followed;
        boolean black;
        private boolean ready;
        boolean in;
        int timesIn, timesOut;
        private int frame;
        private long nextLook;

        Game(Pack pack, double scene) {
            this.pack = pack;
            this.scene = scene;
            followed = exposure = atRest(0);
            play(2, t -> 0);
            assertFalse(guard.isWaiting());
        }

        double atRest(double light) {
            return Math.log(AIMS_AT - light) / Math.log(2) - scene;
        }

        long millis() {
            return (long) (frame * 1000 / pack.framesPerSecond);
        }

        void forget() {
            guard.forget();
            ready = false;
        }

        /** @param light ours, by the seconds since the start of this; none of it is no layer at all */
        Game play(double seconds, DoubleUnaryOperator light) {
            int start = frame;
            while (frame - start < seconds * pack.framesPerSecond) {
                frame(light.applyAsDouble((frame - start) / pack.framesPerSecond));
            }
            return this;
        }

        private void frame(double wanted) {
            frame++;
            poll(glows);
            ready |= guard.isKnown();
            boolean mayGoIn = ready && !guard.isWaiting();
            if (wanted > 0 && mayGoIn && !in) timesIn++;
            if (in && !mayGoIn) timesOut++;
            in = mayGoIn && (wanted > 0 || in);
            double shown = wanted > 0 && in ? wanted * Math.pow(2, exposure - followed) : 0;
            double metered = Math.pow(2, scene + exposure) + shown;
            exposure += Math.log(AIMS_AT / metered) / Math.log(2)
                    * (1 - Math.exp(-1 / pack.secondsToFollow / pack.framesPerSecond));

            if (shown == 0) {
                guard.putNothingIn(millis());
            } else {
                var light = guard.putIn();
                glows.add(new Pending(frame, () -> guard.readBack(light, (float) wanted, millis())));
            }
            poll(looks);
            guard.update(millis());
            followed += (exposure - followed) * (1 - Math.pow(1 - 0.5 * guard.attention(), 1 / 6.0));
            if (!guard.needsLooks() && millis() < nextLook) return;
            nextLook = millis() + 90;
            var light = guard.light();
            long at = millis();
            double haze = 0.25 * Math.pow(2, scene + exposure) + shown * 0.3;
            float[] greys = ExposureWatchTest.shownAs(exposure, haze);
            float off = (unsteady.nextFloat() - 0.5f) * 0.8f / 255;
            for (int i = 0; i < greys.length; i++) greys[i] += off;
            boolean vain = black;
            looks.add(new Pending(frame, () -> {
                if (vain) guard.lookedInVain(millis());
                else guard.look(greys, light, at);
            }));
        }

        private void poll(Deque<Pending> pending) {
            while (!pending.isEmpty() && frame - pending.peek().frame >= pack.readBackAfter) pending.remove().result.run();
        }

        void assertRightExposure(double otherLight) {
            assertTrue(in, () -> "it is in, " + this);
            // slow ones are not waited for to the end
            double off = pack.secondsToFollow > 1 ? 0.9 : 0.7;
            String what = "it keeps %.1f, which should be %.1f to %.1f, %s".formatted(followed, atRest(otherLight), atRest(0), this);
            assertTrue(followed > atRest(otherLight) - off && followed < atRest(0) + off, what);
        }

        @Override
        public String toString() {
            return "with %s in a scene of %.0f after %d ms: in %d times, out %d times, %s".formatted(pack, scene, millis(),
                    timesIn, timesOut, guard);
        }
    }

    private static DoubleUnaryOperator fadingIn(double seconds) {
        return t -> BRIGHT * Math.min(1, (t + 0.001) / (seconds + 0.001));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, 0.1, 0.3, 0.7, 1.5, 3, 6, 15})
    void atRestItGoesInOnceHoweverItComes(double seconds) {
        for (var pack : PACKS) {
            for (double scene : new double[]{NIGHT, NOON}) {
                var game = new Game(pack, scene).play(seconds + 5, fadingIn(seconds));
                assertEquals(1, game.timesIn, game::toString);
                assertEquals(0, game.timesOut, game::toString);
                // it takes some of the exposure itself before it is as bright as that
                game.assertRightExposure(0.07);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.2, 0.5, 1, 2, 4, 10})
    void onePulsingStaysIn(double period) {
        for (var pack : PACKS) {
            for (double[] glow : new double[][]{{0.02, 0.08}, {0.05, 0.15}, {0.001, 0.05}, {0.05, 0.3}}) {
                double mean = (glow[0] + glow[1]) / 2, half = (glow[1] - glow[0]) / 2;
                var game = new Game(pack, NOON).play(30, t -> mean - half * Math.cos(t * 2 * Math.PI / period));
                assertEquals(0, game.timesOut, game::toString);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.02, 0.1, 0.3, 0.6, 1, 2})
    void oneAfterTheOtherGoesInAtOnce(double seconds) {
        for (var pack : PACKS) {
            for (double first : new double[]{0.02, 0.035, 0.07, BRIGHT}) {
                for (double length : new double[]{0.4, 1.5, 5}) {
                    var game = new Game(pack, NOON).play(length, t -> first).play(seconds, t -> 0).play(3, t -> BRIGHT);
                    assertEquals(0, game.timesOut, game::toString);
                }
            }
        }
    }

    @Test
    void whileTheSceneStaysTheSameNothingIsThrownOut() {
        for (int seed = 0; seed < 300; seed++) {
            var random = new Random(seed);
            var pack = new Pack(0.2 + random.nextDouble() * 2, 20 + random.nextInt(120), 2 + random.nextInt(3));
            var game = new Game(pack, random.nextBoolean() ? NIGHT : NOON);
            for (int i = 0; i < 12; i++) {
                double from = random.nextInt(3) == 0 ? 0 : random.nextDouble() * 0.1;
                double to = random.nextInt(3) == 0 ? from : random.nextDouble() * 0.3;
                double seconds = 0.05 + Math.pow(random.nextDouble(), 2) * 5;
                game.play(seconds, t -> from + (to - from) * t / seconds);
            }
            int run = seed;
            assertEquals(0, game.timesOut, () -> "run " + run + " " + game);
            game.play(8, t -> 0);
            assertEquals(1, game.guard.attention(), game::toString);
            assertEquals(game.atRest(0), game.followed, 0.1, game::toString);
        }
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.3, 0.5, 1, 2})
    void whatComesSoonAfterTheLightWaitsForTheExposure(double seconds) {
        for (var pack : PACKS) {
            for (double from : new double[]{NIGHT, CAVE}) {
                var game = new Game(pack, from);
                game.scene = NOON;
                game.play(seconds, t -> 0).play(8, t -> BRIGHT);
                assertTrue(game.timesOut <= 1, game::toString);
                game.assertRightExposure(0);
            }
        }
    }

    @Test
    void theFirstOneWaitsUntilTheExposureIsKnown() {
        for (var pack : PACKS) {
            for (double from : new double[]{NIGHT, CAVE}) {
                var game = new Game(pack, from);
                game.forget();
                game.scene = NOON;
                game.play(8, t -> BRIGHT).assertRightExposure(0);
            }
        }
    }

    @Test
    void lightThatComesWithTheLightDoesNotHideThatTheExposureMoves() {
        for (var pack : PACKS) {
            if (pack.secondsToFollow > 1) continue; // it moves no faster than our light may move it
            var game = new Game(pack, CAVE);
            game.scene = NOON;
            game.play(0.4, t -> 0.02).play(8, t -> BRIGHT).assertRightExposure(0);
        }
    }

    /** The last ones alone take some of the exposure away from the scene. */
    @ParameterizedTest
    @ValueSource(doubles = {0.02, 0.035, 0.05, 0.07})
    void lightInViewDoesNotHideThatTheExposureMoves(double glow) {
        for (var pack : PACKS) {
            for (double flickering : new double[]{0, 0.004, 0.012}) {
                DoubleUnaryOperator fire = t -> glow + flickering * Math.sin(t * 23) * Math.sin(t * 7);
                for (double seconds : new double[]{0.4, 0.8}) {
                    var game = new Game(pack, CAVE).play(5, fire);
                    assertEquals(0, game.timesOut, game::toString);
                    game.scene = NOON;
                    game.play(seconds, fire).play(8, t -> fire.applyAsDouble(t) + BRIGHT);
                    game.assertRightExposure(glow);
                }
            }
        }
    }

    @Test
    void itWaitsAgainAfterItHasWaited() {
        for (var pack : PACKS) {
            var game = new Game(pack, CAVE).play(3, t -> 0.02);
            for (int i = 0; i < 3; i++) {
                game.scene = NOON;
                game.play(0.5, t -> 0.02).play(8, t -> BRIGHT);
                game.assertRightExposure(0);
                game.scene = CAVE;
                game.play(12, t -> 0.02);
            }
            assertEquals(3, game.timesOut, game::toString);
        }
    }

    @Test
    void inAPackThatNeverRestsItGoesInAllTheSame() {
        for (var pack : PACKS) {
            var game = new Game(pack, NOON);
            double start = game.millis();
            for (int i = 0; i < 300 * pack.framesPerSecond; i++) {
                game.scene = NOON + 2 * Math.sin((game.millis() - start) / 500);
                game.play(0.5 / pack.framesPerSecond, t -> BRIGHT);
            }
            assertTrue(game.timesOut <= 1, game::toString);
            assertTrue(game.in, game::toString);
        }
    }

    @Test
    void aBlackScreenIsWaitedOut() {
        for (var pack : PACKS) {
            var game = new Game(pack, CAVE);
            game.scene = NOON;
            game.play(0.4, t -> 0).play(0.2, t -> BRIGHT);
            assertFalse(game.in, game::toString);
            game.black = true;
            game.play(10, t -> BRIGHT);
            assertFalse(game.in, game::toString);
            game.black = false;
            game.play(6, t -> BRIGHT);
            game.assertRightExposure(0);
        }
    }

    @Test
    void anotherPlaceToLookAtChangesNothing() {
        for (var pack : PACKS) {
            var game = new Game(pack, NOON).play(0.1, t -> 0);
            game.guard.moveElsewhere();
            game.play(3, t -> BRIGHT);
            assertEquals(0, game.timesOut, game::toString);

            game = new Game(pack, CAVE);
            game.scene = NOON;
            game.play(0.4, t -> 0).play(0.2, t -> BRIGHT);
            for (int i = 0; i < 4; i++) {
                assertFalse(game.in, game::toString);
                game.guard.moveElsewhere();
                game.play(0.1, t -> BRIGHT);
            }
            game.play(8, t -> BRIGHT).assertRightExposure(0);
        }
    }

    /** As it is with particles that change once per tick, and with a second view of the world that has none of them. */
    @ParameterizedTest
    @ValueSource(ints = {2, 3, 7, 20})
    void aFrameWithoutItChangesNothing(int every) {
        for (var pack : PACKS) {
            for (int missing = 1; missing <= Math.min(every - 1, pack.framesPerSecond / 10); missing++) {
                var game = new Game(pack, NOON);
                for (int i = 0; i < 20 * pack.framesPerSecond; i++) {
                    double light = i % every < missing ? 0 : BRIGHT;
                    game.play(0.5 / pack.framesPerSecond, t -> light);
                }
                assertEquals(0, game.timesOut, game::toString);
                game.assertRightExposure(0);
            }
        }
    }

    @Test
    void thePackIsFollowedAgainOnceItIsGone() {
        for (var pack : PACKS) {
            for (double after : new double[]{0, 0.02}) {
                var game = new Game(pack, NOON).play(3, t -> BRIGHT);
                assertEquals(0, game.guard.attention(), game::toString);
                game.play(0.4, t -> after);
                assertEquals(1, game.guard.attention(), game::toString);
                game.play(5, t -> after);
                assertEquals(1, game.guard.attention(), game::toString);
                assertEquals(game.atRest(after), game.followed, 0.1, game::toString);
            }
        }
    }
}
