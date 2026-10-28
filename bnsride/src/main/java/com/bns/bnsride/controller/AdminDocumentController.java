package com.bns.bnsride.controller;

import com.bns.bnsride.model.DriverDocument;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.DriverDocumentRepository;
import com.bns.bnsride.repository.UserRepository;
import com.bns.bnsride.service.AuditService;
import com.bns.bnsride.service.DocumentImageService;
import com.bns.bnsride.service.DriverVerificationService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/admin/documents")
public class AdminDocumentController {

    public record Row(Long id, String type, String status, String level, Long userId,
                      String driverName, String email, String documentNumber, String plateNumber,
                      String vehicle, Integer vehicleSeats, String expiryDate, int riskScore,
                      String flags, String note, String createdAt, String decidedBy,
                      String decidedAt) {
    }

    private final DriverDocumentRepository documents;
    private final UserRepository userRepository;
    private final DriverVerificationService verification;
    private final DocumentImageService images;
    private final AuditService audit;

    public AdminDocumentController(DriverDocumentRepository documents,
                                   UserRepository userRepository,
                                   DriverVerificationService verification,
                                   DocumentImageService images,
                                   AuditService audit) {
        this.documents = documents;
        this.userRepository = userRepository;
        this.verification = verification;
        this.images = images;
        this.audit = audit;
    }

    private static ResponseEntity<?> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }

    private static Row toRow(DriverDocument d) {
        String vehicle = d.getVehicleMake() == null ? null
                : d.getVehicleMake() + " " + d.getVehicleModel()
                + (d.getVehicleYear() == null ? "" : " (" + d.getVehicleYear() + ")")
                + (d.getVehicleColor() == null ? "" : ", " + d.getVehicleColor());
        return new Row(d.getId(), d.getType(), d.getStatus(), d.getLevel(),
                d.getUser().getId(), d.getUser().getFullName(), d.getUser().getUniversityEmail(),
                d.getDocumentNumber(), d.getPlateNumber(), vehicle, d.getVehicleSeats(),
                d.getExpiryDate().toString(), d.getRiskScore(), d.getRiskFlags(), d.getDecisionNote(),
                d.getCreatedAt().toString(),
                d.getDecidedBy() == null ? null : d.getDecidedBy().getFullName(),
                d.getDecidedAt() == null ? null : d.getDecidedAt().toString());
    }

    private static String reasonOf(Map<String, String> body) {
        return body == null || body.get("reason") == null ? "" : body.get("reason").trim();
    }

    @GetMapping
    public List<Row> list(@RequestParam(defaultValue = "NEEDS_REVIEW") String status) {
        List<DriverDocument> list = "ALL".equalsIgnoreCase(status)
                ? documents.findTop200ByOrderByIdDesc()
                : documents.findByStatusOrderByIdAsc(status.trim().toUpperCase(Locale.ROOT));
        return list.stream().limit(200).map(AdminDocumentController::toRow).toList();
    }

    // every time an admin opens a document photo it is written to the audit log
    @GetMapping("/{id}/image")
    public ResponseEntity<?> image(@PathVariable Long id, Authentication authentication) {
        Optional<User> admin = userRepository.findByUniversityEmail(authentication.getName());
        if (admin.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");

        Optional<DriverDocument> found = documents.findById(id);
        if (found.isEmpty()) return error(HttpStatus.NOT_FOUND, "Document not found");

        byte[] bytes = images.read(found.get().getImageFile());
        if (bytes == null) return error(HttpStatus.NOT_FOUND, "The photo is no longer stored");

        audit.log(admin.get(), "DOCUMENT_VIEWED", "DOCUMENT", id,
                found.get().getType() + " of user #" + found.get().getUser().getId());

        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.noStore())
                .body(bytes);
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<?> approve(@PathVariable Long id,
                                     @RequestBody(required = false) Map<String, String> body,
                                     Authentication authentication) {
        Optional<User> admin = userRepository.findByUniversityEmail(authentication.getName());
        if (admin.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");
        Optional<DriverDocument> found = documents.findById(id);
        if (found.isEmpty()) return error(HttpStatus.NOT_FOUND, "Document not found");

        try {
            verification.approve(found.get(), admin.get(), reasonOf(body));
        } catch (IllegalArgumentException e) {
            return error(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        audit.log(admin.get(), "DOCUMENT_APPROVED", "DOCUMENT", id, reasonOf(body));
        return ResponseEntity.ok(toRow(found.get()));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<?> reject(@PathVariable Long id,
                                    @RequestBody(required = false) Map<String, String> body,
                                    Authentication authentication) {
        Optional<User> admin = userRepository.findByUniversityEmail(authentication.getName());
        if (admin.isEmpty()) return error(HttpStatus.UNAUTHORIZED, "User not found");
        Optional<DriverDocument> found = documents.findById(id);
        if (found.isEmpty()) return error(HttpStatus.NOT_FOUND, "Document not found");

        String reason = reasonOf(body);
        if (reason.length() < 5) {
            return error(HttpStatus.BAD_REQUEST, "Please write a reason (at least 5 characters)");
        }
        try {
            verification.reject(found.get(), admin.get(), reason);
        } catch (IllegalArgumentException e) {
            return error(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        audit.log(admin.get(), "DOCUMENT_REJECTED", "DOCUMENT", id, reason);
        return ResponseEntity.ok(toRow(found.get()));
    }
}