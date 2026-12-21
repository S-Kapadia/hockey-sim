import numpy as np

from fits.archetypes import (
    ENFORCER_FIGHT_RATE_THRESHOLD,
    DOMINANT_AFFINITY_FLOOR,
    _quota_assign,
    _quota_counts,
    _choose_distinct_secondary,
    _tilt_goalie_shares,
    _zscore_population,
    gate_enforcer_label,
    load_archetype_overrides,
    load_archetype_recipes,
)


def test_gate_enforcer_label_keeps_label_for_a_real_fighter():
    rates = {"1": ENFORCER_FIGHT_RATE_THRESHOLD + 0.01}
    assert gate_enforcer_label("Enforcer", "1", rates) == "Enforcer"


def test_gate_enforcer_label_folds_non_fighters_into_grinder():
    rates = {"1": ENFORCER_FIGHT_RATE_THRESHOLD - 0.01}
    assert gate_enforcer_label("Enforcer", "1", rates) == "Grinder"


def test_gate_enforcer_label_defaults_to_grinder_when_rate_unknown():
    # Missing from the dict means under FIGHT_RATE_MIN_GAMES -- no evidence
    # either way, so it must not default to keeping the Enforcer label.
    assert gate_enforcer_label("Enforcer", "unknown_player", {}) == "Grinder"


def test_gate_enforcer_label_passes_through_non_enforcer_labels_unchanged():
    assert gate_enforcer_label("Grinder", "1", {}) == "Grinder"
    assert gate_enforcer_label("Sniper", "1", {"1": 0.9}) == "Sniper"


def test_secondary_selection_skips_a_label_that_collapses_to_the_dominant():
    labels = ["Grinder", "Enforcer", "Sniper"]
    probabilities = np.array([0.50, 0.40, 0.10])
    chosen = _choose_distinct_secondary(
        labels, probabilities, 0, "Grinder",
        lambda label: "Grinder" if label == "Enforcer" else label,
    )
    assert labels[chosen] == "Sniper"


def test_zscore_population_centers_and_scales():
    mean, std = _zscore_population([1.0, 2.0, 3.0])
    assert mean == 2.0
    assert std > 0


def test_quota_counts_sums_exactly_to_the_pool_size_via_largest_remainder():
    # 35/20/45 of 73 doesn't divide evenly (25.55/14.6/32.85) -- largest-
    # remainder apportionment must still land on exactly 73 total.
    shares = {"A": 35.0, "B": 20.0, "C": 45.0}
    quotas = _quota_counts(shares, 73)
    assert sum(quotas.values()) == 73


def test_quota_counts_scales_with_a_different_total():
    quotas = _quota_counts({"A": 50.0, "B": 50.0}, 10)
    assert quotas == {"A": 5, "B": 5}


def test_quota_assign_is_a_bijection_respecting_quotas():
    label_of = {0: "A", 1: "B"}
    pool = [
        ("p1", np.array([0.9, 0.1])),
        ("p2", np.array([0.8, 0.2])),
        ("p3", np.array([0.3, 0.7])),
        ("p4", np.array([0.4, 0.6])),
    ]
    quotas = {"A": 2, "B": 2}
    assignment = _quota_assign(pool, label_of, quotas)
    assert set(assignment) == {"p1", "p2", "p3", "p4"}
    counts = {"A": 0, "B": 0}
    for label in assignment.values():
        counts[label] += 1
    assert counts == {"A": 2, "B": 2}
    # The two players with the strongest "A" affinity should get "A".
    assert assignment["p1"] == "A"
    assert assignment["p2"] == "A"


def test_tilt_goalie_shares_shifts_positional_and_athletic_opposite_directions():
    shares = {"Positional": 35.0, "Athletic": 20.0, "Hybrid": 45.0}
    tall = _tilt_goalie_shares(shares, height_percentile=100.0)
    short = _tilt_goalie_shares(shares, height_percentile=0.0)
    assert tall["Positional"] > shares["Positional"]
    assert tall["Athletic"] < shares["Athletic"]
    assert short["Positional"] < shares["Positional"]
    assert short["Athletic"] > shares["Athletic"]
    assert tall["Hybrid"] == shares["Hybrid"] == short["Hybrid"]


def test_tilt_goalie_shares_at_50th_percentile_is_a_no_op():
    shares = {"Positional": 35.0, "Athletic": 20.0, "Hybrid": 45.0}
    neutral = _tilt_goalie_shares(shares, height_percentile=50.0)
    assert neutral == shares


def test_load_archetype_recipes_has_both_groups_with_weights_for_every_archetype():
    recipes = load_archetype_recipes()
    assert set(recipes.keys()) == {"F", "D"}
    assert "Dynamic Playmaker" in recipes["F"]
    assert "Shutdown D" in recipes["D"]
    # Every recipe is a dict of feature -> weight (floats), plus an optional
    # "bias" -- not an empty table.
    assert recipes["F"]["Sniper"]
    assert recipes["F"]["Net-Front Grinder"]["hits60"] >= 3.0
    assert recipes["F"]["Net-Front Grinder"]["goals_share"] > 0
    assert recipes["D"]["Offensive Rover"]["bias"] < 0  # tuned negative, 2026-12-19 eighth review


def test_load_archetype_overrides_parses_entries_matched_by_player_id(tmp_path):
    f = tmp_path / "archetype_overrides.toml"
    f.write_text(
        '[[override]]\nplayer_id = "123"\ndominant = "Sniper"\nsecondary = "Power Forward"\nnote = "x"\n',
        encoding="utf-8",
    )
    overrides = load_archetype_overrides(f)
    assert overrides["123"] == {"dominant": "Sniper", "secondary": "Power Forward", "note": "x"}


def test_load_archetype_overrides_secondary_is_optional(tmp_path):
    f = tmp_path / "archetype_overrides.toml"
    f.write_text('[[override]]\nplayer_id = "456"\ndominant = "Grinder"\n', encoding="utf-8")
    overrides = load_archetype_overrides(f)
    assert overrides["456"]["secondary"] is None


def test_load_archetype_overrides_missing_file_returns_empty(tmp_path):
    assert load_archetype_overrides(tmp_path / "does_not_exist.toml") == {}


def test_dominant_affinity_floor_is_above_chance_but_a_minority_share():
    # Should clear "no better than a uniform guess across 11 forward
    # archetypes" (1/11) but still be well short of a majority.
    assert 1 / 11 < DOMINANT_AFFINITY_FLOOR < 0.5


def test_star_plus_net_front_grinder_count_is_at_most_three():
    import json
    from fits import config

    data = json.loads((config.PARAMS_DIR / "roster_templates_2026-27.json").read_text(encoding="utf-8"))
    star_plus = [
        player
        for roster in data["teams"].values()
        for player in roster
        if player["position"] != "G" and player["quality_tier_proxy"]
        and player["quality_tier_proxy"]["tier_proxy"] in {"Star", "Elite", "Generational"}
    ]
    net_front = sum(player["archetype_blend"]
                    and player["archetype_blend"]["dominant"] == "Net-Front Grinder" for player in star_plus)
    assert net_front <= 3
