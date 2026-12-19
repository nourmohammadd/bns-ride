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

    List<Trip> findByUniversityIdAndCommuteKeyIsNotNullAndDepartureTimeBetween(Long universityId, LocalDateTime start, LocalDateTime end);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Trip> findByCommuteKey(String key);

    List<Trip> findByDriverIdOrderByDepartureTimeDesc(Long driverId);

    List<Trip> findByStatusAndAvailableSeatsGreaterThanAndDepartureTimeAfterOrderByDepartureTimeAsc(
            String status, int seats, LocalDateTime after);

    List<Trip> findByStatusInAndDepartureTimeBefore(List<String> statuses, LocalDateTime before);

    List<Trip> findByStatusAndStartedAtBefore(String status, LocalDateTime before);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id")
    Optional<Trip> findByIdForUpdate(@Param("id") Long id);

    boolean existsByDriverIdAndStatus(Long driverId, String status);

    boolean existsByDriverIdAndStatusInAndDepartureTimeBetween(
            Long driverId, List<String> statuses, LocalDateTime from, LocalDateTime to);
    // ---- added for Google Maps / instant rides ----

    List<Trip> findByRideTypeAndStatusAndAvailableSeatsGreaterThanAndDepartureTimeAfterOrderByDepartureTimeAsc(
            String rideType, String status, int seats, LocalDateTime after);

    boolean existsByDriverIdAndRideTypeAndStatusIn(Long driverId, String rideType, List<String> statuses);
}
