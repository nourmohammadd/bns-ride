package com.bns.bnsride.repository;

import com.bns.bnsride.model.Trip;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TripRepository extends JpaRepository<Trip, Long> {

    List<Trip> findByDriverIdOrderByDepartureTimeDesc(Long driverId);
}