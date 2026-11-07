package com.bns.bnsride.maps;

import com.bns.bnsride.dto.BookingLocationRequest;
import com.bns.bnsride.dto.CreateTripRequest;
import com.bns.bnsride.maps.routing.GeoPoint;
import com.bns.bnsride.maps.routing.RouteResult;
import com.bns.bnsride.maps.routing.RoutingService;
import com.bns.bnsride.maps.tracking.LiveTrackingService;
import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.University;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.TripRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * The Google Maps part of creating a trip and of requesting a seat, kept out of the existing
 * controllers so their own code stays as it was. Everything here is optional: a request without
 * any of the new fields behaves exactly like before.
 */
@Service
public class TripGeoService {

    private static final Logger log = LoggerFactory.getLogger(TripGeoService.class);
    private static final String TO_UNI = "TO_UNIVERSITY";
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MAX_LABEL = 120;

    private final MapsSettings settings;
    private final RoutingService routing;
    private final TripRepository trips;
    private final LiveTrackingService tracking;

    public TripGeoService(MapsSettings settings, RoutingService routing, TripRepository trips,
                          LiveTrackingService tracking) {
        this.settings = settings;
        this.routing = routing;
        this.trips = trips;
        this.tracking = tracking;
    }

    // =========================================================== trip creation

    /**
     * Instant rides: when the app sends leaveInMinutes, the departure time is "now + N minutes" by the
     * server's clock. The phone's own time is ignored, so a device whose clock or time zone differs
     * from the server's (often an emulator left on UTC) can still publish an instant ride.
     * Scheduled rides and requests without leaveInMinutes are not touched.
     */
    public void applyInstantDeparture(CreateTripRequest req) {
        if (req == null || req.getLeaveInMinutes() == null || !Trip.RIDE_INSTANT.equals(rideType(req))) return;
        int minutes = Math.max(0, Math.min(settings.instantMaxLeadMinutes(), req.getLeaveInMinutes()));
        // +30 s so that "leave now" is still in the future when it is checked a moment later
        req.setDepartureTime(LocalDateTime.now().plusMinutes(minutes).plusSeconds(30).withNano(0).toString());
    }

    /** Returns an error message for the user, or null when the Maps fields are fine. */
    public String validate(CreateTripRequest req, User driver, String direction, LocalDateTime departure) {
        String type = rideType(req);
        if (type == null) return "rideType must be SCHEDULED or INSTANT";

        if (!pairOk(req.getOriginLatitude(), req.getOriginLongitude())
                || !pairOk(req.getDestinationLatitude(), req.getDestinationLongitude())
                || !pairOk(req.getCurrentLatitude(), req.getCurrentLongitude())) {
            return "The selected map location is not valid";
        }

        if (Trip.RIDE_INSTANT.equals(type)) {
            if (departure.isAfter(LocalDateTime.now().plusMinutes(settings.instantMaxLeadMinutes() + 1L))) {
                return "An instant ride must leave within " + settings.instantMaxLeadMinutes() + " minutes";
            }
            if (GeoPoint.ofNullable(req.getCurrentLatitude(), req.getCurrentLongitude()) == null) {
                return "An instant ride needs your current GPS location. Turn on location and try again";
            }
            if (trips.existsByDriverIdAndRideTypeAndStatusIn(driver.getId(), Trip.RIDE_INSTANT,
                    List.of("OPEN", "FULL", "IN_PROGRESS"))) {
                return "You already have an active instant ride. Finish or cancel it first";
            }
        }
        return null;
    }

    /** Copies ride type and coordinates onto the new trip and stores its planned road route. */
    public void apply(Trip trip, CreateTripRequest req, University university) {
        String type = rideType(req);
        trip.setRideType(type == null ? Trip.RIDE_SCHEDULED : type);

        boolean toUni = TO_UNI.equals(trip.getDirection());
        GeoPoint campus = GeoPoint.ofNullable(university.getLatitude(), university.getLongitude());
        GeoPoint current = GeoPoint.ofNullable(req.getCurrentLatitude(), req.getCurrentLongitude());
        GeoPoint origin = GeoPoint.ofNullable(req.getOriginLatitude(), req.getOriginLongitude());
        GeoPoint destination = GeoPoint.ofNullable(req.getDestinationLatitude(), req.getDestinationLongitude());

        if (toUni) {
            if (origin == null && trip.isInstant()) origin = current;
            if (destination == null) destination = campus;
        } else {
            if (origin == null) origin = campus;
        }
        if (origin != null) {
            trip.setOriginLatitude(origin.latitude());
            trip.setOriginLongitude(origin.longitude());
        }
        if (destination != null) {
            trip.setDestinationLatitude(destination.latitude());
            trip.setDestinationLongitude(destination.longitude());
        }

        if (origin != null && destination != null) {
            try {
                RouteResult r = routing.route(origin, destination, List.of(), trip.getDepartureTime());
                trip.setRoutePolyline(r.encodedPolyline());
                trip.setRouteDistanceMeters((int) Math.min(Integer.MAX_VALUE, r.distanceMeters()));
                trip.setRouteDurationSeconds((int) Math.min(Integer.MAX_VALUE, r.durationSeconds()));
            } catch (RuntimeException e) {
                // the trip is still created; matching then uses the straight origin-destination line
                log.warn("Could not compute the planned route for a new trip: {}", e.getMessage());
            }
        }
    }

    /** An instant ride starts sharing the driver's position at once, so passengers nearby can find it. */
    public void afterSave(Trip trip, CreateTripRequest req, User driver) {
        if (!trip.isInstant()) return;
        GeoPoint current = GeoPoint.ofNullable(req.getCurrentLatitude(), req.getCurrentLongitude());
        if (current != null) tracking.recordInitial(trip, driver, current, req.getCurrentAccuracy());
    }

    private static String rideType(CreateTripRequest req) {
        String t = req.getRideType() == null ? "" : req.getRideType().trim().toUpperCase();
        if (t.isEmpty() || t.equals(Trip.RIDE_SCHEDULED)) return Trip.RIDE_SCHEDULED;
        if (t.equals(Trip.RIDE_INSTANT)) return Trip.RIDE_INSTANT;
        return null;
    }

    private static boolean pairOk(Double lat, Double lng) {
        if (lat == null && lng == null) return true;
        return lat != null && lng != null && GeoPoint.isValid(lat, lng);
    }

    // =========================================================== seat requests

    /** Where the passenger wants to be picked up / dropped off. Every part is optional. */
    public record BookingLocation(GeoPoint pickup, String pickupLabel, GeoPoint dropoff, String dropoffLabel,
                                  LocalDateTime requestedPickupTime) {

        public boolean isEmpty() {
            return pickup == null && dropoff == null && requestedPickupTime == null;
        }

        public void applyTo(Booking b) {
            if (pickup != null) {
                b.setPickupLatitude(pickup.latitude());
                b.setPickupLongitude(pickup.longitude());
                b.setPickupLabel(pickupLabel);
            }
            if (dropoff != null) {
                b.setDropoffLatitude(dropoff.latitude());
                b.setDropoffLongitude(dropoff.longitude());
                b.setDropoffLabel(dropoffLabel);
            }
            if (requestedPickupTime != null) b.setRequestedPickupTime(requestedPickupTime);
        }
    }

    /** Validates the optional body of a seat request. Throws IllegalArgumentException with a user message. */
    public BookingLocation parse(BookingLocationRequest body) {
        if (body == null) return null;
        if (!pairOk(body.pickupLatitude(), body.pickupLongitude())
                || !pairOk(body.dropoffLatitude(), body.dropoffLongitude())) {
            throw new IllegalArgumentException("The selected map location is not valid");
        }
        LocalDateTime requested = null;
        if (body.requestedPickupTime() != null && !body.requestedPickupTime().isBlank()) {
            try {
                requested = LocalDateTime.parse(body.requestedPickupTime().trim());
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("requestedPickupTime must look like 2026-10-20T08:00");
            }
        }
        BookingLocation loc = new BookingLocation(
                GeoPoint.ofNullable(body.pickupLatitude(), body.pickupLongitude()), label(body.pickupLabel()),
                GeoPoint.ofNullable(body.dropoffLatitude(), body.dropoffLongitude()), label(body.dropoffLabel()),
                requested);
        return loc.isEmpty() ? null : loc;
    }

    /** A short line for the existing "meeting" field, so the existing screens show the chosen place. */
    public String meetingText(Trip trip, BookingLocation loc) {
        if (loc == null) return null;
        StringBuilder sb = new StringBuilder();
        if (loc.pickup() != null) {
            sb.append("Pickup: ").append(loc.pickupLabel() == null ? "pinned on the map" : loc.pickupLabel());
        }
        if (loc.dropoff() != null) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append("Drop-off: ").append(loc.dropoffLabel() == null ? "pinned on the map" : loc.dropoffLabel());
        }
        if (loc.requestedPickupTime() != null) {
            if (!sb.isEmpty()) sb.append(" · ");
            sb.append("preferred time ").append(loc.requestedPickupTime().format(HHMM));
        }
        if (sb.isEmpty()) return null;
        // bookings.meeting is VARCHAR(255)
        return sb.length() > 250 ? sb.substring(0, 250) : sb.toString();
    }

    private static String label(String raw) {
        if (raw == null) return null;
        String s = raw.replaceAll("\\p{Cntrl}", " ").trim();
        if (s.isEmpty()) return null;
        return s.length() > MAX_LABEL ? s.substring(0, MAX_LABEL) : s;
    }
}
