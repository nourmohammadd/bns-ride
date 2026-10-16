package com.bns.bnsride.repository;

import com.bns.bnsride.model.Trip;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface TripRepository extends JpaRepository<Trip, Long> {

    List<Trip> findByDriverIdOrderByDepartureTimeDesc(Long driverId);

    List<Trip> findByStatusAndAvailableSeatsGreaterThanAndDepartureTimeAfterOrderByDepartureTimeAsc(
            String status, int seats, LocalDateTime after);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id")
    Optional<Trip> findByIdForUpdate(@Param("id") Long id);
}