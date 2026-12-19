package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.model.Archetype;
import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.params.RosterTemplatesParams;
import java.nio.file.Path;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class SlotMatcherTest {

    private final Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));

    @Test
    void positionIsPreservedExactly() {
        RandomGenerator rng = new java.util.SplittableRandom(73L);
        var slot = params.rosterTemplates().teams().get("TOR").stream()
            .filter(s -> s.name().equals("Auston Matthews")).findFirst().orElseThrow();

        var player = SlotMatcher.matchRosterSlot(slot, 2026, rng, params, java.util.Set.of());

        assertEquals(Position.C, player.identity().primaryPosition());
    }

    @Test
    void generatedOvrStaysWithinOneAdjacentTierOfTheRealTier() {
        RandomGenerator rng = new java.util.SplittableRandom(79L);
        var slot = params.rosterTemplates().teams().get("TOR").stream()
            .filter(s -> s.name().equals("Auston Matthews")).findFirst().orElseThrow(); // real tier: Elite

        for (int i = 0; i < 50; i++) {
            var player = SlotMatcher.matchRosterSlot(slot, 2026, rng, params, java.util.Set.of());
            // Elite (90-96) +-1 tier spans Star..Generational (85-100)
            assertTrue(player.ovr() >= 85 && player.ovr() <= 100);
        }
    }

    @Test
    void ageMatchesTheRealSlotExactly() {
        // No more withAge rebuild -- age is now a direct PlayerGenerator
        // input, so this holds exactly, not just within +-1.
        RandomGenerator rng = new java.util.SplittableRandom(83L);
        var slot = params.rosterTemplates().teams().get("TOR").stream()
            .filter(s -> s.name().equals("Auston Matthews")).findFirst().orElseThrow();

        var player = SlotMatcher.matchRosterSlot(slot, 2026, rng, params, java.util.Set.of());

        assertEquals(slot.age(), 2026 - player.identity().birthDate().getYear());
    }

    @Test
    void nullTierProxyFallsBackToASensibleDefaultInsteadOfThrowing() {
        RandomGenerator rng = new java.util.SplittableRandom(85L);
        var realSlot = params.rosterTemplates().teams().get("TOR").get(0);
        var slotWithNullTier = new RosterTemplatesParams.RosterSlot(
            realSlot.playerId(), realSlot.name(), realSlot.position(), realSlot.age(),
            null, null, null, false, null, 0.0, null, 0.0, null);

        var player = SlotMatcher.matchRosterSlot(slotWithNullTier, 2026, rng, params, java.util.Set.of());

        assertTrue(player.ovr() >= 25 && player.ovr() <= 100);
    }

    @Test
    void realArchetypeBlendIsPreservedExactlyNotResampled() {
        RandomGenerator rng = new java.util.SplittableRandom(87L);
        var slot = params.rosterTemplates().teams().get("TOR").stream()
            .filter(s -> s.archetypeDominant() != null).findFirst().orElseThrow();

        var player = SlotMatcher.matchRosterSlot(slot, 2026, rng, params, java.util.Set.of());

        assertEquals(Archetype.fromLabel(slot.archetypeDominant()), player.archetypeBlend().dominant());
        assertEquals(slot.archetypeDominantWeight(), player.archetypeBlend().dominantWeight());
    }

    @Test
    void prospectSlotsGetAFreshlySampledArchetype() {
        RandomGenerator rng = new java.util.SplittableRandom(89L);
        var slot = params.prospectPools().teams().get("ANA").get(0);

        var player = SlotMatcher.matchProspectSlot(slot, 2026, rng, params, java.util.Set.of());

        org.junit.jupiter.api.Assertions.assertNotNull(player.archetypeBlend().dominant());
    }

    @Test
    void realDraftInfoIsCarriedOverWhenTheProspectHasALinkedPick() {
        RandomGenerator rng = new java.util.SplittableRandom(91L);
        var slot = params.prospectPools().teams().values().stream()
            .flatMap(java.util.List::stream)
            .filter(s -> s.draftYear() != null)
            .findFirst().orElseThrow();

        var player = SlotMatcher.matchProspectSlot(slot, 2026, rng, params, java.util.Set.of());

        assertEquals(false, player.draftInfo().udfa());
        assertEquals(slot.draftYear(), player.draftInfo().draftYear());
        assertEquals(slot.draftRound(), player.draftInfo().round());
        assertEquals(slot.draftOverallPick(), player.draftInfo().overallPick());
    }
}
