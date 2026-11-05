package com.bns.bnsride.commute;

import com.bns.bnsride.model.*;
import com.bns.bnsride.service.DriverVerificationService;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
public class CommuteGuard {
    private final CommuteProfiles profiles;
    private final ObjectMapper json;
    private final Matching matching;
    private final DriverVerificationService verification;
    public CommuteGuard(CommuteProfiles profiles,ObjectMapper json,Matching matching,DriverVerificationService verification){
        this.profiles=profiles;this.json=json;this.matching=matching;this.verification=verification;
    }
    public boolean valid(Trip trip,Booking booking){
        if(trip.getCommuteKey()==null)return true;
        var d=profiles.findById(trip.getDriver().getId());
        var p=profiles.findById(booking.getPassenger().getId());
        if(d.isEmpty() || p.isEmpty() || !d.get().offering || booking.getPassenger().isSuspended()
                || trip.getDriver().isSuspended() || !verification.checkCanDrive(trip.getDriver(),trip.getDepartureTime(),trip.getTotalSeats()).ok())return false;
        var driver=json.readValue(d.get().timetable,Timetable.class);
        var rider=json.readValue(p.get().timetable,Timetable.class);
        boolean inbound="TO_UNIVERSITY".equals(trip.getDirection());
        return Objects.equals(trip.getCommutePlan(),driver.routeKey())
            && matching.plan(driver,rider,LocalDate.parse(trip.getCommuteKey().split("/")[1]),inbound,
                trip.getDriver().averageRating(),LocalDateTime.now(),trip.getDepartureTime())
                .map(plan->meeting(inbound,rider.stop(),plan).equals(booking.getMeeting())).orElse(false);
    }
    static String meeting(boolean inbound,String stop,Matching.Plan plan){
        return (inbound?"Pickup at ":"Drop off at ")+stop+" at "+(inbound?plan.pickup():plan.arrival()).toLocalTime();
    }
}
