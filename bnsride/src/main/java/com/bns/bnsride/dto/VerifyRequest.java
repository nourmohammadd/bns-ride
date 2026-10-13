package com.bns.bnsride.dto;

public class VerifyRequest {

    private String universityEmail;
    private String code;

    public String getUniversityEmail() { return universityEmail; }
    public void setUniversityEmail(String universityEmail) { this.universityEmail = universityEmail; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}