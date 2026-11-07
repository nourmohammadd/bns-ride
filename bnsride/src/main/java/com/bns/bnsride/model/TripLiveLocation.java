package com.bns.bnsride.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * The driver's latest GPS position for one trip (added for live tracking).
 *
 * Kept in its own table on purpose: the driver posts a position every few seconds, and
 * writing those updates to the trips row would fight with the pessimistic locks the
 * booking flow takes on trips (and could overwrite seat counts with stale values).
 * The row is removed once the trip is no longer trackable (completed, cancelled, expired).
 */
@Entity
@Table(name = "trip_live_locations")
public class TripLiveLocation {

    @Id
    private Long id;

    @MapsId
    @OneToOne(optional = false)
    @JoinColumn(name = "trip_id")
    private Trip trip;

    @ManyToOne(optional = false)
    @JoinColumn(name = "driver_id")
    private User driver;

    // null while the driver has paused sharing
    private Double latitude;
    private Double longitude;

    private Double accuracyMeters;
    private Double headingDegrees;
    private Double speedMetersPerSecond;

    private Boolean sharing;

    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Trip getTrip() { return trip; }
    public void setTrip(Trip trip) { this.trip = trip; }

    public User getDriver() { return driver; }
    public void setDriver(User driver) { this.driver = driver; }

    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }

    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }

    public Double getAccuracyMeters() { return accuracyMeters; }
    public void setAccuracyMeters(Double accuracyMeters) { this.accuracyMeters = accuracyMeters; }

    public Double getHeadingDegrees() { return headingDegrees; }
    public void setHeadingDegrees(Double headingDegrees) { this.headingDegrees = headingDegrees; }

    public Double getSpeedMetersPerSecond() { return speedMetersPerSecond; }
    public void setSpeedMetersPerSecond(Double speedMetersPerSecond) { this.speedMetersPerSecond = speedMetersPerSecond; }

    public boolean isSharing() { return Boolean.TRUE.equals(sharing); }
    public void setSharing(boolean sharing) { this.sharing = sharing; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public boolean hasPosition() { return isSharing() && latitude != null && longitude != null; }
}
