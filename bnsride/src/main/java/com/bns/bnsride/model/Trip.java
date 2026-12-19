package com.bns.bnsride.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "trips")
public class Trip {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "driver_id")
    private User driver;

    @Column(nullable = false)
    private String fromLocation;

    @Column(nullable = false)
    private String toLocation;

    @Column(nullable = false)
    private LocalDateTime departureTime;

    private int totalSeats;

    private int availableSeats;

    private boolean femaleOnly;

    @ManyToOne
    @JoinColumn(name = "university_id")
    private University university;

    @Column(length = 20)
    private String direction;

    @Column(nullable = false)
    private String status = "OPEN";

    @Column(unique = true)
    private String commuteKey;
    @Column(columnDefinition="TEXT")
    private String commutePlan;

    public String getCommuteKey() { return commuteKey; }
    public void setCommuteKey(String key) { commuteKey = key; }
    public String getCommutePlan() { return commutePlan; }
    public void setCommutePlan(String plan) { commutePlan = plan; }

    private LocalDateTime startedAt;

    private LocalDateTime completedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public User getDriver() { return driver; }
    public void setDriver(User driver) { this.driver = driver; }

    public String getFromLocation() { return fromLocation; }
    public void setFromLocation(String fromLocation) { this.fromLocation = fromLocation; }

    public String getToLocation() { return toLocation; }
    public void setToLocation(String toLocation) { this.toLocation = toLocation; }

    public LocalDateTime getDepartureTime() { return departureTime; }
    public void setDepartureTime(LocalDateTime departureTime) { this.departureTime = departureTime; }

    public int getTotalSeats() { return totalSeats; }
    public void setTotalSeats(int totalSeats) { this.totalSeats = totalSeats; }

    public int getAvailableSeats() { return availableSeats; }
    public void setAvailableSeats(int availableSeats) { this.availableSeats = availableSeats; }

    public boolean isFemaleOnly() { return femaleOnly; }
    public void setFemaleOnly(boolean femaleOnly) { this.femaleOnly = femaleOnly; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public University getUniversity() { return university; }
    public void setUniversity(University university) { this.university = university; }

    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }

    public LocalDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(LocalDateTime startedAt) { this.startedAt = startedAt; }

    public LocalDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(LocalDateTime completedAt) { this.completedAt = completedAt; }

    // ---------------- Google Maps / ride matching (added) ----------------
    // Every column below is nullable, so trips created before the Maps integration keep working.

    // null or "SCHEDULED" = the original scheduled ride, "INSTANT" = the driver leaves now
    @Column(length = 20)
    private String rideType;

    private Double originLatitude;
    private Double originLongitude;
    private Double destinationLatitude;
    private Double destinationLongitude;

    // planned road route from origin to destination (Google encoded polyline)
    @Column(columnDefinition = "TEXT")
    private String routePolyline;
    private Integer routeDistanceMeters;
    private Integer routeDurationSeconds;

    public static final String RIDE_SCHEDULED = "SCHEDULED";
    public static final String RIDE_INSTANT = "INSTANT";

    public boolean isInstant() { return RIDE_INSTANT.equals(rideType); }

    public String rideTypeOrDefault() { return isInstant() ? RIDE_INSTANT : RIDE_SCHEDULED; }

    public boolean hasRouteCoordinates() {
        return originLatitude != null && originLongitude != null
                && destinationLatitude != null && destinationLongitude != null;
    }

    public String getRideType() { return rideType; }
    public void setRideType(String rideType) { this.rideType = rideType; }

    public Double getOriginLatitude() { return originLatitude; }
    public void setOriginLatitude(Double originLatitude) { this.originLatitude = originLatitude; }

    public Double getOriginLongitude() { return originLongitude; }
    public void setOriginLongitude(Double originLongitude) { this.originLongitude = originLongitude; }

    public Double getDestinationLatitude() { return destinationLatitude; }
    public void setDestinationLatitude(Double destinationLatitude) { this.destinationLatitude = destinationLatitude; }

    public Double getDestinationLongitude() { return destinationLongitude; }
    public void setDestinationLongitude(Double destinationLongitude) { this.destinationLongitude = destinationLongitude; }

    public String getRoutePolyline() { return routePolyline; }
    public void setRoutePolyline(String routePolyline) { this.routePolyline = routePolyline; }

    public Integer getRouteDistanceMeters() { return routeDistanceMeters; }
    public void setRouteDistanceMeters(Integer routeDistanceMeters) { this.routeDistanceMeters = routeDistanceMeters; }

    public Integer getRouteDurationSeconds() { return routeDurationSeconds; }
    public void setRouteDurationSeconds(Integer routeDurationSeconds) { this.routeDurationSeconds = routeDurationSeconds; }
}
