package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.model.*;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ActiveRosterSelectorTest {

    @Test
    void keepsAtLeastTwoGoaliesAndSevenDActive() {
        List<GeneratedPlayer> roster = buildRoster(16, 8, 3); // 16F, 8D, 3G = 27, like NJD/EDM/SEA

        Map<GeneratedPlayer, RosterStatus> statuses = ActiveRosterSelector.select(roster);

        long activeGoalies = roster.stream().filter(p -> p.identity().primaryPosition() == Position.G)
            .filter(p -> statuses.get(p) == RosterStatus.ACTIVE).count();
        long activeD = roster.stream().filter(p -> p.identity().primaryPosition() == Position.D)
            .filter(p -> statuses.get(p) == RosterStatus.ACTIVE).count();
        long activeTotal = statuses.values().stream().filter(s -> s == RosterStatus.ACTIVE).count();

        assertTrue(activeGoalies >= 2);
        assertTrue(activeD >= 7);
        assertEquals(23, activeTotal);
    }

    @Test
    void aTeamWithFewerThanTwentyThreePlayersHasNoReserves() {
        List<GeneratedPlayer> roster = buildRoster(12, 8, 2); // 22, like VGK

        Map<GeneratedPlayer, RosterStatus> statuses = ActiveRosterSelector.select(roster);

        assertTrue(statuses.values().stream().allMatch(s -> s == RosterStatus.ACTIVE));
    }

    @Test
    void reserveIsAlwaysLowerOvrThanActiveWithinTheSamePositionGroup() {
        List<GeneratedPlayer> roster = buildRoster(16, 8, 3);
        Map<GeneratedPlayer, RosterStatus> statuses = ActiveRosterSelector.select(roster);

        int minActiveForwardOvr = roster.stream()
            .filter(p -> p.identity().primaryPosition().group() == PlayerGroup.FORWARD)
            .filter(p -> statuses.get(p) == RosterStatus.ACTIVE)
            .mapToInt(GeneratedPlayer::ovr).min().orElse(0);
        int maxReserveForwardOvr = roster.stream()
            .filter(p -> p.identity().primaryPosition().group() == PlayerGroup.FORWARD)
            .filter(p -> statuses.get(p) == RosterStatus.RESERVE)
            .mapToInt(GeneratedPlayer::ovr).max().orElse(-1);

        assertTrue(maxReserveForwardOvr < minActiveForwardOvr);
    }

    private List<GeneratedPlayer> buildRoster(int forwards, int d, int goalies) {
        List<GeneratedPlayer> roster = new java.util.ArrayList<>();
        int ovr = 90;
        for (int i = 0; i < forwards; i++) { roster.add(fakePlayer(Position.C, ovr--)); }
        for (int i = 0; i < d; i++) { roster.add(fakePlayer(Position.D, ovr--)); }
        for (int i = 0; i < goalies; i++) { roster.add(fakePlayer(Position.G, ovr--)); }
        return roster;
    }

    private GeneratedPlayer fakePlayer(Position position, int ovr) {
        var identity = new PlayerIdentity(
            "F", "L", "CAN", java.time.LocalDate.of(2000, 1, 1), "City", "Region",
            185, 90, Handedness.LEFT, position, null, 0.0, 1 + ovr % 90);
        var ratings = position == Position.G
            ? new GoalieRatings(50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50)
            : new SkaterRatings(50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50);
        var blend = new ArchetypeBlend(position == Position.G ? Archetype.HYBRID : Archetype.GRINDER, 1.0, null, 0.0);
        var traits = new Traits(50, 50, 50, 50, 50, 50, 50, 50, 50, 50);
        var ceilings = new Ceilings(60, 60, 60, 60, 60, 60, 60, 60, null, ovr);
        var draftInfo = new com.hockeysim.engine.generate.DraftInfoGenerator.DraftInfo(true, null, null, null);
        return new GeneratedPlayer(identity, ratings, blend, traits, null, null, ceilings, draftInfo, ovr);
    }
}
