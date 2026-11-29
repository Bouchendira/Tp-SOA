import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { AuditLog, AuditLogSearch } from '../models/audit-log.model';
import { ApiCrudService } from './api-crud.service';

@Injectable({ providedIn: 'root' })
export class AuditLogService extends ApiCrudService<AuditLog> {
  constructor(http: HttpClient) {
    super(http, 'audit-logs');
  }

  search(filters: AuditLogSearch): Observable<AuditLog[]> {
    let params = new HttpParams();
    for (const key of ['actorEmail', 'entityType', 'action', 'from', 'to'] as const) {
      const value = filters[key]?.trim();
      if (value) {
        params = params.set(key, value);
      }
    }
    return this.loadFrom(this.url, params);
  }
}
