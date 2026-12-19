package com.bns.bnsride.dto;

import java.util.List;

public record UniversityResponse(Long id, String name, String city, List<String> emailDomains,
                                 Double latitude, Double longitude) {
}