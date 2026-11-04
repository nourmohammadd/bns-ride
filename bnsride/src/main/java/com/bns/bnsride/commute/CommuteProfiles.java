package com.bns.bnsride.commute;

import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface CommuteProfiles extends JpaRepository<CommuteProfile,Long> {
    List<CommuteProfile> findByOfferingTrueAndStudentUniversityId(Long universityId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from CommuteProfile p where p.id=:id")
    Optional<CommuteProfile> lock(@Param("id") Long id);
}
