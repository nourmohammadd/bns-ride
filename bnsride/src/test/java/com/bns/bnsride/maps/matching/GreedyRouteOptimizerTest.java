package com.bns.bnsride.maps.matching;

import com.bns.bnsride.maps.routing.RouteMatrix;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GreedyRouteOptimizerTest {

    final LocalDateTime eight = LocalDateTime.of(2026, 11, 8, 8, 0);

    static RouteStop pickup(String id, int index) {
        return new RouteStop(id, id, id, RouteStop.Kind.PICKUP, index, null, null, null);
    }

    static List<String> ids(RoutePlan plan) {
        return plan.stops().stream().map(RouteStop::id).toList();
    }

    @Test
    void visitsStopsAlongTheWayInOrder() {
        // 0 start, 1 end, stops at 6 km, 2 km, 4 km on the straight road
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {6, 0}, {2, 0}, {4, 0}});
        RoutePlan plan = new GreedyRouteOptimizer(0.5, 60, true)
                .optimize(m, 0, 1, eight, List.of(pickup("c", 2), pickup("a", 3), pickup("b", 4)));
        assertEquals(List.of("a", "b", "c"), ids(plan));
        assertTrue(plan.feasible());
        assertEquals(10 * 60 + 3 * 60, plan.durationSeconds()); // 10 min driving + 3 stops x 60 s
        assertEquals(eight.plusMinutes(2), plan.arrivals().get(0));
        assertEquals(10_000, plan.distanceMeters());
    }

    @Test
    void twoOptRepairsAPoorGreedyOrder() {
        // a line: start 0, end at 10, stops at 1, -3.5 and 5. Nearest-next goes 1 -> 5 -> -3.5 (27 min);
        // the best order is -3.5 -> 1 -> 5 (17 min). 2-opt finds it with two segment reversals.
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {1, 0}, {-3.5, 0}, {5, 0}});
        List<RouteStop> stops = List.of(pickup("a", 2), pickup("b", 3), pickup("c", 4));

        RoutePlan greedyOnly = new GreedyRouteOptimizer(0, 0, false).optimize(m, 0, 1, eight, stops);
        assertEquals(List.of("a", "c", "b"), ids(greedyOnly));
        assertEquals(27 * 60, greedyOnly.durationSeconds());
        assertEquals(0, greedyOnly.twoOptImprovementSeconds());

        RoutePlan improved = new GreedyRouteOptimizer(0, 0, true).optimize(m, 0, 1, eight, stops);
        assertEquals(List.of("b", "a", "c"), ids(improved));
        assertEquals(17 * 60, improved.durationSeconds());
        assertEquals(27 * 60, improved.greedyDurationSeconds());
        assertEquals(10 * 60, improved.twoOptImprovementSeconds());
        assertTrue(improved.twoOptMoves() >= 1);
    }

    @Test
    void aTightPickupWindowIsServedFirstEvenWhenFarther() {
        // "near" is 1 km away, "urgent" is 4 km away but must be picked up by 08:05
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {1, 0}, {4, 0}});
        RouteStop near = pickup("near", 2);
        RouteStop urgent = new RouteStop("urgent", "urgent", "urgent", RouteStop.Kind.PICKUP, 3,
                null, eight.plusMinutes(5), null);
        RouteMatrix detour = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {-1, 0}, {4, 0}});
        // "near" sits behind the start: visiting it first would make "urgent" late
        RoutePlan plan = new GreedyRouteOptimizer(0, 60, true).optimize(detour, 0, 1, eight, List.of(near, urgent));
        assertEquals("urgent", plan.stops().get(0).id());
        assertTrue(plan.feasible());
        RoutePlan easy = new GreedyRouteOptimizer(0, 60, true).optimize(m, 0, 1, eight, List.of(near, urgent));
        assertTrue(easy.feasible());
    }

    @Test
    void waitsWhenArrivingBeforeTheWindowAndReportsLateness() {
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {2, 0}});
        RouteStop later = new RouteStop("p", "p", "p", RouteStop.Kind.PICKUP, 2,
                eight.plusMinutes(10), eight.plusMinutes(20), null);
        RoutePlan plan = new GreedyRouteOptimizer(0.5, 0, true).optimize(m, 0, 1, eight, List.of(later));
        assertEquals(eight.plusMinutes(10), plan.arrivals().get(0));
        assertEquals(8 * 60, plan.waitSeconds());
        assertEquals(18 * 60, plan.durationSeconds());

        RouteStop missed = new RouteStop("q", "q", "q", RouteStop.Kind.PICKUP, 2, null, eight.plusMinutes(1), null);
        RoutePlan late = new GreedyRouteOptimizer(0.5, 0, true).optimize(m, 0, 1, eight, List.of(missed));
        assertFalse(late.feasible());
        assertTrue(late.problem().contains("after the latest pickup time"), late.problem());
    }

    @Test
    void aDropOffNeverComesBeforeItsPickup() {
        // the drop-off point is nearer to the start than the pickup point
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}, {8, 0}, {2, 0}});
        RouteStop p = new RouteStop("x:P", "x", "pickup", RouteStop.Kind.PICKUP, 2, null, null, null);
        RouteStop d = new RouteStop("x:D", "x", "drop-off", RouteStop.Kind.DROPOFF, 3, null, null, "x:P");
        RoutePlan plan = new GreedyRouteOptimizer(0, 0, true).optimize(m, 0, 1, eight, List.of(d, p));
        assertEquals(List.of("x:P", "x:D"), ids(plan));
        assertTrue(plan.feasible());
    }

    @Test
    void noStopsMeansTheDirectRoute() {
        RouteMatrix m = TestMatrices.plane(new double[][]{{0, 0}, {10, 0}});
        RoutePlan plan = new GreedyRouteOptimizer(0.5, 60, true).optimize(m, 0, 1, eight, List.of());
        assertEquals(600, plan.durationSeconds());
        assertEquals(eight.plusMinutes(10), plan.endArrival());
        assertTrue(plan.stops().isEmpty());
    }

    @Test
    void unreachableStopMakesTheRouteInfeasible() {
        RouteMatrix m = new RouteMatrix(3, false);
        m.set(0, 1, 600, 10_000);
        RoutePlan plan = new GreedyRouteOptimizer(0.5, 60, true).optimize(m, 0, 1, eight, List.of(pickup("lost", 2)));
        assertFalse(plan.feasible());
        assertTrue(plan.problem().startsWith("No road route"), plan.problem());
    }
}
