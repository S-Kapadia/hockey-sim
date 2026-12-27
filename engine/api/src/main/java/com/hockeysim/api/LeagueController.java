package com.hockeysim.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/leagues")
public class LeagueController {
    private final LeagueService leagues;
    private final SimulationCoordinator simulations;
    public LeagueController(LeagueService leagues, SimulationCoordinator simulations) {
        this.leagues = leagues;
        this.simulations = simulations;
    }

    @GetMapping
    public LeagueList list() { return new LeagueList(leagues.list()); }

    @PostMapping
    public LeagueService.LeagueSummary create(@RequestBody CreateLeagueRequest request) {
        return leagues.create(request.name(), request.seed());
    }

    @GetMapping("/{leagueId}")
    public LeagueService.LeagueSummary open(@PathVariable String leagueId) { return leagues.open(leagueId); }

    @PostMapping("/{leagueId}/open")
    public LeagueService.LeagueSummary openForSimulation(@PathVariable String leagueId) {
        return leagues.openForSimulation(leagueId);
    }

    @GetMapping("/{leagueId}/standings")
    public LeagueService.StandingsResponse standings(@PathVariable String leagueId,
            @RequestParam(required = false) Integer season) {
        int selectedSeason = season == null ? leagues.open(leagueId).season() : season;
        return leagues.standings(leagueId, selectedSeason);
    }

    @GetMapping("/{leagueId}/schedule")
    public LeagueService.ScheduleResponse schedule(@PathVariable String leagueId,
            @RequestParam(required = false) Integer season,
            @RequestParam(required = false) Long teamId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to) {
        int selectedSeason = season == null ? leagues.open(leagueId).season() : season;
        return leagues.schedule(leagueId, selectedSeason, teamId, from, to);
    }

    @GetMapping("/{leagueId}/games/{gameId}")
    public LeagueService.GameSummaryResponse gameSummary(@PathVariable String leagueId, @PathVariable long gameId) {
        return leagues.gameSummary(leagueId, gameId);
    }

    @GetMapping("/{leagueId}/teams/{teamId}/roster")
    public LeagueService.TeamRosterResponse teamRoster(@PathVariable String leagueId, @PathVariable long teamId,
            @RequestParam(required = false) Integer season) {
        int selectedSeason = season == null ? leagues.open(leagueId).season() : season;
        return leagues.teamRoster(leagueId, teamId, selectedSeason);
    }

    @GetMapping("/{leagueId}/stats")
    public LeagueService.SeasonStatsResponse seasonStats(@PathVariable String leagueId,
            @RequestParam(required = false) Integer season) {
        int selectedSeason = season == null ? leagues.open(leagueId).season() : season;
        return leagues.seasonStats(leagueId, selectedSeason);
    }

    @GetMapping("/{leagueId}/players/{playerId}")
    public LeagueService.PlayerPageResponse playerPage(@PathVariable String leagueId, @PathVariable long playerId,
            @RequestParam(required = false) Integer season) {
        return leagues.playerPage(leagueId, playerId, season);
    }

    @PostMapping("/{leagueId}/simulation")
    public SimulationCoordinator.Progress startSimulation(@PathVariable String leagueId,
            @RequestBody StartSimulationRequest request) {
        if (request == null) throw new IllegalArgumentException("operation is required");
        if (request.operation() == null) throw new IllegalArgumentException("operation is required");
        SimulationCoordinator.Operation operation;
        try {
            operation = SimulationCoordinator.Operation.valueOf(request.operation());
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("operation must be DAY, WEEK, REGULAR_SEASON, or PLAYOFFS", exception);
        }
        return simulations.start(leagueId, operation);
    }

    @GetMapping("/{leagueId}/simulation")
    public SimulationCoordinator.Progress simulationProgress(@PathVariable String leagueId) {
        return simulations.progress(leagueId);
    }

    public record LeagueList(java.util.List<LeagueService.LeagueSummary> leagues) {}
    public record CreateLeagueRequest(String name, long seed) {}
    public record StartSimulationRequest(String operation) {}
}
