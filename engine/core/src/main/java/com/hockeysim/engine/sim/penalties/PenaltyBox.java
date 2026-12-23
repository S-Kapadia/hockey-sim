package com.hockeysim.engine.sim.penalties;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Penalties for one team, advanced on a shared game clock. */
public final class PenaltyBox {
    public record Penalty(long id, int startTime, int seconds, boolean minor, boolean doubleMinor) {
        public Penalty { if (seconds <= 0) throw new IllegalArgumentException("penalty duration must be positive"); }
        public Penalty(int seconds, boolean minor, boolean doubleMinor) { this(0, 0, seconds, minor, doubleMinor); }
    }
    private static final Comparator<Penalty> ORDER = Comparator.comparingInt(Penalty::startTime).thenComparingLong(Penalty::id);
    private final List<Penalty> active = new ArrayList<>();
    private final List<Penalty> queued = new ArrayList<>();
    private int now;
    private long nextId;

    public void add(Penalty penalty) {
        Penalty identified = new Penalty(nextId++, now, penalty.seconds(), penalty.minor(), penalty.doubleMinor());
        if (active.size() < 2) active.add(identified); else queued.add(identified);
        active.sort(ORDER); queued.sort(ORDER);
    }
    public void addMinor() { add(new Penalty(0, now, 120, true, false)); }
    public void addDoubleMinor() { add(new Penalty(0, now, 240, true, true)); }
    public void addMajor() { add(new Penalty(0, now, 300, false, false)); }
    public void addCoincidentalMinor() { add(new Penalty(0, now, 120, false, false)); }
    public int activeCount() { return active.size(); }
    public int queuedCount() { return queued.size(); }
    public boolean isShortHanded() { return active.stream().anyMatch(Penalty::minor); }
    public int manDownCount() { return (int) active.stream().filter(Penalty::minor).count(); }
    public boolean hasCoincidental() { return active.stream().anyMatch(p -> !p.minor() && p.seconds() <= 120); }
    public int remainingSeconds() { return active.stream().mapToInt(Penalty::seconds).max().orElse(0); }
    public int shortHandedSeconds() { return active.stream().filter(Penalty::minor).mapToInt(Penalty::seconds).max().orElse(0); }
    public int oldestRemainingSeconds() { return active.isEmpty() ? 0 : active.get(0).seconds(); }
    public String describe() { return "active=" + active + ", queued=" + queued + ", gameTime=" + now; }

    /** Advances every clock together, resolving equal-time expiries as a batch. */
    public int advance(int seconds) {
        int restored = 0, left = seconds;
        while (left > 0 && !active.isEmpty()) {
            int step = Math.min(left, active.stream().mapToInt(Penalty::seconds).min().orElse(left));
            now += step; left -= step;
            List<Penalty> expired = new ArrayList<>();
            for (int i = 0; i < active.size(); i++) {
                Penalty p = active.get(i);
                int remaining = p.seconds() - step;
                if (remaining == 0 && p.doubleMinor()) active.set(i, new Penalty(p.id(), p.startTime(), 120, true, false));
                else if (remaining <= 0) expired.add(p);
                else active.set(i, new Penalty(p.id(), p.startTime(), remaining, p.minor(), p.doubleMinor()));
            }
            expired.sort(ORDER);
            active.removeAll(expired);
            restored += expired.size();
            // A queued call starts at this instant; at most one starts per expiry batch.
            if (!expired.isEmpty() && !queued.isEmpty()) active.add(startQueued());
            active.sort(ORDER);
        }
        now += left;
        return restored;
    }

    /** A PP goal ends the oldest active minor half; majors keep running. */
    public boolean onPowerPlayGoal() {
        Penalty p = active.stream().filter(Penalty::minor).min(ORDER).orElse(null);
        if (p == null) return false;
        if (p.doubleMinor()) active.set(active.indexOf(p), new Penalty(p.id(), p.startTime(), 120, true, false));
        else {
            active.remove(p);
            if (!queued.isEmpty()) active.add(startQueued());
        }
        active.sort(ORDER);
        return true;
    }

    private Penalty startQueued() {
        Penalty p = queued.remove(0);
        return new Penalty(p.id(), now, p.seconds(), p.minor(), p.doubleMinor());
    }
}
