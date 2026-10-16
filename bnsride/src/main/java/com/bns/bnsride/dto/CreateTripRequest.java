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
}