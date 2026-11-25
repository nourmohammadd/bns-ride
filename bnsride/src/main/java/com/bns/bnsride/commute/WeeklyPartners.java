package com.bns.bnsride.commute;
import java.time.LocalDate;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WeeklyPartners extends JpaRepository<WeeklyPartner,Long> {
    List<WeeklyPartner> findByRiderIdAndUntilDateGreaterThanEqual(Long rider,LocalDate date);
    Optional<WeeklyPartner> findByRiderIdAndWeekdayAndInbound(Long rider,int day,boolean inbound);
    List<WeeklyPartner> findByUntilDateGreaterThanEqual(LocalDate date);
    List<WeeklyPartner> findByDriverIdAndUntilDateGreaterThanEqual(Long driver, LocalDate date);
}
