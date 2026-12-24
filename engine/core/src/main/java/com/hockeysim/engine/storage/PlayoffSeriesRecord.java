package com.hockeysim.engine.storage;

public record PlayoffSeriesRecord(long id, int season, int round, String conference, String bracketKey,
        long homeTeamId, long awayTeamId, int homeSeed, int awaySeed, int homeWins, int awayWins,
        String status, Long winnerTeamId) {
    public PlayoffSeriesRecord {
        if (id <= 0 || season <= 0 || round < 1 || round > 4 || conference == null || bracketKey == null
                || homeTeamId <= 0 || awayTeamId <= 0 || homeTeamId == awayTeamId || homeWins < 0 || awayWins < 0) {
            throw new IllegalArgumentException("invalid playoff series record");
        }
    }
    public boolean complete() { return "COMPLETE".equals(status); }
}
