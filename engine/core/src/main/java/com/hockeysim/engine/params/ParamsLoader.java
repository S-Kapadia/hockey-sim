package com.hockeysim.engine.params;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

public final class ParamsLoader {
    private static final ObjectMapper JSON = new ObjectMapper();
    private ParamsLoader() {}

    public static Params load(Path paramsDir) {
        Path leagueRulesFile = paramsDir.resolve("authored/league_rules.toml");
        Path baseRatesFile = paramsDir.resolve("fitted/base_rates.json");
        Path archetypeShapesFile = paramsDir.resolve("authored/archetype_shapes.toml");
        Path compositeWeightsFile = paramsDir.resolve("authored/composite_weights.toml");
        Path ovrWeightsFile = paramsDir.resolve("authored/ovr_weights.toml");
        Path traitsFile = paramsDir.resolve("authored/traits.toml");
        Path jerseyNumbersFile = paramsDir.resolve("authored/jersey_numbers.toml");
        Path rivalriesFile = paramsDir.resolve("authored/rivalries.toml");
        Path parodyNamesFile = paramsDir.resolve("authored/parody_names.toml");
        Path draftValueProxyFile = paramsDir.resolve("authored/draft_value_proxy.toml");
        Path faPoolFile = paramsDir.resolve("authored/fa_pool.toml");
        Path sizeSpreadFile = paramsDir.resolve("authored/size_spread.toml");
        Path archetypeSharesFile = paramsDir.resolve("authored/archetype_shares.toml");
        Path tendencyTiltsFile = paramsDir.resolve("authored/tendency_tilts.toml");
        Path draftAgeTargetsFile = paramsDir.resolve("authored/draft_age_targets.toml");
        Path demographicsFile = paramsDir.resolve("fitted/demographics.json");
        Path conferenceDivisionsFile = paramsDir.resolve("fitted/conference_divisions_2026-27.json");
        Path rosterTemplatesFile = paramsDir.resolve("fitted/roster_templates_2026-27.json");
        Path prospectPoolsFile = paramsDir.resolve("fitted/prospect_pools_2026-27.json");
        Path realPlayerNamesFile = paramsDir.resolve("fitted/real_player_names.json");
        Path gamePlayFile = paramsDir.resolve("tuned/gameplay.toml");
        Path saveZoneMixFile = paramsDir.resolve("authored/save_zone_mix.toml");
        Path seasonScheduleFile = paramsDir.resolve("authored/season_schedule.toml");
        Path injuryDurationFile = paramsDir.resolve("authored/injury_duration.toml");
        Path versionFile = paramsDir.resolve("VERSION");

        LeagueRulesParams leagueRules = LeagueRulesParams.fromToml(parseToml(leagueRulesFile));
        BaseRatesParams baseRates = BaseRatesParams.fromJson(parseJson(baseRatesFile));
        ArchetypeShapesParams archetypeShapes = ArchetypeShapesParams.fromToml(parseToml(archetypeShapesFile));
        CompositeWeightsParams compositeWeights = CompositeWeightsParams.fromToml(parseToml(compositeWeightsFile));
        OvrWeightsParams ovrWeights = OvrWeightsParams.fromToml(parseToml(ovrWeightsFile));
        TraitsParams traits = TraitsParams.fromToml(parseToml(traitsFile));
        JerseyNumbersParams jerseyNumbers = JerseyNumbersParams.fromToml(parseToml(jerseyNumbersFile));
        DraftValueProxyParams draftValueProxy = DraftValueProxyParams.fromToml(parseToml(draftValueProxyFile));
        FaPoolParams faPool = FaPoolParams.fromToml(parseToml(faPoolFile));
        SizeSpreadParams sizeSpread = SizeSpreadParams.fromToml(parseToml(sizeSpreadFile));
        ArchetypeSharesParams archetypeShares = ArchetypeSharesParams.fromToml(parseToml(archetypeSharesFile));
        TendencyTiltsParams tendencyTilts = TendencyTiltsParams.fromToml(parseToml(tendencyTiltsFile));
        DraftAgeTargetsParams draftAgeTargets = DraftAgeTargetsParams.fromToml(parseToml(draftAgeTargetsFile));
        DemographicsParams demographics = DemographicsParams.lazy(demographicsFile);
        // conferenceDivisions loads before rivalries -- rivalries validates its
        // team abbreviations against this file's 32 real abbreviations (decision 22).
        ConferenceDivisionsParams conferenceDivisions =
            ConferenceDivisionsParams.fromJson(parseJson(conferenceDivisionsFile));
        Set<String> realAbbrevs = conferenceDivisions.teams().stream()
            .map(ConferenceDivisionsParams.TeamAlignment::abbrev)
            .collect(Collectors.toUnmodifiableSet());
        RivalriesParams rivalries = RivalriesParams.fromToml(parseToml(rivalriesFile), realAbbrevs);
        // parodyNames loads after conferenceDivisions too -- validated against the
        // same realAbbrevs set, same reasoning as rivalries (decision 22).
        ParodyNamesParams parodyNames = ParodyNamesParams.fromToml(parseToml(parodyNamesFile), realAbbrevs);
        RosterTemplatesParams rosterTemplates = RosterTemplatesParams.fromJson(parseJson(rosterTemplatesFile));
        ProspectPoolsParams prospectPools = ProspectPoolsParams.fromJson(parseJson(prospectPoolsFile));
        RealPlayerNamesParams realPlayerNames = RealPlayerNamesParams.lazy(realPlayerNamesFile);
        GamePlayParams gamePlay = GamePlayParams.fromToml(parseToml(gamePlayFile));
        SaveZoneMixParams saveZoneMix = SaveZoneMixParams.fromToml(parseToml(saveZoneMixFile));
        SeasonScheduleParams seasonSchedule = SeasonScheduleParams.fromToml(parseToml(seasonScheduleFile));
        InjuryDurationParams injuryDuration = InjuryDurationParams.fromToml(parseToml(injuryDurationFile));

        String version = readVersion(versionFile);
        ParamsVersion paramsVersion = ParamsVersion.compute(version, paramsDir, List.of(
            leagueRulesFile, baseRatesFile, archetypeShapesFile, compositeWeightsFile, ovrWeightsFile,
            traitsFile, jerseyNumbersFile, rivalriesFile, draftValueProxyFile, faPoolFile, sizeSpreadFile,
            archetypeSharesFile, tendencyTiltsFile, draftAgeTargetsFile,
            demographicsFile, conferenceDivisionsFile, parodyNamesFile, rosterTemplatesFile, prospectPoolsFile,
            realPlayerNamesFile, gamePlayFile, saveZoneMixFile, seasonScheduleFile, injuryDurationFile));

        return new Params(
            leagueRules, baseRates, archetypeShapes, compositeWeights, ovrWeights, traits, jerseyNumbers,
            rivalries, draftValueProxy, faPool, sizeSpread, archetypeShares, tendencyTilts, draftAgeTargets,
            demographics, conferenceDivisions, parodyNames, rosterTemplates, prospectPools, realPlayerNames, saveZoneMix,
            gamePlay, seasonSchedule, injuryDuration,
            paramsVersion);
    }

    private static TomlParseResult parseToml(Path file) {
        TomlParseResult toml;
        try {
            toml = Toml.parse(file);
        } catch (IOException e) {
            throw new ParamsException("failed to read " + file + ": " + e.getMessage(), e);
        }
        if (toml.hasErrors()) {
            throw new ParamsException("invalid TOML in " + file + ": " + toml.errors());
        }
        return toml;
    }

    private static JsonNode parseJson(Path file) {
        try {
            return JSON.readTree(file.toFile());
        } catch (IOException e) {
            throw new ParamsException("failed to read " + file + ": " + e.getMessage(), e);
        }
    }

    private static String readVersion(Path versionFile) {
        try {
            return Files.readString(versionFile).strip();
        } catch (IOException e) {
            throw new ParamsException("failed to read " + versionFile + ": " + e.getMessage(), e);
        }
    }
}
