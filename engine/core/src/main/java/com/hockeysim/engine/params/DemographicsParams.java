package com.hockeysim.engine.params;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public record DemographicsParams(
        Map<String, Double> nationalityShare,
        Map<String, Double> heightCmByPosition,
        Map<String, Double> weightKgByPosition,
        Map<Integer, Double> birthMonthShare,
        Map<String, Double> shootsLeftShareByPosition,
        double goalieCatchesRightShare,
        Map<String, CountryNames> namesAndBirthplacesByCountry) {

    public record WeightedName(String name, int count) {}

    public record Birthplace(String city, String stateOrProvince, int count) {}

    public record CountryNames(List<WeightedName> firstNames, List<WeightedName> lastNames, List<Birthplace> birthplaces) {}

    public static DemographicsParams fromJson(JsonNode root) {
        Map<String, Double> nationalityShare = centralMapRatio(require(root, "nationality_share"));

        JsonNode hw = require(root, "height_weight_by_position");
        Map<String, Double> height = centralMapUnbounded(require(hw, "height_cm_mean"));
        Map<String, Double> weight = centralMapUnbounded(require(hw, "weight_kg_mean"));

        Map<Integer, Double> birthMonth = new java.util.LinkedHashMap<>();
        JsonNode monthNode = require(root, "birth_month_distribution");
        java.util.Iterator<String> monthKeys = monthNode.fieldNames();
        while (monthKeys.hasNext()) {
            String key = monthKeys.next();
            int monthNum;
            try {
                monthNum = Integer.parseInt(key);
            } catch (NumberFormatException e) {
                throw new ParamsException("demographics: birth month key '" + key + "' is not a valid integer");
            }
            if (monthNum < 1 || monthNum > 12) {
                throw new ParamsException("demographics: birth month key '" + key + "' must be between 1 and 12");
            }
            birthMonth.put(monthNum, requireCentralRatio(monthNode.get(key), key));
        }
        if (birthMonth.size() != 12) {
            throw new ParamsException("demographics: birth_month_distribution must have all 12 months");
        }

        JsonNode handedness = require(root, "handedness_by_position");
        Map<String, Double> shootsLeft = centralMapRatio(require(handedness, "skater_shoots_left_share_by_position"));
        double catchesRight = requireCentralRatio(
            require(require(handedness, "goalie_catches_right_share"), "all"), "goalie_catches_right_share.all");

        Map<String, CountryNames> names = new java.util.LinkedHashMap<>();
        JsonNode namesRoot = require(root, "names_and_birthplaces_by_country");
        java.util.Iterator<String> countries = namesRoot.fieldNames();
        while (countries.hasNext()) {
            String country = countries.next();
            JsonNode countryNode = namesRoot.get(country);
            names.put(country, new CountryNames(
                weightedNames(countryNode, "first_names"),
                weightedNames(countryNode, "last_names"),
                birthplaces(countryNode)));
        }

        return new DemographicsParams(
            nationalityShare, height, weight, Map.copyOf(birthMonth), shootsLeft, catchesRight, Map.copyOf(names));
    }

    private static Map<String, Double> centralMapRatio(JsonNode node) {
        Map<String, Double> result = new java.util.LinkedHashMap<>();
        java.util.Iterator<String> keys = node.fieldNames();
        while (keys.hasNext()) {
            String key = keys.next();
            result.put(key, requireCentralRatio(node.get(key), key));
        }
        return Map.copyOf(result);
    }

    private static Map<String, Double> centralMapUnbounded(JsonNode node) {
        Map<String, Double> result = new java.util.LinkedHashMap<>();
        java.util.Iterator<String> keys = node.fieldNames();
        while (keys.hasNext()) {
            String key = keys.next();
            result.put(key, requireCentralUnbounded(node.get(key), key));
        }
        return Map.copyOf(result);
    }

    private static double requireCentralRatio(JsonNode entry, String key) {
        JsonNode central = entry.get("central");
        if (central == null || !central.isNumber()) {
            throw new ParamsException("demographics: '" + key + "' missing numeric 'central'");
        }
        double value = central.asDouble();
        if (value < 0 || value > 1) {
            throw new ParamsException("demographics: '" + key + "'.central must be in [0,1], got " + value);
        }
        return value;
    }

    private static double requireCentralUnbounded(JsonNode entry, String key) {
        JsonNode central = entry.get("central");
        if (central == null || !central.isNumber()) {
            throw new ParamsException("demographics: '" + key + "' missing numeric 'central'");
        }
        return central.asDouble();
    }

    private static List<WeightedName> weightedNames(JsonNode countryNode, String field) {
        List<WeightedName> result = new ArrayList<>();
        for (JsonNode entry : require(countryNode, field)) {
            String name = entry.get("name").asText();
            int count = entry.get("count").asInt();
            if (count <= 0) {
                throw new ParamsException("demographics: '" + field + "' entry '" + name + "' has non-positive count");
            }
            result.add(new WeightedName(name, count));
        }
        if (result.isEmpty()) {
            throw new ParamsException("demographics: '" + field + "' is empty");
        }
        return List.copyOf(result);
    }

    private static List<Birthplace> birthplaces(JsonNode countryNode) {
        List<Birthplace> result = new ArrayList<>();
        for (JsonNode entry : require(countryNode, "birthplaces")) {
            result.add(new Birthplace(
                entry.get("city").asText(), entry.get("state_province").asText(), entry.get("count").asInt()));
        }
        if (result.isEmpty()) {
            throw new ParamsException("demographics: 'birthplaces' is empty");
        }
        return List.copyOf(result);
    }

    private static JsonNode require(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            throw new ParamsException("demographics: missing required field '" + field + "'");
        }
        return value;
    }
}
