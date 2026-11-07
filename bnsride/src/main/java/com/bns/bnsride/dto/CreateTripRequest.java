package com.bns.bnsride.dto;

public class CreateTripRequest {

    private Long universityId;
    private String direction;      // TO_UNIVERSITY or FROM_UNIVERSITY
    private String otherLocation;  // the non-university end of the trip
    private String departureTime;
    private Integer seats;
    private boolean femaleOnly;

    public Long getUniversityId() { return universityId; }
    public void setUniversityId(Long universityId) { this.universityId = universityId; }

    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }

    public String getOtherLocation() { return otherLocation; }
    public void setOtherLocation(String otherLocation) { this.otherLocation = otherLocation; }

    public String getDepartureTime() { return departureTime; }
    public void setDepartureTime(String departureTime) { this.departureTime = departureTime; }

    public Integer getSeats() { return seats; }
    public void setSeats(Integer seats) { this.seats = seats; }

    public boolean isFemaleOnly() { return femaleOnly; }
    public void setFemaleOnly(boolean femaleOnly) { this.femaleOnly = femaleOnly; }

    // ---------------- Google Maps (added, all optional) ----------------
    private String rideType;               // SCHEDULED (default) or INSTANT
    private Double originLatitude;         // where the trip starts
    private Double originLongitude;
    private Double destinationLatitude;    // where the trip ends
    private Double destinationLongitude;
    private Double currentLatitude;        // the driver's GPS position now (required for INSTANT)
    private Double currentLongitude;
    private Double currentAccuracy;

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

    public Double getCurrentLatitude() { return currentLatitude; }
    public void setCurrentLatitude(Double currentLatitude) { this.currentLatitude = currentLatitude; }

    public Double getCurrentLongitude() { return currentLongitude; }
    public void setCurrentLongitude(Double currentLongitude) { this.currentLongitude = currentLongitude; }

    public Double getCurrentAccuracy() { return currentAccuracy; }
    public void setCurrentAccuracy(Double currentAccuracy) { this.currentAccuracy = currentAccuracy; }

    // Instant rides (added): "leave in N minutes". When present the server sets departureTime from its
    // own clock, so a phone with a wrong time or time zone cannot make the ride look like the past.
    private Integer leaveInMinutes;

    public Integer getLeaveInMinutes() { return leaveInMinutes; }
    public void setLeaveInMinutes(Integer leaveInMinutes) { this.leaveInMinutes = leaveInMinutes; }
}