package com.bns.bnsride.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "bookings",
        uniqueConstraints = @UniqueConstraint(columnNames = {"trip_id", "passenger_id"}))
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "trip_id")
    private Trip trip;

    @ManyToOne(optional = false)
    @JoinColumn(name = "passenger_id")
    private User passenger;

    @Column(nullable = false)
    private String status = "CONFIRMED";

    @Column(length = 20)
    private String attendance;
    private String meeting;
    public String getMeeting() { return meeting; }
    public void setMeeting(String meeting) { this.meeting = meeting; }

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Trip getTrip() { return trip; }
    public void setTrip(Trip trip) { this.trip = trip; }

    public User getPassenger() { return passenger; }
    public void setPassenger(User passenger) { this.passenger = passenger; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public String getAttendance() { return attendance; }
    public void setAttendance(String attendance) { this.attendance = attendance; }

    // ---------------- Google Maps / ride matching (added) ----------------
    // All nullable: bookings made before the Maps integration have no coordinates.
    // TO_UNIVERSITY trips use the pickup point, FROM_UNIVERSITY trips use the drop-off point.

    private Double pickupLatitude;
    private Double pickupLongitude;
    @Column(length = 120)
    private String pickupLabel;

    private Double dropoffLatitude;
    private Double dropoffLongitude;
    @Column(length = 120)
    private String dropoffLabel;

    // the time the passenger would like to be picked up (scheduled rides, optional)
    private LocalDateTime requestedPickupTime;

    public boolean hasPickupPoint() { return pickupLatitude != null && pickupLongitude != null; }
    public boolean hasDropoffPoint() { return dropoffLatitude != null && dropoffLongitude != null; }

    public Double getPickupLatitude() { return pickupLatitude; }
    public void setPickupLatitude(Double pickupLatitude) { this.pickupLatitude = pickupLatitude; }

    public Double getPickupLongitude() { return pickupLongitude; }
    public void setPickupLongitude(Double pickupLongitude) { this.pickupLongitude = pickupLongitude; }

    public String getPickupLabel() { return pickupLabel; }
    public void setPickupLabel(String pickupLabel) { this.pickupLabel = pickupLabel; }

    public Double getDropoffLatitude() { return dropoffLatitude; }
    public void setDropoffLatitude(Double dropoffLatitude) { this.dropoffLatitude = dropoffLatitude; }

    public Double getDropoffLongitude() { return dropoffLongitude; }
    public void setDropoffLongitude(Double dropoffLongitude) { this.dropoffLongitude = dropoffLongitude; }

    public String getDropoffLabel() { return dropoffLabel; }
    public void setDropoffLabel(String dropoffLabel) { this.dropoffLabel = dropoffLabel; }

    public LocalDateTime getRequestedPickupTime() { return requestedPickupTime; }
    public void setRequestedPickupTime(LocalDateTime requestedPickupTime) { this.requestedPickupTime = requestedPickupTime; }
}
