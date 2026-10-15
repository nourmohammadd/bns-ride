package com.bns.bnsride.dto;

public class CreateTripRequest {

    private String fromLocation;
    private String toLocation;
    private String departureTime;
    private Integer seats;
    private boolean femaleOnly;

    public String getFromLocation() { return fromLocation; }
    public void setFromLocation(String fromLocation) { this.fromLocation = fromLocation; }

    public String getToLocation() { return toLocation; }
    public void setToLocation(String toLocation) { this.toLocation = toLocation; }

    public String getDepartureTime() { return departureTime; }
    public void setDepartureTime(String departureTime) { this.departureTime = departureTime; }

    public Integer getSeats() { return seats; }
    public void setSeats(Integer seats) { this.seats = seats; }

    public boolean isFemaleOnly() { return femaleOnly; }
    public void setFemaleOnly(boolean femaleOnly) { this.femaleOnly = femaleOnly; }
}