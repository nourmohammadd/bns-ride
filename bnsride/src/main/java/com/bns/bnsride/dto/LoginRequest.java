package com.bns.bnsride.dto;

public class LoginRequest {

    private String universityEmail;
    private String password;

    public String getUniversityEmail() { return universityEmail; }
    public void setUniversityEmail(String universityEmail) { this.universityEmail = universityEmail; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
}