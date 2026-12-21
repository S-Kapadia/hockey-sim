package com.hockeysim.engine.rng;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.random.RandomGenerator;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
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

    @Test
    void gameStreamsAreIndependentByGameSubsystemAndPlayer() {
        RngStreams streams = new RngStreams(99L);
        long baseline = streams.game(2026, 1234).stream(Subsystem.GAME_ATTEMPTS).nextLong();
        assertEquals(baseline, streams.game(2026, 1234).stream(Subsystem.GAME_ATTEMPTS).nextLong());
        assertNotEquals(baseline, streams.game(2026, 1235).stream(Subsystem.GAME_ATTEMPTS).nextLong());
        assertNotEquals(baseline, streams.game(2026, 1234).stream(Subsystem.GAME_SHIFTS).nextLong());
        assertNotEquals(baseline, streams.game(2026, 1234).stream(Subsystem.GAME_ATTEMPTS, 77L).nextLong());
    }

    @Test
    void gameKeyDerivationMatchesAcrossSeparateJvmProcesses() throws Exception {
        String testClasses = Path.of(RngProbe.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        String mainClasses = Path.of(RngStreams.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        String classpath = testClasses + java.io.File.pathSeparator + mainClasses;
        String javaExecutable = Path.of(System.getProperty("java.home"), "bin", "java.exe").toString();
        String first = probe(javaExecutable, classpath);
        String second = probe(javaExecutable, classpath);
        assertEquals(first, second);
    }

    private String probe(String javaExecutable, String classpath) throws Exception {
        Process process = new ProcessBuilder(javaExecutable, "-cp", classpath, RngProbe.class.getName())
            .redirectErrorStream(true).start();
        assertTrue(process.waitFor(15, TimeUnit.SECONDS), "RNG probe process timed out");
        String output = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).strip();
        assertEquals(0, process.exitValue(), output);
        return output;
    }
}
