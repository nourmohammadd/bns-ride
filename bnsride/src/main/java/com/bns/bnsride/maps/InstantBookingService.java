package com.bns.bnsride.maps;

import com.bns.bnsride.controller.BookingController;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.TripRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores an instant-ride request. It goes through the existing BookingController.requestSeat,
 * so instant requests follow exactly the same rules as every other request (PENDING, the driver
 * accepts or rejects, seats are taken on accept, female-only, no duplicates, notifications).
 * The trip row is locked first, the same way the existing booking endpoint does it.
 */
@Service
public class InstantBookingService {

    private final TripRepository trips;
    private final BookingController bookingController;

    public InstantBookingService(TripRepository trips, BookingController bookingController) {
        this.trips = trips;
        this.bookingController = bookingController;
    }

    @Transactional
    public ResponseEntity<?> request(Long tripId, User passenger, TripGeoService.BookingLocation where, String meeting) {
        Trip trip = trips.findByIdForUpdate(tripId)
                .orElseThrow(() -> new ApiProblem(HttpStatus.NOT_FOUND, "Trip not found"));
        if (!trip.isInstant()) {
            throw new ApiProblem(HttpStatus.BAD_REQUEST, "This is a scheduled ride. Request it from Find a trip");
        }
        return bookingController.requestSeat(trip, passenger, meeting, where);
    }
}
