import pytest

from fits.roster_templates import (
    CURRENT_SEASON,
    _assign_tiers_by_share,
    _percentile_rank,
    _percentile_value,
    _recency_weights,
    _shrink,
    build_archetype_lookup,
    load_tier_overrides,
)


def test_archetype_lookup_includes_seeded_missing_player_fallbacks(tmp_path, monkeypatch):
    from fits import roster_templates
    import json

    monkeypatch.setattr(roster_templates.config, "PARAMS_DIR", tmp_path)
    (tmp_path / "archetype_clusters.json").write_text(json.dumps({
        "forwards": {"current_season_player_assignments": {"1": {"dominant": "Sniper"}}},
        "defense": {"current_season_player_assignments": {}},
        "goalies": {"current_season_player_assignments": {}},
        "missing_skaters_filled": {"2": {"dominant": "Grinder", "secondary": "Speed Checker"}},
    }), encoding="utf-8")

    lookup = build_archetype_lookup()
    assert lookup["1"]["dominant"] == "Sniper"
    assert lookup["2"]["dominant"] == "Grinder"


def test_percentile_rank_orders_low_to_high():
    pct = _percentile_rank([10.0, 30.0, 20.0, 40.0])
    # ranks ascending: 10 (rank1), 20 (rank2), 30 (rank3), 40 (rank4) of 4 -> rank/4*100
    assert pct[3] == 100.0  # 40.0, highest
    assert pct[0] == 25.0   # 10.0, lowest
    assert pct[2] == 50.0   # 20.0, second-lowest
    assert pct[1] == 75.0   # 30.0, second-highest


def test_percentile_rank_ties_share_the_average_rank():
    pct = _percentile_rank([5.0, 5.0, 10.0])
    # both 5.0s tie for ranks 1-2 (avg rank 1.5 -> (1.5+1)/3*100)
    assert pct[0] == pct[1]
    assert pct[2] == 100.0
    assert pct[0] < pct[2]


def test_percentile_value_is_the_inverse_of_percentile_rank():
    values = [10.0, 20.0, 30.0, 40.0]
    assert _percentile_value(values, 0.0) == 10.0
    assert _percentile_value(values, 100.0) == 40.0
    assert _percentile_value(values, 50.0) == 25.0  # halfway between rank 2 (20) and rank 3 (30)


def test_assign_tiers_by_share_converts_shares_to_counts_at_the_actual_population_size():
    # 10 players, bands of 0.2/0.3/remainder -> 2/3/5, ranked by value descending.
    scored = [(str(i), float(i)) for i in range(10)]  # values 0..9
    bands = [("top", 0.2), ("middle", 0.3), ("bottom", None)]
    assignment = _assign_tiers_by_share(scored, bands)
    top = [pid for pid, tier in assignment.items() if tier == "top"]
    middle = [pid for pid, tier in assignment.items() if tier == "middle"]
    bottom = [pid for pid, tier in assignment.items() if tier == "bottom"]
    assert len(top) == 2 and len(middle) == 3 and len(bottom) == 5
    # the two highest values (8, 9) are "top"
    assert set(top) == {"8", "9"}


def test_assign_tiers_by_share_scales_with_a_different_total():
    # Same shares, double the population -- counts should double too.
    scored = [(str(i), float(i)) for i in range(20)]
    bands = [("top", 0.2), ("bottom", None)]
    assignment = _assign_tiers_by_share(scored, bands)
    assert sum(1 for t in assignment.values() if t == "top") == 4


def test_assign_tiers_by_share_breaks_value_ties_by_player_id():
    bands = [("top", 0.5), ("bottom", None)]
    forward = _assign_tiers_by_share([("b", 10.0), ("a", 10.0)], bands)
    reversed_input = _assign_tiers_by_share([("a", 10.0), ("b", 10.0)], bands)
    assert forward == reversed_input == {"a": "top", "b": "bottom"}


def test_shrink_pulls_a_thin_sample_toward_the_anchor():
    # gp == k -> exact midpoint of raw and anchor.
    assert _shrink(raw=10.0, gp=25, anchor=0.0, k=25) == 5.0
    # gp == 0 -> collapses fully to the anchor (the zero-data fallback case).
    assert _shrink(raw=999.0, gp=0, anchor=2.0, k=25) == 2.0
    # a large sample barely moves off the raw value.
    shrunk = _shrink(raw=10.0, gp=1000, anchor=0.0, k=25)
    assert shrunk > 9.0


def test_recency_weights_scales_down_the_partial_current_season_and_renormalizes():
    weights = _recency_weights([CURRENT_SEASON, "2025-26", "2024-25"])
    assert len(weights) == 3
    assert abs(sum(weights) - 1.0) < 1e-9
    # current season's nominal 0.5 share is scaled down by the partial-season
    # fraction, so it ends up below the untouched 0.3/0.2 split's top weight.
    assert weights[0] < 0.5


def test_recency_weights_leaves_an_all_completed_window_untouched():
    weights = _recency_weights(["2025-26", "2024-25", "2023-24"])
    assert weights == [0.5, 0.3, 0.2]


def test_load_tier_overrides_defaults_rank_to_middle(tmp_path):
    f = tmp_path / "tier_overrides.toml"
    f.write_text(
        '[[override]]\nplayer_id = "123"\ntier = "Star"\nnote = "no rank given"\n',
        encoding="utf-8",
    )
    overrides = load_tier_overrides(f)
    assert overrides["123"]["rank"] == "middle"
    assert overrides["123"]["rank_in_tier"] is None


def test_load_tier_overrides_reads_an_explicit_region(tmp_path):
    f = tmp_path / "tier_overrides.toml"
    f.write_text(
        '[[override]]\nplayer_id = "456"\ntier = "Star"\nrank = "bottom"\nnote = "x"\n',
        encoding="utf-8",
    )
    overrides = load_tier_overrides(f)
    assert overrides["456"]["rank"] == "bottom"


def test_load_tier_overrides_rejects_an_invalid_rank(tmp_path):
    f = tmp_path / "tier_overrides.toml"
    f.write_text(
        '[[override]]\nplayer_id = "789"\ntier = "Star"\nrank = "second"\nnote = "x"\n',
        encoding="utf-8",
    )
    with pytest.raises(ValueError):
        load_tier_overrides(f)


def test_load_tier_overrides_missing_file_returns_empty(tmp_path):
    assert load_tier_overrides(tmp_path / "does_not_exist.toml") == {}
