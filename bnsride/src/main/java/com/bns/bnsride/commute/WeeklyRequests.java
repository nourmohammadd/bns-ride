package com.bns.bnsride.commute;

import java.time.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class WeeklyRequests {
    private final WeeklyPartners partners;
    private final CommuteController commute;
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(WeeklyRequests.class);
    WeeklyRequests(WeeklyPartners partners,CommuteController commute){this.partners=partners;this.commute=commute;}
    @Scheduled(fixedDelayString="${commute.repeat-delay-ms:3600000}")
    public void upcoming(){
        var today=LocalDate.now();
        for(var rule:partners.findByUntilDateGreaterThanEqual(today)){
            var date=today.with(java.time.temporal.TemporalAdjusters.nextOrSame(DayOfWeek.of(rule.weekday)));
            if(date.isAfter(rule.untilDate))continue;
            try{commute.repeat(rule.id,date);}
            catch(ResponseStatusException ignored){ /* A changed schedule, existing request or full ride is expected. */ }
            catch(RuntimeException ex){log.warn("Could not process recurring commute rule {}",rule.id,ex);}
        }
    }
}
