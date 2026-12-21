package com.hockeysim.engine.ops;

import com.hockeysim.engine.storage.ScheduleGameRecord;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Temporary deterministic 84-game schedule until E3 replaces this placeholder. */
public final class PlaceholderSchedule {
    private PlaceholderSchedule() {}

    public static List<ScheduleGameRecord> create(List<Long> teamIds, int season, LocalDate firstDate) {
        if (teamIds.size() != 32 || teamIds.stream().distinct().count() != 32 || teamIds.stream().anyMatch(id -> id <= 0)) {
            throw new IllegalArgumentException("placeholder schedule requires 32 unique positive team IDs");
        }
        List<Long> ring = new ArrayList<>(teamIds.stream().sorted().toList());
        List<ScheduleGameRecord> games = new ArrayList<>(1344);
        int ordinal = 0;
        for (int round = 0; round < 84; round++) {
            int sourceRound = round < 31 ? round : round < 62 ? round - 31 : (round - 62) % 11;
            boolean reverse = round >= 31 && round < 62 || round >= 73;
            List<Long> roundRing = rotate(ring, sourceRound);
            for (int pair = 0; pair < 16; pair++) {
                long first = roundRing.get(pair);
                long second = roundRing.get(31 - pair);
                boolean firstHome = ((sourceRound + pair) & 1) == 0;
                if (reverse) firstHome = !firstHome;
                long home = firstHome ? first : second;
                long away = firstHome ? second : first;
                ordinal++;
                long id = (((long) season) << 32) | ordinal;
                games.add(new ScheduleGameRecord(id, season, firstDate.plusDays(round * 2L), home, away, "evening"));
            }
        }
        return List.copyOf(games);
    }

    private static List<Long> rotate(List<Long> ring, int rotations) {
        List<Long> result = new ArrayList<>(ring);
        for (int i = 0; i < rotations; i++) {
            Long last = result.remove(result.size() - 1);
            result.add(1, last);
        }
        return result;
    }
}
