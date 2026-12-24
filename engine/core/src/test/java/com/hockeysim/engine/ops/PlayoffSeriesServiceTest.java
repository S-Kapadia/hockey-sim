package com.hockeysim.engine.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.storage.*;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlayoffSeriesServiceTest {
    @Test
    void seedsFixedDivisionWildcardBracketAndCompletesOnlyScheduledBestOfSevenGames(@TempDir Path dir) throws Exception {
        int season = 2026;
        try (Connection connection = Database.open(dir.resolve("playoffs.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            List<TeamRecord> teams = new ArrayList<>();
            for (int i = 0; i < 32; i++) teams.add(new TeamRecord(String.format("T%02d", i), "Team " + i,
                i < 16 ? "East" : "West", (i < 16 ? "E" : "W") + ((i % 16) / 8)));
            var teamRepository = new SqliteTeamRepository(connection);
            teamRepository.saveAll(teams);
            var scheduleRepository = new SqliteScheduleRepository(connection);
            var gameRepository = new SqliteGameRepository(connection);
            LocalDate base = LocalDate.of(2026, 10, 1);
            List<ScheduleGameRecord> regular = new ArrayList<>();
            long gameIdBase = (long) season << 32;
            int id = 1;
            for (int day = 0; day < 84; day++) {
                LocalDate date = base.plusDays(day);
                for (int match = 0; match < 16; match++) {
                    int homeIndex = (match + day) % 32;
                    int awayIndex = (homeIndex + 16) % 32;
                    regular.add(new ScheduleGameRecord(gameIdBase | id++, season, date,
                        homeIndex + 1L, awayIndex + 1L, "evening"));
                }
            }
            scheduleRepository.saveAll(regular);
            for (ScheduleGameRecord game : regular) gameRepository.saveGame(new GameRecord(game.id(), game.date(),
                game.homeTeamId(), game.awayTeamId(), 1, 0, false, false, 0, 0));

            LocalDate playoffStart = LocalDate.of(2027, 1, 1);
            PlayoffSeriesService service = new PlayoffSeriesService(teamRepository, scheduleRepository, gameRepository,
                new SqlitePlayoffRepository(connection));
            service.advanceBeforeDay(season, playoffStart, playoffStart);
            List<PlayoffSeriesRecord> firstRound = new SqlitePlayoffRepository(connection).findSeason(season);
            assertEquals(8, firstRound.size());
            assertEquals(8, scheduleRepository.findSeasonByPhase(season, "PLAYOFF").size());
            assertEquals(4, firstRound.stream().filter(s -> s.conference().equals("East")).count());
            assertEquals(4, firstRound.stream().filter(s -> s.conference().equals("West")).count());

            for (int day = 0; day < 100; day++) {
                LocalDate date = playoffStart.plusDays(day);
                service.advanceBeforeDay(season, date, playoffStart);
                for (ScheduleGameRecord game : scheduleRepository.findByDate(season, date).stream()
                        .filter(g -> g.phase().equals("PLAYOFF")).toList()) {
                    if (gameRepository.findGame(game.id()).isEmpty()) gameRepository.saveGame(new GameRecord(game.id(),
                        date, game.homeTeamId(), game.awayTeamId(), 2, 1, false, false, 0, 0));
                }
            }
            List<PlayoffSeriesRecord> completed = new SqlitePlayoffRepository(connection).findSeason(season);
            assertEquals(List.of(8L, 4L, 2L, 1L), List.of(1, 2, 3, 4).stream()
                .map(round -> completed.stream().filter(s -> s.round() == round).count()).toList());
            assertTrue(completed.stream().allMatch(PlayoffSeriesRecord::complete));
            assertEquals(105, scheduleRepository.findSeasonByPhase(season, "PLAYOFF").size());
            assertEquals(105, gameRepository.findSeasonByPhase(season, "PLAYOFF").size());
        }
    }
}
