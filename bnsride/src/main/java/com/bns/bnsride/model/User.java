package com.bns.bnsride.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String fullName;

    @Column(nullable = false, unique = true)
    private String universityEmail;

    @Column(nullable = false)
    private String password;

    private String gender;

    private String phone;

    private String photoFile;

    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(nullable = false)
    private String role;

    @ManyToOne
    @JoinColumn(name = "university_id")
    private University university;

    private boolean verified = false;
    @Column(length = 20)
    private String status = "ACTIVE";

    @Column(length = 300)
    private String suspendedReason;

    private LocalDateTime suspendedAt;

    private int ratingCount = 0;

    private int ratingTotal = 0;

    private int noShowCount = 0;

    private String verificationCodeHash;

    private LocalDateTime verificationExpiresAt;

    private int verificationAttempts = 0;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getUniversityEmail() { return universityEmail; }
    public void setUniversityEmail(String universityEmail) { this.universityEmail = universityEmail; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }

    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    public University getUniversity() { return university; }
    public void setUniversity(University university) { this.university = university; }

    public boolean isVerified() { return verified; }
    public void setVerified(boolean verified) { this.verified = verified; }

    public String getVerificationCodeHash() { return verificationCodeHash; }
    public void setVerificationCodeHash(String verificationCodeHash) { this.verificationCodeHash = verificationCodeHash; }

    public LocalDateTime getVerificationExpiresAt() { return verificationExpiresAt; }
    public void setVerificationExpiresAt(LocalDateTime verificationExpiresAt) { this.verificationExpiresAt = verificationExpiresAt; }

    public int getVerificationAttempts() { return verificationAttempts; }
    public void setVerificationAttempts(int verificationAttempts) { this.verificationAttempts = verificationAttempts; }

        public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getPhotoFile() { return photoFile; }
    public void setPhotoFile(String photoFile) { this.photoFile = photoFile; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

        public int getRatingCount() { return ratingCount; }
    public void setRatingCount(int ratingCount) { this.ratingCount = ratingCount; }

    public int getRatingTotal() { return ratingTotal; }
    public void setRatingTotal(int ratingTotal) { this.ratingTotal = ratingTotal; }

    public int getNoShowCount() { return noShowCount; }
    public void setNoShowCount(int noShowCount) { this.noShowCount = noShowCount; }

    // null until the user has at least 3 ratings
    public Double averageRating() {
        if (ratingCount < 3) return null;
        return Math.round(ratingTotal * 10.0 / ratingCount) / 10.0;
    }

        public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getSuspendedReason() { return suspendedReason; }
    public void setSuspendedReason(String suspendedReason) { this.suspendedReason = suspendedReason; }

    public LocalDateTime getSuspendedAt() { return suspendedAt; }
    public void setSuspendedAt(LocalDateTime suspendedAt) { this.suspendedAt = suspendedAt; }

    public boolean isSuspended() { return "SUSPENDED".equals(status); }
}