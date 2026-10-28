package com.bns.bnsride.repository;

import com.bns.bnsride.model.DriverDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface DriverDocumentRepository extends JpaRepository<DriverDocument, Long> {

    List<DriverDocument> findByUserIdAndTypeOrderByIdDesc(Long userId, String type);

    long countByUserIdAndTypeAndCreatedAtAfter(Long userId, String type, LocalDateTime after);

    boolean existsByImageSha256AndUserIdNot(String sha256, Long userId);

    List<DriverDocument> findByImageDhashIsNotNullAndUserIdNot(Long userId);

    boolean existsByTypeAndDocumentNumberAndUserIdNotAndStatusIn(
            String type, String documentNumber, Long userId, Collection<String> statuses);

    boolean existsByTypeAndPlateNumberAndUserIdNotAndStatusIn(
            String type, String plateNumber, Long userId, Collection<String> statuses);

    List<DriverDocument> findByStatusAndExpiryDateBefore(String status, LocalDate date);

    List<DriverDocument> findByStatusAndExpiryDateBetween(String status, LocalDate from, LocalDate to);

    List<DriverDocument> findByStatusOrderByIdAsc(String status);

    List<DriverDocument> findTop200ByOrderByIdDesc();
}