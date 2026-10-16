package com.bns.bnsride.repository;

import com.bns.bnsride.model.University;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UniversityRepository extends JpaRepository<University, Long> {

    List<University> findByActiveTrueOrderByNameAsc();
}