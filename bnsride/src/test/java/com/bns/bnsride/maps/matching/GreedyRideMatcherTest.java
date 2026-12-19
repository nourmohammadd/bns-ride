package com.bns.bnsride.maps.matching;

import com.bns.bnsride.maps.routing.RouteMatrix;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GreedyRideMatcherTest {

    final LocalDateTime eight = LocalDateTime.of(2026, 11, 8, 8, 0);

    static MatchCandidate pickup(String id, int index, double offsetMeters) {
        return new MatchCandidate(id, id, index, null, null, offsetMeters, null);
    }

    static MatchResult.Rejection rejection(MatchResult r, String id) {
        return r.rejected().stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
    }

    static List<String> selectedIds(MatchResult r) {
        return r.selected().stream().map(MatchResult.Selection::id).toList();
    }

    @Test
    void selectsOnRoutePassengersAndExplainsRejections() {
        // start (0,0) -> campus (10,0); "on" is next to the road, "far" is 9 km away (a 12 min detour)
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {3, 0.2}, {5, 9}});
        MatchResult r = new GreedyRideMatcher(MatchingConfig.defaults()).match(new MatchProblem(m, 0, 1, eight, 3, 3,
                List.of(), List.of(pickup("on", 2, 200), pickup("far", 3, 9000))));

        assertEquals(List.of("on"), selectedIds(r));
        MatchResult.Selection on = r.selected().get(0);
        assertTrue(on.score() > 0.8, "score " + on.score());
        assertEquals(1, on.round());
        assertTrue(on.explanation().startsWith("Round 1: best of 1 suitable request"), on.explanation());
        assertEquals(eight.plusMinutes(3), on.pickupEta());

        List<String> farReasons = rejection(r, "far").reasons();
        assertTrue(farReasons.stream().anyMatch(s -> s.contains("from the driver's route")), farReasons.toString());
        assertTrue(farReasons.stream().anyMatch(s -> s.startsWith("Adds")), farReasons.toString());
        assertEquals(2, r.seatsLeft());
        assertEquals(600, r.directDurationSeconds());
        assertFalse(r.estimated());
    }

    @Test
    void stopsAtCapacityAndSaysWhy() {
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {2, 0.2}, {5, 0.2}, {8, 0.2}});
        MatchResult r = new GreedyRideMatcher(MatchingConfig.defaults()).match(new MatchProblem(m, 0, 1, eight, 2, 4,
                List.of(), List.of(pickup("a", 2, 200), pickup("b", 3, 200), pickup("c", 4, 200))));
        assertEquals(2, r.selected().size());
        assertEquals(1, r.rejected().size());
        assertTrue(r.rejected().get(0).reasons().get(0).startsWith("No seats left: 2 higher-scoring"),
                r.rejected().get(0).reasons().toString());
        assertEquals(0, r.seatsLeft());
        // the proposed pickup order follows the road
        assertTrue(r.plan().feasible());
        List<RouteStop> order = r.plan().stops();
        assertEquals(2, order.size());
        assertTrue(order.get(0).pointIndex() < order.get(1).pointIndex()
                || m.duration(0, order.get(0).pointIndex()) < m.duration(0, order.get(1).pointIndex()));
    }

    @Test
    void reEvaluatesAfterEverySelection() {
        // "b" alone needs an 11.6 min detour (over the 10 min limit), but once "a" (on the way to b) is
        // picked up, b only adds 9.9 min, so the greedy loop takes it in round 2.
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {5, 4}, {5, 9}});
        MatchingConfig cfg = TestMatrices.config(10_000, 20_000, 0.15, 0.5, true, 60);
        GreedyRideMatcher matcher = new GreedyRideMatcher(cfg);

        CandidateEvaluation alone = matcher.evaluateSingle(new MatchProblem(m, 0, 1, eight, 3, 3, List.of(), List.of()),
                pickup("b", 3, 9000));
        assertFalse(alone.feasible());
        assertTrue(alone.reasons().get(0).startsWith("Adds 12 min"), alone.reasons().toString());

        MatchResult r = matcher.match(new MatchProblem(m, 0, 1, eight, 3, 3, List.of(),
                List.of(pickup("a", 2, 4000), pickup("b", 3, 9000))));
        assertEquals(List.of("a", "b"), selectedIds(r));
        assertEquals(1, r.selected().get(0).round());
        assertEquals(2, r.selected().get(1).round());
        assertTrue(r.rejected().isEmpty());
        assertTrue(r.plan().durationSeconds() > r.baseline().durationSeconds());
    }

    @Test
    void rejectsPassengersBehindTheDriver() {
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {-3, 0}});
        MatchResult r = new GreedyRideMatcher(MatchingConfig.defaults()).match(new MatchProblem(m, 0, 1, eight, 3, 3,
                List.of(), List.of(pickup("behind", 2, 0))));
        assertTrue(r.selected().isEmpty());
        assertTrue(rejection(r, "behind").reasons().get(0).startsWith("Pickup is farther from the destination"));
    }

    @Test
    void respectsTheRequestedPickupTime() {
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {5, 0}});
        // wants 07:30 (+/- 15 min) but the driver only reaches that point at 08:05
        MatchCandidate early = new MatchCandidate("early", "early", 2, null, eight.minusMinutes(30), 0, null);
        MatchCandidate onTime = new MatchCandidate("ontime", "ontime", 2, null, eight.plusMinutes(6), 0, null);
        MatchResult r = new GreedyRideMatcher(MatchingConfig.defaults()).match(new MatchProblem(m, 0, 1, eight, 3, 3,
                List.of(), List.of(early, onTime)));
        assertEquals(List.of("ontime"), selectedIds(r));
        assertTrue(rejection(r, "early").reasons().get(0).contains("after the latest pickup time 07:45"),
                rejection(r, "early").reasons().toString());
        double timeFactor = r.selected().get(0).factors().get("pickupTime");
        assertTrue(timeFactor > 0.9 && timeFactor < 1.0, "pickupTime factor " + timeFactor);
    }

    @Test
    void fromUniversityTripsCheckDropOffAndDepartureTime() {
        // campus (0,0) -> driver's home (10,0). "home" drops off on the way, "past" is beyond the destination,
        // "late" boards at campus but wanted to leave at 09:00
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {6, 0.3}, {14, 0}});
        MatchCandidate home = new MatchCandidate("home", "home", null, 2, null, 300, null);
        MatchCandidate past = new MatchCandidate("past", "past", null, 3, null, 0, null);
        MatchCandidate late = new MatchCandidate("late", "late", null, null, eight.plusHours(1), 0, null);
        MatchResult r = new GreedyRideMatcher(MatchingConfig.defaults()).match(new MatchProblem(m, 0, 1, eight, 3, 3,
                List.of(), List.of(home, past, late)));
        assertEquals(List.of("home"), selectedIds(r));
        assertTrue(rejection(r, "past").reasons().get(0).startsWith("Drop-off is beyond the driver's destination"));
        assertTrue(rejection(r, "late").reasons().get(0).startsWith("The trip leaves at 08:00"));
        assertEquals(eight, r.selected().get(0).pickupEta());
    }

    @Test
    void keepsAcceptedPassengersAndHonoursMinimumScore() {
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {6, 0.3}, {3, 0.3}});
        MatchingConfig strict = TestMatrices.config(2000, 8000, 0.99, 0.5, true, 60);
        MatchResult r = new GreedyRideMatcher(strict).match(new MatchProblem(m, 0, 1, eight, 2, 3,
                List.of(pickup("accepted", 2, 300)), List.of(pickup("new", 3, 300))));
        assertTrue(r.selected().isEmpty());
        assertTrue(rejection(r, "new").reasons().get(0).startsWith("Match score"), rejection(r, "new").reasons().toString());
        assertEquals(1, r.plan().stops().size());
        assertEquals("accepted:P", r.plan().stops().get(0).id());

        MatchResult relaxed = new GreedyRideMatcher(MatchingConfig.defaults()).match(new MatchProblem(m, 0, 1, eight, 2, 3,
                List.of(pickup("accepted", 2, 300)), List.of(pickup("new", 3, 300))));
        assertEquals(List.of("new:P", "accepted:P"), relaxed.plan().stops().stream().map(RouteStop::id).toList());
        assertEquals(1, relaxed.seatsLeft());
    }

    @Test
    void noRoadBetweenStartAndEndRejectsEveryone() {
        RouteMatrix m = new RouteMatrix(3, false);
        MatchResult r = new GreedyRideMatcher(MatchingConfig.defaults()).match(new MatchProblem(m, 0, 1, eight, 3, 3,
                List.of(), List.of(pickup("x", 2, 0))));
        assertTrue(r.selected().isEmpty());
        assertEquals("No road route between the trip start and its destination", r.rejected().get(0).reasons().get(0));
    }

    @Test
    void invalidConfigurationIsRefused() {
        MatchingConfig d = MatchingConfig.defaults();
        assertThrows(IllegalArgumentException.class, () -> new MatchingConfig(d.maxCandidates(), d.maxRouteOffsetMeters(),
                d.maxDetourSeconds(), d.maxTotalDetourSeconds(), d.maxDetourMeters(), d.pickupToleranceSeconds(),
                d.maxFartherThanOriginSeconds(), d.minScore(), 0, 0, 0, 0, 0, 0,
                d.greedyDetourWeight(), d.useTwoOpt(), d.dwellSeconds(), d.samePlaceMeters(), d.maxStops()));
        assertThrows(IllegalArgumentException.class, () -> TestMatrices.config(2000, 8000, 1.5, 0.5, true, 60));
    }

    @Test
    void aFullCarStillReportsTheRealReasonForUnsuitableRequests() {
        // one seat: "on" takes it, "behind" was never suitable and must say why, not just "no seats"
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {3, 0.2}, {-3, 0}, {6, 0.2}});
        MatchResult r = new GreedyRideMatcher(MatchingConfig.defaults()).match(new MatchProblem(m, 0, 1, eight, 1, 3,
                List.of(), List.of(pickup("on", 2, 200), pickup("behind", 3, 0), pickup("later", 4, 200))));
        assertEquals(1, r.selected().size());
        assertTrue(rejection(r, "behind").reasons().get(0).startsWith("Pickup is farther from the destination"));
        assertTrue(r.rejected().stream().anyMatch(x -> x.reasons().get(0).startsWith("No seats left")));
    }
}
