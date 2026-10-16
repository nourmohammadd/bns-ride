package com.bns.bnsride.config;

import com.bns.bnsride.model.University;
import com.bns.bnsride.repository.UniversityRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class DataSeeder implements CommandLineRunner {

    private final UniversityRepository universityRepository;

    public DataSeeder(UniversityRepository universityRepository) {
        this.universityRepository = universityRepository;
    }

    private University make(String name, String city, String emailDomain) {
        University u = new University();
        u.setName(name);
        u.setCity(city);
        u.setEmailDomain(emailDomain);
        u.setActive(true);
        return u;
    }

    @Override
    public void run(String... args) {
        if (universityRepository.count() > 0) return;

        // Birzeit domain is the one already used in the app.
        // Other domains are left empty until you confirm them from real student emails.
        universityRepository.save(make("Birzeit University", "Birzeit", "student.birzeit.edu"));
        universityRepository.save(make("An-Najah National University", "Nablus", null));
        universityRepository.save(make("Palestine Polytechnic University", "Hebron", null));
        universityRepository.save(make("Hebron University", "Hebron", null));
        universityRepository.save(make("Bethlehem University", "Bethlehem", null));
        universityRepository.save(make("Al-Quds University", "Abu Dis", null));
        universityRepository.save(make("Arab American University", "Jenin", null));
        universityRepository.save(make("Palestine Technical University - Kadoorie", "Tulkarm", null));
    }
}