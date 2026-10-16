package com.bns.bnsride.repository;

import com.bns.bnsride.model.Booking;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    boolean existsByTripIdAndPassengerId(Long tripId, Long passengerId);

    List<Booking> findByPassengerIdOrderByCreatedAtDesc(Long passengerId);

    List<Booking> findByTripIdOrderByCreatedAtAsc(Long tripId);

    List<Booking> findByTripIdAndStatus(Long tripId, String status);
}