package com.bns.bnsride.repository;

import com.bns.bnsride.model.Rating;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RatingRepository extends JpaRepository<Rating, Long> {

    boolean existsByTripIdAndRaterIdAndRateeId(Long tripId, Long raterId, Long rateeId);

    List<Rating> findByTripIdAndRaterId(Long tripId, Long raterId);
}