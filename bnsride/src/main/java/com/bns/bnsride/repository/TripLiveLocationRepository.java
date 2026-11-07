package com.bns.bnsride.repository;

import com.bns.bnsride.model.TripLiveLocation;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TripLiveLocationRepository extends JpaRepository<TripLiveLocation, Long> {
}
