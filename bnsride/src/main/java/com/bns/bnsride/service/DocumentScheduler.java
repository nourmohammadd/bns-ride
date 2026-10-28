package com.bns.bnsride.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class DocumentScheduler {

    private final DriverVerificationService verification;

    public DocumentScheduler(DriverVerificationService verification) {
        this.verification = verification;
    }

    // hourly, and safe to repeat: warnings are only sent once per bracket
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 30_000)
    public void run() {
        verification.housekeeping();
    }
}