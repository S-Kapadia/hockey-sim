package com.hockeysim.engine.seam;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public record LineAssignment(List<List<Long>> forwardLines, List<List<Long>> defensePairs,
        long startingGoalieId, long backupGoalieId) {
    public LineAssignment {
        forwardLines = copyUnits(forwardLines, 3, 6, "forward line");
        defensePairs = copyUnits(defensePairs, 2, 2, "defense pair");
        if (startingGoalieId <= 0 || backupGoalieId <= 0 || startingGoalieId == backupGoalieId) {
            throw new IllegalArgumentException("line assignment requires distinct positive goalie IDs");
        }
        Set<Long> all = new HashSet<>();
        forwardLines.forEach(unit -> unit.forEach(id -> {
            if (!all.add(id)) throw new IllegalArgumentException("player appears in multiple units");
        }));
        defensePairs.forEach(unit -> unit.forEach(id -> {
            if (!all.add(id)) throw new IllegalArgumentException("player appears in multiple units");
        }));
        if (all.contains(startingGoalieId) || all.contains(backupGoalieId)) {
            throw new IllegalArgumentException("goalies cannot be skaters");
        }
    }

    private static List<List<Long>> copyUnits(List<List<Long>> units, int minimum, int maximum, String label) {
        List<List<Long>> copy = units.stream().map(List::copyOf).toList();
        if (copy.isEmpty()) throw new IllegalArgumentException("at least one " + label + " is required");
        for (List<Long> unit : copy) {
            if (unit.size() < minimum || unit.size() > maximum || unit.stream().anyMatch(id -> id <= 0)) {
                throw new IllegalArgumentException("invalid " + label + " player IDs");
            }
        }
        return copy;
    }
}
