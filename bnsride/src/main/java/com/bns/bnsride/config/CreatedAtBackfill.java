package com.bns.bnsride.config;

import com.bns.bnsride.repository.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;

@Component
public class CreatedAtBackfill implements CommandLineRunner {
    private final UserRepository users;
    public CreatedAtBackfill(UserRepository users) { this.users = users; }

    @Override
    public void run(String... args) {
        var missing = users.findAll().stream().filter(u -> u.getCreatedAt() == null).toList();
        missing.forEach(u -> u.setCreatedAt(LocalDateTime.now()));
        users.saveAll(missing);
    }
}