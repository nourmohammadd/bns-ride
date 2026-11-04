package com.bns.bnsride.commute;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MatchingTest {
    final LocalDate sunday=LocalDate.of(2026,11,8);
    final Matching matching=new Matching(new Roads(""),new double[]{35,30,20,10,5});
    Timetable schedule(String stop,int hour,boolean driver,List<LocalDate> skip){
        return new Timetable(stop,List.of("Surda","Abu Qash"),3,45,60,45,10,10,driver,
            List.of(new Timetable.Lecture(7,LocalTime.of(hour,0),LocalTime.of(15,0))),skip);
    }
    @Test void nearbyStopsShareOneRouteAndMeetBothDeadlines(){
        var d=schedule("Ramallah centre",9,true,List.of());
        var p=schedule("Surda",9,false,List.of());
        var plan=matching.plan(d,p,sunday,true,null,sunday.atStartOfDay(),null).orElseThrow();
        var second=matching.plan(d,schedule("Abu Qash",9,false,List.of()),sunday,true,null,sunday.atStartOfDay(),plan.start()).orElseThrow();
        assertEquals(second.arrival(),plan.arrival());
        assertFalse(plan.arrival().isAfter(sunday.atTime(9,0)));
        assertTrue(plan.pickup().isBefore(plan.arrival()));
        assertTrue(plan.score()>=0 && plan.score()<=100);
    }
    @Test void rejectsIncompatibleClassesSkippedDaysAndOffRouteStops(){
        var d=schedule("Ramallah centre",9,true,List.of());
        for(var p:List.of(schedule("Surda",12,false,List.of()),schedule("Surda",9,false,List.of(sunday)),schedule("Birzeit town",9,false,List.of())))
            assertTrue(matching.plan(d,p,sunday,true,null,sunday.atStartOfDay(),null).isEmpty());
    }
    @Test void returnAfterLastClass(){
        var d=schedule("Ramallah centre",9,true,List.of());
        var p=schedule("Surda",11,false,List.of());
        var plan=matching.plan(d,p,sunday,false,null,sunday.atStartOfDay(),null).orElseThrow();
        assertFalse(plan.pickup().isBefore(sunday.atTime(15,0)));
        assertTrue(plan.arrival().isAfter(plan.pickup()));
    }
    @Test void rejectsOverlappingLectures(){
        var p=schedule("Surda",9,false,List.of());
        var l=p.lectures().get(0);
        var bad=new Timetable(p.stop(),p.via(),1,15,60,10,5,5,false,List.of(l,l),List.of());
        assertThrows(IllegalArgumentException.class,()->bad.validate(false));
    }
}
