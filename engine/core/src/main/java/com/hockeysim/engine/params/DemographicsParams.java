package com.hockeysim.engine.params;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.nio.file.Path;
import java.util.function.Supplier;

public final class DemographicsParams {
    private final Map<String, Double> nationalityShare;
    private final Map<String, Double> heightCmByPosition;
    private final Map<String, Double> weightKgByPosition;
    private final Map<Integer, Double> birthMonthShare;
    private final Map<String, Double> shootsLeftShareByPosition;
    private final double goalieCatchesRightShare;
    private final Map<String, CountryNames> namesAndBirthplacesByCountry;
    private final Supplier<DemographicsParams> loader;
    private volatile DemographicsParams cached;

    public DemographicsParams(Map<String, Double> nationalityShare, Map<String, Double> heightCmByPosition,
            Map<String, Double> weightKgByPosition, Map<Integer, Double> birthMonthShare,
            Map<String, Double> shootsLeftShareByPosition, double goalieCatchesRightShare,
            Map<String, CountryNames> namesAndBirthplacesByCountry) {
        this.nationalityShare = nationalityShare; this.heightCmByPosition = heightCmByPosition;
        this.weightKgByPosition = weightKgByPosition; this.birthMonthShare = birthMonthShare;
        this.shootsLeftShareByPosition = shootsLeftShareByPosition;
        this.goalieCatchesRightShare = goalieCatchesRightShare;
        this.namesAndBirthplacesByCountry = namesAndBirthplacesByCountry;
        this.loader = null;
    }

    private DemographicsParams(Supplier<DemographicsParams> loader) {
        this.nationalityShare = null; this.heightCmByPosition = null; this.weightKgByPosition = null;
        this.birthMonthShare = null; this.shootsLeftShareByPosition = null; this.goalieCatchesRightShare = 0;
        this.namesAndBirthplacesByCountry = null; this.loader = loader;
    }

    public static DemographicsParams lazy(Path file) {
        return new DemographicsParams(() -> {
            try { return fromJson(new com.fasterxml.jackson.databind.ObjectMapper().readTree(file.toFile())); }
            catch (java.io.IOException e) { throw new ParamsException("failed to read " + file + ": " + e.getMessage(), e); }
        });
    }

    private DemographicsParams value() {
        if (loader == null) return this;
        DemographicsParams value = cached;
        if (value == null) synchronized (this) { if (cached == null) cached = loader.get(); value = cached; }
        return value;
    }

    public Map<String, Double> nationalityShare() { return value().nationalityShare; }
    public Map<String, Double> heightCmByPosition() { return value().heightCmByPosition; }
    public Map<String, Double> weightKgByPosition() { return value().weightKgByPosition; }
    public Map<Integer, Double> birthMonthShare() { return value().birthMonthShare; }
    public Map<String, Double> shootsLeftShareByPosition() { return value().shootsLeftShareByPosition; }
    public double goalieCatchesRightShare() { return value().goalieCatchesRightShare; }
    public Map<String, CountryNames> namesAndBirthplacesByCountry() { return value().namesAndBirthplacesByCountry; }

    public record WeightedName(String name, int count) {}

    public record Birthplace(String city, String stateOrProvince, int count) {}

    public record NameSet(int weight, List<WeightedName> firstNames, List<WeightedName> lastNames) {}

    public record CountryNames(List<WeightedName> firstNames, List<WeightedName> lastNames,
            List<Birthplace> birthplaces, List<NameSet> nameSets) {
        public CountryNames(List<WeightedName> firstNames, List<WeightedName> lastNames, List<Birthplace> birthplaces) {
            this(firstNames, lastNames, birthplaces, List.of());
        }
    }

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
            if (countryNode == null || countryNode.isNull() || !countryNode.isObject()) {
                throw new ParamsException("demographics: country '" + country + "' missing or not an object");
            }
            List<NameSet> nameSets = new ArrayList<>();
            JsonNode setsNode = countryNode.get("name_sets");
            if (setsNode != null && setsNode.isArray()) {
                for (JsonNode setNode : setsNode) {
                    int setWeight = setNode.path("weight").asInt(0);
                    if (setWeight <= 0) throw new ParamsException("demographics: name set weight must be positive");
                    nameSets.add(new NameSet(setWeight, weightedNames(setNode, "first_names"),
                        weightedNames(setNode, "last_names")));
                }
            }
            names.put(country, new CountryNames(weightedNames(countryNode, "first_names"),
                weightedNames(countryNode, "last_names"), birthplaces(countryNode), List.copyOf(nameSets)));
        }

        return new DemographicsParams(
            nationalityShare, height, weight, unmodifiable(birthMonth), shootsLeft, catchesRight,
            unmodifiable(names));
    }

    // Map.copyOf (and Map.of/Map.ofEntries) randomize iteration order
    // per-JVM-process via a salt seeded at class-init time (ImmutableCollections
    // SALT32L). These maps are iterated in RNG-driven cumulative-probability
    // walks (weightedNationality, etc.), so a randomized iteration order would
    // make the same RNG roll pick a different outcome in a different process,
    // breaking --seed reproducibility across runs. Collections.unmodifiableMap
    // over a LinkedHashMap preserves the source (TOML/JSON) key order instead.
    private static <K, V> Map<K, V> unmodifiable(Map<K, V> source) {
        return java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(source));
    }

    private static Map<String, Double> centralMapRatio(JsonNode node) {
        Map<String, Double> result = new java.util.LinkedHashMap<>();
        java.util.Iterator<String> keys = node.fieldNames();
        while (keys.hasNext()) {
            String key = keys.next();
            result.put(key, requireCentralRatio(node.get(key), key));
        }
        return unmodifiable(result);
    }

    private static Map<String, Double> centralMapUnbounded(JsonNode node) {
        Map<String, Double> result = new java.util.LinkedHashMap<>();
        java.util.Iterator<String> keys = node.fieldNames();
        while (keys.hasNext()) {
            String key = keys.next();
            result.put(key, requireCentralUnbounded(node.get(key), key));
        }
        return unmodifiable(result);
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
            JsonNode nameNode = entry.get("name");
            if (nameNode == null || !nameNode.isTextual()) {
                throw new ParamsException("demographics: '" + field + "' entry missing 'name' string");
            }
            JsonNode countNode = entry.get("count");
            if (countNode == null || !countNode.isIntegralNumber()) {
                throw new ParamsException("demographics: '" + field + "' entry missing 'count' integer");
            }
            String name = nameNode.asText();
            int count = countNode.asInt();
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
            JsonNode cityNode = entry.get("city");
            if (cityNode == null || (!cityNode.isTextual() && !cityNode.isNull())) {
                throw new ParamsException("demographics: birthplace entry missing or non-string 'city'");
            }
            String city = cityNode != null && !cityNode.isNull() ? cityNode.asText() : "";

            JsonNode stateNode = entry.get("state_province");
            if (stateNode == null || (!stateNode.isTextual() && !stateNode.isNull())) {
                throw new ParamsException("demographics: birthplace entry missing or non-string 'state_province'");
            }
            String state = stateNode != null && !stateNode.isNull() ? stateNode.asText() : "";

            JsonNode countNode = entry.get("count");
            if (countNode == null || !countNode.isIntegralNumber()) {
                throw new ParamsException("demographics: birthplace entry missing or non-integer 'count'");
            }
            result.add(new Birthplace(city, state, countNode.asInt()));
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
