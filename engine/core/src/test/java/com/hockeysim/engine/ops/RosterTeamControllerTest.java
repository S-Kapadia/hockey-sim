package com.hockeysim.engine.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.seam.TeamView;
import com.hockeysim.engine.storage.CalibrationRosterPlayer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RosterTeamControllerTest {
    @Test
    void fillsForwardNeedFromDefenseSecondaryPositionBeforeDressingShort() {
        List<CalibrationRosterPlayer> roster = new ArrayList<>();
        for (int id = 1; id <= 11; id++) roster.add(new CalibrationRosterPlayer(id, 1, "C", 60, 50, 50, 50, 50));
        for (int id = 20; id <= 26; id++) {
            String secondary = id == 26 ? "LW" : null;
            roster.add(new CalibrationRosterPlayer(id, 1, "D", 60, 50, 50, 50, 50,
                70, 70, "Test", Long.toString(id), "AAA", "", "", 50, 50, 50, 50, 50,
                secondary, secondary == null ? 0 : 0.85));
        }
        roster.add(new CalibrationRosterPlayer(30, 1, "G", 70, 0, 0, 0, 70));
        roster.add(new CalibrationRosterPlayer(31, 1, "G", 60, 0, 0, 0, 60));

        var lines = new RosterTeamController(1, roster).chooseLines(new TeamView(1));
        List<Long> dressedForwards = lines.forwardLines().stream().flatMap(List::stream).toList();
        List<Long> dressedDefense = lines.defensePairs().stream().flatMap(List::stream).toList();
        assertEquals(12, dressedForwards.size());
        assertEquals(6, dressedDefense.size());
        assertTrue(dressedForwards.contains(26L));
        assertFalse(dressedDefense.contains(26L));
    }

    @Test
    void shortLineupUsesEveryAvailableSkaterAndStillRequiresTwoGoalies() {
        List<CalibrationRosterPlayer> roster = new ArrayList<>();
        for (int id = 1; id <= 11; id++) roster.add(new CalibrationRosterPlayer(id, 1, "C", 60, 50, 50, 50, 50));
        for (int id = 20; id <= 25; id++) roster.add(new CalibrationRosterPlayer(id, 1, "D", 60, 50, 50, 50, 50));
        roster.add(new CalibrationRosterPlayer(30, 1, "G", 70, 0, 0, 0, 70));
        roster.add(new CalibrationRosterPlayer(31, 1, "G", 60, 0, 0, 0, 60));

        var lines = new RosterTeamController(1, roster).chooseLines(new TeamView(1));
        assertEquals(11L, lines.forwardLines().stream().flatMap(List::stream).count());
        assertEquals(6L, lines.defensePairs().stream().flatMap(List::stream).count());
        assertTrue(lines.forwardLines().stream().anyMatch(line -> line.size() == 2));
    }

    @Test
    void scratchesWeakestAvailableForwardBeforeConsideringShotRatings() {
        List<CalibrationRosterPlayer> roster = new ArrayList<>();
        for (int id = 1; id <= 13; id++) {
            int ovr = id == 1 ? 28 : id == 2 ? 57 : 60 + id;
            int shot = id == 1 ? 99 : id == 2 ? 1 : 70;
            roster.add(new CalibrationRosterPlayer(id, 1, "C", ovr, shot, shot, 50, 50));
        }
        for (int id = 20; id <= 25; id++) {
            roster.add(new CalibrationRosterPlayer(id, 1, "D", 60 + id, 50, 50, 50, 50));
        }
        roster.add(new CalibrationRosterPlayer(30, 1, "G", 70, 0, 0, 0, 70));
        roster.add(new CalibrationRosterPlayer(31, 1, "G", 60, 0, 0, 0, 60));

        var lines = new RosterTeamController(1, roster).chooseLines(new TeamView(1));
        List<Long> dressedForwards = lines.forwardLines().stream().flatMap(List::stream).toList();
        assertFalse(dressedForwards.contains(1L), "OVR 28 is scratched despite a high shot-generation rating");
        assertTrue(dressedForwards.contains(2L), "healthy OVR 57 is dressed ahead of OVR 28");
    }
}
