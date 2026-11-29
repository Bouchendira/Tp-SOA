package com.quincaillerie.gestion_equipement.service;

import com.quincaillerie.gestion_equipement.dto.AuditLogResponseDTO;
import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import com.quincaillerie.gestion_equipement.entity.AuditLog;
import com.quincaillerie.gestion_equipement.repository.AuditLogRepository;
import com.quincaillerie.gestion_equipement.util.PaginationUtils;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    public void log(String action, String entityType, UUID entityId, String details) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String actorEmail = (auth != null && auth.isAuthenticated() && auth.getName() != null)
                ? auth.getName()
                : "SYSTEM";
        String actorRole = (auth != null && auth.getAuthorities() != null && !auth.getAuthorities().isEmpty())
                ? auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .findFirst()
                .orElse("SYSTEM")
                : "SYSTEM";

        saveEntry(actorEmail, actorRole, action, entityType, entityId != null ? entityId.toString() : null, details);
    }

    public void logAuth(String actorEmail, String actorRole, String action, String details) {
        saveEntry(actorEmail, actorRole, action, "AUTH", null, details);
    }

    public PageResponseDTO<AuditLogResponseDTO> search(
            String actorEmail,
            String entityType,
            String action,
            LocalDateTime from,
            LocalDateTime to,
            Integer page,
            Integer size) {

        Specification<AuditLog> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (actorEmail != null && !actorEmail.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("actorEmail")), "%" + actorEmail.trim().toLowerCase() + "%"));
            }
            if (entityType != null && !entityType.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("entityType")), entityType.trim().toUpperCase()));
            }
            if (action != null && !action.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("action")), action.trim().toUpperCase()));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("timestamp"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("timestamp"), to));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Pageable pageable = PaginationUtils.toPageable(page, size, Sort.by(Sort.Direction.DESC, "timestamp"));
        Page<AuditLog> result = auditLogRepository.findAll(spec, pageable);
        return PaginationUtils.toPageResponse(result, this::toResponseDTO);
    }

    private void saveEntry(String actorEmail, String actorRole, String action, String entityType, String entityId, String details) {
        AuditLog entry = new AuditLog();
        entry.setTimestamp(LocalDateTime.now());
        entry.setActorEmail(actorEmail);
        entry.setActorRole(actorRole);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setDetails(details);
        auditLogRepository.save(entry);
    }

    private AuditLogResponseDTO toResponseDTO(AuditLog log) {
        return new AuditLogResponseDTO(
                log.getId(),
                log.getTimestamp(),
                log.getActorEmail(),
                log.getActorRole(),
                log.getAction(),
                log.getEntityType(),
                log.getEntityId(),
                log.getDetails()
        );
    }
}
