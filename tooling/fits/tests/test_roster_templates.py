from fits.roster_templates import (
    GOALIE_TIER_CUTOFFS,
    SKATER_TIER_CUTOFFS,
    _percentile_rank,
    _tier_for_percentile,
    _workload_threshold,
)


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


def test_tier_for_percentile_boundaries():
    assert _tier_for_percentile(99.9, SKATER_TIER_CUTOFFS) == "Generational"
    assert _tier_for_percentile(99.5, SKATER_TIER_CUTOFFS) == "Generational"
    assert _tier_for_percentile(99.4, SKATER_TIER_CUTOFFS) == "Elite"
    assert _tier_for_percentile(0.0, SKATER_TIER_CUTOFFS) == "AHL and junior"


def test_tier_for_percentile_goalie_cutoffs_are_independent_of_skater_cutoffs():
    # Both tables share some label text ("Generational", "Elite") but have
    # different cutoffs -- a value should resolve against the table it's given.
    assert _tier_for_percentile(95.0, GOALIE_TIER_CUTOFFS) == "Elite"
    assert _tier_for_percentile(95.0, SKATER_TIER_CUTOFFS) == "Star"
    assert _tier_for_percentile(90.0, GOALIE_TIER_CUTOFFS) == "Established No. 1"
    assert _tier_for_percentile(90.0, SKATER_TIER_CUTOFFS) == "Top-line"


def test_workload_threshold_scales_down_for_a_partial_season():
    # season "A" (completed, full 84 games observed) vs season "B" (partial,
    # furthest-along player has only 30 games) -- same fraction, different bar.
    rows = [
        ("x", "A", 84), ("x", "A", 10),
        ("x", "B", 30), ("x", "B", 5),
    ]
    thresholds = _workload_threshold(rows, season_idx=1, games_idx=2, fraction=0.5)
    assert thresholds["A"] == 42.0
    assert thresholds["B"] == 15.0
