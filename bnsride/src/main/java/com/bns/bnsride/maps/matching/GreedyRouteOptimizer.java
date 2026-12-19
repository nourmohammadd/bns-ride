package com.bns.bnsride.maps.matching;

import com.bns.bnsride.maps.routing.RouteMatrix;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Greedy Route Optimization: decides the ORDER in which the driver visits the selected stops.
 * (Which passengers to take is a separate decision, made by GreedyRideMatcher.)
 *
 * <h2>Greedy construction</h2>
 * Start at the driver's position (current GPS for instant rides and trips in progress, the planned
 * origin for scheduled rides). Repeatedly pick the next stop with the lowest cost, move there,
 * advance the clock by the road travel time plus the stop dwell time, and repeat until every stop
 * is visited, then drive to the destination. Cost of going from the current place c to stop s:
 * <pre>
 *   cost = (1 - w) * T(c, s)  +  w * (T(c, s) + T(s, end) - T(c, end))
 * </pre>
 * where T is the road duration from the Google Route Matrix and w = app.match.greedy-detour-weight
 * (0 = always the nearest next stop, 1 = the stop that adds the least detour towards the destination).
 * Constraints are respected while choosing: a drop-off is never chosen before its pickup, a stop
 * whose pickup window would be missed is avoided, and a stop is preferred only if every other
 * remaining stop can still be reached before its own deadline afterwards (one-step look-ahead).
 *
 * <h2>Optional 2-opt improvement</h2>
 * 2-opt takes the greedy order and tries every reversal of a contiguous block of stops
 * (positions i..k). A reversal is kept when the route stays feasible (time windows, pickup before
 * drop-off) and gets strictly shorter in total time; passes repeat until no reversal helps (or the
 * pass limit is reached). Road times are not symmetric (one-way streets, hills), so each candidate
 * route is re-timed in full: O(n) per candidate, O(n^2) candidates per pass, O(n^3) per pass in total.
 * With at most a few seats per car n stays tiny, so this runs in microseconds.
 *
 * Neither step guarantees the globally optimal order. Both are heuristics; 2-opt only reaches a
 * local optimum where no single segment reversal helps.
 */
public final class GreedyRouteOptimizer {

    private static final int MAX_TWO_OPT_PASSES = 50;
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    private final double detourWeight;
    private final long dwellSeconds;
    private final boolean useTwoOpt;

    public GreedyRouteOptimizer(double detourWeight, long dwellSeconds, boolean useTwoOpt) {
        if (detourWeight < 0 || detourWeight > 1) throw new IllegalArgumentException("detourWeight must be in [0,1]");
        if (dwellSeconds < 0) throw new IllegalArgumentException("dwellSeconds must be >= 0");
        this.detourWeight = detourWeight;
        this.dwellSeconds = dwellSeconds;
        this.useTwoOpt = useTwoOpt;
    }

    public static GreedyRouteOptimizer from(MatchingConfig config) {
        return new GreedyRouteOptimizer(config.greedyDetourWeight(), config.dwellSeconds(), config.useTwoOpt());
    }

    /** Greedy order, then 2-opt when enabled. */
    public RoutePlan optimize(RouteMatrix m, int start, int end, LocalDateTime startTime, List<RouteStop> stops) {
        List<RouteStop> greedy = greedyOrder(m, start, end, startTime, stops);
        Timing greedyTiming = time(m, start, end, startTime, greedy);
        if (!useTwoOpt || greedy.size() < 2) {
            return greedyTiming.toPlan(greedyTiming.duration, 0);
        }
        List<RouteStop> best = greedy;
        Timing bestTiming = greedyTiming;
        int moves = 0;
        boolean improved = true;
        int passes = 0;
        int n = greedy.size();
        while (improved && passes++ < MAX_TWO_OPT_PASSES) {
            improved = false;
            for (int i = 0; i < n - 1; i++) {
                for (int k = i + 1; k < n; k++) {
                    List<RouteStop> candidate = reverse(best, i, k);
                    Timing t = time(m, start, end, startTime, candidate);
                    if (better(t, bestTiming)) {
                        best = candidate;
                        bestTiming = t;
                        moves++;
                        improved = true;
                    }
                }
            }
        }
        return bestTiming.toPlan(greedyTiming.duration, moves);
    }

    /** Times a fixed order without changing it (used to compare an existing order with a new one). */
    public RoutePlan evaluate(RouteMatrix m, int start, int end, LocalDateTime startTime, List<RouteStop> order) {
        Timing t = time(m, start, end, startTime, order);
        return t.toPlan(t.duration, 0);
    }

    // ---------------------------------------------------------------- greedy construction

    List<RouteStop> greedyOrder(RouteMatrix m, int start, int end, LocalDateTime startTime, List<RouteStop> stops) {
        List<RouteStop> remaining = new ArrayList<>(stops);
        List<RouteStop> order = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        int current = start;
        LocalDateTime clock = startTime;

        while (!remaining.isEmpty()) {
            RouteStop best = null;
            LocalDateTime bestArrival = null;
            int bestTier = Integer.MAX_VALUE;
            double bestCost = Double.POSITIVE_INFINITY;

            for (RouteStop s : remaining) {
                if (s.mustFollowId() != null && !visited.contains(s.mustFollowId())) continue;
                if (!m.reachable(current, s.pointIndex())) continue;

                LocalDateTime arrival = clock.plusSeconds(m.duration(current, s.pointIndex()));
                if (s.earliest() != null && arrival.isBefore(s.earliest())) arrival = s.earliest();
                boolean ownOk = s.latest() == null || !arrival.isAfter(s.latest());
                boolean othersOk = ownOk && othersStillReachable(m, s, arrival.plusSeconds(dwellSeconds), remaining);
                // tier 0: keeps every deadline reachable, 1: meets its own deadline only, 2: late
                int tier = othersOk ? 0 : (ownOk ? 1 : 2);
                double cost = cost(m, current, s.pointIndex(), end);

                if (tier < bestTier || (tier == bestTier && cost < bestCost)) {
                    best = s;
                    bestArrival = arrival;
                    bestTier = tier;
                    bestCost = cost;
                }
            }

            if (best == null) {
                // nothing reachable from here; keep the rest in input order and let timing flag it
                order.addAll(remaining);
                break;
            }
            order.add(best);
            remaining.remove(best);
            visited.add(best.id());
            current = best.pointIndex();
            clock = bestArrival.plusSeconds(dwellSeconds);
        }
        return order;
    }

    private double cost(RouteMatrix m, int current, int stop, int end) {
        double travel = m.duration(current, stop);
        if (detourWeight == 0 || !m.reachable(stop, end) || !m.reachable(current, end)) return travel;
        double detour = travel + m.duration(stop, end) - m.duration(current, end);
        return (1 - detourWeight) * travel + detourWeight * detour;
    }

    private boolean othersStillReachable(RouteMatrix m, RouteStop chosen, LocalDateTime leaveAt, List<RouteStop> remaining) {
        for (RouteStop r : remaining) {
            if (r == chosen || r.latest() == null) continue;
            if (!m.reachable(chosen.pointIndex(), r.pointIndex())) continue;
            LocalDateTime arrival = leaveAt.plusSeconds(m.duration(chosen.pointIndex(), r.pointIndex()));
            if (arrival.isAfter(r.latest())) return false;
        }
        return true;
    }

    // ---------------------------------------------------------------- 2-opt helpers

    private static List<RouteStop> reverse(List<RouteStop> order, int i, int k) {
        List<RouteStop> copy = new ArrayList<>(order);
        Collections.reverse(copy.subList(i, k + 1));
        return copy;
    }

    private static boolean better(Timing candidate, Timing best) {
        if (candidate.feasible != best.feasible) return candidate.feasible;
        return candidate.duration < best.duration;
    }

    // ---------------------------------------------------------------- timing

    private Timing time(RouteMatrix m, int start, int end, LocalDateTime startTime, List<RouteStop> order) {
        Timing t = new Timing(order);
        LocalDateTime clock = startTime;
        int current = start;
        Set<String> visited = new HashSet<>();

        for (RouteStop s : order) {
            if (s.mustFollowId() != null && !visited.contains(s.mustFollowId())) {
                t.fail("The drop-off for " + s.label() + " comes before the pickup");
            }
            if (!m.reachable(current, s.pointIndex())) {
                t.fail("No road route to " + s.label());
                t.unreachable = true;
                break;
            }
            clock = clock.plusSeconds(m.duration(current, s.pointIndex()));
            t.distance += m.distance(current, s.pointIndex());
            if (s.earliest() != null && clock.isBefore(s.earliest())) {
                t.wait += java.time.Duration.between(clock, s.earliest()).getSeconds();
                clock = s.earliest();
            }
            if (s.latest() != null && clock.isAfter(s.latest())) {
                t.fail("Arrives at " + s.label() + " at " + clock.format(HHMM)
                        + ", after the latest pickup time " + s.latest().format(HHMM));
            }
            t.arrivals.add(clock);
            visited.add(s.id());
            clock = clock.plusSeconds(dwellSeconds);
            current = s.pointIndex();
        }

        if (!t.unreachable) {
            if (!m.reachable(current, end)) {
                t.fail("No road route to the destination");
                t.unreachable = true;
            } else {
                clock = clock.plusSeconds(m.duration(current, end));
                t.distance += m.distance(current, end);
            }
        }
        while (t.arrivals.size() < order.size()) t.arrivals.add(null);
        t.endArrival = t.unreachable ? null : clock;
        t.duration = t.unreachable ? Long.MAX_VALUE / 4 : java.time.Duration.between(startTime, clock).getSeconds();
        return t;
    }

    private static final class Timing {
        final List<RouteStop> order;
        final List<LocalDateTime> arrivals = new ArrayList<>();
        LocalDateTime endArrival;
        long duration;
        long distance;
        long wait;
        boolean feasible = true;
        boolean unreachable;
        String problem;

        Timing(List<RouteStop> order) {
            this.order = order;
        }

        void fail(String why) {
            feasible = false;
            if (problem == null) problem = why;
        }

        RoutePlan toPlan(long greedyDuration, int moves) {
            return new RoutePlan(List.copyOf(order), Collections.unmodifiableList(new ArrayList<>(arrivals)),
                    endArrival, duration, distance, wait, feasible, problem, greedyDuration, moves);
        }
    }
}
