# E3 Task 8: Goalie starts and provisional fatigue

`GoalieStartPolicy` is now wired into `DefaultGameEngine` through schedule and prior-start context on `GameInput`. On a back-to-back, the backup is selected with the authored 80% probability. A starter at or above the authored 4 starts in 6 days is rested, and the configured 8% random rest remains active. A goalie who started the previous day receives the provisional −0.05 shift on the goalie performance logit; because the goal model is expressed as opponent scoring logit, the engine applies the opposite sign there. The code and params label this as a D3 fit item.

`RegularSeasonRunner` passes the immutable season schedule and prior goalie starts into each date batch, then records starts in stable game-id order after the batch completes. Within a running process, the schedule and starter decision streams are keyed and deterministic.

Verification: `GoalieStartPolicyTest` checks the 80% B2B rate over 1,000 keyed seeds, workload rest, and repeatability. Full engine build is the required pre-commit check.

Known limitation: prior goalie-start history is held by the runner and is not reconstructed from persisted goalie rows when opening a save mid-season. The E3 resume path therefore needs a repository-backed history query before restart-safe goalie workload decisions are complete.
