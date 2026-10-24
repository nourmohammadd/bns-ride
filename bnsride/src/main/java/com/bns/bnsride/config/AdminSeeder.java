package com.bns.bnsride.config;

import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class AdminSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminSeeder.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;

    public AdminSeeder(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       @Value("${app.admin.email:}") String email,
                       @Value("${app.admin.password:}") String password) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(String... args) {
        String mail = email == null ? "" : email.trim().toLowerCase();
        if (mail.isEmpty() || password == null || password.isBlank()) {
            log.info("No admin account configured (app.admin.email / app.admin.password)");
            return;
        }
        if (userRepository.existsByUniversityEmail(mail)) {
            return;
        }
        if (password.length() < 12) {
            log.warn("Admin account not created: app.admin.password needs at least 12 characters");
            return;
        }

        User admin = new User();
        admin.setFullName("Administrator");
        admin.setUniversityEmail(mail);
        admin.setPassword(passwordEncoder.encode(password));
        admin.setRole("ADMIN");
        admin.setVerified(true);
        userRepository.save(admin);
        log.info("Admin account created: {}", mail);
    }
}