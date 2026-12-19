package com.bns.bnsride.maps.routing;

/**
 * Road travel durations and distances between a list of points.
 * Entry [i][j] is the trip from point i to point j. Only the pairs that were requested are known;
 * the rest stay unknown and count as unreachable.
 */
public final class RouteMatrix {

    public static final long UNKNOWN = -1;

    private final long[][] durations;
    private final long[][] distances;
    private final boolean estimated;

    public RouteMatrix(int size, boolean estimated) {
        this.durations = new long[size][size];
        this.distances = new long[size][size];
        this.estimated = estimated;
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                durations[i][j] = i == j ? 0 : UNKNOWN;
                distances[i][j] = i == j ? 0 : UNKNOWN;
            }
        }
    }

    public void set(int from, int to, long durationSeconds, long distanceMeters) {
        if (from == to) return;
        durations[from][to] = Math.max(0, durationSeconds);
        distances[from][to] = Math.max(0, distanceMeters);
    }

    public boolean reachable(int from, int to) {
        return from == to || durations[from][to] >= 0;
    }

    public long duration(int from, int to) {
        if (from == to) return 0;
        long d = durations[from][to];
        if (d < 0) throw new IllegalStateException("No road route from point " + from + " to point " + to);
        return d;
    }

    public long distance(int from, int to) {
        if (from == to) return 0;
        long d = distances[from][to];
        if (d < 0) throw new IllegalStateException("No road route from point " + from + " to point " + to);
        return d;
    }

    public int size() {
        return durations.length;
    }

    /** True when the values come from the straight-line fallback instead of Google. */
    public boolean estimated() {
        return estimated;
    }
}
