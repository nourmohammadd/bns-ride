package com.bns.bnsride.maps;

import com.bns.bnsride.dto.BookingLocationRequest;
import com.bns.bnsride.dto.CreateTripRequest;
import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Trip;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class TripGeoServiceTest {

    // parse() and meetingText() need none of the collaborators
    final TripGeoService geo = new TripGeoService(null, null, null, null);

    @Test
    void anEmptyBodyKeepsTheOldBehaviour() {
        assertNull(geo.parse(null));
        assertNull(geo.parse(new BookingLocationRequest(null, null, null, null, null, null, null)));
        assertNull(geo.meetingText(new Trip(), null));
    }

    @Test
    void rejectsHalfOrInvalidCoordinatesAndBadTimes() {
        assertThrows(IllegalArgumentException.class,
                () -> geo.parse(new BookingLocationRequest(31.9, null, null, null, null, null, null)));
        assertThrows(IllegalArgumentException.class,
                () -> geo.parse(new BookingLocationRequest(131.9, 35.2, null, null, null, null, null)));
        assertThrows(IllegalArgumentException.class,
                () -> geo.parse(new BookingLocationRequest(31.9, 35.2, null, null, null, null, "tomorrow 8am")));
    }

    @Test
    void storesTheLocationOnTheBookingAndDescribesIt() {
        TripGeoService.BookingLocation loc = geo.parse(new BookingLocationRequest(31.9376, 35.2033,
                "  Surda\n junction  ", null, null, null, "2026-11-08T08:15"));
        assertNotNull(loc);
        assertEquals("Surda  junction", loc.pickupLabel());
        assertEquals(LocalDateTime.of(2026, 11, 8, 8, 15), loc.requestedPickupTime());

        Booking b = new Booking();
        loc.applyTo(b);
        assertTrue(b.hasPickupPoint());
        assertFalse(b.hasDropoffPoint());
        assertEquals(31.9376, b.getPickupLatitude(), 1e-9);
        assertEquals("Pickup: Surda  junction · preferred time 08:15", geo.meetingText(new Trip(), loc));
    }

    @Test
    void meetingTextFitsTheExistingColumn() {
        String longLabel = "x".repeat(500);
        TripGeoService.BookingLocation loc = geo.parse(new BookingLocationRequest(31.9, 35.2, longLabel,
                31.95, 35.25, longLabel, "2026-11-08T08:15"));
        assertEquals(120, loc.pickupLabel().length());
        assertTrue(geo.meetingText(new Trip(), loc).length() <= 250);
    }

    @Test
    void onlyInstantRidesWithLeaveInMinutesGetTheServerDepartureTime() {
        CreateTripRequest scheduled = new CreateTripRequest();
        scheduled.setDepartureTime("2026-11-08T08:00");
        scheduled.setLeaveInMinutes(10);
        geo.applyInstantDeparture(scheduled); // no rideType = scheduled: untouched
        assertEquals("2026-11-08T08:00", scheduled.getDepartureTime());

        CreateTripRequest oldApp = new CreateTripRequest();
        oldApp.setRideType("INSTANT");
        oldApp.setDepartureTime("2026-11-08T08:10");
        geo.applyInstantDeparture(oldApp); // no leaveInMinutes: the old behaviour
        assertEquals("2026-11-08T08:10", oldApp.getDepartureTime());

        geo.applyInstantDeparture(null);
    }
}
