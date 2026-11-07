package com.bns.bnsride.controller;

import com.bns.bnsride.dto.UniversityResponse;
import com.bns.bnsride.repository.UniversityRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/universities")
public class UniversityController {

    private final UniversityRepository universityRepository;

    public UniversityController(UniversityRepository universityRepository) {
        this.universityRepository = universityRepository;
    }

    @GetMapping
    public List<UniversityResponse> list() {
        return universityRepository.findByActiveTrueOrderByNameAsc()
                .stream()
                .map(u -> new UniversityResponse(
                        u.getId(), u.getName(), u.getCity(), u.emailDomainList(),
                        u.getLatitude(), u.getLongitude()))
                .toList();
    }
}