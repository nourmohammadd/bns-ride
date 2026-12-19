package com.bns.bnsride.config;

import com.bns.bnsride.model.University;
import com.bns.bnsride.repository.UniversityRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Fills in the Birzeit campus location for Google Maps when it is still empty (added).
 * The coordinates are the ones the weekly-commute feature already uses (Roads.CAMPUS).
 * Runs after DataSeeder, never overwrites a value that is already set, and touches nothing else.
 */
@Component
public class GeoDataSeeder {

    private static final String BIRZEIT = "Birzeit University";
    private static final double BIRZEIT_LAT = 31.9582;
    private static final double BIRZEIT_LNG = 35.1809;

    private final UniversityRepository universityRepository;

    public GeoDataSeeder(UniversityRepository universityRepository) {
        this.universityRepository = universityRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void fillCampusLocations() {
        for (University u : universityRepository.findAll()) {
            if (BIRZEIT.equalsIgnoreCase(u.getName()) && (u.getLatitude() == null || u.getLongitude() == null)) {
                u.setLatitude(BIRZEIT_LAT);
                u.setLongitude(BIRZEIT_LNG);
                universityRepository.save(u);
            }
        }
    }
}
