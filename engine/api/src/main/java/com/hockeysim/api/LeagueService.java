package com.hockeysim.api;

import com.hockeysim.engine.League;
import com.hockeysim.engine.generate.YearOneLeagueBuilder;
import com.hockeysim.engine.model.LeagueConfig;
import com.hockeysim.engine.ops.SeasonScheduleGenerator;
import com.hockeysim.engine.ops.SeasonTeam;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.sim.GoalEvent;
import com.hockeysim.engine.storage.CalendarStateRecord;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.GameRecord;
import com.hockeysim.engine.storage.PlayerProfileRecord;
import com.hockeysim.engine.storage.PlayerSeasonStatsRecord;
import com.hockeysim.engine.storage.PlayerGameStatsRepository;
import com.hockeysim.engine.storage.RosterSlotRecord;
import com.hockeysim.engine.storage.ScheduleGameRecord;
import com.hockeysim.engine.storage.ScheduleRepository;
import com.hockeysim.engine.storage.SqliteGameRepository;
import com.hockeysim.engine.storage.LeagueRecord;
import com.hockeysim.engine.storage.SqliteCalendarStateRepository;
import com.hockeysim.engine.storage.SqliteLeagueRepository;
import com.hockeysim.engine.storage.SqlitePlayerGameStatsRepository;
import com.hockeysim.engine.storage.SqlitePlayerRepository;
import com.hockeysim.engine.storage.SqliteRosterSlotRepository;
import com.hockeysim.engine.storage.SqliteScheduleRepository;
import com.hockeysim.engine.storage.SqliteTeamRepository;
import com.hockeysim.engine.ops.StandingsService;
import com.hockeysim.engine.ops.TeamStanding;
import com.hockeysim.engine.storage.TeamDisplayRecord;
import com.hockeysim.engine.storage.ThreeStarRecord;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class LeagueService {
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_-]+");
    private final Path savesDirectory;
    private final Path paramsDirectory;
    private final Map<String, Semaphore> simulationOwners = new ConcurrentHashMap<>();

    public LeagueService(
            @Value("${hockeysim.saves-directory}") Path savesDirectory,
            @Value("${hockeysim.params-directory}") Path paramsDirectory) {
        Path workingDirectory = Path.of("").toAbsolutePath().normalize();
        Path parentFallback = workingDirectory.resolve("..").resolve("..").normalize();
        Path configuredSaves = savesDirectory.toAbsolutePath().normalize();
        this.savesDirectory = Files.exists(workingDirectory.resolve("params"))
            ? configuredSaves : parentFallback.resolve(savesDirectory).normalize();
        Path configuredParams = paramsDirectory.toAbsolutePath().normalize();
        this.paramsDirectory = Files.isDirectory(configuredParams)
            ? configuredParams : parentFallback.resolve(paramsDirectory).normalize();
    }

    public List<LeagueSummary> list() {
        try {
            Files.createDirectories(savesDirectory);
            List<LeagueSummary> result = new ArrayList<>();
            try (var files = Files.list(savesDirectory)) {
                for (Path file : files.filter(path -> path.getFileName().toString().endsWith(".sqlite")).sorted().toList()) {
                    String filename = file.getFileName().toString();
                    String id = filename.substring(0, filename.length() - ".sqlite".length());
                    if (!SAFE_ID.matcher(id).matches()) continue;
                    try (Connection connection = readOnly(resolve(id))) {
                        var league = new SqliteLeagueRepository(connection).find();
                        var calendar = new SqliteCalendarStateRepository(connection).find();
                        if (league.isPresent() && calendar.isPresent()) result.add(summary(id, league.get(), calendar.get()));
                    } catch (SQLException | RuntimeException ignored) {
                        // A malformed, old, or inaccessible save must not prevent listing healthy saves.
                    }
                }
            }
            return List.copyOf(result);
        } catch (IOException e) {
            throw new IllegalStateException("Could not list league saves", e);
        }
    }

    public LeagueSummary open(String id) {
        try (Connection connection = readOnly(resolve(id))) {
            LeagueRecord league = new SqliteLeagueRepository(connection).find().orElseThrow(() -> new LeagueNotFoundException(id));
            CalendarStateRecord calendar = new SqliteCalendarStateRepository(connection).find()
                .orElseThrow(() -> new LeagueNotFoundException(id));
            return summary(id, league, calendar);
        } catch (SQLException e) {
            throw new LeagueNotFoundException(id);
        }
    }

    public LeagueSummary openForSimulation(String id) {
        acquireSimulationOwner(id);
        try {
            return openForSimulationOwned(id);
        } finally {
            releaseSimulationOwner(id);
        }
    }

    LeagueSummary openForSimulationOwned(String id) {
        Path file = resolve(id);
        if (!Files.isRegularFile(file)) throw new LeagueNotFoundException(id);
        try (Connection connection = Database.open(file)) {
            League.open(connection);
            LeagueRecord league = new SqliteLeagueRepository(connection).find()
                .orElseThrow(() -> new IllegalStateException("save has no league record"));
            CalendarStateRecord calendar = new SqliteCalendarStateRepository(connection).find()
                .orElseThrow(() -> new IllegalStateException("save has no calendar state"));
            return summary(id, league, calendar);
        } catch (Exception exception) {
            throw new SaveIncompatibleException(
                "This save could not be opened or upgraded to the current schema. Its data was not changed beyond any completed migration steps.",
                exception);
        }
    }

    void acquireSimulationOwner(String id) {
        if (!tryAcquireSimulationOwner(id)) throw new SimulationConflictException("A simulation is already running for this league.");
    }

    boolean tryAcquireSimulationOwner(String id) {
        Path file = resolve(id);
        if (!Files.isRegularFile(file)) throw new LeagueNotFoundException(id);
        return simulationOwners.computeIfAbsent(id, ignored -> new Semaphore(1)).tryAcquire();
    }

    void releaseSimulationOwner(String id) {
        Semaphore owner = simulationOwners.get(id);
        if (owner != null) owner.release();
    }

    Path savePathForSimulationOwner(String id) { return resolve(id); }
    Path paramsDirectory() { return paramsDirectory; }

    boolean isSeasonComplete(String id, int season) {
        try (Connection connection = readOnly(resolve(id))) {
            var series = new com.hockeysim.engine.storage.SqlitePlayoffRepository(connection).findSeason(season);
            return series.size() == 15 && series.stream().allMatch(com.hockeysim.engine.storage.PlayoffSeriesRecord::complete);
        } catch (SQLException e) {
            throw new LeagueNotFoundException(id);
        }
    }

    public LeagueSummary create(String name, long seed) {
        validateId(name);
        Path file = resolve(name);
        if (Files.exists(file)) throw new IllegalArgumentException("A league with that name already exists.");
        try {
            Files.createDirectories(savesDirectory);
            Params params = ParamsLoader.load(paramsDirectory);
            int season = Year.now().getValue();
            LocalDate start = SeasonScheduleGenerator.seasonStart(season, params.seasonSchedule());
            LeagueConfig config = new LeagueConfig(name, seed, season, start.minusDays(com.hockeysim.engine.calendar.Phase.PRESEASON.durationDays()));
            try (Connection connection = Database.open(file)) {
                League league = League.create(config, params.version(), connection, Clock.systemUTC());
                YearOneLeagueBuilder.build(connection, params, season, league.rngStreams());
                List<SeasonTeam> scheduleTeams = new SqliteTeamRepository(connection).findAllScheduleData().stream()
                    .map(team -> new SeasonTeam(team.teamId(), team.conference(), team.division())).toList();
                List<ScheduleGameRecord> schedule = new SeasonScheduleGenerator().generate(scheduleTeams,
                    season, params.seasonSchedule(), league.rngStreams());
                new SqliteScheduleRepository(connection).saveSeasonIfAbsent(season, schedule);
            }
            return open(name);
        } catch (IOException | SQLException e) {
            try { Files.deleteIfExists(file); } catch (IOException suppressed) { e.addSuppressed(suppressed); }
            throw new IllegalStateException("Could not create league", e);
        } catch (RuntimeException e) {
            try { Files.deleteIfExists(file); } catch (IOException suppressed) { e.addSuppressed(suppressed); }
            throw e;
        }
    }

    public StandingsResponse standings(String id, int season) {
        try (Connection connection = readOnly(resolve(id))) {
            LeagueRecord league = new SqliteLeagueRepository(connection).find().orElseThrow(() -> new LeagueNotFoundException(id));
            CalendarStateRecord calendar = new SqliteCalendarStateRepository(connection).find().orElseThrow(() -> new LeagueNotFoundException(id));
            SqliteTeamRepository teams = new SqliteTeamRepository(connection);
            Map<Long, TeamDisplayRecord> teamRows = displayTeams(teams.findAllDisplayData());
            List<TeamStanding> standings = new StandingsService().compute(
                teams.findAllIds(), new SqliteGameRepository(connection).findSeason(season));
            List<StandingRow> rows = new ArrayList<>();
            for (int i = 0; i < standings.size(); i++) {
                TeamStanding standing = standings.get(i);
                TeamDisplayRecord team = teamRows.get(standing.teamId());
                rows.add(new StandingRow(i + 1, standing.teamId(), team.abbreviation(), team.name(), team.conference(),
                    team.division(), standing.gamesPlayed(), standing.wins(), standing.losses(), standing.overtimeLosses(),
                    standing.points(), standing.goalsFor(), standing.goalsAgainst(), standing.regulationWins(),
                    standing.regulationPlusOvertimeWins(), standing.headToHeadPointsPercentage(),
                    standing.lastTenWins(), standing.lastTenLosses(),
                    standing.lastTenOvertimeLosses()));
            }
            return new StandingsResponse(season, calendar.currentDate(), calendar.phase().name(), List.copyOf(rows));
        } catch (SQLException e) {
            throw new LeagueNotFoundException(id);
        }
    }

    public ScheduleResponse schedule(String id, int season, Long teamId, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) throw new IllegalArgumentException("from must not be after to");
        try (Connection connection = readOnly(resolve(id))) {
            requireLeague(connection, id);
            SqliteTeamRepository teams = new SqliteTeamRepository(connection);
            Map<Long, TeamDisplayRecord> display = displayTeams(teams.findAllDisplayData());
            if (teamId != null && !display.containsKey(teamId)) throw new ResourceNotFoundException("TEAM", teamId);
            ScheduleRepository schedule = new SqliteScheduleRepository(connection);
            Map<Long, GameRecord> results = new HashMap<>();
            new SqliteGameRepository(connection).findAllSeasonResults(season).forEach(game -> results.put(game.id(), game));
            List<ScheduleRow> games = schedule.findSeason(season).stream()
                .filter(game -> teamId == null || game.homeTeamId() == teamId || game.awayTeamId() == teamId)
                .filter(game -> from == null || !game.date().isBefore(from))
                .filter(game -> to == null || !game.date().isAfter(to))
                .map(game -> scheduleRow(game, results.get(game.id()), display))
                .toList();
            return new ScheduleResponse(season, List.copyOf(games));
        } catch (SQLException e) {
            throw new LeagueNotFoundException(id);
        }
    }

    public GameSummaryResponse gameSummary(String id, long gameId) {
        try (Connection connection = readOnly(resolve(id))) {
            requireLeague(connection, id);
            ScheduleRepository schedule = new SqliteScheduleRepository(connection);
            ScheduleGameRecord scheduled = schedule.findGame(gameId)
                .orElseThrow(() -> new ResourceNotFoundException("GAME", gameId));
            SqliteGameRepository games = new SqliteGameRepository(connection);
            GameRecord result = games.findGame(gameId).orElseThrow(() -> new GameNotCompleteException(gameId));
            Map<Long, TeamDisplayRecord> teams = displayTeams(new SqliteTeamRepository(connection).findAllDisplayData());
            SqlitePlayerRepository players = new SqlitePlayerRepository(connection);
            PlayerGameStatsRepository playerStats = new SqlitePlayerGameStatsRepository(connection);
            List<ScoringRow> scoring = games.findGoalEvents(gameId).stream().map(goal -> {
                List<PlayerRef> assists = new ArrayList<>(2);
                goal.primaryAssistId().ifPresent(playerId -> assists.add(playerRef(players, playerId, scheduled.season())));
                goal.secondaryAssistId().ifPresent(playerId -> assists.add(playerRef(players, playerId, scheduled.season())));
                return new ScoringRow(goal.period(), periodLabel(goal.period(), scheduled.phase()),
                    periodTime(goal, scheduled.phase()), teamRef(teams, goal.scoringTeamId()),
                    playerRef(players, goal.scorerId(), scheduled.season()), List.copyOf(assists), goal.strength().name());
            }).toList();
            List<ThreeStarRow> stars = games.findThreeStars(gameId).stream().map(star -> {
                PlayerRef player = playerRef(players, star.playerId(), scheduled.season());
                long starTeamId = playerStats.findTeamIdForGame(gameId, star.playerId()).orElse(0L);
                return new ThreeStarRow(star.rank(), player.playerId(), player.name(), player.position(), player.nationality(), star.goalie(),
                    starTeamId == 0 ? null : teamRef(teams, starTeamId), star.score());
            }).toList();
            return new GameSummaryResponse(gameId, scheduled.date(), scheduled.phase(),
                teamRef(teams, result.homeTeamId()), teamRef(teams, result.awayTeamId()), result.homeGoals(),
                result.awayGoals(), result.wentToOvertime(), result.wentToShootout(), List.copyOf(scoring), List.copyOf(stars));
        } catch (SQLException e) {
            throw new LeagueNotFoundException(id);
        }
    }

    public TeamRosterResponse teamRoster(String id, long teamId, int season) {
        try (Connection connection = readOnly(resolve(id))) {
            requireLeague(connection, id);
            SqliteTeamRepository teams = new SqliteTeamRepository(connection);
            TeamDisplayRecord team = teams.findDisplayData(teamId)
                .orElseThrow(() -> new ResourceNotFoundException("TEAM", teamId));
            SqlitePlayerRepository players = new SqlitePlayerRepository(connection);
            List<RosterPlayerRow> roster = new SqliteRosterSlotRepository(connection).findByTeam(teamId).stream()
                .map(slot -> rosterPlayer(players.findProfile(slot.playerId(), season)
                    .orElseThrow(() -> new ResourceNotFoundException("PLAYER", slot.playerId())), slot))
                .sorted(Comparator.comparingInt((RosterPlayerRow player) -> player.status().equals("ACTIVE") ? 0 : 1)
                    .thenComparingInt(player -> positionSort(player.position()))
                    .thenComparingInt(RosterPlayerRow::jerseyNumber).thenComparing(RosterPlayerRow::lastName)
                    .thenComparing(RosterPlayerRow::firstName).thenComparingLong(RosterPlayerRow::playerId))
                .toList();
            return new TeamRosterResponse(teamRef(team), season, List.copyOf(roster));
        } catch (SQLException e) {
            throw new LeagueNotFoundException(id);
        }
    }

    public SeasonStatsResponse seasonStats(String id, int season) {
        try (Connection connection = readOnly(resolve(id))) {
            requireLeague(connection, id);
            PlayerGameStatsRepository stats = new SqlitePlayerGameStatsRepository(connection);
            var skaters = stats.findSkaterSeason(season).stream().map(s -> new SkaterStatsRow(s.playerId(), s.name(),
                s.nationality(), s.position(), s.teamId(), s.teamAbbreviation(), s.gamesPlayed(), s.goals(), s.assists(),
                s.points(), s.plusMinus(), s.penaltyMinutes(), s.shots(), s.shootingPercentage(), s.toiPerGameMinutes(),
                s.powerPlayPoints(), s.shortHandedPoints(), s.hits(), s.blocks())).toList();
            var goalies = stats.findGoalieSeason(season).stream().map(g -> new GoalieStatsRow(g.playerId(), g.name(),
                g.nationality(), g.teamId(), g.teamAbbreviation(), g.gamesPlayed(), g.starts(), g.wins(), g.losses(),
                g.overtimeLosses(), g.savePercentage(), g.goalsAgainstAverage(), g.shutouts())).toList();
            var teams = stats.findTeamSeason(season).stream().map(t -> new TeamStatsRow(t.teamId(), t.abbreviation(),
                t.name(), t.gamesPlayed(), t.points(), t.goalsFor(), t.goalsAgainst(), t.powerPlayPercentage(),
                t.penaltyKillPercentage(), t.shotsForPerGame(), t.shotsAgainstPerGame())).toList();
            return new SeasonStatsResponse(season, List.copyOf(skaters), List.copyOf(goalies), List.copyOf(teams));
        } catch (SQLException e) { throw new LeagueNotFoundException(id); }
    }

    public PlayerPageResponse playerPage(String id, long playerId, Integer selectedSeason) {
        try (Connection connection = readOnly(resolve(id))) {
            LeagueRecord league = requireLeague(connection, id);
            int season = selectedSeason == null ? league.startSeason() : selectedSeason;
            SqlitePlayerRepository players = new SqlitePlayerRepository(connection);
            PlayerProfileRecord profile = players.findProfile(playerId, season)
                .orElseThrow(() -> new ResourceNotFoundException("PLAYER", playerId));
            List<ArchetypeShare> archetypes = archetypes(profile);
            Map<Long, TeamDisplayRecord> teams = displayTeams(new SqliteTeamRepository(connection).findAllDisplayData());
            List<PlayerSeasonRow> stats = new SqlitePlayerGameStatsRepository(connection).findSeasonTotals(playerId).stream()
                .map(row -> playerSeasonRow(row, teams.get(row.teamId())))
                .toList();
            return new PlayerPageResponse(playerRef(profile), new PlayerBio(profile.nationality(), profile.birthDate(),
                profile.birthplaceCity(), profile.birthplaceRegion(), profile.heightCm(), profile.weightKg(),
                profile.handedness(), profile.primaryPosition(), profile.secondaryPosition(), profile.jerseyNumber(),
                profile.ovr()), archetypes, List.copyOf(stats));
        } catch (SQLException e) {
            throw new LeagueNotFoundException(id);
        }
    }

    private static ScheduleRow scheduleRow(ScheduleGameRecord scheduled, GameRecord result,
            Map<Long, TeamDisplayRecord> teams) {
        return new ScheduleRow(scheduled.id(), scheduled.date(), scheduled.phase(), scheduled.startSlot(),
            teamRef(teams, scheduled.homeTeamId()), teamRef(teams, scheduled.awayTeamId()),
            result == null ? "SCHEDULED" : "FINAL", result == null ? null : result.homeGoals(),
            result == null ? null : result.awayGoals(), result != null && result.wentToOvertime(),
            result != null && result.wentToShootout());
    }

    private static PlayerSeasonRow playerSeasonRow(PlayerSeasonStatsRecord row, TeamDisplayRecord team) {
        if (team == null) throw new IllegalStateException("player stats refer to an unknown team " + row.teamId());
        double savePercentage = row.shotsAgainst() == 0 ? 0.0 : (double) row.saves() / row.shotsAgainst();
        return new PlayerSeasonRow(row.season(), teamRef(team), "NHL", row.gamesPlayed(), row.goals(), row.assists(),
            row.points(), row.plusMinus(), row.wins(), row.losses(), row.overtimeLosses(), row.saves(),
            row.shotsAgainst(), savePercentage);
    }

    private static RosterPlayerRow rosterPlayer(PlayerProfileRecord profile, RosterSlotRecord slot) {
        return new RosterPlayerRow(profile.playerId(), profile.firstName(), profile.lastName(),
            profile.firstName() + " " + profile.lastName(), profile.nationality(), profile.primaryPosition(), profile.jerseyNumber(),
            slot.status().name(), profile.ovr(), archetypes(profile), slot.capHitProxy());
    }

    private static List<ArchetypeShare> archetypes(PlayerProfileRecord profile) {
        List<ArchetypeShare> result = new ArrayList<>(2);
        if (profile.dominantArchetype() != null) result.add(new ArchetypeShare(profile.dominantArchetype(), profile.dominantWeight()));
        if (profile.secondaryArchetype() != null && profile.secondaryWeight() > 0) {
            result.add(new ArchetypeShare(profile.secondaryArchetype(), profile.secondaryWeight()));
        }
        return List.copyOf(result);
    }

    private static PlayerRef playerRef(SqlitePlayerRepository players, long playerId, int season) {
        return playerRef(players.findProfile(playerId, season)
            .orElseThrow(() -> new ResourceNotFoundException("PLAYER", playerId)));
    }

    private static PlayerRef playerRef(PlayerProfileRecord player) {
        return new PlayerRef(player.playerId(), player.firstName() + " " + player.lastName(), player.primaryPosition(), player.nationality());
    }

    private static String periodLabel(int period, String phase) {
        if (period == 1) return "1st";
        if (period == 2) return "2nd";
        if (period == 3) return "3rd";
        return phase.equals("PLAYOFF") ? "OT " + (period - 3) : "OT";
    }

    private static String periodTime(GoalEvent goal, String phase) {
        int length = goal.period() <= 3 || phase.equals("PLAYOFF") ? 1200 : 300;
        int elapsed = Math.max(0, length - goal.secondsRemaining());
        return String.format(java.util.Locale.ROOT, "%d:%02d", elapsed / 60, elapsed % 60);
    }

    private static TeamRef teamRef(Map<Long, TeamDisplayRecord> teams, long teamId) {
        TeamDisplayRecord team = teams.get(teamId);
        if (team == null) throw new IllegalStateException("unknown team " + teamId);
        return teamRef(team);
    }

    private static TeamRef teamRef(TeamDisplayRecord team) {
        return new TeamRef(team.teamId(), team.abbreviation(), team.name());
    }

    private static int positionSort(String position) {
        return switch (position) { case "C" -> 0; case "LW", "L" -> 1; case "RW", "R" -> 2; case "D" -> 3; case "G" -> 4; default -> 5; };
    }

    private static Map<Long, TeamDisplayRecord> displayTeams(List<TeamDisplayRecord> values) {
        Map<Long, TeamDisplayRecord> result = new HashMap<>();
        values.forEach(team -> result.put(team.teamId(), team));
        return result;
    }

    private static LeagueRecord requireLeague(Connection connection, String id) {
        return new SqliteLeagueRepository(connection).find().orElseThrow(() -> new LeagueNotFoundException(id));
    }

    private Path resolve(String id) {
        validateId(id);
        Path root = savesDirectory.toAbsolutePath().normalize();
        Path file = root.resolve(id + ".sqlite").normalize();
        if (!file.startsWith(root)) throw new IllegalArgumentException("Invalid league id.");
        try {
            if (Files.exists(root)) root = root.toRealPath();
            file = root.resolve(id + ".sqlite").normalize();
            if (!file.startsWith(root) || Files.isSymbolicLink(file)) {
                throw new IllegalArgumentException("League save path is outside the configured saves directory.");
            }
            if (Files.exists(file) && !file.toRealPath().startsWith(root)) {
                throw new IllegalArgumentException("League save path is outside the configured saves directory.");
            }
            return file;
        } catch (IOException e) {
            throw new IllegalArgumentException("Could not safely resolve league save path.", e);
        }
    }

    private static void validateId(String id) {
        if (id == null || !SAFE_ID.matcher(id).matches()) {
            throw new IllegalArgumentException("League names and IDs may contain only letters, digits, hyphens, and underscores.");
        }
    }

    private static Connection readOnly(Path path) throws SQLException {
        if (!Files.isRegularFile(path)) throw new SQLException("Save does not exist");
        Connection connection = java.sql.DriverManager.getConnection("jdbc:sqlite:file:" + path.toAbsolutePath() + "?mode=ro");
        try (var statement = connection.createStatement()) {
            statement.execute("PRAGMA query_only = ON");
            statement.execute("PRAGMA foreign_keys = ON");
        }
        return connection;
    }

    private static LeagueSummary summary(String id, LeagueRecord league, CalendarStateRecord calendar) {
        return new LeagueSummary(id, league.name(), calendar.seasonYear(), calendar.currentDate(),
            calendar.phase().name(), league.seed());
    }

    public record LeagueSummary(String id, String name, int season, LocalDate currentDate, String phase, long seed) {}
    public record StandingRow(int rank, long teamId, String abbreviation, String name, String conference, String division,
            int gp, int wins, int losses, int otLosses, int points, int goalsFor, int goalsAgainst,
            int regulationWins, int regulationOvertimeWins, double headToHeadPointsPercentage,
            int l10Wins, int l10Losses, int l10OtLosses) {}
    public record StandingsResponse(int season, LocalDate currentDate, String phase, List<StandingRow> teams) {}
    public record TeamRef(long teamId, String abbreviation, String name) {}
    public record ScheduleRow(long gameId, LocalDate date, String phase, String startSlot,
            TeamRef home, TeamRef away, String status, Integer homeScore, Integer awayScore,
            boolean wentToOvertime, boolean wentToShootout) {}
    public record ScheduleResponse(int season, List<ScheduleRow> games) {}
    public record PlayerRef(long playerId, String name, String position, String nationality) {}
    public record ScoringRow(int period, String periodLabel, String time, TeamRef scoringTeam,
            PlayerRef scorer, List<PlayerRef> assists, String strength) {}
    public record ThreeStarRow(int rank, long playerId, String name, String position, String nationality, boolean goalie,
            TeamRef team, double score) {}
    public record GameSummaryResponse(long gameId, LocalDate date, String phase, TeamRef home, TeamRef away,
            int homeScore, int awayScore, boolean wentToOvertime, boolean wentToShootout,
            List<ScoringRow> scoring, List<ThreeStarRow> threeStars) {}
    public record ArchetypeShare(String name, double share) {}
    public record RosterPlayerRow(long playerId, String firstName, String lastName, String name, String nationality, String position,
            int jerseyNumber, String status, Integer ovr, List<ArchetypeShare> archetypes, Double capHitProxy) {}
    public record TeamRosterResponse(TeamRef team, int season, List<RosterPlayerRow> players) {}
    public record SeasonStatsResponse(int season, List<SkaterStatsRow> skaters, List<GoalieStatsRow> goalies, List<TeamStatsRow> teams) {}
    public record SkaterStatsRow(long playerId, String name, String nationality, String position, long teamId,
            String team, int gp, int goals, int assists, int points, int plusMinus, int pim, int shots,
            double shootingPercentage, double toiPerGameMinutes, int ppPoints, int shPoints, int hits, int blocks) {}
    public record GoalieStatsRow(long playerId, String name, String nationality, long teamId, String team, int gp,
            int starts, int wins, int losses, int overtimeLosses, double savePercentage, double gaa, int shutouts) {}
    public record TeamStatsRow(long teamId, String abbreviation, String name, int gp, int points, int goalsFor,
            int goalsAgainst, double powerPlayPercentage, double penaltyKillPercentage,
            double shotsForPerGame, double shotsAgainstPerGame) {}
    public record PlayerBio(String nationality, LocalDate birthDate, String birthplaceCity, String birthplaceRegion,
            int heightCm, int weightKg, String shoots, String position, String secondaryPosition, int jerseyNumber,
            Integer ovr) {}
    public record PlayerSeasonRow(int season, TeamRef team, String league, int games, int goals, int assists,
            int points, int plusMinus, int wins, int losses, int overtimeLosses, int saves, int shotsAgainst,
            double savePercentage) {}
    public record PlayerPageResponse(PlayerRef player, PlayerBio bio, List<ArchetypeShare> archetypes,
            List<PlayerSeasonRow> seasonStats) {}
}
