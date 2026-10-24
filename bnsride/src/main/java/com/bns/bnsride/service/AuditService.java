package com.bns.bnsride.service;

import com.bns.bnsride.model.AuditLog;
import com.bns.bnsride.model.User;
import com.bns.bnsride.repository.AuditLogRepository;
import org.springframework.stereotype.Service;

@Service
public class AuditService {

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    public void log(User admin, String action, String targetType, Long targetId, String details) {
        AuditLog entry = new AuditLog();
        entry.setAdmin(admin);
        entry.setAction(action);
        entry.setTargetType(targetType);
        entry.setTargetId(targetId);
        if (details != null) {
            entry.setDetails(details.length() > 500 ? details.substring(0, 500) : details);
        }
        repository.save(entry);
    }
}