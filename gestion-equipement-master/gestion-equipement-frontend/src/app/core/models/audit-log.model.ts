export interface AuditLog {
  id: string;
  timestamp: string;
  actorEmail: string;
  actorRole: string;
  action: string;
  entityType: string;
  entityId?: string;
  details?: string;
}

export interface AuditLogSearch {
  actorEmail?: string;
  entityType?: string;
  action?: string;
  from?: string;
  to?: string;
}
