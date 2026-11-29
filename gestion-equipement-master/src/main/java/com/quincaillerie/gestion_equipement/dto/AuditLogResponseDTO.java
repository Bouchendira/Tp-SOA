package com.quincaillerie.gestion_equipement.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@AllArgsConstructor
public class AuditLogResponseDTO {
    private UUID id;
    private LocalDateTime timestamp;
    private String actorEmail;
    private String actorRole;
    private String action;
    private String entityType;
    private String entityId;
    private String details;
}
