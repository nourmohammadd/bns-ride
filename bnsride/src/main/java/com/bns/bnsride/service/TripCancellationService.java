package com.bns.bnsride.service;

import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.TripRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TripCancellationService {

    private final TripRepository tripRepository;
    private final BookingRepository bookingRepository;
    private final NotificationService notifications;

    public TripCancellationService(TripRepository tripRepository,
                                   BookingRepository bookingRepository,
                                   NotificationService notifications) {
        this.tripRepository = tripRepository;
        this.bookingRepository = bookingRepository;
        this.notifications = notifications;
    }

    // cancels a trip that has not started and tells every passenger who had a seat or a request
    @Transactional
    public void cancel(Trip trip, String message) {
        trip.setStatus("CANCELLED");
        tripRepository.save(trip);

        for (Booking b : bookingRepository.findByTripIdOrderByCreatedAtAsc(trip.getId())) {
            if ("PENDING".equals(b.getStatus()) || "CONFIRMED".equals(b.getStatus())) {
                b.setStatus("CANCELLED");
                bookingRepository.save(b);
                notifications.send(b.getPassenger(), "TRIP_CANCELLED", "Trip cancelled",
                        NotificationService.route(trip) + " was cancelled. " + message, trip.getId());
            }
        }
    }
}