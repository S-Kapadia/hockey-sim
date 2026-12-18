package com.hockeysim.engine.rng;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class RngStreamsTest {

    @Test
    void sameSeedSubsystemAndSeasonProduceIdenticalSequences() {
        RandomGenerator a = new RngStreams(42L).stream(Subsystem.GAME_SIM, 2026);
        RandomGenerator b = new RngStreams(42L).stream(Subsystem.GAME_SIM, 2026);

        for (int i = 0; i < 20; i++) {
            assertEquals(a.nextLong(), b.nextLong());
        }
    }

    @Test
    void differentSubsystemsProduceDifferentSequences() {
        RngStreams rng = new RngStreams(42L);
        RandomGenerator gameSim = rng.stream(Subsystem.GAME_SIM, 2026);
        RandomGenerator draft = rng.stream(Subsystem.DRAFT, 2026);

        assertNotEquals(gameSim.nextLong(), draft.nextLong());
    }

    @Test
    void differentSeasonsProduceDifferentSequences() {
        RngStreams rng = new RngStreams(42L);
        RandomGenerator season1 = rng.stream(Subsystem.GAME_SIM, 2026);
        RandomGenerator season2 = rng.stream(Subsystem.GAME_SIM, 2027);

        assertNotEquals(season1.nextLong(), season2.nextLong());
    }

    @Test
    void callOrderDoesNotAffectDerivedStreams() {
        RngStreams rngA = new RngStreams(7L);
        RandomGenerator first = rngA.stream(Subsystem.DRAFT, 2026);
        RandomGenerator second = rngA.stream(Subsystem.GAME_SIM, 2026);
        long firstValue = first.nextLong();
        long secondValue = second.nextLong();

        RngStreams rngB = new RngStreams(7L);
        RandomGenerator secondAgain = rngB.stream(Subsystem.GAME_SIM, 2026);
        RandomGenerator firstAgain = rngB.stream(Subsystem.DRAFT, 2026);

        assertEquals(firstValue, firstAgain.nextLong());
        assertEquals(secondValue, secondAgain.nextLong());
    }

    @Test
    void keyedStreamsWithDifferentDiscriminatorsProduceDifferentSequences() {
        RngStreams streams = new RngStreams(42L);

        var a = streams.stream(Subsystem.PLAYER_GENERATION, 2026, "team:ANA");
        var b = streams.stream(Subsystem.PLAYER_GENERATION, 2026, "team:BOS");

        assertNotEquals(a.nextLong(), b.nextLong());
    }

    @Test
    void theSameDiscriminatorAlwaysProducesTheSameSequenceRegardlessOfCallOrder() {
        RngStreams streams = new RngStreams(42L);

        streams.stream(Subsystem.PLAYER_GENERATION, 2026, "team:ZZZ"); // unrelated prior call
        var first = streams.stream(Subsystem.PLAYER_GENERATION, 2026, "team:ANA").nextLong();

        RngStreams freshStreams = new RngStreams(42L);
        var second = freshStreams.stream(Subsystem.PLAYER_GENERATION, 2026, "team:ANA").nextLong();

        assertEquals(first, second);
    }
}
