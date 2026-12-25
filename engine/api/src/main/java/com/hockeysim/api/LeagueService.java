package com.hockeysim.api;

import com.hockeysim.engine.League;
import com.hockeysim.engine.generate.YearOneLeagueBuilder;
import com.hockeysim.engine.model.LeagueConfig;
import com.hockeysim.engine.ops.SeasonScheduleGenerator;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.storage.CalendarStateRecord;
import com.hockeysim.engine.storage.CalendarStateRepository;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.LeagueRecord;
import com.hockeysim.engine.storage.LeagueRepository;
import com.hockeysim.engine.storage.SqliteCalendarStateRepository;
import com.hockeysim.engine.storage.SqliteLeagueRepository;
import com.hockeysim.engine.storage.SqliteGameRepository;
import com.hockeysim.engine.storage.SqliteTeamRepository;
import com.hockeysim.engine.ops.StandingsService;
import com.hockeysim.engine.ops.TeamStanding;
import com.hockeysim.engine.storage.TeamRecord;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class LeagueService {
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_-]+");
    private final Path savesDirectory;
    private final Path paramsDirectory;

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
                    } catch (SQLException ignored) {
                        // Incomplete or inaccessible files are not valid saves and are omitted.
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
            List<TeamRecord> teamRows = teams.findAll();
            List<TeamStanding> standings = new StandingsService().compute(
                teams.findAllIds(), new SqliteGameRepository(connection).findSeason(season));
            List<StandingRow> rows = new ArrayList<>();
            for (int i = 0; i < standings.size(); i++) {
                TeamStanding standing = standings.get(i);
                TeamRecord team = teamRows.stream().filter(row -> teams.findIdByAbbrev(row.abbrev()) == standing.teamId())
                    .findFirst().orElseThrow();
                rows.add(new StandingRow(i + 1, standing.teamId(), team.abbrev(), team.parodyName(), team.conference(),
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
}
