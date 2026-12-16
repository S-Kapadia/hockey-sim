package com.hockeysim.engine.params;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

public final class ParamsLoader {
    private ParamsLoader() {}

    public static Params load(Path paramsDir) {
        Path leagueRulesFile = paramsDir.resolve("authored/league_rules.toml");
        Path baseRatesFile = paramsDir.resolve("fitted/base_rates.json");
        Path versionFile = paramsDir.resolve("VERSION");

        LeagueRulesParams leagueRules = LeagueRulesParams.fromToml(parseToml(leagueRulesFile));
        BaseRatesParams baseRates = BaseRatesParams.fromJson(parseJson(baseRatesFile));
        String version = readVersion(versionFile);
        ParamsVersion paramsVersion =
            ParamsVersion.compute(version, paramsDir, List.of(leagueRulesFile, baseRatesFile));

        return new Params(leagueRules, baseRates, paramsVersion);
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
            return new ObjectMapper().readTree(file.toFile());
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
