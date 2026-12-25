package com.hockeysim.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/leagues")
public class LeagueController {
    private final LeagueService leagues;
    public LeagueController(LeagueService leagues) { this.leagues = leagues; }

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

    public record LeagueList(java.util.List<LeagueService.LeagueSummary> leagues) {}
    public record CreateLeagueRequest(String name, long seed) {}
}
