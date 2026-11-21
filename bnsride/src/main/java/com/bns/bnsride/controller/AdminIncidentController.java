package com.bns.bnsride.controller;

import com.bns.bnsride.model.Report;
import com.bns.bnsride.model.Trip;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.ReportRepository;
import com.bns.bnsride.repository.UserRepository;
import com.bns.bnsride.service.AuditService;
import com.bns.bnsride.service.NotificationService;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** The admin queue of user reports (incidents). */
@RestController
@RequestMapping("/api/admin/incidents")
public class AdminIncidentController {

    private static final int LIMIT = 300;

    public record Row(Long id, String category, String details, String status, String note,
                      String createdAt, String resolvedAt, String resolvedBy,
                      Long reporterId, String reporterName, String reporterEmail,
                      Long reportedId, String reportedName, String reportedEmail, String reportedRole,
                      boolean reportedSuspended, long reportsAgainst,
                      Long tripId, String trip, String tripTime) {
    }

    private final ReportRepository reports;
    private final UserRepository users;
    private final AuditService audit;
    private final NotificationService notifications;

    public AdminIncidentController(ReportRepository reports, UserRepository users,
                                   AuditService audit, NotificationService notifications) {
        this.reports = reports;
        this.users = users;
        this.audit = audit;
        this.notifications = notifications;
    }

    private static ResponseEntity<?> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }

    private static Row toRow(Report r, Map<Long, Long> against) {
        Trip t = r.getTrip();
        User a = r.getReporter();
        User b = r.getReported();
        return new Row(r.getId(), r.getCategory(), r.getDetails(), r.getStatus(), r.getAdminNote(),
                r.getCreatedAt().toString(),
                r.getResolvedAt() == null ? null : r.getResolvedAt().toString(),
                r.getResolvedBy() == null ? null : r.getResolvedBy().getFullName(),
                a.getId(), a.getFullName(), a.getUniversityEmail(),
                b.getId(), b.getFullName(), b.getUniversityEmail(), b.getRole(),
                b.isSuspended(), against.getOrDefault(b.getId(), 0L),
                t == null ? null : t.getId(),
                t == null ? null : NotificationService.route(t),
                t == null ? null : t.getDepartureTime().toString());
    }

    @GetMapping
    public List<Row> list(@RequestParam(defaultValue = "OPEN") String status,
                          @RequestParam(required = false) String category,
                          @RequestParam(required = false) String q) {
        String st = status.trim().toUpperCase(Locale.ROOT);
        String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);

        List<Report> all = reports.findAll(Sort.by(Sort.Direction.DESC, "id"));
        Map<Long, Long> against = all.stream()
                .collect(Collectors.groupingBy(r -> r.getReported().getId(), Collectors.counting()));

        List<Report> matched = all.stream()
                .filter(r -> "ALL".equals(st) || st.equals(r.getStatus()))
                .filter(r -> category == null || category.isBlank() || category.equalsIgnoreCase(r.getCategory()))
                .filter(r -> needle.isEmpty()
                        || r.getReporter().getFullName().toLowerCase(Locale.ROOT).contains(needle)
                        || r.getReported().getFullName().toLowerCase(Locale.ROOT).contains(needle)
                        || r.getReporter().getUniversityEmail().toLowerCase(Locale.ROOT).contains(needle)
                        || r.getReported().getUniversityEmail().toLowerCase(Locale.ROOT).contains(needle)
                        || (r.getDetails() != null && r.getDetails().toLowerCase(Locale.ROOT).contains(needle)))
                .collect(Collectors.toCollection(java.util.ArrayList::new));

        // the queue is first come, first served
        if ("OPEN".equals(st)) Collections.reverse(matched);

        return matched.stream().limit(LIMIT).map(r -> toRow(r, against)).toList();
    }

    @PostMapping("/{id}/resolve")
    @Transactional
    public ResponseEntity<?> resolve(@PathVariable Long id,
                                     @RequestBody(required = false) Map<String, String> body,
                                     Authentication authentication) {
        return decide(id, body, authentication, "RESOLVED");
    }

    @PostMapping("/{id}/dismiss")
    @Transactional
    public ResponseEntity<?> dismiss(@PathVariable Long id,
                                     @RequestBody(required = false) Map<String, String> body,
                                     Authentication authentication) {
        return decide(id, body, authentication, "DISMISSED");
    }

    private ResponseEntity<?> decide(Long id, Map<String, String> body,
                                     Authentication authentication, String newStatus) {
        Optional<User> admin = users.findByUniversityEmail(authentication.getName());
        if (admin.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");

        String reason = body == null || body.get("reason") == null ? "" : body.get("reason").trim();
        if (reason.length() < 5) {
            return error(HttpStatus.BAD_REQUEST, "Please write a note (at least 5 characters)");
        }
        if (reason.length() > 300) {
            return error(HttpStatus.BAD_REQUEST, "The note must be at most 300 characters");
        }

        Optional<Report> found = reports.findById(id);
        if (found.isEmpty()) return error(HttpStatus.NOT_FOUND, "Report not found");
        Report r = found.get();
        if (!"OPEN".equals(r.getStatus())) {
            return error(HttpStatus.BAD_REQUEST, "This report was already closed");
        }

        r.setStatus(newStatus);
        r.setAdminNote(reason);
        r.setResolvedBy(admin.get());
        r.setResolvedAt(LocalDateTime.now());
        reports.save(r);

        audit.log(admin.get(), "RESOLVED".equals(newStatus) ? "REPORT_RESOLVED" : "REPORT_DISMISSED",
                "REPORT", r.getId(), "about user #" + r.getReported().getId() + " | " + reason);

        // the reporter hears back, without any detail about what was done to the other person
        String who = r.getReported().getFullName();
        String text = "RESOLVED".equals(newStatus)
                ? "We reviewed your report about " + who + " and took action. Thank you for telling us."
                : "We reviewed your report about " + who + " and found no violation of our rules.";
        notifications.send(r.getReporter(), "REPORT_UPDATE", "Your report was reviewed", text,
                r.getTrip() == null ? null : r.getTrip().getId());

        Map<Long, Long> against = Map.of(r.getReported().getId(), reports.countByReportedId(r.getReported().getId()));
        return ResponseEntity.ok(toRow(r, against));
    }
}