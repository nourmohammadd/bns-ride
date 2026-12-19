package com.bns.bnsride.maps;

import com.bns.bnsride.controller.TripController;
import com.bns.bnsride.dto.TripResponse;
import com.bns.bnsride.maps.MapsViews.MatchInfoView;
import com.bns.bnsride.maps.MapsViews.MatchingView;
import com.bns.bnsride.maps.MapsViews.NotSuggestedRequestView;
import com.bns.bnsride.maps.MapsViews.PlaceView;
import com.bns.bnsride.maps.MapsViews.PlanView;
import com.bns.bnsride.maps.MapsViews.SearchItemView;
import com.bns.bnsride.maps.MapsViews.SearchView;
import com.bns.bnsride.maps.MapsViews.StopView;
import com.bns.bnsride.maps.MapsViews.SuggestedRequestView;
import com.bns.bnsride.maps.matching.CandidateEvaluation;
import com.bns.bnsride.maps.matching.GreedyRideMatcher;
import com.bns.bnsride.maps.matching.GreedyRouteOptimizer;
import com.bns.bnsride.maps.matching.MatchCandidate;
import com.bns.bnsride.maps.matching.MatchProblem;
import com.bns.bnsride.maps.matching.MatchResult;
import com.bns.bnsride.maps.matching.MatchingConfig;
import com.bns.bnsride.maps.matching.RoutePlan;
import com.bns.bnsride.maps.matching.RouteStop;
import com.bns.bnsride.maps.routing.GeoMath;
import com.bns.bnsride.maps.routing.GeoPoint;
import com.bns.bnsride.maps.routing.PolylineCodec;
import com.bns.bnsride.maps.routing.RouteMatrix;
import com.bns.bnsride.maps.routing.RouteResult;
import com.bns.bnsride.maps.routing.RoutingService;
import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.TripLiveLocation;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.TripLiveLocationRepository;
import com.bns.bnsride.repository.TripRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Connects the database (trips, bookings, live locations) to the routing client and the
 * algorithms. Three jobs, kept apart:
 * <ul>
 *   <li>driver side: Greedy Ride Matching over a trip's pending requests ({@link #matchTrip})</li>
 *   <li>route side: Greedy Route Optimization of the accepted passengers' stops ({@link #remainingRoute})</li>
 *   <li>passenger side: filtering and ranking of scheduled or instant trips for one passenger
 *       ({@link #searchScheduled}, {@link #searchInstant})</li>
 * </ul>
 */
@Service
public class RideMatchingService {

    private static final String TO_UNI = "TO_UNIVERSITY";
    private static final String FROM_UNI = "FROM_UNIVERSITY";

    private final MapsSettings settings;
    private final RoutingService routing;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final TripLiveLocationRepository liveLocations;
    private final GreedyRideMatcher matcher;
    private final GreedyRouteOptimizer optimizer;

    public RideMatchingService(MapsSettings settings, RoutingService routing, TripRepository trips,
                               BookingRepository bookings, TripLiveLocationRepository liveLocations) {
        this.settings = settings;
        this.routing = routing;
        this.trips = trips;
        this.bookings = bookings;
        this.liveLocations = liveLocations;
        this.matcher = new GreedyRideMatcher(settings.matching());
        this.optimizer = matcher.optimizer();
    }

    private MatchingConfig cfg() {
        return settings.matching();
    }

    // =================================================================== trip geometry

    public static GeoPoint origin(Trip t) {
        return GeoPoint.ofNullable(t.getOriginLatitude(), t.getOriginLongitude());
    }

    public static GeoPoint destination(Trip t) {
        return GeoPoint.ofNullable(t.getDestinationLatitude(), t.getDestinationLongitude());
    }

    /** Where and when the driver starts from, for planning. */
    public record Start(GeoPoint point, boolean live, LocalDateTime time) {
    }

    /** The driver's last position if it is recent enough to plan with. */
    public Optional<TripLiveLocation> freshLocation(Trip t) {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(settings.locationMaxAgeMinutes());
        return liveLocations.findById(t.getId())
                .filter(TripLiveLocation::hasPosition)
                .filter(l -> l.getUpdatedAt() != null && l.getUpdatedAt().isAfter(cutoff));
    }

    public Start start(Trip t, LocalDateTime now) {
        boolean moving = "IN_PROGRESS".equals(t.getStatus())
                || (t.isInstant() && ("OPEN".equals(t.getStatus()) || "FULL".equals(t.getStatus())));
        GeoPoint point = origin(t);
        boolean live = false;
        if (moving) {
            Optional<TripLiveLocation> fresh = freshLocation(t);
            if (fresh.isPresent()) {
                point = GeoPoint.ofNullable(fresh.get().getLatitude(), fresh.get().getLongitude());
                live = point != null;
                if (point == null) point = origin(t);
            }
        }
        LocalDateTime time;
        if ("IN_PROGRESS".equals(t.getStatus())) {
            time = now;
        } else {
            time = t.getDepartureTime().isBefore(now) ? now : t.getDepartureTime();
        }
        return new Start(point, live, time);
    }

    /** The planned road (decoded polyline), or the straight origin-destination line for older trips. */
    private static List<GeoPoint> plannedPath(Trip t) {
        List<GeoPoint> path = new ArrayList<>();
        if (t.getRoutePolyline() != null && !t.getRoutePolyline().isBlank()) {
            try {
                path.addAll(PolylineCodec.decode(t.getRoutePolyline()));
            } catch (IllegalArgumentException ignored) {
                path.clear();
            }
        }
        if (path.size() < 2) {
            path.clear();
            GeoPoint o = origin(t);
            GeoPoint d = destination(t);
            if (o != null) path.add(o);
            if (d != null) path.add(d);
        }
        return path;
    }

    /** Straight-line distance from the passenger's point(s) to the driver's route (pre-filter only). */
    private static double routeOffset(Pts pts, List<GeoPoint> path, GeoPoint start, GeoPoint end) {
        double worst = 0;
        for (GeoPoint p : new GeoPoint[]{pts.pickup(), pts.dropoff()}) {
            if (p == null) continue;
            double best = GeoMath.distanceToPathMeters(p, path);
            if (start != null && end != null) {
                best = Math.min(best, GeoMath.distanceToSegmentMeters(p, start, end));
            }
            worst = Math.max(worst, best);
        }
        return worst;
    }

    /** Passenger points after snapping: a point within app.match.same-place-meters of the start/end is not a separate stop. */
    private record Pts(GeoPoint pickup, GeoPoint dropoff) {
    }

    private Pts snap(GeoPoint pickup, GeoPoint dropoff, GeoPoint start, GeoPoint end) {
        double same = cfg().samePlaceMeters();
        GeoPoint p = pickup;
        GeoPoint d = dropoff;
        if (p != null && start != null && GeoMath.haversineMeters(p, start) <= same) p = null;
        if (d != null && end != null && GeoMath.haversineMeters(d, end) <= same) d = null;
        return new Pts(p, d);
    }

    private static GeoPoint pickupOf(Booking b) {
        return GeoPoint.ofNullable(b.getPickupLatitude(), b.getPickupLongitude());
    }

    private static GeoPoint dropoffOf(Booking b) {
        return GeoPoint.ofNullable(b.getDropoffLatitude(), b.getDropoffLongitude());
    }

    private static String stopKey(Booking b) {
        return "b" + b.getId();
    }

    // =================================================================== driver: greedy matching

    public MatchingView matchTrip(Trip trip) {
        LocalDateTime now = LocalDateTime.now();
        List<Booking> all = bookings.findByTripIdOrderByCreatedAtAsc(trip.getId());
        List<Booking> pending = all.stream().filter(b -> "PENDING".equals(b.getStatus())).toList();
        List<Booking> accepted = all.stream()
                .filter(b -> "CONFIRMED".equals(b.getStatus()) && !"NO_SHOW".equals(b.getAttendance()))
                .toList();

        if (!"OPEN".equals(trip.getStatus()) && !"FULL".equals(trip.getStatus())) {
            return emptyMatching(trip, "Smart matching is available before the trip starts", pending, null);
        }
        Start start = start(trip, now);
        GeoPoint end = destination(trip);
        if (start.point() == null || end == null) {
            return emptyMatching(trip, "This trip has no map locations, so its requests can only be reviewed manually",
                    pending, "The trip has no location on the map");
        }

        List<GeoPoint> points = new ArrayList<>(List.of(start.point(), end));
        Map<String, Booking> byKey = new HashMap<>();
        List<GeoPoint> path = plannedPath(trip);

        List<MatchCandidate> committed = new ArrayList<>();
        int stopCount = 0;
        for (Booking b : accepted) {
            Pts pts = snap(pickupOf(b), dropoffOf(b), start.point(), end);
            if (pts.pickup() == null && pts.dropoff() == null) continue;   // rides from the start to the end
            Integer pi = add(points, pts.pickup());
            Integer di = add(points, pts.dropoff());
            stopCount += (pi == null ? 0 : 1) + (di == null ? 0 : 1);
            byKey.put(stopKey(b), b);
            committed.add(new MatchCandidate(stopKey(b), b.getPassenger().getFullName(), pi, di,
                    b.getRequestedPickupTime(), 0, b.getCreatedAt()));
        }

        List<NotSuggestedRequestView> notSuggested = new ArrayList<>();
        record Eligible(Booking booking, Pts pts, double offset) {
        }
        List<Eligible> eligible = new ArrayList<>();
        for (Booking b : pending) {
            if (!b.hasPickupPoint() && !b.hasDropoffPoint()) {
                notSuggested.add(notSuggested(b, List.of("No location on the map (the request was sent without one). Review it manually")));
                continue;
            }
            Pts pts = snap(pickupOf(b), dropoffOf(b), start.point(), end);
            double offset = routeOffset(pts, path, start.point(), end);
            if (offset > cfg().maxRouteOffsetMeters()) {
                notSuggested.add(notSuggested(b, List.of(String.format(Locale.ROOT,
                        "%.1f km from the driver's route (limit %.1f km)", offset / 1000, cfg().maxRouteOffsetMeters() / 1000))));
                continue;
            }
            eligible.add(new Eligible(b, pts, offset));
        }
        eligible.sort(Comparator.comparingDouble(Eligible::offset));

        List<MatchCandidate> candidates = new ArrayList<>();
        for (Eligible e : eligible) {
            int stops = (e.pts().pickup() == null ? 0 : 1) + (e.pts().dropoff() == null ? 0 : 1);
            if (candidates.size() >= cfg().maxCandidates() || stopCount + stops > cfg().maxStops()) {
                notSuggested.add(notSuggested(e.booking(), List.of(
                        "Not compared this time: the " + candidates.size() + " closest requests were compared first")));
                continue;
            }
            Integer pi = add(points, e.pts().pickup());
            Integer di = add(points, e.pts().dropoff());
            stopCount += stops;
            byKey.put(stopKey(e.booking()), e.booking());
            candidates.add(new MatchCandidate(stopKey(e.booking()), e.booking().getPassenger().getFullName(), pi, di,
                    e.booking().getRequestedPickupTime(), e.offset(), e.booking().getCreatedAt()));
        }

        if (candidates.isEmpty() && committed.isEmpty()) {
            RouteMatrix m = routing.matrix(points, List.of(0), List.of(1), start.time());
            long dur = m.reachable(0, 1) ? m.duration(0, 1) : 0;
            long dist = m.reachable(0, 1) ? m.distance(0, 1) : 0;
            return new MatchingView(trip.getId(), true,
                    pending.isEmpty() ? "No pending requests" : "No pending request is close enough to your route",
                    m.estimated(), trip.getAvailableSeats(), trip.getAvailableSeats(), dur, dist,
                    List.of(), notSuggested, null, null, settingsView());
        }

        List<Integer> stopIndexes = new ArrayList<>();
        for (int i = 2; i < points.size(); i++) stopIndexes.add(i);
        List<Integer> origins = new ArrayList<>();
        origins.add(0);
        origins.addAll(stopIndexes);
        List<Integer> destinations = new ArrayList<>(stopIndexes);
        destinations.add(1);
        RouteMatrix m = routing.matrix(points, origins, destinations, start.time());

        MatchResult r = matcher.match(new MatchProblem(m, 0, 1, start.time(), trip.getAvailableSeats(),
                trip.getTotalSeats(), committed, candidates));

        List<SuggestedRequestView> suggested = new ArrayList<>();
        for (MatchResult.Selection s : r.selected()) {
            Booking b = byKey.get(s.id());
            suggested.add(new SuggestedRequestView(b.getId(), b.getPassenger().getFullName(), s.round(),
                    round2(s.score()), roundFactors(s.factors()), s.addedSeconds(), s.addedMeters(),
                    text(s.pickupEta()), text(s.dropoffEta()), s.explanation(),
                    PlaceView.of(pickupOf(b), b.getPickupLabel()), PlaceView.of(dropoffOf(b), b.getDropoffLabel())));
        }
        for (MatchResult.Rejection x : r.rejected()) {
            notSuggested.add(notSuggested(byKey.get(x.id()), x.reasons()));
        }

        PlanView current = planView(r.baseline(), points, byKey, null, true);
        String polyline = null;
        if (!r.plan().stops().isEmpty() && r.plan().feasible()) {
            List<GeoPoint> via = r.plan().stops().stream().map(s -> points.get(s.pointIndex())).toList();
            polyline = routing.route(start.point(), end, via, start.time()).encodedPolyline();
        }
        PlanView proposed = planView(r.plan(), points, byKey, polyline, true);

        String message = pending.isEmpty()
                ? "No pending requests"
                : suggested.isEmpty()
                ? "No pending request fits this trip right now"
                : suggested.size() + " request(s) suggested. Accepting is still your decision";
        return new MatchingView(trip.getId(), true, message, r.estimated(), trip.getAvailableSeats(), r.seatsLeft(),
                r.directDurationSeconds(), r.directDistanceMeters(), suggested, notSuggested, current, proposed,
                settingsView());
    }

    private MatchingView emptyMatching(Trip trip, String message, List<Booking> pending, String reason) {
        List<NotSuggestedRequestView> list = new ArrayList<>();
        if (reason != null) {
            for (Booking b : pending) list.add(notSuggested(b, List.of(reason)));
        }
        return new MatchingView(trip.getId(), false, message, false, trip.getAvailableSeats(), trip.getAvailableSeats(),
                0, 0, List.of(), list, null, null, settingsView());
    }

    private NotSuggestedRequestView notSuggested(Booking b, List<String> reasons) {
        return new NotSuggestedRequestView(b.getId(), b.getPassenger().getFullName(), reasons,
                PlaceView.of(pickupOf(b), b.getPickupLabel()), PlaceView.of(dropoffOf(b), b.getDropoffLabel()));
    }

    private Map<String, Object> settingsView() {
        MatchingConfig c = cfg();
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("maxRouteOffsetMeters", c.maxRouteOffsetMeters());
        s.put("maxDetourSeconds", c.maxDetourSeconds());
        s.put("maxTotalDetourSeconds", c.maxTotalDetourSeconds());
        s.put("maxDetourMeters", c.maxDetourMeters());
        s.put("pickupToleranceSeconds", c.pickupToleranceSeconds());
        s.put("minScore", c.minScore());
        Map<String, Double> w = new LinkedHashMap<>();
        w.put("detourTime", c.weightDetourTime());
        w.put("routeOffset", c.weightRouteOffset());
        w.put("pickupTime", c.weightPickupTime());
        w.put("detourDistance", c.weightDetourDistance());
        w.put("destination", c.weightDestination());
        w.put("seats", c.weightSeats());
        s.put("weights", w);
        s.put("greedyDetourWeight", c.greedyDetourWeight());
        s.put("twoOpt", c.useTwoOpt());
        return s;
    }

    // =================================================================== route: pickup order of accepted passengers

    public record RemainingStop(String stopId, Booking booking, RouteStop.Kind kind, GeoPoint point,
                                LocalDateTime eta, long secondsFromStart, long metersFromStart) {
    }

    public record RemainingRoute(Start start, GeoPoint end, List<RemainingStop> stops, String polyline,
                                 long distanceMeters, long durationSeconds, LocalDateTime arrivalAtDestination,
                                 RoutePlan plan, boolean estimated, List<String> order) {
    }

    /**
     * Optimized order of the stops still ahead (accepted passengers not yet picked up, and drop-offs),
     * from the driver's current start, plus the road geometry and ETAs from Google Compute Routes.
     * previousOrder keeps the earlier order unless the new one saves app.tracking.reorder-min-gain-seconds.
     */
    public RemainingRoute remainingRoute(Trip trip, Start start, List<String> previousOrder) {
        GeoPoint end = destination(trip);
        if (start.point() == null || end == null) return null;

        List<GeoPoint> points = new ArrayList<>(List.of(start.point(), end));
        List<RouteStop> stops = new ArrayList<>();
        Map<String, Booking> byStop = new HashMap<>();
        for (Booking b : bookings.findByTripIdAndStatus(trip.getId(), "CONFIRMED")) {
            if ("NO_SHOW".equals(b.getAttendance())) continue;
            Pts pts = snap(pickupOf(b), dropoffOf(b), start.point(), end);
            String pickupId = null;
            if (pts.pickup() != null && b.getAttendance() == null) {
                pickupId = stopKey(b) + ":P";
                stops.add(new RouteStop(pickupId, stopKey(b), b.getPassenger().getFullName(), RouteStop.Kind.PICKUP,
                        add(points, pts.pickup()), null, null, null));
                byStop.put(pickupId, b);
            }
            if (pts.dropoff() != null) {
                String id = stopKey(b) + ":D";
                stops.add(new RouteStop(id, stopKey(b), b.getPassenger().getFullName(), RouteStop.Kind.DROPOFF,
                        add(points, pts.dropoff()), null, null, pickupId));
                byStop.put(id, b);
            }
        }

        RoutePlan plan;
        boolean estimated;
        if (stops.size() >= 2) {
            List<Integer> stopIndexes = new ArrayList<>();
            for (int i = 2; i < points.size(); i++) stopIndexes.add(i);
            List<Integer> origins = new ArrayList<>(List.of(0));
            origins.addAll(stopIndexes);
            List<Integer> destinations = new ArrayList<>(stopIndexes);
            destinations.add(1);
            RouteMatrix m = routing.matrix(points, origins, destinations, start.time());
            estimated = m.estimated();
            plan = optimizer.optimize(m, 0, 1, start.time(), stops);
            if (previousOrder != null && sameStops(previousOrder, stops)) {
                List<RouteStop> previous = new ArrayList<>();
                for (String id : previousOrder) {
                    stops.stream().filter(s -> s.id().equals(id)).findFirst().ifPresent(previous::add);
                }
                RoutePlan kept = optimizer.evaluate(m, 0, 1, start.time(), previous);
                boolean worthChanging = plan.feasible() && (!kept.feasible()
                        || kept.durationSeconds() - plan.durationSeconds() >= settings.reorderMinGainSeconds());
                if (!worthChanging) plan = kept;
            }
        } else {
            plan = new RoutePlan(List.copyOf(stops), List.of(), null, 0, 0, 0, true, null, 0, 0);
            estimated = false;
        }

        List<GeoPoint> via = plan.stops().stream().map(s -> points.get(s.pointIndex())).toList();
        RouteResult route = routing.route(start.point(), end, via, start.time());
        estimated = estimated || route.estimated();

        long dwell = cfg().dwellSeconds();
        List<RemainingStop> out = new ArrayList<>();
        long seconds = 0;
        long meters = 0;
        List<Long> legs = route.legDurationsSeconds();
        List<Long> legMeters = route.legDistancesMeters();
        boolean useLegs = legs != null && legs.size() == plan.stops().size() + 1;
        for (int i = 0; i < plan.stops().size(); i++) {
            RouteStop s = plan.stops().get(i);
            if (useLegs) {
                seconds += legs.get(i) + (i > 0 ? dwell : 0);
                meters += legMeters.get(i);
            } else if (i < plan.arrivals().size() && plan.arrivals().get(i) != null) {
                seconds = Duration.between(start.time(), plan.arrivals().get(i)).getSeconds();
            }
            out.add(new RemainingStop(s.id(), byStop.get(s.id()), s.kind(), points.get(s.pointIndex()),
                    start.time().plusSeconds(seconds), seconds, meters));
        }
        long total = useLegs
                ? legs.stream().mapToLong(Long::longValue).sum() + dwell * plan.stops().size()
                : route.durationSeconds() + dwell * plan.stops().size();
        List<String> order = plan.stops().stream().map(RouteStop::id).toList();
        return new RemainingRoute(start, end, out, route.encodedPolyline(), route.distanceMeters(), total,
                start.time().plusSeconds(total), plan, estimated, order);
    }

    private static boolean sameStops(List<String> previousOrder, List<RouteStop> stops) {
        Set<String> a = new HashSet<>(previousOrder);
        Set<String> b = new HashSet<>();
        for (RouteStop s : stops) b.add(s.id());
        return a.equals(b);
    }

    /** GET /api/trips/{id}/route. Other passengers' exact stops are hidden from a passenger viewer. */
    public MapsViews.TripRouteView tripRoute(Trip trip, Booking viewerBooking) {
        LocalDateTime now = LocalDateTime.now();
        Start start = start(trip, now);
        GeoPoint end = destination(trip);
        PlaceView originView = PlaceView.of(origin(trip), trip.getFromLocation());
        PlaceView destinationView = PlaceView.of(end, trip.getToLocation());
        String status = trip.getStatus();
        boolean active = "OPEN".equals(status) || "FULL".equals(status) || "IN_PROGRESS".equals(status);

        if (start.point() == null || end == null) {
            return new MapsViews.TripRouteView(trip.getId(), trip.rideTypeOrDefault(), status, false, null, false,
                    originView, destinationView, null, "This trip has no location on the map");
        }
        if (!active) {
            PlanView plain = new PlanView(List.of(), trip.getRoutePolyline(),
                    nz(trip.getRouteDistanceMeters()), nz(trip.getRouteDurationSeconds()), null, 0, 0, 0, 0, true, null);
            return new MapsViews.TripRouteView(trip.getId(), trip.rideTypeOrDefault(), status, false,
                    PlaceView.of(origin(trip), trip.getFromLocation()), false, originView, destinationView, plain,
                    "This trip is no longer active");
        }

        RemainingRoute rr = remainingRoute(trip, start, null);
        List<StopView> stops = new ArrayList<>();
        int i = 0;
        for (RemainingStop s : rr.stops()) {
            i++;
            boolean mine = viewerBooking == null || viewerBooking.getId().equals(s.booking().getId());
            String label = mine
                    ? s.booking().getPassenger().getFullName() + (s.kind() == RouteStop.Kind.PICKUP ? " (pickup)" : " (drop-off)")
                    : "Another passenger";
            stops.add(new StopView(i, mine ? s.stopId() : null, mine ? s.booking().getId() : null, s.kind().name(),
                    label, mine ? PlaceView.of(s.point(), labelOf(s)) : null, text(s.eta()), s.secondsFromStart()));
        }
        PlanView plan = new PlanView(stops, rr.polyline(), rr.distanceMeters(), rr.durationSeconds(),
                text(rr.arrivalAtDestination()), rr.plan().greedyDurationSeconds(), rr.plan().durationSeconds(),
                rr.plan().twoOptImprovementSeconds(), rr.plan().twoOptMoves(), rr.plan().feasible(), rr.plan().problem());
        boolean showStart = viewerBooking == null || start.live();
        return new MapsViews.TripRouteView(trip.getId(), trip.rideTypeOrDefault(), status, rr.estimated(),
                showStart ? PlaceView.of(start.point(), start.live() ? "Driver now" : trip.getFromLocation()) : null,
                start.live(), originView, destinationView, plan, null);
    }

    private static String labelOf(RemainingStop s) {
        Booking b = s.booking();
        String label = s.kind() == RouteStop.Kind.PICKUP ? b.getPickupLabel() : b.getDropoffLabel();
        return label == null || label.isBlank() ? "Pinned location" : label;
    }

    private PlanView planView(RoutePlan plan, List<GeoPoint> points, Map<String, Booking> byKey, String polyline,
                              boolean showPlaces) {
        List<StopView> stops = new ArrayList<>();
        for (int i = 0; i < plan.stops().size(); i++) {
            RouteStop s = plan.stops().get(i);
            Booking b = byKey.get(s.ownerId());
            LocalDateTime eta = i < plan.arrivals().size() ? plan.arrivals().get(i) : null;
            String kind = s.kind().name();
            String label = (b == null ? s.label() : b.getPassenger().getFullName())
                    + (s.kind() == RouteStop.Kind.PICKUP ? " (pickup)" : " (drop-off)");
            stops.add(new StopView(i + 1, s.id(), b == null ? null : b.getId(), kind, label,
                    showPlaces ? PlaceView.of(points.get(s.pointIndex()), label) : null, text(eta), null));
        }
        return new PlanView(stops, polyline, plan.distanceMeters(), plan.durationSeconds(), text(plan.endArrival()),
                plan.greedyDurationSeconds(), plan.durationSeconds(), plan.twoOptImprovementSeconds(),
                plan.twoOptMoves(), plan.feasible(), plan.problem());
    }

    // =================================================================== passenger: scheduled search

    public SearchView searchScheduled(User me, Long universityId, String direction, LocalDate date,
                                      GeoPoint point, LocalTime preferredTime) {
        String dir = direction(direction);
        LocalDateTime now = LocalDateTime.now();
        boolean female = "female".equalsIgnoreCase(me.getGender());

        // the same rules as the existing /api/trips/search, limited to scheduled (non-instant) trips
        List<Trip> list = trips.findByStatusAndAvailableSeatsGreaterThanAndDepartureTimeAfterOrderByDepartureTimeAsc(
                        "OPEN", 0, now).stream()
                .filter(t -> !t.getDriver().getId().equals(me.getId()))
                .filter(t -> !t.isFemaleOnly() || female)
                .filter(t -> !bookings.existsByTripIdAndPassengerId(t.getId(), me.getId()))
                .filter(t -> universityId == null
                        || (t.getUniversity() != null && t.getUniversity().getId().equals(universityId)))
                .filter(t -> t.getCommuteKey() == null)
                .filter(t -> !t.isInstant())
                .filter(t -> dir.equals(t.getDirection() == null ? TO_UNI : t.getDirection()))
                .filter(t -> date == null || t.getDepartureTime().toLocalDate().equals(date))
                .toList();

        List<TripContext> contexts = new ArrayList<>();
        List<TripResponse> withoutLocation = new ArrayList<>();
        for (Trip t : list) {
            GeoPoint o = origin(t);
            GeoPoint d = destination(t);
            if (o == null || d == null) {
                withoutLocation.add(TripController.toResponse(t));
                continue;
            }
            contexts.add(new TripContext(t, o, t.getDepartureTime(), d, plannedPath(t)));
        }

        // TO_UNIVERSITY: the point is the pickup. FROM_UNIVERSITY: the passenger boards on campus and the point is the drop-off.
        GeoPoint pickup = TO_UNI.equals(dir) ? point : null;
        GeoPoint dropoff = TO_UNI.equals(dir) ? null : point;
        Function<Trip, LocalDateTime> requested = t -> preferredTime == null
                ? null
                : t.getDepartureTime().toLocalDate().atTime(preferredTime);
        LocalDateTime matrixTime = contexts.stream().map(TripContext::startTime).min(Comparator.naturalOrder()).orElse(now);
        if (date != null && preferredTime != null) matrixTime = date.atTime(preferredTime);

        SearchView v = rank(contexts, pickup, dropoff, requested, matrixTime);
        String note = "Road distances and times come from Google Maps. Detours are estimated against the driver's "
                + "direct route; the driver's final pickup order is planned after accepting.";
        return new SearchView(v.estimated(), v.estimated() ? "Approximate values: Google Maps is not available right now" : note,
                v.suitable(), v.notSuitable(), withoutLocation);
    }

    // =================================================================== passenger: instant search

    public SearchView searchInstant(User me, Long universityId, String direction, GeoPoint pickup, GeoPoint dropoff) {
        String dir = direction(direction);
        List<TripContext> contexts = instantContexts(me, universityId, dir, pickup, null);
        SearchView v = rank(contexts.stream().filter(c -> c.problem() == null).toList(), pickup,
                FROM_UNI.equals(dir) ? dropoff : null, t -> null, LocalDateTime.now());
        List<SearchItemView> notSuitable = new ArrayList<>(v.notSuitable());
        for (TripContext c : contexts) {
            if (c.problem() != null) {
                notSuitable.add(new SearchItemView(TripController.toResponse(c.trip()), notSuitableInfo(List.of(c.problem()), null)));
            }
        }
        String note = v.suitable().isEmpty()
                ? "No driver is leaving now near you. Try again in a few minutes or book a scheduled ride"
                : "Drivers sorted by match. Times are road times from the driver's current location";
        return new SearchView(v.estimated(), v.estimated() ? "Approximate values: Google Maps is not available right now" : note,
                v.suitable(), notSuitable, List.of());
    }

    /** Re-checks one instant trip for one passenger right before the request is stored. */
    public MatchInfoView evaluateInstant(User me, Trip trip, GeoPoint pickup, GeoPoint dropoff) {
        String dir = trip.getDirection() == null ? TO_UNI : trip.getDirection();
        List<TripContext> contexts = instantContexts(me, null, dir, pickup, trip.getId());
        if (contexts.isEmpty()) {
            return notSuitableInfo(List.of("This instant ride is no longer available"), null);
        }
        TripContext c = contexts.get(0);
        if (c.problem() != null) return notSuitableInfo(List.of(c.problem()), null);
        SearchView v = rank(List.of(c), pickup, FROM_UNI.equals(dir) ? dropoff : null, t -> null, LocalDateTime.now());
        if (!v.suitable().isEmpty()) return v.suitable().get(0).match();
        if (!v.notSuitable().isEmpty()) return v.notSuitable().get(0).match();
        return notSuitableInfo(List.of("This instant ride does not fit your trip"), null);
    }

    private List<TripContext> instantContexts(User me, Long universityId, String dir, GeoPoint pickup, Long onlyTripId) {
        LocalDateTime now = LocalDateTime.now();
        boolean female = "female".equalsIgnoreCase(me.getGender());
        List<Trip> list = trips.findByRideTypeAndStatusAndAvailableSeatsGreaterThanAndDepartureTimeAfterOrderByDepartureTimeAsc(
                        Trip.RIDE_INSTANT, "OPEN", 0, now).stream()
                .filter(t -> onlyTripId == null || t.getId().equals(onlyTripId))
                .filter(t -> !t.getDriver().getId().equals(me.getId()))
                .filter(t -> !t.isFemaleOnly() || female)
                .filter(t -> onlyTripId != null || !bookings.existsByTripIdAndPassengerId(t.getId(), me.getId()))
                .filter(t -> universityId == null
                        || (t.getUniversity() != null && t.getUniversity().getId().equals(universityId)))
                .filter(t -> dir.equals(t.getDirection() == null ? TO_UNI : t.getDirection()))
                .toList();

        List<TripContext> out = new ArrayList<>();
        for (Trip t : list) {
            GeoPoint end = destination(t);
            Optional<TripLiveLocation> live = freshLocation(t);
            if (live.isEmpty()) {
                out.add(TripContext.unavailable(t, "The driver's location is not available right now"));
                continue;
            }
            GeoPoint at = GeoPoint.ofNullable(live.get().getLatitude(), live.get().getLongitude());
            if (at == null || end == null) {
                out.add(TripContext.unavailable(t, "This ride has no destination on the map"));
                continue;
            }
            double away = GeoMath.haversineMeters(at, pickup);
            if (away > settings.instantSearchRadiusMeters()) {
                out.add(TripContext.unavailable(t, String.format(Locale.ROOT, "The driver is %.1f km away (limit %.1f km)",
                        away / 1000, settings.instantSearchRadiusMeters() / 1000)));
                continue;
            }
            List<GeoPoint> path = new ArrayList<>();
            path.add(at);
            path.add(end);
            LocalDateTime leaves = t.getDepartureTime().isBefore(now) ? now : t.getDepartureTime();
            out.add(new TripContext(t, at, leaves, end, path));
        }
        return out;
    }

    // =================================================================== passenger ranking (shared)

    private record TripContext(Trip trip, GeoPoint start, LocalDateTime startTime, GeoPoint end,
                               List<GeoPoint> path, String problem) {
        TripContext(Trip trip, GeoPoint start, LocalDateTime startTime, GeoPoint end, List<GeoPoint> path) {
            this(trip, start, startTime, end, path, null);
        }

        static TripContext unavailable(Trip t, String why) {
            return new TripContext(t, null, null, null, List.of(), why);
        }
    }

    /**
     * Filters and ranks trips for one passenger: route-offset pre-filter, then ONE Route Matrix call
     * covering (passenger points + every driver start) x (passenger points + every destination),
     * then each trip is checked with the same constraints and score as the greedy matcher.
     */
    private SearchView rank(List<TripContext> contexts, GeoPoint pickup, GeoPoint dropoff,
                            Function<Trip, LocalDateTime> requested, LocalDateTime matrixTime) {
        List<SearchItemView> suitable = new ArrayList<>();
        List<SearchItemView> notSuitable = new ArrayList<>();
        record Ranked(TripContext ctx, Pts pts, double offset) {
        }
        List<Ranked> ranked = new ArrayList<>();
        for (TripContext c : contexts) {
            Pts pts = snap(pickup, dropoff, c.start(), c.end());
            double offset = routeOffset(pts, c.path(), c.start(), c.end());
            if (offset > cfg().maxRouteOffsetMeters()) {
                notSuitable.add(new SearchItemView(TripController.toResponse(c.trip()), notSuitableInfo(List.of(
                        String.format(Locale.ROOT, "%.1f km from the driver's route (limit %.1f km)",
                                offset / 1000, cfg().maxRouteOffsetMeters() / 1000)), offset)));
                continue;
            }
            ranked.add(new Ranked(c, pts, offset));
        }
        ranked.sort(Comparator.comparingDouble(Ranked::offset));
        if (ranked.size() > cfg().maxCandidates()) {
            for (Ranked r : ranked.subList(cfg().maxCandidates(), ranked.size())) {
                notSuitable.add(new SearchItemView(TripController.toResponse(r.ctx().trip()), notSuitableInfo(List.of(
                        "Not compared this time: " + cfg().maxCandidates() + " closer trips were compared first"), r.offset())));
            }
            ranked = new ArrayList<>(ranked.subList(0, cfg().maxCandidates()));
        }
        if (ranked.isEmpty()) return new SearchView(false, null, suitable, notSuitable, List.of());

        // one shared point list: passenger points first, then distinct starts and ends
        List<GeoPoint> points = new ArrayList<>();
        Integer pickupIndex = add(points, pickup);
        Integer dropoffIndex = add(points, dropoff);
        List<Integer> origins = new ArrayList<>();
        List<Integer> destinations = new ArrayList<>();
        if (pickupIndex != null) {
            origins.add(pickupIndex);
            destinations.add(pickupIndex);
        }
        if (dropoffIndex != null) {
            origins.add(dropoffIndex);
            destinations.add(dropoffIndex);
        }
        Map<String, Integer> indexByKey = new HashMap<>();
        Map<Long, int[]> tripIndexes = new HashMap<>();
        for (Ranked r : ranked) {
            int s = indexByKey.computeIfAbsent("s" + r.ctx().start().key(), k -> addAlways(points, r.ctx().start()));
            int e = indexByKey.computeIfAbsent("e" + r.ctx().end().key(), k -> addAlways(points, r.ctx().end()));
            if (!origins.contains(s)) origins.add(s);
            if (!destinations.contains(e)) destinations.add(e);
            tripIndexes.put(r.ctx().trip().getId(), new int[]{s, e});
        }
        RouteMatrix m = routing.matrix(points, origins, destinations, matrixTime);

        for (Ranked r : ranked) {
            Trip t = r.ctx().trip();
            int[] se = tripIndexes.get(t.getId());
            Integer pi = r.pts().pickup() == null ? null : pickupIndex;
            Integer di = r.pts().dropoff() == null ? null : dropoffIndex;
            MatchProblem problem = new MatchProblem(m, se[0], se[1], r.ctx().startTime(), t.getAvailableSeats(),
                    t.getTotalSeats(), List.of(), List.of());
            MatchCandidate me = new MatchCandidate("you", "you", pi, di, requested.apply(t), r.offset(), null);
            CandidateEvaluation e = matcher.evaluateSingle(problem, me);

            Long toPickupSeconds = null;
            Long toPickupMeters = null;
            if (pi != null && m.reachable(se[0], pi)) {
                toPickupSeconds = m.duration(se[0], pi);
                toPickupMeters = m.distance(se[0], pi);
            } else if (pi == null) {
                toPickupSeconds = 0L;
                toPickupMeters = 0L;
            }
            MatchInfoView info = new MatchInfoView(e.feasible(), round2(e.score()), roundFactors(e.factors()),
                    e.reasons(), e.feasible() ? e.addedSeconds() : null, e.feasible() ? e.addedMeters() : null,
                    toPickupSeconds, toPickupMeters, text(e.pickupEta()), text(e.dropoffEta()),
                    (double) Math.round(r.offset()), round2(e.sharedRouteRatio()), m.estimated());
            SearchItemView item = new SearchItemView(TripController.toResponse(t), info);
            if (e.feasible()) suitable.add(item);
            else notSuitable.add(item);
        }
        suitable.sort(Comparator.comparingDouble((SearchItemView x) -> x.match().score()).reversed());
        return new SearchView(m.estimated(), null, suitable, notSuitable, List.of());
    }

    private static MatchInfoView notSuitableInfo(List<String> reasons, Double offset) {
        return new MatchInfoView(false, 0, Map.of(), reasons, null, null, null, null, null, null,
                offset == null ? null : (double) Math.round(offset), null, false);
    }

    // =================================================================== helpers

    private static String direction(String direction) {
        String dir = direction == null ? "" : direction.trim().toUpperCase();
        if (!dir.equals(TO_UNI) && !dir.equals(FROM_UNI)) {
            throw new ApiProblem(HttpStatus.BAD_REQUEST, "direction must be TO_UNIVERSITY or FROM_UNIVERSITY");
        }
        return dir;
    }

    private static Integer add(List<GeoPoint> points, GeoPoint p) {
        if (p == null) return null;
        points.add(p);
        return points.size() - 1;
    }

    private static int addAlways(List<GeoPoint> points, GeoPoint p) {
        points.add(p);
        return points.size() - 1;
    }

    private static String text(LocalDateTime t) {
        return t == null ? null : t.withNano(0).toString();
    }

    private static long nz(Integer v) {
        return v == null ? 0 : v;
    }

    private static double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private static Map<String, Double> roundFactors(Map<String, Double> f) {
        Map<String, Double> out = new LinkedHashMap<>();
        f.forEach((k, v) -> out.put(k, round2(v)));
        return out;
    }
}
