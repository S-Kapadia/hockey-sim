package com.hockeysim.engine.generate;

import com.hockeysim.engine.model.*;
import com.hockeysim.engine.params.*;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.rng.Subsystem;
import com.hockeysim.engine.storage.*;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

public final class YearOneLeagueBuilder {
    public record BuildSummary(
        int teamCount, int rosteredPlayerCount, int prospectCount, int faPoolCount, int rivalryCount) {}

    private YearOneLeagueBuilder() {}

    public static BuildSummary build(Connection connection, Params params, int startSeason, RngStreams rngStreams) {
        try {
            connection.setAutoCommit(false);
            BuildSummary summary = buildInTransaction(connection, params, startSeason, rngStreams);
            connection.commit();
            return summary;
        } catch (SQLException e) {
            rollbackQuietly(connection);
            throw new StorageException("failed to build the Year 1 league", e);
        } catch (RuntimeException e) {
            rollbackQuietly(connection);
            throw e;
        } finally {
            setAutoCommitQuietly(connection);
        }
    }

    private static BuildSummary buildInTransaction(
            Connection connection, Params params, int startSeason, RngStreams rngStreams) throws SQLException {
        TeamRepository teamRepository = new SqliteTeamRepository(connection);
        PlayerRepository playerRepository = new SqlitePlayerRepository(connection);
        RosterSlotRepository rosterSlotRepository = new SqliteRosterSlotRepository(connection);
        ProspectPoolRepository prospectPoolRepository = new SqliteProspectPoolRepository(connection);
        FreeAgentRepository freeAgentRepository = new SqliteFreeAgentRepository(connection);
        RivalryRepository rivalryRepository = new SqliteRivalryRepository(connection);

        // Task C5 follow-up fix: the union of every real roster-template and
        // prospect-pool full name (lowercased), computed once and threaded
        // through every generator call below (rostered, prospect, and FA
        // pool) so NameSampler.sampleExcluding can make the
        // no-real-identity-leak invariant an actual production guarantee
        // rather than a statistical tolerance.
        Set<String> excludedFullNamesLowercase = new HashSet<>(params.realPlayerNames().fullNamesLowercase());
        for (var slots : params.rosterTemplates().teams().values()) {
            for (RosterTemplatesParams.RosterSlot slot : slots) {
                excludedFullNamesLowercase.add(RealPlayerNamesParams.normalize(slot.name()));
            }
        }
        for (var slots : params.prospectPools().teams().values()) {
            for (ProspectPoolsParams.ProspectSlot slot : slots) {
                excludedFullNamesLowercase.add(RealPlayerNamesParams.normalize(slot.firstName() + " " + slot.lastName()));
            }
        }

        // Decision 18: teams processed in a fixed sorted order -- each team's
        // RNG stream is keyed by its abbreviation, so the result does not
        // actually depend on this order, but build logic iterates
        // deterministically anyway for readable logs/diffs.
        List<String> sortedAbbrevs = params.conferenceDivisions().teams().stream()
            .map(ConferenceDivisionsParams.TeamAlignment::abbrev).sorted().toList();

        List<TeamRecord> teamRecords = params.conferenceDivisions().teams().stream()
            .sorted((a, b) -> a.abbrev().compareTo(b.abbrev()))
            .map(t -> new TeamRecord(t.abbrev(), params.parodyNames().name(t.abbrev()), t.conference(), t.division()))
            .toList();
        teamRepository.saveAll(teamRecords);

        int rosteredCount = 0;
        int prospectCount = 0;
        for (String abbrev : sortedAbbrevs) {
            long teamId = teamRepository.findIdByAbbrev(abbrev);

            RandomGenerator rosterRng = rngStreams.stream(Subsystem.PLAYER_GENERATION, startSeason, "team:" + abbrev);
            List<RosterTemplatesParams.RosterSlot> slots = new java.util.ArrayList<>(params.rosterTemplates().teams().get(abbrev));
            List<GeneratedPlayer> rosterPlayers = new java.util.ArrayList<>();
            for (var slot : slots) {
                GeneratedPlayer player = SlotMatcher.matchRosterSlot(
                    slot, startSeason, rosterRng, params, excludedFullNamesLowercase);
                claimGeneratedName(player, excludedFullNamesLowercase);
                rosterPlayers.add(player);
            }
            // A small number of source rosters contain only 22 players. Add
            // one deterministic depth skater so the initial active roster is
            // complete without changing source players or their RNG draws.
            RandomGenerator depthRng = rngStreams.stream(Subsystem.PLAYER_GENERATION, startSeason, "depth:" + abbrev);
            while (rosterPlayers.size() < 23) {
                long goalies = rosterPlayers.stream().filter(p -> p.identity().primaryPosition() == Position.G).count();
                long defensemen = rosterPlayers.stream().filter(p -> p.identity().primaryPosition() == Position.D).count();
                String position = goalies < 2 ? "G" : defensemen < 7 ? "D" : "C";
                var depthSlot = new RosterTemplatesParams.RosterSlot(null, "Generated depth", position, 23,
                    position.equals("G") ? "AHL and junior depth" : "AHL and junior", 0.0, null, null, false,
                    null, 0.0, null, 0.0, null);
                GeneratedPlayer player = SlotMatcher.matchRosterSlot(
                    depthSlot, startSeason, depthRng, params, excludedFullNamesLowercase);
                claimGeneratedName(player, excludedFullNamesLowercase);
                slots.add(depthSlot);
                rosterPlayers.add(player);
            }
            rosterPlayers = resolveJerseyNumberConflicts(rosterPlayers, rosterRng, params.jerseyNumbers());

            Map<GeneratedPlayer, RosterStatus> statuses = ActiveRosterSelector.select(rosterPlayers);
            for (int i = 0; i < rosterPlayers.size(); i++) {
                GeneratedPlayer player = rosterPlayers.get(i);
                // Decision (2026-12-17 review): store the real template's
                // cap_hit_proxy when available -- it's always null in this
                // season's source data (no contracts scraped yet, doc 11/13),
                // but the column and the plumbing are correct for when it
                // isn't. slots and rosterPlayers stay index-aligned because
                // both are built by iterating the same `slots` list in order,
                // and resolveJerseyNumberConflicts preserves input order (it
                // writes into a `resolved` array by original index, not by
                // iteration order).
                long playerId = playerRepository.save(player, startSeason, params.compositeWeights(), params.ovrWeights());
                rosterSlotRepository.assign(teamId, playerId, statuses.get(player), slots.get(i).capHitProxy());
                rosteredCount++;
            }

            RandomGenerator poolRng = rngStreams.stream(Subsystem.PLAYER_GENERATION, startSeason, "pool:" + abbrev);
            List<ProspectPoolsParams.ProspectSlot> poolSlots = params.prospectPools().teams().get(abbrev);
            for (var slot : poolSlots) {
                GeneratedPlayer prospect = SlotMatcher.matchProspectSlot(
                    slot, startSeason, poolRng, params, excludedFullNamesLowercase);
                claimGeneratedName(prospect, excludedFullNamesLowercase);
                long playerId = playerRepository.save(
                    prospect, startSeason, params.compositeWeights(), params.ovrWeights());
                prospectPoolRepository.add(teamId, playerId);
                prospectCount++;
            }
        }

        int faCount = buildFaPool(playerRepository, freeAgentRepository, params, startSeason, rngStreams, excludedFullNamesLowercase);

        List<RivalryRecord> rivalryRecords = params.rivalries().rivalries().stream()
            .map(r -> new RivalryRecord(
                teamRepository.findIdByAbbrev(r.teamA()), teamRepository.findIdByAbbrev(r.teamB()),
                r.strength(), r.label()))
            .toList();
        rivalryRepository.saveAll(rivalryRecords);

        return new BuildSummary(teamRecords.size(), rosteredCount, prospectCount, faCount, rivalryRecords.size());
    }

    private static int buildFaPool(
            PlayerRepository playerRepository, FreeAgentRepository freeAgents, Params params, int startSeason, RngStreams rngStreams,
            Set<String> excludedFullNamesLowercase) {
        RandomGenerator faRng = rngStreams.stream(Subsystem.PLAYER_GENERATION, startSeason, "fa");
        FaPoolParams fa = params.faPool();
        int count = 0;

        // Verified against Position.values() == [C, LW, RW, D, G] (declared
        // order in Position.java) -- indices 0-3 really are the 4 skater
        // positions with G correctly excluded at index 4. Named explicitly
        // here anyway rather than trusting the ordinal, so a future reorder
        // of the enum can't silently change the FA skater position mix.
        long forwards = params.rosterTemplates().teams().values().stream().flatMap(List::stream)
            .filter(slot -> !Position.normalize(slot.position()).equals(Position.G)
                && !Position.normalize(slot.position()).equals(Position.D)).count();
        long defense = params.rosterTemplates().teams().values().stream().flatMap(List::stream)
            .filter(slot -> Position.normalize(slot.position()).equals(Position.D)).count();
        double defenseShare = (double) defense / (forwards + defense);

        for (int i = 0; i < fa.skaterCount(); i++) {
            Position position = faRng.nextDouble() < defenseShare ? Position.D
                : switch (faRng.nextInt(3)) { case 0 -> Position.C; case 1 -> Position.LW; default -> Position.RW; };
            String tier = weightedTier(fa.skaterTierWeight(), faRng);
            int targetOvr = SkaterTier.valueOf(tier.toUpperCase()).minOvr()
                + faRng.nextInt(SkaterTier.valueOf(tier.toUpperCase()).maxOvr()
                    - SkaterTier.valueOf(tier.toUpperCase()).minOvr() + 1);
            int age = fa.minAge() + faRng.nextInt(fa.maxAge() - fa.minAge() + 1);
            if (age >= 23) targetOvr = Math.max(40, targetOvr);
            GeneratedPlayer player;
            do {
                player = PlayerGenerator.generateSkater(
                    position, age, targetOvr, startSeason, null, null, null, null,
                    excludedFullNamesLowercase, faRng, params);
            } while (age >= 23 && player.ovr() < 40);
            freeAgents.add(playerRepository.save(player, startSeason, params.compositeWeights(), params.ovrWeights()));
            claimGeneratedName(player, excludedFullNamesLowercase);
            count++;
        }
        for (int i = 0; i < fa.goalieCount(); i++) {
            String tier = weightedTier(fa.goalieTierWeight(), faRng);
            int targetOvr = GoalieTier.valueOf(tier.toUpperCase()).minOvr()
                + faRng.nextInt(GoalieTier.valueOf(tier.toUpperCase()).maxOvr()
                    - GoalieTier.valueOf(tier.toUpperCase()).minOvr() + 1);
            int age = fa.minAge() + faRng.nextInt(fa.maxAge() - fa.minAge() + 1);
            if (age >= 23) targetOvr = Math.max(45, targetOvr);
            GeneratedPlayer player;
            do {
                player = PlayerGenerator.generateGoalie(
                    age, targetOvr, startSeason, null, null, null, null,
                    excludedFullNamesLowercase, faRng, params);
            } while (age >= 23 && player.ovr() < 45);
            freeAgents.add(playerRepository.save(player, startSeason, params.compositeWeights(), params.ovrWeights()));
            claimGeneratedName(player, excludedFullNamesLowercase);
            count++;
        }
        return count;
    }

    private static String weightedTier(Map<String, Double> weights, RandomGenerator rng) {
        double total = weights.values().stream().mapToDouble(Double::doubleValue).sum();
        double roll = rng.nextDouble() * total;
        double cumulative = 0;
        for (var entry : weights.entrySet()) {
            cumulative += entry.getValue();
            if (roll < cumulative) {
                return entry.getKey();
            }
        }
        return weights.keySet().iterator().next();
    }

    private static void claimGeneratedName(GeneratedPlayer player, Set<String> excludedNames) {
        String fullName = RealPlayerNamesParams.normalize(
            player.identity().firstName() + " " + player.identity().lastName());
        if (!excludedNames.add(fullName)) {
            throw new IllegalStateException("generated duplicate full name: " + fullName);
        }
    }

    // Doc 07: "conflicts resolved by seniority" -- proxy'd here by OVR rank
    // (highest OVR claims a contested number first) since contracts/tenure
    // don't exist yet. Returns a NEW list (GeneratedPlayer/PlayerIdentity are
    // immutable records) in the SAME order as the input, so callers that
    // zip this against the original `slots` list by index stay aligned.
    //
    // Loop-safety: JerseyNumberAssigner.sample draws from {the popular-number
    // list} union {1..98}, so the number space is at least 98. A roster here
    // has ~20-23 players (real NHL templates, Task A/B data), so the
    // resampling loop (`while (!claimed.add(number))`) can collide at most
    // ~22 times before the set of already-claimed numbers is exhausted of
    // meaningful overlap; it is not literally bounded (two different RNG
    // draws could theoretically repeat a few times in a row) but is
    // practically guaranteed to terminate quickly given 98 >> roster size.
    private static List<GeneratedPlayer> resolveJerseyNumberConflicts(
            List<GeneratedPlayer> roster, RandomGenerator rng, JerseyNumbersParams jerseyNumbers) {
        List<Integer> byOvrDescIndex = new java.util.ArrayList<>();
        for (int i = 0; i < roster.size(); i++) { byOvrDescIndex.add(i); }
        byOvrDescIndex.sort((a, b) -> Integer.compare(roster.get(b).ovr(), roster.get(a).ovr()));

        GeneratedPlayer[] resolved = new GeneratedPlayer[roster.size()];
        var claimed = new java.util.HashSet<Integer>();
        for (int index : byOvrDescIndex) {
            GeneratedPlayer player = roster.get(index);
            int number = player.identity().preferredJerseyNumber();
            while (!claimed.add(number)) {
                number = JerseyNumberAssigner.sample(rng, jerseyNumbers);
            }
            resolved[index] = number == player.identity().preferredJerseyNumber()
                ? player
                : withJerseyNumber(player, number);
        }
        return List.of(resolved);
    }

    private static GeneratedPlayer withJerseyNumber(GeneratedPlayer player, int jerseyNumber) {
        var id = player.identity();
        var newIdentity = new PlayerIdentity(
            id.firstName(), id.lastName(), id.nationality(), id.birthDate(), id.birthplaceCity(), id.birthplaceRegion(),
            id.heightCm(), id.weightKg(), id.handedness(), id.primaryPosition(), id.secondaryPosition(),
            id.secondaryPositionFamiliarity(), jerseyNumber);
        return new GeneratedPlayer(
            newIdentity, player.ratings(), player.archetypeBlend(), player.traits(), player.skaterTendencies(),
            player.goalieTendencies(), player.ceilings(), player.draftInfo(), player.ovr());
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // best effort
        }
    }

    private static void setAutoCommitQuietly(Connection connection) {
        try {
            connection.setAutoCommit(true);
        } catch (SQLException ignored) {
            // best effort
        }
    }
}
