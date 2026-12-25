package smp.defender.safe;

import java.util.*;

/** Wrong PINs, counted for each player at each safe, so nobody can lock the owner out by typing nonsense. */
final class Tries<K> {
    static final int MAX = 3;
    static final long LOCK = 5 * 60 * 1000;

    private record Who<K>(K safe, UUID player) {}
    private static final class Count { int wrong; long until; }
    private final Map<Who<K>, Count> counts = new HashMap<>();

    /** Wrong tries are forgotten five minutes after the last one. */
    private Count get(K safe, UUID player, long now) {
        Count c = counts.get(new Who<>(safe, player));
        if (c != null && now >= c.until) { counts.remove(new Who<>(safe, player)); return null; }
        return c;
    }

    int left(K safe, UUID player, long now) { Count c = get(safe, player, now); return c == null ? MAX : Math.max(0, MAX - c.wrong); }

    /** How long this player still has to wait, or 0. */
    long wait(K safe, UUID player, long now) { Count c = get(safe, player, now); return c == null || c.wrong < MAX ? 0 : c.until - now; }

    void wrong(K safe, UUID player, long now) {
        get(safe, player, now);
        Count c = counts.computeIfAbsent(new Who<>(safe, player), k -> new Count());
        c.wrong++;
        c.until = now + LOCK;
    }

    void clear(K safe, UUID player) { counts.remove(new Who<>(safe, player)); }
    void forget(K safe) { counts.keySet().removeIf(w -> w.safe().equals(safe)); }
    void clean(long now) { counts.values().removeIf(c -> now >= c.until); }
}
