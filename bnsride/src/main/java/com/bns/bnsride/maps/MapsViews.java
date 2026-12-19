package com.bns.bnsride.maps;

import com.bns.bnsride.dto.TripResponse;
import com.bns.bnsride.maps.routing.GeoPoint;

import java.util.List;
import java.util.Map;

/** JSON response shapes of the Google Maps endpoints. Times use the same format as the rest of the API. */
public final class MapsViews {

    private MapsViews() {
    }

    public record PlaceView(double latitude, double longitude, String label) {
        public static PlaceView of(GeoPoint p, String label) {
            return p == null ? null : new PlaceView(p.latitude(), p.longitude(), label);
        }
    }

    // ---------------- POST /api/maps/route ----------------

    public record RouteView(PlaceView origin, PlaceView destination, String polyline,
                            long distanceMeters, long durationSeconds, boolean estimated) {
    }

    public record StatusView(boolean routesApiConfigured, boolean usingGoogle, String lastSuccessAt,
                             String lastFailureAt, String lastError, int driverUpdateIntervalSeconds,
                             int passengerPollSeconds, int instantMaxLeadMinutes) {
    }

    // ---------------- route plans ----------------

    public record StopView(int order, String stopId, Long bookingId, String kind, String label,
                           PlaceView place, String eta, Long etaSeconds) {
    }

    public record PlanView(List<StopView> stops, String polyline, long distanceMeters, long durationSeconds,
                           String arrivalAtDestination, long greedyDurationSeconds, long finalDurationSeconds,
                           long twoOptImprovementSeconds, int twoOptMoves, boolean feasible, String problem) {
    }

    public record TripRouteView(Long tripId, String rideType, String tripStatus, boolean estimated,
                                PlaceView start, boolean startIsLive, PlaceView origin, PlaceView destination,
                                PlanView plan, String message) {
    }

    // ---------------- GET /api/trips/{id}/matching ----------------

    public record SuggestedRequestView(Long bookingId, String passengerName, int round, double score,
                                       Map<String, Double> factors, long addedSeconds, long addedMeters,
                                       String estimatedPickupTime, String estimatedDropoffTime, String explanation,
                                       PlaceView pickup, PlaceView dropoff) {
    }

    public record NotSuggestedRequestView(Long bookingId, String passengerName, List<String> reasons,
                                          PlaceView pickup, PlaceView dropoff) {
    }

    public record MatchingView(Long tripId, boolean available, String message, boolean estimated,
                               int seatsAvailable, int seatsLeftIfAccepted,
                               long directDurationSeconds, long directDistanceMeters,
                               List<SuggestedRequestView> suggested, List<NotSuggestedRequestView> notSuggested,
                               PlanView currentRoute, PlanView proposedRoute, Map<String, Object> settings) {
    }

    // ---------------- passenger search (scheduled + instant) ----------------

    public record MatchInfoView(boolean suitable, double score, Map<String, Double> factors, List<String> reasons,
                                Long detourSeconds, Long detourMeters,
                                Long driverToPickupSeconds, Long driverToPickupMeters,
                                String estimatedPickupTime, String estimatedDropoffTime,
                                Double routeOffsetMeters, Double sharedRouteRatio, boolean estimated) {
    }

    /**
     * One ride in a passenger search. driver (added for Instant Booking) carries the vehicle from the driver's
     * approved vehicle licence, the verified badge and, for instant rides only, a rounded (~100 m) position.
     */
    public record SearchItemView(TripResponse trip, MatchInfoView match, DriverCardView driver) {
        public SearchItemView(TripResponse trip, MatchInfoView match) {
            this(trip, match, null);
        }

        public SearchItemView withDriver(DriverCardView card) {
            return new SearchItemView(trip, match, card);
        }
    }

    /** The car, from the driver's approved vehicle licence. plateNumber is only sent to accepted passengers. */
    public record VehicleView(String make, String model, Integer year, String color, Integer seats,
                              String plateNumber) {
    }

    public record DriverCardView(String gender, boolean verified, VehicleView vehicle, PlaceView approximatePosition) {
    }

    public record SearchView(boolean estimated, String note, List<SearchItemView> suitable,
                             List<SearchItemView> notSuitable, List<TripResponse> withoutLocation) {
    }

    // ---------------- live tracking ----------------

    public record LocationAck(boolean accepted, String reason, boolean sharing, int nextUpdateSeconds) {
    }

    public record DriverPositionView(double latitude, double longitude, Double headingDegrees,
                                     Double speedMetersPerSecond, Double accuracyMeters,
                                     String updatedAt, long ageSeconds, boolean stale) {
    }

    public record TrackingView(Long tripId, String tripStatus, String rideType, boolean active, boolean sharing,
                               String message, DriverPositionView driver,
                               PlaceView origin, PlaceView destination, PlaceView myPickup, PlaceView myDropoff,
                               boolean pickedUp, String polyline,
                               Long etaToMyPickupSeconds, String etaToMyPickupAt, Long distanceToMyPickupMeters,
                               Long etaToDestinationSeconds, String etaToDestinationAt,
                               Integer stopsBeforeMine, String nextStop, List<StopView> stops,
                               boolean estimated, int pollSeconds, VehicleView vehicle) {
        public TrackingView(Long tripId, String tripStatus, String rideType, boolean active, boolean sharing,
                            String message, DriverPositionView driver,
                            PlaceView origin, PlaceView destination, PlaceView myPickup, PlaceView myDropoff,
                            boolean pickedUp, String polyline,
                            Long etaToMyPickupSeconds, String etaToMyPickupAt, Long distanceToMyPickupMeters,
                            Long etaToDestinationSeconds, String etaToDestinationAt,
                            Integer stopsBeforeMine, String nextStop, List<StopView> stops,
                            boolean estimated, int pollSeconds) {
            this(tripId, tripStatus, rideType, active, sharing, message, driver, origin, destination, myPickup,
                    myDropoff, pickedUp, polyline, etaToMyPickupSeconds, etaToMyPickupAt, distanceToMyPickupMeters,
                    etaToDestinationSeconds, etaToDestinationAt, stopsBeforeMine, nextStop, stops, estimated,
                    pollSeconds, null);
        }

        /** The same view with the driver's car (added so the passenger can recognise it at pickup). */
        public TrackingView withVehicle(VehicleView car) {
            return new TrackingView(tripId, tripStatus, rideType, active, sharing, message, driver, origin,
                    destination, myPickup, myDropoff, pickedUp, polyline, etaToMyPickupSeconds, etaToMyPickupAt,
                    distanceToMyPickupMeters, etaToDestinationSeconds, etaToDestinationAt, stopsBeforeMine, nextStop,
                    stops, estimated, pollSeconds, car);
        }
    }
}
