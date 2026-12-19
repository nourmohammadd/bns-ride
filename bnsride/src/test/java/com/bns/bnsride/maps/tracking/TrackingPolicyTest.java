package com.bns.bnsride.maps.tracking;

import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TrackingPolicyTest {

    static Trip trip(long id, String status, String rideType) {
        Trip t = new Trip();
        t.setId(id);
        t.setStatus(status);
        t.setRideType(rideType);
        return t;
    }

    static Booking booking(Trip t, String status, String attendance) {
        Booking b = new Booking();
        b.setTrip(t);
        b.setPassenger(new User());
        b.setStatus(status);
        b.setAttendance(attendance);
        return b;
    }

    @Test
    void driverSharesOnlyWhileTheTripIsActive() {
        assertFalse(TrackingPolicy.driverMayShare(trip(1, "OPEN", null)));          // old scheduled trip
        assertFalse(TrackingPolicy.driverMayShare(trip(1, "OPEN", "SCHEDULED")));
        assertTrue(TrackingPolicy.driverMayShare(trip(1, "IN_PROGRESS", null)));
        assertTrue(TrackingPolicy.driverMayShare(trip(1, "OPEN", "INSTANT")));
        assertTrue(TrackingPolicy.driverMayShare(trip(1, "FULL", "INSTANT")));
        for (String ended : new String[]{"COMPLETED", "CANCELLED", "EXPIRED"}) {
            assertFalse(TrackingPolicy.driverMayShare(trip(1, ended, "INSTANT")));
            assertFalse(TrackingPolicy.driverMayShare(trip(1, ended, null)));
        }
        assertFalse(TrackingPolicy.driverMayShare(null));
    }

    @Test
    void onlyAcceptedPassengersOfThatTripMayWatch() {
        Trip live = trip(7, "IN_PROGRESS", null);
        assertTrue(TrackingPolicy.passengerMayView(live, booking(live, "CONFIRMED", null)));
        assertTrue(TrackingPolicy.passengerMayView(live, booking(live, "CONFIRMED", "PICKED_UP")));
        assertFalse(TrackingPolicy.passengerMayView(live, booking(live, "CONFIRMED", "NO_SHOW")));
        assertFalse(TrackingPolicy.passengerMayView(live, booking(live, "PENDING", null)));
        assertFalse(TrackingPolicy.passengerMayView(live, booking(live, "CANCELLED", null)));
        assertFalse(TrackingPolicy.passengerMayView(live, booking(live, "REJECTED", null)));
        assertFalse(TrackingPolicy.passengerMayView(live, booking(trip(8, "IN_PROGRESS", null), "CONFIRMED", null)));
        assertFalse(TrackingPolicy.passengerMayView(live, null));

        Trip done = trip(9, "COMPLETED", null);
        assertFalse(TrackingPolicy.passengerMayView(done, booking(done, "CONFIRMED", "PICKED_UP")));
        Trip waiting = trip(10, "OPEN", null);
        assertFalse(TrackingPolicy.passengerMayView(waiting, booking(waiting, "CONFIRMED", null)));
        Trip instant = trip(11, "OPEN", "INSTANT");
        assertTrue(TrackingPolicy.passengerMayView(instant, booking(instant, "CONFIRMED", null)));
    }

    @Test
    void explainsWhyTrackingIsUnavailable() {
        assertTrue(TrackingPolicy.endedMessage(trip(1, "COMPLETED", null)).contains("completed"));
        assertTrue(TrackingPolicy.endedMessage(trip(1, "CANCELLED", null)).contains("cancelled"));
        assertTrue(TrackingPolicy.endedMessage(trip(1, "OPEN", null)).contains("starts the trip"));
    }
}
