package com.bns.bnsride.maps.matching;

import com.bns.bnsride.maps.routing.RouteMatrix;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Greedy Ride Matching: decides WHICH pending passenger requests suit a driver's trip.
 * (The pickup ORDER is a separate responsibility: GreedyRouteOptimizer.)
 *
 * <h2>Algorithm</h2>
 * <ol>
 *   <li>Start from the route with only the already-accepted passengers (they are never dropped).</li>
 *   <li>For every remaining request, build the route that would result from adding it (the route
 *       optimizer finds the pickup order) and check the hard limits: distance from the driver's
 *       route, extra road time, extra road distance, total trip detour, the pickup-time window, not
 *       travelling backwards from the destination, and free seats. Road times come from the Google
 *       Route Matrix, never from straight lines.</li>
 *   <li>Score every request that passes, as a weighted sum of normalised factors in [0,1]
 *       (weights from app.match.weight.*): detour time, distance from the route, pickup-time
 *       match, detour distance, destination compatibility (share of the route ridden together)
 *       and spare seats.</li>
 *   <li>Select the best-scoring request (if its score reaches app.match.min-score), add it to the
 *       route, take one seat.</li>
 *   <li>Re-evaluate everyone else against the new route (a request that was too far may become
 *       cheap once a neighbour is picked up, and the reverse) and repeat until the car is full
 *       or nothing suitable is left.</li>
 * </ol>
 * Every request ends up either selected (with an explanation of why it won its round) or rejected
 * (with the reasons it failed). Nothing is accepted automatically: the driver still accepts or
 * rejects through the existing booking endpoints, so the existing booking rules are unchanged.
 *
 * <p>Greedy matching is a heuristic. Taking the best request at each step does not guarantee the
 * best overall set of passengers.
 */
public final class GreedyRideMatcher {

    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    private final MatchingConfig config;
    private final GreedyRouteOptimizer optimizer;

    public GreedyRideMatcher(MatchingConfig config) {
        this(config, GreedyRouteOptimizer.from(config));
    }

    public GreedyRideMatcher(MatchingConfig config, GreedyRouteOptimizer optimizer) {
        this.config = Objects.requireNonNull(config);
        this.optimizer = Objects.requireNonNull(optimizer);
    }

    public GreedyRouteOptimizer optimizer() {
        return optimizer;
    }

    public MatchResult match(MatchProblem p) {
        RouteMatrix m = p.matrix();
        List<RouteStop> committedStops = new ArrayList<>();
        for (MatchCandidate c : p.committed()) committedStops.addAll(stopsFor(c));
        RoutePlan baseline = optimizer.optimize(m, p.startIndex(), p.endIndex(), p.startTime(), committedStops);

        List<MatchResult.Rejection> rejected = new ArrayList<>();
        if (!m.reachable(p.startIndex(), p.endIndex())) {
            for (MatchCandidate c : p.candidates()) {
                rejected.add(new MatchResult.Rejection(c.id(), c.label(),
                        List.of("No road route between the trip start and its destination")));
            }
            return new MatchResult(List.of(), rejected, baseline, baseline, 0, 0, p.seatsAvailable(), m.estimated());
        }
        long directDuration = m.duration(p.startIndex(), p.endIndex());
        long directDistance = m.distance(p.startIndex(), p.endIndex());

        List<MatchCandidate> remaining = new ArrayList<>(p.candidates());
        remaining.sort(Comparator.comparing(MatchCandidate::id));
        List<MatchResult.Selection> selected = new ArrayList<>();
        Map<String, CandidateEvaluation> lastRound = new HashMap<>();
        List<RouteStop> currentStops = new ArrayList<>(committedStops);
        RoutePlan current = baseline;
        int seats = p.seatsAvailable();
        int round = 0;

        while (!remaining.isEmpty()) {
            if (seats <= 0) {
                String why = selected.isEmpty()
                        ? "No free seats left on this trip"
                        : "No seats left: " + selected.size() + " higher-scoring passenger(s) were selected first";
                for (MatchCandidate c : remaining) {
                    // a request that already failed a constraint keeps that reason; only suitable ones lost to capacity
                    CandidateEvaluation last = lastRound.get(c.id());
                    List<String> reasons = last != null && !last.feasible() ? last.reasons() : List.of(why);
                    rejected.add(new MatchResult.Rejection(c.id(), c.label(), reasons));
                }
                remaining.clear();
                break;
            }
            round++;
            lastRound.clear();
            CandidateEvaluation best = null;
            int suitable = 0;
            for (MatchCandidate c : remaining) {
                CandidateEvaluation e = evaluate(p, c, currentStops, current, seats, directDuration);
                lastRound.put(c.id(), e);
                if (!e.feasible()) continue;
                suitable++;
                if (best == null || better(e, best)) best = e;
            }
            if (best == null || best.score() < config.minScore()) break;

            selected.add(new MatchResult.Selection(best.candidate().id(), best.candidate().label(), round,
                    best.score(), best.factors(), best.addedSeconds(), best.addedMeters(),
                    best.pickupEta(), best.dropoffEta(), explain(best, round, suitable)));
            currentStops = new ArrayList<>(best.stops());
            current = best.plan();
            seats--;
            remaining.remove(best.candidate());
        }

        for (MatchCandidate c : remaining) {
            CandidateEvaluation e = lastRound.get(c.id());
            List<String> reasons;
            if (e == null) {
                reasons = List.of("Not evaluated");
            } else if (e.feasible()) {
                reasons = List.of(String.format(Locale.ROOT, "Match score %.2f is below the minimum %.2f",
                        e.score(), config.minScore()));
            } else {
                reasons = e.reasons();
            }
            rejected.add(new MatchResult.Rejection(c.id(), c.label(), reasons));
        }

        // pickup times of earlier selections can move when later passengers are inserted: report final ones
        List<MatchResult.Selection> finalSelections = new ArrayList<>();
        for (MatchResult.Selection s : selected) {
            LocalDateTime pickup = current.arrivalOf(s.id() + ":P");
            LocalDateTime dropoff = current.arrivalOf(s.id() + ":D");
            finalSelections.add(new MatchResult.Selection(s.id(), s.label(), s.round(), s.score(), s.factors(),
                    s.addedSeconds(), s.addedMeters(),
                    pickup != null ? pickup : s.pickupEta(),
                    dropoff != null ? dropoff : current.endArrival(),
                    s.explanation()));
        }
        return new MatchResult(finalSelections, rejected, current, baseline, directDuration, directDistance,
                seats, m.estimated());
    }

    /** Checks a single request against a trip (used by the passenger-side search for each trip). */
    public CandidateEvaluation evaluateSingle(MatchProblem p, MatchCandidate candidate) {
        RouteMatrix m = p.matrix();
        List<RouteStop> committedStops = new ArrayList<>();
        for (MatchCandidate c : p.committed()) committedStops.addAll(stopsFor(c));
        RoutePlan baseline = optimizer.optimize(m, p.startIndex(), p.endIndex(), p.startTime(), committedStops);
        if (!m.reachable(p.startIndex(), p.endIndex())) {
            return new CandidateEvaluation(candidate, false,
                    List.of("No road route between the trip start and its destination"), 0, Map.of(),
                    baseline, committedStops, 0, 0, null, null, 0);
        }
        if (p.seatsAvailable() <= 0) {
            return new CandidateEvaluation(candidate, false, List.of("No free seats left on this trip"), 0, Map.of(),
                    baseline, committedStops, 0, 0, null, null, 0);
        }
        return evaluate(p, candidate, committedStops, baseline, p.seatsAvailable(),
                m.duration(p.startIndex(), p.endIndex()));
    }

    // ---------------------------------------------------------------- evaluation

    CandidateEvaluation evaluate(MatchProblem p, MatchCandidate c, List<RouteStop> currentStops,
                                 RoutePlan current, int seats, long directDuration) {
        RouteMatrix m = p.matrix();
        int start = p.startIndex();
        int end = p.endIndex();
        List<String> reasons = new ArrayList<>();

        // distance-based filter (also applied before the Route Matrix call to keep it small)
        if (c.routeOffsetMeters() > config.maxRouteOffsetMeters()) {
            reasons.add(String.format(Locale.ROOT, "%.1f km from the driver's route (limit %.1f km)",
                    c.routeOffsetMeters() / 1000, config.maxRouteOffsetMeters() / 1000));
        }

        // destination compatibility: the passenger must travel in the driver's direction
        if (c.pickupIndex() != null && m.reachable(c.pickupIndex(), end)) {
            long fromPickup = m.duration(c.pickupIndex(), end);
            if (fromPickup > directDuration + config.maxFartherThanOriginSeconds()) {
                reasons.add("Pickup is farther from the destination than the driver's start ("
                        + minutes(fromPickup) + " min vs " + minutes(directDuration) + " min by road)");
            }
        }
        if (c.dropoffIndex() != null && m.reachable(start, c.dropoffIndex())) {
            long toDropoff = m.duration(start, c.dropoffIndex());
            if (toDropoff > directDuration + config.maxFartherThanOriginSeconds()) {
                reasons.add("Drop-off is beyond the driver's destination ("
                        + minutes(toDropoff) + " min vs " + minutes(directDuration) + " min by road)");
            }
        }

        // time compatibility when the passenger boards at the trip start
        if (c.pickupIndex() == null && c.requestedPickupTime() != null) {
            long diff = Math.abs(Duration.between(p.startTime(), c.requestedPickupTime()).getSeconds());
            if (diff > config.pickupToleranceSeconds()) {
                reasons.add("The trip leaves at " + p.startTime().format(HHMM) + ", " + minutes(diff)
                        + " min from the requested " + c.requestedPickupTime().format(HHMM)
                        + " (limit " + minutes(config.pickupToleranceSeconds()) + " min)");
            }
        }

        List<RouteStop> stops = new ArrayList<>(currentStops);
        stops.addAll(stopsFor(c));
        RoutePlan plan = optimizer.optimize(m, start, end, p.startTime(), stops);

        long added = 0;
        long addedMeters = 0;
        if (!plan.feasible()) {
            reasons.add(Objects.requireNonNullElse(plan.problem(), "The route cannot be completed"));
        } else {
            added = Math.max(0, plan.durationSeconds() - current.durationSeconds());
            addedMeters = Math.max(0, plan.distanceMeters() - current.distanceMeters());
            if (added > config.maxDetourSeconds()) {
                reasons.add("Adds " + minutes(added) + " min to the trip (limit "
                        + minutes(config.maxDetourSeconds()) + " min)");
            }
            if (addedMeters > config.maxDetourMeters()) {
                reasons.add(String.format(Locale.ROOT, "Adds %.1f km to the trip (limit %.1f km)",
                        addedMeters / 1000.0, config.maxDetourMeters() / 1000.0));
            }
            long totalDetour = plan.durationSeconds() - directDuration;
            if (totalDetour > config.maxTotalDetourSeconds()) {
                reasons.add("The whole trip would take " + minutes(totalDetour)
                        + " min longer than the direct route (limit " + minutes(config.maxTotalDetourSeconds()) + " min)");
            }
        }

        LocalDateTime pickupEta = c.pickupIndex() == null ? p.startTime() : plan.arrivalOf(c.id() + ":P");
        LocalDateTime dropoffEta = c.dropoffIndex() == null ? plan.endArrival() : plan.arrivalOf(c.id() + ":D");
        double shared = sharedRouteRatio(m, c, start, end, directDuration);

        if (!reasons.isEmpty()) {
            return new CandidateEvaluation(c, false, dedupe(reasons), 0, Map.of(), plan, stops,
                    added, addedMeters, pickupEta, dropoffEta, shared);
        }

        Map<String, Double> f = new LinkedHashMap<>();
        f.put("detourTime", clamp(1 - (double) added / config.maxDetourSeconds()));
        f.put("routeOffset", clamp(1 - c.routeOffsetMeters() / config.maxRouteOffsetMeters()));
        f.put("pickupTime", pickupTimeFactor(c.requestedPickupTime(), pickupEta));
        f.put("detourDistance", clamp(1 - (double) addedMeters / config.maxDetourMeters()));
        f.put("destination", clamp(shared));
        f.put("seats", clamp((seats - 1) / (double) Math.max(1, p.totalSeats())));

        double score = (config.weightDetourTime() * f.get("detourTime")
                + config.weightRouteOffset() * f.get("routeOffset")
                + config.weightPickupTime() * f.get("pickupTime")
                + config.weightDetourDistance() * f.get("detourDistance")
                + config.weightDestination() * f.get("destination")
                + config.weightSeats() * f.get("seats")) / config.weightSum();

        return new CandidateEvaluation(c, true, List.of(), score, f, plan, stops,
                added, addedMeters, pickupEta, dropoffEta, shared);
    }

    List<RouteStop> stopsFor(MatchCandidate c) {
        List<RouteStop> stops = new ArrayList<>();
        String pickupId = c.id() + ":P";
        if (c.pickupIndex() != null) {
            LocalDateTime earliest = null;
            LocalDateTime latest = null;
            if (c.requestedPickupTime() != null) {
                earliest = c.requestedPickupTime().minusSeconds(config.pickupToleranceSeconds());
                latest = c.requestedPickupTime().plusSeconds(config.pickupToleranceSeconds());
            }
            stops.add(new RouteStop(pickupId, c.id(), "the pickup of " + c.label(), RouteStop.Kind.PICKUP,
                    c.pickupIndex(), earliest, latest, null));
        }
        if (c.dropoffIndex() != null) {
            stops.add(new RouteStop(c.id() + ":D", c.id(), "the drop-off of " + c.label(), RouteStop.Kind.DROPOFF,
                    c.dropoffIndex(), null, null, c.pickupIndex() != null ? pickupId : null));
        }
        return stops;
    }

    private double pickupTimeFactor(LocalDateTime requested, LocalDateTime eta) {
        if (requested == null || eta == null) return 1.0;
        long diff = Math.abs(Duration.between(eta, requested).getSeconds());
        return clamp(1 - (double) diff / config.pickupToleranceSeconds());
    }

    /** Share of the driver's direct route that the passenger rides along (1 = the whole way). */
    private static double sharedRouteRatio(RouteMatrix m, MatchCandidate c, int start, int end, long directDuration) {
        double base = Math.max(1, directDuration);
        Integer pickup = c.pickupIndex();
        Integer dropoff = c.dropoffIndex();
        if (pickup == null && dropoff == null) return 1.0;
        int from = pickup != null ? pickup : start;
        int to = dropoff != null ? dropoff : end;
        if (!m.reachable(from, to)) return 0;
        return clamp(m.duration(from, to) / base);
    }

    private static boolean better(CandidateEvaluation a, CandidateEvaluation b) {
        if (Math.abs(a.score() - b.score()) > 1e-9) return a.score() > b.score();
        if (a.addedSeconds() != b.addedSeconds()) return a.addedSeconds() < b.addedSeconds();
        LocalDateTime ra = a.candidate().requestedAt();
        LocalDateTime rb = b.candidate().requestedAt();
        if (ra != null && rb != null && !ra.equals(rb)) return ra.isBefore(rb);
        if (ra != null && rb == null) return true;
        if (ra == null && rb != null) return false;
        return a.candidate().id().compareTo(b.candidate().id()) < 0;
    }

    private static String explain(CandidateEvaluation e, int round, int suitable) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "Round %d: best of %d suitable request(s), score %.2f. ",
                round, suitable, e.score()));
        sb.append(String.format(Locale.ROOT, "Adds %d min and %.1f km; %.1f km from the route",
                minutes(e.addedSeconds()), e.addedMeters() / 1000.0, e.candidate().routeOffsetMeters() / 1000));
        if (e.pickupEta() != null) sb.append("; pickup around ").append(e.pickupEta().format(HHMM));
        sb.append('.');
        return sb.toString();
    }

    private static List<String> dedupe(List<String> reasons) {
        Set<String> seen = new HashSet<>();
        List<String> out = new ArrayList<>();
        for (String r : reasons) {
            if (r != null && seen.add(r)) out.add(r);
        }
        return List.copyOf(out);
    }

    static long minutes(long seconds) {
        return Math.round(seconds / 60.0);
    }

    static double clamp(double v) {
        if (Double.isNaN(v)) return 0;
        return Math.max(0, Math.min(1, v));
    }
}
