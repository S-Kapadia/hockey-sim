package com.hockeysim.engine.sim;

import java.util.List;
import java.util.Map;
import com.hockeysim.engine.sim.shots.DangerTier;

public record GameSummary(List<ScoringPlay> scoringPlays, List<ThreeStar> threeStars, int shootoutHomeGoals,
        int shootoutAwayGoals, Map<DangerTier, Integer> shotsByDangerTier, int homeAttempts, int awayAttempts,
        int homeShots, int awayShots, int overtimeSeconds, int overtimeSkatersPerSide,
        int powerPlayOpportunities, int powerPlayGoals, int emptyNetGoals, int goaliePulls,
        List<InjuryEvent> injuries, List<ReboundEvent> rebounds,
        Map<String, Integer> shotsByPositionAndDangerTier, Map<String, ShiftLengthSummary> shiftLengths,
        int fights, Map<String, OnIceUnitStat> fiveOnFiveUnitStats,
        Map<String, Long> fiveOnFiveForwardMatchupSeconds) {
    public record OnIceUnitStat(long seconds, int shotsFor, int shotsAgainst) {
        public OnIceUnitStat {
            if (seconds < 0 || shotsFor < 0 || shotsAgainst < 0) throw new IllegalArgumentException("invalid on-ice unit stats");
        }
    }
    public GameSummary(List<ScoringPlay> scoringPlays, List<ThreeStar> threeStars, int shootoutHomeGoals,
            int shootoutAwayGoals, Map<DangerTier, Integer> shotsByDangerTier, int homeAttempts, int awayAttempts,
            int homeShots, int awayShots, int overtimeSeconds, int overtimeSkatersPerSide,
            int powerPlayOpportunities, int powerPlayGoals, int emptyNetGoals, int goaliePulls,
            List<InjuryEvent> injuries, List<ReboundEvent> rebounds,
            Map<String, Integer> shotsByPositionAndDangerTier, Map<String, ShiftLengthSummary> shiftLengths,
            int fights) {
        this(scoringPlays, threeStars, shootoutHomeGoals, shootoutAwayGoals, shotsByDangerTier, homeAttempts,
            awayAttempts, homeShots, awayShots, overtimeSeconds, overtimeSkatersPerSide, powerPlayOpportunities,
            powerPlayGoals, emptyNetGoals, goaliePulls, injuries, rebounds, shotsByPositionAndDangerTier,
            shiftLengths, fights, Map.of(), Map.of());
    }
    public GameSummary(List<ScoringPlay> scoringPlays, List<ThreeStar> threeStars, int shootoutHomeGoals,
            int shootoutAwayGoals, Map<DangerTier, Integer> shotsByDangerTier, int homeAttempts, int awayAttempts,
            int homeShots, int awayShots, int overtimeSeconds, int overtimeSkatersPerSide,
            int powerPlayOpportunities, int powerPlayGoals, int emptyNetGoals, int goaliePulls,
            List<InjuryEvent> injuries, List<ReboundEvent> rebounds,
            Map<String, Integer> shotsByPositionAndDangerTier, Map<String, ShiftLengthSummary> shiftLengths,
            int fights, Map<String, OnIceUnitStat> fiveOnFiveUnitStats) {
        this(scoringPlays, threeStars, shootoutHomeGoals, shootoutAwayGoals, shotsByDangerTier, homeAttempts,
            awayAttempts, homeShots, awayShots, overtimeSeconds, overtimeSkatersPerSide, powerPlayOpportunities,
            powerPlayGoals, emptyNetGoals, goaliePulls, injuries, rebounds, shotsByPositionAndDangerTier,
            shiftLengths, fights, fiveOnFiveUnitStats, Map.of());
    }
    public GameSummary(List<ScoringPlay> scoringPlays, List<ThreeStar> threeStars, int shootoutHomeGoals,
            int shootoutAwayGoals, Map<DangerTier, Integer> shotsByDangerTier, int homeAttempts, int awayAttempts,
            int homeShots, int awayShots, int overtimeSeconds, int overtimeSkatersPerSide,
            int powerPlayOpportunities, int powerPlayGoals, int emptyNetGoals, int goaliePulls,
            List<InjuryEvent> injuries, List<ReboundEvent> rebounds,
            Map<String, Integer> shotsByPositionAndDangerTier, Map<String, ShiftLengthSummary> shiftLengths) {
        this(scoringPlays, threeStars, shootoutHomeGoals, shootoutAwayGoals, shotsByDangerTier, homeAttempts,
            awayAttempts, homeShots, awayShots, overtimeSeconds, overtimeSkatersPerSide, powerPlayOpportunities,
            powerPlayGoals, emptyNetGoals, goaliePulls, injuries, rebounds, shotsByPositionAndDangerTier, shiftLengths, 0, Map.of());
    }
    public GameSummary(List<ScoringPlay> scoringPlays, List<ThreeStar> threeStars, int shootoutHomeGoals,
            int shootoutAwayGoals, Map<DangerTier, Integer> shotsByDangerTier, int homeAttempts, int awayAttempts,
            int homeShots, int awayShots, int overtimeSeconds, int overtimeSkatersPerSide,
            int powerPlayOpportunities, int powerPlayGoals, int emptyNetGoals, int goaliePulls,
            List<InjuryEvent> injuries, List<ReboundEvent> rebounds, Map<String, Integer> shotsByPositionAndDangerTier) {
        this(scoringPlays, threeStars, shootoutHomeGoals, shootoutAwayGoals, shotsByDangerTier, homeAttempts, awayAttempts,
            homeShots, awayShots, overtimeSeconds, overtimeSkatersPerSide, powerPlayOpportunities, powerPlayGoals,
            emptyNetGoals, goaliePulls, injuries, rebounds, shotsByPositionAndDangerTier, Map.of());
    }
    public GameSummary(List<ScoringPlay> scoringPlays, List<ThreeStar> threeStars, int shootoutHomeGoals,
            int shootoutAwayGoals, Map<DangerTier, Integer> shotsByDangerTier, int homeAttempts, int awayAttempts,
            int homeShots, int awayShots, int overtimeSeconds, int overtimeSkatersPerSide,
            int powerPlayOpportunities, int powerPlayGoals, int emptyNetGoals, int goaliePulls,
            List<InjuryEvent> injuries) {
        this(scoringPlays, threeStars, shootoutHomeGoals, shootoutAwayGoals, shotsByDangerTier, homeAttempts,
            awayAttempts, homeShots, awayShots, overtimeSeconds, overtimeSkatersPerSide, powerPlayOpportunities,
            powerPlayGoals, emptyNetGoals, goaliePulls, injuries, List.of(), Map.of());
    }
    public GameSummary(List<ScoringPlay> scoringPlays, List<ThreeStar> threeStars, int shootoutHomeGoals,
            int shootoutAwayGoals, Map<DangerTier, Integer> shotsByDangerTier, int homeAttempts, int awayAttempts,
            int homeShots, int awayShots, int overtimeSeconds, int overtimeSkatersPerSide,
            int powerPlayOpportunities, int powerPlayGoals, int emptyNetGoals, int goaliePulls,
            List<InjuryEvent> injuries, List<ReboundEvent> rebounds) {
        this(scoringPlays, threeStars, shootoutHomeGoals, shootoutAwayGoals, shotsByDangerTier, homeAttempts,
            awayAttempts, homeShots, awayShots, overtimeSeconds, overtimeSkatersPerSide, powerPlayOpportunities,
            powerPlayGoals, emptyNetGoals, goaliePulls, injuries, rebounds, Map.of());
    }
    public GameSummary(List<ScoringPlay> scoringPlays, List<ThreeStar> threeStars, int shootoutHomeGoals,
            int shootoutAwayGoals) {
        this(scoringPlays, threeStars, shootoutHomeGoals, shootoutAwayGoals, Map.of(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, List.of());
    }
    public GameSummary(List<ScoringPlay> scoringPlays, List<ThreeStar> threeStars, int shootoutHomeGoals,
            int shootoutAwayGoals, List<ReboundEvent> rebounds) {
        this(scoringPlays, threeStars, shootoutHomeGoals, shootoutAwayGoals, Map.of(), 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, List.of(), rebounds, Map.of());
    }
    public GameSummary {
        scoringPlays = List.copyOf(scoringPlays);
        threeStars = List.copyOf(threeStars);
        shotsByDangerTier = Map.copyOf(shotsByDangerTier);
        shotsByPositionAndDangerTier = Map.copyOf(shotsByPositionAndDangerTier);
        shiftLengths = Map.copyOf(shiftLengths);
        fiveOnFiveUnitStats = Map.copyOf(fiveOnFiveUnitStats);
        fiveOnFiveForwardMatchupSeconds = Map.copyOf(fiveOnFiveForwardMatchupSeconds);
        injuries = List.copyOf(injuries);
        rebounds = List.copyOf(rebounds);
        if (shootoutHomeGoals < 0 || shootoutAwayGoals < 0 || threeStars.size() > 3 || homeAttempts < 0
                || awayAttempts < 0 || homeShots < 0 || awayShots < 0 || overtimeSeconds < 0
                || powerPlayOpportunities < 0 || powerPlayGoals < 0 || emptyNetGoals < 0 || goaliePulls < 0 || fights < 0
                || (overtimeSkatersPerSide != 0 && overtimeSkatersPerSide != 3 && overtimeSkatersPerSide != 5)) {
            throw new IllegalArgumentException("invalid game summary values");
        }
    }
}
