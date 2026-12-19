package com.hockeysim.engine.generate;

import com.hockeysim.engine.model.GeneratedPlayer;
import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.model.RosterStatus;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Decision 17: picks which of a team's generated players are ACTIVE (23-man NHL
 * roster) vs RESERVE. The best 23 by OVR, but first guaranteeing at least 2 goalies
 * and at least 7 D (each group's own top-OVR members), then filling the rest
 * regardless of position by OVR. Teams with fewer than 23 total players end up
 * fully ACTIVE with zero RESERVE (e.g. VGK's real 22-man template).
 */
public final class ActiveRosterSelector {
    private static final int ACTIVE_SIZE = 23;
    private static final int MIN_GOALIES = 2;
    private static final int MIN_D = 7;

    private ActiveRosterSelector() {}

    public static Map<GeneratedPlayer, RosterStatus> select(List<GeneratedPlayer> roster) {
        Comparator<GeneratedPlayer> byOvrDesc = Comparator.comparingInt(GeneratedPlayer::ovr).reversed();

        List<GeneratedPlayer> goalies = roster.stream()
            .filter(p -> p.identity().primaryPosition() == Position.G).sorted(byOvrDesc).toList();
        List<GeneratedPlayer> d = roster.stream()
            .filter(p -> p.identity().primaryPosition() == Position.D).sorted(byOvrDesc).toList();

        var active = new java.util.LinkedHashSet<GeneratedPlayer>();
        active.addAll(goalies.subList(0, Math.min(MIN_GOALIES, goalies.size())));
        active.addAll(d.subList(0, Math.min(MIN_D, d.size())));

        List<GeneratedPlayer> remainingByOvr = roster.stream()
            .filter(p -> !active.contains(p)).sorted(byOvrDesc).toList();
        for (GeneratedPlayer p : remainingByOvr) {
            if (active.size() >= ACTIVE_SIZE) {
                break;
            }
            active.add(p);
        }

        Map<GeneratedPlayer, RosterStatus> statuses = new LinkedHashMap<>();
        for (GeneratedPlayer p : roster) {
            statuses.put(p, active.contains(p) ? RosterStatus.ACTIVE : RosterStatus.RESERVE);
        }
        return statuses;
    }
}
