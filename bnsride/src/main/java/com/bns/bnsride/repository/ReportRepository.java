package com.bns.bnsride.repository;

import com.bns.bnsride.model.Report;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface ReportRepository extends JpaRepository<Report, Long> {
    List<Report> findTop200ByOrderByIdDesc();
    List<Report> findByStatusOrderByIdAsc(String status);
    long countByStatus(String status);
    long countByReportedId(Long reportedId);
    long countByReporterId(Long reporterId);
    long countByReporterIdAndCreatedAtAfter(Long reporterId, LocalDateTime after);
    boolean existsByReporterIdAndBookingIdAndStatus(Long reporterId, Long bookingId, String status);
    List<Report> findTop5ByReportedIdOrderByIdDesc(Long reportedId);
}