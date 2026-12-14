package com.bns.bnsride.commute;

import com.bns.bnsride.controller.BookingController;
import com.bns.bnsride.model.*;
import com.bns.bnsride.repository.*;
import com.bns.bnsride.service.DriverVerificationService;
import java.time.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/commute")
@Transactional
public class CommuteController {
    private final CommuteProfiles profiles;
    private final UserRepository users;
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final DriverVerificationService verification;
    private final BookingController booking;
    private final Matching matching;
    private final ObjectMapper json;
    private final Roads roads;
    private final WeeklyPartners partners;
    public CommuteController(CommuteProfiles profiles, UserRepository users, TripRepository trips,
            BookingRepository bookings,DriverVerificationService verification,BookingController booking,
            Matching matching,ObjectMapper json,Roads roads,WeeklyPartners partners) {
        this.partners=partners;
        this.profiles=profiles; this.users=users; this.trips=trips; this.bookings=bookings;
        this.verification=verification; this.booking=booking; this.matching=matching; this.json=json; this.roads=roads;
    }
    private User user(Authentication auth) {
        return users.findByUniversityEmail(auth.getName()).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
    private boolean eligible(User u) {
        return u.isVerified() && !u.isSuspended() && Set.of("DRIVER","PASSENGER").contains(u.getRole())
            && u.getUniversity()!=null && u.getUniversity().isActive() && "Birzeit University".equalsIgnoreCase(u.getUniversity().getName());
    }
    private void require(boolean ok,String reason) {
        if(!ok) throw new ResponseStatusException(HttpStatus.CONFLICT,reason);
    }
    @ExceptionHandler({IllegalArgumentException.class,ResponseStatusException.class})
    ResponseEntity<?> problem(RuntimeException e) {
        if(e instanceof ResponseStatusException r) return ResponseEntity.status(r.getStatusCode()).body(Map.of("error",Objects.toString(r.getReason(),"Unavailable")));
        return ResponseEntity.badRequest().body(Map.of("error",e.getMessage()));
    }
    Timetable read(CommuteProfile p){return json.readValue(p.timetable,Timetable.class);}
    @GetMapping
    public Map<String,Object> me(Authentication a){
        var u=user(a);
        var result=new HashMap<String,Object>();
        result.put("eligible",eligible(u));
        result.put("points",Roads.STOPS);
        result.put("stops",Roads.STOPS.keySet().stream().filter(s->!s.equals(Roads.CAMPUS)).sorted().toList());
        result.put("schedule",profiles.findById(u.getId()).map(this::read).orElse(null));
        return result;
    }
    @PostMapping
    public Map<String,Boolean> save(Authentication a,@RequestBody Timetable data){
        var u=user(a); require(eligible(u),"Available to Birzeit students");
        data.validate("DRIVER".equals(u.getRole()));
        var p=profiles.lock(u.getId()).orElseGet(CommuteProfile::new);
        p.student=u; p.timetable=json.writeValueAsString(data); p.offering=data.offer(); profiles.save(p);
        return Map.of("saved",true);
    }
    record Suggestion(long driverId,String driver,LocalDate date,boolean inbound,String stop,int seats,
                      Matching.Plan plan,boolean estimated){}
    record Request(long driverId,LocalDate date,boolean inbound){}
    String key(long id,LocalDate date,boolean inbound){return id+"/"+date+"/"+inbound;}
    Optional<Suggestion> suggest(User rider,Timetable schedule,CommuteProfile driver,LocalDate date,boolean inbound,Trip trip){
        if(!eligible(driver.student) || !driver.offering || driver.id.equals(rider.getId())) return Optional.empty();
        var d=read(driver);
        if(trip!=null && (!"OPEN".equals(trip.getStatus()) || trip.getAvailableSeats()<1
            || !Objects.equals(d.routeKey(),trip.getCommutePlan()) || bookings.existsByTripIdAndPassengerId(trip.getId(),rider.getId())))
            return Optional.empty();
        var plan=matching.plan(d,schedule,date,inbound,driver.student.averageRating(),LocalDateTime.now(),trip==null?null:trip.getDepartureTime());
        if(plan.isEmpty() || !verification.checkCanDrive(driver.student,plan.get().start(),trip==null?d.seats():trip.getTotalSeats()).ok()) return Optional.empty();

        return Optional.of(new Suggestion(driver.id,driver.student.getFullName(),date,inbound,schedule.stop(),
                trip==null?d.seats():trip.getAvailableSeats(),plan.get(),roads.estimated()));
    }
    @GetMapping("/suggestions")
    public List<Suggestion> suggestions(Authentication a){
        var u=user(a); require(eligible(u),"Birzeit only");
        var s=profiles.findById(u.getId()).map(this::read).orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT,"Complete your timetable"));
        var result=new ArrayList<Suggestion>();
        var today=LocalDate.now();
        var existing=new HashMap<String,Trip>();
        trips.findByUniversityIdAndCommuteKeyIsNotNullAndDepartureTimeBetween(u.getUniversity().getId(),today.atStartOfDay(),today.plusDays(8).atStartOfDay())
            .forEach(t->existing.put(t.getCommuteKey(),t));
        for(var d:profiles.findByOfferingTrueAndStudentUniversityId(u.getUniversity().getId())){
            for(var date:today.datesUntil(today.plusDays(7)).toList()){
                for(boolean inbound:new boolean[]{true,false}){
                    if(s.boundary(date,inbound).isEmpty()) continue;
                    suggest(u,s,d,date,inbound,existing.get(key(d.id,date,inbound))).ifPresent(result::add);
                }
            }
        }
        result.sort(Comparator.comparing(Suggestion::date).thenComparing(Suggestion::inbound,Comparator.reverseOrder())
            .thenComparing(x->-x.plan.score()));
        return result;
    }
    @PostMapping("/request")
    public ResponseEntity<?> request(Authentication a,@RequestBody Request req){
        return requestFor(user(a),req);
    }
    record PartnerView(long id,String driver,int weekday,boolean inbound,LocalDate untilDate){}
    @GetMapping("/partners")
    public List<PartnerView> partners(Authentication a){
        return partners.findByRiderIdAndUntilDateGreaterThanEqual(user(a).getId(),LocalDate.now()).stream()
            .map(r->new PartnerView(r.id,r.driver.getFullName(),r.weekday,r.inbound,r.untilDate)).toList();
    }
    @PostMapping("/partners")
    public ResponseEntity<?> partner(Authentication a,@RequestBody Request req){
        var rider=user(a);
        // First occurrence goes through the same locked booking and notification path.
        var response=requestFor(rider,req);
        if(!response.getStatusCode().is2xxSuccessful())return response;
        int weekday=req.date.getDayOfWeek().getValue();
        var rule=partners.findByRiderIdAndWeekdayAndInbound(rider.getId(),weekday,req.inbound).orElseGet(WeeklyPartner::new);
        rule.rider=rider;rule.driver=users.getReferenceById(req.driverId);rule.weekday=weekday;
        rule.inbound=req.inbound;rule.untilDate=req.date.plusWeeks(15);partners.save(rule);
        return response;
    }
    @PostMapping("/partners/{id}/stop")
    public Map<String,Boolean> stop(Authentication a,@PathVariable Long id){
        var rule=partners.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        require(rule.rider.getId().equals(user(a).getId()),"This arrangement belongs to another student");
        partners.delete(rule);return Map.of("stopped",true);
    }
    public void repeat(Long id,LocalDate date){
        var rule=partners.findById(id).orElse(null);
        if(rule==null || date.isAfter(rule.untilDate))return;
        requestFor(rule.rider,new Request(rule.driver.getId(),date,rule.inbound));
    }
    private ResponseEntity<?> requestFor(User u,Request req){
        require(eligible(u),"Birzeit only");
        require(req.date!=null && !req.date.isBefore(LocalDate.now()) && req.date.isBefore(LocalDate.now().plusDays(7)),"Outside this week");
        var driver=profiles.lock(req.driverId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        var rider=profiles.findById(u.getId()).orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT,"Complete your timetable"));
        var key=key(driver.id,req.date,req.inbound);
        var trip=trips.findByCommuteKey(key).orElse(null);
        var match=suggest(u,read(rider),driver,req.date,req.inbound,trip)
             .orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT,"This ride changed. Refresh your suggestions."));
        if(trip==null){
            users.findByIdForUpdate(driver.student.getId());
            require(!trips.existsByDriverIdAndStatusInAndDepartureTimeBetween(
                    driver.student.getId(), List.of("OPEN","FULL","IN_PROGRESS"),
                    match.plan.start().minusMinutes(59), match.plan.start().plusMinutes(59)),
                "This driver already has a trip at this time");
            trip=new Trip(); trip.setCommuteKey(key); trip.setDriver(driver.student); trip.setUniversity(u.getUniversity());
            trip.setDirection(req.inbound?"TO_UNIVERSITY":"FROM_UNIVERSITY");
            trip.setCommutePlan(read(driver).routeKey());
            trip.setDepartureTime(match.plan.start()); trip.setTotalSeats(match.seats); trip.setAvailableSeats(match.seats);
            trip.setFromLocation(req.inbound?read(driver).stop():Roads.CAMPUS); trip.setToLocation(req.inbound?Roads.CAMPUS:read(driver).stop());
            trips.saveAndFlush(trip);
        }
        return booking.requestSeat(trip,u, CommuteGuard.meeting(req.inbound,match.stop,match.plan));
    }
}
