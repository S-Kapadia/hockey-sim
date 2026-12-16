import numpy as np

from fits.archetypes_v2 import (
    _best_match_score_by_label,
    assign_clusters_allow_overflow,
    build_recommendations,
)


def test_assign_clusters_allow_overflow_backfills_extra_clusters():
    # 3 clusters, only 2 labels -- cluster 2 has no label left after the
    # strict 1:1 pass and must be backfilled, not dropped.
    centroids_z = np.array([[2.0, -2.0], [-2.0, 2.0], [1.8, -1.9]])
    signs = {"PosA_NegB": [1, -1], "NegA_PosB": [-1, 1]}
    assignment = assign_clusters_allow_overflow(centroids_z, ["a", "b"], signs)
    assert set(assignment) == {0, 1, 2}
    assert assignment[2]["label"] == "PosA_NegB"  # closest to cluster 0's profile
    assert assignment[2]["overflow"] is True
    assert assignment[0].get("overflow", False) is False


def test_best_match_score_by_label_takes_the_max_across_duplicate_clusters():
    clusters = [
        {"label": "Shutdown D", "match_score": 0.2},
        {"label": "Shutdown D", "match_score": 0.75},
        {"label": "Puck-Mover", "match_score": 0.6},
    ]
    best = _best_match_score_by_label(clusters)
    assert best["Shutdown D"] == 0.75
    assert best["Puck-Mover"] == 0.6


def _group_data(real_share: float, score: float, label: str = "Sniper") -> dict:
    return {
        "clusters": [{"label": label, "match_score": score}],
        "real_dominant_archetype_share_by_position": {"C": {label: real_share}},
    }


def test_build_recommendations_requires_both_mismatch_and_score_threshold():
    authored = {"C": {"Sniper": 8}}
    # Big mismatch but weak match score -> no recommendation.
    recs = build_recommendations(_group_data(0.30, 0.4), authored, excluded=set())
    assert recs[0]["mismatch_persists"] is True
    assert recs[0]["recommend_change"] is False

    # Big mismatch AND a good score -> recommended.
    recs = build_recommendations(_group_data(0.30, 0.6), authored, excluded=set())
    assert recs[0]["recommend_change"] is True
    assert recs[0]["suggested_pct"] == 30.0


def test_build_recommendations_excluded_style_never_recommended_even_with_good_score():
    authored = {"C": {"Elite Two-Way": 10}}
    recs = build_recommendations(_group_data(0.40, 0.9, label="Elite Two-Way"), authored, excluded={"Elite Two-Way"})
    assert recs[0]["mismatch_persists"] is True
    assert recs[0]["match_score"] == 0.9
    assert recs[0]["recommend_change"] is False
    assert recs[0]["suggested_pct"] == 10  # stays authored


def test_build_recommendations_no_mismatch_means_no_recommendation_regardless_of_score():
    authored = {"C": {"Sniper": 8}}
    recs = build_recommendations(_group_data(0.085, 0.95), authored, excluded=set())
    assert recs[0]["mismatch_persists"] is False
    assert recs[0]["recommend_change"] is False
