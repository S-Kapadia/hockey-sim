package com.hockeysim.engine.params;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

/** Authored calendar, schedule, and provisional goalie workload rules for E3. */
public record SeasonScheduleParams(
        String regularSeasonStartRule,
        int regularSeasonGames,
        int regularSeasonEndOffsetDays,
        int tradeDeadlineDaysBeforeEnd,
        int playoffStartDaysAfterEnd,
        int divisionGamesPerOpponent,
        int conferenceNonDivisionGamesPerOpponent,
        int interConferenceGamesPerOpponent,
        int minBackToBacksPerTeam,
        int targetBackToBacksPerTeam,
        int maxBackToBacksPerTeam,
        int hardMaxBackToBacksPerTeam,
        int maxGamesInThreeDays,
        int maxRoadTripGames,
        int maxHomeStandGames,
        double weekdayShareTolerance,
        boolean alternateConferenceDoubleHomeBySeason,
        Map<DayOfWeek, Double> weekdayGameShares,
        Map<String, Double> startSlotShares,
        List<DateWindow> dateWindows,
        double backupStartProbabilityOnBackToBack,
        int goalieWorkloadStarts,
        int goalieWorkloadWindowDays,
        double randomStarterRestProbability,
        int targetTopStarterStartsMin,
        int targetTopStarterStartsMax,
        double backToBackGoalieFatigueLogitShift) {

    public SeasonScheduleParams {
        weekdayGameShares = Collections.unmodifiableMap(new EnumMap<>(weekdayGameShares));
        startSlotShares = Collections.unmodifiableMap(new LinkedHashMap<>(startSlotShares));
        dateWindows = List.copyOf(dateWindows);
    }

    public static SeasonScheduleParams fromToml(TomlParseResult toml) {
        String startRule = requiredString(toml, "regular_season_start_rule");
        if (!startRule.equals("last_tuesday_of_september")) {
            throw error("regular_season_start_rule must be last_tuesday_of_september");
        }
        int regularGames = integer(toml, "regular_season_games", 84, 84);
        int seasonEndOffset = integer(toml, "regular_season_end_offset_days", 193, 220);
        int deadlineOffset = integer(toml, "trade_deadline_days_before_end", 1, 60);
        int playoffStartOffset = integer(toml, "playoffs_start_days_after_end", 1, 14);
        int divisionGames = integer(toml, "division_games_per_opponent", 4, 4);
        int conferenceGames = integer(toml, "conference_nondivision_games_per_opponent", 3, 3);
        int interConferenceGames = integer(toml, "interconference_games_per_opponent", 2, 2);
        int minB2b = integer(toml, "back_to_back_min_per_team", 12, 16);
        int targetB2b = integer(toml, "back_to_back_target_per_team", minB2b, 16);
        int maxB2b = integer(toml, "back_to_back_max_per_team", targetB2b, 18);
        int hardMaxB2b = integer(toml, "back_to_back_hard_max_per_team", maxB2b, 18);
        if (hardMaxB2b > 18) throw error("back_to_back_hard_max_per_team must not exceed 18");
        int gamesInThreeDays = integer(toml, "max_games_in_three_days", 1, 2);
        if (gamesInThreeDays != 2) throw error("max_games_in_three_days must be 2 (no 3-in-3)");
        int roadTrip = integer(toml, "max_road_trip_games", 1, 7);
        int homeStand = integer(toml, "max_home_stand_games", 1, 7);
        double weekdayTolerance = decimal(toml, "weekday_share_tolerance", 0, 0.03);
        boolean alternateHome = bool(toml, "alternate_conference_double_home_by_season");
        Map<DayOfWeek, Double> weekdayShares = weekdayShares(toml.getTable("weekday_game_share"));
        Map<String, Double> startSlots = startSlots(toml.getTable("start_slot_share"));
        List<DateWindow> windows = dateWindows(toml.getArray("date_window"));
        if (windows.stream().map(DateWindow::name).distinct().count() != windows.size()) {
            throw error("date_window names must be unique");
        }
        return new SeasonScheduleParams(startRule, regularGames, seasonEndOffset, deadlineOffset, playoffStartOffset,
            divisionGames, conferenceGames, interConferenceGames, minB2b, targetB2b, maxB2b, hardMaxB2b,
            gamesInThreeDays, roadTrip, homeStand, weekdayTolerance, alternateHome, weekdayShares, startSlots,
            windows, decimal(toml, "backup_start_probability_on_back_to_back", 0, 1),
            integer(toml, "goalie_workload_starts", 1, 6), integer(toml, "goalie_workload_window_days", 1, 14),
            decimal(toml, "random_starter_rest_probability", 0, 0.25),
            integer(toml, "target_top_starter_starts_min", 40, 70),
            integer(toml, "target_top_starter_starts_max", 41, 70),
            decimal(toml, "back_to_back_goalie_fatigue_logit_shift", -1, 0));
    }

    /** Only enabled windows marked as blocking games are returned to the schedule generator. */
    public List<ClosedDateRange> blockedGameRanges(LocalDate seasonStart) {
        return dateWindows.stream().filter(DateWindow::enabled).filter(DateWindow::blocksNhlGames)
            .map(window -> window.resolve(seasonStart)).toList();
    }

    public record DateWindow(String name, MonthDay start, MonthDay end, boolean enabled, boolean blocksNhlGames) {
        public DateWindow {
            if (name == null || name.isBlank() || start == null || end == null) {
                throw error("date_window requires a name, start, and end");
            }
        }

        public ClosedDateRange resolve(LocalDate seasonStart) {
            int startYear = start.compareTo(MonthDay.from(seasonStart)) < 0
                ? seasonStart.getYear() + 1 : seasonStart.getYear();
            int endYear = end.compareTo(MonthDay.from(seasonStart)) < 0
                ? seasonStart.getYear() + 1 : seasonStart.getYear();
            LocalDate first = start.atYear(startYear);
            LocalDate last = end.atYear(endYear);
            if (last.isBefore(first)) last = end.atYear(endYear + 1);
            return new ClosedDateRange(name, first, last);
        }
    }

    public record ClosedDateRange(String name, LocalDate start, LocalDate end) {
        public ClosedDateRange {
            if (end.isBefore(start)) throw error("date range end precedes start: " + name);
        }

        public boolean contains(LocalDate date) {
            return !date.isBefore(start) && !date.isAfter(end);
        }
    }

    private static List<DateWindow> dateWindows(TomlArray array) {
        if (array == null || array.isEmpty()) throw error("date_window must define at least one window");
        List<DateWindow> windows = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            TomlTable table = array.getTable(i);
            if (table == null) throw error("date_window entries must be tables");
            String name = requiredString(table, "name");
            MonthDay start = monthDay(requiredString(table, "start"), name + ".start");
            MonthDay end = monthDay(requiredString(table, "end"), name + ".end");
            windows.add(new DateWindow(name, start, end, requiredBoolean(table, "enabled"),
                requiredBoolean(table, "blocks_nhl_games")));
        }
        return List.copyOf(windows);
    }

    private static Map<DayOfWeek, Double> weekdayShares(TomlTable table) {
        if (table == null) throw error("missing weekday_game_share table");
        Map<DayOfWeek, Double> values = new EnumMap<>(DayOfWeek.class);
        for (DayOfWeek day : DayOfWeek.values()) {
            String key = day.name().toLowerCase(java.util.Locale.ROOT);
            values.put(day, tableDecimal(table, key, 0, 1));
        }
        requireShareTotal(values, "weekday_game_share");
        return values;
    }

    private static Map<String, Double> startSlots(TomlTable table) {
        if (table == null) throw error("missing start_slot_share table");
        Map<String, Double> values = new LinkedHashMap<>();
        for (String slot : List.of("afternoon", "evening")) values.put(slot, tableDecimal(table, slot, 0, 1));
        requireShareTotal(values, "start_slot_share");
        return values;
    }

    private static void requireShareTotal(Map<?, Double> values, String name) {
        double total = values.values().stream().mapToDouble(Double::doubleValue).sum();
        if (Math.abs(total - 1) > 0.001) throw error(name + " shares must sum to 1.0");
    }

    private static MonthDay monthDay(String value, String name) {
        try {
            MonthDay parsed = MonthDay.parse("--" + value);
            if (!parsed.toString().equals("--" + value)) throw new IllegalArgumentException();
            return parsed;
        } catch (RuntimeException e) {
            throw new ParamsException("season_schedule: " + name + " must use MM-DD", e);
        }
    }

    private static int integer(TomlParseResult toml, String key, int min, int max) {
        Long value;
        try { value = toml.getLong(key); }
        catch (RuntimeException e) { throw new ParamsException("season_schedule: '" + key + "' must be an integer", e); }
        if (value == null || value < min || value > max) {
            throw error("'" + key + "' must be in [" + min + ", " + max + "], got " + value);
        }
        return value.intValue();
    }

    private static double decimal(TomlParseResult toml, String key, double min, double max) {
        Double value;
        try { value = toml.getDouble(key); }
        catch (RuntimeException e) { throw new ParamsException("season_schedule: '" + key + "' must be numeric", e); }
        if (value == null || !Double.isFinite(value) || value < min || value > max) {
            throw error("'" + key + "' must be in [" + min + ", " + max + "], got " + value);
        }
        return value;
    }

    private static double tableDecimal(TomlTable table, String key, double min, double max) {
        Double value;
        try { value = table.getDouble(key); }
        catch (RuntimeException e) { throw new ParamsException("season_schedule: share '" + key + "' must be numeric", e); }
        if (value == null || !Double.isFinite(value) || value < min || value > max) {
            throw error("share '" + key + "' must be in [" + min + ", " + max + "], got " + value);
        }
        return value;
    }

    private static String requiredString(TomlTable table, String key) {
        String value;
        try { value = table.getString(key); }
        catch (RuntimeException e) { throw new ParamsException("season_schedule: date window '" + key + "' must be text", e); }
        if (value == null || value.isBlank()) throw error("date window requires '" + key + "'");
        return value;
    }

    private static String requiredString(TomlParseResult toml, String key) {
        String value;
        try { value = toml.getString(key); }
        catch (RuntimeException e) { throw new ParamsException("season_schedule: '" + key + "' must be text", e); }
        if (value == null || value.isBlank()) throw error("missing '" + key + "'");
        return value;
    }

    private static boolean requiredBoolean(TomlTable table, String key) {
        Boolean value;
        try { value = table.getBoolean(key); }
        catch (RuntimeException e) { throw new ParamsException("season_schedule: date window '" + key + "' must be boolean", e); }
        if (value == null) throw error("date window requires '" + key + "'");
        return value;
    }

    private static boolean bool(TomlParseResult toml, String key) {
        Boolean value;
        try { value = toml.getBoolean(key); }
        catch (RuntimeException e) { throw new ParamsException("season_schedule: '" + key + "' must be boolean", e); }
        if (value == null) throw error("missing '" + key + "'");
        return value;
    }

    private static ParamsException error(String message) {
        return new ParamsException("season_schedule: " + message);
    }
}
