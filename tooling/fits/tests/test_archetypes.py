import numpy as np

from fits.archetypes import ENFORCER_FIGHT_RATE_THRESHOLD, _drop_nan_rows, assign_clusters, gate_enforcer_label


def test_assign_clusters_matches_each_cluster_to_its_closest_sign_vector():
    # feature order: [a, b] -- cluster 0 looks like "positive a, negative b",
    # cluster 1 looks like the opposite.
    centroids_z = np.array([[2.0, -2.0], [-2.0, 2.0]])
    signs = {"PosA_NegB": [1, -1], "NegA_PosB": [-1, 1]}
    assignment = assign_clusters(centroids_z, ["a", "b"], signs)
    assert assignment[0]["label"] == "PosA_NegB"
    assert assignment[1]["label"] == "NegA_PosB"
    assert assignment[0]["score"] > 0.9
    assert assignment[1]["score"] > 0.9


def test_assign_clusters_is_one_to_one_even_when_two_clusters_prefer_the_same_label():
    # Both clusters look most like "PosA" by raw similarity, but the greedy
    # match must still produce a 1:1 assignment across the two labels.
    centroids_z = np.array([[3.0, 0.1], [1.0, 0.05]])
    signs = {"PosA": [1, 0], "WeakPosA": [1, 0.5]}
    assignment = assign_clusters(centroids_z, ["a", "b"], signs)
    assert {assignment[0]["label"], assignment[1]["label"]} == {"PosA", "WeakPosA"}


def test_assign_clusters_neutral_label_prefers_the_cluster_closest_to_zero():
    centroids_z = np.array([[3.0, 3.0], [0.1, -0.05]])
    signs = {"Extreme": [1, 1]}
    assignment = assign_clusters(centroids_z, ["a", "b"], signs, neutral_label="Neutral")
    assert assignment[0]["label"] == "Extreme"
    assert assignment[1]["label"] == "Neutral"


def test_drop_nan_rows_removes_only_rows_with_a_nan():
    meta = [("p1",), ("p2",), ("p3",)]
    X = np.array([[1.0, 2.0], [float("nan"), 2.0], [3.0, 4.0]])
    kept_meta, kept_X = _drop_nan_rows(meta, X)
    assert kept_meta == [("p1",), ("p3",)]
    assert kept_X.tolist() == [[1.0, 2.0], [3.0, 4.0]]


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
