package com.bns.bnsride.model;

import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "driver_documents")
public class DriverDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    // VEHICLE_LICENSE or DRIVING_LICENSE
    @Column(name = "doc_type", nullable = false, length = 20)
    private String type;

    // APPROVED, NEEDS_REVIEW, REJECTED, EXPIRED, SUPERSEDED
    @Column(name = "doc_status", nullable = false, length = 20)
    private String status;

    // BASIC = automatic checks only, REVIEWED = approved by an admin, VERIFIED = reserved for part 2
    @Column(name = "verification_level", length = 12)
    private String level;

    @Column(length = 30)
    private String documentNumber;

    @Column(length = 12)
    private String plateNumber;

    @Column(length = 40)
    private String vehicleMake;

    @Column(length = 40)
    private String vehicleModel;

    private Integer vehicleYear;

    @Column(length = 30)
    private String vehicleColor;

    private Integer vehicleSeats;

    @Column(nullable = false)
    private LocalDate expiryDate;

    @Column(length = 120)
    private String imageFile;

    @Column(length = 64)
    private String imageSha256;

    private Long imageDhash;

    private int riskScore;

    // field 1 and field 2 of the driving license, as typed by the driver (upper case, English)
    @Column(length = 60)
    private String licenseFamilyName;

    @Column(length = 60)
    private String licenseGivenName;

    @Column(length = 400)
    private String riskFlags;

    @Column(length = 300)
    private String decisionNote;

    @ManyToOne
    @JoinColumn(name = "decided_by")
    private User decidedBy;

    private LocalDateTime decidedAt;

    private Integer lastWarnedDays;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getLevel() { return level; }
    public void setLevel(String level) { this.level = level; }

    public String getDocumentNumber() { return documentNumber; }
    public void setDocumentNumber(String documentNumber) { this.documentNumber = documentNumber; }

    public String getPlateNumber() { return plateNumber; }
    public void setPlateNumber(String plateNumber) { this.plateNumber = plateNumber; }

    public String getVehicleMake() { return vehicleMake; }
    public void setVehicleMake(String vehicleMake) { this.vehicleMake = vehicleMake; }

    public String getVehicleModel() { return vehicleModel; }
    public void setVehicleModel(String vehicleModel) { this.vehicleModel = vehicleModel; }

    public Integer getVehicleYear() { return vehicleYear; }
    public void setVehicleYear(Integer vehicleYear) { this.vehicleYear = vehicleYear; }

    public String getVehicleColor() { return vehicleColor; }
    public void setVehicleColor(String vehicleColor) { this.vehicleColor = vehicleColor; }

    public Integer getVehicleSeats() { return vehicleSeats; }
    public void setVehicleSeats(Integer vehicleSeats) { this.vehicleSeats = vehicleSeats; }

    public LocalDate getExpiryDate() { return expiryDate; }
    public void setExpiryDate(LocalDate expiryDate) { this.expiryDate = expiryDate; }

    public String getImageFile() { return imageFile; }
    public void setImageFile(String imageFile) { this.imageFile = imageFile; }

    public String getImageSha256() { return imageSha256; }
    public void setImageSha256(String imageSha256) { this.imageSha256 = imageSha256; }

    public Long getImageDhash() { return imageDhash; }
    public void setImageDhash(Long imageDhash) { this.imageDhash = imageDhash; }

    public String getLicenseFamilyName() { return licenseFamilyName; }
    public void setLicenseFamilyName(String licenseFamilyName) { this.licenseFamilyName = licenseFamilyName; }

    public String getLicenseGivenName() { return licenseGivenName; }
    public void setLicenseGivenName(String licenseGivenName) { this.licenseGivenName = licenseGivenName; }

    public int getRiskScore() { return riskScore; }
    public void setRiskScore(int riskScore) { this.riskScore = riskScore; }

    public String getRiskFlags() { return riskFlags; }
    public void setRiskFlags(String riskFlags) { this.riskFlags = riskFlags; }

    public String getDecisionNote() { return decisionNote; }
    public void setDecisionNote(String decisionNote) { this.decisionNote = decisionNote; }

    public User getDecidedBy() { return decidedBy; }
    public void setDecidedBy(User decidedBy) { this.decidedBy = decidedBy; }

    public LocalDateTime getDecidedAt() { return decidedAt; }
    public void setDecidedAt(LocalDateTime decidedAt) { this.decidedAt = decidedAt; }

    public Integer getLastWarnedDays() { return lastWarnedDays; }
    public void setLastWarnedDays(Integer lastWarnedDays) { this.lastWarnedDays = lastWarnedDays; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}