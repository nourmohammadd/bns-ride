package com.bns.bnsride.service;

import com.bns.bnsride.model.Booking;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.repository.BookingRepository;
import com.bns.bnsride.repository.TripRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Component
public class TripScheduler {

    // an open trip nobody started becomes EXPIRED this long after departure
    private static final int START_GRACE_MINUTES = 60;
    // a trip left in progress is completed automatically after this long
    private static final int MAX_DURATION_HOURS = 3;

    private final TripRepository tripRepository;
    private final BookingRepository bookingRepository;
    private final NotificationService notifications;

    public TripScheduler(TripRepository tripRepository,
                         BookingRepository bookingRepository,
                         NotificationService notifications) {
        this.tripRepository = tripRepository;
        this.bookingRepository = bookingRepository;
        this.notifications = notifications;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 10_000)
    @Transactional
    public void housekeeping() {
        LocalDateTime now = LocalDateTime.now();

        for (Trip t : tripRepository.findByStatusInAndDepartureTimeBefore(
                List.of("OPEN", "FULL"), now.minusMinutes(START_GRACE_MINUTES))) {
            t.setStatus("EXPIRED");
            tripRepository.save(t);

            notifications.send(t.getDriver(), "TRIP_EXPIRED", "Trip expired",
                    NotificationService.route(t) + " was not started and has expired", t.getId());

            for (Booking b : bookingRepository.findByTripIdOrderByCreatedAtAsc(t.getId())) {
                if ("PENDING".equals(b.getStatus()) || "CONFIRMED".equals(b.getStatus())) {
                    b.setStatus("CANCELLED");
                    bookingRepository.save(b);
                    notifications.send(b.getPassenger(), "TRIP_EXPIRED", "Trip expired",
                            NotificationService.route(t) + " was never started by the driver", t.getId());
                }
            }
        }

        for (Trip t : tripRepository.findByStatusAndStartedAtBefore(
                "IN_PROGRESS", now.minusHours(MAX_DURATION_HOURS))) {
            t.setStatus("COMPLETED");
            t.setCompletedAt(now);
            tripRepository.save(t);
        }
    }
}