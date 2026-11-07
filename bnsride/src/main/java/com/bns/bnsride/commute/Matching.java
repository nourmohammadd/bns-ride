package com.bns.bnsride.commute;

import java.time.*;
import java.util.*;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class Matching {
    public record Plan(LocalDateTime start, LocalDateTime pickup, LocalDateTime arrival,
                       int detourMinutes, double extraKm, int score) {}
    private final Roads roads;
    private final double[] weights;
    Matching(Roads roads,@Value("${commute.weights:35,30,20,10,5}") double[] weights) {
        this.roads=roads;
        if(weights.length!=5 || Arrays.stream(weights).anyMatch(w -> !Double.isFinite(w) || w<0)
                || Arrays.stream(weights).sum()<=0) throw new IllegalArgumentException("Invalid commute.weights");
        this.weights=weights.clone();
    }
    Optional<Plan> plan(Timetable driver,Timetable rider,LocalDate date,boolean inbound,
                        Double rating,LocalDateTime now,LocalDateTime fixedStart) {
        var d=driver.boundary(date,inbound);
        var p=rider.boundary(date,inbound);
        if(d.isEmpty() || p.isEmpty() || !driver.offer() || !driver.stop().equals(rider.stop()) && !driver.via().contains(rider.stop()))
            return Optional.empty();
        String origin=inbound?driver.stop():Roads.CAMPUS, end=inbound?Roads.CAMPUS:driver.stop();
        var direct=roads.leg(origin,end);
        List<String> path=new ArrayList<>(List.of(origin,end));
        var remaining=new TreeSet<>(driver.via());
        remaining.removeAll(path);
        // Cheapest insertion, with a dwell allowance at each additional public stop.
        while(!remaining.isEmpty()){
            String best=null;
            int at=0, bestCost=Integer.MAX_VALUE;
            for(String point:remaining){
                for(int i=1;i<path.size();i++){
                    String prev=path.get(i-1), next=path.get(i);
                    int cost=roads.leg(prev,point).minutes()+roads.leg(point,next).minutes()+2-roads.leg(prev,next).minutes();
                    if(cost<bestCost){best=point;at=i;bestCost=cost;}
                }
            }
            if(minutes(path)+bestCost-direct.minutes()>driver.detour()) break;
            path.add(at,best);
            remaining.remove(best);
        }
        int stopIndex=path.indexOf(rider.stop());
        if(stopIndex<0)return Optional.empty();
        int offset=stopIndex==0?0:minutes(path.subList(0,stopIndex+1));
        int duration=minutes(path);
        int detour=Math.max(0,duration-direct.minutes());
        double km=IntStream.range(1,path.size()).mapToDouble(i->roads.leg(path.get(i-1),path.get(i)).km()).sum();
        var driverTarget=inbound?d.get().minusMinutes(driver.early()):d.get().plusMinutes(driver.late());
        var riderTarget=inbound?p.get().minusMinutes(rider.early()):p.get().plusMinutes(rider.late());
        var low=max(driverTarget.minusMinutes(driver.flex()),riderTarget.minusMinutes(rider.flex()));
        var high=min(driverTarget.plusMinutes(driver.flex()),riderTarget.plusMinutes(rider.flex()));
        if(inbound) {
            low=max(low,max(d.get().minusMinutes(driver.waitMinutes()),p.get().minusMinutes(rider.waitMinutes())));
            high=min(high,min(d.get(),p.get()));
        } else {
            low=max(low,max(d.get(),p.get()));
            high=min(high,min(d.get().plusMinutes(driver.waitMinutes()),p.get().plusMinutes(rider.waitMinutes())));
        }
        if(low.isAfter(high)) return Optional.empty();
        var shared=min(high,max(low,driverTarget));
        var start=fixedStart!=null?fixedStart:inbound?shared.minusMinutes(duration):shared;
        shared=inbound?start.plusMinutes(duration):start;
        if(!start.isAfter(now) || shared.isBefore(low) || shared.isAfter(high)) return Optional.empty();
        double delta=Math.abs(Duration.between(shared,riderTarget).toMinutes());
        double extra=Math.max(0,km-direct.km());
        double[] parts={1-delta/Math.max(1,rider.flex()),1-(double)detour/Math.max(1,driver.detour()),
                1/(1+roads.leg(driver.stop(),rider.stop()).km()),driver.stop().equals(rider.stop())?1:0.8,rating==null?0.5:rating/5};
        double sum=0;
        for(int i=0;i<weights.length;i++) sum+=weights[i]*Math.max(0,Math.min(1,parts[i]));
        return Optional.of(new Plan(start,inbound?start.plusMinutes(offset):start,
                inbound?shared:start.plusMinutes(offset),detour,extra,(int)Math.round(100*sum/Arrays.stream(weights).sum())));
    }
    private int minutes(List<String> path){
        return IntStream.range(1,path.size()).map(i->roads.leg(path.get(i-1),path.get(i)).minutes()).sum()
                +2*Math.max(0,path.size()-2);
    }
    static LocalDateTime min(LocalDateTime a,LocalDateTime b){ return a.isBefore(b)?a:b; }
    static LocalDateTime max(LocalDateTime a,LocalDateTime b){ return a.isAfter(b)?a:b; }
}
