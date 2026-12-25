package smp.defender.safe;

import java.util.*;

/** One drill that is working right now. */
final class Drill {
    static final int SECONDS = 180, HITS = 5;
    private static final long HIT_GAP = 400;

    /** The entities that draw it. */
    final List<UUID> parts = new ArrayList<>();
    int done, hits;
    private long lastHit;

    int percent() { return done * 100 / SECONDS; }
    String left() { int s = SECONDS - done; return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60; }

    /** Fast clicking does not help: hits closer together than HIT_GAP count as one. */
    boolean hit(long now) {
        if (now - lastHit < HIT_GAP) return false;
        lastHit = now;
        hits++;
        return true;
    }
}
